# <img src="docs/branding/icon.gif" width="48" height="48" align="absmiddle" alt=""> Luminel

Luminel is a library mod that lets other mods add colored lighting to Minecraft. A soul lantern can wash a wall
in cyan, a strip of orange light can run the length of a corridor, and a flashlight can follow the player's aim.

You can [try Luminel on its own](#for-players) with the built-in resource pack or a single command.

![Two pillars casting shadows across a room lit in magenta and cyan](docs/images/room.jpg)
*Each pillar casts two shadows. Block the magenta light and the cyan light still reaches the floor.*

**Luminel 1.6.0 · Client only**

| Minecraft | Loaders |
| --- | --- |
| 1.20.1 | Forge 47.1+, NeoForge 47.1+ or Fabric with Fabric API 0.92.12+ |
| 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3 | NeoForge or Fabric with Fabric API |
| 26.1, 26.1.1, 26.4 and 26.4.1 | NeoForge (beta) or Fabric with Fabric API |

On Minecraft 1.20.1, use the **Forge jar** for both Forge and NeoForge.
On Minecraft 26.1, 26.1.1 and 26.1.2, use the **26.1.2 jar** for your loader.
On Minecraft 26.4.1, use the **26.4 jar** for NeoForge and the **26.4.1 jar** for Fabric.
On Minecraft 26.4 and 26.4.1, use Java 25. Fabric requires Loader 0.20.0 or later and the matching Fabric API.

The optional Luminel for Shader Packs mod requires Minecraft 1.21.1 or later.

## For players

Install the Luminel jar for your Minecraft version and loader on the client. A mod or resource pack supplies
the lights. To see the effect in a vanilla world, turn on **Luminel: colored vanilla lights** under
**Options → Resource Packs**. You can also aim at a wall and run `/luminel light red`. Use `/luminel clear`
to remove the test light.

Luminel's renderer draws up to 256 lights at once. Slabs, stairs and doors cast soft shadows. Stained glass
tints the light that passes through it. Water, ice, particles and the hand you see in first person can pick up
the color too. The game's light levels and mob spawning stay the same.

Using Iris? See [Luminel for Shader Packs](luminel-packs/README.md) for supported packs and setup.

### Colored vanilla lights

![Torches, lanterns and froglights lighting a white floor at night](docs/images/block-lights.jpg)
*With the built-in pack on, you can tell the lanterns apart by the light they cast.*

The pack also lights the ground around a torch in your hand, a dropped lantern, a blaze or a glow squid.
To give your own blocks, items or mobs a color, add a [light file](docs/light-files.md) to a resource pack.

### Settings

Run `/luminel settings` to open the settings screen. You can also get there from the mod list. On NeoForge and Forge,
pick Luminel and click **Config**. On Fabric, install [Mod Menu](https://modrinth.com/mod/modmenu) and click the
button on Luminel's icon. You see each change in the world behind the screen right away.

Luminel saves what you change there to `config/luminel.json`. You can edit the file yourself too. Restart the game
afterwards.

| Setting | Default | What to change |
| --- | --- | --- |
| `backend` | `"auto"` | Use `"none"` to switch lighting off. On 1.21.1 without Iris, `"veil"` uses Veil 4.3 or later in the 4.x series. |
| `maxLights` | `"auto"` | Set a positive integer to draw fewer lights in crowded scenes. |
| `lightDetail` | `"auto"` | To save GPU time, Luminel works out the light for some of the pixels and fills in the rest. `"half"` takes every 2nd pixel of every 2nd row, `"third"` every 3rd, `"quarter"` every 4th and `"full"` all of them. `"auto"` goes by your window: half at 1080p, a third at 1440p and a quarter at 4K. Edges stay sharp. In dim colored light, textures can look a little soft. |
| `shadows` | `true` | Set to `false` to save work at the cost of light shining through walls. |
| `translucents` | `true` | Set to `false` to skip lighting water, glass and ice. |
| `beams` | `true` | Set to `false` to hide the beams of spotlights in the air. |
| `drawUnderShaderPacks` | `false` | Set to `true` to draw over a shader pack that lacks support. |
| `fullBright` | `true` | Set to `false` to light surfaces that a mod marked to keep their original color, such as a glowing sign face. |
| `debugLine` | `true` | Set to `false` to hide Luminel's line on the F3 debug screen, or run `/luminel debugline off`. |

### Commands

| Command | Effect |
| --- | --- |
| `/luminel settings` | Open the settings screen. |
| `/luminel status` | Show the active renderer, light counts and timing. |
| `/luminel light <color> [reach] [intensity] [count]` | Place a test light where you're looking. |
| `/luminel segment <color> [length] [reach]` | Lay a strip along the face you're looking at. |
| `/luminel clear` | Remove the test lights. |
| `/luminel backend <id>` | Choose a renderer. |
| `/luminel shadows on\|off` | Toggle shadows. |
| `/luminel translucents on\|off` | Toggle lighting on water, glass and ice. |
| `/luminel beams on\|off` | Toggle the beams of spotlights in the air. |
| `/luminel detail auto\|full\|half\|third\|quarter` | Choose how many pixels Luminel works the light out for. |
| `/luminel shaderpacks draw\|skip` | Choose whether to draw over a shader pack. |
| `/luminel fullbright on\|off` | Choose whether marked surfaces keep their original color. |
| `/luminel debugline on\|off` | Show or hide Luminel's line on the F3 debug screen. |

`backend`, `shadows`, `translucents`, `beams`, `detail`, `shaderpacks` and `fullbright` override the file until you
restart the game. `debugline` saves its choice to the file. The settings screen shows what a command changed, but saves only
what you change on the screen.

Older versions called `lightDetail` `halfResolution`. If your file still has only that, `"off"` gives you full and
`"on"` gives you half. `/luminel halfres auto|on|off` still works too.

## For mod developers

<table>
<tr>
<td><img src="docs/images/lamp.jpg" width="280" alt="Three quartz pillars cast shadows on the wall behind them"></td>
<td>

**Point light.** A lamp shines in all directions. In this example, its warm light fades to zero at 14 blocks.

```java
group.set(PointLight.at(x, y, z).color(0xFFAA33).reach(14));
```

</td>
</tr>
<tr>
<td><img src="docs/images/strips.jpg" width="280" alt="Orange ceiling strips and cyan floor strips in a corridor"></td>
<td>

**Segment light.** Set the two ends of a strip. Each straight run counts as one light, even down a long corridor.

```java
group.set(SegmentLight.between(x1, y1, z1, x2, y2, z2).color(0x33DDFF));
```

</td>
</tr>
<tr>
<td><img src="docs/images/spot-lights.jpg" width="280" alt="Red, green and blue beams overlap on a wall"></td>
<td>

**Spot light.** Aim the beam and set how soft its edge is. Here it starts to fade 12° off center and ends at 25°.

```java
group.set(SpotLight.at(x, y, z).aim(0, 0, -1).cone(12, 25));
```

</td>
</tr>
</table>

The same Java 17 API works on every supported version and loader. Mark Luminel as **required**
on CurseForge so the launcher installs it, and [optional in loader metadata](docs/guide.md#1-depending-on-luminel)
so your mod can still run without it. Luminel supplies the API classes at runtime. Leave them out of your jar.

```kotlin
dependencies { compileOnly("dev.luminel:luminel-api:1.0.0") }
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

See [the development plan](docs/plan.md), [depth benchmarks](docs/depth-benchmarks.md),
[release instructions](docs/releasing.md) and the [changelog](CHANGELOG.md).

## License

Choose the [Apache License 2.0](LICENSE-APACHE) or the [MIT License](LICENSE-MIT).

Not an official Minecraft product. Not approved by or associated with Mojang or Microsoft.
