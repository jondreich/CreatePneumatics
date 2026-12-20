package com.jondreich.createpneumatics.pneumatic;

import com.jondreich.createpneumatics.advancement.ModTriggers;
import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import com.jondreich.createpneumatics.registry.ModEntities;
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

import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Dispatches and animates Create packages travelling through a pressurized pipe run.
 *
 * <p>A journey is simulated as a single moving point along the pipe-cell centers of a
 * {@link PneumaticNetwork.Route}. The visible box is a non-saved, non-pickable
 * {@link PneumaticPackageEntity} rendered from the outbound {@link PackageItem} stack; the journey
 * itself is authoritative for the payload, destination and progress and is stored on the sending
 * block entity so it survives chunk unloads. The visual owns no items and is simply discarded on
 * arrival, cancellation, or chunk unload; it can be respawned from the journey without duplicating
 * the package.
 *
 * <p>Several packages can be in a run at once. They queue rather than pass each other: a package stays at
 * least {@link #SPACING} blocks behind the one ahead of it, and it waits short of a station that is holding a
 * package until that package has been dropped. A sender launches nothing while the start of its run is full.
 */
public final class PneumaticTransport {
    private PneumaticTransport() {}

    /** The closest two packages in a run get, in blocks between their centres. */
    public static final double SPACING = 1.0;
    /** How often, in ticks, a package checks which way its run's air goes. */
    private static final int HEADING_INTERVAL_TICKS = 5;
    /** How far short of a clogged station's centre a package waits: just outside its body. */
    private static final double STATION_STOP = 0.75;

    /** Journeys ticked in the last couple of ticks, per level, so packages can see the ones ahead of them. */
    private static final Map<ServerLevel, Set<Journey>> ACTIVE = new WeakHashMap<>();

    private static Set<Journey> active(ServerLevel level) {
        return ACTIVE.computeIfAbsent(level, l -> Collections.newSetFromMap(new IdentityHashMap<>()));
    }

    private static boolean isLive(Journey journey, long gameTime) {
        return journey.lastTicked >= gameTime - 2;
    }

    private static PneumaticStationBlockEntity cloggedStationAt(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof PneumaticStationBlockEntity station
                && station.isClogged() ? station : null;
    }

    /**
     * Whether a package can enter {@code route} now: its first cell is not a station holding a package and no
     * package is waiting within {@link #SPACING} of the start.
     */
    public static boolean entryClear(ServerLevel level, PneumaticNetwork.Route route) {
        if (route.pipes().isEmpty()) return true;
        if (cloggedStationAt(level, route.pipes().get(0)) != null) return false;
        Line line = Line.of(route.pipes(), route.destination());
        long now = level.getGameTime();
        for (Journey other : active(level)) {
            if (!isLive(other, now)) continue;
            double along = line.along(other);
            if (!Double.isNaN(along) && along > -0.5 && along < SPACING) return false;
        }
        return true;
    }

    /** A route's straight line: progress {@code p} along it is the centre of its first cell plus {@code p} blocks. */
    private record Line(Vec3 origin, Vec3 dir) {
        static Line of(List<BlockPos> pipes, BlockPos destination) {
            Vec3 origin = Vec3.atCenterOf(pipes.get(0));
            Vec3 toEnd = Vec3.atCenterOf(destination).subtract(origin);
            return new Line(origin, toEnd.lengthSqr() < 1e-9 ? Vec3.ZERO : toEnd.normalize());
        }

        /** Where {@code other} is along this line, or NaN if it is off the line or travelling another way. */
        double along(Journey other) {
            if (dir == Vec3.ZERO || other.pipes.isEmpty()) return Double.NaN;
            if (Line.of(other.pipes, other.destination).dir.dot(dir) < 0.5) return Double.NaN;
            Vec3 offset = other.currentPosition().subtract(origin);
            double along = offset.dot(dir);
            if (offset.subtract(dir.scale(along)).lengthSqr() > 0.25 * 0.25) return Double.NaN;
            return along;
        }
    }

    /** Speed check only; resolves the live supply from the routed run's first pipe. */
    public static boolean canLaunch(ServerLevel level, BlockPos sourceDevice, PneumaticNetwork.Route route) {
        if (route.pipes().isEmpty()) return false;
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, route.pipes().get(0));
        if (network == null) return false;
        double supply = PneumaticNetwork.supplyRpm(level, network);
        return PneumaticMath.carrierSpeed(supply, network.pipeCount()) > 0;
    }

    /**
     * Create a journey at the run's current live speed. Returns empty when the payload is not a Create
     * package, the route starts off a pipe, or the run has less than
     * {@link PneumaticConstants#MIN_AIR_PER_BLOCK} supply per tube block. The initial speed accounts for
     * the new package plus every package already in the run's tubes; each tick the owner recomputes the
     * live congested speed. Launching spends no stored air (there is none).
     */
    public static Optional<Journey> launch(ServerLevel level, BlockPos sourceDevice,
                                           PneumaticNetwork.Route route, ItemStack payload) {
        if (payload.isEmpty() || !PackageItem.isPackage(payload)) return Optional.empty();
        if (route.pipes().isEmpty()) return Optional.empty();
        // The route starts on a specific run; measure that run, never some other adjacent pipe line.
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, route.pipes().get(0));
        if (network == null) return Optional.empty();

        double supply = PneumaticNetwork.supplyRpm(level, network);
        int packagesInTube = PneumaticNetwork.packagesInTube(level, network) + 1;
        double speed = PneumaticMath.carrierSpeed(supply, network.pipeCount(), packagesInTube);
        if (speed <= 0) return Optional.empty();
        if (!entryClear(level, route)) return Optional.empty();

        Journey journey = new Journey(route, payload.copy(), speed);
        journey.ensureCarrier(level);
        ModTriggers.onPackageLaunched(level, sourceDevice, speed);
        return Optional.of(journey);
    }

    /** One package in flight. Owned (and ticked) by the sending block entity. */
    public static final class Journey {
        private List<BlockPos> pipes;
        private BlockPos destination;
        /** Set while neither way along the run is open; the package waits in place until one is. */
        private transient boolean stalled;
        private ItemStack payload;
        /** Current live speed, updated each tick from supply, tube length and packages in the run's tubes. */
        private double speedBlocksPerSecond;
        private double progressBlocks;
        private transient int carrierEntityId = -1;
        /** Game time this journey was last ticked; it blocks others only while it is still being ticked. */
        private transient long lastTicked = Long.MIN_VALUE;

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

        /**
         * True once this package has moved past the first tube cell on its route (one full block from the
         * source-adjacent pipe centre), so a following package may safely enter that first tube block.
         */
        public boolean hasClearedFirstSegment() {
            return progressBlocks >= 1.0;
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

        /** Resolve the non-saved visual package entity by its transient entity id. */
        private PneumaticPackageEntity resolveCarrier(ServerLevel level) {
            Entity entity = carrierEntityId >= 0 ? level.getEntity(carrierEntityId) : null;
            if (entity instanceof PneumaticPackageEntity packageEntity && !packageEntity.isRemoved()) {
                carrierEntityId = packageEntity.getId();
                return packageEntity;
            }
            return null;
        }

        /** Spawn (or respawn) the purely visual package box at the current journey position. */
        private void ensureCarrier(ServerLevel level) {
            PneumaticPackageEntity existing = resolveCarrier(level);
            if (existing != null) return;

            Vec3 pos = currentPosition();
            PneumaticPackageEntity entity = new PneumaticPackageEntity(ModEntities.PNEUMATIC_PACKAGE.get(), level);
            entity.setBox(payload);
            entity.setNoGravity(true);
            entity.setInvulnerable(true);
            entity.setDeltaMovement(Vec3.ZERO);
            entity.setPos(pos.x, pos.y, pos.z);
            level.addFreshEntity(entity);
            carrierEntityId = entity.getId();
        }

        /**
         * Advance the package by one game tick at its currently stored speed. Journey owners normally call
         * {@link #tick(ServerLevel, double)} with the live congested speed instead.
         */
        public boolean tick(ServerLevel level) {
            return tick(level, speedBlocksPerSecond);
        }

        /**
         * Advance the package by one game tick at {@code liveSpeedBlocksPerSecond}, updating the stored
         * live speed. Returns {@code true} once the journey is finished (delivered) so the owner can remove it.
         */
        public boolean tick(ServerLevel level, double liveSpeedBlocksPerSecond) {
            lastTicked = level.getGameTime();
            active(level).add(this);
            // Pause while the package's current chunk or the destination chunk is unloaded. Do not
            // advance progress, spawn visuals, or drop the payload into an unloaded destination.
            if (!level.isLoaded(BlockPos.containing(currentPosition()))) return false;
            if (!level.isLoaded(destination)) return false;

            speedBlocksPerSecond = Double.isFinite(liveSpeedBlocksPerSecond) && liveSpeedBlocksPerSecond >= 0
                    ? liveSpeedBlocksPerSecond : 0;

            PneumaticPackageEntity carrier = resolveCarrier(level);
            if (carrier == null) {
                // The visual is non-persistent, so recreating it from the authoritative journey is safe.
                ensureCarrier(level);
                carrier = resolveCarrier(level);
                if (carrier == null) return false;
            }

            // Compressors can change direction mid-flight: follow the air the way it goes now.
            if (level.getGameTime() % HEADING_INTERVAL_TICKS == 0) followFlow(level);
            if (stalled) {
                carrier.setDeltaMovement(Vec3.ZERO);
                return false;
            }

            Vec3 before = currentPosition();

            double next = Math.min(progressBlocks + speedBlocksPerSecond / 20.0, stopLimit(level));
            if (next > progressBlocks) {
                signalPassedStations(level, progressBlocks, next);
                progressBlocks = next;
            }

            if (progressBlocks >= totalBlocks()) {
                carrier.discard();
                active(level).remove(this);
                deliver(level);
                return true;
            }

            Vec3 pos = currentPosition();
            carrier.setNoGravity(true);
            carrier.setInvulnerable(true);
            // The per-tick step lets clients carry the box forward between position updates.
            carrier.setDeltaMovement(pos.subtract(before));
            carrier.setPos(pos.x, pos.y, pos.z);
            return false;
        }

        /** Checks which way the run's air goes now, and turns the package around or holds it to match. */
        private void followFlow(ServerLevel level) {
            PneumaticHeading.Decision decision =
                    PneumaticHeading.decide(level, pipes, destination, currentPosition(), payload);
            stalled = decision instanceof PneumaticHeading.Stop;
            if (decision instanceof PneumaticHeading.TurnAround turn) {
                pipes = new ArrayList<>(turn.route().pipes());
                destination = turn.route().destination().immutable();
                progressBlocks = turn.progress();
            }
        }

        /**
         * How far this package may get this tick: up to its destination, but short of a station ahead that is
         * holding a package, and {@link #SPACING} behind the next package ahead in the run.
         */
        /** Pulses each station on the way (not the destination) whose cell the package left between {@code from} and {@code to}. */
        private void signalPassedStations(ServerLevel level, double from, double to) {
            for (int i = Math.max(0, (int) Math.floor(from - 0.5)); i < pipes.size() && i + 0.5 <= to; i++) {
                if (from < i + 0.5 && level.isLoaded(pipes.get(i))
                        && level.getBlockEntity(pipes.get(i)) instanceof PneumaticStationBlockEntity station)
                    station.pulse(PneumaticStationBlockEntity.PASS_SIGNAL);
            }
        }

        private double stopLimit(ServerLevel level) {
            double limit = totalBlocks();
            for (int i = (int) Math.ceil(progressBlocks); i <= pipes.size(); i++) {
                BlockPos cell = i < pipes.size() ? pipes.get(i) : destination;
                if (i - STATION_STOP < progressBlocks - 1e-6) continue; // already entering it
                if (cloggedStationAt(level, cell) != null) {
                    limit = i - STATION_STOP;
                    break;
                }
            }
            if (pipes.isEmpty()) return limit;
            Line line = Line.of(pipes, destination);
            long now = level.getGameTime();
            for (Journey other : active(level)) {
                if (other == this || !isLive(other, now)) continue;
                double along = line.along(other);
                if (Double.isNaN(along) || along <= progressBlocks + 1e-6 || along > totalBlocks() + 0.5) continue;
                limit = Math.min(limit, along - SPACING);
            }
            return limit;
        }

        /**
         * Discard this journey's purely visual entity without delivering or dropping the payload.
         * The payload stays intact so the caller can drop the authoritative copy.
         */
        public void discard(ServerLevel level) {
            PneumaticPackageEntity carrier = resolveCarrier(level);
            if (carrier != null) carrier.discard();
            carrierEntityId = -1;
            active(level).remove(this);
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
            if (!Double.isFinite(speed) || speed < 0) return null;
            if (!Double.isFinite(progress) || progress < 0) return null;

            BlockPos destination = BlockPos.of(tag.getLong("Destination"));
            Journey journey = new Journey(new PneumaticNetwork.Route(List.copyOf(pipes), destination), payload, speed);
            journey.progressBlocks = progress;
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
