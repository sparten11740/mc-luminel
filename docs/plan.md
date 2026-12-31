# Luminel development plan

The first half records the rules for changes. The [open list](#open) tracks work that remains.
Remove an item when it lands. Keep the history and the evidence for each change in its commit.

## Rules

### Scope

- Keep Luminel client-only. A dedicated server should behave exactly as it would without Luminel.
  A mod needs to know when to use its own fallback, so the status must say when nothing draws.
- Leave the bundled light pack off by default. Blocks, items and entities get lights from a mod or an
  enabled pack. Only read LambDynamicLights files when a light file requests them.
- Let a compatible Iris pack handle lighting. With other packs, drawing over the picture requires
  `drawUnderShaderPacks`. On 1.21.1, `auto` selects Luminel's renderer. Veil is opt-in.

### API and versioning

- Publish the Java 17 API separately. Keep it free of Minecraft and loader types and identical across
  versions and loaders. Mods use `compileOnly` and leave the API classes out of their jars.
- Until 1.0.0, use `1.0.0-alpha.N`. Raise N for every API or test kit change. Alphas can break compatibility,
  so consumers should make Luminel optional in loader metadata and pin the exact alpha.
- From 1.0.0, follow semantic versioning. Consumers accept compatible releases below the next major.
  Preserve the public signatures and behavior of `dev.luminel.api` and `dev.luminel.testkit` throughout
  1.x. Ship the API and test kit together at the same version. Minor releases can add to both.
  Introduce a breaking API change in `dev.luminel.api.v2` and keep v1 as a compatibility layer.
- Track `dev.luminel.api.engine` in the API dump to catch accidental changes. This internal bridge
  can change independently of the public compatibility promise.
- Raise the version for every API change and every new public test kit symbol. Run `./gradlew apiDump`
  to update both dumps. `checkApiDump` rejects missing changes, a changed signature under the same
  version and compile-time constants.
- Use `Light.atRunTime` for public limits and defaults so consumers read the installed values.
  Tests keep the two private version numbers behind `atLeast` in sync with `mod_version`.
- Keep concrete light values immutable final classes. Luminel's implementations can gain methods.
  `PoseSource` keeps one abstract method. Name a replacement for each deprecation and keep the
  deprecated API for at least one minor release.
- Keep the defaults stable. Shadows and smoothing start on, both groups and lights use smoothing,
  stand-in share and light count start at 1, and standing in requires an explicit request.
  Add a method returning an updated status for each new field. Avoid constructor overloads.
  There are no events yet.
- Keep light placement, changes, queries and removal on the client's main thread once Luminel starts.
  Mods set and renew lights on client ticks. Owners, group creation and status work on any thread.
  Group settings can change on any thread until the first accepted placement or query by key.
- Keep the test kit independent of Minecraft and test frameworks. Its only dependency is the API.
  `KitContractTest` runs one script against the kit and the real engine on every node. The API tests
  compile and run the README and guide examples.
- The [publish workflow](releasing.md#the-api-and-test-kit-on-maven-central) uploads the API and test kit
  to Maven Central. Only the owner publishes.

### Rendering

Keep shared behavior in `render/DepthLights` and the shared shader includes. Each version supplies the
GPU calls behind `DepthGpu` and a short shader header.

| Work | Budget |
| --- | --- |
| Lighting pass at 1080p, measured on the GPU | 0.3 ms for 16 lights, 1 ms for 64 and 3 ms for 256 |
| Shadows in the strip room | Up to 1 ms extra |
| Game light and surface grids per frame | 0.25 ms of CPU time and 64 section uploads |
| Stand-in clusters | Steps of at most 1 ms, reworked at most twice a second |
| Block lights per frame | 0.3 ms of CPU time, 1,024 placed, 256 per section |
| Entity lights per frame | Within 64 blocks, 2,048 examined, 128 placed, nearest four with shadows |

- When moving a copy between passes, judge the result by [whole-frame time](depth-benchmarks.md).
  Keep CPU–GPU synchronization out of routine per-frame measurements. Only macOS OpenGL waits for
  the GPU to settle, and only for 30 seconds after a status request.
- Cap the renderer at 256 lights to fit the 16 KB uniform block guaranteed on every target.
  Keep the shadow block at 12 KB.
- Preserve the look. Use falloff 16 and brightness 0.6, let moonlight give way to lights and keep
  recoloring tied to reach. Use soft, block-sized shadow edges. Trace real block shapes and keep
  partially filled cells open.
- On 1.21.1, keep the core particle program and what it imports compatible with Veil's GLSL processor.
  The light shaders load outside the game's core shaders, so the processor leaves them alone. But as
  each one loads, Veil still warns of any uniform-block member that isn't a row of ints or floats. So
  every 1.21.1 shader keeps its blocks that way. The `quiet` check requires rows of ints or floats in
  uniform blocks, function bodies with declarations, no `while` loops and no conditionals inside sums.
  Tests preprocess each core shader under every set of defines and resolve calls.
- Extend the [shader pack contract](shader-packs.md) by adding words, or bits older includes can ignore,
  so older includes keep reading newer textures. Keep `luminel.glsl` available under CC0.
- For [light files](light-files.md) in format 1, report and skip unknown fields, count unknown IDs and
  keep a bad entry from disabling its neighbors.
- Use `LuminelApi.drawAfterLights` for glowing geometry. Keep the choice of a second pass in the renderer.

### Testing

- Build all combinations of Minecraft and loader, boot a server on each and run a client smoke test
  on each with backend `none` as the negative control. Review every change before committing.
  Releases require the owner's approval.
- Verify that each check fails without its fix. Give each feature an off switch to use as a control.
- Pin renderer and shader pack downloads, verify their hashes and keep them out of Git.
  Disable the B3D validation layer for Sodium runs on NeoForge.
- Before a release that changes the shaders' arithmetic, run `node tools/slips.mjs`. It plays them with every
  division rounded up, then down, as other graphics cards may.
- Record the checks in the commit message.

## Open

### API

- Add area lights once a backend can draw them well.
- Once a jar is published, compare against it with japicmp. Attach the API jar to releases.

### Lights

- A light gaining or losing shadows cross-fades while its volume is being computed.
- For block lights, support Java registration, blocks aboard Sable ships, particles and tags sent by
  the server after the level arrives.
- For item and entity lights, support `at` on held items, item frames, armor, display entities,
  thrown items and changing luminance.
- Add shadows and pack-defined block lights to Create contraptions.
- Ships lack shadows from overlapping ships, at Sable's scale, under Veil and under shader packs.
  A light aboard reads game light at its plot position.
- Let pack lights such as candles and torches flicker or pulse without a mod ticking them.
- Near the light cap, a flickering light and a rival can keep displacing each other. Try ranking a drawn
  light by its brightest submitted value over the last fade (`FADE_TICKS + 1` ticks).

### Rendering

- Before 1.3.0, on the M1 Max in a real 1920 x 1080 window, the measured ranges exceeded the budgets
  above. They ran from 0.25 to 0.48 ms for 16 lights, 1.0 to 1.25 ms for 64 and 2.9 to 4.1 ms for 256.
- Investigate the surface grid read, the 0.075 ms cost of the 5 December near-source change, the glass
  wall's 3.5 ms second pass, the lectern's side read and the strip room's shading.
- With Fabulous graphics on 1.21.11, reading the items target in place hid a mod's overlay over water
  in three of five runs. We still copy it. The first pass also lights pixels covered by the items
  target, so those pixels get light twice.
- Try per-tile depth bounds and limit scene and depth copies to the rectangle the lights cover.
  The latter needs the game's projection, including view bobbing.
- Minecraft's own full-bright art gets relit. Mods can mark theirs with alpha 253. Custom particle
  render types, clouds and weather stay unlit. Only the nearest translucent layer gets light, and
  stained glass adds no color of its own. A slime, a ghost seen as a spectator or a stained-glass item
  hides the light on the surface seen through it, as only the nearest depth is lit.
- With improved transparency from 26.3, entities drawn blended, such as slimes and players' skins, are
  drawn with the water: they take the second pass's light, which reads no surface color and pales them,
  and cover the quads mods add before the translucents.
- On Fabric from 26.4 a mod drawing at the end of the main pass in an event phase after Luminel's still gets the game's
  closed render pass.
- From 26.1 slime, honey, ice and stained-glass blocks take the first pass's light while a piston moves
  them and the second's at rest, so their look changes as they stop.
- A strip can flatten the texture of a surface beyond 48 blocks, where the grid lacks color data. Right by a
  light, ships, contraptions, moving blocks, block entities and plants read darker than a block at rest of the
  same color.
- A mob standing in the cell of a dark, patterned slab or stair right beside a light shows a line at
  the cell's top, as its texels partly read as the block's. Asking whether a pixel lies on the block's own
  shape, rather than judging by its color, could solve it.
- Tests capture three partial-block issues. The diagonal gap beside a partially filled block closes.
  A corner band near a shelf, door or slab edge shows a step of about 10, a regression. Another band
  appears behind a step lower than the cell sampled.
- Offer shadow quality presets for players, with today's look as the default. Consider budgets for the time
  spent updating shadows each frame, for memory and for the number of lights casting dynamic shadows, each
  apart from the light count and reach. Update visible, near and overdue lights first and reuse cached
  results that still hold. Lower settings mustn't let light through walls.
- Let players and mobs cast moving silhouettes onto the world under Luminel's lights. Ideas to explore,
  none of them fixed: keep the cached block visibility and add a small dynamic shadow pass for a few
  important lights, starting with spot lights, which need only one view. Cull entities by each light's
  reach and cone, reuse a posed entity's geometry for every light in a frame, and update a map only when its
  light or a caster moves, changes pose or leaves. Cap the work per frame. Check frame times and artifacts
  on OpenGL and Vulkan. The presets above would set how many lights get this pass.
- One masked lamp in view makes a frame among 256 lights 16% longer at half detail on an RTX 5090, as the masks'
  programs then draw every pixel. Mark the pixels its cone reaches and draw only those by them.
- A spot light counts as in view where its reach is, even if it shines away from the camera. Test the sphere round its
  cone instead, except for lights standing in for a box.
- A spot light reaching past 32 blocks that turns fast is cut off at its old cone's edge until its shadows are worked
  out anew, about a tenth of a second. Work out a wider cone while it turns. One that turns without room for its
  shadows has the whole texture packed again each time. Leave it out until some room goes free.
- Suspected, not reproduced: a spot light reaching past 32 blocks gets no shadow from a Sable ship more than 80 blocks
  from the camera, as none is listed there.
- With improved transparency wide clear things before and behind a beam, as glass and a slime, dim it together, and
  so does rain too dense to see past to either side. A rain drop before a beam before something the game counts as
  clear but opaque, as a player, stays a dark streak on it.
- A first start on NVIDIA compiles for over a minute, in step with the programs' size. Time whether the programs for
  wrapping shadow volumes can draw partial ones too, and one program both details. GL contexts of our own were 20 to
  30% faster than the driver's threads but stopped the game's thread for 7 to 17 seconds at once.
- Two experiments remain on branches. `probe-standin-packed` keeps a third light and puts both grids
  in one texture. `work-fourth-layer` reads the side share on top of a lectern's board.

### Nodes

- Wait for a request before adding Forge support after 1.20.1.
- Still to play in game are the 26.2 Vulkan pipeline and entity lights on 26.x, Fabric, Sodium,
  a shader pack and Sable.
