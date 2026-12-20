package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/** Placement, pipe attachment, wrench and Packager pairing of the upright teller-cabinet terminal. */
@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticTerminalGameTests {

    /** The door faces the player, except when the pipe is there: then it moves to the next side clockwise. */
    @GameTest(template = "empty_7x3x3")
    public static void terminalDoorAvoidsPipe(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(terminal.below(), Blocks.STONE);
        for (Direction pipeSide : Direction.Plane.HORIZONTAL) {
            BlockPos pipe = terminal.relative(pipeSide);
            placePipe(helper, pipe, pipeSide.getAxis());

            // Player standing on the pipe's side: the door would land on the pipe, so it turns clockwise.
            BlockState blocked = placementState(helper, terminal, pipeSide);
            expect(helper, blocked, pipeSide, pipeSide.getClockWise());
            // Player on any other side: the door faces them.
            for (Direction playerSide : Direction.Plane.HORIZONTAL) {
                if (playerSide == pipeSide) continue;
                expect(helper, placementState(helper, terminal, playerSide), pipeSide, playerSide);
            }
            helper.setBlock(pipe, Blocks.AIR);
        }
        helper.succeed();
    }

    /** A vertical pipe leaves every horizontal side free, so the cabinet stays upright facing the player. */
    @GameTest(template = "empty_7x3x3")
    public static void terminalStaysUprightOnVerticalPipe(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(terminal.below(), Blocks.STONE);
        placePipe(helper, terminal.above(), Direction.Axis.Y);
        for (Direction playerSide : Direction.Plane.HORIZONTAL) {
            expect(helper, placementState(helper, terminal, playerSide), Direction.UP, playerSide);
        }
        helper.succeed();
    }

    /** The wrench turns the door clockwise, skips the pipe's face, and never takes a package out. */
    @GameTest(template = "empty_7x3x3")
    public static void terminalWrenchTurnsDoor(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        placePipe(helper, terminal.east(), Direction.Axis.X);
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        PneumaticTerminalBlockEntity be = (PneumaticTerminalBlockEntity) helper.getBlockEntity(terminal);
        be.getItemHandler(null).setStackInSlot(0, PackageStyles.getDefaultBox());

        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack wrench = AllItems.WRENCH.asStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
        BlockPos abs = helper.absolutePos(terminal);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);

        BlockState state = helper.getBlockState(terminal);
        ItemInteractionResult result = state.useItemOn(wrench, helper.getLevel(), player, InteractionHand.MAIN_HAND, hit);
        if (result != ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION)
            helper.fail("Wrench should go to the wrench item, got " + result, terminal);

        // North turns clockwise to east, which is the pipe, so the door goes on to south.
        ((PneumaticTerminalBlock) state.getBlock()).onWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        Direction front = helper.getBlockState(terminal).getValue(PneumaticTerminalBlock.FRONT);
        if (front != Direction.SOUTH) helper.fail("Wrench should skip the pipe side; door is now " + front, terminal);
        if (be.getItemHandler(null).getStackInSlot(0).isEmpty())
            helper.fail("Wrenching took the buffered package out", terminal);
        helper.succeed();
    }

    /** The door never ends up on a side a compressor is coupled onto, when placed or when wrenched. */
    @GameTest(template = "empty_7x3x3")
    public static void terminalDoorAvoidsCompressors(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        placePipe(helper, terminal.east(), Direction.Axis.X);
        helper.setBlock(terminal.west(), ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.FACING, Direction.EAST));

        // The player stands west, behind the compressor, so the door moves on clockwise to north.
        // Give the click a solid floor, or the placement would replace the air below instead.
        helper.setBlock(terminal.below(), Blocks.STONE);
        expect(helper, placementState(helper, terminal, Direction.WEST), Direction.EAST, Direction.NORTH);

        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setItemInHand(InteractionHand.MAIN_HAND, AllItems.WRENCH.asStack());
        BlockPos abs = helper.absolutePos(terminal);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(abs), Direction.UP, abs, false);
        BlockState state = helper.getBlockState(terminal);
        // South turns clockwise to west, where the compressor is, so the door goes on to north.
        ((PneumaticTerminalBlock) state.getBlock()).onWrenched(state, new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
        Direction front = helper.getBlockState(terminal).getValue(PneumaticTerminalBlock.FRONT);
        if (front != Direction.NORTH) helper.fail("Wrench should skip the compressor side; door is now " + front, terminal);
        helper.succeed();
    }

    /**
     * A Packager placed between a chest and a terminal keeps the chest as its inventory and points its
     * hatch at the terminal, which opens a port on that face; the port closes when the Packager goes.
     */
    @GameTest(template = "empty_7x3x3")
    public static void packagerPointsHatchAtTerminal(GameTestHelper helper) {
        BlockPos chest = new BlockPos(1, 1, 1);
        BlockPos packager = new BlockPos(2, 1, 1);
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(chest, Blocks.CHEST);
        placePipe(helper, terminal.east(), Direction.Axis.X);
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH));

        // The player looks east, at the terminal, so the terminal is the first neighbour the Packager checks.
        helper.setBlock(packager.below(), Blocks.STONE);
        BlockState placed = AllBlocks.PACKAGER.get().getStateForPlacement(placeContext(helper, packager, Direction.EAST));
        if (placed == null) helper.fail("Packager refused placement", packager);
        Direction hatch = placed.getValue(PackagerBlock.FACING);
        if (hatch != Direction.EAST)
            helper.fail("Packager should point its hatch at the terminal (east), not " + hatch, packager);
        helper.setBlock(packager, placed);

        if (!helper.getBlockState(terminal).getValue(PneumaticTerminalBlock.PORTS.get(Direction.WEST)))
            helper.fail("Terminal did not open a port for the Packager's hatch", terminal);
        helper.setBlock(packager, Blocks.AIR);
        if (helper.getBlockState(terminal).getValue(PneumaticTerminalBlock.PORTS.get(Direction.WEST)))
            helper.fail("Terminal kept its port after the Packager was removed", terminal);
        helper.succeed();
    }

    /** The single door slot is a real inventory: a comparator reads 0 empty and 15 occupied. */
    @GameTest(template = "empty")
    public static void terminalComparatorReadsDoorSlot(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));
        PneumaticTerminalBlockEntity be = helper.getBlockEntity(terminal);
        BlockState state = helper.getBlockState(terminal);
        if (!state.hasAnalogOutputSignal())
            helper.fail("Terminal should expose an analog output for comparators", terminal);
        if (state.getAnalogOutputSignal(helper.getLevel(), helper.absolutePos(terminal)) != 0)
            helper.fail("Empty terminal should output comparator signal 0", terminal);

        be.getItemHandler(null).setStackInSlot(0, PackageStyles.getDefaultBox());
        int occupied = state.getAnalogOutputSignal(helper.getLevel(), helper.absolutePos(terminal));
        if (occupied != 15)
            helper.fail("Occupied single door slot should output comparator signal 15, got " + occupied, terminal);

        be.getItemHandler(null).setStackInSlot(0, ItemStack.EMPTY);
        if (state.getAnalogOutputSignal(helper.getLevel(), helper.absolutePos(terminal)) != 0)
            helper.fail("Comparator signal should return to 0 after the door slot is emptied", terminal);
        helper.succeed();
    }

    /** The item handler is hidden from sideless lookups but offered on every side. */
    @GameTest(template = "empty_7x3x3")
    public static void terminalHidesSidelessItemHandler(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState());
        BlockPos abs = helper.absolutePos(terminal);
        if (helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, abs, null) != null)
            helper.fail("Sideless item handler lookup should find nothing", terminal);
        for (Direction side : Direction.values()) {
            if (helper.getLevel().getCapability(Capabilities.ItemHandler.BLOCK, abs, side) == null)
                helper.fail("No item handler on side " + side, terminal);
        }
        helper.succeed();
    }

    /**
     * A terminal shows no collar until a pipe is placed beside it, then attaches to that one pipe only: a second
     * pipe is ignored until the first is removed, and a pipe on the door side moves the door.
     */
    @GameTest(template = "empty_7x3x3")
    public static void terminalAttachesToOnePipe(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH));
        expectAttached(helper, terminal, null, Direction.SOUTH);

        placePipe(helper, terminal.east(), Direction.Axis.X);
        expectAttached(helper, terminal, Direction.EAST, Direction.SOUTH);
        placePipe(helper, terminal.west(), Direction.Axis.X);
        expectAttached(helper, terminal, Direction.EAST, Direction.SOUTH);
        BlockPos abs = helper.absolutePos(terminal);
        if (!PneumaticNetwork.pipesAdjacentTo(helper.getLevel(), abs).equals(List.of(abs.east())))
            helper.fail("Only the attached pipe should count", terminal);

        helper.setBlock(terminal.east(), Blocks.AIR);
        expectAttached(helper, terminal, Direction.WEST, Direction.SOUTH);
        helper.setBlock(terminal.west(), Blocks.AIR);
        expectAttached(helper, terminal, null, Direction.SOUTH);

        placePipe(helper, terminal.south(), Direction.Axis.Z);
        expectAttached(helper, terminal, Direction.SOUTH, Direction.WEST);
        helper.succeed();
    }

    /** A terminal touching a run on a side it is not attached through is not a destination on that run. */
    @GameTest(template = "empty_7x3x3")
    public static void routesOnlyReachAttachedTerminals(GameTestHelper helper) {
        BlockPos source = new BlockPos(1, 1, 1);
        placePipe(helper, new BlockPos(2, 1, 1), Direction.Axis.X);
        placePipe(helper, new BlockPos(3, 1, 1), Direction.Axis.X);
        helper.setBlock(source, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));

        // The other terminal sits beside the run but is attached to its own pipe to the east.
        BlockPos other = new BlockPos(3, 1, 2);
        placePipe(helper, other.east(), Direction.Axis.X);
        helper.setBlock(other, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH));

        ServerLevel level = helper.getLevel();
        BlockPos sourceAbs = helper.absolutePos(source);
        BlockPos otherAbs = helper.absolutePos(other);
        if (PneumaticNetwork.findRoute(level, sourceAbs, otherAbs::equals).isPresent())
            helper.fail("A terminal attached elsewhere should not be reachable", other);

        // Removing its pipe lets it attach to the run instead.
        helper.setBlock(other.east(), Blocks.AIR);
        expectAttached(helper, other, Direction.NORTH, Direction.SOUTH);
        if (PneumaticNetwork.findRoute(level, sourceAbs, otherAbs::equals).isEmpty())
            helper.fail("The terminal should be reachable once attached to the run", other);
        helper.succeed();
    }

    private static void expectAttached(GameTestHelper helper, BlockPos pos, Direction pipe, Direction front) {
        BlockState state = helper.getBlockState(pos);
        boolean connected = state.getValue(PneumaticTerminalBlock.CONNECTED);
        if (pipe == null ? connected : !connected || state.getValue(PneumaticTerminalBlock.FACING) != pipe)
            helper.fail("Expected pipe " + pipe + ", got " + (connected ? state.getValue(PneumaticTerminalBlock.FACING) : "none"), pos);
        if (state.getValue(PneumaticTerminalBlock.FRONT) != front)
            helper.fail("Expected door " + front + ", got " + state.getValue(PneumaticTerminalBlock.FRONT), pos);
    }

    private static void placePipe(GameTestHelper helper, BlockPos pos, Direction.Axis axis) {
        helper.setBlock(pos, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, axis));
    }

    /** A placement at {@code pos}, clicking the top of the block below it, by a player looking {@code looking}. */
    private static BlockPlaceContext placeContext(GameTestHelper helper, BlockPos pos, Direction looking) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(looking.toYRot());
        // Create's placement orders neighbours by where the head looks.
        player.setYHeadRot(looking.toYRot());
        player.setXRot(0);
        BlockPos below = helper.absolutePos(pos).below();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(below).add(0, 0.5, 0), Direction.UP, below, false);
        return new BlockPlaceContext(player, InteractionHand.MAIN_HAND, ItemStack.EMPTY, hit);
    }

    /** The terminal's placement state for a player standing on {@code playerSide} of it, clicking the floor. */
    private static BlockState placementState(GameTestHelper helper, BlockPos pos, Direction playerSide) {
        Block block = ModBlocks.PNEUMATIC_TERMINAL.get();
        return block.getStateForPlacement(placeContext(helper, pos, playerSide.getOpposite()));
    }

    private static void expect(GameTestHelper helper, BlockState state, Direction pipe, Direction front) {
        Direction facing = state.getValue(PneumaticTerminalBlock.FACING);
        Direction door = state.getValue(PneumaticTerminalBlock.FRONT);
        if (facing != pipe || door != front)
            helper.fail("Expected pipe " + pipe + " and door " + front + ", got pipe " + facing + " and door " + door);
    }
}
