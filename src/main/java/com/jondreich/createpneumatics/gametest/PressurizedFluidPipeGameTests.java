package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PressurizedFluidPipeBlock;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.jondreich.createpneumatics.registry.ModItems;
import com.simibubi.create.AllBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PressurizedFluidPipeGameTests {

    /** Brass pipes join Create's copper pipe network rather than being a separate system. */
    @GameTest(template = "empty")
    public static void copperPipeConnectsToBrassPipeEnd(GameTestHelper helper) {
        BlockPos copper = new BlockPos(1, 1, 1);
        helper.setBlock(copper, AllBlocks.FLUID_PIPE.get());
        placePipe(helper, new BlockPos(0, 1, 1), Direction.Axis.X);

        helper.succeedIf(() -> {
            BlockState state = helper.getBlockState(copper);
            if (!state.getValue(PipeBlock.WEST))
                helper.fail("Copper pipe did not connect west to the brass pipe's end: " + state, copper);
        });
    }

    /** The brass pipe is straight only: nothing connects to its sides, so it cannot be used to turn. */
    @GameTest(template = "empty")
    public static void brassPipeDoesNotConnectSideways(GameTestHelper helper) {
        BlockPos copper = new BlockPos(1, 2, 1);
        helper.setBlock(copper, AllBlocks.FLUID_PIPE.get());
        // A lone copper pipe defaults to a vertical straight; anchor it horizontally so "down" means a real connection.
        helper.setBlock(new BlockPos(1, 2, 0), AllBlocks.FLUID_PIPE.get());
        placePipe(helper, new BlockPos(1, 1, 1), Direction.Axis.X);

        helper.succeedIf(() -> {
            BlockState state = helper.getBlockState(copper);
            if (!state.getValue(PipeBlock.NORTH))
                helper.fail("Copper pipe did not connect to its copper anchor: " + state, copper);
            if (state.getValue(PipeBlock.DOWN))
                helper.fail("Copper pipe connected to the side of the brass pipe: " + state, copper);
        });
    }

    /** Segments on the same axis mark each other as connected, so the model drops the end bands between them. */
    @GameTest(template = "empty")
    public static void segmentsConnectAlongTheirAxisOnly(GameTestHelper helper) {
        BlockPos a = new BlockPos(0, 1, 1), b = new BlockPos(1, 1, 1), c = new BlockPos(2, 1, 1);
        placePipe(helper, a, Direction.Axis.X);
        placePipe(helper, b, Direction.Axis.X);
        placePipe(helper, c, Direction.Axis.X);
        placePipe(helper, new BlockPos(1, 2, 1), Direction.Axis.X); // parallel, but beside b rather than in line
        placePipe(helper, new BlockPos(1, 1, 2), Direction.Axis.Z); // in line with nothing on X

        assertEnds(helper, a, false, true);
        assertEnds(helper, b, true, true);
        assertEnds(helper, c, true, false);

        helper.setBlock(b, Blocks.AIR);
        assertEnds(helper, a, false, false);
        assertEnds(helper, c, false, false);
        helper.succeed();
    }

    /** With no other form to switch to, the wrench turns the pipe around the clicked face. */
    @GameTest(template = "empty")
    public static void wrenchRotatesPipe(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        placePipe(helper, pos, Direction.Axis.X);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);

        wrench(helper, player, pos, Direction.UP);
        helper.assertBlockPresent(ModBlocks.PRESSURIZED_FLUID_PIPE.get(), pos);
        if (helper.getBlockState(pos).getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Z)
            helper.fail("Expected axis Z after wrenching the top face: " + helper.getBlockState(pos), pos);

        wrench(helper, player, pos, Direction.SOUTH); // on the pipe's axis: an end, not a side
        if (helper.getBlockState(pos).getValue(RotatedPillarBlock.AXIS) != Direction.Axis.Z)
            helper.fail("Wrenching an end should not rotate the pipe: " + helper.getBlockState(pos), pos);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pipeDropsItself(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        placePipe(helper, pos, Direction.Axis.X);
        List<ItemStack> drops = Block.getDrops(helper.getBlockState(pos), helper.getLevel(),
                helper.absolutePos(pos), helper.getLevel().getBlockEntity(helper.absolutePos(pos)));

        if (drops.size() != 1 || !drops.get(0).is(ModItems.PRESSURIZED_FLUID_PIPE.get()))
            helper.fail("Expected one pressurized fluid pipe, got " + drops, pos);
        helper.succeed();
    }

    /**
     * Tank A -> brass pipe -> pump -> two brass pipes -> tank B, with the pump driven by a creative
     * motor through a cogwheel. Passes once water reaches tank B.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void pumpMovesWaterThroughBrassPipes(GameTestHelper helper) {
        BlockPos tankA = new BlockPos(0, 1, 1);
        BlockPos tankB = new BlockPos(5, 1, 1);

        helper.setBlock(tankA, AllBlocks.FLUID_TANK.get());
        placePipe(helper, new BlockPos(1, 1, 1), Direction.Axis.X);
        helper.setBlock(new BlockPos(2, 1, 1), AllBlocks.MECHANICAL_PUMP.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        placePipe(helper, new BlockPos(3, 1, 1), Direction.Axis.X);
        placePipe(helper, new BlockPos(4, 1, 1), Direction.Axis.X);
        helper.setBlock(tankB, AllBlocks.FLUID_TANK.get());

        // The pump acts as a small cog: drive it from a cogwheel above it on the same axis.
        helper.setBlock(new BlockPos(2, 2, 1), AllBlocks.COGWHEEL.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(3, 2, 1), AllBlocks.CREATIVE_MOTOR.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.WEST));

        // Give the tanks a few ticks to form before filling.
        helper.runAfterDelay(5, () -> {
            int filled = fluidHandler(helper, tankA).fill(new FluidStack(Fluids.WATER, 8000), IFluidHandler.FluidAction.EXECUTE);
            if (filled <= 0)
                helper.fail("Could not fill source tank", tankA);
        });

        helper.succeedWhen(() -> {
            int amount = fluidHandler(helper, tankB).getFluidInTank(0).getAmount();
            if (amount <= 0)
                helper.fail("No water in destination tank yet", tankB);
        });
    }

    /** Places a pipe the way a player would end up with it: segment connections worked out from its neighbours. */
    private static void placePipe(GameTestHelper helper, BlockPos relativePos, Direction.Axis axis) {
        BlockState state = ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(RotatedPillarBlock.AXIS, axis);
        helper.setBlock(relativePos, PressurizedFluidPipeBlock.withSegmentConnections(state, helper.getLevel(),
                helper.absolutePos(relativePos)));
    }

    private static void assertEnds(GameTestHelper helper, BlockPos relativePos, boolean negative, boolean positive) {
        BlockState state = helper.getBlockState(relativePos);
        if (state.getValue(PressurizedFluidPipeBlock.NEGATIVE) != negative
                || state.getValue(PressurizedFluidPipeBlock.POSITIVE) != positive)
            helper.fail("Expected negative=" + negative + ", positive=" + positive + ": " + state, relativePos);
    }

    private static void wrench(GameTestHelper helper, Player player, BlockPos relativePos, Direction face) {
        BlockPos pos = helper.absolutePos(relativePos);
        BlockState state = helper.getLevel().getBlockState(pos);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).relative(face, 0.5), face, pos, false);
        UseOnContext context = new UseOnContext(player, InteractionHand.MAIN_HAND, hit);
        if (state.getBlock() instanceof com.simibubi.create.content.equipment.wrench.IWrenchable wrenchable)
            wrenchable.onWrenched(state, context);
        else
            helper.fail("Block is not wrenchable: " + state, relativePos);
    }

    private static IFluidHandler fluidHandler(GameTestHelper helper, BlockPos relativePos) {
        IFluidHandler handler = helper.getLevel().getCapability(Capabilities.FluidHandler.BLOCK,
                helper.absolutePos(relativePos), Direction.UP);
        if (handler == null)
            helper.fail("No fluid handler", relativePos);
        return handler;
    }
}
