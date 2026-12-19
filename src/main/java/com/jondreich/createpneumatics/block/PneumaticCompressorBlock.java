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
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Kinetic compressor built like a small brass steam engine. A crankshaft runs straight through it between its
 * two side faces, and its cylinder points at the {@code facing} side, where it clamps around a brass pipe that
 * runs across that face, parallel to the crankshaft. It gulps air from any adjacent air block and pushes
 * pressure into the clamped pipe's run.
 */
public class PneumaticCompressorBlock extends HorizontalKineticBlock implements IBE<PneumaticCompressorBlockEntity> {
    /** A pipe runs across the front, so the model draws the clamp around it. */
    public static final BooleanProperty CLAMPED = BooleanProperty.create("clamped");

    public PneumaticCompressorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(CLAMPED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CLAMPED);
    }

    /** The crankshaft axis: horizontal and perpendicular to the cylinder, so the shaft enters from the sides. */
    public static Axis shaftAxis(Direction facing) {
        return facing.getClockWise().getAxis();
    }

    @Override
    public Axis getRotationAxis(BlockState state) {
        return shaftAxis(state.getValue(HORIZONTAL_FACING));
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    /** Whether {@code pipe} is a brass pipe that runs across a compressor's front facing {@code facing}. */
    public static boolean canClamp(Direction facing, BlockState pipe) {
        return PneumaticNetwork.isPipe(pipe) && pipe.getValue(RotatedPillarBlock.AXIS) == shaftAxis(facing);
    }

    public static boolean isClampedAt(BlockGetter level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(HORIZONTAL_FACING);
        return canClamp(facing, level.getBlockState(pos.relative(facing)));
    }

    /**
     * Faces a neighbouring pipe that runs across one of the compressor's horizontal sides, preferring the one
     * that was clicked. Otherwise the shaft lines up with a neighbouring shaft if there is one, and failing that
     * the cylinder points away from the player.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();

        Direction facing = null;
        Direction clicked = context.getClickedFace().getOpposite();
        if (clicked.getAxis().isHorizontal() && canClamp(clicked, level.getBlockState(pos.relative(clicked)))) {
            facing = clicked;
        } else {
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                if (canClamp(direction, level.getBlockState(pos.relative(direction)))) {
                    facing = direction;
                    break;
                }
            }
        }
        if (facing == null) {
            Direction shaftSide = getPreferredHorizontalFacing(context);
            facing = shaftSide != null ? shaftSide.getClockWise() : context.getHorizontalDirection();
        }

        BlockState state = defaultBlockState().setValue(HORIZONTAL_FACING, facing);
        return state.setValue(CLAMPED, isClampedAt(level, pos, state));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        state = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        Direction facing = state.getValue(HORIZONTAL_FACING);
        return direction == facing ? state.setValue(CLAMPED, canClamp(facing, neighborState)) : state;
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
