# Pneumatic System Design and Balance

This document describes how the Create Pneumatics package-transport system works under the hood and how to tune it. Player-facing usage and recipes are in the [README](../README.md). All tunables live in `com.jondreich.createpneumatics.pneumatic.PneumaticConstants`; the pure formulas live in `PneumaticMath`.

## Core model

A connected run of straight brass tubes is a **run** (a network). Pressure is live and derived: there is no stored air, no fluid-style simulation inside the pipes, and no per-pipe pressure counter. A run's supply is the sum of the RPM of the compressors coupled to terminals on that run, divided by the run's tube length.

A run is made of tube cells: glass pipe segments and inline gauges. Compressors and terminals attach by adjacency and are not part of the graph or the tube length. A terminal attaches to one adjacent glass pipe cell at a time, on its `facing` side, and looks up that pipe's run; `connected` is set while that pipe is there and shows the collar. Other adjacent pipes are ignored until the attached one is removed, then the terminal attaches to the next adjacent pipe, moving its door off that side if needed. A compressor never touches pipes: it couples onto the terminal its cylinder (`facing`, any of the 6 directions) points at, provided the touched face is neither the terminal's door (`front`) nor the side its pipe is attached on (`facing` while `connected`), and feeds that terminal's run. Pipe segments are a single straight brass glass block and, like gauges, only join other tube cells along their `AXIS` (there are no corner turns or side branches). A gauge counts towards its run's tube length, and routes pass through it. Only Create packages (`PackageItem`) can enter the pneumatic system.

Runs have no hard length cap. Scans only include currently loaded tube cells: unloaded sections are skipped, so the effective tube length is the loaded connected run. Building farther away with more compressors always covers a longer tube, but a partially unloaded run reads shorter until it loads.

### Constants and formulas

| Constant | Value | Meaning |
|---|---:|---|
| `MIN_AIR_PER_BLOCK` | 1 | Minimum supply RPM per tube block to move packages; below this speed is 0. |
| `MAX_AIR_PER_BLOCK` | 64 | Air per block at which packages reach the speed cap; extra supply adds nothing. |
| `CARRIER_SPEED_FACTOR` | 2 | Multiplier in `speed = factor × sqrt(air per block)`. |
| `MAX_CARRIER_SPEED` | 16 | Maximum package speed in blocks/s. |
| `MAX_COMPRESSOR_RPM` | 256 | Maximum usable RPM a single compressor contributes (negative spin uses its magnitude). |
| `DISPATCH_INTERVAL_TICKS` | 10 | Terminal dispatch interval (at most one package per 0.5 s per terminal). |
| `TRANSFER_INTERVAL_TICKS` | 10 | Terminal pull interval (at most one package per 0.5 s per endpoint). |
| `RUN_MEASURE_INTERVAL_TICKS` | 5 | How often gauges and terminal goggles re-measure a run's supply and tube length. |
| `TERMINAL_SLOTS` | 1 | Size of a terminal's single-door package-only buffer. |
| `COMPRESSOR_STRESS_IMPACT` | 8 | Create stress impact (SU per RPM) applied through `ModBlockEntities`. |

With `L = tubeLength` and `supply` in RPM:

- **Supply:** `supply = Σ min(|rpm|, MAX_COMPRESSOR_RPM)` over every compressor that is coupled onto a terminal attached to one of the run's glass pipes, has at least one adjacent air block, and is turning. A sealed compressor (no adjacent air) contributes `0` supply but still sets its terminal's flow direction. A stopped compressor contributes `0`. Multiple compressors on the same run simply add together.
- **Air per block:** `airPerBlock = supply / L`, using the exact tube length as a double with no rounding. This is the stand-in for pressure (`air ÷ volume`).
- **Minimum:** below `MIN_AIR_PER_BLOCK = 1`, meaning `supply < L`, nothing launches and speed is `0`.
- **Speed:** `speed = min(MAX_CARRIER_SPEED, CARRIER_SPEED_FACTOR × sqrt(airPerBlock))` blocks/s when `airPerBlock >= 1`, otherwise `0`. With defaults this is `2 × sqrt(airPerBlock)`, capped at 16 blocks/s. One block of travel takes `20 / speed` ticks.
- **Scaling rules:** at constant length, 4× the supply doubles speed; at constant supply, 4× the tube length halves speed. Speed is capped at `MAX_CARRIER_SPEED` once `airPerBlock >= (MAX_CARRIER_SPEED / CARRIER_SPEED_FACTOR)^2` (64 with defaults); supply beyond that has no additional effect.
- **No consumption or trip cost:** compressors produce live supply while turning; launching a package does not deduct air. Compressor stress (`COMPRESSOR_STRESS_IMPACT` SU per RPM) is the ongoing cost. Terminal dispatch is limited only by `DISPATCH_INTERVAL_TICKS` and the pressure threshold.

Speed table at whole-number densities:

| Air per block | Speed |
|---:|---:|
| < 1 | stopped |
| 1 | 2 blocks/s (minimum) |
| 4 | 4 blocks/s |
| 16 | 8 blocks/s |
| 64 | 16 blocks/s (maximum) |

### Worked example: 16-block reference tube

A 16-block tube has `L = 16` and needs `supply >= 16` RPM to reach the minimum `1` air/block:

| Compressor bank | Supply | Air per block | Speed |
|---|---:|---:|---:|
| 1 compressor at 16 RPM | 16 RPM | 1 | 2 blocks/s |
| 1 compressor at 256 RPM | 256 RPM | 16 | 8 blocks/s |
| 4 compressors at 256 RPM | 1024 RPM | 64 | 16 blocks/s (capped) |

Other useful checks: 64 RPM over 16 blocks gives `4` air/block and `4` blocks/s; 64 RPM over 64 blocks gives `1` air/block and `2` blocks/s; a 3-block test run with a 64 RPM compressor gives `64 / 3 ≈ 21.3` air/block and `2 × sqrt(21.3) ≈ 9.24` blocks/s.

### State, measurement and topology

- There is no `SavedData` or stored pressure. Every consumer derives pressure from the world: a run scan collects the loaded tube cells, and `PneumaticNetwork.supplyRpm(level, network)` sums the valid compressors coupled to terminals attached to those cells.
- `PneumaticNetwork.scan` does a flood fill from a tube cell along its axis (adjacent segments of the same straight tube with the same `AXIS`), skips unloaded positions, and has no cell-count cap. The result is the sorted list of loaded tube cells in the run.
- There is **no topology cache**: scans run on demand, so pipe placement/removal and compressor changes are reflected immediately on the next measurement or launch. Gauges and terminal goggles refresh their synced reading every `RUN_MEASURE_INTERVAL_TICKS` (5 ticks). Compressor block entities do no pressure work per tick; Create's kinetic network provides their current speed, and flow/supply are read on demand.
- Because only loaded cells are counted, a run that extends into an unloaded chunk has a shorter effective length (and therefore higher speed for the same supply) until that chunk loads; in-flight journeys still pause while their current or destination chunk is unloaded.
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

### One-way flow

`PneumaticCompressorBlockEntity.flowAt(level, terminalPos)` looks at the six neighbours of a terminal for compressors whose `facing` points at it and that are coupled onto it. A compressor turning at positive RPM (Create's signed speed) makes the terminal **push**; one at negative RPM makes it **suck**; a stopped compressor sets nothing. A terminal with neither is **passive**; one with both is two-way. Flow does not depend on the compressor's air intake, so a sealed compressor still sets direction without adding supply.

`Flow.allows(source, destination)` permits a package from S to D only when:

1. S can send: it pushes, or it does not suck;
2. D can receive: it sucks, or it does not push; and
3. S pushes or D sucks.

A pusher therefore sends to passive and sucking terminals but never receives; a sucker gathers from passive and pushing terminals but never sends; two passive terminals never exchange. A terminal that cannot send skips dispatch entirely, and the route search only accepts destinations the flow allows, so the nearest *allowed* terminal wins. Flow is checked at launch: a journey already in flight finishes at its launch speed even if a compressor later reverses or stops.

### Launching and in-flight journeys

`PneumaticTransport.launch` checks that the payload is a Create `PackageItem`, that the route starts on a pipe, and that the routed run (resolved from the route's first pipe, not merely any adjacent pipe) has at least `MIN_AIR_PER_BLOCK` supply per tube block. It computes the speed from the live `supply / tubeLength` and creates a `Journey` containing the pipe path, destination, payload copy, speed snapshot, and block progress. Launching spends no air. Terminals launch packages one at a time (`copyWithCount(1)`), and skip dispatch entirely when the run has less than 1 supply RPM per tube block.

- The `Journey` is owned and ticked by the **sending block entity** (`PneumaticTerminalBlockEntity`) and saved in that block entity's NBT, so in-flight payloads survive chunk unloads/restarts.
- The visible package is a non-saved, non-pickable `PneumaticPackageEntity` rendered as a half-scale Create package box. Each tick `progressBlocks += speed / 20`; its position linearly interpolates between pipe-cell centers and finally toward the destination block center. The visual owns no items and may be discarded/respawned from the authoritative journey at any time, including after a reload.
- The speed is snapshotted at launch; later supply, tube-length, or flow changes do not alter an in-flight journey's speed or route.
- The payload is a Create `PackageItem` stack stored authoritatively in the journey. The visual box is purely cosmetic and never obtainable. A package carries up to 9 item slots of contents.
- Journeys pause while the visual package's current chunk or the destination chunk is unloaded: progress does not advance, no visual is spawned, and nothing is delivered into an unloaded destination.
- Loaded journey NBT is validated: payload must be a non-empty package, speed must be finite and positive, and progress must be finite and non-negative; otherwise the journey is dropped. The visual entity is non-persistent and simply respawned at the saved progress when the chunk loads.

### Delivery

On arrival the transport calls, in order:

1. `CarrierReceiver.receiveCarrier(payload)` if the destination block entity implements it (terminal).
2. Otherwise (or if the receiver returns `false`), the destination's `Capabilities.ItemHandler.BLOCK` capability via `ItemHandlerHelper.insertItemStacked`.
3. Any remainder is dropped at the destination block center: a Create `PackageEntity` for a package payload (or an `ItemEntity` for a non-package fallback).

Receiver details:

- **Terminal:** arrivals are not inserted into its own buffer. It tries adjacent item handlers on every side except its pipe-facing side (skipping pipes and terminals), trying **Packagers first**—inserting a package into a Packager's item handler unwraps the box into the Packager's facing inventory—then other adjacent inventories. Each handler is tested with an all-or-nothing simulation. If nothing accepts the package, it is dropped as a Create `PackageEntity` at the terminal; the receiver returns `true` so the transport does not drop it twice.
- **Terminal shape and Packager pairing:** the terminal block keeps `facing` (its pipe side, any of 6) and adds `front` (its door side, horizontal, never equal to `facing`) and `port_<dir>` flags. A port flag is set while the neighbour on that side is a Create `PackagerBlock` whose `FACING` points at the terminal, i.e. its hatch faces it; the port is purely visual and exchange still works with any adjacent Packager. The terminal's item handler capability is offered only for a non-null side: Create's Packager chooses its inventory at placement with a sideless lookup, so it never treats a terminal as its inventory and instead points its hatch at it. The door is drawn by `PneumaticTerminalRenderer`; the block entity fires block event `DOOR_EVENT` on dispatch, delivery and hand insert/extract, and clients play a 20-tick open-hold-close cycle that is never saved. The block also exposes `hasAnalogOutputSignal`/`getAnalogOutputSignal` using `ItemHandlerHelper.calcRedstoneFromInventory` on the single door slot, so comparators read 0 when empty and 15 when a package is present.
- **Terminal pull flow:** every `TRANSFER_INTERVAL_TICKS`, a terminal scans adjacent inventories on sides other than its pipe-facing face (skipping pipes and terminals). It pulls only from adjacent Packagers, never from other inventories, so it cannot pull back a package it delivered into a chest. It checks buffer space by simulation, extracts one package, re-validates, and inserts it into the single-door package-only buffer; any unexpected remainder is refunded to the source inventory or dropped.
- **Terminal dispatch flow:** every `DISPATCH_INTERVAL_TICKS`, a terminal takes the non-empty door slot and first checks **next-segment clearance**: its most recently dispatched journey must have moved past the first tube cell (`progressBlocks >= 1.0`). While that package is still in the block directly ahead, dispatch is skipped and retried on the next interval. Because the sender owns its active `journeys` list (saved in NBT) and appends each new journey, the last element is the last package sent — no weak reference is needed; once it finishes and is removed, the list either empties or its remaining journeys are already further along. Clearance is per terminal and only covers the first tube cell; terminals on the same run do not coordinate headway. When clear, the terminal finds the nearest other terminal that the one-way flow allows, checks that the run has at least `1` supply RPM per tube block, and launches one package (`copyWithCount(1)`), removing one from the slot only if the launch succeeds. Right-click with an empty hand opens `PneumaticTerminalScreen` (a brass frogport-style screen): the terminal's name in the header, one package-only door slot, player inventory, and a confirm button; the door is held open while the menu is open via `AnimatedContainerBehaviour`. Right-click with a package still inserts it into the buffer; shift-right-click extracts the door slot's stack to the player. Goggles show flow, the run's supply, tube length, air per block and speed, plus buffered package count and in-transit count. The terminal refreshes its synced run reading every `RUN_MEASURE_INTERVAL_TICKS`.

Terminals save their journey lists in block entity NBT. Breaking a terminal discards its journey visuals and drops the in-flight packages and buffered packages at the block.

## Balance guidance

Tune in `PneumaticConstants.java`; keep `PneumaticMath` free of Minecraft types so the formulas stay unit-testable.

| Change | Expected effect |
|---|---|
| Raise `MIN_AIR_PER_BLOCK` | Requires more supply RPM per tube block before anything moves; squeezes the usable speed range and makes long runs need larger compressor banks. |
| Raise `CARRIER_SPEED_FACTOR` | Speeds up every run for the same air per block; the 4× air → 2× speed rule stays true. |
| Raise `MAX_CARRIER_SPEED` | Raises the cap and the density needed to reach it; update `MAX_AIR_PER_BLOCK` to `(MAX_CARRIER_SPEED / CARRIER_SPEED_FACTOR)^2` so it still marks the speed-cap density. |
| Raise `MAX_COMPRESSOR_RPM` | Each compressor can contribute more supply, reducing compressor count for long or fast tubes. |
| Lower `DISPATCH_INTERVAL_TICKS` / `TRANSFER_INTERVAL_TICKS` | Higher launch/pull throughput per endpoint, at more frequent inventory/capability polling cost. |
| Lower `RUN_MEASURE_INTERVAL_TICKS` | Fresher gauge/terminal goggles readings, at more frequent run scans. |
| Raise `COMPRESSOR_STRESS_IMPACT` | Compressor draws more stress at a given RPM. |
| Change tube length or compressor count | Speed follows the square-root curve: 4× length needs 4× supply to hold speed; 2× speed needs 4× supply until the cap. |

Whole-number friendliness is intentional: air-per-block values of 1, 4, 16 and 64 give exactly 2, 4, 8 and 16 blocks/s, and the 16-block reference tube maps 16, 256 and 1024 RPM to 2, 8 and 16 blocks/s. Odd tube lengths keep exact fractions in the calculation and display rounded to one decimal in goggles. Each trip moves one package (up to 9 item slots), so throughput in packages/s depends on the buffer and dispatch rate, not on how full each box is.

### Example build sizes

Supply required for each speed, with compressor counts at the `MAX_COMPRESSOR_RPM = 256` cap:

| Tube length | Min 2 blocks/s (1 air/block) | 4 blocks/s (4 air/block) | 8 blocks/s (16 air/block) | 16 blocks/s (64 air/block) |
|---:|---:|---:|---:|---:|
| 16 blocks | 16 RPM | 64 RPM | 256 RPM (1 compressor) | 1024 RPM (4 compressors) |
| 64 blocks | 64 RPM | 256 RPM (1 compressor) | 1024 RPM (4 compressors) | 4096 RPM (16 compressors) |
| 256 blocks | 256 RPM (1 compressor) | 1024 RPM (4 compressors) | 4096 RPM (16 compressors) | 16384 RPM (64 compressors) |

A compressor's shaft is always horizontal and passes through both side faces, so a row of compressors can share one shaft; on top of or below a terminal, wrench its top or bottom to swap the shaft between X and Z. Compressors point their cylinders at terminals only; one pointed at a pipe adds nothing, and one with no adjacent air block adds no supply. Each compressor draws stress according to `COMPRESSOR_STRESS_IMPACT` (8 SU per RPM).

## Limitations and known caveats

- **Packages come from Create:** the pneumatic system moves only Create packages (`PackageItem`); terminals never create packages themselves. Produce packages with Create's Packager (`create:packager`). Each package holds up to 9 item slots.
- **Packagers feed terminals:** a terminal pulls only from adjacent Packagers, not from chests or bins, so source packages from a Packager (or insert them by hand).
- **Live pressure, no smoothing:** because pressure is derived from current compressor RPM and loaded tube length, changing a compressor's speed, adding a pipe, or unloading part of the run changes speed immediately (subject to the 5-tick measurement on goggles); in-flight journeys keep the speed they launched with. Unloading part of a run shortens its measured length and can raise its apparent speed until it loads again.
- **One shared supply per run:** all tube cells share the same `airPerBlock`; there is no pressure drop along the run or per-branch pressure. Flow direction is per terminal (push/suck), not a property of the pipe.
- **Endpoints required:** terminals only send to another terminal that the flow allows. No compressor on either end means no dispatch, even if the run is otherwise pressurized. The run must also have at least 1 supply RPM per tube block. Delivery drops packages at the destination if no inventory accepts them.
- **Clearance is per terminal and one segment:** a terminal only waits for its own last-sent package to clear the first tube block; it does not check other terminals' packages or the rest of the route, so packages from different terminals can still share a run. The check is retried every `DISPATCH_INTERVAL_TICKS`.
- **Unbounded routing scans:** complete run scans and route BFS have no hard cell cap. Very large loaded runs cost more to scan each time a gauge/terminal measures (every 5 ticks), a terminal dispatches (every 10 ticks), or a journey launches; there is no topology cache, so placement/removal changes are reflected immediately. Routes only traverse straight tube segments along their axis and pick the nearest flow-allowed endpoint by hop count only, with ties following block iteration order. Routes and speeds are fixed at launch, so topology/supply changes after launch do not reroute or slow a journey.
- **Package visual is a non-saved `PneumaticPackageEntity`:** it renders a half-scale Create package box centered in the tube, has no collision/pickup, and is never saved. The journey is authoritative; the visual can be discarded/respawned at any time without item duplication. Journeys pause while their current or destination chunk is unloaded. Breaking a sending terminal discards its journey visuals and always drops the authoritative payload once.
- **Gauge reading derives from live supply and flow:** the gauge collects the terminals attached to its run's glass pipes, with where each attaches along the gauge's axis and its flow. Travel is forward when some terminal below the gauge may send to one above it (`Flow.allows`), back for the reverse, both when each holds, and none otherwise. The radio-dial pointer settles at `sign × carrierSpeed / MAX_CARRIER_SPEED` (clamped to -1..1), so it stays centred with no travel, two-way travel, or below minimum air per block, and trembles at the speed cap and when two-way traffic is flowing. It updates every `RUN_MEASURE_INTERVAL_TICKS` and is a visual indicator, not a redstone source.
- **Headless vs rendered testing:** `bash scripts/run-gametests.sh` runs the NeoForge GameTest server and validates logic, supply formulas, tube length, routes, and transfers. It does not cover client rendering (gauge pointer, pipe rims, package visuals) or visual particle/sound behavior; use `./gradlew runClient` for manual visual checks.
- **Fluid-pipe inheritance / straight-only tubes:** the pipe extends Create's `GlassFluidPipeBlock`, so it also transports Create fluids and connects to copper fluid pipes at its ends. Encasing into brass encased pipes is not implemented. There is only one pipe type; wrenching rotates it a quarter turn, and it cannot turn corners — plan runs as straight lines with terminals attached to tube cells or endpoints.
