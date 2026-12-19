package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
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

    /** A motor-driven compressor with adjacent air fills the attached brass pipe run with AIR. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void compressorFillsPipeRun(GameTestHelper helper) {
        BlockPos motor = new BlockPos(0, 1, 1);
        BlockPos cog = new BlockPos(1, 1, 1);
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos pipe = new BlockPos(3, 1, 1);

        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(cog, AllBlocks.COGWHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.EAST));
        helper.setBlock(pipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(4, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(5, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));

        ServerLevel level = helper.getLevel();
        BlockPos absPipe = helper.absolutePos(pipe);

        helper.succeedWhen(() -> {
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
        BlockPos motor = new BlockPos(0, 1, 1);
        BlockPos cog = new BlockPos(1, 1, 1);
        BlockPos compressor = new BlockPos(2, 1, 1);
        BlockPos pipe = new BlockPos(3, 1, 1);

        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(cog, AllBlocks.COGWHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.EAST));
        helper.setBlock(pipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(4, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));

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

    private static boolean levelBlockIsPipeline(GameTestHelper helper, BlockPos absPos) {
        BlockState state = helper.getLevel().getBlockState(absPos);
        return PneumaticNetwork.isPipe(state) || state.is(AllBlocks.COGWHEEL.get());
    }
}
