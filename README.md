# Luminel

Coloured light for Minecraft mods: other mods add lights through one small client API, and Luminel draws them with
whichever backend the game in hand supports (its own renderer, or Veil where present), or reports that none can.

This repository starts as a spike: our own renderer on Minecraft 1.21.11 (NeoForge), lighting from the depth buffer
alone, judged by screenshots and frame cost.

## The API

A mod compiles against `dev.luminel:luminel-api`, the API alone: Java 17, nothing of Minecraft's or a loader's, one
jar for every Minecraft version and loader (`./gradlew :luminel-api:publishToMavenLocal` puts it in the local Maven
repository for now). It never bundles it, as Luminel's jar carries the same classes, and declares Luminel optional:

```kotlin
repositories { mavenLocal() }
dependencies { compileOnly("dev.luminel:luminel-api:0.1.0-alpha.0") }
```

```toml
# neoforge.mods.toml; while Luminel is in alpha the range starts at an alpha, as [0.1,1) leaves 0.1.0-alpha.N out
[[dependencies.mymod]]
modId = "luminel"
type = "optional"
versionRange = "[0.1.0-alpha,1)"
ordering = "NONE"
side = "CLIENT"
```

```json
"suggests": { "luminel": ">=0.1.0-" }, "breaks": { "luminel": ">=1.0.0-" }
```

Luminel's classes are there only when it is installed, so the calls go in a class of their own, touched only once the
loader says `luminel` is loaded:

```java
/** The lamp's real light, through Luminel. */
final class LampLight {
    private final LightGroup lamps = LuminelApi.owner("mymod").group().lease(20);  // gone a second after the last renew
    private LightHandle lamp;

    /** Each frame the lamp is drawn: keeps the lease and places or moves the light. */
    void drawn(double x, double y, double z) {
        lamps.renew();
        Light light = PointLight.at(x, y, z).colour(0xFFAA33).reach(Light.reachOfLevel(14));  // 0xRRGGBB, blocks
        if (lamp == null || lamp.removed()) {
            lamp = lamps.add(light);
        } else {
            lamp.set(light);
        }
    }

    static boolean drawing() {
        return LuminelApi.drawing();
    }
}

// Each frame, in the lamp's renderer:
if (!luminelLoaded || !LampLight.drawing()) { drawHalo(); }  // nothing on this client draws real light
```

Lights are placed on the client's main thread; calls made before Luminel starts are kept until it does. Leaving a
level takes every light away, which is why a removed handle's light is added again. `SegmentLight.between(...)` is a
straight run lit from its nearest point, `facing(nx, ny, nz)` keeps a light off what is behind it,
`group.follow(pose)` moves a group's lights with a ship or contraption whose own coordinates they are given in, and
`group.priority(...)` says what stays when there are more lights than can be drawn. docs/plan.md section 3 says the
rest, and section 4 how the API may change.

## Trying it

`./gradlew build` makes a jar for each of ten nodes, Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3 on NeoForge and
Fabric, as `build/libs/luminel-<version>+<minecraft>-<loader>.jar`; our renderer draws on every one of them.
`./gradlew :luminel:1.21.11-neoforge:runClient` (or any other node's) starts a dev client. In game,
`/luminel light <colour> [reach] [intensity]` puts a light where you look (a name such as `red` or `warm`, or `rrggbb`),
`/luminel segment <colour> [length] [reach]` lays a segment light on the face you look at, facing out of it,
`/luminel grid <count>` puts many round you, `/luminel shaping additive|scene|hue` switches how the light is shaped on
surfaces whose colour the renderer cannot know, `/luminel clear` takes the test lights away and `/luminel status` says
which backend draws, what its pass costs and whether an Iris shader pack is in use. `/luminel backend <id>` holds the
pick to one backend, to see the same lights drawn by each, and `/luminel backend auto` lets it go.
`/luminel shaderpacks draw|skip` draws the lights under a shader pack or leaves them out there until the game
restarts. Depth-only light knows nothing of walls: a light behind one still lights the room
in front of it until occlusion is added.

On 1.21.1, with Veil 4.3 or newer (before 5) installed and Iris not installed at all, Veil's lights are a backend too
(`veil`): Veil's own deferred lights, drawn from each pixel's colour and the way its surface faces, a facing light as
one of Veil's area lights and a segment facing every way as point lights half its reach apart. Our renderer stays
first there, so the same light looks the same on every version; `"backend": "veil"` below puts Veil first.

`config/luminel.json`, written the first time the game starts, holds the player's settings: `"backend": "auto"`
leaves the pick to the version's own order of preference, and a backend's id puts that one first wherever it can draw.
`"drawUnderShaderPacks": false`, the default, draws no light while an Iris shader pack draws the world: Luminel can
only put its light over the pack's finished picture, untouched by the pack's grading, bloom, fog and shadows, so it
stands down, the API tells mods it draws nothing, and they keep their own fallbacks (SignMod its halo). `true` draws
the lights over the pack's picture all the same.

`node tools/playtest.mjs [--node <node> | --nodes all]` plays a node's dev client through Blockpilot and checks that a
light placed tints the ground under it in its colour and nothing past its reach; AGENTS.md says what each check reads.
