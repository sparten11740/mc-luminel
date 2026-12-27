# Colored Lights for Simply Light

This pack gives [Simply Light](https://www.curseforge.com/minecraft/mc-mods/simply-light) lamps colored light.
A red lamp gives red light, and a lamp that's switched off stays dark. Light levels and mob spawning stay the same.

Black, gray and light gray lamps have no color to give, so the pack leaves them alone. They keep their normal light.

## Install the pack

You need [Luminel](../../README.md) and Simply Light. The same zip works on every Minecraft version that has both mods.

In Simply Light for 1.20.1, only full blocks come in different colors. The other lamps are white, so they give white
light.

1. Zip what's inside the `pack` folder.
2. Put the zip in your `resourcepacks` folder.
3. Turn on the pack under **Options → Resource Packs**.

## Change a color

Edit the list at the top of `generate.mjs`. Then run `node light-packs/simply-light/generate.mjs` to write
[the light file](../../docs/light-files.md) again.

Simply Light's author didn't make this pack. It contains nothing from the mod.
