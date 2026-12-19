package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PressurizedGlassFluidPipeBlock;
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
    public static void brassPipeConnectsToCopperPipe(GameTestHelper helper) {
        BlockPos brass = new BlockPos(0, 1, 1);
        BlockPos copper = new BlockPos(1, 1, 1);
        helper.setBlock(brass, ModBlocks.PRESSURIZED_FLUID_PIPE.get());
        helper.setBlock(copper, AllBlocks.FLUID_PIPE.get());

        helper.succeedIf(() -> {
            BlockState state = helper.getBlockState(brass);
            if (!state.getValue(PipeBlock.EAST))
                helper.fail("Brass pipe did not connect east to the copper pipe: " + state, brass);
        });
    }

    /** Wrench toggles brass pipe <-> brass glass pipe, never Create's copper versions. */
    @GameTest(template = "empty")
    public static void wrenchTogglesBrassPipeAndBrassGlassPipe(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        Player player = helper.makeMockPlayer(GameType.CREATIVE);

        wrench(helper, player, pos);
        BlockState glass = helper.getBlockState(pos);
        helper.assertBlockPresent(ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get(), pos);
        if (glass.getValue(RotatedPillarBlock.AXIS) != Direction.Axis.X)
            helper.fail("Glass pipe has wrong axis: " + glass, pos);

        wrench(helper, player, pos);
        helper.assertBlockPresent(ModBlocks.PRESSURIZED_FLUID_PIPE.get(), pos);
        helper.succeed();
    }

    /** Like Create's glass pipe, ours has no item of its own: breaking it gives back the regular pipe. */
    @GameTest(template = "empty")
    public static void glassPipeDropsBrassPipe(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get().defaultBlockState()
                .setValue(PressurizedGlassFluidPipeBlock.AXIS, Direction.Axis.X));
        List<ItemStack> drops = Block.getDrops(helper.getBlockState(pos), helper.getLevel(),
                helper.absolutePos(pos), helper.getLevel().getBlockEntity(helper.absolutePos(pos)));

        if (drops.size() != 1 || !drops.get(0).is(ModItems.PRESSURIZED_FLUID_PIPE.get()))
            helper.fail("Expected one pressurized fluid pipe, got " + drops, pos);
        helper.succeed();
    }

    /**
     * Tank A -> brass pipe -> pump -> brass glass pipe -> brass pipe -> tank B, with the pump driven by a creative
     * motor through a cogwheel. Passes once water reaches tank B.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 400)
    public static void pumpMovesWaterThroughBrassPipes(GameTestHelper helper) {
        BlockPos tankA = new BlockPos(0, 1, 1);
        BlockPos tankB = new BlockPos(5, 1, 1);

        helper.setBlock(tankA, AllBlocks.FLUID_TANK.get());
        helper.setBlock(new BlockPos(1, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
        helper.setBlock(new BlockPos(2, 1, 1), AllBlocks.MECHANICAL_PUMP.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST));
        helper.setBlock(new BlockPos(3, 1, 1), ModBlocks.PRESSURIZED_GLASS_FLUID_PIPE.get().defaultBlockState()
                .setValue(PressurizedGlassFluidPipeBlock.AXIS, Direction.Axis.X));
        helper.setBlock(new BlockPos(4, 1, 1), ModBlocks.PRESSURIZED_FLUID_PIPE.get().getAxisState(Direction.Axis.X));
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

    private static void wrench(GameTestHelper helper, Player player, BlockPos relativePos) {
        BlockPos pos = helper.absolutePos(relativePos);
        BlockState state = helper.getLevel().getBlockState(pos);
        // Click the top face of the pipe; its axis is X, so this is a side face and triggers the toggle.
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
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
