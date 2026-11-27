# Luminel: notes for coding agents

Luminel is a coloured-light library for Minecraft mods: a mod adds, moves and removes lights through one small client
API (`dev.luminel.api`), and the library draws them with whichever backend the game in hand supports: our own
renderer, Veil's lights where Veil exists (1.21.1), or none, which the mod can ask about and keep its own fallback for.
Under an Iris shader pack every backend stands down by default, so the API says nothing is drawn and the mod keeps its
fallback: the lights could only go over the pack's finished picture, once the whole level is drawn (the pack's own
passes paint over anything put in sooner), without its grading, bloom, fog and shadows. `"drawUnderShaderPacks": true`
in `config/luminel.json` draws them there all the same. A pack that declares Luminel's contract (docs/shader-packs.md)
lights its world with the lights itself, inside its own lighting: the backend `shaderpack` hands it each frame's
lights as the texture `luminel:lights`, and the API says light is drawn.
Resource packs and mods' assets give blocks, items and entities lights without code (docs/light-files.md): Luminel
lists none itself and carries a resource pack for vanilla's glowing blocks, held and dropped items and glowing mobs,
off until the player turns it on.
`README.md` is for the library's users, players and mod developers; how to build, run and test it is here.

Our renderer lights the opaque world from the depth buffer alone, judged in game by screenshots and frame cost. It
patches no terrain shader, so it never fights Sodium; depth alone knows nothing of walls, which is what the grid of
the blocks round the camera is for.

## For mod authors

`docs/guide.md` is the guide for mods using Luminel, a task a section, from the dependency lines to what each backend
draws; `README.md` keeps the short form. Every Java example in the guide is held verbatim in
`luminel-api/src/test/java/dev/luminel/examples` and compiled against the API alone, beside stand-ins for the few
classes of Minecraft's and Create's they name, and `GuideExamplesTest` fails when one in the guide is not held there
word for word, or no longer hands Luminel what its section says. So a change to the API that breaks an example breaks
the build: change the example and its copy together, and the guide's prose with any change to what it teaches.
`docs/migrating.md` maps Veil's light API and LambDynamicLights to Luminel's calls.

## Build and run

- One source tree builds ten nodes with Stonecutter: Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, each on NeoForge
  and Fabric, each node named `<minecraft>-<loader>`. `./gradlew build` builds them all; `./gradlew
  :luminel:<node>:build` does one, as `:luminel:1.21.11-neoforge:build`. Jars land in `build/libs` as
  `luminel-<version>+<minecraft>-<loader>.jar`. Every node's build runs the registry's unit tests (`luminel/src/test`,
  JUnit, in one JVM sharing one start of the API, those tagged `startsApi`, which start it themselves, a JVM a class,
  as the API starts once in a JVM; `luminel/unit-tests.gradle.kts`): handles and clearing, a group's lights set at
  once (and what 4,096 lamps setting theirs each tick cost, under a loose bound), a group's settings, flashes, the
  blocks lights stand in for (those a light lies in or touches, counted as lights come, move and go,
  the count of changes still while only colours change or frames are drawn, a light moved twice in a second standing in
  for none until it rests, one taken away while drawn keeping its blocks until its fade ends), the game's light without
  such blocks (a torch beside a lamp keeping every level it gives, light round a wall, worked in steps the same) and as
  the client keeps it (only blocks giving off light, the nearest 256, each cluster worked out once and again only once
  it has rested, a lamp whose chunk arrives with its light looked at in the next frame, the second texture taking
  each section the first grid uploads in the same frame, lowered, and handed over once written whole, a light taking
  its blocks over gradually from the frame that texture holds them without them, a cluster whose blocks go out of
  range kept with its light and take-over, half a minute at most and the nearest up to 256 blocks, and taken over as
  far as it was from the frame it is back while the first grid reads its sections again, one worked out before a chunk
  its light reaches had its light worked out again as that comes, and one worked out again while a chunk lacks its
  light keeping the light it showed there, a block a light lies in lit again looked at in the next frame, and a cluster
  worked out before its own blocks' light spread worked out again, unrested, as it spreads), whether each
  light is drawn and at what fade (the frame's own, worked out by the game's timer before the frame's lights are
  chosen, as a mod's renderer asks, a light placed just as one taken away taking over its place and fade, one placed
  elsewhere, of another kind or reach, or facing otherwise fading in as the other fades out), lights easing between
  ticks (a light placed just as one taken away easing from that one's colour as a set on it would), the moment after the
  lights as mods are told of it (in the order handed over, one that throws dropped and its handle saying so, and none of
  its quads drawn, one removed no longer called, a quad it left short taking no corner of the next mod's), mods' quads
  as drawn (back to front, a quad's corners together, quads as far off in the order added, the cap still keeping the
  first added, the overlay quads among themselves), the frame's pick of a backend
  (made before the level, kept as the frame is drawn), leases, ranking (the best found without ranking them all, as a
  full sort ranks them), the screen from the projection the level is drawn through (its slopes, a light wholly past
  a side left out and none reaching in, a view rolled as a hurt camera tilts it and one bobbed) and the tiles laid
  over it (a light past it listed in the edge tiles), the bins of depth (widening from about two blocks, a light in
  every bin its reach meets, every light in every bin while held whole, their rows where the shader reads them, a
  set's lowest bit found exactly and its lights walked in the order of the lights' block, as the shader's pinned text
  does) and the lights a pixel tries through them (through a bobbing, tilted view every light able to reach a place on
  screen among those its tile and bin hold, round and behind the camera, spot cones narrow and wide, segments running
  deep, a light standing in its tile holds as near as the shader looks for its block; a light far off in depth left
  out),
  each owner's cap (past 4,096 its farthest set aside whatever order they came in, a light placed later in play if
  nearer than the farthest kept, the nearest back as the camera moves; past 65,536 refused), the cap with fades, what
  a frame and a tick cost with 1,024 to 16,384 lights placed and a choice of the nearest with up to 65,536 (printed,
  under a loose bound), what the debugging commands say of
  each light (drawn or fading in, else the one reason it was not, nearest the camera first) and each owner (placed,
  drawn, waiting, set aside, refused past the most kept, leased out),
  each kind as backends are handed it (a spot light a point facing its aim with its cone, handed only to a backend
  drawing cones), poses (one that throws hiding only its own group), lights given in a ship's plot (drawn where the ship
  shows them, turned with it, faded out once no ship holds them, placed by a group's pose yet aboard the ship whose
  plot holds them), Sable's ships as read (the
  companion versions, a pose's transform, a world box turned back into the plot), ships' grids (blocks addressed in plot
  coordinates, the box grown a block, bits flipped, change counts, reading and the safety net, chunks read again, the
  caps of 512 sections a grid and 2 MB in all, kept half a minute, made again once outgrown), ships' shadows (the ship
  that may shadow each light, its own or the nearest whose box meets its reach, none past shadows' reach; a light aboard
  waiting unshown for its ship volume, one in the world shown without the ship's shadow until its is ready; a place 20
  million blocks out taken through the ship entry's float matrix within a thousandth of a cell; as the ship moves, the
  ship volume of a light aboard kept and that of a light in the world worked out again, the old one moving with the hull
  meanwhile; the nearest 128 lights taking the ship entries), the hand-over as Luminel starts, groups' shadows, the
  uniform blocks every renderer writes (a segment's colour running, its bits pinned and read back as the shader reads
  them, and a standing-in light's fade), the grid of blocks that stop light (its addressing, rows read at once, window,
  reading budget, slots reused as the camera moves, bits flipped, chunks arriving and leaving, each slot noting when it
  last changed, tints and shapes kept only for sections holding glass or slabs), the lights' visibility volumes (a
  wall's shadow, a
  pillar's as wide as it hides, a lamp's own block and a strip on a wall hiding nothing, a light near a solid face
  shining from beyond it, the clear box (reaching into the whole layers of solid blocks round it, every place it holds
  there reading all of the light, the places off a floor's and a ceiling's faces within it), every share the same
  whether rays missing the box of solid blocks are marched or not; glass tinting what lies beyond it, once for a run
  of like glass, never the room a strip lying on it faces, the clear box and the mask stopping at it; slabs, stairs,
  snow, doors and trapdoors stopping a ray only where it crosses their shapes, a light lying on a slab lighting the room
  it lies in and not the one under it, one inside a shape shining from the open side nearest it, a part-filled cell seen
  from its open part, weighed by how much of it is open and read only by places whose own cell reaches it, stepping
  along each axis at most once through faces where both open parts touch the same quarter, so a wall over snow reads as
  over bare ground, no place under a slab or a trapdoor or past a door's plate reads beyond it, and a bottom slab beside
  a top slab, meeting it along a line, stays apart; the texels read as the shader reads them giving what an oracle
  worked out from the shapes says, plain and coloured, anywhere in the box and past it, either side of every cell's
  middle alike, the filtered read among them, the old blend where a place's own cell reaches all eight, a place within a
  solid cell reading every open one round it, an open doorway without a seam, the wall under a shelf of slabs reading
  none of them, every shape's open points in its open part, fewer than the most kept, and a lectern's on its mirror
  planes, the shapes whose open part wraps a core (a lectern, an end portal frame with its eye, a piston head) and their
  points on each side (an empty half's its open points), a lectern's shadow behind it by its share on that side, its lit
  side unshadowed, alike either way, each cell's mask naming the one wrapping cell within a block of it, or many
  (lecterns side by side, a lectern beside a piston head, read as the oracle says),
  a strip standing in there taking its block's light out as far as its shadowed light replaces it (the stand-in base
  held to the shader's text line for line), what is left of that light recoloured wholly out to the light's last
  level and given back at the strength of whose light it is (the reach and its sums held likewise), a light taken
  over and fading shaded faded in whole, the same at every fade, and crossed by its fade with the pixel without it, so
  on the line between its blocks' light and itself settled (the cross held likewise), the board over
  its post read where pixels read it, its places from the
  game's own lectern model, by its sides' share, the shader's side share the one the test reads by, a volume too tall
  for a third layer reading its wrapping cells by one share, the texels written within the budget as in one go, the
  shader's cube of eight cells, and the known
  limits pinned: a band behind a low step, a step where a cell is reached only round a corner, and a gap between solid
  blocks meeting along an edge shut beside a part-filled block), the shapes' names (the last of 255 told once, none
  after), open quarters, open shares and open points, glass's tint from its sprite, how they are kept (entries, the
  frame's budget, worked out again only as a light
  moves or a block in its box changes, a change outside its box looked at once, the old one shown meanwhile and uploaded
  whole as the texture is made again or the volumes packed again while the next is written, glass placed or broken among
  them, kept a while once not drawn), worked out on workers (the same texel for texel as at once, work for a light that
  moved or went dropped and not counted, no more jobs in hand than the workers take, a light placed just as another
  taking a copy of its volume but working its own out once a block in its box changed, none working into the volume a
  copy reads meanwhile, a light taking over another's place taking its volume and plane over at once, the mask marked in
  a copy that takes its place, emptied where the window moved meanwhile, a mask job left unfinished as the volumes are
  cleared dropped before another marks the same copy, the copy of the grid a job reads kept as copied), where they lie
  in their texture (shelves, reuse, growth) and the mask of where each light round the camera may be shadowed (clear
  only where every place reads all of the light, planes kept as lights come and go), where a backend whose shadows
  count a light's own block draws a strip from
  (`ClearOfBlocks`: half a block behind in the open or run into a corner, just short of a wall behind it, just before a
  face it lies on, nowhere when set into a block), and the pass's times, written with a full stop whatever the system's
  language, the surface grid's colours (a sprite's mean over the pixels that show and its contrast, a face's colour
  from its quads, an overlay laid over it, tints, a face without quads; the palette's entries, their texels, nearly
  equal faces sharing one, the nearest once it is full), and the shader-pack contract:
  the texture's packing read back as the include reads it (the header, the
  lights to the bit, a spot light's cones, a segment's colour at its other end, the caps of 256 lights and 32 a tile,
  every light reaching a position, a spot light's within its cone, found in its tile), the backend that writes it,
  and the include against the renderer's maths and the packing's layout, the light shader's pipelines, each
  variant, the particle shader's and the hand's lightmap's against what their shaders, with what they import, declare
  under each pipeline's defines: the blocks
  it binds and the samplers it names, from 26.2 every one declared, before only those read, as OpenGL keeps no
  other (on 1.21.1 the core shader programs, the light shader's among them, listing exactly those), each of those
  passes and the particles' binding just the samplers its pipeline names, the half target cleared to none kept (all
  four channels zero), every core shader under every set of the
  defines its pipelines and headers choose among calling only functions of Luminel's it defines above, by name and
  number of arguments, every read of the scene a texelFetch of the pixel's own texel and the scene readied once a lit
  frame just before the one draw reading it, as a texture barrier asks (`SceneReadTest`), and whose particle shaders
  are in use (a resource pack replacing one keeping them), and the packs'
  block
  lights: a file read (an entry as Bedrock writes one, reach by light level, the states a light holds for, a light
  turned with its block's facing, each mistake with its line at the cost of its light alone) and the lights placed
  for the blocks found (blocks side by side one segment between them, taken away as a block goes, a chunk leaves or a
  section passes out of the window, the nearest
  sections' kept past the most placed, read and placed within a frame's budget), and their item and entity lights: a
  file read (an item's reach by its block's light level, an entity's written, conditions, each mistake with its line,
  LambDynamicLights' files as far as Luminel reads them) and the lights placed for the things found lit (each where
  its pose puts it, changed and taken away as offered, the nearest kept past the most lit, only the nearest casting
  shadows). The build with its
  tests, the audit and the boots are the automated checks, and the renderer is judged in game.
- `luminel-api/` builds the API alone, `dev.luminel.api` from the shared tree, as `dev.luminel:luminel-api` at the
  library's version, compiled for Java 17 against JOML, which its POM names; `./gradlew
  :luminel-api:publishToMavenLocal` puts it, with its sources and javadoc jars, in the local Maven repository for other
  mods to compile against. Its `checkApiDump`, part of the build, fails when the API's public and protected
  signatures, read from its classes by the toolchain's javap
  (a sealed class's permitted subclasses and deprecations among them), differ from `luminel-api/api/luminel-api.api`,
  which `./gradlew :luminel-api:apiDump` writes afresh, when they differ from the dump at git's HEAD under its version,
  hold a compile-time constant, or the dump is missing (`luminel-api/api-dump.gradle.kts`, which the test kit applies
  too). Its
  `checkApiSources`, part of the build, refuses Minecraft, loader and Stonecutter names in the API's sources, and its
  unit tests (`luminel-api/src/test`, JUnit) check the lights and the status as values (a segment's colours at both
  ends among them, its equality, and standing in by level), a frame's quads as a mod
  adds them (corners from the camera, given in the world or from it, colours times their alpha, one count for both
  views, the overlay quads apart under the same cap, a quad left short dropped as its call ends, every quad of a call
  that throws, the cap and the room under it, who may add when), the API before and as
  Luminel
  starts, a group given lights both by `add` and by `set` logged once for its mod, a group made for a level placing
  lights there alone and none once left (one for another level logged once), groups kept for a key (by identity,
  never equals or across owners, the same while the key lives, looked up without making one, one let go cleared by a
  later call of any of the three, a forgotten one at once, another level's cleared for a new one, a lease given every
  tick renewing it, only the client's main thread clearing a lit one), its version against the library's,
  the Java examples of the README and the guide (`docs/guide.md`), held
  verbatim in `src/test`'s `dev.luminel.examples`, outside the API's package, so they compile against its public types
  alone, beside stand-ins for the few classes of Minecraft's they name, and run (the guide's against the test kit),
  and that its compiled classes name nothing but Java, JOML and the API. Those that start the API are tagged
  `startsApi` and run a JVM a class, as the node's do.
- `luminel-api-testkit/` builds the test kit for mods, `dev.luminel:luminel-api-testkit` at the library's version,
  Java 17, on the API alone and no test framework: `TestLuminel`, which a mod's unit test starts the API with in
  Luminel's place (docs/guide.md 14, docs/plan.md 4), and which luminel-api's tests and the guide's examples run
  against too. Its tests (`luminel-api-testkit/src/test`) share one JVM, as a mod's do, and every node's
  `KitContractTest` plays one script through the API against the kit and the registry at once, holding the lights,
  handles and settings it keeps to Luminel's (reaching the kit through `src/test`'s `dev.luminel.testkit.KitEngines`);
  `./gradlew :luminel-api-testkit:publishToMavenLocal` puts it beside the API. It is not the API, but its public
  signatures have a dump of their own, `luminel-api-testkit/api/luminel-api-testkit.api`, which its `checkApiDump`
  holds them to as the API's does (`./gradlew :luminel-api-testkit:apiDump` writes it).
- `luminel-packs/` builds Luminel for Shader Packs (`luminel_packs`), the optional jar beside Luminel that writes a
  patched copy of each shader pack it knows on the player's machine (docs/shader-packs.md), one jar per loader,
  `luminel-packs-<version>+neoforge.jar` and `+fabric.jar` in `build/libs`, at its own version
  (`luminel-packs/gradle.properties`). It touches no class of Minecraft's, so one jar serves every node of its loader:
  `src/main` is the patcher, `src/neoforge` and `src/fabric` the entry points, each compiled against only its loader's
  oldest API Luminel runs on (FML 4, Fabric Loader 0.16.14), and the build copies Luminel's own `luminel.glsl` into
  the jar. A held patch (`PackPatch.HELD`: BSL's, until its author permits publishing a modified version) lies in
  `src/held/resources`, which only the tests and each loader's dev jar carry, applied only where carried: `assemble`
  builds that jar beside the release jar as `build/devlibs/dev-held-luminel-packs-<version>+<loader>.jar`, outside
  `build/libs` and named apart from the release jars, for the play tests alone. Its unit tests
  (`luminel-packs/src/test`, JUnit) check the patch files' reading and edits, the copies (written beside the zip, the
  zip untouched, an up-to-date copy kept, a changed patch or include rewriting it, another release, a missing anchor,
  a crafted zip, a folder in the way and a copy that cannot be read each refused with a line in the log, the other
  packs still copied) and the shipped and held patches (a held one applied only where its file is carried), which
  they also apply to the pinned releases' zips once `node tools/renderers.mjs --fetch photon makeup bsl` has put
  them in `build/renderers` (skipped otherwise, and failed under `-Pluminel.packs.fetched`, which CI passes once it
  has fetched them, so a pin moved without a patch fails).
- `node tools/audit.mjs` audits the jars in `build/libs`: one for every node, each with only its own loader's metadata
  and classes, that metadata pinning its node's Minecraft versions (and Fabric's marking the library client-only) and
  naming a mixin config the jar holds, with every mixin it lists, nothing of Blockpilot's or Veil's, and the API's
  classes as `luminel-api`'s jar has them: the same classes with the same access, supertypes and public and protected
  members (their bytes differ, as each node compiles them for its own Java); and Luminel for Shader Packs' two jars,
  each with only its own loader's metadata and half, pinning the Minecraft versions its properties name, none of
  Luminel's classes and no shader but Luminel's include; and no jar in `build/libs` or `build/devlibs` but those dev
  jars, judged by their paths, holding a held patch's file.
- `node tools/include.mjs [--check]` writes the shader-pack include, `luminel.glsl` (docs/shader-packs.md), from the
  renderer's lighting maths: `lighting.glsl` marks the parts packs share (`// <shared with luminel.glsl>`), and it
  copies them into the jar's include (`assets/luminel/shaderpack/luminel.glsl`) and its copies in `docs/` and the test
  pack. Change the maths in `lighting.glsl` and run it; the build's unit test fails while they differ.
- `node tools/boot.mjs [node...]` boots each built jar on a real dedicated server of its loader, as players install
  it, beside Luminel for Shader Packs' jar for that loader: the server must start and stop cleanly and never start
  either's client half. Servers are kept in `build/boot/`.
- `./gradlew :luminel:<node>:runClient` starts a dev client of that node, its world and logs in
  `luminel/versions/<node>/run`; `-Pluminel.blockpilot=1.4.2` adds Blockpilot (github.com/sparten11740/mc-blockpilot),
  the client mod that drives the game for screenshots and checks, at the release `blockpilot_release` in
  `luminel/gradle.properties` pins for the play tests, whose launcher is then
  `luminel/versions/<node>/run/blockpilot/blockpilot` (`cmd luminel light red 8` runs the command as the player). The
  active node, the one the sources are checked in for, is `1.21.11-neoforge`; switch it with the "Set active project
  to ..." tasks and switch back before committing. To see Veil's lights on a 1.21.1 node, put Veil's jar from Modrinth
  (its SHA-1 checked against Modrinth's API) in that node's `run/mods`, or play with `--mods veil`; `/luminel backend
  veil|depth|auto` then holds the pick to one backend or lets it go.
- CI (`.github/workflows/build.yml`) runs only when the owner asks for it (`workflow_dispatch`: `gh workflow run
  build.yml`), never on a push or pull request, as this private repository's Actions minutes are limited. It builds
  every node with Luminel for Shader Packs (fetching the pinned Photon, MakeUp and BSL first, for its tests), audits the
  jars and boots each on its server, one job per node.
- Gradle's toolchains fetch the JDKs; the daemon runs on 25 (`gradle/gradle-daemon-jvm.properties`). The code compiles
  for 21 on 1.21.x and 25 on 26.x, so shared code keeps to Java 21, and `dev.luminel.api` to Java 17.

## Testing in the dev client

- `node tools/playtest.mjs [--node <node> | --nodes all] [--smoke] [--keep] [--backend <id>] [--renderer <setup>]
  [--mods <mod,...>] [--ship-shadows off] [--game-fog off] [--surface-grid off] [--face-normals off]
  [--half-res on|off|auto] [--moon-yield off] [--shots <folder>] [check...]`
  plays a node's dev client through Blockpilot
  and says what held; `--list` names each check and what it plays, `--smoke` plays only the smoke checks, naming checks
  plays those. With no client of the node running it starts one with Blockpilot's release (`runClient
  -Pluminel.blockpilot=1.4.2`, or `--blockpilot-jar <jar>` for one built locally) and quits it at the end unless
  `--keep`. It plays in a fresh flat world, `luminel-test`, kept to be looked at when a check fails. It exits 0 when
  every check held or was skipped, 1 when one failed and 2 when the game could not be reached. One dev client at a time
  on a machine: the GPU is shared.
- `tools/playtest.mjs` is the harness: the options, the client's start and quit, the world, and each check's start.
  `tools/playtest/` holds the checks by topic (`start`, `packs`, `lights`, `shading`, `colours`, `ranking`, `walls`,
  `translucents`, `particles`, `hand`, `strips`, `stand-ins`, `light-files`, `ships`, `diagnostics`), each module
  listing its checks in play order with their constants beside them; `pad.mjs` is the pad, wall and room they share,
  `run.mjs` the run's options and outcomes. A check is `{name, about, run, smoke, needs, moonWhole}`: `about` is its one
  description, which `--list` prints, and `needs` names what it requires (`drawing`, `own-shading`, `shadows`,
  `glass-tint`, `volumes`, `own-renderer`, `own-pass`, `own-normals`, `translucents`, `particles`, `hand`,
  `stand-ins`, `spot-lights`, `after-lights`,
  `sable`, `create`, `shader-pack`, `no-pack`, `contract`, `pack-bloom`), judged from one `luminel:status` read as it
  starts.
  The first unmet need skips the check, saying why, but for a backend drawing: its absence fails a plain run, where
  every tree's renderer draws. A check judging what a light adds over the moonlit pad against the pad without it sets
  `moonWhole` and plays with the moon's light whole on the players' path (`luminel:moonyield off`, the sky's part
  zeroed in the same shader): with the moon yielding to the light it would read the moon's withdrawal as part of the
  light (`strength`, `turned-entity`, `glass-strip`, `glass-doorway`, `gradient`, `stand-in-warm`, `entity-lights`).
  Adding a check is adding it to its topic's module.
- The checks of light read the picture on a white concrete pad at midnight, the daylight cycle off, from a camera ten
  blocks over its centre looking straight down, so no sky is in it: Blockpilot's `pixels name=@x,y,z r=0.3` gives a
  spot's mean colour, and a light's tint there is its channel over the mean of the other two (redness r - (g+b)/2).
  Each change waits 20 ticks before the picture is read, at least ten frames, as a light fades over three ticks and the
  renderer's uniforms go through a three-deep ring. A light hangs 1.5 blocks over the pad with a reach of 6, and must
  raise its tint by at least 23 where it falls and move a spot 7 blocks south, past its reach, by less than 5 (the
  camera sees only 7 blocks east and west of its centre). Since the falloff of 19 November (docs/plan.md 5) a scene's
  light reaches far enough to keep 0.55 to 0.6 of the strength it had before where it is read, and a bar that sits on a
  reading is the old one times the share the falloff leaves there (docs/checks.md, 19 November).
- The smoke checks play on every node. Where no backend is available under a renderer or shader pack, `lights` expects
  `drawing=false` and nothing drawn. `packs` expects nothing drawn by default under a pack and the light drawn after
  `luminel:shaderpacks draw`; under a pack declaring the contract the backend `shaderpack` draws either way. Every other
  check starts with `luminel:shaderpacks draw`, so under a pack without the contract it reads the lights over the
  pack's picture; under one with it, the checks needing `own-shading` are skipped, as the pack shades the lights in its
  own lighting, fog and bloom. `quiet` plays last, so that it reads the whole log; `--mods sable` brings Veil, which
  rewrites every core shader on 1.21.1, so a change to the 1.21.1 shaders is played with it.
- The readings and controls below are what `--list` cannot say; each threshold sits with its constant in its module.
- `smooth` reads frames through `luminel:watch`, as Blockpilot's `pixels` reads only the last frame before a tick. At a
  cap of ten frames a second the first round showed no frame part-way, the second two.
- `spot` (reach 12) fails under `--backend none` and without the cone: the spot under +53, 0 beside, the point beside
  +22 on 1.21.11. Under a pack whose bloom carries a pool past its edge (the test pack's) the spot beside may keep a
  quarter of what the point gave it (+1 of +73; +18 of +109 at reach 6 before the falloff of 19 November). Under
  `--backend veil` on 1.21.1 it holds: the point beside +23 (ours +22), the spot under +45 with Veil 4.4's own spot
  lights and +39 with 4.3's area lights (ours +53), 0 beside and aimed sideways. At reach 6 before the falloff it
  failed on its control alone, the point beside +14 (ours +24), as Veil's light ran dimmer past half its reach.
- `screen` hangs a red light over the pad and a blue one 40 blocks east of the camera at its height, within reach of
  the plane through the eye but wholly past the screen's side: the status must know the screen and say 1 of 2 lights
  written, and the pad must take the red light. It fails where the projection is not handed over (`unknown, 2 of 2`),
  as where a loader's mixin no longer applies.
- `sight` fails where a backend is not handed the frustum the game culled by; `overlap` (every channel at most 250)
  where a renderer still adds.
- `colours`: a closed hall of white concrete, 11 by 9 and 4 high, with a strip of reach 8 on each wall, the floor and
  the ceiling, each a colour of its own. Read a block from its own strip, the surfaces keep 0.75 of that strip's
  saturation on average with all six lit and the west wall, the least, 0.40 (0.47 and 0.10 before the falloff of 19
  November; screened into one another, a quarter dimmer, 0.45 and 0.18). The floor's strip then stands in for a light
  block of level 1, so the stand-in shader draws the hall, and every surface reads within 5 of that. Last, the magenta
  and the green strip alone, at reach 16, read every quarter block along the north wall: the band paler than 0.3 is 3
  blocks wide and the saturation changes at most 0.24 over a block; at reach 8 the falloff of 19 November narrowed the
  band to 1.25 blocks, and with the strongest light setting the colour (fd89b1d, at the falloff before) it was 1.25
  wide, a seam, and it fails.
- `steady`: a magenta light and a cyan of reach 16 0.75 blocks either side of the closed room's floor's centre, shut
  from the moon, whose light yields to the cyan on purpose; as the cyan comes up from a quarter to full, the floor
  between them loses no channel (red 131 throughout on 1.21.11; 159 on the moonlit pad before the moon yielded). With
  the strongest light setting the colour, and with one factor scaling the whole sum (ad8c8bf), its red fell from 174 to
  133 at reach 4 before the falloff of 19 November.
- `owners-room`: the owner's room as in the stills he chose the falloff and brightness from (docs/plan.md 5): in the
  `colours` hall three runs on the floor, red 1.5 blocks from the west wall, cyan along the middle and orange 1.5 from
  the east wall, standing in for light blocks of level 12 at reach 12; the west, back and east walls, read a block up,
  each lean toward their nearest run's hue by at least 0.05 and read no paler than 0.3 (on 1.21.11 100,49,48 at 0.52,
  77,131,121 at 0.41 and 100,74,32 at 0.68). On 9c285746, before the falloff, the walls read cream (206,171,163 at
  0.21, 221,238,226 at 0.07, 206,210,136 at 0.35), and it fails.
- `glow`: the glow is one quad of the announced frame (`LitFrame.quads`, `quads=1` in the status): +88 and +88 on
  1.21.11, crossing 88 81 82 88. Drawn under the light instead, as a mod's renderer would without the moment, it
  flashed to 108 (played before the glow moved to the frame's quads, which cannot draw there). It then reads the
  glow blended (`blend=alpha`), which dims the pad's blue, and added (`blend=add`), which dims no channel (on 1.21.11
  the pad 60,62,97, blended 128,51,69, added 149,73,103). Last, two glows overlapping, a blue square a block over a
  red one, added nearest first, then the colours swapped: drawn back to front the pad reads bluer by 61 with the blue
  above (on 1.21.11 82,26,133 against 112,26,102); drawn in the order added it read -61.
- `fog` and `bloom` play with the test pack (`--renderer iris:luminel-test`) and the patched packs
  (`iris:photon+luminel`, `iris:makeup+luminel`, `iris:bsl+luminel`); the far look is 190 blocks at 12 chunks (the
  test pack's pool +127 near, 0 far). `bloom` lights a red strip lying on the pad, reach 2, whose bright line blooms
  where a point's pool, bright over a fifth of its reach since the falloff of 19 November, did not past its reach (+1
  of +149), and reads the pad 2.5 off its middle (+26 under the test pack, 0 drawn over its picture). It is skipped
  where `tools/renderers.mjs` says the pack's bloom never carries a pool past its edge (Photon's is faint, MakeUp's
  takes only what is nearly white, BSL's left the pad +2). BSL fogs that far look in the overworld only with its far
  vanilla fog at 3, which `iris:bsl+luminel` sets (+152 of +180 kept without it). Both fail with the lights drawn over
  the pack's picture (`--backend depth`), which neither fog nor bloom touches.
- `debug` reads the client commands' answers from Blockpilot's `! chat` events, which carry every line the chat window
  shows; `--shots` keeps the overlay over the capped grid and over a light of each kind.
- `strength`: the moonlit pad keeps 92% of what the dark room's floor gets (+59 against +64); screened alone, filling
  only the headroom the moonlight leaves, it kept under 80%.
- `surface`: with each light keeping its own colour on every surface, the lime reddened at least as much as the pad and
  the black concrete's red rose as much.
- `alpha`: a resource pack gives white concrete a yellow texture whose alpha is 254, the mark of a particle lit
  already, taking the pad's blue from 97 to 104 down to 0: a red light reddens it by at least 23 (+56 on 1.21.11),
  where a pass leaving every such pixel alone read +0. Skipped from 26.1, where such a block is translucent
  terrain.
- `dim-wall`: in the closed room, a light block of level 5 at the foot of its grey concrete west wall, a red light of
  reach 16 two blocks before the wall, the wall read every eighth of a block along two rows at default and Moody
  brightness: red rises to 30 at least (37 to 40) and no place steps more than 3.5 from the slope of the four round it
  (0.8 to 1.2 played). It fails under `--surface-grid off` (4.2 to 9.3; 5.1 to 19.5 at reach 8 before the falloff), the
  surface's colour then read off the picture's few dark levels alone, which shows as contours.
- `dark-wall`: a blue lamp (reach 6, 1.5 blocks up) in a closed room of red wool turns the floor under it bluer by 41
  at least (+52 played, 24 20 68): in a dark room a lamp keeps its own colour on a wall of any other, the block's
  colour counting as a grey until the game's light shows hues. With the wool's hue taken in the dark it read +25 at
  reach 3 before the falloff of 19 November, against a bar of 70.
- `hatching`: a white strip of reach 32 lies a 32nd off a white concrete wall 10 high, 8 blocks up; the middle fifth
  of the frame, 3.5 blocks under the strip from 23 blocks, read pixel by pixel (`readPicture`) with the depth as it is
  and as coarse as a 24-bit buffer's at 3840 by 2054 (`luminel:coarsedepth on`, scaled to the window's height, as
  NVIDIA's at 4K): at most 0.1% of it may move a channel by 3 (0.00 to 0.02% played), and with every normal rebuilt
  at least 2% must (5.6%), the strip falling behind the tilted wall pixel by pixel. It reads the wall again from 45
  blocks, at 60 degrees to its face (0.02%, 5.2% rebuilt) and at a graze, 82 degrees (0.02%, and 0.02% rebuilt, the
  depth's noise small at a graze), near the edge of the grid that tells blocks from entities: with the block looked
  for a 4096th along the view ray, short of the depth's error there, those read 0.13 and 0.37%. It waits 100 ticks
  for the grids round the camera to read the wall (at 20 ticks, its blocks unread, it hatched 5.7% either way). It
  fails under `--face-normals off`. From 26.2 the depth is reversed and precise, so coarse steps alone only tilt the
  whole wall a little and hatch none (0.02% rebuilt): the coarse depth first puts it on the steps of the standard
  24-bit buffer it stands for, the depth 1.21.x's players have, and then hatches it as there (26.2 and 26.3 0.01%
  and 5.30% rebuilt, 0.02% and 4.58% from 45 blocks). It tests the snap; 26.2's own depth hatched 0.01% here. The
  steps are rounded by `round`, as past 2^23 a float's half is a tie that rounds to even.
  `turned-entity`: a white block display turned 30 degrees, lit at 45 degrees to its
  face, reads within 5 a channel with and without faces' normals (93,96,123 either way, the light +43); snapped to its
  nearest axis whatever its angle, by a build without the bound that no switch plays, it read 58,59,89.
  `tilted-entity`: a block display 10 blocks wide turned 6 degrees, in the air, the hatching check's strip lying on its
  face, seen as that wall is: its faces' normals may move at most 0.5% of the middle by 3 (0.00%); snapped by the
  angle alone, wherever the face stood, 31.6% moved, the strip falling behind the flattened face on one side, and it
  still hatched 2.8%. Both name their cube's block as the version reads it (from 26.3 by `id`, before by `Name`) and
  fail where the game logs that it could not read the cube's data: summoned with `Name` on 26.3 the display held air,
  `turned-entity` reading the grass behind it (+3) and `tilted-entity` holding on the grass alone.
- `game-fog`: the water's fog ends at 24 blocks with the player out of it, and blindness's runs from 1.25 to 5, so
  the pool is fogged once and not twice. It fails under `--game-fog off` (water +57 from both heights, at noon as
  much far as near).
- `glow-fog`: a mod's glow, four squares drawn as the frame's quads, through the same water, blindness and noon fog as
  `game-fog`'s pool, by the same bars; it fails under `--game-fog off` too, the quads then drawn unfogged (on 1.21.11
  at noon +93 far against +83 near, where fogged it reads +29 against +82).
- `clear-box` reads its seven lights and strip over the pad, beside the wall, from over the pad's centre, with
  `luminel:clearbox off` and `on` in turn: every box reaches into solid blocks (8 of 8 on 1.21.11) and none of the
  1196 by 864 pixels read differs, the lights moving 83% of them; on a build without the boxes reaching into solid
  blocks the status counts none, and it fails.
- `walls` and `mounted` are skipped where `shadows=false` (a pack drawing the lights itself, `--backend none`). The spot
  east of the wall reads dimmer for no fault of the light's (+29 against +50 on 1.21.11, reach 16), so it is held to
  15. `mounted` (reach 8) reads +55 under the strip and +56 beside the lamp. Shadows counting a light's own block, as
  Veil's own march does, leave `mounted` dark. Under `--backend veil` on 1.21.1 both play with Veil's occlusion,
  alike with Veil 4.4.2 and 4.3.2: `walls` west +46 and east +32 without the wall and east 0 with it (ours +50, +29,
  0), `mounted` +30 under the strip and +54 beside the lamp (ours +55, +56), where Veil's occlusion as it comes read
  +0 and +0 before the falloff of 19 November.
- `glass-tint`, `glass-strip`, `glass-stand-in`, `glass-doorway`, `glass-blink` and `glass-blink-strip` need our
  renderer with shadows (the volumes carry the tint; Veil's lights pass glass as it is). `glass-tint` reads the `walls`
  pad with a white light: past red glass and red panes +16 redder than the open pad, 0.81 of its red kept, where it read
  +0 and 1.00 before the tint; tinted glass stops it (+37 past it before), and with `luminel:shadows off` red glass
  tints nothing. `glass-strip`: a strip lying on red glass or a red pane reads as on clear glass to the bit, and on
  clear glass raises the pad's red by 33 at least (0 with its light not added). `glass-stand-in`: past the pane +49
  redder and -1 warmer than the white light alone, where the stand-in light's own hue recoloured its block's leftover
  light white (+2 redder before). `glass-doorway`: a cool white light standing in keeps its hue past a doorway in red
  glass as past one in clear glass, its redness and blueness along the doorway's line within STILL (7 to 54 apart, the
  blue lost, while a kept hue code decoded blue 255 as 0), past clear glass raises the pad's blue over the block's light
  alone by DOORWAY_BLUER as it turns that light to its hue (+45 to +63 played, 0 with its light not added), and with the
  doorway shut the red glass reddens the pad seen past the wall's top by GLASS_REDDER (+55; read where the camera saw
  the glass itself, it held with no light, +26). `glass-blink` (a point light) and `glass-blink-strip` (a strip standing
  in on the wall's face) read every frame shown as glass came and went, a volume made at each change and one coloured
  while glass stood; the strip standing in on every frame; with the grid not told of glass a volume was not made at
  every change nor coloured with glass (made 3, 3, 3, 4, 5 and coloured 0, 0, 1, 0 for the light, 6 and 0 throughout for
  the strip), with a volume held back while worked out again every frame held back, and with the strip told not to stand
  in every frame standing in for none.
- `partial-blocks` needs our renderer's shadows and stand-ins. A closed room on the pad under an open one, the ceiling
  between them bottom slabs, stairs or slabs round a closed trapdoor, a red light of reach 16 under it (its lights reach
  16, the low steps' 12, keeping 0.55 to 0.6 of what 8 and 6 gave before the falloff of 19 November, from before which
  each fault's reading is): the upper room's
  wall just over the floor moves less than 5 (0 and -3; +50 and +31 with shadows off); a light lying on a slab lights
  that wall (+71) and the lower room's wall 0.1, 0.3 and 0.6 under the ceiling as little as on a full block (0, 0, 0
  against 0, 0, 0; 18, 19 and 3 with a cell weighed by its open share, as 3d72194 had it), and lit from under it,
  that wall reads within 5 under slabs as under full blocks (+63, +78, +87 against the same; +97 and +124
  at 0.1 and 0.3 with the open share), each ceiling's readings against its own room unlit, as the wall's top under
  slabs is moonlit (23 23 34 against 7 8 8 under full blocks on 1.21.1 Fabric: read against the slabs' unlit room, a
  full block read 6, 8, 4 there and 2, 3, 1 on 1.21.11), a block beside the wall keeping the light's clear box off
  it and another's shadow marking its blocks; a light a 32nd under the trapdoor lights the room under it (+46) and
  not the one over it (-2; +64 with shadows off).
  A closed door in the `walls` wall leaves the pad past it unlit (0) and an open one
  lights it (+41; +48 closed with shadows off), read from east of the wall, which hides that pad from over the pad's
  centre; standing in for a light block, the game's light past the closed door reads +35 redder and no warmer than dark
  (its own 35 warmer). A strip standing in a 32nd over rails lights the pad beside them as over air (+56, +36), and a
  light past leaves as past none (+40, 0; -70 with blocks that stop a player counted solid). A light lying on a
  ceiling of closed trapdoors lights the lower room's wall as little as on a full block (0, 0, 0, read over spots of
  0.08 that keep off the room over it seen through the trapdoors' holes; 41, 5, 0 with the block-wide footprint read
  across the plate, as 13b6e4e had it), and the pad within the closed door's block, 0.3 past the wall's face, takes
  none of the light before the plate (0 over a spot of 0.08, +72 with shadows off; 9 on 13b6e4e over a wider one,
  against +85). With the door open the pad through the doorway, read 0.18 and 0.06 either side of the door's block's
  face, steps across it no more than its slope either side (1; -15 on ef56ef1, whose face rule cut the cell beside the
  wall from the door's side alone). Behind a full block, snow seven deep and a path, lit by a strip facing every way
  under a slab's top 0.5 west of the row, the pad reads dark (0); behind a slab the known band, 7, 5, 3, 1 and 0 at
  0.05 to 0.8 past it, bounded by 0.35, 0.27, 0.15, 0.06 and 0 of what the spots take with shadows off and a byte (21
  and 15 with the slab's cell counted whole). The `walls` wall under a shelf of slabs one deep, lit from a strip facing
  up on the pad two blocks before it, takes as much light as without the shelf (+39 against +38; +60 with the cells
  joined within the eight a place reads, which read the slabs round through the room). Where the shelf ends against a
  side wall, lit from a light under its top before it, the side wall just under the shelf steps across the shelf's face
  no more than 0.18 of its reading and a byte: the known limit of a cell reached only round a corner (4 on 1.21.11, at
  most 9; 10 before the falloff, alike in five fresh worlds, its walls light grey concrete: stone's texture turns by the
  block's place, so its spots read 3 to 17 by where the pad lay). The lectern's readings are held to what the volume
  mirror predicts for their places, within 0.03, the mirror's agreement with the game. A lectern's post beside a strip
  on the floor in the block east, north or south of it takes all of what it takes with shadows off on each side (1.00 on
  each on 1.21.11, 26.3 and 1.21.1; fcdbf1b, one share round the post, 0.95 and fails; 0.82 with its open point within
  the post, and from the south with it on the post's north side). The pad 0.2 past a lectern turned to each facing, from
  a strip facing down a block across 3 over the block on either side of it along the axis it faces, takes from the
  mirror's 0.773 less 0.03 to 0.85 of what it takes with shadows off, short of every fault's 0.95 (0.01 to 0.02 over the
  mirror, for no cause known), and the pad 0.6 past it and the base's lit edge all of it, alike all eight ways (0.77 to
  0.79 and 1.00 on every node; fcdbf1b 0.95 and 0.90 to 0.91 and fails; ef56ef1 0.77 from the south but 1.00 from the
  north; with the side shares along x read by those along z, 1.00 lit along x, and fails). The pad beside an outer
  corner of stairs under a block's shadow edge reads as beside its mirror image within 3 (+10, +7, +5 on both, at least
  6 asked; 0 against 13 on ef56ef1), set as the outer corners asked, or skipped on 1.21.1 where its setblock sets both
  straight, and the pad north of a lectern facing east as south of it, lit from over the plane between, red glass in the
  volume too, and lit from the north as south of it from the south. The tops of a row of slabs and stair treads beside a
  light read as with shadows off (0). The `walls` wall over snow one, four and seven layers deep, bottom slabs, paths
  and closed bottom trapdoors reads as over the bare pad 0.1, 0.25 and 0.4 over each top (0; with part-filled cells
  closed, as 47a58ce had them, -136, -143 and -41 over a snow layer). A threshold closing cells at least half filled
  held those floors: the filter reads the cell above once a place is past its cell's middle, so only a block whose top
  lies under the middle can band.
- The strips' faults below were read before the falloff of 19 November. `end`: +31 over the strip's end; a strip
  shaded from its nearest point, the end, only grazed the wall (+0). `cove`: +63 low and +33 high, its intensity 0.67
  drawing it as 0.4 did; a strip lit from half a block over itself lit the wall brightest half a block up (+67 against
  +79). `housing`: +0 on the carpet and +37 beside it; with the lift given to every surface turned the strip's way the
  carpet read +165. `corner`: +49, +39 and +11 from the edge out; a strip lifted along its facing lit both surfaces
  brightest a quarter of a block out (+70, +84, +31). `grey-wall`: +67; light only multiplied by the wall's own colour,
  which the strip's game light lets the renderer know, raised it by 43 against a bar of 90.
- `gradient`: a segment of reach 4 hung half a block before the `walls` wall, 1.5 over the pad, running from red at
  its north end to blue at its south end over 5 blocks, the face read every half block at its height (a hundredth on,
  as Blockpilot takes a whole coordinate for a block's centre): red less blue +81 to +82 by the red end, falling 18 to
  22 a step to -82 to -84 by the blue end, the middle +55 red and +55 or +56 blue (1.21.11, 26.3, 1.21.1 with Sable);
  under the test pack 190 to -148, steps 19 to 63. With the end colour left unread it reads red throughout (82 to 111)
  and fails. Under `--backend veil` it runs 34 to -35 without a step but fails on brightness alone, the middle +15 red
  and +16 blue, as Veil's light runs dimmer.
- `stand-in`: the pad beside the strip reads blueness +16 and red 186 lit plainly, against -9 and 177 by the game's
  light alone; standing in, blueness 83 and red 108. `stand-in-warm`: red over blue +20 against +16, where the strip's
  own hue screened over the moonlit pad read cooler (-2 against +16), and a light at par giving back less than it took
  out, before ea312f2e, read +14 and 5 dimmer. `stand-in-fade`:
  letting the blocks go at once put their warm light back at once under the fading blue, redder than either.
  `stand-in-facing`: neighbours within 3 and pink 0.5 played, where pixels the strip's facing let go kept the warm game
  light in streaks (0.11, and 29 askew). `stand-in-graze`: the wall under a cyan strip dimmed to 0.2 reads red over
  green 0.21, its colour's own, where a light under a quarter of full strength left part of the game light warm (0.52 to
  0.58). `stand-in-dim`: the light-blue strip at half strength, by colour and by intensity, lifts the pad 1 and 3 blocks
  off by 0.51 to 0.56 of its lift at full over the pad without its blocks on 1.21.11 (0.50 to 0.58 on the other
  nodes), where giving their light back at full read 0.91 to 1.07.
  `stand-in-own-face`: a white carpet among the strip's light blocks, the strip lying inside it a 32nd
  over the pad, keeps its top within 3 of the game's light alone at full and at half, the pad beside dimming to 0.50 to
  0.53 of its lift; found by a sixteenth's step alone the top read 115 172 247 and 90 118 183 against 199 181 176. The
  stand-in checks read what the game's light alone lights as the mean of sixteen frames (`readSteady`,
  `readPointsSteady`): its block light flickers each tick, by up to 5 of 255 on the carpet, and single frames once read
  6 apart; `stand-in-fade` and `stand-in-first` still sample a tick apart, against steady readings. `own-glow`: tops
  within 5, where their own light and each other's lit their glow (76 and 94); the pad beside each +71 to +102.
  `stand-in-first`: a lit candle cake's icing under a red light standing in, in the cake's block, placed and removed
  every four ticks, reads within 5 of its 101 on every tick, where a light marked as standing in only by how far it had
  taken over lit it on its first ticks and through its fade (132, 185, 129); the pad beside the cake never past what it
  reads without the light and settled. `stand-in-jump`: a red strip of reach 12 standing in over five light blocks of
  level 12 on the pad at midnight, the camera taken 87 up and 50 south, the blocks out of the grids' window, 300
  east with `away`, the pad's chunks gone from the client, and 300 straight up, past the view distance, the chunks kept,
  so the pad is drawn from the first frame back while the strip fades in, each for three seconds, then back over the
  pad: from the
  first tick the pad is drawn again, 40 ticks keep the moon's blue at the spot 1.5 past the run's end and beside it
  (124 and 129 at worst against 104 on 1.21.11; since the moon yields, as much of it as the strip settled leaves, if
  less) and read no redder than the most its blocks' light alone or the strip
  settled read, within STILL, and from the sixth tick back, past the strip's fade and take-over, within STILL of what
  settled read in every channel (at most 162 and 184 red against 161 and 183 settled), the references read a frame a
  tick for 20 ticks, as the game's block light flickers in red from tick to tick. Before 23 November both failed by the strip drawn
  over its blocks' warm light: up as its cluster, dropped out of range, was worked out and taken over afresh (170 and
  204 the first tick back, a three-tick ramp), away for seven ticks more while the blocks waited half a second to be
  looked at again; looked at as the chunk came, for nine, the chunk's light coming after it; and on 1.21.1, the next
  chunk's light coming after the cluster was worked out, the spot past the end held its blocks' warm green ten ticks
  (157 93 121 against 154 81 116). On 1.21.1 either jump still failed now and then on its first tick or two back (5
  of 10 plays on 24 November; the end 166 146 146 and beside 200 168 163 against 155 and 170 settled), the strip drawn
  whole over its blocks' warm light: its cluster, back in range, was taken over only once the second texture held every
  section of its light again, which waited for the first grid to read them a few a frame (the window moved back, or
  the light of the chunks arriving round them had them read again), while the pad was drawn already (its chunks never
  gone, or on 1.21.1, which draws a section near the player once its own chunk's light has come, without its
  neighbours'), so one to seven frames drew it at a share of none; taken over as far as it was from the frame it is
  back, 10 of 10 plays held. Still the away jump failed about half the plays on 1.21.1 NeoForge where the pad's
  chunks came back within a tick, the strip half faded in: a light standing in took out its fade squared of its
  blocks' light while it gave back its fade of its own (177 red beside against 170; the jump up 300 read so every
  play, failing 7 of 8); counting the fade once, as its share alone carries it, 8 of 8 held. It reports the strip's fade back and, from
  `luminel:watch`'s `grids`, the frame the first texture held every
  section back and the second was handed over. Last it walks the camera half a block a tick from 100 blocks past the
  east end of a run of ten such pieces, five blocks each, past the grid's 48 so it sees the moon drain from each spot
  over the grid's fade from 48 to 40 blocks, to 8 past it, the run coming into the window a section at a
  time and its cluster growing, the last section 64 to 79 blocks off with the east end's spot within 40: every tick
  each spot beside a piece within 40 blocks of the camera keeps the moon's blue (as much as the run settled leaves of
  it) and reads no redder than its blocks
  alone or the run settled, within STILL (2 under on 1.21.11, as on origin/main, where a block's take-over was carried
  as its cluster grew too, and 2 over on 1.21.1). With a grown cluster showing no old light meanwhile, its blocks' take-over restarting,
  planted, it failed by 23 and 25 (209 119 145); with a run of 30 it passed so planted in one world, its last section coming
  in with every spot past 40. The floor seen from up to 40 off reads up to 8 darker than from the walk's end, which it
  tells but does not hold. `stand-in-handover`: in a box of white concrete shut from the sky, a white strip of reach 12
  hung a block over the pad through five light blocks of level 6, standing in, and a mod's white glow added over the
  spot past its east end as strong as the strip is not shown (`luminel:glow ... light=`), matched by luma to the strip
  settled; the strip placed again three times, taken over already, the spot read every frame for 12 ticks with
  Blockpilot's `flicker`: no frame more than 2.5 luma under the lower of the glow alone and the strip settled, nor 5
  over the higher (0.6 and 1.2 at most on 1.21.11 and 1.21.1), each frame the strip fades in drawn by the stand-in
  shader's fading variant and each once it has by the stand-in shader, as `luminel:watch`'s `shader` says. Shaded at
  its fade, the light filling its blocks' share
  before it added, the hand-over dipped 3.6 to 4.5 under on 1.21.11 and 6.0 to 6.7 on 1.21.1, every round; origin/main,
  its fade counted twice, read up to 7.4 over on 1.21.11 and 3.1 to 3.9 under on 1.21.1. `stand-in-relit`: a white
  strip of reach 12 standing in over five light blocks of level 12, the blocks and the strip taken away, then the
  strip placed again one, two and three ticks before its blocks reach the client: every frame for 30 ticks the spot
  past the run's end and beside it read no more than 5 luma over both the blocks' light alone and the strip settled
  (3.0 at most on 1.21.11, 1.6 on 1.21.1); with the blocks looked at again only half a second after the strip came,
  19 to 32 frames a round read up to 18 over (27 on 1.21.1), the strip drawn over its lamp's own light.
  `stand-in-replaced`: the jump check's red strip taken away and an equal one placed in the same tick, four times,
  every frame within 5 luma of the strip settled (1.9 over and 2.2 under at most on 1.21.11, 2.1 and 3.2 on 1.21.1);
  crossed, as before a light placed just as one taken away took over its fade, 9 to 15 frames read up to 26 over, both
  shaded whole half each. Then a blue strip replaces the red and back, watched with `luminel:watch`: the colour handed
  eases from the first's to its own over the tick, each part-way frame within 0.02 of its partial tick, as the
  `smooth` check reads a set; drawn in its own colour from the frame it took over, as before, no frame was part-way.
  `stand-in-item`: a diamond sword in a frame over a run standing in, the item's
  blueness under white +22 to +28 against the wall's +24 to +32 and its green kept 0.47 to 0.50 under red against the
  wall's 0.46 to 0.49; drawn after the lights' first pass, as the game draws items on 1.21.1 and NeoForge's 1.21.11, it
  read -2 and 1.03 there (the second pass alone) and +0 and 0.99 on 1.21.1. With Fabulous graphics 1.21.11 draws items
  into a target of their own, which the pass lights again (+27 to +28, 0.48 to 0.49), where they read +0 and 1.00 unlit.
  `stand-in-glow-text`: white glow-ink text two blocks from a red strip standing in keeps within 3 of the game's light
  alone at full and at half, the sign's wood losing green 75 to 29; relit as any surface, the text read 247 96 174 and
  166 97 174 against 252 252 252 (1.21.1 draws the text after the light, so it holds there either way).
  `stand-in-provenance`: a red run and a cyan run standing in for light blocks of level 12 at either end of a stone
  wall's south side, its back, turned from both, read near each end: red-led by 9 to 11 at the red end and cyan-led by
  26 to 32 at the cyan end; then red just south of the wall and cyan three blocks north, turned away, the north face
  cyan-led by 42 to 50. With every reaching light's hue weighed alike, as before the game light's own source was
  counted, both ends read cyan-led (-10, -11) and the north face -11.
- `dim-room`: the blackstone's contrast 0.32 to 0.37 against 0.35 to 0.37, where a light keeping its own colour on
  every surface of a dim room read 0.02 to 0.15; its red raised to 18.9 to 21.7 from 2.5 to 13.0, the strip's red at
  reach 12 judged by its own channel, as a red light standing in for warm light at 0.6 reads darker (8.9 against 9.8
  at level 6); 7.2 to 9.2 of 255, at most 0.3 brighter a level down, where it read 47 at level 0 and 21 to 33 at level
  6 before.
- `hall`: a closed hall of white concrete, 16 by 16 inside and 5 high, sixteen light blocks of level 12 along its
  north wall at floor level and a cyan strip (40e0ff, reach 12) through them standing in, the floor's middle line read
  every half block from 1 to 15 blocks off that wall from under the ceiling, its field of view 110: 7 and 9 blocks off
  37,82,90 and 31,58,63 on 1.21.11 (88,69,49 and 62,49,38 by the game's light alone), 36,81,90 and 30,57,63 on 26.3,
  36,76,84 and 29,53,57 on 1.21.1 with Sable; red less blue rising steadily from -116 to -118 a block off to -2 or -3
  at 12, and from 13 within 0 of the game's light alone. On 1.21.11 the half block past the strip's reach, 12.5 off,
  reads 2 warmer than the dark, the game's smooth lighting spreading its blocks' last level where no light reaches, so
  the band is judged within the reach. Recoloured only as far as 8 times the falloff, before 20 November, the floor
  read 55,52,44 9 blocks off on 1.21.11 and red less blue rose to 13 at 9.5, a band 14 warmer than the dark.
- `gradient-stands-in`: the `stand-in` strip over its five light blocks of level 12, standing in, red to blue: red
  less blue 44, -43 and -129 a block south of its red end, middle and blue end, and 23, -47 and -118 three blocks south
  on 1.21.11 (41, -46, -132 and 20, -51, -122 on 26.3; 47, -35, -116 and 26, -38, -101 on 1.21.1 with Sable); the
  moonlight casts every spot blue, so the middle is held to the ends' mean, within 0.15 of their span. Then light blue
  to a quarter of it: each end reads within STILL of a strip of that end's one colour standing in, within 2 played (the
  dark end a block south 70 85 137 against 69 84 135 on 1.21.11), as a chase's dark tail looks as a dark strip would.
  With the strength standing in taken from the brighter end the dark end read 101 150 217 against 69 84 135, and with
  the end colour left unread red less blue 47, 53 and 46 (1.21.11); both fail.
- `wall-gradient`: a consumer's run at the foot of the `walls` wall, red (ff3040) to blue (4070ff) over four light
  blocks of level 12, standing in; the face read beside each end, an eighth along it, 0.6 up, where the piece's own
  light is most of what it adds, and 2.4 up, where most is its blocks' light given back in its hue. What it adds there
  shut in a box from the moon leans to the other end's colour as the nearest point's mix does, 0.37 to 0.40 against
  0.38 at full and half intensity (1.21.11 and 1.21.1). Under the moon, whose light yields to the piece's, what the
  piece adds is no longer its light alone, as the wall gives up moonlight too, so there the wall reads as shut in plus
  no more of the moon's light than the wall without the piece shows, within STILL a channel (by the red end 0.6 up
  93,32,50 against 93,31,42 shut in, the moon's own 19,19,42). And low beside each end at full intensity, where the
  piece outshines the moon, the wall keeps at most 0.4 of the moon's light by luminance (0.09 and 0.10 on 1.21.11, at
  full and half resolution, 0.14 and 0.16 on 1.21.1); with `--moon-yield off` it keeps 0.87 and 0.85 and fails, the
  moonlit wall's blue
  then reading 105,48,81, blue over red 0.77 by the red end, which a consumer took for a leak. A standing-in light's
  colour taken as written, its brighter end's, fails it everywhere (red over blue 3.9 to 4.1 by the blue end), and its
  leftover's hue taken so fails it 2.4 up (2.0).
- `block-lights`: blue over red -7 to 92; a mistake in the pack's file is logged with the pack and line 6. `--shots`
  keeps fourteen of vanilla's glowing blocks with the built-in pack off and on, and `entity-lights` a night scene: the
  player with a torch, a blaze, a magma cube, a burning zombie, an allay, a glow squid in a pool and dropped items.
- `block-shapes` walks every block state through the shapes the grids name (`luminel:shapes`): 29,671 states and 58
  shapes on 1.21.11, 35,723 and 58 on 26.3, 26,684 and 54 on 1.21.1, each short of the 255 the grids can name (past
  them a block's shape lets light through), and fewer open points than the cap of 32 (16 at most). The game's own
  blocks are held to the three that wrap; others' are told: with `--mods create` on 1.21.1, 66 shapes of 58,073
  states, Create's lectern controller wrapping too. With every block's collision shape stopping light it fails:
  fences, walls, gates and anvils wrapping theirs, a brewing stand and a bell stopping light.
- `level-change` held before the level fixes too: no frame is drawn in the new level before its first tick here, the
  case `LevelChangeTest` plays. Its pad is shut in from the moon, the yield on: the trip to the nether and back alone
  turns the sky's yield off and on in a session (blue over red 1 without the torch, 44 with it, before and after).
- `moon-gate`: a camera 400 blocks east of the start, in the last block of its section each way, in a box of white
  concrete one block outside the game light's window round it and roofed just over it, so the window holds no sky light
  (`moon_yield` in the status `no sky, sky light in 0 of 512 sections`); walked east half a block a tick through the
  box's east wall to 6 past it, past a red light on the floor 25 blocks ahead and one 10 past the wall: as the window
  takes in the sky outside, the sky's yield starts (`on`) without a lit spot inside stepping more than STILL a tick
  (0.9), and outside the moon yields every frame, the spot's blue at least STILL under its reading with the moon's
  light whole (19 against 29). Gated by the sections uploaded each frame rather than every section of the texture as
  it stands, a build not kept, the yield went off in every frame that uploaded none (`no sky`; 29 against 29), and it
  fails.
- `sky-path` reads the middle of the frame pixel by pixel at the frame's own resolution, three times by each shader in
  turn (`luminel:skypath standin`, then `auto`), at full and at half the resolution, on the pad round a pillar under a
  red and a blue point, a green strip lying on it and a white spot aimed down, then on the wall the wall gradient's run
  lights without its light blocks, whose game light would flicker: every pixel holds still in each shader's frames, and
  none differs from one shader to the other (none of 655,872 at the dev window, at full or half). Summing each
  light's boosted light one by one, as the
  plain shader does, instead of growing the sums whole, the sky path moved 10,458 of the pad's 655,872 pixels by 1 at
  the dev window, the closed form's rounding against the loop's, and drawn by the plain shader, the moon kept whole,
  373,485 by up to 59; both fail. With the light blocks under the run their flicker moves every pixel by up to 5 from
  frame to frame by either shader, and the two read alike within it, none of 655,872 apart in a pair whose flicker
  matched.
- `z-bins` reads the middle of the frame pixel by pixel as `sky-path` does, twice with every bin holding every light
  (`luminel:zbins off`) and twice with the bins in turn, at full and half the resolution: 30 points of reach 6 over the
  pad 3 to 20 blocks before a camera 4 over its south edge looking down (so no sky shows: 1.21.11's clouds move it
  from frame to frame, and with only two frames each a few of its pixels held still and read 1 apart), a spot, a run
  whose colour runs, slabs, a lectern and red panes, then a strip told to stand in over no light block, under the moon
  (`sky`, `stand-in`) and in the dark box (`plain`, `stand-in`), the lights in 8 of the 32 bins: none of 655,872 pixels
  apart in any, every pixel still. With each light's bins stopping two blocks short of each end of its reach, a build
  not kept, 107 to 221 pixels read 1 apart, the last two blocks of a reach giving a pixel at most a level, and it
  fails.
- `texels` reads the middle of the frame pixel by pixel as `z-bins` does, twice with every block's texel of the game
  light's grids read (`luminel:texels each`) and twice with a texel read once for the blocks along x it holds, in turn,
  at full and half the resolution: a red and a blue point and a run whose colour runs over the pad 3 to 8 blocks before
  a camera 4 over its south edge, a white pillar, slabs, stairs, a lectern and red panes, then a strip told to stand in
  over no light block, whose game light would flicker from frame to frame, under the moon (`sky`, `stand-in`) and in
  the dark box (`plain`, `stand-in`): none of 655,872 pixels apart in any, every pixel still, on 1.21.11 and on 1.21.1
  with Sable.
- `ship-light`: without the placement of lights aboard, the light lies 20 million blocks out and nothing is drawn (+0).
  `ship-cabin`: the floor +77 under the light posed by the ship and given in its plot (+196 before the falloff of 19
  November, when a posed light not known to be aboard read +77). `ship-roof`: the pad under the table 0, past its edge
  +23 at reach 32, under the light +70 once the table has gone. Both ship-shadow checks fail under `--ship-shadows off`
  (before the falloff, the pad outside the cabin +17, under the table +146), and `ship-roof` with a ship volume not
  worked out again as the ship moves (+17 once the table had gone).
- `contraption` lights its lamp as the guide has mods light theirs: from Create's movement behaviour for the block,
  ticked on the client, a leased group following a pose built from the contraption's transform. The lamp reaches 6,
  as the pad's light hung as high: the arm's end +60, and 0 where it was once the arm has turned (+15 at reach 3,
  which the falloff of 19 November left under the bar).
- `strip-room`: sixteen strips of reach 12 over light blocks along the walls of the `room` check's room, the camera
  inside: each holds a plane of the mask (`16 of 16 round the camera masked` in the status), five changes of colour
  work no volume out again, and the pass with them standing in and shadowed takes at most 3.3 times what it takes
  with neither, read back to back (2.1 on 1.21.11 and 1.3 on 1.21.1 played; 2.7 to 2.8 before the falloff of 19
  November; 3.7 to 4.0 before the mask, and before a pixel summed the lights' reach only where they fall short of their
  blocks' light). Each reading waits until the status says no volume is at work, looked at a second apart and at most 30
  times, the frames a second and the count told where it gives up, and 160 ticks more. A timing check: played again when
  the GPU is busier in one reading than the next.
- `glass` and `water`, where a second pass lights translucent geometry (`translucents=true` in the status: our
  renderer outside a shader pack; skipped otherwise): a red light of reach 8 hung 1.5 blocks
  before a wall of white stained glass raises the glass's redness by at least 23 (+28) and the pad's under it as much
  as with `luminel:translucents off`, which leaves the glass within 5 (so no opaque surface is lit twice); and one of
  reach 16 over a pool one deep in a rim of white concrete reddens the water by at least 10 more than with the pass
  held off (+60 against +24), when it still reddens by at least 9, the floor's light seen through the water; and a red
  strip of reach 16 lying on the floor of a pool three deep reddens the floor a block beside it, read from above, by at
  least 9 with the pass held off and by at least 10 more with it (+15, +42), the water lit from below (on 26.3 the floor
  read unlit while its one pass followed the water). `--shots` keeps the window and the pools, lit and with the pass
  held off. `pushed-glass`: white stained glass a sticky piston pushes beside a red light, held mid-push by `tick
  freeze`, no translucent terrain in reach, reads within 5 with the pass left out (`luminel:translucentskip on`, as
  players have it) as drawn in every frame (`off`): a moving block is drawn after the pass, by the game and by Veil.
  `translucent-half`: white stained glass set in a white wall, a column of glass and one of red panes before it and a
  pool of water, lit by four points, the first pass held at half the resolution, read with the second at full and at
  half (`luminel:translucenthalf off`, `on`), the game's ticks frozen and water given one plain frame by a resource pack
  of the check's own: at most 0.2% of the pixels the second pass lights differ by more than 4, the first pass's bar at
  half (docs/plan.md, 22 November) over what this one lights (0.040% on 1.21.11, 0.045% on 1.21.1 with Sable); skipped
  from 26.2, where the second pass stays at full (it read 0.48% there, a row by the pool's near edge unlit). With a
  kept pixel no light reached counted wherever it lies on the plane, the wall a pane is set in among them, 0.658%; with
  pixels nothing was drawn at since the depth's copy put together too, 0.576%.
- `overlay`, where the moment after the lights is announced outside a shader pack: a red square two blocks wide at
  full strength, as a mod's overlay quads (`LitFrame.overlayQuads`), standing a block behind a wall of white stained
  glass leaves the glass within 5, where as the frame's other quads it reddens it by at least 40, and a block before
  the wall reddens it by at least 150; lying a tenth of a block over a pool's surface it reddens the water by at
  least 150, where as the frame's other quads, under the water, it keeps at most 80% of that. With Fabulous graphics
  it fails with the overlay tested against the main depth (behind glass +240). `--shots` keeps each.
- `overlay-flush`: the square lying exactly on the pad, one lifted 0.002 off it and one exactly on a pool's surface each
  redden their spot by at least 150, drawn a hair nearer than they lie (`render/QuadDepthPull`), and the pad again once
  white stained glass hung over it while the square was drawn there and then went: after the depth's copy was freed, no
  frame lit for seven seconds, and made again, and after the window was resized (`luminel:window`, which makes the copy
  and the target's colour again) (+251 to +255 on the pad, flush, lifted, made again and resized, and +260 to +262 on
  the water, on every node). With the overlay drawn into the target's own view of its colour, which on 1.21.11 keeps a
  framebuffer for each depth by its GL name, the copy made again with its freed name was tested as the one that held the
  glass (+0 three plays of three, the copy given its GL name back each time). With `luminel:quadpull off`, the squares
  where they lie, the flush square on the pad read +0 on 26.2 and 26.3 from over the pad's centre, as a quad exactly on
  a face fights it for the depth test.
- `particles`, where the game's particles take the lights (`particles` in the status not `off`: our renderer outside a
  shader pack, the game's particle shaders its own): each kind is burst from the server at its own spot 2 blocks over
  the pad and seen level from 4 blocks west, against a black wall 14 blocks east, out of the lights' reach. A light's
  change is read in pairs, the kind beside the light and with it taken away eight ticks apart, each pair starting as the
  last ended, so the order alternates and the particles' ageing cancels; the reading is the mean change (8 pairs of one
  burst for dust and campfire smoke, 16 for flames and end rods; grey smoke and electric sparks, which live three or
  four ticks, burst afresh for each reading, 8 and 48 pairs). The status says Luminel's particle shader drew batches
  while the dust is lit (on 1.21.1 NeoForge the hook once named the game's own overload and swapped none). A red light a
  block before white dust, and one behind it, raise its redness by at least 20 (+42 to +81 before it, +36 to +60 behind
  it), and one before the campfire's smoke, ten puffs a burst, by at least 12 (+24 to +43); held off
  (`luminel:particles off`) the same pairs must leave them unlit, lit less held off at least those bars, but where a
  pass of Luminel's lights them held off, which the check reports: opaque particles on 26.x and under Iris on 1.21.11
  (dust +70 to +109), the campfire's smoke under 26.x's improved transparency (+23). Grey smoke, 120 a burst, beside a
  red light of intensity 3 and reach 8 reddens by at least 6 (+12 to +13) and its brightest channel stays within 5 of
  the smoke's at noon, the light taken away, read in turn for four rounds (18 to 22 against 21 to 28; left to 26.3's
  first pass, lit as a surface, it read 32). Flames, end rods' and electric sparks, each seen to brighten its spot by at
  least 5 (full-cover bursts), keep their blueness within 5 beside a blue light and every channel within 8 of themselves
  without it beside a blue and a red light (a pair scatters by 3 to 5, sparks' by 10; played within 4, and -13 to -21
  with glowing particles halved where lit). Held off is no baseline for them on 26.3, where Luminel's passes light the
  game's own sparks (9 bluer by a blue light). Smoke beside a red strip of reach 8 lying in three light blocks of level
  12: the blocks alone raise its red by at least 5 and more than its blue (+10 to +14, blue +5 to +7), the means of
  three readings; the strip lit plainly without them raises its red share by at least 0.1 (0.47 against 0.26 unlit);
  told to stand in, the strip shows a red share within 0.05 of lit plainly (0.466 against 0.479; 0.346 by the light
  blocks alone, and 0.35 standing in before a particle took their light out) and stays within 5 of noon's brightest,
  read by the same burst at its spot in turn for four rounds (18 to 23 against 22 to 28). On 26.3 white dust lit from
  behind read -1 while the first pass lit the opaque particles. `--shots` keeps each lit, the dust and campfire smoke
  held off, and the smoke by the strip standing in.
- `hand`, where the first-person hand takes the lights (`hand` not `off` in the status: our renderer outside a
  shader pack): the player stands on the pad looking north with white wool in hand, seen through their own camera,
  the wool's top read where it shows in the frame (x 0.8 to 0.9, y 0.8 to 0.87). A red light at the eye raises its
  redness by at least 23 (+82 on 1.21.11), the status saying the game took the hand's lightmap (`hand=lit 1` or more),
  and by none with `luminel:hand off`; one 1.5 blocks before the player by at least 23 too (+36) and one as far behind
  them by none (+0), their body shadowing the hand (lit from every side, it read +62 before the falloff of 19
  November); one 7 blocks before them, whose reach of 6 ends short of the eye, by none though the pad before them
  reddens. Last, a light-blue light
  (4090ff) at the eye told to stand in with no light block there lights the wool as it does plainly, within 5 a
  channel (left unlit, 44,44,78 against 83,134,159 on 1.21.11, while a point added a light standing in only where
  one reached it); in a light block of level 12 there, standing in for it, it keeps the wool's red share within 0.05
  of the light's alone without the block (0.209 against 0.207 on 1.21.11, 80,119,186; 0.221 against 0.221 before the
  falloff of 19 November) and under its share lit plainly in the block (0.330, near white, as the hand read standing in
  before it took its blocks over). `--shots` keeps each, with the HUD, as the game hides the hand with it.
- `timer`: one light's quad takes about 0.05 ms, within the timer's error of nothing, which is why its bar sits a little
  below zero; a timer that does not settle the GPU first reads it far lower.
- `timer-f3`: with the debug screen shown, the game's timer query is open on every frame on this Mac but the first, so
  the pass's own, which this Mac's OpenGL leaves it for want of timestamps, times that frame and no more there; only
  the reading hidden again is held here (64 lights 1.66 to 1.76 ms against 1.49 to 1.76 before it was shown), the part
  with the screen shown skipped. Before b92f33d9 the timer gave up for good: hidden again it read untimed, the log
  saying `Another timer query was open` (1.21.1, 1.21.11 and 26.1.2 NeoForge).
- `copies`: the status says the copies are held while a light is lit, freed seven seconds after it is taken away, and
  held again once a light is lit, which tints the pad as the first did.
- `--backend none` holds the backend's pick to none for the run (`luminel:backend none`): the negative control, under
  which the checks of light fail wherever a renderer could draw. Under the test pack `--backend depth` is the inside
  checks' control: the lights drawn over the pack's finished picture, as before the contract, fail `contract`, `fog`
  and `bloom`. A backend held that draws only a while into a world, as Veil's ten seconds in, is waited for once the
  world is joined, 20 seconds at most; without that `lights` read its red light before Veil drew (+0) and failed under
  `--backend veil`.
  `--ship-shadows off` holds the shadows of Sable's ships off for the run (`luminel:shipshadows off`): the
  ship checks' control. `--game-fog off` has our renderer draw the lights unfogged (`luminel:gamefog off`): the
  control of `game-fog`. `--surface-grid off` has it read surfaces' colours off the picture alone
  (`luminel:surfacegrid off`): the control of `dim-wall`. `--face-normals off` has it shade every surface by the normal
  rebuilt from the depth (`luminel:facenormals off`): the control of `hatching`. `--half-res on` has it shade its first
  pass at half the resolution whatever the window's size, and `off` at full (`luminel:halfres`; `auto`, as players have
  it, by default). `--moon-yield off` has it keep the sky's light whole under the lights on the players' path
  (`luminel:moonyield off`, the sky's part zeroed): the control of `wall-gradient`'s moon line.
- `--graphics fabulous` plays with Fabulous graphics, which is improved transparency from 1.21.11 (on 26.3 the game's
  order-independent transparency), and `--graphics vulkan` on Vulkan where the version has it (from 26.2); both with
  a comma between them. The run sets them in its `options.txt`, put back with the rest once the client has closed,
  and refuses to play where the status's `shader_transparency` does not say Fabulous is on. Every run sets
  `inactivityFpsLimit:"minimized"` there too, put back likewise, so the game's cap on frames for a window no one plays
  (30 a second after a minute without real input, 10 after ten) never slows a long run, and on NeoForge
  `earlyWindowControl = false` in `config/fml.toml`, as the early loading window finds no monitor while the display
  sleeps and hangs on a dialog. A client the run started is quit where it answered, else the Gradle run it spawned is
  interrupted, which cancels the build and the game Gradle forked, then ended and killed, that process tree alone,
  once the game cannot be reached (exit 2) or the run is stopped by a signal, as a timeout sends; never anything
  matched by name or folder, so another client of the same node, in the same checkout or not, keeps running.
- `--renderer <setup>` plays under a renderer or shader pack as players run them: `sodium`, `embeddium` (1.21.1
  NeoForge), `iris`, Iris with its shaders off, or `iris:<pack>` with `complementary`, `bsl`, `photon`, `sildurs` or
  `makeup`, or `luminel-test`, the test pack kept in `testpacks/luminel-test` (CC0): vanilla-like lighting with
  Luminel's lights on its block-light line, a distance fog and a bloom, declaring the contract; Iris bringing the
  Sodium build it requires.
  `iris:photon+luminel`, `iris:makeup+luminel` and `iris:bsl+luminel` bring the pinned pack with Luminel for Shader
  Packs' dev jar for the node's loader from `build/devlibs`, with the held patches, BSL's among them
  (`./gradlew :luminel-packs:assemble` first), select the copy the jar writes beside the pack as the client starts
  (`photon_v1.4 + Luminel`), and give Photon's copy the options under which Iris runs it on macOS (`SHADOW`,
  `CLOUD_SHADOWS`, `SHADOW_COLOR` and `SH_SKYLIGHT` off: its sky-light compute pass needs compute shaders, and its
  deferred lighting more samplers than macOS allows, unless shadows are off) and BSL's its far vanilla fog at 3, for
  the fog check; the copy and its options file are taken out with the rest.
  `--mods <mod,...>` brings other mods the same way, beside any renderer or none: `sable`, Sable 2.0.6 on 1.21.1
  NeoForge, which carries its own Veil 4.3.2; `create`, Create 6.0.10 on 1.21.1 NeoForge, for the `contraption` check;
  `veil`, Veil 4.4.2 alone on 1.21.1, whose own spot lights draw Luminel's, never beside `sable`; `distanthorizons`,
  Distant Horizons 3.3.3 on 1.21.11 NeoForge, whose distant terrain a shader pack's programs draw too. A run refuses a
  jar already in `run/mods` of a mod it brings or one that mod carries (a Veil of the node's own beside `sable` or
  `veil`). A client kept running (`--keep`) is played on again only by a run bringing just what it was started with.
  `tools/renderers.mjs` pins each build on Modrinth by version id and SHA-1 per node (`--list` shows them, `--check`
  asks Modrinth about every pin), downloads it once into `build/renderers`, checks it against Modrinth before every use
  (its SHA-1 must name the pinned version and its SHA-512 match), and copies it into the node's run folder for the run:
  mods into `mods/` (the run names any jar already there, Veil's say), the pack into `shaderpacks/` (the test pack's
  folder as it is) with `config/iris.properties` switching it on, and on NeoForge `enableB3DValidationLayer=false` in
  `config/neoforge-client.toml`, as NeoForge's development validation layer crashes Sodium. `run/renderers.json` names
  what was copied and changed; it is all taken out and put back once the client closes, and before every run in case one
  died midway (`node tools/renderers.mjs --clear <node>` by hand). A renderer run starts a client of its own. The lights
  check prints `luminel:status` while each light is lit (backend, shader pack, whether the lights are drawn under it,
  pass cost), and `--shots` keeps a screenshot of each lit scene, `<node>-<setup>-<scene>.png`: the pad under the red
  light and under the blue, the red spot light's pool, the room seen from a corner, the pad from above with the wall of
  `walls` standing beside its light, shadows on and off, the strip and the lamp of `mounted` lit, the wall's face over
  the strips of `end`, `cove` and `grey-wall`, the three corners of `corner`, the pad under the strips of `stand-in`
  and `stand-in-warm`, the wall behind the strip of `stand-in-facing` face on and askew, the wall under the dim
  strip of `stand-in-graze`, the pad under the half-strength strip of `stand-in-dim`, and under a pack declaring
  the contract the pad under the red light from ten blocks and from the fog check's far height.
  `docs/checks.md` records the renderers and packs played on each node, with what the screenshots showed.
- Luminel's commands for Blockpilot, `help luminel:` in game: `luminel:status` (`backend`, `drawing`, `kinds`, the kinds
  of light it draws, `available`, the backend that would draw were the pick not held, `held`, `max`, the most drawn at
  once, the backend's cap or the player's `maxLights` where lower, `lights` placed by every owner, `test` placed by
  the script, `drawn` handed to the backend last frame, `quads`, those mods added to the last frame after its lights,
  `fps`, the frames the game drew in the last second, `choose_ms` and `choose_most_ms`, what choosing each frame's
  lights cost the processor on average and at most over 240 frames, `pass`, the backend's report of
  its cost, `iris`, `shader_pack`, `under_packs`, `draw` or `skip`, `shadows`, whether solid blocks stop light,
  `stand_ins`, whether lights told to stand in for their blocks' game light do, `after_lights`, whether mods are
  told once each frame's light is on the picture, `standing_in`, how many such lights
  stand in for how many blocks, how many are out of range (none of their blocks in the grid of the game's light round
  the camera, in a loaded chunk and among the nearest 256 stood in for) and how many stand in for none, `worked_out`,
  how often the game's light without a cluster of such blocks has been worked out, `copies`, whether our renderer holds
  its copies of the main target (freed five seconds after the last lit frame), `half_res`, when it shades its first pass
  at half the resolution (`on`, `off` or `auto`) and whether the frame last lit was drawn so or the device refused it,
  `translucents_half`, whether that frame drew its second pass at half the resolution,
  `moon_yield`, what the sky's light did in the frame last lit (`on`, yielding; `kept`, as `luminel:moonyield off`
  holds it; `no sky`, the game light's texture holding none round the camera) and how many of the window's sections
  hold sky light, `shader`, the light shader that frame was drawn by (`plain`, `sky`, the sky path, or `stand-in`),
  `bins`, whether a pixel tries only the lights its depth's bin holds of those its tile lists (`on`) or every one
  (`off`, as `luminel:zbins off` holds it) and how many of the 32 bins held any light in that frame,
  `screen`, the view slopes the screen spanned in that frame, from the projection the level is drawn through, or
  `unknown` where the version cannot say, and how many of its lights were written, those wholly past its sides or
  behind the camera left out,
  `sable`, whether Sable's ships are read, `ships`, how many the last frame saw near the camera, `ship_grids`, how many
  ships' grids are kept,
  `ship_blocks`, the blocks that stop light they hold, and `ship_shadows`, whether the blocks of ships
  stop light); `luminel:light add|move <name> <x,y,z> [<x,y,z>] [colour=] [endcolour=] [reach=] [intensity=]
  [facing=] [aim=] [cone=] [standin=on|off]`, a point, a segment, its colour running to `endcolour` at its second end
  if given, or, given an aim or a cone (`cone=inner,outer` in degrees), a spot by a name the script chooses, standing
  in for the game light of the blocks it lies in if told to (`move` keeps what it is not given),
  `luminel:light remove <name>` and `luminel:light clear`;
  `luminel:lights`, a row for each, with `stands_in_for`, how many blocks a light told to stand in stands in for, and
  `in_range`, whether it is within range of standing in;
  `luminel:shapes`, every block state walked through the shapes the grids name: how many states and shapes against
  the most the grids can name, the most open points a shape keeps against the cap, a row for each block whose open part
  wraps its shape, and why a brewing stand and a bell let light through whole;
  `luminel:grid <count> [spacing] [reach]` round the player, up to 16,384; and `luminel:backend
  auto|none|<id>`, holding the pick from the next frame; and `luminel:shaderpacks draw|skip`, drawing the lights under a
  shader pack or standing every backend down under one, as the player's setting does; and `luminel:shadows on|off`, as
  the player's setting `shadows` does; and `luminel:shipshadows on|off`, letting the blocks of Sable's ships stop light
  or holding ships' shadows off; `luminel:gamefog on|off`, fogging our renderer's lights by the game's fog or not;
  `luminel:translucents on|off`, lighting translucent geometry by our renderer's second pass or leaving it unlit, as
  the player's setting `translucents` does (the status's `translucents` says whether it is lit, and
  `shader_transparency` whether the game draws with Fabulous graphics or 26.3's improved transparency);
  `luminel:workers on|off`, working the volumes out and marking the mask on the client's workers, as players have it,
  or on the render thread at once as each is handed over, every one due in the frame, for comparing pictures;
  `luminel:translucentskip on|off`, leaving that pass out of a frame on 1.21.1 in which no translucent terrain lies
  within a light's reach, as players have it, or drawing it in every frame; `luminel:translucenthalf on|off`, shading
  that pass at half the resolution wherever the first is, as players have it, or always at full, for comparing
  pictures; `luminel:quadpull on|off`, drawing mods'
  quads a hair nearer than they lie, as players have it, or where they lie; `luminel:window <width> <height>`,
  resizing the game's window on an OpenGL device, as a player dragging its corner, and answering the size it had;
  `luminel:particles on|off`, drawing the game's particles by Luminel's particle shader or the game's own (the
  status's `particles` says `lit` and how many batches that shader drew last frame, `on, none swapped`, or `off`);
  `luminel:hand on|off`, drawing the first-person hand by Luminel's lightmap for it or the game's own (the status's
  `hand` says `lit` and how often the game took that lightmap last frame, `on, none swapped`, or `off`);
  `luminel:surfacegrid on|off`, taking surfaces' colours from the surface grid or off the picture alone;
  `luminel:facenormals on|off`, shading a surface within the depth's noise of a world axis by that axis or every
  surface by the normal rebuilt from the depth; `luminel:coarsedepth on|off`, reading the depth as coarse as a 24-bit
  buffer's at 3840 by 2054, scaled to the window's height (a reversed depth first on the standard buffer's steps), or
  as it is; `luminel:halfres on|off|auto`, shading our
  renderer's first pass at half the resolution, every other pixel of every other row, giving the rest the light of
  those round them on their own surface, or at full, or at half only past four million pixels, as players have it;
  `luminel:moonyield on|off`, having the sky's light on a surface yield to the lights adding to it, as players have
  it, or keeping it whole on the same path, its sky part zeroed; `luminel:skypath auto|standin`, drawing a frame the
  sky path draws by it, as players have it, or by the stand-in shader, as before that path; `luminel:zbins on|off`,
  having a pixel try only the lights both its tile and its depth's bin hold, as players have it, or every light its
  tile lists, every bin holding every light, as before the bins; `luminel:texels once|each`, reading a texel of the
  game light's grids once for the blocks along x it holds, as players have it, or once for each block;
  `luminel:clearbox on|off`, having each light's clear box reach into the whole layers of solid blocks beside it, so the
  places read off their faces are seen whole unread, as players have it, or stop at its clear cells' middles, as
  before;
  `luminel:smooth on|off`, easing the script's lights between ticks or drawing each as
  set; `luminel:pose ship <x,y,z>|none`, having the script's lights follow, from the next frame, the pose of the Sable
  ship whose plot holds that place, in its plot's coordinates, as a mod's own pose may, or no pose (`ShipPose`);
  `luminel:pose sway <blocks> <ticks>`, swaying them to and fro along x by that much over that many ticks, a step a
  tick, for timing the volumes of lights on the move (`SwayPose`);
  `luminel:contraption lamps on|off`, making smooth quartz a lamp on Create's contraptions assembled from then on, lit
  or put out, and `luminel:contraption world <x,y,z> <local x,y,z>`, where Create puts a place given in the
  coordinates of the contraption nearest the first; and
  `luminel:glow over <x,y,z> [light=<name>] [quads=<count>] [blend=alpha|add|overlay] [strength=] [facing=up|west]
  [colour=] [above=]` and `luminel:glow off`, drawing a red translucent square there as a mod draws its own glow, as
  quads of the frame announced after the lights, giving way to the script's light named, so many squares side by
  side, blended over the picture, added to it or drawn as overlay quads, as strong as told, lying flat or one
  standing upright, in another colour if given, with a square of the colour `above` a block over each, added first;
  and
  `luminel:watch start <x,y,z>` and `luminel:watch stop`, the second answering a row for each frame between
  them with the colours, intensity and fade the light at that place was handed to the backend with, how many blocks it
  was handed standing in for (`stands_in`), whether the backend showed it the frame before (`showed`), the client
  tick and partial tick of the frame (`LuminelClient.watchFrames`), and how many sections of the window each game
  light texture held as read as the frame before was drawn, with whether the second was handed to it (`grids`,
  `512 512 handed`); `luminel:work start` and `luminel:work stop`, the second answering a row for each frame between
  them, in place of a watch, with what our renderer's frame before cost the render thread (`draw_ms`, `volumes_ms`,
  `mask_ms`, `standins_ms`) and left to do (`at_work`, the mask's planes `marked` of `planes`, the volumes `made` so
  far, whether the stand-ins have `settled`, how often they were `worked_out`; `DepthLights.frameWork`); and
  `luminel:packs on|off <pack>`, turning the
  resource packs whose id holds that on or off as the resource pack screen does, and `luminel:packs reload`, loading the
  game's resources again as F3+T does. The status also says `block_lights` (the blocks and tags packs list, the blocks
  found round the camera, the lights placed for them and what a frame spent on it), `entity_lights` (the items, entities
  and tags listed, the entities looked at, those found lit, the lights placed and what a frame spent on it) and
  `block_lights_read`, how often the packs were read; `luminel:entityshadows <n>` has that many of the nearest item and
  entity lights cast shadows, for measuring what they cost; `luminel:debugscreen on|off` shows the debug screen with the
  game's figure for the GPU's use, for which the game times each frame with a timer query (from 1.21.11 putting that
  figure in the debug profile), or hides it as it was, answering whether the game times its frames. They
  place their lights as the test owner `luminel-test`, through the public API.

## Layout

- `settings.gradle.kts`: the nodes and `luminel-api`; `build.gradle.kts` pins the plugin versions.
  `luminel/stonecutter.gradle.kts`: the active node, the loader constants (`//? if fabric`, `//? if neoforge`) and
  the renames 26.3 made in the GPU API.
  `luminel/build.<loader>.gradle.kts`: each loader's build, sharing `common.gradle.kts` (identity, Java, licences,
  leaving the other loader's half out) and `version-sources.gradle.kts` (the version tree).
  `luminel/versions/<node>/gradle.properties`: each node's numbers and its version tree
  (`version_sources`). `luminel/src/main/templates`: each loader's metadata and mixin config.
- `luminel/src/main/java/dev/luminel`: the code the same on every version. `api/` is what consumers call, as
  docs/plan.md section 3 says: `LuminelApi` gives owners, owners groups (and keep one for a key, `KeyedGroups`),
  groups handles; `PointLight`, `SegmentLight` and `SpotLight` are the lights; `PoseSource` is the one interface
  consumers implement;
  `LitFrame` is the frame a mod is handed once the lights are on the picture (`LuminelApi.drawAfterLights`, whose
  `LitDrawing` says whether Luminel calls it this frame), to draw its own glow over them, as the coloured quads its
  `LitQuads` take (`quads()`, `additiveQuads()`, and `overlayQuads()`, drawn once the translucent terrain is, or
  once the level is with Fabulous graphics, against the depth of that terrain too), every mod's kept in a `QuadBatch`
  for the frame, the overlay quads in one of their own, under one `QuadBudget`, and drawn back to front
  (`render/QuadOrder`), each corner then a hair nearer along its view ray (`render/QuadDepthPull`), each mod called
  through an `OwnCall`, so a quad it leaves short is dropped;
  `LightEngine` is Luminel's
  side, behind every call, and `PendingLights` keeps the calls made before Luminel starts. `lights/` is the engine
  behind it: `LightRegistry` holds the owners' groups with their lights, priorities, poses and leases, each light a
  `PlacedLight` by its handle, `InPlay` the lights each frame looks at (each owner's list of its lights, each group's
  lights in play, and past `LightRegistry.MOST_LIGHTS_PER_OWNER` an owner's nearest the camera, chosen again by
  quickselect once the camera has moved four blocks or its count changed, at most every half second and at least
  every two, the rest set aside, neither placed nor looked at), and `Selection` chooses each frame's lights (culled by
  distance, ranked those in `Sight`
  first, by the frustum the game culled the level by, asked of the lights in reach alone, then by priority then
  contribution, the backend's maximum taken from a heap by `Ranking`, faded in and out over three ticks, only of the
  kinds the backend draws, a drawn light of another kind dropped at once, and a light placed just as one taken away,
  of its kind, at its place with its facing, cone and reach, standing in and casting shadows alike, taking over its
  place and fade, and in a smooth group its keyframes, so its colour eases from that one's as a set on it would, the
  one taken away dropped and named to backends as the one it took over, `DrawnLight.tookOver`, so a light a mod takes
  away and places again as it was is drawn as one throughout); a tick keyframes only the lights
  easing and runs down only the groups leased; `RecentCost` what a frame's work cost of late, round a ring of frames,
  for the status (the choice's, and the grids', the volumes' and the pass's as the renderer reports them); `MovedLight`
  a light read at another place, as a light aboard a ship at its place in the plot; `LightKind` turns each kind of light
  into the stretch backends draw, with a spot light's cone;
  `Inspection` what the registry and the last frame's choice say of each light (`LightState`: drawn, or the one
  reason not, in `Selection`'s order) and each owner, read between frames from what they keep (the last frame's
  viewpoint, cap and kinds, each owner's lights set aside past its cap, refused past the most it may keep and cleared
  by a lease, its groups numbered as
  made); `AfterLights` what mods have called once a frame's light is on the picture; `StandInPlaces` the blocks the
  placed lights stand in for (`Light.standingIn`): those each light lies in or touches, but not one a stretch ends
  against, worked out as it is placed or moved and never by the frame's choice, a light in a group following a pose,
  in a ship's plot or a flash standing in for none, one whose blocks change twice in a second for none until it has
  rested a second, and all of them together with a count of how often that set changed; `DrawnLight` (a stretch
  between two ends, with its fade and a spot light's cone round its facing), `Ship` and `BlockCells` are what the
  engine hands on, and `lights/` imports nothing else of Luminel's but the API. `backend/` the `Backend` interface
  with its `Capabilities` (shadows, ships' shadows, stand-ins, laying light on the game's picture, drawing inside a
  shader pack), the `Frame` a backend is handed each frame with its lights (the view, the target, the frustum,
  whether shadows are drawn and whether a shader pack draws the world), the `BackendSelector` that picks one each
  frame, once, before the level is drawn (`FramePick`, so the status a mod reads mid-frame is the frame's own) (in the
  version's order of preference, the player's
  setting putting one first, or held to one by the command; under a shader pack only a backend drawing inside it,
  unless the player's setting draws the lights over it), `StretchPoints` (a stretch as points, for a backend that
  draws only round lights), `ClearOfBlocks` (how far behind a strip a backend whose shadows count the light's own block
  may draw it from) and the none backend (`Backend.NONE`); every other backend is in `render/`; `compat/Iris` the
  reflective shader-pack check, reported in the status and the log, and whether the pack in use declares the contract
  (its properties name `luminel:lights`, read from Iris's own classes), `compat/Veil` whether Veil's lights can draw
  (Veil 4.3 up to 5 installed, Iris not installed at all) and whether Veil has spot lights of its own (4.4 on),
  `compat/Sable` Sable's ships, read by reflection through the companion API Sable carries (`sablecompanion` 1.x from
  1.6, the exact box of a ship's blocks from Sable's own classes where they can be reached): each frame those within
  80 blocks of the camera, at most 8, nearest first, each a `lights/Ship` with the box of its blocks in its plot and
  where it is drawn (`renderPose()`, its scale left out, as Sable's renderer draws), and the ship whose plot holds a
  place (`getContaining`), off for good, logged once, should any call fail; `lights/Ships` is how the registry reaches
  it, placing a light given in a ship's plot (`isInPlotGrid`), in a group without a pose, where the ship shows that
  block, and hiding it, to fade out, while no ship holds it; one a group's pose places, given in a ship's plot (the
  pose in the plot's coordinates), lies aboard that ship all the same (`DrawnLight.ship()`), for its shadows and the
  game's light; such a light's `DrawnLight.inLevel()` is the same light at its place in the plot, where
  `render/GameLight` reads the game's light, which the surfaces it lights are taken to lie in. `compat/InstalledMods`
  says what the loader says of other mods, and `compat/ApiCopies` warns as Luminel starts when another mod's jar
  carries a copy of the API (its class loader finding it twice, or the API loaded from a jar not Luminel's);
  `lightfiles/` the lights resource packs give blocks, items and entities (docs/light-files.md, docs/plan.md 8 and
  9): `LightFile` a pack's file as read, through `LinedJson` so each mistake has its line and `Written` for the
  values every kind of light shares, into `BlockLightRule`s and `EntityLightRule`s; `LightFileLoader` reads every
  `assets/<namespace>/luminel/lights/*.json` each time the game loads its resources, and LambDynamicLights'
  `dynamiclights/item` and `entity` files through `DynamicLightsFile` where a light file says to, warning where such
  a mod is installed too; `BlockLightRules`
  answers each block state's `StateLight`, worked out once a state (a block's own entry before a tag's, files by
  priority), and `EntityLightRules` the lights each item and entity type may give, with the conditions each asks of
  its entity; `BuiltInPack` names the resource pack the jar carries in `resources/resourcepacks`;
  `render/BlockLightSections` finds the listed blocks in the sections of the window round the camera and places
  their lights as the owner `luminel-blocks`, a group a section at low priority, blocks side by side along x that
  share a point light lit as one segment, at most 1,024 lights, the nearest sections' first, within 0.3 ms a frame,
  and `render/LevelBlockLights` keeps it for the level the player is in while packs list any block and a backend
  draws, reading the level's sections and told of chunks and block changes;
  `render/MovingLights` places the lights of the things that move as the owner `luminel-entities`, a light a thing in
  a group of its own following the thing's pose, at low priority, the nearest 128, the nearest four with shadows, and
  `render/LevelEntityLights` keeps it for the level while packs list any item or entity and a backend draws: once a
  client tick it looks at the entities within 64 blocks of the camera, at most 2,048, and offers each that is listed,
  holds a listed item in a hand or is one dropped, with its one light, the farther reaching; `render/PackLights`
  holds the loader and both, which the client tells of ticks, frames, chunks, blocks and leaving a level;
  `client/ClientConfig` the player's settings in `config/luminel.json` (`backend`: `auto` or a backend's id;
  `drawUnderShaderPacks`, false by default; `shadows`, true by default; `translucents`, true by default, false leaving
  translucent geometry unlit by the second pass; `maxLights`, `auto` by default, the backend's own cap, or fewer
  lights drawn at once; `halfResolution`, `auto` by default, `on` or `off`, our renderer's first pass at half the
  resolution (`render/HalfResolution`), said on the debug screen and by `/luminel status`, and held by `/luminel
  halfres` until a restart; a key it does not know, or a value it cannot read, falling back with a line in the log);
  `render/DepthLights` our renderer, the backend `depth`, the same on every version: it keeps what the pass reads (the
  grids below, the volumes, the tiles, their textures), is told of chunks, blocks and light, runs each frame's sequence
  and frees it all when another backend takes over, through `render/DepthGpu`, the GPU calls each tree's
  `DepthLightRenderer` makes for it (an RGBA8 texture made and written, a uniform block written, the scene readied, the
  pass drawn, mods' quads drawn over the lit picture, and `PassClock`, which times the pass), the first pass at half the
  resolution where `render/HalfResolution` says (past four million pixels, or as the play tests hold
  it); where the game draws translucent terrain afterwards (`DepthGpu.translucentsFollow`) it has the depth copied and,
  once that terrain is drawn (`Backend.drawTranslucents`), the quad drawn again by the shader's `TRANSLUCENT` variant,
  timed by a clock of its own; with Fabulous graphics up to 26.2 (`DepthGpu.shaderTransparency`), where that terrain has
  a target of
  its own, the second pass goes into that target, told from the main target's depth, and no copy is taken; on
  1.21.11, where the items in the level have a target of their own too, the first pass is drawn again into it by the
  shader's `ITEMS` variant, from a copy of its colour; `render/ShaderContract` names the uniform blocks, samplers and
  defines the shader and the trees share; `render/LightBlocks`
  the uniform blocks as written for the shader, `render/GameLightGrid` the
  game's own light round the camera, its block light and sky light a byte a block in the same window of sections as
  the occlusion grid, each section a rectangle of an RGBA8 texture uploaded as its bytes change (a section coming into
  the window held at zero until read, while the texture keeps what its slot held before until it is read and
  uploaded), from which the shader takes the game's light out of each lit surface's colour, and
  `render/LevelGameLight`, which keeps it for the level
  the player is in (made as our renderer first draws lights, kept half a minute after, read from the light engine's
  stored nibbles within a quarter of a millisecond a frame, told of chunks and of each section whose light the game
  changes), `render/LevelSurfaces` the surface grid, the own colours of the blocks round the camera, kept likewise: a
  second grid laid out as the game light's, a byte a block naming an entry of `render/SurfacePalette` (up to 255 sets
  of six faces' colours, a 256 by 6 RGBA8 texture, alpha the face's contrast), read from the chunks' sections in what
  the game's light leaves of the quarter millisecond (half of it while both fill), told of chunks and of each block
  the level changes; `render/SurfaceColours` gives each block its entry by its state, the faces' colours worked out
  once a state by `render/FaceColours` from its model's quads and their sprites' pixels (the version's
  `render/BlockSurfaces`), times the game's tint where the block stands, only for blocks one can run into, forgotten
  when the game loads its models again; the shader (`luminelSurface`) weighs the picture's reading of a surface
  against its block's colour by how much of it the block's texture explains against the picture's rounding, so a
  plain block in dim light is one colour, free of contours, and a patterned one keeps its pattern; where the game's
  light is too dim for a hue (below 0.2 to 0.35) that colour counts as a grey of its brightness, so a lamp keeps its
  own colour on a dark wall;
  `render/GameLight` the game's block and sky light where each light hangs, packed as the texel of the game's
  lightmap, which the shader takes surfaces beyond the grid, and those lit by a light aboard a ship, to lie in,
  `render/StandIns` the game's light without the blocks lights stand in for, a second texture laid out as the
  `GameLightGrid`'s, kept by `LevelGameLight` while our renderer draws and a placed light lies in a block (and half a
  minute after), following the first grid's window, which it keeps none of, and taking each section the first
  uploads in the same frame, lowered where a cluster shown dims it, so
  the two never hold different sections, and handed to a frame only once every slot has been written since it was
  made, and only to one drawing the grid it follows: of the registry's blocks those giving
  off light, the nearest 256 to the camera, gathered into clusters whose light may meet (`render/Clusters`), the light
  without each worked out by `render/LightWithout` as the light engine would on their removal (flooded from them by
  the engine's rule, each block the engine holds brighter kept, the rest lit again from those round them), in steps of
  at most a millisecond a frame over arrays kept from one cluster to the next, the last finished light shown
  meanwhile, again when its blocks change, and when the game's light changes within 15 blocks of them or a chunk
  arrives there but then at most twice a second, its blocks looked at again in the next frame as a chunk holding one
  arrives with its light (`render/LightRules`, watched each frame, as the client takes a chunk's light after it), a
  cluster worked out while a chunk its light reaches lacked its light worked out again, unrested, as that comes, and one
  worked out while the engine held less light at its own blocks than they give off, a lamp lit again whose light has
  yet to spread, worked out again, unrested, as the light round it changes, its blocks looked at again in the next
  frame as one a light lies in changes, so a lamp lit just after its light is placed is stood in for at once,
  keeping meanwhile the light it showed in each such chunk it had the light of before, a cluster whose blocks go out
  of range kept with its light and how long they had been taken over, half a minute at most and the nearest the camera
  up to 256 blocks in all, so that back in range it stands in at once,
  and how far a light has taken its blocks over (`takenOver`: over 150 ms from the frame the second texture first holds
  every section its cluster's light changed without them, or, back in range, as far as they had been from the frame
  they are back), which `Frame.standInShare` times the light's fade;
  `lights/BlockCells` packs the blocks the registry and it hand each other;
  `render/LightVolume` the part of the screen a light reaches, worked out as view-space slopes without the projection,
  a spot light's held by its cone where that is smaller than its reach,
  `render/TiledLights` the frame's lights laid out for the one quad they are drawn with (those reaching round the camera
  first, the others listed tile by tile of the view, 32 by 18 tiles laid over the screen, a light reaching past it
  listed in the edge tiles; each tile's lights a set, a bit a light by its place in the lights' block, eight words of
  32 in RGBA8 texels, those reaching round the camera in every tile, a row of tiles a row of a texture a pixel looks its
  tile's words up in; and in the frame's block the set of the lights placed standing in and the bins'),
  `render/DepthBins` the view's depth cut into 32 bins widening from about two blocks before the eye
  (`16 (2^(k/6) - 1)` blocks, the last from some 500 on), each the set of the lights whose reach meets its slab, a
  light placed standing in out to two blocks from its stretch whatever its reach, as far as the shader asks whether it
  lies in a surface's block (`LightBlocks.IN_BLOCK`), and every light in every bin while the play tests hold them
  whole, `render/ScreenBounds` what the screen shows this
  frame, from the projection the level is drawn through (`DepthGpu.levelProjection`, view bobbing, a hurt camera's tilt
  and the screen's warping in it): its side planes, a light wholly past one of which `LightBlocks` leaves out, and the
  slopes it spans, a fiftieth wider each side, which the tiles are held to, `render/SectionSlots` what every grid of
  sections shares (a slot a section, of bytes, read or waiting, its changes counted, read within a budget a frame in its
  layout's order, then one section again a frame as a safety net, and the section constants), `render/SectionWindow` the
  layout of the window of 8 by 8 by 8 sections round the camera
  the grids and the block lights keep, reused round like a torus and read nearest first, `render/KeptWhileNeeded`
  what keeps a grid half a minute after the last frame that needed it, `render/OcclusionGrid` the blocks that stop
  light round the camera, one bit a block in that window, read within half a millisecond a frame, each slot noting
  when it last changed, with the name of each block's shape for the sections holding blocks that stop light only in
  part, a byte a block (`render/ShapedBlocks`: the shape the game's light engine asks of slabs, stairs, snow and the
  like, and a door's or trapdoor's collision shape, so a closed one stops light and an open one lets it by, named in
  `render/BlockShapes` once each, at most 255 a level, the log warning once the last is taken that blocks of shapes met
  after cast no shadow, as its boxes in sixteenths, the share of its block left open and a point in that open part),
  and each block's tint for the few sections holding glass (`render/GlassTints`, the most
  opaque of the block's sprites times the game's tint where it stands: its hue by twice its alpha, at its brightness
  by its alpha, near-white counting as clear; every section read again as the game loads its models again; the
  sprites' means shared with the surfaces' colours, `render/SpriteMeans`),
  `render/ShipGrid` the same for one of Sable's ships, shapes but no tints, at its blocks' places in its plot, over
  the box of its blocks grown a block (at most 512 sections, 256 KB), both `render/Occupancy`, the bits a volume reads
  (a row of 16 blocks, the changes counted), `render/ShipGrids` the ships' grids the client keeps
  (one for each ship that may shadow a frame's lights with shadows, kept half a minute after the last, 2 MB in all
  with the shapes they hold, none kept past it, a
  ship too large casting nothing, logged once, made again should its blocks outgrow it), `render/ShipShadows`, which
  names that ship for each light each frame (the ship it lies aboard, else the nearest of the ships near the camera
  whose box in the world meets the box round its reach; one ship a light, none past shadows' 48 blocks) and gives each
  ship's transform from the world back into its plot, and `render/LevelOcclusion`, which keeps them for the level the
  player is in (the camera's grid made as the first light with shadows is drawn, kept half a minute after the last, the
  ships' grids read in what is left of the same half millisecond, both told of chunks and block changes, a ship's
  arriving through the same events and mixin at its plot position, read through the version's `render/Occluders`), for
  `DepthLights`, which names the ships only where the tree's shader reads their shadows (1.21.1's);
  `render/VisibilityVolume` one
  light's visibility volume, the share of the light seen from the middle of each block within its reach, a ray marched
  block by block from each to the light (its own block never hiding it, a light within a quarter block of a solid face
  shining from beyond it; a ray missing the box round the volume's solid blocks and glass clear unmarched), with the
  clear box round the light where every block sees all of it, reaching into a whole layer of blocks stopping light
  beside it as far as a place there still weighs the clear cells a quarter along each axis, so the places read off
  the faces of a floor, walls and a ceiling lie within it (the status's `clear into solid blocks`), worked out cell by
  cell so a large one can take several frames; a volume whose box holds glass is coloured, a texel a cell holding the
  share of each channel that reaches it, a ray tinted once for each run of like glass it crosses, as the game draws
  no face between, and the glass's own cells letting no place read past them, so a pane lit from one side shows that
  side's light on it (bit 30 of its entry's place); a block that stops light only in part stops a ray only where the ray
  crosses its shape's boxes, its cell's share is seen from the middle of its open part, and a volume holding one is
  partial (bit 31 of its entry's place, 1 in a ship entry's third int): each cell's texel weighs it by how much of it is
  open (a slab half), and a second layer holds, for each cell, which of its 26 neighbours it reaches (`pairMask`), by a
  path stepping along each axis at most once through faces where both open parts touch the same quarter
  (`BlockShapes.openQuarters`), every neighbour whose box with it holds no part-filled block reached, as the old blend
  reads it, so the answer is the pair's alone, whichever eight cells a place reads; where a place's own cell reaches the
  other seven, the shader takes the first layer's one filtered read, and elsewhere the eight by the same weights,
  counting only those reached (all of them for a place within a cell letting no light in), the tests holding the two the
  same; a light lying on a slab or a trapdoor shines up and not through it, a wall over snow reads the light down to the
  snow, and no place under a slab or a trapdoor or past a door's plate reads beyond it; a cell whose open part wraps its
  shape (`BlockShapes.wraps`) keeps its share for each side of x and z too, in a third layer, which a place within a
  block of one (bit 26 of its own cell's mask) reads by the side it lies on, toward the four's mean within a quarter
  block of its middle (`luminelSideShare`), the mask's bits 27 to 31 naming that cell by its step, or many where two or
  more lie within a block, so a place reads only that cell's sides, the filtered read (or the eight read apart) kept
  and that cell's share in it swapped for its side's (`luminelSidesCorrection`), in one loop of as many cells as the
  mask names; a light within a shape shines from just past the
  nearest face of its box that leads out; and
  `render/VisibilityVolumes` the volumes a renderer keeps (by the `DrawnLight` object, which stays the same while a
  light is placed, a light placed just as another is or was lately, at the same place with the same reach and facing,
  taking a copy of that one's volume while no section of its box has changed, and one taking over another's place,
  `DrawnLight.tookOver`, taking over its volumes and its plane of the mask as they stand), worked out again only as a
  light moves an eighth of a block or a block in its box changes, by `render/Workers`, the client's worker threads, a
  job a volume into a spare of its own while the last stays shown, from a copy of the sections of the grid its box
  touches (`render/OccupancyCopy`, read as the grid itself is through `render/OccupancyView`), at most 16 jobs a worker
  in hand, handed over in the order the volumes are due and dropped once their light moved on, went or its grid was
  replaced, packed into one RGBA8 texture by `render/VisibilityAtlas`, with each light's entry for the
  shader, and `render/ShadowMask`, in the same texture, a bit for each of the first 32 lights reaching round the
  camera at each block of a window of 64 by 32 by 64 round it, set where that light may be shadowed, so that a pixel
  reads one texel and then only those lights' entries and volumes (a light's plane marked from its volume once that
  has stood half a second, by a worker in a copy of the mask that then takes its place, emptied where the window moved
  meanwhile; `LightBlocks` writes those lights first, each in its plane's place); for a renderer drawing ships'
  shadows, a light a ship may shadow has a second volume there, its ship volume,
  worked out alike from the ship's grid round the light's place in the ship's plot (a light aboard at its place as
  given, so once; a light in the world turned back into the plot by the ship's pose in doubles, `render/ShipPlace`, so
  again as it moves an eighth of a block in that frame, the old one shown meanwhile), both kinds sharing the texture and
  the workers (volumes missing first, then lights in the world's ship volumes, then the nearest), a light aboard not
  shown until its ship volume is ready, and its entry in a fifth block, at most 128 a frame, the nearest lights',
  holding a matrix composed each frame in doubles from the ship's pose that takes a place from the camera's block to the
  ship volume's cells; `render/PassTimes` the pass's GPU times the status reports, `render/GlPassTimer` the clock of
  every OpenGL device before 26.2 (a timestamp either side of the pass, which runs beside the timer query the game
  opens round each frame while the debug screen shows the GPU's use; where the driver keeps no timestamps, as macOS's,
  a timer query, in a frame no other has one open; untimed only where it has neither), with the tree's
  `render/TimerWakeUp`, and `render/PassTiming` when they are taken (as the pass runs, the GPU never made to wait, but
  on macOS's OpenGL, whose timer queries misread a busy or idle GPU: there only while the status or the debug screen
  reads them, on a settled GPU woken by a pixel to clear); for the shader-pack contract
  `render/ShaderPackBackend` (`shaderpack`, available while the pack in use declares the contract: it draws nothing
  itself, but writes each frame's lights, before the level is drawn, into the texture the pack reads),
  `render/ShaderPackLights`, what the texture holds (RGBA8, a word a texel: header, lights, tiles), `render/LightTiles`
  the tiles of the view each listing the lights reaching it, and `render/LightsTexture`, the texture as each tree holds
  it; `render/DebugOverlay` the lines `/luminel debug on` draws for the nearest 64 lights within 48 blocks (point or
  stretch, reach as a circle or box, facing, a spot's cone, coloured by state) through the version's
  `render/DebugLines`; `client/` the `/luminel` command, the same for every loader's command source, its test lights
  and their grid (`LightGrid`), and `DebugReport` what `/luminel lights [owner]` and `/luminel owners` answer and the
  debug screen's line (the backend, the lights drawn of those placed, and its `Backend.debugSummary`: for our renderer
  the pass's average and worst on the GPU, or untimed, the processor's time handing a lit frame to the GPU, `draw`,
  average and worst, where a driver that waits shows, and what its work costs the processor a frame);
  `LuminelClient` what starts on a client, made by `LuminelClient.start` from what the loader says of other mods and
  its config folder, with Iris, Sable, the version's backends and the player's settings, handed to the play tests'
  commands by name where Blockpilot is loaded (`PlayTests`) and kept in `StartedClient` for the loaders' mixins: it
  starts the API on the first client tick, ticks the leases
  unless the game is paused, takes every light away when the player leaves a level, as the first tick or frame in
  another sees (`client/LevelSeen`), and has each backend drop what it kept of it (`Backend.leaveLevel`), forwards chunks, blocks and light changes to our renderer and the block lights,
  notes once a frame whether a shader pack is in use and declares the contract, which the shader-pack backend reads,
  publishes the status and has the active backend draw each frame: before the level is drawn for a backend drawing
  inside a shader pack (`beforeLevel`), and once the world the lights light is drawn for every other (`drawFrame`),
  telling it in the `Frame` whether to draw shadows (it draws them, the player has them on and a light drawn asks for
  them); after a backend that lays the light on the picture itself it tells the mods that draw after the lights, the
  game's model-view matrix holding the level's view meanwhile.
  `resources/assets/luminel/shaderpack/luminel.glsl` is the contract's include, which packs copy, written by
  `tools/include.mjs`. `platform/neoforge/` and `platform/fabric/` hold each loader's entry point, which starts the
  client with its loader's mod list and config folder, ticks it, registers the command and tells it of chunks
  arriving in the client level and leaving it, each loader's `NeoForgeResources` or `FabricResources`, which has the
  game call `LightFileLoader` as it loads its resources (NeoForge's reload-listener events; on Fabric the game's own
  resource manager, told once the client has started) and offers the built-in resource pack (`AddPackFindersEvent`,
  Fabric's resource loader), and each loader's `mixin/ClientLevelMixin`, handing it, through `StartedClient`, every
  block the client level changes (`ClientLevel.setBlocksDirty`, the same on every version), and
  `mixin/ClientChunkCacheMixin`, every section whose light the game's light engine has changed
  (`ClientChunkCache.onLightUpdate`), which no loader's event does; NeoForge's mixin config is
  `src/main/templates/luminel.neoforge.mixins.json`, named in its mods.toml, and Fabric's
  `src/main/templates/luminel.fabric.mixins.json`, each listing after the shared mixins those its node's tree alone
  has (`tree_mixins` in the node's gradle.properties: 1.21.1's `mixin/LevelRendererMixin`, the moment just before the
  translucent terrain is drawn and, on Fabric, the one just after it; 26.3's `mixin/SolidPassMixin`, the moments
  inside its main render pass; every tree's `mixin/ParticleDrawMixin`, the draws of the game's particles, which
  `render/ParticleLights` may hand Luminel's particle shader; every tree's `mixin/HandDrawMixin`, the start and end
  of the game's drawing of the first-person hand and, from 26.1, the lightmap the game renderer gives out, and up to
  1.21.11 `mixin/HandLightmapMixin`, the lightmap the light texture gives out or turns on, which `render/HandLight`
  may swap for the hand's; from 1.21.11 `mixin/LevelProjectionMixin`, the projection the level is drawn through, as
  the game writes it for the GPU, for `render/LevelProjection`, as 1.21.1's `RenderSystem` still holds it). Nothing
  outside `platform/` names a loader.
- `luminel/src/<tree>/java/dev/luminel`: what only a range of versions has, kept thin, the same classes in each tree:
  `Backends` the backends the client starts with, the shader-pack backend first, `render/Occluders` which
  blocks stop light (a full opaque cube, or one the game's light cannot pass, as tinted glass; 1.21.1 asks the block's
  place; Veil's lights keep the full cube, `fullCube`, as Veil's grid counts) and which tint it (a block that colours
  a beacon's beam: stained glass and its panes), `render/LightRules`
  how the light engine lets block light through blocks (what a block gives off, how much it dims, which faces stop
  it; 26.1 renamed the dimming) and whether the client holds a chunk's light yet (1.21.1 asks it by section),
  `render/BlockSurfaces` how the game draws a block's surface (its model's quads with
  their sprites and tint indices, an image's pixels, the tint at a place; 26.1 moved the models and the tints),
  `render/RegisteredLightsTexture` the texture `luminel:lights` registered in the game's texture manager the first time
  it is written (an RGBA8 texture of the GPU API from 1.21.11, a plain OpenGL one on 1.21.1), `render/DebugLines` the
  debug overlay's lines (the game's gizmos from 1.21.11, gathered from `LevelFrame.beforeLevel`; its line render type
  on 1.21.1, after block entities and the lights), `LevelFrame` the frame at each moment the wiring hands over (before
  the level, the opaque world drawn, the whole level drawn), which decides by whether a shader pack is in use at which
  the lights go, and on 1.21.1 and 1.21.11 first draws the batches the game holds back past the opaque moment (the
  items in the level and shields' patterns, on 1.21.1 banners' too), so the lights fall on them as on 26.x's cutout
  items, and `platform/<loader>/<Loader>Rendering` the wiring of the game's render events to it, which hands
  the frame over before the level is drawn too: as the level's render state is extracted from 1.21.11 (NeoForge's
  `ExtractLevelRenderStateEvent`, Fabric's `END_EXTRACTION`), and on 1.21.1 once the sky is drawn (NeoForge's
  `AFTER_SKY`) or the frustum is set up (Fabric's `AFTER_SETUP`), and puts Luminel's line on the debug screen on
  NeoForge (an entry in the default profile from 1.21.11, `RegisterDebugEntriesEvent`;
  `CustomizeGuiOverlayEvent.DebugText` on 1.21.1); on Fabric `mixin/DebugScreenMixin` does (beside the system's lines
  from 1.21.11, in the game information on 1.21.1).
  There are two trees. `src/1.21.11` serves every version from 1.21.11 on, each version's calls in `//? if` blocks and
  26.3's move of the
  GPU API to `com.mojang.renderpearl` made as renames (`luminel/stonecutter.gradle.kts`, which also has the shaders'
  headers take `//? if`): `render/DepthLightRenderer` is `DepthGpu` on the game's GPU API, which reads the main colour
  in place behind the OpenGL driver's texture barrier where it has one, and a copy where not or on Vulkan's device (from
  26.2), each sampler a pipeline declares unread (from 26.2) bound one fixed texel, so that no pass binds the target it
  draws into but the first pass reading the main colour, `render/LightPipelines` its pipelines (the lights screened into
  the main colour, `SKY_YIELD` and `STAND_IN`, written unblended, the latter with `STAND_IN_FADING` for a frame in which
  a light standing in fades, `TRANSLUCENT`, screened in again by the second pass,
  each with a `PARTIAL_VOLUMES` variant for a frame drawing a partial volume and a `WRAPPING_VOLUMES` one for a frame
  drawing a volume whose cells keep shares by side, the first pass at half the resolution by the lights', the sky
  path's and the stand-ins' `HALF_LIGHT` variants, all four channels written unblended into `render/HalfLightTarget`,
  one `HALF_COMPOSITE` pipeline for every shader, written unblended into the main colour, marking in
  `render/HalfFillMarks` the pixels it leaves, and their `HALF_FILL` variants, which shade those whole where the quad
  lies past a mark, the second pass at half the resolution up to 26.1 by its own `HALF_LIGHT` variants and
  `HALF_COMPOSITE` variants, screened in and shading whole the pixels they cannot give, against no marks (from 26.2 it
  stays at full, `TRANSLUCENTS_AT_HALF`, a row by water's near edge lost at half there), and two for mods' quads, by
  the game's lightning shader, which fades a colour by the fog, or its position-colour shader, unfogged),
  `render/HalfFillMarks` the depth of the main target's size those marks are drawn in, with a view of the main colour of
  its own closed with it, as 1.21.11's views keep a framebuffer for each depth's GL name, `render/HalfLightTarget`
  the RGBA16F target a quarter the size those keep every other pixel of every other row in (`GpuFormat.RGBA16_FLOAT`
  from 26.2; before, the API naming no such format, a texture OpenGL makes, handed to it as one of its own, never copied
  or read back, as the API takes it for RGBA8; a device refusing it, as one wrapping the game's may, leaves both passes
  at full for the session, said once in the log and by the status), and
  `render/TimestampPassTimer` the pass's clock from 26.2 (before, the shared `GlPassTimer`). The pass goes on
  after the opaque terrain and entities, and the second pass follows the translucent terrain (NeoForge
  `AfterTranslucentBlocks`; Fabric `END_MAIN` on 1.21.11, `AFTER_TRANSLUCENT_TERRAIN` from 26.1), its depth copied at
  the first. 26.3's main pass is one render pass that no other may open inside of, so no event serves there:
  `SolidPass`, called by each loader's `mixin/SolidPassMixin`, closes that pass at the end of its solid part, has the
  frame drawn, and opens one like it for the game to go on with, and again once the translucent terrain is drawn;
  only in a frame with something to draw (`LuminelClient.mayDraw`), and with improved transparency, whose solid pass
  has closed by then, without closing anything. Should the mixin not apply, the frame is drawn once the main pass
  has closed (NeoForge `AfterLevel`, Fabric `END_MAIN`), over the translucents, as before. The quad goes through
  the game's own projection buffer, view bobbing included; depth is reversed from 26.2 and zero-to-one where the device says. Fabric's wiring takes the
  after-level moment, where the lights go under a shader pack, from `platform/fabric/mixin/GameRendererMixin`.
  `src/1.21.1` predates that API: its `render/DepthLightRenderer` is `DepthGpu` in plain OpenGL, with the first pass's
  core shaders, plain, the sky path's, standing in and standing in while a light fades (`_stand_in_fading`), each with
  its `_partial` and `_wrapping` variants and their
  `_half` and `_fill` ones, the one `depth_lights_composite`, and the second pass's three with their `_half` and
  `_composite` ones, from `render/LightShaders`
  (registered as the game loads
  its shaders,
  their blocks checked against what is written), the uniform blocks in GL buffers bound by hand each time it draws,
  their indices asked of each program once (`render/KeptPerProgram`, as Veil gives a shader a new program each time it
  compiles it again), a framebuffer of its own holding only the main colour, so the depth it reads is not attached to
  what it draws into, that colour read in place behind the driver's texture barrier where it has one (OpenGL 4.5's, or
  the ARB's or NVIDIA's extension, which macOS's OpenGL has too) and copied where not, at half the resolution the first
  pass drawn by the lights' and the stand-in shader's `_half` variants into an RGBA16F target of its own a quarter the
  size, every other pixel of every other row, and put together at full by the composite, which marks the pixels it
  leaves in a depth of its own that a framebuffer holds beside the main colour, those shaded whole by the `_fill`
  variants tested against it, and the second pass alike by its `_half` shaders and its `_composite` ones, screened in,
  which shade whole the pixels they cannot give, the game's lightmap taken from the
  shaders' third texture, and the quad blended ONE, ONE_MINUS_SRC_COLOR; it alone draws the shadows of Sable's ships
  (`LuminelShipShadows`, a fifth block). Its wiring hands over the opaque world after block entities (NeoForge's
  `AFTER_BLOCK_ENTITIES`, Fabric's `BEFORE_DEBUG_RENDER`) and the whole level after the level (NeoForge's
  `AFTER_LEVEL`, Fabric's own `GameRendererMixin`); the second pass follows the translucent terrain (NeoForge's
  `AFTER_TRANSLUCENT_BLOCKS`, first of all listeners there, so another mod's drawn at that stage is not lit;
  Fabric's `LevelRendererMixin`), its depth copied just before that terrain (`LevelRendererMixin`, which hands
  `render/TranslucentTerrain` the sections the game is about to draw it from, so that a frame with none of it within a
  light's reach takes neither), in the depth texture's own format, so that the particles NeoForge draws before it, which
  their own shader lights, are not lit again; with Fabulous graphics it goes into the translucent target, whose colour
  the light framebuffer holds meanwhile.
  The light shader is one body for every tree, in `src/main/resources/assets/luminel/shaders/include`:
  `depth_lights.glsl`, with `light_inputs.glsl` and `depth_lights_inputs.glsl` (the samplers and their texel readers),
  `lighting.glsl` (the maths packs share too), `occlusion.glsl` (the visibility volumes), `game_light_grid.glsl` (where
  a block lies in the game light's grid), `stand_in.glsl` (how lights standing in take their blocks' game light over),
  `game_light.glsl` (the game's light on a surface, its block's own colour, both grids round a face, a texel read once
  for the blocks along x it holds) and
  `light_blocks.glsl` (the uniform blocks). The particle shader, `core/particle.vsh` in each tree, is the game's
  particle vertex shader with `particle_light.glsl` adding the lights to each particle's light, from every side,
  capped at white and none to a particle glowing by its own light, the blocks lights stand in for taken out of it as
  out of a surface's (`render/ParticleLights`, which binds
  the blocks and textures on the game's own render pass: from 1.21.11 Luminel's particle pipelines in
  `render/LightPipelines`, on 1.21.1 the core shader `particle`). From 26.1 the opaque particles are drawn before the
  lights' pass, so they read the frame before's blocks, from where its camera was (`BEFORE_LIGHTS`, the block
  `LuminelParticleCamera`, written as the level's frame is handed over), and are marked by an alpha of 254, which the
  light shader's pass leaves alone in a frame that drew any (`luminelMarkedParticle`, a bit of the frame's block).
  `render/ParticleShaders` says whether a resource pack
  replaces the game's particle shaders, in which case particles keep them. The first-person hand and what it holds
  take the lights through the lightmap: once a frame's lights are drawn and one reaches round the camera,
  `hand_light.glsl` draws a lightmap of the
  hand's own, each texel of the game's with the lights reaching the eye added, dimmed by their shadows there and by
  the player's body for a light behind them (`luminelHandShare`), lights standing in for their blocks' game light
  taking those blocks' share of each texel over as on a particle (`particle_light.glsl`, `stand_in.glsl`, the second
  grid read at the eye's block), capped at white, the texels of block light 15,
  which the game draws glowing things at, left alone (`core/hand_light.fsh` in each tree, after the game's
  `screenquad` vertex shader from 1.21.11 and `core/hand_light.vsh` on 1.21.1, into a 16 by 16 texture of the
  renderer's); `render/HandLight` has the game draw the hand by it in place of its own, told by the mixins when the
  hand is drawn, and no shader of the game's is replaced.
  A tree's fragment shader is its header: the version line, the imports in order, how its
  game reads the lightmap and fogs the level (`luminelFog`: the game's `Fog` block and its own `fog.glsl` from
  1.21.11, bound from `RenderSystem.getShaderFog()`; 1.21.1's `FogStart`, `FogEnd`, `FogColor` and `FogShape`,
  set from `RenderSystem`), its in and out (`src/1.21.11/resources`; on 1.21.1 `include/depth_lights_header.glsl`,
  imported by `core/depth_lights.fsh`, `core/depth_lights_sky.fsh`, `core/depth_lights_stand_in.fsh`,
  `core/depth_lights_stand_in_fading.fsh` and `core/depth_lights_translucent.fsh` and their `_partial` and `_wrapping`
  variants, the first four's `_half` and `_fill`, the fifth's `_half` and `_composite`, and
  `core/depth_lights_composite.fsh`,
  with `depth_lights_room.glsl` for the
  blocks' room and `LUMINEL_SHIP_SHADOWS`). The body lights each pixel from its depth: it tries the lights round the
  camera and those its tile lists that its depth's bin holds too, a word at a time, its tile's word read only where its
  bin's holds any light of it, the two ANDed and the set bits walked lowest first, in the order of the lights' block,
  only the word and its bits kept meanwhile (`luminelLightsAt`, `luminelWordFrom`; the lowest bit's place read off
  the exponent of that bit alone as a float, `luminelLowestBit`, exact, as GLSL before 4.00 has no `findLSB`), so the
  lights add in the order they did and a light its bin leaves out lies past its reach there; one whose reach it lies
  past costing its nearest point alone (`pastReach`); whether a light standing in is among the tile's from the first in
  reach on is read from the tile's words and the frame's set of the lights standing in, as before the bins; it takes
  its normal from its neighbours (`luminelNormal`) and turns it to the world
  axis nearest it where it lies within the depth's noise of one (`luminelFaceNormal`: wholly within 3 degrees and not
  past 10, those growing farther off to 1.5 and 5 times the most a 24-bit depth's step tilts it, at most to 15 and
  25 degrees; within 48 blocks
  only in a block with surface colours, `luminelMayBeBlockFace`, found along the view ray), so a block's face shows no
  hatching where a light grazes it and an entity in the air keeps its own, multiplies each light by the surface's own
  colour (the scene's copy divided by the game's light on the surface, `luminelSurface`, grown near the light's
  source, `luminelOnSurface`), grows it by the headroom the surface had filled (`LUMINEL_HEADROOM_BOOST`), dims it by
  its visibility volume read half a block off the surface, and adds the lights up, each channel past
  three quarters full easing into the headroom left (`luminelTogether`). With `STAND_IN`
  it reads the second grid, takes the stood-in blocks' share of the pixel out as far as the stand-in lights give as
  much back screened over what is left (`luminelStandInScreenedReplaced`; particles and the hand, which add their
  lights as they are, as far as the lights deliver as much undimmed, `luminelStandInReplaced`), gives the rest back in
  their hue at their strength out to the light's reach, its blocks' level (`luminelStandInBase`, `luminelStandInTint`,
  `luminelStandInColour`; no knob to tune, as stopping short leaves a warm band before the dark, `hall`) and writes
  the finished colour unblended; each light stands in as far as its colour's w
  says: how far it has taken its blocks over and its fade (`luminelStandInTakenOver`, `luminelStandInFade`, their
  product `luminelStandInShare` for particles and the hand) and its strength without its fade
  (`luminelStandInStrength`); in a frame in which one placed standing in fades (`STAND_IN_FADING`, the status's
  `shader` saying `stand-in fading`), a pixel shades the lights standing in faded in whole (`luminelStandInWhole`, what
  they replace from their colour at full strength, `luminelStandInUndimmed`) and crosses that, by their fades weighed
  by how far each reaches there, with the pixel lit by the others alone (`standInWritten`), so a light standing in
  shows as far between its blocks' light and itself as it has faded in and a mod's glow fading out by `1 - shown`
  sums level, every other frame drawn without that code; and a
  face of a block a light placed standing in lies in (`luminelStandsIn`, `DrawnLight.placedStandingIn`: from its
  first frame to the end of its fade, whatever it has taken over), the pixel stepped back into its surface (a
  sixteenth, or a 32nd for a thin model whose light lies behind its face, `luminelInOwnBlock`),
  keeps its own glow, which no light standing in changes or adds to; a pixel brighter than white would show under the
  game's light there, as text the game draws full-bright, keeps its picture (`LUMINEL_STAND_IN_GLOWS`). In every lit
  frame whose game light texture holds sky light anywhere round the camera (`GameLightGrid.showsSky`, each section as
  last uploaded; `LUMINEL_MOON_YIELD`) the sky's light yields to the
  lights there as an eye adapted to a lamp stops counting the moonlight on what it lights (`skyYielded`), which takes
  the unblended write: such a frame with no light drawn placed standing in is drawn with `SKY_YIELD`, the sky path,
  and with one by `STAND_IN`. The sky path is the stand-in variant's way with a pixel no light stands in at, without
  its second grid, its look for a light standing in or the code such a pixel never runs: the first grid read for the
  sky's part, each light shaded once and summed (`Shown`), grown by its base whole (`grownWhole`) or added again one
  by one where the sums cannot be, so it draws such a frame to the bit as the stand-in shader did (`sky-path`). The
  sky's
  part of a pixel's base, the game's light at its sky level over its light at sky level 0, read at the face's corners
  only where one of its nine blocks holds sky light, keeps sky^2 / (sky^2 + added^2) of itself by luminance in the
  light the screen gives off, against what the lights add, and no more yields than leaves the pixel's luma (the same
  weights on its encoded values), the lights screened in as ever, at least unlit's, whatever their colour; the second
  grid is read only where a light stands in, a pixel glowing by its own light keeps its sky part (`luminelGlows`), and
  the play tests' `LUMINEL_SKY_KEPT` zeroes the sky part on that path. Without a
  shader pack the game's fog is taken
  out of the scene's
  copy first and what the lights change is let through the fog as the surface was, a pixel the fog hides taking
  none. With `TRANSLUCENT`, the second pass, it lights only a pixel whose depth lies nearer than the copy's
  (`DepthBeforeSampler`) by at least `LUMINEL_TRANSLUCENT_LEAST_GAP`, a 32nd of a block, which leaves a block's
  outline alone; from either side, as light passes through; the same lights, cones, shadows and fog, each light
  times `LUMINEL_TRANSLUCENT_STRENGTH` (0.4) in place of the surface's colour, which cannot be told from the lit
  floor behind it there. With `ITEMS` it lights the items' own target as the first pass lights the main one, a pixel
  that target does not hold whole leaving at once. With `HALF_LIGHT` it shades every other pixel of every other row into
  a target half the size, keeping the light each adds divided by its picture as far as its surface's colour follows the
  picture (`luminelPictureShare`), with its normal's world axis and whether it lies on a light's own block; with
  `HALF_COMPOSITE` a kept pixel takes its own texel, and any other the light of the kept pixels round it lying on its
  own plane and facing its axis, times its own picture, its normal taken from its position's derivatives across its quad
  of pixels, so it reads no neighbour's depth for it, and is left as it showed, marked in the depth the pass writes,
  where none lies on its plane or one lies on a light's own block, whose faces keep their own glow; with `HALF_FILL`
  those marked are shaded whole, drawn apart so that the pass putting the pixels together holds none of the registers a
  pixel's shading takes. With `TRANSLUCENT` the first two draw the second pass so, screened in: its light owes nothing
  to the picture, so none is divided out and the composite reads no scene; the composite lets go a pixel nothing was
  drawn at since the depth's copy (`drawnSince`), counts a kept pixel no light reached only where something was drawn
  there since too, as a wall a pane is set in lies in the pane's plane, lets go a pixel none of the kept ones round it
  was lit at as soon as one counts, and shades whole itself a pixel none of them lies on the surface of, the second
  pass's shading holding too few registers to need a pass of its own.
  The body is written for
  Veil, which reads every core shader of 1.21.1's, writes it out again and links it (see Rules). 1.21.1 has Veil too:
  `render/VeilBackend` is the
  backend handing each frame's lights to Veil's light renderer, available once `compat/Veil` allows and the player has
  first been in a world ten seconds, and `render/VeilLights` the calls into Veil (a light facing every way as point
  lights, a segment as points half its reach apart, dimmed by their overlap; a spot light as Veil's own spot light from
  4.4, in a class of its own, `VeilLights.Spots`, which 4.3 never loads, and before as an area light no wider than a
  point, its angle the outer cone; a facing light as an area light; each one of Veil's lights, the light's reach its
  radius, as bright as ours half way to the reach and a little dimmer nearer), Veil's buffers held on from
  the first light drawn until another backend takes over. Its shadows are Veil's own occlusion
  (`setOcclusionEnabled`, a ray marched per pixel through Veil's own grid of the blocks round the camera, 64 a side),
  for the lights with shadows while the player has them on, so the client keeps no grid for it; Veil's march counts
  the block the light lies in, so a point inside a solid block is drawn without it, and an area light lies only as
  far behind its strip as `ClearOfBlocks` finds clear of solid blocks, with or without shadows, so they change nothing
  else.
- `luminel/src/playtest/java/dev/luminel/playtest`: the play tests' commands for Blockpilot, `PlayTestCommands`,
  `ScriptLights`, the lights a script places by name as the test owner `luminel-test`, through the public API,
  `ShipPose` and `SwayPose`, the poses `luminel:pose` gives them, `ContraptionLamps` and `ContraptionPose`, the lamp
  `luminel:contraption` registers with Create and the pose it follows, both by reflection, `Glow`, the glow
  `luminel:glow` draws as quads of the announced frame,
  and `WatchedFrames` and `WorkFrames`, the frames `luminel:watch` and `luminel:work` record. A
  source set of its own (`luminel/playtest.gradle.kts`) that every build compiles against Blockpilot's API and the dev
  client runs as part of the mod, but the jar never holds.
  `ResourcePacks` turns the game's resource packs on and off for `luminel:packs`. `src/playtest/java/dev/luminel/render`
  holds `ShapeCensus`, the walk `luminel:shapes` answers, beside the package-private shape classes it reads.
  `tools/playtest.mjs` drives them (see Testing in the dev client).

- `luminel-packs/src/main/java/dev/luminel/packs`: Luminel for Shader Packs. `LuminelPacks` is what starts on a
  client: with Luminel and Iris both installed it brings every copy in the game's `shaderpacks` up to date and says
  whether Iris must load its pack again (NeoForge 1.21.1 lets Iris read its selected pack before any mod is made, so a
  copy written then is read too late; `IrisReload` has Iris load it again through its public API, by reflection, on
  the render thread once the client is set up). `PackPatch` is one release's patch read from its file in
  `resources/dev/luminel/packs/patches/` (`<pack>-<release>.patch`: the zip's size and SHA-256, the files it adds, and
  edits that put lines before, after or in place of whole-line anchors, each found exactly once, line breaks aside, a
  file of CRLF breaks keeping them), and `PackCopies` writes each copy beside its zip, `<zip name> + Luminel`, whole
  before it takes its place, with a note holding the fingerprint of its patch and include. `platform/neoforge`
  (`src/neoforge`) and `platform/fabric` (`src/fabric`) hold the entry points. A pack's patch is data: adding a release
  is a new patch file and its line in `PackPatch.SHIPPED`, or the file in `src/held/resources` and its line in
  `PackPatch.HELD` while its pack's terms keep it from players.
- `luminel-api-testkit/src/main/java/dev/luminel/testkit`: the test kit. `TestLuminel` is what a test calls and
  holds the engine it starts the API with, and reads a frame's quads back (`TestLuminel.Corner`); `KeptGroup` is what
  it keeps of a group, its lights by index, flashes, settings and lease.

## Rules the code keeps

- **Client only.** Everything runs on the client's main (render) thread but the work of `render/Workers`; a server
  loads none of it. The workers, a daemon thread for every four cores, one to three, work out the lights' visibility
  volumes and mark the shadow mask's planes from what the render thread hands them and nothing else: a copy of the
  sections of Luminel's own grid a volume's box touches (`OccupancyCopy`: each section's bits copied, its tints and
  shapes as held, which the grid replaces and never changes in place), the shapes named (`BlockShapes`, each written
  once, before any section names it), and a volume to copy, check against or mark from, which they only read and none
  works into while one does (`VisibilityVolume.readers`). Each job writes only a volume, or a copy of the mask, of its
  own, and says so last through a volatile flag, after which the render thread takes it back and shows it; work it no
  longer wants it asks to give up and drops. Nothing on a worker touches the game's level, chunks or block states, the
  light engine, the GPU or the registry's lights; uploads stay on the render thread. The stand-ins' light without their
  blocks (`LightWithout`) stays on the render thread, as its flood reads the level's blocks and the light engine as it
  goes. Once Luminel has started, the API refuses to place lights or set groups from any other thread; before then calls
  from any thread are kept, up to a bound, as `PendingLights` says. Owners and groups may be made, and the status read,
  anywhere, and a group given its settings anywhere until its first light is placed, `LightGroup` keeping them until
  then.
- **The API.** `dev.luminel.api` is what other mods compile against, through `luminel-api`, so it changes only as
  docs/plan.md section 4 says. It names nothing of Minecraft's or a loader's and holds no Stonecutter condition
  (`checkApiSources` and the purity test refuse them), and keeps to Java 17. Its version is the mod's major.minor: 0.x
  until a second consumer has proved it, then 1.0; `LuminelApi.atLeast` answers by it, from two private numbers that
  luminel-api's `VersionTest` holds to `mod_version`, so a new minor version changes them. Within a major version
  nothing public is removed or changed: the types Luminel implements are final (`Light` sealed) and may gain methods,
  and `PoseSource`, the one interface mods implement, never gains an abstract method (a new one comes with a default).
  `LightEngine` is Luminel's own side, which mods never touch, and may change in any version. A deprecation names its
  replacement and stays at least a minor version; a real break goes into `dev.luminel.api.v2`, with v1 kept as a shim.
  Input is checked where it enters the API, and the audit holds every jar's API classes to `luminel-api`'s. Every change
  to the API's public or protected signatures, `LightEngine`'s among them, comes with `luminel-api/api/luminel-api.api`
  written afresh (`./gradlew :luminel-api:apiDump`) in the same commit, so the dump's diff shows each change to review,
  and with `mod_version` raised in luminel/gradle.properties (and luminel-packs'), the alpha number while in alphas:
  the dump names the version it was written at, and apiDump refuses a changed API under the same version, so a mod
  requiring the version it compiled against never runs on a jar from before the change. A change to the test kit's
  public signatures raises it too, with the kit's dump written afresh: two published jars never share a version.
  A Java example in the README or the guide is changed together with its copy in
  `luminel-api/src/test/java/dev/luminel/examples`, which the build compiles and holds both documents to.
- **Other mods.** Iris is never compiled against, and Blockpilot only by the play tests: Iris is reached by reflection
  behind a mod-list check (`compat/Iris`), its public API for whether a pack is in use and its own classes
  (`Iris.getCurrentPack`, `ShaderPack.getIrisCustomTextureDataMap`, unchanged from 1.8 to 1.11) for whether the pack
  declares the contract, which a pack reads through the texture alone, and Blockpilot's API is compiled against only by
  `src/playtest`, which never reaches the jar, while Blockpilot itself only joins the dev client's runtime classpath.
  Veil is compiled against on the 1.21.1 nodes alone (`compileOnly`, Veil 4.4.0, from Veil's Maven;
  `luminel/veil.gradle.kts`; its spot lights asked for only where `compat/Veil` finds 4.4 on, and every other call held
  by `checkVeilFloor`, part of those nodes' check, to what 4.3.0, the first it draws with, has: each class and member of
  Veil's the compiled classes name but `VeilLights$Spots` is looked for in 4.3.0's jar), touched only in that tree's
  `render/VeilLights`, made only once `compat/Veil` has found it installed, and never bundled (the audit refuses its
  classes in any jar). Sable is never compiled against: its ships are read by reflection behind a mod-list check
  (`compat/Sable`), through its companion API's public names and, where they can be reached, Sable's own for the exact
  box of a ship's blocks; the blocks of a ship that cast its shadows are read from the client level at their places in
  the plot, as any other block. Nothing of the game's or Sodium's terrain shaders is patched. A mixin only hands over
  what a loader's events do not; it lives in `platform/<loader>/mixin`, and its config is not required.
- **Veil and the 1.21.1 shaders.** Veil, which Sable carries, parses every core shader, ours among them, writes it out
  again and links it, then looks up every uniform the program has. So the 1.21.1 shaders, with what they import from
  the shared tree, the light shader's body among it, declare no function without its body (Veil's writer throws on
  one, so the shared includes declare none: the readers they call are defined before them), use no while loop
  (written out without its semicolons), no increment as a statement of its own (`at++;` is written out without
  its semicolon, so `at += 1;`), no `?:` inside another expression (written out without its brackets, so `a * (b ?
  c : d)` becomes `a * b ? c : d`), and keep every uniform block to arrays of two or more ints, floats, their vectors or
  float matrices:
  a lone member, or an array of structs, is warned of member by member at every link. A block is declared as rows
  (`ivec4 Frame[12]`, `ivec4 Shadows[MAX_LIGHTS * 3]`, `ivec4 ShipShadows[MAX_SHIP_SHADOWS * 6]`) in the bytes the
  shared code writes, floats read with `intBitsToFloat`, on every tree, as the body is one. `LightShaders` logs any
  member of any block that breaks this as a shader loads, and the `quiet` check fails on that line and on Veil's.
- **Cost.** A frame's quads from mods are at most 8,192, in a buffer made only once a corner comes, sorted back to front
  on the CPU (0.20 ms at the cap, 0.01 at 256, in any order), each corner then pulled toward the camera, a square root
  and a few multiplies, and drawn in one pass with one call, none in a frame without quads. The pass runs once a frame,
  only when lights are placed, over at most `LightBlocks.MAX_LIGHTS`, those wholly past the screen's sides left out;
  a pixel rebuilds its position and normal once and tries only the lights round the camera and those of its tile, the
  tiles laid over the screen, that its depth's bin holds too, reading a texel for each word of 32 lights its bin holds
  any of (at most eight) and the bin's word from the frame's block each time it walks them (two or three walks a pixel),
  a light whose reach it lies past costing its nearest point alone, in the stand-in variant and the sky path too (past
  four million
  pixels a quarter of the
  pixels shade, into a target of half the size, and a second quad gives a kept pixel its colour from its own texel and
  any other from the up to four kept round it, taking its normal from its position's derivatives across its quad of
  pixels and reading their texels and depths, and marks in a depth of the target's size, cleared each such frame, the
  pixels none of which lies on its surface (at most 0.07% of the lit pixels in twelve scenes), which a third shades
  whole, the depth test leaving every other pixel before its shader runs); the scene is
  copied once a frame lights are drawn, but where the device is OpenGL's and its driver has a texture barrier the pass
  reads the main colour in place instead, each pixel its own texel alone. Where translucent terrain follows the pass,
  the depth is copied once such a frame too (not with Fabulous graphics up to 26.2) and the quad drawn a second time, on
  1.21.1 only in a frame where a section of translucent terrain the game draws, or a ship of Sable's, lies within a
  light's reach (always under Sodium or Embeddium, whose sections it cannot read; in any other the GL commands are
  flushed there instead, so the GPU starts on the frame), a pixel leaving after two texels of depth unless something
  translucent was drawn there since; such a pixel is shaded as in the first pass, without the surface's colour, the
  game's light or stand-ins, and up to 26.1 at half the resolution where the first pass is, every other pixel of every
  other row, any other taking the light of those round it on its plane, a pixel leaving after its two texels and its
  quad's derivatives, at most four kept texels and their depths read for one that stays, and only those texels and a
  depth or two where none of them was lit. While the game light's texture holds sky light round the camera and no light
  drawn stands in, the first pass is the sky path's, the sky's light yielding to the lights, a lit pixel reading the
  lightmap at sky level 0 at its four corners where its face holds sky light: on 1.21.11 at 64 and 256 points 0.63 to
  0.64 of the stand-in shader's time at the dev window, from over the lights and from the eye, and 0.68 to 0.74 at 3400
  by 1964, where the plain shader takes 0.51 to 0.52 and 0.62 to 0.66, on 1.21.1 0.63 to 0.65 and 0.68 to 0.72; and from
  the eye among 256 points, the lights past the screen left out and those out of reach let go at once, 0.54 of that
  again
  at the dev window and 0.65 at 3400 by 1964 (docs/checks.md). With a light standing in it is the
  stand-in shader's. Where the texture holds no sky light, as deep underground, the plain shader draws. With Fabulous
  graphics on 1.21.11 the items' target is copied and the quad drawn into it once more (read in place, a mod's overlay
  over water went unshown in some plays, for a reason not known), a pixel it holds no item in leaving after one texel
  (0.03 to 0.09 ms played).
  Particles take the lights in their
  own vertex shader, four times a particle, from the blocks and textures the pass was drawn with, bound on the game's
  render pass: nothing copied or drawn again. The hand's lightmap is one pass of 256 pixels in a frame a light
  reaches round the camera, each adding only those lights. The surface grid
  exists while our renderer draws lights (and half a minute after), is read within the
  game light's quarter millisecond a frame (a section cut short after a layer once the frame's time is spent), a
  state's colours worked out once, and costs a lit pixel two texels, its block's byte and that entry's face, none
  where the picture shows it bright, and one more within it, a block's byte found along the view ray, which says
  whether its normal may be taken for an axis. The game's light without the blocks lights stand in for exists only
  while a placed light told to stand in lies in a block and our renderer draws (and half a minute after), is worked
  out within
  a millisecond a frame, and never because a light changed colour, a frame chose other lights or a light faded: a
  light taken away keeps its blocks until its fade ends and lets them go then, the one change letting them go at once
  would have made; its texture takes a copy of each section the first uploads (at most 64 a frame) and of at most 64
  more whose lowering changed, each lowered through a list of its section's dimmer blocks. The grid
  of blocks that stop
  light exists only while lights with shadows are drawn (and half a minute after) and is read within half a millisecond
  a frame, the grids of the ships that may shadow them within what is left of it (at least a section of each that
  waits); the lights' visibility volumes, and their ship volumes, are worked out by the workers, at most 16 jobs a
  worker in hand, the render thread taking only a copy of the sections each box touches (512 bytes a section, copied
  again only once it changed) and the results back, again only as a light moves (in a ship's frame, for a ship
  volume) or a block in its box changes, or copied from another light's fitted the same,
  and the shader reads one texel of the mask a pixel and then one texel for each light that may be shadowed there
  (none inside the light's clear box, which holds the places off the faces of the floor, walls and ceiling round it),
  two for a light whose volume holds glass (and for one standing in there up to
  six: shaded again where glass has tinted what it delivers, and read once more for its hue where its reach is summed
  and it gives the surface nothing), and one more for a light a ship may shadow; a box without glass reads no tint, a
  light's entry is looked up for its hue only in a frame holding a coloured volume and for its ship entry only in one
  holding ship entries (`VisibilityVolumes.entryBits`), and slabs, stairs, snow, doors and trapdoors cost the march a
  test against their boxes where a ray crosses one, and a light whose volume
  holds them two texels a place where its own cell reaches the other seven (three in a coloured volume) and five
  (nine) where it does not, there alone, its rectangle twice as tall, 8 bytes a cell (three times, 12, holding a
  lectern, an end portal frame's eye or a piston head, whose places keep their reads and read 2 more where the one such
  cell their own cell's mask names lies among their eight, 16 where it names many); the code reading them
  is in the pass only in a frame drawing such a volume (`ShaderContract.PARTIAL_DEFINE`), and that reading the shares
  by side only in one drawing a volume holding them (`ShaderContract.WRAPPING_DEFINE`), as it costs every shadowed
  pixel. The
  packs' block lights cost
  nothing while no pack lists a block or no backend draws; otherwise sections
  are read and lights placed within 0.3 ms a frame (a section being read, or sixteen lights being placed, may run
  past it), a section read again only as a block changes in one that holds listed blocks, a chunk arrives, or in
  turn, one a frame; at most 256 lights are kept of a section and 1,024 placed. The packs' item and entity lights
  cost nothing while no pack lists any or no backend draws; otherwise the entities within 64 blocks are looked at once
  a tick, at most 2,048, 128 are lit, each following its entity by a pose a frame, and only the nearest four cast
  shadows, as each that moves has its volume worked out again. Nothing
  scans anything every tick without a bound. A performance claim is measured in game, never assumed.
- **Dependencies point one way.** `api` <- `lights` <- `backend`, `compat` and `lightfiles` <- `render` <- the client
  (`LuminelClient` and the classes beside it at the root of `dev.luminel`, with `client/`, which use each other) <-
  `platform/`, and a version tree's classes keep the order of their packages; `Luminel`, the id and the log, every
  package uses. So `backend/` holds what every backend implements and the helpers they share, the backends sit in
  `render/`, and what a lower package needs from a higher one it is handed (a supplier, a predicate).
- **Versions.** New rendering code goes in the version tree; the shared tree uses nothing that changed names between
  Minecraft versions where a stable name exists (JOML, Brigadier, `Vec3`, `RenderTarget`).

## Code style

- Java 21, four-space indents, lines at most 120 columns.
- Every class has javadoc, and so does every member whose purpose is not obvious: plain English with British spelling
  saying what the thing is in the game and why, as briefly as that allows: one line where it suffices, rarely more
  than two sentences. No restating the code, no history, no rationale that belongs in docs/plan.md or the commit
  message. No comments narrating the next line.
- Names say what things are (`PointLight`, `LightKind`, `shorterStep`). A tunable number is a named constant with its
  meaning and unit.
- Methods nest loops and ifs at most two deep; no multi-statement lambdas inside calls.

## Workflow

- **Commits** are atomic, one change each, with Conventional Commits subjects (`feat(render): ...`, `chore(build):
  ...`, `docs(readme): ...`). The body says what changed and why. Every message ends with these two lines exactly:

  ```
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01JgEJTmmCYapo1SNQ6zQXxi
  ```

- **Review before every commit** with the review-changes skill (`.claude/skills/review-changes/SKILL.md`; agents
  without skills follow that file as a checklist), and fix what it finds first.
- **Push** to `origin main` after each commit, once `./gradlew build` and `node tools/audit.mjs` pass locally (and
  `node tools/boot.mjs` where entry points, metadata or loading changed): CI no longer runs on pushes. Start CI only
  when the owner asks; a red CI build is fixed before anything else lands.
- **Verify in game** what the build cannot show: how light falls, its colour on grey and white surfaces, what it does at
  a wall, and the frame cost at 0, 16, 64 and 256 lights. Say plainly what was not verified.
