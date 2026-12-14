# Light files

Give a soul lantern a pool of cyan light, make a torch light the way in your hand or let a glow squid
light up the water around it. All three work with a JSON file in a resource pack or your mod's assets.
Only the client sees the colors. Light levels and mob spawning stay the same.

For a ready-made set of lights, enable **Luminel: colored vanilla lights** under **Options → Resource Packs**.
It comes with Luminel and starts off. Without a pack or mod supplying lights, nothing changes.

![Vanilla's glowing blocks lighting a white floor at night](images/block-lights.jpg)
*With the built-in pack on, a torch and a soul lantern cast different colors on the same white floor.*

## The file

Save this example as `assets/mypack/luminel/lights/lamps.json`. Choose your own namespace and file name.
You can split your lights across files and leave out any list you don't need.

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

Try lighting a wall with a soul lantern, then change its color and press **F3+T** to reload.
The wall torch shows how to move the light off center. The end rod adds a second point to light its whole length.

Use an ID such as `minecraft:torch` or a tag such as `#c:torches`. You can omit the namespace for Minecraft IDs.
For several alternatives, put the most specific one first. In the example, a lit red or pink lamp casts
pink light, any other lit lamp casts blue light and an unlit lamp stays dark.

## Blocks

| Field | What to put in the file | Default |
| --- | --- | --- |
| `light_color` | `"#RRGGBB"` or `[red, green, blue]` with channels from 0 to 255 | Required |
| `when` | Block state properties. All must match. Give one value or a list of alternatives for each. | All states |
| `reach` | Distance in blocks, up to 32 | The state's light level |
| `intensity` | A number greater than 0 and at most 1 | 1 |
| `at` | `[x, y, z]` measured from the block's lowest corner | `[0.5, 0.5, 0.5]` |
| `to` | The other end of a strip of light | A single point at `at` |
| `facing` | A direction `[x, y, z]` to light only the space in front | All directions |
| `rotate_by` | A property such as `facing` or `axis`. Write `at`, `to` and `facing` for north or the Z axis. Luminel rotates them with the block. | No rotation |
| `stand_in` | Let Luminel's renderer replace the block's usual light with colored light | `true` |
| `light_type` | Luminel treats `point_light` and `static_light` alike. | Optional |

Leave out `reach` to follow the block's light level. An unlit redstone lamp then stays dark without a
`when` condition. You can also paste block entries from Bedrock's `local_lighting.json`.

When a light stands in for a block, its brightest color channel and `intensity` set how much of the block's
brightness you keep. For the full brightness, leave `intensity` at 1 and set at least one channel to 255.

## Items and entities

![Glowing mobs and torches lighting a white floor at night](images/entity-lights.jpg)
*A torch lights the floor both in a mob's hand and after the mob drops it.*

An item casts light from either hand or just above the ground when dropped. A held light sits a little
above the holder's midpoint. If a glowing mob carries a torch, Luminel compares `reach × intensity` for
the mob and each hand. The highest value wins. Ties favor the mob, then the main hand.
Held, dropped and entity lights add their own light. A torch in your hand can look dimmer than a placed
torch, which can also color the game's block light.

| Field | What to put in the file | Default |
| --- | --- | --- |
| `light_color` | Same format as for blocks | Required |
| `reach` | Distance in blocks, up to 32 | The item's block light level. Required for entities. |
| `intensity` | A number greater than 0 and at most 1 | 1 |
| `when` | Set `on_fire`, `in_water` (eyes underwater) or `glowing` (outline) to `true` or `false`. For a held item these check the holder. | Always |
| `at` | Entities only. Give `[x, y, z]` in blocks from the middle of the feet, along world axes even when the entity turns. | Halfway up |

### LambDynamicLights' files

If your pack already has files under `assets/<namespace>/dynamiclights/`, add this light file to use them.
The built-in pack does this too. Luminel uses one color for those lights and takes their reach from `luminance`.

```json
{
  "format_version": 1,
  "luminel:dynamiclights": { "light_color": "#FFC88A" }
}
```

Luminel understands a `match` with IDs or a tag, numeric and `block_self` luminance, and the water-sensitive
and wet-sensitive kinds. It skips other rules. If a torch looks unusually pale and bright with both mods
installed, turn off item and entity lights in one of them. Otherwise both mods light the same torch.

## Which entry wins

1. **Resolve duplicate entries.** If files name the same ID or tag, the highest `priority` wins. Put this
   integer alongside `format_version`. It defaults to 0. Ties go to the file whose ID sorts first.
   The winning entry replaces the entire previous entry, so `[]` switches a light off.
2. **Choose an entry.** An exact ID wins over a tag. Otherwise the first matching tag wins. Entities
   can fall back to `"*"`, as in the fire rule above. Luminel looks at LambDynamicLights files last.
3. **Choose a light.** In a list, the first light whose conditions hold wins. If none match, the entry
   gives no light.

## Mistakes

After **F3+T**, look for `Light files` in the game log. Luminel reports a mistake once per load with the
pack, file and line. In this example only the lantern entry is skipped.

```
Light files: mypack:luminel/lights/lamps.json of the pack file/mypack, line 6: minecraft:lantern:
"light_color" is "#RRGGBB" or [red, green, blue], each from 0 to 255; this light is passed over
```

Invalid JSON or a `format_version` other than 1 rules out the whole file. Luminel reports and ignores
unknown fields. It counts IDs for missing blocks without logging each one.

## Limits

- Luminel selects up to 1,024 nearby block lights, nearest first, within roughly 48 to 64 blocks of the camera.
  Mods' own lights take priority. Adjacent blocks along X with the same point light can form one strip per row.
- A solid block surrounded on all six sides by solid blocks in its own 16-block section casts no light.
- The nearest 256 blocks can have their game light replaced. Farther away, the color can look paler as it
  mixes with the original light.
- Within 64 blocks of the camera, up to 128 entities get lights, nearest first. Only the nearest four cast shadows.
- Item rules skip worn armor and items in frames or displays. Entity rules can still light the frame or
  display itself. Block rules skip blocks on Sable ships and Create contraptions.
  Mods can still [place lights aboard a ship in Java](guide.md#5-lights-that-move).
- A shader pack needs [Luminel support](shader-packs.md) or the player's `drawUnderShaderPacks` setting.

Start with occasional light sources such as lamps. Filling a cave with overlapping lights, for example by
listing lava, can cost far more to draw.
