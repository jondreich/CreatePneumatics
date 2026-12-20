package com.jondreich.createpneumatics.entity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Purely visual Create package box travelling through a pneumatic tube. The sending block entity's
 * journey owns the real payload and position; this entity is never saved, picked up, or interacted
 * with, so it can be safely discarded/respawned at any time without duplicating items.
 *
 * <p>The server sends the box's per-tick step as its velocity. Clients move the box by that step
 * every tick and ease toward the server's position as updates arrive, so it glides along the tube
 * instead of hopping between position packets.
 */
public class PneumaticPackageEntity extends Entity {
    private static final EntityDataAccessor<ItemStack> DATA_BOX =
            SynchedEntityData.defineId(PneumaticPackageEntity.class, EntityDataSerializers.ITEM_STACK);

    public PneumaticPackageEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
    }

    /** Stop guessing this many ticks after the last position update, in case the box stopped. */
    private static final int MAX_PREDICTED_TICKS = 4;
    /** Share of the gap to the server's position closed each client tick. */
    private static final double CORRECTION = 0.35;
    /** Squared distance past which the client snaps instead of easing (2 blocks). */
    private static final double SNAP_DISTANCE_SQR = 4.0;

    private Vec3 syncedPos;
    private int ticksSinceSync;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        // Position updates are eased in by tick() rather than snapped to.
        syncedPos = new Vec3(x, y, z);
        ticksSinceSync = 0;
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide) return;
        if (syncedPos == null) syncedPos = position();

        Vec3 step = getDeltaMovement();
        boolean predicting = ticksSinceSync < MAX_PREDICTED_TICKS;
        if (predicting) ticksSinceSync++;
        // Where the server's box should be by now: its last position plus the steps since.
        Vec3 target = syncedPos.add(step.scale(ticksSinceSync));
        Vec3 guess = predicting ? position().add(step) : position();
        Vec3 next = guess.distanceToSqr(target) > SNAP_DISTANCE_SQR
                ? target
                : guess.add(target.subtract(guess).scale(CORRECTION));
        setPos(next.x, next.y, next.z);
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
