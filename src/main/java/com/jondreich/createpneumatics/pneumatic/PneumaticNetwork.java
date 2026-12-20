package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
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
 * Connected component of pressurized tubes ("a run") plus route finding and supply measurement.
 *
 * <p>A run is made of tube cells: our straight brass glass pipe ({@code pressurized_fluid_pipe}), the
 * inline pneumatic gauge and the inline pneumatic station. Each joins other tube cells only along its axis.
 * A station counts as {@link #STATION_TUBE_LENGTH} cells towards the run's tube length. Terminals attach to one
 * adjacent glass pipe, the one on their pipe side, and compressors couple onto terminals; neither is part of the graph itself.
 *
 * <p>Runs have no hard length cap. Scans only include currently loaded tube cells; unloaded sections are
 * skipped, so the effective tube length is the loaded connected run.
 */
public final class PneumaticNetwork {
    private PneumaticNetwork() {}

    /** How many cells a station counts as towards its run's tube length. */
    public static final int STATION_TUBE_LENGTH = 2;

    /** A run's tube cells and its tube length, in which each station counts as {@link #STATION_TUBE_LENGTH}. */
    public record Network(List<BlockPos> pipes, int tubeLength) {
        /** The run's tube length, which sets its air per block and package speed. */
        public int pipeCount() {
            return tubeLength;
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
        return level.isLoaded(pos) && isPipe(level.getBlockState(pos));
    }

    public static boolean isStation(BlockState state) {
        return state.is(ModBlocks.PNEUMATIC_STATION.get());
    }

    /** A cell of a run: a glass pipe, an inline gauge or a station. All carry packages and count towards tube length. */
    public static boolean isTube(BlockState state) {
        return isPipe(state) || isStation(state) || state.is(ModBlocks.PNEUMATIC_GAUGE.get());
    }

    public static boolean isTube(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && isTube(level.getBlockState(pos));
    }

    /** Whether a straight tube cell runs along the given direction's axis. */
    public static boolean pipeConnectsTo(BlockState state, Direction direction) {
        return isTube(state) && state.getValue(RotatedPillarBlock.AXIS) == direction.getAxis();
    }

    /**
     * Scan the connected run containing {@code start}. Returns {@code null} when start is not a
     * tube cell. Unloaded neighbours are skipped; there is no cell-count cap.
     */
    public static Network scan(ServerLevel level, BlockPos start) {
        if (!level.isLoaded(start) || !isTube(level, start)) return null;

        List<BlockPos> pipes = new ArrayList<>();
        int tubeLength = 0;
        Set<BlockPos> visited = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        visited.add(start);
        queue.add(start);

        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();
            pipes.add(pos);
            BlockState state = level.getBlockState(pos);
            tubeLength += isStation(state) ? STATION_TUBE_LENGTH : 1;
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
        return new Network(List.copyOf(pipes), tubeLength);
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

    /** The loaded run attached to {@code devicePos}, or {@code null} when it touches no tube. */
    public static Network networkAdjacentTo(ServerLevel level, BlockPos devicePos) {
        for (BlockPos pipe : pipesAdjacentTo(level, devicePos)) {
            Network network = scan(level, pipe);
            if (network != null) return network;
        }
        return null;
    }

    /**
     * Total supply RPM of a run: the sum of the capped absolute RPM of every compressor coupled onto
     * a terminal attached to one of the run's glass pipes. Sealed compressors (all intake faces blocked) add 0.
     */
    public static double supplyRpm(ServerLevel level, Network network) {
        if (network == null) return 0;
        double supply = 0;
        Set<BlockPos> seenTerminals = new HashSet<>();
        for (BlockPos pipe : network.pipes()) {
            if (!isPipe(level, pipe)) continue;
            for (Direction side : Direction.values()) {
                BlockPos neighbour = pipe.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                if (!PneumaticTerminalBlock.attachesOn(level, neighbour, side.getOpposite())) continue;
                if (!seenTerminals.add(neighbour.immutable())) continue;
                supply += PneumaticCompressorBlockEntity.supplyAt(level, neighbour);
            }
        }
        return supply;
    }

    /**
     * Number of active journeys currently inside the run's tubes. Every loaded terminal attached to the
     * run is inspected and each of its journeys is counted once if its first tube cell is in this run.
     */
    public static int packagesInTube(ServerLevel level, Network network) {
        if (network == null) return 0;
        Set<BlockPos> pipesInRun = new HashSet<>(network.pipes());
        int count = 0;
        Set<BlockPos> seenTerminals = new HashSet<>();
        for (BlockPos pipe : network.pipes()) {
            if (!isPipe(level, pipe)) continue;
            for (Direction side : Direction.values()) {
                BlockPos neighbour = pipe.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                if (!PneumaticTerminalBlock.attachesOn(level, neighbour, side.getOpposite())) continue;
                if (!seenTerminals.add(neighbour.immutable())) continue;
                if (!(level.getBlockEntity(neighbour) instanceof PneumaticTerminalBlockEntity terminal)) continue;
                for (PneumaticTransport.Journey journey : terminal.getActiveJourneys()) {
                    if (!journey.pipes().isEmpty() && pipesInRun.contains(journey.pipes().get(0))) count++;
                }
            }
        }
        return count;
    }

    /**
     * Breadth-first search through the pipe run attached to {@code sourceDevice} for the nearest block
     * matching {@code destinationTest}. The route excludes the device blocks themselves and lists pipe
     * cells in travel order from the source-adjacent pipe to the destination-adjacent pipe.
     */
    public static Optional<Route> findRoute(ServerLevel level, BlockPos sourceDevice,
                                            Predicate<BlockPos> destinationTest) {
        return findRoute(level, pipesAdjacentTo(level, sourceDevice), sourceDevice, destinationTest, null);
    }

    /**
     * As {@link #findRoute(ServerLevel, BlockPos, Predicate)}, from explicit start cells. With a
     * {@code stationTest}, a station cell the search reaches (never a start cell) that passes it ends the
     * route there, with the station as the destination and the route stopping on the cell before it.
     */
    public static Optional<Route> findRoute(ServerLevel level, List<BlockPos> starts, BlockPos sourceDevice,
                                            Predicate<BlockPos> destinationTest,
                                            Predicate<BlockPos> stationTest) {
        if (starts.isEmpty()) return Optional.empty();

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Map<BlockPos, BlockPos> parent = new HashMap<>();
        Set<BlockPos> visited = new HashSet<>();
        for (BlockPos start : starts) {
            visited.add(start);
            parent.put(start, null);
            queue.add(start);
        }

        while (!queue.isEmpty()) {
            BlockPos pos = queue.poll();

            BlockPos from = parent.get(pos);
            if (stationTest != null && from != null && isStation(level.getBlockState(pos)) && stationTest.test(pos)) {
                return Optional.of(new Route(pathTo(from, parent), pos.immutable()));
            }

            // Check terminals attached to this pipe cell (each attaches through its pipe side only).
            BlockState state = level.getBlockState(pos);
            for (Direction direction : Direction.values()) {
                BlockPos neighbor = pos.relative(direction);
                if (!level.isLoaded(neighbor)) continue;
                if (isTube(level, neighbor)) continue;
                if (neighbor.equals(sourceDevice)) continue;
                if (!PneumaticTerminalBlock.attachesOn(level, neighbor, direction.getOpposite())) continue;
                if (!destinationTest.test(neighbor)) continue;
                return Optional.of(new Route(pathTo(pos, parent), neighbor.immutable()));
            }

            // Expand through pipes (unloaded neighbours are skipped; there is no exploration cap).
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

    /** The cells from a start cell to {@code end}, following the search's parent links. */
    private static List<BlockPos> pathTo(BlockPos end, Map<BlockPos, BlockPos> parent) {
        List<BlockPos> path = new ArrayList<>();
        BlockPos cursor = end;
        while (cursor != null) {
            path.add(cursor);
            cursor = parent.get(cursor);
        }
        java.util.Collections.reverse(path);
        return List.copyOf(path);
    }
}
