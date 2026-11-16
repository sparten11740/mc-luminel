# Coming from Veil's lights or LambDynamicLights

This page maps what a mod does with Veil's light renderer or LambDynamicLights to Luminel's calls. The
[guide](guide.md) has the rest: the dependency lines, leases, poses and the fallback.

What Luminel adds:

- coloured light, as point lights, strips and spot lights;
- soft shadows behind solid blocks;
- one API on Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, NeoForge and Fabric, where Veil is 1.21.1 only;
- light that moves every frame without rebuilding chunks;
- `LuminelApi.drawing()`, which says when nothing is drawn, so your mod can keep its own glow.

What it doesn't do is write light into the game's own lighting. LambDynamicLights raises the block light the game
draws chunks and entities with, so its light is the game's white block light, and every shader pack shows it like a
torch's. Luminel draws over the game's picture instead, so under a shader pack nothing shows unless the pack supports
Luminel or the player turns on `drawUnderShaderPacks`. Neither changes light levels or mob spawning. Luminel also
lights no held items or entities by itself: there are no item or entity files, only [block lights](block-lights.md).

## From Veil's light renderer

On 1.21.1 a mod makes `PointLightData` or `AreaLightData`, hands it to
`VeilRenderSystem.renderer().getLightRenderer().addLight(...)` and keeps the `LightRenderHandle`. Veil draws them
only while its light buffers are on, and not at all once Iris is installed.

| Veil | Luminel |
|---|---|
| `new PointLightData().setPosition(x, y, z).setRadius(r)` | `PointLight.at(x, y, z).reach(r)`, at most 32 |
| `setColor(0xRRGGBB)`, `setBrightness(b)` | `colour(0xRRGGBB)`, `intensity(b)` from 0 to 1 |
| `AreaLightData`, a lit quad facing one way | `SegmentLight.between(...)` along it, with `facing(...)` |
| `SpotLightData` (Veil 4.4), or an area light used as a beam | `SpotLight.at(...).aim(...).cone(inner, outer)` |
| `addLight(data)` | `group.add(light)`, or `group.set(lights)` for all of a group's at once |
| changing the data, then `handle.markDirty()` | `handle.set(light)`, or `group.set(...)` again |
| `handle.free()` | `handle.remove()` or `group.clear()`, or let the group's lease run out |
| `setOcclusionEnabled(true)` | on by default; `group.shadows(false)` turns it off |
| `enableBuffers(...)` for Veil's light buffers | nothing |

Lights are values, so build a new one instead of changing one in place. Set them from a client tick, and give a light
that moves between ticks a pose (guide, sections 2 and 5). Luminel and Veil run side by side, Sable's Veil included:
Luminel draws with its own renderer unless the player sets `"backend": "veil"`, which hands your lights to Veil.

## From LambDynamicLights

LambDynamicLights lights the blocks round an entity that holds or is a light source. Files in
`assets/<namespace>/dynamiclights/item/` and `entity/` give what their `match` names a `luminance` from 0 to 15, and
Java adds more through its `DynamicLightsInitializer`. Luminel has no such files: your mod places these lights in
code, from a client tick.

| LambDynamicLights | Luminel |
|---|---|
| `"luminance": 12` | `reach(Light.reachOfLevel(12))`, with a `colour(...)` |
| an item file: light round an entity holding the item | a `PointLight` set each tick while the item is held, in a group following the entity's pose |
| an entity file, or an `EntityLuminance` | the same for the entity itself |
| `water_sensitive`, `lambdynlights:wet_sensitive` | your own check in the tick; `set(List.of())` switches the light off |
| a `DynamicLightBehavior` | a light of the shape you need; `LineLightBehavior` is a `SegmentLight` |
| `hasChanged()` | nothing: `set` the light each tick, changed or not |
| `isRemoved()`, or `DynamicLightBehaviorManager.remove(...)` | `group.clear()`, or let the lease run out |
| the `lambdynlights:initializer` entrypoint | none: make your owner and groups once the loader says `luminel` is loaded |

A light has a colour now, so give a torch-like light a warm one, such as `0xFFAA55`, rather than white. To keep
LambDynamicLights for clients where Luminel draws nothing, have your `EntityLuminance` return 0 while
`LuminelApi.drawing()` is true, behind your check that Luminel is installed, so the two don't add up.
