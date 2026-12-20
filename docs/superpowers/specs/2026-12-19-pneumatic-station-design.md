# Pneumatic Station: design

## Goal

Add a Pneumatic Station: an inline section of a pressurized run. It takes out the packages whose
address matches its Package Filter and drops them through a door. Below the door can be a belt,
chute or other inventory, open air, or the start of another run.

## Blockstate

| Property | Values | Meaning |
| --- | --- | --- |
| `axis` | x, y, z | The run's direction. The station joins tube cells along this axis only, like the gauge. |
| `door` | 6 directions, never along `axis` | The side packages drop out of. |

- **Placement:**
  - The axis is chosen as for a pipe.
  - In a horizontal run the door starts facing down.
  - In a vertical run it starts on the horizontal side facing the player.
- **Wrench:**
  - Using it turns the door 90° around the axis, cycling through the four sides.
  - Sneak-wrenching picks the station up.

## Model

- **Body:** the gauge's bulky opaque brass pipe section, with rims on both ends.
- **Door:** on the `door` side, a small version of the terminal's door and texture. It swings open
  each time a package drops, using the same block event and animation as the terminal door.
- **Filter slot:** a Create filter slot (`FilteringBehaviour`) on a small plate tilted 45° across the edge of the body directly above the door, like the smart fluid pipe's, so it turns with the door. For a door in a side that is the top edge of that side; for a door facing up or down it is the door's own top edge as drawn (north for up, south for down).
- **Grid:** every part sits on whole pixels at 16 texels per block, and every face's UV matches its
  size.

## Filter

- The player sets the filter by clicking the slot with a Create Package Filter. The slot renders
  what is set, as on a funnel.
- A package matches when `PackageItem.matchAddress` accepts its address against the filter's
  address.
- With an empty filter the station takes nothing.

## Which packages stop

Runs are straight, so a package from a terminal passes, in order, every station between the
terminal and the far end of the run.

- **Stopping:** a package stops at the first station on its path that matches it and whose single
  slot is free. Otherwise it passes through, as through a gauge.
- **Pushing sender:** stations take packages even when no terminal lies beyond them.
- **Passive sender:** the package moves only towards a sucking terminal, so only stations on the
  way to that terminal can take it.
- **Destinations:** when picking a destination, routing considers a matching free station before
  the terminal beyond it.

## Dropping

A station holding a package tries these in order, every transfer interval:

1. **Another run.** A pressurized pipe running out from the door along the door's axis is the start
   of another run. The station sends the package into it as a passive terminal would: at that run's
   speed, to the first matching station or the first terminal there that the flow allows.
   - The station has no compressor of its own, so it is passive in that run, and the run needs a
     sucking terminal at its far end before a route opens.
2. **An inventory.** Belts, chutes, depots, funnels and other Create blocks are fed through
   `DirectBeltInputBehaviour` on the block beyond the door. Anything else is fed through its
   `IItemHandler` capability on the door side.
3. **Open air.** If the block beyond the door is air, the package drops as a Create `PackageEntity`
   just outside the door.

If none of these accepts the package, the station keeps it. A station holding a package clogs the run:
packages behind it are still sent, but queue in the pipe a block apart and wait short of the
station until it has dropped its package. A sender whose run is full up to its first pipe waits.

## Air pressure

A station counts as 2 pipes towards its run's size, so it changes target air, capacity and package
speed. The route's travel distance stays 1 block per cell. Like the gauge, it does not let a
terminal attach to it, and it does not count towards compressor supply.

## Recipe

Shaped crafting:

```
 T
PEP
 C
```

T = `create:electron_tube`, E = `create:weighted_ejector`,
P = `create_pneumatics:pressurized_fluid_pipe`, C = `create:chute`. There is one horizontal pattern
only, because the top and bottom slots are used.

## Goggles

The goggle tooltip shows:

- the filter address, or "none"
- whether the slot holds a package
- the door side

## Ponder

One short scene:

1. Click the filter slot with a Package Filter.
2. A matching package stops and drops onto a belt below, while another package passes through to
   the terminal.
3. A wrench turns the door.

## Tests (GameTest)

- A matching package stops; a non-matching package and a package to a station with an empty filter
  pass through to the terminal.
- A burst of matching packages all stop at the station, and a station holding a package blocks the run until it drops it.
- Drops go into a belt or depot, into a chest, and into air as a package entity.
- A package is sent on into a second run that has a sucking terminal, and is held when that run
  offers no route.
- A run with a station counts it as 2 pipes.
- A wrench cycles the door around the axis and never sets it along the axis.
- The recipe loads.

## Docs

- README: a block table row, behaviour notes, a test-coverage line and the recipe.
- `docs/pneumatic-system.md`: routing with stations and the 2-pipe weighting.
- Also: the lang file, the loot table, the creative tab and the item model.

**Door pipe:** a `door_pipe` block state is true while a pressurized pipe in front of the door lies along the door's axis. The blockstate then shows a brass collar on the door side, matching the end collars, in place of the doorway, and the renderer skips the door, so the pipe visibly joins the station.
