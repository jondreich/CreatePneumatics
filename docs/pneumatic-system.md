# Pneumatic System Design and Balance

This document describes how the Create Pneumatics package-transport system works under the hood and how to tune it. Player-facing usage and recipes are in the [README](../README.md). All tunables live in `com.jondreich.createpneumatics.pneumatic.PneumaticConstants`; the pure formulas live in `PneumaticMath`.

## Core model

A connected run of straight brass pipes is a **run** (a network). Each run has exactly one scalar `AIR` value stored in the level's `SavedData`. There are no per-pipe pressure counters and no fluid-style simulation inside the pipes.

Pipes attach to devices by adjacency: compressors, funnels, terminals, and gauges are not part of the pipe graph, they simply clamp onto any adjacent pipe cell and look up that pipe's run. Pipe segments are a single straight brass glass block and only join other segments along their `AXIS` (there are no corner turns or side branches). Only Create packages (`PackageItem`) can enter the pneumatic system.

### Constants and formulas

| Constant | Value | Meaning |
|---|---:|---|
| `MAX_AIR_PER_PIPE` | 10 | Run capacity = `10 × pipeCount` AIR; also the density for maximum speed. |
| `MIN_AIR_PER_PIPE` | 2 | Minimum density (AIR per pipe) to launch; below this speed is 0. |
| `COMPRESSOR_FULL_RPM` | 128 | RPM treated as 100% compressor output. |
| `AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM` | 4 | Fill rate per pipe at full output, scaled by run length. |
| `AIR_COST_PER_CARRIER` | 5 | Fixed launch cost per package journey. |
| `AIR_COST_PER_BLOCK_TRAVELED` | 1 | Additional launch cost per pipe block in the route. |
| `MIN_CARRIER_SPEED` | 1 | Package speed in blocks/s at exactly 2 AIR/pipe. |
| `MAX_CARRIER_SPEED` | 9 | Package speed in blocks/s at 10 AIR/pipe. |
| `MAX_ROUTE_LENGTH` | 256 | Cap on pipe cells scanned/routed (scanner and BFS safety valve). |
| `DISPATCH_INTERVAL_TICKS` | 10 | Terminal dispatch interval (at most one package per 0.5 s per terminal). |
| `TRANSFER_INTERVAL_TICKS` | 10 | Terminal pull interval and funnel extraction interval (at most one package per 0.5 s per endpoint). |
| `PRESSURE_UPDATE_INTERVAL_TICKS` | 1 | Documented pressure update cadence; the compressor adds AIR every tick. |
| `TERMINAL_SLOTS` | 9 | Size of a terminal's package-only buffer. |
| `FUNNEL_FILTER_SLOTS` | 3 | Reserved constant; the funnel currently uses Create's `FilteringBehaviour` filter slot. |
| `COMPRESSOR_STRESS_IMPACT` | 8 | Create stress impact (SU per RPM) applied through `ModBlockEntities`. |

With `p = pipeCount`:

- **Capacity:** `capacity = MAX_AIR_PER_PIPE × p = 10p` AIR. Stored air is clamped to `[0, capacity]`.
- **Density:** `density = air / p` AIR per pipe. This is the quantity that controls thresholds and speed.
- **Compressor power fraction:** `f = min(1, |rpm| / 128)`, and 0 when stopped. Faster than 128 RPM is clamped to 100%.
- **Fill rate:** `fillPerSecond = 4 × p × f` AIR/s for one compressor. Multiple compressors on the same run simply each add their own contribution, so a run with several compressors fills at the sum of their rates. Each tick a compressor adds `fillPerSecond / 20` AIR.
- **Fill time from empty to full:** `10p / (4p × f) = 2.5 / f` seconds. With one full-speed compressor this is always 2.5 s, regardless of run length, because capacity and fill rate both scale with pipe count.
- **Package speed:** 0 if `density < 2`; otherwise `1 + 8 × clamp((density - 2) / 8, 0, 1)` blocks/s. Between 2 and 10 AIR/pipe this reduces to `speed = density - 1` blocks/s. One block of travel takes `20 / speed` ticks.
- **Trip cost:** `tripCost(routeBlocks) = 5 + routeBlocks` AIR. `canAffordTrip` requires both `density >= 2` and `air >= tripCost`; the cost is charged at launch (remaining air is clamped at 0). Speed is computed from the air *before* the cost is deducted. Each trip moves one Create package (up to 9 item slots of contents).

### Worked example: 10-pipe run

- Capacity: `10 × 10 = 100 AIR`.
- One 128 RPM compressor: `4 × 10 × 1 = 40 AIR/s`; empty-to-full takes `100 / 40 = 2.5 s`. At 64 RPM it is 20 AIR/s and 5 s; at 32 RPM it is 10 AIR/s and 10 s.
- A 10-block package trip costs `5 + 10 = 15 AIR`. At full density the launch leaves 85 AIR and takes `10 / 9 ≈ 1.11 s` at 9 blocks/s; the compressor refills the 15 AIR in `15 / 40 = 0.375 s`.
- Steady-state air budget at 40 AIR/s supports `40 / 15 ≈ 2.67` package trips/s over that route. A single terminal or extracting funnel is capped at one launch per 10 ticks (2/s) by its interval.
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

1. Seed the queue with every pipe cell adjacent to the source device (machines clamp onto any side of a tube; the route excludes device blocks).
2. For each pipe cell, inspect all adjacent non-pipe blocks (excluding the source device, since machines clamp onto any side of a tube cell) and test them with `destinationTest`.
3. Expand through straight pipe segments only when both segments share the travel axis; unloaded positions are skipped.
4. Reconstruct the pipe path from source-adjacent pipe to destination-adjacent pipe; `route.blocks()` is the number of pipe cells.

Because it is BFS, the first match is the nearest endpoint by pipe hops. The search is capped at `MAX_ROUTE_LENGTH` explored cells.

Endpoint selection differs by sender:

- **Pneumatic Funnel (EXTRACT mode)** sends packages only to the nearest `PneumaticTerminal` whose address filter matches the package or to any other `PneumaticFunnel` in INSERT mode. An insert-mode funnel's own filter is checked on arrival (a rejected package drops at the funnel).
- **Pneumatic Terminal** sends only to the nearest other `PneumaticTerminal` whose address filter matches the package (`PackageItem.matchAddress`). A default `"*"` filter matches every package.

A funnel in EXTRACT mode does not pull packages if no matching endpoint route exists. Insert-mode funnels and terminals with no matching other terminal do not launch anything. Terminals and funnels move Create packages only; they never create packages themselves.

### Launching and in-flight journeys

`PneumaticTransport.launch` checks that the route starts on a pipe, that the payload is a Create `PackageItem`, that the routed run (resolved from the route's first pipe, not merely any adjacent pipe) can afford the trip (density and total AIR), and computes the speed from current density. It then deducts the trip cost and creates a `Journey` containing the pipe path, destination, payload copy, speed, and block progress. Terminals and extracting funnels launch packages one at a time (`copyWithCount(1)`).

- The `Journey` is owned and ticked by the **sending block entity** (`PneumaticFunnelBlockEntity` or `PneumaticTerminalBlockEntity`) and saved in that block entity's NBT, so in-flight payloads survive chunk unloads/restarts.
- The visible package is a Create `PackageEntity` spawned once at launch from the payload copy, no-gravity, invulnerable, with zero motion. Each tick `progressBlocks += speed / 20`; its position linearly interpolates between pipe-cell centers and finally toward the destination block center. It is discarded on arrival and **never respawned** if missing.
- The payload is a Create `PackageItem` stack. The journey stores a copy and the visual `PackageEntity` also holds the box for rendering; only one copy is ever delivered or dropped. A package carries up to 9 item slots of contents.
- The journey is authoritative. If the visual disappears while its chunk is loaded (picked up, killed, or otherwise removed), the journey aborts without delivering and clears its payload to prevent duplication.
- Journeys pause while the visual package's current chunk or the destination chunk is unloaded: progress does not advance, no visual is spawned, and nothing is delivered into an unloaded destination.
- Loaded journey NBT is validated: payload must be a non-empty package, speed must be finite and positive, progress must be finite and non-negative, and the visual package UUID (`CarrierUuid`) must be present; otherwise the journey is dropped. The carrier entity id is transient and re-resolved by UUID after a reload.

### Delivery

On arrival the transport calls, in order:

1. `CarrierReceiver.receiveCarrier(payload)` if the destination block entity implements it (terminal, insert-mode funnel).
2. Otherwise (or if the receiver returns `false`), the destination's `Capabilities.ItemHandler.BLOCK` capability via `ItemHandlerHelper.insertItemStacked`.
3. Any remainder is dropped at the destination block center: a Create `PackageEntity` for a package payload (or an `ItemEntity` for a non-package fallback).

Receiver details:

- **Terminal:** arrivals are not inserted into its own buffer. It tries adjacent item handlers on every side except its pipe-facing side (skipping pipes, funnels, and terminals), trying **Packagers first**—inserting a package into a Packager's item handler unwraps the box into the Packager's facing inventory—then other adjacent inventories. Each handler is tested with an all-or-nothing simulation. If nothing accepts the package, it is dropped as a Create `PackageEntity` at the terminal; the receiver returns `true` so the transport does not drop it twice.
- **Funnel (INSERT):** requires INSERT mode, passes its Create filter test (item filter or Package Filter address matching), and has an item handler behind the opposite face (a Packager here unwraps the box into its facing inventory). It simulates insertion first and accepts only if the *whole* package fits (all-or-nothing), because the `CarrierReceiver` contract cannot report partial acceptance safely. Rejection falls through to the transport, which drops the package at the funnel.

**Funnel EXTRACT flow:** every `TRANSFER_INTERVAL_TICKS`, an extracting funnel looks at its opposite-side inventory/Packager, finds the nearest matching endpoint route, checks `canLaunch` *before* extracting, scans slots for a Create package matching its filter, extracts one package, and launches it. If launch unexpectedly fails after extraction, the extracted package is returned to the inventory (or dropped if it no longer fits). Filtering applies both when pulling and when receiving. Insert mode inserts arriving packages into the inventory/Packager behind it.

**Terminal pull flow:** every `TRANSFER_INTERVAL_TICKS`, a terminal scans adjacent inventories on sides other than its pipe-facing face (skipping pipes, funnels, and terminals). From adjacent Packagers it pulls any package; from other inventories it pulls only packages that do **not** match its own address filter. It checks buffer space by simulation, extracts one package, re-validates, and inserts it into the 9-slot package-only buffer; any unexpected remainder is refunded to the source inventory or dropped.

**Terminal dispatch flow:** every `DISPATCH_INTERVAL_TICKS`, a terminal takes the first non-empty buffer slot, finds the nearest other terminal whose address filter matches the package, and launches one package (`copyWithCount(1)`), removing one from the slot only if the launch succeeds. Right-click with a Create Package Filter sets the terminal's address filter from the filter's address component (blank becomes `"*"`); right-click with a package inserts it into the buffer; empty-hand right-click or shift-right-click extracts the first non-empty buffered stack to the player. Goggles show the address filter, buffered package count, and in-transit count.

Both terminals and funnels save their journey lists in block entity NBT. Breaking either block discards its journeys' visuals and drops the in-flight packages (and, for a terminal, its buffered packages) at the block.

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

Two 128 RPM compressors on a 10-pipe run give 80 AIR/s (5 AIR/pipe/s), so it fills in 1.25 s and can sustain ~5.3 package trips/s of air budget, subject to endpoint dispatch caps. Place each compressor with a pipe on its `facing` face, kinetic input on its back face, and any adjacent air block; it draws stress according to `COMPRESSOR_STRESS_IMPACT`.

## Limitations and known caveats

- **Packages come from Create:** the pneumatic system moves and filters only Create packages (`PackageItem`); terminals and funnels never create packages themselves. Produce packages with Create's Packager (`create:packager`). Each package holds up to 9 item slots.
- **Default `"*"` terminal pull rule:** a terminal with the default `"*"` filter matches every package, so its pull rule (only pull packages that do *not* match its own filter from normal inventories) means it will not pull addressed packages from ordinary chests/bins; it pulls only from adjacent Packagers. Give the terminal a specific address filter to pull non-matching packages from normal inventories, or source packages from Packagers.
- **Anchor-based pressure resets:** pressure is keyed by the lowest pipe position. Adding or removing a pipe can change the anchor (for example, extending a run in the negative-coordinate direction), causing the run to be read at a new anchor with 0 AIR. Old anchor entries are not pruned from the save.
- **One shared pool per run:** all branches and devices share the same AIR scalar; there is no per-branch pressure, flow direction, leakage, or pressure drop along the run.
- **Endpoints required:** funnels only send to an address-matching terminal or an insert-mode funnel; terminals only send to another terminal whose address filter matches the package. No matching endpoint means no extraction/dispatch. Delivery drops packages at the destination if no inventory accepts them.
- **Routing limits:** complete run scans are capped at `MAX_NETWORK_PIPES` (4096); larger runs are rejected rather than half-scanned, so anchors and capacities stay consistent. BFS route searches are capped at `MAX_ROUTE_LENGTH` (256) explored cells and only traverse straight pipe segments along their axis; routes pick the nearest matching endpoint by hop count only, with ties following block iteration order. Routes are fixed at launch—topology changes after launch do not reroute a journey.
- **Package visual is a Create `PackageEntity`:** it is a real Create package entity animated by the journey; the journey is authoritative for progress/delivery and if the visual disappears while loaded (picked up, killed, or removed), the journey aborts without delivering. Journeys pause while their current or destination chunk is unloaded. Breaking a sending terminal/funnel calls `Journey.discard(ServerLevel)`, which resolves the visual by id or UUID; the journey payload is dropped only when the visual was actually discarded. If the visual is in an unloaded chunk it still owns the package box, so no second copy is dropped.
- **Gauge power thresholds derive from constants:** `power` is 0 for non-finite/zero density, 1 below `MIN_AIR_PER_PIPE`, then splits the remaining span from minimum to `MAX_AIR_PER_PIPE` into low/high segments—with defaults: 0 empty, 1 below 2, 2 from 2 to <6, 3 from 6 to <8, 4 at least 8 AIR/pipe. It updates every 5 ticks and is a visual indicator, not a redstone source.
- **Headless vs rendered testing:** `bash scripts/run-gametests.sh` runs the NeoForge GameTest server and validates logic, pressure values, routes, and transfers. It does not cover client rendering (gauge needle, pipe rims, package visuals) or visual particle/sound behavior; use `./gradlew runClient` for manual visual checks.
- **Fluid-pipe inheritance / straight-only tubes:** the pipe extends Create's `GlassFluidPipeBlock`, so it also transports Create fluids and connects to copper fluid pipes at its ends. Encasing into brass encased pipes is not implemented. There is only one pipe type; wrenching rotates it a quarter turn, and it cannot turn corners — plan runs as straight lines with machines clamped onto tube cells or endpoints.
