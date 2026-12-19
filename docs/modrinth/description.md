**Luminel is a client-side library that allows mods and resource packs to add colored lighting to Minecraft.**

## Try it in a vanilla world

1. Install Luminel on your client for your Minecraft version and loader
2. Open **Options → Resource Packs** and enable **Luminel: colored vanilla lights**
3. At night, walk past a wall with a torch in your hand. Switch to a soul lantern to see the color change

If another mod uses Luminel, you don't need to enable the built-in resource pack. The mod provides its own lights. 

You can also aim at a wall and run `/luminel light red` to try a light without the resource pack. Run `/luminel clear` to remove test lights

## What to expect

- Light is tinted by stained glass
- Blocks (including stairs, slabs and doors) cast soft shadows
- A dropped lantern lights the ground
- Glow squids light the water around them
- Minecraft’s light levels stay the same, so mob spawning is not affected

Luminel works without a shader pack. When an unsupported shader pack is active, Luminel disables its lighting by default. The optional **Luminel for Shader Packs** add-on supports select versions of Photon and MakeUp Ultra Fast.

## For mod and resource pack authors

Give a block, item, or mob its own light color with a [JSON file](https://github.com/sparten11740/mc-luminel/blob/main/docs/light-files.md) in your resource pack under `assets/<namespace>/luminel/lights/`. For more advanced lighting, such as a flashlight that follows the player's aim or a light that changes shape, use the Java API.

The same Java 17 API works across supported Minecraft versions and loaders. Luminel provides the API classes at runtime, so leave them out of your jar. See [the integration guide](https://github.com/sparten11740/mc-luminel/blob/main/docs/guide.md) for examples.
