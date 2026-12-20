package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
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
 * <p>A run is made of tube cells: our straight brass glass pipe ({@code pressurized_fluid_pipe}) and the
 * inline pneumatic gauge. Each joins other tube cells only along its axis. Terminals attach to one
 * adjacent glass pipe, the one on their pipe side, and compressors couple onto terminals; neither is part of the graph itself.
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
        return state.is(ModBlocks.PRESSURIZED_FLUID_PIPE.get());
    }

    public static boolean isPipe(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        return isPipe(level.getBlockState(pos));
    }

    /** A cell of a run: a glass pipe or an inline gauge. Both carry packages and hold pressure. */
    public static boolean isTube(BlockState state) {
        return isPipe(state) || state.is(ModBlocks.PNEUMATIC_GAUGE.get());
    }

    public static boolean isTube(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        return isTube(level.getBlockState(pos));
    }

    /** Whether a straight tube cell runs along the given direction's axis. */
    public static boolean pipeConnectsTo(BlockState state, Direction direction) {
        return isTube(state) && state.getValue(RotatedPillarBlock.AXIS) == direction.getAxis();
    }

    /**
     * Scan the connected run containing {@code start}. Returns {@code null} when start is not
     * a tube cell. The walk is capped at {@link PneumaticConstants#MAX_ROUTE_LENGTH} cells.
     */
    public static Network scan(ServerLevel level, BlockPos start) {
        if (!level.isLoaded(start) || !isTube(level, start)) return null;

        List<BlockPos> pipes = new ArrayList<>();
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            if (pipes.size() >= PneumaticConstants.MAX_NETWORK_PIPES) {
                // Refuse incomplete scans: a truncated run would get inconsistent anchors/capacities.
                return null;
            }
            BlockPos pos = queue.poll();
            pipes.add(pos);
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                if (!pipeConnectsTo(state, direction)) continue;
                BlockPos next = pos.relative(direction);
                if (visited.contains(next) || !level.isLoaded(next)) continue;
                BlockState nextState = level.getBlockState(next);
                if (!isTube(nextState)) continue;
                if (!pipeConnectsTo(nextState, direction.getOpposite())) continue;
                visited.add(next);
                queue.add(next);
            }
        }

        if (pipes.isEmpty()) return null;
        pipes.sort(Comparator.comparingLong(BlockPos::asLong));
        return new Network(pipes.get(0).immutable(), List.copyOf(pipes));
    }

    /** The pipe a terminal is attached to (at most one, on its pipe side), as a list. */
    public static List<BlockPos> pipesAdjacentTo(ServerLevel level, BlockPos devicePos) {
        Direction side = PneumaticTerminalBlock.pipeSide(level, devicePos);
        if (side == null) return List.of();
        BlockPos pipe = devicePos.relative(side);
        return level.isLoaded(pipe) ? List.of(pipe.immutable()) : List.of();
    }

    /** True when the terminal at the position is attached to a pipe. */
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

            // Check terminals attached to this pipe cell (each attaches through its pipe side only).
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                if (!level.isLoaded(neighbor)) continue;
                if (isTube(level, neighbor)) continue;
                if (neighbor.equals(sourceDevice)) continue;
                if (!PneumaticTerminalBlock.attachesOn(level, neighbor, direction.getOpposite())) continue;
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
                if (!isTube(nextState)) continue;
                if (!pipeConnectsTo(nextState, direction.getOpposite())) continue;
                visited.add(next);
                parent.put(next, pos);
                queue.add(next);
            }
        }

        return Optional.empty();
    }

}
