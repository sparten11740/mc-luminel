# Luminel in shader packs

A shader pack can light its world with Luminel's lights itself, so they pass through the pack's own lighting, fog,
bloom and tone mapping like a torch's light. Luminel writes each frame's lights into a texture and the pack reads them
through an include. Without this, Luminel could only paint over the pack's finished picture, so by default it draws
nothing under a shader pack. This is version 2 of the contract.

## Adding it to a pack

1. Add one line to `shaders.properties`:

   ```properties
   customTexture.luminelLights = luminel:lights
   ```

   Without Luminel installed, Iris binds its missing texture instead and the include returns no light.

2. Copy [luminel.glsl](luminel.glsl) (CC0, also in every Luminel jar under `assets/luminel/shaderpack/`) into the
   pack and include it in the programs that light surfaces: `#include "/lib/luminel.glsl"`. It declares the sampler
   `luminelLights`, so the name in the properties line is fixed. It needs GLSL 3.30, though under Iris 1.8 it also
   compiled in a `#version 120` program.

3. Add Luminel's light to your block light, before it is multiplied by the surface's colour, in every program that
   lights surfaces (translucent ones too, if they keep their own copy):

   ```glsl
   blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
   ```

   `playerPos` is the surface's position relative to the camera in world axes, in blocks
   (`(gbufferModelViewInverse * viewPos).xyz`). `worldNormal` is its unit normal in world axes
   (`mat3(gbufferModelViewInverse) * viewNormal`).

## The include

`luminelLight` returns the light that Luminel's lights give the surface, worked out with the same maths as Luminel's
own renderer. The result is linear RGB with Rec. 709 (sRGB) primaries, where 1 is what a white light at full intensity
gives a surface facing it, right at the light: the game's brightest block light, level 15. So scale it as you scale
level-15 block light, and convert it if your pack works in another space. Overlapping lights add up, and tone mapping
is up to the pack.

`luminelPresent()` says whether Luminel is handing the pack its lights this frame, and `luminelLightCount()` how many
there are. Each pixel tests at most 32 lights; define `LUMINEL_MOST_LIGHTS_A_PIXEL` lower before the include for a
lighter profile.

Luminel checks the pack's custom textures through Iris. When `luminelLights` names `luminel:lights`, Luminel's
`shaderpack` backend writes the texture before the level is drawn each frame, Luminel's own pass stays off, and mods
are told light is being drawn. Every kind of light reaches the pack, spot lights with their cones, but no shadows.

## The texture

`luminel:lights` is RGBA8, 256 texels wide. Each texel holds a 32-bit word, `r | g << 8 | b << 16 | a << 24` with
each channel read back as `round(channel * 255)`, and word `i` is texel `(i % 256, i / 256)`. Floats are the word's
bits (`uintBitsToFloat`), counts are unsigned integers.
Only the header sits at fixed places:

| Word | Contents |
|---|---|
| 0 | magic, `0x4C4E4D4C` |
| 1 | contract version, 2 |
| 2 | number of lights, at most 256 |
| 3, 4 | first word of the lights, and words per light (17) |
| 5, 6, 7 | first word of the tiles, words per tile (9), and most lights per tile (32) |
| 8, 9 | the tile grid's columns and rows |
| 10 to 13 | the grid's rectangle in view slopes: least x, least y, most x, most y |
| 14 to 25 | the view: a rotation (three columns) and a translation, from camera-relative positions to view space |
| 26 | frame number |

A light is 17 words, in Luminel's ranking order: one end (0 to 2), reach (3), the other end (4 to 6, the same as the
first for a point or spot light), intensity (7), linear colour (8 to 10), fade (11), the unit vector it faces, or zero
(12 to 14), and the cosines of a spot light's outer and inner half-angles (15, 16), -1 for any other light. A spot
light shines from its first end along the way it faces. Positions are relative to the camera, in world axes and
blocks.

A tile is a count followed by up to 32 light indices, a byte each, four to a word, low byte first. To find a
position's tile, transform `playerPos` by the header's view, divide `xy` by `max(-z, 1e-4)`, and place the result in
the grid's rectangle, clamped to the edge. The lookup uses Luminel's view, so it doesn't depend on the pack's
resolution, render scale or jitter.

## Packs patched on the player's machine

Luminel for Shader Packs is an optional jar, one per loader, that adds the contract to these releases as Modrinth
serves them:

| Pack | Release | Where the light is added | Colour space | Scale |
|---|---|---|---|---|
| Photon | v1.4 | `get_diffuse_lighting`, with the block light | linear, Rec. 2020 | `blocklight_scale` x 2.0 |
| MakeUp Ultra Fast | 9.6 | `realLight`, in the solid and water programs | sRGB-encoded | 0.65 |

The scales make a torch-coloured Luminel light look like a torch in that pack. On macOS, Iris runs Photon only with
`SHADOW`, `CLOUD_SHADOWS`, `SHADOW_COLOR` and `SH_SKYLIGHT` off.

The player installs Luminel, Iris and the jar, puts the pack's zip in `shaderpacks` and starts the game. A patched
copy appears next to it, named after the zip plus " + Luminel", and the zip itself is never changed. Any other release
gets no copy, and the log says so. Each patch is a small text file that checks the zip's SHA-256, adds Luminel's
include with a short file of its own, and edits a few lines found by exact match. It carries none of the pack's code
beyond those lines. Photon's licence allows changes for personal use and MakeUp is LGPL 3.0; the copy stays on the
player's machine.

## Not yet

Shadows and a compile-time `#define LUMINEL` are not part of the contract yet. A change that would break existing
packs will use a new texture name; `luminel:lights` itself only ever grows. The version 2 include reads version 1
textures too, while a version 1 include draws a spot light without its cone, lighting everything in front of it.
