# Luminel

Luminel brings colored light to Minecraft. A soul lantern can wash a wall in cyan, a strip of orange light can
run the length of a corridor, and a flashlight can follow the player's aim.

![Two pillars casting shadows across a room lit in magenta and cyan](docs/images/room.jpg)
*Each pillar casts two shadows. Block the magenta light and the cyan light still reaches the floor.*

**Client only · Fabric and NeoForge · Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3**

## For players

Install the Luminel jar for your Minecraft version and loader on the client. A mod or resource pack supplies
the lights. To see the effect in a vanilla world, turn on **Luminel: colored vanilla lights** under
**Options → Resource Packs**. You can also aim at a wall and run `/luminel light red`. Use `/luminel clear`
to remove the test light.

Luminel's renderer draws up to 256 lights at once. Slabs, stairs and doors cast soft shadows. Stained glass
tints the light that passes through it. Water, ice, particles and the hand you see in first person can pick up
the color too. The game's light levels and mob spawning stay the same.

### Colored vanilla lights

![Torches, lanterns and froglights lighting a white floor at night](docs/images/block-lights.jpg)
*With the built-in pack on, you can tell the lanterns apart by the light they cast.*

The pack also lights the ground around a torch in your hand, a dropped lantern, a blaze or a glow squid.
To give your own blocks, items or mobs a color, add a [light file](docs/light-files.md) to a resource pack.

### Shader packs

A compatible Iris pack draws Luminel's lights as part of its own lighting, including fog and bloom. For
**Photon v1.4** and **MakeUp Ultra Fast 9.6**, install the optional **Luminel for Shader Packs** jar alongside
Luminel and Iris. Put the pack's zip in `shaderpacks`, start the game and select the copy ending in
`+ Luminel` in Iris. The original zip stays intact.

With other packs, Luminel steps aside by default so mods can draw their own glow. Try
`/luminel shaderpacks draw` to add light over the finished picture. The pack's fog and bloom won't apply
to that light. Pack authors can [add support directly](docs/shader-packs.md).

### Settings

Run `/luminel status` to see which renderer is active and how much time it spends lighting the scene.
Edit `config/luminel.json` for changes you want to keep.

| Setting | Default | What to change |
| --- | --- | --- |
| `backend` | `"auto"` | Use `"none"` to switch lighting off. On 1.21.1 without Iris, `"veil"` uses Veil 4.3 or later in the 4.x series. |
| `maxLights` | `"auto"` | Set a positive integer to draw fewer lights in crowded scenes. |
| `halfResolution` | `"auto"` | Above two million pixels, Luminel reduces the resolution of the lighting pass. Use `"on"` or `"off"` to compare. F3 shows when it's active. |
| `shadows` | `true` | Set to `false` to save work at the cost of light shining through walls. |
| `translucents` | `true` | Set to `false` to skip lighting water, glass and ice. |
| `drawUnderShaderPacks` | `false` | Set to `true` to draw over a shader pack that lacks support. |
| `fullBright` | `true` | Set to `false` to light surfaces that a mod marked to keep their original color, such as a glowing sign face. |

### Commands

| Command | Effect |
| --- | --- |
| `/luminel status` | Show the active renderer, light counts and timing. |
| `/luminel light <color> [reach] [intensity] [count]` | Place a test light where you're looking. |
| `/luminel segment <color> [length] [reach]` | Lay a strip along the face you're looking at. |
| `/luminel clear` | Remove the test lights. |
| `/luminel backend <id>` | Choose a renderer. |
| `/luminel shadows on\|off` | Toggle shadows. |
| `/luminel translucents on\|off` | Toggle lighting on water, glass and ice. |
| `/luminel halfres auto\|on\|off` | Choose the lighting resolution. |
| `/luminel shaderpacks draw\|skip` | Choose whether to draw over a shader pack. |
| `/luminel fullbright on\|off` | Choose whether marked surfaces keep their original color. |

The last six commands override the file until you restart the game.

## For mod developers

![Orange and cyan strips along the edges of a corridor](docs/images/strips.jpg)
*Each strip is one segment light, however many blocks it spans.*

The same Java 17 API works on every supported version and loader. Mark Luminel as **required**
on CurseForge so the launcher installs it, and [optional in loader metadata](docs/guide.md#1-depending-on-luminel)
so your mod can still run without it. Luminel supplies the API classes at runtime. Leave them out of your jar.

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:1.0.0-alpha.12") }
```

Here's a lamp you can update from a block entity's client tick. Load this class only after you know a
compatible version of Luminel is installed.

```java
/** One lamp per block entity. */
final class LampLight {
    private final LightGroup light = LuminelApi.owner("mymod").newGroup().lease(20);

    /** Update the lamp even when the player is looking away. */
    void tick(double x, double y, double z) {
        light.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));
    }

    /** Start fading out as soon as the block entity goes away. */
    void removed() {
        light.clear();
    }

    /** Use the mod's own glow when Luminel has no active renderer. */
    static boolean drawing() {
        return LuminelApi.drawing();
    }
}
```

A lamp behind the player can still light the wall in front of them. Minecraft can skip rendering that lamp,
so place lights on the client thread during ticks. Each `set` renews the lease. If the chunk unloads and ticks
stop, the light expires after 20 ticks of play. Pausing the game or freezing the level stops the clock.
This example works without a level. In a block entity, use `newGroup(level)` to keep a late tick from lighting
the next world. To fade a halo as this lamp brightens, use
`1 - light.visibility(0)` for the halo's strength.

- [Start with a lamp](docs/guide.md#2-a-lamp-block) or
  [move lights between groups](docs/guide.md#3-strips-and-other-groups-of-lights).
- [Follow a moving object](docs/guide.md#5-lights-that-move). On 1.21.1, Sable ships carry their lamps automatically
  and cast shadows. A lamp can light the dock while the deck keeps its white block light.
- Create contraptions need a pose. Their blocks don't cast shadows. A posed lamp can look dimmer than
  the same lamp on the ground. A later 1.x release may
  [honor stand-in requests on posed lamps](docs/guide.md#5-lights-that-move).
- [Test without Minecraft](docs/guide.md#14-testing-without-the-game) using `luminel-api-testkit`.
- [Move from Veil or LambDynamicLights](docs/migrating.md).

## Building

From the repository root, run `./gradlew build` to build and test every version and loader, then
`node tools/audit.mjs` to check the jars. Use `gradlew.bat` on Windows. Install `glslangValidator`
(`brew install glslang` on macOS) to run the shader compilation tests locally. They run in CI and skip locally
when the tool is missing.

Gradle enables the repository's Git hooks. Each commit runs the repository checks. Run
`.githooks/checker RepoChecks --rules` to list them. Before a push, the hook runs `.githooks/gate` if
the checked-out commit still needs a build and jar audit. To push a branch or tag pointing to another
commit, check out that commit and run the gate on a clean tree first.

See [the development plan](docs/plan.md), [depth benchmarks](docs/depth-benchmarks.md) and
[API release instructions](docs/releasing.md).

## License

Choose the [Apache License 2.0](LICENSE-APACHE) or the [MIT License](LICENSE-MIT).
