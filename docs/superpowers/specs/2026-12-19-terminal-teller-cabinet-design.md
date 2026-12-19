# Pneumatic Terminal: teller cabinet design

## Goal

Replace the plain brass cube with an upright brass "teller cabinet": a cabinet with a door that
opens when packages come and go. The pipe can attach to any face except the door. Create Packagers
pair with the terminal visibly and correctly.

## Blockstate

| Property | Values | Meaning |
| --- | --- | --- |
| `facing` | 6 directions (existing) | Face the pipe attaches to. Unchanged meaning, so routing and dispatch code keep working. |
| `front` | north, east, south, west | Door side. The cabinet never tips over; only `front` turns it. |
| `port_<dir>` | true/false for each of the 6 directions | A Packager next to that face has its hatch pointing at the terminal. |

- `front` never equals `facing`.
- The default state is `facing=north` and `front=south`, with every port off.
- The blockstate is multipart:
  - the cabinet body, rotated by `front`
  - a pipe collar on the `facing` face (6 variants)
  - a Packager port on each face whose flag is true (6 variants)

## Model

All parts keep the 16 texels per block scale.

- **Body**, authored for `front=south`:
  - a brass base plate
  - cabinet walls inset to 2..14
  - a roof with a front overhang
  - a framed doorway with a dark interior
  - a paper address tag on the roof edge
- **Door:** not baked into the block model; the block-entity renderer draws it. The item model includes it.
- **Pipe collar:** a flanged sleeve sized around the 8×8 pipe tube.
  - On a horizontal face it sits between the block face and the wall.
  - On top it sits on the roof.
  - On the bottom it sits under the base plate.
- **Packager port:** a recessed brass frame with a dark opening, sized to the Packager's hatch and tray.

New textures:
- `pneumatic_terminal_door`: the door panel and the paper tag.
- `pneumatic_terminal_interior`: the dark interior.

The old `front` and `port` textures are removed.

## Placement and wrench

- **Pipe face:** chosen as today: the pipe you clicked, otherwise any adjacent pipe, otherwise toward the player horizontally.
- **Door side:**
  - The door faces the player.
  - If that is the pipe's face, it moves clockwise to the next free horizontal side.
  - If the pipe is vertical, every horizontal side is free.
- **Ports:** computed at placement and kept up to date in `updateShape`.
- **Wrench:**
  - Right-click: turns the door clockwise to the next horizontal side that isn't the pipe's face.
  - Shift-right-click: picks the terminal up, as with any wrenchable block.
  - Right-clicking with the wrench never takes a package out.
- **Rotate and mirror:** remap `facing`, `front` and the six port flags.

## Animated door

- **Server side:** the block entity fires a block event when:
  - a package launches
  - a delivery arrives
  - a player inserts or extracts a package by hand
- **Forwarding:** the block forwards block events to the block entity.
- **Client side:** the event starts a 20-tick cycle: swing open for 5 ticks, hold, then close over the last 6.
  - Nothing is saved or synced beyond the event.
- **Rendering:** `PneumaticTerminalRenderer`, a block-entity renderer, draws the door partial model.
  - It is hinged on the door's left edge, seen from the front, and swings outward about 100°.
  - It is rotated to match `front`.
  - The door is not drawn while a Packager port is on the front face.

## Packager pairing

- **Sideless lookups:** the terminal's item handler capability returns nothing when the side is null.
  - Create's Packager placement checks neighbours with a null side, so a Packager no longer picks the terminal as its inventory.
  - Between a chest and a terminal, the Packager points away from the chest, with its hatch at the terminal.
  - Lookups with a side (funnels, chutes, terminal pull and delivery) are unchanged.
- **Port flag:** `port_<dir>` is true when the neighbour is a `PackagerBlock` (Packager or Re-Packager) whose `FACING` points at the terminal.
- **Exchange:** the terminal still pulls from and delivers to any adjacent Packager, whichever way it faces.

## Existing worlds

Old terminals load with `front=south` and the ports off.
- A terminal whose pipe is on its south face shows its door and collar on the same face until it is wrenched once.
- Ports appear after the next neighbour update.

## Tests (GameTest)

- **Door side on placement:**
  - away from the pipe for each horizontal pipe side
  - toward the player for a vertical pipe
- **Wrench:** turns `front`, skips `facing`, and doesn't take a package out.
- **Packager placement:** a Packager placed between a chest and a terminal points its hatch at the terminal, and the matching port flag turns on. Removing the Packager turns it off.
- **Capability:** none without a side; returned with a side.
- **Regressions:** the existing delivery and pull tests still pass.

## Docs

Update the terminal Ponder scene (layout and Packager orientation), the README and
`docs/pneumatic-system.md`.
