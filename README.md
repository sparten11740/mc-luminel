# lightspike

Working codename for a coloured-light library for Minecraft mods: other mods add lights through one small client
API, and the library draws them with whichever backend the game in hand supports (its own renderer, or Veil where
present), or reports that none can. The real name comes before anything is published.

This repository starts as a spike: our own renderer on Minecraft 1.21.11 (NeoForge), lighting from the depth buffer
alone, judged by screenshots and frame cost.

## The API

```java
LightHandle lamp = Lights.add(new PointLight(x, y, z, 1F, 0.2F, 0.1F, 8F, 1F));  // position, rgb, radius, brightness
lamp.set(lamp.light().at(x, y + 1, z));
lamp.remove();
if (!Lights.drawing()) { /* draw your own fallback: nothing on this client can draw real light */ }
```

## Trying it

`./gradlew build` makes `build/libs/lightspike-<version>+1.21.11-neoforge.jar`; `./gradlew :lightspike:runClient` starts
a dev client. In game, `/lightspike light <colour> [radius] [brightness]` puts a light where you look (a name such as
`red` or `warm`, or `rrggbb`), `/lightspike grid <count>` puts many round you, `/lightspike shaping additive|scene|hue`
switches how the light is shaped on surfaces whose colour the renderer cannot know, `/lightspike clear` takes the test
lights away and `/lightspike status` says which backend draws, what its pass costs and whether an Iris shader pack is
in use (the lights are drawn over a pack's picture too). Depth-only light knows nothing of walls: a light behind one
still lights the room in front of it until occlusion is added.
