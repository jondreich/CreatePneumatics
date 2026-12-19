package com.jondreich.createpneumatics.pneumatic;

import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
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
import java.util.UUID;

/**
 * Dispatches and animates Create packages travelling through a pressurized pipe run.
 *
 * <p>A journey is simulated as a single moving point along the pipe-cell centers of a
 * {@link PneumaticNetwork.Route}. The visible carrier is a Create {@link PackageEntity} spawned from
 * the outbound {@link PackageItem} stack; the journey itself is authoritative for the payload,
 * destination and progress and is stored on the sending block entity so it survives chunk unloads.
 * The visual entity never owns any items: it is repositioned every tick and simply discarded on
 * arrival (or on cancellation). If the visual goes missing while its chunk is loaded (picked up,
 * killed or otherwise removed), the journey is aborted without delivering to prevent duplicating
 * the package.
 */
public final class PneumaticTransport {
    private PneumaticTransport() {}

    /** AIR and speed checks without consuming anything; resolves pressure from the routed run's first pipe. */
    public static boolean canLaunch(ServerLevel level, BlockPos sourceDevice, PneumaticNetwork.Route route) {
        if (route.pipes().isEmpty()) return false;
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        PneumaticNetwork.Network network = data.networkAt(level, route.pipes().get(0));
        if (network == null) return false;
        double air = data.getAir(network);
        return PneumaticMath.canAffordTrip(air, network.pipeCount(), route.blocks());
    }

    /**
     * Pay the AIR cost and create a journey. Returns empty when the payload is not a Create package,
     * the source does not touch a pipe, pressure is below the minimum, or the run cannot afford the
     * trip's AIR cost.
     */
    public static Optional<Journey> launch(ServerLevel level, BlockPos sourceDevice,
                                           PneumaticNetwork.Route route, ItemStack payload) {
        if (payload.isEmpty() || !PackageItem.isPackage(payload)) return Optional.empty();
        if (route.pipes().isEmpty()) return Optional.empty();
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        // The route starts on a specific run; charge AIR from that run, never from some other adjacent pipe line.
        PneumaticNetwork.Network network = data.networkAt(level, route.pipes().get(0));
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

    /** One package in flight. Owned (and ticked) by the sending block entity. */
    public static final class Journey {
        private final List<BlockPos> pipes;
        private final BlockPos destination;
        private ItemStack payload;
        private final double speedBlocksPerSecond;
        private double progressBlocks;
        private UUID carrierUuid;
        private transient int carrierEntityId = -1;

        public Journey(PneumaticNetwork.Route route, ItemStack payload, double speedBlocksPerSecond) {
            this.pipes = new ArrayList<>(route.pipes());
            this.destination = route.destination().immutable();
            this.payload = payload.copy();
            this.speedBlocksPerSecond = speedBlocksPerSecond;
            this.progressBlocks = 0;
            this.carrierUuid = UUID.randomUUID();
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

        /**
         * Resolve the visual carrier by entity id first, then by UUID (used after a reload where the
         * numeric id is not persisted). Adopts the resolved id.
         */
        private PackageEntity resolveCarrier(ServerLevel level) {
            Entity entity = carrierEntityId >= 0 ? level.getEntity(carrierEntityId) : null;
            if (entity instanceof PackageEntity packageEntity && !packageEntity.isRemoved()) {
                carrierEntityId = packageEntity.getId();
                carrierUuid = packageEntity.getUUID();
                return packageEntity;
            }
            if (carrierUuid != null) {
                Entity byUuid = level.getEntity(carrierUuid);
                if (byUuid instanceof PackageEntity packageEntity && !packageEntity.isRemoved()) {
                    carrierEntityId = packageEntity.getId();
                    return packageEntity;
                }
            }
            return null;
        }

        /**
         * Spawn the visual Create package entity. Called exactly once from {@link #launch}; missing
         * visuals are never respawned on tick (that would duplicate the package).
         */
        private void ensureCarrier(ServerLevel level) {
            PackageEntity existing = resolveCarrier(level);
            if (existing != null) return;

            Vec3 pos = currentPosition();
            PackageEntity entity = PackageEntity.fromItemStack(level, pos, payload.copy());
            entity.setNoGravity(true);
            entity.setInvulnerable(true);
            entity.setDeltaMovement(Vec3.ZERO);
            entity.setPos(pos.x, pos.y, pos.z);
            level.addFreshEntity(entity);
            carrierEntityId = entity.getId();
            carrierUuid = entity.getUUID();
        }

        /**
         * Advance the carrier by one game tick. Returns {@code true} once the journey is finished
         * (delivered or aborted) so the owner can remove it.
         */
        public boolean tick(ServerLevel level) {
            // Pause while the carrier's current chunk or the destination chunk is unloaded. Do not
            // advance progress, spawn visuals, or drop the payload into an unloaded destination.
            if (!level.isLoaded(BlockPos.containing(currentPosition()))) return false;
            if (!level.isLoaded(destination)) return false;

            PackageEntity carrier = resolveCarrier(level);
            if (carrier == null) {
                // The visual disappeared while its chunk is loaded (picked up, killed or removed).
                // Abort without delivering; clear the payload so nothing can be duplicated.
                payload = ItemStack.EMPTY;
                return true;
            }

            progressBlocks += speedBlocksPerSecond / 20.0;

            if (progressBlocks >= totalBlocks()) {
                carrier.discard();
                deliver(level);
                return true;
            }

            Vec3 pos = currentPosition();
            carrier.setNoGravity(true);
            carrier.setInvulnerable(true);
            carrier.setDeltaMovement(Vec3.ZERO);
            carrier.setPos(pos.x, pos.y, pos.z);
            return false;
        }

        /**
         * Cancel this journey's visual without delivering or dropping the payload. The payload is
         * left intact so the caller (e.g. a broken sending block entity) can drop it.
         */
        public boolean discard(ServerLevel level) {
            PackageEntity carrier = resolveCarrier(level);
            if (carrier != null) carrier.discard();
            carrierEntityId = -1;
            return carrier != null;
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
                if (PackageItem.isPackage(remaining)) {
                    PackageEntity dropped = PackageEntity.fromItemStack(level, drop, remaining);
                    level.addFreshEntity(dropped);
                } else {
                    level.addFreshEntity(new ItemEntity(level, drop.x, drop.y, drop.z, remaining));
                }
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
            if (carrierUuid != null) tag.putUUID("CarrierUuid", carrierUuid);
            return tag;
        }

        public static Journey load(CompoundTag tag, HolderLookup.Provider registries) {
            ListTag path = tag.getList("Path", Tag.TAG_COMPOUND);
            if (path.isEmpty()) return null;
            List<BlockPos> pipes = new ArrayList<>();
            for (int i = 0; i < path.size(); i++) {
                pipes.add(BlockPos.of(path.getCompound(i).getLong("p")));
            }
            ItemStack payload = ItemStack.parseOptional(registries, tag.getCompound("Payload"));
            if (payload.isEmpty() || !PackageItem.isPackage(payload)) return null;

            double speed = tag.getDouble("Speed");
            double progress = tag.getDouble("Progress");
            if (!Double.isFinite(speed) || speed <= 0) return null;
            if (!Double.isFinite(progress) || progress < 0) return null;
            if (!tag.hasUUID("CarrierUuid")) return null;

            BlockPos destination = BlockPos.of(tag.getLong("Destination"));
            Journey journey = new Journey(new PneumaticNetwork.Route(List.copyOf(pipes), destination), payload, speed);
            journey.progressBlocks = progress;
            journey.carrierUuid = tag.getUUID("CarrierUuid");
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
