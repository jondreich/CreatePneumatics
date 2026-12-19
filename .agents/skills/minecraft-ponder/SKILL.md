---
name: minecraft-ponder
description: Add and verify Create/Ponder tutorial scenes for a NeoForge 1.21.1 Create addon. Use when implementing Ponder scenes, tags, schematics, or lang keys, or when debugging Ponder scenes that fail to load or render blank. Covers Ponder 1.0.82 + Create 6.0.10 APIs and the verified HeadlessMc visual check workflow.
---

# Minecraft Ponder scenes (Ponder 1.0.82 / Create 6.0.10)

Ponder scenes are **client-only**. A scene is registered against an item/block registry ID, loads an `.nbt` schematic under `assets/<modid>/ponder/`, and is built in code with `SceneBuilder`. Scene text is localized from `assets/<modid>/lang/en_us.json`.

## 1. Registration skeleton

Register the plugin during client setup (before `FMLLoadCompleteEvent`), matching Create's `CreateClient.clientInit` pattern:

```java
// client-only @Mod(value = MODID, dist = Dist.CLIENT)
modEventBus.addListener(MyClient::clientInit);

private static void clientInit(FMLClientSetupEvent event) {
    PonderIndex.addPlugin(new MyPonderPlugin());
}
```

```java
public class MyPonderPlugin implements PonderPlugin {
    @Override public String getModId() { return MODID; }
    @Override public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> h) { MyScenes.register(h); }
    @Override public void registerTags(PonderTagRegistrationHelper<ResourceLocation> h) { MyTags.register(h); }
}
```

- `PonderSceneRegistrationHelper<ResourceLocation>` is the direct helper; register by block/item registry ID (`ModBlocks.X.getId()`). The BlockItem ID must match the block ID.
- `helper.asLocation("pneumatic/compressor")` resolves to `assets/<plugin modId>/ponder/pneumatic/compressor.nbt`. `addStoryBoard("pneumatic/compressor", MyScenes::compressor, MyTags.PNEUMATICS)` uses the plugin namespace, not the component namespace.
- Scene ID is the **first argument to `scene.title(id, title)`**, and drives lang keys; keep it equal to the item/block name for sanity.
- Tags: `helper.registerTag("pneumatics").addToIndex().item(ModBlocks.X.get()).title("...").description("...").register();` then `helper.addToTag(TAG).add(ModBlocks.X.getId())...`; tag keys are `<modid>.ponder.tag.<tag>` and `.description`.

## 2. Schematics / scene bounds

**Ponder's scene bounds are derived from blocks actually placed from the schematic, including air blocks.** `StructureTemplate.load` reads `size`, `palette`, `blocks`, `entities`; `PonderSceneRegistry` calls `placeInWorld` into `PonderLevel`, and `SchematicLevel.setBlock` expands `bounds` for every placed block. Consequences:

- A missing `.nbt` logs `Ponder schematic missing` and gives a 1-block world; `ReplaceBlocksInstruction` ignores out-of-bounds positions.
- A schematic with `size` but no block entries still yields a 1-block bounds. List every cell (including air) or place real blocks in the schematic.
- `PonderScene` uses the world bounds for the camera/baseplate, so the schematic must cover the baseplate and full rig height.

Recommended code-only rig pattern used in this repo:

1. `scripts/generate_ponder_schematics.py` writes a Create-style checkerboard baseplate at `y=0` (`white_concrete`/`snow_block`) and explicit `minecraft:air` entries for every cell up to `maxY`. Change sizes there and rerun.
2. Scene starts with `scene.configureBasePlate(0, 0, size); scene.showBasePlate(); scene.idle(5);` (baseplate size = schematic X/Z span).
3. Place all hidden machines at tick 0 with `scene.world().setBlocks(util.select().position(pos), state, false)` (the `CreateSceneBuilder` override marks `SmartBlockEntity`s virtual; raw PonderWorldInstructions `setBlock` also works for simple blocks but prefer `setBlocks`/`modifyBlocks`/`restoreBlocks`). Then reveal with `scene.world().showSection(selection, Direction.DOWN/WEST/...); scene.idle(...)`.
4. Use `scene.world().modifyBlock(pos, state -> ..., false)` for blockstate changes (e.g. gauge `POWER`), and `CreateSceneBuilder.world().setKineticSpeed(selection, rpm)` for kinetic speed (it sets the BE `Speed` NBT; also works on our compressor/motor).

NBT structure format (MC 1.21.1): gzip root compound (`""`) with `size` int list `[sx,sy,sz]`, `entities` empty list, `blocks` list of `{pos:[x,y,z], state:int}`, `palette` list of `{Name:"minecraft:air"}` / optional `Properties` compound, and `DataVersion` (3955 for 1.21.1). Both `palette` (singular) and `palettes` (list of lists) are accepted by `StructureTemplate.load`; Create's own schematics use `palette`.

## 3. Scene anatomy and client-only reality

- Ponder levels are client-side. Block entities that guard on `instanceof ServerLevel` (our compressor/gauge/terminal and SavedData networks) **do not tick logic in Ponder**. Drive all observable state explicitly:
  - Gauge pressure bands: `modifyBlock(gaugePos, s -> s.setValue(GaugeBlock.POWER, n), false)`.
  - Compressor/motor rotation: `setKineticSpeed(selection, rpm)` and `scene.effects().rotationSpeedIndicator(pos)` / `indicateSuccess(pos)`.
  - Packages: spawn our client-renderable `PneumaticPackageEntity` with `scene.world().createEntity(level -> { var e = new ...; e.setBox(packageStack); e.setPos(...); e.setNoGravity(true); return e; })`, move with repeated `modifyEntity(link, e -> e.setPos(...))` + short `idle`, then `modifyEntity(link, Entity::discard)`.
  - Create blocks: `AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(BlockStateProperties.FACING, ...)`, `AllBlocks.PACKAGER.getDefaultState().setValue(BlockStateProperties.FACING, ...).setValue(PackagerBlock.POWERED, false)`, `AllBlocks.PACKAGE_FROGPORT`, `AllItems.WRENCH.asStack()`, `AllItems.PACKAGE_FILTER.asStack()`, `PackageStyles.getDefaultBox()`, `PackageItem.addAddress(box, "Depot")`.
- Useful methods (verified):
  - `scene.world().showSection(Selection, Direction)`, `showIndependentSection`, `hideSection`, `modifyBlock`, `setBlocks`, `setKineticSpeed`, `createEntity`, `modifyEntity`, `modifyBlockEntityNBT`.
  - `scene.overlay().showText(ticks).attachKeyFrame().placeNearTarget().pointAt(Vec3).text("...")`
  - `scene.overlay().showControls(Vec3, Pointing.DOWN, ticks).rightClick().withItem(ItemStack)`
  - `scene.effects().indicateSuccess(BlockPos)`, `emitParticles(Vec3, scene.effects().simpleParticleEmitter(ParticleTypes.CLOUD, Vec3.ZERO), 1, 25)`
  - `scene.idle(ticks)`, `scene.markAsFinished()`.
- Text timing: `showText(n)` lasts ~n ticks; schedule `idle(n + 5)` before the next text to avoid overlapping boxes. Pointing at targets near the right/bottom edge can push the text box close to the edge; adjust `pointAt` or add camera/offset if needed.
- `scene.title(id, title)` and `.text(...)` still need **manual lang keys** in `en_us.json` (English defaults are editing-mode only):
  - `<modid>.ponder.<sceneId>.header`
  - `<modid>.ponder.<sceneId>.text_1`, `.text_2`, ... in the exact order of `.text(...)` calls (1-based)
  - `<modid>.ponder.tag.<tag>` and `<modid>.ponder.tag.<tag>.description`

## 4. Verify in the real client

1. `./gradlew build && bash scripts/run-gametests.sh`
2. Copy `build/libs/create_pneumatics-0.1.0.jar` to the HeadlessMc profile `mods/` dir (`~/Library/Application Support/headlessmc/client/cp-test/mods/`).
3. Follow `.agents/skills/minecraft-testing/SKILL.md` launch steps; use **short timeouts** for every call. Restart the MCP daemon if the `ToolResponseRecord` encoder RPC error appears (it kills the client; relaunch and re-enter the world).
4. Open a scene with `/ponder <itemId>` (e.g. `/ponder create_pneumatics:pneumatic_compressor`) via HMC `chat`. **Do not use `/ponder scene <id>`** — Ponder treats `scene` as an item ID and logs `Could not find ponder scenes for item: minecraft:scene`. `/ponder index` opens the Ponder index, `/ponder tags` opens tags.
5. The client often sits on `PauseScreen`; HMC `chat` still sends commands and PonderUI opens over it — don't waste calls trying to dismiss the pause screen.
6. Scene length ≈ total idle ticks / 20 seconds. Capture screenshots at key moments (use a small Python loop with `game_command screenshot`), inspect the PNGs with `read`, and check `logs/latest.log` for `Ponder schematic missing`, exceptions, or wrong text keys.
7. Checklist: all texts appear in order and no missing/wrong lang key; baseplate/rig centered and visible; models orient correctly; gauge needle changes; package entity visible moving in the tube; tools/filter icons render; `markAsFinished` ends scene cleanly; `/ponder index` lists the new category with title/description.
