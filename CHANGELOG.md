# Changelog

## 1.8.0 (unreleased)

### For players

- **The first start after the update can take a minute or more on NVIDIA cards,** as the shaders have changed. This
  should only happen once.
- **If you use Luminel for Shader Packs, update it too.** Otherwise some lights look too dim with Photon and MakeUp.

### For mod authors

- **`falloff` makes a point or spot light brighter far from the lamp.** So far, only 11% of the light was left halfway
  to its reach. Lower `falloff` from 1 to get up to 56% there. The lamp itself doesn't get brighter, except with Veil,
  and lights that don't use it look as before. If you raised `countsAs` to light the far end, lower it again, or your
  light looks washed out.
- Raise your minimum version to 1.8.0 only if you use it.

### For shader pack authors

- **Copy the new `luminel.glsl` to support `falloff`.** It also works with older versions of Luminel. If you keep your
  old copy, every light has the usual falloff.

## 1.7.0 (2026-12-26)

### For players

- Fixed a crash on **Fabric 26.4 and 26.4.1**. If another mod drew something in the world, like a waypoint, your game
  could crash as soon as a colored light was nearby. You didn't even have to see it. Every Luminel release for 26.4
  had this bug, but only with Improved Transparency off (the default).
- On **26.3 and up** with Improved Transparency, rain no longer leaves dark streaks in spotlight beams, and the beams
  no longer shine through players.
- The loading screen used to tell you twice that Luminel was compiling shaders. Fixed on Forge and on NeoForge
  before 26.2.

### For mod authors

- **`SpotLight.reach` now goes up to 96 blocks.** If you already pass more than the old limit of 32, your spotlights
  will shine farther automatically. Pass 32 to keep the old range.
- Wider cones don't reach as far. Spotlights still stop at 32 blocks with shadows off, under a shader pack or with
  Veil. Point and segment lights always stop at 32.
- Beyond 32 blocks, a lamp needs a lot of space for shadows. It stays dark until there's room. Check the guide
  to see how many lamps fit.
- On older versions of Luminel, passing more than 32 still gives you 32 blocks and no error. If your mod needs
  the extra range, require Luminel 1.7.0 or later.
- On **Fabric 26.4**, `renderPass()` in Fabric API's level render events now gives you an open pass with or without
  Luminel's lights. You don't need to change anything unless you listen to `END_MAIN` in your own phase after the
  default one. By then, Luminel may have closed the pass.

## 1.6.0 (2026-12-25)

Spotlights can now project images and shine much farther, and you can see their beams in the air.

### For players

- **You can see a spotlight's beam in the air,** like a searchlight in fog. Mods can turn this on for their spotlights.
  Solid blocks and closed doors stop the beam, while fences and iron bars let it through. Stained glass colors it and
  fog dims it. You can turn beams off in Luminel's settings. On 26.3 and later with Improved Transparency, rain in
  front of a beam shows up as dark streaks at night. With water or stained glass in view, beams also shine faintly
  through players there.
- **Spotlights can project images.** Mods can use a spotlight like a slide projector. The image shapes the beam in the
  air, too. If the image comes from a file, you can replace it with a resource pack.
- **Spotlights can shine up to 96 blocks,** three times as far as before. Mods can light a whole stadium with a few
  lamps. They don't shine through walls, even far away from you.
- **Minecraft 26.4.1 with NeoForge** (beta). Use the 26.4 file for both versions. Fabric still has its own file for
  26.4.1.
- **Mobs keep their colors next to lamps outdoors.** Under the open sky, a black sheep next to a lantern used to look
  brown.
- **Slabs and stairs now use the light from the block they're in.** The tops of slabs used to pick up light from the
  block above.
- **Very long light strips no longer have black specks at the ends** when they lie flat against a wall.
- **The first start is much faster on NVIDIA cards.** After some updates, your graphics driver has to compile Luminel's
  shaders again. On an RTX 5090 laptop, that took 160 seconds on 26.3 and now takes about 60. Older versions are faster
  too, and so is 26.4 if you use OpenGL.
- **The loading screen shows what's going on.** While the shaders compile, you can see how far along they are. It takes
  a little longer if you use a mod that puts images in spotlights.
- **Fewer shaders to compile on 1.21.11** unless you play with Fabulous graphics. If you switch to Fabulous later, a
  screen shows the rest compiling once. You can press Esc and keep playing.

### For mod and shader pack authors

- **`SpotLight.mask(SpotMask)`** puts an image in front of a spotlight. You can load the image from a file or create it
  in code. Create the mask by the end of client setup so Luminel can compile its shaders behind the loading screen.
- **`SpotLight.haze(float)`** makes the beam visible in the air. Values range from 0 (clear) to 1 (dense fog).
- **`SpotLight.lens(float)`** lets the beam start as wide as the lamp instead of at a point.
- **`LuminelApi.status().spotMasks()` and `.haze()`** tell you whether Luminel is drawing masks and beams right now.
  You can use these checks to decide when to draw your own.
- **Shader packs with Luminel support** draw neither masks nor beams. The same goes for the Veil backend. If a player
  forces Luminel's lights over another pack, masks work but beams don't.
- **`luminel.glsl`** has a fix for black specks at the ends of long strips. Update your copy if your pack includes it.
- **Lights that use none of this cost nothing extra** that we could measure. On an RTX 5090 laptop at 1080p, one beam in
  view makes a frame 0.13 ms longer. Eight make it 0.25 ms longer, and forty 0.8 ms. In a typical scene, eight masks add
  0.02 ms. In a scene with hundreds of lights, one mask in view adds 0.6 ms.
- **The test kit's `Status`** now has `spotMasks(boolean)` and `haze(boolean)` so you can test your fallback.
- **Mods built for 1.0 to 1.5 still work.** Raise your minimum to 1.6.0 only if you use masks, `haze` or `lens`.

## 1.5.2 (2026-12-24)

Fixes black patches near lights on some graphics cards.

### For players

- **No more black patches around some lights.** On some graphics cards, walls and the ground near a light such as a neon
  sign could turn completely black, in shadows by day and probably over much larger areas at night. We got the report
  from a player with a GTX 1050.
- **The first start after the update can take a minute or more on NVIDIA cards,** as the shaders have changed. This
  should only happen once.

### For mod and shader pack authors

- The Java API hasn't changed. You can keep your current minimum Luminel version.

## 1.5.1 (2026-12-24)

Shadows now keep up with a light you carry.

### For players

- **Shadows follow a light you carry, even at low frame rates.** At around 30 fps they used to stand still while you
  walked, and walls you passed could stay dark until you stopped. Fast-turning spotlights had the same problem. Lights
  that stand still look the same as before.

### For mod and shader pack authors

- The Java API hasn't changed. You can keep your current minimum Luminel version.
- This affects lights that move every frame, for example through a pose. You don't need to change anything.
- A light can still keep old shadows for too long if its reach changes all the time.

## 1.5.0 (2026-12-23)

Lighting runs faster at the default setting for 1080p. Bright lights no longer wash out mobs and players.

### For players

- **When you break a block, the pieces look like the block they came from.** In a strong beam, like the one from a
  headlamp, the pieces used to look dull and gray against a bright wall. Luminel's lamps now light the pieces even if
  there's a torch nearby.
- **Mobs and players keep their texture right next to a bright light.** Up close, they used to turn one flat color. They
  look a bit darker there than before, and so do plants. A mob standing on a dark slab right by a light can still show a
  faint line.
- **Faster lighting.** We compared 1.5.0 with 1.4.0 in a room full of strip lights at 1080p on an RTX 5090 laptop
  running Minecraft 1.21.11. At every 2nd pixel, the default at 1080p, the lighting pass took 10% less time and the
  whole frame took 3% less. At every 4th pixel, the lighting pass took 17% less time and the whole frame took 5% less.
  Fields of plants take about 0.01 ms longer per frame. There's no speedup with **Light Detail** set to **Full**.
- **On NVIDIA cards, the first start after the update can take a minute or more.** This should only happen once. If
  **every** start takes that long, the driver's shader cache may be full. On Windows, close the game and delete the
  contents of `%LOCALAPPDATA%\NVIDIA\GLCache`.

### For mod and shader pack authors

- The Java API hasn't changed. You can keep your current minimum Luminel version.
- If Minecraft's particle shader draws your mod's particles, strong light now affects them the same way it affects
  pieces of broken blocks. This applies to particles on the block atlas and, in Minecraft 1.21.11 and later, the item
  atlas. Particles that glow by themselves keep their look.

## 1.4.1 (2026-12-23)

Two fixes for Minecraft 26.1 and later. Older versions haven't changed.

- **Boats no longer crash the game.** On **26.4 and 26.4.1** with **Vulkan**, which Minecraft uses there by default, the
  game crashed when a boat and water, ice or stained glass were in view while any Luminel light was on, even one out of
  sight. With OpenGL, water showed inside the boat. **Improved Transparency** wasn't affected.
- **Players and slimes keep their texture in colored light.** On **26.1 and later**, player skins and slimes looked pale
  and flat near a light, and a mod's glow could vanish in front of a player. With Improved Transparency on 26.3 and
  later, both still happen, because Minecraft draws players together with water there.

## 1.4.0 (2026-12-22)

Luminel has a settings screen now, and lighting runs a lot faster at 1440p and 4K. Mods built for 1.x still work.

### For players

- **A settings screen.** Run `/luminel settings`, or open it from the mod list (on Fabric, that needs Mod Menu). You can
  change the light detail, the number of lights, shadows, the light on water and glass, and a few more. You see each
  change right away, and Luminel saves it to `config/luminel.json`.
- **Faster at 1440p and 4K.** Luminel now matches the light detail to your window. It works the light out at every 2nd
  pixel at 1080p as before, at every 3rd at 1440p and at every 4th at 4K, and fills in the rest. We tested a base packed
  with light blocks on an RTX 5090 laptop running Minecraft 1.21.11. The lighting pass took 36% less time at 1440p and
  40% less at 4K than at every 2nd pixel, which 1.3.0 used. At 1080p, nothing changes unless you pick a lower detail
  yourself.
- **You choose the detail.** Set **Light Detail** on the settings screen, or run `/luminel detail` with `auto`, `full`,
  `half`, `third` or `quarter`. Plants can look a little softer at a third and a quarter. Your old `halfResolution`
  setting still counts.
- **The first start after the update can take longer.** On NVIDIA cards, that can be a minute or more, while the driver
  prepares the changed shaders. After that, the game starts as fast as before.
- Fixed small dark notches where a floor meets a wall of a different color.
- Fixed Luminel's F3 line showing on Forge for Minecraft 1.20.1 while the debug screen was closed.

### For mod and shader pack authors

- The Java API hasn't changed. You can keep your current minimum Luminel version.

## 1.3.0 (2026-12-22)

Lighting takes less GPU time, especially if your base is full of light blocks. Lamps set into floors and walls now light
up nearby surfaces. Mods built for 1.x still work.

### For players

- **Half resolution at every window size.** With `"halfResolution": "auto"`, Luminel now renders lighting at half
  resolution even in small windows. It used to do this only above about two million pixels. Edges and lamp faces stay
  sharp. Block textures can look a little soft in dim colored light. For full resolution, set `"halfResolution": "off"`
  in `config/luminel.json`. To try full resolution until you restart, run `/luminel halfres off`.
- **Busy bases run faster.** Light from glowstone, froglights, sea lanterns or copper bulbs set into floors and walls
  takes a lot less GPU time. We tested a base packed with light blocks on an RTX 5090 laptop running Minecraft
  1.21.11. The lighting pass took 30% less time at full resolution and 57% less at half resolution. If you use OpenGL
  on an NVIDIA GPU, the lighting pass is also faster with lots of lights in Minecraft 26.2 and older.
- **Fewer stutters with OpenGL.** In Minecraft versions before 26.2, the game no longer waits for the GPU when Luminel
  updates its light textures. Flying past lots of lights feels smoother, especially on macOS.
- **Lamps in floors and walls shine from every open face.** With shadows on, light from a floor of sea lanterns used to
  cut off partway up the wall. A lamp set into a stone floor lit only what was almost directly above it. This bug
  affected every release since 1.0.0.
- **The same scene keeps the same lights.** When there are more lights than Luminel can draw at once, it picks the ones
  that contribute the most light. In a still scene, it settles on the same lights within about a second, regardless of
  load order.
- **Hide Luminel's F3 line.** Run `/luminel debugline off` to keep the rest of the debug screen without it. Luminel
  saves the choice to `config/luminel.json`.
- Fixed a bug that sometimes cut off a lamp's light just past the corner of its block.
- Fixed Luminel's F3 line running over Minecraft's own debug lines on 1.21.11 to 26.3.

### For mod and shader pack authors

- The Java API hasn't changed. You can keep your current minimum Luminel version.
- `/luminel status` still uses the same wording. With the default setting, you'll now see `half resolution auto, in use`
  at any window size while Luminel draws lights. Small windows used to show `not in use`.
- The shader pack include `luminel.glsl` now does less work for point lights and gives the same results. Copy the new
  file to get the speed-up. The contract stays at version 3.

## 1.2.6 (2026-12-19)

Fixed a crash when Luminel drew a light using **OpenGL** on **Minecraft 26.4** (Fabric and NeoForge)
and **26.4.1** (Fabric). The crash could happen with **Improved Transparency** on or off.
Vulkan and earlier Minecraft versions are unaffected.

## 1.2.5 (2026-12-19)

Luminel now supports **Minecraft 26.1 and 26.1.1** on **Fabric** and **NeoForge** (beta).
Use the **26.1.2 jar** for your loader on all three versions. Install the matching Fabric API or
NeoForge for your Minecraft version.

## 1.2.4 (2026-12-19)

Fixed missing colored light from resource packs on **Fabric** for **Minecraft 26.4 and 26.4.1**.
With **Improved Transparency** enabled, the built-in **Luminel: colored vanilla lights** pack and
other packs now light up blocks, items and entities even when no other mod is drawing a light.

## 1.2.3 (2026-12-19)

Fixed a crash on **Fabric** for **Minecraft 26.4 and 26.4.1** when Luminel drew a light with
**Improved Transparency** enabled. You can now turn the setting on while a light is visible.

## 1.2.2 (2026-12-18)

On **Minecraft 1.20.1** with **Forge, NeoForge or Fabric**, the screen could go almost black for a few frames
when a mod drew a glow while the HUD and a Luminel light were visible. This is now fixed.
Minecraft 1.21.1 and later were unaffected.

## 1.2.1 (2026-12-17)

On **Minecraft 1.20.1** with **Forge or NeoForge**, Luminel now detects shader packs enabled through **Oculus**.
By default, Luminel no longer draws its lights over the pack. To turn that lighting back on until you restart
Minecraft, run `/luminel shaderpacks draw`.

## 1.2.0 (2026-12-17)

Luminel now supports **Minecraft 26.4** on **Fabric** and **NeoForge** (beta), and **26.4.1** on **Fabric**.
Use Java 25. On Fabric, install Fabric Loader 0.20.0 or later and Fabric API for your Minecraft version.

On **Minecraft 1.20.1**, the same **Forge jar** now loads on **Forge 47.1 or newer** and **NeoForge 47.1**.

## 1.1.0 (2026-12-17)

Luminel now supports **Minecraft 1.20.1** on **Forge** and **Fabric**. Install the matching client jar
with Java 17 and either Forge 47.4.28 or newer, or Fabric with Fabric API 0.92.12 or newer.

To try it, enable **Luminel: colored vanilla lights** under **Options → Resource Packs** and hold a soul
torch near a wall. You can also aim at a wall and run `/luminel light red`, then `/luminel clear`.

The Java API remains compatible with 1.0.0. The optional Luminel for Shader Packs add-on still requires
Minecraft 1.21.1 or later.

## 1.0.0 (2026-12-15)

Luminel lets mods and resource packs add colored light to Minecraft. A soul lantern can cast a cyan glow
across a room, a single strip can light a whole corridor, and a flashlight can follow your aim.
Minecraft's light levels and mob spawning stay the same.

### For players

Choose the client jar for **Fabric or NeoForge** and Minecraft **1.21.1, 1.21.11, 26.1.2, 26.2 or 26.3**.
On Fabric, install Fabric API too. A mod or resource pack supplies the lights. No shader pack is required.

- **Try it in a vanilla world.** Enable **Luminel: colored vanilla lights** under **Options → Resource Packs**.
  Hold a torch, drop a lantern or watch a glow squid light up the water.
- **Watch the shadows move.** Carry a torch past a staircase. Shine it through a stained glass window
  to see the light change color.
- **Place a test light.** Look at a wall and run `/luminel light red`. Use `/luminel clear` to remove it.
- **Using Iris?** The optional
  [Luminel for Shader Packs](https://github.com/sparten11740/mc-luminel/tree/v1.0.0/luminel-packs)
  add-on lets Photon v1.4 and MakeUp Ultra Fast 9.6 apply their own fog and bloom to Luminel's lights.

### For mod and resource pack authors

- Give blocks, held items, dropped items and mobs their own colors with
  [JSON light files](https://github.com/sparten11740/mc-luminel/blob/v1.0.0/docs/light-files.md).
- Use the [Java 17 API](https://github.com/sparten11740/mc-luminel/blob/v1.0.0/docs/guide.md) to place point,
  segment and spot lights. Update them on client ticks, even when the lamp is out of view.
- Test your lighting code without launching Minecraft. Use `luminel-api` and `luminel-api-testkit` at the
  same version.
