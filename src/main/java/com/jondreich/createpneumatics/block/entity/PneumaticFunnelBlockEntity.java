package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.block.PneumaticFunnelBlock;
import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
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
 * Filtered brass-funnel analogue for pressurized tubes. Handles extraction/injection and keeps
 * in-flight carrier journeys for items it launched.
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
        if (payload.isEmpty()) return false;
        if (!(level instanceof ServerLevel serverLevel)) return false;
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof PneumaticFunnelBlock)) return false;
        if (state.getValue(PneumaticFunnelBlock.MODE) != PneumaticFunnelBlock.Mode.INSERT) return false;
        if (!filtering.test(payload)) return false;

        Direction facing = state.getValue(PneumaticFunnelBlock.FACING);
        BlockPos inventoryPos = worldPosition.relative(facing.getOpposite());
        IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK, inventoryPos, facing);
        if (handler == null) return false;

        ItemStack simulatedRemainder = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), true);
        if (!simulatedRemainder.isEmpty()) return false;

        ItemStack remainder = ItemHandlerHelper.insertItemStacked(handler, payload.copy(), false);
        if (!remainder.isEmpty()) {
            // Extremely unlikely after a successful simulation; never void or duplicate it.
            Vec3 drop = Vec3.atCenterOf(worldPosition);
            serverLevel.addFreshEntity(new ItemEntity(serverLevel, drop.x, drop.y, drop.z, remainder));
        }
        setChanged();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;

        if (!journeys.isEmpty()) {
            Iterator<PneumaticTransport.Journey> iterator = journeys.iterator();
            while (iterator.hasNext()) {
                PneumaticTransport.Journey journey = iterator.next();
                if (journey.tick(serverLevel)) {
                    iterator.remove();
                    setChanged();
                }
            }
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

        Direction facing = state.getValue(PneumaticFunnelBlock.FACING);
        BlockPos inventoryPos = worldPosition.relative(facing.getOpposite());
        IItemHandler handler = serverLevel.getCapability(Capabilities.ItemHandler.BLOCK, inventoryPos, facing);
        if (handler == null) return;

        Optional<PneumaticNetwork.Route> route = PneumaticNetwork.findRoute(serverLevel, worldPosition, this::isDestination);
        if (route.isEmpty()) return;
        PneumaticNetwork.Route path = route.get();

        // Never pull an item we could not launch: pressure check happens before extraction.
        if (!PneumaticTransport.canLaunch(serverLevel, worldPosition, path)) return;

        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack inSlot = handler.getStackInSlot(slot);
            if (inSlot.isEmpty() || !filtering.test(inSlot)) continue;

            int amount = Math.min(inSlot.getCount(), inSlot.getMaxStackSize());
            ItemStack simulated = handler.extractItem(slot, amount, true);
            if (simulated.isEmpty() || !filtering.test(simulated)) continue;

            ItemStack extracted = handler.extractItem(slot, simulated.getCount(), false);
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
                Vec3 drop = Vec3.atCenterOf(worldPosition);
                serverLevel.addFreshEntity(new ItemEntity(serverLevel, drop.x, drop.y, drop.z, remainder));
            }
            setChanged();
            return;
        }
    }

    private boolean isDestination(BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        BlockState state = level.getBlockState(pos);
        if (state.is(ModBlocks.PNEUMATIC_TERMINAL.get())) return true;
        return !pos.equals(worldPosition)
                && state.getBlock() instanceof PneumaticFunnelBlock
                && state.getValue(PneumaticFunnelBlock.MODE) == PneumaticFunnelBlock.Mode.INSERT;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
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
