# Luminel in shader packs

Add Luminel's lights where your pack already handles block light. A red light in a misty room will then
pick up your fog, bloom and tone mapping. Without support from the pack, Luminel can only add light over
the finished image, an option players have to turn on themselves.

![A red and a blue light on the floor of a dark room](images/shader-pack.jpg)
*The test pack applies its own bloom to both lights.*

## Adding it to a pack

These steps use version 4 of the shader pack contract and require GLSL 3.30 or later.

1. Add this line to `shaders.properties`. Keep the sampler name exactly as written.

   ```properties
   customTexture.luminelLights = luminel:lights
   ```

2. Copy [luminel.glsl](luminel.glsl) (CC0) to `shaders/lib/luminel.glsl`. You can also find the file in the
   jar of Luminel 1.8 or later under `assets/luminel/shaderpack/`. Add `#include "/lib/luminel.glsl"` to each program
   that lights surfaces, including translucent surfaces. The include declares `luminelLights` for you.

3. Add the light before multiplying by surface color. Replace `MY_BLOCKLIGHT_SCALE` with the scale your
   pack uses for a block light level of 15.

   ```glsl
   blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
   ```

   Pass the position relative to the camera in blocks and the unit surface normal, both in world axes.
   To convert from view space, use `(gbufferModelViewInverse * vec4(viewPos, 1.0)).xyz` for `playerPos`
   and `mat3(gbufferModelViewInverse) * viewNormal` for `worldNormal`.

Check the result with `/luminel light red` aimed at a wall. The same pack works without Luminel installed.
Iris binds its missing texture and the include returns zero light.

## The include

`luminelLight` returns linear RGB with Rec. 709 (sRGB) primaries. A single white light at full intensity
contributes up to 0.6 per channel before your pack's scale. A light that counts as several can give
more, and overlapping lights add together. Convert to your working color space and apply your own tone mapping.

Once the pack binds `luminelLights` to `luminel:lights`, Luminel fills the texture before drawing the level
each frame, skips its own lighting pass and tells mods that lighting is active. The pack gets points,
spotlight cones and segments with a color at each end. It gets no shadow data.
For mods, `drawing()` is true but `calledThisFrame()` is false. Use your own glow pass. Stand-ins and
full-bright marks are [unavailable in this mode](guide.md#10-shader-packs).

- `luminelPresent()` tells you whether Luminel is supplying the texture this frame.
- `luminelLightCount()` returns the number of lights.
- Each pixel tests up to 32 lights. To spend less time on lighting, define `LUMINEL_MOST_LIGHTS_A_PIXEL`
  to a smaller number before the include.

## The texture

Skip this section if you use the include. For a custom reader, fetch word `i` at texel `(i % 256, i / 256)`
in the 256-wide RGBA8 texture. Recover each byte with `round(channel * 255)` and assemble the word as
`r | g << 8 | b << 16 | a << 24`. Read counts as unsigned integers and floats with `uintBitsToFloat`.

Only the header has fixed offsets. Use the offsets and record sizes it gives you, even if your pack
supports only some of the fields.

| Word | Header field |
| --- | --- |
| 0 | Magic number `0x4C4E4D4C` |
| 1 | Contract version (4) |
| 2 | Light count (up to 256) |
| 3, 4 | First light word and words per light (20) |
| 5, 6, 7 | First tile word, words per tile (9) and lights per tile (up to 32) |
| 8, 9 | Tile grid columns and rows |
| 10–13 | Grid bounds in view slopes, in order of minimum X, minimum Y, maximum X, maximum Y |
| 14–25 | Camera-relative world to view transform, stored as three rotation columns followed by a translation |
| 26 | Frame number |

Lights appear in rank order. These offsets start at the first word of each light.

| Offset | Light field |
| --- | --- |
| 0–2 | First end in camera-relative world coordinates, in blocks |
| 3 | Reach in blocks, with the falloff in the low 8 bits |
| 4–6 | Second end, equal to the first for a point or spot |
| 7 | Intensity multiplied by 0.6, the number of lights it counts as and, for a stand-in, its share |
| 8–10 | Linear RGB at the first end |
| 11 | Fade |
| 12–14 | Unit facing vector, or zero for all directions |
| 15, 16 | Cosines of the outer and inner half-angles for a spot, both −1 otherwise |
| 17–19 | Linear RGB at the second end |

A spot shines from the first end along the facing vector. For a segment, find the nearest point on the
segment and interpolate the two colors linearly there. Other lights have the same color at both ends.

You can use the reach as it is. The falloff changes it by less than a thousandth of a block. From contract version 4
on, the word's low 8 bits hold the light's falloff as an integer `n`. The include's `luminelFalloff` uses
`16.0 - float(n) * 16.0 / 255.0` where older includes always used 16. At `n = 0` the light has the default falloff.
Before version 4 these bits belong to the reach, so set them to zero first if you copy that function.

To find a tile, transform `playerPos` with the header's view transform, divide `xy` by `max(-z, 1e-4)` and
locate the result in the grid bounds. Clamp to the edge. Each tile starts with a count followed by that
many one-byte light indices, four per word, low byte first.

## Packs patched on the player's machine

[Luminel for Shader Packs](../luminel-packs/README.md) checks the zip's SHA-256, adds the include and edits
a few lines by exact match. The patched copy stays on the player's machine.

| Pack | Release | Where the light is added | Color space | Scale | Terms |
| --- | --- | --- | --- | --- | --- |
| Photon | v1.4 | `get_diffuse_lighting` alongside block light | Linear Rec. 2020 | `blocklight_scale` × 2.0 | Personal changes under the pack's license |
| MakeUp Ultra Fast | 9.6 | `realLight` in the solid and water programs | sRGB-encoded | 0.65 | LGPL 3.0 |

The scales match a torch-colored Luminel light to each pack's torchlight.

## Compatibility

The version 4 include also reads versions 1 to 3. A version 3 include draws every light with the default falloff.
A version 2 include also uses the first end's color for the whole segment. A version 1 include also draws spots
without their cones. The contract supplies neither shadows nor a compile-time `#define LUMINEL`. Compatible
additions keep the `luminel:lights` name. A breaking change will use a new texture name.
