# Create Pneumatics

A Create addon mod for Minecraft 1.21.1 on NeoForge.

| | |
|---|---|
| Minecraft | 1.21.1 |
| NeoForge | 21.1.268 |
| Create | 6.0.10 (`6.0.10-281` on maven) |
| Mod id | `create_pneumatics` |
| Package | `com.jondreich.createpneumatics` |

## The pneumatic system

A brass-tube transport network for items. Compressors fill connected pipe runs with AIR; funnels and terminals spend that AIR to launch carriers through the tubes. Full design and balance notes live in [docs/pneumatic-system.md](docs/pneumatic-system.md).

### Blocks and items

| Item / block | What it does |
|---|---|
| **Pressurized Fluid Pipe** | Brass pressure pipe. Connected pipes form one *run*. Wrench a straight pipe to turn it into a **Pressurized Glass Fluid Pipe** (and back). Both still work as Create fluid pipes and connect to copper pipes. |
| **Pneumatic Compressor** | Adds AIR to the run it touches. `facing` is the pipe side; the shaft is on the back face, so it needs rotational force from behind. Also needs at least one adjacent air block. Goggles show RPM, intake, and pipe status. |
| **Pneumatic Funnel** | Pipe endpoint with filtering. `facing` points at the pipe; the inventory is behind the opposite face. Wrench toggles **EXTRACT** (pull matching items from the inventory into the tubes) and **INSERT** (drop arrivals into the inventory). |
| **Pneumatic Terminal** | Player-facing 9-slot endpoint. Right-click with an item to insert; right-click empty-handed (or shift-right-click with an item) to extract the first buffered stack. Automatically sends buffered items to the nearest other terminal on the run. |
| **Pneumatic Gauge** | Dial attached to a pipe. Shows the run's pressure density (AIR per pipe) as a needle state `power` 0-4: 0 empty, 1 below minimum, 2 at least 2, 3 at least 5, 4 at least 8. |
| **Pneumatic Carrier** | The brass capsule item used as the visible carrier while a payload is in transit. Crafted from brass; terminals and funnels spawn it per journey. |

### How pressure works

All numbers are defined in `PneumaticConstants.java` and computed in `PneumaticMath.java`.

- **One AIR value per pipe run.** Capacity is **10 AIR per pipe** (a 10-pipe run holds 100 AIR).
- **Minimum pressure density is 2 AIR/pipe.** Below that, carriers will not launch. Maximum density is 10 AIR/pipe.
- **Compressor fill rate** is **4 AIR/s per pipe** at **128 RPM**, i.e. `4 × pipes × (RPM / 128)` AIR/s. Output scales with run length and RPM and is clamped at 100% (faster than 128 RPM gives no bonus). 64 RPM is half rate; 32 RPM is a quarter. **Multiple compressors on the same run stack additively.**
- **Carrier speed** is **1 to 9 blocks/s**, rising linearly from 2 AIR/pipe to 10 AIR/pipe. Below 2 AIR/pipe speed is 0. Between those bounds the formula simplifies to `speed = density - 1` blocks/s, so whole-number densities give whole-number speeds.
- **Trip cost is 5 AIR + 1 AIR per pipe block**, charged at launch. A launch requires both density ≥ 2 AIR/pipe and enough total AIR for the trip.

**Worked example (10-pipe straight run):**

1. Capacity = `10 × 10 = 100 AIR`.
2. One compressor at 128 RPM fills at `4 × 10 = 40 AIR/s`, so an empty run fills in `100 / 40 = 2.5 s` (regardless of run length, because both capacity and fill rate scale with pipe count).
3. A 10-block trip costs `5 + 10 = 15 AIR`, leaving 85 AIR; the compressor refills that in 0.375 s.
4. Setup: compressor with its front face against the pipe, rotational force on its back face, and any adjacent air block; run of 10 pipes; terminals/funnels attached to the pipes.

### Controls and usage

- **Placement:** Funnels, terminals, and gauges orient toward a pipe when placed against one (or toward an adjacent pipe). For funnels, the inventory must sit on the face opposite `facing`. The compressor is a horizontal kinetic block: point its `facing` at the pipe, with the shaft input on the opposite (back) face.
- **Funnel modes:** Use a Create wrench on the funnel to toggle EXTRACT ↔ INSERT.
- **Funnel filtering:** Right-click the filter slot on an exposed side of the funnel (a short click with an item sets the filter). It uses Create's filter system, so filter items for whitelist/blacklist/etc. work as usual. The slot is not active on the pipe-facing axis.
- **Terminal:** Right-click with an item inserts into the buffer. Empty hand, or shift-right-click, extracts the first non-empty buffered stack. Terminals send to the nearest other terminal on the same run; with no other terminal, nothing is dispatched.
- **Gauge:** The `power` property (0-4) tracks density and is refreshed every 5 ticks. It is a visual indicator, not a redstone source.
- **Carrier:** In transit the payload is simulated as a moving `ItemEntity` holding a Pneumatic Carrier item; the real payload is stored on the sending block entity's journey data.

### Crafting recipes

All recipes are shaped and use Create brass materials (`c:plates/brass`, `c:ingots/brass`).

| Result | Ingredients | Pattern / notes |
|---|---|---|
| 4 × Pressurized Fluid Pipe | 2 brass plates + 1 brass ingot | `SIS` horizontally or `S`/`I`/`S` vertically |
| 4 × Pneumatic Carrier | 4 brass plates + 1 brass ingot | Cross (`P`, `PIP`, `P`) |
| 1 × Pneumatic Compressor | 2 brass plates + 2 Create shafts + 1 brass casing | `B`, `SCS`, `B` |
| 1 × Pneumatic Funnel | 3 brass plates + 1 Create brass funnel + 1 brass ingot | `P`, `PFP`, `I` |
| 1 × Pneumatic Terminal | 3 brass plates + 1 brass casing + 1 brass ingot | `P`, `PBP`, `I` |

Pressurized Glass Fluid Pipe has no separate recipe: wrench a straight brass pipe. The Pneumatic Gauge is registered and appears in the creative tab, but currently has no crafting recipe.

### Testing

Run the headless GameTest suite (starts the NeoForge GameTest server and checks the log for success markers):

```bash
bash scripts/run-gametests.sh
```

The suite covers pressure math, network scanning/routing, compressor fill and air-intake requirement, funnel filtering and delivery, terminal-to-terminal transport under compressor pressure, and brass pipe/glass pipe behavior. Headless tests do not verify rendered visuals (needle, pipe rims, carrier animation); use `./gradlew runClient` for those. See [docs/pneumatic-system.md](docs/pneumatic-system.md) for deeper design and balance details.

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

## Project layout

- `src/main/java` — mod sources
- `src/main/resources` — assets/data (and `src/generated/resources` for datagen output)
- `src/main/templates/META-INF/neoforge.mods.toml` — mod metadata template; versions come from `gradle.properties`
- `build.gradle` — ModDevGradle config, Create + its bundled libraries are declared here

To update Create, change `create_version` in `gradle.properties` (and the matching Ponder/Flywheel/Registrate versions if they changed).
