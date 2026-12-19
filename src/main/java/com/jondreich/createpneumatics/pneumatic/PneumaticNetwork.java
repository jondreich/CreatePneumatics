package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Connected component of pressurized tubes ("a run") plus route finding for carriers.
 *
 * <p>Pipes are our two brass pipe blocks ({@code pressurized_fluid_pipe} and
 * {@code pressurized_glass_fluid_pipe}). Other machines (compressor, funnel, terminal) attach to a
 * run simply by being adjacent to one of its pipe blocks; they are not part of the pipe graph.
 */
public final class PneumaticNetwork {
    private PneumaticNetwork() {}

    public record Network(BlockPos anchor, List<BlockPos> pipes) {
        public int pipeCount() {
            return pipes.size();
        }

        public boolean contains(BlockPos pos) {
            return pipes.contains(pos);
        }
    }

    public record Route(List<BlockPos> pipes, BlockPos destination) {
        /** Number of pipe blocks a carrier travels through. */
        public int blocks() {
            return pipes.size();
        }
    }

    public static boolean isPipe(BlockState state) {
        return state.is(ModBlocks.PRESSURIZED_FLUID_PIPE.get())
                || state.is(ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get());
    }

    public static boolean isPipe(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        return isPipe(level.getBlockState(pos));
    }

    /** Whether a pipe's state shows a connection towards the given direction. */
    public static boolean pipeConnectsTo(BlockState state, Direction direction) {
        if (state.is(ModBlocks.PRESSURIZED_FLUID_PIPE.get())) {
            return state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(direction));
        }
        if (state.is(ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get())) {
            return state.getValue(RotatedPillarBlock.AXIS) == direction.getAxis();
        }
        return false;
    }

    /**
     * Scan the connected pipe run containing {@code start}. Returns {@code null} when start is not
     * one of our pipes. The walk is capped at {@link PneumaticConstants#MAX_ROUTE_LENGTH} cells.
     */
    public static Network scan(ServerLevel level, BlockPos start) {
        if (!level.isLoaded(start) || !isPipe(level, start)) return null;

        List<BlockPos> pipes = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty() && pipes.size() < PneumaticConstants.MAX_ROUTE_LENGTH) {
            BlockPos pos = queue.poll();
            pipes.add(pos);
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                if (!pipeConnectsTo(state, direction)) continue;
                BlockPos next = pos.relative(direction);
                if (visited.contains(next) || !level.isLoaded(next)) continue;
                BlockState nextState = level.getBlockState(next);
                if (!isPipe(nextState)) continue;
                if (!pipeConnectsTo(nextState, direction.getOpposite())) continue;
                visited.add(next);
                queue.add(next);
            }
        }

        if (pipes.isEmpty()) return null;
        pipes.sort(Comparator.comparingLong(BlockPos::asLong));
        return new Network(pipes.get(0).immutable(), List.copyOf(pipes));
    }

    /**
     * Pipe blocks adjacent to a device position that actually connect towards the device.
     */
    public static List<BlockPos> pipesAdjacentTo(ServerLevel level, BlockPos devicePos) {
        List<BlockPos> result = new ArrayList<>();
        for (Direction direction : Direction.values()) {
            BlockPos neighbor = devicePos.relative(direction);
            if (!level.isLoaded(neighbor)) continue;
            BlockState pipeState = level.getBlockState(neighbor);
            if (!isPipe(pipeState)) continue;
            if (!pipeConnectsTo(pipeState, direction.getOpposite())) continue;
            result.add(neighbor.immutable());
        }
        return result;
    }

    /** True when the position touches at least one of our pipes that connects towards it. */
    public static boolean touchesPipe(ServerLevel level, BlockPos devicePos) {
        return !pipesAdjacentTo(level, devicePos).isEmpty();
    }

    /**
     * Breadth-first search through the pipe run attached to {@code sourceDevice} for the nearest block
     * matching {@code destinationTest}. The route excludes the device blocks themselves and lists pipe
     * cells in travel order from the source-adjacent pipe to the destination-adjacent pipe.
     */
    public static Optional<Route> findRoute(ServerLevel level, BlockPos sourceDevice,
                                            Predicate<BlockPos> destinationTest) {
        List<BlockPos> starts = pipesAdjacentTo(level, sourceDevice);
        if (starts.isEmpty()) return Optional.empty();

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Set<BlockPos> visited = new HashSet<>();
        for (BlockPos start : starts) {
            visited.add(start);
            parent.put(start, null);
            queue.add(start);
        }

        int explored = 0;
        while (!queue.isEmpty() && explored < PneumaticConstants.MAX_ROUTE_LENGTH) {
            BlockPos pos = queue.poll();
            explored++;

            // Check devices adjacent to this pipe cell that this pipe connects towards.
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                if (!pipeConnectsTo(state, direction)) continue;
                BlockPos neighbor = pos.relative(direction);
                if (!level.isLoaded(neighbor)) continue;
                if (isPipe(level, neighbor)) continue;
                if (neighbor.equals(sourceDevice)) continue;
                if (!destinationTest.test(neighbor)) continue;
                List<BlockPos> path = new ArrayList<>();
                BlockPos cursor = pos;
                while (cursor != null) {
                    path.add(cursor);
                    cursor = parent.get(cursor);
                }
                java.util.Collections.reverse(path);
                return Optional.of(new Route(List.copyOf(path), neighbor.immutable()));
            }

            // Expand through pipes.
            for (Direction direction : Direction.values()) {
                if (!pipeConnectsTo(state, direction)) continue;
                BlockPos next = pos.relative(direction);
                if (visited.contains(next) || !level.isLoaded(next)) continue;
                BlockState nextState = level.getBlockState(next);
                if (!isPipe(nextState)) continue;
                if (!pipeConnectsTo(nextState, direction.getOpposite())) continue;
                visited.add(next);
                parent.put(next, pos);
                queue.add(next);
            }
        }

        return Optional.empty();
    }

    /** Convenience: whether a block at {@code pos} is one of our pipes. */
    public static boolean isPressurizedPipe(BlockState state) {
        return isPipe(state);
    }

    /** Our machines (compressor, funnel, terminal) that brass pipes should visually connect to. */
    public static boolean isPneumaticMachine(BlockState state) {
        return state.is(ModBlocks.PNEUMATIC_COMPRESSOR.get())
                || state.is(ModBlocks.PNEUMATIC_FUNNEL.get())
                || state.is(ModBlocks.PNEUMATIC_TERMINAL.get())
                || state.is(ModBlocks.PNEUMATIC_GAUGE.get());
    }
}
