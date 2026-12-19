package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticCompressorBlockEntity;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticCompressorGameTests {

    /** A motor-driven compressor clamped across a brass pipe run fills it with AIR. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void compressorFillsPipeRun(GameTestHelper helper) {
        BlockPos compressor = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(1, 1, 0);
        sideOnRig(helper, compressor);
        placePipes(helper, Direction.Axis.X, new BlockPos(0, 1, 0), pipe, new BlockPos(2, 1, 0));

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.succeedWhen(() -> {
            if (!helper.getBlockState(compressor).getValue(PneumaticCompressorBlock.CLAMPED))
                helper.fail("Compressor did not clamp onto the pipe across its front", compressor);
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null) helper.fail("Compressor run was not found", pipe);
            double air = PneumaticNetworkData.get(level).getAir(network);
            if (air <= 0.0) helper.fail("Compressor has not added any AIR yet");
            if (air > 30.0 + 1e-6) helper.fail("AIR exceeded the 3-pipe run's capacity: " + air);
        });
    }

    /** Without an adjacent air block the compressor stays idle even while spinning. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void compressorRequiresAdjacentAir(GameTestHelper helper) {
        BlockPos compressor = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(1, 1, 0);
        sideOnRig(helper, compressor);
        placePipes(helper, Direction.Axis.X, new BlockPos(0, 1, 0), pipe, new BlockPos(2, 1, 0));

        // Seal every face of the compressor that is not already its shaft or pipe.
        BlockPos absCompressor = helper.absolutePos(compressor);
        for (Direction d : Direction.values()) {
            BlockPos neighbor = absCompressor.relative(d);
            if (levelBlockIsPipeline(helper, neighbor)) continue;
            helper.getLevel().setBlockAndUpdate(neighbor, Blocks.STONE.defaultBlockState());
        }

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.runAfterDelay(60, () -> {
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, absPipe);
            if (network == null) helper.fail("Compressor run was not found", pipe);
            double air = PneumaticNetworkData.get(level).getAir(network);
            if (air > 1.0e-6) helper.fail("Blocked compressor should not add AIR, got " + air);
            helper.succeed();
        });
    }

    /** The clamp only fits a pipe running across the front: a pipe whose end meets the compressor gets nothing. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 120)
    public static void compressorIgnoresEndOnPipe(GameTestHelper helper) {
        BlockPos compressor = new BlockPos(1, 1, 1);
        BlockPos pipe = new BlockPos(2, 1, 1);
        // Facing east, the crankshaft runs north-south; drive it from the north.
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.EAST));
        helper.setBlock(new BlockPos(1, 1, 0), AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.SOUTH));
        placePipes(helper, Direction.Axis.X, pipe, new BlockPos(3, 1, 1));

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.runAfterDelay(60, () -> {
            PneumaticCompressorBlockEntity be = helper.getBlockEntity(compressor);
            if (be.getSpeed() == 0) helper.fail("Compressor is not spinning, so the test proves nothing", compressor);
            if (helper.getBlockState(compressor).getValue(PneumaticCompressorBlock.CLAMPED))
                helper.fail("Compressor claims to clamp an end-on pipe", compressor);
            double air = PneumaticNetworkData.get(level).getAir(PneumaticNetwork.scan(level, absPipe));
            if (air > 1.0e-6) helper.fail("End-on pipe should get no AIR, got " + air);
            helper.succeed();
        });
    }

    /** The crankshaft passes through both sides, so one motor drives a row of compressors on one run. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void chainedCompressorsShareOneShaft(GameTestHelper helper) {
        BlockPos first = new BlockPos(1, 1, 1);
        BlockPos second = new BlockPos(2, 1, 1);
        sideOnRig(helper, first);
        helper.setBlock(second, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.NORTH));
        placePipes(helper, Direction.Axis.X, new BlockPos(0, 1, 0), new BlockPos(1, 1, 0),
                new BlockPos(2, 1, 0), new BlockPos(3, 1, 0));

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(new BlockPos(1, 1, 0));

        helper.succeedWhen(() -> {
            for (BlockPos pos : new BlockPos[] {first, second}) {
                PneumaticCompressorBlockEntity be = helper.getBlockEntity(pos);
                if (be.getSpeed() == 0) helper.fail("Compressor is not driven through the shared shaft", pos);
                if (!be.isClamped()) helper.fail("Compressor is not clamped onto the run", pos);
            }
            if (PneumaticNetworkData.get(level).getAir(PneumaticNetwork.scan(level, absPipe)) <= 0.0)
                helper.fail("The chained compressors have not added any AIR yet");
        });
    }

    /** Compressor facing north (pipe along X to its north), driven along X by a creative motor on its west side. */
    private static void sideOnRig(GameTestHelper helper, BlockPos compressor) {
        helper.setBlock(compressor.west(), AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.NORTH));
    }

    private static void placePipes(GameTestHelper helper, Direction.Axis axis, BlockPos... positions) {
        for (BlockPos pos : positions)
            helper.setBlock(pos, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS, axis));
    }

    private static boolean levelBlockIsPipeline(GameTestHelper helper, BlockPos absPos) {
        BlockState state = helper.getLevel().getBlockState(absPos);
        return PneumaticNetwork.isPipe(state) || state.is(AllBlocks.CREATIVE_MOTOR.get());
    }
}
