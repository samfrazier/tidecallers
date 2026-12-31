**The sea finally moves.** Twice a day the ocean creeps up the beach and slips back out again, and the moon decides how far it goes.

## Features

### Real tides
- The water level of the sea, and the rivers that meet it, rises and falls **two blocks** above and below normal sea level.
- **Two high tides and two low tides** every Minecraft day.
- **The moon sets the size.** Full and new moons bring big *spring tides*; quarter moons bring gentle *neap tides*.
- The incoming tide **creeps up the beach one block at a time**. At low tide the shallows drain and the sea floor near the shore is exposed. Seagrass and kelp there go out with the water and return with it.

### Tidal water
The water the tide brings in looks and behaves like normal water. You can swim in it, fish in it, float a boat on it, and fill a bucket from it. It just never flows, so it can't spill across your base or pour into caves, and it all leaves cleanly when the tide goes out.

### Tide Clock
Craft one like a regular clock, but with **4 copper ingots around a prismarine crystal**.

- **The dial** shows the water rising and falling inside a copper porthole.
- **Right-click** for an exact reading, for example: *Rising · +1.3 blocks · high tide in 1:20 · Full moon, spring tide*

## Commands
| Command | What it does |
|---|---|
| `/tide` | Shows the current tide, moon phase and time to the next high tide |
| `/tide force <-2..2>` | Operators: holds the tide at a level, for building or testing |
| `/tide release` | Operators: returns to the natural tide |

## Good to know
- **Install on both the client and the server.** Requires **Fabric API**.
- Tides move **large connected bodies of water at sea level** in the Overworld: oceans, rivers and big lakes. Swamps stay still.
- **Your blocks are safe.** The tide never breaks or replaces a block. It does fill empty space, so a low room with an open doorway floods at high tide. Close the door or wall it off to keep it dry.
- **Pools, moats and farms stay full.** Enclosed water with a surface under 512 blocks is left alone. Open it to the sea and it rises and falls with the tide.
- High tide can wash up to 8 blocks onto low riverbanks, and across whole beaches.
- Only blocks within two blocks of sea level are touched, a few chunks at a time, so it's light on performance.

## Known limitations
- Slabs and stairs placed in tidal water don't become waterlogged.
- Shallow bays and rivers can empty completely at a spring low tide.
- Water keeps its normal level where a swamp meets the sea, so you may see a step there.
- Coral, sea pickles and other waterlogged blocks near the surface may keep their water at low tide.
- At low tide, ocean water next to the drained shallows can occasionally flow in if a nearby block is changed.
- The Tide Clock's dial doesn't reflect `/tide force`; right-click it for the true reading.

## How it was made
The idea and design decisions are mine. The code, icon and item art were made with AI (Claude).
