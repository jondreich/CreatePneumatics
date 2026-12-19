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
import java.util.Map;

/**
 * Per-level persistent pressure storage. Each connected pipe run ({@link PneumaticNetwork.Network})
 * is represented by one AIR scalar keyed by the run's canonical anchor (its lowest pipe position).
 * There is deliberately no counter per pipe cell.
 */
public class PneumaticNetworkData extends SavedData {
    private static final String DATA_NAME = CreatePneumatics.MODID + "_pneumatic_networks";

    private final Map<BlockPos, Double> airByAnchor = new HashMap<>();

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
            data.airByAnchor.put(anchor, air);
        }
        return data;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Map.Entry<BlockPos, Double> entry : airByAnchor.entrySet()) {
            CompoundTag e = new CompoundTag();
            e.putInt("x", entry.getKey().getX());
            e.putInt("y", entry.getKey().getY());
            e.putInt("z", entry.getKey().getZ());
            e.putDouble("air", entry.getValue());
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
        double air = airByAnchor.getOrDefault(network.anchor(), 0.0);
        if (!Double.isFinite(air) || air < 0) return 0;
        return Math.min(capacity, air);
    }

    public void setAir(PneumaticNetwork.Network network, double air) {
        if (!Double.isFinite(air)) {
            air = air > 0 ? Double.POSITIVE_INFINITY : 0;
        }
        double clamped = Math.max(0, Math.min(PneumaticMath.capacity(network.pipeCount()), air));
        double previous = airByAnchor.getOrDefault(network.anchor(), 0.0);
        if (Math.abs(previous - clamped) > 1.0e-9) {
            airByAnchor.put(network.anchor(), clamped);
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
}
