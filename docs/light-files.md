# Light files

A resource pack, or a mod's own assets, can give blocks, items and entities coloured lights without a line of Java.
Luminel lights the listed blocks near the camera, and with its own renderer each light stands in for its block's own
game light, so a soul lantern's pool turns cyan instead of the game's warm white, while the block itself looks as
the game draws it. And it lights the entities near the camera that are listed, hold a listed item in either hand, or
are a listed item lying on the ground, each light following its entity: a torch in the player's hand, a blaze, a
glow squid, a zombie on fire. Light levels, mob spawning and what other mods read stay as they are.

Luminel lists nothing itself. Its jar carries a resource pack, "Luminel: coloured vanilla lights", for vanilla's
torches, lanterns, froglights and the rest, held or placed, and its glowing and burning mobs, off until you turn it on
in the resource pack screen.

![Vanilla's glowing blocks on a white floor at night, each with a pool of light in its own colour](images/block-lights.jpg)
*The built-in pack on: a torch, soul lanterns, glowstone, a sea lantern, an end rod, froglights, amethyst and others.*

## The file

Put any number of files in `assets/<namespace>/luminel/lights/<name>.json`. A file has any of three lists:

```json
{
  "format_version": 1,
  "luminel:item_lights": {
    "minecraft:soul_torch": { "when": { "in_water": false }, "light_color": "#57D9F2" },
    "minecraft:blaze_rod": { "light_color": "#FFA238", "reach": 10 },
    "#c:torches": { "light_color": "#FFB866" }
  },
  "luminel:entity_lights": {
    "minecraft:glow_squid": { "light_color": "#4FE3C1", "reach": 8 },
    "minecraft:ghast": { "light_color": "#FFD0C0", "reach": 6, "at": [0, 3.5, 0] },
    "*": { "when": { "on_fire": true }, "light_color": "#FF9838", "reach": 12 }
  },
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

Each key is an id, or a tag with `#` before it; without a namespace it is the game's own (`torch` is
`minecraft:torch`). Its value is one light, or a list of lights: the first that holds is taken, and an empty list
gives no light.

## Blocks

| Key | Meaning | Default |
| --- | --- | --- |
| `light_color` | `"#RRGGBB"`, or `[red, green, blue]` from 0 to 255. Required. | |
| `when` | Block-state properties the state must have, each one value or a list of values. | every state |
| `reach` | How far the light reaches, in blocks, up to 32. | the state's light level |
| `intensity` | Above 0, up to 1. | 1 |
| `at` | Where the light is within the block, `[x, y, z]` from the block's lowest corner. | `[0.5, 0.5, 0.5]` |
| `to` | A second end: the light is then a segment from `at` to `to`, as for a rod or a tube. | a point |
| `facing` | A direction `[x, y, z]`; the light lights only what is in front of it. | every direction |
| `rotate_by` | A property such as `facing` or `axis`. `at`, `to` and `facing` are written for the block facing north (or lying along z) and turn with it. | not turned |
| `stand_in` | Whether the light takes the place of the block's own game light. Only Luminel's own renderer does this; elsewhere the colour shows over the game's light. | `true` |
| `light_type` | `point_light` or `static_light`, accepted and read alike. | |

A state that gives off no light and has no `reach` gets no light, so an unlit redstone lamp or candle needs no
`when`. An entry from Bedrock's `local_lighting/local_lighting.json` (`minecraft:local_light_settings`) pastes in as
it is.

## Items and entities

![A player with a torch, a blaze, an allay, a magma cube, a burning zombie, a glow squid in a pool and dropped torches, each lighting the floor in its own colour](images/entity-lights.jpg)
*The built-in pack on, at night: each mob and item lights the floor round it, and the light goes where it goes.*

An item's light shows while a player or mob holds the item in either hand, and while it lies dropped. An entity's
shows on every entity of that type; `"*"` is every entity that has no entry of its own, for a condition such as
burning. An entity gets one light: its own or that of what it holds, whichever reaches farther.

| Key | Meaning | Default |
| --- | --- | --- |
| `light_color` | As for blocks. Required. | |
| `reach` | How far the light reaches, in blocks, up to 32. | an item: the light level of its block; an entity: required |
| `intensity` | Above 0, up to 1. | 1 |
| `when` | Conditions on the entity, or on the one holding the item, each `true` or `false`: `on_fire`, `in_water` (its eyes under water) and `glowing` (it has the glowing outline). | always |
| `at` | Entities only: where the light is, `[x, y, z]` in blocks from the middle of the entity's feet. It doesn't turn with the entity. | half way up |

A held item's light sits at the holder's hands, a little over half way up, and a dropped item's just over the ground.
So an item that is a glowing block needs only a colour, and one that is not, a blaze rod, a `reach` too. These lights
move, so they stand in for no game light: there is none to stand in for.

### LambDynamicLights' files

Mods and packs that support LambDynamicLights list their glowing items and entities for it in
`assets/<namespace>/dynamiclights/item/` and `entity/`. A light file can have Luminel read those too:

```json
{
  "format_version": 1,
  "luminel:dynamiclights": { "light_color": "#FFC88A" }
}
```

Everything they list that no light file lists is then lit in that colour (an `intensity` may follow), at the reach of
its `luminance`. The built-in pack says this. Luminel reads what it has an equal for: a `match` of item ids, entity
types or a tag and nothing else, a `luminance` that is a number or `block_self`, `water_sensitive`, and
LambDynamicLights' own `water_sensitive` and `wet_sensitive` luminances, with both their levels (`wet` counts only
under water, not in rain). A file asking for more, a component predicate or a luminance worked out in
LambDynamicLights' code, is passed over and counted in the log.

With LambDynamicLights itself installed, both mods light the same torch: LambDynamicLights in the game's white light,
Luminel in colour over it, which reads brighter and paler than either. Luminel can't take LambDynamicLights' light
back out, so it logs a warning once per load. Turn off LambDynamicLights' entity and item lights, or leave Luminel's
packs for them off.

## Which entry wins

- A block, item or entity takes the entry of its own id or, without one, that of the first tag written that holds
  it; an entity with neither takes `"*"`.
- Between files with an entry for the same id or tag, the higher `"priority"` wins (a whole number beside
  `format_version`, 0 unless written), then the file whose id sorts first. The whole entry is replaced, not merged.
- A file at the same path in a higher pack replaces the lower pack's, as with any resource.

So a pack can recolour another pack's or a mod's lamp or torch by naming it at a higher priority, and switch it off
with `[]`. LambDynamicLights' files are asked last.

## Mistakes

Files are read with the game's resources, so F3+T picks up a change. A mistake is logged once per load with the file
and line, and costs only the light it is in:

```
Light files: mypack:luminel/lights/lamps.json of the pack file/mypack, line 6: minecraft:lantern:
"light_color" is "#RRGGBB" or [red, green, blue], each from 0 to 255; this light is passed over
```

A file that isn't JSON, or whose `format_version` isn't 1, is skipped whole. Unknown keys are logged and ignored, and
ids that name no block in this game, another version's or an absent mod's, are only counted.

## Limits

- Blocks are found within about 48 to 64 blocks of the camera, in loaded chunks.
- Blocks side by side along x that share a point light are lit as one strip, so a floor of sea lanterns costs a
  light a row, not a light a block.
- At most 1,024 block lights are placed at once, the nearest sections' first. Among the lights in view they rank
  below mods' own, so where more are in view than the renderer draws, mods' lights win.
- A solid block walled in by solid blocks on all six sides gets no light, if all seven lie in the same 16-block
  section of the world.
- Lights stand in for the nearest 256 blocks' game light; farther ones show their colour over it, paler.
- Entities are lit within 64 blocks of the camera, at most 128 at once, the nearest first; at most 2,048 entities
  in that range are looked at a tick.
- Only the nearest four or so entity lights cast shadows; the others shine through walls.
- Item frames, armour worn and items shown on display entities are not lit.
- Under a shader pack nothing is drawn unless the pack supports Luminel or `drawUnderShaderPacks` is on.
- Blocks aboard Sable's ships and Create's contraptions are not lit.

Light costs the most where many lights overlap, and a block light reaches as far as its light level, so leave out lava
and other blocks that fill whole caves: only the nearest would be lit, at a high cost.
