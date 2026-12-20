package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticCompressorGameTests {

    /** A motor-driven compressor supplies its terminal's pipe run with its RPM. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void compressorSuppliesTerminalRun(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        BlockPos compressor = CompressorRigs.onTop(helper, terminal, 64, false);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        double expectedAir = 64.0 / 3.0;
        double expectedSpeed = 2 * Math.sqrt(expectedAir);

        helper.succeedWhen(() -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (!be.isConnected()) helper.fail("Compressor did not couple onto the terminal below it", compressor);
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null || network.pipeCount() != 3)
                helper.fail("Terminal run was not found", pipe);
            double supply = PneumaticNetwork.supplyRpm(level, network);
            if (Math.abs(supply - 64) > 0.1)
                helper.fail("Expected 64 RPM supply, got " + supply);
            double airPerBlock = PneumaticMath.airPerBlock(supply, network.pipeCount());
            if (Math.abs(airPerBlock - expectedAir) > 0.01)
                helper.fail("Expected " + expectedAir + " air/block, got " + airPerBlock);
            double speed = PneumaticMath.carrierSpeed(supply, network.pipeCount());
            if (Math.abs(speed - expectedSpeed) > 0.01)
                helper.fail("Expected " + expectedSpeed + " blocks/s, got " + speed);
        });
    }

    /** Without an adjacent air block the compressor adds no supply, but its rotation still sets flow. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void blockedCompressorAddsNoSupplyButSetsFlow(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        BlockPos compressor = CompressorRigs.onTop(helper, terminal, 64, true);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        BlockPos absTerminal = helper.absolutePos(terminal);

        helper.runAfterDelay(20, () -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing", compressor);
            if (be.hasAdjacentAir(level)) helper.fail("Sealed compressor should have no adjacent air", compressor);
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (PneumaticNetwork.supplyRpm(level, network) > 1.0e-6)
                helper.fail("Blocked compressor should contribute no supply");
            PneumaticCompressorBlockEntity.Flow flow = PneumaticCompressorBlockEntity.flowAt(level, absTerminal);
            if (!flow.pushes() || flow.sucks())
                helper.fail("Sealed compressor should still set pushing flow, got " + flow);
            helper.succeed();
        });
    }

    /** Compressors never feed pipes: one pointed straight at a pipe couples onto nothing and adds no supply. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void compressorIgnoresPipes(GameTestHelper helper) {
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 0);
        for (int x = 1; x <= 3; x++) helper.setBlock(new BlockPos(x, 1, 0), xPipe());
        CompressorRigs.place(helper, compressor, Direction.NORTH, true);
        CompressorRigs.drive(helper, compressor.east(), Direction.WEST, 64);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.runAfterDelay(20, () -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing", compressor);
            if (be.isConnected() || helper.getBlockState(compressor).getValue(PneumaticCompressorBlock.CONNECTED))
                helper.fail("Compressor claims to couple onto a pipe", compressor);
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null) helper.fail("Pipe run was not found", pipe);
            if (PneumaticNetwork.supplyRpm(level, network) > 1.0e-6)
                helper.fail("A pipe in front of a compressor should get no supply");
            helper.succeed();
        });
    }

    /** Compressors couple onto a terminal's top, bottom and free sides, but not its door or attached pipe side. */
    @GameTest(template = "empty_7x3x3")
    public static void compressorCouplesOntoTerminalFaces(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(3, 1, 1);
        helper.setBlock(terminal.east(), xPipe());
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH)
                .setValue(PneumaticTerminalBlock.CONNECTED, true));

        for (Direction side : Direction.values()) {
            if (side == Direction.EAST) continue;
            BlockPos pos = terminal.relative(side);
            CompressorRigs.place(helper, pos, side.getOpposite(), true);
        }

        for (Direction side : Direction.values()) {
            if (side == Direction.EAST) continue;
            BlockPos pos = terminal.relative(side);
            boolean expected = side != Direction.SOUTH && side != Direction.EAST;
            boolean connected = helper.getBlockState(pos).getValue(PneumaticCompressorBlock.CONNECTED);
            if (connected != expected)
                helper.fail("Compressor on the terminal's " + side + " side should "
                        + (expected ? "" : "not ") + "couple onto it", pos);
        }

        // The pipe side only blocks coupling while a pipe is attached there.
        BlockState attached = helper.getBlockState(terminal);
        if (PneumaticCompressorBlock.canConnect(Direction.WEST, attached))
            helper.fail("A compressor should not couple onto the attached pipe side");
        if (!PneumaticCompressorBlock.canConnect(Direction.WEST, attached.setValue(PneumaticTerminalBlock.CONNECTED, false)))
            helper.fail("With no pipe attached, the pipe side should be free for a compressor");
        helper.succeed();
    }

    /** Wrenching a vertical compressor on its top or bottom swaps its shaft between X and Z. */
    @GameTest(template = "empty")
    public static void wrenchSwapsVerticalShaft(GameTestHelper helper) {
        PneumaticCompressorBlock block = ModBlocks.PNEUMATIC_COMPRESSOR.get();
        BlockState down = block.defaultBlockState()
                .setValue(PneumaticCompressorBlock.FACING, Direction.DOWN)
                .setValue(PneumaticCompressorBlock.SHAFT_X, true);
        if (block.getRotationAxis(down) != Direction.Axis.X) helper.fail("Vertical shaft_x compressor should turn along X");

        BlockState swapped = block.getRotatedBlockState(down, Direction.UP);
        if (swapped.getValue(PneumaticCompressorBlock.FACING) != Direction.DOWN
                || block.getRotationAxis(swapped) != Direction.Axis.Z)
            helper.fail("Wrenching the top of a vertical compressor should swap its shaft to Z, got " + swapped);

        BlockState turned = block.getRotatedBlockState(down, Direction.EAST);
        Direction facing = turned.getValue(PneumaticCompressorBlock.FACING);
        if (!facing.getAxis().isHorizontal())
            helper.fail("Wrenching the side of a vertical compressor should lay it horizontal, got " + facing);
        if (block.getRotationAxis(turned).isVertical())
            helper.fail("A compressor's shaft must stay horizontal, got " + block.getRotationAxis(turned));
        helper.succeed();
    }

    /** The crankshaft passes through both sides, so one motor drives a row of compressors whose RPM adds up. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void chainedCompressorsShareOneShaftAndAddSupply(GameTestHelper helper) {
        BlockPos[] terminals = {new BlockPos(1, 1, 1), new BlockPos(2, 1, 1)};
        for (BlockPos terminal : terminals) {
            helper.setBlock(terminal.north(), xPipe());
            helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                    .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH)
                    .setValue(PneumaticTerminalBlock.FRONT, Direction.SOUTH));
            CompressorRigs.place(helper, terminal.above(), Direction.DOWN, true);
        }
        CompressorRigs.drive(helper, new BlockPos(0, 2, 1), Direction.EAST, 64);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(new BlockPos(1, 1, 0));

        helper.succeedWhen(() -> {
            for (BlockPos terminal : terminals) {
                PneumaticCompressorBlockEntity be = helper.getBlockEntity(terminal.above());
                if (be.getSpeed() == 0) helper.fail("Compressor is not driven through the shared shaft", terminal.above());
                if (!be.isConnected()) helper.fail("Compressor is not coupled onto its terminal", terminal.above());
            }
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null || network.pipeCount() != 2)
                helper.fail("Expected a 2-tube shared run");
            double supply = PneumaticNetwork.supplyRpm(level, network);
            if (Math.abs(supply - 128) > 0.2)
                helper.fail("Two 64 RPM compressors on one run should supply 128 RPM, got " + supply);
            // 128 RPM over 2 blocks is 64 air/block, the maximum speed.
            if (Math.abs(PneumaticMath.carrierSpeed(supply, 2) - 16) > 0.01)
                helper.fail("128 RPM over 2 blocks should give the 16 blocks/s maximum");
        });
    }

    /** Changing compressor RPM changes the live supply and package speed on the same run. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void rpmAddsToRunSupply(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        BlockPos compressor = CompressorRigs.onTop(helper, terminal, 32, false);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        BlockPos motor = compressor.east();

        helper.runAfterDelay(10, () -> {
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            double supply = PneumaticNetwork.supplyRpm(level, network);
            if (Math.abs(supply - 32) > 0.2)
                helper.fail("32 RPM compressor should supply 32 RPM, got " + supply);
            if (Math.abs(PneumaticMath.carrierSpeed(supply, 3) - 2 * Math.sqrt(32.0 / 3.0)) > 0.02)
                helper.fail("Unexpected speed for 32 RPM over 3 blocks");

            CompressorRigs.drive(helper, motor, Direction.WEST, 64);
            helper.runAfterDelay(10, () -> {
                PneumaticNetwork.Network updated = PneumaticNetwork.scan(level, absPipe);
                double newSupply = PneumaticNetwork.supplyRpm(level, updated);
                if (Math.abs(newSupply - 64) > 0.2)
                    helper.fail("Changing motor to 64 RPM should supply 64 RPM, got " + newSupply);
                if (PneumaticMath.carrierSpeed(newSupply, 3) <= PneumaticMath.carrierSpeed(32, 3))
                    helper.fail("Higher RPM should give a higher package speed");
                helper.succeed();
            });
        });
    }

    /** A stopped compressor contributes no supply, so the run has zero speed. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void stoppedCompressorAddsNoSupply(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        CompressorRigs.onTop(helper, terminal, 0, false);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);
        helper.runAfterDelay(20, () -> {
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            double supply = PneumaticNetwork.supplyRpm(level, network);
            if (supply > 1.0e-6) helper.fail("Stopped compressor should supply 0 RPM, got " + supply);
            if (PneumaticMath.carrierSpeed(supply, network.pipeCount()) != 0)
                helper.fail("A run with no supply should have 0 speed");
            helper.succeed();
        });
    }

    /** A terminal at {@code terminal} with its pipe east and a 3-pipe run along X beyond it. */
    static void terminalWithRun(GameTestHelper helper, BlockPos terminal) {
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        for (int i = 1; i <= 3; i++) helper.setBlock(terminal.east(i), xPipe());
    }

    static BlockState xPipe() {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    }
}
