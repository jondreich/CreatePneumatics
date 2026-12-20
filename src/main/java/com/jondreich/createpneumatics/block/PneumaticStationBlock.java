package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticStationBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.IBE;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.EnumMap;
import java.util.Map;

/**
 * Inline package station: a bulky brass section of a pressurized run, like the gauge, with a door on one
 * side. It joins other tube cells only along {@code axis} and counts as two cells of tube length. Packages
 * matching its Package Filter stop here and drop out through the {@code door}, which never faces along the
 * axis; a wrench turns the door a quarter turn around the axis. Its {@code power} is the redstone signal
 * it gives on every side and to comparators: 15 while it holds a package, and a 2 redstone tick pulse
 * for each package that goes through it (15 when one drops out of the door, 1 when one passes by).
 */
public class PneumaticStationBlock extends Block implements IBE<PneumaticStationBlockEntity>, IWrenchable {
    public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
    public static final DirectionProperty DOOR = DirectionProperty.create("door");
    /** A pipe leads straight away from the door, so the doorway becomes a collar the pipe joins. */
    public static final BooleanProperty DOOR_PIPE = BooleanProperty.create("door_pipe");
    /** The redstone signal the station gives; see the class comment. */
    public static final IntegerProperty POWER = BlockStateProperties.POWER;

    private static final Map<Direction.Axis, VoxelShape> SHAPES = new EnumMap<>(Direction.Axis.class);

    static {
        // The gauge's 12x12 body between 10x10 collars that line up with the glass pipe's rims.
        SHAPES.put(Direction.Axis.Y, Shapes.or(Block.box(2, 2, 2, 14, 14, 14), Block.box(3, 0, 3, 13, 16, 13)));
        SHAPES.put(Direction.Axis.X, Shapes.or(Block.box(2, 2, 2, 14, 14, 14), Block.box(0, 3, 3, 16, 13, 13)));
        SHAPES.put(Direction.Axis.Z, Shapes.or(Block.box(2, 2, 2, 14, 14, 14), Block.box(3, 3, 0, 13, 13, 16)));
    }

    public PneumaticStationBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.X).setValue(DOOR, Direction.DOWN)
                .setValue(DOOR_PIPE, false).setValue(POWER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(AXIS, DOOR, DOOR_PIPE, POWER);
    }

    /** The door a station along {@code axis} starts with: down in a horizontal run, else towards {@code facingPlayer}. */
    public static Direction defaultDoor(Direction.Axis axis, Direction facingPlayer) {
        if (axis.isHorizontal()) return Direction.DOWN;
        return facingPlayer.getAxis().isHorizontal() ? facingPlayer : Direction.NORTH;
    }

    /** Lines up with a run as the gauge does, with the door down in a horizontal run or facing the player in a vertical one. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction.Axis axis = placementAxis(context);
        Direction door = defaultDoor(axis, context.getHorizontalDirection().getOpposite());
        return withDoorPipe(defaultBlockState().setValue(AXIS, axis).setValue(DOOR, door),
                context.getLevel(), context.getClickedPos());
    }

    /** Whether {@code neighbour}, in front of a door facing {@code door}, is a pipe leading straight away from it. */
    public static boolean pipeLeadsFromDoor(BlockState neighbour, Direction door) {
        return PneumaticNetwork.isPipe(neighbour) && neighbour.getValue(RotatedPillarBlock.AXIS) == door.getAxis();
    }

    /** Sets {@link #DOOR_PIPE} from the block in front of the door. */
    public static BlockState withDoorPipe(BlockState state, BlockGetter level, BlockPos pos) {
        Direction door = state.getValue(DOOR);
        return state.setValue(DOOR_PIPE, pipeLeadsFromDoor(level.getBlockState(pos.relative(door)), door));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbourState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighbourPos) {
        if (direction != state.getValue(DOOR)) return state;
        return state.setValue(DOOR_PIPE, pipeLeadsFromDoor(neighbourState, direction));
    }

    private static Direction.Axis placementAxis(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        if (PneumaticNetwork.pipeConnectsTo(level.getBlockState(pos.relative(clickedFace.getOpposite())), clickedFace))
            return clickedFace.getAxis();
        for (Direction direction : context.getNearestLookingDirections()) {
            if (PneumaticNetwork.pipeConnectsTo(level.getBlockState(pos.relative(direction)), direction))
                return direction.getAxis();
        }
        return clickedFace.getAxis();
    }

    /** The door turned a quarter turn around the station's axis. */
    public static BlockState turnDoor(BlockState state) {
        return state.setValue(DOOR, state.getValue(DOOR).getCounterClockWise(state.getValue(AXIS)));
    }

    /** A wrench turns the door a quarter turn around the pipe; sneak-wrenching picks the station up. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        if (!level.isClientSide) {
            level.setBlockAndUpdate(context.getClickedPos(), withDoorPipe(turnDoor(state), level, context.getClickedPos()));
            IWrenchable.playRotateSound(level, context.getClickedPos());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        Direction.Axis axis = RotatedPillarBlock.rotatePillar(state, rotation).getValue(AXIS);
        return state.setValue(AXIS, axis).setValue(DOOR, rotation.rotate(state.getValue(DOOR)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.setValue(DOOR, mirror.mirror(state.getValue(DOOR)));
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return state.getValue(POWER);
    }

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        return state.getValue(POWER);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(AXIS));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<PneumaticStationBlockEntity> getBlockEntityClass() {
        return PneumaticStationBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticStationBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_STATION.get();
    }
}
