package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.kinetics.base.DirectionalKineticBlock;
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
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

import java.util.ArrayList;
import java.util.List;

/**
 * Kinetic compressor built like a small brass steam engine. Its cylinder points at the {@code facing} side,
 * where it couples onto a Pneumatic Terminal (on any terminal face but the door and the pipe). A crankshaft
 * runs straight through it; the shaft is always horizontal and perpendicular to the cylinder. When the
 * cylinder points up or down, {@code shaft_x} picks whether the shaft runs along X or Z.
 *
 * <p>Turning at positive RPM it pushes: its terminal sends packages. At negative RPM it sucks: its terminal
 * receives them. Either way its absolute RPM, capped at 256, adds to the supply of the terminal's pipe run,
 * provided at least one of its three small air intake faces (all faces except {@code facing} and the shaft
 * faces) has an adjacent air block.
 */
public class PneumaticCompressorBlock extends DirectionalKineticBlock implements IBE<PneumaticCompressorBlockEntity> {
    /** The cylinder is coupled onto a terminal, so the model draws the neck and flange into it. */
    public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");
    /** For a vertical cylinder: shaft along X (true) or Z (false). Ignored when the cylinder is horizontal. */
    public static final BooleanProperty SHAFT_X = BooleanProperty.create("shaft_x");

    public PneumaticCompressorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState()
                .setValue(FACING, Direction.NORTH)
                .setValue(CONNECTED, false)
                .setValue(SHAFT_X, true));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CONNECTED, SHAFT_X);
    }

    /** The crankshaft axis: horizontal and perpendicular to the cylinder, so the shaft enters from the sides. */
    public static Axis shaftAxis(Direction facing, boolean shaftX) {
        if (facing.getAxis().isVertical()) return shaftX ? Axis.X : Axis.Z;
        return facing.getClockWise().getAxis();
    }

    public static Axis shaftAxis(BlockState state) {
        return shaftAxis(state.getValue(FACING), state.getValue(SHAFT_X));
    }

    /**
     * The three faces that carry small air intake ports: every face except the terminal-facing side and
     * the two shaft sides. For a horizontal compressor these are the back, top and bottom; for a vertical
     * one they are its top/bottom (away from the terminal) and the two sides perpendicular to the shaft.
     */
    public static List<Direction> intakeFaces(BlockState state) {
        Direction facing = state.getValue(FACING);
        Axis shaft = shaftAxis(state);
        List<Direction> faces = new ArrayList<>(3);
        for (Direction direction : Direction.values()) {
            if (direction != facing && direction.getAxis() != shaft) faces.add(direction);
        }
        return faces;
    }

    /** True when {@code face} is one of the three small air intake faces. */
    public static boolean isIntakeFace(BlockState state, Direction face) {
        return face != state.getValue(FACING) && face.getAxis() != shaftAxis(state);
    }

    @Override
    public Axis getRotationAxis(BlockState state) {
        return shaftAxis(state);
    }

    @Override
    public boolean hasShaftTowards(LevelReader world, BlockPos pos, BlockState state, Direction face) {
        return face.getAxis() == getRotationAxis(state);
    }

    /**
     * Whether a compressor whose cylinder points along {@code facing} can couple onto {@code terminal}: it must
     * be a terminal and the touched face must be neither its door nor the side its pipe is attached on.
     */
    public static boolean canConnect(Direction facing, BlockState terminal) {
        if (!(terminal.getBlock() instanceof PneumaticTerminalBlock)) return false;
        Direction side = facing.getOpposite();
        return side != terminal.getValue(PneumaticTerminalBlock.FRONT)
                && !(terminal.getValue(PneumaticTerminalBlock.CONNECTED)
                        && side == terminal.getValue(PneumaticTerminalBlock.FACING));
    }

    public static boolean isConnectedAt(BlockGetter level, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        return canConnect(facing, level.getBlockState(pos.relative(facing)));
    }

    /**
     * Faces a neighbouring terminal it can couple onto, preferring the one that was clicked. Otherwise the shaft
     * lines up with a neighbouring shaft if there is one, and failing that the cylinder points away from the player.
     */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction horizontal = context.getHorizontalDirection();
        boolean shaftX = horizontal.getClockWise().getAxis() == Axis.X;

        Direction facing = null;
        Direction clicked = context.getClickedFace().getOpposite();
        if (canConnect(clicked, level.getBlockState(pos.relative(clicked)))) {
            facing = clicked;
        } else {
            for (Direction direction : Direction.values()) {
                if (canConnect(direction, level.getBlockState(pos.relative(direction)))) {
                    facing = direction;
                    break;
                }
            }
        }
        if (facing == null) {
            Direction shaftSide = getPreferredFacing(context);
            if (shaftSide != null && shaftSide.getAxis().isHorizontal()) {
                facing = shaftSide.getClockWise();
            } else {
                facing = horizontal;
            }
        } else if (facing.getAxis().isVertical()) {
            // Line a vertical compressor's shaft up with a neighbouring shaft, if any.
            Direction shaftSide = getPreferredFacing(context);
            if (shaftSide != null && shaftSide.getAxis().isHorizontal()) shaftX = shaftSide.getAxis() == Axis.X;
        }

        BlockState state = defaultBlockState().setValue(FACING, facing).setValue(SHAFT_X, shaftX);
        return state.setValue(CONNECTED, isConnectedAt(level, pos, state));
    }

    /**
     * Wrenching a vertical compressor on its top or bottom swaps the shaft between X and Z. Wrenching any other
     * face turns the cylinder a quarter turn around that face, keeping the shaft where it was when possible.
     */
    @Override
    public BlockState getRotatedBlockState(BlockState state, Direction targetedFace) {
        Direction facing = state.getValue(FACING);
        if (facing.getAxis().isVertical() && targetedFace.getAxis().isVertical()) {
            return state.setValue(SHAFT_X, !state.getValue(SHAFT_X));
        }
        if (facing.getAxis() == targetedFace.getAxis()) return state;
        Axis shaft = shaftAxis(state);
        Direction turned = facing.getClockWise(targetedFace.getAxis());
        return state.setValue(FACING, turned).setValue(SHAFT_X, shaft == Axis.X);
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        state = super.updateShape(state, direction, neighborState, level, pos, neighborPos);
        Direction facing = state.getValue(FACING);
        return direction == facing ? state.setValue(CONNECTED, canConnect(facing, neighborState)) : state;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState rotated = super.rotate(state, rotation);
        if (state.getValue(FACING).getAxis().isVertical()
                && (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90)) {
            rotated = rotated.setValue(SHAFT_X, !state.getValue(SHAFT_X));
        }
        return rotated;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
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
