package com.jondreich.createpneumatics.ponder;

import com.jondreich.createpneumatics.pneumatic.PneumaticMath;
import com.jondreich.createpneumatics.block.PneumaticCompressorBlock;
import com.jondreich.createpneumatics.block.PneumaticGaugeBlock;
import com.jondreich.createpneumatics.block.PneumaticTerminalBlock;
import com.jondreich.createpneumatics.block.PressurizedFluidPipeBlock;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity;
import com.jondreich.createpneumatics.block.entity.PneumaticGaugeBlockEntity.Travel;
import com.jondreich.createpneumatics.block.entity.PneumaticTerminalBlockEntity;
import com.jondreich.createpneumatics.entity.PneumaticPackageEntity;
import com.jondreich.createpneumatics.registry.ModBlocks;
import com.jondreich.createpneumatics.registry.ModEntities;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.packager.PackagerBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.EntityElement;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Ponder tutorial scenes for the pneumatic blocks. The schematics only provide the checkerboard
 * base plate and scene bounds; every machine is placed in code at tick 0. Ponder levels are
 * client-side, so gauge pointers are driven by setting the shown pressure and travel on the gauge and the
 * displayed package is a {@link PneumaticPackageEntity} animated along the tube.
 */
public final class PneumaticPonderScenes {
    private PneumaticPonderScenes() {}

    public static void register(PonderSceneRegistrationHelper<ResourceLocation> helper) {
        helper.forComponents(ModBlocks.PNEUMATIC_COMPRESSOR.getId())
                .addStoryBoard("pneumatic/compressor", PneumaticPonderScenes::compressor,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PNEUMATIC_GAUGE.getId())
                .addStoryBoard("pneumatic/gauge", PneumaticPonderScenes::gauge,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PRESSURIZED_FLUID_PIPE.getId())
                .addStoryBoard("pneumatic/pipe", PneumaticPonderScenes::pipe,
                        PneumaticPonderTags.PNEUMATICS);
        helper.forComponents(ModBlocks.PNEUMATIC_TERMINAL.getId())
                .addStoryBoard("pneumatic/terminal", PneumaticPonderScenes::terminal,
                        PneumaticPonderTags.PNEUMATICS);
    }

    // ---- states -----------------------------------------------------------------------------

    private static BlockState pipe(Direction.Axis axis, boolean negative, boolean positive) {
        return ModBlocks.PRESSURIZED_FLUID_PIPE.get().defaultBlockState()
                .setValue(RotatedPillarBlock.AXIS, axis)
                .setValue(PressurizedFluidPipeBlock.NEGATIVE, negative)
                .setValue(PressurizedFluidPipeBlock.POSITIVE, positive);
    }

    /** A compressor coupled onto the terminal its cylinder points at; {@code shaftX} only matters when vertical. */
    private static BlockState compressor(Direction facing, boolean shaftX) {
        return ModBlocks.PNEUMATIC_COMPRESSOR.get().defaultBlockState()
                .setValue(PneumaticCompressorBlock.FACING, facing)
                .setValue(PneumaticCompressorBlock.SHAFT_X, shaftX)
                .setValue(PneumaticCompressorBlock.CONNECTED, true);
    }

    /** An upright terminal with its pipe on {@code facing} and its door toward the Ponder camera (north). */
    private static BlockState terminal(Direction facing) {
        return ModBlocks.PNEUMATIC_TERMINAL.get().defaultBlockState()
                .setValue(PneumaticTerminalBlock.FACING, facing)
                .setValue(PneumaticTerminalBlock.FRONT, Direction.NORTH)
                .setValue(PneumaticTerminalBlock.CONNECTED, true);
    }

    /** Ponder places blocks without neighbour updates, so open the Packager port by hand. */
    private static BlockState withPort(BlockState terminal, Direction side) {
        return terminal.setValue(PneumaticTerminalBlock.PORTS.get(side), true);
    }

    private static BlockState gauge(Direction.Axis axis) {
        return ModBlocks.PNEUMATIC_GAUGE.get().defaultBlockState()
                .setValue(PneumaticGaugeBlock.AXIS, axis);
    }

    private static BlockState motor(Direction facing) {
        return AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(BlockStateProperties.FACING, facing);
    }

    private static BlockState packager(Direction facing) {
        return AllBlocks.PACKAGER.getDefaultState()
                .setValue(BlockStateProperties.FACING, facing)
                .setValue(PackagerBlock.POWERED, false);
    }

    // ---- helpers ----------------------------------------------------------------------------

    /** A pipe run along x at z=3 from x=1 to 5, with a gauge in it at x=4. */
    private static void placeRunWithGauge(CreateSceneBuilder scene, SceneBuildingUtil util) {
        for (int x = 1; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, x == 4 ? gauge(Direction.Axis.X)
                    : pipe(Direction.Axis.X, x > 1 && x != 5, x < 3));
        }
    }

    private static void placeBox(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z, BlockState state) {
        BlockPos pos = util.grid().at(x, y, z);
        scene.world().setBlocks(util.select().position(pos), state, false);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z) {
        show(scene, util, x, y, z, Direction.DOWN);
    }

    private static void show(CreateSceneBuilder scene, SceneBuildingUtil util, int x, int y, int z, Direction direction) {
        scene.world().showSection(util.select().position(x, y, z), direction);
    }

    private static void showRun(CreateSceneBuilder scene, SceneBuildingUtil util, int x1, int y, int z1, int x2, Direction direction) {
        scene.world().showSection(util.select().fromTo(x1, y, z1, x2, y, z1), direction);
    }

    private static void basePlate(CreateSceneBuilder scene, int size) {
        scene.configureBasePlate(0, 0, size);
        scene.showBasePlate();
        scene.idle(5);
    }

    /** Plays the terminal's door swing, as a dispatch or delivery does in the world. */
    private static void openDoor(CreateSceneBuilder scene, BlockPos pos) {
        scene.world().modifyBlockEntity(pos, PneumaticTerminalBlockEntity.class,
                be -> be.triggerEvent(PneumaticTerminalBlockEntity.DOOR_EVENT, 0));
    }

    /** Animates a package box along the tube from block x {@code fromX} to {@code toX} at height y, row z. */
    private static void sendPackage(CreateSceneBuilder scene, String address, double fromX, double toX, int y, int z) {
        ItemStack box = PackageStyles.getDefaultBox();
        PackageItem.addAddress(box, address);
        ElementLink<EntityElement> pkg = scene.world().createEntity(level -> {
            PneumaticPackageEntity entity = new PneumaticPackageEntity(ModEntities.PNEUMATIC_PACKAGE.get(), level);
            entity.setBox(box);
            entity.setPos(fromX, y + 0.5, z + 0.5);
            entity.setNoGravity(true);
            return entity;
        });
        for (int i = 1; i <= 24; i++) {
            final double x = fromX + i * ((toX - fromX) / 24.0);
            scene.world().modifyEntity(pkg, entity -> entity.setPos(x, y + 0.5, z + 0.5));
            scene.idle(2);
        }
        scene.world().modifyEntity(pkg, Entity::discard);
    }

    /** Sets the AIR per pipe and travel a gauge shows; its pointer then eases there. */
    private static void setGauge(CreateSceneBuilder scene, BlockPos pos, double airPerPipe, Travel travel) {
        scene.world().modifyBlockEntity(pos, PneumaticGaugeBlockEntity.class, be -> {
            be.setDisplayedPressure(airPerPipe);
            be.setDisplayedTravel(travel);
        });
    }

    // ---- scenes -----------------------------------------------------------------------------

    public static void compressor(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_compressor", "Compressing Air with Pneumatic Compressors");
        basePlate(scene, 7);

        BlockPos sourcePos = util.grid().at(1, 1, 3);
        BlockPos destPos = util.grid().at(6, 1, 3);
        BlockPos compPos = util.grid().at(1, 2, 3);
        BlockPos gaugePos = util.grid().at(4, 1, 3);
        Selection kinetic = util.select().fromTo(0, 2, 3, 1, 2, 3);

        // Two terminals on a run with a gauge; the compressor stands on the left terminal, cylinder down,
        // with the motor driving its shaft from the west.
        placeBox(scene, util, 1, 1, 3, terminal(Direction.EAST));
        for (int x = 2; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, x == 4 ? gauge(Direction.Axis.X)
                    : pipe(Direction.Axis.X, x == 3, x == 2));
        }
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeBox(scene, util, 1, 2, 3, compressor(Direction.DOWN, true));
        placeBox(scene, util, 0, 2, 3, motor(Direction.EAST));
        scene.world().setKineticSpeed(kinetic, 0);

        show(scene, util, 1, 1, 3);
        scene.idle(5);
        showRun(scene, util, 2, 1, 3, 5, Direction.WEST);
        scene.idle(5);
        show(scene, util, 6, 1, 3);
        scene.idle(10);
        show(scene, util, 1, 2, 3);
        scene.idle(10);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("The Pneumatic Compressor turns rotational force into air pressure");
        scene.idle(85);

        scene.overlay().showText(90)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(compPos, Direction.DOWN))
                .text("It couples onto a Pneumatic Terminal: on top, below, or any side but the door and the pipe");
        scene.idle(95);

        show(scene, util, 0, 2, 3, Direction.EAST);
        scene.idle(10);
        scene.world().setKineticSpeed(kinetic, 64);
        scene.effects().indicateSuccess(compPos);
        scene.idle(10);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(compPos, Direction.WEST))
                .text("It takes rotational force from a shaft through either side");
        scene.idle(85);

        scene.effects().emitParticles(util.vector().topOf(compPos).add(0, 0.5, 0),
                scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, new net.minecraft.world.phys.Vec3(0, 0.05, 0)),
                1, 25);
        scene.idle(10);
        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("It also needs at least one adjacent block open to air");
        scene.idle(85);

        setGauge(scene, gaugePos, 3, Travel.FORWARD);
        scene.idle(20);
        setGauge(scene, gaugePos, 6, Travel.FORWARD);
        scene.idle(20);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("Pressure fills the terminal's pipe run; a Pneumatic Gauge shows which way and how fast packages travel");
        scene.idle(90);

        scene.overlay().showText(110)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Turning forwards (positive RPM) it pushes: its terminal sends packages and receives none");
        openDoor(scene, sourcePos);
        sendPackage(scene, "Depot", 2.25, 6.25, 1, 3);
        openDoor(scene, destPos);
        scene.idle(65);

        scene.world().setKineticSpeed(kinetic, -64);
        scene.effects().indicateSuccess(compPos);
        setGauge(scene, gaugePos, 6, Travel.BACK);
        scene.idle(10);
        scene.overlay().showText(110)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Reversed (negative RPM) it sucks: its terminal receives packages and sends none");
        openDoor(scene, destPos);
        sendPackage(scene, "Home", 5.75, 1.75, 1, 3);
        openDoor(scene, sourcePos);
        scene.idle(65);

        scene.world().setKineticSpeed(kinetic, -128);
        setGauge(scene, gaugePos, 10, Travel.BACK);
        scene.idle(10);
        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("Higher RPM holds higher pressure, so packages travel faster, up to 128 RPM in either direction");
        scene.idle(85);

        scene.markAsFinished();
    }

    public static void gauge(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_gauge", "Reading Travel with Pneumatic Gauges");
        basePlate(scene, 7);

        BlockPos compPos = util.grid().at(0, 2, 3);
        BlockPos gaugePos = util.grid().at(4, 1, 3);
        Selection kinetic = util.select().fromTo(0, 2, 3, 0, 2, 4);

        placeBox(scene, util, 0, 1, 3, terminal(Direction.EAST));
        placeBox(scene, util, 0, 2, 3, compressor(Direction.DOWN, false));
        placeBox(scene, util, 0, 2, 4, motor(Direction.NORTH));
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeRunWithGauge(scene, util);
        scene.world().setKineticSpeed(kinetic, 0);

        showRun(scene, util, 1, 1, 3, 3, Direction.DOWN);
        show(scene, util, 5, 1, 3);
        scene.idle(10);
        show(scene, util, 4, 1, 3);
        scene.idle(10);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("The Pneumatic Gauge is a section of pipe: packages pass through it and it joins the run's pressure");
        scene.idle(90);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(gaugePos))
                .text("Like pipes, it only connects along its axis");
        scene.idle(85);

        show(scene, util, 0, 1, 3);
        show(scene, util, 6, 1, 3);
        scene.idle(5);
        show(scene, util, 0, 2, 3);
        show(scene, util, 0, 2, 4);
        scene.idle(10);
        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(gaugePos, Direction.NORTH))
                .text("While no package can cross it, the pointer rests on the centre mark");
        scene.idle(85);

        scene.overlay().showText(110)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(gaugePos, Direction.NORTH))
                .text("Once a terminal can send through it, the pointer slides towards where packages travel, further the faster they go");
        scene.idle(10);
        scene.effects().indicateSuccess(compPos);
        // Each speed holds the run at its own pressure: 16 → 3, 32 → 4, 64 → 6, 128 → 10 AIR/pipe.
        for (int rpm : new int[] {16, 32, 64, 128}) {
            scene.world().setKineticSpeed(kinetic, rpm);
            setGauge(scene, gaugePos, PneumaticMath.targetAirPerPipe(PneumaticMath.compressorPowerFraction(rpm)),
                    Travel.FORWARD);
            scene.idle(25);
        }
        scene.idle(10);

        scene.world().setKineticSpeed(kinetic, -64);
        scene.effects().indicateSuccess(compPos);
        setGauge(scene, gaugePos, 6, Travel.BACK);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(gaugePos, Direction.NORTH))
                .text("Reverse the compressor and travel turns round, so the pointer slides the other way");
        scene.idle(90);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("Stop the compressor and the pressure bleeds away: below minimum nothing launches, and the pointer returns to the centre");
        scene.world().setKineticSpeed(kinetic, 0);
        setGauge(scene, gaugePos, 1, Travel.NONE);
        scene.idle(90);

        scene.world().setKineticSpeed(kinetic, -96);
        scene.effects().indicateSuccess(compPos);
        setGauge(scene, gaugePos, 8, Travel.BACK);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(gaugePos))
                .text("Engineer's Goggles show the exact AIR per pipe, package speed and direction");
        scene.idle(85);

        scene.markAsFinished();
    }

    public static void pipe(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pressurized_fluid_pipe", "Laying Pressurized Fluid Pipes");
        basePlate(scene, 7);

        for (int x = 2; x <= 5; x++) {
            placeBox(scene, util, x, 1, 3, pipe(Direction.Axis.X, x > 2, x < 5));
        }
        placeBox(scene, util, 6, 1, 3, terminal(Direction.WEST));
        placeBox(scene, util, 6, 2, 3, compressor(Direction.DOWN, false));

        showRun(scene, util, 2, 1, 3, 5, Direction.WEST);
        scene.idle(10);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(3, 1, 3))
                .text("Pressurized Fluid Pipes are straight glass tubes that only connect along their axis");
        scene.idle(90);

        BlockPos turnPos = util.grid().at(3, 1, 3);
        scene.overlay().showControls(util.vector().topOf(turnPos), Pointing.DOWN, 40)
                .rightClick()
                .withItem(AllItems.WRENCH.asStack());
        scene.idle(7);
        scene.world().modifyBlock(turnPos, state -> pipe(Direction.Axis.Z, false, false), false);
        scene.idle(10);

        scene.overlay().showText(80)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(turnPos))
                .text("A wrench turns a pipe a quarter turn around the clicked face");
        scene.idle(85);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(turnPos))
                .text("Pipes never bend corners, so perpendicular pipes do not join the same run");
        scene.idle(90);

        scene.world().modifyBlock(turnPos, state -> pipe(Direction.Axis.X, true, true), false);
        scene.idle(10);

        show(scene, util, 6, 1, 3);
        scene.idle(5);
        show(scene, util, 6, 2, 3);
        scene.idle(10);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(4, 1, 3))
                .text("Terminals attach to any pipe block; compressors couple onto terminals, never onto pipes");
        scene.idle(90);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(2, 1, 3))
                .text("All pipes in one straight run share the same air pressure");
        scene.idle(85);

        scene.markAsFinished();
    }

    public static void terminal(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("pneumatic_terminal", "Sending Packages through Pneumatic Terminals");
        basePlate(scene, 9);

        BlockPos sourcePos = util.grid().at(1, 1, 4);
        BlockPos destPos = util.grid().at(7, 1, 4);
        BlockPos packagerPos = util.grid().at(0, 1, 4);
        BlockPos chestPos = util.grid().at(8, 1, 4);
        BlockPos compPos = util.grid().at(1, 2, 4);
        Selection kinetic = util.select().fromTo(1, 2, 4, 1, 2, 5);

        // The Packager sits beside the source terminal with its hatch pointing at it; both
        // doors face the camera, so nothing stands in front of them.
        placeBox(scene, util, 1, 1, 4, withPort(terminal(Direction.EAST), Direction.WEST));
        placeBox(scene, util, 0, 1, 4, packager(Direction.EAST));
        placeBox(scene, util, 7, 1, 4, terminal(Direction.WEST));
        placeBox(scene, util, 8, 1, 4, Blocks.CHEST.defaultBlockState());
        for (int x = 2; x <= 6; x++) {
            placeBox(scene, util, x, 1, 4, pipe(Direction.Axis.X, x > 2, x < 6));
        }
        placeBox(scene, util, 1, 2, 4, compressor(Direction.DOWN, false));
        placeBox(scene, util, 1, 2, 5, motor(Direction.NORTH));
        scene.world().setKineticSpeed(kinetic, 64);

        show(scene, util, 1, 1, 4);
        scene.idle(5);
        show(scene, util, 0, 1, 4);
        scene.idle(10);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(sourcePos))
                .text("Pneumatic Terminals attach to a pressurized pipe on any side except their door");
        scene.idle(90);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().blockSurface(sourcePos, Direction.WEST))
                .text("A Packager with its hatch facing the terminal connects through a port on that side");
        scene.idle(90);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(packagerPos))
                .text("Terminals pull packages from adjacent Packagers or inventories");
        scene.idle(90);

        showRun(scene, util, 2, 1, 4, 6, Direction.WEST);
        scene.idle(8);
        show(scene, util, 7, 1, 4);
        show(scene, util, 8, 1, 4);
        scene.idle(10);

        scene.overlay().showText(90)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(4, 1, 4))
                .text("Packages travel through the tubes to the nearest terminal whose address matches");
        scene.idle(95);

        show(scene, util, 1, 2, 4);
        show(scene, util, 1, 2, 5);
        scene.idle(10);
        scene.overlay().showText(100)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(compPos))
                .text("Travel is one-way: a pushing compressor lets its terminal send, a sucking one makes it receive");
        scene.idle(105);

        scene.overlay().showControls(util.vector().topOf(destPos), Pointing.DOWN, 45)
                .rightClick()
                .withItem(AllItems.PACKAGE_FILTER.asStack());
        scene.idle(10);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(destPos))
                .text("Terminals accept any address by default; edit the address field on the terminal screen to restrict them");
        scene.idle(90);

        openDoor(scene, sourcePos);
        scene.overlay().showText(95)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().centerOf(4, 1, 4))
                .text("Packages move at a speed set by the run's air pressure");
        sendPackage(scene, "Depot", 2.25, 6.75, 1, 4);
        openDoor(scene, destPos);
        scene.idle(10);

        scene.effects().indicateSuccess(destPos);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(chestPos))
                .text("The receiving terminal hands packages to an adjacent inventory");
        scene.idle(90);

        // A second, upright terminal sitting on top of a vertical pipe stub behind the run.
        BlockPos uprightPos = util.grid().at(4, 2, 2);
        placeBox(scene, util, 4, 1, 2, pipe(Direction.Axis.Y, false, false));
        placeBox(scene, util, 4, 2, 2, terminal(Direction.DOWN));
        show(scene, util, 4, 1, 2);
        scene.idle(5);
        show(scene, util, 4, 2, 2);
        scene.idle(10);
        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(uprightPos))
                .text("Terminals stay upright, so a pipe can also meet them from below or above");
        scene.idle(90);
        scene.world().hideSection(util.select().fromTo(4, 1, 2, 4, 2, 2), Direction.UP);
        scene.idle(15);

        scene.overlay().showText(85)
                .attachKeyFrame()
                .placeNearTarget()
                .pointAt(util.vector().topOf(sourcePos))
                .text("Each terminal's single door slot holds one package until it is dispatched");
        scene.idle(85);

        scene.markAsFinished();
    }
}
