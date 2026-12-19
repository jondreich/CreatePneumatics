# Pneumatic System Design and Balance

This document describes how the Create Pneumatics item-transport system works under the hood and how to tune it. Player-facing usage and recipes are in the [README](../README.md). All tunables live in `com.jondreich.createpneumatics.pneumatic.PneumaticConstants`; the pure formulas live in `PneumaticMath`.

## Core model

A connected group of brass or glass pipes is a **run** (a network). Each run has exactly one scalar `AIR` value stored in the level's `SavedData`. There are no per-pipe pressure counters and no fluid-style simulation inside the pipes.

Pipes attach to devices by adjacency: compressors, funnels, terminals, and gauges are not part of the pipe graph, they simply touch a pipe cell and look up that pipe's run. Pipes connect according to their blockstate: brass pipes use Create `PipeBlock` face connections, glass pipes connect along their `AXIS`.

### Constants and formulas

| Constant | Value | Meaning |
|---|---:|---|
| `MAX_AIR_PER_PIPE` | 10 | Run capacity = `10 × pipeCount` AIR; also the density for maximum speed. |
| `MIN_AIR_PER_PIPE` | 2 | Minimum density (AIR per pipe) to launch; below this speed is 0. |
| `COMPRESSOR_FULL_RPM` | 128 | RPM treated as 100% compressor output. |
| `AIR_PER_PIPE_PER_SECOND_AT_FULL_RPM` | 4 | Fill rate per pipe at full output, scaled by run length. |
| `AIR_COST_PER_CARRIER` | 5 | Fixed launch cost per carrier. |
| `AIR_COST_PER_BLOCK_TRAVELED` | 1 | Additional launch cost per pipe block in the route. |
| `MIN_CARRIER_SPEED` | 1 | Speed in blocks/s at exactly 2 AIR/pipe. |
| `MAX_CARRIER_SPEED` | 9 | Speed in blocks/s at 10 AIR/pipe. |
| `MAX_ROUTE_LENGTH` | 256 | Cap on pipe cells scanned/routed (scanner and BFS safety valve). |
| `DISPATCH_INTERVAL_TICKS` | 10 | Terminal dispatch interval (at most one launch per 0.5 s per terminal). |
| `TRANSFER_INTERVAL_TICKS` | 10 | Funnel extraction interval (at most one matching stack per 0.5 s per extracting funnel). |
| `PRESSURE_UPDATE_INTERVAL_TICKS` | 1 | Documented pressure update cadence; the compressor adds AIR every tick. |
| `TERMINAL_SLOTS` | 9 | Size of a terminal's item buffer. |
| `FUNNEL_FILTER_SLOTS` | 3 | Reserved constant; the funnel currently uses Create's `FilteringBehaviour` filter slot. |
| `COMPRESSOR_STRESS_IMPACT` | 8 | Create stress impact (SU per RPM) applied through `ModBlockEntities`. |

With `p = pipeCount`:

- **Capacity:** `capacity = MAX_AIR_PER_PIPE × p = 10p` AIR. Stored air is clamped to `[0, capacity]`.
- **Density:** `density = air / p` AIR per pipe. This is the quantity that controls thresholds and speed.
- **Compressor power fraction:** `f = min(1, |rpm| / 128)`, and 0 when stopped. Faster than 128 RPM is clamped to 100%.
- **Fill rate:** `fillPerSecond = 4 × p × f` AIR/s for one compressor. Multiple compressors on the same run simply each add their own contribution, so a run with several compressors fills at the sum of their rates. Each tick a compressor adds `fillPerSecond / 20` AIR.
- **Fill time from empty to full:** `10p / (4p × f) = 2.5 / f` seconds. With one full-speed compressor this is always 2.5 s, regardless of run length, because capacity and fill rate both scale with pipe count.
- **Carrier speed:** 0 if `density < 2`; otherwise `1 + 8 × clamp((density - 2) / 8, 0, 1)` blocks/s. Between 2 and 10 AIR/pipe this reduces to `speed = density - 1` blocks/s. One block of travel takes `20 / speed` ticks.
- **Trip cost:** `tripCost(routeBlocks) = 5 + routeBlocks` AIR. `canAffordTrip` requires both `density >= 2` and `air >= tripCost`; the cost is charged at launch (remaining air is clamped at 0). Speed is computed from the air *before* the cost is deducted.

### Worked example: 10-pipe run

- Capacity: `10 × 10 = 100 AIR`.
- One 128 RPM compressor: `4 × 10 × 1 = 40 AIR/s`; empty-to-full takes `100 / 40 = 2.5 s`. At 64 RPM it is 20 AIR/s and 5 s; at 32 RPM it is 10 AIR/s and 10 s.
- A 10-block trip costs `5 + 10 = 15 AIR`. At full density the launch leaves 85 AIR and takes `10 / 9 ≈ 1.11 s` at 9 blocks/s; the compressor refills the 15 AIR in `15 / 40 = 0.375 s`.
- Steady-state air budget at 40 AIR/s supports `40 / 15 ≈ 2.67` trips/s over that route. A single terminal or extracting funnel is capped at one launch per 10 ticks (2/s) by its dispatch interval.
- Minimum runnable state: 20 AIR (2 AIR/pipe), giving 1 block/s.

### State storage and topology cache

- `PneumaticNetworkData` is a per-level `SavedData` saved under `create_pneumatics_pneumatic_networks`. It stores `Map<BlockPos, Double> airByAnchor`.
- The key is the run's **canonical anchor**: after scanning the run, pipe positions are sorted by `BlockPos::asLong` and the lowest is the anchor. All devices touching that run read and write the same scalar.
- `PneumaticNetwork.scan` does a flood fill from a pipe through matching pipe connections, capped at `MAX_ROUTE_LENGTH` cells, and returns the pipe list plus anchor. `PneumaticNetworkData` also keeps a transient in-memory `pipePos -> Network` cache cleared whenever `level.getGameTime()` changes, so topology is only rescanned once per tick per connected run.
- `setAir` clamps to the run's current capacity and marks the `SavedData` dirty only when the value changes by more than `1e-9`.

## How items move

### Routing

`PneumaticNetwork.findRoute(level, sourceDevice, destinationTest)` performs a breadth-first search:

1. Seed the queue with every pipe adjacent to the source device (the route excludes device blocks).
2. For each pipe cell, check adjacent non-pipe blocks (excluding the source device) against `destinationTest`.
3. Expand through pipe connections only when both pipe states connect toward each other.
4. Reconstruct the pipe path from source-adjacent pipe to destination-adjacent pipe; `route.blocks()` is the number of pipe cells.

Because it is BFS, the first match is the nearest endpoint by pipe hops. The search is capped at `MAX_ROUTE_LENGTH` explored cells.

Endpoint selection differs by sender:

- **Pneumatic Funnel (EXTRACT mode)** sends to the nearest `PneumaticTerminal` or to any other `PneumaticFunnel` in INSERT mode.
- **Pneumatic Terminal** sends only to the nearest other `PneumaticTerminal`.

A funnel in EXTRACT mode does not pull items if no matching endpoint route exists. Insert-mode funnels and terminals with no other terminal do not launch anything.

### Launching and in-flight journeys

`PneumaticTransport.launch` checks that the source touches a pipe, that the run can afford the trip (density and total AIR), and computes the speed from current density. It then deducts the trip cost and creates a `Journey` containing the pipe path, destination, payload copy, speed, and block progress.

- The `Journey` is owned and ticked by the **sending block entity** (`PneumaticFunnelBlockEntity` or `PneumaticTerminalBlockEntity`) and saved in that block entity's NBT, so in-flight payloads survive chunk unloads/restarts.
- The visible carrier is a vanilla `ItemEntity` holding one `PneumaticCarrier` item. It is spawned no-gravity, invulnerable, with unlimited lifetime and pickup disabled. Each tick `progressBlocks += speed / 20`; its position linearly interpolates between pipe-cell centers and finally toward the destination block center. The entity is re-created if missing and discarded on arrival.
- The payload itself is never stored in the visual entity; it lives in the journey data.

### Delivery

On arrival the transport calls, in order:

1. `CarrierReceiver.receiveCarrier(payload)` if the destination block entity implements it (terminal, insert-mode funnel).
2. Otherwise (or if the receiver returns `false`), the destination's `Capabilities.ItemHandler.BLOCK` capability via `ItemHandlerHelper.insertItemStacked`.
3. Any remainder is dropped as an `ItemEntity` at the destination block center.

Receiver details:

- **Terminal:** inserts into its 9-slot inventory stacked; if nothing fits it returns `false` so the transport drops the payload; on partial fit it inserts what fits, drops the remainder, and returns `true`.
- **Funnel (INSERT):** requires INSERT mode, passes the filter test, and has an item handler behind it. It simulates insertion first and accepts only if the *whole* payload fits (all-or-nothing), because the `CarrierReceiver` contract cannot report partial acceptance safely. Rejection falls through to the transport, which drops the payload at the funnel.

**Funnel EXTRACT flow:** every `TRANSFER_INTERVAL_TICKS`, an extracting funnel looks at its opposite-side inventory, finds the nearest endpoint route, checks `canLaunch` *before* extracting, then scans slots for a stack matching its filter, extracts up to the stack's max size, and launches it. If launch unexpectedly fails after extraction, the extracted stack is returned to the inventory (or dropped if it no longer fits). Filtering applies both when pulling and when receiving.

**Terminal flow:** every `DISPATCH_INTERVAL_TICKS`, a terminal takes the first non-empty buffer slot, finds the nearest other terminal, launches the stack, and clears the slot if the launch succeeds. Right-click interaction inserts items into the buffer; empty-hand right-click or shift-right-click extracts the first non-empty buffered stack to the player.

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
| Lower `DISPATCH_INTERVAL_TICKS` / `TRANSFER_INTERVAL_TICKS` | Higher launch throughput per endpoint, at more frequent inventory/capability polling cost. |
| Raise `MAX_ROUTE_LENGTH` | Allows larger runs and longer routes, at higher scan/BFS cost per lookup. |
| Raise `COMPRESSOR_STRESS_IMPACT` | Compressor draws more stress at a given RPM. |

Whole-number friendliness is intentional: with density from 2 to 10 AIR/pipe mapping linearly to speed 1 to 9 blocks/s, every whole-number density yields a whole-number speed (`density - 1`), and trip cost is an integer. Builders can reason in blocks and "AIR per pipe" without decimals.

### Example build sizes (single full-speed compressor)

| Run length | Capacity | Fill rate | Trip cost (full run) | Min launch AIR | Notes |
|---:|---:|---:|---:|---:|---|
| 3 pipes | 30 AIR | 12 AIR/s (2.5 s) | 8 AIR | 6 AIR | Small test setup; 3-block trip travels at up to 9 blocks/s. |
| 10 pipes | 100 AIR | 40 AIR/s (2.5 s) | 15 AIR | 20 AIR | Reference build; 60 AIR is 6 AIR/pipe = 5 blocks/s. |
| 25 pipes | 250 AIR | 100 AIR/s (2.5 s) | 30 AIR | 50 AIR | Longer main line; refill cost per trip still scales linearly. |

Two 128 RPM compressors on a 10-pipe run give 80 AIR/s (5 AIR/pipe/s), so it fills in 1.25 s and can sustain ~5.3 trips/s of air budget, subject to endpoint dispatch caps. Place each compressor with a pipe on its `facing` face, kinetic input on its back face, and any adjacent air block; it draws stress according to `COMPRESSOR_STRESS_IMPACT`.

## Limitations and known caveats

- **Anchor-based pressure resets:** pressure is keyed by the lowest pipe position. Adding or removing a pipe can change the anchor (for example, extending a run in the negative-coordinate direction), causing the run to be read at a new anchor with 0 AIR. Old anchor entries are not pruned from the save.
- **One shared pool per run:** all branches and devices share the same AIR scalar; there is no per-branch pressure, flow direction, leakage, or pressure drop along the run.
- **Endpoints required:** funnels only send to a terminal or insert-mode funnel; terminals only send to another terminal. No endpoint means no extraction/dispatch. Delivery drops leftovers at the destination if no inventory accepts them.
- **Routing limits:** BFS routes are capped at 256 pipe cells and choose the nearest endpoint by hop count only; ties follow block iteration order. Routes are fixed at launch time—topology changes after launch do not reroute a journey.
- **Carrier visual is an `ItemEntity`:** it is a moving vanilla item entity with a `PneumaticCarrier` item stack, not a custom entity or rendered model. Payloads ride in the sending block entity's saved journey list; breaking the sender removes its journeys and their tracking.
- **Headless vs rendered testing:** `bash scripts/run-gametests.sh` runs the NeoForge GameTest server and validates logic, pressure values, routes, and item transfers. It does not cover client rendering (needle, pipe rims, carrier animation) or visual particle/sound behavior; use `./gradlew runClient` for manual visual checks.
- **Gauge assets/recipe:** the Pneumatic Gauge is registered with a `power` 0-4 blockstate property updated every 5 ticks, but currently has no crafting recipe and no dedicated blockstate/model resource files in this branch. It is not a redstone signal source.
- **Fluid-pipe inheritance:** the brass and glass pipes extend Create's `FluidPipeBlock`/`GlassFluidPipeBlock`, so they also transport Create fluids and connect to copper fluid pipes. Encasing into brass encased pipes is not implemented. Wrenching converts only straight pipes to/from glass; for non-straight pipes the wrench picks the axis closest to the click.
