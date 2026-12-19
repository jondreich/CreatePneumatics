package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Kinetic compressor: takes rotational force on its back face, gulps air from an adjacent air
 * block, and pushes pressure into a brass pipe attached to its front ({@code facing}) face.
 */
public class PneumaticCompressorBlock extends HorizontalKineticBlock implements IBE<PneumaticCompressorBlockEntity> {
    public PneumaticCompressorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public Axis getRotationAxis(BlockState state) {
        return state.getValue(HORIZONTAL_FACING).getAxis();
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(HORIZONTAL_FACING).getOpposite();
    }

    /**
     * Prefer facing an adjacent brass pipe (like the funnel/terminal) so the compressor output
     * attaches to the run; the shaft stays on the opposite (back) face. Falls back to the
     * preferred shaft-facing direction, then normal horizontal placement.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        BlockPos clickedPos = pos.relative(clickedFace.getOpposite());

        Direction facing = null;
        if (clickedFace.getAxis().isHorizontal()
                && PneumaticNetwork.isPipe(level.getBlockState(clickedPos))) {
            facing = clickedFace.getOpposite();
        } else {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (PneumaticNetwork.isPipe(level.getBlockState(pos.relative(direction)))) {
                    facing = direction;
                    break;
                }
            }
        }
        if (facing == null) {
            Direction preferred = getPreferredHorizontalFacing(context);
            if (preferred != null) facing = preferred.getOpposite();
        }
        if (facing != null) {
            return defaultBlockState().setValue(HORIZONTAL_FACING, facing);
        }
        return super.getStateForPlacement(context);
    }

    @Override
    public Class<PneumaticCompressorBlockEntity> getBlockEntityClass() {
        return PneumaticCompressorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticCompressorBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_COMPRESSOR.get();
    }
}
