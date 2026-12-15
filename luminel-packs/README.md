# Luminel for Shader Packs

This optional add-on lets **Photon v1.4** and **MakeUp Ultra Fast 9.6** draw [Luminel's lights](../README.md)
with their own fog and bloom. It creates a copy of the pack on your computer and leaves the original zip intact.

## Set up the pack

1. Install Luminel, Iris and the **Luminel for Shader Packs** jar for your loader.
2. Download one of the releases above from Modrinth. Put the original zip in your game's `shaderpacks` folder.
3. Start Minecraft. In Iris, select the copy ending in `+ Luminel`.

If the copy is missing, check the game log and the version you downloaded. The add-on recognizes only
the exact zips for those two releases. On macOS, turn off `SHADOW`, `CLOUD_SHADOWS`, `SHADOW_COLOR`
and `SH_SKYLIGHT` to run Photon in Iris.

## Other shader packs

Packs that already support Luminel work without the add-on. With other packs, Luminel steps aside by
default so mods can draw their own glow. Try `/luminel shaderpacks draw` to add light over the finished
picture. The pack's fog and bloom won't apply to that light. Use `/luminel shaderpacks skip` to turn it off.

If you write a shader pack, you can [add Luminel support directly](../docs/shader-packs.md).
