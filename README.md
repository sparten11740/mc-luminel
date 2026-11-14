# Luminel

Coloured light for Minecraft mods: other mods add lights through one small client API, and Luminel draws them with
whichever backend the game in hand supports (its own renderer, or Veil where present), or reports that none can.

This repository starts as a spike: our own renderer on Minecraft 1.21.11 (NeoForge), lighting from the depth buffer
alone, judged by screenshots and frame cost.

## The API

```java
LightGroup lamps = LuminelApi.owner("mymod").group();
LightHandle lamp = lamps.add(PointLight.at(x, y, z).colour(0xFF3319).reach(8));  // 0xRRGGBB, reach in blocks
lamp.set(PointLight.at(x, y + 1, z).colour(0xFF3319).reach(8));
lamp.remove();
if (!LuminelApi.drawing()) { /* draw your own fallback: nothing on this client can draw real light */ }
```

`dev.luminel.api` is the whole of it (docs/plan.md section 3).

## Trying it

`./gradlew build` makes a jar for each of ten nodes, Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3 on NeoForge and
Fabric, as `build/libs/luminel-<version>+<minecraft>-<loader>.jar`; our renderer draws on 1.21.11, and the others
report that nothing draws yet. `./gradlew :luminel:1.21.11-neoforge:runClient` (or `1.21.11-fabric`) starts a dev
client. In game, `/luminel light <colour> [reach] [intensity]` puts a light where you look (a name such as
`red` or `warm`, or `rrggbb`), `/luminel segment <colour> [length] [reach]` lays a segment light on the face you look
at, facing out of it, `/luminel grid <count>` puts many round you, `/luminel shaping additive|scene|hue`
switches how the light is shaped on surfaces whose colour the renderer cannot know, `/luminel clear` takes the test
lights away and `/luminel status` says which backend draws, what its pass costs and whether an Iris shader pack is
in use (the lights are drawn over a pack's picture too). Depth-only light knows nothing of walls: a light behind one
still lights the room in front of it until occlusion is added.
