# Luminel in shader packs: the contract

How a shader pack lights its world with Luminel's lights itself, inside its own lighting, so that its fog, bloom, tone
mapping and grading treat them as they treat a torch. Without it, Luminel can only put its light over a pack's
finished picture, which it does not do by default (docs/plan.md 5). The contract is small: Luminel hands the pack its
lights as a texture it rewrites every frame, and the pack adds one line to its properties, one include and one call
on the line where it sums its block light. This is version 1 of it.

## What a pack adds

1. In `shaders.properties`:

   ```properties
   customTexture.luminelLights = luminel:lights
   ```

   Iris looks the texture up in Minecraft's texture manager each time it binds it, so the pack sees each frame's
   lights as Luminel writes them. Without Luminel, Iris binds its missing texture instead, and the include gives no
   light.

2. `luminel.glsl` (`luminel/src/main/resources/assets/luminel/shaderpack/luminel.glsl` here, the same file in every
   Luminel jar under `assets/luminel/shaderpack/` and in `docs/luminel.glsl`), copied into the pack and included in the
   programs that light surfaces: `#include "/lib/luminel.glsl"`. It declares the sampler `luminelLights`, so the
   texture's name in the properties line is fixed. It needs GLSL 3.30 (`texelFetch`, `uintBitsToFloat`, unsigned
   integers); under Iris it also compiled unchanged in a `#version 120` program on 1.21.1 (Iris 1.8), as Iris
   translates older programs (docs/checks.md), not yet tried on the newer Iris lines.

3. One call on the pack's block-light line, before the light is multiplied by the surface's colour, in each program
   that lights surfaces (the translucent ones too where they keep their own copy):

   ```glsl
   blockLight += luminelLight(playerPos, worldNormal) * MY_BLOCKLIGHT_SCALE;
   ```

   `playerPos` is the surface's position relative to the camera in world axes, in blocks, what packs call player
   space (`(gbufferModelViewInverse * viewPos).xyz`, before `cameraPosition` is added); `worldNormal` its unit normal
   in world axes (`mat3(gbufferModelViewInverse) * viewNormal`).

## The include

- `bool luminelPresent()`: whether Luminel is handing this pack its lights this frame (the header's magic and a
  contract version the include knows). False without Luminel, and while Luminel's own pass draws instead.
- `vec3 luminelLight(vec3 playerPos, vec3 worldNormal)`: the light Luminel's lights give a surface at that position
  facing that way, in linear RGB. It looks up the screen tile the position falls in and adds the lights listed there,
  each by the same maths as Luminel's own renderer (`assets/luminel/shaders/include/lighting.glsl`): its falloff to its
  reach from the nearest point of its stretch, how squarely the surface faces the stretch, and how much of it the way
  it faces lets through. The include's copy of that maths is generated from the renderer's by `node tools/include.mjs`,
  and a unit test fails when the two differ.
- `int luminelLightCount()`: how many lights the texture holds this frame.

**Units and colour space.** Linear RGB with Rec. 709 primaries (sRGB's): each light's colour is stored with the sRGB
curve taken off, times its intensity and its fade. 1 is what a light of intensity 1 and white colour gives a surface
facing it at the light itself, the strength of the game's brightest block light (level 15) in the lightmap, so a pack
multiplies by what it multiplies its block light by at level 15 (Photon's `blocklight_scale`, say), and converts to its
own working space if that is not linear Rec. 709 (Photon's Rec. 2020; Complementary's squared sum). Luminel's light
never reaches past its reach, and leaves tone mapping to the pack: overlapping lights add.

## The texture

`luminel:lights`: RGBA8, 256 texels wide and as many rows as the layout takes (37 in version 1); a pack never reads
anything but the header's words at fixed places, and finds everything else from them. It is read with `texelFetch`, so
its filtering does not matter.

**Words.** Every texel holds one 32-bit word, its four bytes in red, green, blue and alpha, least significant first
(`word = r | g << 8 | b << 16 | a << 24`, each byte read back as `round(channel * 255)`). The texels run along each row,
row after row: word `i` is texel `(i % 256, i / 256)`. A float is the word's bits as an IEEE 754 single
(`uintBitsToFloat`), exactly as Luminel worked it out; a count or an index is the word as an unsigned integer. RGBA8 is
the one format Minecraft's texture manager takes on every version Luminel runs on (1.21.11 and 26.1.2 have no float
format at all; 26.2 and 26.3 add RGBA16F and RGBA32F, and 1.21.1's plain OpenGL could make one), and a word a texel
keeps every float to the bit on all of them, so one layout and one include serve every version.

**Header**, words 0 to 31:

| Word | What |
|---|---|
| 0 | magic, `0x4C4E4D4C` (the bytes `LMNL`) |
| 1 | contract version, 1 |
| 2 | how many lights follow, at most 256 |
| 3 | the word the lights start at (32) |
| 4 | words a light (16) |
| 5 | the word the tiles start at |
| 6 | words a tile (9) |
| 7 | the most lights a tile lists (32) |
| 8, 9 | the tile grid's columns and rows (32, 18) |
| 10 to 13 | the grid's rectangle of view slopes: least x, least y, most x, most y (floats) |
| 14 to 22 | the view's rotation, three columns of three (floats) |
| 23 to 25 | the view's translation, which with the rotation takes a position relative to the camera into view space |
| 26 | a frame number, one more each frame Luminel writes the texture |
| 27 to 31 | 0, kept for later versions |

**A light**, 16 words, in the order Luminel ranks them (in sight first, then by priority, then by what each adds):

| Words | What |
|---|---|
| 0 to 2 | one end of the stretch it shines from, relative to the camera in world axes, in blocks |
| 3 | its reach, in blocks, from the nearest point of the stretch |
| 4 to 6 | the other end; the first again for a point light |
| 7 | its intensity, 0 to 1 |
| 8 to 10 | its colour, linear RGB, 0 to 1 |
| 11 | its fade, 0 to 1, as it comes and goes over three ticks |
| 12 to 14 | the way it faces, a unit vector in world axes, or 0 for a light facing every way |
| 15 | 0, kept for later versions |

Positions are relative to the camera, never absolute world coordinates, which a float could not hold to the block
where a Sable plot lies 2e7 blocks out.

**Tiles.** The tiles divide the view into a grid of rectangles of view slopes, x and y over the distance in front of
the camera in view space, which a perspective projection maps to rectangles on screen. They are laid over the part of
the view the lights reach, at most four slopes either way. A tile lists, in the lights' order, at most 32 of the lights
whose screen volume (`render.LightVolume`, the part of the view each light can reach) overlaps it: every light reaching
round the camera, and the others by their rectangles. A tile is 9 words: the count, then the lights' indices a byte
each, four to a word, least significant byte first. The tile a position falls in: `v = R * playerPos + t` with the
header's view; the slopes `v.xy / max(-v.z, 1e-4)`; column and row their place in the grid's rectangle, clamped into
the grid; tile `row * columns + column`. Clamping keeps the lookup whole: a position past the grid's edge falls in an
edge tile, whose list holds every light reaching past that edge. Because the include works the tile out from the
position with Luminel's own view, the lookup is the same whatever the pack's resolution, render scale, TAA jitter or
view bobbing.

Beyond 32 lights in one tile, the least ranked are left out of that tile; a forward pack so tests at most 32 lights a
pixel, and most pixels far fewer. Every light reaching round the camera is listed in every tile, so a room hung with
many lights fills the tiles soonest. A pack may test fewer by defining `LUMINEL_MOST_LIGHTS_A_PIXEL` before the
include, for its lighter profiles: the lights it leaves out are again the least ranked.

## How Luminel knows a pack draws its light

Luminel asks Iris, through its compat (`compat/Iris`), for the custom textures of the pack in use, as Iris read them
from `shaders.properties` with the pack's options applied. When they hold `luminelLights` naming `luminel:lights`,
Luminel's backend `shaderpack` draws: each frame, before the level is drawn, it writes the frame's lights into the
texture, and Luminel's own pass stands down. The API then says light is drawn (`LuminelApi.drawing()` true, backend
`shaderpack`, `shaderPack()` true), so a mod keeps its light rather than its own fallback, and
`luminel:status` names the backend. The player's `drawUnderShaderPacks` setting concerns only packs that do not
declare the contract: they are drawn over, or not at all, as before. Holding the backend to another
(`/luminel backend depth`) leaves the texture without its magic, so the pack draws none of it.

## Packs patched on the player's machine

Packs that do not declare the contract yet can be given it on the player's own machine by Luminel for Shader Packs
(`luminel_packs`), an optional jar beside Luminel, one for each loader (`luminel-packs-<version>+neoforge.jar`,
`+fabric.jar`) serving every Minecraft version Luminel runs on. It knows these releases, each as Modrinth serves its
zip:

| Pack | Release | Where Luminel's light is added | Colour space | Scale |
|---|---|---|---|---|
| Photon | v1.4 | `get_diffuse_lighting`, with the block light | linear, Rec. 2020 | `blocklight_scale` x 2.0 |
| MakeUp Ultra Fast | 9.6 | `realLight`, in the solid and water programs | sRGB-encoded | 0.65 |

Photon lights its opaque surfaces in one deferred pass and its translucents as they are drawn, both through
`get_diffuse_lighting`, so one call there, before the surface's colour, lights both; Luminel's light is turned to
Photon's Rec. 2020 primaries and darkened by its ambient occlusion as the block light is. MakeUp lights every surface as
it is drawn, summing its light before it multiplies the colours of the textures, which are sRGB, so Luminel's linear
light is put on sRGB's curve first; its vertex shaders hand the fragment shaders the surface's position and normal in
world axes. Each scale was set by screenshots so that a light of Luminel's of a torch's colour lights the ground one and
three blocks from it as a torch beside it does in that pack (docs/checks.md). On macOS, whose OpenGL has no compute
shaders and allows a program fewer samplers, Iris runs Photon (patched or not) only with its options `SHADOW`,
`CLOUD_SHADOWS`, `SHADOW_COLOR` and `SH_SKYLIGHT` off.

A player installs Luminel, Iris and Luminel for Shader Packs, puts the pack's zip, that exact release, in the
`shaderpacks` folder as it was downloaded, and starts the game: a folder beside it, named for the zip with " +
Luminel" added (`photon_v1.4 + Luminel`), holds the patched copy, which they pick in Iris's list like any pack. The
zip is only ever read. The copy keeps its own options in Iris (`<copy>.txt`), and is written again only when the patch
or the contract's include changes (a note in it, `luminel-patch.txt`, holds the fingerprint of both), so a newer
Luminel for Shader Packs updates it at the next start. A zip added while the game runs gets its copy at the next start.
A zip that names a known pack but is another release, or a changed one, gets none, and the log says so in one line;
so does a folder of the copy's name that the jar did not write, which it never touches. Without Luminel and Iris both
installed it does nothing.

Each patch is a small text file in the jar (`luminel-packs/src/main/resources/dev/luminel/packs/patches/`): the zip's
size and SHA-256, the pack's properties line, a file of its own that includes `luminel.glsl` and turns its light into
the pack's colour space and units, and the lines put before, after or in place of anchors, whole lines of the pack's
own text found exactly once. It carries none of the pack's code beyond those anchors, and the include is Luminel's
own, taken from Luminel's resources as the jar is built. Photon's licence allows changes for personal use, and MakeUp
is under the LGPL 3.0; the copy is made on the player's machine and goes nowhere else.

## Not yet

- A pack cannot yet ask whether Luminel is installed before it compiles (a `#define LUMINEL`); `luminelPresent()` is
  read at run time. A define needs a hook into Iris, which no phase has added yet.
- Occlusion: the grid Luminel's renderer builds to keep light from passing walls (128 blocks a side, a bit a block)
  could be offered to packs as a second 2D texture, the only kind a pack can name. Not part of version 1.
- A float texture: on the versions that have one it could halve the fetches a light takes, as a new texture name in a
  later version, beside this one.
- Spot lights: the texture carries no cone, so the backend `shaderpack` says it draws points and segments only and is
  handed no spot light, and a mod reading the status keeps its own fallback for its spots under such a pack. The cone's
  two cosines could go in word 15, kept for later, sixteen bits each, with the include's maths taking them as the
  renderer's `luminelConeShare` does, in a later version of the layout.

Any change that would break a pack's include comes as a new texture name; within `luminel:lights` the layout only
grows, the version saying what is there.
