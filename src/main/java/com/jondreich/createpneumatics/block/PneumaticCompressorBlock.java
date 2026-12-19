package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.HorizontalKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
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

    @Override
    public Class<PneumaticCompressorBlockEntity> getBlockEntityClass() {
        return PneumaticCompressorBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticCompressorBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_COMPRESSOR.get();
    }
}
