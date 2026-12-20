package com.jondreich.createpneumatics.block;

import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlockEntities;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.filter.PackageFilterItem;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.foundation.block.IBE;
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
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;

import java.util.EnumMap;
import java.util.Map;

/**
 * Player-facing endpoint for a pressurized tube run, shaped as an upright brass teller cabinet.
 * Buffers Create packages and sends them to a terminal whose address filter matches; right-click
 * with an address filter to configure, with a package to insert, or empty-handed/shift to extract.
 * A terminal attaches to one pipe at a time: {@code facing} points towards it (any face but the door)
 * and {@code connected} is set while a pipe is there, which shows the collar; other adjacent pipes are
 * ignored until the attached one is removed. {@code front} is the horizontal side the door is on; {@code port_<dir>} is set where an adjacent Packager's
 * hatch points at the terminal. Compressors couple onto any other face; the door avoids them.
 */
public class PneumaticTerminalBlock extends Block implements IBE<PneumaticTerminalBlockEntity>, IWrenchable {
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    public static final DirectionProperty FRONT = DirectionProperty.create("front", Direction.Plane.HORIZONTAL);
    public static final BooleanProperty CONNECTED = BooleanProperty.create("connected");
    public static final Map<Direction, BooleanProperty> PORTS = new EnumMap<>(Direction.class);
    static {
        for (Direction direction : Direction.values()) {
            PORTS.put(direction, BooleanProperty.create("port_" + direction.getSerializedName()));
        }
    }

    public PneumaticTerminalBlock(Properties properties) {
        super(properties);
        BlockState state = defaultBlockState().setValue(FACING, Direction.NORTH).setValue(FRONT, Direction.SOUTH)
                .setValue(CONNECTED, false);
        for (BooleanProperty port : PORTS.values()) state = state.setValue(port, false);
        registerDefaultState(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, FRONT, CONNECTED);
        PORTS.values().forEach(builder::add);
        super.createBlockStateDefinition(builder);
    }

    /** The door side: {@code preferred} unless the pipe is there, then the next free side clockwise. */
    public static Direction doorSide(Direction pipe, Direction preferred) {
        return preferred == pipe ? preferred.getClockWise() : preferred;
    }

    /**
     * The door side for a terminal at {@code pos}: {@code preferred} if it is free, otherwise the next side
     * clockwise that is neither the pipe side nor coupled to a compressor. Falls back to avoiding just the pipe.
     */
    public static Direction doorSide(BlockGetter level, BlockPos pos, Direction pipe, Direction preferred) {
        Direction side = preferred;
        for (int i = 0; i < 4; i++) {
            if (side != pipe && !hasCompressorOn(level, pos, side)) return side;
            side = side.getClockWise();
        }
        return doorSide(pipe, preferred);
    }

    /** Whether a compressor on {@code side} of the terminal points its cylinder at it. */
    public static boolean hasCompressorOn(BlockGetter level, BlockPos pos, Direction side) {
        BlockState neighbor = level.getBlockState(pos.relative(side));
        return neighbor.getBlock() instanceof PneumaticCompressorBlock
                && neighbor.getValue(PneumaticCompressorBlock.FACING) == side.getOpposite();
    }

    /** Whether {@code neighbor}, found on {@code side} of the terminal, is a Packager whose hatch points at it. */
    public static boolean isPackagerHatchFacing(BlockState neighbor, Direction side) {
        return neighbor.getBlock() instanceof PackagerBlock
                && neighbor.hasProperty(PackagerBlock.FACING)
                && neighbor.getValue(PackagerBlock.FACING) == side.getOpposite();
    }

    /** The side the terminal's pipe is attached on, or {@code null} while no pipe is there. */
    public static Direction pipeSide(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof PneumaticTerminalBlock)) return null;
        Direction facing = state.getValue(FACING);
        return PneumaticNetwork.isPipe(level.getBlockState(pos.relative(facing))) ? facing : null;
    }

    /** Whether the terminal at {@code pos} is attached to the pipe on its {@code side}. */
    public static boolean attachesOn(BlockGetter level, BlockPos pos, Direction side) {
        return pipeSide(level, pos) == side;
    }

    /**
     * Keeps the single pipe attachment up to date: the current pipe while it stays, otherwise the first adjacent
     * pipe (moving the door off that side), otherwise none.
     */
    public static BlockState withPipe(BlockState state, BlockGetter level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        if (PneumaticNetwork.isPipe(level.getBlockState(pos.relative(facing)))) return state.setValue(CONNECTED, true);
        for (Direction side : Direction.values()) {
            if (!PneumaticNetwork.isPipe(level.getBlockState(pos.relative(side)))) continue;
            return state.setValue(FACING, side).setValue(CONNECTED, true)
                    .setValue(FRONT, doorSide(level, pos, side, state.getValue(FRONT)));
        }
        return state.setValue(CONNECTED, false);
    }

    private static BlockState withPorts(BlockState state, BlockGetter level, BlockPos pos) {
        for (Direction side : Direction.values()) {
            state = state.setValue(PORTS.get(side), isPackagerHatchFacing(level.getBlockState(pos.relative(side)), side));
        }
        return state;
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                     LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
        state = state.setValue(PORTS.get(direction), isPackagerHatchFacing(neighborState, direction));
        return withPipe(state, level, pos);
    }

    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction front = state.getValue(FRONT);
        Direction pipe = pipeSide(level, pos);
        for (int i = 0; i < 4; i++) {
            front = front.getClockWise();
            if (front != pipe && !hasCompressorOn(level, pos, front)) break;
        }
        if (!level.isClientSide) {
            level.setBlock(pos, state.setValue(FRONT, front), Block.UPDATE_ALL);
            IWrenchable.playRotateSound(level, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
        super.triggerEvent(state, level, pos, id, param);
        var be = level.getBlockEntity(pos);
        return be != null && be.triggerEvent(id, param);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction clickedFace = context.getClickedFace();
        BlockPos clickedPos = pos.relative(clickedFace.getOpposite());

        Direction towardsPlayer = context.getHorizontalDirection().getOpposite();
        Direction pipe = null;
        // If placed against a pipe, attach to it directly; otherwise to any adjacent pipe.
        if (PneumaticNetwork.isPipe(level.getBlockState(clickedPos))) {
            pipe = clickedFace.getOpposite();
        } else {
            for (Direction direction : Direction.values()) {
                if (PneumaticNetwork.isPipe(level.getBlockState(pos.relative(direction)))) {
                    pipe = direction;
                    break;
                }
            }
        }
        // With no pipe yet, the first one placed next to it attaches (see withPipe).
        boolean connected = pipe != null;
        if (pipe == null) pipe = towardsPlayer.getOpposite();
        Direction front = connected ? doorSide(level, pos, pipe, towardsPlayer) : doorSide(level, pos, null, towardsPlayer);
        BlockState state = defaultBlockState().setValue(FACING, pipe).setValue(FRONT, front).setValue(CONNECTED, connected);
        return withPorts(state, level, pos);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        BlockState rotated = state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
                .setValue(FRONT, rotation.rotate(state.getValue(FRONT)));
        for (Direction side : Direction.values()) {
            rotated = rotated.setValue(PORTS.get(rotation.rotate(side)), state.getValue(PORTS.get(side)));
        }
        return rotated;
    }

    @Override
    @SuppressWarnings("deprecation")
    public BlockState mirror(BlockState state, Mirror mirror) {
        BlockState mirrored = state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(FRONT, mirror.mirror(state.getValue(FRONT)));
        for (Direction side : Direction.values()) {
            mirrored = mirrored.setValue(PORTS.get(mirror.mirror(side)), state.getValue(PORTS.get(side)));
        }
        return mirrored;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                              Player player, InteractionHand hand, BlockHitResult hitResult) {
        // Let the wrench item handle turning the door and picking the terminal up.
        if (AllItems.WRENCH.isIn(stack)) return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        if (!(level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // Sneak-use remains a quick hand extract from the single door slot.
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            return extractFirst(terminal, player)
                    ? ItemInteractionResult.SUCCESS
                    : ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        // Legacy quick shortcuts: a Package Filter still sets the address; a package still inserts.
        if (stack.getItem() instanceof PackageFilterItem) {
            if (!level.isClientSide) {
                String address = PackageItem.getAddress(stack);
                terminal.setAddressFilter(address.isBlank() ? "*" : address);
            }
            return ItemInteractionResult.SUCCESS;
        }

        if (PackageItem.isPackage(stack)) {
            if (level.isClientSide) return ItemInteractionResult.SUCCESS;
            ItemStack remainder = ItemHandlerHelper.insertItemStacked(
                    terminal.getItemHandler(null), stack.copy(), false);
            if (remainder.getCount() == stack.getCount()) {
                return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            }
            if (!player.isCreative()) {
                player.setItemInHand(hand, remainder);
            }
            terminal.setChanged();
            terminal.openDoor();
            return ItemInteractionResult.SUCCESS;
        }

        return openTerminal(level, pos, player);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal)) {
            return InteractionResult.PASS;
        }
        if (player.isShiftKeyDown()) {
            if (level.isClientSide) return InteractionResult.SUCCESS;
            return extractFirst(terminal, player) ? InteractionResult.SUCCESS : InteractionResult.PASS;
        }
        return openTerminal(level, pos, player).result();
    }

    private static ItemInteractionResult openTerminal(Level level, BlockPos pos, Player player) {
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        if (level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal) {
            player.openMenu(terminal, pos);
            return ItemInteractionResult.SUCCESS;
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Moves the first non-empty buffer stack into the player's inventory (or drops it if full). */
    private static boolean extractFirst(PneumaticTerminalBlockEntity terminal, Player player) {
        ItemStackHandler inventory = terminal.getItemHandler(null);
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) continue;
            ItemStack extracted = inventory.extractItem(slot, stack.getCount(), false);
            if (extracted.isEmpty()) continue;
            player.getInventory().placeItemBackInInventory(extracted);
            terminal.setChanged();
            terminal.openDoor();
            return true;
        }
        return false;
    }

    @Override
    public boolean hasAnalogOutputSignal(BlockState state) {
        return true;
    }

    @Override
    public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof PneumaticTerminalBlockEntity terminal)) return 0;
        return ItemHandlerHelper.calcRedstoneFromInventory(terminal.getItemHandler(null));
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
        IBE.onRemove(state, level, pos, newState);
    }

    @Override
    public Class<PneumaticTerminalBlockEntity> getBlockEntityClass() {
        return PneumaticTerminalBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends PneumaticTerminalBlockEntity> getBlockEntityType() {
        return ModBlockEntities.PNEUMATIC_TERMINAL.get();
    }
}
