package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticStationBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity.Flow;
import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticRouting;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.filter.PackageFilterItem;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Takes packages matching its Package Filter out of the run it sits in, one at a time, and drops each out
 * through its door: into another run off the door, into whatever Create or inventory block is there, or into
 * the open air as a package. While it holds a package, or one is on its way to it, the station is clogged:
 * nothing passes through it until that package has been dropped.
 */
public class PneumaticStationBlockEntity extends SmartBlockEntity implements CarrierReceiver, IHaveGoggleInformation {
    /** Block event that swings the door open on clients. */
    public static final int DOOR_EVENT = 1;
    /** Door cycle in ticks: opens over the first 5, holds, closes over the last 6. */
    public static final int DOOR_CYCLE = 20;
    private static final float DOOR_OPEN_DEGREES = 100;

    private FilteringBehaviour filtering;
    private ItemStack held = ItemStack.EMPTY;
    /** Packages sent on into the run off the door, still travelling. */
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();
    private int transferCounter;
    /** Client-only: whether a package is held, for goggles, and ticks left in the door cycle. */
    private boolean displayedHolding;
    private int doorTicks;
    /** Server-only: game ticks left in the current redstone pulse, and its strength. */
    private int pulseTicks;
    private int pulseStrength;

    public PneumaticStationBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        filtering = new FilteringBehaviour(this, new StationFilterSlot())
                .withPredicate(stack -> stack.getItem() instanceof PackageFilterItem);
        behaviours.add(filtering);
    }

    public FilteringBehaviour getFiltering() {
        return filtering;
    }

    /** The package waiting to drop, or empty. */
    public ItemStack getHeld() {
        return held;
    }

    /** Puts a package straight into the station's slot; for tests and Ponder. */
    public void setHeld(ItemStack stack) {
        held = stack.copy();
        setChanged();
        sendData();
        updatePower();
    }

    /** Signal for a package dropping out of the door. */
    public static final int EJECT_SIGNAL = 15;
    /** Signal for a package passing through the station. */
    public static final int PASS_SIGNAL = 1;
    /** Length of a pulse: 2 redstone ticks. */
    private static final int PULSE_TICKS = 4;

    /** Starts a {@link #PULSE_TICKS} pulse of {@code strength}; a stronger pulse already running wins. */
    public void pulse(int strength) {
        if (pulseTicks <= 0 || strength >= pulseStrength) pulseStrength = strength;
        pulseTicks = PULSE_TICKS;
        updatePower();
    }

    /** Sets the block's {@code power}: 15 while it holds a package, else any pulse that is running. */
    private void updatePower() {
        if (!(level instanceof ServerLevel)) return;
        BlockState state = getBlockState();
        if (!state.hasProperty(PneumaticStationBlock.POWER)) return;
        int power = Math.max(held.isEmpty() ? 0 : 15, pulseTicks > 0 ? pulseStrength : 0);
        if (state.getValue(PneumaticStationBlock.POWER) != power)
            level.setBlock(worldPosition, state.setValue(PneumaticStationBlock.POWER, power), Block.UPDATE_ALL);
    }

    /** Whether the station has a filter set and the filter matches the package's address. */
    public boolean matches(ItemStack box) {
        return PackageItem.isPackage(box) && !filtering.getFilter().isEmpty() && filtering.test(box);
    }

    /** Whether the station holds a package, which holds up every package behind it in the run. */
    public boolean isClogged() {
        return !held.isEmpty();
    }

    public Direction getDoor() {
        BlockState state = getBlockState();
        return state.hasProperty(PneumaticStationBlock.DOOR) ? state.getValue(PneumaticStationBlock.DOOR) : Direction.DOWN;
    }

    @Override
    public boolean receiveCarrier(ItemStack payload) {
        if (payload.isEmpty() || !(level instanceof ServerLevel serverLevel)) return false;
        if (held.isEmpty()) {
            setHeld(payload);
            tryDrop(serverLevel);
            return true;
        }
        // Only reachable if two packages arrived together: drop it now, or set it down outside the door.
        if (!drop(serverLevel, payload.copy())) popOutside(serverLevel, payload.copy());
        pulse(EJECT_SIGNAL);
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level == null) return;
        if (level.isClientSide) {
            if (doorTicks > 0) doorTicks--;
            return;
        }
        if (!(level instanceof ServerLevel serverLevel)) return;
        if (pulseTicks > 0 && --pulseTicks == 0) updatePower();
        tickJourneys(serverLevel);
        if (++transferCounter >= PneumaticConstants.TRANSFER_INTERVAL_TICKS) {
            transferCounter = 0;
            tryDrop(serverLevel);
        }
    }

    private void tickJourneys(ServerLevel serverLevel) {
        if (journeys.isEmpty()) return;
        boolean changed = false;
        Iterator<PneumaticTransport.Journey> iterator = journeys.iterator();
        while (iterator.hasNext()) {
            PneumaticTransport.Journey journey = iterator.next();
            double before = journey.progressBlocks();
            if (journey.tick(serverLevel)) {
                iterator.remove();
                changed = true;
            } else if (journey.progressBlocks() != before) {
                changed = true;
            }
        }
        if (changed) setChanged();
    }

    /** Drops the held package if the door has somewhere to put it, which unclogs the run. */
    private void tryDrop(ServerLevel serverLevel) {
        if (held.isEmpty()) return;
        if (drop(serverLevel, held)) {
            held = ItemStack.EMPTY;
            setChanged();
            sendData();
            pulse(EJECT_SIGNAL);
        }
    }

    /**
     * Puts {@code box} out through the door: on into a run whose pipe leads away from the door, into a Create
     * block that takes items, into an inventory, or into the open air. Returns false, leaving it untouched, when
     * none of them can take it now.
     */
    private boolean drop(ServerLevel serverLevel, ItemStack box) {
        Direction door = getDoor();
        BlockPos target = worldPosition.relative(door);
        if (!serverLevel.isLoaded(target)) return false;
        BlockState targetState = serverLevel.getBlockState(target);

        if (PneumaticNetwork.isPipe(targetState)) {
            // A pipe leading away from the door starts another run; one lying across the door is just in the way.
            if (targetState.getValue(RotatedPillarBlock.AXIS) != door.getAxis()) return false;
            if (!sendOn(serverLevel, target.immutable(), box)) return false;
        } else if (!insertInto(serverLevel, target, door.getOpposite(), box)) {
            if (!targetState.isAir()) return false;
            popOutside(serverLevel, box.copy());
        }
        openDoor();
        return true;
    }

    /** Sends the package into the run starting at {@code pipe}, as a terminal with no compressor would. */
    private boolean sendOn(ServerLevel serverLevel, BlockPos pipe, ItemStack box) {
        Optional<PneumaticNetwork.Route> route =
                PneumaticRouting.route(serverLevel, worldPosition, List.of(pipe), Flow.PASSIVE, box);
        if (route.isEmpty()) return false;
        Optional<PneumaticTransport.Journey> launched =
                PneumaticTransport.launch(serverLevel, worldPosition, route.get(), box.copy());
        if (launched.isEmpty()) return false;
        journeys.add(launched.get());
        setChanged();
        return true;
    }

    /** Inserts all of {@code box} into the block at {@code target}, from {@code side}, or nothing. */
    private static boolean insertInto(ServerLevel serverLevel, BlockPos target, Direction side, ItemStack box) {
        DirectBeltInputBehaviour input = BlockEntityBehaviour.get(serverLevel, target, DirectBeltInputBehaviour.TYPE);
        if (input != null) {
            if (!input.canInsertFromSide(side) || input.isOccupied(side)) return false;
            if (!input.handleInsertion(box.copy(), side, true).isEmpty()) return false;
            ItemStack remainder = input.handleInsertion(box.copy(), side, false);
            if (!remainder.isEmpty()) Block.popResource(serverLevel, target, remainder);
            return true;
        }
        IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK, target, side);
        if (handler == null) return false;
        if (!ItemHandlerHelper.insertItemStacked(handler, box.copy(), true).isEmpty()) return false;
        ItemStack remainder = ItemHandlerHelper.insertItemStacked(handler, box.copy(), false);
        if (!remainder.isEmpty()) Block.popResource(serverLevel, target, remainder);
        return true;
    }

    /** Sets the package down as a Create package just outside the door. */
    private void popOutside(ServerLevel serverLevel, ItemStack box) {
        Direction door = getDoor();
        Vec3 at = Vec3.atBottomCenterOf(worldPosition.relative(door));
        if (door.getAxis().isHorizontal()) at = at.add(Vec3.atLowerCornerOf(door.getNormal()).scale(-0.25));
        PackageEntity entity = PackageEntity.fromItemStack(serverLevel, at, box);
        if (entity == null) {
            Block.popResource(serverLevel, worldPosition.relative(door), box);
            return;
        }
        entity.setDeltaMovement(Vec3.atLowerCornerOf(door.getNormal()).scale(0.1));
        serverLevel.addFreshEntity(entity);
    }

    /** Swings the door open on every client watching this station. Server side only. */
    public void openDoor() {
        if (level != null && !level.isClientSide)
            level.blockEvent(worldPosition, getBlockState().getBlock(), DOOR_EVENT, 0);
    }

    @Override
    public boolean triggerEvent(int id, int param) {
        if (id == DOOR_EVENT) {
            if (level != null && level.isClientSide) doorTicks = DOOR_CYCLE;
            return true;
        }
        return super.triggerEvent(id, param);
    }

    /** Door swing in degrees (0 closed) for rendering. */
    public float getDoorAngle(float partialTicks) {
        if (doorTicks <= 0) return 0;
        float elapsed = DOOR_CYCLE - doorTicks + partialTicks;
        float open;
        if (elapsed < 5) open = elapsed / 5f;
        else if (elapsed < DOOR_CYCLE - 6) open = 1;
        else open = Math.max(0, (DOOR_CYCLE - elapsed) / 6f);
        open = open * open * (3 - 2 * open);
        return open * DOOR_OPEN_DEGREES;
    }

    @Override
    public void destroy() {
        if (level instanceof ServerLevel serverLevel) {
            for (PneumaticTransport.Journey journey : journeys) {
                journey.discard(serverLevel);
                if (!journey.payload().isEmpty()) Block.popResource(serverLevel, worldPosition, journey.payload().copy());
            }
            journeys.clear();
            if (!held.isEmpty()) Block.popResource(serverLevel, worldPosition, held.copy());
            held = ItemStack.EMPTY;
        }
        super.destroy();
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            tag.putBoolean("Holding", !held.isEmpty());
            return;
        }
        if (!held.isEmpty()) tag.put("Held", held.save(registries));
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) {
            displayedHolding = tag.getBoolean("Holding");
            return;
        }
        held = tag.contains("Held") ? ItemStack.parseOptional(registries, tag.getCompound("Held")) : ItemStack.EMPTY;
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean holding = level != null && level.isClientSide ? displayedHolding : !held.isEmpty();
        ItemStack filter = filtering.getFilter();
        String address = filter.isEmpty() ? "none" : PackageItem.getAddress(filter);
        if (address.isBlank()) address = "none";
        tooltip.add(Component.literal("    Pneumatic Station").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("     Filter: " + address).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Slot: " + (holding ? "holding a package (run blocked)" : "empty"))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Drops: " + describe(getDoor())).withStyle(ChatFormatting.GRAY));
        return true;
    }

    private static String describe(Direction direction) {
        String name = direction.getSerializedName();
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }
}
