package com.jondreich.createpneumatics.block.entity;

import com.jondreich.createpneumatics.pneumatic.CarrierReceiver;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Filtered brass-funnel analogue for pressurized tubes. Handles extraction/injection and keeps
 * in-flight carrier journeys for items it launched.
 */
public class PneumaticFunnelBlockEntity extends SmartBlockEntity implements CarrierReceiver {
    private final List<PneumaticTransport.Journey> journeys = new ArrayList<>();
    private int tickCounter;

    public PneumaticFunnelBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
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
        journeys.clear();
        journeys.addAll(PneumaticTransport.loadJourneys(tag, "Journeys", registries));
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        tag.put("Journeys", PneumaticTransport.saveJourneys(journeys, registries));
    }
}
