package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.simibubi.create.content.fluids.pipes.GlassFluidPipeBlock;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * See-through brass pipe, made by wrenching a straight {@link PressurizedFluidPipeBlock}. Straight runs of
 * these render without rims between segments (Create's attachment logic already skips rims between
 * same-axis straight pipes), so a run reads as one continuous glass tube.
 */
public class PressurizedGlassFluidPipeBlock extends GlassFluidPipeBlock {
    public static final MapCodec<PressurizedGlassFluidPipeBlock> CODEC = simpleCodec(PressurizedGlassFluidPipeBlock::new);

    public PressurizedGlassFluidPipeBlock(Properties properties) {
        super(properties);
    }

    /** Used by the wrench to turn this back into a regular pipe: the brass one, not Create's copper one. */
    @Override
    public BlockState toRegularPipe(LevelAccessor level, BlockPos pos, BlockState state) {
        Direction side = Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(AXIS));
        FluidPipeBlock pipe = ModBlocks.PRESSURIZED_FLUID_PIPE.get();
        BlockState regular = pipe.defaultBlockState()
                .setValue(FluidPipeBlock.PROPERTY_BY_DIRECTION.get(side), true)
                .setValue(FluidPipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite()), true);
        return pipe.updateBlockState(regular, side, null, level, pos);
    }

    /** Create's version encases with copper casing into a copper encased pipe; there is no brass equivalent. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(ModBlocks.PRESSURIZED_FLUID_PIPE.get());
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        return ItemRequirement.of(ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState(), blockEntity);
    }

    @Override
    public BlockEntityType<? extends StraightPipeBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PRESSURIZED_GLASS_FLUID_PIPE.get();
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }
}
