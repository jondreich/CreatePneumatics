package com.jondreich.createpneumatics.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Purely visual Create package box travelling through a pneumatic tube. The sending block entity's
 * journey owns the real payload and position; this entity is never saved, picked up, or interacted
 * with, so it can be safely discarded/respawned at any time without duplicating items.
 */
public class PneumaticPackageEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> DATA_BOX =
            SynchedEntityData.defineId(PneumaticPackageEntity.class, EntityDataSerializers.ITEM_STACK);

    public PneumaticPackageEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(DATA_BOX, ItemStack.EMPTY);
    }

    public ItemStack getBox() {
        return entityData.get(DATA_BOX);
    }

    public void setBox(ItemStack box) {
        entityData.set(DATA_BOX, box.copy());
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean isAttackable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }
}
