package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;

/**
 * Turns rotational force + adjacent air into AIR pressure in the run of the terminal it is coupled onto.
 * The sign of its speed sets the terminal's flow: positive pushes (the terminal sends), negative sucks
 * (the terminal receives).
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

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (getSpeed() == 0) return;
        if (!hasAdjacentAir(serverLevel)) return;

        Direction facing = getBlockState().getValue(PneumaticCompressorBlock.FACING);
        BlockPos terminalPos = worldPosition.relative(facing);
        if (!serverLevel.isLoaded(terminalPos) || !isConnected()) return;

        PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
        PneumaticNetwork.Network network = data.networkAdjacentTo(serverLevel, terminalPos);
        if (network == null) return;

        double power = PneumaticMath.compressorPowerFraction(getSpeed());
        double gain = PneumaticMath.fillPerSecond(network.pipeCount(), power) / 20.0;
        data.drive(network, serverLevel.getGameTime(), PneumaticMath.targetAir(network.pipeCount(), power), gain);
    }

    /** The cylinder is coupled onto a terminal face other than its door and pipe sides. */
    public boolean isConnected() {
        return level != null && PneumaticCompressorBlock.isConnectedAt(level, worldPosition, getBlockState());
    }

    public boolean hasAdjacentAir(LevelReader level) {
        if (level == null) return false;
        for (Direction direction : Direction.values()) {
            if (level.getBlockState(worldPosition.relative(direction)).isAir()) return true;
        }
        return false;
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);

        float speed = getSpeed();
        boolean hasAir = hasAdjacentAir(level);
        boolean connected = isConnected();
        boolean running = speed != 0 && hasAir && connected;
        String mode = speed > 0 ? "Pushing (terminal sends)" : speed < 0 ? "Sucking (terminal receives)" : "Stopped";

        tooltip.add(Component.literal("    Pneumatic Compressor")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("     Speed: " + String.format("%.1f RPM", speed))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Status: " + (running ? "Compressing" : "Idle"))
                .withStyle(running ? ChatFormatting.GREEN : ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("     Mode: " + mode)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Air intake: " + (hasAir ? "OK" : "Blocked"))
                .withStyle(hasAir ? ChatFormatting.GRAY : ChatFormatting.RED));
        tooltip.add(Component.literal("     Terminal: " + (connected ? "Connected" : "Not connected (point it at a terminal)"))
                .withStyle(connected ? ChatFormatting.GRAY : ChatFormatting.RED));

        return true;
    }
}
