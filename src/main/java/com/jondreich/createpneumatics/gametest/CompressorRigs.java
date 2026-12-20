package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Shared GameTest setup: compressors coupled onto terminals and driven by creative motors. */
final class CompressorRigs {
    private CompressorRigs() {}

    /**
     * Stands a compressor on top of {@code terminal}, cylinder down and shaft along X, driven by a creative motor
     * on its east side. Positive {@code rpm} pushes (the terminal sends); negative sucks (it receives). With
     * {@code sealIntake} its intake faces are walled with stone, so it sets the flow but adds no supply.
     */
    static BlockPos onTop(GameTestHelper helper, BlockPos terminal, int rpm, boolean sealIntake) {
        BlockPos compressor = terminal.above();
        place(helper, compressor, Direction.DOWN, true);
        drive(helper, compressor.east(), Direction.WEST, rpm);
        if (sealIntake) {
            for (Direction side : new Direction[] {Direction.UP, Direction.NORTH, Direction.SOUTH, Direction.WEST}) {
                BlockPos wall = compressor.relative(side);
                if (helper.getBlockState(wall).isAir()) helper.setBlock(wall, Blocks.STONE);
            }
        }
        return compressor;
    }

    /** Places a compressor with its cylinder along {@code facing}. */
    static void place(GameTestHelper helper, BlockPos pos, Direction facing, boolean shaftX) {
        BlockState state = ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.FACING, facing)
                .setValue(PneumaticCompressorBlock.SHAFT_X, shaftX);
        helper.setBlock(pos, state);
        BlockPos abs = helper.absolutePos(pos);
        helper.setBlock(pos, state.setValue(PneumaticCompressorBlock.CONNECTED,
                PneumaticCompressorBlock.isConnectedAt(helper.getLevel(), abs, state)));
    }

    /**
     * A creative motor at {@code pos} whose shaft points {@code facing}, set so the driven shaft turns at
     * {@code rpm} in Create's signed convention (positive along the axis' positive direction).
     */
    static void drive(GameTestHelper helper, BlockPos pos, Direction facing, int rpm) {
        helper.setBlock(pos, AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, facing));
        CreativeMotorBlockEntity motor = helper.getBlockEntity(pos);
        // The motor flips its setting when its shaft points along the negative axis direction.
        int setting = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE ? rpm : -rpm;
        motor.generatedSpeed.setValue(setting);
    }
}
