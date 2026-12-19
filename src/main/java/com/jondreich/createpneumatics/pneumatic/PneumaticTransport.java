package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Dispatches and animates carriers travelling through a pressurized pipe run.
 *
 * <p>A carrier is simulated as a single moving point along the pipe-cell centers of a
 * {@link PneumaticNetwork.Route}. The visible capsule is a vanilla {@link ItemEntity} holding a
 * {@link ModItems#PNEUMATIC_CARRIER} item; the actual payload lives in the {@link Journey}, which is
 * stored on the sending block entity and survives chunk unloads.
 */
public final class PneumaticTransport {
    private PneumaticTransport() {}

    /** AIR and speed checks without consuming anything. */
    public static boolean canLaunch(ServerLevel level, BlockPos sourceDevice, PneumaticNetwork.Route route) {
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        PneumaticNetwork.Network network = data.networkAdjacentTo(level, sourceDevice);
        if (network == null) return false;
        double air = data.getAir(network);
        return PneumaticMath.canAffordTrip(air, network.pipeCount(), route.blocks());
    }

    /**
     * Pay the AIR cost and create a journey. Returns empty when the source does not touch a pipe,
     * pressure is below the minimum, or the run cannot afford the trip's AIR cost.
     */
    public static Optional<Journey> launch(ServerLevel level, BlockPos sourceDevice,
                                           PneumaticNetwork.Route route, ItemStack payload) {
        if (payload.isEmpty()) return Optional.empty();
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        PneumaticNetwork.Network network = data.networkAdjacentTo(level, sourceDevice);
        if (network == null) return Optional.empty();

        double air = data.getAir(network);
        int pipeCount = network.pipeCount();
        if (!PneumaticMath.canAffordTrip(air, pipeCount, route.blocks())) return Optional.empty();
        double speed = PneumaticMath.carrierSpeed(air, pipeCount);
        if (speed <= 0) return Optional.empty();

        data.setAir(network, PneumaticMath.afterTrip(air, route.blocks()));
        Journey journey = new Journey(route, payload.copy(), speed);
        journey.ensureCarrier(level);
        return Optional.of(journey);
    }

    /** One carrier in flight. Owned (and ticked) by the sending block entity. */
    public static final class Journey {
        private final List<BlockPos> pipes;
        private final BlockPos destination;
        private ItemStack payload;
        private final double speedBlocksPerSecond;
        private double progressBlocks;
        private int carrierEntityId = -1;

        public Journey(PneumaticNetwork.Route route, ItemStack payload, double speedBlocksPerSecond) {
            this.pipes = new ArrayList<>(route.pipes());
            this.destination = route.destination().immutable();
            this.payload = payload.copy();
            this.speedBlocksPerSecond = speedBlocksPerSecond;
            this.progressBlocks = 0;
        }

        public ItemStack payload() {
            return payload;
        }

        public BlockPos destination() {
            return destination;
        }

        public List<BlockPos> pipes() {
            return pipes;
        }

        public double speedBlocksPerSecond() {
            return speedBlocksPerSecond;
        }

        public double progressBlocks() {
            return progressBlocks;
        }

        public int carrierEntityId() {
            return carrierEntityId;
        }

        /** Total blocks to cross: one per pipe cell, ending at the destination block. */
        public int totalBlocks() {
            return Math.max(1, pipes.size());
        }

        /** Current world position of this carrier. */
        public Vec3 currentPosition() {
            int count = pipes.size();
            if (count == 0) return Vec3.atCenterOf(destination);
            if (progressBlocks <= 0) return Vec3.atCenterOf(pipes.get(0));

            double segment = Math.floor(progressBlocks);
            double frac = progressBlocks - segment;
            int index = (int) segment;
            if (index >= count - 1) {
                Vec3 from = Vec3.atCenterOf(pipes.get(count - 1));
                Vec3 to = Vec3.atCenterOf(destination);
                return from.lerp(to, Math.max(0, Math.min(1, frac)));
            }
            Vec3 from = Vec3.atCenterOf(pipes.get(index));
            Vec3 to = Vec3.atCenterOf(pipes.get(index + 1));
            return from.lerp(to, Math.max(0, Math.min(1, frac)));
        }

        private void ensureCarrier(ServerLevel level) {
            Entity existing = carrierEntityId >= 0 ? level.getEntity(carrierEntityId) : null;
            if (existing instanceof ItemEntity itemEntity && !itemEntity.isRemoved()) return;

            Vec3 pos = currentPosition();
            ItemStack visual = new ItemStack(ModItems.PNEUMATIC_CARRIER.get());
            ItemEntity entity = new ItemEntity(level, pos.x, pos.y, pos.z, visual, 0, 0, 0);
            entity.setNoGravity(true);
            entity.setNeverPickUp();
            entity.setPickUpDelay(Short.MAX_VALUE);
            entity.setInvulnerable(true);
            entity.setUnlimitedLifetime();
            entity.setDeltaMovement(Vec3.ZERO);
            level.addFreshEntity(entity);
            carrierEntityId = entity.getId();
        }

        /**
         * Advance the carrier by one game tick. Returns {@code true} once the carrier has reached its
         * destination and been delivered.
         */
        public boolean tick(ServerLevel level) {
            ensureCarrier(level);
            progressBlocks += speedBlocksPerSecond / 20.0;

            Entity entity = carrierEntityId >= 0 ? level.getEntity(carrierEntityId) : null;
            if (progressBlocks >= totalBlocks()) {
                if (entity != null) entity.discard();
                deliver(level);
                return true;
            }

            if (entity != null) {
                Vec3 pos = currentPosition();
                entity.setPos(pos.x, pos.y, pos.z);
                entity.setDeltaMovement(Vec3.ZERO);
            }
            return false;
        }

        private void deliver(ServerLevel level) {
            ItemStack remaining = payload.copy();
            BlockEntity be = level.getBlockEntity(destination);
            if (be instanceof CarrierReceiver receiver) {
                if (receiver.receiveCarrier(remaining)) {
                    payload = ItemStack.EMPTY;
                    return;
                }
            }
            IItemHandler handler = level.getCapability(Capabilities.ItemHandler.BLOCK, destination, null);
            if (handler != null) {
                remaining = ItemHandlerHelper.insertItemStacked(handler, remaining, false);
            }
            if (!remaining.isEmpty()) {
                Vec3 drop = Vec3.atCenterOf(destination);
                level.addFreshEntity(new ItemEntity(level, drop.x, drop.y, drop.z, remaining));
            }
            payload = ItemStack.EMPTY;
        }

        public CompoundTag save(HolderLookup.Provider registries) {
            CompoundTag tag = new CompoundTag();
            ListTag path = new ListTag();
            for (BlockPos pos : pipes) {
                CompoundTag p = new CompoundTag();
                p.putLong("p", pos.asLong());
                path.add(p);
            }
            tag.put("Path", path);
            tag.putLong("Destination", destination.asLong());
            tag.put("Payload", payload.saveOptional(registries));
            tag.putDouble("Speed", speedBlocksPerSecond);
            tag.putDouble("Progress", progressBlocks);
            return tag;
        }

        public static Journey load(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag path = tag.getList("Path", Tag.TAG_COMPOUND);
            if (path.isEmpty()) return null;
            List<BlockPos> pipes = new ArrayList<>();
            for (int i = 0; i < path.size(); i++) {
                pipes.add(BlockPos.of(path.getCompound(i).getLong("p")));
            }
            BlockPos destination = BlockPos.of(tag.getLong("Destination"));
            ItemStack payload = ItemStack.parseOptional(registries, tag.getCompound("Payload"));
            double speed = tag.getDouble("Speed");
            Journey journey = new Journey(new PneumaticNetwork.Route(List.copyOf(pipes), destination), payload, speed);
            journey.progressBlocks = tag.getDouble("Progress");
            return journey;
        }
    }

    /** Utility for block entities: write/read a journey list into a compound tag. */
    public static ListTag saveJourneys(List<Journey> journeys, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Journey journey : journeys) list.add(journey.save(registries));
        return list;
    }

    public static List<Journey> loadJourneys(CompoundTag tag, String key, HolderLookup.Provider registries) {
        ListTag list = tag.getList(key, Tag.TAG_COMPOUND);
        List<Journey> journeys = new ArrayList<>();
        for (int i = 0; i < list.size(); i++) {
            Journey journey = Journey.load(list.getCompound(i), registries);
            if (journey != null) journeys.add(journey);
        }
        return journeys;
    }
}
