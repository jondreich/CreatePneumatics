---
name: minecraft-testing
description: Test the Create Pneumatics mod non-interactively and drive a real Minecraft client. Use when verifying mod changes, running GameTests, debugging registry/world behavior, capturing client screenshots, or setting up Minecraft MCP harnesses on macOS or Linux.
---

# Minecraft testing

Pick the lightest layer that can answer your question:

| Layer | What it tests | Platform | Setup |
|---|---|---|---|
| 1. GameTests (`scripts/run-gametests.sh`) | Server-side logic: Create loads, blocks/entities/registries, world simulation | macOS + Linux | None (in repo) |
| 2. HeadlessMc MCP | Real client menu/world, screen + input control, logs, headless or rendered | macOS + Linux | `scripts/mcp/headlessmc-mcp.sh` + MCP config |
| 3. blockwright | Playwright-style client/server visual tests, screenshots, UI inspection | Linux x64 only | npm packages, see `references/harnesses.md` |
| 4. Cua Driver / Peekaboo | Generic desktop control + screenshots (`read` an image to see it) | macOS | See `references/harnesses.md` |

See `references/harnesses.md` for the full landscape (mc-runtime-test, Calcite, Mineflayer, etc.) and why most are macOS-unsuitable.

## 1. Headless GameTests (start here)

From the repo root:

```bash
./gradlew build              # fast compile + jar
./gradlew runData            # datagen/registry smoke test
bash scripts/run-gametests.sh
```

- `scripts/run-gametests.sh` writes `run/eula.txt`, runs `runGameTestServer` headlessly (dedicated world `run/gametest-world`), tees output to `run/logs/gametests-run.log`, and parses log markers so failure detection does not rely on Gradle's exit code alone. Extra args are forwarded to Gradle.
- Current tests live in `src/main/java/com/jondreich/createpneumatics/gametest/CreatePneumaticsGameTests.java`; structure templates live in `src/main/resources/data/create_pneumatics/structure/` (e.g. `empty.nbt`).
- **EULA trap:** if `run/eula.txt` is missing, Minecraft logs the EULA message and exits 0 without running tests. Always confirm the log says `GAME TESTS COMPLETE` / `All N required tests passed :)` and not `required tests failed` or `No test functions were given`.
- These run on a dedicated server (no renderer/window) — they cannot show the screen or capture screenshots. Use layer 2 for that.
- GameTests use `run/gametest-world`; `runServer`/`runClient` use `run/world`. Don't run them concurrently; delete the relevant world dir if you need a clean run.

## 2. Agent-driven Minecraft client with HeadlessMc MCP (macOS + Linux)

HeadlessMc MCP exposes stdio MCP tools to install/launch/control Minecraft:
`hmc`, `hmc_job`, `launch_client`, `start_server`, `list_instances`, `instance_log`, `server_command`, `stop_instance`, `get_screen`, `get_state`, `click`, `set_text`, `press_key`, `chat`, `connect`, `disconnect`, `wait_for`, `game_command`, plus profile tools.

### Setup (once per machine)

The wrapper downloads the pinned native release (`0.1.0`, ~96 MB) into `.tools/headlessmc-mcp/` (gitignored) and verifies its SHA-256. Supported: macOS arm64/x64, Linux x64/arm64.

Register the MCP server with pi from the repo root (verified on macOS with `pi` 1.10.0; 21 tools connect):

```bash
# project-local config is read only after the project is trusted:
pi mcp add -l headlessmc -- bash scripts/mcp/headlessmc-mcp.sh
# or user-level (works from any cwd; use an absolute path):
pi mcp add headlessmc -- bash "$PWD/scripts/mcp/headlessmc-mcp.sh"
pi mcp list
```

- `pi mcp add -l` writes `.pi/mcp.json`; do not commit it. `pi mcp list` does not read project `.pi/mcp.json` until the project is trusted.
- Tool names are `mcp__headlessmc__*`. With pi's default `codemode` exposure, call them through codemode `api()`/`tools.mcp__headlessmc__*`; use `"exposure": "direct"` in the config if you want them declared directly.
- Pi connects MCP servers at startup; restart the session (or `/reload`) after adding the server, and confirm with `pi mcp list`. If MCP tools are unavailable in the current session, fall back to layer 1 or ask the user to restart.

**Java 21 gotcha (verified on macOS, HMC MCP 0.1.0):** automatic Java download from foojay can fail (`Failed to process response` / `API returned 404`). Point HeadlessMc at a local JDK 21 instead and disable downloads. Through the MCP server's `hmc` tool:

```text
config set hmc.java.versions /Library/Java/JavaVirtualMachines/temurin-21.jdk/Contents/Home
config set hmc.java.download false
```

On macOS resolve the path with `/usr/libexec/java_home -v 21`; on Linux pass your JDK 21 home (e.g. `/usr/lib/jvm/java-21-openjdk-amd64`). Verify with `java list` (should show a Java 21 entry).

### Reusing the Modrinth App login (verified on macOS)

HeadlessMc can reuse the Minecraft account already signed in to a local Modrinth App install — no interactive Microsoft device-code login needed:

```bash
python3 scripts/mcp/import-modrinth-auth.py
```

Then in the same MCP flow: `hmc` tool `account select <username>` (confirm with `account list`).

- The script reads the active row in Modrinth App's SQLite DB (`minecraft_users`) from `~/Library/Application Support/ModrinthApp` (macOS) or `$XDG_DATA_HOME/ModrinthApp` / `~/.local/share/ModrinthApp` / `~/.local/share/com.modrinth.ModrinthApp` (Linux); override with `--modrinth-dir` / `--hmc-dir` or `MODRINTH_APP_DIR` / `HMC_DATA_DIR`.
- It writes HeadlessMc's `.auth/default/.accounts.json` (macOS: `~/Library/Application Support/headlessmc`, Linux: `~/.local/share/headlessmc`), keeps existing accounts, sets mode 600, prints no secrets, and warns if the token is expired. Never commit these files.
- Verified on macOS: `account list` showed `Meteoric ... msa default`; `launch_client` without `offline` used `--username Meteoric --userType msa` (`Setting user: Meteoric`, no 401); `headless=false` rendered with OpenGL 4.1; `game_command` `screenshot` saved a PNG under the profile's `screenshots/hmc_*.png` (readable with `read` for vision). `game_command help` lists HMC-Specifics commands (`render`, `gui`, `screenshot`, `key`, `metrics`, ...).
- The imported token expires (Modrinth App tokens last ~24h here, no refresh flow wired up). Open/launch the Modrinth App so it refreshes, then re-run the script.

### Driving this mod (verified end-to-end on macOS)

**Timeouts and the MCP encoder bug (learned the hard way):** keep every HMC call and helper script short (roughly ≤ 60–90s) and print progress between steps. Long blocking commands / script loops have hung or been aborted, and long-lived MCP sessions eventually return `RPC error ... Unable to encode object of type ...ToolResponseRecord with ...McpJavaToolResponseEncoder`. When that error appears, restart the daemon (`pkill -f hmc_daemon.py; pkill -f 'headlessmc-mcp-macos-arm64'`) — this also kills the client instance — then relaunch and re-enter the world. Fresh daemon + one short script per scene works reliably. Do not poll/wait in long sleeps inside a single bash call.

1. Build the mod jar: `./gradlew build` → `build/libs/create_pneumatics-<version>.jar`.
2. Create a profile via the MCP `create_profile` tool: `{name: "cp-test", version: "1.21.1", loader: "neoforge"}`. The MCP server installs NeoForge 21.1.268 and JDK selection uses the config above.
3. Install Create from Modrinth via the `hmc` tool: `mod add mod create cp-test --platform=modrinth` (downloads `create-1.21.1-6.0.10.jar`, whose jar-in-jar includes Ponder/Flywheel/Registrate). Copy your local jar into the profile's `mods/` dir (macOS: `~/Library/Application Support/headlessmc/client/<profile>/mods/`).
4. Launch with `launch_client`: `{profile: "cp-test", headless: true, offline: true, timeoutSeconds: 300}`. It returns once the client reaches the main menu (`screen: AccessibilityOnboardingScreen` on a fresh profile) and prints an instance id (e.g. `instance 1`). First launch downloads ~830 MB of assets; later launches are quick.
   - Keep launch + control in the **same MCP session**: instances launched by the MCP server exit when that server process stops.
   - `Failed to fetch user properties ... 401` in the log is expected noise for offline headless accounts.
   - Confirmed in `instance_log` / `logs/latest.log`: `Create Pneumatics initialized`, `Create 6.0.10 initializing!`, and both mods in the mod list.
5. Use the game tools on that instance id: `get_screen` (JSON screen + buttons/text fields with ids), `get_state` (in-world/metrics), `click`/`set_text`/`press_key`/`chat`/`game_command`, `wait_for` (`in_world`, `menu`, `screen:<Name>`, `log:<regex>`), `instance_log` (supports `regex`).
   - **Pause screen quirk:** after loading a singleplayer world the client often auto-pauses on `PauseScreen`. `click` on "Back to Game", `press_key` with `"escape"`, and `game_command key escape` did not reliably dismiss it, but HMC `chat` still delivers commands directly and screens/interfaces (including PonderUI) open and animate even over the paused screen. Don't burn calls fighting the pause menu; verify `get_state.screen` and send commands via `chat`.
   - **Selecting an existing world:** click the world row with `game_command` `click p 213 66` (fresh `get_screen` may be needed after launch), then click the `Play Selected World` element; wait ~8–10s and confirm `get_state.inWorld` and `screen`/position.
6. **Superflat test/demo world:** on `CreateWorldScreen`, the `World` tab is not listed in `get_screen` elements—use `game_command` `click p 213 14` to click the World tab (427x240 GUI), then click the `World Type: Default` cycle button until it shows `World Type: Superflat`. Set Game Mode Creative and Allow Commands ON on the Game tab first, then create the world. Default superflat ground top is y=-61, so build at y=-60.
7. **Rendering vs headless:** `headless=true` stubs LWJGL — good for menus/world logic without a display. For a real rendered window/screenshots, launch with `headless=false` on a **logged-in graphical session** (macOS WindowServer or Linux/X11/Wayland) with an authenticated account (import from Modrinth App above, or `hmc login`), not an offline account. On macOS with the imported Modrinth auth, `headless=false` rendered at OpenGL 4.1 and `game_command` `screenshot` saved a PNG (verified). HMC-Specifics and `hmc-mcp-bridge` are installed into the profile automatically by the MCP server.
8. **Container screens / GUIs:** HMC has no world right-click command. Temporarily add a server command that calls `player.openMenu(be, pos)`, rebuild/copy the jar, launch the rendered client, enter a world, `/setblock` the block, run the temp command, and take a screenshot; remove the temp command before committing. `get_screen` lists custom `EditBox` (`kind: textField`) and widgets; `set_text` requires `{"instance":"1","elementId":<id>,"text":"..."}`. See `.agents/skills/minecraft-gui/SKILL.md`.
9. **Ponder scenes:** open them with `/ponder <itemId>` (e.g. `/ponder create_pneumatics:pneumatic_compressor`) via HMC `chat`; Ponder 1.0.82 has **no** `/ponder scene <id>` syntax (it treats `scene` as an item ID and logs `Could not find ponder scenes for item: minecraft:scene`). `/ponder index` and `/ponder tags` open the index/tag screens. Scene length ≈ total idle ticks / 20s; capture a few `game_command screenshot` frames in a short script and inspect them. See `.agents/skills/minecraft-ponder/SKILL.md` for scene authoring and schematic gotchas.
10. Always `stop_instance` when done so stray game processes do not linger.

Attaching to a client started by `./gradlew runClient` is supported by HeadlessMc MCP if HMC-Specifics + `hmc-mcp-bridge` jars are in the game's mods folder, but wiring those into the ModDevGradle dev run is not set up in this repo — prefer the release-jar profile above unless you verify it.

## 3. Linux x64 visual tests with blockwright

Only use on Linux x64 (Ubuntu 24.04+ baseline); it is explicitly unsupported on macOS. It is purpose-built for Minecraft 1.21.1 NeoForge: Playwright fixtures, hidden software-rendered client+server, screenshots/video, UI inspection, world assertions, frozen ticks. See `references/harnesses.md` for install and `blockwright.toml` / MCP config snippets.

## 4. Desktop automation fallback (macOS)

If you need to see/drive an arbitrary app or the dev client window: save a screenshot (`screencapture -x /tmp/screen.png`, needs Screen Recording permission) and `read` it; send input via `osascript`/System Events (Accessibility permission) or Cua Driver MCP / Peekaboo. See `references/harnesses.md`.
