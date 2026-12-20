package com.jondreich.createpneumatics.menu;

import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.registry.ModMenus;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.animatedContainer.AnimatedContainerBehaviour;
import com.simibubi.create.foundation.gui.menu.MenuBase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import net.neoforged.neoforge.items.SlotItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Single-door terminal interface: one package-only buffer slot (the teller door), editable
 * address filter at the top, and the player's inventory below.
 */
public class PneumaticTerminalMenu extends MenuBase<PneumaticTerminalBlockEntity> {
    /** Item slot position of the single door slot (matches the frame in the GUI texture). */
    public static final int SLOT_X = 102;
    public static final int SLOT_Y = 18;

    public PneumaticTerminalMenu(int id, Inventory inv, RegistryFriendlyByteBuf extraData) {
        super(ModMenus.PNEUMATIC_TERMINAL.get(), id, inv, extraData);
    }

    public PneumaticTerminalMenu(int id, Inventory inv, PneumaticTerminalBlockEntity be) {
        super(ModMenus.PNEUMATIC_TERMINAL.get(), id, inv, be);
        AnimatedContainerBehaviour<?> openTracker = BlockEntityBehaviour.get(be, AnimatedContainerBehaviour.TYPE);
        if (openTracker != null) openTracker.startOpen(player);
    }

    @Override
    @OnlyIn(Dist.CLIENT)
    protected PneumaticTerminalBlockEntity createOnClient(RegistryFriendlyByteBuf extraData) {
        BlockPos pos = extraData.readBlockPos();
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null && level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal) {
            return terminal;
        }
        return null;
    }

    @Override
    protected void initAndReadInventory(PneumaticTerminalBlockEntity contentHolder) {
    }

    @Override
    protected void addSlots() {
        ItemStackHandler inventory = contentHolder.getItemHandler(null);
        addSlot(new SlotItemHandler(inventory, 0, SLOT_X, SLOT_Y));
        addPlayerSlots(38, 108);
    }

    @Override
    protected void saveData(PneumaticTerminalBlockEntity contentHolder) {
    }

    @Override
    public boolean stillValid(Player player) {
        if (contentHolder == null || contentHolder.getLevel() == null) return false;
        return contentHolder.getLevel().getBlockEntity(contentHolder.getBlockPos()) == contentHolder
                && player.distanceToSqr(Vec3.atCenterOf(contentHolder.getBlockPos())) <= 64.0;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = this.slots.get(index);
        if (!slot.hasItem()) return ItemStack.EMPTY;

        ItemStack stack = slot.getItem().copy();
        ItemStack moved = stack.copy();
        int terminalSlots = PneumaticConstants.TERMINAL_SLOTS;
        if (index < terminalSlots) {
            if (!this.moveItemStackTo(stack, terminalSlots, this.slots.size(), true)) {
                return ItemStack.EMPTY;
            }
        } else {
            if (!this.moveItemStackTo(stack, 0, terminalSlots, false)) {
                return ItemStack.EMPTY;
            }
        }

        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setByPlayer(stack.copy());
        }
        return moved;
    }

    @Override
    protected boolean moveItemStackTo(ItemStack stack, int startIndex, int endIndex, boolean reverseDirection) {
        // Safe variant of vanilla's moveItemStackTo for SlotItemHandler-backed inventories:
        // never mutate the stack returned by a slot in place.
        boolean success = false;
        int i = reverseDirection ? endIndex - 1 : startIndex;

        if (stack.isStackable()) {
            while (!stack.isEmpty()) {
                if (reverseDirection ? i < startIndex : i >= endIndex) break;
                Slot slot = this.slots.get(i);
                ItemStack stackInSlot = slot.getItem();
                if (!stackInSlot.isEmpty() && ItemStack.isSameItemSameComponents(stack, stackInSlot)) {
                    int totalCount = stackInSlot.getCount() + stack.getCount();
                    int maxSize = Math.min(slot.getMaxStackSize(), stack.getMaxStackSize());
                    if (totalCount <= maxSize) {
                        stack.setCount(0);
                        slot.setByPlayer(stackInSlot.copyWithCount(totalCount));
                        success = true;
                    } else if (stackInSlot.getCount() < maxSize) {
                        stack.shrink(maxSize - stackInSlot.getCount());
                        slot.setByPlayer(stackInSlot.copyWithCount(maxSize));
                        success = true;
                    }
                }
                i += reverseDirection ? -1 : 1;
            }
        }

        if (!stack.isEmpty()) {
            i = reverseDirection ? endIndex - 1 : startIndex;
            while (true) {
                if (reverseDirection ? i < startIndex : i >= endIndex) break;
                Slot slot = this.slots.get(i);
                ItemStack stackInSlot = slot.getItem();
                if (stackInSlot.isEmpty() && slot.mayPlace(stack)) {
                    if (stack.getCount() > slot.getMaxStackSize()) {
                        slot.setByPlayer(stack.split(slot.getMaxStackSize()));
                    } else {
                        slot.setByPlayer(stack.split(stack.getCount()));
                    }
                    slot.setChanged();
                    success = true;
                    break;
                }
                i += reverseDirection ? -1 : 1;
            }
        }

        return success;
    }

    @Override
    public void removed(Player playerIn) {
        super.removed(playerIn);
        if (contentHolder != null && !playerIn.level().isClientSide) {
            AnimatedContainerBehaviour<?> openTracker = BlockEntityBehaviour.get(contentHolder, AnimatedContainerBehaviour.TYPE);
            if (openTracker != null) openTracker.stopOpen(playerIn);
        }
    }
}
