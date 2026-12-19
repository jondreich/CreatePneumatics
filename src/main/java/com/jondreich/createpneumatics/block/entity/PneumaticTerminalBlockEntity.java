package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.ArrayList;
import java.util.List;

/**
 * Player-facing endpoint of a pressurized run: holds items in a small buffer and dispatches them
 * to the nearest other terminal in the same run.
 */
public class PneumaticTerminalBlockEntity extends SmartBlockEntity implements CarrierReceiver {
    private final ItemStackHandler inventory = new ItemStackHandler(PneumaticConstants.TERMINAL_SLOTS);
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();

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
        return false;
    }

    @Override
    public void tick() {
        super.tick();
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
