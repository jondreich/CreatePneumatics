# Create Pneumatics

A Create addon mod for Minecraft 1.21.1 on NeoForge.

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 |
| Create | 6.0.10 (`6.0.10-281` on maven) |
| Mod id | `create_pneumatics` |
| Package | `com.jondreich.createpneumatics` |

## Screenshots

![Two Packager and Terminal pairs on a brass pipe run, with a compressor and a gauge, and a package in transit](docs/screenshots/01-overview.png)

| | |
|---|---|
| ![Pneumatic Terminal beside a Packager, door open as it sends a package](docs/screenshots/02-terminals.png) | ![Pneumatic Compressor standing on a terminal, driven by a creative motor](docs/screenshots/03-compressor.png) |
| **Pneumatic Terminal** next to a Create Packager | **Pneumatic Compressor** coupled onto a terminal |
| ![Pneumatic Gauge inline in a pressurized pipe run, its radio-dial pointer slid towards the receiving end](docs/screenshots/04-gauge.png) | ![Crafting recipes](docs/screenshots/05-recipes.png) |
| **Pneumatic Gauge** reading which way and how fast packages travel | **Crafting recipes** |

## The pneumatic system

A brass-tube transport network for Create packages. Compressors couple onto terminals and fill the terminal's pipe run with AIR; terminals spend that AIR to move Create packages through the tubes. Travel is one-way: the direction a compressor turns decides whether its terminal sends or receives. Full design and balance notes live in [docs/pneumatic-system.md](docs/pneumatic-system.md).

### Blocks and items

| Item / block | What it does |
|---|---|
| **Pressurized Fluid Pipe** | Straight brass glass pressure pipe. Segments connect end-to-end along one axis (no corner turns), forming one *run*. Wrenching rotates the pipe a quarter turn. It still works as a Create fluid pipe and connects to copper pipes at its ends. |
| **Pneumatic Compressor** | A brass steam-engine body whose cylinder couples onto a Pneumatic Terminal: on top of it, below it, or on any side but its door and pipe side. It adds AIR to the terminal's pipe run and sets the terminal's flow: at positive RPM it **pushes** (the terminal sends packages and receives none), at negative RPM it **sucks** (the terminal receives and sends none). It never attaches to pipes. Its shaft is always horizontal and passes through both side faces, so a row of compressors can share one shaft; on top of or below a terminal, wrench its top or bottom to swap the shaft between X and Z. Also needs at least one adjacent air block. Goggles show RPM, mode, intake, and terminal connection. |
| **Pneumatic Terminal** | An upright brass teller cabinet attached to one pressurized pipe on any face but its door: back, sides, top or bottom. Its pipe collar only shows once a pipe is attached; further pipes placed beside it are ignored until that one is removed, when it attaches to another adjacent pipe (moving its door off that side if needed). Its door swings open when a package leaves, arrives, or is put in or taken out by hand. A Create Packager whose hatch points at the terminal gets a matching port on that face; Packagers placed against a terminal keep their other neighbour as their inventory and point their hatch at it. Package-only single-door buffer (1 slot); default address filter `"*"` (matches all). Right-click with an empty hand opens a brass frogport-style terminal interface with an editable address field and the single door slot (plus player inventory). Right-click with a Create Package Filter (`create:package_filter`) still sets the address filter from its address component (blank becomes `"*"`); right-click with a package still inserts it directly; shift-right-click extracts the door slot to the player. Pulls packages from adjacent Packagers (any address) and from other adjacent inventories only when the package does not match its own address filter. Dispatches one package per 10 ticks to the nearest other terminal whose address matches (`PackageItem.matchAddress`) and that the one-way flow allows; arrivals are tried in adjacent inventories/Packagers (a Packager unwraps the box into its facing inventory) and fall back to dropping the package. The single door slot is a real one-slot package inventory exposed per side and drives a comparator output (0 empty, 15 occupied). |
| **Pneumatic Gauge** | A bulky, opaque brass section of pipe that sits inline in a run. Like the pipe it is straight and joins other segments only along its axis; packages pass through it and it counts towards the run's capacity. Each exposed side face carries a thin radio-dial strip running along the pipe: an amber scale in a brass bezel with a red pointer. The pointer rests on the centre mark and slides towards the end of the pipe packages travel to, further for faster carriers; on a vertical gauge the strip runs up the pipe. Goggles show the exact density (AIR per pipe), a status (empty, below minimum, low, good, maximum) and the travel speed and direction. |

Packages are Create's own `create:package` items, produced by Create's Packager (`create:packager`); each package holds up to 9 item slots. There is no custom carrier item: while moving through the pipes a package is shown as a Create `PackageEntity` box.

### How pressure works

All numbers are defined in `PneumaticConstants.java` and computed in `PneumaticMath.java`.

- **One AIR value per pipe run.** Capacity is **10 AIR per pipe** (a 10-pipe run holds 100 AIR).
- **Minimum pressure density is 2 AIR/pipe.** Below that, packages will not launch. Maximum density is 10 AIR/pipe.
- **Compressor fill rate** is **4 AIR/s per pipe** at **128 RPM** in either direction, i.e. `4 × pipes × (|RPM| / 128)` AIR/s. Output scales with run length and RPM and is clamped at 100% (faster than 128 RPM gives no bonus). 64 RPM is half rate; 32 RPM is a quarter. **Multiple compressors on the same run stack additively.**
- **RPM sets the held pressure.** A compressor fills its run only up to `2 + 8 × (|RPM| / 128)` AIR/pipe: 32 RPM holds 4 AIR/pipe (3 blocks/s), 64 RPM holds 6 (5 blocks/s), 128 RPM holds the maximum 10 (9 blocks/s). Air above that, or all of it once no compressor runs, bleeds away at 2 AIR/s per pipe.
- **Package speed** is **1 to 9 blocks/s**, rising linearly from 2 AIR/pipe to 10 AIR/pipe. Below 2 AIR/pipe speed is 0. Between those bounds the formula simplifies to `speed = density - 1` blocks/s, so whole-number densities give whole-number speeds.
- **Trip cost is 5 AIR + 1 AIR per pipe block**, charged at launch. A launch requires both density ≥ 2 AIR/pipe and enough total AIR for the trip. One trip moves **one Create package** (up to 9 item slots of contents).

**Worked example (10-pipe straight run):**

1. Capacity = `10 × 10 = 100 AIR`.
2. One compressor at 128 RPM fills at `4 × 10 = 40 AIR/s`, so an empty run fills in `100 / 40 = 2.5 s` (regardless of run length, because both capacity and fill rate scale with pipe count).
3. A 10-block package trip costs `5 + 10 = 15 AIR`, leaving 85 AIR; the compressor refills that in 0.375 s.
4. Setup: run of 10 pipes with terminals attached; a compressor on the sending terminal turning at positive RPM (or on the receiving terminal at negative RPM), rotational force into either side face, and any adjacent air block.

### Controls and usage

- **Placement:** Terminals orient toward a pipe when placed against one (or toward an adjacent pipe). A terminal stays upright with its door toward the player; if the pipe is on that side, the door moves to the next side clockwise. The door also avoids sides a compressor is coupled onto. Wrench a terminal to turn its door (the pipe and compressor sides are skipped), or sneak-wrench to pick it up. A compressor points its cylinder at the terminal it is placed against (or a neighbouring terminal it can couple onto); with none it lines its shaft up with a neighbouring shaft, or otherwise faces away from the player. Wrench a compressor's side to turn it a quarter turn. Each terminal attaches to one adjacent glass pipe at a time (the first one, and the next one when it is removed); compressors attach only to terminals. A gauge lines up with the pipe it is placed against (or a neighbouring pipe pointing at it), otherwise with the clicked face; wrench it to turn it a quarter turn.
- **Terminal filtering and behavior:** Right-click a terminal (empty hand or any non-package/filter item) to open the brass terminal interface: editable address field in the header, single package door slot, and player inventory. Closing or confirming saves the address field. Right-click with a Create Package Filter (`create:package_filter`) still sets the address filter from the filter item's address (`*` default, blank resets to `*`), right-click with a package inserts it directly, and shift-right-click extracts the door slot. Terminals move Create packages only: arrivals are inserted into adjacent inventories/Packagers (a Packager unwraps the box into its facing inventory) or dropped if nothing accepts them. The door slot is a real inventory (hoppers/automation can access it by side) and drives a comparator output (0 empty, 15 occupied).
- **Terminal:** Package-only single-door buffer (1 slot) with a default address filter of `"*"` (matches all).
  - Right-click (empty hand or any non-package/filter item) opens the terminal interface: a brass frogport-style screen with an editable address field, the single door slot, and the player inventory. Closing or confirming saves the address field.
  - Right-click with a Create Package Filter (`create:package_filter`) still sets the address filter from the filter's address component; a blank address becomes `"*"`.
  - Right-click with a package still inserts it directly into the door slot. Shift-right-click extracts the door slot's package stack to the player. The door stays open while the interface is open. The single door slot is a real one-slot package inventory (hoppers/automation can access it by side) and drives a comparator output (0 empty, 15 occupied).
  - Every 10 ticks the terminal pulls packages from adjacent Packagers (any address) and from other adjacent inventories only when the package does **not** match its own address filter.
  - Every 10 ticks it dispatches one buffered package to the nearest other terminal whose address filter matches the package (`PackageItem.matchAddress`) and that the flow allows. On arrival the package is offered to adjacent Packagers first (which unwrap the box into their facing inventory), then other adjacent inventories; if nothing accepts it, the package is dropped as a Create `PackageEntity`.
- **One-way flow:** A terminal with a compressor turning at positive RPM *pushes*; one at negative RPM *sucks*; one without a compressor is *passive*. A package goes from terminal S to terminal D only if S pushes or D sucks, S is not only sucking, and D is not only pushing. So a pusher sends to passive and sucking terminals, a sucker gathers from passive and pushing ones, and two passive terminals never exchange. A terminal with compressors turning both ways is two-way. Goggles on a terminal show its flow.
- **Gauge:** Every 5 ticks it measures its run's density and which way packages could cross it: forward along its axis when a terminal on the lower side can send to one on the higher side under the one-way rules, back for the reverse, both, or none. Both are synced to clients, where the pointer eases toward `±carrier speed / 9` (centred for none, both, or below minimum pressure) and trembles at full speed. It is a visual indicator, not a redstone source. Terminals do not attach to a gauge, only to glass pipe, and a gauge carries no fluid.
- **Packages in transit:** A journey carries a Create `PackageItem` stack; the visible object is a non-saved, non-interactable `PneumaticPackageEntity` rendered as a scaled Create package box sized to fit inside the tube. The journey data on the sending block entity is authoritative for payload and progress; the visual may be freely discarded and respawned from it. Journeys pause while their current or destination chunk is unloaded. Terminals do not create packages themselves—use Create's Packager (`create:packager`).

### Crafting recipes

All recipes are shaped and use Create brass materials (`c:plates/brass`, `c:ingots/brass`) or Create parts.

| Result | Ingredients | Pattern / notes |
|---|---|---|
| 4 × Pressurized Fluid Pipe | 2 brass plates + 1 brass ingot | `SIS` horizontally or `S`/`I`/`S` vertically |
| 1 × Pneumatic Compressor | 2 brass plates + 2 Create shafts + 1 brass casing | `B`, `SCS`, `B` |
| 1 × Pneumatic Terminal | 3 brass plates + 1 Create Package Frogport (`create:package_frogport`) + 1 brass ingot | `P`, `PFP`, `I` |
| 1 × Pneumatic Gauge | 2 Pressurized Fluid Pipes + 1 Create Stressometer or Speedometer | `PGP` horizontally or `P`/`G`/`P` vertically |

There is no separate glass pipe or Pneumatic Carrier item/recipe: all pipe segments are the same straight brass glass tube, and packages come from Create's Packager.

### Ponder tutorials

Each block has an in-game Ponder scene (Compressor, Terminal, Gauge, and Pipe) grouped under the **Pneumatics** Ponder tag. Hover the item and press the Ponder key, or run `/ponder create_pneumatics:pneumatic_compressor` (or `/ponder index`). Ponder tutorial text lives in `src/main/resources/assets/create_pneumatics/lang/en_us.json`; schematic bounds/baseplates are generated by `scripts/generate_ponder_schematics.py`.

### Testing

Run the headless GameTest suite (starts the NeoForge GameTest server and checks the log for success markers):

```bash
bash scripts/run-gametests.sh
```

The suite covers pressure math, network scanning/routing, compressor fill, RPM-held pressure and bleed, terminal coupling and air-intake requirement, one-way push/suck flow, gauge travel direction, Create Packager to Terminal to Terminal to Packager delivery, address routing, terminal interaction, placement, single-pipe attachment, wrenching and Packager pairing, and recipe loading, and straight brass pipe behavior. Headless tests do not verify rendered visuals (gauge pointer, pipe rims, package visual); use `./gradlew runClient` for those. See [docs/pneumatic-system.md](docs/pneumatic-system.md) for deeper design and balance details.

## Development

Requires Java 21 (Gradle will provision it via the foojay toolchain resolver if needed).

```bash
./gradlew build          # compile and package the mod
./gradlew runClient      # launch a dev client with Create loaded
./gradlew runServer      # launch a dev server
./gradlew runData        # run data generation
```

The built jar is written to `build/libs/`.

For game tests, `bash scripts/run-gametests.sh` runs `runGameTestServer` non-interactively, accepts the EULA in `run/`, and fails unless the log contains the GameTest completion markers. Extra arguments are passed to Gradle.

### CI and releases

- **Build** (`.github/workflows/build.yml`): runs on every push to `main` (and manually); builds the mod jar, runs the GameTest suite, and uploads `build/libs/create_pneumatics-*.jar` as a workflow artifact.
- **Release Drafter** (`.github/workflows/release-drafter.yml` + `.github/release-drafter.yml`): updates the draft GitHub release on every push to `main` using categories/version resolution from `.github/release-drafter.yml`.
- **Publish to Modrinth** (`.github/workflows/publish-modrinth.yml`): triggers when a GitHub release is published (or manually with a tag). It builds the release tag with `-Pmod_version=<tag without leading v>`, runs GameTests, and uploads the jar to Modrinth project `lPCZuEUy` via `Kira-NT/mc-publish`. GitHub pre-releases are published as Modrinth **beta** versions; normal (latest) releases are published as **release** versions.
- **Required repository secret:** `MODRINTH_TOKEN` (Modrinth personal access token with write access to the project). `GITHUB_TOKEN` is used automatically by the other workflows.

## Project layout

- `src/main/java` — mod sources
- `src/main/resources` — assets/data (and `src/generated/resources` for datagen output)
- `src/main/templates/META-INF/neoforge.mods.toml` — mod metadata template; versions come from `gradle.properties`
- `build.gradle` — ModDevGradle config, Create + its bundled libraries are declared here

To update Create, change `create_version` in `gradle.properties` (and the matching Ponder/Flywheel/Registrate versions if they changed).
