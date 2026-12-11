# Luminel: plan

The rules every change keeps, then what is still open. Done work isn't recorded here: the code and the commits say
what was done. When an open item lands, delete it.

## Rules

### Scope

- Client only: a dedicated server runs as if Luminel weren't there. The status says plainly when nothing draws, so a
  mod keeps its own fallback.
- Nothing is lit by default: no block, item or entity until the player turns a pack on, and LambDynamicLights files
  are read only when a light file asks.
- Under an Iris shader pack every backend stands down; `drawUnderShaderPacks` is opt-in. On 1.21.1 `auto` means our
  renderer, and Veil's lights are opt-in.

### API and versioning

- `dev.luminel.api` is its own artifact, used `compileOnly` and never bundled. It holds no Minecraft or loader types,
  compiles for Java 17 and is the same on every node.
- Until 1.0.0 ships, versions are `1.0.0-alpha.N`, and any API or kit change raises N. An alpha may break anything,
  so consumers pin the exact alpha. From 1.0.0 the version is semver: within a major nothing public is removed or
  changed, and a minor only adds. A break comes only with a new major, in
  `dev.luminel.api.v2`, with v1 kept as a shim.
- Every API change raises the version, and so does a new public symbol in the test kit. `checkApiDump` fails on an
  API change missing from the dump, a changed signature under the same version, or a compile-time constant;
  `./gradlew apiDump` writes the dump.
- No compile-time constants: limits and defaults go through `Light.atRunTime`. `atLeast` answers from two private
  numbers, which tests hold to `mod_version`.
- Light values are immutable final classes, not records. Types Luminel implements are final and may gain methods;
  `PoseSource` never gains abstract methods. A deprecation names its replacement and stays at least one minor.
- Lights are placed, changed, read back and removed on the main thread only; owners, groups and the status work on
  any thread, and so do a group's settings until its first light. Mods set and renew lights from the client tick.
- No events yet. A new status field adds a wither, never an overload. The defaults (shadows on, smooth on for groups and
  lights, a stand-in share of 1, a count of 1) are frozen with the API and held by no public constant. Standing in stays
  off unless a light asks.
- Consumers depend optionally and pin the exact alpha, from 1.0.0 a range below the next major.
- The test kit depends on the API alone, with no test framework, and has its own dump. `KitContractTest` plays one
  script against the kit and the real engine on every node. The README's and guide's Java examples are compiled and
  run in luminel-api's tests.
- Maven Central: the build uploads, never releases. Only the owner releases.

### Rendering

- One renderer: shared logic in `render/DepthLights` and one shader include; a version tree holds only the GPU calls
  behind `DepthGpu` and a short shader header.
- GPU budgets at 1080p, by the pass's timer: 16 lights within 0.3 ms, 64 within 1 ms, 256 within 3 ms. Shadows add
  at most 1 ms to the strip room. A change in where a copy goes is judged by frame time, not the pass's timer.
- CPU budgets a frame: the game-light and surface grids within 0.25 ms and 64 section uploads; stand-in clusters in
  steps of at most 1 ms, reworked at most twice a second; block lights 0.3 ms, 1,024 placed and 256 a section; entity
  lights within 64 blocks, 2,048 looked at, 128 placed and the nearest 4 shadowed.
- At most 256 lights, as a 16 KB uniform block is all every target guarantees; the shadows block stays 12 KB.
- Players never pay for a measurement: no CPU–GPU sync on a per-frame path. Only macOS's OpenGL settles the GPU,
  and only for 30 s after a status.
- The owner's look: falloff 16, brightness 0.6, the moon yielding to lights, no recolor-reach knob. Shadow edges stay
  soft and block-sized; marching goes against real block shapes and never closes a part-filled cell.
- 1.21.1's shaders stay safe for Veil's GLSL processor (the `quiet` check): uniform blocks as rows of ints or floats,
  no function declared without a body, no while loops, no conditional inside a sum. A test preprocesses every core
  shader under every set of defines and checks each call resolves.
- The shader-pack contract is versioned: new versions only add words, an older include still reads newer textures,
  and `luminel.glsl` is CC0.
- Light files, format 1: unknown keys are logged and skipped, unknown ids only counted, and a mistake costs only its
  own light.
- Glowing geometry goes through `LuminelApi.drawAfterLights`; there is no call to force the second pass.

### Testing

- Never cut: ten nodes building, a server booting on each, a play-test smoke on each with backend `none` as the
  negative control, a review before every commit, no release without the owner.
- Every check is seen to fail without its fix. Each feature has an off switch that serves as its check's control.
- Renderer and shader-pack downloads are pinned and hash-checked, never in git. Sodium runs on NeoForge turn off the
  B3D validation layer.
- What a change was checked by goes in its commit message, not in a doc.

## Open

### API

- Area lights, once a backend draws them well.
- A japicmp check against the last published jar, once one is published. Attaching the API jar to releases.

### Lights

- A light gaining or losing shadows cross-fades instead of taking over, as its volume isn't worked out yet.
- Block lights: a Java hook for listing blocks, blocks aboard Sable ships, particles, and a tag the server sends after
  the level.
- Item and entity lights: `at` for held items, item frames, armor, display entities, thrown items, changing luminance.
- Create contraptions: shadows from their blocks, and pack block lights on them.
- Ships: no shadows from overlapping ships, at Sable's scale, under Veil or a shader pack; a light aboard reads the
  game light at its plot position.
- Flicker and pulse for pack light files (candles, torches), which no mod ticks.
- A light that dips at the cap, as a flicker's drop-out, can fade out and pump with a rival: rank a drawn light by the
  brightest it was set over its last fade (FADE_TICKS + 1 ticks), still as set.

### Rendering

- The 1080p budgets aren't met in a real 1920 by 1080 window: 0.25 to 0.48, 1.0 to 1.25 and 2.9 to 4.1 ms.
- Unexplained costs: reading the surface grid; 0.075 ms from the 5 December near-source change; the glass wall's
  3.5 ms second pass; the lectern's side read; the strip room's own shading.
- On 1.21.11 with Fabulous graphics the items' target is still copied (read in place, it hid a mod's overlay over water
  in 3 of 5 plays), and the first pass doesn't skip pixels the items' target covers, so they get light twice.
- Not built: per-tile depth bounds; cutting the scene and depth copies to the lights' quad (needs the game's
  projection, bobbing included).
- Gaps: the game's own full-bright art is relit (mods mark theirs at alpha 253); particles with a mod's own render type
  aren't lit; only the nearest translucent layer is lit, stained glass adds no color of its own, clouds and weather
  stay unlit; where the surface grid has no color (ships, contraptions, block entities, plants, past 48 blocks) a strip
  still flattens a face's texture.
- Partial blocks, pinned by tests: the diagonal gap is shut beside a part-filled block; a corner band beside a shelf,
  door or slab edge (a step of about 10, a regression); a band behind a step lower than the cell it is read in.
- Shelved on branches: `probe-standin-packed` (a third kept light, both grids in one texture),
  `work-fourth-layer` (a lectern's board top reading its side share).

### Nodes

- 1.20.1, and Forge after 1.20.1, only when someone asks.
- Never played: 26.2's Vulkan pipeline; entity lights on 26.x, Fabric, Sodium, a shader pack or Sable.
