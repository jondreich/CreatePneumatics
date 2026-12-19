package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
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
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

/**
 * Player-facing endpoint of a pressurized run: holds items in a small buffer and dispatches them
 * to the nearest other terminal in the same run.
 */
public class PneumaticTerminalBlockEntity extends SmartBlockEntity implements CarrierReceiver {
    private final ItemStackHandler inventory = new ItemStackHandler(PneumaticConstants.TERMINAL_SLOTS) {
        @Override
        protected void onContentsChanged(int slot) {
            setChanged();
        }
    };
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();
    private int dispatchCounter;

    public PneumaticTerminalBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
    }

    public ItemStackHandler getItemHandler(Direction side) {
        return inventory;
    }

    @Override
    public boolean receiveCarrier(ItemStack payload) {
        if (payload.isEmpty()) return true;
        ItemStack remainder = ItemHandlerHelper.insertItemStacked(inventory, payload.copy(), false);
        if (remainder.getCount() == payload.getCount()) {
            // Nothing fit: let the transport drop it at the terminal.
            return false;
        }
        if (!remainder.isEmpty() && level != null) {
            Vec3 drop = Vec3.atCenterOf(worldPosition);
            level.addFreshEntity(new ItemEntity(level, drop.x, drop.y + 0.5, drop.z, remainder));
        }
        setChanged();
        return true;
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level instanceof ServerLevel serverLevel)) return;

        tickJourneys(serverLevel);

        if (++dispatchCounter < PneumaticConstants.DISPATCH_INTERVAL_TICKS) return;
        dispatchCounter = 0;
        tryDispatch(serverLevel);
    }

    private void tickJourneys(ServerLevel serverLevel) {
        if (journeys.isEmpty()) return;
        boolean changed = false;
        Iterator<PneumaticTransport.Journey> iterator = journeys.iterator();
        while (iterator.hasNext()) {
            PneumaticTransport.Journey journey = iterator.next();
            if (journey.tick(serverLevel)) {
                iterator.remove();
                changed = true;
            }
        }
        if (changed) setChanged();
    }

    private void tryDispatch(ServerLevel serverLevel) {
        int slot = findFirstNonEmptySlot();
        if (slot < 0) return;
        if (!PneumaticNetwork.touchesPipe(serverLevel, worldPosition)) return;

        Optional<PneumaticNetwork.Route> route = PneumaticNetwork.findRoute(serverLevel, worldPosition,
                pos -> serverLevel.getBlockState(pos).is(ModBlocks.PNEUMATIC_TERMINAL.get())
                        && !pos.equals(worldPosition));
        if (route.isEmpty()) return;

        ItemStack stack = inventory.getStackInSlot(slot);
        if (stack.isEmpty()) return;

        Optional<PneumaticTransport.Journey> launched =
                PneumaticTransport.launch(serverLevel, worldPosition, route.get(), stack.copy());
        if (launched.isEmpty()) return;

        inventory.setStackInSlot(slot, ItemStack.EMPTY);
        journeys.add(launched.get());
        setChanged();
    }

    private int findFirstNonEmptySlot() {
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            if (!inventory.getStackInSlot(slot).isEmpty()) return slot;
        }
        return -1;
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (tag.contains("Inventory")) inventory.deserializeNBT(registries, tag.getCompound("Inventory"));
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Inventory", inventory.serializeNBT(registries));
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
    }
}
