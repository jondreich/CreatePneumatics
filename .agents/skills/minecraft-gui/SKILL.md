---
name: minecraft-gui
description: Add a Create-style container GUI/menu to a NeoForge 1.21.1 Create 6.0.10 addon, including custom textures, networking, slot rules, animated block-entity doors, and visual verification with HeadlessMc. Use when adding an interactive screen to a block (e.g. the Pneumatic Terminal's single-door teller interface).
---

# Minecraft container GUIs (Create style)

Reference implementation: `PneumaticTerminalScreen` / `PneumaticTerminalMenu` / `PneumaticTerminalConfigurationPacket` / `ModMenus`. It mirrors Create's `PackagePortScreen`/`PackagePortMenu` (frogport) but with a custom brass sheet and one slot.

## 1. Registration

1. **Menu type** (`ModMenus`): `DeferredRegister<MenuType<?>>` on `Registries.MENU`; create with NeoForge `IMenuTypeExtension.create(PneumaticTerminalMenu::new)`. Register the deferred register on the mod bus.
2. **Block entity**: implement `MenuProvider` (`getDisplayName()` + `createMenu(int, Inventory, Player)`); extend Create's `MenuBase<YourBlockEntity>` for the menu. Opening from the block uses NeoForge's `player.openMenu(be, pos)` (`BlockPos` extra data is read on the client by `createOnClient(RegistryFriendlyByteBuf)` via `extraData.readBlockPos()`).
3. **Client screen**: register in `RegisterMenuScreensEvent` on the mod bus: `event.register(ModMenus.X.get(), YourScreen::new)`.
4. Extend Create's `AbstractSimiContainerScreen<YourMenu>`; call `setWindowSize(width, height + AllGuiTextures.PLAYER_INVENTORY.getHeight())` **before** `super.init()`. Use `getGuiLeft()/getGuiTop()`, `renderPlayerInventory(graphics, leftPos + 30, topPos + 8 + imageHeight - 108)`, and `extraAreas` for JEI.

## 2. Layout rules (verified against Create 6.0.10)

- Frogport reference: `FROGPORT_BG` is 220x82 and **already contains 18 slots and the confirm button artwork**; `FROGPORT_HEADER` is 214x17 blue-grey; `FROGPORT_SLOT`/`FROGPORT_EDIT_NAME` are separate sheet patches. Do not try to erase slots from `FROGPORT_BG`; ship your own texture sheet when changing slot count or color.
- Menu slots are top-left of the 16x16 item area; the 18x18 frame is at `(slotX - 1, slotY - 1)`. Our single door slot: frame at 101,17; `SlotItemHandler` at 102,18; player slots at `(38,108)` (`addPlayerSlots(38,108)`).
- Custom sheet layout used here (`textures/gui/pneumatic_terminal.png`, 256x256): BG `(0,0,220,82)`, header `(0,90,214,17)`, edit icon `(230,93,13,13)`, 18x18 button states at `(0/18/36/54/72, 120)` for normal/hover/down/green/disabled. Screen blits with `graphics.blit(SHEET, x, y, u, v, w, h)`.
- Header/address pattern: `EditBox` with `NoShadowFontWrapper(font)`, `setBordered(false)`, dark text color, `setResponder` to re-center as you type; when unfocused draw placeholder (item name if empty) + edit icon. `AbstractSimiContainerScreen` already ignores labels and routes Enter/typing correctly; override `keyPressed` only to unfocus the EditBox on Enter.
- `IconButton` draws `AllGuiTextures.BUTTON_*` backgrounds + `AllIcons.I_CONFIRM`. To theme it, subclass `IconButton` and override `drawBg(GuiGraphics, AllGuiTextures)` to blit your own 18x18 states; the callback closes the container.
- Slots must be package-only via the block entity's `ItemStackHandler.isItemValid`; `SlotItemHandler.mayPlace` calls it. `SlotItemHandler` is backed by an `IItemHandler`: override `quickMoveStack` and `moveItemStackTo` using `slot.setByPlayer(copy)` instead of mutating `slot.getItem()` in place (copy Create `PackagePortMenu`'s safe-move pattern).

## 3. Config sync

- Do **not** reuse Create's `PackagePortConfigurationPacket` (it casts to `PackagePortBlockEntity`). Add your own `CustomPacketPayload` record: `TYPE` resource location, `StreamCodec.composite(BlockPos.STREAM_CODEC, ..., ByteBufCodecs.STRING_UTF8, ..., ctor)`, register in the mod constructor via `RegisterPayloadHandlersEvent` → `event.registrar("1").playToServer(TYPE, STREAM_CODEC, Handler::handle)`.
- Handler: `context.enqueueWork(() -> { if (context.player() instanceof ServerPlayer p) ...; validate distance <= 64; be.setAddressFilter(...); })`.
- Screen `removed()` sends the payload (covers confirm button, Escape, and screen replacement); keep server-side shortcuts consistent if desired.

## 4. Animated door while open

Create's `AnimatedContainerBehaviour<YourMenu>` does open-count sync:
- BE `addBehaviours`: `openTracker = new AnimatedContainerBehaviour<>(this, YourMenu.class)`.
- Menu constructor (server side): `BlockEntityBehaviour.get(be, AnimatedContainerBehaviour.TYPE).startOpen(player)`; `removed(player)`: `stopOpen(player)` (server only).
- Client BE reads `openTracker.openCount` (synced as clientPacket `OpenCount`); hold your door open while `openCount > 0`, release on close.

## 5. Visual verification (HeadlessMc)

- No HMC command can right-click a world block. Temporarily register a server command that resolves a `BlockPos` and calls `player.openMenu(be, pos)`, build, copy `build/libs/*.jar` to the `cp-test` profile mods dir, launch the rendered client, enter a world, `/setblock` the block and run the temp command. **Remove the temp command, rebuild, and rerun GameTests before committing.**
- HMC `get_screen` exposes `EditBox` as `kind: textField` and custom `IconButton` widgets; automation: click the field element, `set_text` with `{"instance":"1","elementId":<id>,"text":"..."}` (elementId is required), click the confirm widget (element id from `get_screen`), reopen and verify the value persisted — this also proves the config payload round-trip.
- Clean screenshots for PRs: disable tutorial toast/chat or crop; follow `minecraft-visual-review`.
