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

![Sample multi-compressor contraption: four compressors across two terminals supply a pipe run with an inline gauge, delivering a package to a destination chest](docs/screenshots/06-contraption.png)
*Sample contraption: four compressors on two terminals share one pipe run and inline gauge, with a package in transit toward the destination chest.*

| | |
|---|---|
| ![Pneumatic Terminal beside a Packager, door open as it sends a package](docs/screenshots/02-terminals.png) | ![Pneumatic Compressor standing on a terminal, driven by a creative motor, with its small dark air-intake ports visible](docs/screenshots/03-compressor.png) |
| **Pneumatic Terminal** next to a Create Packager | **Pneumatic Compressor** on a terminal; small intake ports visible on its top and side |
| ![Close-up of compressors around a terminal showing the small dark intake ports, beside an inline gauge](docs/screenshots/07-compressor-intake-closeup.png) | ![Crafting recipes](docs/screenshots/05-recipes.png) |
| **Compressor intake close-up** with the inline gauge | **Crafting recipes** |
| ![Pneumatic Gauge inline in a pressurized pipe run, its radio-dial pointer slid towards the receiving end](docs/screenshots/04-gauge.png) |  |
| **Pneumatic Gauge** reading which way and how fast packages travel |  |

## The pneumatic system

A brass-tube transport network for Create packages. Compressors couple onto terminals and supply their pipe run with pressure: package speed rises with the run's available RPM per tube block and slows as packages fill the tubes. Travel is one-way: the direction a compressor turns decides whether its terminal sends or receives. Full design and balance notes live in [docs/pneumatic-system.md](docs/pneumatic-system.md).

### Blocks and items

| Item / block | What it does |
|---|---|
| **Pressurized Fluid Pipe** | Straight brass glass pressure pipe. Segments connect end-to-end along one axis (no corner turns), forming one *run*. Wrenching rotates the pipe a quarter turn. It still works as a Create fluid pipe and connects to copper pipes at its ends. |
| **Pneumatic Compressor** | A brass steam-engine body whose cylinder couples onto a Pneumatic Terminal: on top of it, below it, or on any side but its door and pipe side. It adds its RPM (up to 256 per compressor; multiple compressors add together) to the terminal's pipe run supply and sets the terminal's flow: at positive RPM it **pushes** (the terminal sends packages and receives none), at negative RPM it **sucks** (the terminal receives and sends none). It never attaches to pipes. Its shaft is always horizontal and passes through both side faces, so a row of compressors can share one shaft; on top of or below a terminal, wrench its top or bottom to swap the shaft between X and Z. Air enters through three small intake holes: every face except the terminal-facing side and the two shaft sides. At least one intake must have an adjacent air block; a compressor with all three blocked sets flow but adds no supply, and air on a shaft or terminal face does not count. Multiple compressors on the same terminal or pipe run add their RPM together. Goggles show RPM, supply to the run, mode, open intake count, and terminal connection. |
| **Pneumatic Terminal** | An upright brass teller cabinet attached to one pressurized pipe on any face but its door: back, sides, top or bottom. Its pipe collar only shows once a pipe is attached; further pipes placed beside it are ignored until that one is removed, when it attaches to another adjacent pipe (moving its door off that side if needed). Its door swings open when a package leaves, arrives, or is put in or taken out by hand. A Create Packager whose hatch points at the terminal gets a matching port on that face; Packagers placed against a terminal keep their other neighbour as their inventory and point their hatch at it. Package-only single-door buffer (1 slot); terminals have no address filter. Right-click with an empty hand opens a brass frogport-style terminal interface with the single door slot (plus player inventory); right-click with a package inserts it directly; shift-right-click extracts the door slot to the player. Pulls packages from adjacent Packagers. Dispatches one package per 10 ticks to the nearest other terminal that the one-way flow allows, whenever the run has at least 1 RPM of supply per tube block; arrivals are tried in adjacent inventories/Packagers (a Packager unwraps the box into its facing inventory) and fall back to dropping the package. In-flight packages recompute speed live from the run's supply, tube length and total packages in the tubes. The single door slot is a real one-slot package inventory exposed per side and drives a comparator output (0 empty, 15 occupied). |
| **Pneumatic Gauge** | A bulky, opaque brass section of pipe that sits inline in a run. Like the pipe it is straight and joins other segments only along its axis; packages pass through it and it counts towards the run's tube length. Each exposed side face carries a thin radio-dial strip running along the pipe: an amber scale in a brass bezel with a red pointer. The pointer rests on the centre mark and slides towards the end of the pipe packages travel to, further for faster packages; on a vertical gauge the strip runs up the pipe. Goggles show supply RPM, tube length, air per block, packages in tube, resulting speed and travel direction. |
| **Pneumatic Station** | The gauge's bulky brass pipe section with a small teller door on one side, inline in a run. It counts as **2 tube blocks** of length. Click its filter slot (on a small tilted plate across the edge of the body directly above the door, like the smart fluid pipe's; it turns with the door) with a Create Package Filter: packages whose address matches stop here, one at a time, and drop out through the door. Below or beside the door can be a belt, chute, depot or other Create block that takes items, any inventory, open air (the package drops as a Create package), or a pressurized pipe leading away from the door, which carries the package on into another run (the doorway then becomes a brass collar the pipe joins, like the station's ends). With no filter it takes nothing. It holds one package at a time. While it holds one it clogs the run: packages behind it keep being sent but queue up in the pipe, a block apart, short of the station, and go on once it has dropped its package. When the queue reaches back to a terminal, that terminal waits to send. It gives a redstone signal on every side (comparators read the same): 15 while it holds a package, and a 2 redstone tick pulse for each package that goes through it, 15 when one drops out of the door and 1 when one passes by. A wrench turns the door a quarter turn around the pipe. |

Packages are Create's own `create:package` items, produced by Create's Packager (`create:packager`); each package holds up to 9 item slots. There is no custom carrier item: while moving through the pipes a package is shown as a Create `PackageEntity` box.

### How pressure works

All numbers are defined in `PneumaticConstants.java` and computed in `PneumaticMath.java`.

- **Pressure is live.** There is no stored air, fill/bleed rate, or per-trip cost. A run's **supply** is the sum of the absolute RPM of the compressors coupled to terminals on that run, each capped at **256 RPM**. Multiple compressors add together; a compressor with all three small intake faces blocked contributes 0 supply (air on its shaft or terminal faces does not count).
- **Tube length** is the number of loaded tube blocks in the run: glass pipes and inline gauges count as 1 block each and stations as 2, while terminals and compressors do not. Runs have no hard length cap; unloaded sections are not counted, so the effective length is the loaded connected run.- **Air per block** is `supply / tube length`, kept exact (no rounding).
- **Minimum pressure is 1 air per block** (1 supply RPM per tube block). Below that nothing launches and speed is 0.
- **Packages in tube (N)** is the count of active packages currently inside the run's tubes on every terminal. Each package's speed is divided by `sqrt(N)`, so 4× the packages in the tube gives ½ speed.
- **Momentary package speed** is `2 × sqrt(air per block) / sqrt(N)` blocks/s, capped at **16 blocks/s** (the cap applies after the congestion divisor; a count of 0 is treated as 1). At one package in the tube, air/block of 1 / 4 / 16 / 64 gives 2 / 4 / 8 / 16 blocks/s. So 4× the air doubles speed, 4× the tube length halves it, and 4× the packages halves it.
- **Busy line:** segment-clearance dispatch keeps `packages in tube = send rate × tube length / speed`. Substituting that into the moment formula gives the steady state `speed = 4 × supply / (tube length² × send rate)`. Code never stores a send rate; live per-tick updates settle there on their own. In that settled state, 2× the send rate halves speed, 2× the air doubles speed, and 2× the tube length quarters it.

| Quantity | One moment in time | Busy line after it settles |
|---|---|---|
| Packages | 4× packages in tube → ½ speed | 2× send rate → ½ speed |
| Air | 4× air → 2× speed | 2× air → 2× speed |
| Length | 4× length → ½ speed | 2× length → ¼ speed |

**Reference case (16-block tube, one package in tube):** 16 RPM of compressors gives 1 air/block → 2 blocks/s; 256 RPM gives 16 air/block → 8 blocks/s; 4 compressors at 256 RPM (1024 RPM total) gives 64 air/block → the 16 blocks/s maximum. On a busy line with 256 RPM and 2 packages/s, speed settles at `4 × 256 / (16² × 2) = 2` blocks/s with 16 packages in the tube. Compressors draw 8 SU per RPM from Create's kinetic network.

### Controls and usage

- **Placement:** Terminals orient toward a pipe when placed against one (or toward an adjacent pipe). A terminal stays upright with its door toward the player; if the pipe is on that side, the door moves to the next side clockwise. The door also avoids sides a compressor is coupled onto. Wrench a terminal to turn its door (the pipe and compressor sides are skipped), or sneak-wrench to pick it up. A compressor points its cylinder at the terminal it is placed against (or a neighbouring terminal it can couple onto); with none it lines its shaft up with a neighbouring shaft, or otherwise faces away from the player. Wrench a compressor's side to turn it a quarter turn. Each terminal attaches to one adjacent glass pipe at a time (the first one, and the next one when it is removed); compressors attach only to terminals. A compressor draws air only through its three small intake holes (every face except the terminal side and shaft sides), so at least one of those holes needs an air block beside it. A gauge lines up with the pipe it is placed against (or a neighbouring pipe pointing at it), otherwise with the clicked face; wrench it to turn it a quarter turn.
- **Terminal behavior:** Right-click a terminal (empty hand or any non-package item) to open the brass terminal interface: the single package door slot and player inventory. Right-click with a package inserts it directly, and shift-right-click extracts the door slot. Terminals move Create packages only: arrivals are inserted into adjacent inventories/Packagers (a Packager unwraps the box into its facing inventory) or dropped if nothing accepts them. The door slot is a real inventory (hoppers/automation can access it by side) and drives a comparator output (0 empty, 15 occupied).
- **Terminal:** Package-only single-door buffer (1 slot), with no address filter.
  - Right-click (empty hand or any non-package item) opens the terminal interface: a brass frogport-style screen with the single door slot and the player inventory.
  - Right-click with a package still inserts it directly into the door slot. Shift-right-click extracts the door slot's package stack to the player. The door stays open while the interface is open. The single door slot is a real one-slot package inventory (hoppers/automation can access it by side) and drives a comparator output (0 empty, 15 occupied).
  - Every 10 ticks the terminal pulls packages from adjacent Packagers only, so it never pulls back a package it delivered into a chest.
  - Every 5 ticks it measures the run's supply, tube length and packages in tube for goggles, showing supply RPM, tube length, air per block and resulting speed.
  - Every 10 ticks it dispatches one buffered package. A station on the run whose filter matches the package takes it first; otherwise it goes to the nearest other terminal that the flow allows, whatever the package's address, provided the run has at least 1 supply RPM per tube block. The tube block directly ahead must be clear: the terminal waits until its last dispatched package has moved a full block past the start (out of the first tube cell), rechecking on each dispatch interval. In-flight packages recompute speed live every tick from the run's supply, tube length and total packages in the tubes, slowing as the line fills; if supply drops below 1 air/block they wait in the tube until it returns. If a compressor changes direction while packages are in the pipe, they follow the air: every few ticks each checks which way the one-way flow rules let it move from where it is, carries on if its way is still open, turns back to the nearest terminal (or matching station) behind it that the new flow allows if only the other way is open, and waits in place if neither is. Packages never pass each other: they keep a block apart, and queue in the pipe short of a station that is holding a package until it drops it. On arrival the package is offered to adjacent Packagers first (which unwrap the box into their facing inventory), then other adjacent inventories; if nothing accepts it, the package is dropped as a Create `PackageEntity`.
- **One-way flow:** A terminal with a compressor turning at positive RPM *pushes*; one at negative RPM *sucks*; one without a compressor is *passive*. A package goes from terminal S to terminal D only if S pushes or D sucks, S is not only sucking, and D is not only pushing. So a pusher sends to passive and sucking terminals, a sucker gathers from passive and pushing ones, and two passive terminals never exchange. A terminal with compressors turning both ways is two-way. A sealed compressor (all three intake faces blocked) still sets flow direction but adds no supply. Goggles on a terminal show its flow and run supply/length/air-per-block/speed (the speed includes packages currently in the run's tubes).- **Gauge:** Every 5 ticks it measures the run's live supply, tube length and which way packages could cross it: forward along its axis when a terminal on the lower side can send to one on the higher side under the one-way rules, back for the reverse, both, or none. Reading, package count and travel are synced to clients, where the pointer eases toward `±carrier speed / 16` (centred for no traffic, both ways, or below 1 air/block) and trembles at the speed cap or with two-way flow. Goggles show supply RPM, tube length, air per block, packages in tube, speed and travel. It is a visual indicator, not a redstone source. Terminals do not attach to a gauge, only to glass pipe, and a gauge carries no fluid.
- **Station:** Placed in line with a run (its axis follows the pipe like a gauge). In a horizontal run its door starts facing down; in a vertical run it faces the player. Packages that stop here drop through the door every 10 ticks: on into another run if a pipe leads straight away from the door (the station sends like a terminal with no compressor, so that run needs a sucking terminal at its far end), else into a Create belt, chute, depot or funnel, else into an inventory, else into open air as a package. A pipe lying across the door, a solid block, or a full target makes it hold the package until it can drop it. Goggles show its filter, whether it holds a package, and the door side.
- **Packages in transit:** A journey carries a Create `PackageItem` stack; the visible object is a non-saved, non-interactable `PneumaticPackageEntity` rendered as a scaled Create package box sized to fit inside the tube. The journey data on the sending block entity is authoritative for payload, live speed, route and progress; the visual may be freely discarded and respawned from it. Journeys pause while their current or destination chunk is unloaded. Terminals do not create packages themselves—use Create's Packager (`create:packager`).

### Crafting recipes

All recipes are shaped and use Create brass materials (`c:plates/brass`, `c:ingots/brass`) or Create parts.

| Result | Ingredients | Pattern / notes |
|---|---|---|
| 4 × Pressurized Fluid Pipe | 2 brass plates + 1 brass ingot | `SIS` horizontally or `S`/`I`/`S` vertically |
| 1 × Pneumatic Compressor | 2 brass plates + 2 Create shafts + 1 brass casing | `B`, `SCS`, `B` |
| 1 × Pneumatic Terminal | 3 brass plates + 1 Create Package Frogport (`create:package_frogport`) + 1 brass ingot | `P`, `PFP`, `I` |
| 1 × Pneumatic Gauge | 2 Pressurized Fluid Pipes + 1 Create Stressometer or Speedometer | `PGP` horizontally or `P`/`G`/`P` vertically |
| 1 × Pneumatic Station | 1 Create Electron Tube + 2 Pressurized Fluid Pipes + 1 Create Weighted Ejector + 1 Create Chute | ` T `, `PEP`, ` C ` (tube on top, ejector in the middle, chute below) |

There is no separate glass pipe or Pneumatic Carrier item/recipe: all pipe segments are the same straight brass glass tube, and packages come from Create's Packager.

### Ponder tutorials and advancements

Each block has an in-game Ponder scene (Compressor, Terminal, Gauge, Station, and Pipe) grouped under the **Pneumatics** Ponder tag. Hover the item and press the Ponder key, or run `/ponder create_pneumatics:pneumatic_compressor` (or `/ponder index`). Ponder tutorial text lives in `src/main/resources/assets/create_pneumatics/lang/en_us.json`; schematic bounds/baseplates are generated by `scripts/generate_ponder_schematics.py`.

The **Create Pneumatics** advancement tab guides players through building the network: **Pneumatic Post** (Pressurized Fluid Pipe) → **Special Delivery** (Terminal) → **Air Apparent** (Compressor), with an optional **Read the Room** branch for the Gauge, then **Post Haste** for launching a package and the **Blown Away** goal for launching at the 16 blocks/s maximum. Advancement data lives in `src/main/resources/data/create_pneumatics/advancement/`; keeping advancements in sync with Ponder is documented in [`.agents/skills/minecraft-ponder/SKILL.md`](.agents/skills/minecraft-ponder/SKILL.md).

### Testing

Run the headless GameTest suite (starts the NeoForge GameTest server and checks the log for success markers):

```bash
bash scripts/run-gametests.sh
```

The suite covers the live supply/sqrt/congestion speed math, 16-block reference case and busy-line equilibrium points, advancement tree loading/parents/triggers, network scanning/routing (including unbounded runs and gauges counting as tube length), compressor supply and RPM stacking, intake-face orientation/slot mapping, per-slot intake validity and non-intake face rejection, multi-compressor aggregation and live sealing updates, a full four-compressor contraption through a gauge and pipe run to a destination chest, terminal coupling and the air-intake supply requirement, one-way push/suck flow, live journey speed slowing with packages in tube, next-segment clearance, gauge supply/length/packages/travel measurement, Create Packager to Terminal to Terminal to Packager delivery, nearest-terminal routing, station filtering, dropping, sending on into another run, holding, in-pipe queueing and 2-block tube length, terminal interaction, placement, single-pipe attachment, wrenching and Packager pairing, recipe loading, and straight brass pipe behavior. Headless tests do not verify rendered visuals (gauge pointer, pipe rims, package visual); use `./gradlew runClient` for those. See [docs/pneumatic-system.md](docs/pneumatic-system.md) for deeper design and balance details.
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
