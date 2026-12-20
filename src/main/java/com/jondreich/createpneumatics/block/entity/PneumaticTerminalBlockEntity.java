package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.menu.PneumaticTerminalMenu;
import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticRouting;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagerItemHandler;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.animatedContainer.AnimatedContainerBehaviour;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Player-facing endpoint of a pressurized run. Holds Create packages in a small buffer, pulls
 * packages from adjacent inventories/packagers, dispatches them to matching terminal addresses,
 * and accepts incoming packages from the tubes. Travel is one-way, set by the compressors coupled
 * onto terminals: see {@link PneumaticCompressorBlockEntity.Flow}.
 */
public class PneumaticTerminalBlockEntity extends SmartBlockEntity
        implements CarrierReceiver, IHaveGoggleInformation, MenuProvider {
    private final ItemStackHandler inventory = new ItemStackHandler(PneumaticConstants.TERMINAL_SLOTS) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return PackageItem.isPackage(stack);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            if (!PackageItem.isPackage(stack)) return stack;
            return super.insertItem(slot, stack, simulate);
        }

        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();
    private int transferCounter;
    private int dispatchCounter;
    private int runMeasureCounter;
    /** Client-side cached summary counts for goggles (inventory/journeys are not synced). */
    private int displayedBufferCount;
    private int displayedJourneyCount;
    /** Live run summary shown on goggles, synced to clients. */
    private double displayedSupplyRpm;
    private int displayedTubeLength;
    private int displayedPackagesInTube;
    private int lastSyncedBufferCount = -1;
    private int lastSyncedJourneyCount = -1;
    /** Block event that swings the door open on clients. */
    public static final int DOOR_EVENT = 1;
    /** Door cycle in ticks: opens over the first 5, holds, closes over the last 6. */
    public static final int DOOR_CYCLE = 20;
    private static final float DOOR_OPEN_DEGREES = 100;
    /** Client-only: ticks left in the current door cycle. */
    private int doorTicks;
    private AnimatedContainerBehaviour<PneumaticTerminalMenu> openTracker;

    public PneumaticTerminalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        behaviours.add(openTracker = new AnimatedContainerBehaviour<>(this, PneumaticTerminalMenu.class));
    }

    public ItemStackHandler getItemHandler(Direction side) {
        return inventory;
    }

    /** Swings the door open on every client watching this terminal. Server side only. */
    public void openDoor() {
        if (level != null && !level.isClientSide) {
            level.blockEvent(worldPosition, getBlockState().getBlock(), DOOR_EVENT, 0);
        }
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
        // Ease in and out so the door settles instead of snapping.
        open = open * open * (3 - 2 * open);
        return open * DOOR_OPEN_DEGREES;
    }

    @Override
    public boolean receiveCarrier(ItemStack payload) {
        if (payload.isEmpty() || !PackageItem.isPackage(payload)) return false;
        if (!(level instanceof ServerLevel serverLevel)) return false;
        openDoor();

        BlockState state = getBlockState();
        Direction pipeSide = PneumaticTerminalBlock.pipeSide(serverLevel, worldPosition);

        List<IItemHandler> packagers = new ArrayList<>();
        List<IItemHandler> others = new ArrayList<>();
        for (Direction side : Direction.values()) {
            if (pipeSide != null && side == pipeSide) continue;
            BlockPos neighborPos = worldPosition.relative(side);
            if (!serverLevel.isLoaded(neighborPos)) continue;
            BlockState neighborState = serverLevel.getBlockState(neighborPos);
            if (PneumaticNetwork.isPipe(neighborState)) continue;
            if (neighborState.is(ModBlocks.PNEUMATIC_TERMINAL.get())) continue;
            IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK,
                    neighborPos, side.getOpposite());
            if (handler == null) continue;
            boolean isPackager = serverLevel.getBlockEntity(neighborPos) instanceof PackagerBlockEntity
                    || handler instanceof PackagerItemHandler;
            (isPackager ? packagers : others).add(handler);
        }

        for (IItemHandler handler : packagers) {
            if (tryDeliverTo(serverLevel, handler, payload)) return true;
        }
        for (IItemHandler handler : others) {
            if (tryDeliverTo(serverLevel, handler, payload)) return true;
        }

        // Nothing accepted it: drop it as a package entity instead of putting it back into the
        // dispatch buffer (which would risk a ping-pong loop).
        PackageEntity entity = PackageEntity.fromItemStack(serverLevel,
                Vec3.atCenterOf(worldPosition), payload.copy());
        if (entity != null) {
            serverLevel.addFreshEntity(entity);
        }
        return true;
    }

    private boolean tryDeliverTo(ServerLevel serverLevel, IItemHandler handler, ItemStack payload) {
        ItemStack simulated = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), true);
        if (!simulated.isEmpty()) return false;

        ItemStack remainder = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), false);
        if (!remainder.isEmpty()) {
            // Simulation succeeded; if the actual insert still leaves something, never void it.
            Block.popResource(serverLevel, worldPosition, remainder.copy());
        }
        setChanged();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (level != null && level.isClientSide) {
            if (openTracker != null && openTracker.openCount > 0)
                doorTicks = Math.max(doorTicks, DOOR_CYCLE - 5);
            if (doorTicks > 0) doorTicks--;
            return;
        }
        if (!(level instanceof ServerLevel serverLevel)) return;

        syncPipeAttachment(serverLevel);
        tickJourneys(serverLevel);

        if (++transferCounter >= PneumaticConstants.TRANSFER_INTERVAL_TICKS) {
            transferCounter = 0;
            tryPull(serverLevel);
        }
        if (++dispatchCounter >= PneumaticConstants.DISPATCH_INTERVAL_TICKS) {
            dispatchCounter = 0;
            tryDispatch(serverLevel);
        }

        boolean runChanged = false;
        if (++runMeasureCounter >= PneumaticConstants.RUN_MEASURE_INTERVAL_TICKS) {
            runMeasureCounter = 0;
            runChanged = measureRunStats(serverLevel);
        }

        int buffered = bufferedPackageCount();
        int active = journeys.size();
        if (runChanged || buffered != lastSyncedBufferCount || active != lastSyncedJourneyCount) {
            lastSyncedBufferCount = buffered;
            lastSyncedJourneyCount = active;
            sendData();
        }
    }

    /** Refresh the run supply, tube length and package count shown on goggles; true when they changed. */
    private boolean measureRunStats(ServerLevel serverLevel) {
        double supply = 0;
        int length = 0;
        int packagesInTube = 0;
        PneumaticNetwork.Network network = PneumaticNetwork.networkAdjacentTo(serverLevel, worldPosition);
        if (network != null) {
            length = network.pipeCount();
            supply = PneumaticNetwork.supplyRpm(serverLevel, network);
            packagesInTube = PneumaticNetwork.packagesInTube(serverLevel, network);
        }
        if (Math.abs(supply - displayedSupplyRpm) > 1.0e-3
                || length != displayedTubeLength
                || packagesInTube != displayedPackagesInTube) {
            displayedSupplyRpm = supply;
            displayedTubeLength = length;
            displayedPackagesInTube = packagesInTube;
            return true;
        }
        return false;
    }

    /** Terminals placed without neighbour updates (older worlds, structures) settle their pipe attachment here. */
    private void syncPipeAttachment(ServerLevel serverLevel) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticTerminalBlock)) return;
        boolean piped = PneumaticTerminalBlock.pipeSide(serverLevel, worldPosition) != null;
        if (piped == state.getValue(PneumaticTerminalBlock.CONNECTED)) return;
        BlockState settled = PneumaticTerminalBlock.withPipe(state, serverLevel, worldPosition);
        if (settled != state) serverLevel.setBlock(worldPosition, settled, Block.UPDATE_ALL);
    }

    /** Active journeys owned by this terminal, for live congestion counting. */
    public List<PneumaticTransport.Journey> getActiveJourneys() {
        return Collections.unmodifiableList(journeys);
    }

    private void tickJourneys(ServerLevel serverLevel) {
        if (journeys.isEmpty()) return;
        // Live speed depends on the current run supply/length and every package in the run's tubes.
        PneumaticNetwork.Network network = PneumaticNetwork.networkAdjacentTo(serverLevel, worldPosition);
        double liveSpeed = Double.NaN;
        if (network != null) {
            double supply = PneumaticNetwork.supplyRpm(serverLevel, network);
            int packagesInTube = Math.max(1, PneumaticNetwork.packagesInTube(serverLevel, network));
            liveSpeed = PneumaticMath.carrierSpeed(supply, network.pipeCount(), packagesInTube);
        }
        boolean changed = false;
        Iterator<PneumaticTransport.Journey> iterator = journeys.iterator();
        while (iterator.hasNext()) {
            PneumaticTransport.Journey journey = iterator.next();
            double beforeProgress = journey.progressBlocks();
            double beforeSpeed = journey.speedBlocksPerSecond();
            boolean finished = journey.tick(serverLevel,
                    Double.isNaN(liveSpeed) ? beforeSpeed : liveSpeed);
            if (finished) {
                iterator.remove();
                changed = true;
            } else if (journey.progressBlocks() != beforeProgress
                    || journey.speedBlocksPerSecond() != beforeSpeed) {
                changed = true;
            }
        }
        if (changed) setChanged();
    }

    private void tryPull(ServerLevel serverLevel) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticTerminalBlock)) return;
        Direction facing = PneumaticTerminalBlock.pipeSide(serverLevel, worldPosition);

        for (Direction side : Direction.values()) {
            if (side == facing) continue;
            BlockPos neighborPos = worldPosition.relative(side);
            if (!serverLevel.isLoaded(neighborPos)) continue;
            BlockState neighborState = serverLevel.getBlockState(neighborPos);
            if (PneumaticNetwork.isPipe(neighborState)) continue;
            if (neighborState.is(ModBlocks.PNEUMATIC_TERMINAL.get())) continue;
            IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK,
                    neighborPos, side.getOpposite());
            if (handler == null) continue;
            // Only Packagers feed a terminal, so it never pulls back what it delivered into a chest.
            boolean packager = serverLevel.getBlockEntity(neighborPos) instanceof PackagerBlockEntity
                    || handler instanceof PackagerItemHandler;
            if (!packager) continue;

            for (int slot = 0; slot < handler.getSlots(); slot++) {
                ItemStack inSlot = handler.getStackInSlot(slot);
                if (inSlot.isEmpty() || !PackageItem.isPackage(inSlot)) continue;

                ItemStack simulated = handler.extractItem(slot, 1, true);
                if (simulated.isEmpty() || !PackageItem.isPackage(simulated)) continue;
                if (!ItemHandlerHelper.insertItemStacked(inventory, simulated.copy(), true).isEmpty()) continue;

                ItemStack extracted = handler.extractItem(slot, 1, false);
                if (extracted.isEmpty()) continue;
                ItemStack remainder = ItemHandlerHelper.insertItemStacked(inventory, extracted, false);
                if (!remainder.isEmpty()) {
                    ItemStack refund = ItemHandlerHelper.insertItemStacked(handler, remainder.copy(), false);
                    if (!refund.isEmpty()) {
                        Block.popResource(serverLevel, worldPosition, refund.copy());
                    }
                }
                setChanged();
                return;
            }
        }
    }

    /**
     * Whether the first tube block ahead of the terminal is clear. The most recently dispatched journey is
     * still in the sender's active journey list (so no weak reference is needed); it must have moved one
     * full block past its start before another package may enter the tube.
     */
    private boolean nextSegmentClear() {
        if (journeys.isEmpty()) return true;
        return journeys.get(journeys.size() - 1).hasClearedFirstSegment();
    }

    private void tryDispatch(ServerLevel serverLevel) {
        int slot = findFirstNonEmptySlot();
        if (slot < 0) return;
        if (!PneumaticNetwork.touchesPipe(serverLevel, worldPosition)) return;

        final ItemStack stack = inventory.getStackInSlot(slot);
        if (stack.isEmpty() || !PackageItem.isPackage(stack)) return;

        // Retried every DISPATCH_INTERVAL_TICKS: wait until the last package has cleared the next segment.
        if (!nextSegmentClear()) return;

        // Travel is one-way: compressors pushing here or sucking at the far end set which way packages go.
        PneumaticCompressorBlockEntity.Flow flow = PneumaticCompressorBlockEntity.flowAt(serverLevel, worldPosition);
        if (!flow.canSend()) return;

        // Live pressure: below the minimum supply per tube block nothing launches.
        PneumaticNetwork.Network sourceRun = PneumaticNetwork.networkAdjacentTo(serverLevel, worldPosition);
        if (sourceRun == null) return;
        double supply = PneumaticNetwork.supplyRpm(serverLevel, sourceRun);
        if (PneumaticMath.carrierSpeed(supply, sourceRun.pipeCount()) <= 0) return;

        // A matching station on the way takes the package first; otherwise the nearest terminal the flow allows.
        Optional<PneumaticNetwork.Route> route = PneumaticRouting.route(serverLevel, worldPosition,
                PneumaticNetwork.pipesAdjacentTo(serverLevel, worldPosition), flow, stack);
        if (route.isEmpty()) return;

        Optional<PneumaticTransport.Journey> launched =
                PneumaticTransport.launch(serverLevel, worldPosition, route.get(), stack.copyWithCount(1));
        if (launched.isEmpty()) return;

        inventory.extractItem(slot, 1, false);
        journeys.add(launched.get());
        setChanged();
        openDoor();
    }

    /** Packages this terminal has sent that are still in the pipe. */
    public int journeysInFlight() {
        return journeys.size();
    }

    private int findFirstNonEmptySlot() {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (!inventory.getStackInSlot(slot).isEmpty()) return slot;
        }
        return -1;
    }

    private int bufferedPackageCount() {
        int count = 0;
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) count += stack.getCount();
        }
        return count;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) {
            displayedBufferCount = tag.getInt("BufferedPackages");
            displayedJourneyCount = tag.getInt("ActiveJourneys");
            displayedSupplyRpm = tag.getDouble("RunSupply");
            displayedTubeLength = Math.max(0, tag.getInt("RunLength"));
            displayedPackagesInTube = Math.max(0, tag.getInt("RunPackages"));
            return;
        }
        if (tag.contains("Inventory")) inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            tag.putInt("BufferedPackages", bufferedPackageCount());
            tag.putInt("ActiveJourneys", journeys.size());
            tag.putDouble("RunSupply", displayedSupplyRpm);
            tag.putInt("RunLength", displayedTubeLength);
            tag.putInt("RunPackages", displayedPackagesInTube);
            return;
        }
        tag.put("Inventory", inventory.serializeNBT(registries));
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
    }

    @Override
    public void destroy() {
        if (level instanceof ServerLevel serverLevel) {
            for (PneumaticTransport.Journey journey : journeys) {
                journey.discard(serverLevel);
                ItemStack payload = journey.payload();
                if (!payload.isEmpty()) {
                    Block.popResource(serverLevel, worldPosition, payload.copy());
                }
            }
            journeys.clear();
            for (int slot = 0; slot < inventory.getSlots(); slot++) {
                ItemStack stack = inventory.getStackInSlot(slot);
                if (!stack.isEmpty()) {
                    Block.popResource(serverLevel, worldPosition, stack.copy());
                }
            }
        }
        super.destroy();
    }


    private static String describeFlow(PneumaticCompressorBlockEntity.Flow flow) {
        if (flow.pushes() && flow.sucks()) return "Two-way";
        if (flow.pushes()) return "Sending (pushed)";
        if (flow.sucks()) return "Receiving (suction)";
        return "Passive";
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block." + com.jondreich.createpneumatics.CreatePneumatics.MODID + ".pneumatic_terminal");
    }

    @Override
    public AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new PneumaticTerminalMenu(containerId, playerInventory, this);
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        boolean client = level != null && level.isClientSide;
        int buffered = client ? displayedBufferCount : bufferedPackageCount();
        int active = client ? displayedJourneyCount : journeys.size();
        tooltip.add(Component.literal("    Pneumatic Terminal").withStyle(ChatFormatting.GOLD));
        if (level != null) {
            tooltip.add(Component.literal("     Flow: " + describeFlow(PneumaticCompressorBlockEntity.flowAt(level, worldPosition)))
                    .withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Supply: %.1f RPM", displayedSupplyRpm))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Tube length: " + displayedTubeLength + " blocks")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Air per block: %.1f",
                PneumaticMath.airPerBlock(displayedSupplyRpm, displayedTubeLength)))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal(String.format(Locale.ROOT, "     Speed: %.1f blocks/s",
                PneumaticMath.carrierSpeed(displayedSupplyRpm, displayedTubeLength,
                        Math.max(1, displayedPackagesInTube))))
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     Buffered packages: " + buffered).withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("     In transit: " + active).withStyle(ChatFormatting.GRAY));
        return true;
    }
}
