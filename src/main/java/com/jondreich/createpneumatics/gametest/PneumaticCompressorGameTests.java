package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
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

    /** A motor-driven compressor standing on a terminal fills the terminal's pipe run with AIR. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void compressorFillsTerminalRun(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        BlockPos compressor = CompressorRigs.onTop(helper, terminal, 64, false);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.succeedWhen(() -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (!be.isConnected()) helper.fail("Compressor did not couple onto the terminal below it", compressor);
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null) helper.fail("Terminal run was not found", pipe);
            double air = PneumaticNetworkData.get(level).getAir(network);
            if (air <= 0.0) helper.fail("Compressor has not added any AIR yet");
            if (air > 30.0 + 1e-6) helper.fail("AIR exceeded the 3-pipe run's capacity: " + air);
        });
    }

    /** Without an adjacent air block the compressor stays idle even while spinning. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void compressorRequiresAdjacentAir(GameTestHelper helper) {
        BlockPos terminal = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        terminalWithRun(helper, terminal);
        BlockPos compressor = CompressorRigs.onTop(helper, terminal, 64, true);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.runAfterDelay(60, () -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing", compressor);
            double air = PneumaticNetworkData.get(level).getAir(PneumaticNetwork.scan(level, absPipe));
            if (air > 1.0e-6) helper.fail("Blocked compressor should not add AIR, got " + air);
            helper.succeed();
        });
    }

    /** Compressors no longer feed pipes: one pointed straight at a pipe couples onto nothing and adds no AIR. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void compressorIgnoresPipes(GameTestHelper helper) {
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 0);
        for (int x = 1; x <= 3; x++) helper.setBlock(new BlockPos(x, 1, 0), xPipe());
        CompressorRigs.place(helper, compressor, Direction.NORTH, true);
        CompressorRigs.drive(helper, compressor.east(), Direction.WEST, 64);

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.runAfterDelay(60, () -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing", compressor);
            if (be.isConnected() || helper.getBlockState(compressor).getValue(PneumaticCompressorBlock.CONNECTED))
                helper.fail("Compressor claims to couple onto a pipe", compressor);
            double air = PneumaticNetworkData.get(level).getAir(PneumaticNetwork.scan(level, absPipe));
            if (air > 1.0e-6) helper.fail("A pipe in front of a compressor should get no AIR, got " + air);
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

    /** The crankshaft passes through both sides, so one motor drives a row of compressors on neighbouring terminals. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void chainedCompressorsShareOneShaft(GameTestHelper helper) {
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
            if (PneumaticNetworkData.get(level).getAir(PneumaticNetwork.scan(level, absPipe)) <= 0.0)
                helper.fail("The chained compressors have not added any AIR yet");
        });
    }

    /** A terminal at {@code terminal} with its pipe east and a 3-pipe run along X beyond it. */
    static void terminalWithRun(GameTestHelper helper, BlockPos terminal) {
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        for (int i = 1; i <= 3; i++) helper.setBlock(terminal.east(i), xPipe());
    }

    /**
     * A compressor holds its run at the pressure its RPM sets: a full run with a 32 RPM compressor bleeds
     * down to 4 AIR/pipe and stays there instead of sitting at the maximum.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void rpmSetsRunPressure(GameTestHelper helper) {
        double target = PneumaticMath.targetAirPerPipe(PneumaticMath.compressorPowerFraction(32));
        if (Math.abs(target - 4) > 1.0e-9) helper.fail("32 RPM should hold 4 AIR/pipe, got " + target);
        if (PneumaticMath.targetAirPerPipe(PneumaticMath.compressorPowerFraction(128)) != PneumaticConstants.MAX_AIR_PER_PIPE)
            helper.fail("Full RPM should hold the maximum pressure");
        if (PneumaticMath.targetAirPerPipe(0) != 0) helper.fail("A stopped compressor should hold nothing");

        BlockPos terminal = new BlockPos(1, 1, 1);
        for (int x = 2; x <= 4; x++) helper.setBlock(new BlockPos(x, 1, 1), xPipe());
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH));
        CompressorRigs.onTop(helper, terminal, 32, false);

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(new BlockPos(2, 1, 1)));
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        data.setAir(network, PneumaticMath.capacity(network.pipeCount()));
        helper.succeedWhen(() -> {
            double density = PneumaticMath.airPerPipe(data.getAir(network), network.pipeCount());
            if (Math.abs(density - target) > 0.01)
                helper.fail("Run should settle at " + target + " AIR/pipe, reads " + density);
        });
    }

    /** With no compressor driving it, a run bleeds BLEED_AIR_PER_PIPE_PER_SECOND per pipe until empty. */
    @GameTest(template = "empty_7x3x3")
    public static void idleRunBleeds(GameTestHelper helper) {
        for (int x = 2; x <= 4; x++) helper.setBlock(new BlockPos(x, 1, 1), xPipe());
        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(new BlockPos(2, 1, 1)));
        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        double full = PneumaticMath.capacity(network.pipeCount());
        data.setAir(network, full);
        helper.runAfterDelay(20, () -> {
            double expected = full - PneumaticConstants.BLEED_AIR_PER_PIPE_PER_SECOND * network.pipeCount();
            double perTick = PneumaticConstants.BLEED_AIR_PER_PIPE_PER_SECOND * network.pipeCount() / 20.0;
            double air = data.getAir(network);
            if (Math.abs(air - expected) > perTick + 1.0e-9)
                helper.fail("After one idle second the run should hold about " + expected + " AIR, got " + air);
            helper.succeed();
        });
    }

    static BlockState xPipe() {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
    }
}
