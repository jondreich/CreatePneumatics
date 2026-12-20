package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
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
 * Measures the run the gauge is part of: its live supply (summed compressor RPM), tube length, packages
 * currently in the tubes, resulting air per block and congested package speed, and which way packages could
 * travel through the gauge under the one-way flow rules. Reading and travel are synced to clients, where the
 * dial's pointer slides towards the end packages travel to, further for faster packages, and eases there as
 * Create's needles do.
 */
public class PneumaticGaugeBlockEntity extends SmartBlockEntity implements IHaveGoggleInformation {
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

    /**
     * A place on the run packages can come from or go to: where it sits along the run's axis, the flow its
     * compressors set, and whether it sends, receives or both. Terminals do both; a station in the run only
     * receives, and a station whose door opens onto the run only sends.
     */
    public record Endpoint(int coordinate, Flow flow, boolean sends, boolean receives) {
        /** A terminal, which can both send and receive. */
        public Endpoint(int coordinate, Flow flow) {
            this(coordinate, flow, true, true);
        }
    }

    private int tickCounter;
    /** Summed compressor RPM supplying the run, synced to clients. */
    private double supplyRpm;
    /** Effective loaded tube length of the run in blocks, synced to clients. */
    private int tubeLength;
    /** Packages currently in the run's tubes, synced to clients. */
    private int packagesInTube;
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

    /**
     * Where the pointer settles, from -1 (fully back) to 1 (fully forward): the travel's direction scaled by
     * the package speed's share of the maximum. Centred when nothing can travel or it could go either way.
     */
    public static float dialTargetFor(Travel travel, double airPerBlock) {
        double speed = PneumaticMath.carrierSpeedForDensity(airPerBlock);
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
                if (!source.sends() || !destination.receives()) continue;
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

    /**
     * The endpoints of a run, with where each sits along {@code axis}: the terminals attached to its glass pipes
     * (each through its pipe side), the stations in it, and the stations whose doors open onto its pipes.
     */
    public static List<Endpoint> endpointsOf(ServerLevel level, PneumaticNetwork.Network network,
                                             Direction.Axis axis) {
        List<Endpoint> endpoints = new ArrayList<>();
        for (BlockPos cell : network.pipes()) {
            if (PneumaticNetwork.isStation(level.getBlockState(cell)))
                endpoints.add(new Endpoint(axis.choose(cell.getX(), cell.getY(), cell.getZ()), Flow.PASSIVE, false, true));
        }
        for (BlockPos pipe : network.pipes()) {
            if (!PneumaticNetwork.isPipe(level, pipe)) continue;
            Direction.Axis pipeAxis = level.getBlockState(pipe).getValue(RotatedPillarBlock.AXIS);
            for (Direction side : Direction.values()) {
                if (side.getAxis() != pipeAxis) continue;
                BlockPos neighbour = pipe.relative(side);
                if (!level.isLoaded(neighbour)) continue;
                BlockState station = level.getBlockState(neighbour);
                if (!PneumaticNetwork.isStation(station)) continue;
                if (station.getValue(PneumaticStationBlock.DOOR) != side.getOpposite()) continue;
                endpoints.add(new Endpoint(axis.choose(pipe.getX(), pipe.getY(), pipe.getZ()), Flow.PASSIVE, true, false));
            }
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

    public double getSupplyRpm() {
        return supplyRpm;
    }

    public int getTubeLength() {
        return tubeLength;
    }

    public int getPackagesInTube() {
        return packagesInTube;
    }

    /** Live supply divided by tube length. */
    public double getAirPerBlock() {
        return PneumaticMath.airPerBlock(supplyRpm, tubeLength);
    }

    /** Resulting instantaneous package speed for the displayed supply, tube length and packages in tube. */
    public double getCarrierSpeed() {
        return PneumaticMath.carrierSpeed(supplyRpm, tubeLength, Math.max(1, packagesInTube));
    }

    /** Sets the displayed supply, tube length and travel directly; Ponder's level is client-side and never measures. */
    public void setDisplayedRun(double supplyRpm, int tubeLength, Travel shown) {
        this.supplyRpm = Double.isFinite(supplyRpm) && supplyRpm >= 0 ? supplyRpm : 0;
        this.tubeLength = Math.max(0, tubeLength);
        this.packagesInTube = 0;
        this.travel = shown == null ? Travel.NONE : shown;
    }

    /** Sets the shown packages-in-tube count directly, for Ponder or tests. */
    public void setDisplayedPackages(int packagesInTube) {
        this.packagesInTube = Math.max(0, packagesInTube);
    }

    /** Sets the shown travel directly, for Ponder. */
    public void setDisplayedTravel(Travel shown) {
        travel = shown == null ? Travel.NONE : shown;
    }

    /** Sets the shown supply directly, for Ponder. */
    public void setDisplayedSupply(double supplyRpm) {
        this.supplyRpm = Double.isFinite(supplyRpm) && supplyRpm >= 0 ? supplyRpm : 0;
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.putDouble("Supply", supplyRpm);
        tag.putInt("TubeLength", tubeLength);
        tag.putInt("Packages", packagesInTube);
        tag.putByte("Travel", (byte) travel.ordinal());
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Supply")) setDisplayedSupply(tag.getDouble("Supply"));
        if (tag.contains("TubeLength")) tubeLength = Math.max(0, tag.getInt("TubeLength"));
        if (tag.contains("Packages")) packagesInTube = Math.max(0, tag.getInt("Packages"));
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
        if (++tickCounter < PneumaticConstants.RUN_MEASURE_INTERVAL_TICKS) return;
        tickCounter = 0;

        double measuredSupply = 0;
        int measuredLength = 0;
        int measuredPackages = 0;
        Travel measuredTravel = Travel.NONE;
        PneumaticNetwork.Network network = PneumaticNetwork.scan(serverLevel, worldPosition);
        if (network != null) {
            measuredLength = network.pipeCount();
            measuredSupply = PneumaticNetwork.supplyRpm(serverLevel, network);
            measuredPackages = PneumaticNetwork.packagesInTube(serverLevel, network);
            Direction.Axis axis = getBlockState().getValue(RotatedPillarBlock.AXIS);
            measuredTravel = travelThrough(endpointsOf(serverLevel, network, axis),
                    axis.choose(worldPosition.getX(), worldPosition.getY(), worldPosition.getZ()));
        }

        boolean changed = Math.abs(supplyRpm - measuredSupply) > 1.0e-3
                || tubeLength != measuredLength
                || packagesInTube != measuredPackages
                || travel != measuredTravel;
        if (changed) {
            supplyRpm = measuredSupply;
            tubeLength = measuredLength;
            packagesInTube = measuredPackages;
            travel = measuredTravel;
            sendData();
        }
    }

    /**
     * Eases the pointer towards its target, as Create's gauge needles do. It trembles at full speed, and around
     * the centre mark when packages could cross both ways under pressure.
     */
    private void animatePointer() {
        prevDialState = dialState;
        float target = dialTargetFor(travel, getAirPerBlock());
        dialState += (target - dialState) * .125f;
        boolean flowing = getCarrierSpeed() > 0;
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
        tooltip.add(Component.literal("    Pneumatic Gauge").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Supply: %.1f RPM", supplyRpm))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Tube length: " + tubeLength + " blocks")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Air per block: %.1f", getAirPerBlock()))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Packages in tube: " + packagesInTube)
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Speed: %.1f blocks/s", getCarrierSpeed()))
                .withStyle(ChatFormatting.GRAY));
        String travelLine = travel == Travel.NONE || getCarrierSpeed() <= 0
                ? "     Travel: no traffic"
                : "     Travel: " + travelDescription();
        tooltip.add(Component.literal(travelLine).withStyle(ChatFormatting.GRAY));
        return true;
    }
}
