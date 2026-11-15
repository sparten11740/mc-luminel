# Luminel: plan

Luminel is a client-side library mod that lets any mod draw coloured light, on every Minecraft version and loader it
supports, through one small API. This plan records what it is for, the decisions behind it and the order of work. The
decisions come from a panel of three agents (API and ecosystem; rendering and performance; delivery and testing) on
14 November 2026, after a spike on Minecraft 1.21.11 NeoForge showed depth-buffer lighting working in game.

## 1. What it is for

- One API any mod calls to add, move and remove coloured lights; Luminel draws them with whichever backend the game
  in hand can run, or says plainly that none can, so the mod keeps its own fallback.
- The foundation others build on: the API stays the same on every node and changes only by semantic versioning.
- First consumer: SignMod (LED strips), which uses Luminel when it is installed, keeps its halo otherwise, and
  declares Luminel a required dependency on CurseForge.
- Client only. A dedicated server with Luminel installed starts and runs as if it were not there.

## 2. Nodes

Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, each on Fabric and NeoForge: ten nodes, built by Stonecutter as
SignMod's are, with SignMod's version numbers. Older versions (1.20.1) and Forge after 1.20.1 come when asked.

## 3. The API (`dev.luminel.api`)

- **Entry point**: `LuminelApi`. `LuminelApi.owner("signmod")` gives a `LightOwner`; `owner.group()` a `LightGroup`;
  `group.add(light)` a `LightHandle` with `set(light)`, `remove()` and `removed()`. `owner.clear()` and `group.clear()`
  take lights away together. Leaving a level clears every light; its handles go dead.
- **Light kinds**: `PointLight` and `SegmentLight` (two ends, reach measured from the nearest point on the segment, so
  a straight run of 40 strips is one light). Every backend draws every kind, approximately where it must (Veil draws a
  segment as points half its reach apart). Spot lights come later; area lights not before a backend draws them well.
- **Fields**: position in world blocks as doubles (Sable plots lie 2e7 blocks out); colour `0xRRGGBB` as it looks on
  a block; intensity 0 to 1, apart from colour so dimming keeps the hue; reach in blocks, a hard cutoff, clamped to
  32; an optional facing normal, so a strip on a wall does not light the room behind it. Light levels are not the
  unit (`reachOfLevel(int)` converts). Values are immutable final classes built fluently
  (`PointLight.at(x, y, z).colour(0xFFAA33).intensity(0.8F).reach(9)`), not records, so fields can be added later.
- **Threading**: the client's main thread only. Calls before Luminel starts are buffered; on a server they do
  nothing. Changes between two passes are drawn together; `set` is a map write.
- **Status**: `LuminelApi.status()` gives the backend's id, whether light is drawn, the cap, the kinds drawn and
  whether a shader pack is on; `LuminelApi.drawing()` is the short form, polled each frame (a volatile read). No
  events in 1.0.
- **Beyond the cap**: lights outside the view are dropped; the rest are ranked by group priority (low, normal,
  high), then by estimated contribution (intensity times reach squared over distance squared), lights drawn last
  frame favoured; lights fade in and out over at least three ticks, so nothing pops or flickers at the cap.
- **Moving things**: `group.follow(PoseSource)`, `boolean pose(float partialTick, Matrix4d localToWorld)`, asked just
  before the pass, the group's lights given in the contraption's or plot's own coordinates; false hides the group, and
  so does a pose that throws, logged once for the group, so one mod's bug never stops the frame for the others.
- **Leases**: `group.lease(ticks)` with `renew()`: a group not renewed in time is cleared, so lights a renderer
  keeps alive die when it stops drawing.
- Input is checked: positions not finite, or reach not positive, are refused.

## 4. Stability and versioning

- The api package has no Minecraft or loader types, compiles for Java 17, and is also built alone as
  `dev.luminel:luminel-api`, as Blockpilot builds blockpilot-api; consumers compile against it (`compileOnly`) and
  never bundle it. A build check refuses Stonecutter comments in `api/`.
- The API's version is the mod's major.minor. 0.x while SignMod is the only consumer; 1.0 once a second consumer
  has proved it. Within a major version nothing public is removed or changed; types Luminel implements are final
  and may gain methods; `PoseSource`, the one interface consumers implement, never gains abstract methods.
  Deprecations name their replacement and stay a minor version at least; a real break goes into
  `dev.luminel.api.v2`, v1 kept as a shim.
- Consumers declare it optional: NeoForge `type="optional" versionRange="[0.1,1)"`, Fabric `suggests` and `breaks`
  outside the range. While Luminel's builds are alphas the NeoForge range starts at one, `[0.1.0-alpha,1)`, since
  Maven puts `0.1.0-alpha.N` before `0.1`; Fabric's are `suggests` `>=0.1.0-` and `breaks` `>=1.0.0-`.
- Maven: `publishToMavenLocal` now; the api jar attached to releases later; a public repository later still.

## 5. Rendering

- **One renderer, three version trees**: `src/1.21.1` (plain GL: a `ShaderInstance`, the depth texture's GL id, a
  raw GL uniform buffer, drawn into a framebuffer of our own holding only the main colour, never sampling depth from
  the framebuffer being drawn); `src/1.21.11` for 1.21.11, 26.1.2 and 26.2 (`RenderPipeline`, `RenderPass`,
  `MappableRingBuffer`, the pipeline builder's changes behind Stonecutter conditions; 26.2's Vulkan path, its
  zero-to-one depth range and its reversed depth, cleared to 0, told to the shader, never assumed); `src/26.3` (the GPU
  API under `com.mojang.renderpearl`, one open main pass). One GLSL core shared by all,
  `assets/luminel/shaders/include/lighting.glsl`.
- **Where**: after opaque features, so entities are lit and water draws over a lit floor (NeoForge 1.21.1
  `AFTER_BLOCK_ENTITIES`, 1.21.11 `AfterEntities`, 26.1 and 26.2 `AfterOpaqueFeatures`, 26.3 `AfterLevel`; Fabric
  `BEFORE_DEBUG_RENDER`, `BEFORE_TRANSLUCENT`, `AFTER_SOLID_FEATURES`, `END_MAIN`). Translucents, particles, clouds
  and weather stay unlit, but on 26.3: its main pass runs from the opaque terrain through the translucent as one open
  render pass, whose depth cannot be read inside it, so the lights go on once it closes, over translucent terrain
  (and on NeoForge over clouds and weather too). Matrices: the game's own projection buffer (with view bobbing)
  inverted in the shader from 1.21.11 on; on 1.21.1 the game's projection (`RenderSystem`'s, with view bobbing)
  inverted in the shader too, and the events' view.
- **Shading**: additive by default (the only shaping that keeps the light's own colour on coloured surfaces); scene
  and hue kept for comparison. The spike's falloff was too steep; it now falls by the distance as a share of the
  reach, tuned by screenshots, so a light keeps 45% of its strength halfway to its reach and a longer reach lights its
  middle more strongly. A facing light shines on surfaces from half a block before its nearest point
  (`LUMINEL_FACING_LIFT`), so a strip lying on a floor lights the floor round it; reach and the fade behind it are
  measured from the strip itself.
- **Cost**: screen-space light volumes: one instanced quad per light over the screen rectangle it can reach, its
  view-depth range discarding pixels it cannot touch, so cost grows with the pixels a light covers, not lights
  times the screen (the spike's loop cost about 30 µs per light at full screen). The CPU culls by frustum and
  distance, ranks, caps at 256 (a 16 KB uniform block, which every target guarantees), fades the last tenth.
  Budgets at 1080p, by the GPU timer: 16 lights within 0.3 ms, 64 within 1 ms, 256 within 3 ms.
- **Occlusion**: version one lets light through walls, with a `shadows` flag reserved in the API. Next: a voxel
  occupancy grid round the camera (Veil's approach), marched only for lights that ask for shadows.
- **Under shader packs**: drawn, not switched off: over the pack's finished picture (NeoForge `AfterLevel`; Fabric
  through one game-renderer mixin after the level is rendered), its translucents lit too, without the pack's
  shadows or bloom; status says a pack is on.
- **Veil**: on 1.21.1, with Veil 4.3 up to 5 installed and Iris not installed at all (Veil adds no buffers whenever
  the mod id iris is loaded, pack or not), Veil's light renderer is a backend too: point lights, a segment as points
  half its reach apart, a facing light as an area light half a block behind it. Decided 15 November 2026 from the
  same scenes drawn by both, with their cost (16, 64, 256 lights: ours +0.16, +0.82, +4.28 ms a frame, Veil +1.51,
  +3.52, +4.84 ms, on an M1 Max): our renderer stays first on 1.21.1 (`"backend": "auto"`), Veil the player's opt-in
  (`"veil"`). The same light looks far dimmer under Veil (cubic falloff, times the surface's colour), so a mod tuned
  on the renderer every node draws with would look wrong on one version; Veil also costs more below 256 lights, cannot
  draw beside Iris and waits ten seconds after joining. Its strengths, colour following the surface and true normals,
  are for our renderer to learn.

## 6. SignMod

`compat/luminel` in SignMod is decision 12's light sink: one leased group per panel, one segment light per straight
stretch of bars on one face, facing that face; multi-colour modes split stretches into pieces of at most four
strips; at most 32 lights a panel. Colours follow each piece's average light each frame, so SignMod's flash limits
and calm lights hold; `set` only when colour or brightness changes visibly. Reach and intensity from the glow. The
halo is drawn whenever a panel's runs fed no light: Luminel absent, switched off or not drawing, or SignMod's
1.20.1 nodes. SignMod compiles its compat against luminel-api from the local Maven repository.

## 7. Testing

- **Unit tests**: the registry (handles, dead handles, leases, clearing on leaving), ranking and culling, the colour
  parser, packing sizes against the shader's uniform block, the api jar free of Minecraft.
- **Server boots** of every node with Luminel alone and beside SignMod: start, stop, no Luminel error.
- **Blockpilot**: custom commands (`luminel:status`, `luminel:light add|move|remove|clear`, `luminel:lights`,
  `luminel:grid`, `luminel:backend auto|none|depth`) in a development source set, reached behind a mod-loaded check;
  smoke checks (loads, in a world, a light colours a white floor: its redness rises, a spot beyond its reach does
  not, removed it returns) on every node, with the backend forced to none as the negative control.
- **Renderers and shader packs**: Sodium on every node; Iris with Complementary Reimagined per Iris line; BSL and
  Photon on one node; downloads pinned and checked against Modrinth's hashes, never in git. NeoForge's development
  validation layer crashes Sodium, so Sodium runs set `enableB3DValidationLayer=false`.

## 8. Order of work (night of 14 November 2026)

1. Rename to Luminel (done).
2. Ten-node build, platform layer, metadata, audit, server boots, CI.
3. API hardening as section 3, the api jar, unit tests, local Maven.
4. Blockpilot commands and the smoke on 1.21.11.
5. Renderer on every tree: 1.21.11 and 26.x first, then 1.21.1, where Veil's backend comes too: the same scenes
   drawn by both, side by side, with their cost, for the owner to compare (his ask, 14 November).
6. SignMod's integration, its boots and a play test showing real light beyond the halo.
7. The renderer and shader-pack matrix.
8. Performance: light volumes, culling, measured before and after.
9. Docs and the morning report, saying plainly what was not verified.

Cut first if time runs short: performance work (keep the measurements), packs beyond Complementary. Never cut: ten
nodes building, server boots, a smoke on every node, a review before every commit, no release.
