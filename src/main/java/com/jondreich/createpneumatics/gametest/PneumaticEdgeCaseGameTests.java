package com.jondreich.createpneumatics.gametest;

import com.jondreich.createpneumatics.CreatePneumatics;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.menu.PneumaticTerminalMenu;
import com.jondreich.createpneumatics.pneumatic.PneumaticConstants;
import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetwork;
import com.jondreich.createpneumatics.pneumatic.PneumaticNetworkData;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.simibubi.create.AllItems;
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

@GameTestHolder(CreatePneumatics.MODID)
@PrefixGameTestTemplate(false)
public class PneumaticEdgeCaseGameTests {

    private static final double EPS = 1.0e-6;

    /** Boundary conditions of the pure pressure formulas. */
    @GameTest(template = "empty")
    public static void pressureMathEdgeCases(GameTestHelper helper) {
        // fillTick clamps to run capacity.
        double cap = PneumaticMath.capacity(3);
        if (Math.abs(cap - 30.0) > EPS) helper.fail("Expected 3-pipe capacity 30, got " + cap);
        double filled = PneumaticMath.fillTick(0.0, 3, 1.0, 1);
        if (Math.abs(filled - 0.6) > EPS) helper.fail("Expected 0.6 AIR after one full-power tick on 3 pipes, got " + filled);
        if (Math.abs(PneumaticMath.fillTick(29.5, 3, 1.0, 20) - cap) > EPS)
            helper.fail("fillTick should clamp to capacity");
        if (Math.abs(PneumaticMath.fillTick(cap, 3, 1.0, 20) - cap) > EPS)
            helper.fail("fillTick should not exceed capacity from an already-full run");

        // afterTrip floors at zero instead of going negative.
        if (PneumaticMath.afterTrip(3.0, 10) != 0.0) helper.fail("afterTrip should floor at 0");
        if (PneumaticMath.afterTrip(8.0, 3) != 0.0) helper.fail("afterTrip should floor at 0 at exact trip cost");
        if (Math.abs(PneumaticMath.afterTrip(10.0, 3) - 2.0) > EPS)
            helper.fail("Expected 2 AIR remaining from 10 after a 3-block trip, got " + PneumaticMath.afterTrip(10.0, 3));

        // canAffordTrip requires both minimum density and enough total AIR.
        if (PneumaticMath.canAffordTrip(19.0, 10, 0))
            helper.fail("Trip should be unaffordable one AIR below minimum density");
        if (!PneumaticMath.canAffordTrip(20.0, 10, 0))
            helper.fail("Trip should be affordable at exactly minimum density and base cost");
        if (PneumaticMath.canAffordTrip(8.0, 3, 5))
            helper.fail("Trip should be unaffordable when total AIR is below trip cost despite sufficient density");
        if (!PneumaticMath.canAffordTrip(10.0, 3, 5))
            helper.fail("Trip should be affordable with exactly enough AIR for the cost");

        // Compressor power fraction boundaries.
        if (PneumaticMath.compressorPowerFraction(0.0) != 0.0)
            helper.fail("Stopped compressor should have 0 power fraction");
        if (PneumaticMath.compressorPowerFraction(64.0) != 0.5)
            helper.fail("64 RPM should be half power, got " + PneumaticMath.compressorPowerFraction(64.0));
        if (PneumaticMath.compressorPowerFraction(128.0) != 1.0)
            helper.fail("128 RPM should be full power");
        if (PneumaticMath.compressorPowerFraction(512.0) != 1.0)
            helper.fail("Over-speed compressor should clamp to 1, got " + PneumaticMath.compressorPowerFraction(512.0));

        // Carrier speed clamps above maximum density.
        double overfull = PneumaticMath.carrierSpeed(200.0, 10);
        if (overfull != PneumaticConstants.MAX_CARRIER_SPEED)
            helper.fail("carrierSpeed should clamp to MAX_CARRIER_SPEED above max density, got " + overfull);
        if (PneumaticMath.carrierSpeed(100.0, 10) != PneumaticConstants.MAX_CARRIER_SPEED)
            helper.fail("Max density should give MAX_CARRIER_SPEED");
        if (PneumaticMath.carrierSpeed(0.0, 10) != 0.0)
            helper.fail("Empty run should give 0 carrier speed");

        // A zero-block route still pays the base carrier cost.
        if (PneumaticMath.tripCost(0) != PneumaticConstants.AIR_COST_PER_CARRIER)
            helper.fail("Zero-block trip should cost base carrier cost, got " + PneumaticMath.tripCost(0));
        if (PneumaticMath.tripCost(3) != PneumaticConstants.AIR_COST_PER_CARRIER + 3)
            helper.fail("Unexpected 3-block trip cost: " + PneumaticMath.tripCost(3));

        helper.succeed();
    }

    /** Launching a carrier deducts exactly tripCost(routeBlocks) from the attached run. */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 200)
    public static void terminalLaunchConsumesExactPressure(GameTestHelper helper) {
        BlockPos sourceTerminal = new BlockPos(1, 1, 1);
        BlockPos pipe1 = new BlockPos(2, 1, 1);
        BlockPos pipe2 = new BlockPos(3, 1, 1);
        BlockPos pipe3 = new BlockPos(4, 1, 1);
        BlockPos destTerminal = new BlockPos(5, 1, 1);
        BlockPos destChest = new BlockPos(5, 1, 2);

        helper.setBlock(sourceTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.EAST));
        helper.setBlock(pipe1, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe2, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(pipe3, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState().setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, Direction.Axis.X));
        helper.setBlock(destTerminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));
        helper.setBlock(destChest, Blocks.CHEST);

        ServerLevel level = helper.getLevel();
        PneumaticNetwork.Network network = PneumaticNetwork.scan(level, helper.absolutePos(pipe1));
        if (network == null || network.pipeCount() != 3)
            helper.fail("Expected a 3-pipe run, got " + (network == null ? "null" : network.pipeCount()));

        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        double startingAir = PneumaticMath.capacity(network.pipeCount());
        data.setAir(network, startingAir);

        PneumaticTerminalBlockEntity sourceBe = helper.getBlockEntity(sourceTerminal);
        ItemStack box = PackageItem.containing(List.of(new ItemStack(Items.IRON_INGOT, 2)));
        PackageItem.addAddress(box, "iron");
        sourceBe.getItemHandler(null).setStackInSlot(0, box);

        int routeBlocks = 3;
        double expectedRemaining = PneumaticMath.afterTrip(startingAir, routeBlocks);

        helper.succeedWhen(() -> {
            if (!sourceBe.getItemHandler(null).getStackInSlot(0).isEmpty())
                helper.fail("Terminal A still holds its package", sourceTerminal);
            if (countChestPackageAddress(helper, destChest, "iron") < 1)
                helper.fail("Terminal B has not delivered the package to its chest yet", destChest);
            double air = data.getAir(network);
            if (Math.abs(air - expectedRemaining) > EPS)
                helper.fail("Expected AIR " + expectedRemaining + " after one " + routeBlocks
                        + "-block trip, got " + air);
        });
    }

    /** Terminals and compressors clamp onto an adjacent straight brass pipe regardless of the pipe's axis. */
    @GameTest(template = "empty_7x3x3")
    public static void machinesAttachToAdjacentPipes(GameTestHelper helper) {
        BlockPos terminalPipe = new BlockPos(0, 0, 0);
        BlockPos terminal = new BlockPos(1, 0, 0);

        BlockPos compressorPipe = new BlockPos(6, 0, 0);
        BlockPos compressor = new BlockPos(6, 0, 1);

        helper.setBlock(terminalPipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState());
        helper.setBlock(compressorPipe, ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState());

        helper.setBlock(terminal, ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, Direction.WEST));
        helper.setBlock(compressor, ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.HORIZONTAL_FACING, Direction.WEST));

        ServerLevel level = helper.getLevel();
        assertTouchesPipe(helper, level, terminal, terminalPipe, "terminal");
        assertTouchesPipe(helper, level, compressor, compressorPipe, "compressor");
        helper.succeed();
    }

    /**
     * An inline gauge is a tube cell: it joins the run along its axis, counts towards its capacity, lets
     * routes pass through it, and reads the run's pressure.
     */
    @GameTest(template = "empty_7x3x3", timeoutTicks = 100)
    public static void inlineGaugeJoinsRunAndReadsPressure(GameTestHelper helper) {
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

        PneumaticNetworkData data = PneumaticNetworkData.get(level);
        double density = PneumaticConstants.MIN_AIR_PER_PIPE + 1;
        data.setAir(network, density * network.pipeCount());

        PneumaticGaugeBlockEntity gaugeBe = helper.getBlockEntity(gauge);
        helper.succeedWhen(() -> {
            if (Math.abs(gaugeBe.getPressureDensity() - density) > 0.05)
                helper.fail("Gauge reads " + gaugeBe.getPressureDensity() + " AIR/pipe, expected " + density, gauge);
            if (gaugeBe.getStatus() < 2)
                helper.fail("Gauge status should be at least low at minimum pressure", gauge);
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
     * Right-clicking a terminal with a package inserts it, empty-hand use extracts it, and a
     * package filter item right-click configures the terminal's address filter.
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

        ItemStack filter = new ItemStack(AllItems.PACKAGE_FILTER.get());
        PackageItem.addAddress(filter, "alpha");
        player.setItemInHand(InteractionHand.MAIN_HAND, filter);
        helper.useBlock(pos, player);
        if (!"alpha".equals(terminal.getAddressFilter()))
            helper.fail("Right-click with an alpha package filter should set address filter to alpha, got "
                    + terminal.getAddressFilter(), pos);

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

        ItemStack blankFilter = new ItemStack(AllItems.PACKAGE_FILTER.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, blankFilter);
        helper.useBlock(pos, player);
        if (!"*".equals(terminal.getAddressFilter()))
            helper.fail("Right-click with a blank package filter should reset address filter to *, got "
                    + terminal.getAddressFilter(), pos);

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

    private static int countChestPackageAddress(GameTestHelper helper, BlockPos chestPos, String address) {
        ChestBlockEntity chest = helper.getBlockEntity(chestPos);
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            ItemStack stack = chest.getItem(slot);
            if (PackageItem.isPackage(stack) && address.equals(PackageItem.getAddress(stack)))
                count += stack.getCount();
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
