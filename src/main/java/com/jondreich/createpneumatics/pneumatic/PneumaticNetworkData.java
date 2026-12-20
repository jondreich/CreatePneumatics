package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.CreatePneumatics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * Per-level persistent pressure storage. Each connected pipe run ({@link PneumaticNetwork.Network})
 * is represented by one AIR scalar keyed by the run's canonical anchor (its lowest pipe position).
 * There is deliberately no counter per pipe cell.
 *
 * <p>Compressors {@link #drive drive} a run every tick towards the pressure their RPM sets; once a
 * tick, {@link #tick} bleeds any air above that target (all of it when nothing drives the run).
 */
public class PneumaticNetworkData extends SavedData {
    private static final String DATA_NAME = CreatePneumatics.MODID + "_pneumatic_networks";

    /** One run's stored air, its size when last seen, and the target its compressors set this tick. */
    private static final class Run {
        double air;
        int pipes;
        double target;
        long drivenAt = Long.MIN_VALUE;
    }

    private final Map<BlockPos, Run> runs = new HashMap<>();

    public static PneumaticNetworkData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(PneumaticNetworkData::new, PneumaticNetworkData::load),
                DATA_NAME);
    }

    private static PneumaticNetworkData load(CompoundTag tag, HolderLookup.Provider registries) {
        PneumaticNetworkData data = new PneumaticNetworkData();
        ListTag list = tag.getList("networks", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag entry = list.getCompound(i);
            BlockPos anchor = new BlockPos(entry.getInt("x"), entry.getInt("y"), entry.getInt("z"));
            double air = entry.getDouble("air");
            if (!Double.isFinite(air) || air < 0) air = 0;
            Run run = new Run();
            run.air = air;
            run.pipes = Math.max(0, entry.getInt("pipes"));
            data.runs.put(anchor, run);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Run> entry : runs.entrySet()) {
            CompoundTag e = new CompoundTag();
            e.putInt("x", entry.getKey().getX());
            e.putInt("y", entry.getKey().getY());
            e.putInt("z", entry.getKey().getZ());
            e.putDouble("air", entry.getValue().air);
            e.putInt("pipes", entry.getValue().pipes);
            list.add(e);
        }
        tag.put("networks", list);
        return tag;
    }

    /** Find the connected network containing {@code pipePos}, or null if it is not a pipe. */
    public PneumaticNetwork.Network networkAt(ServerLevel level, BlockPos pipePos) {
        // Always scan so topology changes mid-tick (pipe placement/removal) are reflected immediately.
        return PneumaticNetwork.scan(level, pipePos);
    }

    /** Network adjacent to a device, or null when the device touches no brass pipe. */
    public PneumaticNetwork.Network networkAdjacentTo(ServerLevel level, BlockPos devicePos) {
        for (BlockPos pipe : PneumaticNetwork.pipesAdjacentTo(level, devicePos)) {
            PneumaticNetwork.Network network = networkAt(level, pipe);
            if (network != null) return network;
        }
        return null;
    }

    public double getAir(PneumaticNetwork.Network network) {
        double capacity = PneumaticMath.capacity(network.pipeCount());
        Run run = runs.get(network.anchor());
        if (run == null || !Double.isFinite(run.air) || run.air < 0) return 0;
        return Math.min(capacity, run.air);
    }

    public void setAir(PneumaticNetwork.Network network, double air) {
        if (!Double.isFinite(air)) {
            air = air > 0 ? Double.POSITIVE_INFINITY : 0;
        }
        double clamped = Math.max(0, Math.min(PneumaticMath.capacity(network.pipeCount()), air));
        Run run = runs.computeIfAbsent(network.anchor(), anchor -> new Run());
        run.pipes = network.pipeCount();
        if (Math.abs(run.air - clamped) > 1.0e-9) {
            run.air = clamped;
            setDirty();
        }
    }

    public void addAir(PneumaticNetwork.Network network, double delta) {
        setAir(network, getAir(network) + delta);
    }

    public boolean consume(PneumaticNetwork.Network network, double amount) {
        double air = getAir(network);
        if (air < amount) return false;
        setAir(network, air - amount);
        return true;
    }

    /**
     * One compressor's tick on a run: add {@code gain} AIR, but never past {@code targetAir}. Compressors
     * driving the same run add up their gains and hold it at the highest of their targets.
     */
    public void drive(PneumaticNetwork.Network network, long gameTime, double targetAir, double gain) {
        double air = getAir(network);
        if (air < targetAir) setAir(network, Math.min(targetAir, air + gain));
        Run run = runs.computeIfAbsent(network.anchor(), anchor -> new Run());
        run.pipes = network.pipeCount();
        run.target = run.drivenAt == gameTime ? Math.max(run.target, targetAir) : targetAir;
        run.drivenAt = gameTime;
    }

    /** Bleed each run towards the target its compressors set in the last tick, or towards empty. */
    public void tick(long gameTime) {
        boolean changed = false;
        Iterator<Run> iterator = runs.values().iterator();
        while (iterator.hasNext()) {
            Run run = iterator.next();
            double target = run.drivenAt >= gameTime - 1 ? run.target : 0;
            double bled = PneumaticMath.bleedTick(run.air, run.pipes, target, 1);
            if (bled == run.air) continue;
            run.air = bled;
            changed = true;
            if (bled <= 0 && run.drivenAt < gameTime - 1) iterator.remove();
        }
        if (changed) setDirty();
    }
}
