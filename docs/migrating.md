# Coming from Veil's lights or LambDynamicLights

This page maps what a mod does with Veil's light renderer or LambDynamicLights to Luminel's calls, and at its end
what changed between Luminel's alphas. The [guide](guide.md) has the rest: the dependency lines, leases, poses and the
fallback.

Luminel gives coloured point, strip and spot lights with shadows, through one API on every version and loader it
runs on, where Veil is 1.21.1 only.

What it doesn't do is write light into the game's own lighting. LambDynamicLights raises the block light the game
draws chunks and entities with, so its light is the game's white block light, and every shader pack shows it like a
torch's. Luminel draws over the game's picture instead, so under a shader pack nothing shows unless the pack supports
Luminel or the player turns on `drawUnderShaderPacks`. Neither changes light levels or mob spawning. Held items and
entities are lit from [light files](light-files.md), which a pack must list them in: Luminel lists nothing itself.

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
| a map of your own from a block to its handle, freed and added again as pieces come, go or change owner | `group.set(map)` by key, `pos.asLong()` say, each light kept by its key, passed between groups that `shareKeys(true)` (guide, section 3) |
| `setOcclusionEnabled(true)` | on by default; `group.shadows(false)` turns it off |
| `enableBuffers(...)` for Veil's light buffers | nothing |

Lights are values, so build a new one instead of changing one in place. Set them from a client tick, and give a light
that moves between ticks a pose (guide, sections 2 and 5). Luminel and Veil run side by side, Sable's Veil included:
Luminel draws with its own renderer unless the player sets `"backend": "veil"`, which hands your lights to Veil.

## From LambDynamicLights

LambDynamicLights lights the blocks round an entity that holds or is a light source. Files in
`assets/<namespace>/dynamiclights/item/` and `entity/` give what their `match` names a `luminance` from 0 to 15, and
Java adds more through its `DynamicLightsInitializer`. Luminel's [light files](light-files.md) do the same with a
colour, in `assets/<namespace>/luminel/lights/`, and code is needed only for what a file cannot say.

| LambDynamicLights | Luminel |
|---|---|
| an item file: light round an entity holding the item, or the item dropped | the same file: `"luminel:item_lights": { "mymod:torch": { "light_color": "#FFB866" } }` |
| an entity file | the same file: `"luminel:entity_lights": { "mymod:wisp": { "light_color": "#8FD8FF", "reach": 8 } }` |
| `"luminance": 12` | `"reach": 12`; an item that is a glowing block needs none |
| `"luminance": { "type": "block_self" }` | leave `reach` out |
| `"water_sensitive": true`, `lambdynlights:water_sensitive` | `"when": { "in_water": false }` |
| your existing `dynamiclights` files, unchanged | read as they are, in one colour, once a light file says `"luminel:dynamiclights"` |
| a `match` on components, an `EntityLuminance` in code | a `PointLight` set from a client tick, in a group following the entity's pose |
| a `DynamicLightBehavior` | a light of the shape you need; `LineLightBehavior` is a `SegmentLight` |
| `hasChanged()` | nothing: `set` the light each tick, changed or not |
| `isRemoved()`, or `DynamicLightBehaviorManager.remove(...)` | `group.clear()`, or let the lease run out |
| the `lambdynlights:initializer` entrypoint | none: make your owner and groups once the loader says `luminel` is loaded |

A light has a colour now, so give a torch-like light a warm one, such as `#FFAA55`, rather than white. With both mods
installed, both light what both list, white under colour, and Luminel warns in the log. To keep LambDynamicLights for
clients where Luminel draws nothing, have your `EntityLuminance` return 0 while `LuminelApi.drawing()` is true, behind
your check that Luminel is installed, so the two don't add up.

## From an earlier Luminel alpha

Raise your range's lower bound to the alpha whose names you compile against.

| Before | Now | Since |
|---|---|---|
| `frame.quads()` | `frame.beforeTranslucents()` | 0.1.0-alpha.24 |
| `frame.additiveQuads()` | `frame.additiveBeforeTranslucents()` | 0.1.0-alpha.24 |
| `frame.overlayQuads()` | `frame.afterTranslucents()` | 0.1.0-alpha.24 |
| `TestLuminel.corners(frame)`, `overlayCorners(frame)` | `cornersBeforeTranslucents`, `cornersAfterTranslucents` | 0.1.0-alpha.24 |

The old names still work, deprecated.

From 0.1.0-alpha.25 a key you built from a piece's place yourself, its ends rounded, put least first and its colours
turned to match, can go: `group.setByPlace(lights)` keys each light by `LightKey.at(light)`, and a segment set the other
way round now keeps its colours where they were whichever way you key it (guide, section 3). Each line of
`/luminel lights` gains the light's place key before its outcome, `place LightKey[...]:`, if you read it in a harness.

From 0.1.0-alpha.24 the test kit's `TestLuminel.start()` also drops what earlier tests handed to `drawAfterLights`, so
a test no longer needs to begin with `dropAfterLights()`. If your code hands its drawing over once a JVM, keep the kit
and call `reset()` on it between tests instead, which keeps the drawings.
