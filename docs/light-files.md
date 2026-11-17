# Light files

A resource pack, or a mod's own assets, can give blocks, items and entities coloured lights without a line of Java.
With Luminel's own renderer a block's light stands in for its game light, so a soul lantern's pool turns cyan instead
of warm white. Listed entities, those holding a listed item and listed items on the ground carry their light with them.
Light levels and mob spawning stay as they are.

Luminel lists nothing itself. Its jar carries a resource pack, "Luminel: coloured vanilla lights", for vanilla's
glowing blocks, items and mobs, off until you turn it on under Resource Packs.

![Vanilla's glowing blocks lighting a white floor at night](images/block-lights.jpg)
*The built-in pack on: a torch, soul lanterns, glowstone, a sea lantern, an end rod, froglights, amethyst and others.*

## The file

Put any number of files in `assets/<namespace>/luminel/lights/<name>.json`, each with any of three lists:

```json
{
  "format_version": 1,
  "luminel:item_lights": {
    "minecraft:soul_torch": { "when": { "in_water": false }, "light_color": "#5CE5FF" },
    "#c:torches": { "light_color": "#FFB866" }
  },
  "luminel:entity_lights": {
    "minecraft:glow_squid": { "light_color": "#4FE3C1", "reach": 8 },
    "*": { "when": { "on_fire": true }, "light_color": "#FF9838", "reach": 12 }
  },
  "luminel:block_lights": {
    "minecraft:soul_lantern": { "light_color": "#5CE5FF" },
    "minecraft:wall_torch": { "light_color": "#FFB866", "at": [0.5, 0.92, 0.77], "rotate_by": "facing" },
    "minecraft:end_rod": { "light_color": "#F2E6FF", "at": [0.5, 0.5, 0.1], "to": [0.5, 0.5, 0.9],
                           "rotate_by": "facing" },
    "mymod:neon_lamp": [
      { "when": { "lit": true, "color": ["red", "pink"] }, "light_color": "#FF3B6B", "reach": 10 },
      { "when": { "lit": true }, "light_color": [120, 200, 255] }
    ]
  }
}
```

Each key is an id, or a tag after `#`; without a namespace it is the game's own (`torch` is `minecraft:torch`). Its
value is one light, or a list of lights of which the first that holds is taken; an empty list gives no light.

## Blocks

| Key | Meaning | Default |
| --- | --- | --- |
| `light_color` | `"#RRGGBB"`, or `[red, green, blue]` from 0 to 255. Required. | |
| `when` | Block-state properties, each one value or a list. | every state |
| `reach` | In blocks, up to 32. | the state's light level |
| `intensity` | Above 0, up to 1. | 1 |
| `at` | Where the light is in the block, `[x, y, z]` from its lowest corner. | `[0.5, 0.5, 0.5]` |
| `to` | A second end, making the light a segment, as for a rod. | a point |
| `facing` | A direction `[x, y, z]`; only what lies in front is lit. | every way |
| `rotate_by` | A property such as `facing` or `axis`: `at`, `to` and `facing` are written for the block facing north (or lying along z) and turn with it. | not turned |
| `stand_in` | Whether the light stands in for the block's game light, in Luminel's own renderer. | `true` |
| `light_type` | `point_light` or `static_light`, read alike. | |

Standing in, the block's game light comes back in the light's colour, as bright as its brightest channel times
`intensity`: give the colour a channel at 255 to keep the block's own brightness.

A state that gives off no light and has no `reach` gets none, so an unlit redstone lamp needs no `when`. Entries
from Bedrock's `local_lighting.json` paste in as they are.

## Items and entities

![Glowing mobs and torches lighting a white floor at night](images/entity-lights.jpg)
*The built-in pack on: each mob and item lights the floor round it.*

An item's light shows while a player or mob holds it in either hand, and while it lies dropped. An entity's shows on
every entity of its type; `"*"` is every entity without an entry of its own, for a condition such as burning. An
entity gets one light, its own or that of what it holds, whichever reaches farther.

| Key | Meaning | Default |
| --- | --- | --- |
| `light_color` | As for blocks. Required. | |
| `reach` | In blocks, up to 32. | an item: its block's light level; an entity: required |
| `intensity` | Above 0, up to 1. | 1 |
| `when` | `on_fire`, `in_water` (its eyes under water) or `glowing` (the glowing outline), each `true` or `false`, of the entity or the one holding the item. | always |
| `at` | Entities only: `[x, y, z]` in blocks from the middle of its feet, not turned with it. | half way up |

A held item's light sits a little over half way up its holder, a dropped one's just over the ground. These lights
move, so they stand in for no game light.

### LambDynamicLights' files

Mods and packs list their glowing items and entities for LambDynamicLights in `assets/<namespace>/dynamiclights/`.
A light file can have Luminel read those too, as the built-in pack does, lighting what no light file lists in one
colour at the reach of its `luminance`:

```json
{
  "format_version": 1,
  "luminel:dynamiclights": { "light_color": "#FFC88A" }
}
```

Luminel reads a `match` of ids or a tag, a `luminance` that is a number or `block_self`, and the water- and
wet-sensitive kinds, and passes over the rest. With LambDynamicLights itself installed both mods light the same torch,
brighter and paler than either: turn off its item and entity lights, or Luminel's packs for them.

## Which entry wins

A block, item or entity takes the entry of its own id or, failing that, of the first tag written that holds it; an
entity with neither takes `"*"`. Between files listing the same id or tag, the higher `"priority"` wins (a whole
number beside `format_version`, 0 unless written), then the file whose id sorts first, and the whole entry is
replaced, not merged, so a pack can recolour another's lamp or switch it off with `[]`. LambDynamicLights' files are
asked last.

## Mistakes

Files are read with the game's resources, so F3+T picks up a change. A mistake is logged once per load with the file
and line, and costs only the light it is in:

```
Light files: mypack:luminel/lights/lamps.json of the pack file/mypack, line 6: minecraft:lantern:
"light_color" is "#RRGGBB" or [red, green, blue], each from 0 to 255; this light is passed over
```

A file that isn't JSON, or whose `format_version` isn't 1, is skipped whole. Unknown keys are logged and passed over,
and ids naming no block in this game are only counted.

## Limits

- Blocks are lit within about 48 to 64 blocks of the camera, at most 1,024, the nearest first, ranking below mods'
  own lights. Blocks side by side along x that share a point light are one strip, a light a row.
- A solid block shut in on all six sides by solid blocks of its own 16-block section gets no light.
- Lights stand in for the nearest 256 blocks' game light; farther ones show their colour over it, paler.
- Entities are lit within 64 blocks of the camera, at most 128, the nearest first; only the nearest four cast shadows.
- Item frames, worn armour, display entities, and blocks aboard Sable's ships or Create's contraptions are not lit.
- Under a shader pack nothing is drawn unless the pack supports Luminel or `drawUnderShaderPacks` is on.

Leave out lava and other blocks that fill caves: overlapping lights cost the most.
