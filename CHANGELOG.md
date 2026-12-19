# Changelog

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
