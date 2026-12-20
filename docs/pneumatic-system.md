# Pneumatic System Design and Balance

This document describes how the Create Pneumatics package-transport system works under the hood and how to tune it. Player-facing usage and recipes are in the [README](../README.md). All tunables live in `com.jondreich.createpneumatics.pneumatic.PneumaticConstants`; the pure formulas live in `PneumaticMath`.

## Core model

A connected run of straight brass pipes is a **run** (a network). Each run has exactly one scalar `AIR` value stored in the level's `SavedData`. There are no per-pipe pressure counters and no fluid-style simulation inside the pipes.

A run is made of tube cells: glass pipe segments and inline gauges. Compressors and terminals attach by adjacency and are not part of the graph. A terminal attaches to one adjacent glass pipe cell at a time, on its `facing` side, and looks up that pipe's run; `connected` is set while that pipe is there and shows the collar. Other adjacent pipes are ignored until the attached one is removed, then the terminal attaches to the next adjacent pipe, moving its door off that side if needed. A compressor never touches pipes: it couples onto the terminal its cylinder (`facing`, any of the 6 directions) points at, provided the touched face is neither the terminal's door (`front`) nor the side its pipe is attached on (`facing` while `connected`), and feeds that terminal's run. Pipe segments are a single straight brass glass block and, like gauges, only join other tube cells along their `AXIS` (there are no corner turns or side branches). A gauge counts towards its run's pipe count and capacity, and routes pass through it. Only Create packages (`PackageItem`) can enter the pneumatic system.

### Constants and formulas

| Constant | Value | Meaning |
|---|---:|---|
| `MAX_AIR_PER_PIPE` | 10 | Run capacity = `10 × pipeCount` AIR; also the density for maximum speed. |
| `MIN_AIR_PER_PIPE` | 2 | Minimum density (AIR per pipe) to launch; below this speed is 0. |
| `COMPRESSOR_FULL_RPM` | 128 | RPM treated as 100% compressor output. |
| `AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM` | 4 | Fill rate per pipe at full output, scaled by run length. |
| `BLEED_AIR_PER_PIPE_PER_SECOND` | 2 | Rate a run loses air, per pipe, while above the pressure its compressors hold (all the way to empty with none running). |
| `AIR_COST_PER_CARRIER` | 5 | Fixed launch cost per package journey. |
| `AIR_COST_PER_BLOCK_TRAVELED` | 1 | Additional launch cost per pipe block in the route. |
| `MIN_CARRIER_SPEED` | 1 | Package speed in blocks/s at exactly 2 AIR/pipe. |
| `MAX_CARRIER_SPEED` | 9 | Package speed in blocks/s at 10 AIR/pipe. |
| `MAX_ROUTE_LENGTH` | 256 | Cap on pipe cells scanned/routed (scanner and BFS safety valve). |
| `DISPATCH_INTERVAL_TICKS` | 10 | Terminal dispatch interval (at most one package per 0.5 s per terminal). |
| `TRANSFER_INTERVAL_TICKS` | 10 | Terminal pull interval (at most one package per 0.5 s per endpoint). |
| `PRESSURE_UPDATE_INTERVAL_TICKS` | 1 | Documented pressure update cadence; the compressor adds AIR every tick. |
| `TERMINAL_SLOTS` | 1 | Size of a terminal's single-door package-only buffer. |
| `COMPRESSOR_STRESS_IMPACT` | 8 | Create stress impact (SU per RPM) applied through `ModBlockEntities`. |

With `p = pipeCount`:

- **Capacity:** `capacity = MAX_AIR_PER_PIPE × p = 10p` AIR. Stored air is clamped to `[0, capacity]`.
- **Density:** `density = air / p` AIR per pipe. This is the quantity that controls thresholds and speed.
- **Compressor power fraction:** `f = min(1, |rpm| / 128)`, and 0 when stopped. Faster than 128 RPM is clamped to 100%. The sign does not change the fill rate; it sets the flow (see *One-way flow*).
- **Fill rate:** `fillPerSecond = 4 × p × f` AIR/s for one compressor. Multiple compressors on the same run simply each add their own contribution, so a run with several compressors fills at the sum of their rates. Each tick a compressor adds `fillPerSecond / 20` AIR.
- **Held pressure:** a running compressor fills its run only up to `target = 2 + 8 × f` AIR/pipe (0 when stopped): 32 RPM holds 4 AIR/pipe (3 blocks/s), 64 RPM 6 (5 blocks/s), 128 RPM 10 (9 blocks/s). With several compressors the run settles at the highest of their targets.
- **Bleed:** once per tick the run loses `2p / 20` AIR while it holds more than the target its compressors set that tick, and drains to empty when none drives it (a full run empties in 5 s). `PneumaticNetworkData.drive` records each compressor's target and `tick`, called from a server `LevelTickEvent`, bleeds.
- **Fill time from empty to full:** `10p / (4p × f) = 2.5 / f` seconds at full speed; slower compressors stop earlier, at their lower target. With one full-speed compressor this is always 2.5 s, regardless of run length, because capacity and fill rate both scale with pipe count.
- **Package speed:** 0 if `density < 2`; otherwise `1 + 8 × clamp((density - 2) / 8, 0, 1)` blocks/s. Between 2 and 10 AIR/pipe this reduces to `speed = density - 1` blocks/s. One block of travel takes `20 / speed` ticks.
- **Trip cost:** `tripCost(routeBlocks) = 5 + routeBlocks` AIR. `canAffordTrip` requires both `density >= 2` and `air >= tripCost`; the cost is charged at launch (remaining air is clamped at 0). Speed is computed from the air *before* the cost is deducted. Each trip moves one Create package (up to 9 item slots of contents).

### Worked example: 10-pipe run

- Capacity: `10 × 10 = 100 AIR`.
- One 128 RPM compressor: `4 × 10 × 1 = 40 AIR/s`; empty-to-full takes `100 / 40 = 2.5 s`. At 64 RPM it is 20 AIR/s and holds 60 AIR (6 AIR/pipe, 5 blocks/s) after 3 s; at 32 RPM it is 10 AIR/s and holds 40 AIR (4 AIR/pipe, 3 blocks/s) after 4 s.
- A 10-block package trip costs `5 + 10 = 15 AIR`. At full density the launch leaves 85 AIR and takes `10 / 9 ≈ 1.11 s` at 9 blocks/s; the compressor refills the 15 AIR in `15 / 40 = 0.375 s`.
- Steady-state air budget at 40 AIR/s supports `40 / 15 ≈ 2.67` package trips/s over that route. A single terminal is capped at one launch per 10 ticks (2/s) by its interval.
- Minimum runnable state: 20 AIR (2 AIR/pipe), giving 1 block/s.

### State storage and topology

- `PneumaticNetworkData` is a per-level `SavedData` saved under `create_pneumatics_pneumatic_networks`. It stores `Map<BlockPos, Double> airByAnchor`.
- The key is the run's **canonical anchor**: after scanning the run, pipe positions are sorted by `BlockPos::asLong` and the lowest is the anchor. All devices touching that run read and write the same scalar.
- `PneumaticNetwork.scan` does a flood fill from a pipe along its axis (adjacent segments of the same straight pipe with the same `AXIS`), skips unloaded positions, is capped at `MAX_ROUTE_LENGTH` cells, and returns the pipe list plus anchor.
- There is **no topology cache**: `PneumaticNetworkData.networkAt` rescans on every call, so pipe placement/removal is reflected immediately even mid-tick (at the cost of a scan per lookup).
- Non-finite pressure is sanitized: loading treats non-finite or negative AIR as 0; `getAir` returns 0 for non-finite/negative values and clamps to capacity; `setAir` maps NaN/negative to 0, maps +∞ to the capacity clamp, clamps to `[0, capacity]`, and marks the `SavedData` dirty only when the value changes by more than `1e-9`.

## How packages move

### Routing

`PneumaticNetwork.findRoute(level, sourceDevice, destinationTest)` performs an axis-aware breadth-first search:

1. Seed the queue with the pipe cell the source terminal is attached to (the route excludes device blocks).
2. For each pipe cell, inspect the adjacent terminals attached to that cell through their pipe side (excluding the source device) and test them with `destinationTest`.
3. Expand through straight pipe segments only when both segments share the travel axis; unloaded positions are skipped.
4. Reconstruct the pipe path from source-adjacent pipe to destination-adjacent pipe; `route.blocks()` is the number of pipe cells.

Because it is BFS, the first match is the nearest endpoint by pipe hops. The search is capped at `MAX_ROUTE_LENGTH` explored cells.

Endpoint selection:

- **Pneumatic Terminal** sends only to the nearest other `PneumaticTerminal` whose address filter matches the package (`PackageItem.matchAddress`) and that the one-way flow allows. A default `"*"` filter matches every package.

### One-way flow

`PneumaticCompressorBlockEntity.flowAt(level, terminalPos)` looks at the six neighbours of a terminal for compressors whose `facing` points at it and that are coupled onto it. A compressor turning at positive RPM (Create's signed speed) makes the terminal **push**; one at negative RPM makes it **suck**; a stopped compressor sets nothing. A terminal with neither is **passive**; one with both is two-way. The flow does not depend on the compressor's air intake, so a sealed compressor still sets direction without adding AIR.

`Flow.allows(source, destination)` permits a package from S to D only when:

1. S can send: it pushes, or it does not suck;
2. D can receive: it sucks, or it does not push; and
3. S pushes or D sucks.

A pusher therefore sends to passive and sucking terminals but never receives; a sucker gathers from passive and pushing terminals but never sends; two passive terminals never exchange. A terminal that cannot send skips dispatch entirely, and the route search only accepts destinations the flow allows, so the nearest *allowed* matching terminal wins. Flow is checked at launch: a journey already in flight finishes even if a compressor reverses.

Terminals with no matching other terminal do not launch anything. Terminals move Create packages only; they never create packages themselves.

### Launching and in-flight journeys

`PneumaticTransport.launch` checks that the route starts on a pipe, that the payload is a Create `PackageItem`, that the routed run (resolved from the route's first pipe, not merely any adjacent pipe) can afford the trip (density and total AIR), and computes the speed from current density. It then deducts the trip cost and creates a `Journey` containing the pipe path, destination, payload copy, speed, and block progress. Terminals launch packages one at a time (`copyWithCount(1)`).

- The `Journey` is owned and ticked by the **sending block entity** (`PneumaticTerminalBlockEntity`) and saved in that block entity's NBT, so in-flight payloads survive chunk unloads/restarts.
- The visible package is a non-saved, non-pickable `PneumaticPackageEntity` rendered as a half-scale Create package box. Each tick `progressBlocks += speed / 20`; its position linearly interpolates between pipe-cell centers and finally toward the destination block center. The visual owns no items and may be discarded/respawned from the authoritative journey at any time, including after a reload.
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
**Terminal shape and Packager pairing:** the terminal block keeps `facing` (its pipe side, any of 6) and adds `front` (its door side, horizontal, never equal to `facing`) and `port_<dir>` flags. A port flag is set while the neighbour on that side is a Create `PackagerBlock` whose `FACING` points at the terminal, i.e. its hatch faces it; the port is purely visual and exchange still works with any adjacent Packager. The terminal's item handler capability is offered only for a non-null side: Create's Packager chooses its inventory at placement with a sideless lookup, so it never treats a terminal as its inventory and instead points its hatch at it. The door is drawn by `PneumaticTerminalRenderer`; the block entity fires block event `DOOR_EVENT` on dispatch, delivery and hand insert/extract, and clients play a 20-tick open-hold-close cycle that is never saved. The block also exposes `hasAnalogOutputSignal`/`getAnalogOutputSignal` using `ItemHandlerHelper.calcRedstoneFromInventory` on the single door slot, so comparators read 0 when empty and 15 when a package is present.

**Terminal pull flow:** every `TRANSFER_INTERVAL_TICKS`, a terminal scans adjacent inventories on sides other than its pipe-facing face (skipping pipes and terminals). From adjacent Packagers it pulls any package; from other inventories it pulls only packages that do **not** match its own address filter. It checks buffer space by simulation, extracts one package, re-validates, and inserts it into the single-door package-only buffer; any unexpected remainder is refunded to the source inventory or dropped.

**Terminal dispatch flow:** every `DISPATCH_INTERVAL_TICKS`, a terminal takes the non-empty door slot, finds the nearest other terminal whose address filter matches the package and that the one-way flow allows, and launches one package (`copyWithCount(1)`), removing one from the slot only if the launch succeeds. Right-click with an empty hand opens `PneumaticTerminalScreen` (a brass frogport-style screen): editable address field in the header, one package-only door slot, player inventory, and a confirm button; the screen sends `PneumaticTerminalConfigurationPacket` on close to update the address filter, and the door is held open while the menu is open via `AnimatedContainerBehaviour`. Right-click with a Create Package Filter still sets the address filter from the filter's address component (blank becomes `"*"`); right-click with a package still inserts it into the buffer; shift-right-click extracts the door slot's stack to the player. Goggles show the address filter, buffered package count, and in-transit count.

Terminals save their journey lists in block entity NBT. Breaking a terminal discards its journey visuals and drops the in-flight packages and buffered packages at the block.

## Balance guidance

Tune in `PneumaticConstants.java`; keep `PneumaticMath` free of Minecraft types so the formulas stay unit-testable.

| Change | Expected effect |
|---|---|
| Raise `MAX_AIR_PER_PIPE` | Larger run capacity and higher speed ceiling density; more AIR can be stored per pipe. With defaults, fill time to full is still 2.5 s at 128 RPM because capacity and fill scale together. |
| Raise `MIN_AIR_PER_PIPE` | Harder to launch (more spin-up needed), raises the density where speed starts, and squeezes the speed ramp. |
| Raise `AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM` | Faster pressure recovery and higher sustained launch rate; shortens empty-to-full time below 2.5 s. |
| Lower `COMPRESSOR_FULL_RPM` | Full output at lower RPM (more forgiving). Raise it to demand faster kinetics. |
| Raise trip cost constants | Tighter pressure economy, longer recovery between launches, especially penalises short trips if the fixed 5 AIR cost rises. |
| Change `MIN_CARRIER_SPEED` / `MAX_CARRIER_SPEED` | Changes travel time; also breaks the clean `speed = density - 1` mapping unless the span stays 8. |
| Lower `DISPATCH_INTERVAL_TICKS` / `TRANSFER_INTERVAL_TICKS` | Higher launch/pull throughput per endpoint, at more frequent inventory/capability polling cost. |
| Raise `MAX_ROUTE_LENGTH` | Allows larger runs and longer routes, at higher scan/BFS cost per lookup. |
| Raise `COMPRESSOR_STRESS_IMPACT` | Compressor draws more stress at a given RPM. |

Whole-number friendliness is intentional: with density from 2 to 10 AIR/pipe mapping linearly to speed 1 to 9 blocks/s, every whole-number density yields a whole-number speed (`density - 1`), and trip cost is an integer. Builders can reason in blocks and "AIR per pipe" without decimals. Each trip moves one package (up to 9 item slots), so throughput in packages/s depends on the buffer and dispatch rate, not on how full each box is.

### Example build sizes (single full-speed compressor)

| Run length | Capacity | Fill rate | Trip cost per package (full run) | Min launch AIR | Notes |
|---:|---:|---:|---:|---:|---|
| 3 pipes | 30 AIR | 12 AIR/s (2.5 s) | 8 AIR | 6 AIR | Small test setup; 3-block trip travels at up to 9 blocks/s. |
| 10 pipes | 100 AIR | 40 AIR/s (2.5 s) | 15 AIR | 20 AIR | Reference build; 60 AIR is 6 AIR/pipe = 5 blocks/s. |
| 25 pipes | 250 AIR | 100 AIR/s (2.5 s) | 30 AIR | 50 AIR | Longer main line; refill cost per trip still scales linearly. |

Two 128 RPM compressors on a 10-pipe run give 80 AIR/s (5 AIR/pipe/s), so it fills in 1.25 s and can sustain ~5.3 package trips/s of air budget, subject to endpoint dispatch caps. Couple each compressor onto a terminal of the run (top, bottom, or a side other than its door and pipe), drive its through-shaft from either side face, and leave any adjacent air block; it draws stress according to `COMPRESSOR_STRESS_IMPACT`. The shaft is always horizontal: sideways it runs perpendicular to the cylinder, and for a vertical cylinder `shaft_x` picks X or Z (wrench the top or bottom to swap). Compressors on neighbouring terminals can share a single shaft. Compressors point their cylinders at terminals only; one pointed at a pipe adds nothing.

## Limitations and known caveats

- **Packages come from Create:** the pneumatic system moves only Create packages (`PackageItem`); terminals never create packages themselves. Produce packages with Create's Packager (`create:packager`). Each package holds up to 9 item slots.
- **Default `"*"` terminal pull rule:** a terminal with the default `"*"` filter matches every package, so its pull rule (only pull packages that do *not* match its own filter from normal inventories) means it will not pull addressed packages from ordinary chests/bins; it pulls only from adjacent Packagers. Give the terminal a specific address filter to pull non-matching packages from normal inventories, or source packages from Packagers.
- **Anchor-based pressure resets:** pressure is keyed by the lowest pipe position. Adding or removing a pipe can change the anchor (for example, extending a run in the negative-coordinate direction), causing the run to be read at a new anchor with 0 AIR. Old anchor entries are not pruned from the save.
- **One shared pool per run:** all branches and devices share the same AIR scalar; there is no per-branch pressure or pressure drop along the run; the run as a whole bleeds down to the pressure its compressors hold. Flow direction is per terminal (push/suck), not a property of the pipe.
- **Endpoints required:** terminals only send to another terminal whose address filter matches the package and that the flow allows. No compressor on either end means no dispatch, even with a pressurized run. Delivery drops packages at the destination if no inventory accepts them.
- **Routing limits:** complete run scans are capped at `MAX_NETWORK_PIPES` (4096); larger runs are rejected rather than half-scanned, so anchors and capacities stay consistent. BFS route searches are capped at `MAX_ROUTE_LENGTH` (256) explored cells and only traverse straight pipe segments along their axis; routes pick the nearest matching endpoint by hop count only, with ties following block iteration order. Routes are fixed at launch—topology changes after launch do not reroute a journey.
- **Package visual is a non-saved `PneumaticPackageEntity`:** it renders a half-scale Create package box centered in the tube, has no collision/pickup, and is never saved. The journey is authoritative; the visual can be discarded/respawned at any time without item duplication. Journeys pause while their current or destination chunk is unloaded. Breaking a sending terminal discards its journey visuals and always drops the authoritative payload once.
- **Gauge reading derives from constants and flow:** the gauge collects the terminals attached to its run's glass pipes, with where each attaches along the gauge's axis and its flow. Travel is forward when some terminal below the gauge may send to one above it (`Flow.allows`), back for the reverse, both when each holds, and none otherwise. The radio-dial pointer settles at `sign × carrierSpeed(density) / MAX_CARRIER_SPEED` (clamped to -1..1), so it stays centred with no travel, two-way travel, or below minimum pressure. The goggle status is empty for non-finite/zero density, below minimum under `MIN_AIR_PER_PIPE`, then splits the span from minimum to `MAX_AIR_PER_PIPE` into low/good/maximum—with defaults: low from 2 to <6, good from 6 to <8, maximum at least 8 AIR/pipe. It updates every 5 ticks and is a visual indicator, not a redstone source.
- **Headless vs rendered testing:** `bash scripts/run-gametests.sh` runs the NeoForge GameTest server and validates logic, pressure values, routes, and transfers. It does not cover client rendering (gauge pointer, pipe rims, package visuals) or visual particle/sound behavior; use `./gradlew runClient` for manual visual checks.
- **Fluid-pipe inheritance / straight-only tubes:** the pipe extends Create's `GlassFluidPipeBlock`, so it also transports Create fluids and connects to copper fluid pipes at its ends. Encasing into brass encased pipes is not implemented. There is only one pipe type; wrenching rotates it a quarter turn, and it cannot turn corners — plan runs as straight lines with terminals attached to tube cells or endpoints.
