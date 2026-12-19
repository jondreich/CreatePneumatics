package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.filter.PackageFilterItem;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

/**
 * Player-facing endpoint for a pressurized tube run. Buffers Create packages and sends them to a
 * terminal whose address filter matches; right-click with an address filter to configure, with a
 * package to insert, or empty-handed/shift to extract.
 * {@code facing} points from the terminal towards its pipe.
 */
public class PneumaticTerminalBlock extends Block implements IBE<PneumaticTerminalBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public PneumaticTerminalBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        BlockPos clickedPos = pos.relative(clickedFace.getOpposite());

        // If placed against a pipe, face it directly.
        if (PneumaticNetwork.isPipe(level.getBlockState(clickedPos))) {
            return defaultBlockState().setValue(FACING, clickedFace.getOpposite());
        }
        // Otherwise prefer any adjacent pipe.
        for (Direction direction : Direction.values()) {
            if (PneumaticNetwork.isPipe(level.getBlockState(pos.relative(direction)))) {
                return defaultBlockState().setValue(FACING, direction);
            }
        }
        // Fall back to facing the player horizontally.
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (stack.isEmpty()
                || !(level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (player.isShiftKeyDown()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            return extractFirst(terminal, player)
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (stack.getItem() instanceof PackageFilterItem) {
            if (!level.isClientSide) {
                String address = PackageItem.getAddress(stack);
                terminal.setAddressFilter(address.isBlank() ? "*" : address);
            }
            return ItemInteractionResult.SUCCESS;
        }

        if (PackageItem.isPackage(stack)) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            ItemStack remainder = ItemHandlerHelper.insertItemStacked(
                    terminal.getItemHandler(null), stack.copy(), false);
            if (remainder.getCount() == stack.getCount()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!player.isCreative()) {
                player.setItemInHand(hand, remainder);
            }
            terminal.setChanged();
            return ItemInteractionResult.SUCCESS;
        }

        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal)) {
            return InteractionResult.PASS;
        }
        if (level.isClientSide) return InteractionResult.SUCCESS;
        return extractFirst(terminal, player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
    }

    /** Moves the first non-empty buffer stack into the player's inventory (or drops it if full). */
    private static boolean extractFirst(PneumaticTerminalBlockEntity terminal, Player player) {
        ItemStackHandler inventory = terminal.getItemHandler(null);
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            ItemStack extracted = inventory.extractItem(slot, stack.getCount(), false);
            if (extracted.isEmpty()) continue;
            player.getInventory().placeItemBackInInventory(extracted);
            terminal.setChanged();
            return true;
        }
        return false;
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<PneumaticTerminalBlockEntity> getBlockEntityClass() {
        return PneumaticTerminalBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticTerminalBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_TERMINAL.get();
    }
}
