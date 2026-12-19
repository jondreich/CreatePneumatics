package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/** Reads the adjacent pipe run's pressure density and updates the gauge's {@code power} state. */
public class PneumaticGaugeBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    // Thresholds derived from the tunable pressure range: 2 = minimum launchable pressure,
    // 3 = halfway from minimum to maximum, 4 = top quarter of the pressure range.
    private static final double PRESSURE_SPAN =
            PneumaticConstants.MAX_AIR_PER_PIPE - PneumaticConstants.MIN_AIR_PER_PIPE;
    private static final double MIN_PRESSURE = PneumaticConstants.MIN_AIR_PER_PIPE;
    private static final double GOOD_PRESSURE = MIN_PRESSURE + PRESSURE_SPAN / 2.0;
    private static final double MAX_PRESSURE = MIN_PRESSURE + PRESSURE_SPAN * 0.75;

    private int tickCounter;
    /** Last measured pressure in AIR per pipe, quantized to 0.1 and synced to clients for goggles. */
    private double pressureDensity;

    public PneumaticGaugeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    /** Maps pressure density (AIR per pipe) to the gauge's 0..4 power state. */
    public static int powerForDensity(double density) {
        if (!Double.isFinite(density) || density <= 0) return 0;
        if (density < MIN_PRESSURE) return 1;
        if (density < GOOD_PRESSURE) return 2;
        if (density < MAX_PRESSURE) return 3;
        return 4;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Pressure", pressureDensity);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Pressure")) {
            double stored = tag.getDouble("Pressure");
            pressureDensity = Double.isFinite(stored) && stored >= 0 ? stored : 0;
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (++tickCounter < 5) return;
        tickCounter = 0;

        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticGaugeBlock)) return;

        Direction facing = state.getValue(PneumaticGaugeBlock.FACING);
        BlockPos pipePos = worldPosition.relative(facing);
        double density = 0;
        // Avoid loading unloaded chunks when the pipe side is not currently available.
        if (serverLevel.isLoaded(pipePos) && PneumaticNetwork.isPipe(serverLevel, pipePos)) {
            PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
            PneumaticNetwork.Network network = data.networkAt(serverLevel, pipePos);
            if (network != null) {
                density = PneumaticMath.airPerPipe(data.getAir(network), network.pipeCount());
            }
        }

        int power = powerForDensity(density);
        if (state.getValue(PneumaticGaugeBlock.POWER) != power) {
            serverLevel.setBlockAndUpdate(worldPosition, state.setValue(PneumaticGaugeBlock.POWER, power));
        }

        // Only resend block entity data when the displayed (1 decimal) pressure actually changes.
        double quantized = Math.round(density * 10.0) / 10.0;
        if (Math.abs(pressureDensity - quantized) > 1.0e-6) {
            pressureDensity = quantized;
            sendData();
        }
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        int power = getBlockState().getValue(PneumaticGaugeBlock.POWER);
        String status;
        ChatFormatting statusColor;
        switch (power) {
            case 0 -> {
                status = "No pressure";
                statusColor = ChatFormatting.DARK_GRAY;
            }
            case 1 -> {
                status = "Below minimum";
                statusColor = ChatFormatting.RED;
            }
            case 2 -> {
                status = "Low";
                statusColor = ChatFormatting.YELLOW;
            }
            case 3 -> {
                status = "Good";
                statusColor = ChatFormatting.GREEN;
            }
            default -> {
                status = "Maximum";
                statusColor = ChatFormatting.GOLD;
            }
        }

        tooltip.add(Component.literal("Pneumatic Gauge").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "  Pressure: %.1f AIR/pipe", pressureDensity))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("  Status: " + status).withStyle(statusColor));
        double carrierSpeed = PneumaticMath.carrierSpeedForDensity(pressureDensity);
        tooltip.add(Component.literal(String.format(Locale.ROOT, "  Carrier speed: %.1f blocks/s", carrierSpeed))
                .withStyle(ChatFormatting.GRAY));
        return true;
    }
}
