package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticFunnelBlock;
import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.blockEntity.behaviour.filtering.FilteringBehaviour;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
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
 * Filtered brass-funnel analogue for pressurized tubes. Moves Create packages between an adjacent
 * inventory and the tube run, with Create-style filtering, and keeps in-flight journey state.
 */
public class PneumaticFunnelBlockEntity extends SmartBlockEntity implements CarrierReceiver {
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();
    private int tickCounter;
    private FilteringBehaviour filtering;

    public PneumaticFunnelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        filtering = new FilteringBehaviour(this, new FunnelFilterSlot());
        behaviours.add(filtering);
    }

    /** Exposed for tests and interaction code. */
    public FilteringBehaviour getFiltering() {
        return filtering;
    }

    /**
     * Insert-mode delivery from a pneumatic carrier. Returns true only when the whole payload fits
     * (all-or-nothing simulation first): the {@link CarrierReceiver} contract cannot report partial
     * acceptance, and returning false after a partial insert would make the transport drop the full
     * payload again, duplicating items. A rejected payload is dropped by the transport at the funnel.
     */
    @Override
    public boolean receiveCarrier(ItemStack payload) {
        if (payload.isEmpty() || !PackageItem.isPackage(payload)) return false;
        if (!(level instanceof ServerLevel serverLevel)) return false;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticFunnelBlock)) return false;
        if (state.getValue(PneumaticFunnelBlock.MODE) != PneumaticFunnelBlock.Mode.INSERT) return false;
        if (filtering != null && !filtering.test(payload)) return false;

        Direction facing = state.getValue(PneumaticFunnelBlock.FACING);
        BlockPos inventoryPos = worldPosition.relative(facing.getOpposite());
        if (!serverLevel.isLoaded(inventoryPos)) return false;
        IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK, inventoryPos, facing);
        if (handler == null) return false;

        ItemStack simulatedRemainder = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), true);
        if (!simulatedRemainder.isEmpty()) return false;

        ItemStack remainder = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), false);
        if (!remainder.isEmpty()) {
            // Extremely unlikely after a successful simulation; never void or duplicate it.
            Block.popResource(serverLevel, worldPosition, remainder.copy());
        }
        setChanged();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (!journeys.isEmpty()) {
            boolean changed = false;
            Iterator<PneumaticTransport.Journey> iterator = journeys.iterator();
            while (iterator.hasNext()) {
                PneumaticTransport.Journey journey = iterator.next();
                double before = journey.progressBlocks();
                boolean finished = journey.tick(serverLevel);
                if (finished) {
                    iterator.remove();
                    changed = true;
                } else if (journey.progressBlocks() != before) {
                    changed = true;
                }
            }
            if (changed) setChanged();
        }

        if (++tickCounter >= PneumaticConstants.TRANSFER_INTERVAL_TICKS) {
            tickCounter = 0;
            tickExtraction(serverLevel);
        }
    }

    private void tickExtraction(ServerLevel serverLevel) {
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticFunnelBlock)) return;
        if (state.getValue(PneumaticFunnelBlock.MODE) != PneumaticFunnelBlock.Mode.EXTRACT) return;
        if (filtering == null) return;

        Direction facing = state.getValue(PneumaticFunnelBlock.FACING);
        BlockPos inventoryPos = worldPosition.relative(facing.getOpposite());
        if (!serverLevel.isLoaded(inventoryPos)) return;
        IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK, inventoryPos, facing);
        if (handler == null) return;

        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack inSlot = handler.getStackInSlot(slot);
            if (inSlot.isEmpty() || !PackageItem.isPackage(inSlot) || !filtering.test(inSlot)) continue;

            ItemStack simulated = handler.extractItem(slot, 1, true);
            if (simulated.isEmpty() || !PackageItem.isPackage(simulated)) continue;
            if (!filtering.test(simulated)) continue;

            Optional<PneumaticNetwork.Route> route = PneumaticNetwork.findRoute(serverLevel, worldPosition,
                    pos -> isDestination(serverLevel, pos, simulated));
            if (route.isEmpty()) continue;
            PneumaticNetwork.Route path = route.get();

            // Never pull a package we could not launch: pressure check happens before extraction.
            if (!PneumaticTransport.canLaunch(serverLevel, worldPosition, path)) continue;

            ItemStack extracted = handler.extractItem(slot, 1, false);
            if (extracted.isEmpty()) continue;

            Optional<PneumaticTransport.Journey> launched =
                    PneumaticTransport.launch(serverLevel, worldPosition, path, extracted);
            if (launched.isPresent()) {
                journeys.add(launched.get());
                setChanged();
                return;
            }

            // Refund on unexpected launch failure (e.g. pressure changed between check and launch).
            ItemStack remainder = ItemHandlerHelper.insertItemStacked(handler, extracted, false);
            if (!remainder.isEmpty()) {
                Block.popResource(serverLevel, worldPosition, remainder.copy());
            }
            setChanged();
            return;
        }
    }

    private boolean isDestination(ServerLevel serverLevel, BlockPos pos, ItemStack packageStack) {
        if (!serverLevel.isLoaded(pos)) return false;
        if (pos.equals(worldPosition)) return false;
        BlockState state = serverLevel.getBlockState(pos);
        if (state.is(ModBlocks.PNEUMATIC_TERMINAL.get())) {
            return serverLevel.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal
                    && terminal.matchesAddress(packageStack);
        }
        return state.getBlock() instanceof PneumaticFunnelBlock
                && state.getValue(PneumaticFunnelBlock.MODE) == PneumaticFunnelBlock.Mode.INSERT;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket) return;
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) return;
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
    }

    @Override
    public void destroy() {
        if (level instanceof ServerLevel serverLevel) {
            for (PneumaticTransport.Journey journey : journeys) {
                // Only drop the journey payload when its visual entity was actually discarded. If the
                // visual is in an unloaded chunk it still owns the package box; dropping another copy
                // here would duplicate the package.
                boolean visualDiscarded = journey.discard(serverLevel);
                ItemStack payload = journey.payload();
                if (visualDiscarded && !payload.isEmpty()) {
                    Block.popResource(serverLevel, worldPosition, payload.copy());
                }
            }
            journeys.clear();
        }
        super.destroy();
    }

    /**
     * Value-box slot for the filter. Active on the funnel's exposed sides: never on the pipe-facing
     * axis, so the pipe side and the inventory-backed opposite side stay clear.
     */
    public static class FunnelFilterSlot extends ValueBoxTransform.Sided {
        @Override
        protected Vec3 getSouthLocation() {
            return VecHelper.voxelSpace(8, 8, 15.5f);
        }

        @Override
        protected boolean isSideActive(BlockState state, Direction direction) {
            if (!(state.getBlock() instanceof PneumaticFunnelBlock)) return false;
            return direction.getAxis() != state.getValue(PneumaticFunnelBlock.FACING).getAxis();
        }
    }
}
