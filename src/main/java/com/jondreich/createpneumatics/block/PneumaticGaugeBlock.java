package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.createmod.catnip.levelWrappers.WrappedLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Inline pressure gauge: a bulky, opaque brass section of a pressurized pipe run. Like the glass pipe it is
 * straight and joins other tube cells only along its {@code AXIS}, so it carries packages and counts towards
 * the run's capacity. Stressometer-style dials on its exposed side faces show the run's AIR per pipe.
 */
public class PneumaticGaugeBlock extends RotatedPillarBlock implements IBE<PneumaticGaugeBlockEntity>, IWrenchable {
    public static final MapCodec<PneumaticGaugeBlock> CODEC = simpleCodec(PneumaticGaugeBlock::new);

    private static final Map<Direction.Axis, VoxelShape> SHAPES = new EnumMap<>(Direction.Axis.class);

    static {
        // A 12x12 body between 10x10 collars that line up with the glass pipe's rims.
        SHAPES.put(Direction.Axis.Y, Shapes.or(Block.box(2, 2, 2, 14, 14, 14),
                Block.box(3, 0, 3, 13, 16, 13)));
        SHAPES.put(Direction.Axis.X, Shapes.or(Block.box(2, 2, 2, 14, 14, 14),
                Block.box(0, 3, 3, 16, 13, 13)));
        SHAPES.put(Direction.Axis.Z, Shapes.or(Block.box(2, 2, 2, 14, 14, 14),
                Block.box(3, 3, 0, 13, 13, 16)));
    }

    public PneumaticGaugeBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Y));
    }

    /**
     * Continues a tube the player clicked along its axis, else lines up with a neighbouring tube that points at
     * this cell, else follows the clicked face like a log.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        if (PneumaticNetwork.pipeConnectsTo(level.getBlockState(pos.relative(clickedFace.getOpposite())), clickedFace))
            return defaultBlockState().setValue(AXIS, clickedFace.getAxis());
        for (Direction direction : context.getNearestLookingDirections()) {
            if (PneumaticNetwork.pipeConnectsTo(level.getBlockState(pos.relative(direction)), direction))
                return defaultBlockState().setValue(AXIS, direction.getAxis());
        }
        return defaultBlockState().setValue(AXIS, clickedFace.getAxis());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(AXIS));
    }

    /** Turns the gauge a quarter turn around the clicked face, as the wrench does to the glass pipe. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Direction.Axis faceAxis = context.getClickedFace().getAxis();
        Direction.Axis axis = state.getValue(AXIS);
        if (faceAxis == axis)
            return InteractionResult.PASS;
        Level level = context.getLevel();
        if (!level.isClientSide) {
            Direction.Axis rotated = Direction.Axis.values()[3 - faceAxis.ordinal() - axis.ordinal()];
            level.setBlockAndUpdate(context.getClickedPos(), state.setValue(AXIS, rotated));
            IWrenchable.playRotateSound(level, context.getClickedPos());
        }
        return InteractionResult.SUCCESS;
    }

    /**
     * Whether a dial is drawn on {@code face}: one of the horizontal faces around the axis, and not against a
     * solid block. Ponder's level always shows them, as it does for Create's gauges.
     */
    public static boolean showsDialOn(BlockGetter level, BlockPos pos, BlockState state, Direction face) {
        if (face.getAxis().isVertical() || face.getAxis() == state.getValue(AXIS))
            return false;
        if (level instanceof WrappedLevel)
            return true;
        BlockPos neighbourPos = pos.relative(face);
        return !level.getBlockState(neighbourPos).isSolidRender(level, neighbourPos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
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

    @Override
    public MapCodec<? extends RotatedPillarBlock> codec() {
        return CODEC;
    }
}
