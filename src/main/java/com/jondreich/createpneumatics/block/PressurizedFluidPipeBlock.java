package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.fluids.FluidTransportBehaviour;
import com.simibubi.create.content.fluids.pipes.GlassFluidPipeBlock;
import com.simibubi.create.content.fluids.pipes.StraightPipeBlockEntity;
import com.simibubi.create.content.schematics.requirement.ItemRequirement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Brass glass fluid pipe. It is always straight: like Create's glass pipe it only connects along its axis,
 * so it cannot turn corners. Flow, rims, brackets and waterlogging come from Create's
 * {@link GlassFluidPipeBlock}; this class replaces the places where Create assumes its copper pipes and adds
 * {@link #NEGATIVE}/{@link #POSITIVE}, which say whether another segment continues the run on that end so
 * the model can drop the brass end band there and a run reads as one tube.
 */
public class PressurizedFluidPipeBlock extends GlassFluidPipeBlock {
    public static final MapCodec<PressurizedFluidPipeBlock> CODEC = simpleCodec(PressurizedFluidPipeBlock::new);

    /** Another segment on the same axis sits on the negative (west, down, north) end. */
    public static final BooleanProperty NEGATIVE = BooleanProperty.create("negative");
    /** Another segment on the same axis sits on the positive (east, up, south) end. */
    public static final BooleanProperty POSITIVE = BooleanProperty.create("positive");

    public PressurizedFluidPipeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(NEGATIVE, false).setValue(POSITIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(NEGATIVE, POSITIVE);
    }

    /** Sets {@link #NEGATIVE} and {@link #POSITIVE} from the neighbours along the state's axis. */
    public static BlockState withSegmentConnections(BlockState state, BlockGetter level, BlockPos pos) {
        Direction.Axis axis = state.getValue(AXIS);
        return state
                .setValue(NEGATIVE, continuesRun(state, level.getBlockState(pos.relative(axis, -1))))
                .setValue(POSITIVE, continuesRun(state, level.getBlockState(pos.relative(axis, 1))));
    }

    private static boolean continuesRun(BlockState state, BlockState neighbour) {
        return neighbour.getBlock() == state.getBlock() && neighbour.getValue(AXIS) == state.getValue(AXIS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState state = super.getStateForPlacement(context);
        return state == null ? null : withSegmentConnections(state, context.getLevel(), context.getClickedPos());
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbourState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        state = super.updateShape(state, direction, neighbourState, level, pos, neighbourPos);
        if (direction.getAxis() != state.getValue(AXIS))
            return state;
        BooleanProperty end = direction.getAxisDirection() == Direction.AxisDirection.POSITIVE ? POSITIVE : NEGATIVE;
        return state.setValue(end, continuesRun(state, neighbourState));
    }

    /**
     * Create's glass pipe turns back into a copper pipe here. This pipe has no other form, so the wrench
     * removes a bracket if there is one and otherwise turns the pipe a quarter turn around the clicked face.
     */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Player player = context.getPlayer();

        if (!level.isClientSide) {
            var bracket = removeBracket(level, pos, false);
            if (bracket.isPresent()) {
                if (player != null && !player.isCreative())
                    player.getInventory().placeItemBackInInventory(bracket.get());
                return InteractionResult.SUCCESS;
            }
        }

        Direction.Axis faceAxis = context.getClickedFace().getAxis();
        Direction.Axis axis = state.getValue(AXIS);
        if (faceAxis == axis)
            return InteractionResult.PASS;

        if (!level.isClientSide) {
            Direction.Axis rotated = Direction.Axis.values()[3 - faceAxis.ordinal() - axis.ordinal()];
            FluidTransportBehaviour.cacheFlows(level, pos);
            level.setBlockAndUpdate(pos, withSegmentConnections(state.setValue(AXIS, rotated), level, pos));
            FluidTransportBehaviour.loadFlows(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    /** Create's version encases with copper casing into a copper encased pipe; there is no brass equivalent. */
    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return new ItemStack(this);
    }

    @Override
    public ItemRequirement getRequiredItems(BlockState state, BlockEntity blockEntity) {
        return ItemRequirement.of(defaultBlockState(), blockEntity);
    }

    @Override
    public BlockEntityType<? extends StraightPipeBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PRESSURIZED_FLUID_PIPE.get();
    }

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }
}
