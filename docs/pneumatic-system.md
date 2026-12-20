# Pneumatic System Design and Balance

This document describes how the Create Pneumatics package-transport system works under the hood and how to tune it. Player-facing usage and recipes are in the [README](../README.md). All tunables live in `com.jondreich.createpneumatics.pneumatic.PneumaticConstants`; the pure formulas live in `PneumaticMath`.

## Core model

A connected run of straight brass tubes is a **run** (a network). Pressure is live and derived: there is no stored air, no fluid-style simulation inside the pipes, and no per-pipe pressure counter. A run's supply is the sum of the RPM of the compressors coupled to terminals on that run; air per block is supply divided by tube length, and package speed is further divided by the square root of the packages currently in the run's tubes.

A run is made of tube cells: glass pipe segments, inline gauges and inline stations. Compressors and terminals attach by adjacency and are not part of the graph or the tube length. A terminal attaches to one adjacent glass pipe cell at a time, on its `facing` side, and looks up that pipe's run; `connected` is set while that pipe is there and shows the collar. Other adjacent pipes are ignored until the attached one is removed, then the terminal attaches to the next adjacent pipe, moving its door off that side if needed. A compressor never touches pipes: it couples onto the terminal its cylinder (`facing`, any of the 6 directions) points at, provided the touched face is neither the terminal's door (`front`) nor the side its pipe is attached on (`facing` while `connected`), and feeds that terminal's run. Its model carries three small intake ports on the faces other than `facing` and the two shaft-axis faces; at least one must have an air block beside it to produce supply, while air on a shaft or terminal face does not count. A sealed compressor still sets flow direction. Multiple compressors coupled to one terminal or to different terminals on the same run all add their RPM. Pipe segments are a single straight brass glass block and, like gauges, only join other tube cells along their `AXIS` (there are no corner turns or side branches). A gauge counts towards its run's tube length, and routes pass through it. A station counts as `STATION_TUBE_LENGTH` (2) cells of tube length; routes pass through it unless it takes the package. Only Create packages (`PackageItem`) can enter the pneumatic system.
Runs have no hard length cap. Scans only include currently loaded tube cells: unloaded sections are skipped, so the effective tube length is the loaded connected run. Building farther away with more compressors always covers a longer tube, but a partially unloaded run reads shorter until it loads.

### Constants and formulas

| Constant | Value | Meaning |
|---|---:|---|
| `MIN_AIR_PER_BLOCK` | 1 | Minimum supply RPM per tube block to move packages; below this speed is 0. |
| `MAX_AIR_PER_BLOCK` | 64 | Air per block at which one package reaches the speed cap; extra supply can still offset congestion up to the cap. |
| `CARRIER_SPEED_FACTOR` | 2 | Multiplier in `speed = factor × sqrt(air per block) / sqrt(packages in tube)`. |
| `MAX_CARRIER_SPEED` | 16 | Maximum package speed in blocks/s, applied after the congestion divisor. |
| `MAX_COMPRESSOR_RPM` | 256 | Maximum usable RPM a single compressor contributes (negative spin uses its magnitude). |
| `DISPATCH_INTERVAL_TICKS` | 10 | Terminal dispatch interval (at most one package per 0.5 s per terminal, subject to next-segment clearance). |
| `TRANSFER_INTERVAL_TICKS` | 10 | Terminal pull interval (at most one package per 0.5 s per endpoint). |
| `RUN_MEASURE_INTERVAL_TICKS` | 5 | How often gauges and terminal goggles re-measure a run's supply, tube length and package count. |
| `TERMINAL_SLOTS` | 1 | Size of a terminal's single-door package-only buffer. |
| `COMPRESSOR_STRESS_IMPACT` | 8 | Create stress impact (SU per RPM) applied through `ModBlockEntities`. |

With `L = tubeLength`, `supply` in RPM and `N = max(1, packagesInTube)`:

- **Supply:** `supply = Σ min(|rpm|, MAX_COMPRESSOR_RPM)` over every compressor that is coupled onto a terminal attached to one of the run's glass pipes, has at least one of its three intake faces open to air, and is turning. A sealed compressor (all intake faces blocked) contributes `0` supply but still sets its terminal's flow direction; air on a shaft face or the terminal-facing face does not count. A stopped compressor contributes `0`. Multiple compressors on the same run simply add together.
- **Air per block:** `airPerBlock = supply / L`, using the exact tube length as a double with no rounding. This is the stand-in for pressure (`air ÷ volume`).
- **Packages in tube:** `N` is the number of active journeys currently inside the run's tubes, summed across all terminals attached to the run (including a package being evaluated when it launches). It counts packages from every sender on the run; there is no per-branch or per-terminal congestion pool.
- **Minimum:** below `MIN_AIR_PER_BLOCK = 1`, meaning `supply < L`, nothing launches and speed is `0`. In-flight packages also get speed `0` and wait if live supply drops below the minimum.
- **Moment speed:** `speed = min(MAX_CARRIER_SPEED, CARRIER_SPEED_FACTOR × sqrt(airPerBlock) / sqrt(N))` blocks/s when `airPerBlock >= 1`, otherwise `0`. With defaults this is `2 × sqrt(airPerBlock) / sqrt(N)`, capped at 16 blocks/s after the congestion divisor. A count of 0 is treated as 1. One block of travel takes `20 / speed` ticks.
- **One-moment scaling rules:** at constant `N`, 4× the air doubles speed and 4× the tube length halves speed; at constant air and length, 4× the packages in the tube halves speed. The cap is applied after the divisor, so extra supply can offset congestion up to `MAX_CARRIER_SPEED`.
- **Busy-line equilibrium:** the per-terminal next-segment clearance rule keeps packages spaced, so at a steady combined dispatch rate `sendRate` (packages/s), Little's law gives `N = sendRate × L / speed`. Substituting into the moment formula and solving gives `speed = 4 × supply / (L² × sendRate)`. The game never calculates or stores a send rate: live per-tick speed updates settle onto this equilibrium by themselves.
- **Busy-line scaling rules:** 2× `sendRate` halves speed; 2× air doubles speed; 2× tube length quarters speed.

| Quantity | One moment in time | Busy line after it settles |
|---|---|---|
| Packages | 4× packages in tube → ½ speed | 2× send rate → ½ speed |
| Air | 4× air → 2× speed | 2× air → 2× speed |
| Length | 4× length → ½ speed | 2× length → ¼ speed |

- **No consumption or trip cost:** compressors produce live supply while turning; launching a package does not deduct air. Compressor stress (`COMPRESSOR_STRESS_IMPACT` SU per RPM) is the ongoing cost. Terminal dispatch is limited by `DISPATCH_INTERVAL_TICKS`, the pressure threshold, and next-segment clearance.

Moment speed table at whole-number densities with one package in the tube (`N = 1`). With `N` packages, divide the whole column by `sqrt(N)` before the 16 blocks/s cap:

| Air per block | Speed (N = 1) |
|---:|---:|
| < 1 | stopped |
| 1 | 2 blocks/s (minimum) |
| 4 | 4 blocks/s |
| 16 | 8 blocks/s |
| 64 | 16 blocks/s (maximum) |

### Worked examples

**16-block reference tube, one package in tube:** a 16-block tube has `L = 16` and needs `supply >= 16` RPM to reach the minimum `1` air/block:

| Compressor bank | Supply | Air per block | Speed (N = 1) |
|---|---:|---:|---:|
| 1 compressor at 16 RPM | 16 RPM | 1 | 2 blocks/s |
| 1 compressor at 256 RPM | 256 RPM | 16 | 8 blocks/s |
| 4 compressors at 256 RPM | 1024 RPM | 64 | 16 blocks/s (capped) |

Other useful checks: 64 RPM over 16 blocks gives `4` air/block and `4` blocks/s; 64 RPM over 64 blocks gives `1` air/block and `2` blocks/s; a 3-block test run with a 64 RPM compressor gives `64 / 3 ≈ 21.3` air/block and `2 × sqrt(21.3) ≈ 9.24` blocks/s. With 4 packages in the tube those speeds halve before capping.

**Busy 16-block tube:** with 256 RPM supply and 2 packages/s combined send rate, `speed = 4 × 256 / (16² × 2) = 2` blocks/s and `N = 2 × 16 / 2 = 16` packages are in the tube; the moment formula at `N = 16` gives `2 × sqrt(16) / 4 = 2` blocks/s. Doubling send rate to 4/s gives 1 blocks/s, doubling air to 512 RPM gives 4 blocks/s, and doubling length to 32 blocks gives `4 × 256 / (32² × 2) = 0.5` blocks/s.

### State, measurement and topology

- There is no `SavedData` or stored pressure. Every consumer derives pressure from the world: a run scan collects the loaded tube cells, and `PneumaticNetwork.supplyRpm(level, network)` sums the valid compressors coupled to terminals attached to those cells.
- `PneumaticNetwork.scan` does a flood fill from a tube cell along its axis (adjacent segments of the same straight tube with the same `AXIS`), skips unloaded positions, and has no cell-count cap. The result is the sorted list of loaded tube cells in the run.
- **Packages in tube** is computed by `PneumaticNetwork.packagesInTube`: every loaded terminal attached to the run contributes its active journeys whose first tube cell belongs to the run. There is no stored package counter or send-rate counter.
- There is **no topology cache**: scans run on demand, so pipe placement/removal and compressor changes are reflected immediately on the next measurement, dispatch, launch or journey tick. Terminals with active journeys recompute their journeys' live congested speed every tick (a network/supply/package count scan per ticking terminal). Gauges and terminal goggles refresh their synced reading every `RUN_MEASURE_INTERVAL_TICKS` (5 ticks). Compressor block entities do no pressure work per tick; Create's kinetic network provides their current speed, and flow/supply are read on demand.
- Because only loaded cells are counted, a run that extends into an unloaded chunk has a shorter effective length (and therefore higher speed for the same supply) until that chunk loads; in-flight journeys still pause while their current or destination chunk is unloaded. Journeys owned by an unloaded terminal are not counted in `packagesInTube` until their sender loads again.
- `PneumaticCompressorBlockEntity.flowAt` and `supplyAt` evaluate the six neighbours of a terminal directly. No pressure state is saved, so old saved air data is simply ignored and not used.

## How packages move

### Routing

`PneumaticNetwork.findRoute(level, sourceDevice, destinationTest)` performs an axis-aware breadth-first search:

1. Seed the queue with the pipe cell the source terminal is attached to (the route excludes device blocks).
2. For each pipe cell, inspect the adjacent terminals attached to that cell through their pipe side (excluding the source device) and test them with `destinationTest`.
3. Expand through straight tube segments only when both segments share the travel axis; unloaded positions are skipped.
4. Reconstruct the pipe path from source-adjacent pipe to destination-adjacent pipe; `route.blocks()` is the number of tube cells.

Because it is BFS, the first match is the nearest endpoint by tube hops. There is no exploration cap. Endpoint selection:

- **Pneumatic Terminal** sends to the nearest other `PneumaticTerminal` that the one-way flow allows. Terminals have no address filter, so a package's address does not affect where it goes.
- **Pneumatic Station:** `PneumaticRouting.route` checks stations first. A station *matches* a package when its Package Filter is set and matches the package's address (`FilteringBehaviour.test`, which uses `PackageItem.matchAddress`). A pushing sender sends to the nearest matching station, even with no terminal beyond it. Otherwise the route to the nearest terminal is found as above, and the first matching station along it truncates the route there. Whether a station is holding a package does not change routes; it holds packages up in the pipe instead (see below).

### One-way flow

`PneumaticCompressorBlockEntity.flowAt(level, terminalPos)` looks at the six neighbours of a terminal for compressors whose `facing` points at it and that are coupled onto it. A compressor turning at positive RPM (Create's signed speed) makes the terminal **push**; one at negative RPM makes it **suck**; a stopped compressor sets nothing. A terminal with neither is **passive**; one with both is two-way. Flow does not depend on the compressor's air intake, so a sealed compressor still sets direction without adding supply.

`Flow.allows(source, destination)` permits a package from S to D only when:

1. S can send: it pushes, or it does not suck;
2. D can receive: it sucks, or it does not push; and
3. S pushes or D sucks.

A pusher therefore sends to passive and sucking terminals but never receives; a sucker gathers from passive and pushing terminals but never sends; two passive terminals never exchange. A terminal that cannot send skips dispatch entirely, and the route search only accepts destinations the flow allows, so the nearest *allowed* terminal wins. Flow is checked at launch; an in-flight journey keeps its fixed route, and a reverser does not reroute it. Its speed is live: it still uses `|RPM|` supply, so stopping the compressor (below minimum pressure) drops its speed to 0 until pressure returns, and changing RPM or package load changes how fast it moves.

### Launching and in-flight journeys

`PneumaticTransport.launch` checks that the payload is a Create `PackageItem`, that the route starts on a pipe, and that the routed run (resolved from the route's first pipe, not merely any adjacent pipe) has at least `MIN_AIR_PER_BLOCK` supply per tube block. It computes the initial speed from the live supply, tube length and `packagesInTube + 1` (the new package includes itself), and creates a `Journey` containing the pipe path, destination, payload copy, mutable live speed and block progress. Launching spends no air. Terminals launch packages one at a time (`copyWithCount(1)`), and skip dispatch entirely when the run has less than 1 supply RPM per tube block. Launch also waits (`entryClear`) while another package is within `SPACING` (1 block) of the route's start, or the route's first cell is a station holding a package.

- **Changing direction mid-flight:** every 5 ticks a journey asks `PneumaticHeading.decide` which way it may move from its current position, using the gauge's rule: it may move towards one end of the run when an endpoint behind it may send to an endpoint ahead of it (`Flow.allows`). Endpoints are terminals attached to the run (sends/receives from their flow), stations in the run (receive) and stations whose doors open onto it (send), each placed at its own block's coordinate along the run, so a terminal on the side of the package's cell counts on both sides. If its way is open it carries on; if only the reverse is open it is rerouted, from where it is, to the nearest receiving terminal or matching station behind it that air from ahead can carry it to; if neither is open it stalls in place until one is.
- **Queueing:** several packages can be in a run at once. Each tick a journey's progress is capped (`stopLimit`): it stays `SPACING` behind the nearest package ahead of it on the same line and in the same direction (live journeys are tracked per level for this; one not ticked for 2 ticks, such as one whose owner unloaded, is ignored), and it stops 0.75 blocks short of any station ahead of it that is holding a package (`isClogged()`), including its destination. Once the station drops its package, the queue moves on.

- The `Journey` is owned and ticked by the **sending block entity** (`PneumaticTerminalBlockEntity`) and saved in that block entity's NBT, so in-flight payloads survive chunk unloads/restarts.
- The visible package is a non-saved, non-pickable `PneumaticPackageEntity` rendered as a half-scale Create package box. Each tick `progressBlocks += liveSpeed / 20`; its position linearly interpolates between pipe-cell centers and finally toward the destination block center. The visual owns no items and may be discarded/respawned from the authoritative journey at any time, including after a reload.
- **Live speed:** every tick, the sending terminal measures its run's current supply, tube length and `PneumaticMath.carrierSpeed(supply, length, packagesInTube)` and ticks each journey at that speed. Speed falls as more packages are in the run, rises/falls with supply, and is capped at `MAX_CARRIER_SPEED` after the congestion divisor. If supply drops below `MIN_AIR_PER_BLOCK`, live speed is `0` and the package waits in the tube until pressure returns. If the terminal is no longer attached to a run (its pipe was removed), it keeps the journey's previous speed so the in-flight package can still finish; routes are never recomputed.
- The payload is a Create `PackageItem` stack stored authoritatively in the journey. The visual box is purely cosmetic and never obtainable. A package carries up to 9 item slots of contents.
- Journeys pause while the visual package's current chunk or the destination chunk is unloaded: progress does not advance, no visual is spawned, and nothing is delivered into an unloaded destination.
- Loaded journey NBT is validated: payload must be a non-empty package, speed must be finite and non-negative (zero is valid for a stalled package), and progress must be finite and non-negative; otherwise the journey is dropped. The visual entity is non-persistent and simply respawned at the saved progress when the chunk loads.

### Delivery

On arrival the transport calls, in order:

1. `CarrierReceiver.receiveCarrier(payload)` if the destination block entity implements it (terminal).
2. Otherwise (or if the receiver returns `false`), the destination's `Capabilities.ItemHandler.BLOCK` capability via `ItemHandlerHelper.insertItemStacked`.
3. Any remainder is dropped at the destination block center: a Create `PackageEntity` for a package payload (or an `ItemEntity` for a non-package fallback).

Receiver details:

- **Terminal:** arrivals are not inserted into its own buffer. It tries adjacent item handlers on every side except its pipe-facing side (skipping pipes and terminals), trying **Packagers first**—inserting a package into a Packager's item handler unwraps the box into the Packager's facing inventory—then other adjacent inventories. Each handler is tested with an all-or-nothing simulation. If nothing accepts the package, it is dropped as a Create `PackageEntity` at the terminal; the receiver returns `true` so the transport does not drop it twice.
- **Terminal shape and Packager pairing:** the terminal block keeps `facing` (its pipe side, any of 6) and adds `front` (its door side, horizontal, never equal to `facing`) and `port_<dir>` flags. A port flag is set while the neighbour on that side is a Create `PackagerBlock` whose `FACING` points at the terminal, i.e. its hatch faces it; the port is purely visual and exchange still works with any adjacent Packager. The terminal's item handler capability is offered only for a non-null side: Create's Packager chooses its inventory at placement with a sideless lookup, so it never treats a terminal as its inventory and instead points its hatch at it. The door is drawn by `PneumaticTerminalRenderer`; the block entity fires block event `DOOR_EVENT` on dispatch, delivery and hand insert/extract, and clients play a 20-tick open-hold-close cycle that is never saved. The block also exposes `hasAnalogOutputSignal`/`getAnalogOutputSignal` using `ItemHandlerHelper.calcRedstoneFromInventory` on the single door slot, so comparators read 0 when empty and 15 when a package is present.
- **Terminal pull flow:** every `TRANSFER_INTERVAL_TICKS`, a terminal scans adjacent inventories on sides other than its pipe-facing face (skipping pipes and terminals). It pulls only from adjacent Packagers, never from other inventories, so it cannot pull back a package it delivered into a chest. It checks buffer space by simulation, extracts one package, re-validates, and inserts it into the single-door package-only buffer; any unexpected remainder is refunded to the source inventory or dropped.
- **Terminal dispatch flow:** every `DISPATCH_INTERVAL_TICKS`, a terminal takes the non-empty door slot and first checks **next-segment clearance**: its most recently dispatched journey must have moved past the first tube cell (`progressBlocks >= 1.0`). While that package is still in the block directly ahead, dispatch is skipped and retried on the next interval. Because the sender owns its active `journeys` list (saved in NBT) and appends each new journey, the last element is the last package sent — no weak reference is needed; once it finishes and is removed, the list either empties or its remaining journeys are already further along. Clearance is per terminal and only covers the first tube cell; terminals on the same run do not coordinate headway. When clear, the terminal routes the package (a matching station on the way first, otherwise the nearest other terminal that the one-way flow allows), checks that the run has at least `1` supply RPM per tube block, and launches one package (`copyWithCount(1)`), removing one from the slot only if the launch succeeds. The new journey's live speed (and every active journey's speed) is recomputed each tick from supply, tube length and total packages in the run's tubes. Right-click with an empty hand opens `PneumaticTerminalScreen` (a brass frogport-style screen): the terminal's name in the header, one package-only door slot, player inventory, and a confirm button; the door is held open while the menu is open via `AnimatedContainerBehaviour`. Right-click with a package still inserts it into the buffer; shift-right-click extracts the door slot's stack to the player. Goggles show flow, the run's supply, tube length, air per block and speed (speed includes the run's current package load), plus buffered package count and this terminal's in-transit count. The terminal refreshes its synced run reading every `RUN_MEASURE_INTERVAL_TICKS`.
- **Station drop flow:** a package delivered to a station is held in its single slot and dropped through its `door` at once and then every `TRANSFER_INTERVAL_TICKS` until it goes; dropping it unclogs the run. The station tries, in order: a pressurized pipe beyond the door along the door's axis, which starts another run that the station sends into as a passive (compressor-less) source, so the package goes to a matching station or a sucking terminal there; a Create `DirectBeltInputBehaviour` (belts, chutes, depots, funnels) inserting from the door side; an `IItemHandler` on the door side; and, if the block is air, a Create `PackageEntity` set down just outside the door. Each needs the whole package to fit; otherwise the station keeps holding, and the run stays blocked. **Redstone:** the block's `power` state is the signal it gives on every side and to comparators: 15 while it holds a package, otherwise any running pulse. Each drop through the door starts a 4 game tick pulse of 15 (`EJECT_SIGNAL`). A package passing through starts a pulse of 1 (`PASS_SIGNAL`): `Journey.signalPassedStations` fires as the package leaves the station's cell (progress crosses the cell index + 0.5), for every station on the route except the destination. A new pulse restarts the timer, and a weaker one does not lower a stronger one still running. Gauges count stations as receive-only endpoints of their own run and as send-only endpoints of the run off their door.

Terminals save their journey lists in block entity NBT. Breaking a terminal discards its journey visuals and drops the in-flight packages and buffered packages at the block.

## Balance guidance

Tune in `PneumaticConstants.java`; keep `PneumaticMath` free of Minecraft types so the formulas stay unit-testable.

| Change | Expected effect |
|---|---|
| Raise `MIN_AIR_PER_BLOCK` | Requires more supply RPM per tube block before anything moves; squeezes the usable speed range and makes long runs need larger compressor banks. |
| Raise `CARRIER_SPEED_FACTOR` | Speeds up every run for the same air per block; the 4× air → 2× speed rule stays true at any fixed package load. |
| Raise `MAX_CARRIER_SPEED` | Raises the cap and the one-package density needed to reach it; update `MAX_AIR_PER_BLOCK` to `(MAX_CARRIER_SPEED / CARRIER_SPEED_FACTOR)^2` so it still marks the one-package speed-cap density. |
| Raise `MAX_COMPRESSOR_RPM` | Each compressor can contribute more supply, reducing compressor count for long, fast or busy tubes. |
| Lower `DISPATCH_INTERVAL_TICKS` / `TRANSFER_INTERVAL_TICKS` | Higher launch/pull throughput per endpoint, at more frequent inventory/capability polling cost. On a busy line 2× send rate halves settled speed, so raising throughput raises congestion. |
| Lower `RUN_MEASURE_INTERVAL_TICKS` | Fresher gauge/terminal goggles readings, at more frequent run scans; in-flight journey speed still updates live every tick. |
| Raise `COMPRESSOR_STRESS_IMPACT` | Compressor draws more stress at a given RPM. |
| Change tube length, compressor count or package rate | Moment speed follows the sqrt rules above; a settled busy line obeys `4 × supply / (length² × sendRate)`, so 2× length quarters speed and 2× send rate halves it. |

Whole-number friendliness is intentional: with one package in the tube, air-per-block values of 1, 4, 16 and 64 give exactly 2, 4, 8 and 16 blocks/s, and the 16-block reference tube maps 16, 256 and 1024 RPM to 2, 8 and 16 blocks/s. Busy-line rules also use powers of two: 4× packages in one moment halves speed, 2× send rate halves busy speed, 2× air doubles it and 2× length quarters it. Odd tube lengths keep exact fractions in the calculation and display rounded to one decimal in goggles. Each trip moves one package (up to 9 item slots), so throughput in packages/s depends on the buffer, clearance and dispatch rate, not on how full each box is.

### Example build sizes (one package in tube)

Supply required for each single-package speed, with compressor counts at the `MAX_COMPRESSOR_RPM = 256` cap. Package congestion reduces these speeds by `1 / sqrt(N)` as the line fills; use the busy-line formula for steady throughput planning.

| Tube length | Min 2 blocks/s (1 air/block) | 4 blocks/s (4 air/block) | 8 blocks/s (16 air/block) | 16 blocks/s (64 air/block) |
|---:|---:|---:|---:|---:|
| 16 blocks | 16 RPM | 64 RPM | 256 RPM (1 compressor) | 1024 RPM (4 compressors) |
| 64 blocks | 64 RPM | 256 RPM (1 compressor) | 1024 RPM (4 compressors) | 4096 RPM (16 compressors) |
| 256 blocks | 256 RPM (1 compressor) | 1024 RPM (4 compressors) | 4096 RPM (16 compressors) | 16384 RPM (64 compressors) |

A compressor's shaft is always horizontal and passes through both side faces, so a row of compressors can share one shaft; on top of or below a terminal, wrench its top or bottom to swap the shaft between X and Z. Compressors point their cylinders at terminals only; one pointed at a pipe adds nothing, and one with all three intake faces blocked adds no supply even though it still sets flow. Each compressor draws stress according to `COMPRESSOR_STRESS_IMPACT` (8 SU per RPM).

## Limitations and known caveats

- **Packages come from Create:** the pneumatic system moves only Create packages (`PackageItem`); terminals never create packages themselves. Produce packages with Create's Packager (`create:packager`). Each package holds up to 9 item slots.
- **Packagers feed terminals:** a terminal pulls only from adjacent Packagers, not from chests or bins, so source packages from a Packager (or insert them by hand).
- **Live pressure and congestion, no smoothing:** in-flight journeys recompute speed every tick from current compressor RPM, loaded tube length and the total active packages in the run's tubes; changing a compressor's speed, adding a pipe, or adding/removing a package changes speed immediately (goggle readings refresh every 5 ticks). Unloading part of a run shortens its measured length and can raise its apparent speed until it loads again, and packages owned by unloaded senders are not counted until their chunks load. If live supply falls below `MIN_AIR_PER_BLOCK`, journeys wait at speed 0 until pressure returns; routes stay fixed.
- **One shared supply and congestion pool per run:** all tube cells share the same `airPerBlock` and the same `packagesInTube` count; there is no pressure drop or package-load split along the run or per branch. Flow direction is per terminal (push/suck), not a property of the pipe. Packages from multiple terminals on the run all contribute to congestion and all slow together.
- **Endpoints required:** terminals only send to another terminal that the flow allows. No compressor on either end means no dispatch, even if the run is otherwise pressurized. The run must also have at least 1 supply RPM per tube block. Delivery drops packages at the destination if no inventory accepts them.
- **Clearance is per terminal and one segment:** a terminal only waits for its own last-sent package to clear the first tube block; it does not check other terminals' packages or the rest of the route, so packages from different terminals can still share a run. The check is retried every `DISPATCH_INTERVAL_TICKS`.
- **Unbounded routing scans:** complete run scans and route BFS have no hard cell cap. Very large loaded runs cost more to scan each time a gauge/terminal measures (every 5 ticks), a terminal dispatches (every 10 ticks), a journey launches, or a terminal with active journeys recomputes live speed (every tick); there is no topology cache, so placement/removal changes are reflected immediately. Routes only traverse straight tube segments along their axis and pick the nearest flow-allowed endpoint by hop count only, with ties following block iteration order. Routes are fixed at launch, so topology changes after launch do not reroute a journey; speed is live and changes with supply, loaded length and package count.
- **Package visual is a non-saved `PneumaticPackageEntity`:** it renders a half-scale Create package box centered in the tube, has no collision/pickup, and is never saved. The journey is authoritative; the visual can be discarded/respawned at any time without item duplication. Journeys pause while their current or destination chunk is unloaded. Breaking a sending terminal discards its journey visuals and always drops the authoritative payload once.
- **Gauge reading derives from live supply, package load and flow:** the gauge collects the terminals attached to its run's glass pipes, with where each attaches along the gauge's axis and its flow, and counts `packagesInTube` across the run. Travel is forward when some terminal below the gauge may send to one above it (`Flow.allows`), back for the reverse, both when each holds, and none otherwise. The radio-dial pointer settles at `sign × carrierSpeed / MAX_CARRIER_SPEED` (clamped to -1..1), using the current congested carrier speed (0 packages displayed as 1 package), so it stays centred with no travel, two-way travel, or below minimum air per block, and trembles at the speed cap and when two-way traffic is flowing. It updates every `RUN_MEASURE_INTERVAL_TICKS` and is a visual indicator, not a redstone source.
- **Headless vs rendered testing:** `bash scripts/run-gametests.sh` runs the NeoForge GameTest server and validates logic, supply/congestion formulas, busy-line equilibria, tube length, live journey speed, routes, and transfers. It does not cover client rendering (gauge pointer, pipe rims, package visuals) or visual particle/sound behavior; use `./gradlew runClient` for manual visual checks.
- **Fluid-pipe inheritance / straight-only tubes:** the pipe extends Create's `GlassFluidPipeBlock`, so it also transports Create fluids and connects to copper fluid pipes at its ends. Encasing into brass encased pipes is not implemented. There is only one pipe type; wrenching rotates it a quarter turn, and it cannot turn corners — plan runs as straight lines with terminals attached to tube cells or endpoints.
