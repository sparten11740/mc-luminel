# Luminel in shader packs

A shader pack can light its world with Luminel's lights itself, so they pass through the pack's own lighting, fog,
bloom and tone mapping like a torch's light. Luminel writes each frame's lights into a texture and the pack reads them
through an include. Without this, Luminel could only paint over the pack's finished picture, so by default it draws
nothing under a shader pack. This is version 3 of the contract.

![A red and a blue light on the floor of a dark room](images/shader-pack.jpg)
*Luminel's test pack draws a red and a blue light inside its own lighting, bloom and all.*

## Adding it to a pack

1. Add one line to `shaders.properties`:

   ```properties
   customTexture.luminelLights = luminel:lights
   ```

   Without Luminel installed, Iris binds its missing texture instead and the include returns no light.

2. Copy [luminel.glsl](luminel.glsl) (CC0, also in every Luminel jar under `assets/luminel/shaderpack/`) into the
   pack and include it in the programs that light surfaces: `#include "/lib/luminel.glsl"`. It declares the sampler
   `luminelLights`, so the name in the properties line is fixed. It needs GLSL 3.30.

3. Add Luminel's light to your block light, before it is multiplied by the surface's colour, in every program that
   lights surfaces, translucent ones too:

   ```glsl
   blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
   ```

   `playerPos` is the surface's position relative to the camera in world axes, in blocks
   (`(gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz`), and `worldNormal` its unit normal in world axes
   (`mat3(gbufferModelViewInverse) * viewNormal`).

## The include

`luminelLight` returns the light Luminel's lights give the surface, by the same maths as Luminel's own renderer:
linear RGB with Rec. 709 (sRGB) primaries, where 1 is what a white light at full intensity gives a surface facing it,
right at the light, as the game's brightest block light, level 15, does. Scale it as you scale level-15 block light,
and convert it if your pack works in another space. Overlapping lights add up; tone mapping is up to the pack.

`luminelPresent()` says whether Luminel hands the pack lights this frame, and `luminelLightCount()` how many. Each
pixel tests at most 32 lights; define `LUMINEL_MOST_LIGHTS_A_PIXEL` lower before the include for a lighter profile.

When the pack's `luminelLights` names `luminel:lights`, Luminel writes the texture before the level is drawn each
frame, its own pass stays off, and mods are told light is drawn. Every kind of light reaches the pack, spot lights
with their cones and segments with their colour running from one end to the other, but no shadows.

## The texture

The include reads it for you; this is for a pack that reads it itself. `luminel:lights` is RGBA8, 256 texels wide.
Each texel holds a 32-bit word, `r | g << 8 | b << 16 | a << 24` with each channel read back as
`round(channel * 255)`, and word `i` is texel `(i % 256, i / 256)`. Floats are the word's bits (`uintBitsToFloat`),
counts unsigned integers. Only the header sits at fixed places:

| Word | Contents |
|---|---|
| 0 | magic, `0x4C4E4D4C` |
| 1 | contract version, 3 |
| 2 | number of lights, at most 256 |
| 3, 4 | first word of the lights, and words per light (20) |
| 5, 6, 7 | first word of the tiles, words per tile (9), and most lights per tile (32) |
| 8, 9 | the tile grid's columns and rows |
| 10 to 13 | the grid's rectangle in view slopes: least x, least y, most x, most y |
| 14 to 25 | the view: a rotation (three columns) and a translation, from camera-relative positions to view space |
| 26 | frame number |

A light is 20 words, in Luminel's ranking order: one end (0 to 2), reach (3), the other end (4 to 6, the same as the
first for a point or spot light), intensity (7, as Luminel draws it: the light's own times 0.6), linear colour (8 to
10), fade (11), the unit vector it faces, or zero (12 to 14), the cosines of a spot light's outer and inner
half-angles (15, 16), -1 for any other light, and the linear colour at the other end (17 to 19). A spot light shines
from its first end along the way it faces. A segment's colour may run from one end to the other: a position takes the
colour of the segment's point nearest it, mixed straight between the two ends' (the same for every other light).
Positions are relative to the camera, in world axes and blocks.

A tile is a count followed by up to 32 light indices, a byte each, four to a word, low byte first. To find a
position's tile, transform `playerPos` by the header's view, divide `xy` by `max(-z, 1e-4)`, and place the result in
the grid's rectangle, clamped to the edge.

## Packs patched on the player's machine

Luminel for Shader Packs is an optional jar, one per loader, that adds the contract to these releases as Modrinth
serves them:

| Pack | Release | Where the light is added | Colour space | Scale | Terms |
|---|---|---|---|---|---|
| Photon | v1.4 | `get_diffuse_lighting`, with the block light | linear, Rec. 2020 | `blocklight_scale` x 2.0 | changes for personal use, by its licence |
| MakeUp Ultra Fast | 9.6 | `realLight`, in the solid and water programs | sRGB-encoded | 0.65 | LGPL 3.0 |
| BSL | v10.1.8, held | `GetLighting`, with the block light | linear, Rec. 709 | `BLOCKLIGHT_I`² x 4.4 | changes for personal use, by its Modrinth page (read 23 Nov 2026); held until its author permits publishing a modified version |

BSL's patch is held: the jar players get leaves it out until its author's permission comes, and only Luminel's own
development runs apply it.

The scales make a torch-coloured Luminel light look like a torch in that pack. Where BSL greys the dark, Luminel's
light counts as block light of the same brightness, so its colour stays as vivid as a torch's. On macOS, Iris runs
Photon only with `SHADOW`, `CLOUD_SHADOWS`, `SHADOW_COLOR` and `SH_SKYLIGHT` off.

The player installs Luminel, Iris and the jar, puts the pack's zip in `shaderpacks` and starts the game. A patched
copy appears next to it, named after the zip plus " + Luminel"; the zip is never changed, and any other release gets
no copy, as the log says. Each patch is a small text file that checks the zip's SHA-256, adds Luminel's include and
edits a few lines found by exact match, carrying none of the pack's code beyond them. The copy stays on the player's
machine, as each pack's terms in the table allow.

## Not yet

Shadows and a compile-time `#define LUMINEL` are not part of the contract yet. A change that would break existing
packs will use a new texture name; `luminel:lights` only ever grows. The version 3 include reads version 1 and 2
textures too, while a version 2 include draws a segment in its first end's colour and a version 1 include draws a spot
light without its cone.
