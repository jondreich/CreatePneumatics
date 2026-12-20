package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.menu.PneumaticTerminalMenu;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticTransport;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.logistics.box.PackageEntity;
import com.simibubi.create.content.logistics.box.PackageItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.SlotItemHandler;

import java.util.List;
import java.util.Optional;

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticEdgeCaseGameTests {

    private static final double EPS = 1.0e-6;

    /** Boundary conditions of the pure live-supply formulas. */
    @GameTest(template = "empty")
    public static void pressureMathEdgeCases(GameTestHelper helper) {
        // Degenerate inputs never produce pressure or speed.
        if (PneumaticMath.airPerBlock(-5, 10) != 0) helper.fail("Negative supply should give 0 air/block");
        if (PneumaticMath.airPerBlock(10, 0) != 0) helper.fail("Empty run should give 0 air/block");
        if (PneumaticMath.airPerBlock(Double.NaN, 10) != 0) helper.fail("NaN supply should give 0 air/block");
        if (PneumaticMath.airPerBlock(10, -1) != 0) helper.fail("Negative length should give 0 air/block");

        // Threshold is exactly 1 air/block.
        if (PneumaticMath.hasEnoughPressure(9, 10))
            helper.fail("0.9 air/block should be below minimum");
        if (!PneumaticMath.hasEnoughPressure(10, 10))
            helper.fail("Exactly 1 air/block should meet the minimum");
        if (PneumaticMath.hasEnoughPressure(100, 0))
            helper.fail("A run with no tube length should never launch");

        // Square-root curve boundaries and clamping.
        double eps = 1.0e-9;
        if (PneumaticMath.carrierSpeedForDensity(0.999) != 0)
            helper.fail("Density just below 1 should stop packages");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(1) - 2) > eps)
            helper.fail("Density 1 should give 2 blocks/s");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(4) - 4) > eps)
            helper.fail("Density 4 should give 4 blocks/s");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(16) - 8) > eps)
            helper.fail("Density 16 should give 8 blocks/s");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(64) - 16) > eps)
            helper.fail("Density 64 should give 16 blocks/s");
        if (Math.abs(PneumaticMath.carrierSpeedForDensity(1000) - PneumaticConstants.MAX_CARRIER_SPEED) > eps)
            helper.fail("Speed should clamp to MAX_CARRIER_SPEED above 64 air/block");
        if (PneumaticMath.carrierSpeedForDensity(Double.NaN) != 0
                || PneumaticMath.carrierSpeedForDensity(-2) != 0)
            helper.fail("Non-finite or negative density should give 0 speed");
        if (PneumaticMath.carrierSpeed(0, 10) != 0)
            helper.fail("No supply should give 0 carrier speed");

        if (!Double.isInfinite(PneumaticMath.ticksPerBlock(0))
                || !Double.isInfinite(PneumaticMath.ticksPerBlock(Double.NaN)))
            helper.fail("Non-positive speed should take infinite ticks per block");
        if (Math.abs(PneumaticMath.ticksPerBlock(2) - 10) > eps
                || Math.abs(PneumaticMath.ticksPerBlock(16) - 1.25) > eps)
            helper.fail("Unexpected ticksPerBlock values");

        helper.succeed();
    }

    /**
     * Launching uses the live supply and exact tube length, requires at least 1 air/block, and consumes
     * nothing: launching twice on the same run gives the same speed.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void terminalLaunchUsesLiveSupply(GameTestHelper helper) {
        BlockPos sourceTerminal = new BlockPos(1, 1, 1);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos pipe2 = new BlockPos(3, 1, 1);
        BlockPos pipe3 = new BlockPos(4, 1, 1);
        BlockPos destTerminal = new BlockPos(5, 1, 1);

        helper.setBlock(sourceTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(pipe1, xPipe());
        helper.setBlock(pipe2, xPipe());
        helper.setBlock(pipe3, xPipe());
        helper.setBlock(destTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));

        ServerLevel level = helper.getLevel();
        BlockPos dest = helper.absolutePos(destTerminal);
        var route = PneumaticNetwork.findRoute(level, helper.absolutePos(sourceTerminal), dest::equals);
        if (route.isEmpty()) helper.fail("Expected a route to the destination terminal");
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 2)));

        // No compressor: no supply, so nothing launches even though the run exists.
        if (PneumaticTransport.launch(level, helper.absolutePos(sourceTerminal), route.get(), box).isPresent())
            helper.fail("A run with no compressor supply should not launch");

        BlockPos compressor = CompressorRigs.onTop(helper, sourceTerminal, 64, false);
        helper.runAfterDelay(5, () -> {
            PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
            if (network == null || network.pipeCount() != 3)
                helper.fail("Expected a 3-pipe run");
            double supply = PneumaticNetwork.supplyRpm(level, network);
            double expectedSpeed = PneumaticMath.carrierSpeed(supply, network.pipeCount());
            if (Math.abs(supply - 64) > 0.1)
                helper.fail("Expected 64 RPM supply from the compressor, got " + supply);
            if (Math.abs(expectedSpeed - 2 * Math.sqrt(64.0 / 3)) > 1.0e-6)
                helper.fail("Unexpected speed for 64 RPM over 3 blocks: " + expectedSpeed);

            Optional<PneumaticTransport.Journey> first = PneumaticTransport.launch(
                    level, helper.absolutePos(sourceTerminal), route.get(), box);
            if (first.isEmpty()) {
                helper.fail("The carrier should launch with 64 RPM over 3 blocks");
                return;
            }
            if (Math.abs(first.get().speedBlocksPerSecond() - expectedSpeed) > 1.0e-6)
                helper.fail("Journey speed " + first.get().speedBlocksPerSecond()
                        + " does not match live run speed " + expectedSpeed);

            Optional<PneumaticTransport.Journey> second = PneumaticTransport.launch(
                    level, helper.absolutePos(sourceTerminal), route.get(), box);
            if (second.isEmpty())
                helper.fail("Launching must not consume stored air; a second launch should also succeed");
            else if (Math.abs(second.get().speedBlocksPerSecond() - expectedSpeed) > 1.0e-6)
                helper.fail("Launching twice should give the same speed");
            first.get().discard(level);
            if (second.isPresent()) second.get().discard(level);

            // Stopping the compressor drops supply below minimum, so launches stop immediately.
            CompressorRigs.drive(helper, compressor.east(), Direction.WEST, 0);
            helper.runAfterDelay(5, () -> {
                PneumaticNetwork.Network stopped = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
                if (PneumaticNetwork.supplyRpm(level, stopped) > 1.0e-6)
                    helper.fail("Stopped compressor should contribute no supply");
                if (PneumaticTransport.launch(level, helper.absolutePos(sourceTerminal), route.get(), box).isPresent())
                    helper.fail("A stopped compressor should not launch packages");
                helper.succeed();
            });
        });
    }

    /** Terminals attach to an adjacent straight brass pipe regardless of the pipe's axis. */
    @GameTest(template = "empty_7x3x3")
    public static void machinesAttachToAdjacentPipes(GameTestHelper helper) {
        BlockPos terminalPipe = new BlockPos(0, 0, 0);
        BlockPos terminal = new BlockPos(1, 0, 0);

        helper.setBlock(terminalPipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState());
        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));

        ServerLevel level = helper.getLevel();
        assertTouchesPipe(helper, level, terminal, terminalPipe, "terminal");
        helper.succeed();
    }

    /**
     * An inline gauge is a tube cell: it joins the run along its axis, counts towards its tube length, lets
     * routes pass through it, and reads the run's supply and resulting air per block and speed.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void inlineGaugeJoinsRunAndReadsSupplySpeed(GameTestHelper helper) {
        BlockPos sourceTerminal = new BlockPos(1, 1, 1);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos gauge = new BlockPos(3, 1, 1);
        BlockPos pipe2 = new BlockPos(4, 1, 1);
        BlockPos destTerminal = new BlockPos(5, 1, 1);

        helper.setBlock(sourceTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(pipe1, xPipe());
        helper.setBlock(gauge, ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, xPipe());
        helper.setBlock(destTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3 || !network.contains(helper.absolutePos(gauge)))
            helper.fail("Expected the gauge to join a 3-cell run, got "
                    + (network == null ? "null" : network.pipes()));

        BlockPos dest = helper.absolutePos(destTerminal);
        var route = PneumaticNetwork.findRoute(level, helper.absolutePos(sourceTerminal), dest::equals);
        if (route.isEmpty() || route.get().blocks() != 3)
            helper.fail("Expected a 3-cell route through the gauge, got " + route);

        // A 64 RPM compressor on a 3-cell run gives 64 RPM supply, 64/3 air per block and 2*sqrt(64/3) speed.
        CompressorRigs.onTop(helper, sourceTerminal, 64, false);
        double expectedAir = 64.0 / 3.0;
        double expectedSpeed = 2 * Math.sqrt(expectedAir);

        PneumaticGaugeBlockEntity gaugeBe = helper.getBlockEntity(gauge);
        helper.succeedWhen(() -> {
            if (Math.abs(gaugeBe.getSupplyRpm() - 64) > 0.1)
                helper.fail("Gauge reads supply " + gaugeBe.getSupplyRpm() + ", expected 64 RPM", gauge);
            if (gaugeBe.getTubeLength() != 3)
                helper.fail("Gauge reads tube length " + gaugeBe.getTubeLength() + ", expected 3", gauge);
            if (Math.abs(gaugeBe.getAirPerBlock() - expectedAir) > 0.05)
                helper.fail("Gauge reads " + gaugeBe.getAirPerBlock() + " air/block, expected " + expectedAir, gauge);
            if (Math.abs(gaugeBe.getCarrierSpeed() - expectedSpeed) > 0.05)
                helper.fail("Gauge reads " + gaugeBe.getCarrierSpeed() + " blocks/s, expected " + expectedSpeed, gauge);
            if (gaugeBe.getStatus() < 3)
                helper.fail("Gauge status should be good at 21+ air/block, got " + gaugeBe.getStatus(), gauge);
            if (gaugeBe.getTravel() != PneumaticGaugeBlockEntity.Travel.FORWARD)
                helper.fail("Gauge travel should be forward from the pushing source, got " + gaugeBe.getTravel(), gauge);
        });
    }

    /** A gauge turned across the run connects neither neighbouring pipe, so it splits the run. */
    @GameTest(template = "empty_7x3x3")
    public static void crosswiseGaugeSplitsRun(GameTestHelper helper) {
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos gauge = new BlockPos(3, 1, 1);
        BlockPos pipe2 = new BlockPos(4, 1, 1);
        helper.setBlock(pipe1, xPipe());
        helper.setBlock(gauge, ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, Direction.Axis.Z));
        helper.setBlock(pipe2, xPipe());

        PneumaticNetwork.Network network = PneumaticNetwork.scan(helper.getLevel(), helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 1)
            helper.fail("A crosswise gauge should split the run, got "
                    + (network == null ? "null" : network.pipes()));
        helper.succeed();
    }

    private static BlockState xPipe() {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X);
    }

    /**
     * Right-clicking a terminal with a package inserts it and shift-right-click extracts it.
     */
    @GameTest(template = "empty")
    public static void terminalClickInsertsAndExtracts(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));

        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(pos);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        ItemStack packageStack = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 3)));
        PackageItem.addAddress(packageStack, "alpha");
        player.setItemInHand(InteractionHand.MAIN_HAND, packageStack.copy());

        helper.useBlock(pos, player);
        ItemStack buffered = findPackageInHandler(terminal.getItemHandler(null), "alpha");
        if (buffered.isEmpty())
            helper.fail("Right-click should insert the package into the terminal buffer", pos);
        if (countHandlerPackages(terminal.getItemHandler(null)) != 1)
            helper.fail("Terminal buffer should contain exactly one package after insertion", pos);
        if (countPackageContents(buffered, Items.IRON_INGOT) != 3)
            helper.fail("Inserted package should contain 3 iron ingots", pos);

        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        helper.useBlock(pos, player);
        player.setShiftKeyDown(false);
        if (countHandlerPackages(terminal.getItemHandler(null)) != 0)
            helper.fail("Shift-right-click should extract the terminal's single door slot", pos);
        ItemStack extracted = findPackageInPlayer(player, "alpha");
        if (extracted.isEmpty())
            helper.fail("Extracted package should be placed in the player's inventory", pos);
        else if (countPackageContents(extracted, Items.IRON_INGOT) != 3)
            helper.fail("Extracted package should still contain 3 iron ingots", pos);

        helper.succeed();
    }

    /**
     * The terminal interface is a single package door slot (plus the 36 player slots) wired to the
     * block entity's package-only handler, and shift-click moves packages between them.
     */
    @GameTest(template = "empty")
    public static void terminalInterfaceHasSingleDoorSlot(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));
        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(pos);

        if (terminal.getItemHandler(null).getSlots() != 1
                || PneumaticConstants.TERMINAL_SLOTS != 1)
            helper.fail("Pneumatic Terminal buffer should have exactly one door slot", pos);

        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        PneumaticTerminalMenu menu = new PneumaticTerminalMenu(0, player.getInventory(), terminal);
        if (menu.slots.size() != 1 + 36)
            helper.fail("Terminal interface should have 1 door slot and 36 player slots, got " + menu.slots.size(), pos);
        if (!(menu.getSlot(0) instanceof SlotItemHandler slot)
                || slot.getItemHandler() != terminal.getItemHandler(null))
            helper.fail("Door slot is not backed by the terminal buffer", pos);

        ItemStack packageStack = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 1)));
        PackageItem.addAddress(packageStack, "door");
        if (!menu.getSlot(0).mayPlace(packageStack))
            helper.fail("Door slot should accept Create packages", pos);
        if (menu.getSlot(0).mayPlace(new ItemStack(Items.IRON_INGOT)))
            helper.fail("Door slot should reject non-package items", pos);

        // Put a package into the player's inventory and shift-click it into the door slot.
        player.getInventory().add(packageStack.copy());
        int playerSlotIndex = -1;
        for (int i = 1; i < menu.slots.size(); i++) {
            if (PackageItem.isPackage(menu.getSlot(i).getItem())) {
                playerSlotIndex = i;
                break;
            }
        }
        if (playerSlotIndex < 0) helper.fail("Test package missing from player inventory", pos);
        menu.quickMoveStack(player, playerSlotIndex);
        if (findPackageInHandler(terminal.getItemHandler(null), "door").isEmpty())
            helper.fail("Shift-click should move a package from player inventory into the door slot", pos);

        menu.quickMoveStack(player, 0);
        if (countHandlerPackages(terminal.getItemHandler(null)) != 0)
            helper.fail("Shift-click should move the door slot package back to the player", pos);
        menu.removed(player);
        helper.succeed();
    }

    /**
     * A full terminal buffer rejects additional package inserts, rejects non-package carrier
     * payloads, and never overwrites its contents. A package arriving with nowhere to go is
     * dropped as a Create package entity rather than voided or duplicated.
     */
    @GameTest(template = "empty")
    public static void terminalRejectsCarrierWhenFull(GameTestHelper helper) {
        BlockPos pos = new BlockPos(1, 1, 1);
        helper.setBlock(pos, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.NORTH));

        PneumaticTerminalBlockEntity terminal = helper.getBlockEntity(pos);
        int slots = terminal.getItemHandler(null).getSlots();
        for (int slot = 0; slot < slots; slot++) {
            ItemStack filler = PackageItem.containing(List.of(new ItemStack(Items.STONE, 64)));
            PackageItem.addAddress(filler, "filler");
            terminal.getItemHandler(null).setStackInSlot(slot, filler);
        }
        if (countHandlerPackages(terminal.getItemHandler(null)) != slots)
            helper.fail("Terminal buffer should be full of packages", pos);

        ItemStack overflow = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 4)));
        PackageItem.addAddress(overflow, "overflow");
        ItemStack insertRemainder = ItemHandlerHelper.insertItemStacked(
                terminal.getItemHandler(null), overflow.copy(), true);
        if (insertRemainder.isEmpty())
            helper.fail("Full terminal buffer should reject an additional package insert", pos);
        if (countPackageAddressInHandler(terminal.getItemHandler(null), "overflow") != 0)
            helper.fail("Rejected package must not appear in the terminal buffer", pos);
        if (countPackageAddressInHandler(terminal.getItemHandler(null), "filler") != slots)
            helper.fail("Rejected package must not displace existing terminal contents", pos);

        boolean nonPackageAccepted = terminal.receiveCarrier(new ItemStack(Items.IRON_INGOT, 4));
        if (nonPackageAccepted)
            helper.fail("Terminal should reject non-package carrier payloads", pos);

        int droppedBefore = countPackageEntitiesNear(helper, pos, "overflow");
        boolean accepted = terminal.receiveCarrier(overflow.copy());
        if (!accepted)
            helper.fail("Terminal should handle a package carrier with no destination inventory", pos);
        if (countPackageAddressInHandler(terminal.getItemHandler(null), "overflow") != 0)
            helper.fail("Received package must not be inserted into a full terminal buffer", pos);
        if (countPackageAddressInHandler(terminal.getItemHandler(null), "filler") != slots)
            helper.fail("Received package must not displace existing terminal contents", pos);
        int droppedAfter = countPackageEntitiesNear(helper, pos, "overflow");
        if (droppedAfter != droppedBefore + 1)
            helper.fail("Unplaceable package should be dropped as a PackageEntity instead of voided", pos);
        discardPackageEntitiesNear(helper, pos, "overflow");

        helper.succeed();
    }

    /** Data-driven machine recipes are loaded by the server recipe manager. */
    @GameTest(template = "empty")
    public static void machineAndCarrierRecipesLoad(GameTestHelper helper) {
        String[] recipeIds = {
                "pneumatic_compressor",
                "pneumatic_terminal",
                "pneumatic_gauge"
        };
        for (String id : recipeIds) {
            ResourceLocation key = ResourceLocation.fromNamespaceAndPath(CreatePneumatics.MODID, id);
            if (helper.getLevel().getRecipeManager().byKey(key).isEmpty())
                helper.fail("Missing loaded recipe: " + key);
        }
        helper.succeed();
    }

    private static void assertTouchesPipe(GameTestHelper helper, ServerLevel level,
                                          BlockPos machine, BlockPos pipe, String name) {
        if (!PneumaticNetwork.pipesAdjacentTo(level, helper.absolutePos(machine))
                .contains(helper.absolutePos(pipe)))
            helper.fail("The " + name + " did not recognize its adjacent pipe at " + pipe, machine);
    }

    private static int countChestPackages(GameTestHelper helper, BlockPos chestPos) {
        ChestBlockEntity chest = helper.getBlockEntity(chestPos);
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }

    private static int countHandlerPackages(IItemHandler handler) {
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (PackageItem.isPackage(stack)) count += stack.getCount();
        }
        return count;
    }

    private static int countPackageAddressInHandler(IItemHandler handler, String address) {
        int count = 0;
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack)))
                count += stack.getCount();
        }
        return count;
    }

    private static ItemStack findPackageInHandler(IItemHandler handler, String address) {
        for (int slot = 0; slot < handler.getSlots(); slot++) {
            ItemStack stack = handler.getStackInSlot(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack))) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack findPackageInPlayer(Player player, String address) {
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            ItemStack stack = player.getInventory().getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack))) return stack;
        }
        return ItemStack.EMPTY;
    }

    private static int countPackageContents(ItemStack box, Item item) {
        if (!PackageItem.isPackage(box)) return 0;
        IItemHandler contents = PackageItem.getContents(box);
        int count = 0;
        for (int slot = 0; slot < contents.getSlots(); slot++) {
            ItemStack stack = contents.getStackInSlot(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static int countPackageEntitiesNear(GameTestHelper helper, BlockPos relativePos, String address) {
        BlockPos abs = helper.absolutePos(relativePos);
        AABB area = new AABB(abs).inflate(2);
        int count = 0;
        for (PackageEntity entity : helper.getLevel().getEntitiesOfClass(PackageEntity.class, area)) {
            if (address.equals(PackageItem.getAddress(entity.getBox()))) count++;
        }
        return count;
    }

    private static void discardPackageEntitiesNear(GameTestHelper helper, BlockPos relativePos, String address) {
        BlockPos abs = helper.absolutePos(relativePos);
        AABB area = new AABB(abs).inflate(2);
        for (PackageEntity entity : helper.getLevel().getEntitiesOfClass(PackageEntity.class, area)) {
            if (address.equals(PackageItem.getAddress(entity.getBox()))) entity.discard();
        }
    }
}
