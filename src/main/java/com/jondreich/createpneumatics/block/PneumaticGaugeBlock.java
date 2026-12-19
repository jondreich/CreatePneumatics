package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * Dial gauge attached to a brass pipe run. Displays the run's pressure density (AIR per pipe)
 * through an animated needle: 0 = empty, 1 = below minimum, 2 = low, 3 = good, 4 = maximum.
 * {@code facing} points from the gauge towards its pipe.
 */
public class PneumaticGaugeBlock extends Block implements IBE<PneumaticGaugeBlockEntity> {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final IntegerProperty POWER = IntegerProperty.create("power", 0, 4);

    public PneumaticGaugeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(POWER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWER);
        super.createBlockStateDefinition(builder);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        BlockPos clickedPos = pos.relative(clickedFace.getOpposite());
        if (PneumaticNetwork.isPipe(level.getBlockState(clickedPos))) {
            return defaultBlockState().setValue(FACING, clickedFace.getOpposite());
        }
        for (Direction direction : Direction.values()) {
            if (PneumaticNetwork.isPipe(level.getBlockState(pos.relative(direction)))) {
                return defaultBlockState().setValue(FACING, direction);
            }
        }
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
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<PneumaticGaugeBlockEntity> getBlockEntityClass() {
        return PneumaticGaugeBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticGaugeBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_GAUGE.get();
    }
}
