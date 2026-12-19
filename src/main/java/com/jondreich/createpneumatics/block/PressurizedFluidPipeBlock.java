package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlockEntity;
import com.simibubi.create.content.fluids.pipes.GlassFluidPipeBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Brass fluid pipe. Connection, flow, bracket and waterlogging behaviour all come from Create's
 * {@link FluidPipeBlock}; this class only redirects the places where Create hardcodes its copper pipe.
 */
public class PressurizedFluidPipeBlock extends FluidPipeBlock {
    public static final MapCodec<PressurizedFluidPipeBlock> CODEC = simpleCodec(PressurizedFluidPipeBlock::new);

    public PressurizedFluidPipeBlock(Properties properties) {
        super(properties);
    }

    /** Same as Create's, except a straight pipe turns into the brass glass pipe instead of Create's copper one. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        if (tryRemoveBracket(context))
            return InteractionResult.SUCCESS;

        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();

        Direction.Axis axis = FluidPropagator.getStraightPipeAxis(state);
        if (axis == null) {
            // Not a straight pipe: pick the axis of the side closest to where the player clicked.
            Vec3 clickLocation = context.getClickLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
            double closest = Double.MAX_VALUE;
            Direction best = Direction.UP;
            for (Direction direction : Direction.values()) {
                if (direction.getAxis() == clickedFace.getAxis())
                    continue;
                double distance = Vec3.atCenterOf(direction.getNormal()).distanceToSqr(clickLocation);
                if (distance < closest) {
                    closest = distance;
                    best = direction;
                }
            }
            axis = best.getAxis();
        }

        if (clickedFace.getAxis() == axis)
            return InteractionResult.PASS;

        if (!level.isClientSide) {
            FluidTransportBehaviour.cacheFlows(level, pos);
            level.setBlockAndUpdate(pos, ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get().defaultBlockState()
                    .setValue(GlassFluidPipeBlock.AXIS, axis)
                    .setValue(BlockStateProperties.WATERLOGGED, state.getValue(BlockStateProperties.WATERLOGGED)));
            FluidTransportBehaviour.loadFlows(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** No brass encased variant exists, so never hand the pipe to Create's (copper) encasing logic. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Also connect visually to our compressor, funnel and terminal blocks. */
    @Override
    public BlockState updateBlockState(BlockState state, Direction preferredDirection, @Nullable Direction ignore,
                                       BlockAndTintGetter world, BlockPos pos) {
        BlockState updated = super.updateBlockState(state, preferredDirection, ignore, world, pos);
        for (Direction direction : Direction.values()) {
            if (direction == ignore) continue;
            if (PneumaticNetwork.isPneumaticMachine(world.getBlockState(pos.relative(direction)))) {
                updated = updated.setValue(PROPERTY_BY_DIRECTION.get(direction), true);
            }
        }
        return updated;
    }

    @Override
    public BlockEntityType<? extends FluidPipeBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PRESSURIZED_FLUID_PIPE.get();
    }

    @Override
    protected MapCodec<? extends PipeBlock> codec() {
        return CODEC;
    }
}
