package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Keeps a package in flight going the way the air in its run goes now. Compressors can change direction while
 * packages are in the pipe, so a journey checks from time to time which way the one-way flow rules let it move
 * from where it is: on, back the other way, or nowhere.
 *
 * <p>The rules are the gauge's: a package can move towards one end of a run at a point when some endpoint
 * behind that point may send to some endpoint ahead of it. Endpoints are the terminals attached to the run's
 * glass pipes, the stations in it (they receive), and stations whose doors open onto it (they send). Each sits
 * at its own block's position along the run, so terminals at the ends lie just beyond the pipes.
 */
public final class PneumaticHeading {
    private PneumaticHeading() {}

    /** What a package should do now. */
    public sealed interface Decision permits KeepGoing, Stop, TurnAround {}

    /** Its way is still open. */
    public record KeepGoing() implements Decision {}

    /** Neither way is open; it waits where it is. */
    public record Stop() implements Decision {}

    /** Only the other way is open: travel {@code route} from {@code progress} blocks along it. */
    public record TurnAround(PneumaticNetwork.Route route, double progress) implements Decision {}

    private static final Decision KEEP_GOING = new KeepGoing();
    private static final Decision STOP = new Stop();
    /** Furthest a turned-around package searches back along its run for somewhere to go. */
    private static final int MAX_CELLS = 4096;
    private static final double EPSILON = 1e-6;

    private record Endpoint(BlockPos pos, double coordinate, Flow flow, boolean sends, boolean receives,
                            boolean station) {}

    /**
     * Which way a package at {@code position}, travelling along {@code pipes} to {@code destination}, should go
     * now. {@code box} is the package, for the filters of stations it could turn back to.
     */
    public static Decision decide(ServerLevel level, List<BlockPos> pipes, BlockPos destination, Vec3 position,
                                  ItemStack box) {
        if (pipes.isEmpty()) return KEEP_GOING;
        BlockPos cell = BlockPos.containing(position);
        if (!level.isLoaded(cell)) return KEEP_GOING;
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, nearestTube(level, cell, pipes));
        if (network == null) return KEEP_GOING;
        Direction.Axis axis = axisOf(level, network);
        if (axis == null) return KEEP_GOING;

        // Which way along the run the package is going. A route that only crosses the run, between two
        // terminals on the sides of one pipe, has no way along it to reverse.
        Vec3 heading = Vec3.atCenterOf(destination).subtract(Vec3.atCenterOf(pipes.get(0)));
        double along = axis.choose(heading.x, heading.y, heading.z);
        if (Math.abs(along) < 0.5) return KEEP_GOING;
        int sign = along > 0 ? 1 : -1;

        List<Endpoint> endpoints = endpointsOf(level, network, axis);
        double here = axis.choose(position.x, position.y, position.z) - 0.5;
        if (canMove(endpoints, here, sign)) return KEEP_GOING;
        if (!canMove(endpoints, here, -sign)) return STOP;

        TurnAround back = routeBack(level, endpoints, axis, -sign, position, here, box);
        return back != null ? back : STOP;
    }

    /**
     * Whether something behind {@code here} (going {@code sign}) may send to something ahead of it. A terminal
     * on the side of the package's own cell counts as both, so a package leaving or entering one keeps going.
     */
    private static boolean canMove(List<Endpoint> endpoints, double here, int sign) {
        for (Endpoint source : endpoints) {
            if ((here - source.coordinate()) * sign < -EPSILON) continue;
            for (Endpoint destination : endpoints) {
                if ((destination.coordinate() - here) * sign < -EPSILON) continue;
                if (allows(source, destination)) return true;
            }
        }
        return false;
    }

    private static boolean allows(Endpoint source, Endpoint destination) {
        return source != destination && source.sends() && destination.receives()
                && Flow.allows(source.flow(), destination.flow());
    }

    /**
     * The route back the way the package came, travelling {@code sign} along {@code axis}: to the nearest
     * matching station or terminal behind it that air can now carry it to. Null when there is none.
     */
    private static TurnAround routeBack(ServerLevel level, List<Endpoint> endpoints, Direction.Axis axis, int sign,
                                        Vec3 position, double here, ItemStack box) {
        List<Endpoint> behind = new ArrayList<>();
        for (Endpoint endpoint : endpoints) {
            if ((endpoint.coordinate() - here) * sign > -EPSILON && endpoint.receives()) behind.add(endpoint);
        }
        behind.sort(Comparator.comparingDouble(endpoint -> Math.abs(endpoint.coordinate() - here)));

        for (Endpoint target : behind) {
            if (!reachable(level, endpoints, target, here, sign, box)) continue;
            TurnAround route = walk(level, target, axis, sign, position, here);
            if (route != null) return route;
        }
        return null;
    }

    /** Whether air going {@code sign} from {@code here} would carry the package into {@code target}. */
    private static boolean reachable(ServerLevel level, List<Endpoint> endpoints, Endpoint target, double here,
                                     int sign, ItemStack box) {
        if (target.station()) {
            if (!(level.getBlockEntity(target.pos()) instanceof PneumaticStationBlockEntity station)
                    || !station.matches(box)) return false;
            // A station takes a package that air is carrying past it.
            for (Endpoint source : endpoints) {
                if ((here - source.coordinate()) * sign < -EPSILON) continue;
                for (Endpoint destination : endpoints) {
                    if ((destination.coordinate() - target.coordinate()) * sign < -EPSILON) continue;
                    if (allows(source, destination)) return true;
                }
            }
            return false;
        }
        for (Endpoint source : endpoints) {
            if ((here - source.coordinate()) * sign > -EPSILON && allows(source, target)) return true;
        }
        return false;
    }

    /**
     * Walks the run from the package towards {@code target}, building the route there. The route starts on the
     * cell the package is leaving, so it carries on from where it is without a jump.
     */
    private static TurnAround walk(ServerLevel level, Endpoint target, Direction.Axis axis, int sign,
                                   Vec3 position, double here) {
        Direction step = Direction.fromAxisAndDirection(axis,
                sign > 0 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE);
        double startCoordinate = sign > 0 ? Math.floor(here + 1e-6) : Math.ceil(here - 1e-6);
        BlockPos start = withCoordinate(BlockPos.containing(position), axis, (int) startCoordinate);
        double progress = Math.abs(here - startCoordinate);
        if (!PneumaticNetwork.isTube(level, start)) {
            // Between the last pipe and a terminal: start again from the last pipe.
            start = start.relative(step);
            progress = 0;
            if (!PneumaticNetwork.isTube(level, start)) return null;
        }

        List<BlockPos> cells = new ArrayList<>();
        BlockPos cursor = start;
        for (int i = 0; i < MAX_CELLS; i++) {
            if (!level.isLoaded(cursor) || !PneumaticNetwork.isTube(level, cursor)) return null;
            if (target.station() && cursor.equals(target.pos())) {
                if (cells.isEmpty()) return null;
                return new TurnAround(new PneumaticNetwork.Route(List.copyOf(cells), target.pos()), progress);
            }
            cells.add(cursor.immutable());
            if (!target.station()) {
                for (Direction side : Direction.values()) {
                    if (!cursor.relative(side).equals(target.pos())) continue;
                    if (PneumaticTerminalBlock.attachesOn(level, target.pos(), side.getOpposite()))
                        return new TurnAround(new PneumaticNetwork.Route(List.copyOf(cells), target.pos()), progress);
                }
            }
            cursor = cursor.relative(step);
        }
        return null;
    }

    private static BlockPos withCoordinate(BlockPos pos, Direction.Axis axis, int coordinate) {
        return switch (axis) {
            case X -> new BlockPos(coordinate, pos.getY(), pos.getZ());
            case Y -> new BlockPos(pos.getX(), coordinate, pos.getZ());
            case Z -> new BlockPos(pos.getX(), pos.getY(), coordinate);
        };
    }

    /** The tube cell the package is in, or the nearest of its route's cells if it is just outside one. */
    private static BlockPos nearestTube(ServerLevel level, BlockPos cell, List<BlockPos> pipes) {
        if (PneumaticNetwork.isTube(level, cell)) return cell;
        BlockPos best = pipes.get(0);
        for (BlockPos pipe : pipes) {
            if (pipe.distSqr(cell) < best.distSqr(cell)) best = pipe;
        }
        return best;
    }

    /** The axis the run's pipes lie along. */
    private static Direction.Axis axisOf(ServerLevel level, PneumaticNetwork.Network network) {
        for (BlockPos cell : network.pipes()) {
            BlockState state = level.getBlockState(cell);
            if (state.hasProperty(RotatedPillarBlock.AXIS)) return state.getValue(RotatedPillarBlock.AXIS);
        }
        return null;
    }

    /** Every endpoint of {@code network}, each placed at its own block's position along the run's axis. */
    private static List<Endpoint> endpointsOf(ServerLevel level, PneumaticNetwork.Network network,
                                              Direction.Axis axis) {
        List<Endpoint> endpoints = new ArrayList<>();

        for (BlockPos cell : network.pipes()) {
            if (PneumaticNetwork.isStation(level.getBlockState(cell)))
                endpoints.add(new Endpoint(cell, coordinate(cell, axis), Flow.PASSIVE, false, true, true));
        }
        for (BlockPos pipe : network.pipes()) {
            if (!PneumaticNetwork.isPipe(level, pipe)) continue;
            for (Direction side : Direction.values()) {
                BlockPos neighbour = pipe.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                BlockState neighbourState = level.getBlockState(neighbour);
                if (side.getAxis() == axis && PneumaticNetwork.isStation(neighbourState)
                        && neighbourState.getValue(PneumaticStationBlock.DOOR) == side.getOpposite()) {
                    endpoints.add(new Endpoint(neighbour, coordinate(neighbour, axis), Flow.PASSIVE, true, false, false));
                    continue;
                }
                if (!PneumaticTerminalBlock.attachesOn(level, neighbour, side.getOpposite())) continue;
                Flow flow = PneumaticCompressorBlockEntity.flowAt(level, neighbour);
                endpoints.add(new Endpoint(neighbour.immutable(), coordinate(neighbour, axis), flow,
                        flow.canSend(), flow.canReceive(), false));
            }
        }
        return endpoints;
    }

    private static double coordinate(BlockPos pos, Direction.Axis axis) {
        return axis.choose(pos.getX(), pos.getY(), pos.getZ());
    }
}
