package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * Turns rotational force + air at its small intake ports into live supply for the run of the terminal it is
 * coupled onto. The sign of its speed sets the terminal's flow: positive pushes (the terminal sends), negative
 * sucks (the terminal receives). Either direction contributes its absolute RPM, capped at
 * {@link com.jondreich.createpneumatics.pneumatic.PneumaticConstants#MAX_COMPRESSOR_RPM}, to the run's supply.
 */
public class PneumaticCompressorBlockEntity extends KineticBlockEntity {
    /** Which way the compressors coupled onto one terminal drive packages. */
    public record Flow(boolean pushes, boolean sucks) {
        public static final Flow PASSIVE = new Flow(false, false);

        /** A terminal may send unless it only sucks. */
        public boolean canSend() {
            return pushes || !sucks;
        }

        /** A terminal may receive unless it only pushes. */
        public boolean canReceive() {
            return sucks || !pushes;
        }

        /** Whether a package may travel from a terminal with flow {@code source} to one with flow {@code destination}. */
        public static boolean allows(Flow source, Flow destination) {
            return source.canSend() && destination.canReceive() && (source.pushes || destination.sucks);
        }
    }

    public PneumaticCompressorBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    /** The flow set by turning compressors coupled onto the terminal at {@code terminalPos}. */
    public static Flow flowAt(BlockGetter level, BlockPos terminalPos) {
        boolean pushes = false;
        boolean sucks = false;
        for (Direction side : Direction.values()) {
            BlockPos compressorPos = terminalPos.relative(side);
            if (!(level.getBlockEntity(compressorPos) instanceof PneumaticCompressorBlockEntity compressor)) continue;
            BlockState state = compressor.getBlockState();
            if (state.getValue(PneumaticCompressorBlock.FACING) != side.getOpposite()) continue;
            if (!PneumaticCompressorBlock.isConnectedAt(level, compressorPos, state)) continue;
            float speed = compressor.getSpeed();
            if (speed > 0) pushes = true;
            else if (speed < 0) sucks = true;
        }
        return new Flow(pushes, sucks);
    }

    /**
     * Supply RPM contributed to a run by the compressors coupled onto the terminal at {@code terminalPos}.
     * Sealed compressors (all three intake faces blocked) contribute nothing, though their rotation still
     * sets flow.
     */
    public static double supplyAt(BlockGetter level, BlockPos terminalPos) {
        double supply = 0;
        for (Direction side : Direction.values()) {
            BlockPos compressorPos = terminalPos.relative(side);
            if (!(level.getBlockEntity(compressorPos) instanceof PneumaticCompressorBlockEntity compressor)) continue;
            BlockState state = compressor.getBlockState();
            if (state.getValue(PneumaticCompressorBlock.FACING) != side.getOpposite()) continue;
            if (!PneumaticCompressorBlock.isConnectedAt(level, compressorPos, state)) continue;
            if (!compressor.hasAdjacentAir(level)) continue;
            supply += PneumaticMath.compressorSupplyRpm(compressor.getSpeed());
        }
        return supply;
    }

    /** The cylinder is coupled onto a terminal face other than its door and pipe sides. */
    public boolean isConnected() {
        return level != null && PneumaticCompressorBlock.isConnectedAt(level, worldPosition, getBlockState());
    }

    /** Number of the compressor's three small intake faces with an air block directly beside them. */
    public int openIntakeFaceCount(BlockGetter level) {
        if (level == null) return 0;
        int open = 0;
        for (Direction direction : PneumaticCompressorBlock.intakeFaces(getBlockState())) {
            if (level.getBlockState(worldPosition.relative(direction)).isAir()) open++;
        }
        return open;
    }

    /** True when at least one intake face is open to air, which the compressor needs to produce supply. */
    public boolean hasAdjacentAir(BlockGetter level) {
        return openIntakeFaceCount(level) > 0;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        float speed = getSpeed();
        int openIntakes = openIntakeFaceCount(level);
        boolean hasAir = openIntakes > 0;
        int totalIntakes = PneumaticCompressorBlock.intakeFaces(getBlockState()).size();
        boolean connected = isConnected();
        boolean running = speed != 0 && hasAir && connected;
        double output = connected && hasAir ? PneumaticMath.compressorSupplyRpm(speed) : 0;
        String mode = speed > 0 ? "Pushing (terminal sends)" : speed < 0 ? "Sucking (terminal receives)" : "Stopped";

        tooltip.add(Component.literal("    Pneumatic Compressor")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Speed: %.1f RPM", speed))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Supplies: %.1f RPM to run", output))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Status: " + (running ? "Compressing" : "Idle"))
                .withStyle(running ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("     Mode: " + mode)
                .withStyle(ChatFormatting.GRAY));
        String intakeStatus = openIntakes > 0
                ? openIntakes + "/" + totalIntakes + " ports open"
                : "Blocked (0/" + totalIntakes + ")";
        tooltip.add(Component.literal("     Air intake: " + intakeStatus)
                .withStyle(hasAir ? ChatFormatting.GRAY : ChatFormatting.RED));
        tooltip.add(Component.literal("     Terminal: " + (connected ? "Connected" : "Not connected (point it at a terminal)"))
                .withStyle(connected ? ChatFormatting.GRAY : ChatFormatting.RED));

        return true;
    }
}
