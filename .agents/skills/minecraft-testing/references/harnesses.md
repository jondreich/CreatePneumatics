# Minecraft agent harnesses and visual testing options

Snapshot as of late 2026 for a Minecraft 1.21.1 NeoForge mod on macOS + Linux. Verify current version support before adopting; pre-1.0 tools move fast.

## Chosen in-repo setup

### HeadlessMc MCP (macOS + Linux) — primary MCP client driver
- Repo: https://github.com/headlesshq/headlessmc-mcp (prototype, MIT)
- Release used: `0.1.0` (native binaries: macOS arm64/x64, Linux x64/arm64, Windows x64, plus a Java 25+ jar).
- Wrapper: `scripts/mcp/headlessmc-mcp.sh` downloads the pinned binary to `.tools/headlessmc-mcp/0.1.0/` with SHA-256 check and execs it as a stdio MCP server.
- Register (do not commit `.pi/mcp.json`):
  ```bash
  pi mcp add -l headlessmc -- bash scripts/mcp/headlessmc-mcp.sh
  ```
- Tools: install/launch versions (vanilla/Fabric/Forge/NeoForge); profiles; multiple concurrent clients/servers with isolated game dirs; `get_screen`, `get_state`, `click`, `set_text`, `press_key`, `chat`, `game_command`, `wait_for`, `instance_log`, `server_command`, `stop_instance`. HMC-Specifics supports 1.21.1 NeoForge and is auto-installed alongside `hmc-mcp-bridge`.
- Verified on macOS (2026-12-19): wrapper downloads + checksum-verifies, `pi mcp list` connects (21 tools), profile + Modrinth Create install + headless offline NeoForge 1.21.1 client launch (our mod loaded) + `get_screen`/`get_state`/`instance_log`/`stop_instance` all work. Reusing the Modrinth App login (`scripts/mcp/import-modrinth-auth.py`) gave an authenticated launch (`Setting user: ...`, no 401), and `headless=false` rendered via OpenGL 4.1 with working `game_command` `screenshot` PNG capture.
- Limits: prototype; rendering needs `headless=false` + logged-in desktop session + authenticated account (offline/headless has no renderer); MCP config must exist before pi starts; Java auto-download from foojay can fail — set `hmc.java.versions` to a local JDK 21 home and `hmc.java.download=false` via the `hmc` tool; imported Modrinth tokens expire ~24h (re-run after Modrinth App refreshes); instances launched by the MCP server exit when its process stops.
- Attaching to a client launched elsewhere (e.g. `./gradlew runClient`): put HMC-Specifics (1.21.1 NeoForge) + `hmc-mcp-bridge-0.1.0.jar` in the game's mods folder; not yet wired for ModDevGradle dev runs.
- HeadlessMc itself: https://github.com/headlesshq/headlessmc (CLI launcher), docs https://headlesshq.github.io/headlessmc/getting-started/.

### Linux x64: blockwright
- Repo: https://github.com/IzakyL/blockwright (MIT; pre-1.0, small project).
- Supported matrix: **Linux x64 only** (Ubuntu 24.04/glibc 2.39 baseline), Minecraft 1.21.1, NeoForge 21.1.233, Java 21. macOS explicitly unsupported; Windows is a dev candidate.
- What it does: Playwright fixtures + MCP (`@izakyl/blockwright-mcp` command `blockwright-mcp`) driving real client + server with hidden software-rendered window, UI inspection, screenshots/video, world/player/camera operations, Java snippets, frozen ticks.
- Install (Linux x64, Node >= 22.14 + Java 21 JDK):
  ```bash
  npm install --save-dev @playwright/test @izakyl/blockwright-test @izakyl/blockwright-minecraft @izakyl/blockwright-mcp
  ```
  `blockwright.toml`:
  ```toml
  [neoforge]
  minecraft_version = "1.21.1"
  loader_version = "21.1.233"

  [neoforge.server]
  eula = true   # only after reading the Minecraft EULA
  world = "flat"

  [neoforge.client.display]
  device = "software"
  ```
  MCP entry (add via `pi mcp add -l` or user-level config on Linux; use absolute paths):
  ```json
  {
    "mcpServers": {
      "blockwright": {
        "command": "/abs/path/to/project/node_modules/.bin/blockwright-mcp",
        "args": ["--cwd", "/abs/path/to/project", "--config", "blockwright.toml"]
      }
    }
  }
  ```
  Run tests with `npx playwright test <spec> --workers=1`; runtime data lives in `.blockwright/`, `.blockwright-store/`, `test-results/` (gitignore these if adopted).
- Note: loader version pinned to 21.1.233 by the tool; check compatibility with our 21.1.268 before relying on it.

### Other options considered
- **mc-runtime-test** (https://github.com/headlesshq/mc-runtime-test): GitHub Action using HeadlessMC + Xvfb to boot a client, join singleplayer, and run GameTests. Supports 1.21–1.21.11 NeoForge. Linux/Xvfb CI oriented; no screenshots. Useful later for Linux CI.
- **Calcite** (https://github.com/bkm016/Calcite): CLI + MCP + Node API driving a real client with screenshots/MP4; claims NeoForge/Fabric/Forge and macOS with `--background` on-demand rendering. New project (~12 stars); on macOS/Windows offline accounts run without rendering, so screenshots need a Microsoft account. Experimental macOS visual option.
- **Mineflayer** (https://github.com/PrismarineJS/mineflayer) / **node-minecraft-protocol**: protocol-level headless bots (1.21.1 supported), no rendering; modded NeoForge handshake is awkward (NeoFlayer repo gone). Fine for server-side smoke/commands, not client UI.
- **minecraft-mcp-server** (https://github.com/yuniko-software/minecraft-mcp-server) — MCP wrapper over Mineflayer; same limits.
- **mindcraft** (https://github.com/mindcraft-bots/mindcraft) — LLM bots on Mineflayer; no visual UI.
- **MineRL / MineDojo / Voyager**: old MC versions (1.16.5 / 1.19), Linux, not usable for 1.21.1 NeoForge.
- **CraftGround** (https://github.com/yhs0602/CraftGround): RL env with rendering, Apple Silicon supported, but 1.21.0/1.16.5 — not 1.21.1 NeoForge.
- **Cua Driver** (https://github.com/trycua/cua — MIT, `cua-driver mcp`, macOS 14+/Linux/Windows, background delivery without stealing focus; optional AGPL perception extension) and **Peekaboo** (https://github.com/steipete/peekaboo — brew/npx CLI+MCP, element-based clicks): generic desktop control, not Minecraft-aware. Pair with `read` on screenshots for vision.
- **macOS zero-install**: `screencapture -x /tmp/screen.png` + `read`; input via `osascript` System Events. Needs Screen Recording + Accessibility permissions granted to the terminal/pi host.

## Can GameTests show the screen?
No, when run via `runGameTestServer` — that is a dedicated server with no GLFW window/renderer. NeoForge 1.21.1 does enable GameTests in the `client` run config too (`./gradlew runClient` boots a real window and runs `@GameTest`s), but there is no client-GameTest API for 1.21.1 (Fabric's client gametest API is 1.21.4+; Wurst's NeoForge port only has 1.21.11+). Visual checks need a real client driven by HeadlessMc MCP, blockwright (Linux), or computer-use tools + screenshots.
