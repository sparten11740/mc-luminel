# Coming from Veil's lights or LambDynamicLights

If your mod already places lights in Java, start with [the Veil call table](#from-veils-light-renderer).
If you just want a held item or a mob to glow, you may only need [one JSON file](#from-lambdynamiclights).
The [integration guide](guide.md) covers dependencies, client setup and what to draw when Luminel is off.

Luminel draws colored light on the client. Light levels and mob spawning stay the same. A shader pack
can [use Luminel's lights directly](shader-packs.md). With other packs the player can turn on
`drawUnderShaderPacks` to add light over the finished picture. Otherwise Luminel steps aside.

## From Veil's light renderer

For a block lamp, [set the light on every client tick](guide.md#2-a-lamp-block) and give it a lease.
If the chunk unloads before your cleanup runs, the light still expires. For a projectile or particle,
you may prefer to keep a handle and remove it yourself.

On 1.21.1 you might pass a `PointLightData` to `VeilRenderSystem.renderer().getLightRenderer().addLight(...)`
and keep the `LightRenderHandle`. The closest equivalent is a handle group without a lease. Add the light once,
then replace its value whenever the lamp changes. Remove the handle when the lamp goes away.

| In Veil | In Luminel |
| --- | --- |
| `new PointLightData().setPosition(x, y, z).setRadius(r)` | `PointLight.at(x, y, z).reach(r)`, up to 32 blocks |
| `setColor(0xRRGGBB)` | `color(0xRRGGBB)` |
| `setBrightness(b)` | `intensity(b)` for 0 to 1. Above 1, use `intensity(1).countsAs(b)`. |
| A one-sided `AreaLightData` quad | Approximate it with `SegmentLight.between(...)` along the quad and `facing(...)` for the lit side. |
| `SpotLightData` in Veil 4.4 or an area light used as a beam | `SpotLight.at(...).aim(...).cone(inner, outer)` |
| `addLight(data)` | Call `add(light)` on a group from `owner.newHandleGroup()`. |
| Edit the data and call `handle.markDirty()` | `handle.set(light)` with the new value |
| `handle.free()` | `handle.remove()` for one light or `group.clear()` for all of them |
| Your own map from block to handle | Pass a map to a [keyed group](guide.md#3-strips-and-other-groups-of-lights). Use `pos.asLong()` within the group. For `owner.groupFor` use the block entity itself. |
| `setOcclusionEnabled(true)` | Shadows start on. `group.shadows(false)` turns them off. |
| `enableBuffers(...)` | Luminel takes care of the buffers. |

Use `shareKeys(true)` on matching keyed groups to keep a light as it moves between them.
For motion between ticks, [give the group a pose](guide.md#5-lights-that-move).

Luminel can run alongside Veil, including the copy that comes with Sable. The same API works on every
supported version and loader. On 1.21.1 without Iris, players who want Veil to draw the lights can set
`"backend": "veil"`. Luminel turns on Veil's light buffers automatically.

## From LambDynamicLights

LambDynamicLights supplies white block light around a source. To give existing sources a warm color, keep
your `assets/<namespace>/dynamiclights/item/` and `entity/` files and
[enable the import](light-files.md#lambdynamiclights-files). To pick a color for each source, add
[light files](light-files.md) under `assets/<namespace>/luminel/lights/`.

| In LambDynamicLights | In Luminel |
| --- | --- |
| Item rule for a held or dropped torch | `"luminel:item_lights": { "mymod:torch": { "light_color": "#FFB866" } }` |
| Entity rule for a wisp | `"luminel:entity_lights": { "mymod:wisp": { "light_color": "#8FD8FF", "reach": 8 } }` |
| `"luminance": 12` | `"reach": 12` |
| `"luminance": { "type": "block_self" }` | Leave out `reach` for a glowing block item. |
| `"water_sensitive": true` or `lambdynlights:water_sensitive` | `"when": { "in_water": false }` |
| A component match or an `EntityLuminance` in Java | Set a `PointLight` from a client tick and have the group follow the entity's pose. |
| `DynamicLightBehavior` | Choose a light shape. For `LineLightBehavior` use `SegmentLight`. |
| `hasChanged()` | Call `set` each tick, even when the light stays the same. |
| `isRemoved()` or `DynamicLightBehaviorManager.remove(...)` | Call `group.clear()` or let the lease expire. |
| `lambdynlights:initializer` and `DynamicLightsInitializer` | Create the owner and groups once your loader confirms a compatible Luminel is present. |

If both mods light the same item, white light can wash out its color. Luminel logs a warning about this.
To keep LambDynamicLights as a fallback, have your `EntityLuminance` return 0 while `LuminelApi.drawing()`
is true. Keep that call behind your check for Luminel so clients without it still load your mod.
