package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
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
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Measures the run the gauge is part of: its pressure density (AIR per pipe), and which way packages could
 * travel through the gauge under the one-way flow rules. Both are synced to clients, where the dial's pointer
 * slides towards the end packages travel to, further for faster carriers, and eases there as Create's needles do.
 */
public class PneumaticGaugeBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
    // Status thresholds derived from the tunable pressure range: 2 = minimum launchable pressure,
    // 3 = halfway from minimum to maximum, 4 = top quarter of the pressure range.
    private static final double PRESSURE_SPAN =
            PneumaticConstants.MAX_AIR_PER_PIPE - PneumaticConstants.MIN_AIR_PER_PIPE;
    private static final double MIN_PRESSURE = PneumaticConstants.MIN_AIR_PER_PIPE;
    private static final double GOOD_PRESSURE = MIN_PRESSURE + PRESSURE_SPAN / 2.0;
    private static final double MAX_PRESSURE = MIN_PRESSURE + PRESSURE_SPAN * 0.75;

    /** Which way packages could travel through the gauge, along its axis. */
    public enum Travel {
        /** No terminal on one side can send to a terminal on the other. */
        NONE,
        /** From terminals at lower coordinates towards higher ones, along the positive axis. */
        FORWARD,
        /** From terminals at higher coordinates towards lower ones. */
        BACK,
        /** Packages could cross the gauge either way. */
        BOTH;

        /** Which way the pointer slides for this travel: +1 forward, -1 back, 0 otherwise. */
        public int sign() {
            return this == FORWARD ? 1 : this == BACK ? -1 : 0;
        }
    }

    /** A terminal on the run: where it attaches along the run's axis and the flow its compressors set. */
    public record Endpoint(int coordinate, Flow flow) {}

    private int tickCounter;
    /** Last measured pressure in AIR per pipe, quantized to 0.1 and synced to clients. */
    private double pressureDensity;
    /** Last measured travel through the gauge, synced to clients. */
    private Travel travel = Travel.NONE;

    /** Client-side pointer position, -1 (fully back) to 1 (fully forward), and its value last tick. */
    public float dialState;
    public float prevDialState;

    public PneumaticGaugeBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    /** Maps pressure density (AIR per pipe) to a status from 0 (empty) to 4 (maximum). */
    public static int statusForDensity(double density) {
        if (!Double.isFinite(density) || density <= 0) return 0;
        if (density < MIN_PRESSURE) return 1;
        if (density < GOOD_PRESSURE) return 2;
        if (density < MAX_PRESSURE) return 3;
        return 4;
    }

    /**
     * Where the pointer settles, from -1 (fully back) to 1 (fully forward): the travel's direction scaled by
     * the carrier speed's share of the maximum. Centred when nothing can travel or it could go either way.
     */
    public static float dialTargetFor(Travel travel, double density) {
        double speed = PneumaticMath.carrierSpeedForDensity(density);
        return (float) (travel.sign() * Mth.clamp(speed / PneumaticConstants.MAX_CARRIER_SPEED, 0, 1));
    }

    /**
     * Which way packages could cross a gauge at {@code gaugeCoordinate}: forward when a terminal below it could
     * send to one above it under the one-way rules, back for the reverse. Terminals level with the gauge are
     * never crossed.
     */
    public static Travel travelThrough(List<Endpoint> endpoints, int gaugeCoordinate) {
        boolean forward = false;
        boolean back = false;
        for (Endpoint source : endpoints) {
            for (Endpoint destination : endpoints) {
                if (!Flow.allows(source.flow(), destination.flow())) continue;
                if (source.coordinate() < gaugeCoordinate && destination.coordinate() > gaugeCoordinate)
                    forward = true;
                if (source.coordinate() > gaugeCoordinate && destination.coordinate() < gaugeCoordinate)
                    back = true;
            }
        }
        if (forward && back) return Travel.BOTH;
        if (forward) return Travel.FORWARD;
        return back ? Travel.BACK : Travel.NONE;
    }

    /** The terminals attached to a run's glass pipes (each through its pipe side), with where each attaches along {@code axis}. */
    public static List<Endpoint> endpointsOf(ServerLevel level, PneumaticNetwork.Network network,
                                             Direction.Axis axis) {
        List<Endpoint> endpoints = new ArrayList<>();
        for (BlockPos pipe : network.pipes()) {
            if (!PneumaticNetwork.isPipe(level, pipe)) continue;
            for (Direction side : Direction.values()) {
                BlockPos neighbour = pipe.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                if (!PneumaticTerminalBlock.attachesOn(level, neighbour, side.getOpposite())) continue;
                endpoints.add(new Endpoint(axis.choose(pipe.getX(), pipe.getY(), pipe.getZ()),
                        PneumaticCompressorBlockEntity.flowAt(level, neighbour)));
            }
        }
        return endpoints;
    }

    public Travel getTravel() {
        return travel;
    }

    public double getPressureDensity() {
        return pressureDensity;
    }

    public int getStatus() {
        return statusForDensity(pressureDensity);
    }

    /** Sets the shown pressure directly. Ponder's level is client-side and never measures. */
    public void setDisplayedPressure(double density) {
        pressureDensity = Double.isFinite(density) && density >= 0 ? density : 0;
    }

    /** Sets the shown travel directly, for Ponder. */
    public void setDisplayedTravel(Travel shown) {
        travel = shown == null ? Travel.NONE : shown;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Pressure", pressureDensity);
        tag.putByte("Travel", (byte) travel.ordinal());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Pressure"))
            setDisplayedPressure(tag.getDouble("Pressure"));
        int ordinal = tag.getByte("Travel");
        setDisplayedTravel(ordinal >= 0 && ordinal < Travel.values().length ? Travel.values()[ordinal] : Travel.NONE);
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;
        if (level.isClientSide) {
            animatePointer();
            return;
        }
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (++tickCounter < 5) return;
        tickCounter = 0;

        double density = 0;
        Travel measured = Travel.NONE;
        PneumaticNetworkData data = PneumaticNetworkData.get(serverLevel);
        PneumaticNetwork.Network network = data.networkAt(serverLevel, worldPosition);
        if (network != null) {
            density = PneumaticMath.airPerPipe(data.getAir(network), network.pipeCount());
            Direction.Axis axis = getBlockState().getValue(RotatedPillarBlock.AXIS);
            measured = travelThrough(endpointsOf(serverLevel, network, axis),
                    axis.choose(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()));
        }

        // Only resend block entity data when the displayed (1 decimal) pressure or the travel changes.
        double quantized = Math.round(density * 10.0) / 10.0;
        if (Math.abs(pressureDensity - quantized) > 1.0e-6 || measured != travel) {
            pressureDensity = quantized;
            travel = measured;
            sendData();
        }
    }

    /**
     * Eases the pointer towards its target, as Create's gauge needles do. It trembles at full speed, and around
     * the centre mark when packages could cross both ways under pressure.
     */
    private void animatePointer() {
        prevDialState = dialState;
        float target = dialTargetFor(travel, pressureDensity);
        dialState += (target - dialState) * .125f;
        boolean flowing = PneumaticMath.carrierSpeedForDensity(pressureDensity) > 0;
        boolean tremble = Math.abs(target) >= 1 || travel == Travel.BOTH && flowing;
        if (tremble && level.random.nextFloat() < 1 / 2f)
            dialState += (level.random.nextFloat() - .5f) * .04f;
    }

    /** The direction packages travel for a travel through this gauge, as the goggles name it. */
    private String travelDescription() {
        Direction.Axis axis = getBlockState().getValue(RotatedPillarBlock.AXIS);
        return switch (travel) {
            case FORWARD -> "towards " + describe(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE));
            case BACK -> "towards " + describe(Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE));
            case BOTH -> "both ways";
            case NONE -> "no traffic";
        };
    }

    private static String describe(Direction direction) {
        String name = direction.getSerializedName();
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        String status;
        ChatFormatting statusColor;
        switch (getStatus()) {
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

        tooltip.add(Component.literal("    Pneumatic Gauge").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Pressure: %.1f AIR/pipe", pressureDensity))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Status: " + status).withStyle(statusColor));
        double carrierSpeed = PneumaticMath.carrierSpeedForDensity(pressureDensity);
        String travelLine = travel == Travel.NONE
                ? "     Travel: no traffic"
                : String.format(Locale.ROOT, "     Travel: %.1f blocks/s %s", carrierSpeed, travelDescription());
        tooltip.add(Component.literal(travelLine).withStyle(ChatFormatting.GRAY));
        return true;
    }
}
