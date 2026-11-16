# Block lights from resource packs

A resource pack, or a mod's own assets, can give any block a coloured light without a line of Java. Luminel finds
the listed blocks near the camera and lights them, and each light stands in for its block's own game light, so a soul
lantern's pool turns cyan instead of the game's warm white. Nothing in the world changes: light levels, mob spawning
and what other mods read stay as they are.

Luminel lists no blocks by itself. Its jar carries a resource pack, "Luminel: coloured vanilla lights", that colours
vanilla's torches, lanterns, froglights and the rest; it is off until you turn it on in the resource pack screen.

![Vanilla's glowing blocks on a white floor at night, each with a pool of light in its own colour](images/block-lights.jpg)
*The built-in pack on: a torch, soul lanterns, glowstone, a sea lantern, an end rod, froglights, amethyst and others.*

## The file

Put any number of files in `assets/<namespace>/luminel/block_lights/<name>.json`:

```json
{
  "format_version": 1,
  "luminel:block_lights": {
    "minecraft:soul_lantern": { "light_color": "#57D9F2" },
    "minecraft:wall_torch": { "light_color": "#FFB866", "at": [0.5, 0.92, 0.77], "rotate_by": "facing" },
    "minecraft:end_rod": { "light_color": "#F2E6FF", "at": [0.5, 0.5, 0.1], "to": [0.5, 0.5, 0.9],
                           "rotate_by": "facing" },
    "#minecraft:candles": { "light_color": "#FFC873" },
    "mymod:neon_lamp": [
      { "when": { "lit": true, "color": ["red", "pink"] }, "light_color": "#FF3B6B", "reach": 10 },
      { "when": { "lit": true }, "light_color": [120, 200, 255] }
    ]
  }
}
```

Each key is a block id, or a block tag with `#` before it. Its value is one light, or a list of lights: a block
state takes the first in the list that holds for it. An empty list gives the block no light.

| Key | Meaning | Default |
| --- | --- | --- |
| `light_color` | `"#RRGGBB"`, or `[red, green, blue]` from 0 to 255. Required. | |
| `when` | Block-state properties the state must have, each one value or a list of values. | every state |
| `reach` | How far the light reaches, in blocks, up to 32. | the state's light level |
| `intensity` | From 0 to 1. | 1 |
| `at` | Where the light is within the block, `[x, y, z]` from the block's lowest corner. | `[0.5, 0.5, 0.5]` |
| `to` | A second end: the light is then a segment from `at` to `to`, as for a rod or a tube. | a point |
| `facing` | A direction `[x, y, z]`; the light lights only what is in front of it. | every direction |
| `rotate_by` | A property such as `facing` or `axis`. `at`, `to` and `facing` are written for the block facing north (or lying along z) and turn with it. | not turned |
| `stand_in` | Whether the light takes the place of the block's own game light. | `true` |
| `light_type` | `point_light` or `static_light`, accepted and read alike. | |

A state that gives off no light and has no `reach` gets no light, so an unlit redstone lamp or candle needs no
`when`.

The shape follows Bedrock's `local_lighting/local_lighting.json`: an entry from its `minecraft:local_light_settings`
pastes into `luminel:block_lights` as it is.

## Which entry wins

- A block takes the entry of its own id. Only without one does it take a tag's: the first tag written that holds it.
- When several files have an entry for the same id or tag, the file with the higher `"priority"` (a whole number
  beside `format_version`, 0 unless written) wins, then the file whose id sorts first. The whole entry is replaced,
  not merged.
- A file at the same path in a pack higher in the list replaces the lower pack's file, as with any resource.

So a pack can recolour another pack's or a mod's lamp by naming it at a higher priority, and switch it off with `[]`.

## Mistakes

Files are read when the game loads its resources, so F3+T picks up a change. A mistake is logged once per load with
the file and line, and costs only the light it is in:

```
Block lights: mypack:luminel/block_lights/lamps.json of the pack file/mypack, line 6: minecraft:lantern:
"light_color" is "#RRGGBB" or [red, green, blue], each from 0 to 255; this light is passed over
```

A file that is not JSON, or whose `format_version` is not 1, is skipped whole. Keys Luminel does not know are logged
and ignored. Ids that name no block in this game (another version's, or an absent mod's) are counted in one line and
otherwise ignored.

## Limits

- Blocks are found within about 48 to 64 blocks of the camera, in loaded chunks.
- Blocks side by side (along x) that share a point light are lit as one strip from the first to the last, so a floor
  of sea lanterns costs a light a row, not a light a block.
- At most 1,024 block lights are placed at once, those of the nearest chunk sections, and at most 256 of one section.
  A backend draws 256 lights a frame, and mods' own lights are drawn before block lights.
- A solid block walled in by solid blocks on every side gets no light.
- Lights stand in for the nearest 256 blocks' game light; farther ones show their colour over it, paler.
- Under a shader pack nothing is drawn unless the pack supports Luminel or `drawUnderShaderPacks` is on, as for every
  Luminel light.
- Blocks aboard Sable's ships are not lit.

Light costs the most where many lights overlap, and a block light reaches as far as its light level. Lava and other
blocks that fill whole caves are best left out: only the nearest would be lit, at a high cost.
