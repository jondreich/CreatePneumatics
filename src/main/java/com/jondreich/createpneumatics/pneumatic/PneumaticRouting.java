package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * Picks where a package goes when it is sent into a run. The first station on the way whose filter matches it
 * takes it; otherwise it goes to the nearest terminal the one-way flow allows. A station holding a package does
 * not change the route: packages travel anyway and queue in the pipe short of it until it has dropped its
 * package (see {@link PneumaticTransport}).
 *
 * <p>A pushing sender can send to a station with no terminal beyond it. A sender that is not pushing only
 * moves packages towards a sucking terminal, so only stations on the way there can take them.
 */
public final class PneumaticRouting {
    private PneumaticRouting() {}

    /**
     * The route for {@code box} from {@code sourceDevice}, entering the run through {@code starts}, or empty
     * when nothing on the run can take it now.
     */
    public static Optional<PneumaticNetwork.Route> route(ServerLevel level, BlockPos sourceDevice,
                                                         List<BlockPos> starts, Flow sourceFlow, ItemStack box) {
        if (!sourceFlow.canSend()) return Optional.empty();

        if (sourceFlow.pushes()) {
            Optional<PneumaticNetwork.Route> toStation = PneumaticNetwork.findRoute(level, starts, sourceDevice,
                    pos -> false, pos -> wants(level, pos, box));
            if (toStation.isPresent()) return toStation;
        }

        Optional<PneumaticNetwork.Route> toTerminal = PneumaticNetwork.findRoute(level, starts, sourceDevice,
                pos -> !pos.equals(sourceDevice)
                        && level.isLoaded(pos)
                        && level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity
                        && Flow.allows(sourceFlow, PneumaticCompressorBlockEntity.flowAt(level, pos)),
                null);
        if (toTerminal.isEmpty()) return toTerminal;

        // A matching station on the way to that terminal takes the package before it gets there.
        List<BlockPos> cells = toTerminal.get().pipes();
        for (int i = 1; i < cells.size(); i++) {
            PneumaticStationBlockEntity station = stationAt(level, cells.get(i));
            if (station != null && station.matches(box))
                return Optional.of(new PneumaticNetwork.Route(List.copyOf(cells.subList(0, i)), cells.get(i)));
        }
        return toTerminal;
    }

    private static boolean wants(ServerLevel level, BlockPos pos, ItemStack box) {
        PneumaticStationBlockEntity station = stationAt(level, pos);
        return station != null && station.matches(box);
    }

    private static PneumaticStationBlockEntity stationAt(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PneumaticStationBlockEntity station
                ? station : null;
    }
}
