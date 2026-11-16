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
  it has rested, a light taking its blocks over gradually from the frame the light without them is shown), whether each
  light is drawn and at what fade (the frame's own, worked out by the game's timer before the frame's lights are
  chosen, as a mod's renderer asks), the moment after the lights as mods are told of it (in the order handed over,
  one that throws dropped), leases, ranking (the best found without ranking them all, as a full sort ranks them),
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
  uniform blocks every renderer writes, the grid of blocks that stop light (its addressing, rows read at once, window,
  reading budget, slots reused as the camera moves, bits flipped, chunks arriving and leaving, each slot noting when it
  last changed), the lights' visibility volumes (a wall's shadow, a pillar's as wide as it hides, a lamp's own block and
  a strip on a wall hiding nothing, a light near a solid face shining from beyond it, the clear box, every share the
  same whether rays missing the box of solid blocks are marched or not), how they are kept (entries, the frame's budget,
  worked out again only as a light moves or a block in its box changes, kept a while once not drawn) and where they lie
  in their texture (shelves, reuse, growth), where a backend whose shadows count a light's own block draws a strip from
  (`ClearOfBlocks`: half a block behind in the open or run into a corner, just short of a wall behind it, just before a
  face it lies on, nowhere when set into a block), and the pass's times, written with a full stop whatever the system's
  language, and the shader-pack contract: the texture's packing read back as the include reads it (the header, the
  lights to the bit, a spot light's cones, the caps of 256 lights and 32 a tile, every light reaching a position, a
  spot light's within its cone, found in its tile), the backend that writes it, and the include against the renderer's
  maths and the packing's layout, and the packs' block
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
  library's version, compiled for Java 17 against JOML; `./gradlew :luminel-api:publishToMavenLocal` puts it, with its
  sources and javadoc jars, in the local Maven repository for other mods to compile against. Its `checkApiDump`, part of
  the build, fails when the API's public and protected signatures, read from its classes by the toolchain's javap
  (a sealed class's permitted subclasses and deprecations among them), differ from `luminel-api/api/luminel-api.api`,
  which `./gradlew :luminel-api:apiDump` writes afresh, when they differ from the dump at git's HEAD under its version,
  hold a compile-time constant, or the dump is missing. Its
  `checkApiSources`, part of the build, refuses Minecraft, loader and Stonecutter names in the API's sources, and its
  unit tests (`luminel-api/src/test`, JUnit) check the lights and the status as values, the API before and as Luminel
  starts, a group given lights both by `add` and by `set` logged once for its mod, its version against the library's,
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
  `./gradlew :luminel-api-testkit:publishToMavenLocal` puts it beside the API. It is not the API: the dump does not
  hold it.
- `luminel-packs/` builds Luminel for Shader Packs (`luminel_packs`), the optional jar beside Luminel that writes a
  patched copy of each shader pack it knows on the player's machine (docs/shader-packs.md), one jar per loader,
  `luminel-packs-<version>+neoforge.jar` and `+fabric.jar` in `build/libs`, at its own version
  (`luminel-packs/gradle.properties`). It touches no class of Minecraft's, so one jar serves every node of its loader:
  `src/main` is the patcher, `src/neoforge` and `src/fabric` the entry points, each compiled against only its loader's
  oldest API Luminel runs on (FML 4, Fabric Loader 0.16.14), and the build copies Luminel's own `luminel.glsl` into
  the jar. Its unit tests (`luminel-packs/src/test`, JUnit) check the patch files' reading and edits, the copies
  (written beside the zip, the zip untouched, an up-to-date copy kept, a changed patch or include rewriting it,
  another release, a missing anchor, a crafted zip, a folder in the way and a copy that cannot be read each refused
  with a line in the log, the other packs still copied) and the shipped patches, which they also apply to the pinned
  releases' zips once `node tools/renderers.mjs --fetch photon makeup` has put them in `build/renderers` (skipped
  otherwise, and failed under `-Pluminel.packs.fetched`, which CI passes once it has fetched them, so a pin moved
  without a patch fails).
- `node tools/audit.mjs` audits the jars in `build/libs`: one for every node, each with only its own loader's metadata
  and classes, that metadata pinning its node's Minecraft versions (and Fabric's marking the library client-only) and
  naming a mixin config the jar holds, with every mixin it lists, nothing of Blockpilot's or Veil's, and the API's
  classes as `luminel-api`'s jar has them: the same classes with the same access, supertypes and public and protected
  members (their bytes differ, as each node compiles them for its own Java); and Luminel for Shader Packs' two jars,
  each with only its own loader's metadata and half, pinning the Minecraft versions its properties name, none of
  Luminel's classes and no shader but Luminel's include.
- `node tools/include.mjs [--check]` writes the shader-pack include, `luminel.glsl` (docs/shader-packs.md), from the
  renderer's lighting maths: `lighting.glsl` marks the parts packs share (`// <shared with luminel.glsl>`), and it
  copies them into the jar's include (`assets/luminel/shaderpack/luminel.glsl`) and its copies in `docs/` and the test
  pack. Change the maths in `lighting.glsl` and run it; the build's unit test fails while they differ.
- `node tools/boot.mjs [node...]` boots each built jar on a real dedicated server of its loader, as players install
  it, beside Luminel for Shader Packs' jar for that loader: the server must start and stop cleanly and never start
  either's client half. Servers are kept in `build/boot/`.
- `./gradlew :luminel:<node>:runClient` starts a dev client of that node, its world and logs in
  `luminel/versions/<node>/run`; `-Pluminel.blockpilot=1.3.1` adds Blockpilot (github.com/sparten11740/mc-blockpilot),
  the client mod that drives the game for screenshots and checks, at the release `blockpilot_release` in
  `luminel/gradle.properties` pins for the play tests, whose launcher is then
  `luminel/versions/<node>/run/blockpilot/blockpilot` (`cmd luminel light red 8` runs the command as the player). The
  active node, the one the sources are checked in for, is `1.21.11-neoforge`; switch it with the "Set active project
  to ..." tasks and switch back before committing. To see Veil's lights on a 1.21.1 node, put Veil's jar from Modrinth
  (its SHA-1 checked against Modrinth's API) in that node's `run/mods`, or play with `--mods veil`; `/luminel backend
  veil|depth|auto` then holds the pick to one backend or lets it go.
- CI (`.github/workflows/build.yml`) runs only when the owner asks for it (`workflow_dispatch`: `gh workflow run
  build.yml`), never on a push or pull request, as this private repository's Actions minutes are limited. It builds
  every node with Luminel for Shader Packs (fetching the pinned Photon and MakeUp first, for its tests), audits the jars
  and boots each on its server, one job per node.
- Gradle's toolchains fetch the JDKs; the daemon runs on 25 (`gradle/gradle-daemon-jvm.properties`). The code compiles
  for 21 on 1.21.x and 25 on 26.x, so shared code keeps to Java 21, and `dev.luminel.api` to Java 17.

## Testing in the dev client

- `node tools/playtest.mjs [--node <node> | --nodes all] [--smoke] [--keep] [--backend <id>] [--renderer <setup>]
  [--shots <folder>] [check...]` plays a node's dev client through Blockpilot and says what held; `--list` names the
  checks, `--smoke` plays only the smoke checks, naming checks plays those. With no client of the node running it
  starts one with Blockpilot's release (`runClient -Pluminel.blockpilot=1.3.1`, or `--blockpilot-jar <jar>` for one
  built locally) and quits it at the end unless `--keep`. It plays in a fresh flat world, `luminel-test`, kept to be
  looked at when a check fails. It exits 0 when every check held or was skipped, 1 when one failed and 2 when the game
  could not be reached. One dev client at a time on a machine: the GPU is shared.
- The checks of light read the picture on a white concrete pad at midnight, the daylight cycle off, from a camera ten
  blocks over its centre looking straight down, so no sky is in it: Blockpilot's `pixels name=@x,y,z r=0.3` gives a
  spot's mean colour, and a light's tint there is its channel over the mean of the other two (redness r - (g+b)/2).
  Each change waits 20 ticks before the picture is read, at least ten frames, as a light fades over three ticks and the
  renderer's uniforms go through a three-deep ring. A light hangs 1.5 blocks over the pad with a reach of 3.
- The smoke checks, on every node: `loads` (the log says `Luminel started` and `luminel:status` answers), `in-world`
  (a fresh world is joined) and `lights`: a red light raises the redness of the spot under it by at least 40, moves a
  spot five blocks off by less than 5, and once removed leaves its spot within 5 of where it was; then a blue light
  likewise. Where `luminel:status` says no backend is available (`available=none`) under a renderer or shader pack,
  `lights` expects `drawing=false` and nothing drawn and reports `skipped: no backend draws here`, and the play tests
  are skipped too; in a plain run every tree's renderer draws, so there they fail. `packs`, a smoke check too, plays
  only under a shader pack (skipped without one): by default the status says `drawing=false` and `available=none` and a
  red light leaves its spot within 5, and after `luminel:shaderpacks draw` the same light raises it by at least 40;
  under a pack declaring Luminel's contract the pack draws the lights itself, so by default and after `draw` alike the
  status names the backend `shaderpack`, drawing, and the red light raises its spot by at least 40. `contract`, a smoke
  check too, plays only under a pack declaring the contract (skipped otherwise): the backend `shaderpack` draws, and a
  red light raises its spot by at least 40 and moves a spot five blocks off by less than 5. Every other check starts
  with `luminel:shaderpacks draw`, so under a pack that does not declare the contract it reads the lights over the
  pack's picture; under one that does, the checks of how Luminel's own renderer shapes light (`segment`, `overlap`,
  `strength`, `surface`, `end`, `cove`, `corner`, `grey-wall`, `dim-room`) are skipped, as the pack shades the lights
  in its own lighting, fog and bloom. `quiet`, a smoke check too, played last: the log holds no line of Veil's against
  a shader of Luminel's (one it could not write out again, compile or find a uniform of) nor Luminel's own of a
  uniform block Veil would warn of; `--mods sable` brings Veil, so a change to the 1.21.1 shaders is played with it.
- The play tests: `moves` (a light moved from three blocks west of the centre to three east tints the spot under it
  there, the western one back as it was), `fades` (sampled a tick apart once removed, the spot shows part of its tint on
  the way and none by the sixth tick), `smooth` (a red light over the pad set blue is handed to the backend red until
  the tick's keyframe, then each frame part-way by its partial tick, then blue, and set back red likewise; it goes
  from red to blue and back, at most six times, until a frame strictly between is seen, each round's changes a tick
  later than the last's, up to two, as at fewer frames than ticks the game runs its ticks in a batch before each frame
  and only a change on the batch's last tick shows part-way (at a cap of ten frames a second the first round showed
  none, the second two); set back red with `luminel:smooth off`, every frame from the change on is handed red; the pad
  turns red, blue and red again; read frame by frame through `luminel:watch`, as Blockpilot's `pixels` reads only the
  last frame before a tick), `segment` (a segment six blocks long tints the pad under both ends and its
  middle, which a point at its middle with its reach could not, and not three blocks past its end or four beside it),
  `spot` (a red light of reach 6 hung three blocks over the pad: as a point it tints the pad 2.5 blocks east of the
  spot under it by at least 20; as a spot aimed straight down in a cone of 10 and 20 degrees it tints the spot under
  it by at least 40 and leaves the one beside it, within its reach but outside its cone, within 5; aimed sideways it
  leaves the spot under it within 5 too; under a pack drawing the lights whose bloom carries a pool past its edge
  (the test pack's) the spot beside may keep a quarter of what the point gave it, the pool's bloom (+18 of +109, and
  +109 drawn without the cone); skipped where the backend drawing draws lights but no spot lights, as the
  status's `kinds` say, so it fails under `--backend none` and without the cone; under `--backend veil` it fails on
  its control alone, the point beside +14 (ours +24), as Veil's light runs dimmer past half its reach, the spot under
  +89 with Veil 4.4's own spot lights and +77 with 4.3's area lights, 0 beside and aimed sideways),
  `cap` (a grid of 44 more lights than the backend takes, round the player, beside a red light over the pad: the
  backend is handed its cap, the red light still tints its spot, and once cleared none are handed), `sight` (as many
  lights hung over the camera, out of its sight as it looks down at the pad, each ranking above a red light over the
  pad by what it adds: the red light, in sight, still tints its spot, where a backend not handed the frustum the game
  culled by would drop it) and `overlap` (three warm lights hung together light the spot under them more than one
  alone, yet leave every channel at most 250: overlapping lights share the headroom up to white rather than clip, so it
  fails where a renderer still adds).
- `glow`, a play test too: a mod's own glow, a red translucent square on the pad drawn from the moment the API
  announces (`LuminelApi.afterLights`) as strongly as a red light over it is not shown, read a tick apart as the light
  fades in, never reads more than 6 redder than the redder of the glow alone and the light alone (+89 and +89 on
  1.21.11, crossing 89 83 83 89); drawn under the light instead (`luminel:glow under`), as a mod's renderer would
  without the moment, it flashed to 108, which the check prints beside it and does not judge. Skipped where the
  status says the moment is not announced (`after_lights` false: Veil, a shader pack drawing the lights, no backend).
- `fog` and `bloom`, play tests under a pack declaring the contract (skipped otherwise), played with the test pack
  (`--renderer iris:luminel-test`) and the patched packs (`iris:photon+luminel`, `iris:makeup+luminel`): the same red
  pool, seen from 99% of the render distance over the pad (190 blocks at 12 chunks), where every pack's distance fog
  has closed in, keeps at most half the tint it shows from ten; and the pad three blocks east of the red light's spot,
  past its reach, reddens by at least 8 as the pack's bloom spills the pool's light onto it, skipped under a pack
  whose bloom `tools/renderers.mjs` says never carries a pool past its edge (Photon's is faint, MakeUp's takes only
  what is nearly white). Both fail with the lights drawn over the pack's picture instead (`--backend depth`), which
  neither fog nor bloom touches.
- `debug`, a play test too: with more lights than the backend takes in sight under the camera and a nearly black light
  half a block under the camera itself, adding least of all, `/luminel lights luminel-test` lists that light first,
  not drawn and ranked below the backend's cap, `/luminel owners` counts the script's lights placed and as many drawn as
  the cap, and `/luminel debug on` and `off` answer. It reads the client commands' answers from the client's log
  (`[CHAT]` lines), as Blockpilot's message log hears only what the server sends. With `--shots` it keeps the overlay
  over that grid and over a red point, a green strip facing up and a yellow spot aimed down.
- `room`, a play test too: a red light and a blue, side by side in a closed room of grey concrete with a white floor,
  shut off from the sky, each tint the floor under it in its own colour, and a spot between them past both reaches
  not at all.
- `strength`, a play test too: a red light over the white pad raises its red by at least 85% of what the same light
  raises over the white floor of the `room` check's closed room, which the night leaves near black, so that screening
  takes almost nothing there and the floor keeps the light's own colour, as the renderer grows each light by the share
  of the headroom the surface had filled.
- `surface`, a play test too: at midnight a red light over a patch of lime wool raises its redness by at most 70% of
  what the same light raises over the white pad between them, and one over a patch of black concrete raises its red by
  at most 35% of the pad's, as the renderer multiplies each light by the surface's own colour, the game's own light on
  it taken out first; were each light to keep its own colour on every surface, the lime would redden at least as much
  as the pad and the black concrete's red rise as much.
- `walls`, a play test too: a red light of reach 6 hung over the pad's centre, half a block west of where a grey
  concrete wall one block thick and three high will stand, tints spots 2.5 blocks west and east of it (the western by
  at least 40, the eastern, which reads dimmer for no fault of the light's, by at least 20); with the wall standing,
  the western spot still rises by at least 40 and the eastern by less than 5; with `luminel:shadows off`, the eastern
  rises by at least 20 again. Skipped where `luminel:status` says `shadows=false`, as under a backend drawing none (a
  pack drawing the lights itself, or `--backend none`).
- `mounted`, a play test too: a strip lying on that wall's face itself, facing out, tints the pad at the wall's foot,
  and a light set inside a lamp block of white concrete on the pad tints the pad beside the lamp, each by at least 40,
  where shadows that counted the light's own block, as Veil's own march does, leave both dark. Skipped likewise. Under
  `--backend veil` both play with Veil's occlusion: `walls` reads west +103 and east +38 without the wall and east 0
  with it (ours +71, +33, 0), `mounted` +43 under the strip and +148 beside the lamp (ours +87, +79), where Veil's
  occlusion as it comes read +0 and +0.
- `end` and `cove`, play tests too, with that wall standing, of white concrete, which takes a light whole, and the
  camera four blocks west of it looking at its face: a red strip lying on the pad, facing up, run four blocks west to
  end at the wall's face, raises the redness of the wall 1.1 blocks over its end by at least 40, where a strip shaded
  from its nearest point, the end, only grazes the wall (+0); and a red strip at 0.4 intensity lying on the pad along
  the wall's foot, half a block from it, raises the wall's redness 0.15 blocks over the pad by at least 5 more than 0.6
  blocks over it, and that by at least 40, as a cove light is brightest by its strip, where a strip lit from half a
  block over itself lit the wall brightest half a block up (+67 against +79).
- `housing`, a play test too: a red strip of reach 6 lying on the pad, 1/128 of a block over it, under a row of white
  carpet, leaves the carpet's top within 5 of what it was and tints the bare pad a block beside it by at least 40 (+0
  and +85; the carpet +165 with the lift given to every surface turned the strip's way).
- `corner`, a play test too, with that wall standing, of white concrete: a red strip at 0.4 intensity flush in a
  corner (1/32 of a block off both surfaces), facing diagonally out of it as an LED strip there does, raises the
  redness of each surface beside it 0.1 blocks from the edge by at least 40, and by at least 5 more than 0.3 blocks
  from it, and that by at least 5 more than 0.9 blocks from it (+83, +70, +30), in three corners, each seen along the
  strip's facing from 2.5 blocks off each surface: the wall's foot, the edge under a ceiling laid over the wall's top,
  and the corner with a second wall met at its northern end. Lifted along its facing, such a strip lit both surfaces
  brightest a quarter of a block out, the edge dimmer between two bands (+70, +84, +31).
- `grey-wall`, a play test too, with that wall standing of grey concrete: a red strip of reach 12 lying on the wall's
  face itself, 1.5 blocks over the pad, facing out of it, with light blocks of level 12 in the cells it lies in, the
  game's light a strip block gives off at full glow, raises the wall's redness 0.35 blocks over the strip by at least
  90, as near its source a light shows on a surface nearly as on white; light only multiplied by the wall's own colour,
  which the strip's own game light lets the renderer know, raised it by 43.
- `stand-in`, a play test too: a light-blue strip (60C8FF, reach 12, facing up) lying on the pad with light blocks of
  level 12 in the five cells it lies in leaves the pad one block beside it pale (blueness, its blue over the mean of its
  red and green, +21 to +24 over the game's light alone, red 192 to 198); told to stand in (`standin=on`) it stands in
  for all five blocks by `luminel:lights`, the pad reads blue (blueness at least 50; +74 to +84 played) and its red
  falls at least 30 under what the game's light alone showed (106 against 168 to 177); five changes of its colour
  leave `worked_out` as it was; and told to stand in no longer, the pad is back within 5. Skipped where the backend
  drawing has no light stand in (`stand_ins` false).
- `stand-in-warm`, a play test too: that strip in warm white (FFE2B0), standing in, leaves the pad beside it with its
  red over its blue by at least as much as the game's light alone showed (+24 against +15) and its red no more than 5
  under it, where the strip's own hue screened over the moonlit pad read cooler (-2 against +16). Skipped as
  `stand-in` is.
- `stand-in-fade`, a play test too: that strip, standing in, removed: `luminel:watch` sees it handed to the backend
  standing in for its blocks (`stands_in`) on every frame of its fade, and the pad beside it, sampled a tick apart,
  turns from its red standing in back to the red of the game's light alone, a sample part of the way (15 to 85%), none
  more than 5 redder than that light and all within 5 of it from the sixth tick, where letting the blocks go at once
  put their warm light back at once under the fading blue, redder than either. Skipped as `stand-in` is.
- `stand-in-facing`, a play test too: a pink strip (FF3AA0, reach 12) half a block before the white wall's face,
  facing away from it, standing in for light blocks of level 12 in its cells: spots on the wall in four rows, read face
  on and askew, each show red and blue over green by at least 0.3 of their brightest channel, neighbours in a row
  within 8 in every channel (0.5 and 3 played), where pixels the strip's facing let go kept the warm game light in
  streaks (0.11, and 29 askew). Skipped as `stand-in` is.
- `dim-room`, a play test too: in the `room` check's closed room, a red strip (FF0000, reach 6) hung two blocks over
  blackstone laid in the floor, facing down, standing in for light blocks in its cells of level 0, 2, 4 and 6 in turn,
  at the default brightness and at Moody (`option gamma`): at every level the blackstone's texels, 64 of a block read
  one by one, show between 85% and 115% of the contrast (their deviation over their mean) they show by the game's
  light alone at level 6 and the default brightness (0.32 to 0.39 against 0.37, where a light kept its own colour on
  every surface of a dim room and they read 0.02 to 0.15), and read no more than 2 brighter at a lower level than at
  the next (11 to 13.6 of 255, at most 1.1 brighter, where the blackstone's hue comes to count at level 6; they read
  47 at level 0 and 21 to 33 at level 6 before); and the white floor two blocks south reddens by at least 40 with no
  more green than the game's light alone showed. Skipped where a pack shades the lights itself.
- `own-glow`, a play test too: a glowstone on the pad and a sea lantern hung two blocks over it to one side, each with
  a light-blue light (60C8FF, reach 15) standing in for it at its middle, keep their tops within 5 in every channel of
  the game's light alone, where their own light and each other's recoloured and lit their glow (76 and 94 played),
  while the pad beside each turns at least 30 bluer (+71 to +102). Skipped as `stand-in` is.
- `block-lights`, a play test too: a soul lantern on the pad's centre has no light placed for it while no pack lists
  it; with the built-in pack on (`luminel:packs on coloured_vanilla_lights`) one light is placed and the pad 1.5
  blocks east reads its blue over its red at least 30 higher (-7 to 92 played); a pack the check writes into
  `run/resourcepacks`, outranking it, raises that spot's redness by at least 20, and once its file is changed and
  the resources loaded again (`luminel:packs reload`) reads blue; a mistake in that file is logged with the pack and
  line 6; and with both packs off no light is placed and the pad is within 5 of where it began. `--shots` keeps a
  night scene of fourteen of vanilla's glowing blocks with the pack off and on.
- `entity-lights`, a play test too: the player standing on the pad's centre with a soul torch in hand has no light
  placed while no pack lists it; with the built-in pack on one light is placed and the pad 1.2 blocks east reads its
  blue over its red at least 30 higher; with a pack the check writes, listing a stick blue and an armour stand red,
  both of reach 5, the stick in either hand raises that spot's blueness by at least 40 and leaves one 5.5 blocks
  east within 5; put away, its light goes; an armour stand summoned on the centre raises the spot's redness by at
  least 40, and moved seven blocks east (`tp`) lights the spot beside it there and leaves the first within 5; a
  stick dropped on the centre raises the spot's blueness by at least 40; and with the packs off no light is placed
  and the pad is within 5 of where it began. `--shots` keeps a night scene, the pack off and on: the player with a
  torch, a blaze, a magma cube, a burning zombie, an allay, a glow squid in a pool and three dropped items; and the
  same with the pack on as the player sees it, torch in hand.
- `level-change`, a play test too: the player holding a soul torch on the pad with the built-in pack on turns the pad
  1.2 blocks east bluer by at least 30; taken to the nether's roof and back (`execute in ... run tp`), one light is
  placed for the torch again and the spot is as blue again. It held before the level fixes too: no frame is drawn in
  the new level before its first tick here, the case `LevelChangeTest` plays.
- `ship-light`, a play test with Sable (`--mods sable`; skipped where `luminel:status` says `sable=false`): a deck of
  white concrete five blocks square, laid on the pad four blocks west of its centre, is assembled into a ship
  (`sable assemble area`), which rests on the pad; a red light at the place in the ship's plot 1.5 blocks over the
  deck's middle (`sable:plot`) tints the deck under it by at least 40 and the pad eight blocks east not at all, and once
  the ship is moved eight blocks east (`sable teleport`), the deck there by at least 40 and the pad where it was not at
  all. Without the placement of lights aboard, the light lies 20 million blocks out and nothing is drawn (+0).
- `ship-cabin`, a play test with Sable where shadows are drawn: a closed cabin of grey concrete, three blocks high
  inside, round a deck five blocks square (white in the middle) is assembled into a ship; a red light of reach 8 at the
  place in its plot in the middle of the cabin tints the floor, read from a camera inside it, by at least 40, and moves
  the pad 2.5 blocks beyond the cabin's east wall, within its reach, by less than 5; again once the ship is turned 45
  degrees (`sable teleport` with a yaw), the floor and the camera found where the ship shows them now (`sable:world`);
  and again given in a pose of the ship in its plot's coordinates (`luminel:pose ship`), as a mod's own pose may be,
  tinting the floor within a tenth of the light given in the plot (+196 both; +77 while such a light was not known to
  be aboard, lit as one in the open world round the ship).
- `ship-roof`, a play test with Sable where shadows are drawn: a table of grey concrete five blocks square on legs
  two high is assembled into a ship; a red light of reach 16 in the world two blocks over its top moves the pad under
  it by less than 5 and tints the pad 7.5 blocks east of it, past the table's shadow, by at least 20, both read from a
  camera looking under the table; once the table is moved four blocks west, the light still, the pad under the light
  rises by at least 40. Both ship checks fail under `--ship-shadows off` (the pad outside the cabin +17, under the
  table +146), and `ship-roof` with a ship volume not worked out again as the ship moves (+17 once the table has gone).
- `contraption`, a play test with Create (`--mods create`; skipped without it): a creative motor under a mechanical
  bearing turns an arm of slime blocks with smooth quartz at its end, which `luminel:contraption lamps` has made a
  lamp, lit as the guide has mods light theirs (from Create's movement behaviour for the block, ticked on the client,
  a leased group following a pose built from the contraption's transform; a red light 1.5 blocks over the block). The
  motor taken away, the arm rests: its end, found by `luminel:contraption world`, rises by at least 40 once the lamps
  are lit, and once the arm has turned on, its end there by at least 40 and the place it left by less than 5.
- `timer`, a play test too: with a grid of reach-8 lights round the player seen from 48 blocks over them, as
  docs/plan.md 5 measures the cost, the pass's average time in `luminel:status` reads one light above -0.05 ms and 64
  lights at least 0.2 ms more; skipped where the pass goes untimed. One light's quad takes about 0.05 ms, within the
  timer's error of nothing, which is why the bar for it sits a little below zero; a timer that does not settle the GPU
  first reads it far lower.
- `--backend none` holds the backend's pick to none for the run (`luminel:backend none`): the negative control, under
  which the checks of light fail wherever a renderer could draw. Under the test pack `--backend depth` is the inside
  checks' control: the lights drawn over the pack's finished picture, as before the contract, fail `contract`, `fog`
  and `bloom`. `--ship-shadows off` holds the shadows of Sable's ships off for the run (`luminel:shipshadows off`): the
  ship checks' control.
- `--renderer <setup>` plays under a renderer or shader pack as players run them: `sodium`, `embeddium` (1.21.1
  NeoForge), or `iris:<pack>` with `complementary`, `bsl`, `photon`, `sildurs` or `makeup`, or `luminel-test`, the
  test pack kept in `testpacks/luminel-test` (CC0): vanilla-like lighting with Luminel's lights on its block-light
  line, a distance fog and a bloom, declaring the contract; Iris bringing the Sodium build it requires.
  `iris:photon+luminel` and `iris:makeup+luminel` bring the pinned pack with Luminel for Shader Packs' jar for the
  node's loader from `build/libs` (`./gradlew :luminel-packs:assemble` first), select the copy the jar writes beside
  the pack as the client starts (`photon_v1.4 + Luminel`), and give Photon's copy the options under which Iris runs it
  on macOS (`SHADOW`, `CLOUD_SHADOWS`, `SHADOW_COLOR` and `SH_SKYLIGHT` off: its sky-light compute pass needs compute
  shaders, and its deferred lighting more samplers than macOS allows, unless shadows are off); the copy and its
  options file are taken out with the rest. `--mods <mod,...>` brings other mods the same way, beside any renderer or
  none: `sable`, Sable 2.0.6 on 1.21.1 NeoForge, which carries its own Veil 4.3.2; `create`, Create 6.0.10 on 1.21.1
  NeoForge, for the `contraption` check; `veil`, Veil 4.4.2 alone on 1.21.1, whose own spot lights draw Luminel's,
  never beside `sable`. A run refuses a jar already in `run/mods` of a mod it brings or one that mod carries (a Veil of
  the node's own beside `sable` or `veil`). A client kept running (`--keep`) is played on again only by a run bringing
  just what it was started with.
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
  and `stand-in-warm`, the wall behind the strip of `stand-in-facing` face on and askew, and under a pack declaring
  the contract the pad under the red light from ten blocks and from the fog check's far height.
  `docs/checks.md` records the renderers and packs played on each node, with what the screenshots showed.
- Luminel's commands for Blockpilot, `help luminel:` in game: `luminel:status` (`backend`, `drawing`, `kinds`, the kinds
  of light it draws, `available`, the backend that would draw were the pick not held, `held`, `max`, the most drawn at
  once, the backend's cap or the player's `maxLights` where lower, `lights` placed by every owner, `test` placed by
  the script, `drawn` handed to the backend last frame, `choose_ms` and `choose_most_ms`, what choosing each frame's
  lights cost the processor on average and at most over 240 frames, `pass`, the backend's report of
  its cost, `iris`, `shader_pack`, `under_packs`, `draw` or `skip`, `shadows`, whether solid blocks stop light,
  `stand_ins`, whether lights told to stand in for their blocks' game light do, `after_lights`, whether mods are
  told once each frame's light is on the picture, `standing_in`, how many such lights
  stand in for how many blocks, how many are out of range (none of their blocks in the grid of the game's light round
  the camera, in a loaded chunk and among the nearest 256 stood in for) and how many stand in for none, `worked_out`,
  how often the game's light without a cluster of such blocks has been worked out, `sable`, whether Sable's ships are
  read, `ships`, how many the last frame saw near the camera, `ship_grids`, how many ships'
  grids are kept, `ship_blocks`, the blocks that stop light they hold, and `ship_shadows`, whether the blocks of ships
  stop light); `luminel:light add|move <name> <x,y,z> [<x,y,z>] [colour=] [reach=] [intensity=] [facing=] [aim=]
  [cone=] [standin=on|off]`, a point, a segment or, given an aim or a cone (`cone=inner,outer` in degrees), a spot by a
  name the script chooses, standing in for the game light of the blocks it lies in if told to (`move` keeps what it is
  not given), `luminel:light remove <name>` and `luminel:light clear`;
  `luminel:lights`, a row for each, with `stands_in_for`, how many blocks a light told to stand in stands in for, and
  `in_range`, whether it is within range of standing in;
  `luminel:grid <count> [spacing] [reach]` round the player, up to 16,384; and `luminel:backend
  auto|none|<id>`, holding the pick from the next frame; and `luminel:shaderpacks draw|skip`, drawing the lights under a
  shader pack or standing every backend down under one, as the player's setting does; and `luminel:shadows on|off`, as
  the player's setting `shadows` does; and `luminel:shipshadows on|off`, letting the blocks of Sable's ships stop light
  or holding ships' shadows off; `luminel:smooth on|off`, easing the script's lights between ticks or drawing each as
  set; `luminel:pose ship <x,y,z>|none`, having the script's lights follow, from the next frame, the pose of the Sable
  ship whose plot holds that place, in its plot's coordinates, as a mod's own pose may, or no pose (`ShipPose`);
  `luminel:contraption lamps on|off`, making smooth quartz a lamp on Create's contraptions assembled from then on, lit
  or put out, and `luminel:contraption world <x,y,z> <local x,y,z>`, where Create puts a place given in the
  coordinates of the contraption nearest the first; and
  `luminel:glow over|under <x,y,z> [light=<name>]` and `luminel:glow off`, drawing a red translucent square there
  as a mod draws its own glow, over Luminel's light from the announced moment or under it, just before the backend
  draws, giving way to the script's light named; and
  `luminel:watch start <x,y,z>` and `luminel:watch stop`, the second answering a row for each frame between
  them with the colour, intensity and fade the light at that place was handed to the backend with, how many blocks it
  was handed standing in for (`stands_in`), and the client tick and partial tick of the frame
  (`LuminelClient.watchFrames`); and `luminel:packs on|off <pack>`, turning the resource packs whose id holds that
  on or off as the resource pack screen does, and `luminel:packs reload`, loading the game's resources again as F3+T
  does. The status also says `block_lights` (the blocks and tags packs list, the blocks found round the camera, the
  lights placed for them and what a frame spent on it), `entity_lights` (the items, entities and tags listed, the
  entities looked at, those found lit, the lights placed and what a frame spent on it) and `block_lights_read`, how
  often the packs were read; `luminel:entityshadows <n>` has that many of the nearest item and entity lights cast
  shadows, for measuring what they cost. They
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
  docs/plan.md section 3 says: `LuminelApi` gives owners, owners groups, groups handles; `PointLight`, `SegmentLight`
  and `SpotLight` are the lights; `PoseSource` is the one interface consumers implement;
  `LitFrame` is the frame a mod is handed once the lights are on the picture (`LuminelApi.afterLights`), to draw its
  own glow over them; `LightEngine` is Luminel's
  side, behind every call, and `PendingLights` keeps the calls made before Luminel starts. `lights/` is the engine
  behind it: `LightRegistry` holds the owners' groups with their lights, priorities, poses and leases, each light a
  `PlacedLight` by its handle, `InPlay` the lights each frame looks at (each owner's list of its lights, each group's
  lights in play, and past `LightRegistry.MOST_LIGHTS_PER_OWNER` an owner's nearest the camera, chosen again by
  quickselect once the camera has moved four blocks or its count changed, at most every half second and at least
  every two, the rest set aside, neither placed nor looked at), and `Selection` chooses each frame's lights (culled by
  distance, ranked those in `Sight`
  first, by the frustum the game culled the level by, asked of the lights in reach alone, then by priority then
  contribution, the backend's maximum taken from a heap by `Ranking`, faded in and out over three ticks, only of the
  kinds the backend draws, a drawn light of another kind dropped at once); a tick keyframes only the lights easing and
  runs down only the groups leased; `RecentCost` what a frame's work cost of late, round a ring of frames, for the
  status (the choice's, and the grids', the volumes' and the pass's as the renderer reports them); `MovedLight` a light
  read at another place, as a light aboard a ship at its place in the plot; `LightKind` turns each kind of light into
  the stretch backends draw, with a spot light's cone;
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
  frame (in the version's order of preference, the player's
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
  `drawUnderShaderPacks`, false by default; `shadows`, true by default; `maxLights`, `auto` by default, the backend's
  own cap, or fewer lights drawn at once; a key it does not know passed over);
  `render/DepthLights` our renderer, the backend `depth`, the same on every version: it keeps what the pass reads
  (the grids below, the volumes, the tiles, their textures), is told of chunks, blocks and light, runs each frame's
  sequence and frees it all when another backend takes over, through `render/DepthGpu`, the GPU calls each tree's
  `DepthLightRenderer` makes for it (an RGBA8 texture made and written, a uniform block written, the scene copied,
  the pass drawn, and `PassClock`, which times it); `render/ShaderContract` names the uniform blocks, samplers and
  defines the shader and the trees share; `render/LightBlocks`
  the uniform blocks as written for the shader, `render/GameLightGrid` the
  game's own light round the camera, its block light and sky light a byte a block in the same window of sections as
  the occlusion grid, each section a rectangle of an RGBA8 texture uploaded as its bytes change, from which the shader
  takes the game's light out of each lit surface's colour, and `render/LevelGameLight`, which keeps it for the level
  the player is in (made as our renderer first draws lights, kept half a minute after, read from the light engine's
  stored nibbles within a quarter of a millisecond a frame, told of chunks and of each section whose light the game
  changes), `render/GameLight` the game's block and sky light where each light hangs, packed as the texel of the game's
  lightmap, which the shader takes surfaces beyond the grid, and those lit by a light aboard a ship, to lie in,
  `render/StandIns` the game's light without the blocks lights stand in for, a second `GameLightGrid` kept by
  `LevelGameLight` while our renderer draws and a placed light lies in a block, copied from the first's sections once
  read and from the light engine only where they are not: of the registry's blocks those giving
  off light, the nearest 256 to the camera, gathered into clusters whose light may meet (`render/Clusters`), the light
  without each worked out by `render/LightWithout` as the light engine would on their removal (flooded from them by
  the engine's rule, each block the engine holds brighter kept, the rest lit again from those round them), in steps of
  at most a millisecond a frame over arrays kept from one cluster to the next, the last finished light shown
  meanwhile, again when its blocks change, and when the game's light changes within 15 blocks of them or a chunk
  arrives there but then at most twice a second,
  and how far a light has taken its blocks over (`takenOver`: over 150 ms from the frame the grid first shows the light
  without them, the sections it changed read again), which `Frame.standInShare` times the light's fade;
  `lights/BlockCells` packs the blocks the registry and it hand each other;
  `render/LightVolume` the part of the screen a light reaches, worked out as view-space slopes without the projection,
  a spot light's held by its cone where that is smaller than its reach,
  `render/TiledLights` the frame's lights laid out for the one quad they are drawn with (those reaching round the
  camera first, the others listed tile by tile of the view, 32 by 18 tiles, in a texture a pixel looks its tile up
  in), `render/SectionSlots` what every grid of sections shares (a slot a section, of bytes, read or waiting, its
  changes counted, read within a budget a frame in its layout's order, then one section again a frame as a safety net,
  and the section constants), `render/SectionWindow` the layout of the window of 8 by 8 by 8 sections round the camera
  the grids and the block lights keep, reused round like a torus and read nearest first, `render/KeptWhileNeeded`
  what keeps a grid half a minute after the last frame that needed it, `render/OcclusionGrid` the blocks that stop
  light round the camera, one bit a block in that window, read within half a millisecond a frame, each slot noting
  when it last changed, `render/ShipGrid` the same for one of Sable's ships, at its blocks' places in its plot, over
  the box of its blocks grown a block (at most 512 sections, 256 KB), both `render/Occupancy`, the bits a volume reads
  (a row of 16 blocks, the changes counted), `render/ShipGrids` the ships' grids the client keeps
  (one for each ship that may shadow a frame's lights with shadows, kept half a minute after the last, 2 MB in all, a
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
  shining from beyond it; a ray missing the box round the volume's solid blocks clear unmarched), with the clear box
  round the light where every block sees all of it, worked out cell by cell so a large one can take several frames, and
  `render/VisibilityVolumes` the volumes a renderer keeps (by the `DrawnLight` object, which stays the same while a
  light is placed), worked out again only as a light moves an eighth of a block or a block in its box changes, within a
  millisecond a frame, packed into one RGBA8 texture by `render/VisibilityAtlas`, with each light's entry for the
  shader; for a renderer drawing ships' shadows, a light a ship may shadow has a second volume there, its ship volume,
  worked out alike from the ship's grid round the light's place in the ship's plot (a light aboard at its place as
  given, so once; a light in the world turned back into the plot by the ship's pose in doubles, `render/ShipPlace`, so
  again as it moves an eighth of a block in that frame, the old one shown meanwhile), both kinds sharing the texture and
  the millisecond (volumes missing first, then lights in the world's ship volumes, then the nearest), a light aboard not
  shown until its ship volume is ready, and its entry in a fifth block, at most 128 a frame, the nearest lights',
  holding a matrix composed each frame in doubles from the ship's pose that takes a place from the camera's block to the
  ship volume's cells; `render/PassTimes` the pass's GPU times the status reports, and for the shader-pack contract
  `render/ShaderPackBackend` (`shaderpack`, available while the pack in use declares the contract: it draws nothing
  itself, but writes each frame's lights, before the level is drawn, into the texture the pack reads),
  `render/ShaderPackLights`, what the texture holds (RGBA8, a word a texel: header, lights, tiles), `render/LightTiles`
  the tiles of the view each listing the lights reaching it, and `render/LightsTexture`, the texture as each tree holds
  it; `render/DebugOverlay` the lines `/luminel debug on` draws for the nearest 64 lights within 48 blocks (point or
  stretch, reach as a circle or box, facing, a spot's cone, coloured by state) through the version's
  `render/DebugLines`; `client/` the `/luminel` command, the same for every loader's command source, its test lights
  and their grid (`LightGrid`), and `DebugReport` what `/luminel lights [owner]` and `/luminel owners` answer and the
  debug screen's line;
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
  `src/main/templates/luminel.fabric.mixins.json`, the same on every tree. Nothing outside `platform/` names a loader.
- `luminel/src/<tree>/java/dev/luminel`: what only a range of versions has, kept thin, the same classes in each tree:
  `Backends` the backends the client starts with, the shader-pack backend first, `render/Occluders` which
  blocks stop light (a full opaque cube; 1.21.1 asks the block's place), `render/LightRules` how the light engine lets
  block light through blocks (what a block gives off, how much it dims, which faces stop it; 26.1 renamed the
  dimming),
  `render/RegisteredLightsTexture` the texture `luminel:lights` registered in the game's texture manager the first time
  it is written (an RGBA8 texture of the GPU API from 1.21.11, a plain OpenGL one on 1.21.1), `render/DebugLines` the
  debug overlay's lines (the game's gizmos from 1.21.11, gathered from `LevelFrame.beforeLevel`; its line render type
  on 1.21.1, after block entities and the lights), `LevelFrame` the frame at each moment the wiring hands over (before
  the level, the opaque world drawn, the whole level drawn), which decides by whether a shader pack is in use at which
  the lights go, and `platform/<loader>/<Loader>Rendering` the wiring of the game's render events to it, which hands
  the frame over before the level is drawn too: as the level's render state is extracted from 1.21.11 (NeoForge's
  `ExtractLevelRenderStateEvent`, Fabric's `END_EXTRACTION`), and on 1.21.1 once the sky is drawn (NeoForge's
  `AFTER_SKY`) or the frustum is set up (Fabric's `AFTER_SETUP`), and puts Luminel's line on the debug screen on
  NeoForge (an entry in the default profile from 1.21.11, `RegisterDebugEntriesEvent`;
  `CustomizeGuiOverlayEvent.DebugText` on 1.21.1); on Fabric `mixin/DebugScreenMixin` does (beside the system's lines
  from 1.21.11, in the game information on 1.21.1).
  There are two trees. `src/1.21.11` serves every version from 1.21.11 on, each version's calls in `//? if` blocks and
  26.3's move of the
  GPU API to `com.mojang.renderpearl` made as renames (`luminel/stonecutter.gradle.kts`, which also has the shaders'
  headers take `//? if`): `render/DepthLightRenderer` is `DepthGpu` on the game's GPU API, `render/LightPipelines`
  its two pipelines (the lights screened into the main colour, and `STAND_IN`, written unblended), and
  `render/QueryPassTimer` and `render/TimestampPassTimer` the pass's clock before and from 26.2. The pass goes on
  after the opaque terrain and entities up to 26.2; on 26.3, whose main pass is one render pass that no other may open inside of, once it has
  closed (NeoForge `AfterLevel`, Fabric `END_MAIN`). The quad goes through the game's own projection buffer, view
  bobbing included; depth is reversed from 26.2 and zero-to-one where the device says. Fabric's wiring takes the
  after-level moment, where the lights go under a shader pack, from `platform/fabric/mixin/GameRendererMixin`.
  `src/1.21.1` predates that API: its `render/DepthLightRenderer` is `DepthGpu` in plain OpenGL, with two core
  shaders from `render/LightShaders` (registered as the game loads its shaders, their blocks checked against what is
  written), the uniform blocks in GL buffers bound by hand each time it draws, a framebuffer of its own holding only
  the main colour, so the depth it reads is not attached to what it draws into, the game's lightmap taken from the
  shaders' third texture, and the quad blended ONE, ONE_MINUS_SRC_COLOR; it alone draws the shadows of Sable's ships
  (`LuminelShipShadows`, a fifth block). Its wiring hands over the opaque world after block entities (NeoForge's
  `AFTER_BLOCK_ENTITIES`, Fabric's `BEFORE_DEBUG_RENDER`) and the whole level after the level (NeoForge's
  `AFTER_LEVEL`, Fabric's own `GameRendererMixin`).
  The light shader is one body for every tree, in `src/main/resources/assets/luminel/shaders/include`:
  `depth_lights.glsl`, with `depth_lights_inputs.glsl` (the samplers and their texel readers), `lighting.glsl` (the
  maths packs share too), `occlusion.glsl` (the visibility volumes) and `game_light.glsl` (the game's light on a
  surface, and stand-ins). A tree's fragment shader is its header: the version line, the imports in order, how its
  game reads the lightmap, its in and out (`src/1.21.11/resources`; on 1.21.1 `include/depth_lights_header.glsl`,
  imported by `core/depth_lights.fsh` and `core/depth_lights_stand_in.fsh`, with `depth_lights_room.glsl` for the
  blocks' room and `LUMINEL_SHIP_SHADOWS`). The body lights each pixel from its depth: it tries the lights round the
  camera and those its tile lists, takes its normal from its neighbours, multiplies each light by the surface's own
  colour (the scene's copy divided by the game's light on the surface, `luminelSurface`, grown near the light's
  source, `luminelOnSurface`), grows it by the headroom the surface had filled (`LUMINEL_HEADROOM_BOOST`), dims it by
  its visibility volume read half a block off the surface, and screens the lights into one another. With `STAND_IN`
  it reads the second grid, takes the stood-in blocks' share of the pixel out as far as the stand-in lights deliver
  as much, turns the rest to their hue (`luminelStandInBase`, `luminelStandInColour`) and writes the finished colour
  unblended; each light stands in as far as its colour's w says (`luminelStandInShare`), and a face of a block a
  light standing in lies in, the pixel stepped back into its surface (`luminelInFaceBlock`), keeps its own glow,
  which no light standing in changes or adds to. The body is written for
  Veil, which reads every core shader of 1.21.1's, writes it out again and links it (see Rules). 1.21.1 has Veil too:
  `render/VeilBackend` is the
  backend handing each frame's lights to Veil's light renderer, available once `compat/Veil` allows and the player has
  first been in a world ten seconds, and `render/VeilLights` the calls into Veil (a light facing every way as point
  lights, a segment as points half its reach apart, dimmed by their overlap; a spot light as Veil's own spot light from
  4.4, in a class of its own, `VeilLights.Spots`, which 4.3 never loads, and before as an area light no wider than a
  point, its angle the outer cone; a facing light as an area light; each one of Veil's lights, the light's reach its
  radius, as bright as ours half way to the reach, brighter nearer and dimmer farther), Veil's buffers held on from
  the first light drawn until another backend takes over. Its shadows are Veil's own occlusion
  (`setOcclusionEnabled`, a ray marched per pixel through Veil's own grid of the blocks round the camera, 64 a side),
  for the lights with shadows while the player has them on, so the client keeps no grid for it; Veil's march counts
  the block the light lies in, so a point inside a solid block is drawn without it, and an area light lies only as
  far behind its strip as `ClearOfBlocks` finds clear of solid blocks, with or without shadows, so they change nothing
  else.
- `luminel/src/playtest/java/dev/luminel/playtest`: the play tests' commands for Blockpilot, `PlayTestCommands`,
  `ScriptLights`, the lights a script places by name as the test owner `luminel-test`, through the public API,
  `ShipPose`, the pose `luminel:pose ship` gives them, `ContraptionLamps` and `ContraptionPose`, the lamp
  `luminel:contraption` registers with Create and the pose it follows, both by reflection, `Glow`, the glow
  `luminel:glow` draws at once in each
  version's own way (a buffer source up to 26.1, a staged vertex buffer from 26.2, a render pass of its own on 26.3),
  and `WatchedFrames`, the frames `luminel:watch` records. A
  source set of its own (`luminel/playtest.gradle.kts`) that every build compiles against Blockpilot's API and the dev
  client runs as part of the mod, but the jar never holds.
  `ResourcePacks` turns the game's resource packs on and off for `luminel:packs`.
  `tools/playtest.mjs` drives them (see Testing in the dev client).

- `luminel-packs/src/main/java/dev/luminel/packs`: Luminel for Shader Packs. `LuminelPacks` is what starts on a
  client: with Luminel and Iris both installed it brings every copy in the game's `shaderpacks` up to date and says
  whether Iris must load its pack again (NeoForge 1.21.1 lets Iris read its selected pack before any mod is made, so a
  copy written then is read too late; `IrisReload` has Iris load it again through its public API, by reflection, on
  the render thread once the client is set up). `PackPatch` is one release's patch read from its file in
  `resources/dev/luminel/packs/patches/` (`<pack>-<release>.patch`: the zip's size and SHA-256, the files it adds, and
  edits that put lines before, after or in place of whole-line anchors, each found exactly once), and `PackCopies`
  writes each copy beside its zip, `<zip name> + Luminel`, whole before it takes its place, with a note holding the
  fingerprint of its patch and include. `platform/neoforge` (`src/neoforge`) and `platform/fabric` (`src/fabric`) hold
  the entry points. A pack's patch is data: adding a release is a new patch file and its line in `PackPatch.SHIPPED`.
- `luminel-api-testkit/src/main/java/dev/luminel/testkit`: the test kit. `TestLuminel` is what a test calls and
  holds the engine it starts the API with; `KeptGroup` is what it keeps of a group, its lights by position, flashes,
  settings and lease.

## Rules the code keeps

- **Client only.** Everything runs on the client's main (render) thread; a server loads none of it. Once Luminel has
  started, the API refuses to place lights or set groups from any other thread; before then calls from any thread are
  kept, up to a bound, as `PendingLights` says. Owners and groups may be made, and the status read, anywhere, and a
  group given its settings anywhere until its first light is placed, `LightGroup` keeping them until then.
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
  requiring the version it compiled against never runs on a jar from before the change.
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
  (written out without its semicolons) and no increment as a statement of its own (`at++;` is written out without
  its semicolon, so `at += 1;`), and keep every uniform block to arrays of two or more ints, floats, their vectors or
  float matrices:
  a lone member, or an array of structs, is warned of member by member at every link. A block is declared as rows
  (`ivec4 Frame[11]`, `ivec4 Shadows[MAX_LIGHTS * 3]`, `ivec4 ShipShadows[MAX_SHIP_SHADOWS * 6]`) in the bytes the
  shared code writes, floats read with `intBitsToFloat`, on every tree, as the body is one. `LightShaders` logs any
  member of any block that breaks this as a shader loads, and the `quiet` check fails on that line and on Veil's.
- **Cost.** The pass runs once a frame, only when lights are placed, over at most `LightBlocks.MAX_LIGHTS`; a pixel
  rebuilds its position and normal once and tries only the lights round the camera and those of its tile; the scene is
  copied once a frame lights are drawn. The game's light without the blocks lights stand in for exists only while a
  placed light told to stand in lies in a block and our renderer draws (and half a minute after), is worked out within
  a millisecond a frame, and never because a light changed colour, a frame chose other lights or a light faded: a
  light taken away keeps its blocks until its fade ends and lets them go then, the one change letting them go at once
  would have made. The grid
  of blocks that stop
  light exists only while lights with shadows are drawn (and half a minute after) and is read within half a millisecond
  a frame, the grids of the ships that may shadow them within what is left of it (at least a section of each that
  waits); the lights' visibility volumes, and their ship volumes, are worked out on the CPU within a millisecond a
  frame together, again only as a light moves (in a ship's frame, for a ship volume) or a block in its box changes,
  and the shader reads one texel a light a pixel, none inside the light's clear box, and one more for a light a ship
  may shadow. The packs' block lights cost nothing while no pack lists a block or no backend draws; otherwise sections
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
