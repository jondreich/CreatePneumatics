package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

/**
 * Player-facing endpoint for a pressurized tube run. Has a small buffer and sends items to the
 * nearest other terminal on the same run when there is enough pressure.
 * {@code facing} points from the terminal towards its pipe.
 */
public class PneumaticTerminalBlock extends Block implements IBE<PneumaticTerminalBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;

    public PneumaticTerminalBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getClickedFace().getOpposite();
        return defaultBlockState().setValue(FACING, facing);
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
