# Checks by eye

What the play tests cannot judge alone, looked at on screen, with what was seen (docs/plan.md 6: renderers and shader
packs). The screenshots are kept outside the repository, named as `--shots` names them
(`<node>-<setup>-<scene>.png`); each section says what they showed. A row is redone when what it plays changes (the
renderer, its wiring, or a build pinned in `tools/renderers.mjs`), and before a release.

## Renderers and shader packs, 15 Nov 2026

How: `node tools/playtest.mjs --node <node> --renderer <setup> --shots <folder> [checks]` (`--list` names the checks),
on an Apple M1 Max (OpenGL 4.1 through Metal), Luminel at b2eda33 with the play tests' fixes after it.
Every row played `loads`, `in-world` and `lights`; those marked so played `room` too. The tints are the redness the red
light gave the spot under it and the blueness the blue gave its own (each needs +40; a spot past the reach, and the
spot once the light is gone, must move by less than 5, and did by 0 or 1 everywhere a row says pass). Status is what
`luminel:status` said while the red light was lit: the backend, whether a shader pack was in use, and the pass's
average time on the GPU over the last 120 frames. Veil was not in the run folders unless a row says so.

### Sodium on every node (tier 1)

| Node | Sodium | Result | Tints | Status |
|---|---|---|---|---|
| 1.21.1-fabric | 0.8.13 | pass | +97, +90 | depth, no pack, 0.456 ms |
| 1.21.1-neoforge | 0.8.13 | pass | +97, +90 | depth, no pack, 0.442 ms |
| 1.21.11-fabric | 0.8.14 | pass | +97, +90 | depth, no pack, 0.443 ms |
| 1.21.11-neoforge | 0.8.14 | pass, room too | +97, +90; room +84, +77 | depth, no pack, 0.447 ms |
| 26.1.2-fabric | 0.9.2 | pass | +97, +90 | depth, no pack, 0.447 ms |
| 26.1.2-neoforge | 0.9.2 | pass | +97, +90 | depth, no pack, 0.456 ms |
| 26.2-fabric | 0.9.2 | pass | +97, +90 | depth, no pack, untimed |
| 26.2-neoforge | 0.9.2 | pass | +97, +90 | depth, no pack, untimed |
| 26.3-fabric | 0.9.2 | pass | +97, +90 | depth, no pack, untimed |
| 26.3-neoforge | 0.9.2 | not possible: the client closes as it starts | | |
| 26.3-neoforge | 0.9.3-beta.5 | pass | +97, +90 | depth, no pack, untimed |

Sodium 0.9.2 fails on NeoForge 26.3.0.101 inside Sodium: its `LevelExtractorMixin` finds no
`extractVisibleBlockEntities` to inject into. Its 0.9.3 beta starts, and is the build pinned there. "Untimed": the
pass reports no GPU timer on this machine on 26.2 and 26.3, so their cost is unmeasured here.

Seen: on every node the same soft round spot straight under each light, fading out within its reach, nothing past it
and nothing left once it is gone. On the moonlit white pad the red light reads pink, its red added to the night's blue;
in the dark room it reads red.

### Iris with Complementary Reimagined r5.9.3, one node per Iris line (tier 2)

| Node | Builds | Result | Tints | Status, pass in ms |
|---|---|---|---|---|
| 1.21.1-neoforge | Sodium 0.8.13, Iris 1.8.14-beta.1 | pass, room too | +97, +90; room +84, +77 | depth, pack, 0.246 |
| 1.21.1-fabric | Sodium 0.8.13, Iris 1.8.14-beta.1 | not possible in the dev client | | |
| 1.21.11-neoforge | Sodium 0.8.14, Iris 1.10.8 | pass, room too | +97, +90; room +84, +77 | depth, pack, 0.246 |
| 26.2-fabric | Sodium 0.9.2, Iris 1.11.4 | pass, room too | +97, +90; room +84, +77 | depth, pack, untimed |
| 26.3-fabric | Sodium 0.9.2, Iris 1.11.7 | pass, room too | +97, +90; room +84, +77 | depth, pack, untimed |
| 26.3-neoforge | none | not possible | | |

1.21.1-fabric: the client closes as it starts, inside Iris: its `MixinLevelRenderer` fails to parse an `@ModifyArg`
(a null descriptor) once Fabric's development run has remapped it, which players' games do not do. 26.3-neoforge: Iris
1.11.7 requires Sodium 0.9.2, which fails as above, and Sodium's 0.9.3 beta refuses Iris below 1.12.1 ("Mod sodium is
incompatible with iris below 1.12.1"), which has no release yet. Not played: 1.21.11-fabric, 26.1.2 and 26.2-neoforge,
whose Iris lines another node played.

These rows were played while the lights were drawn under every pack. Since then no light is drawn under a pack unless
`drawUnderShaderPacks` asks for it (docs/plan.md 5); the play tests ask for it before every check but `packs`, which
plays the default, so the same rows play as before.

Played again on 15 November at 035bf6c (light volumes, the headroom boost, the lights asked for under the pack), with
the same builds: 1.21.11-neoforge (`--smoke`), 26.2-fabric and 26.3-fabric (`lights packs room`) all pass, the red
+92 and the blue +72 or +73 on the pad, the room +84 and +77, and `packs` held on each (by default drawing false and
the spot moved 0; asked for, +92). On 26.2 and 26.3 Iris undoes the game's reversed depth while a pack draws the
level, so the depth buffer runs the other way from the game's projection; the lights still fell where they should,
on the pad from above and on the room's floor and walls from its corner, so the renderer reads that depth right.

Seen: the light is drawn over the pack's finished picture, so the pack never touches it: Complementary darkens and
vignettes the pad and greys the night, while the spot keeps its full colour, with no bloom round it and none of the
pack's shadows. It sits where the light is, once, never doubled. The tints are the same as without a pack, to the unit,
as the light is added over the picture last. The first room picture on 1.21.1 showed bats, spawned in the dark, lit in
the lights' colours, and the red spot read +73 under them; the checks' world now has mob spawning off, and the room
read +84 again.

### Other packs on 1.21.11-neoforge, Sodium 0.8.14 and Iris 1.10.8 (tier 3)

| Pack | Result | Tints | Status |
|---|---|---|---|
| BSL 10.1.8 | pass, room too | +97, +90; room +84, +77 | depth, pack, 0.247 ms |
| Photon v1.4 | not possible here: Iris turns the pack off | +97, +90; room +84, +77 | depth, no pack, 0.413 ms |
| Sildur's Vibrant 2.02 High | pass, room too | +97, +90; room +84, +77 | depth, pack, 0.236 ms |
| MakeUp Ultra Fast 9.6 | pass, room too | +97, +90; room +84, +77 | depth, pack, 0.421 ms |

Photon's `deferred4` needs 17 texture samplers in one fragment shader where this machine's OpenGL allows 16, so Iris
logs "Failed to create shader rendering pipeline, disabling shaders" and plays on without a pack; Luminel's status
says so, and its pictures are Sodium's. Seen: BSL grades the night teal, Sildur's a flat blue, MakeUp a grey with a
broad pale patch on the pad east of the light in both colours' pictures (the pack's own: it is there under the blue
light as under the red, away from both); each spot is the same pasted-on disc, full colour over the pack's grade. In the
dark room every pack shows the same picture: a dim grey floor, the blue spot on the floor and the wall behind it, the
red on the floor and the wall beside it, and black walls elsewhere. The pass costs about 0.24 ms under Complementary,
BSL and Sildur's against 0.42 to 0.45 ms with no pack and under MakeUp: the timer read short after a pack's heavy
passes, as the last section says.

### Embeddium on 1.21.1-neoforge

| Builds | Result | Tints | Status |
|---|---|---|---|
| Embeddium 1.0.15 | pass, room too | +97, +90; room +84, +77 | depth, no pack, 0.436 ms |

Seen: the same spots as under Sodium; the room was played before mob spawning was turned off, and bats in it were lit
red and blue.

### Veil 4.5.2 beside them on 1.21.1-neoforge

Veil's jar from Modrinth (SHA-1 checked) put in the run folder's mods by hand, beside the setup.

| Builds | Backend | Result | Tints | Status |
|---|---|---|---|---|
| Sodium 0.8.13, Veil | auto | pass, room too | +97, +90; room +84, +77 | depth, no pack, 0.451 ms |
| Sodium 0.8.13, Veil | held to veil | fail | +0, +21; room +18, +17 | veil, no pack |
| Veil alone | held to veil | fail | +0, +21; room +18, +17 | veil, no pack |
| Sodium, Iris, Complementary, Veil | held to veil | nothing drawn, as meant | +0, +0 | none, pack |

With the pick left to itself our renderer draws, Veil present or not. Held to Veil, nothing is drawn for the first
light, as Veil's lights wait until the player has been in a world ten seconds, and then Veil's are far fainter than
ours (+17 to +21, under the bar of 40), the same with Sodium as without, and light the room's floor only, not its
walls. Under Iris, Veil steps aside, so a pick held to it draws nothing.

### Again after light was screened into the scene and drawn as quads (main at 0c2f25e)

Main moved on while the matrix was played: on 1.21.11, 26.1, 26.2 and 26.3 our default shaping now screens light into
the scene, and the pass draws a quad over the part of the screen each light reaches. Played again, `loads`,
`in-world`, `lights` and `room` each:

| Node | Setup | Result | Tints | Status, pass in ms (red, then blue light lit) |
|---|---|---|---|---|
| 1.21.11-neoforge | Sodium 0.8.14 | pass | +76, +49; room +77, +71 | depth, no pack, 0.044 (worst 3.128), 0.015 |
| 1.21.11-neoforge | Iris 1.10.8, Complementary | pass | +74, +50; room +78, +71 | depth, pack, 0.120, 0.085 (22687c3) |
| 1.21.11-neoforge | Iris 1.10.8, BSL | pass | +83, +50; room +77, +71 | depth, pack, -0.012, -0.009 |
| 1.21.11-neoforge | Iris 1.10.8, Sildur's | pass | +83, +53; room +76, +70 | depth, pack, -0.023, -0.016 |
| 1.21.11-neoforge | Iris 1.10.8, MakeUp | pass | +75, +59; room +78, +67 | depth, pack, 0.028, 0.031 |
| 26.3-fabric | Iris 1.11.7, Complementary | pass | +74, +50; room +78, +71 | depth, pack, untimed |
| 1.21.1-neoforge | Iris 1.8.14-beta.1, Complementary | pass | +97, +90; room +84, +77 | depth, pack, 0.203, 0.241 |

Screened, a light's tint now depends on the picture under it, so it differs from pack to pack, and the blue on the
moonlit pad, already blue, gains least (+49 to +59); every one still clears the bar. Seen: the spots sit where they
did, softer and less saturated over a bright or tinted floor (BSL's teal pad takes the blue light as a paler blue
than before), and the dark room looks as it did. 1.21.1 still added its light then and read as before (it screens
since a307271, not played here). The pass's times on 1.21.11 were wrong: negative averages under three packs, and a few
hundredths of a millisecond without one. The quads did not break the timer but made the pass short enough for its
error to show: set beside the GPU's own trace, a timer query begun while the GPU still ran the frame's earlier passes
read about a tenth of a millisecond short on this Mac, more after a pack's heavy passes, as it had since the renderer
first timed itself (the 0.24 against 0.44 ms above). Since 22687c3 it times a frame every quarter of a second once the
GPU has settled; the Complementary row was played again then (its pass column; tints and room unchanged), and the new
`timer` check held under it (0.065 ms for one reach-8 light seen from 48 blocks up, 0.463 for 64). The Sodium, BSL,
Sildur's and MakeUp rows keep the old timer's readings.

## The shader-pack contract under the test pack, 15 Nov 2026

How: `node tools/playtest.mjs --node <node> --renderer iris:luminel-test --shots <folder> loads in-world lights packs
contract fog bloom`, then the same with `--backend depth contract fog bloom` as the negative control, the lights drawn
over the pack's finished picture as before the contract (docs/shader-packs.md). The test pack
(`testpacks/luminel-test`) lights the pad as the game does and adds Luminel's light on its block-light line, before a
distance fog from 16 blocks and a bloom of what shines past a threshold; the tints are redness and blueness, 0-255.

| Node | Iris | Lights | `packs`, `contract` | Fog, near and far | Bloom | `--backend depth` |
|---|---|---|---|---|---|---|
| 1.21.11-neoforge | 1.10.8 | +188, +134 | pass, pass | +187, +55 | +18 | fails: fog +92, +93; bloom +0 |
| 26.2-fabric | 1.11.4 | +191, +131 | pass, pass | +191, +55 | +18 | fails: fog +93, +93; bloom +0 |
| 1.21.1-neoforge | 1.8.14-beta.1 | +184, +136 | pass, pass (again) | +184, +54 | +17 | fails: fog +91, +93; bloom +0 |

Each with the Sodium build its Iris requires (0.8.14, 0.9.2, 0.8.13). Lights: the red's and the blue's tints; far: from
48 blocks; bloom: the pad three blocks off the red pool, past its reach.

The status said `shaderpack`, drawing, on every row, by default and with the lights asked for over packs. The first
run on 1.21.11, with the pack's bloom half as strong, read +9 against the bar of 8, so the bloom was made twice as
strong before the rows above were played; the spot five blocks off, which `lights` and `contract` hold under 5, still
moved by 0 or 1. Not played: 1.21.11-fabric, 26.1.2, 26.2-neoforge and 26.3-fabric, whose Iris lines another node
played, and 1.21.1-fabric and 26.3-neoforge, where Iris cannot run in the dev client (above). On 1.21.1 Blockpilot
reported `packs` and `contract` interrupted mid-script the first time, as when input reaches the window; played again
on their own, both held (+184).

Seen (the screenshots `<node>-iris-luminel-test-contract-pad-red*.png` with and without the contract): inside the pack
the red pool is brighter and wears a soft glow past its edge, and from 48 blocks it is a dim haze in the fog; drawn
over the pack's picture it is paler, ends at its edge, and stays as vivid from 48 blocks as from ten. A long strip of
white concrete with lights from 10 to 60 blocks off, seen low along it, shows the far pools fading into the fog inside
the pack and standing out unfogged over it.

On 1.21.1 the test pack's lit program was also played as GLSL 1.20 (`#version 120`, `varying`, `texture2D`,
`gl_FragData`), as MakeUp, BSL and Sildur's write theirs, with luminel.glsl included unchanged: Iris 1.8 compiled it
(a deliberate error in the same file failed the pack, so the file was compiled) and the light read as with 3.30, +185
under the light and +17 three blocks off.

## Shader packs patched by Luminel for Shader Packs, 15 Nov 2026

How: `./gradlew :luminel-packs:assemble`, then `node tools/playtest.mjs --node <node> --renderer iris:<pack>+luminel
--shots <folder> loads in-world lights packs contract fog bloom room`, then the same with `--backend depth contract fog
bloom` as the control. The setup puts the pinned zip in `shaderpacks/`, the jar in `mods/`, and
selects the copy the jar writes as the client starts; Photon's copy runs with `SHADOW`, `CLOUD_SHADOWS`,
`SHADOW_COLOR` and `SH_SKYLIGHT` off, without which Iris cannot run Photon on this Mac (its sky-light pass is a compute
shader, which macOS's OpenGL lacks). Tints as above; far: from 99% of the render distance.

| Node | Pack | Lights | `packs`, `contract` | Fog, near and far | Room | `--backend depth` |
|---|---|---|---|---|---|---|
| 1.21.11-neoforge | MakeUp 9.6 | +127, +92 | pass, pass | +127, +15 | +153, +126 | fails: fog +92, +87 |
| 1.21.11-neoforge | Photon v1.4 | +135, +85 | pass, pass | +135, +49 | +153, +128 | fails: fog +89, +85 |
| 1.21.1-neoforge | MakeUp 9.6 | +130, +93 | pass, pass | +130, +16 | +156, +128 | fails: fog +92, +87 |
| 1.21.1-neoforge | Photon v1.4 | +135, +85 | pass, pass | +135, +53 | +160, +135 | fails: fog +89, +85 |
| 1.21.11-fabric | MakeUp 9.6 | +128, +94 | pass, pass | +128, +19 | not played | not played |

Each with the Sodium and Iris builds pinned for the node (Iris 1.10.8, 1.8.14-beta.1). The status said `shaderpack`,
drawing, on every row; under the control `contract` fails too (backend depth, +89 to +92). `bloom` was skipped on
every row: neither pack's bloom carries a light's pool past its edge, the pack's own torches' no more than Luminel's
(MakeUp's takes only what is nearly white after its exposure, and left the pad three blocks off a red, a warm and a
white pool as it was; Photon's is faint, +0 three blocks off even under three red lights stacked). Their night fog
closes in only near the edge of what the game draws: at 48 blocks neither thinned the pool (MakeUp +92 against +89
near, Photon +94 against +95), at 163 blocks MakeUp kept 90% and Photon 93%, and only within 16 blocks of the render
distance does Photon's fog (by height there) or MakeUp's (a steep power of the distance over the render distance)
take most of it; hence the fog check's far look from 99% of the render distance, under which the test pack also held
again on 1.21.11-neoforge (+188 near, +0 from 190 blocks; drawn over, +92 and +84). The Fabric row read from 253
blocks, its render distance 16 chunks.

The copies: on 1.21.1 NeoForge Iris read the selected pack before the jar was made, found no copy and fell back to
none; the jar wrote it and had Iris load it again as the client was set up, and the pack was in use by the title
screen. On 1.21.11 NeoForge and Fabric Iris read the copy after it was written.

The scales were set by eye and by the pixels one and three blocks from a torch and from a light of Luminel's of a
torch's colour (`ffa040`, reach 8, 0.6 over the floor), side by side on stone bricks at midnight: MakeUp at 0.8 lit
them brighter than the torch (164 against 141 red at one block, 107 against 91 at three), at 0.65 as the torch does
(148 against 147, 96 against 96); Photon at `blocklight_scale` x 2.0 lit them 160 against 139 and 86 against 90, kept.

Seen (the screenshots of a walled court of stone bricks at midnight, a torch on its left, the warm light on its right,
red, green and blue lights by its back wall and a magenta one over a pool of water, on 1.21.11 and 1.21.1, inside the
pack and drawn over it with `luminel:backend depth`): inside each pack the coloured pools take the pack's own shading,
the bricks' texture showing through them as it does round the torch, and spill up the wall and into the pool's water
softly; Photon darkens them in its corners. Drawn over, the same lights are flatter: the bricks under the warm light
on the right wall wash out to plain orange, the pools stop short at the floor, and the water's surface is painted over
in magenta. The two nodes look the same.

## After shadows landed, 15 Nov 2026

How: `node tools/playtest.mjs --node <node> [--renderer iris:complementary --shots <folder>] [checks]` (`--list`
names the checks), on the Apple M1 Max (OpenGL 4.1 through Metal), Luminel at 0561a26: no light under a
shader pack by default, the surface's colour, shadows from visibility volumes on every tree and Veil's own occlusion on
1.21.1. The `--shots` of the pack rows kept the walls and mounted scenes too, as the play tests do since e46062a.

### Every check on 1.21.1 Fabric and 26.1.2, no renderer

| Node | Checks | Result | Readings |
|---|---|---|---|
| 1.21.1-fabric | every check | pass | lights +92, +75; walls +74, +34, walled 0, off +34; mounted +93, +82 |
| 26.1.2-neoforge | every check | pass | lights +93, +71; walls +75, +34, walled 0, off +34; mounted +93, +83 |
| 26.1.2-fabric | smoke, `walls`, `mounted`, `surface` | pass | lights +93, +71; walls as NeoForge's; mounted +93, +83 |

`packs`, `contract`, `fog` and `bloom` were skipped on every row, no pack being in use. The other checks on
1.21.1-fabric, then 26.1.2-neoforge: `moves` +92 and +93 where the light went, 0 where it was; `fades` 92 64 33 5 1
and 93 61 30 0 a tick apart; `segment` 123/125/123 and 124/126/124 along it, 0 past and beside it; `overlap` three
warm lights 236 218 201 and 234 216 206, short of white; `strength` the pad +104 and +105 against black concrete's
+111; `surface` lime wool +44 against the pad's +92 and +93; `cap` and `sight` 256 drawn of 301, the red light's spot
+92 and +93; `room` +84 and +77 on both; `timer` one light 0.241 and 0.062 ms, 64 lights 1.076 and 1.17 ms. 26.1.2
Fabric's `surface` read as NeoForge's, +93 and +44. Played again at 9fa6aa1, main with Sable's ships since, 1.21.1
Fabric and 26.1.2 NeoForge held every check with the same readings, but for `fades` (92 64 30 1 and 93 72 31 10 0 a
tick apart, the steps falling between ticks differently) and `timer` (0.134 and 0.079 ms, 1.198 and 1.127 ms);
`ship-light` was skipped, Sable not being in the run.

### Shadows under Complementary Reimagined r5.9.3

`lights packs walls mounted room`, each check but `packs` with the lights asked for under the pack
(`luminel:shaderpacks draw`), on the Iris lines the matrix above found playable:

| Node | Builds | Result | Lights | Walls: open, walled, shadows off | Mounted | Room |
|---|---|---|---|---|---|---|
| 1.21.11-neoforge | Sodium 0.8.14, Iris 1.10.8 | pass | +92, +73 | +74 and +34; 0; +34 | +92, +82 | +84, +77 |
| 26.3-fabric | Sodium 0.9.2, Iris 1.11.7 | pass | +92, +73 | +74 and +34; 0; +34 | +92, +82 | +84, +77 |
| 1.21.1-neoforge | Sodium 0.8.13, Iris 1.8.14-beta.1 | pass | +92, +73 | +74 and +34; 0; +34 | +92, +82 | +84, +77 |
| 1.21.1-fabric | Sodium 0.8.13, Iris 1.8.14-beta.1 | not possible in the dev client | | | | |

`packs` held on each: by default drawing false, available none and the spot moved 0; asked for, +92. On 1.21.1
NeoForge `walls` was twice reported interrupted, once as another client's window opened beside it and once as the
client's own window opened while the machine was in use: Blockpilot stops a script at real input to the focused window.
Played alone a third time it held. 1.21.1 Fabric still closes as it starts, in Iris's `MixinLevelRenderer` (the
`@ModifyArg` parsed with a null descriptor once Fabric's development run has remapped it), as the matrix above found.

Seen (`<node>-iris-complementary-walls.png`, `-walls-shadows-off.png` and `-mounted.png`, the pad from ten blocks
straight above, the wall running across the picture with the light on the near side of it): over the pack's picture,
its pad greyed and vignetted where the game's is lavender, the wall keeps the red pool on its own side, the pad
beyond it in the pack's own colour, and with shadows off a pink glow comes through behind the wall; the strip on the
wall's face lights the pad at its foot and the lamp block lights the pad all round it. Nothing broke: the pad's part of
each picture agrees between the three nodes within 2 of 255 on 99.98% of its pixels or more (in `mounted` within 14
on 0.04%, at the lamp's edge), and shadows on and off differ only behind the wall. The volumes are read at the place
each pixel's depth rebuilds, so a depth read wrong would move the shadow or lose it: depth under Iris on 1.21.1 and
1.21.11, and on 26.3 the depth Iris draws the other way round from the game's projection, are read right.

### Veil on Fabric 1.21.1

Veil 4.5.2 for Fabric (Modrinth version IPPpMp5P, `veil-fabric-1.21.1-4.5.2.jar`, its SHA-1 `079ba23f...` checked
against Modrinth's API), put in the run folder's mods for the run and taken out after, beside the Fabric API the dev
client runs, 0.116.7. It loads and draws as it is: its `fabric.mod.json` asks for Fabric API's modules at
`>=0.116.8+1.21.1`, but each module carries its own version (in 0.116.7 `fabric-rendering-v1` 5.1.0,
`fabric-resource-loader-v0` 1.3.1, `fabric-key-binding-api-v1` 1.0.47, the least of the eight it names), every one
past 0.116.8, so Fabric Loader resolves it. Neither the node's build nor the jar's metadata needed to change, and no
runtime-only Fabric API was added.

With `luminel:backend veil` and shadows on, the shadow agents' scenes read on Fabric exactly as on NeoForge, spot for
spot to the bit: the leak room unlit (farther wall 14,15,15 against 42,18,18 with shadows off); the lamp, the strip on
a wall and the strip on a floor the same with shadows on as off (the lamp's pad 114,104,119, the wall beside the strip
54,96,90); the strip room the same both ways; the room beside it unlit by the shared wall and in the doorway
(17,18,18, where shadows off leave 33,35,34). The shots agree with NeoForge's within 1 of 255 on 99.4% of each picture
or more. `--backend veil walls mounted` failed on brightness alone, as on NeoForge: walls west +26 and east +10
without the wall, east 0 with it, +10 with shadows off; mounted +11 under the strip and +39 beside the lamp. Veil logs
the same warnings as on NeoForge (its own shaders failing OpenGL's validation of their samplers on macOS, and its
vanilla-shader processor skipping Luminel's three core shaders, which it does not draw with; Luminel's shaders pass
through it without those since 94e3c5d).

### Veil 4.4's spot lights, 1.21.1

Veil 4.4.2 alone (`--mods veil`: Modrinth versions lqnq1zbg for NeoForge and 2u2pRGbA for Fabric, pinned in
`tools/renderers.mjs`) and Veil 4.3.2 inside Sable 2.0.6 (`--mods sable`), each under `--backend veil`. The log says how
each draws spot lights: `Veil 4.4.2, spot lights as cones`, `Veil 4.3.2, spot lights as area lights`.

`spot` under 4.4.2, NeoForge and Fabric alike: a point beside +4; the spot under +23, beside 0; aimed sideways, under 0.
Under 4.3.2: +4; +19, 0; 0. It fails on brightness alone, as before. A red spot of reach 6 three blocks up in a cone of
30 and 40 degrees, read 0.05, 0.6, 1.1, 1.6, 2.1 and 2.6 blocks out: 4.4.2 +23, +22, +18, +14, +5, 0; our renderer +92,
+86, +76, +62, +26, 0; 4.3.2 +23, +17, +9, +3, +1, 0. Seen: under 4.4.2 the same soft disc as our renderer's, a quarter
as bright; under 4.3.2 a smaller one, bright only in its middle.

With Sable and our renderer, nothing changed: `lights` +88 and +75, `spot` +91, 0, 0, `walls` west +71, east +33, 0 with
the wall, `mounted` +87 and +79, `quiet` held. Under `--backend veil` with 4.3.2 the readings are those from before:
`walls` west +26, east +10, 0 with the wall, +10 with shadows off; `mounted` +11 and +38 (+39 before); `lights` +22 and
+21, failing on brightness; `quiet` held.

### Veil as bright as ours, 1.21.1 NeoForge

Each light one of Veil's, as bright as ours half way to its reach (docs/plan.md 5): the owner chose that over two of
Veil's lights a light, which matched our falloff closely at 1.7 times Veil's cost. Played with `--backend veil lights
segment spot walls mounted quiet`; our renderer's readings, from the same checks without `--backend`, beside them:

| | Veil 4.4.2 (`--mods veil`) | Veil 4.3.2 (`--mods sable`) | ours |
|---|---|---|---|
| `lights` | +86, +83 | +86, +83 | +88, +75 |
| `segment` | 129, 147, 129 | 129, 147, 129 | 91, 120, 91 |
| `spot` | beside +14; under +89, 0; 0 (fails) | +14; +77, 0; 0 (fails) | +24; +91, 0; 0 |
| `walls` | +103, +38; +103, 0; +38 | +103, +38; +103, 0; +38 | +71, +33; +71, 0; +33 |
| `mounted` | +43, +148 | +43, +148 | +87, +79 |
| `quiet` | held | held | held |

`spot` fails on its control alone: a point light 2.5 blocks beside, 0.65 of the way to its reach, reads +14 where 20
is asked, as one of Veil's lights runs dimmer past half its reach. Under 4.4.2 the first `lights` on a fresh world
read +0, before Veil's ten seconds were up, and +86 played again. Seen beside ours: the pool under the red light as
bright in the middle and a little tighter; in `mounted` the lamp glows brighter round its foot and its top pink, as
Veil lights a surface turned away from a point at 0.4/1.4, and the strip's glow at the wall's foot is fainter.

### Cost at a real 1080p window, 1.21.11 NeoForge

How: the dev client's window set to 960 by 540 points, which this Mac's Retina screen draws at 1920 by 1080 pixels:
`overrideWidth` and `overrideHeight` in the run's `options.txt`, and on NeoForge `earlyWindowWidth` and
`earlyWindowHeight` in its `config/fml.toml` too, as the game takes over NeoForge's early loading window at the size
that file names (with `options.txt` alone the frame stayed 1708 wide); both were put back after. A screenshot of a
quarter of the frame came back 960 wide, so the frame was 1920 by 1080. Then the views of docs/plan.md 5 by the pass's
timer with the frame rate unlimited: the grids of reach-8 lights four blocks apart seen from 48 blocks up, 32 lights
round the camera, and the strip room before the grids and after, each reading 80 ticks after its lights were placed
afresh, shadows off and on in turn, two rounds. No other Minecraft client ran while a reading was taken: each waited
for other sessions' clients to close, and one during which another started was taken again. Other sessions kept the
machine busy all the same, its one-minute load from 10 to 80. In ms:

| | shadows off | shadows on | budget |
|---|---|---|---|
| 1 light from 48 blocks up | 0.14, 0.08 | 0.05, 0.00 | |
| 16 lights from 48 blocks up | 0.30, 0.48 | 0.32, 0.30 | 0.3 |
| 64 lights from 48 blocks up | 1.25, 1.04 | 1.00, 1.16 | 1 |
| 256 lights from 48 blocks up | 3.66, 3.68 | 3.94, 4.13 | 3 |
| 32 lights round the camera | 6.88, 6.70 | 6.91, 7.00 | |
| the strip room, before the grids; after them | 3.17, 4.19; 4.07, 4.26 | 3.95, 4.20; 4.53, 4.35 | shadows +1 |

Against the budgets: 16 lights read 0.30 to 0.48 ms, 0.34 on average over these four readings and the two of the
split below taken as shipped, so they miss 0.3 ms, if narrowly; 64 lights 1.00 to 1.25 ms, at 1 ms or past it; 256
lights 2.9 to 4.1 ms, past 3 ms. These are what the shadows table in docs/plan.md 5 gives at the 1708-wide window
(0.25, 0.78 and 2.46 ms) scaled by pixels to 0.32, 0.99 and 3.1, a little more, as the machine was busier; the plan's
earlier figures of 0.21, 0.43 and 1.3 ms, scaled from a session whose GPU ran faster, were too low. Shadows add 0.0 to
0.8 ms to the strip room round by round, 0.4 and 0.3 on average before the grids and after, within the 1 ms allowed
them. From 48 blocks up, where shadows have faded, on read within 0.2 ms of off at 16 and 64 lights but 0.3 and 0.5
ms over it at 256, which this one session does not settle: the earlier one read them the same (2.46 against 2.47). A
second session, at 9fa6aa1 with the load under 25, read only the strip room, 3.50 and 3.28 ms with shadows off and
3.31 and 3.69 with them on, before other sessions' clients (up to five at once, the load 170 to 370) kept it waiting
for three quarters of an hour; it was given up, so the grids were timed in one session alone.

Where the time goes: a scratch build, not committed, let the timer bracket the scene copy alone, the light pass alone
or nothing at all, shadows off, two rounds each, in the same session (ms):

| | copy and pass, as shipped | copy alone | pass alone | nothing |
|---|---|---|---|---|
| 1 light from 48 blocks up | 0.064, 0.063 | 0.000, 0.000 | 0.057, 0.055 | 0.000, 0.000 |
| 16 lights from 48 blocks up | 0.41, 0.25 | 0.000, 0.000 | 0.32, 0.27 | 0.000, 0.000 |
| 256 lights from 48 blocks up | 3.25, 2.92 | 0.000, 0.000 | 3.13, 2.93 | 0.000, 0.000 |

The timer itself adds nothing: bracketing nothing, after it has settled the GPU, it reads 0.000 on every frame. Nor
does it charge the scene copy: bracketing the copy alone reads 0.000 too, a full-screen copy that macOS's OpenGL timer
query does not see at all, and the pass alone reads what copy and pass read together. So the time reported is the
light pass's own work, which grows with the pixels its lights cover: 0.06 ms for one light, about 0.3 ms for 16 seen
from 48 blocks up. What the copy costs the GPU this timer cannot tell; it is not measured here.

## Line lights shaded along their length, 16 Nov 2026

How: the scenes of docs/plan.md 5 (Line lights) built with the play tests' commands through Blockpilot on
1.21.11-neoforge, each shot with the old shading and the new taken in turn in one session through a switch since
removed; then `node tools/playtest.mjs --node <node> --shots <folder>` with `lights`, `segment`, `spot`, `overlap`,
`strength`, `surface`, `room`, `walls`, `mounted`, `end`, `cove` and `quiet` on 1.21.11-neoforge, 26.3-neoforge and
1.21.1-neoforge (`--mods sable`, so with Veil), on the Apple M1 Max with four to six other clients running.

- The strip room: the end walls, black before, are lit, brightest by the strips' ends and dimmer towards the floor;
  the side walls and the floor as before, the floor a little dimmer by the end walls. Where the end wall meets the
  wall a strip lies on, a one-pixel line along the crease near the strip reads brighter than either wall: the crease's
  normal, rebuilt from depth, points between the two walls, which faces the strip better than either (docs/plan.md 5,
  Normals); before, the end wall's side of it was black and the line did not show.
- A light-blue strip lying along a wall's foot and an orange one on the ceiling along its top: the glow that floated
  as a bar half a block off the wall now starts at each strip and fades away from it, as cove light does; the floor
  round the floor strip and the ceiling round the ceiling strip lit as before.
- A green strip on a wall and the same lying on a floor: the cores as bright as before, the band on the surface the
  strip lies on rounded off at its ends rather than squared, and its glow past the ends shorter.
- The corridor run in 20 pieces: the bright beads along its wall at every joint between pieces are all but gone, and
  the end wall the run starts at is lit more.
- The play tests held on all three nodes, reading alike to the bit on the new checks: `end` +109, `cove` +82 at 0.15
  blocks against +53 at 0.6; `segment` 95/126/95 (94/125/94 on 1.21.1), where it read 124/126/124 with the light
  under its ends taken from its nearest point; every other check as before, `quiet` with nothing in the log.

## One quad and its tiles, 16 Nov 2026

The lights are drawn with one quad now, each pixel trying the lights round the camera and those its tile lists
(docs/plan.md 5, which has the profile, what was tried against it and the times). What was looked at, on 1.21.11
NeoForge at a real 1920 by 1080 frame (the window set as the section above says), main's renderer in one session and
the tiles' in the next, each scene shot twice a session as four quarters of the frame at their own size, the player
stood out of view, and the two compared pixel by pixel:

| scene | most any channel differs by, of 255 | seen |
|---|---|---|
| the strip room, 16 segments along its walls, shadows on | 1 | the same picture; no seam |
| the same, shadows off | 1 | the same |
| a strip on a wall and a lamp at its foot | 1 | the same; the wall's edge clean |
| a cow, a villager and an armour stand before a wall, three lights round them | 1 | the same; no halo at their edges |
| a pillar's shadow, a second light beyond it | 1 | the same |
| 32 lights round the camera | 1, on four pixels | the same |
| 64 lights from 48 blocks up | 2 | the same; overlapping lights were rounded to 8 bits quad by quad before |
| 256 lights from 20 blocks up, seen at a slant | 2 | the same; no seam along a tile's edge |

Two shots of one session differed only where clouds had moved. The column of pixels along the frame's left edge is
dark in both renderers where light falls on it, most likely as a pixel there takes its own position for the neighbour
past the edge; it was so before and is left as it was.

The play tests, every check, each in a client of its own: 1.21.11 NeoForge (all held; `timer` 0.08 ms for one light
and 0.41 for 64), 26.3 NeoForge and 26.2 Fabric, both on OpenGL (all held; `timer` skipped, as the pass goes untimed
there), 1.21.1 Fabric (all held; `timer` 0.12 and 0.71 ms) and 1.21.1 NeoForge with `--mods sable`, so beside Veil
(all held, the three ship checks and `quiet` among them: Veil writes the tiles' shader out again and links it without
a line in the log; `timer` 0.07 and 0.72 ms). The rest were skipped for want of a shader pack or of Sable.

The shots above were taken before each light came to be multiplied by the surface's own colour pixel by pixel and
before line lights; the tiles were rebased onto both, the grid of the game's light read once a pixel and each light
taking its own from it, and the play tests played again on 1.21.11 NeoForge, 26.3 NeoForge and 1.21.1 Fabric (all
held, `end` and `cove` among them) and on 1.21.1 NeoForge with `--mods sable` (all held but `cove`, +47 and +30 where
the other nodes read +78 and +50; main's renderer, played beside it, fails it alike with the same numbers, so it is
not the tiles'). The shots were not taken again after the rebase.
Not played: any node on Vulkan, Sodium or a shader pack beside the tiles, 26.1.2, and 1.21.11 Fabric.

## Lights eased between ticks, and the engine's fixes, 16 Nov 2026

Groups now ease their lights' colour and intensity between ticks (`smooth`), a light's fade is read back (`shown`),
changes a pose asks for wait for the frame's choice, a group's pose no longer keeps a forgotten group alive, a flash's
ticks count from its first drawn frame, and a group takes its settings on any thread until its first light. The play
tests, each node in a client of its own, with two other agents' dev clients running on the machine throughout:

- 1.21.11 NeoForge, every check: all held, the rest skipped for want of a shader pack or Sable. `smooth`: a light set
  from `ff0000` to `0000ff` was handed to the backend as `e0001f` at partial tick 0.12, `b80047` at 0.28, `8a0075` at
  0.46, `5c00a3` at 0.64 and `2e00d1` at 0.82, then `0000ff` from the next tick, each frame's share of blue its partial
  tick; with `luminel:smooth off`, `ff0000` in every frame from the change on; the pad red +100, blue +91, red again
  +100. Played with the easing taken out, it failed with no frame part-way. `timer` 0.28 ms for one light and 0.975 ms
  for 64, the GPU shared with the other clients, so no measure of cost.
- 1.21.1 NeoForge, the smoke checks: all held (red +88, blue +75).
- 26.3 NeoForge, the smoke checks and `smooth`: all held, six frames part-way from `f0000f` at 0.06 to `1a00e5` at
  0.90, and `ff0000` throughout with smoothing off.

Not played: Fabric, 26.1.2, 26.2, Sodium or a shader pack; the smoothing was read frame by frame as handed to the
backend and on the settled picture, not judged by eye in motion.

## Every check on every node, 16 Nov 2026

How: `node tools/playtest.mjs --node <node>`, no check named, on each of the ten nodes, two dev clients at a time, and
on 1.21.1 NeoForge again with `--mods sable` (Sable 2.0.6 with its companion 1.6.0, so beside Veil); no renderer or
shader pack, on the Apple M1 Max (OpenGL 4.1 through Metal on every node, 26.2 and 26.3 among them). First at 0bd8606,
main with the night's spot lights, shadows, line lights, surface colour and gain near the source, tiles, easing between
ticks, Veil-safe shaders and the shader-pack switch; the lights standing in for their blocks' game light (7f9b062 to
f24726b) landed while the last pair played, so every node was played again at f24726b, with the `stand-in` check. At
each commit `./gradlew build`, every node's unit tests among it, and `node tools/audit.mjs` held ("Every jar holds
up"), and `node tools/boot.mjs` booted all ten jars on their servers, Luminel's client half idle on each. The first
pair played beside the boots and another session's client, the machine's load up to 100, so the timer's readings are
no measure of cost.

| Node | 0bd8606: held, skipped, failed | f24726b: held, skipped, failed |
|---|---|---|
| 1.21.1-fabric | 21, 7, 0 | 22, 7, 0 |
| 1.21.1-neoforge | 21, 7, 0 | 22, 7, 0 |
| 1.21.1-neoforge, `--mods sable` | 24, 4, 0 | 25, 4, 0 |
| 1.21.11-fabric | 21, 7, 0 | 22, 7, 0 |
| 1.21.11-neoforge | 21, 7, 0 | 22, 7, 0 |
| 26.1.2-fabric | 21, 7, 0 | 22, 7, 0 |
| 26.1.2-neoforge | 21, 7, 0 | 22, 7, 0 |
| 26.2-fabric | 20, 8, 0 | 21, 8, 0 |
| 26.2-neoforge | 20, 8, 0 | 21, 8, 0 |
| 26.3-fabric | 20, 8, 0 | 21, 8, 0 |
| 26.3-neoforge | 20, 8, 0 | 21, 8, 0 |

Nothing failed, so nothing was played again. Skipped: `packs`, `contract`, `fog` and `bloom` on every row, no shader
pack being in use; `ship-light`, `ship-cabin` and `ship-roof` wherever Sable was not in the run (it is pinned for 1.21.1
NeoForge alone); `timer` on 26.2 and 26.3, whose pass goes untimed on this Mac. Every other check held on every row:
`loads`, `in-world`, `lights`, `moves`, `fades`, `smooth`, `segment`, `spot`, `overlap`, `strength`, `surface`, `cap`,
`sight`, `room`, `walls`, `mounted`, `end`, `cove`, `grey-wall`, `stand-in` (at f24726b), `timer` where timed and
`quiet`, and under Sable the three ship checks. The readings were the same on both loaders of a version and at both
commits, to a unit or two, but for the steps of `fades`, the frames `smooth` was handed and the timer:

| Check | 1.21.1 | 1.21.11 | 26.1.2, 26.2, 26.3 |
|---|---|---|---|
| `lights`, red and blue | +88, +75 | +89, +73 | +89, +71 |
| `moves`, where it went and where it was | +88, 0 | +89, 0 | +89, 0 |
| `segment`, west, middle, east | 91, 120, 91 | 91, 121, 91 | 91, 121, 91 |
| `spot`: a point beside; the spot under, beside; aimed sideways | +24; +91, 0; 0 | the same | the same |
| `overlap`, three warm lights | 233 218 201 | 232 216 205 | 232 216 206 |
| `strength`, the pad and the dark room's floor | +101, +110 | +101, +110 | +101, +110 |
| `surface`: the pad's and lime wool's redness, black's red | +88, +58, +8 | +89, +58, +8 | +89, +58, +8 |
| `cap` and `sight`: drawn of placed, the red light's spot | 256 of 301, +88 | 256 of 301, +89 | 256 of 301, +89 |
| `room`, red and blue; between them | +84, +77; 0 | +84, +77; 0 | +84, +77; 0 |
| `walls`: open, west and east; walled; shadows off | +71, +33; 0; +33 | +72, +33; 0; +33 | +72, +33; 0; +33 |
| `mounted`, under the strip and beside the lamp | +87, +79 | +87, +79 | +88, +79 |
| `end` | +102 | +103 | +103 |
| `cove`, 0.15 and 0.6 blocks up | +78, +50 | +78, +50 | +78, +50 |
| `grey-wall` | +108 to +111 | +107, +108 | +107 to +109 |
| `stand-in`, blueness: game light alone, strip over, standing in | -6, 24, 74 | -9, 22, 82 | -8 to -6, 21 to 23, 84 |
| `timer`, 1 and 64 lights, ms | 0.10 to 0.20, 1.10 to 1.33 | 0.05 to 0.23, 1.05 to 1.30 | 0.11 to 0.28, 1.18 to 1.23 |

The timer's last column is 26.1.2's alone; the walled reading and the one with shadows off are the pad east of the
wall. `fades` read 89, then 57 to 69, 28 to 31 and 0 to 10 a tick apart, and nothing (1 on 1.21.1) from the fifth tick.
`smooth` was handed 22 to 24 frames over the four ticks it watches, five or six of them part-way, each by its partial
tick, and the light as set in every frame with smoothing off. `stand-in` stood in for all five blocks on every node, the
pad's red beside the strip falling from 169 to 178 by the game's light alone to 105 to 107, the game's light worked out
once and not again over five colours, and the pad back as it was once the strip stood in no longer. Under Sable, at
both commits: `ship-light` the deck +89 and 0 where it had been once moved; `ship-cabin` the floor +196 and the pad
outside 0, turned or not; `ship-roof` 0 under the table, +36 past its edge and +126 once it moved; and `quiet` held
beside Veil.

Near their bars, though steady: lime wool in `surface` read +58 in all 22 runs, where it must stay at or under 0.7 of
the pad's +88 or +89 (61.6 or 62.3), so a change of a few units in how either is lit would fail it; it did not move
between runs, loaders, trees or commits, so it is not flaky here. `smooth` was handed only 6 frames, one part-way, on
1.21.11 and 26.1.2 NeoForge in the first round, each the first of its pair, while the other client started (and for
1.21.11 the boots ran too): it needs one frame part-way, so a frame rate much under 20 could fail it with nothing
wrong.

Not played: Sodium, Embeddium, Iris or any shader pack (so `packs`, `contract`, `fog` and `bloom` not at all), Vulkan,
Sable anywhere but 1.21.1 NeoForge, or Veil held as the backend. No screenshots were taken or looked at, and no cost
was measured.

## Posed lights aboard, the frame's own fade, and `smooth` at any frame rate, 16 Nov 2026

Played at 7018bde, other agents' clients running throughout. 1.21.1 NeoForge with Sable, every check: all held, the
four that need a shader pack skipped. `ship-cabin` read the floor +196 and the pad outside 0, turned or not, and again
+196 and 0 with the light given in a pose of the ship in its plot's coordinates (`luminel:pose ship`); before the fix
that pose's light read +77, lit as a light in the open world round the ship, though the nearest ship still kept the
pad outside dark. `ship-light` +89 and 0, `ship-roof` 0, +36 and +126, `timer` 0.072 and 1.346 ms, the rest as in the
table above within a unit or two. 1.21.11 NeoForge, the smoke checks, `fades` and `smooth`: all held, `fades` 89, 57,
31 and then 0 a tick apart, `smooth` ten frames part-way in its first round of two changes.

`smooth` now goes from red to blue and back until a frame part-way is seen, each round's changes a tick later than the
last's. Capped at ten frames a second (`maxFps:10` in the run's options) on 1.21.11 NeoForge it held, two frames
part-way in its second round of two changes; before the changes were spread it failed there every time, twelve changes
and none part-way, each change landing on the first of the two ticks the game runs before each frame. With easing
taken out of `PlacedLight` it failed, twelve changes, 396 frames, none part-way.

`shown()` working the frame's fade out ahead is held by unit tests only; no mod's fallback was watched cross-fading in
game.

## Stand-ins shaded once and given back as they fade, 16 Nov 2026

A light standing in for its blocks' game light is now shaded once a pixel and both grids are read together, and its
blocks' warm light comes back as it fades out, removed, rather than at once.

### Cost, 1.21.11 NeoForge

How: the prototype's world of the scenes in docs/plan.md 5, each seen as the prototype saw it, the dev client's own
window (vsync on), and a scratch build, not committed, that drew either the earlier stand-in shader or this one by a
switch, began the timer's average afresh at each switch and timed a frame every 50 ms rather than every 250. Each
reading was taken 120 ticks after its switch: lights not standing in, then the earlier shader and this one in turn,
four rounds in one session with no other Minecraft client running, medians in ms (the 16 lamps from a second such
session, as the first's last two rounds read every variant slower, those not standing in too):

| | not standing in | before | now |
|---|---|---|---|
| a light-blue strip in a closed room | 1.56 | 3.73 (+2.17) | 3.05 (+1.49) |
| the strip under the night sky | 1.39 | 3.18 (+1.79) | 2.61 (+1.22) |
| three lamps in a closed room | 2.36 | 5.21 (+2.86) | 4.42 (+2.07) |
| 16 lamps filling the screen | 4.22 | 8.10 (+3.87) | 7.07 (+2.84) |

Rounds agreed within 0.25 ms of their medians but for the noted session. Rebased on the cheaper maths each light since
has (d39bb70), a light kept from the sum finding its distance to the stretch again, a third session (the shipped timer
timing a frame every 50 ms, each reading 160 or 200 ticks after its change, so its window held that state alone) read,
standing in against not, four rounds: the room's strip 1.55 to 3.11 ms (+1.56), the strip under the sky 1.41 to 2.64
(+1.24), three lamps 2.18 to 4.55 (+2.37), 16 lamps 4.05 to 7.04 (+2.99), no other client running. The figures
docs/plan.md gave before (+0.35 to +1.23) came from the shipped timer's average over its last 120 timed frames, a
quarter of a second apart, read 10 s after each change, so each held 20 s of the frames before it; read so, consecutive
variants came out within a few microseconds of one another whatever they drew. Along the way, in sessions alike (the
first two with other sessions' clients running): reading both grids once and summing how far each light reaches before
shading any, the lights still shaded twice, cut the closed room's strip from +1.41 to +0.92 but not the 16 lamps (+4.13
to +4.66); shading only until enough cut the 16 lamps to +3.13; keeping what the first four shaded deliver as whole
colours, +3.32 and +3.48 against +3.45 and +3.87 before; keeping 16 shares in an array, +5.64; 16 shares four to a
vector, +2.84. Timed with the GPU kept busy (the frame rate unlimited, or the quad drawn eight times a frame) the
variants could not be told apart, the repeated unblended quads seemingly drawn once. Shadows off cut the closed room's
strip by about 0.5 ms standing in or not, so shading is not what is left: a pixel the stand-in lights reach reads the
nine blocks of both grids and eight lightmap colours, where in the game's dim night light a pixel not standing in reads
one block. The +0.2 ms aimed at is not met.

The picture: each scene shot 1280 wide standing in under both shaders, the lightmap's block light flicker held still by
the scratch build (it moved every pixel lit by a block by up to 11 of 255 between shots), and the rain stopped, differs
by 1 of 255 at most, in 1 (the strip under the sky) to 151 (the 16 lamps) of 920,320 pixels.

### The play tests

Each node in a client of its own, no other client running but the noted:

- 1.21.11 NeoForge, `stand-in stand-in-fade surface strength grey-wall walls quiet`: all held. `stand-in`: blueness
  beside the strip -9 by the game's light alone, +21 to +22 with the strip over it, +82 standing in (red 178, 198,
  106). `stand-in-fade`: the strip handed standing in for its 7 blocks on every frame of its fade (four frames at
  about 20 frames a second, 16 at 60), and the pad beside it, a tick apart, red 106 standing in, then 120, 155, 175,
  176 against 178 alone. With the blocks let go at once, as before, both failed: no frame of the fade handed standing
  in, and the samples 105, 190, 182, 176, the second redder than the game's light alone (180), under the fading blue.
- 1.21.1 NeoForge, the same checks: all held; `stand-in` +74, red 105; `stand-in-fade` 106, 125, 152, 170 against
  169. With Sable 2.0.6 and Veil 4.3.2: all held, the log quiet, once the shader wrote `+= 1` for two increments:
  Veil writes `at++;` standing as a statement out again without its semicolon, and failed to compile the stand-in
  shader until then.
- 26.3 NeoForge, the same checks: all held; `stand-in` +84, red 106; `stand-in-fade` 106, 136, 154, 177 against 178,
  and 107, 125, 152, 179 against 176 on a second run.

Played again once rebased on d39bb70's light maths, the same checks on the same nodes (1.21.1 with and without Sable):
all held, the log quiet with Veil; `stand-in-fade` on 1.21.11 106, 119, 155, 176 against 176, on 1.21.1 105, 126,
148, 170 against 170 with Sable, on 26.3 106, 119, 154, 174 against 178.

Not played: Fabric, 26.1.2, 26.2, Sodium or a shader pack; a light taking its blocks over as it fades in was checked by
the unit tests (`StandInsKeptTest`) and not in game; the cost was measured on 1.21.11 alone; the out-of-range count of
the status was unit-tested, not read in game.

## A glow already in the picture, 16 Nov 2026

A consumer's halo, cross-faded with its light by `shown`, flashed as the light came back past the cap on 1.21.11 and
26.3. Played by hand through Blockpilot on 1.21.11, 26.3 and 1.21.1 NeoForge, each in a client of its own, no other
running: at midnight, grey concrete, light blocks of level 12 in five cells in a row, a red strip of reach 12 along
them facing up and standing in, and beside it a red text display lying flat on the floor at full brightness, its
background 40% opaque, which every tree draws before the pass. The floor 0.3 blocks from the strip, under the display,
its red of 255, with the display's opacity at a share of that 40% and the strip's intensity:

| 1.21.11 | display whole | 0.75 | 0.5 | 0.25 | none |
|---|---|---|---|---|---|
| no light | 130 | 110 | 89 | 70 | 49 |
| intensity 0.25 | 145 | 132 | 117 | 104 | 71 |
| 0.5 | 167 | 159 | 149 | 141 | 94 |
| 0.75 | 196 | 191 | 185 | 180 | 117 |
| 1 | 247 | 242 | 237 | 232 | 149 |

So a cross-fade's steps read 130, 132, 149, 180 and then 149, the fourth past both ends, and a quarter of the display,
which adds 21 by itself, adds 83 under the whole light. 26.3 read the same within 2 throughout (131, 132, 150, 180,
150), and so did 1.21.1 (129, 129, 148, 181, 149): where a glow lies under the pass no tree differs. Not standing in,
the light alone reads 179 and reaches 255 under a display only 17% opaque. docs/plan.md 5 says why the pass cannot
tell the glow from a surface, and docs/guide.md 7 where a mod draws it instead.

Not played: a glow drawn after the pass, which no script can place; 26.1.2 and 26.2; Fabric; a real fade, the steps
above being held still.

## Warm white standing in, and strips in corners, 16 Nov 2026

Played on 1.21.11, 26.3 and 1.21.1 NeoForge, and 1.21.1 again with Sable 2.0.6 and its Veil 4.3.2 (`--mods sable`),
each in a client of its own, one at a time: `stand-in stand-in-warm stand-in-fade surface grey-wall cove end corner
quiet`, all held on each, the log quiet with Veil. Another agent's clients may have run beside them; no cost was
measured.

The strip of `stand-in` (reach 12, facing up, on light blocks of level 12, white concrete at midnight), the pad one,
two and three blocks beside it, read through a scratch check since removed. On 1.21.11, before the fix and after:

| 1.21.11 NeoForge | one block | two | three |
|---|---|---|---|
| the night alone | 57 59 104 | | |
| the game's light alone | 176 162 160 | 164 147 145 | 153 134 137 |
| warm white (FFE2B0) alone, its blocks gone | 158 151 168 | 109 106 137 | 88 88 124 |
| warm white standing in, before | 182 173 183 | 161 155 174 | 150 144 168 |
| warm white standing in, now | 182 168 158 | 162 146 144 | 150 133 136 |
| light blue (60C8FF) standing in, before; now | 106 161 215; 106 161 216 | 99 145 200; 99 145 201 | 94 135 192; 94 136 193 |
| red (FF0000) standing in, before; now | 182 59 104; 180 59 104 | 161 59 104; 160 59 104 | 150 59 104; 149 59 104 |
| not standing in, before; now: warm white | 231 219 205; 231 219 205 | 195 179 171; 195 179 171 | 173 155 153; 173 155 153 |
| light blue | 198 214 227; 197 213 226 | 177 177 184; 176 176 183 | 161 154 161; 160 153 161 |

The game's light alone moved by up to 3 between readings as the lightmap flickers (174 to 178 red a block off), and
so does anything over it. Now, on the other trees: 26.3 the game's light 176 164 163, 164 151 153, 152 140 146, warm
white standing in 183 171 161, 162 151 151, 151 140 145, light blue 106 161 217, red 182 59 107; 1.21.1 the game's
light 171 165 162, 159 151 149, 147 138 139, warm white 177 170 160, 156 149 146, 144 136 137, light blue 105 156 205,
red 177 62 97, and the same within 2 with Sable. `stand-in-warm`, red over blue beside the strip, standing in against
the game's light alone: +24 against +15 on 1.21.11 (-2 against +16 before the fix, failing), +22 against +12 on 26.3,
+18 against +9 on 1.21.1 and +17 against +9 with Sable. Three blocks off the warm-white strip reads 1 or 2 less warm
than the game's light on each tree, and its red 3 or 4 under it, as it did before.

`corner`, the redness of white concrete 0.1, 0.3 and 0.9 blocks from the edge on each surface beside a red strip
flush in it, facing diagonally out: before the fix, on 1.21.11, +70, +84, +31 at a ceiling's edge and +69, +83, +31
in a corner of two walls, both failing; now +83, +70, +30 at a wall's foot, a ceiling's edge and a corner of two
walls, within 1 on every surface and tree. `cove` reads +78 and +50 as before, `end` +102 to +103, `grey-wall` +107
to +110.

The shots (the three corners, `cove`, `end`, `grey-wall`, `stand-in`, `stand-in-warm`, each node): before, a corner
strip showed two red bands a quarter of a block either side of a dimmer edge; now one glow, brightest along the edge
and fading away over both surfaces, alike on the three trees. The warm-white strip's pool was lavender, the strip's
core white; now it is cream by the strip and fades into the night's blue, the core a pale yellow. The light-blue
pool, `cove`, `end` and `grey-wall` look as they did.

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; a closed room, where the game's light shows its own
hue and the change should do nothing; warm white beside a torch or over coloured blocks; several stand-in lights of
different hues on one pixel; the pass's cost, which gains a few operations for each stand-in light of a pixel.

## A strip's own housing, 16 Nov 2026

Played on 1.21.11, 26.3 and 1.21.1 NeoForge (1.21.1 with Sable 2.0.6 and its Veil 4.3.2), one at a time: `lights
segment housing cove corner end mounted walls grey-wall stand-in stand-in-warm quiet`, all held on each, the log quiet
with Veil. No cost was measured; the shader gains a dot product and a clamp a light.

`housing`, a red strip under a row of white carpet: the carpet's top +0 on each tree, the pad beside it +85; with the
lift given to every surface turned the strip's way (played on 1.21.11 as the control) the carpet's top +165, failing.
Every other reading is as before within 1: `cove` +78 and +50, `corner` +83, +70, +30, `end` +102 to +103,
`mounted` +87 to +88 and +79, `grey-wall` +108 to +110, `stand-in-warm` +17 to +24 red over blue.

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; a strip whose line lies exactly on its housing's top,
which is lit as the surface it lies on.

## The wall behind a facing stand-in strip, 16 Nov 2026

A pink strip (FF3AA0, reach 12) before a white concrete wall, facing away from it, standing in for light blocks of
level 12 in its cells, the wall read at 52 spots in four rows, face on and askew (`stand-in-facing`): the least pink
of a spot, its red and blue over its green as a share of its brightest channel, and the most a channel steps between
neighbours in a row. On 1.21.11 NeoForge, by the strip's distance from the wall, before the fix and after:

| blocks from the wall | 0.45 | 0.49 | 0.5 | 0.51 | 0.55 |
|---|---|---|---|---|---|
| before: least pink, face on; askew | 0.51; 0.51 | 0.5; 0.5 | 0.11; 0.22 | 0.03; 0.02 | 0.02; 0.02 |
| before: most step, face on; askew | 3; 2 | 3; 2 | 3; 29 | 4; 4 | 4; 4 |
| now: least pink | 0.51; 0.51 | | 0.51; 0.51 | 0.51; 0.5 | 0.5; 0.5 |
| now: most step | 3; 3 | | 3; 3 | 3; 3 | 3; 3 |

Before, the screenshots at 0.5 showed the warm game light in bands along the wall face on and in stripes down it
askew; now the wall is evenly pink in both. At 0.5, now, on 26.3 NeoForge 0.51 and 0.5, within 3; on 1.21.1 NeoForge
with Sable 2.0.6 and its Veil 4.3.2 0.48 and 0.48, within 3 and 2. `stand-in stand-in-fade stand-in-warm housing cove
corner end mounted grey-wall spot quiet` held on all three beside it, their readings as before within 2. A blue spot
light standing in, aimed down from 2.5 blocks in a cone of 20 and 40 degrees, was looked at once on 1.21.11: the warm
light turns blue smoothly across the cone's edge.

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; the cost of the pixels behind such a light, which are
now shaded. Other agents' clients ran beside these.

## A glow from the announced moment, 16 Nov 2026

`glow` on eight of the ten nodes (not 26.1.2 NeoForge or 26.2 Fabric), other agents' clients running beside: a red
translucent square on the pad, drawn from `LuminelApi.afterLights` at `1 - shown()` of a red light over it, read a
tick apart as the light fades in. It held on each, the redness of the spot over the bare pad:

| | glow | light | crossing | drawn under the light |
|---|---|---|---|---|
| 1.21.1 NeoForge | +87 | +88 | 88 88 88 88 89 | 88 87 91 95 89 |
| 1.21.1 Fabric | +87 | +88 | 88 81 82 88 89 | 88 88 91 93 89 |
| 1.21.11 NeoForge | +89 | +89 | 89 83 83 89 89 | 89 108 92 93 89 |
| 1.21.11 Fabric | +89 | +89 | 89 82 82 89 89 | 89 89 91 89 89 |
| 26.1.2 Fabric | +90 | +89 | 89 83 82 89 89 | 89 89 90 89 89 |
| 26.2 NeoForge | +90 | +89 | 89 83 82 89 89 | 89 88 91 89 89 |
| 26.3 NeoForge | +90 | +89 | 89 84 84 84 89 | 89 89 91 89 89 |
| 26.3 Fabric | +90 | +89 | 89 83 82 89 89 | 89 89 91 89 89 |

Under Complementary with the lights drawn over the pack's picture, where the moment comes once the level is drawn:
1.21.1 NeoForge glow +90, light +74, crossing 90 80 75 75 74; 1.21.11 Fabric +90, +75, crossing 90 90 74 75 75.

The shots show the square on every tree's way of drawing at once. The control, the same glow drawn just before the
backend draws, passes the redder of the two by 2 to 19: a tick's sample often misses the flash, and this glow is far
weaker a case than a halo by a strip (the section "A glow already in the picture"), so the check judges only that
the glow from the moment never passes it. Under the pack on 1.21.1 the control's glow did not show at all (0 27 49
74), not looked into.

Not played: 26.1.2 NeoForge and 26.2 Fabric; Sodium alone; Veil or a pack declaring the contract, where the status says
the moment is not announced and the check skips; a mod's real halo by a strip; a listener that throws, held by a unit
test.

## A lamp on a Create contraption, 16 Nov 2026

`contraption` on 1.21.1 NeoForge with Create 6.0.10 (`--mods create`), our renderer, other agents' clients running:
the lamp at the end of the arm read +102 where the arm rested and +102 where it rested after turning on, 4.6 blocks
off, the place it left 0. Under `--backend none` it failed, +0 and +0. The two shots show the red pool on the arm's
end at both places, the slime of the arm lit beside it, the pad beneath dark.

Not played: a contraption while it moves, read frame by frame; pistons, gantries, minecarts and trains, whose
transform is the same call; Create with Veil's backend, Sodium or a shader pack; Create beside Sable; a mod's own
lamp compiled against Create.

## Spot lights in the shader-pack contract, 16 Nov 2026

`spot contract fog bloom` under each pack declaring the contract, version 2 of which hands a spot light's cones to the
pack (docs/shader-packs.md), other agents' clients running; Photon and MakeUp as patched by Luminel for Shader Packs.
Under the spot: its redness; beside: the pad 2.5 blocks off, outside its cone, against what the point gives there.

| Node | Pack | Under the spot | Beside, spot and point | `contract` | Fog, near and far | Bloom |
|---|---|---|---|---|---|---|
| 1.21.11-neoforge | test pack | +187 | 18, +109 | +187 | +187, +0 | +18 |
| 1.21.11-neoforge | Photon v1.4 | +135 | 0, +85 | +135 | +135, +52 | skipped |
| 1.21.11-neoforge | MakeUp 9.6 | +127 | 0, +104 | +127 | +127, +16 | skipped |
| 1.21.1-neoforge | test pack | +184 | 17, +108 | +184 | +184, +0 | +17 |

Beside the spot under the test pack is its pool's bloom, which the check allows below a quarter of the point's. With
the test pack's include reading no cone `spot` failed: beside +109, aimed sideways +186. The shots show a small round
pool under each pack, the test pack's ringed by its bloom, Photon's and MakeUp's ending at its edge. Photon's fog
check fails at a render distance of 16 chunks (+76 kept from 253 blocks; its point light has no cone), and holds at
12. With our renderer, `lights spot` held on 26.3 NeoForge (spot +91, beside 0) and `lights spot quiet` on 1.21.1
NeoForge with Sable's Veil (+91, beside 0, the log quiet).

Not played: Fabric, 26.x under a pack, the include's cost in a pack's frame, a pack still holding version 1's include.

## A glowing block's own faces, 16 Nov 2026

The fourteen glowing blocks of the `block-lights` scene, two apart on the pad at midnight, under the built-in pack,
shot before the fix and after on 1.21.11, 26.3 and 1.21.1 NeoForge: before, glowstone, the sea lantern, the
froglights and shroomlight read pale and flat, their tops recoloured to the mix of every stand-in light in reach and
their faces turned to other lamps lit nearly white, and the lanterns glowed in their own light; after, every block
reads as with the pack off, the pools round them in the lights' colours as before. A glowstone's top and south face,
the mean of a patch of each:

| Node | top: pack off, before, after | south face: pack off, before, after |
|---|---|---|
| 1.21.11 NeoForge | 169 130 84, 145 114 87, 169 130 84 | 133 101 64, 223 196 147, 133 101 64 |
| 26.3 NeoForge | 171 131 85, 122 103 91, 171 131 85 | 135 102 65, 223 199 151, 135 102 65 |
| 1.21.1 NeoForge | 172 133 85, 149 120 86, 172 133 85 | 134 101 64, 224 197 143, 134 101 64 |

On 1.21.11 a lone glowstone with a light of its own colour (FFD27A) standing in moved its top only from 159 117 76
to 159 105 66; with a soul lantern, a sea lantern and a verdant froglight three blocks off, to 132 110 81. Leaving
the faces' game light alone but still adding the other stand-in lights' light kept the tops and lit the scene's
glowstone's south face to 243 220 163.

`own-glow`, the most a channel of each block's top moved and the pad beside each, its blueness:

| Node | glowstone | sea lantern |
|---|---|---|
| 1.21.11 NeoForge | 0, +73 | 0, +102 |
| 26.3 NeoForge | 0, +78 | 1, +100 |
| 1.21.1 NeoForge, Sable 2.0.6 | 0, +71 | 2, +91 |

Before the fix it read 76 and 94 on 1.21.1 (80 and 100 on 26.3, 79 and 98 on 1.21.11, with both blocks on the pad).
`loads in-world lights stand-in stand-in-fade stand-in-warm stand-in-facing housing mounted own-glow block-lights
quiet` held on all three, 1.21.1 with Sable 2.0.6 and its Veil 4.3.2, the log quiet; their readings as before
within 2 (`stand-in` blueness 82, 84 and 74, `housing` +0 and +85, `mounted` +87 and +79).

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; the cost, not timed, other agents' clients running
beside; glow lichen, whose face should land in the block it grows on and so still be recoloured.

## Item and entity lights, 16 Nov 2026

`entity-lights` (docs/plan.md 9), with `loads in-world lights block-lights own-glow quiet`, all held. The pad 1.2
blocks east of the thing lit, at midnight; the lights are the check's own pack's, a stick blue and an armour stand
red, both of reach 5, but for the first column, the built-in pack's soul torch, its blue over its red without the
pack and with it:

| Node | soul torch held | stick held, either hand | armour stand, then moved 7 east | stick dropped |
|---|---|---|---|---|
| 1.21.11 NeoForge | 47, 122 | +81 | +97, then +114 there and 0 where it was | +67 |
| 26.3 NeoForge | 50, 124 | +80 | +97, +114 and 0 | +66 |
| 1.21.1 NeoForge | 37, 116 | +84 | +96, +112 and 0 | +69 |
| 1.21.11 Fabric | 47, 122 | +81 | +97, +114 and 0 | +67 |

The spot 5.5 blocks east, past the reach, read 0 throughout; with the item put away or the packs off no light was
placed and the pad read as before. Under `--backend none` on 1.21.11 NeoForge every reading was 0 and the check failed.

The scene (`--shots`), on the three NeoForge nodes: the player with a torch, a blaze, a magma cube, a burning zombie,
an allay, a glow squid in a pool one block deep and a dropped glowstone, torch and soul torch. Pack off, the pad is
the night's dark blue and only the mobs' own textures glow. Pack on, nine lights are placed and each has its pool:
warm round the player, the blaze, the zombie and the two warm items, red under the magma cube, pale blue under the
allay and the soul torch, turquoise on the pool's floor and walls round the squid; the mobs and the player are lit
by each other's light too. From the player's own eyes the pad before them is lit and the hand is not drawn (`hud=off`),
so whether the first-person hand takes the light was not seen; it is drawn after the lights and should not.

Cost and shadows are in docs/plan.md 9. Not played: 26.1.2 and 26.2, the other Fabric nodes, Sodium, a shader pack,
Sable, LambDynamicLights beside it, a wall between a lit entity and the floor, a projectile in flight, a sprinting
player frame by frame.

## A dim room's textures, 16 Nov 2026

A closed room of blackstone, 9 by 9 by 4 inside, at midnight, a strip on each wall two blocks up (FF0000, 00FF00,
0000FF, FF00FF, reach 8, intensity 0.6, facing in) over light blocks of a level in its cells, shot from inside on
26.3 Fabric and NeoForge, 1.21.11 NeoForge and 1.21.1 NeoForge with Sable 2.0.6. Before, at level 4 the room read as
a bright flat fog, standing in or not, and at level 12 as blackstone; after, at level 4 and at 0 as at level 12. The
floor and a wall, brightness of 255 and contrast (deviation over mean), 26.3 Fabric, the others within 0.02 and 1:

| | game's light alone | strips, before | strips, after |
|---|---|---|---|
| level 4, floor | 3.7, 0.38 | 35.6, 0.10 | 10.7, 0.38 |
| level 4, wall | 4.3, 0.42 | 45.4, 0.26 | 12.2, 0.41 |
| level 12, floor, standing in | 16.6, 0.38 | 13.5, 0.37 | 13.5, 0.37 |
| level 0, floor | 3.7, 0.38 | not shot | 10.7, 0.38 |
| level 0, floor, Moody | 1.6, 0.33 | not shot | 8.8, 0.37 |

Warm-white strips (FFE2B0) at level 4 lost the floor's texture alike before (0.04). Stone bricks at level 4, after:
floor 0.15 to 0.17 against 0.14 to 0.16, wall 0.27 to 0.28 against 0.25 to 0.27. Under the Darkness effect, where
the surface is taken for a mid grey, the blackstone floor read 13.1, 0.11 in the dark of the pulse and 8.7, 0.37 out
of it.

A lone red strip (FF0000) on the east wall of the same room in stone, its pool on the wall 0.8 blocks under it:

| | level 4: game, not standing in, standing in | level 12 |
|---|---|---|
| 26.3 | 21 19 16, 97 20 16, 84 7 7 | 61 54 41, 133 53 41, 99 7 7 |
| 1.21.11 NeoForge | 21 17 13, 97 16 13, 84 7 7 | 61 54 43, 133 53 41, 99 7 7 |
| 1.21.1 NeoForge | 19 15 12, 95 16 12, 84 7 7 | 58 54 45, 131 53 45, 97 7 7 |

The 7 7 7 left is the wall by the game's least light, no block's (3 3 3 at Moody, 11 11 11 at the brightest setting,
the pool 88 3 3 and 111 11 11). A cyan strip (00FFFF) standing in left the pool 7 84 84 at level 5 and 7 98 98 at
level 12: no red beyond that least light. With 324 light blocks of level 4 in the room and a red strip through each
row, 256 stood in for, the floor read 182 12 12 by the camera and 189 29 25 at the far end.

A blue lamp (reach 3, 1.5 blocks up) in a closed red wool room, the floor under it, on 1.21.11 NeoForge: 16 4 3 by
the game's light alone; before 30 32 114 (blueness +90); with the wool's hue taken in the dark too, 29 20 64 (+46);
as committed, its brightness alone in dim light, 29 31 113 (+89). Grey concrete with one light block of level 5 at
a wall's foot, so that the game's light falls a level a block along it, under a red light, the floor 0.15 blocks
from the wall read 0.12 blocks either side of the edge from level 3 to 2: 48 and 39 with a block without light
counted solid by each face's own block (the wall over it 49 and 36, a seam in the shot), 48 and 46 by the corner's
four (the wall 49 and 43, no seam). Plain grey concrete so dim (5 to 10 of 255) shows faint contours under the
light, where the game's light crosses a step of the 8-bit picture.

`dim-room` failed before on every node (contrast 0.02 to 0.15, brightness 46 to 48 at levels 0 to 4) and holds now.
`dim-room room strength surface stand-in stand-in-warm stand-in-fade stand-in-facing own-glow grey-wall housing
block-lights quiet` held on 1.21.11 NeoForge, 26.3 NeoForge and 1.21.1 NeoForge with Sable 2.0.6 and its Veil
4.3.2, the log quiet: `strength` the pad +101 and the dark room's white floor +110, `surface` +58 and +8,
`grey-wall` +108, `room` +84 and +77, the red wool room's lamp +89 and the wall's foot 48 and 44 to 50 and 45 on
all three. `dim-room`'s blackstone read at most 1.1 brighter at a lower level (12.4 at level 4 against 11.3 at 6, at
Moody on 1.21.1), where its hue comes to count and takes a little of the red. docs/images/room.jpg was shot again
on 1.21.11 NeoForge, the room rebuilt (birch planks, a smooth stone floor, four white concrete pillars), as the old
gate lit its walls flat.

Not played: 26.1.2 and 26.2, and Fabric but for the rooms above on 26.3; Sodium or a shader pack. The cost was
timed on 1.21.11 with another client running beside, before the face's first read was taken out (docs/plan.md 5). At
Moody with no game light, blackstone's own picture holds 0 to 2 of 255 and shows under a light in those steps, its
darkest texels black.

## The game's fog, 17 Nov 2026

Our renderer's light, added to the finished picture, stood out of the game's fog; each pixel's light is now fogged
as the game fogged the surface under it (docs/plan.md 5). Read on the white pad under a red light of reach 3, the
camera straight over it, on 1.21.11 NeoForge, unfogged then fogged:

| Scene | Unfogged | Fogged | The fog lets through |
| --- | --- | --- | --- |
| Water, from 3, 6, 10, 12 blocks | +96, +96, +97, +97 | +63, +54, +42, +36 | 66, 56, 44, 38% |
| Noon, from 95, 97, 99% of 12 chunks | +34, +35, +34 | +17, +11, +4 | 52, 31, 10% |
| Midnight, from 95, 97, 99% | +69, +45, +22 | +44, +27, +8 | 52, 31, 10% of +88 |
| Blindness, from 2, 3, 4 blocks | +90, +61, +26 | +71, +47, +23 | 80, 53, 27% of +88 |
| The nether, from 30, 50, 70, 90 blocks | +93, +95, +99, +99 | +69, +47, +27, +6 | 78, 56, 33, 11% of +90 |

`game-fog` held on 1.21.11 NeoForge (water +63 and +36, blindness +71, +47 and 0, noon +34 and +11), 26.3 NeoForge
(the same but noon +32 and +11 from 248 blocks) and 1.21.1 NeoForge with Sable 2.0.6 and its Veil 4.3.2, the log
quiet (water +69 and +31, blindness +79 and +48, its fog easing in; noon +40 and +9 from 186 blocks), and failed on
each under `--game-fog off` (water +96 and +97). A light-blue strip standing in for its blocks read through blindness
the fog's share of its colour in clear air (26.3: 83,127,171 from 2 blocks against 106,160,217), where unfogged it
read 91,145,198. Every other check of light played beside it held on the three nodes, the ship checks on 1.21.1.

Not played: the end, lava, powder snow, darkness (its fog pulses, so two readings do not compare), a
biome's thick fog, rain; 26.1.2 and 26.2, Fabric, Sodium. The cost was not measured cleanly: with other clients
running the timer read 0.5 to 0.8 ms for one light and for 64 alike, fogged or not.

## A wall a dim stand-in strip grazes, 17 Nov 2026

A cyan strip (24A89C, reach 9) along the edge of a white concrete wall and a plank ceiling in the closed room, a
tenth of a block from both (a sixteenth below), facing down and out of the edge, standing in for light blocks of level 9
in its cells: the wall 0.6, 1.3 and 2 blocks under its line, with its red over green, each above the wall's reading in
the dark (15 15 15), where the colour's own is 0.21 (`stand-in-graze`). On 26.3 NeoForge, by the game's light alone
91 81 57, 98 87 61 and 87 78 55, by the strip's intensity:

| intensity | 1 | 0.5 | 0.3 | 0.2 | 0.1 | 0.05 |
|---|---|---|---|---|---|---|
| before, 1.3 under: colour, red over green | 35 106 100, 0.22 | 34 103 97, 0.22 | 45 99 90, 0.36 | 61 95 82, 0.57 | 79 92 72, 0.83 | 90 91 68, 0.99 |

Before, at 0.2, the three heights read 53 90 79 (0.52), 60 95 81 (0.57) and 55 84 71 (0.58): as bright as the game's
light, about half of it left warm, the same down the wall. Now, at 0.2 and at full:

| | 0.6 under | 1.3 under | 2 under |
|---|---|---|---|
| 26.3 NeoForge, 0.2 | 30 94 88 (0.21) | 33 100 94 (0.21) | 30 88 84 (0.21) |
| 26.3 NeoForge, full | 35 116 110 (0.21) | 35 106 100 (0.21) | 31 92 87 (0.21) |
| 1.21.11 NeoForge, 0.2 | 32 96 91 (0.21) | 34 102 97 (0.21) | 31 91 87 (0.21) |
| 1.21.11 NeoForge, full | 36 117 111 (0.21) | 36 108 102 (0.22) | 32 94 89 (0.21) |
| 1.21.1 NeoForge with Sable, 0.2 | 31 92 87 (0.21) | 33 97 92 (0.21) | 30 86 82 (0.21) |
| 1.21.1 NeoForge with Sable, full | 35 116 109 (0.21) | 35 103 97 (0.22) | 31 89 84 (0.21) |

The screenshot at 0.2 showed the wall and the floor a grey green before and the strip's cyan now, no brighter.

`loads in-world lights stand-in stand-in-warm stand-in-fade stand-in-facing stand-in-graze own-glow housing corner
cove dim-room block-lights quiet` held on 1.21.11 NeoForge, 26.3 NeoForge and 1.21.1 NeoForge with Sable 2.0.6 and
its Veil 4.3.2, the log quiet, their readings as before: `stand-in-fade` red 107 107 154 154 178 a tick apart,
`stand-in-facing` pink 0.5 within 3. With all three clients playing at once, `own-glow` on 1.21.1 read the pad
beside the sea lantern before the light without its block was worked out (-16); played alone it held (+71, +91).

With the strip a sixteenth of a block from both faces, as a corner strip lies, where the check now plays it, at 0.2
and at full: 26.3 NeoForge 34 102 96 and 35 106 100, 1.21.11 NeoForge 35 104 99 and 35 107 101, 1.3 under, 0.21 to
0.22 at all three heights; at full it read 0.21 there with the old hold too, and with soul lanterns, glow lichen or
end rods for the light blocks (26.3).

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; a light dimmer than a 64th of full strength, which
lets the game light's own hue back; cost, which the change does not touch. `stand-in-graze` was seen to fail before
on 26.3 only. Other agents' clients ran beside these.

## A stand-in light's own block from its first frame, 17 Nov 2026

`stand-in-first`: a lit candle cake on the pad, a red point light of reach 6 a quarter block over its icing, in the
cake's block, standing in, placed and removed every four ticks, eight times; the icing and the pad 1.5 blocks east
read every tick. Before, on 1.21.11 NeoForge (three ticks each way), the icing's red, 101 by the game's light alone,
read 102 132 185 placed then 185 129 101 removed while the second grid was being read whole, and 120 to 137 for one
tick on five of the seven placements after. Now:

| | the icing, every tick of eight rounds | the pad beside, a round |
|---|---|---|
| 1.21.11 NeoForge | 100 to 103 | 63 75 97 107 107 79 72 62 |
| 26.3 NeoForge | 98 to 100 | 62 74 94 106 106 82 72 62 |
| 1.21.1 NeoForge with Sable | 100 to 101 | 63 82 97 116 116 100 79 65 |

The pad beside the cake fades in and out over its three ticks as any light's does. The screenshot showed the cake as
the game lights it in a red pool. `stand-in-first own-glow stand-in stand-in-warm stand-in-fade stand-in-facing
stand-in-graze housing corner cove dim-room game-fog quiet` held on all three, 1.21.1 with Sable 2.0.6 and its Veil
4.3.2, the log quiet: `stand-in-fade` red 106 135 154 171 177 on 1.21.11, 105 118 152 170 176 on 26.3 and 105 123
144 168 on 1.21.1.

Not played: Fabric, 26.1.2 and 26.2; Sodium or a shader pack; a light resting after two moves in a second, which
the unit test covers; cost. The machine was under other agents' clients and builds throughout (load 85 to 175).

## Quads at the moment after the lights, 17 Nov 2026

A mod's glow is now quads of the frame Luminel announces (`LitFrame.quads`, docs/plan.md 3), drawn by Luminel after
the last mod's call. The play tests' glow, a red square two blocks wide at 35%, is one such quad; `glow` crosses it
with a red light fading in, and `glow-fog` reads four of them through the fogs `game-fog` reads its pool through.
Redness of the pad under the glow, over the bare pad's:

| | `glow`: glow, light, crossing | Water, 3 and 12 blocks | Blindness, 2, 3, 10 | Noon, near and far |
| --- | --- | --- | --- | --- |
| 1.21.11 NeoForge | +88, +88, 88 81 82 88 | +56, +33 | +68, +44, 0 | +82, +29 |
| 26.3 NeoForge | +88, +88, 88 88 88 88 | +56, +33 | +68, +44, 0 | +82, +30 |
| 1.21.1 NeoForge, Sable 2.0.6 | +88, +88, 88 88 88 89 | +61, +28 | +75, +44, 0 | +82, +22 |

Under `--game-fog off` on 1.21.11 `glow-fog` failed: water +85 and +86, blindness +88, +85 and +81, noon +83 near
and +93 far. Far is 186 blocks. With the windows covered the game drew few frames a tick, so most samples of the
crossing fell outside the three ticks of the fade (26.3's all did). The screenshots show the square on the pad as
before, dim under the water and nearly gone at noon from far off. Added instead of blended
(`frame.additiveQuads()`), the same square dimmed no channel of the pad: 60,62,97 bare, 128,51,69 blended and
149,73,103 added on 1.21.11, and likewise on 26.3 and 1.21.1 (145,70,113 and 145,70,110 added).

`glow` and `glow-fog` held too on 26.2 and 26.1.2 NeoForge and 1.21.11 Fabric (from 248 blocks at noon, at their 16
chunks, +0), the smoke checks beside them, and on 1.21.1 `quiet` with Sable's Veil.

Light on translucent blocks, asked by a consumer drawing ghost previews: a platform of white stained glass six
blocks over the ground under a red light of reach 3, nothing else in its reach, read from above, and the same in
white concrete. On 1.21.1 and 1.21.11 the glass stayed as it was (+0.0; concrete +88 and +89): translucent terrain is
drawn after our pass, and so is whatever a mod draws after it. On 26.3 the glass was lit (+85; concrete +89): the
pass follows the whole main pass and lights whatever wrote depth in it. A mod's own translucent geometry was not
played; by the same order it is unlit on 1.21.x, and on 26.3 lit where it writes depth and, where it does not, takes
the light of the surface behind it.

Cost, with no light placed, the glow's squares seen from 48 blocks up, other agents' clients running and these
clients' windows covered (about 30 frames a second on 1.21.11 and 26.3, 225 on 1.21.1), so rough; the processor's
time to upload and draw by `System.nanoTime` over runs of 100 frames (1.21.1's with that timer's settling in it),
the GPU's by the pass's timer put round the draw for the reading:

| quads | 0 | 1 | 256 | 8,192 |
| --- | --- | --- | --- | --- |
| 1.21.11, upload and draw, ms | none | 0.06 | 0.04 | 0.05 |
| 26.3, upload and draw, ms | none | 0.03 | 0.03 | 0.05 |
| 1.21.1, upload and draw, ms | none | 0.05 | 0.06 | 0.18 |
| 1.21.11, GPU, ms | none | -0.03 to 0.03 | -0.02 | 0.04 to 0.09 |
| 1.21.1, GPU, ms | none | 0.01 to 0.02 | -0.03 to 0.00 | 0.04 |

The GPU's readings lie within the timer's error of nothing; 26.3 had no GPU timer on this device. A frame with the
call and no quad cost 0.003 to 0.01 ms. The play test's own 32,768 calls of `corner` for 8,192 quads took 0.3 to 1.0
ms a frame, and 0.03 to 0.05 for 256.

Not played: 26.3 and 1.21.1 Fabric, Sodium, a shader pack with `drawUnderShaderPacks` (the quads go unfogged
there, by the game's position-colour shader); lava, powder snow; a clean cost, with one client and its window in
front.


## Quads back to front, 17 Nov 2026

Mods' quads are drawn back to front (docs/plan.md 3). `glow` now also lays a square a block over its own, added first
as a mod adds its nearest: pure blue over pure red, then the colours swapped. The pad under them, red green blue,
from the camera ten blocks up:

| | Blue above red | Red above blue | Bluer, blue less red |
| --- | --- | --- | --- |
| 1.21.11 NeoForge | 82,26,133 | 112,26,102 | +61 |
| 26.3 NeoForge | 82,26,134 | 112,26,103 | +61 |
| 1.21.1 NeoForge | 83,26,130 | 114,26,99 | +62 |
| 1.21.11, drawn in the order added | 112,26,102 | 82,26,133 | -61 |

The difference is the squares' alpha squared times the 510 between pure blue and pure red, +62 either way round. The
shots show the nearer blue square's rim round a purple overlap on 1.21.11 and 1.21.1. The rest of `glow` and
`glow-fog` read as before: on 1.21.11 and 26.3 the glow +88, the light +88, water +56 and +33, blindness +68, +44 and
0, noon +82 near and +0 from 248 blocks; on 1.21.1 +88, +88, +61, +28, +75, +44, 0, +82 and +22 from 186.

The sort's cost on the processor, by `System.nanoTime` over runs of 100 frames, the glow's squares added row by row
and seen from 48 blocks up, on 1.21.11 NeoForge at about 30 frames a second with other agents' clients running:

| quads | 256 | 8,192 |
| --- | --- | --- |
| radix sort, as landed, ms | 0.011 | 0.20 |
| `Arrays.sort` over the same keys, ms | 0.014 | 0.38 |
| upload and draw, ms | 0.022 | 0.045 to 0.057 |

Not played: Fabric, Sodium, a shader pack; overlapping quads of two mods' calls.

## Lights of many colours, added up, 17 Nov 2026

`colours` (docs/plan.md 5): the hall of white concrete under six strips, each surface read a block from its own strip,
alone and under all six, on 1.21.11 NeoForge: screened into one another (to 16 November), with the strongest light
setting the colour (fd89b1d, a day), and added up as now.

| | alone | screened | strongest's colour | added |
|---|---|---|---|---|
| north wall, magenta | 121 17 122 | 171 70 174 | 170 38 173 | 164 58 167 |
| south wall, cyan | 16 122 122 | 105 152 175 | 72 137 175 | 89 135 169 |
| east wall, blue | 25 39 118 | 182 123 219 | 157 77 219 | 145 85 204 |
| west wall, green | 32 118 33 | 185 171 197 | 185 143 194 | 173 149 184 |
| floor, orange | 124 73 21 | 159 121 165 | 163 93 145 | 153 112 161 |
| ceiling, violet | 63 10 115 | 146 82 132 | 146 59 106 | 146 75 123 |
| saturation kept, mean and least | | 0.45, 0.18 | 0.66, 0.36 | 0.53, 0.26 |
| `overlap`, three warm lights (one 157 140 150) | | 230 214 203 | 230 199 183 | 222 192 179 |
| the pale band between magenta and green | | 2.25 blocks | 1.25 | 2.5 to 2.75 |
| saturation's steepest change over a block | | 0.28 | 0.43 | 0.26 |

26.3 and 1.21.1 read within 2 of the added column, the band 2.5 and the steepest change 0.26 on both. The balance
line is the north wall two blocks up, read every quarter block from west to east with only the magenta and the green
strip lit; a block apart its saturation reads 0.25 0.01 0.26 0.49 0.67 0.80 0.85 added and 0.48 0.15 0.36 0.68 0.82
0.85 with the strongest's colour, whose shot shows the seam as a curved edge across the wall. `colours` fails on that
commit by the seam alone and on screening by the saturation alone. Drawn by the stand-in shader the hall reads
within 1.

Spruce planks on the moonlit pad (32 23 24) under a magenta and a cyan light of reach 4, 1.5 blocks up and 0.75 either
side of the spot, on 1.21.11: magenta alone 113 23 58, red more than magenta, as the wood shows little blue; cyan
alone 32 83 58; both 107 79 87, the two rises added and scaled alike by 0.93, where the strongest's colour gave 112
69 83. The white pad beside (57 59 104): 174 59 210, 57 180 211, and both 132 137 242, the blue both lights share
holding the whole sum down, where screening would leave 174 180 241.

`colours overlap lights strength surface room segment spot walls mounted end cove housing corner grey-wall stand-in
stand-in-warm stand-in-fade stand-in-facing dim-room own-glow game-fog quiet` held on 1.21.11 and 26.3 NeoForge and
on 1.21.1 NeoForge with Sable 2.0.6 and its Veil 4.3.2, the lone lights' readings as before.

Not played: Fabric, 26.1.2 and 26.2, Sodium or a shader pack. Not timed again; other clients ran beside these.

## Translucent geometry, 17 Nov 2026

A second pass after the translucent terrain (docs/plan.md 5), on 1.21.1 to 26.2 with Fast or Fancy graphics. `glass`:
a red light of reach 4 hung 1.5 blocks before a wall of white stained glass. `water`: one of reach 5 over a pool one
deep in a rim of white concrete. Each read lit and with `luminel:translucents off`, which is the picture as it was
before; redness, 0 to 255.

| | Glass, held off | Glass | Pad under the light, held off and lit | Water, held off | Water |
|---|---|---|---|---|---|
| 1.21.11 NeoForge | 0 | +50 | +125, +125 | +26 | +77 |
| 1.21.11 Fabric | 0 | +50 | +125, +125 | +26 | +76 |
| 26.1.2 NeoForge | 0 | +50 | +125, +125 | +26 | +76 |
| 26.2 NeoForge | 0 | +50 | +125, +125 | +27 | +76 |
| 26.2 Fabric | 0 | +50 | +125, +125 | +27 | +76 |
| 1.21.1 NeoForge, with Sable's Veil | 0 | +50 | +124, +124 | +26 | +77 |
| 1.21.1 Fabric | 0 | +50 | +124, +124 | +27 | +77 |

The water held off is the floor's light seen through it, which the first pass still gives. The same under Sodium
(1.21.1, 1.21.11 and 26.2 Fabric, 1.21.1 and 1.21.11 NeoForge) and Embeddium (1.21.1 NeoForge): glass +50, water +76
or +77, so their translucent terrain writes the depth the pass reads, and 1.21.1's mixin finds its calls beside
theirs. On 26.3 both checks are skipped: its one pass lights translucents already.

Every other check held on 1.21.11 NeoForge and, with Sable, on 1.21.1 NeoForge (`quiet` too, so Veil takes the
third core shader); the smoke checks, `walls`, `game-fog` and `glow` on 26.1.2, 26.2 and 26.3 NeoForge and the
Fabric nodes above. With improved transparency on (1.21.11 Fabric) the status says `translucents=false`, no pass is
drawn and the picture is as before: translucents unlit.

Screenshots, at night: a stone-brick room with a window of red, white and light-blue stained glass, a pool, a slime
block, a honey block and ice, under four lights of four colours, on 1.21.11 and 1.21.1 NeoForge. Held off, the
window, the water and the three blocks are dark against their lit surroundings; lit, each takes the colour of the
light by it, the pool a blue sheen fading to pink by the red light, and from outside the window glows with the lamp
behind it. A block's outline over the lit floor stays black. Stained glass shows the light's colour over its own,
so red glass under a warm lamp reads tan: the pass has no surface colour to multiply by.

Particles are not lit. On 1.21.1 NeoForge, which draws its opaque particles before the translucent terrain, a
stream of flames beside a blue light read 167,100,17 held off, 179,113,23 lit and 183,115,22 held off again, the
glass block beside them 32,33,55 and 36,42,86: their blue is unmoved, as the depth is copied after them.

Cost, by the passes' timers, a grid of reach-8 lights seen from 48 blocks over them, dry and with a sheet of
stained glass across the whole view, in ms. Other agents' clients ran throughout (load averages 7 to 28), so these
are rough: three runs on 1.21.11 disagree by as much as the figures below.

| lights | 1 | 16 | 64 | 256 |
|---|---|---|---|---|
| 1.21.11, first pass, second held off | 0.15 to 0.20 | 0.17 to 0.38 | 0.53 to 0.92 | 1.5 to 3.5 |
| 1.21.11, first pass with the depth's copy | 0.28 to 0.34 | 0.36 to 0.52 | 0.87 to 1.4 | 1.6 to 3.5 |
| 1.21.11, second pass, dry | 0.03 | -0.03 to 0.28 | -0.03 to 0.00 | -0.01 to 0.19 |
| 1.21.11, second pass, glass everywhere | -0.11 to 0.04 | 0.16 to 0.47 | 0.34 to 0.92 | 1.2 to 2.8 |
| 1.21.1, first pass, second held off | 0.13 | 0.56 | 1.3 | 3.5 |
| 1.21.1, second pass, dry | 0.02 | 0.05 | 0.09 | 0.02 |
| 1.21.1, second pass, glass everywhere | 0.09 | 0.25 | 0.94 | 1.8 |

So the second pass itself reads within the timer's error of nothing where nothing translucent is in view, and
under the first pass's time with the view full of glass. The depth's copy is not nothing: on 1.21.11 it adds
about 0.1 to 0.2 ms to the first pass's reading every frame lights are drawn, translucents in view or not. On
1.21.1 the copy is made outside both timers and was not measured. Frame times could not settle it: the clients'
windows were covered and ran at 30 frames a second.

Not played: Fabulous on 1.21.1 and from 26.1; a mod's own translucent geometry; banners, shields and translucent
items on 1.21.11 NeoForge, which by the game's order now take the second pass's light; 26.2 under Vulkan, which
starts on OpenGL here when asked for (26.3's is below, 26.2 on OpenGL under "Samplers each pipeline names").

## Translucents on 26.3 and with Fabulous graphics, 17 Nov 2026

26.3 now lights the opaque world at the end of its main pass's solid part and its translucents by the second pass
(docs/plan.md 5, 26.3), and with Fabulous graphics up to 26.2 the second pass goes into the translucent target.
`glass` and `water` as above; `water` gained a reading the consumer brought: a red strip of reach 6 lying on the floor
of a pool three deep, the floor a block beside it read from above, lit and with `luminel:translucents off`. Redness.

| | Glass, held off | Glass | Water, held off | Water | Sunk strip, held off | Sunk strip |
|---|---|---|---|---|---|---|
| 26.3 NeoForge, before | +123 (no second pass) | +123 | +72 | +73 | not read | not read |
| 26.3 NeoForge | 0 | +50 | +26 | +76 | +24 | +55 |
| 26.3 NeoForge, improved transparency | 0 | +50 | +26 | +77 | +25 | +57 |
| 26.3 NeoForge, Vulkan | 0 | +50 | +27 | +77 | not read | not read |
| 26.3 Fabric | 0 | +50 | +26 | +76 | not read | not read |
| 26.3 Fabric, improved transparency | 0 | +50 | +27 | +77 | not read | not read |
| 1.21.11 NeoForge, Fancy | 0 | +50 | +26 | +76 | +25 | +56 |
| 1.21.11 NeoForge, Fabulous | 0 | +52 | +26 | +88 | not read | not read |
| 1.21.11 Fabric, 26.1.2 and 26.2 NeoForge, Fabulous | 0 | +52 | +26 | +88 | not read | not read |
| 1.21.1 NeoForge, Fabulous | 0 | +52 | +26 | +89 | not read | not read |
| 1.21.1 Fabric, Fabulous | 0 | +52 | +25 | +88 | not read | not read |
| 1.21.1 NeoForge, Embeddium, Fabulous | 0 | +52 | +26 | +89 | +26 | +64 |

Before, 26.3's glass read +123 because its one pass lit the glass as a surface, at full strength, and the consumer's
pool read unlit from above (36,42,100 beside a red strip and beside a white one alike): the pass saw the water's
depth, never the floor's. Held off, a Fabulous picture is the picture as it was before: translucents unlit. `lights`
and `walls` read the same on every row (+88 and +70 to +75; west +71, east +33, 0 behind the wall). Sodium: 26.3
Fabric and NeoForge (glass +50, water +76 to +77, so the mixin's three places apply beside it) and 1.21.11 NeoForge
with Fabulous (as above).

Every check held or was skipped on 26.3 NeoForge, 1.21.11 NeoForge and, with Sable 2.0.6 and its Veil, 1.21.1
NeoForge (`quiet` among them; skipped: the shader-pack checks, `contraption`, the ship checks without Sable, and
`timer` and `strip-room` on 26.3, untimed on OpenGL); 26.3 Fabric played the smoke checks, `walls`, `glow`, `moves`
and `fades`.

Screenshots, at night, the pool and the window of the checks. 26.3 before and after: the window dimmer and like the
other versions', the pad seen through its lower panes lit as the pad beside it; the pool's floor and inner walls
lit under the water, where before only its surface was. 1.21.11 with Fabulous, held off and lit: the pool dark blue
with a faint pink floor, then pink across its surface; the window lit shows a red sheen round the lamp. With
improved transparency on 26.3 in rain, a red light of reach 8 over a pad: the streaks of rain within its reach show
faintly pink, as the game composites rain's depth with the translucents', and so does the player's own model seen
from outside, which that mode draws with them.

Cost on 26.3, on Vulkan (MoltenVK), where the passes are timed, the frame rate unlimited (about 260 frames a
second), the grid of reach-8 lights seen from 48 blocks up, in ms; other agents' clients ran throughout, so rough,
two rounds each:

| lights | 1 | 16 | 64 | 256 |
|---|---|---|---|---|
| first pass with the depth's copy, classic | 0.31 to 0.43 | 0.31 to 0.49 | 0.72 to 0.95 | 1.7 to 1.9 |
| first pass, second held off | not read | 0.30 to 0.42 | 0.59 to 0.73 | not read |
| second pass, dry | 0.06 to 0.08 | 0.07 to 0.10 | 0.14 to 0.15 | 0.22 to 0.35 |
| second pass, glass across the view | not read | 0.13 | 0.17 | 0.57 |
| improved transparency, first and second, dry | 0.21 to 0.38, 0.04 to 0.08 | 0.41, 0.06 to 0.09 | 0.70 to 1.3, 0.10 to 0.15 | 1.5, 0.07 |

Closing the main pass and opening it again is in neither timer, so it was read from the frame time: 3.6 to 4.0 ms
a frame with no light (the pass left whole), 3.6 to 4.3 with one light placed out of the view (closed and opened
once, nothing drawn), 3.6 to 3.9 with one light in view and 3.7 to 4.1 with 16 (twice, both passes drawn). So the
two splits cost less than these readings scatter, some tenths of a millisecond at most. On OpenGL 26.3 has no GPU
timer here and its windows ran at 30 frames a second, so nothing was read there.

Not played: 26.3 with the mixin failing to apply (the old path, kept); rain on 26.3 with classic transparency
beside a light; a mod's translucent block entity on 26.3, now drawn between the two passes; Sodium with Fabulous
on 1.21.1 or Fabric; Fabulous on Vulkan (26.2); the sunk strip on the rows marked so.

## Lights added up to a knee, 17 Nov 2026

docs/plan.md 5: the plain sum, each channel eased only past three quarters full. On 1.21.11 NeoForge, the white pad
at midnight (57 59 104) under lights 1.5 blocks over it of reach 4, at half intensity ("moderate") and full
("heavy"), screened into one another (to 16 November), scaled as a whole (ad8c8bf) and as now:

| | screened | ad8c8bf | now |
|---|---|---|---|
| moderate: one magenta light | 130 59 170 | 130 59 170 | 130 59 170 |
| moderate: two magenta | 176 59 207 | 170 59 207 | 203 59 229 |
| moderate: magenta and cyan | 130 134 207 | 114 117 207 | 130 134 229 |
| moderate: magenta and green | 130 134 170 | 130 134 170 | 130 134 170 |
| heavy: one magenta light | 203 59 237 | 203 59 237 | 203 59 237 |
| heavy: two magenta | 240 59 251 | 219 59 251 | 249 59 253 |
| heavy: magenta and cyan | 203 209 251 | 138 142 251 | 203 209 253 |
| heavy: magenta and green | 203 209 237 | 203 209 237 | 203 209 237 |
| `overlap`, three warm lights (one 157 140 150) | 230 214 203 | 222 192 179 | 241 237 231 |
| the hall: saturation kept, mean and least | 0.45, 0.18 | 0.53, 0.26 | 0.47, 0.10 |
| the hall: north wall, west wall | 171 70 174, 185 171 197 | 164 58 167, 173 149 184 | 212 74 213, 225 212 228 |
| the pale band between magenta and green | 2.25 blocks | 2.5 | 2.5 |
| saturation's steepest change over a block | 0.28 | 0.26 | 0.26 |

No reading is under screening's. `steady`, red green blue between a steady magenta light and a cyan one at a quarter,
half, three quarters and full: 174 89 230, 174 119 238, 174 150 242, 174 180 249 now (magenta alone 174 59 211);
159 85 219, 146 105 226, 138 122 233, 133 137 241 on ad8c8bf and 175 67 219, 164 87 226, 148 112 234, 133 137 242
on fd89b1d, both of which it fails; screened it held too. The hall's west wall, where five strips meet near full, is
paler than screened, and so are the three warm lights: a channel near full is held back most, and the sum gets
there sooner than screening did.

`colours steady overlap lights strength surface room segment spot walls mounted end cove housing corner grey-wall
stand-in stand-in-warm stand-in-fade stand-in-facing dim-room own-glow game-fog glow quiet` held on 1.21.11 and 26.3
NeoForge and on 1.21.1 NeoForge with Sable 2.0.6 and its Veil 4.3.2, the lone lights' readings as before; the hall
within 2 of 1.21.11's on both, `overlap` 243 239 230 on 1.21.1.

Not played: Fabric, 26.1.2 and 26.2, Sodium or a shader pack. Not timed; other clients ran beside these.

## Overlay quads, 17 Nov 2026

`overlay`: a red square at full strength as a mod's overlay quads, behind and before a wall of white
stained glass and over a pool, against the same square as the frame's other quads. Redness added, 0 to 255:

| | behind glass | as quads | before glass | over water | as quads |
|---|---|---|---|---|---|
| 1.21.11 NeoForge, Fancy | 0 | +140 | +240 | +261 | +74 |
| 1.21.11 NeoForge, Fabulous | 0 | +140 | +240 | +260 | +73 |
| 1.21.1 NeoForge, Fancy | 0 | +141 | +239 | +260 | +73 |
| 1.21.1 NeoForge, Fabulous | 0 | +141 | +239 | +260 | +72 |
| 26.3 NeoForge, classic transparency | 0 | +141 | +240 | +261 | +73 |
| 26.3 NeoForge, improved transparency | 0 | +141 | +240 | +261 | +73 |
| 1.21.11 Fabric, Fancy | 0 | +140 | +240 | +261 | +74 |
| 1.21.11 Fabric, Fabulous | 0 | +140 | +240 | +260 | +73 |
| 1.21.1 Fabric, Fancy | 0 | +141 | +239 | +260 | +73 |

With Fabulous graphics on 1.21.11 and the overlay tested against the main target's depth, the square behind the glass
read +240: drawn in front of the window. The screenshots (NeoForge): behind the glass nothing of the overlay shows, on
every row; as the frame's other quads the square shows dimmed through the panes; before the glass and over the pool it
is plain red, where under the water it is a dull magenta. The fog on overlay quads with Fabulous graphics, `glow-fog`
played once with its glow drawn as overlay quads: as with the frame's other quads on 1.21.11 and 1.21.1 (water +56
and +33, noon +82 and +0; +61 and +28, +82 and +22). `glow` and `glow-fog` held as before on 1.21.11, 1.21.1 and 26.3
NeoForge, and with Fabulous graphics on 1.21.11.

Not played: 26.1.2 and 26.2, 26.3 and Fabulous 1.21.1 on Fabric, Sodium or a shader pack, Vulkan; 26.3 without its
mixin, where the overlay quads go with the others; an overlay behind particles, dropped items, clouds or weather
with Fabulous graphics. Not timed.

## A surface's colour from its block, 17 Nov 2026

The surface grid (docs/plan.md 5): each block's own colour beside the game's light, so that a plain block in a dim
room is one colour under a light where the picture's few dark levels showed as contours. `dim-wall`: the closed room's
grey concrete west wall, a light block of level 5 at its foot, a red light of reach 8 two blocks before it, read every
eighth of a block along two rows; the largest step of red from the slope round it, 0 to 255, with the grid and read
off the picture alone (`--surface-grid off`), which is the picture as it was:

| | default, off | default | Moody, off | Moody |
|---|---|---|---|---|
| 1.21.11 NeoForge | 6.0, 8.0 | 1.2, 1.0 | 11.8, 11.0 | 0.8, 0.8 |
| 26.3 NeoForge | 8.1, 10.3 | 1.1, 1.2 | 19.5, 15.5 | 0.9, 1.2 |
| 1.21.1 NeoForge, Sable 2.0.6 | 5.4, 5.1 | 0.9, 1.1 | 6.8, 6.3 | 1.3, 0.5 |

`dim-room`'s blackstone under its strip keeps its contrast, 0.34 to 0.37 on all three against 0.30 to 0.40 by the
game's light alone (26.3 at Moody, where the picture holds 1.6 of 255 of it, 0.34 against 0.30). A wall of nine blocks
in the closed room (red terracotta, blackstone, leaves, grass and dirt, a bookshelf, lime wool, stone bricks, oak
planks, with oak and spruce slabs and stone stairs before it) under a warm white lamp, a light block of level 3 on the
floor, shot with the grid and without at both settings on all three: without, at Moody every block is one beige with
the contours of the picture's steps over the walls and ceiling, and at the default the wool and terracotta are greyed;
with it, as first landed, each was its own colour at both, the walls smooth, the bookshelf and the bricks keeping
their pattern. Since the block's hue waits for the game's light (below), in so dark a room every block takes the
lamp's own colour again, as bright as the block is, and the walls stay smooth (shot again on 1.21.11 NeoForge). A
stone wall in the dim-wall scene reads the same row with and without (59 61 61 67 73 71 79 against 59 61 61 67 72 72
79), its texture hiding the steps.

A blue lamp in the closed red wool room (reach 3, 1.5 blocks up), the floor under it, 1.21.11 NeoForge: 16 4 3 by the
game's light alone; 16 4 113 off the picture; 16 4 28 with the grid as first landed, the wool's own colour counting in
the dark. That gave up the lamp's own colour on a dark wall (docs/plan.md 5), so the block's colour now counts as a
grey of its brightness until the game's light shows hues: 29 31 113, blueness +89, on 1.21.11 and 1.21.1 NeoForge and
29 31 112 on 26.3, which `dark-wall` holds to +70. With it `dim-wall` reads 0.6 to 1.3 on the three, and `dim-room
surface strength colours steady quiet` hold on them. In the open, ten blocks in a row under a white strip at noon and
at midnight read within 2 of 255 with and without, black concrete at midnight 7 10 16 against 11 12 16.

Cost (docs/plan.md 5): the pass in the dim-wall room on 1.21.11 NeoForge, main's shaders and these in turn, five
rounds, 1.63 to 2.02 ms before and 1.90 to 2.24 with the grid, 0.22 to 0.28 more each round, other agents' clients
running throughout; with no block read it costs what it did, and with only the byte read as much as with both. The
grid's reading costs the CPU 0.01 to 0.02 ms a frame once read on all three.

Held with the grid on 1.21.11 NeoForge (every check), 26.3 NeoForge and 1.21.1 NeoForge with Sable 2.0.6 and its Veil
4.3.2: `dim-wall dim-room surface strength room grey-wall colours stand-in stand-in-warm stand-in-fade stand-in-facing
stand-in-graze stand-in-first own-glow game-fog strip-room quiet`, the ship checks on 1.21.1, the log quiet;
`strength` +100 against +105 (26.3 +101 and +105, 1.21.1 +101 and +106), `surface` +57 and +4, `room` +80 and +77,
`grey-wall` +113 to +114. `strip-room` goes untimed on 26.3.

Not played: 26.1.2 and 26.2, and Fabric (its jars build and its nodes compile; the model, sprite and tint calls are
the game's own names, not NeoForge's); Sodium, Embeddium or a shader pack; a resource pack with textures larger than
16 pixels, or one changed in play beyond the shaders' reload; biomes other than the flat world's plains, so a tinted
block only in one tint; more than 255 sets of colours in the window.

## Particles, 17 Nov 2026

The particle shader (docs/plan.md 5): the game's particles take the lights in their own vertex shader. `particles`
bursts each kind from the server at its own spot 2 blocks over the pad, seen level from 4 blocks west against a black
wall out of the lights' reach, the mean of six bursts; redness, 0 to 255, against the same particles without the
light, and smoke a block from a red light of intensity 3 and reach 8 by its brightest channel against noon's:

| | white dust, light before it | behind it | campfire smoke | smoke, strong light: redness, brightest, noon |
|---|---|---|---|---|
| 1.21.11 NeoForge | +70 to +79 | +44 to +63 | +14 to +39 | +6 to +8, 11 to 13, 20 to 22 |
| 1.21.11 NeoForge, Fabulous | +79 | +56 | +14 | +6, 11, 20 |
| 26.3 NeoForge | +83 | +54 | +31 | +7, 13, 21 |
| 26.3 NeoForge, improved transparency | +67 | +55 | +29 | +9, 15, 24 |
| 1.21.1 NeoForge | +84 | +60 | +22 | +7, 13, 18 |
| 1.21.1 NeoForge, Sable 2.0.6 | +51 | +50 | +29 | +6, 12, 18 |
| 1.21.1 Fabric | +89 | +60 | +37 | +7, 14, 17 |

Held off (`luminel:particles off`) the dust and the campfire smoke read within 3 of none, but for 26.3: there the
game draws opaque particles before the lights' pass, which, while they were left to it, lit the dust from before it
(+90 to +97) and not from behind (-1), and the smoke by the strong light brighter than at noon (32 against 20), so
they now take the particle shader too, lit by the frame before's lights; and with improved transparency the second
pass lights the campfire's smoke as it lights rain (+23 held off). Flames, end rods' and electric sparks, each
brightening its spot by 9 to 27 by their own light, kept their blueness within 5 beside a blue light on every row.
The campfire smoke's readings scatter as its puffs drift off the spot; the screenshots show each puff pink through.

Screenshots (1.21.11, 26.3 and 1.21.1 NeoForge): white dust a block from a red light pink, held off the moon's grey
blue; the campfire's puff pink-red, held off grey; grey smoke a block from the strong red light dark red, no flash;
flames, end rods and sparks as they are. On 26.3 the dust lit by the first pass, held off, is a flatter, hotter pink.

Cost, by a GPU timer round the game's particle draw (taken for the measurement, not kept), 16,384 white dust at the
game's cap among the lights, 1.21.11 NeoForge, no other client running:

| lights, reach 8 | lit | held off |
|---|---|---|
| 64, with shadows | 0.79 to 0.87 ms | 0.25 ms |
| 64, shadows off | 0.45 ms | 0.26 ms |
| 16, with shadows | 0.36 ms | 0.26 ms |
| 1, with shadows | 0.18 ms | 0.22 ms |

So the shader costs about 0.1 ms at the cap among 16 lights and 0.55 to 0.6 ms among 64 that each reach every
particle, two thirds of it their shadow entries; one light is within the timer's error. The frame, bound by the
particles' ticking (17 ms a tick) and the hidden window's 30 frames a second, read 34.5 ms lit and held off alike.

On 1.21.1 NeoForge the swap first never happened: the mixin named `ParticleEngine.render` alone, which picked the
game's own overload, which only hands on to NeoForge's; it now names NeoForge's.

Held: `particles` on every row above, `quiet` with Sable (the 1.21.1 particle shader, version 330, links with the
game's particle fragment shader, version 150, under Veil); every check on 1.21.11 NeoForge; the smoke checks, `walls`,
`glass`, `water`, `dim-wall`, `stand-in` and `mounted` on 26.3 NeoForge (`dark-wall` too) and on 1.21.1 NeoForge with
Sable, after the light shader's includes were split. Not played: Fabric beyond 1.21.1, 26.1.2 and 26.2, Sodium,
Embeddium, Iris without a pack, a resource pack replacing the particle shaders, mods' own particle render types.

## Items under a light standing in, 17 Nov 2026

`stand-in-item` (docs/plan.md 5, items under the first pass): a diamond sword in a frame on the white wall's western
face, a block over a run of light blocks of level 12 at its foot with a strip of reach 12 standing in for them; the
blade and the wall 0.7 blocks beside the frame read by the game's light alone, then under a white run and a red one
(`ff2030`). Blueness is blue over the mean of red and green; the green kept is the reading under the red over the
game's alone.

| | blade, game's light alone | under white | blueness, blade and wall | green kept under red, blade and wall |
|---|---|---|---|---|
| 1.21.11 NeoForge, before | 31 83 72 | 53 99 89 | -2, +32 | 1.03, 0.47 |
| 1.21.1 NeoForge, before | 31 89 78 | 31 90 78 | +0, +24 | 0.99, 0.48 |
| 1.21.11 NeoForge | 31 82 70 | 36 109 115 | +28, +32 | 0.50, 0.48 |
| 1.21.11 Fabric | 31 83 73 | 36 109 115 | +27, +32 | 0.48, 0.47 |
| 26.3 NeoForge | 31 85 74 | 36 109 117 | +28, +32 | 0.47, 0.46 |
| 1.21.1 NeoForge, Sable 2.0.6 | 31 88 77 | 35 108 112 | +23, +24 | 0.50, 0.48 |
| 1.21.1 Fabric | 30 87 77 | 35 108 112 | +22, +24 | 0.49, 0.49 |
| 1.21.11 NeoForge, Fabulous | 31 83 72 | 31 83 72 | +0, +31 | 1.00, 0.47 |

Before, the game drew the sword after the first pass on 1.21.11 and 1.21.1: on 1.21.11 it kept the warm game light,
the second pass adding a little of the run's colour, and on 1.21.1 it took none. A consumer's 26.3 sword, reading
28,93,78 by the game's light and 32,48,68 under its red run, kept 0.52 of its green against the wall's 0.51: a cyan
blade under red. With Fabulous graphics 1.21.11 draws items into a target of their own, unlit before and since.

Screenshots: on 1.21.11 and 26.3 alike, the sword dark navy under the red run, its pale tip lavender as the wall's
white turns, the frame's leather red; before, on 1.21.11, the sword stayed cyan in a red frame. A 1.21.11 item display
read as the frame's sword (green kept 0.51 under red, the wall's 0.51; +26 in blueness under white). The frame's
inner rim shows a thin bright line of the run's colour along its top and right edges, on 26.3 as on 1.21.11 before
the change.

Held on 1.21.11 and 26.3 NeoForge and on 1.21.1 NeoForge with Sable: `lights walls mounted dim-wall glass water overlay
stand-in stand-in-warm stand-in-fade stand-in-facing stand-in-graze stand-in-item own-glow stand-in-first
entity-lights quiet`, the log quiet; `stand-in walls` on 1.21.1 Fabric; `glass water` on 1.21.11 with Fabulous. Not
played: 26.1.2 and 26.2, whose items are cutout as 26.3's; a dropped item, which spins under the camera; banners and
shields; Sodium and shader packs; cost (other agents' clients ran throughout).

## Particles beside lights standing in, 17 Nov 2026

A particle's light from its lightmap holds the game's light of the blocks a light stands in for. Added to it, a red
light clipped in red and the smoke went grey; it now takes those blocks' share out and recolours it as a surface
does (docs/plan.md 5). `particles` adds grey smoke beside a red strip of reach 8 lying in three light blocks of level
12, told to stand in, against the same smoke beside the strip lit plainly with no light blocks; red over the three
channels:

| | standing in | lit plainly | light blocks alone |
|---|---|---|---|
| 1.21.11 NeoForge | 0.466, 0.475 | 0.479, 0.470 | 0.346, 0.349 |
| 26.3 NeoForge | 0.465 | 0.471 | 0.345 |
| 1.21.1 NeoForge, Sable 2.0.6 | 0.462 | 0.462 | 0.334 |

Before, a consumer read 0.36 standing in against 0.44 beside a plain light (smoke 31,27,28 and 17,8,13). On 26.3 the
opaque smoke, lit by the frame before's blocks, takes the stand-in handling with the rest. Standing in, the smoke's
brightest channel stays under noon's (11 to 14 against 17 to 22).

Glowing kinds by a light, each channel against `luminel:particles off`, the mean of six rounds of six full-cover
bursts in turn: flames, end rods and electric sparks moved at most 5 under a blue and a red light on all three, but
for end rods by a blue light on 1.21.11 (7, twice). A round alone scatters by 8; twelve rounds of electric sparks by a
red light a block east read -0.8, -1.1, -1.5 lit against held off, and end rods by a blue one +3, so no glowing kind
dims; the bar is 8. The consumer's sparks 16 to 24 dimmer by a red light were not seen.

Held: `particles` on 1.21.11 and 26.3 NeoForge and on 1.21.1 NeoForge with Sable, with `stand-in`, `stand-in-warm`,
`stand-in-graze`, `own-glow` and `quiet` there and those but `quiet` (with `dim-room`) on 1.21.11 NeoForge, after the
stand-in maths moved into its own include.

## Items with Fabulous graphics, 17 Nov 2026

`stand-in-item` with `--graphics fabulous` (docs/plan.md 5, items under the first pass). 1.21.11 draws the items in
the level into a target of their own; the first pass is now drawn into it again by the shader's `ITEMS` variant.
1.21.1's Fabulous graphics keep items in the main target, and 26.3's improved transparency draws them cutout with the
solid world, so those two held unchanged.

| | blade, game's light alone | under white | blueness, blade and wall | green kept under red, blade and wall |
|---|---|---|---|---|
| 1.21.11 NeoForge, Fabulous, before | 31 83 72 | 31 83 72 | +0, +31 | 1.00, 0.47 |
| 1.21.11 NeoForge, Fabulous | 31 83 73 | 36 109 115 | +27 to +28, +31 to +32 | 0.48 to 0.49, 0.47 |
| 1.21.1 NeoForge, Fabulous, Sable 2.0.6 | 31 88 77 | 34 107 112 | +23, +24 | 0.49, 0.48 |
| 26.3 NeoForge, improved transparency | 31 84 74 | 36 110 117 | +28, +31 | 0.48, 0.47 |

The screenshot on 1.21.11 with Fabulous graphics matched the one without: the sword dark navy under the red run, no
unlit fringe round it.

Cost: the pass with the item pass on and off by turns (a toggle built for the measurement, not kept), five sword
frames in view, one light, the dev client's window, the machine under other agents' clients (load 12 to 22): 1.99 to
2.09 ms on against 1.93 to 2.04 ms off, 0.03 to 0.09 ms more in each of four rounds. At 16 and 64 lights (5.1 and 10.8
ms) the difference was lost in the noise.

The thin line of the light's colour along a frame's inner rim, seen close up: the frame's border stands half a
sixteenth of a block proud of its back, and the line is the top border's underside, a face turned down to the run
below it, lit as a face turned to the light is; the border's other inner faces, turned across or away from the run,
read paler. The depth-built normal gives those faces their own facing, so there is nothing to fix.

`glass-item` asks whether glass items, drawn before the lights on 1.21.1 in the items' batch, now hide what lies
behind them: white stained glass in invisible frames, before water held by a barrier in the frame's block and before
a block of light blue stained glass, the middles read by the game alone and with a red light drawn twelve blocks
off. Before water and before glass: 23 25 45 and 29 31 51 both ways on 1.21.1 NeoForge with Sable, 21 23 48 and 27
29 53 on 1.21.11, 21 23 49 and 27 29 55 on 26.3. The screenshots on 1.21.1 and 1.21.11 show the water and the glass
block cut away behind each item by the game itself: the items' batch writes depth and is drawn before the
translucent terrain, with Luminel or without. Under a red light a block before them,
on 1.21.1 the glass items read 100 35 55 and 106 40 60, lit by the first pass as surfaces, the water and the glass
block beside them by the second. A dropped glass item spins and was not read; it takes the same batch. The check
was dropped the same day: never seen failing, it guarded no fault of Luminel's, as the game hides what lies behind
a glass item with Luminel or without.

Held: `stand-in-item glass water overlay stand-in quiet` on 1.21.11 NeoForge with Fabulous graphics; `stand-in-item
glass water overlay quiet` on 1.21.1 NeoForge with Sable and Fabulous graphics; the smoke checks on 1.21.11 and 26.3
NeoForge without; `glass-item` on 1.21.1 with Sable, 1.21.11 and 26.3 NeoForge. Not played: Fabric, 26.1.2 and
26.2 with Fabulous graphics; items partly transparent, whose partly covered pixels the pass leaves to the game; cost
at a real 1080p window.

## The hand, 17 Nov 2026

The first-person hand takes the lights through a lightmap of its own (docs/plan.md 5). `hand` stands the player on
the pad looking north with white wool in hand, through their own camera, and reads the wool's top where it shows in
the frame; redness, 0 to 255, against the wool without a light, each light of reach 3:

| | red light at the eye | `luminel:hand off` | 1.5 blocks before the player | 1.5 behind | 5 before, short of the eye |
|---|---|---|---|---|---|
| 1.21.11 NeoForge | +93 | +0 | +61 | +0 | +0 |
| 1.21.11 NeoForge, Fabulous | +94 to +95 | +0 | +62 | +0 | +0 |
| 26.3 NeoForge | +92 to +93 | +0 | +61 | +0 | +0 |
| 1.21.1 NeoForge, Sable 2.0.6 | +129 to +130 | +0 | +92 | +0 | +0 |

The status said the game took the hand's lightmap once a frame on 1.21.11 and twice on 26.3 and 1.21.1 (on 1.21.1
the game turns its lightmap on once more as the hand starts). Before the player's body shadowed the hand, lit from
every side, the light behind read +62 (+89 on 1.21.1), and the light at the eye +95 (+124) on 1.21.11 Fabric with
Fabulous graphics, 26.1.2 NeoForge, 26.2 Fabric, 26.3 NeoForge with improved transparency and 1.21.1 Fabric, none
played again since.

In a light block of level 15 at the eye, the full block light the game draws glowing things at, the wool's luma
rose from 48 to 185 to 188 (78 to 232 on 1.21.1) and a blue light at the eye moved its blueness by 0 on every row.
That control shows what a player sees and little of the rule: the lightmap is all but white there, so the cap at
white alone would hold it within a few levels. `quiet` held on 1.21.1 with Sable, and before on 1.21.1 Fabric.
The row was dropped from `hand` the same day: by 1.21.11's lightmap shader block light 15 is within a few levels of
white in every dimension, under darkness or a boss's darkening too (both at once, which is pulsing and needs a
boss, would take red to about 0.55), so no reading the check can take tells the rule from the cap.

Screenshots (every row): the wool pink-red by the light at the eye and by the one before the player, the moon's grey
blue by the one behind and held off, white in the light block with the blue light on. On 1.21.11 NeoForge, before
the body's shadow, by a red light of reach 4 at the eye: the bare arm red, an enchanted diamond sword dark with its
glint as it was, a map's paper red, and the moon's grey held off.

Cost on 1.21.11 NeoForge, before the body's shadow (a few operations more a light in each of the 256 texels, not
measured again), the pass's timer put round the hand's pass alone (for the measurement, not kept), two rounds,
other agents' clients running: 0.02 to 0.05 ms more than the timer reads round nothing (0.01 to 0.1 ms), the same
among 1, 16, 64 and 256 lights round the player, so within the timer's error; the call took the processor 0.03 to
0.07 ms a frame, 0.003 ms each when drawn a hundred times a frame, so most of it is the first pass's set-up. A frame
with no light reaching round the camera draws none.

Not played: the hand under Sodium, Embeddium and Iris without a pack, beside Veil's backend (where it stands down),
a mod's own item renderer, an item whose model gives light emission below 15, a camera that is not the player's own,
where the hand takes the light at the camera, and Fabric since the body's shadow.

## Particles, the hand, items and translucents under renderers, 17 Nov 2026

`node tools/playtest.mjs --node <node> --renderer <setup> --shots <folder> loads in-world lights packs contract glass
water glass-item particles hand stand-in-item quiet`, Luminel at 794034a with the fix below, while other agents'
clients ran (load 4 to 38). `iris` is Iris with its shaders off, a setup added for this. The readings are those the
sections above describe, the plain game's from them.

| | glass, water, sunk strip | hand: eye, before, behind | item: blueness (wall), green kept |
|---|---|---|---|
| 1.21.11 NeoForge, plain | +50, +76, +56 | +93, +61, +0 | +28 (+32), 0.50 |
| 1.21.11, Sodium 0.8.14 | +50, +76, +56 | +93, +61, +0 | +27 (+31), 0.48 |
| 1.21.11, Sodium, Fabulous | +52, +88, +63 | +93, +61, +0 | +27 (+31), 0.48 |
| 1.21.11, Iris 1.10.8, shaders off | +50, +76, +56 | +93, +61, +0 | +28 (+31), 0.48 |
| 1.21.11, Iris, Complementary r5.9.3 | skipped | skipped | skipped |
| 26.3 NeoForge, Sodium 0.9.3-beta.5 | +50, +76, +57 | +92, +61, +0 | +28 (+31), 0.49 |
| 1.21.1 NeoForge, Embeddium 1.0.15 | +50, +77, +57 | +130, +92, +0 | +24 (+24), 0.50 |

| | dust: before, behind, held off | campfire | smoke: strong, noon | standing in, plain |
|---|---|---|---|---|
| 1.21.11 NeoForge, plain | +70 to +79, +44 to +63, 0 | +14 to +39 | 11 to 13, 20 to 22 | 0.466 to 0.475, 0.470 to 0.479 |
| 1.21.11, Sodium | +79, +64, +2 | +14 | 11, 22 | 0.472, 0.473 |
| 1.21.11, Sodium, Fabulous | +65, +55, -5 | +22 | 13, 21 | 0.476, 0.476 |
| 1.21.11, Iris, shaders off, before | +125, +57, +88 | +37 | 67, 23 | 0.732, 0.768 |
| 1.21.11, Iris, shaders off | +84, +63, +109 | +24 | 16, 21 | 0.477, 0.472 |
| 26.3 NeoForge, Sodium | +78, +61, +106 | +24 | 12, 23 | 0.472, 0.467 |
| 1.21.1 NeoForge, plain | +79, +74, +1 | +19 | 15, 16 | 0.470, 0.470 |
| 1.21.1 NeoForge, Embeddium | +82, +59, +1 | +34 | 13, 17 | 0.471, 0.470 |

Held off, the glass read 0 and the water +26 on every row that played them, and `glass-item` saw the same picture
with a light drawn and without on each, Complementary's too. Glowing particles kept their colour within 6 of held off
everywhere but one round of end rods by a red light under Sodium with Fabulous graphics (10; 4 played again). At
full block light the wool read 48 to 185 or 186 luma (78 to 232 on 1.21.1) and its blueness moved 0. The status said
the hand's lightmap was taken once a frame on 1.21.11 and twice on 26.3 and 1.21.1, and one batch of particles was
swapped. `quiet` held everywhere.

Iris without a pack draws the opaque particles among the main pass's features on 1.21.11, before the lights, as 26.x
does; Sodium and Embeddium change only how particles' vertices are written. So the dust took the frame before's
lights by the particle shader and the first pass's on top (+125, held off +88), and smoke by a strong red light
flashed (67 against noon's 23). An opaque particle drawn before the frame's lights now takes the pipeline 26.x uses
for them on 1.21.11 too, marked and lit from the frame before's camera, chosen by whether that frame's lights are
drawn yet. Held off, Iris's dust is still lit by the first pass as a surface, as 26.3's is.

Under Complementary the status said `particles=off`, `hand=off` and `stand_ins=false`, so those checks and `glass`
and `water` (no second pass under a pack) were skipped; the pad read +77 and +58, by default nothing was drawn, and
the log held nothing against Luminel. Under Embeddium the strip check failed by one: the smoke standing in read 23
against noon's 17 (bar +5); the plain game read 21 against 16, and the light blocks alone 18 and 17, so the bar sits
within both games' own scatter. The screenshots show the particles, the wool and the framed sword lit as without a
renderer.

Not played: Fabric under any renderer; 26.1.2 and 26.2; Iris without a pack on 1.21.1, whose mixed order keeps
NeoForge's, and on 26.x; a pack's own particle and hand programs, which Luminel leaves alone.

## The hand beside lights standing in, 17 Nov 2026

The hand's lightmap added a light standing in for its blocks' game light at its full colour over that warm light. It
now takes the blocks' share of each texel over as particles do (docs/plan.md 5). `hand`'s last row holds white wool in
hand with a light-blue light (4090ff, reach 3) at the eye, read alone, then in a light block of level 12 there lit
plainly and told to stand in for it; the wool's colour and its red share:

| | alone, no block | in the block, lit plainly | standing in |
|---|---|---|---|
| 1.21.11 NeoForge | 96,155,185 (0.221) | 185,187,187 (0.330) | 100,161,191 (0.221) |
| 26.3 NeoForge | 96,155,185 (0.221) | 185,187,187 (0.330) | 100,161,192 (0.221) |
| 1.21.1 NeoForge, Sable 2.0.6 | 131,207,236 (0.229) | 233,235,236 (0.330) | 131,207,236 (0.229) |

Lit plainly is what the hand read standing in before: near white, the consumer's pale lavender. The screenshots show
the wool white lit plainly and light blue standing in. The rest of `hand` read as before (+92 to +95 at the eye, +130
on 1.21.1; behind +0). `particles`, every stand-in check (`stand-in`, `stand-in-warm`, `stand-in-fade`,
`stand-in-facing`, `stand-in-graze`, `stand-in-item`, `own-glow`, `stand-in-first`) and `quiet` held on 1.21.11 and
26.3 NeoForge and on 1.21.1 NeoForge with Sable, after the particle helpers took a share of each light (1 for
particles). `/luminel status` in game read "particles on, none drawn by Luminel's shader, hand on, no light at the
eye" with no light and "hand lit" by a test light at the player. Not played: Fabric, a camera rolled by a mod (the
facing's NaN at 90 degrees of roll is fixed by its maths, not seen), and cost, which adds a second pass over the
lights round the camera only where one stands in.

## Light through stained glass, 17 Nov 2026

Light through stained glass takes the glass's colour and tinted glass stops it (docs/plan.md 5). The four glass checks
read the `walls` pad: a white light of reach 6 hung 1.5 blocks over its centre, half a block west of the wall, the pad
read 2.5 blocks either side; redness is red over the mean of green and blue, warmth green over blue, 0 to 255.

| | past red glass, redder than the open pad, red kept | past red panes | tinted glass, past it | strip on red glass, on a red pane, against clear | standing in behind a red pane: past it redder, warmer; before it warmer |
|---|---|---|---|---|---|
| 1.21.11 NeoForge, before | +0, 1.00 | +0, 1.00 | +37 | 0, 0 | +2, 2; 2 |
| 1.21.11 NeoForge | +18, 0.81 | +18, 0.81 | 0 | 0, 0 | +46 to +47, 0; 2 to 3 |
| 26.3 NeoForge | +18, 0.82 | +18, 0.82 | 0 | 0, 0 | +47, 1; 2 |
| 1.21.1 NeoForge, Sable 2.0.6 | +18, 0.82 | +18, 0.82 | 0 | 0, 0 | +41, 0; 1 |

Clear glass kept every channel's rise whole and moved redness by 0, and with `luminel:shadows off` red glass tinted
nothing, on every row. The game's own light passed the pane 28 to 35 warmer than the moonlit pad; the white light
standing in left none of it, where before the change it left the pad past the pane white. `glass-blink` placed red
glass, broke it, placed red panes and broke them, ten ticks apart, by the lit light: every frame it was handed (81
to 300) the backend showed it at full fade, before the change as after. `walls`, `mounted`, `glass`, `glass-item`,
`particles`, the stand-in checks, `stand-in-item`, `strip-room` (1.98 and 1.58 times the strips with neither, 26.3
untimed) and `quiet` held as before on every row, `hand` on 26.3 and 1.21.1; on 1.21.1 the smoke beside a strip
standing in read 21 against noon's 15 once (bar 20), then 18 against 16, the smoke's own scatter.

Screenshots: the white light behind a red, a blue and a green window, from above and from beyond the wall, before
(the pad past the glass lit white) and after (red, blue and green pools past it); the strips on red glass and a red
pane; the light standing in behind red panes from above, red past the pane, white before it.

Cost on 1.21.11 NeoForge, other agents' clients running (load 3 to 22), so rough: 64 strips of reach 6 along the
west face of a wall 16 blocks long and 5 high, the camera inside looking at it. A volume worked out again as the
wall changed took 0.08 to 0.16 ms past red glass (none was before, glass being clear to the volumes), 0.13 to 0.16
past grey concrete and 0.045 to 0.055 in open air, by the status's average over the 64 frames round the change, 64
made each time. Frame times by `perf 5s`, the frame rate unlimited and the idle cap lifted: with the red glass wall
7.3 to 7.6 ms after the change and 7.3 to 7.9 before, without it 3.6 to 3.8 and 3.7 to 4.2; the pass's timer 3.06 to
3.09 and 2.93 to 3.16 ms. So the tint costs nothing that shows. The glass's 3.5 ms a frame is the second pass's over
the translucent wall (translucents off, 4.1 to 5.4 ms; the backend held to none, 1.3 to 1.8 with or without glass),
whose timer reads 1.7 to 2.2 ms, before the change as after.

Not played: Fabric, 26.1.2 and 26.2; under Sodium, Iris or a shader pack, where nothing changed but the shared
shader; Veil's lights, which pass glass as it is; a glass ship.

## A light standing in, dimmed, 17 Nov 2026

A light standing in for its blocks' game light gave that light back as bright as the game drew it, whatever the
light's own strength, so a mod's breathing, flickering or chasing strip cast steady light (docs/plan.md 5).
`stand-in-dim`: the light-blue strip (60C8FF, reach 12) lying on the pad over light blocks of level 12, standing in,
at full strength, then at half by its colour (306480) and by its intensity (0.5). The pad a block and three blocks
south of it, its rise in its brightest channel over the pad without the light blocks, as a share of the rise at full:

| | before, by colour, 1 and 3 blocks | by intensity | now, by colour | by intensity |
|---|---|---|---|---|
| 26.3 NeoForge | 0.93, 1.02 | 0.96, 1.07 | 0.53, 0.53 | 0.54, 0.54 |
| 1.21.11 NeoForge | 0.96, 1.07 | 0.95, 1.05 | 0.52, 0.52 | 0.52, 0.52 |
| 1.21.1 NeoForge, Sable 2.0.6 | 0.93, 1.04 | 0.91, 1.02 | 0.52, 0.53 | 0.52, 0.54 |

At full the rise was +107 to +110 a block off and +80 to +89 three off, before and after. On 1.21.11, a block off:
57 59 104 without the light blocks, 106 160 214 at full, 81 110 162 at half by either (before 103 153 209). The
screenshot at half shows the pool as wide as at full, half as bright, its blue throughout.

`stand-in-graze` gives its cyan at full brightness (37FFED), as 24A89C's brightest channel, 0.66, now dims it: played
with 24A89C on 26.3 the wall read 33 107 101, 29 79 75 and 26 70 66 at "full" against 34 111 105, 35 105 100 and 32
93 88 before. With 37FFED, the wall 0.6, 1.3 and 2 blocks under its line, at 0.2 and at full:

| | before, 0.2 | now, 0.2 | now, full |
|---|---|---|---|
| 1.21.11 NeoForge | 32 97 92, 35 104 99, 32 94 89 | 20 43 41, 20 36 35, 19 33 32 | 44 156 147, 37 114 108, 33 99 94 |
| 26.3 NeoForge | not played | 19 42 41, 20 35 34, 19 32 31 | 43 156 147, 35 109 103, 32 94 89 |
| 1.21.1 NeoForge, Sable 2.0.6 | 31 92 88, 34 99 94, 31 89 84 | 20 43 41, 20 35 33, 19 31 31 | 44 157 148, 35 106 101, 32 91 87 |

Red over green, each above the dark room's 15 15 15, 0.20 to 0.23 at 0.2 against the colour's 0.22: dimmed, the wall
keeps the strip's hue, no warm light left. The screenshot at 0.2 shows a dim cyan room.

Every other check read as before, each light at full strength: `stand-in` blueness +81, +83 and +74 beside the strip
(1.21.11, 26.3, 1.21.1), red 105 to 106; `stand-in-warm` red over blue 24, 20 and 17 against 16, 14 and 9 by the
game's light alone; `stand-in-fade` 106 119 155 172 177 on 1.21.11, 105 124 151 169 169 on 1.21.1; `stand-in-facing`
within 2 to 3, pink 0.47 to 0.51; `stand-in-item` blueness +28, +27, +23 against the wall's +31, +32, +24, green kept
0.48 to 0.50 against 0.46 to 0.49; `own-glow` tops moved 0 to 1, the pad beside +78 to +97; `stand-in-first` the
icing within 2 of its own; `particles` the smoke by the strip standing in red share 0.474, 0.465 and 0.461 against
0.476, 0.470 and 0.463 lit plainly; `hand` 0.221, 0.221 and 0.229 standing in; `dim-room`, `colours` (0.46 to 0.47,
the stand-in hall 0 apart), `steady` (red 174 to 178 throughout) and `quiet`. `strip-room` read 2.1 times on 1.21.11
and 3.0 on 1.21.1 with four clients running (bar 3.3); 26.3 has no GPU timer here.

With four clients running, 1.21.11's and 26.3's windows drew about 30 frames a second (`stand-in-fade` handed 4 frames
of the fade, not 16), and `stand-in-first`'s pad beside the cake read in steps, 62 62 99 99 99 62 62 62 a tick apart,
where main read 62 75 95 107 107 82 72 62. Played alone it read 63 81 94 112 112 95 76 65 and 16 frames.

Then the stand-in sums shared, a light standing in shaded once on a particle and the hand, the point helpers renamed
and the built-in pack's colours raised to full brightness, every check above with `block-lights` and `entity-lights`
played again on the three nodes, each held but `strip-room` once (below): `stand-in-dim` 0.52 to 0.54; `stand-in`
blueness +83, +81, +74; `particles` the smoke by the strip standing in 0.468, 0.473 and 0.465 against 0.469, 0.473
and 0.465 lit plainly; `hand` 0.221, 0.221, 0.229; `block-lights` the soul lantern's pad blue over red 94, 91 and 77,
a held soul torch's 127, 125 and 120 (26.3, 1.21.11, 1.21.1); `quiet` on 1.21.1 with Sable, the log quiet. The
screenshots of the built-in pack show its pools as before. `hand`'s new row, a light-blue light told to stand in at
the eye with no light block there, lit the wool as plainly (83,134,159 against 83,134,159 on 26.3, 83,134,159 against
83,133,159 on 1.21.11, 129,204,232 against 130,204,233 on 1.21.1), where before the shared pass it left it unlit
(44,44,78 against 83,134,159 on 1.21.11). `strip-room` on 1.21.11 read 3.6 times (2.8, 9.5 and 10.2 ms) with five
clients running and 2.9 (3.8, 8.4 and 11.2 ms) with three.

Not played: Fabric, 26.1.2 and 26.2; under Sodium, Iris or a shader pack; Veil's lights, which take no stand-ins; a
light past full intensity, held to full strength by the mark.

## Glass's review, 17 Nov 2026

After the glass tint's review: rays aimed past the face a light shines from beyond; a light standing in past glass
taking its hue from what it delivers; `glass-strip` asserting its control and `glass-blink` playing a strip standing
in as well, both reading the volume worked out again; and the tints' loose ends (docs/plan.md 5).

Each new or changed check seen failing on 1.21.11 NeoForge, on its fault: `glass-strip` with the strip's light not
added, its control read a rise of 0 on clear glass and on clear panes; `glass-blink` and `glass-blink-strip` with the
grid not told of glass changing read volumes made 3, 3, 3, 4, 5 and 6 throughout, coloured 0, 0, 1, 0 and 0
throughout, and with a volume held back while worked out again 301 of 301 and 292 of 302 frames held back.

| | `glass-strip`: red glass, pane against clear; clear's rise | `glass-blink`: made, coloured | `glass-blink-strip`: made, coloured | `glass-stand-in`: past the pane redder, warmer |
|---|---|---|---|---|
| 1.21.11 NeoForge | 0, 0; 100, 100 | 28 to 32; 1, 0, 1, 0 | 33 to 37; 1, 0, 1, 0 | +48, 0 |
| 26.3 NeoForge | 0, 0; 99, 99 | 28 to 32; 1, 0, 1, 0 | 33 to 37; 1, 0, 1, 0 | +47, 0 |
| 1.21.1 NeoForge, Sable 2.0.6 | 0, 0; 100, 100 | 28 to 32; 1, 0, 1, 0 | 33 to 37; 1, 0, 1, 0 | +41, 0 |

Every frame was shown on every row (80 to 316 watched), `glass-tint` read +18 and 0.81 to 0.82 as before, and
`walls`, `mounted`, `particles`, `hand`, the stand-in checks and `quiet` held (1.21.1 with Sable). 1.21.11 and 26.3
played before the last rebase onto main, 1.21.1 after it, and the glass checks, `particles` and `quiet` held again on
1.21.11 after it.

The cost of a light standing in past glass, on 1.21.11 NeoForge with other clients running (load 4 to 50): 64 strips
standing in on the room side of a red glass wall 16 blocks long, seen from beyond it, the translucent pass held off
so only the volumes' reads differ, frame time over the same wall of clear glass. Facing into the room, where past the
glass a strip delivers nothing and its volume is read for its hue alone: +3.4 to +3.8 ms before the change and
after, +1.6 with the hue read only for the 16 kept, which left the rest in their own hue and so was not kept. Without
a facing: +2.5 to +5.0 before, +2.7 to +4.0 after. The pass over the translucent wall adds about as much again,
before as after. A screenshot from beyond the wall shows the pad past it pink, as before the change.

## `particles` made steady, 17 Nov 2026

Three of `particles`' bars failed now and then and held on replay: a flame's blueness by a blue light (6 against 5,
26.3), an end rod's channel against held off (10 against 8, 1.21.1 and under Sodium with Fabulous graphics), and
smoke standing in against noon (23 against 17 under Embeddium, 21 against 16 in the plain game). An audit found three
more: the held-off control was printed but never asserted, nothing checked that the light blocks gave light, and the
bars for dust from behind, campfire smoke and grey smoke sat 1 to 4 under their lowest readings.

The glowing kinds were six rounds of six bursts by Luminel's shader, then six held off, a second after each switch.
Flames live up to 2.2 seconds and end rods 3 to 3.6, so how many were still about the spot changed from block to
block: on 1.21.11 a block's mean scattered by 6 to 7 where its bursts alone would give 4, and the change over six
rounds by 2 to 3 a channel. Held off was no baseline on 26.3 either, where Luminel's passes light the game's own
glowing particles: flames' blueness moved 2 to 3 against it, sparks' blue 4 to 8.

Every kind is now read in pairs, beside the light and with it taken away, eight ticks apart (white dust took the
whole change within six), each pair starting as the last ended, so the order alternates and the ageing between the
two (an end rod 11 dimmer) cancels; a reading is the mean change over the pairs. Flames and end rods take 16 pairs of
one burst each, dust and campfire smoke 8. Electric sparks live three or four ticks and the hidden window draws ten
frames a second, so a burst is caught at one age or the next: each of their readings has two bursts of its own a tick
apart, a pair scattering by 10 (13 with one burst), and they take 48 pairs. On 26.3, 48 pairs of sparks by a blue
light read -9 in blue by the shader against held off, and -2 lit against unlit. Grey smoke, which rises fast, is
burst afresh for each reading, 120 a burst (by the strong light +12, where 40 read +6).

Held off, the same pairs must find dust and campfire smoke unlit, so the light is the shader's: lit less held off at
least the bar. Where a pass of Luminel's lights them held off the control cannot say, and the check only reports it:
opaque particles drawn before the first pass on 26.x and under Iris on 1.21.11 (dust +70 to +109 held off), and
translucent ones under 26.x's improved transparency (campfire smoke +23). The bars sit at about half the lowest reading,
where no light reads 0: dust 20, campfire smoke 12 (ten puffs a burst; two read 8 to 22), grey smoke 6. The light blocks
alone must raise the smoke's red by 5 and more than its blue, the mean of three readings each (+10 to +14, blue +5 to
+7), and the strip lit plainly must raise its red share by 0.1 over unlit (0.47 against 0.26).

Smoke standing in, 120 particles a burst, was held to noon's 40 at another spot, which cover less of it: at the
strip's spot noon read 26 to 28 by 120 and 20 to 23 by 40. Each spot now reads noon by its own burst, in turn with
the reading noon bounds, four rounds; the strong light is taken away for noon, while the strip stays, as noon's full
light leaves nothing for it to add (26.8 with it, 28.5 without).

Three runs in a row on each node at bc3b030, a client kept running (five each of earlier forms of the change held
on 1.21.11 and 26.3); the most any glowing kind's channel moved by a light, and the run's length:

| | dust: before, behind, held off | campfire smoke, held off | grey smoke | light blocks: red, blue |
|---|---|---|---|---|
| 1.21.11 NeoForge | +53 to +77, +48 to +57, 0 | +27 to +43, 0 | +12 to +13 | +12 to +13, +5 to +6 |
| 26.3 NeoForge | +65 to +81, +50 to +60, +83 to +85 | +24 to +36, -1 to 0 | +12 to +13 | +12 to +14, +5 to +7 |
| 1.21.1 NeoForge, Sable 2.0.6 | +42 to +52, +36 to +40, 0 to +1 | +33 to +35, 0 | +12 | +10 to +11, +5 to +6 |

| | grey smoke against noon | standing in against noon | glowing | run |
|---|---|---|---|---|
| 1.21.11 NeoForge | 21 to 22, 26 to 28 | 20 to 23, 27 to 28 | 2 | 317 to 329 s |
| 26.3 NeoForge | 20 to 22, 26 to 27 | 20 to 22, 26 to 27 | 4 | 318 to 330 s |
| 1.21.1 NeoForge, Sable 2.0.6 | 18 to 20, 21 to 23 | 18 to 19, 22 to 23 | 2 | 314 to 334 s |

Once more on each at efddeaa, from a fresh client, it held alike (1.21.11 347 s, 26.3 356 s with dust +101 held off,
1.21.1 394 s). The old check took 336 s on a running 1.21.11 client. Other agents' clients ran throughout.

Faults, each played once with the change made for it and taken out after: on 1.21.11 the particle shader adding none of
the lights failed the dust, campfire and grey smoke bars (+0 each, and +0 held off); halving a glowing particle's light
wherever a light reaches it failed the glowing bar (-13 to -21 for every kind by both lights). On 26.3, with the first
pass's light on held-off dust not excused, light blocks of level 0 and a white strip, the control failed (dust +55, held
off +70), the light blocks' reading (red -1, blue -1) and the strip lit plainly (red share 0.325 against 0.253 unlit).
Under `--backend none` the check is skipped, as before: the status says `particles=off`.

## A thin model's face beside a light standing in, 17 Nov 2026

A strip whose bars lie a sixteenth thick against its block's far side, its light along their middle, had its emissive
faces dimmed twice by the light's strength: a pixel stepped a sixteenth back from a bar's face landed in the block
behind, not the light's own (docs/plan.md 5). `stand-in-own-face`: the light-blue strip (60C8FF, reach 12) over light
blocks of level 12 on the pad, a white carpet in the middle cell, the strip lying inside it a 32nd over the pad,
standing in, at full and then at half intensity. The carpet's top by the game's light alone, at full and at half:

| | before | now |
|---|---|---|
| 1.21.11 NeoForge | 199 181 176; 115 172 247; 90 118 183 | 196 177 173; 196 177 172; 197 178 174 |
| 26.3 NeoForge | not played | 197 180 178; 198 181 178; 199 181 179 |
| 1.21.1 NeoForge, Sable 2.0.6 | not played | 186 176 172; 188 178 174; 185 174 171 |

At half the pad a block beside it rose 0.52 of its lift at full before, and 0.53, 0.50 and 0.53 now; the strip stood
in for its four light blocks. The screenshots show the carpet recoloured and dimmed blue before, and as the game lights
it now, the pad round it blue.

Played after on the three nodes, each held: `stand-in` blueness +81, +83, +74 (1.21.11, 26.3, 1.21.1); `stand-in-dim`
0.51 to 0.55; `stand-in-warm`, `stand-in-fade`, `stand-in-facing` (pink 0.48 to 0.51), `stand-in-graze` (0.20 to 0.22
at 0.2), `stand-in-item` (+28, +28, +23 against +31, +33, +24); `own-glow` tops moved 0 to 2; `stand-in-first` the
icing within 1 of its own; `particles` the smoke by the strip standing in 0.473, 0.467, 0.460 against 0.473, 0.469,
0.465 lit plainly; `hand`, its light standing in for no block as plainly lit; `strip-room` 2.7 on 1.21.11 and 1.5 on
1.21.1 times the strips with neither, other clients running (26.3 untimed); `quiet`, on 1.21.1 with Sable.

Not played: the consumer's own strips, whose faces this was for; Fabric, 26.1.2 and 26.2; under Sodium, Iris or a
shader pack. A model thinner than a 32nd on its block's far side, glow lichen's, still takes the light standing in.

## Glass's re-review, 17 Nov 2026

The kept hue codes taken out again, a light standing in past glass reading its hue with `hueAt` where its reach is
summed; a light in a block shining through its nearest face onto open air; `glass-doorway`; and `glass-blink-strip`
asking that its strip stand in (docs/plan.md 5).

The faults the new checks were seen failing on, on 26.3 NeoForge: `glass-doorway` with the kept hue codes read 7 to
52 apart from clear glass along the doorway's line, its blue lost (a hue with blue 255 decoded as blue 0, the
yellow-green stripe a consumer saw past a doorway); `glass-blink-strip` with its strip told not to stand in read 298
of 298 frames standing in for none. Played with a pure white light, `glass-doorway` lost only hues that rounded to
white and failed by chance (24 apart in one run, 2 in the next); read by raw channel, it moved with the picture's
brightness between readings (4 to 6 apart once in a full replay), so it reads redness and blueness with a cool white
light.

| | `glass-doorway`: most apart along the line; shut, redder | `glass-stand-in`: past the pane redder, warmer | `glass-blink-strip`: frames standing in for none |
|---|---|---|---|
| 1.21.11 NeoForge | 2; +84 | +47, 0 | 0 |
| 26.3 NeoForge | 2, twice; +85 | +47, 1 | 0 |
| 1.21.1 NeoForge, Sable 2.0.6 | 2; +81 | +40, 0 | 0 |

Every frame was shown and every other check held on every row (`walls`, `mounted`, `glass-tint`, `glass-strip`,
`glass-blink`, `particles`, `hand`, the stand-in checks and `quiet`, 1.21.1 with Sable). On 26.3 the full replay
played the earlier `glass-doorway`, which failed by its raw channels (above); the cool white one then held twice.
Not played: a quiet GPU for the kept hue codes' cost against `hueAt` (a consumer's own measurement of a backlit
window found no cost to read); Fabric, 26.1.2 and 26.2.

## Full-bright drawing beside a light standing in, 17 Nov 2026

Whether a light standing in relights what the game draws at full brightness (docs/plan.md 5). A red strip (FF0000,
reach 12, facing up) standing in for light blocks of level 12, at midnight on 1.21.11 NeoForge; each spot read against
`luminel:backend none`, at full strength, at half (800000) and not standing in, before the change:

| | none | full | half | not standing in |
|---|---|---|---|---|
| White glow-ink text, oak sign two blocks south of the cells, facing them | 252 252 252 | 255 121 186 | 190 121 185 | 255 252 252 |
| The same on a wall sign a block over a run of cells at the wall's foot | 252 252 252 | 178 124 184 | 152 124 185 | 253 252 252 |
| A diamond sword's blade in a glow item frame beside it | 38 108 97 | 38 51 68 | 27 52 69 | 55 108 97 |
| White concrete in another glow item frame | 101 104 105 | 101 43 72 | 71 43 73 | 133 104 105 |
| Glowstone's face in the sign's place (control) | 138 106 69 | 250 106 69 | 209 106 69 | 250 106 69 |

Now a pixel brighter than white would show under the game's light keeps its picture as the base the lights are
screened into: the standing sign's text reads 255 252 252 and 254 252 252, the wall sign's 253 252 252 and 252 252 252.
The glow frames' items are drawn full-bright but shaded to about half, no brighter than the wall beside them, and read
as before (the blade 38 51 69 and 27 52 69, the concrete 102 42 71 and 70 43 73); glowstone reads as before.

`stand-in-glow-text` plays the standing sign; the text by the game's light alone, at full and at half, and the
sign's wood alone and at full:

| | text, now | text, the test taken out | wood |
|---|---|---|---|
| 1.21.11 NeoForge | 252 252 252; 255 252 252; 254 252 252 | 247 96 174; 166 97 174 | 105 75 46; 204 29 31 |
| 26.3 NeoForge | 255 255 255; 255 255 255; 255 255 255 | 255 96 175; 169 95 174 | 114 84 52; 220 32 36 |
| 1.21.1 NeoForge, Sable 2.0.6 | 252 252 252 three times | the same | 107 83 50; 215 32 31 |

The test was taken out of the dev client's shader and the resources loaded again. 1.21.1 draws the sign's text after
the light, so nothing lights it there either way. The screenshots show the text pink under the strip before and white
now, the wood and the pad red either way.

Played after, each held: on 1.21.11 every stand-in check, `own-glow`, `stand-in-first`, `dim-room`, `colours` (the
stand-in shader's surfaces 0 apart), `strip-room` (2.2 times the strips with neither), `block-lights`, `dark-wall`,
`dim-wall`, `particles`, `hand` and `quiet`; on 26.3 `stand-in` and `stand-in-own-face`; on 1.21.1 with Sable
`stand-in`, `stand-in-dim`, `stand-in-own-face`, `stand-in-item`, `own-glow`, `stand-in-first` and `quiet`. Other
agents' clients ran throughout.

Not played: Fabric, 26.1.2 and 26.2; under Sodium or Iris; a consumer's own full-bright art; text in darker dyes.
An item in a glow item frame, and full-bright art no brighter than white under the game's light, still take the
light standing in as a lit surface does.

## Glass's doorway control, 17 Nov 2026

`glass-doorway` held with no light drawn: its shut doorway read +26 redder where the camera saw the red glass itself,
1.75 and 2 blocks out, below the wall's top. It now reads the shut doorway only from 2.25 out, and asks that the light
standing in raise the pad's blue past clear glass by `DOORWAY_BLUER` over the block's light alone. Standing in where it
delivers less than the block's light, the light turns that light to its hue without adding to it, so the farthest spot
reads +33 to +41, under LIT on two nodes, and a reach of 8 changed that by a point; at 4.5 and 4.75 out, where the light
alone raised blue by 2, it read +11 and +20, and those spots are no longer read. With the light never added it read blue
0 to 1 and the shut doorway 0 (26.3); with the kept hue codes put back, 8 to 54 apart along the line (1.21.11). Two unit
tests pin a light shining through its nearest open face: a lamp in a corner whose nearest face is blocked, and a strip
lifted into glass beside a floor; on the rule before, they read 1.0 past the lamp's far side and white through the
glass.

| | `glass-doorway`: most apart; blue raised, nearest to farthest; shut, redder |
|---|---|
| 1.21.11 NeoForge | 2, twice; +61 to +41, +59 to +40; +49, +53 |
| 26.3 NeoForge | 2, twice; +54 to +35, +54 to +34; +53, +53 |
| 1.21.1 NeoForge, Sable 2.0.6 | 2, twice; +51 to +33, +52 to +33; +53, +48 |

Played before and after the full-bright fix above; the other glass checks and `quiet` held on every row. Not played:
Fabric, 26.1.2 and 26.2.

## Samplers each pipeline names, 17 Nov 2026

Each pipeline of Luminel's shaders names only the samplers its shader reads before 26.2, as OpenGL drops the rest,
and from 26.2 every one it declares, as Vulkan asks, and each pass binds only those its pipeline names (docs/plan.md
5). The hand's lightmap named the tiles, which it never reads, and the game warned of them at every start; on 1.21.11
and 1.21.1 NeoForge it no longer does, and `hand`, `glass` and `quiet` held there (the wool +93 and +129 by a light at
the eye, the glass +50 and the pad under it +125 on both).

On 26.2 NeoForge, on OpenGL, before and after each pass bound only what its pipeline names; redness against the
light held off:

| | Glass, held off | Glass | Pad, held off and lit | Water, held off | Water | Sunk strip, held off | Sunk strip |
|---|---|---|---|---|---|---|---|
| before | 0 | +50 | +125, +125 | +26 | +76 | +25 | +57 |
| after | 0 | +50 | +125, +125 | +27 | +76 | +24 | +55 |

| | wool, light at the eye | `luminel:hand off` | before the player | behind | short of the eye | light blue standing in, without the block, lit plainly |
|---|---|---|---|---|---|---|
| before | +92 | +0 | +61 | +0 | +0 | 0.221, 0.221, 0.330 |
| after | +96 | +0 | +63 | +1 | +1 | 0.221, 0.221, 0.330 |

After, `glass-stand-in`, `stand-in` (blueness 83 standing in, red 106), `particles` and `quiet` held there too. The
game warns there once a start of each sampler a pipeline names and its program drops, as from 26.2 the second pass
and the hand's lightmap name every one their shaders declare: SceneSampler, LightmapSampler, GameLightSampler,
SurfaceSampler and SurfacePaletteSampler, and TileSampler. Asked for Vulkan (`--graphics vulkan`), 26.2 started on
OpenGL here ("Using graphics backend OpenGL"), and `glass` and `water` read as above (+50, +76, +55).

With each pass binding only what its pipeline names, the same checks held on 1.21.11 and 26.3 NeoForge, on OpenGL:
glass +50 and +50, water +77 and +77, the sunk strip +56 and +56, the wool +96 and +96, `stand-in` blueness 81 and
83 standing in, and `glass-stand-in`, `particles` and `quiet` as before.

Not played: 26.2 under Vulkan, whose source refuses a pipeline without a sampler its shader declares; Fabric; 26.1.2.

## `stand-in-own-face` made steady, 17 Nov 2026

On a freshly started 1.21.11 client the carpet's top read 196 175 171 by the game's light alone and 200 181 176 at
half, 6 apart against the bar of 5. The cause is the game's own light, not the first frames: its lightmap's block
light flickers a little every tick (`LightTexture`'s flicker, its block factor). Forty frames two ticks apart of the
carpet's top by the game's light alone read r 197 to 200, g 178 to 181, b 174 to 177, and as many with the strip
standing in at half read g 174 to 183, their means within 1.5 of each other; the pad lit by the strip alone held
within 2. Each reading is now the mean of sixteen frames five ticks apart (`readSteady` in tools/playtest/pad.mjs).

Freshly started clients, one run each, the carpet's top by the game's light alone, at full and at half:

| | runs | readings | most apart |
|---|---|---|---|
| 1.21.11 NeoForge | 5 | 197 178 173, 198 179 175, 199 180 176; 198 179 175, 196 177 172, 197 177 173; 197 178 174, 198 179 175, 199 180 175; 197 178 173, 198 179 175, 197 178 173; 198 179 175, 198 179 174, 198 179 175 | 3 |
| 26.3 NeoForge | 3 | 198 181 178, 197 180 178, 199 182 179; 197 180 178, 198 181 179, 200 183 179; 198 181 178, 198 181 178, 198 181 178 | 3 |

With the 32nd step taken out of the shader (`luminelInOwnBlock` by a sixteenth's step alone), on a fresh 1.21.11
client, it read 198 179 175, 115 172 247 and 90 119 183 and failed. Eight frames four ticks apart held too (five
1.21.11 runs within 3, three 26.3 runs within 4), so sixteen were taken. `particles`, whose mean the readings share,
held on 1.21.11. Other agents' clients ran throughout. `own-glow` and `stand-in-first` read faces the game's block
light lights against the same bar from single frames and were not changed.

## The glow test at a wall's foot, 17 Nov 2026

Whether the test for what the game draws full-bright (docs/plan.md 5) mistakes a lit surface for a glowing one where
our reading of the game's light falls short of what the game drew. A strip standing in, lying in the edge where a
white concrete wall meets the floor over light blocks of level 12, reach 12; the wall 0.05, 0.15, 0.3 and 0.6 up and
the floor 0.1, 0.2, 0.4 and 0.8 out, each the mean of eight frames, with the test and with it taken out of the dev
client's shader: on 1.21.11 NeoForge in red, grey (808080), light blue (60C8FF) and dark blue (30648C), and on 26.3
in the first three, every spot read within 1 either way. The same strip in the middle of its cells into an inside
corner, in red at full and at half, on white concrete and on snow, read within 1 too. With the test starting at 0 and
whole by 0.02, one spot of snow's corner, the north wall a quarter block from the corner and up, kept its warm light
(green 35 to 68); starting at 0.025 it did not, so a lit surface there shows at most about 0.025 past white.

A consumer's corner strip, its own block at the wall's foot, read otherwise on 26.3: the wall 0.15 up 165 46 72
without the test and 171 49 74 with it, the floor 0.2 out 180 58 92 and 186 60 93, every other spot within 1, the
test about 0.07 there. So the test now starts at 0.1 and is whole by 0.2. Glowing text shows past 0.32: with the test
starting there on 26.3 `stand-in-glow-text` still read 255 255 255 throughout, and with 0.1 and 0.2 as well. No play
check holds the corner strip's case, as no vanilla block shows it.

## The stand-in checks made steady, 17 Nov 2026

The other stand-in checks that held a reading of what the game's light alone lights to a bar of 5 now read it as
`stand-in-own-face` does, the mean of sixteen frames five ticks apart (`readSteady`, `readPointsSteady`): `stand-in`
(the pad by the game's light, under the strip and standing in), `stand-in-warm`, `own-glow`, and the steady readings
`stand-in-fade` and `stand-in-first` hold their tick-by-tick samples to. Those samples stay single frames, a tick
apart, as what they catch happens within a tick; the icing they read moved by at most 1 between ticks. Left as they
were: `stand-in-dim`, `stand-in-graze` and `dim-room`, whose bars are shares, `stand-in-item`, whose bars lie 10 or
more from its readings, and `light-files`' blue over red, about -7, which a flicker of a few hundredths scales by
under 1 (not measured).

Three freshly started clients on each node, every check held:

| | `stand-in`: alone, over, standing in (red); back | `stand-in-warm` red over blue | `own-glow` tops | `stand-in-first` icing |
|---|---|---|---|---|
| 1.21.11 NeoForge | 176-177, 196, 105; 196-197 | +16 alone, +23 to +24 standing in | 0 and 0 | 101-102, within 1 |
| 26.3 NeoForge | 175-177, 196-198, 105-106; 196-197 | +14 alone, +21 to +22 standing in | 0 and 0 | 98-99, within 1 |

Each failed on its fault as before, played once on 1.21.11: `stand-in` with nothing taken out (blueness 21 standing
in, red 197); `stand-in-warm` with a warm light's hue not turned to its blocks' (red -2 over blue); `own-glow` with
neither step finding a light's own block (tops moved 77 and 98); `stand-in-first` with a light counted as standing in
only once it has taken its blocks over (the icing 128 to 211); `stand-in-fade` with a light taken away letting its
blocks go at once (red 188 a tick after, against 177, and its fade's frames standing in for none). Other agents'
clients ran throughout.

## The corner strip's edge, corrected, 17 Nov 2026

"The glow test at a wall's foot" above took the consumer's readings for lit surfaces keeping warm light, and moved
the test's start to 0.1; that move did not address them, as their replay at 16-frame means showed (6f4a6f3 and
671986b alike, aec914c apart). Played on 1.21.11 NeoForge with the consumer's jar in the dev client's mods for this
run only: its corner strip along a white wall's foot, lit red, seen from 1.2 blocks east, close. With the stand-in
shader drawing, in place of the picture, the test's reading (red: 0.5 plus twice how far past white, green: how far
it keeps the picture), the wall and floor read red 79 to 100 and green 0 throughout, short of white by 0.05 to 0.19,
and only a line along the bar's edges read 255 255: the rows of the bar's own emissive faces where they meet the wall
and the floor. One row of pixels at a time across the bar's lower edge, the strip lit, with the test, held to none and
without the test:

| row | with the test | backend none | without the test |
|---|---|---|---|
| bar | 250 47 63 | 250 47 63 | 250 47 63 |
| edge 1 | 252 49 67 | 250 47 63 | 215 34 54 |
| edge 2 | 254 51 70 | 252 47 63 | 179 20 44 |
| edge 3 | 206 57 84 | 211 67 78 | 168 41 71 |
| floor | 160 62 99 | 169 89 93 | 160 62 99 |

The upper edge alike (252 49 67 with, 218 34 54 without, 250 47 63 held to none). The floor and wall themselves read
the same with the test and without; the edge rows are the strip's own faces, which the own face's step misses as their
normal is the neighbouring face's, and which the test keeps as the game drew them. The jar and the mod's config files
were taken out of the run folder afterwards.

## Slabs, stairs, snow, doors and trapdoors by their shapes, 17 Nov 2026

Slabs, stairs, snow, doors and trapdoors stop our light by their shapes (docs/plan.md 5). Before, on 1.21.11 NeoForge:
a red light of reach 6 a block under a ceiling of bottom slabs reddened the walls of the room over it by 33 from the
floor up, one under top slabs by 22, a closed oak door let through what an open one did, and a closed trapdoor lit the
dark room's ceiling over it +59. The face rule tried first (c6b693b) put a wall in snow one layer deep, or beside closed
bottom trapdoors, dark from the layer's top to half a block up; it was reverted.

`partial-blocks`, redness over the same spot unlit:

| | over slabs, stairs; shadows off | a light on a slab: over; under, 0.6 and 0.1 below the ceiling | a 32nd under the trapdoor: over, under; over, shadows off | door closed, open; closed, shadows off | standing in past the closed door: redder, warmer (the light block's alone) | rails: over air, moved; past leaves | wall over each floor, against the bare pad |
|---|---|---|---|---|---|---|---|
| 1.21.11 NeoForge | 0, -3; +90, +57 | +129; 3, 18 | -2, +78; +117 | 0, +74; +87 | +34, 0 (35) | +95, +62, 0; +73, -2 | 0 at each |
| 26.3 NeoForge | 0, -3; +90, +57 | +129; 3, 18 | -2, +77; +117 | 0, +74; +87 | +40, 0 (36) | +96, +62, 0; +73, -1 | 0 at each |
| 1.21.1 NeoForge, Sable 2.0.6 | 0, 0; +90, +60 | +128; 3, 18 | +1, +79; +120 | 0, +74; +87 | +39, 0 (29) | +96, +62, 0; +73, -1 | 0 at each |

The floors were snow one, four and seven layers deep, bottom slabs, dirt paths and closed bottom trapdoors, the wall
read 0.1, 0.25 and 0.4 over each top, lit +136 at least over the bare pad; slab tops and stair treads beside a light
read as with shadows off on every row (lit +43 to +123). The 18 under a slab carrying a light is its cell, lit and half
open, blended into the wall within half a block of it, as the rule leaves it.

Each part seen failing on its fault, on 26.3 NeoForge: with shadows off the leaks came back (above); with part-filled
cells closed, as 47a58ce had them, the wall over snow one layer deep read -136, -143 and -41 against the bare pad, and
over closed trapdoors likewise; with blocks that stop a player but not light counted solid, the pad past the leaves
read 70 darker. A threshold closing cells at least half filled held every part, the light on a slab reading 0 at 0.1
below the ceiling: no scene was found where it reads otherwise.

The shots: the room over the slab floor dark round the light under it; the wall over each floor lit down to it; the
closed door from past it, the pad dark and the floor of the door's own block past its plate faintly red; the slab tops
and stair treads lit evenly.

`walls`, `mounted`, the six glass checks, the eleven stand-in checks and `quiet` held on every row as before (`walls`
+71 before the wall and 0 behind it, `mounted` +89 and +83, past red glass +18 with 0.82 of its red kept), and on
1.21.1 with Sable `ship-light`, `ship-cabin` and `ship-roof` held.

Cost on 1.21.11 NeoForge, another agent's client running (load 5 to 10), so rough: a volume of reach 8 over a floor, a
wall and a pillar, warm in Java, 0.23 to 0.25 ms over slabs and 0.22 to 0.23 over stairs against 0.17 to 0.19 over full
blocks; in game, 16 lights of reach 8 over a floor 17 blocks square swapped under them, the 16 volumes made again in
3.6 to 5.0 ms of work over slabs against 3.1 to 4.5 over full blocks (the status's average over the 64 frames round the
change, held to the millisecond a frame); frame times by `perf 5s`, the frame rate and idle cap lifted, alternated
three times, 5.2, 5.9 and 4.3 ms over slabs against 6.2, 6.3 and 4.5 over full blocks.

Not played: Fabric, 26.1.2 and 26.2; Veil's lights, whose occlusion keeps its own rule; a ship with slabs in its hull.

## Dense stand-ins, 17 Nov 2026

The stand-in pass shading each light once played, every check, on 1.21.11 and 26.3 NeoForge and on 1.21.1 NeoForge
with Sable 2.0.6: each held or was skipped (no shader pack, no Create, no Sable but on 1.21.1; on 26.3 `alpha`, and
`timer` and `strip-room` as its OpenGL device has no GPU timer), but on 1.21.1 `timer` once, one light 0.466 ms and 64
lights 0.452 ms with another agent's client running; played again it held (0.717 and 1.108 ms), `quiet` with it.
`strip-room` read 5.9, 8.1 and 10.2 ms on 1.21.11 (1.7 times, other clients running) and 2.6, 3.4 and 3.5 ms on
1.21.1 (1.4 times). The stand-in hall drawn by the stand-in shader read 0 apart on all three; `stand-in-first`'s
icing 102, 99 and 100 by the game's light alone and within 2 of that on every tick. Rebased onto the partial blocks
(3d72194), the stand-in checks, `own-glow`, `walls`, `mounted`, `strip-room` and `quiet` held again on 1.21.11
(`strip-room` 4.8, 7.1 and 7.6 ms). The cost and the pictures are in docs/plan.md 5, dense stand-ins.

## A stand-in pixel's strongest light per channel, 17 Nov 2026

The strongest and the next most kept channel by channel, with the growing decided in two steps, played on 1.21.11 and
26.3 NeoForge and on 1.21.1 NeoForge with Sable 2.0.6: the stand-in checks, `own-glow`, `stand-in-first`, the three
glass checks of a light standing in, `colours` and `quiet`, all held on each, `quiet` with Sable's Veil reading the
shader. Shots of a wall of red and green strips standing in, under the shader before and this in turn, read within 3
of 255 at night and within 1 at noon, as two shots under one did.

## The partial read, 17 Nov 2026

A part-filled block's cell is read by how much of its open box a place's block covers (docs/plan.md 5). Before
(3d72194), weighed by its open share, on 26.3 NeoForge: a light lying on a slab reddened the wall of the room under it
0.1, 0.3 and 0.6 under the ceiling by 18, 19 and 3 (on a full block 2, 3, 2), and lit from under a ceiling of slabs
that wall read +97, +124 and +153 against +116, +144 and +157 under full blocks.

`partial-blocks`, redness over the same spot unlit:

| | the wall under it, a light on a slab; on a full block | the wall under a ceiling lit from under it: slabs; full blocks | the wall over each floor against the bare pad |
|---|---|---|---|
| 1.21.11 NeoForge | 0, 0, 0; 2, 3, 1 | +113, +141, +156; +115, +144, +157 | 0 at each |
| 26.3 NeoForge | 0, 0, 0; 2, 3, 2 | +114, +141, +156; +116, +144, +157 | 0 at each |
| 1.21.1 NeoForge, Sable 2.0.6 | 0, 0, 0; 1, 2, 1 | +114, +142, +156; +116, +144, +158 | 0 at each |

The rest of `partial-blocks` read as in the section before, and `walls`, `mounted`, the glass and stand-in checks and
`quiet` held on every row, with `ship-light`, `ship-cabin` and `ship-roof` on 1.21.1.

Cost on 1.21.11 NeoForge (load 3 to 4, another agent's client running): 16 lights of reach 8 over a floor 17 blocks
square of slabs among pillars a block across, whose shadows have the floor read throughout, seen from 14 blocks over
it, the frame rate and idle cap lifted, each reading 32 seconds after the floor was swapped so the pass's timer read
it alone: the pass 2.65, 2.65 and 2.81 ms against 1.66, 1.61 and 1.67 with 3d72194's single read, and over full blocks
1.77, 1.80 and 2.02 against 1.74, 1.77 and 1.64; frame times by `perf 5s` 3.4, 3.2 and 3.3 ms against 2.3, 2.1 and
2.2. Over the same floor without the pillars, where nothing is shadowed and so nothing read, frame times read the
same over slabs as over full blocks (2.2 to 2.5 ms against 2.3 to 2.5).

## Plates and the fast box, 18 Nov 2026

A part-filled cell counts for nothing across a face its open box, or the place's own cell's, falls short of; a
partial volume reads its eight cells apart only outside a cell's fast box; an outer corner of stairs holds the
largest box of its open part (docs/plan.md 5). On 13b6e4e, a light lying on a ceiling of closed oak trapdoors
reddened the lower room's wall 0.1, 0.3 and 0.6 under the ceiling by 41, 5 and 0 (on a full block 2, 3, 1), read over
spots of 0.08 that keep off the room over it seen through the trapdoors' holes, and the pad within the closed door's
block, 0.3 past the wall's face, by 9 (+85 with shadows off), on 1.21.11 NeoForge.

`partial-blocks`, redness over the same spot unlit:

| | a light on the trapdoors; on a full block | the pad within the closed door's block; shadows off | a light on a slab, the wall under it | the wall over each floor against the bare pad |
|---|---|---|---|---|
| 1.21.11 NeoForge | 0, 0, 0; 2, 3, 1 | 0; +85 | 0, 0, 0 | 0 at each |
| 26.3 NeoForge | 0, 0, 0; 2, 3, 2 | 0; +85 | 0, 0, 0 | 0 at each |
| 1.21.1 NeoForge, Sable 2.0.6 | 0, 0, 0; 1, 2, 1 | 0; +86 | 0, 0, 0 | 0 at each |

The rest of `partial-blocks` read within a point of the section before; `walls`, `mounted`, the glass and stand-in
checks and `quiet` held on every row, with `ship-light`, `ship-cabin` and `ship-roof` on 1.21.1 (43, 43 and 47 held).

## The partial read's cost, 18 Nov 2026

On 1.21.11 NeoForge, another agent's client running (load 3.5 to 6), the frame rate and idle cap lifted: 16 red lights
of reach 8 over a floor 17 blocks square among pillars a block across, whose shadows have the floor read throughout,
seen from 14 blocks over it; the floor swapped between bottom slabs and full blocks three times a session, each reading
32 seconds after the swap so the pass's timer read it alone, frame times by `perf 5s`. Each build was played in two
sessions, there and back; ranges over both, in ms.

| | slabs: pass | slabs: frame | full blocks: pass | full blocks: frame |
|---|---|---|---|---|
| 3d72194's single read | 1.52 to 1.73 | 2.00 to 2.38 | 1.56 to 1.74 | 2.02 to 2.35 |
| 13b6e4e, eight texels a place | 2.65 to 2.84 | 3.23 to 3.49 | 1.78 to 1.92 | 2.33 to 2.48 |
| ef56ef1, the fast box | 2.13 to 2.26 | 2.70 to 2.77 | 1.91 to 1.96 | 2.45 to 2.55 |
| ef56ef1 with a 512th of slack | 2.09 to 2.14 | 2.67 to 2.72 | 1.85 to 1.95 | 2.46 to 2.74 |
| ef56ef1 without the partial read in the shader | 1.56 to 1.58 | 2.07 to 2.09 | 1.57 to 1.58 | 2.09 to 2.10 |
| the variant, read only in a frame drawing a partial volume | 2.04 to 2.12 | 2.66 to 2.70 | 1.51 to 1.61 | 2.10 to 2.12 |

In a closed room 17 blocks square with 16 such lights, nothing to shadow, slabs and full blocks timed alike with every
read (frames 2.8 to 3.2 ms).

## The reach read, 18 Nov 2026

A partial volume's place reads the cells round it that its own cell reaches, by faces where both open parts touch the
same quarter; a shape whose open middle lies within it is seen from the open cubes nearest that middle (docs/plan.md
5). `partial-blocks`, redness over the same spot unlit, on the commit's code and parts:

| | the doorway's step across the face | behind a slab, 0.05 to 0.8 past it | the shelf's end, its step | the lectern's post, least share of shadows off: east, north, south | mirrored stairs | the lectern lit from over it |
|---|---|---|---|---|---|---|
| 1.21.11 NeoForge | 2 | 13, 9, 4, 1, 0 | 3 | 0.95, 0.95, 0.95 | +17 and +17, +12 and +12, +9 and +9 | +58 and +58, +163 and +163, +153 and +153 |
| 26.3 NeoForge | 0 | 13, 9, 4, 1, 0 | 17 | 0.95, 0.95, 0.95 | +17 and +17, +13 and +12, +9 and +9 | +58 and +58, +163 and +163, +153 and +153 |
| 1.21.1 NeoForge, Sable 2.0.6 | 1 | 13, 9, 4, 1, 0 | 4 | 0.95, 0.95, 0.95 | left out | +58 and +59, +160 and +160, +152 and +151 |

The shelf's end's step moves from run to run, each side of the face reading +78 and +73 or +71 and +66: 3 to 17 over the
runs of this round on the three nodes, against at most 19 to 21. The same parts on 1.21.11 NeoForge on ef56ef1 failed
the doorway (a step of -15), the mirrored stairs (0 and 13, 0 and 9, 0 and 6) and the lectern lit from over it (58 and
69, 162 and 170, 152 and 167), and stepped by 0 at the shelf's end. A lectern's open point at the middle of its open
part, within the post, left the post 0.82 of its light on every side; one on the post's north side left it 0.82 from the
south and the pad north of the lectern lit from the north 65, 148 and 146 against 51, 138 and 129 south of it lit from
the south. With every shape's cell counted whole the band behind a slab read 21, 15, 7, 2 and 0, past its bound.
1.21.1's setblock shapes stairs by their neighbours, so the mirrored stairs are left out there. The round's other
checks, `walls`, `mounted`, the glass and stand-in checks, `water`, `overlay`, `particles`, `hand` and `quiet`, with
`ship-light`, `ship-cabin` and `ship-roof` on 1.21.1, held on every row on the commit's code (`walls` on 1.21.11 in a
run of its own, Blockpilot having interrupted it in the round).

The pillar scene of the section before, on 1.21.11 NeoForge, no other client running (load 2.3 to 6; 19 and falling as
the first session began), each build played in two sessions, there and back; ranges over both, in ms:

| | slabs: pass | slabs: frame | full blocks: pass | full blocks: frame |
|---|---|---|---|---|
| 3d72194's single read | 1.48 to 1.58 | 2.18 to 2.24 | 1.54 to 1.60 | 2.22 to 2.25 |
| main, 2cce437 | 2.09 to 2.14 | 2.69 to 2.77 | 1.52 to 1.60 | 2.07 to 2.15 |
| the reach read, its eight cells tested in a loop | 2.36 to 2.40 | 2.99 to 3.06 | 1.60 to 1.65 | 2.09 to 2.18 |
| the reach read, as committed | 2.09 to 2.12 | 2.69 to 2.73 | 1.58 to 1.65 | 2.08 to 2.15 |

## The shelf's end read steady, 18 Nov 2026

A volume's next texels are written into a buffer of their own; the shelf's end in `partial-blocks` stands against walls
of light grey concrete, one model, where stone's texture turns four ways by the block's place; the mirrored stairs are
skipped only on 1.21.1 where both read straight, and a fill naming a block's state is checked for each property named
(docs/plan.md 5). The side wall 0.05 under the shelf, before the face and under it, and its step beyond the slope:

| | before the face | under the shelf | step |
|---|---|---|---|
| 1.21.11 NeoForge, five fresh worlds | +72, +66 each time | +71, +67 each time | 10 each time |
| 26.3 NeoForge | +72, +66 | +71, +67 | 10 |
| 1.21.11 NeoForge | +72, +66 | +71, +67 | 10 |
| 1.21.1 NeoForge, Sable 2.0.6 | +72, +66 | +71, +68 | 10 |

With stone walls the same spots read +78 and +73 or +71 and +66 on each side by where the pad lay, steps of 3 to 17 over
the round before. The mirrored stairs, set as the outer corners asked, read +17 and +17, +12 and +12 (+13 and +12 on
26.3) and +9 and +9; 1.21.1 skipped them, set as straight and straight. Every other check of the round held on every
row (`partial-blocks`, `walls`, `mounted`, the glass and stand-in checks, `water`, `overlay`, `particles`, `hand`,
`colours`, `dim-wall`, `grey-wall`, `quiet`, and on 1.21.1 `ship-light`, `ship-cabin` and `ship-roof`), but
`strip-room` on 1.21.11 and 26.3: played last in the long round it found 11 and 9 of its 16 strips masked, the volumes
at work 1.06 and 1.08 ms a frame, and two volumes made as the strips changed colour. Main (f65c7ad) failed it the same
way in the same round on 1.21.11 (11 of 16, 1.06 ms), and both passed it played alone or after `colours`, `dim-wall` and
`grey-wall` (16 of 16, 0.01 ms), as did c5f08d8 and 3d72194 alone: a fault of long sessions older than this change, to
be looked into.

## A lectern's sides, 18 Nov 2026

A cell whose open part wraps its shape, as round a lectern's post, keeps its share for each side of x and z, which a
place within a block of it reads by the side it lies on (docs/plan.md 5). `partial-blocks`' lectern facing north under
a red strip facing down a block across, 3 over the block on its far side; each reading the share of what the spot takes
with shadows off:

| | the pad 0.2 past it, from the south; from the north | 0.6 past it | the base's lit edge | a post beside a strip on the floor, each side |
|---|---|---|---|---|
| 1.21.11 NeoForge | 0.79; 0.79 | 1.00 | 1.00 | 1.00 |
| 26.3 NeoForge | 0.78; 0.79 | 1.00 | 1.00 | 1.00 |
| 1.21.1 NeoForge, Sable 2.0.6 | 0.78; 0.78 | 1.00 | 1.00 | 1.00 |
| fcdbf1b, one share round the post, 1.21.11 | 0.95; 0.95 | 1.00 | 0.90; 0.91 | 0.95 |
| ef56ef1, one open cube north of the post, 1.21.11 | 0.77; 1.00 | 1.00 | 1.00 | 1.00 |

The rest of `partial-blocks` read as before (the shelf's end a step of 10 on every row); the round's other checks held
on every row, with `ship-light`, `ship-cabin` and `ship-roof` on 1.21.1.

The pillar scene of the cost sections before, on 1.21.11 NeoForge, no other client running (load 2.7 to 3.9), each
build in two sessions, there and back; ranges over both, in ms:

| | slabs: pass | slabs: frame | full blocks: pass | full blocks: frame |
|---|---|---|---|---|
| fcdbf1b, one share round a wrapping cell | 2.04 to 2.12 | 2.62 to 2.81 | 1.54 to 1.69 | 2.13 to 2.42 |
| a share for each side | 2.19 to 2.22 | 2.78 to 2.84 | 1.59 to 1.66 | 2.11 to 2.17 |

## Every block state's shape, 18 Nov 2026

`block-shapes` walks every block state the game registers through the shapes the occlusion grids name
(`luminel:shapes`), in a fresh grid's shapes:

| | states | shapes | most open points (cap 32) | wrapping their shape | a brewing stand; a bell |
|---|---|---|---|---|---|
| 1.21.11 NeoForge | 29,671 | 58 | 16 | lectern 16 of 16, end portal frame 4 of 8 (eye=true), piston head 24 of 24 | pass whole; pass whole |
| 1.21.11 Fabric | 29,671 | 58 | 16 | the same | pass whole; pass whole |
| 26.3 NeoForge | 35,723 | 58 | 16 | the same | pass whole; pass whole |
| 1.21.1 NeoForge | 26,684 | 54 | 16 | the same | pass whole; pass whole |
| 1.21.1 NeoForge, Create 6.0.10 | 58,073 | 66 | 16 | the same, and Create's lectern controller 16 of 16 | pass whole; pass whole |
| 1.21.1 NeoForge, Sable 2.0.6 | 26,684 | 54 | 16 | the same | pass whole; pass whole |

Every count is short of the 255 shapes the grids can name. A brewing stand occludes nothing, so the light engine asks
no shape of it; a bell occludes, but asks none either; both dim light by none. With every block's collision shape
stopping light (on 1.21.11 NeoForge) the check failed: fences, walls, closed gates and anvils wrapping theirs, a brewing
stand and a bell stopping light, 255 shapes named, at most 24 points.

## The wrapping read's cost, provisional, 18 Nov 2026

Provisional: the machine was loaded by other work throughout (load 3 to 15, at times 47), to be confirmed on a quiet
one. 1.21.11 NeoForge's pass timer, vsync off, the frame cap 260 and held off for an idle window; short sessions, a
fresh client and world each, in rounds, the builds' order turned each round; three readings a session in a room of 16
lecterns and 16 brewing stands, a light over each 3 up, reach 8, three over a row of 16 lecterns side by side lit from
either side at an angle, two over each floor of the pillar scene. Medians in ms, ranges in brackets; n=9 a scene in the
room and the row, 6 on each floor (round 3's 50ad99b, never and onebody sessions overlapped another client):

| | the room | the row | slabs | full blocks |
|---|---|---|---|---|
| 50ad99b | 3.14 (2.96 to 3.56) | 2.22 (2.13 to 2.66) | 1.97 | 1.70 |
| the branch compiled, never taken | 3.67 (3.44 to 4.11) | 2.50 | 2.00 | 1.74 |
| the corner corrected, its many case unrolled | 3.97 (3.75 to 4.49) | 3.01 | 2.02 | 1.71 |
| the same, its many case left out | 3.92 (3.73 to 4.45) | 2.50, uncorrected | 2.01 | 1.74 |
| one loop of as many cells as the mask names (this build) | 3.87 (3.60 to 4.41) | 3.02 (2.96 to 3.40) | 2.05 | 1.71 |

An earlier set, two rounds, n=6 in the room: 50ad99b 3.38, fcdbf1b 3.56, main before it 5.64 (4.69 to 6.84), every
corner read by its sides 4.86 to 4.94. Another, n=6 to 12: the branch never taken with the marks for the shadow mask
and the clear box dropped 3.66, and with two layers and no side data 3.57, as never taken (3.66): neither the marks nor
the third layer's texture cost the room anything measurable.

## The pass's timer waits for nothing in play, 18 Nov 2026

c8f287a9 (`PassTiming`: no glFinish or wake-up clear but on macOS, and there only while the times are read), 1.21.1,
1.21.11 and 26.3 NeoForge on macOS. Played on 08fd42b6, the same rule before its report was kept whole: lights, colours,
glass, strip-room, hand, particles, timer and quiet held on 1.21.1 and 1.21.11, as did colours, hand, particles and
quiet on 26.3. Three steps were cut short by Blockpilot's "interrupted" (input to the focused window, not ours) and
played again. Played alone, partial-blocks then failed on 1.21.1 and 1.21.11: our renderer's report was null while the
pass had no times, as on macOS it has none 30 seconds after the last read, and the check reads the volumes' counts out
of it. On c8f287a9, which keeps the report whole ("pass not timed yet"), lights, partial-blocks, glass, timer and quiet
held on 1.21.1 (mirrored stairs skipped there, as ever) and 1.21.11, and lights, partial-blocks, glass and quiet on
26.3. The timer check, its frames timed on a settled GPU as the status reads it: 1 light 0.11 and 0.35 ms, 64 lights
1.29 and 1.21 (1.21.1, 1.21.11).

26.3's strip-room failed twice late in the full round ("every strip reaching round the camera has the mask say where
it may be shadowed"; 343 volumes made before the five colours, 344 after) and held played alone (19 and 19, mask
held): the known late-session flake, not this change, which leaves 26.x's timer alone. The wait for the volumes to
settle before strip-room reads them (still to land) is to make it hold in a full round.

## The CPU stops waiting for the GPU, 18 and 19 Nov 2026

A player's lag beside a few bright strips, on an RTX 2080 Ti, came down to the processor waiting for the GPU, which
NVIDIA's threaded driver turns into hitches. What was found and changed, each played on 1.21.1, 1.21.11 and 26.3
NeoForge on macOS (lights, colours, glass, partial-blocks, strip-room, hand, particles, timer where timed, and quiet;
1.21.1's mirrored stairs skipped there, as ever), the other sessions' clients running beside some of the plays:

- c8f287a9: no glFinish or wake-up clear before a timed pass but on macOS, and there only while the times are read.
- e5926f39 (1.21.1): each shader's program asked for its blocks' indices once, not every draw (the particle shader
  asked every batch); 47391db1: the bound framebuffer asked once a moment, not six to nine times a lit frame
  (`DriverQuestionsTest` holds where the driver may be asked); 7d471f5b: the overlay framebuffer checked only as its
  textures change (played with Fabulous graphics too: lights, glass, overlay and quiet held).
- f0b5995b: the tiles' texture written three in turn. 1.21.11, alone on the machine, a red strip standing in at level
  12 and four of them, uncapped, the window 1708 by 960, by a temporary probe of processor time on top: writing the
  tiles 0.61 to 0.68 ms a frame, then 0.006 to 0.008 (four strips 0.95 to 1.02, then 0.006); the whole draw 0.98 to
  1.04 ms, then 0.22 to 0.26; the frame 2.02 ms, then 1.66 (four strips 2.61, then 2.17). 1.21.1 waits the same way:
  the tiles 0.57 to 0.69 ms, then 0.007 to 0.013, beside another client.
- 6cae2f63: the scene's copy taken two in turn, and f554b05a: one again, as it bought nothing. Quiet rounds on
  1.21.11 and 1.21.1 (no ring, the tiles' ring, both rings; two rounds alternating, no other client): the copy's call
  0.090 to 0.092 ms with two copies against 0.090 to 0.096 with one on 1.21.11, 0.140 to 0.145 against 0.125 to 0.143
  on 1.21.1, and the frame no quicker (1.90 and 1.60 ms against 1.69 and 1.59 on 1.21.11, 1.69 and 1.71 against 1.48
  and 1.51 on 1.21.1). The same rounds hold the tiles' ring: their upload 0.63 ms a frame without it, 0.006 with it
  (1.21.11; four strips 0.92), and 0.72, then 0.005 to 0.007 (1.21.1; four strips 1.09); the whole draw 0.99, then
  0.23 (1.21.11), and 1.02, then 0.21 (1.21.1).
- 6612b12b: a timer's query asked whether it is done three frames on; d8f56f14: the F3 line and the status give the
  draw's processor time (`draw`), where a waiting driver shows.
- 26.3, bisected after another session read 0.7 ms more at a low glow: the lag scene at level 5, one strip and four,
  two rounds alternating 3df14ffa, e5926f39, f0b5995b, 6cae2f63 and d8f56f14: one strip 4.07, 4.10, 4.07, 4.04 and
  4.02 ms, four strips 5.04, 5.07, 5.08, 4.95 and 4.92, all within a build's own spread; the other session's own second
  A/B then read the same or quicker, and it withdrew the 0.7 ms.
- 99b84b00: the copies of the main target freed five seconds after the last lit frame; a8e70694's `copies` check held
  on all three (held, freed after 140 ticks, held again, the pad +88 both times).
- 834f0e1f: strip-room waits for no volume at work; with every run's frame cap held off (252cd1db), 26.3's strip-room
  held in a full round (282 volumes before the colours, 282 after).
- A moving light (a strip of reach 12 by a wall, moved a quarter block every tick) against the same light still, by
  the probe: the frame 1.35 and 1.34 ms against 1.32 and 1.31 on 1.21.11, 1.22 and 1.19 against 1.17 and 1.14 on
  1.21.1; the volumes' upload 0.001 ms a frame either way, its worst in ten seconds 0.045 to 0.112 ms moving against
  0.015 to 0.027 still (1.21.11) and 0.27 to 0.44 against 0.03 to 0.04 (1.21.1): no wait worth a ring or staging.
- The first lit frame after the copies were freed (a light lit for three seconds after seven dark, five times), by a
  temporary probe: 2.97 to 4.00 ms, its draw 0.96 to 1.33 ms, on 1.21.11, and 2.46 to 3.10 ms, its draw 0.60 to 0.87,
  on 1.21.1, where a lit frame otherwise takes about 1 ms and its draw 0.21 to 0.26: some 2 to 3 ms once, though that
  frame is also the light's first, its volume and tiles new, so not all of it is the copies' making.

## The falloff and brightness the owner chose, 19 and 20 Nov 2026

Every light keeps about a tenth of its strength halfway to its reach and is drawn at 0.6 of its colour and intensity
(docs/plan.md 5). On 1.21.11 NeoForge with the pad's light at reach 6, 37 checks failed, all on strength or geometry.
Nearly every tint read about a sixth of before at the old reaches. They were re-derived by one rule, from the falloff's
model, (1 - s)² / (1 + 16 s) at 0.6 against (1 - s)² / (1 + s) before, s the distance squared over the reach squared,
never from what a check read:

- A scene whose light fell short reaches further, so that it keeps 0.55 to 0.6 of its old strength where it is read:
  the pad's standard light 3 to 6 (0.59 under it), the walls' and glass checks' 6 to 16, `mounted` 4 to 8,
  `partial-blocks` 8 to 16 (its rails 8 to 16, its low steps 6 to 12), `dim-wall` 8 to 16, `glass` 4 to 8, the pools 5
  and 6 to 16, `dim-room` 6 to 12, `stand-in-first`'s cake 6 to 12, `spot` 6 to 12, `ship-roof`'s table 16 to 32,
  `segment` hung 0.5 over the pad rather than 1 (its reach held short of its ends' neighbours), and `steady` 4 to 16,
  where its pad nears the knee again. `cove`'s intensity goes from 0.4 to 0.67, drawing it as 0.4 drew before.
- A bar that sat on a reading is the old one times the model's share at its place: `LIT` 40 to 23 (0.59), `walls`'
  east spot 20 to 15 (0.78), `glass-tint`'s and `glass-doorway`'s redness 10 to 8, `glass-doorway`'s blue 20 to 14
  (0.68 at its nearest spot), `spot`'s point beside 20 to 15 (0.76), `dark-wall` 70 to 41 (0.59), `grey-wall` 90 to 53
  (0.59, the most a light keeps by its source), the water's 15 and 15 to 10 and 9 (0.70 and 0.61), the mirrored
  stairs' 10 to 6 (0.59), the noon fog's 20 to 12 (0.59), `ship-roof`'s edge 20 to 13 (0.63), and the item and entity
  lights' 40 to 10 (0.25, their reach held by the far spot).
- Geometry: the pad's control spot lies 7 blocks south, past reach 6, where 7 east was off the picture (the camera
  straight down sees 7 blocks east and west of its centre); `room` keeps reach 5 with its lights 3 either side and its
  control 4 south, as no spot of the room lies past both at 6; `hand`'s far light hangs 7 before the player, past reach
  6; `bloom` lights its pool with a light of its own, reach 3 hung 0.5 over the pad, read 3.5 off, past its reach.
- Where a check's meaning changed: `colours` reads its balance line with the two strips at reach 16, at which the
  green's share along the line turns about as fast as it did at 8 before (1.13 times; at 8 it turns 2.9 times as fast,
  and the pale band read 1.25 blocks, as narrow as the strongest light setting the colour had made it); `dim-room`
  judges the blackstone lit by its red, the light's own channel, as a red light standing in for warm game light at 0.6
  reads darker by its luma (8.9 against 9.8 at level 6, at reach 12 too).
- `stand-in-warm` failed on this look alone, its pad 5 of 255 under its blocks' light (171 159 156 against 176 162
  160): a light at par gave back less than it took out, as the stand-in pass took the share out linearly and screened
  the light back in. With that fixed (ea312f2e, ac602e6d) it reads 182 167 162, red 20 over blue against 16, on its
  bar as before.
- `owners-room` is new: the owner's room as in his stills, three runs on the `colours` hall's floor standing in, red
  1.5 blocks from the west wall, cyan along the middle and orange 1.5 from the east wall; each of the west, back and
  east walls must lean to its nearest run's hue by 0.05 and read no paler than 0.3. First built with the runs along the
  walls under the ceiling, each wall read under its own run, it failed on this look too: there the wall lies behind
  its run's facing, and the west wall read 122,82,67, between red and orange. On the floor it reads 100,49,48 at a
  saturation of 0.52, 77,131,121 at 0.41 and 100,74,32 at 0.68; on 9c285746, before the falloff, 206,171,163 at 0.21,
  221,238,226 at 0.07 and 206,210,136 at 0.35, the cream the owner saw, and it fails.

A side of the falloff: a light standing in recolours what is left of its blocks' game light as far as 8 times its
falloff, held to 1, so wholly out to about half its reach now, against three quarters before, a sixth of it at three
quarters. The stills the owner chose from were drawn so. It stayed until 20 November, when it went as no knob to
tune: past it the leftover came back warm, a band before the dark (below, the hall).

Played on the look with the stand-in fixes under it (ac602e6d and the look), a full round a node:

- 1.21.11 NeoForge: every check held (8 skipped, no pack, Sable or Create). The pad's standard light +52 red and +42
  blue under it, 0 past its reach; `segment` 43, 61, 43; `spot` +53 under, 0 beside, the point beside +22; `room` +44
  and +40, 0 between; `walls` +50 and +29, 0 behind the wall, +29 with shadows off; `mounted` +55 and +56;
  `glass-tint` +16 redder, 0.81 kept; `dim-wall` red to 37 to 40, steps 0.8 to 1.2; `dark-wall` +52; the strips'
  `end` +31, `cove` +63 and +33, `grey-wall` +67; the water +60 over +24, the deep pool +42 over +15; the hand +82 at
  the eye and +36 before; `colours` 0.75 kept on average, the west wall 0.40, the balance band 3 blocks, at most 0.24 a
  block; `steady` red 159 throughout; `strip-room` 2.04 times.
- 26.3 NeoForge: every check held but the lectern's eight ways, whose near shares read 0.77 to 0.80 of what they take
  with shadows off, 0.032 apart against 0.03, as readings of +43 and +44 of +55 and +56 round by a byte. Shares read
  alike are now held within 0.03 and a byte of their readings. Played alone then, `partial-blocks` failed the door's
  stand-in, 13 redder and 26 warmer than dark, its light without the block not yet worked out 20 ticks on in a fresh
  client; waiting 80 ticks, as the stand-in checks do, it held whole (42 redder, 0 warmer).
- 1.21.1 NeoForge with Sable 2.0.6 and its Veil: every check held (6 skipped), the log quiet. The pad +52 and +44;
  `owners-room` 97,48,47, 77,128,117 and 97,73,32, leading by 0.10, 0.64 and 0.15; the hand +122 at the eye and
  +54 before; `ship-light` +52 on the deck, 0 off it; `ship-cabin` +77 on the floor, 0 outside; `ship-roof` 0 under
  the table, +23 past its edge, +70 once it has gone; `strip-room` 1.29 times; the timer 0.155 ms for one light and
  1.362 for 64.
- 1.21.11 NeoForge with the test pack (`--renderer iris:luminel-test`): every check held but `bloom` (52 skipped,
  the pack shading the lights itself), the pack's red pool +127 near and 0 from 190 blocks, the spot +130 under and 1
  beside against the point's +73. `bloom` read +1 3.5 blocks off a pool of +149 lit by a light of reach 3 over the
  pad: where a light keeps a tenth of its strength halfway to its reach, its middle bright enough to bloom is too small
  to carry past the reach, and no height or reach of 2 to 3 read more than +4 (+136 under one of reach 2). A red strip
  lying on the pad, reach 2, does: +26 2.5 off its middle (+187 under it), and drawn over the pack's picture
  (`--backend depth`) 0, `contract` and `fog` failing beside it (the pool +53 near and +50 far, unfogged).

Controls, on 1.21.11 NeoForge. Under `--backend none` every check of light that plays there failed, 39 of them, every
tint +0 or near it, `colours` among them once each surface lit alone must read no paler than 0.3 and the pale band
fall short of the whole line: with nothing drawn it passed before, every share kept whole and the band 9.25 blocks
wide. The checks needing shadows, glass, translucents, the hand or stand-ins skip there and hold their own controls in
the round: shadows off past the walls, slabs, doors and lecterns, translucents off over the window and pools, the hand
held off, `owners-room` on 9c285746. `dim-wall` under `--surface-grid off` steps 4.2 to 9.3 against at most 3.5, and
`game-fog` under `--game-fog off` reads the pool +57 from both heights in the water, 17 past blindness's end and +21
far against +20 near at noon.

Cost, on 1.21.11 NeoForge by the pass's timer, two rounds taking 9c285746 and this look in turn (each round a fresh
client for the `timer` and `strip-room` checks, and another for the lag scene of the third look above: pieces of strip
in a run standing in for light blocks of level 5, ff6080, reach 5, seen from 2.2 up, its readings begun with no light
and read 300 ticks on; Preset's client up throughout, load 4 to 5), in ms:

| | `timer`: 1 light, 64 | `strip-room`: neither, standing in, with shadows | lag scene: 1 strip, 4 |
|---|---|---|---|
| 9c285746 | 0.29 and 0.31, 0.74 and 0.77 | 2.18 and 2.19, 3.05 and 3.05, 3.22 and 3.23 | 1.21 and 1.23, 1.59 to 1.62 |
| the stand-in fixes alone, ac602e6d | 0.32, 0.78 | 2.06, 3.29, 3.56 | 1.38 and 1.43, 1.69 to 1.88 |
| this look on them | 0.27 to 0.30, 0.57 to 0.75 | 2.09 to 2.13, 3.99 to 4.03, 4.44 to 4.54 | 1.36 to 1.48, 1.91 to 1.98 |

The fixes' rounds were played against this look in two more rounds; the first fix round's `strip-room` read 4.75 ms
with nothing standing in, twice either other build's, and is left out. Lights not standing in cost the same. The
stand-in scenes cost more: strip-room standing in about 1 ms, a quarter of it the fixes' (3.05 to 3.29) and the rest
the look's (to 4.0), with shadows 1.25 (3.22, 3.56, 4.5); the lag scene's one strip 0.2, all of it the fixes', and its
four strips 0.35, about half each. A light now replaces only part of its blocks' share on more pixels, by the screened
cut at par and by the look's 0.6 everywhere, and there the pass sums how far every light reaches, a second loop over
the lights, to recolour what is left.

A breathing light by a wall, with a steady one farther off: a red run standing in for light blocks of level 12 at a
white wall's foot, its intensity stepped 1, 0.7, 0.4, 0.2 and back, a cyan run standing in likewise 6 blocks off. The
wall a block over the red run read 111,62,89 at full and 65,53,80 at 0.2, the same back up (112,62,89): red moved 46,
green and blue 9, so what is left of the blocks' light dims with the red run and does not swing to the cyan run's hue.

## The reach sums in the shading loop, 20 Nov 2026

A light standing in now sums how far it reaches as it is shaded, reusing its distance and its volume's read for white,
and the rest of its blocks' share is recoloured only where more than a byte is left (docs/plan.md 5). The stand-in
checks with colours, `owners-room`, the glass and partial-blocks checks that stand in, particles, hand, strip-room and
quiet held on 1.21.11 NeoForge, every reading within 3 of 444d9b1b's round but counters and particles, and on 26.3
NeoForge and 1.21.1 NeoForge with Sable, whose Veil parses the shaders (strip-room untimed on 26.3, the mirrored
stairs left out on 1.21.1). By the pass's
timer on 1.21.11, two rounds taking 444d9b1b and this in turn (Preset's client up, load 4 to 7), in ms:

| | `strip-room`: neither, standing in, with shadows | lag scene: 1 strip, 4 |
|---|---|---|
| 444d9b1b | 2.10 and 2.15, 4.03 and 4.04, 4.42 and 4.45 | 1.49 and 1.51, 1.96 to 2.00 |
| this | 2.08 and 2.09, 3.94 and 3.94, 4.12 and 4.18 | 1.35 and 1.41, 1.89 to 2.01 |

Strip-room with shadows takes back 0.3 of the 1.2 ms the look and the stand-in fixes added, standing in 0.1, the lag
scene's one strip 0.1 of its 0.2; its four strips are within their spread. Where the rest of the rise goes is still to
be found.

## A full ceiling read against its own room, 20 Nov 2026

On 1.21.1 Fabric `partial-blocks` failed three times, alike on a replay: a light lying on a full block lit the lower
room's wall 6, 8, 4 at 0.1, 0.3 and 0.6 under the ceiling, against 0, 0, 0 on a slab or on trapdoors, and lit from
under the ceiling the wall read +69, +86, +92 under full blocks against +63, +78, +87 under slabs. Every full-block
reading was taken against the lower room unlit under slabs, and there the wall's top is moonlit, unlit by Luminel:
23 23 34 under slabs against 7 8 8 under full blocks. The same offset read 2, 3, 1 on 1.21.11 Fabric and 2, 3, 2 on
26.3 Fabric, under the bar. The full ceiling now reads its own room unlit first, as the
trapdoors did: on 1.21.1 Fabric (8d881c0c) and 1.21.11 NeoForge (d43e9a84) a full block reads 0, 0, 0 and lit from
under it +63, +78, +87, the same as slabs, and every other reading of the check stands.

## The other nodes, Veil and Create on the owner's look, 20 Nov 2026

`contraption`, played on 1.21.1 NeoForge with Create 6.0.10 on d43e9a84, failed: its lamp at reach 3, hung 1.5 over
the arm's end as the pad's light hangs over the pad, lit the arm's end +15 against a bar of 23, as the falloff of 19
November leaves a light of reach 3 0.15 of its old strength 1.5 under it. By the same rule as the pad's light, its
reach goes from 3 to 6, which keeps 0.59 of the old strength there: the arm's end +60, and 0 where it was once the
arm has turned 4.6 blocks away.

A full round a node on 8d881c0c, the nodes the look was not played on; 26.1.2 and 26.2 NeoForge with the full
ceiling's own baseline above. Every check held or was skipped for want of a pack, Sable or Create (and `alpha` from
26.1, the timer on 26.2 and 26.3): 1.21.11 Fabric 148 held, 8 skipped; 26.3 Fabric 144 and 11; 26.1.2 NeoForge 146 and
9; 26.2 NeoForge 144 and 11; 1.21.1 Fabric 144 and 9 with three readings of `partial-blocks` failing, the baseline
above. The pad's light read +52 under it and 0 past its reach on every node, `walls` +50 and +29, 0 behind the wall,
`owners-room` leaning to each run's hue by 0.10, 0.64 to 0.65 and 0.15 (saturations 0.51 to 0.53, 0.39 to 0.42 and
0.67 to 0.68), the hand +83 to +85 at the eye (+122 on 1.21.1).

On d43e9a84, alpha.12 with the end colours, with the three test fixes: on the same five nodes the smoke checks,
`gradient`, `gradient-stands-in`, `stand-in-dim` and `partial-blocks` held, the gradient 81 to 83 by its red end and
-79 to -84 by its blue end in even steps, the stand-in gradient's ends within 1 of a one-colour strip's, `stand-in-dim`
0.50 to 0.58 of its lift at full; on 1.21.11 NeoForge the same and `block-lights` and `entity-lights`, `stand-in-dim`
0.55 and 0.56 a block off and 0.51 and 0.51 three off.

Veil's backend on 1.21.1 NeoForge, d43e9a84, `--backend veil`, against our renderer on the same client:

| | Veil 4.4.2 (`--mods veil`) | Veil 4.3.2 (`--mods sable`) | ours |
|---|---|---|---|
| `lights`: red, blue | +44, +43 | +44, +43 | +52, +44 |
| `spot`: under, beside, the point beside | +45, 0, +23 | +39, 0, +23 | +53, 0, +22 |
| `walls`: west, east, behind the wall | +46, +32, 0 | +46, +32, 0 | +50, +29, 0 |
| `mounted`: under the strip, beside the lamp | +30, +54 | +30, +54 | +55, +56 |

`spot` holds under Veil now (its point beside +14 against a bar of 20 at reach 6 before the falloff). `gradient` fails
on brightness alone as before, the middle +15 red and +16 blue. `lights` failed on its red light under `--backend veil`
(+0, the status naming backend none) until the harness waited for the held backend to draw: Veil's draws only ten
seconds into a world. Not played under Veil: the checks of glass, stand-ins and partial blocks, which it does not draw.

## A light standing in recolours all of its blocks' light, 20 Nov 2026

What is left of a light's blocks' game light is now recoloured wholly wherever those blocks may give light, and given
back at the strength of whose light it is (docs/plan.md 5). `hall` is new: a closed hall of white concrete, 16 by 16
inside and 5 high, sixteen light blocks of level 12 along its north wall at floor level and a cyan strip (40e0ff, reach
12) through them standing in, its floor's middle line read every half block. Standing in, 7 and 9 blocks off that
wall:

| | game's light alone | standing in | red less blue, 1 to 12.5 blocks off |
|---|---|---|---|
| 1.21.11 NeoForge, d43e9a84 | 88,69,49; 62,49,38 | 53,79,79; 55,52,44 | -118, rising to 13 at 9.5, 1 at 12.5 |
| 1.21.11 NeoForge | 88,69,49; 62,49,38 | 37,82,90; 31,58,63 | -117, rising steadily to -3 at 12, 1 at 12.5 |
| 26.3 NeoForge | 87,79,59; 61,57,48 | 36,81,90; 30,57,63 | -118 to -3 at 12, -1 at 12.5 |
| 1.21.1 NeoForge with Sable | 82,68,51; 56,46,37 | 36,76,84; 29,53,57 | -116 to -2 at 12, -1 at 12.5 |

From 13 blocks on, past the blocks' light and the strip's reach, every node reads the game's light alone to the byte
(19 to 21 a channel). On d43e9a84 `hall` fails at 9 blocks and on the band, 14 warmer than the dark at 9.5. The half
block at 12.5, past the strip's reach, where the game's smooth lighting spreads the blocks' last level and no light
reaches, reads 1 against the dark's -1 on 1.21.11 with or without the change, so the band is judged within the reach.

The stand-in checks with `colours`, `owners-room`, the glass and partial-blocks checks that stand in, `particles`,
`hand`, `block-lights` and `quiet` held on 1.21.11 NeoForge, 26.3 NeoForge and 1.21.1 NeoForge with Sable (its
mirrored stairs left out), the log quiet. On 1.21.11 d43e9a84 played the same round beside it: every steady reading
within 2 of it (the blackstone's contrast under the strip at level 4 0.39 against 0.36), samples a tick apart,
particles' and frame counts moving with the tick they fall on. No bar moved: every spot those checks read lies within
half its light's reach, where the leftover was recoloured wholly before too. `strip-room` was not played, a timing
check on a busy GPU.

## Block faces' normals at 4K, 20 Nov 2026

The hatching a player saw on a brick wall at 3840 by 2054 on NVIDIA, played on 1.21.1 NeoForge on the M1 Max (window
1708 by 960) with `luminel:coarsedepth on` rounding the depth as a 24-bit buffer's at 2054 pixels high (2.14 times
the window's own steps): a closed room of white concrete, its north wall bricks, a green strip along the top of the
west wall to the corner and a short one lying on the bricks at eye height, seen from 13 blocks as a third-person
camera sees it. Green, read pixel by pixel along rows, the room's two strips at the player's build's lighting (falloff
1, at full strength) and at today's (16, at 0.6), with the normal rebuilt and taken for its axis (the palette-marked
build of the first round; the angle snap reads alike on these block faces):

| | Exact depth | Coarse, normals rebuilt | Coarse, faces' normals |
|---|---|---|---|
| West wall under its strip, player's lighting | 48 to 51 | 45 to 51 with runs of 33 to 36 | 49 to 51, as exact |
| Bricks 2.5 to 5 blocks from their strip, player's | 30 to 41, a diagonal of 27 | runs of 15 to 19 | 30 to 41 |
| West wall, today's | 23 to 25 | runs of 19 and 20 | 23 to 25 |
| Bricks, today's | 12 to 16 | runs of 9 to 11 | 13 to 16 |

The rebuilt normal's angle off its nearest axis, on a white wall seen at 45 degrees from a camera a quarter as high
again as it is far, 99th percentiles: 0.35, 0.82 and 5.3 degrees from 10, 20 and 40 blocks at exact depth, 0.94, 1.76
and 5.6 coarse (the bricks at 13 blocks 1.89).

The pass's cost on 1.21.11 NeoForge, by its timer, two rounds alternating, against 51a0f9c8 (c); e takes the axis by
the angle alone, f only in a block with colours found a 32nd behind the rebuilt normal, g so found a 16th along the
view ray (the build kept). Strip room, ms with neither, standing in and with shadows too; the lag scene's one and four
strips. The second timing's first e and g rounds ran beside other work (3.41, 5.96, 5.56 and 2.71, 5.40, 4.93), and
its last c round's lag scene read 2.65 and 2.99 among the rest; they are left out:

| | Strip room | Lag scene |
|---|---|---|
| c | 2.28, 4.13, 4.42; 2.24, 4.06, 4.36; 2.25, 4.15, 4.38; 2.37, 4.28, 4.31 | 1.32 to 1.51; 1.88 to 2.02 |
| e | 2.30, 4.27, 4.40; 2.12, 4.22, 4.39; 2.28, 4.17, 4.40 | 1.38 to 1.52; 1.92 to 2.08 |
| f | 2.32, 4.43, 4.49; 2.67, 4.25, 4.50 | 1.40 to 1.44; 1.97 to 2.05 |
| g | 2.23, 4.25, 4.42 | 1.39 to 1.46; 1.95 to 1.98 |

The palette-marked build had cost 0.4 to 0.5 ms standing in against bc22c5da, in two rounds earlier the same day.
`tilted-entity`'s cube turned 6 degrees moved 31.6% of the middle with e, 0.00% with g. With g every check played on
1.21.11 NeoForge held (hatching 0.00% against 5.64% rebuilt, strip-room 2.25, 4.22, 4.45 ms), and on 1.21.1 NeoForge
with Sable hatching, turned-entity, tilted-entity, partial-blocks with its lecterns and quiet held, Veil parsing the
shaders; on 1.21.11 NeoForge hatching failed under `--face-normals off`, 5.64%.

## The gate's margin, 20 Nov 2026

Whether a pixel near the edge of the grid's 48 blocks, at a graze, finds its block: the 16th of a block it steps
along the view ray reaches only 0.0054 deep at 85 degrees, but the depth's error lies along the ray too, at most
0.003 blocks at 48 blocks as `luminel:coarsedepth` rounds it, so the step clears it twenty times over at any angle.
`hatching` reads its wall from 45 blocks at 60 degrees to its face and at a graze, 82 degrees, besides from 23 blocks:
0.02%, 0.02% and 0.00 to 0.01% hatched on 1.21.11 and 1.21.1 NeoForge, 5.2%, 0.02% and 5.6% with every normal rebuilt
(at a graze the depth's noise is small, so the wall hardly hatches either way). With the block looked for a 4096th
along the ray, short of that error, the far and near views read 0.37 and 0.13%, past the bar of 0.1% the check now
holds them to. The step stays a 16th.

## Vulkan on this Mac, 22 Nov 2026

26.2 and 26.3 asked for Vulkan (`--graphics vulkan`, `preferredGraphicsBackend:"vulkan"`, the key 26.3 reads) started
on OpenGL here (LWJGL 3.4.3+4, an M1 Max, macOS's OpenGL 4.1 over Metal). 26.3's log has the Vulkan backend look the
device over ("supports all extensions from FeatureSet [Vulkan Portability Subset], making required", the line ending
there) and the next line use OpenGL; NeoForge's 26.3 logs that look even unasked. So the light pass's copy of the main
colour where the device is Vulkan's, and the fixed texel bound to the samplers a pipeline declares unread under Vulkan,
await a machine where Vulkan starts.

## A gradient's red end on a moonlit wall, 23 Nov 2026

A consumer's run of two red strips and two blue (ff3040, 4070ff) at the foot of a white wall at midnight, one piece
of light running red to blue and standing in for its blocks, read the wall 0.6 up beside its red end magenta, 127 62
106 on 26.3 (125 61 103 on 1.21.11, 122 62 97 on 1.21.1): blue over red 0.83, where the nearest point's mix an eighth
of the way along gives 0.38, and its blue end the purer (72 81 161, red over blue 0.45). `wall-gradient` plays the
scene on the `walls` wall, over four light blocks of level 12. Its red end split on 1.21.11 NeoForge, each part read
on its own; the base and the base with the blocks' share all taken out drawn alone by a build that was not kept:

| Beside the red end, 0.6 up | Under the moon | Shut in a box |
|---|---|---|
| The wall, nothing on it | 29 30 53 | 10 11 11 |
| Its light blocks' game light alone | 92 85 84 | 85 77 60 |
| Standing in | 105 48 81 | 92 31 42 |
| The base the lights are screened into | 29 30 52 | 16 12 13 |
| That base, the blocks' share all taken out | 29 29 52 | 10 10 10 |
| The piece alone, not standing in, no light blocks | 104 48 81 | 89 30 40 |
| What standing in adds, blue over red (mix 0.38) | 0.37 | 0.39 |

Nothing that stands in adds blue. Beside the run the piece delivers more than its blocks' share, so all of it is
taken out and none is left to recolour (the base is the bare wall), and standing in reads as the piece alone over the
bare wall, its light leaning as the mix does. The blue is the moonlit wall's own, 53 of the 81, which a red light
adds nothing to cancel; by the blue end it adds to the light's own blue, so that end looks the purer (red over blue
0.38 added, 0.45 read). At half and a quarter intensity the base is the bare wall still and what is added leans 0.37
and 0.35. 1.21.1 NeoForge reads the same within two (standing in and the piece alone both 106 50 78, the wall 30 31
49). The game's lightmap is no plain sum of block and sky light (docs/plan.md 5), but it works channel by channel, so
a red block light would leave the moon's blue as the lights do.

Where the piece gives less than its blocks' share the leftover is most of what is added, and it takes the nearest
point's hue too: on 1.21.1, 2.4 up by the red end, standing in adds 54 14 22 under the moon, the piece alone 14 4 6 of
it (the leftover 40 10 16, blue over red 0.40), and 0.8 past each end it adds 57 11 14 and 15 26 58, the ends' own
colours (0.25 and 0.26 against 0.25). So the check reads 2.4 up too, at full and half intensity. Two faults were
planted by switches in a build that was not kept. A standing-in light's colour taken as written, its brighter end's,
failed every reading (by the blue end red over blue 3.9 to 4.1). Its leftover's hue taken so failed the four readings
2.4 up by the blue end (2.0), the leftover there being red.

The consumer's room of three runs, which read pastel, is the lights' own reach. In `owners-room` on 1.21.11 the west
wall reads 101 49 48 with all three runs. Each run alone, its blocks alone and standing in, gives that wall: the red
100 30 30, the cyan 21 61 61, the orange 26 20 13. The wall's blue is the cyan run's own light, 4 blocks off at reach
12, by the falloff the owner chose (docs/plan.md 5), not anything standing in adds. The back wall, where all three
runs end, reads cyan-led, 78 132 122 (the cyan alone 38 131 131, the red 79 29 29, the orange 79 49 17).

## Block displays on 26.3, 23 Nov 2026

The night's round failed `turned-entity` on 26.3 NeoForge, the light lifting the cube's red +3 against +43 on 26.2
NeoForge, 26.1.2 Fabric and 1.21.11 Fabric. It was not the order 26.3 draws in: its code draws a block display's block
where 26.2's does, the cutout block item sheet, which does not blend, putting it in the feature frame's solid phase,
drawn before the lights go on at the start of the transparency part, as items, item displays and falling blocks are. The
cube was not drawn at all: 26.3 names a block state's block by `id` (its properties by `properties`), before by `Name`,
so `{block_state:{Name:"minecraft:white_concrete"}}` failed to decode ("Serialization errors ... No key id" in the log),
the display held air, and the check read the grass behind it; `tilted-entity` held on that grass alone. Named by `id`,
26.3 NeoForge read the face 45,46,84 dark and 88,90,125 lit, +43, and `tilted-entity` 0.00%. A row of white concrete,
each lit by a white light of reach 3 south of it, raised red from 42 to 98 on a block display, 42 to 69 on an item
display, 35 to 62 on a falling block and 37 to 64 on a placed block, none of it under `luminel:backend none`. Both
checks now name the block as the version reads it and fail where the game logs that it could not read the cube's data:
with `Name` on 26.3 `turned-entity` could not finish ("the game could not read the summoned cube's data: Failed to
decode value ..."). With the fix, 26.3 NeoForge held both and `--smoke`, and 26.3 Fabric and 26.2 NeoForge held both
(+43, 0.00%).

## Hatching on 26.2 and 26.3, 23 Nov 2026

The night's rounds failed `hatching` on 26.2 and 26.3 NeoForge on its control alone: with every normal rebuilt the
coarse depth hatched 0.02% of the middle from 23 blocks and 0.08% from 45, where 2% is asked (1.21.11 5.64% and
5.18%). These were its first plays on 26.x. A build stepping 64 times coarser hatched 98% there, so the coarse bit
reaches the pass; painted by a throwaway build, the depth the pass reads, the step and how far a step moves the wall
(z²/n over the steps, 1.35e-3 blocks at 23) all read as predicted on both, and the wall's normals rebuilt from the
coarse depth tilted past half a degree over 100% of it on 26.2 against 88% on 1.21.11. But 26.2's depth is reversed
and precise, so stepping it once only re-slopes the wall evenly, which the light shows as no hatching. 1.21.11's
depth, standard and read as float, already stands on 2^-24 steps near 1, and the coarse steps over those beat pixel by
pixel: that jitter is what hatches. Put first on the standard 24-bit buffer's steps it stands for (1 less it, rounded
to 2^-24, written out so no fused multiply can skip it) and then stepped as coarse, 26.2's depth hatches as 1.21.11's:
26.2 NeoForge 0.01% and 5.31% rebuilt from 23 blocks, 0.02% and 4.58% from 45, 0.01% and 0.01% at the graze; 26.3
NeoForge 0.01% and 5.30%, 0.03% and 4.59%, 0.01% and 0.01%; under `--face-normals off` 26.2 fails, 5.31% and 4.58%;
1.21.11 and 1.21.1 NeoForge 0.01% and 5.64 to 5.66%, 0.02% and 5.18 to 5.25%. Each step is rounded by `round`: a
product past 2^23 is a whole float, its half a tie, and `floor(x + 0.5)` rounded every odd 24-bit step up (0.01% and
5.13%, 0.03% and 4.65% with it on 26.2), as it did the coarse steps of a window more than 1,027 pixels high. With
`round`, 1.21.11 NeoForge in a window of 1700 by 984 held, 0.00% and 19.42%, 0.01% and 8.32%, 0.00% and 0.12%, and
failed under `--face-normals off`. What the control hatches is the beat between the buffer's steps, fixed at 2^-24,
and the coarse ones, which grow with the window: 2.14 times as wide at 960 pixels high, 1.04 at 1,968, where the two
disagree over long runs of pixels. So its share depends on the window (5.6% and 19.4% on 1.21.11) and is compared
only at one height; the snap's share stays near none at both.
Stepped once as `1 - floor((1 - d) * S + 0.5) / S`, relying on the float subtraction for the first rounding, it read
alike (0.00% and 5.08%, 0.02% and 4.52%), but a compiler may fuse it. The control tests the snap against the depth
1.21.x's players have; 26.2's own depth hatched 0.01% at the check's distance.

## BSL patched by Luminel for Shader Packs, 23 Nov 2026

How: `./gradlew :luminel-packs:assemble`, then `node tools/playtest.mjs --node <node> --renderer iris:bsl+luminel
--shots <folder> loads in-world lights packs contract fog bloom room spot`, the same with `--backend depth contract fog`
as the control, and under plain `iris:bsl`, on the Apple M1 Max with the Sodium and Iris pinned
for each node (Iris 1.10.8, 1.8.14-beta.1, 1.11.7), BSL v10.1.8's options as they come but its far vanilla fog at 3,
which the setup sets.

| Node | Lights | `packs`, `contract` | Fog, near and far | Spot under, beside | Room |
|---|---|---|---|---|---|
| 1.21.11-neoforge | +177, +104 | pass, pass | +177, +34 | +178, 1 | +166, +155 |
| 1.21.1-neoforge | +177, +105 | pass, pass | +177, +35 | +177, 1 | +166, +155 |
| 26.3-fabric | +177, +105 | pass, pass | +177, +34 | +177, 1 | +166, +155 |

The status said `shaderpack`, drawing, on every row. `bloom` is skipped: BSL's bloom left the pad 2.5 blocks off the
red strip as it was (+2, the strip +171). With its options as they come, BSL's far vanilla fog covers only the Nether
and the End, and its thin night fog kept the far pool at +152 of +180, which fails the fog check. Under the control,
the lights drawn over the pack's picture, `contract` fails (backend depth, +33), while its fog held (+33 near, +14
far), as a light drawn over the picture takes the fogged picture's colour; until the harness waited for a held backend
with the lights drawn under packs, the control failed before any check, depth never drawing. Under plain BSL nothing is
drawn by default and, asked for, the lights are drawn over the picture (+33 red, +33 blue); `contract`, `fog` and
`bloom` are skipped, no pack declaring the contract.

The scale was set by the pixels one, two and three blocks east of a torch and of a light of Luminel's of a torch's
colour (`ffa040`, reach 8, 0.6 over the floor) in its place, on stone bricks at midnight (the floor unlit 27,49,63):
the torch 143,128,111, 115,106,96 and 96,91,87; Luminel's at `BLOCKLIGHT_I`² x 4.4 174,121,80, 114,84,72 and
74,66,69, as red as the torch two blocks off and as bright one block off (luminance 129 against 130). At 0.6 of that
it read 143 red one block off but 60 three blocks off; at 1.6, 99 three blocks off but 195 one block off.

A bright light: red, reach 8, 1.5 over the white pad, at intensity 1 and three times that (three lights of intensity 1
in one place, as the API holds a light's to 1). Under it the pad reads 247,112,125 at 1 (redness +180, saturation
0.55) and 255,157,147 at three (+154, 0.42), two blocks off +148 and +180. Before the level BSL's greying reads was
held to the lightmap's top, three times read 253,211,231 under the light (+83, 0.17), a pale disc with a hard edge
where the level passed 2 and the greying came back whole; at 1, and two blocks off, alike to the bit. With the level
held, `lights` (+177, +104), `contract` (+177) and the room (+166, +155) read as before.

The hand: white wool held, looking north at midnight, a red light of reach 6 at the eye, 1.5 blocks before it and 1.5
behind, reddens the wool's top by +139, +139 and +42 on 1.21.11 and 1.21.1 NeoForge; the light behind lights the side
turned to the camera. With its normal taken from its position's derivatives the hand faced the camera: +178, 0 and
+135. The two alike are a mirror, not a flat falloff, which Luminel's has none of: swept along the view from the eye,
the wool reads +139, +155, +165, +168, +165, +154, +139 and +102 at 0, 0.25, 0.5, 0.75, 1, 1.25, 1.5 and 2 blocks
ahead, its peak 0.75 ahead, where BSL puts the hand.

Seen (`<node>-iris-bsl+luminel-*.png`, `-calib-*.png`, `-hand*.png`): the pools sit in BSL's teal night grading,
soft-edged, their middles washing pale as BSL's tone mapping takes a strong red; from 190 blocks the pool is a small red
dot under the fog. The torch lights a broad pale pool, Luminel's warm light a tighter, more orange one whose middle
washes pale. Only BSL's own warnings, of extensions macOS's OpenGL lacks, came in the shader logs.

With Distant Horizons 3.3.3 (`--mods distanthorizons`) on 1.21.11 NeoForge the patched pack held `lights` (+177,
+104), `contract` (+177) and the room (+166, +155), and Iris compiled BSL's `dh_terrain` and `dh_water` programs, the
patch's include and normal among them, with only BSL's extension warnings. `fog` was not played: BSL moves its far fog
out to Distant Horizons' distance. Whether Iris binds Luminel's texture in those programs, whose terrain lies beyond
any light's reach, was not seen.

## A strip standing in, back from a jump, 23 Nov 2026

A consumer's far-halo check once read the moonlit floor 1.5 blocks past a red run's end 83.9 33.6 12.9 from 100 blocks
off (1.21.11 NeoForge, half the resolution held on, the machine's load 166), where every other run read 47 to 51, 37
to 38 and 40 to 41: blue lost, as if a light standing in had taken the moon's light for its blocks' share. Not the
second grid: past 48 blocks neither grid is read (`luminelGameLightNear`), the run's blocks lay outside the grids'
window at that view, so no light stood in there, and there the pass only adds to the picture in every channel
(`written = shown + mixed * (1 - scene)`, the half path adding what it kept), so the blue was gone from the picture it
read. What took it is not known.

`stand-in-jump` plays the jump: a red strip (ff3030, reach 12) standing in over five light blocks of level 12 on the
pad at midnight, the camera taken 87 up and 50 south, then 300 east with `away`, each for three seconds, and back.
Read every tick from the first that draws the pad again, at the spot past the run's east end; at the moonlit pad 57 59
104 on 1.21.11 (blue 97 on 1.21.1), the light blocks alone 158 140 140 and the strip settled 160 79 124 there (152 and
154 red on 1.21.1). No tick lost the moon's blue (124 against 104 at worst), but the strip came back drawn over its
blocks' warm light:

| Code | 1.21.11 up | 1.21.11 away | 1.21.1 up | 1.21.1 away |
|---|---|---|---|---|
| before (7dd33ea) | 170 138 141, three ticks to settled | 170 140 142 seven ticks, then three | 166 142 144, three | 166 146 146 six, then three |
| the chunk looked at as it came, the mirror (822c35b) | 170 127 139, three | 171 142 143 nine, then settled at once | | |
| the chunk's light waited for (8120800) | 170 133 140, three | 171 132 140, three | | |
| clusters kept out of range (2bdd2d6) | settled, red 163 at most | settled, 162 | settled, 156 | settled, 157; once 157 93 121 ten ticks |
| unrested once the light round it comes (914d7f4) | settled, 162 to 163 | settled, 162 | settled, 155 to 156 | settled, 157 |

Up, the strip's blocks left the window and their cluster was dropped with its light; back, it was worked out and its
blocks taken over afresh, over 150 ms. Away, the chunks round the pad were gone; the blocks were looked at again half
a second after the look the camera's move made, and with a look as each chunk came, before its light, which the client
takes after the chunk, the cluster lost none and was worked out again half a second later. Once on 1.21.1 the spot
past the end, in the next chunk, kept its blocks' warm green for ten ticks, that chunk's light coming after the
cluster was worked out; a second play at the same code held, within 3 of settled from the sixth tick, and since the
cluster is worked out again as that light comes, two plays held within 3 and 4. The grids told frame by frame
(`luminel:watch`'s `grids`): the first texture held every section again by frame 3 to 14 back (once 63, away on
1.21.1), and the second was handed over by frame 13 to 18 away, once its blocks were in range, and at once up. That
the second never holds another section than the first is held by the unit tests, not seen in game.

The look as a chunk comes was timed flying the camera at 40 blocks a second over fresh chunks past 13 runs standing in
(1.21.11 NeoForge, A B B A): the half-second rest and the next frame worked the clusters out as often (26 times; the
first play 13) at the same cost (stand-ins 0.022 to 0.027 ms a frame on average, 0.93 to 1.04 ms at worst; choosing
0.013 to 0.015 ms; 109 frames a second). In `strip-room` the pass with sixteen strips standing in and shadowed took
1.27 and 1.31 times what it took with neither (1.21.11, 1.21.1), the stand-ins 0.003 ms a frame on the processor.

The walk in (added after review): ten strips of five light blocks standing in, the camera stepping half a block a
tick from 100 blocks past the run's east end to 8 past it, the run coming into the grids' window a section at a time,
64 to 79 blocks out on its side. At every tick, each spot beside a piece within 40 blocks of the camera, where the
grids count wholly, must keep the moon's blue and read no redder than the blocks alone or the run settled, within 5.
The fault it guards, planted in a change not kept (a cluster grown as more of the run comes in showing no light of
the cluster it replaces until it is worked out, so its blocks' take-over restarts), failed it on 1.21.11: red 25 over,
the spot by the east end 209 119 145 against 183 85 129 settled, as the last section came in 38 blocks from that spot,
falling back over four ticks, and by 23 again once the references were read a frame a tick (below). As committed it
held by 1 over on 1.21.11, then 2 under, and 2 over on 1.21.1; on origin/main (5f155ef, with the check's read-only
diagnostics) it held by 1 over, then 2 under, a block's take-over being carried as its cluster grows there already, the
cluster it replaces covering its blocks until it is worked out. With a run of 30 the walk passed with the fault in
one world and failed in another: where the sections' edges fell, the last came in with every spot past 40. The spots
read up to 8 darker from 30 to 40 blocks off than from the walk's end (7 as committed, 8 on origin/main), which the
check tells; first played with that held to 5 of settled, origin/main failed on it by 7, darker, not paler.

The stand-ins' texture is handed only to a frame drawing the grid they follow: should stand-ins outlive the grid they
mirror, the frame draws with the first texture alone and no light stands in. The game light keeper drops them in the
frame the grid lapses, so it is not seen in play; a unit test holds it.

The references are read a frame a tick. The game's block light flickers in red from tick to tick, slowly, and once on
1.21.1 the end spot read 157 to 159 for twelve ticks back from the jump up against the 154 a 16-frame mean gave settled,
failing the cap by a hair on code that holds. Read a frame a tick for 20 ticks, as the check reads its own, the blocks
alone and the strip settled give the most red each may show, and the settled range each channel must lie within: as
committed the end spot then reads at most 162 against 161 on 1.21.11 and 157 against 156 on 1.21.1, while on origin/main
the jumps fail by 9 and 11 there and by 20 and 21 beside the strip.

## The moon yields to the lights, 23 Nov 2026

The owner chose the moon's light yielding to the lights (docs/plan.md 5). Read on 1.21.11 NeoForge at midnight,
`luminel:moonyield` off and then on, each scene photographed unlit too:

| Spot | Unlit | Yield off | Yield on |
|---|---|---|---|
| Wall gradient's red end, 0.6 up, full intensity | 29 30 53 | 105 48 81 | 93 32 50 (shut in: 92 31 42) |
| Its blue end, 0.6 up | 29 30 53 | 58 65 129 | 43 50 105 |
| Its red end, 0.6 up, half intensity | 29 30 53 | 67 39 67 | 57 28 45 |
| Pad under the red light of `lights` | 57 59 104 | 116 67 111 | 107 54 87 |
| The pad 3 blocks off it | 57 59 104 | 62 60 105 | 62 60 104 |
| The pad 5 to 7 blocks off it | 57 59 104 | 57 59 104 | 57 59 104 |
| Wall a block from an upright red strip, reach 10 | 34 35 62 | 86 45 72 | 75 31 45 |
| The same wall 3 blocks off | 34 35 62 | 42 36 64 | 41 36 63 |
| Pad under the red light at noon | 204 210 211 | 226 213 214 | 226 212 213 |
| Under four white lights at noon, reach 6 | 204 210 211 | 252 252 253 | 251 251 252 |
| Black concrete under a white light at noon | not read | 13 16 22 | 11 14 20 |
| Yellow concrete under four 4070ff lights at noon | 237 173 23 | 246 218 46 | 236 212 45 |
| Red concrete under four 4070ff lights at noon | 141 34 35 | 182 59 91 | 156 50 84 |

The owner's room (`owners-room`) is shut from the sky and reads the same either way (100 49 48, 78 132 122,
101 75 32); its pastel walls are the runs' own reach, not moonlight.

The ring test: wherever a light lands (the lit picture with the yield off differs from the unlit one by 2 levels or
more in a channel), the luminance with it on less the unlit one's, by Rec. 709's weights on the 0-255 values. No
pixel fell below in any scene: under one, two, four and eight white lights at one spot, reach 6 and 12, and a white
strip lying on the pad, at noon (least margin 0.21 to 0.43 a pixel, 1.09 to 1.35 over 4 by 4 blocks) and at midnight
(0.28 to 1.00, 0.96 to 1.60); under the red light (0.21, 0.37) and on the wall strip (0.21, 0.37); yellow and red
concrete under blue lights at noon (0.14 to 0.79). Counting changes of one level as lit, a handful of pixels dip by
up to 0.72 levels, as many as with the yield off: the pass's own rounding. At half the resolution the same, but 1 of
114,079 pixels (-0.50, -0.29 with the yield off) and 3 of 149,891 (-0.29, one pixel of -0.29 off), every 4 by 4 block
above. The first form, sky / (sky + added), dipped 0.8% below the moonlit pad 2 to 3.5 blocks from the red light;
the soft start does not. The bound by luminance binds in none of these scenes.

The checks keep their bars. `wall-gradient` reads its lean shut in, holds the moonlit wall to the shut-in one plus no
more than the moon's own light, and holds the wall low beside each end to keeping at most 0.4 of the moon's light
(0.09 and 0.10 on 1.21.11, 0.14 and 0.16 on 1.21.1; with the yield off 0.87 and 0.85, failing). With the yield on,
nine checks failed on what they read as the light's own addition, the moon's withdrawal in it: `strength` (the pad's
red +50 against the closed floor's +64, under its 0.85), `steady` (red 146 falling to 142 as the cyan came up),
`glass-strip` (red +15 on clear glass, under LIT), `gradient` (a step of -9 at the red end, where the yield's blue
peaks inside the strip), `stand-in-warm` (red 170 against 176 alone, though warmer, 39 against 16), the held soul
torch of `entity-lights` and `level-change` (blue over red +22, under 30), and on 1.21.1 `turned-entity` (the light
lifting the display's red +22, +24 on 1.21.11 and +43 before) and `glass-doorway` (the pad's blue past clear glass
+13, +26 on 1.21.11 and +45 before, against its 14). They play with the moon's light whole. `stand-in-jump` held as
it was, its blue now held to what the strip settled leaves of the moon. With them so, every check held on 1.21.11
NeoForge (190, 8 skipped for want of a pack, Sable or Create) and on 1.21.1 NeoForge with Sable, `quiet` among them;
the smoke checks held on 26.3 NeoForge and 1.21.11 Fabric.

The pass's time by its timer on 1.21.11, three rounds back to back, on and off in turn, on the pad under the red
light: at the dev window 2.31 to 2.81 ms against 2.14 to 2.32 at midnight, 2.34 to 2.48 against 2.11 to 2.27 at noon,
and in the closed room 4.05 to 4.36 against 3.75 to 3.90; at 1920 by 1080 screen points (3840 by 2160 pixels) 4.11 to
4.46 against 4.01 to 4.16 at full resolution and 3.90 to 3.94 against 3.74 to 3.84 at half.

Round by round the yield cost 0.1 to 0.5 ms on the pad and 0.2 to 0.6 in the closed room, whose window round the
camera holds the sky outside it. A frame is drawn by the stand-in shader only while the game light's texture holds sky
light somewhere in that window, each section as last uploaded (`moon_yield` in the status). In a box of white concrete
one block outside the window round a camera in the last block of its section, roofed just over it, the texture holds
none (`no sky, sky light in 0 of 512 sections`) and the plain shader draws: 1.90 to 2.30 ms with the yield on and 1.88
to 2.21 with the sky kept whole, against 3.13 to 3.51 and 3.23 to 3.63 with every frame drawn by the stand-in shader
as before, a build so staged and not kept, three rounds each, played in turn real, staged and real again with no other
game client running. `moon-gate` walks that camera east out of the box: the
yield starts as the window takes in the sky outside (`on`, 32 of 512 sections ten blocks on), a lit spot inside stepping
0.9 a tick at most, and outside the moon yields, the spot's blue 19 against 29 with the moon's light whole. Gated by the
sections uploaded each frame, a build not kept, the yield stayed off (`no sky`; 29 against 29) and it failed.

`luminel:moonyield off` keeps the moon's light whole on the players' path, the sky's part zeroed in the stand-in
shader, where it had the frame drawn by the plain shader. On it, on 1.21.11, the seven checks that keep the moon whole
read: `strength` the pad +59 against the closed floor's +64; `turned-entity` the light lifting the display's red +43;
`glass-strip` red +33 on clear glass; `glass-doorway` blue +43 to +63 past clear glass; `gradient` red less blue from
81 to -79 in steps of -2 to 22 against an even 16; `stand-in-warm` 183 169 165 standing in, red 19 over blue, against
176 162 160 and 16 alone; `entity-lights` the held soul torch's blue over red 81 against 47. `steady`, in the closed
room, held its red at 131 as the cyan came up; `level-change`, its pad shut in and the yield on, read blue over red 1
without the torch and 44 with it before the trip to the nether and back from it.

## The frame's cost at 0, 16, 64 and 256 lights, 23 and 24 Nov 2026

On 56ef0509 (the moon yielding by default, half the resolution on every tree, the stand-in rework), 1.21.1 and 1.21.11
NeoForge on macOS's OpenGL, the frame rate unlimited (vsync off, `maxFps` 260), each client alone on the machine
behind the shared lock, the input idle a quarter of an hour. A flat world at midnight under open sky, three white
concrete pads 100 blocks apart: on the first `luminel:grid N 4 8` (points of reach 8, 4 blocks apart at eye height
round the player); on the second N strips a block long lying a 32nd over the pad, facing up, reach 8, each standing in
for a light block of level 12 under it, laid as the grid lays its points; on the third the grid's points among pillars
of white concrete 3 high, one between each two lights of a row, so the volumes hold real shadows. Seen from 20 blocks
over the lights looking straight down (docs/plan.md 5's "from 20 blocks up"), and the points again from the player's
eye looking north along the pad ("eye"). At the dev window, 1708 by 960 pixels, where half the resolution stays off,
and at `luminel:window 1700 1000`, which held at 3400 by 1964 pixels (6.7 million), where it is on.

Each reading: the lights cleared, 5 s, the scene placed, 27 s without reading the status, so macOS's timer neither
timed nor settled the GPU (`PassTiming`), then the status for the frames a second and the processor's work, untimed;
then 15 s of timed frames (one a quarter second, the GPU settled first, about 60) and the status again for the pass's
GPU time. The frames a second read while timed were 1% under those read untimed in the median and at most 8% under,
but in one reading the other numbers mark as disturbed too (16 points from the eye on 1.21.1, its pass 2.64 against
2.10 and 2.11 the other rounds). The scenes played forward, backward and forward, so each pair compared sat A B, B A,
A B. Beside the points at 64 and 256: `luminel:moonyield
off` (the sky's part zeroed on the same path), `luminel:halfres off` at the large window, and `luminel:skypath plain`,
a scratch command not kept that held the frame to the plain light shader, as a frame with no sky in the game light's
window is drawn. 1.21.1's dev window was cut short after 47 readings for another session's turn and its last four
scenes read in the next, alike. In ms, each round's average over its timed frames, the rounds' mean and range, and
the frames a second untimed:

1.21.1 NeoForge:

| Scene | 1708 by 960: pass | frames a second | 3400 by 1964, half: pass | frames a second |
|---|---|---|---|---|
| no light | | 1403 | | 1022 |
| 16 points | 1.95 (1.93 to 1.96) | 448 | 3.38 (3.36 to 3.41) | 232 |
| 64 points | 4.63 (4.60 to 4.65) | 204 | 7.39 (7.14 to 7.83) | 121 |
| 256 points | 8.50 (8.45 to 8.53) | 113 | 11.36 (11.34 to 11.37) | 80 |
| 64, moon kept whole | 4.59 (4.55 to 4.62) | 205 | 7.45 (7.12 to 8.07) | 119 |
| 64, plain shader | 2.42 (2.30 to 2.61) | 375 | 4.92 (4.59 to 5.53) | 170 |
| 64, half off | | | 18.30 (18.26 to 18.35) | 52 |
| 256, moon kept whole | 8.46 (8.43 to 8.47) | 114 | 11.31 (11.29 to 11.34) | 81 |
| 256, plain shader | 4.53 (4.29 to 4.93) | 210 | 7.07 (6.86 to 7.47) | 125 |
| 256, half off | | | 32.74 (32.59 to 32.84) | 29 |
| 16 points, eye | 2.28 (2.10 to 2.64) | 403 | 3.51 (3.50 to 3.51) | 220 |
| 64 points, eye | 4.26 (4.23 to 4.28) | 218 | 5.72 (5.72 to 5.73) | 148 |
| 256 points, eye | 7.60 (7.58 to 7.63) | 123 | 9.27 (9.25 to 9.31) | 95 |
| 16 among pillars | 1.96 (1.95 to 1.99) | 442 | 3.82 (3.80 to 3.84) | 211 |
| 64 among pillars | 4.70 (4.64 to 4.74) | 201 | 8.45 (8.40 to 8.48) | 106 |
| 256 among pillars | 8.40 (8.36 to 8.48) | 114 | 13.44 (13.37 to 13.49) | 68 |
| 16 strips standing in | 2.28 (2.27 to 2.30) | 395 | 3.71 (3.71 to 3.72) | 215 |
| 64 strips standing in | 5.47 (5.43 to 5.49) | 176 | 8.01 (8.00 to 8.01) | 111 |
| 256 strips standing in | 9.60 (9.57 to 9.65) | 100 | 12.51 (12.49 to 12.51) | 74 |

1.21.11 NeoForge (its second pass, over translucent geometry, drawn in every frame on this tree, took 0.06 to 0.13 ms
beside it):

| Scene | 1708 by 960: pass | frames a second | 3400 by 1964, half: pass | frames a second |
|---|---|---|---|---|
| no light | | 1338 | | 1095 |
| 16 points | 2.09 (2.08 to 2.10) | 455 | 3.58 (3.56 to 3.61) | 223 |
| 64 points | 4.73 (4.72 to 4.75) | 209 | 7.30 (7.28 to 7.33) | 122 |
| 256 points | 8.46 (8.43 to 8.48) | 118 | 11.36 (11.34 to 11.39) | 82 |
| 64, moon kept whole | 4.68 (4.65 to 4.72) | 208 | 7.25 (7.24 to 7.28) | 123 |
| 64, plain shader | 2.41 (2.40 to 2.42) | 389 | 5.10 (4.84 to 5.63) | 167 |
| 64, half off | | | 17.92 (17.90 to 17.93) | 53 |
| 256, moon kept whole | 8.41 (8.38 to 8.45) | 118 | 11.30 (11.30 to 11.30) | 82 |
| 256, plain shader | 4.51 (4.32 to 4.84) | 217 | 7.19 (7.08 to 7.37) | 124 |
| 256, half off | | | 31.88 (31.66 to 32.02) | 30 |
| 16 points, eye | 2.17 (2.13 to 2.19) | 395 | 3.67 (3.66 to 3.69) | 208 |
| 64 points, eye | 4.36 (4.35 to 4.37) | 212 | 5.99 (5.97 to 6.00) | 142 |
| 256 points, eye | 7.69 (7.68 to 7.70) | 125 | 9.51 (9.49 to 9.53) | 95 |
| 16 among pillars | 2.12 (2.10 to 2.15) | 450 | 4.02 (4.01 to 4.03) | 204 |
| 64 among pillars | 4.84 (4.77 to 4.97) | 206 | 8.40 (8.39 to 8.41) | 107 |
| 256 among pillars | 8.52 (8.43 to 8.64) | 117 | 13.32 (13.30 to 13.36) | 70 |
| 16 strips standing in | 2.37 (2.33 to 2.40) | 397 | 4.00 (3.99 to 4.01) | 207 |
| 64 strips standing in | 5.49 (5.45 to 5.51) | 180 | 8.18 (8.17 to 8.20) | 111 |
| 256 strips standing in | 9.56 (9.54 to 9.58) | 104 | 12.49 (12.48 to 12.50) | 75 |

The processor's own work stays small: at 256 points choosing the lights took 0.04 ms a frame on 1.21.1 and 0.11 on
1.21.11, handing the frame to the GPU (`draw`) 0.22 and 0.58 (0.30 and 1.03 at the large window), the volumes 0.03
and 0.07 to 0.10, both grids 0.01 and 0.04, the stand-ins at 256 strips 0.004 and 0.012: under 0.4 ms a frame on
1.21.1, and 0.8 and 1.3 on 1.21.11, against a pass of 2 to 13 ms. 1.21.11's `draw` grows as the GPU falls behind,
the driver making it wait (8.6 ms a frame with half the resolution off at 256). The frame grows by what the pass costs
(0.71 and 0.75 ms with no light to 8.88 and 8.50 at 256 points, the pass 8.50 and 8.46): the game is bound by the GPU,
and the pass is where the time goes. The two trees, one shader body, cost the same within 8%.

Against docs/plan.md 5's view from 20 blocks up (15 November, the same window, shadows off: 1.21.1 0.55, 1.16 and
2.81 ms at 16, 64 and 256; 1.21.11 0.84, 2.99 and 6.25): 1.21.1's pass is 3 to 4 times that under the sky and 1.6 to
2.1 times with the plain shader, 1.21.11's 1.35 to 2.5 times and 0.7 to 0.8; those sessions shared the GPU with other
clients and drifted by up to twice from hour to hour, so only this scan's pairs compare closely. This view, nearer
than the budgets' (0.3, 1 and 3 ms at 16, 64 and 256 lights from 48 blocks up at 1080p), reads 2.8 to 6.5 times them.
Nothing cliffs: the pass grows smoothly with the lights, by about 0.02 ms a light past 64, where the grid already
covers most of the view.

Where the time goes. A model of the tiles (`LightVolume` and `LightTiles` as the code lays them, each pixel's list
walked as the shader walks it) gives each view's lit pixels, the lights each pixel shades from the first in reach on,
and those that reach it; fitted to 1.21.1's six views of points, within 0.2 ms of each: a lit pixel's own work 1.45 ms
a million (its position, normal, face's axis, the grids, the surface's colour, the stand-in shader's reads), 0.093 ms
a million for each light shaded, reaching or not, and 0.095 more for each that reaches. At 256 points from above a lit
pixel shades 27 lights, of which 12 reach it; from the eye 78, of which 12 reach it: some 64 lights come within reach
of the plane through the eye, so every pixel tries them, and the tile grid is laid over every light's rectangle out to
four slopes either side, past the screen's 1.25, so the few tiles on the screen list many lights. So:

- The stand-in shader under the sky is the steepest term. A frame whose game light window holds sky light is drawn by
  the stand-in shader so the moon can yield, and the plain shader drew the same lights in 0.50 to 0.52 of its time at
  the dev window and 0.60 to 0.66 at the large one, round by round on both nodes (each node's first round of the plain
  shader read higher, up to 0.58 and 0.77, as if warming). The yield's own maths cost nothing: with the sky kept whole
  on the same path the pass read within 3%.
- A light a pixel tries but is out of reach of costs half what one reaching it costs, as its shading (nearest point,
  Lambert, falloff, facing) is worked out before the falloff says it gives nothing: by the model a quarter of the pass
  at 256 points from above, three fifths from the eye.
- Half the resolution: off at the large window, the pass took 2.3 to 2.6 times as long at 64 points and 2.8 to 2.9
  times at 256. On, the kept pixels cost what the dev window's whole pass does (as many pixels), and the composite
  about 2.9 ms more at 256 points (0.43 ms a million pixels, the pixels shaded whole along edges with it); more among
  the pillars (13.44 against 11.36 on 1.21.1), whose silhouettes are shaded whole.
- Shadows among the pillars cost nothing at the dev window (within 2% of the open pad): a volume's texel is cheap
  beside a light's maths. Strips standing in cost 13 to 18% over points at the dev window, 8 to 12% at the large one.

The experiment: a scratch build in a worktree of its own, not kept, whose switch `luminel:exp` turned on in turn, on
1.21.1 NeoForge, the lights placed afresh for each reading, three rounds A B C D E E D C B A: `cull`, lights whose reach
the game's cull frustum does not see left out of the frame, and the tile grid's rectangle held to the screen's slopes
(the options' field of view and the target's aspect, a tenth wider); `early`, a light out of a pixel's reach let go
before its shading is worked out; `loop`, a pixel of the stand-in shader that no light standing in reaches shaded by
the plain shader's loop (each light delivered and grown at once, its base the scene), of which `grownWhole` is the
closed form; and `all`. Three spots read the same to the unit under every setting (the strips' within 2, as their
blocks' light flickers), so none changes the picture. The build's off read 4 to 11% over the shipped code in the base
scan, its switches' tests. Pass, ms, and the change against off in the same rounds:

| View | off | loop | early | cull | all |
|---|---|---|---|---|---|
| 1708 by 960, 64 points | 4.90 | 4.23 (-14%) | 4.82 (-2%) | 4.70 (-4%) | 3.93 (-20%) |
| 1708 by 960, 256 points | 9.00 | 7.69 (-15%) | 8.42 (-6%) | 7.60 (-16%) | 6.20 (-31%) |
| 1708 by 960, 256 points, eye | 8.35 | 7.08 (-15%) | 6.59 (-21%) | 6.11 (-27%) | 4.37 (-48%) |
| 1708 by 960, 256 strips standing in | 10.67 | 10.64 (0%) | 10.61 (-1%) | 9.71 (-9%) | 9.77 (-8%) |
| 3400 by 1964, 64 points | 7.40 | 6.69 (-9%) | 7.36 (-1%) | 7.24 (-2%) | 6.42 (-13%) |
| 3400 by 1964, 256 points | 11.80 | 10.45 (-11%) | 11.23 (-5%) | 10.31 (-13%) | 8.94 (-24%) |
| 3400 by 1964, 256 points, eye | 10.10 | 8.76 (-13%) | 8.23 (-19%) | 7.81 (-23%) | 5.96 (-41%) |
| 3400 by 1964, 256 strips standing in | 13.22 | 13.35 (1%) | 13.34 (1%) | 12.40 (-6%) | 12.48 (-6%) |

Then, to tell where the rest of the stand-in shader's cost under the sky lies, two more switches for a pixel no light
stands in at, each changing the picture so only timed: `loopnosky`, the loop and the game's light read as the plain
shader reads it, no sky part, so no yield; `bare`, those and no look through the pixel's lights for one standing in;
beside the plain shader (`luminel:skypath plain`):

| View | off | loop | loopnosky | bare | plain |
|---|---|---|---|---|---|
| 1708 by 960, 64 points | 4.77 | 4.15 (-13%) | 3.78 (-21%) | 3.45 (-28%) | 2.47 (-48%) |
| 1708 by 960, 256 points | 8.79 | 7.53 (-14%) | 7.04 (-20%) | 6.21 (-29%) | 4.61 (-48%) |
| 3400 by 1964, 64 points | 7.34 | 6.59 (-10%) | 6.16 (-16%) | 5.79 (-21%) | 4.61 (-37%) |
| 3400 by 1964, 256 points | 11.68 | 10.28 (-12%) | 9.75 (-17%) | 8.84 (-24%) | 7.00 (-40%) |

Of the 4.18 ms the plain shader saves at 256 points (dev window), the sums over each light take 1.26 (30%), the sky
read 0.49 (12%), the look for a light standing in 0.83 (20%), and 1.60 (38%) is left with all three gone: the stand-in
shader's size alone, registers kept for code such a pixel never runs. At 64 points 0.62, 0.37, 0.33 and 0.98 of 2.30;
at the large window alike (1.40, 0.53, 0.91 and 1.84 of 4.68 at 256).

### What to change, ranked by gain

1. **A frame under the sky with no light standing in drawn without the stand-in shader**: the plain shader's loop and
   reads, with the sky's part read from the first grid and the yield worked out as now, written unblended as the
   stand-in shader writes. The evidence: the plain shader draws the same lights in half the time at the dev window and
   0.60 to 0.66 of it at the large one, on both nodes and at every count; the yield's maths cost nothing; of what the
   plain shader saves, the sky read is an eighth to a sixth, and the rest the stand-in shader's sums, its look for a
   light standing in and its size, which no branch inside it recovers (`bare`). Expected: the plain shader's time and
   the sky read, 0.58 to 0.69 of today's pass on every lit frame under open sky with no light standing in, at any count
   and in any view: 5.1 ms for 8.8 at 256 points and 2.8 for 4.8 at 64 at the dev window, 7.5 for 11.7 and 5.0 for 7.3
   at the large one (against the scratch build's own off). The sketch: a define of its own (`SKY_YIELD`), drawn with the
   plain variant's loop, `delivered` and `screenIn`, and `readStandInLight`'s first-grid read with `skyToo` and
   `skyYielded`, in variants beside the plain ones (`_sky`, `_sky_half`, `_sky_composite`, `_sky_items`, each with its
   partial and wrapping reads); `DepthLights` picks it where `moonYields` holds and no light drawn is placed standing
   in, the test `withoutFor` makes already. Where a light does stand in, the stand-in shader keeps its sums only for
   pixels one reaches (`loop`, exact, as `grownWhole` is the loop's closed form while none does: 13 to 16% off) and
   learns whether one does from a bit the CPU sets in each tile's texel and the frame's block, instead of looking
   through every light (a fifth of the difference at 256 points). The risk: twelve more pipelines on the GPU API's tree
   and as many core shaders on 1.21.1, kept within Veil's rules; a frame flipping between the shaders as a light
   standing in comes and goes, which must draw the same picture to the unit while none stands in. What guards it:
   `wall-gradient`, `moon-gate`, `stand-in-jump`, `strength` and `steady` (the moon kept whole), `quiet` with `--mods
   sable`, the shader contract's unit tests of every variant's samplers and blocks, a pixel-by-pixel comparison of the
   moonlit scenes of "The moon yields to the lights" between the two shaders, and this scan's 64 and 256 rows against
   their plain-shader rows.

2. **A pixel tries only the lights that can reach it**: lights whose reach lies outside the view's frustum left out
   of the frame, the tile grid held to the screen's slopes, and in the shader a light's reach tested before its
   shading. The evidence: by the model a light tried but out of reach costs half one that reaches; in the scratch
   build, from the eye among 256 lights the cull took 27% off and the early test 21% (23 and 19% at the large window),
   from above 16% and 6%, 2 to 4% at 64 points from above, and the cull 6 to 9% off 256 strips; with the loop of 1,
   48% from the eye and 31% from above at 256 (41 and 24% at the large window), the picture the same to the unit.
   Expected: a fifth to a half of the pass where many lights stand round the player, as along a lit street or in a
   base, little in a view of a few lights. The sketch: the frame carries the projection's slopes (the version's
   projection matrix, which the pass reads already), `LightBlocks.measure` drops a light whose sphere lies outside a
   side plane, `LightTiles.frame` clamps its rectangle to the slopes a bob's margin wider, and `delivery` and
   `deliverySeen` return none where the distance to the nearest point is past the reach (the falloff is 0 there, so
   it is exact; a light standing in keeps its own reach test for recolouring). The risk: a pixel past the clamped grid
   gets no listed light, so the clamp must hold every pixel the projection can show, view bobbing and field-of-view
   effects among them (read from the projection each frame, not the options); the hand's lightmap and the particles
   keep every light whose reach holds the eye, which no frustum test drops. What guards it: `sight`, `lights`,
   `colours`, `hand`, `particles`, the strips' and stand-in checks, `LightTiles`' unit tests with a clamp and a light
   past each edge, and this scan's eye rows.

Not measured reliably: the GPU's time only by macOS's timer on a settled GPU, four frames a second, and not the scene's
copy or the depth's, which that timer does not see (15 November above); this Mac's GPU alone, no NVIDIA or AMD card,
whose drivers weigh registers, divisions and texture reads differently, so the shares above may differ there; the
three terms are a model fitted to six views, not timed one by one; each phase's first round of the plain shader read
higher than the next two, which the means keep; the experiments ran on 1.21.1 alone, and their gains are against the
scratch build's own off.

## The sky path and the lights a pixel tries, 24 Nov 2026

The cost scan of 23 November (above) found two things to change: every lit frame under open
sky was drawn by the stand-in shader for the moon's yield, which the plain shader drew in half the time; and a pixel
tried every light within reach of the plane through the eye, its shading worked out before its falloff said it gave
nothing (docs/plan.md 5, "The sky path" and "A pixel tries only the lights that can reach it"). Read with that scan's
scenes and timing (a flat world at midnight under open sky, `luminel:grid N 4 8` on a white pad, seen from 20 blocks
over the lights and from the player's eye looking north, at the dev window, 1708 by 960 pixels, and at
`luminel:window 1700 1000`, 3400 by 1964, where half the resolution is on; 10 s untimed, then 15 s of timed frames,
the pass's GPU time by macOS's timer on a settled GPU), each client alone on the machine behind the shared lock.

The sky path draws such a frame to the bit as the stand-in shader did. On 1.21.11 NeoForge the middle of the frame was
read pixel by pixel at the frame's own resolution, three times by each shader in turn: on the pad round a pillar under a
red and a blue point, a green strip lying on the pad and a white spot aimed down, none of 655,872 pixels differed at the
dev window (854 by 768 of it) and none of 801,720 at 3400 by 1964 (1020 by 786), at full and at half the resolution, and
every frame by either shader matched the one before it. The scan's 64 points seen from 20 up read alike within the
player's own movement under the camera (136 to 166 pixels moved by up to 57 from frame to frame by the same shader, 136
to 168 by up to 56 from one shader to the other); the wall gradient's run over its four light blocks, not standing in,
within their flicker (up to 5 in every pixel from frame to frame by either shader, and in one pair of frames whose
flicker matched, none of 655,872 apart). Against that, adding each light's boosted light one by one, as the plain shader
does, moved 10,458 of the pad's pixels by 1 (1.6%) and 41,157 of 801,720 at the larger window, the closed form's
rounding against the loop's; and the plain shader, the moon kept whole, 373,485 by up to 59. `sky-path` holds it so in
every run.

The pass, ms, the mean of three rounds back to back (each round's range), on 1.21.11 NeoForge, with each setting held
by `luminel:skypath` (the loop and the plain shader by a scratch build not kept):

| Scene | Stand-in shader | Sky path | Each light added in turn | Plain shader |
|---|---|---|---|---|
| 1708 by 960, 64 points | 4.76 (4.67 to 4.83) | 3.02 (3.00 to 3.04), 0.63 | 2.71, 0.57 | 2.45, 0.51 |
| 1708 by 960, 256 points | 8.57 (8.48 to 8.63) | 5.42 (5.39 to 5.45), 0.63 | 4.82, 0.56 | 4.45, 0.52 |
| 1708 by 960, 64 points, eye | 4.49 (4.47 to 4.50) | 2.87 (2.86 to 2.88), 0.64 | | |
| 1708 by 960, 256 points, eye | 7.84 (7.81 to 7.87) | 4.93 (4.92 to 4.94), 0.63 | 4.62, 0.59 | |
| 3400 by 1964, 64 points | 7.30 (7.26 to 7.32) | 5.37 (5.34 to 5.38), 0.74 | 4.99, 0.68 | 4.84, 0.66 |
| 3400 by 1964, 256 points | 11.38 (11.37 to 11.40) | 7.93 (7.92 to 7.93), 0.70 | 7.31, 0.64 | 7.08, 0.62 |
| 3400 by 1964, 64 points, eye | 6.06 (6.05 to 6.08) | 4.27 (4.25 to 4.28), 0.70 | | |
| 3400 by 1964, 256 points, eye | 9.58 (9.56 to 9.59) | 6.50 (6.49 to 6.50), 0.68 | 6.13, 0.64 | |

The frames a second rose from 113 to 181 at 256 points at the dev window and from 78 to 111 at the larger.

On 1.21.1 NeoForge both commits were read in turn, each round a client of its own, the commit of the sky path
alone (A) and with the lights a pixel tries (B), A B, B A, A B; in A the stand-in shader held by `luminel:skypath
standin` and not, in B the sky path and the stand-in shader at 256 points. The pass, ms, three rounds, and against
the stand-in shader in A (before both) and against A's own (each round's ratio, its range):

| Scene | A, stand-in shader | A, sky path | B, sky path | B, stand-in shader |
|---|---|---|---|---|
| 1708 by 960, 64 points | 4.58 (4.52 to 4.68) | 2.97, 0.65 | 2.67, 0.90 of A's | |
| 1708 by 960, 256 points | 8.43 (8.40 to 8.47) | 5.39, 0.64 | 4.29, 0.80 of A's | 7.33, 0.87 of A's |
| 1708 by 960, 64 points, eye | 4.32 (4.29 to 4.34) | 2.77, 0.64 | 2.02, 0.73 of A's | |
| 1708 by 960, 256 points, eye | 7.59 (7.59 to 7.59) | 4.78, 0.63 | 2.58, 0.54 of A's | 4.47, 0.59 of A's |
| 3400 by 1964, 64 points | 7.03 (7.00 to 7.05) | 5.06, 0.72 | 4.84, 0.96 of A's | |
| 3400 by 1964, 256 points | 11.18 (11.16 to 11.24) | 7.77, 0.70 | 6.66, 0.86 of A's | 9.90, 0.88 of A's |
| 3400 by 1964, 64 points, eye | 5.78 (5.66 to 5.90) | 3.98, 0.69 | 3.31, 0.83 of A's | |
| 3400 by 1964, 256 points, eye | 9.12 (9.11 to 9.13) | 6.20, 0.68 | 4.01, 0.65 of A's | 5.96, 0.65 of A's |

Together, from the eye among 256 points the pass fell from 7.59 to 2.58 ms at the dev window (126 to 361 frames a
second) and from 9.12 to 4.01 at the larger window (97 to 200); from 20 up from 8.43 to 4.29 and 11.18 to 6.66. The
rounds' ranges stayed within 3%, but for the sky path at 256 points at the larger window in A (7.64 to 8.03).

What B leaves out it never drew: the frames of the 64 and 256 points from 20 up and from the eye, at full and half
the resolution, read whole from each commit's client, matched pixel for pixel, though read at 1280 of each half
frame's 1700 columns.

`screen` read the screen from the projection on every node it played, 1.21.1 and 1.21.11 NeoForge, 1.21.11 Fabric,
26.1.2 NeoForge, 26.2 Fabric and 26.3 NeoForge: slopes -1.30 to 1.30 across and -0.73 to 0.73 up at the dev window,
the light 40 blocks beside the camera left out (1 of 2 lights written), the pad's spot +60 to +62. With 1.21.11
NeoForge's projection mixin left out of its config, a build not kept, it read `unknown, 2 of 2 lights written` and
failed.

With both commits every check held on 1.21.11 NeoForge (195, 8 skipped for want of a pack, Sable or Create), `sky-path`
among them (none of 655,872 pixels apart on the pad and on the wall, at full and half resolution, every pixel still in
both shaders' frames), and on 1.21.1 NeoForge with Sable but `stand-in-jump`'s jump away (197 held, 6 skipped),
`quiet` among them, so Veil warns of none of the new shaders; the smoke checks held on 26.3 NeoForge and 1.21.11
Fabric. The jump away failed in 3 of 4 plays on 1.21.1 with both commits, 1 of 3 with the sky path alone and 1 of 3 on
the commit before either: the first tick or two back read the pad's green 100 to 124 against 79 settled and the spot
beside the run red 176 to 179 against 169 to 171, its blocks' warm light still in it under the strip, as the jump's
notes above have it of 1.21.1's chunks' light coming late. It is not of these commits, and is left as it was.

Not measured: the GPU's time on any but this Mac's, whose driver weighs registers and reads as its own; the scene's
copy and the depth's, which macOS's timer does not see; and the sky path's own cost against the stand-in shader's
anywhere a light stands in, where the stand-in shader still draws, but for the early return it now shares.

## A shorter reach recoloured out to its blocks' level, 24 Nov 2026

A light standing in for level-12 blocks at reach 6, its blocks' leftover recoloured out to their level (the local
branch `standin-reach` at 20d34e5b, `luminel:standinhue level`) against left as the game draws it (`light`), and
against reach 12, where the two are one. 1.21.11 NeoForge, strips a block long a 32nd over the pad facing up, four
blocks apart, and the cost scan's 256 single-block lights; 5 s untimed then 15 s timed, three rounds forward, back,
forward at the dev window (1708 by 960), one at 3400 by 1964. The pass, ms, and its share of reach 12:

| Scene | Reach 6, left | Reach 6, recoloured | Reach 12 | Recoloured over left |
|---|---|---|---|---|
| 1708 by 960, 64 strips, from 20 up | 4.22, 0.47 | 8.41, 0.93 | 9.06 | 2.00 |
| 1708 by 960, 64 strips, eye | 3.67, 0.52 | 5.89, 0.84 | 7.03 | 1.60 |
| 1708 by 960, 256 lights, from 20 up | 6.65, 0.45 | 13.71, 0.94 | 14.63 | 2.06 |
| 1708 by 960, 256 lights, eye | 4.58, 0.42 | 9.57, 0.87 | 11.03 | 2.09 |
| 3400 by 1964, 64 strips, from 20 up | 6.49, 0.55 | 11.10, 0.95 | 11.74 | 1.71 |
| 3400 by 1964, 64 strips, eye | 5.34, 0.63 | 7.42, 0.88 | 8.42 | 1.39 |
| 3400 by 1964, 256 lights, from 20 up | 9.23, 0.53 | 16.56, 0.95 | 17.34 | 1.79 |

Each round's share stayed within 0.03 at the dev window; the machine's load average was 6 to 8 from other work. At
reach 8 over level 12, 64 strips, recoloured took 1.49 times left at the dev window and 1.40 at the larger. The
branch held every check on 1.21.11 and 1.21.1 NeoForge (with Sable), and the consumer's 17 on three nodes; in the
owners' room the two read alike (the west wall 80.7,31.0,35.1 recoloured against 80.5,30.9,35.0 left, at reach 6),
and 9 blocks out in the hall at reach 8, 31,59,64 against 62,49,38. The owner kept the leftover as it is
(docs/plan.md 5).

## The pass's timer beside the game's, 24 Nov 2026

A player's log (Windows, RTX 2080 Ti, NeoForge 1.21.1, alpha.18) said `Another timer query was open; the light pass
goes untimed` a few minutes into a session, and the debug screen and the status said the pass was untimed from then on.
From 1.21 the game wraps each frame in a `GL_TIME_ELAPSED` query of its own while the debug screen shows the GPU's use:
on 1.21.1 whenever F3 is open, from 1.21.11 where the debug profile lists that figure (the performance profile's, not
the default's). OpenGL keeps one such query open at a time, and the pass's timer, a query of the same kind, gave up for
good on finding the game's open. Since b92f33d9 the pass is timed on every OpenGL device before 26.2 by a
`GL_TIMESTAMP` counter either side of it, which runs beside the game's query, and by a timer query only where the
driver keeps no timestamps, waiting then for the next frame due instead of giving up.

This Mac's OpenGL keeps none: `GL_QUERY_COUNTER_BITS` for `GL_TIMESTAMP` reads 0, and the log says `The light pass
(pass) is timed by a timer query: the driver keeps no timestamps` on 1.21.1, 1.21.11 and 26.1.2. Here the pass takes
the timer query's path, and the timestamps' path is not played. With the debug screen shown the game's query is open on
every frame here but the first: the pass's own query timed that one frame and no more, on every node, before and since.

`timer-f3` (`luminel:debugscreen on`, 64 lights of reach 8 from 48 blocks up, the lights placed afresh for each
reading): hidden, shown (two readings five seconds apart), hidden again. On origin/main (9076cfe2) with the check
cherry-picked it fails on every NeoForge node played: hidden again, the status said `pass untimed: no GPU timer is to be
had on this device`, the log `Another timer query was open` once for each pass. With the change it holds, and the part
held only where the log says timestamps time the pass is skipped here, saying why:

| Node | origin/main: hidden, shown, hidden again (ms, frames) | With the change |
|---|---|---|
| 1.21.1 NeoForge | 1.541 over 20; 1.683 over 1, then over 1; untimed | 1.599 over 21; 1.705 over 1, then over 1; 1.66 over 21 |
| 1.21.11 NeoForge | 1.73 over 20; 1.262 over 1, then over 1; untimed | 1.49 over 20; 2.202 over 1, then over 1; 1.758 over 21 |
| 26.1.2 NeoForge | 1.803 over 21; 1.764 over 1, then over 1; untimed | 1.684 over 21; 2.103 over 1, then over 1; 1.754 over 21 |
| 1.21.11 Fabric | | 1.757 over 20; 1.816 over 1, then over 1; 1.749 over 21 |

The first version of the check read the pass once with the screen shown and held on origin/main too (1.781 ms against
1.481 hidden on 1.21.1): the timer that gave up still reported the frames it timed before, so the check reads twice
while shown and once hidden again. 1.21.11 Fabric played `timer`, `timer-f3` and `quiet` too, and the smoke checks held
there with the change (lights +61 and +38, the screen's slopes -1.30 to 1.30).

The pass's times with the debug screen hidden, three rounds of the timer check's grid in a fresh flat world (ms):

| Node, lights | origin/main, each session in a client of its own | With the change |
|---|---|---|
| 1.21.1, 1 | 0.183, 0.159 | 0.191, 0.181, 0.176 |
| 1.21.1, 64 | 1.557, 1.474, 1.452; 1.572, 1.663, 1.596; 1.667, 1.645, 1.667 | 1.678, 1.624, 1.672; 1.586, 1.501, 1.543 |
| 1.21.1, 256 | 2.768, 3.120, 3.159; 3.410, 2.506, 3.017; 2.957, 2.873, 2.462 | 4.168, 4.666, 2.903; 2.853, 2.669, 2.676 |
| 1.21.11, 1 | 0.374, 0.376 | 0.347, 0.395, 0.405 |
| 1.21.11, 64 | 1.690, 1.837, 1.818 | 1.829, 1.848, 1.769 |
| 1.21.11, 256 | 4.363, 4.168, 4.214 | 4.539, 4.745, 4.511 |
| 26.1.2, 1 | 0.325, 0.371, 0.363 | 0.360, 0.306, 0.358 |
| 26.1.2, 64 | 1.697, 1.792, 1.776 | 1.697, 1.642, 1.699 |
| 26.1.2, 256 | 4.023, 4.125, 4.132 | 3.810, 3.891, 4.076 |

Here both are read by the same timer query round the same work, so these hold that the move changed nothing else,
not that timestamps read as the query did. The change read within origin/main's spread but for 1.21.1's first session
at 256 lights (4.17 and 4.67 in two rounds of three); run back to back between two sessions of origin/main, the
second and third on 1.21.1, it read 2.67 to 2.85 against 2.46 to 3.41, and 64 lights 1.50 to 1.59 against 1.57 to
1.67. On 1.21.1 and 1.21.11 origin/main's first round of one light went unread, as macOS times the pass only within
30 s of the status being read.

Not verified: the timestamps' path itself, on any machine: this Mac's OpenGL keeps no timestamps, so neither their
readings beside the old timer query's nor `timer-f3`'s part with the screen shown has been seen on a driver that keeps
them, such as the player's NVIDIA one on Windows, whose debug screen is the test. Nor the timer query's path where
another mod holds a timer query open, rather than the game.

## The pass over half an hour of a still scene, 24 Nov 2026

On a Windows player's RTX 2080 Ti (NeoForge 1.21.1, about a hundred mods with Create and Sable, alpha.18, 3840 by 2160,
half the resolution on), 37 strips standing in at reach 6, which a consumer mod gives again each tick, the player
still, the pass rose from 4.07 to 7.3 ms and the second pass from 1.71 to 3.0 over ten minutes (4.88 to 8.00 and 1.55
to 3.02 in a second session), the frames a second from 143 to 83. 36 points of `/luminel grid 36 2` placed at launch,
none standing in, rose from 3.13 to a plateau of 5.2 to 5.4 within two minutes, with the game's light and surface grids
read whole within 10 s; placed only after seven minutes of the game alone, or after seven minutes held to no backend,
they started at the plateau. Neither `/luminel backend none` and `auto`, F3+T, `/luminel halfres off` and `auto`, nor
F11 twice, which makes the main target anew, set it back; a restart did. Meanwhile the GPU warmed from 47 to 64 °C,
fully used at steady clocks while its power fell from 217 to 186 W, and the driver's throttle reasons named HW
Thermal Slowdown, its fans reporting 0%: the card throttling in hardware, felt most by the pass, which reads more
than it works out. Nothing Luminel keeps grows.

Played on 7a505452, 1.21.1 NeoForge with Sable, on this Mac, the client alone behind the shared lock, vsync off and
`maxFps` 260, at `luminel:window 1700 982`, 3400 by 1964 pixels, half the resolution on: a closed hall of white
concrete, 17 by 17 and 5 high, at midnight; along its floor three runs of light blocks of level 12, 12, 13 and 12
long, red, cyan and orange, each block's light a segment a block long a 32nd over it, facing up, reach 6, standing in;
a pool and a wall of white stained glass in reach, so the second pass ran; 37 glow quads drawn after the lights
(`luminel:glow ... quads=37`); every light given again unchanged each client tick through its handle (a scratch
command not kept). Seen from 4 blocks up by the south wall. The status read once a minute: the frames a second
untimed, the pass from the 6 s of timed frames after.

The pass held at 9.94 to 10.03 ms from the first minute to the fifteenth, but for 11.20, 11.31, 10.43 and 10.16 at the
fourth to seventh while the frames a second fell to 72, and came back; the second pass 0.99 to 1.07, the frames a second
80 to 81. The first reading, 20 s in, read 8.29 and 0.83, as on a fresh client after (8.33, then 9.99 and 10.02): its
timed frames reach back before the scene was whole. Throughout: 37 lights for 37 blocks standing in, the light without
them worked out once, 65 volumes made and 37 held, 10 of 10 round the camera masked. Then each 20 s and read, and back:
the lights no longer given again, 9.96 (9.98 back); the second pass off, the pass 10.01 at 87 frames a second; shadows
off, 8.85 and 0.89 (9.79 back, 37 volumes made again); the surface grid, particles, the hand and the glow off, 9.97 to
10.03; the sky path held to the stand-in shader, 10.00; half the resolution off, 23.71 at 32 frames a second; F3+T,
9.93; the backend held to none, 724 frames a second, and back, 9.81 to 9.86 over four minutes. On another fresh client,
the lights placed and the status read every 15 s from then: 9.98 at 15 s and 9.82 to 9.94 to 165 s. No build-up shows on
this Mac, from the first seconds or over half an hour.

Not measured: the GPU's time anywhere but this Mac's; the scene with Create and the player's hundred mods; and a
consumer's group given its whole list by `LightGroup.set`, under a lease, rather than each light by its handle,
which takes the same path in the registry light by light.

## A strip standing in, back from a jump, on 1.21.1, 24 Nov 2026

`stand-in-jump` still failed now and then on 1.21.1 NeoForge on its first tick or two back (5 of 10 plays that
morning), the strip drawn whole over its blocks' warm light. A build not kept traced each frame for 600 frames after a
jump: the strip's fade and share, the stand-ins' clusters and whether the second texture held their sections, both
grids' bytes at the end, beside and the run's ends against the level's own light there, whether the game had compiled
those sections, and the chunks, light and reads round the pad.

At origin/main, six plays, one failed, back from the jump away: the pad's chunk's light came in frame 3435, 12 frames
after the chunks round it; its cluster came back in range in that frame with the light it kept, but its blocks were
counted taken over only once the second texture held all five of its sections again, and three of them, in the chunks
round the pad, waited to be read again, as the light arriving there had them, a few a frame. The game drew the pad
from frame 3436 (1.21.1 compiles a section near the player once its own chunk's light is on, without its
neighbours'), so frames 3436 to 3438 drew it at a share of none, and the tick read there read the end 166 146 146 and
beside 200 168 163 against 155 and 170 settled. Of the 12 returns, 4 drew a frame or more so: two away (3 frames and
1) and two up (1 each, the window's sections cleared as it moved back, the pad's chunks never gone). The first grid
held the level's light at every spot in every frame drawn: no chunk's light came unseen. In 5 of the 6 returns away
the cluster, stale, was worked out again in the frame it came back while chunks round it lacked their light (1,662,
1,127, 1,617, 1,267 and 962 blocks dimmer against 1,732), shown until it was worked out again a frame or three later,
and once a section of such a chunk was read with its light in between and went to the second texture unlowered.

Two changes followed. A cluster back in range is taken over as far as it was from the frame it is back: where the
second texture holds its sections its blocks are taken over, and where it does not yet, both textures hold the same
bytes and nothing is taken out, as at a share of none, so waiting gained nothing. And a cluster worked out again while
a chunk its light reaches lacks its light keeps the light it showed there, so that chunk's light, read later, is
lowered from that frame. A first change, which mirrored a section waiting to be read again as the first texture held
it, mended the jump away (8 of 8 returns away traced took over by the frame the pad was first drawn) but not the jump
up: in a client's first play, reading slowly, the window's six sections round the pad took seven frames to read back,
the pad drawn at a share of none throughout (166 145 145 at the end), and it failed. It was not kept.

Traced with both changes, six plays: all 12 returns drew the pad at a full share from its first frame, every work
lacking chunks kept all 1,732 blocks, and no section went to the second texture lit and unlowered. Untraced, the check
whole (the walk in too):

| Code | Ten plays, one client | Five, each in a fresh client | Red over the most of alone and settled |
|---|---|---|---|
| both changes | 10 held | 5 held | 2 at the end, 1 beside |
| origin/main | 10 held | 5 held | 2 at the end, 1 beside |

Read every frame drawn back from each jump instead (Blockpilot 1.4.2's `flicker`, in a scratch check), five plays
each, no frame at origin/main nor with both changes rose more than 3 luma over settled at the end or beside, about 2,050
frames over 10 returns each, the pad settled from its first frame drawn. So this afternoon origin/main did not flash
untraced: the trace logged each read inside the first grid's read budget, slowing its reads, which opened the race, as
a client's first play or a busy machine does; both of the day's failures without the changes were traced first plays.
The unit test holds what the game showed traced: with the first grid reading a section a frame, a cluster back in range
read 0 for six frames before the change and 1 throughout after.

The suites with both changes: on 1.21.1 NeoForge with Sable 198 held and 6 skipped, `stand-in-jump` and `quiet` among
them, and `particles` failed by its dust (+16 against 20, from behind +20); played alone three times it held twice and
failed once (+28 and +25, +27 and +22, +29 and +19), as a suite of the morning read it at +23 and +20: it reads no light
standing in and sits on its bar there. On 1.21.11 NeoForge every check held (196, 8 skipped).

## Depth bins, 24 Nov 2026

A pixel now tries only the lights both its tile and its depth's bin hold (docs/plan.md 5, "Depth bins"). Played
against origin/main (3e9996e9) in a worktree of its own, each round a client of its own, three rounds A B, B A, A B on
1.21.11 and 1.21.1 NeoForge, this Mac's OpenGL, vsync off and `maxFps` 260, each client alone behind the shared lock:
the cost scan's 64 and 256 points (`luminel:grid N 4 8` on a white pad at midnight under open sky) from 20 up and from
the eye looking north, and the half-hour scene's hall (37 strips a block long a 32nd over light blocks of level 12,
reach 6, standing in, a pool and a glass wall in reach, from 4 up by the south wall), at the dev window (1708 by 960)
and at 3400 by 1964, half the resolution on; 10 s untimed, then 15 s of timed frames. The bins' build read each scene
with the bins (`luminel:zbins on`) and with every bin holding every light (`off`), which tries every light the tile
lists, as before. The pass, ms, the rounds' mean, and against origin/main in the same round (the rounds' range):

1.21.11 NeoForge (the bins' build's first round at the large window was cut short by input to the Mac; two there):

| Scene | origin/main | bins held whole | bins | bins against origin/main | against held whole |
|---|---|---|---|---|---|
| 1708 by 960, 64 points | 2.83 | 2.84 | 2.85 | 1.01 (0.95 to 1.06) | 1.00 |
| 1708 by 960, 256 points | 4.37 | 4.54 | 4.52 | 1.03 (1.03 to 1.04) | 1.00 |
| 1708 by 960, 64 points, eye | 2.27 | 2.42 | 2.15 | 0.96 (0.84 to 1.02) | 0.89 |
| 1708 by 960, 256 points, eye | 2.94 | 3.03 | 2.39 | 0.82 (0.70 to 0.89) | 0.79 |
| 1708 by 960, 37 strips standing in | 7.34 | 7.13 | 6.87 | 0.94 (0.93 to 0.95) | 0.96 |
| 3400 by 1964, 64 points | 5.07 | 5.08 | 5.05 | 1.00 (0.98 to 1.02) | 0.99 |
| 3400 by 1964, 256 points | 7.20 | 7.00 | 6.93 | 0.97 (0.91 to 1.00) | 0.99 |
| 3400 by 1964, 64 points, eye | 4.00 | 3.70 | 3.67 | 0.92 (0.84 to 1.01) | 0.95 |
| 3400 by 1964, 256 points, eye | 4.64 | 4.23 | 3.88 | 0.93 (0.89 to 0.96) | 0.92 |
| 3400 by 1964, 37 strips standing in | 10.27 | 9.86 | 9.75 | 0.97 (0.95 to 0.99) | 0.99 |

1.21.1 NeoForge:

| Scene | origin/main | bins held whole | bins | bins against origin/main | against held whole |
|---|---|---|---|---|---|
| 1708 by 960, 64 points | 2.83 | 2.87 | 2.85 | 1.01 (0.95 to 1.04) | 0.99 |
| 1708 by 960, 256 points | 4.47 | 4.68 | 4.69 | 1.05 (0.99 to 1.10) | 1.00 |
| 1708 by 960, 64 points, eye | 2.26 | 2.29 | 2.01 | 0.90 (0.76 to 0.98) | 0.88 |
| 1708 by 960, 256 points, eye | 2.98 | 2.95 | 2.36 | 0.81 (0.64 to 0.90) | 0.81 |
| 1708 by 960, 37 strips standing in | 7.33 | 7.11 | 6.83 | 0.93 (0.92 to 0.94) | 0.96 |
| 3400 by 1964, 64 points | 5.25 | 4.82 | 4.81 | 0.93 (0.78 to 1.00) | 1.00 |
| 3400 by 1964, 256 points | 7.39 | 6.82 | 6.77 | 0.93 (0.78 to 1.00) | 0.99 |
| 3400 by 1964, 64 points, eye | 3.95 | 3.63 | 3.37 | 0.88 (0.70 to 0.97) | 0.93 |
| 3400 by 1964, 256 points, eye | 4.61 | 4.34 | 3.75 | 0.83 (0.68 to 0.93) | 0.87 |
| 3400 by 1964, 37 strips standing in | 10.22 | 9.86 | 9.63 | 0.94 (0.90 to 0.96) | 0.98 |

From 20 up the bins leave out nothing, as the pad lies at one depth beneath the camera, and the pass costs what it did
within 5%; from the eye, where the lights lie at every depth, they take a fifth off at 256 points at the dev window
(310 to 379 frames a second on 1.21.11, 296 to 375 on 1.21.1) and 7 to 17% at the large one; in the hall 3 to 7%.
origin/main's rounds ranged widely at the large window (4.81 to 6.08 ms at 64 points on 1.21.1), so its means there
read high; the bins' build held each scene within 3% round to round.

The first form, the tile's and bin's eight words gathered into a set and each next light found by looking through it
again, read worse than origin/main on 1.21.11 in the same scan: 1.20 times its pass from 20 up at the dev window with
the bins held whole and 1.19 with them, 1.05 at the large window, 1.09 in the hall, and from the eye among 256 points
0.96: looking through the set again for each light cost more than the tiles' lists did. Walked a word at a time, as
landed, the bins held whole read within 7% of origin/main at the dev window (1.00, 1.04, 1.07, 1.04 and 0.97 by scene)
and 0.98 to 1.02 at the large one.

The processor: choosing the lights took what it did (0.01 to 0.12 ms); `draw` read within its noise, 0.57 against 0.62
ms at 256 points from 20 up on 1.21.11 and 0.26 against 0.27 on 1.21.1, but in the hall at the large window on 1.21.11
1.9 against 3.6 ms in this scan and 2.2 against 3.5 in the first form's, at the same 81 to 82 frames a second, the
driver keeping the CPU waiting on a frame bound by the GPU. In a unit-test loop of 20,000 frames (not kept), writing
the lights' block for 256 points took 0.040 ms against 0.024 before (the bins put each light in), the frame's block
0.0001, and the tiles' texture 0.031 against 0.014 for the lists before (every tile's eight words, written whole).

Picture. The frames of 64 points from 20 up, of 256 seen from 4 up looking along the pad, and of 64 points with slabs,
a lectern, red panes and a run whose colour runs in the dark box (the plain shader), read whole at the frame's own
pixels from each build's client, three frames at full and three at half the resolution, at the dev window and at
3400 by 1964, the game held still by `tick freeze` so the clouds stood: none of 1,639,680 pixels apart at the dev
window nor of 6,811,152 (6,762,600 on 1.21.1) at the large one, origin/main against the bins and against the bins held
whole, on 1.21.11 and 1.21.1, every pixel still. Seen from the eye with the sky in view, the first frames read up to 21
apart in the sky alone, the clouds stopped at another place in each client's world; the views were turned down. Scenes
lit by light blocks cannot be held to the bit across clients, as their game light flickers each tick under `tick
freeze` too, so the wall's run standing in over four light blocks and the hall were shot in bursts within the bins'
build, the bins held whole and on in turn in one script: of each pair of shots in the same tick, the flicker matching,
none of 655,872 pixels apart (two such pairs on 1.21.1, both of the hall, and five on 1.21.11, of the wall and the
hall), where shots a tick apart read some 20,000 to 630,000 apart by up to 5, the bins held whole against themselves as
against the bins. `z-bins` holds the bins to every light the tile lists in every run.

Which form. Drobot's own form sorts the lights by depth, so a bin is a range of them and a pixel reads only the one or
two words of its tile that range covers; it changes the order the lights add in, which moved 1.6% of the pad's pixels
by a level when the sky path tried an order of its own. Its saving is in the tile's words a pixel reads, so a build not
kept read every tile word twice, its second read from rows of zeros the texture held below the tiles: on 1.21.11, two
rounds against the bins' build, 1.00, 1.02, 0.99, 1.03 and 1.01 of its pass at the dev window by scene, and 0.98 to 1.03
in the second round at the large one (its first read 1.06 to 1.30 at the large window, the scratch build's first round
on the machine after its compile, its dev readings in the same round 0.98 to 1.03). A pixel's reads of its tile cost at
most a few hundredths of the pass, so sorting would save less than that and is not built.

Not measured: the GPU's time anywhere but this Mac's; the walk under Veil, which the first form passed (`quiet` with
`--mods sable` on 1.21.1), and the full suites, 26.3 and a Fabric node on the walk as landed, which another project's
turn on the machine left unplayed; scenes of more lights crowding a tile than 256 points give, where the eight words
are read most.

## The volumes and the mask on workers, 25 Nov 2026

On 908a64bf (cpu-workers) against d4bf54f2 (origin/main's 32c41f24 with `luminel:work` and `luminel:pose sway`),
1.21.11 NeoForge on this Mac's OpenGL, ten cores and so two workers, vsync off, each client alone behind the shared
lock. A fresh flat world at midnight, the player at the origin, `luminel:work` reading every frame. Strips: a closed
hall 35 blocks square, 256 light blocks of level 12 in 16 rows, a strip a block long of reach 6 a 32nd over each,
standing in, with shadows, the camera jumping into it from 150 blocks off. Pillars: a closed hall with 49 stone pillars
4 blocks apart and 64 points of reach 12 between them, the camera jumping in likewise. Moving: those 64 swaying 2 blocks
to and fro over 40 ticks, a step a tick, for 10 s (`luminel:pose sway 2 40`), then resting. Blink: a light of reach 12
among the pillars taken away and placed again at the same place every tick for 100 ticks. The render thread's time on
the volumes and on the mask, summed from the jump until settled, and the most a frame:

| Scene | before | after |
|---|---|---|
| Strips: frames until no volume is at work | 46 (13 ticks) | 8 (2 ticks) |
| Strips: until every plane of the mask is marked | 57 (16 ticks) | 38 (12 ticks) |
| Strips: volumes, ms in all (most a frame) | 49.5 (1.52) | 14.3 (5.26, the client's first) |
| Strips: mask | 8.6 (0.87) | 3.2 (1.65) |
| Pillars: frames until no volume is at work | 36 (6 ticks) | 3 (0 ticks) |
| Pillars: until every plane is marked | 74 (13 ticks) | 60 (10 ticks) |
| Pillars: volumes | 39.2 (1.05) | 3.9 (0.63) |
| Pillars: mask | 5.4 (1.11) | 0.8 (0.11) |
| Moving: volumes a frame, mean (most) | 1.02 (1.11) | 0.04 (0.32) |
| Moving: volumes at work, of 64, mean | 55.2 | 17.9 |
| Moving: volumes made in 10 s | 1,085 | 9,924 |
| Resting: frames until no volume is at work | 72 (12 ticks) | 5 (0 ticks) |
| Resting: until every plane is marked | 104 (18 ticks) | 55 (11 ticks) |
| Blink: volumes worked out in 100 ticks | 100 | 0 (taken on as copies) |
| Blink: volumes, ms in all | 126.8 | 17.7 |
| Pass on the GPU, strips | 14.09 | 14.07 |
| Pass on the GPU, pillars | 5.54 | 5.64 |

The mask still waits half a second after a volume is worked out before marking its plane (`RESTED_NANOS`), which is
what is left of its settling. The after run's most for the strips is its first frame with shadows, the workers' code
not yet compiled by the JIT; warm, handing 64 volumes of reach 12 over cost the render thread 0.43 to 0.76 ms and
taking them back 0.36 to 0.45 ms, in a unit-test loop not kept, against 50 to 51 ms of marching on the workers. The
frames a second while swaying held (112 before, 109 after).

The stand-ins took 8 to 13 ms a frame for some 20 frames after the jump into the strips, about a third more after
than before though their code is the same. Of that, working the light out without the 256 blocks took 11 ms over 9
frames (the status's `last 11.045 ms over 9 frames`); the rest is the two game-light textures' sections uploaded and
mirrored as the first grid reads them, OpenGL calls in frames bound by the GPU's 14 ms pass, most likely where the
render thread waits on the driver wherever its calls fall, as it reaches them sooner now. So the flood stays on the
render thread, as it reads the level and the light engine as it goes, and is not where the time goes; the uploads are.

Picture. The pillars from two views and a room of red glass, panes, slabs, stairs, a lectern, a door and snow lit by
four points and a strip from two views, three shots each at 1280 by 719, each run in its own fresh world after the
timings: none of 3,681,280 pixels apart between the builds, nor between the workers on and off in one client
(`luminel:workers off`). Shots of the same views in a world built otherwise, without the timings first, read 207
apart by 1 against the first build's, the world's history and not the build telling them apart (most likely the
surface grid's palette, which names nearly equal faces by the one it read first).

Not measured: 1.21.1, Fabric and 26.x timings (their play suites ran instead), a machine of four cores and its one
worker, and Sable's ships' volumes under load.

## Fewer reads in the light pass, 25 and 26 Nov 2026

Two changes that leave the picture as it was (docs/plan.md 5): at half the resolution the pixels the composite cannot
give are shaded whole by a quad of their own, marked in a depth the composite writes (`HALF_FILL`), and the game light's
grids are read a row of three blocks at a time, a texel once for the blocks along x it holds (`luminelGameLightRow`).
Played against origin/main (32c41f24) in a worktree of its own, each round a client of its own, two rounds A B, B A on
1.21.1 and 1.21.11 NeoForge, this Mac's OpenGL, vsync off and `maxFps` 260, each client alone behind the shared lock:
256 points (`luminel:grid 256 4 8` on a white pad at midnight under open sky) from 20 up (the sky path), the half-hour
scene's hall (37 strips standing in over light blocks of level 12, reach 6) and the strip room (16 strips of reach 12
standing in, with shadows, seen from a corner), at the dev window (1708 by 960, shaded at full) and at 3400 by 1964 (at
half); 10 s untimed, then 25 s of timed frames. The branch read each scene with a texel read once for its blocks
(`luminel:texels once`, as landed) and once for each block (`each`). The pass, ms, both rounds:

| Scene | 1.21.1 main | branch | branch, each block's texel | 1.21.11 main | branch | branch, each block's texel |
|---|---|---|---|---|---|---|
| 1708 by 960, 256 points | 4.76, 4.51 | 4.53, 4.45 | 4.49, 4.45 | 4.54, 4.50 | 4.54, 4.50 | 4.50, 4.56 |
| 1708 by 960, hall | 6.76, 6.75 | 6.56, 6.54 | 6.56, 6.56 | 6.91, 6.89 | 6.57, 6.60 | 6.57, 6.60 |
| 1708 by 960, strip room | 5.70, 5.72 | 5.42, 5.42 | 5.43, 5.43 | 5.92, 5.87 | 5.54, 5.58 | 5.52, 5.55 |
| 3400 by 1964, 256 points | 6.67, 6.66 | 5.73, 5.70 | 5.75, 5.72 | 7.00, 6.96 | 5.90, 5.99 | 5.85, 6.10 |
| 3400 by 1964, hall | 9.53, 9.53 | 8.42, 8.41 | 8.43, 8.38 | 9.76, 9.77 | 8.60, 8.63 | 8.62, 8.62 |
| 3400 by 1964, strip room | 8.36, 8.35 | 6.73, 6.75 | 6.74, 6.75 | 8.69, 8.72 | 6.96, 7.00 | 6.99, 6.99 |

At half the resolution the pass costs 0.80 to 0.88 of main's on both nodes, 0.9 to 1.7 ms a frame; at full, where no
composite is drawn, 0.93 to 1.00 by round. A texel read once or once for each block reads alike in every scene (0.98 to
1.01), so the shared fetch itself saves nothing here, as the look of 17 November found. Which change gives what was
played on 1.21.1 against a build of the composite's change alone (506a85cc), rounds C B, B C:

| Scene | composite alone | branch | branch against it |
|---|---|---|---|
| 1708 by 960, 256 points | 4.58, 4.50 | 4.51, 4.45 | 0.98, 0.99 |
| 1708 by 960, hall | 6.79, 6.75 | 6.55, 6.54 | 0.96, 0.97 |
| 1708 by 960, strip room | 5.71, 5.71 | 5.42, 5.43 | 0.95, 0.95 |
| 3400 by 1964, 256 points | 5.62, 5.64 | 5.72, 5.69 | 1.02, 1.01 |
| 3400 by 1964, hall | 8.74, 8.75 | 8.43, 8.38 | 0.96, 0.96 |
| 3400 by 1964, strip room | 7.03, 7.05 | 6.75, 6.72 | 0.96, 0.95 |

The composite's change alone reads as main at full (4.58, 6.79, 5.71 against 4.76 to 4.51, 6.76, 5.70) and takes 0.84 to
0.92 of main's pass at half; the game light read by rows takes 3 to 5% off where lights stand in, at both windows, as
the stand-in shader reads both grids, and from the sky path's points 1% at full but adds 1 to 2% at half (5.70 against
5.63). The processor's `draw` and the choice read within their noise.

Picture. The frames of 64 points from 20 up, of 256 seen from 4 up looking along the pad and of 64 points with slabs, a
lectern, red panes and a run whose colour runs in the dark box, read whole at the frame's own pixels from each build's
client, three frames at full and three at half the resolution, at the dev window and at 3400 by 1964, the game held
still by `tick freeze`: none of 1,639,680 pixels apart at the dev window nor of 6,776,472 at the large one, main against
the branch, on 1.21.1 and 1.21.11, every pixel still. The wall's run standing in over four light blocks and the hall
flicker with their blocks' game light and the hall's water moves, so across clients only the few pixels still in all six
frames compare, which read up to 2 apart by the flicker. Within the branch, shots taken in turn with every block's texel
read and with the shared texels, in one script: on 1.21.11 three pairs of the 44 shared a tick, the wall at full and at
half and the hall at half, and none of their 655,872 pixels is apart; on 1.21.1 no pair shared a tick. `texels` holds
the shared texels to every block's at both resolutions, under the moon and in the dark box, standing in and not, without
light blocks: none of 655,872 pixels apart, every pixel still, on 1.21.11 and on 1.21.1 with Sable.

Not measured: the GPU's time anywhere but this Mac's, where a texel's fetch costs nothing a shared one saves; the
composite's change on a driver whose depth test does not run before the shader, where the fill's quad would run on every
pixel; 26.x's timing (26.3 played its smoke checks, texels and z-bins at half the resolution, the marks drawn through
the GPU API's depth state); the pixel proof of the second grid with light blocks under it on 1.21.1, whose shots never
shared a tick.

## A floor of loose strips standing in, 25 Nov 2026

The worst everyday scene a consumer showed: 256 single strips, each a light of its own a block long lying a 32nd over a
light block of level 12, two blocks apart in a 16 by 16 grid on white concrete, standing in, in 16 colours, at midnight
on a superflat world, seen straight down from 16 up (docs/plan.md 5, "A light's clear box holds the places off the
faces round it"). Built with Luminel's own commands (`luminel:light add <name> <a> <b> reach=6 facing=0,1,0
standin=on`). At the dev window (1708 by 960) a floor pixel had 24.8 lights in reach and tried 46.8 on average at
reach 6 (a scratch shader writing both counts), and the second shading loop ran at none of them.

Profile. Scratch include files, each with one part of the light shader left out, copied over the dev client's
resources and loaded again in turn (`luminel:packs reload`), so no switch read as the shader runs could hide what they
compare: each reading 32 s untimed, the status, 22 s of timed frames, the status again; a base reading between every
two, on 1.21.11 NeoForge at the dev window, the pass's ms by its timer against the base readings either side of it:

| Left out, origin/main (32c41f24) | pass | base | saved |
|---|---|---|---|
| every light's shadows, its entry unread | 9.39 | 14.46, 14.76 | 36% |
| the reach of the lights standing in | 9.50 | 14.76, 13.72 | 33% |
| every light shaded as not standing in | 7.83 | 13.73, 13.65 | 43% |
| the surface's own colour | 11.78 | 13.66, 13.67 | 14% |
| the colour of a light standing in | 11.80 | 13.65, 13.68 | 14% |
| the game's light read from both grids | 11.93 | 13.60, 13.73 | 13% |
| the shading, the falloff alone kept | 12.20 | 13.70, 13.65 | 11% |
| the stretch's closed form, a point's cosine kept | 12.81 | 13.67, 13.60 | 6% |
| the provenance's exp2 | 13.32 | 13.68, 13.70 | 3% |
| the second loop, which never ran | 13.59 | 13.72, 13.66 | 1% |
| every light but the first in reach | 2.44 | | fixed cost |
| every light walked, its nearest point alone | 3.04 | | the walk |

So the fixed cost of a pixel is a sixth of the pass and the walk through its lights a twentieth; the rest is each
light's own work. Shadows were the most of it, though the floor casts none: a surface's place for the volumes lies
half a block less a 64th off its face, between the middle of its own block and the middle of the air before it,
outside every light's clear box, so each light read its entry and its volume at every pixel; the mask spares only the
32 lights reaching round the camera, and none does from 16 up. A scratch shader painting the pixels outside the first
light's box showed nearly the whole floor so on origin/main, and only slivers at the edges of a few reaches with the
boxes reaching into the floor.

The branch as first built: the clear box reaching into the solid layers beside it, the stand-in sums reading a light's
volume from one call, and a light's entry looked up for its hue or ship entry only where the frame holds one. Profiled
alike, its own include files left out in turn:

| Left out, the branch | floor, reach 6 | saved | floor, reach 12 | saved |
|---|---|---|---|---|
| none | 11.24 to 11.33 | | 25.61 to 25.73 | |
| none, the boxes held to their clear cells (`luminel:clearbox off`) | 12.89 | -14% | 30.32 | -18% |
| every light's shadows | 9.62 | 15% | 21.55 | 16% |
| the reach of the lights standing in | 9.92 | 12% | 22.20 | 14% |
| every light shaded as not standing in | 6.62 | 42% | 14.46 | 44% |
| the surface's own colour | 10.25 | 9% | 23.74 | 8% |
| every light but the first in reach | 2.37 | | 2.40 | |

Within one client before the last two changes, the boxes reaching into the floor read 11.69 to 11.77 against 13.66 and
13.67 held to their clear cells; the volume's read left out with the entry still read, 11.89, as much as the boxes
reaching in, so what was left of the shadows then was the entry's rows and the box test; leaving the hue's look-up out
0.96 of the pass and the volume read from one call 0.95 (11.22 and 11.07); working a light's stand-in colour out only
where it gives the pixel something 0.98 to 0.99 at reach 6 and 12 and 1.00 in the hall (not landed). The volume read
from one call was taken back: on 1.21.1, in one client of the branch rebased onto origin/main's 37ca7b8e, the floor at
reach 6 read 12.59 to 12.79 ms with it and 12.07 with the two calls back, the rest of the branch kept, and 11.95 and
12.06 with origin/main's include files (the boxes reaching in); the strip room 5.86 to 5.92 with it, 5.85 without and
5.82 and 5.88 with origin/main's. So the body the trees share gains on one and loses on the other, and is left as it
was; there the hue's and ship entry's look-ups held back read 0.99 of the floor's pass (12.83 ms looking them up).

Timings of the branch as first built, the volume read from one call among it. origin/main (32c41f24, a worktree of its
own) against the branch, each round a client of its own, in the order
origin/main, branch, branch, origin/main, on 1.21.11 NeoForge, this Mac's OpenGL, vsync off and `maxFps` 260, each
client alone behind the shared lock: the floor at reach 6 and 12; the same floor laid as 16 runs of 15 strips, 16
segments over their light blocks, at reach 6; the strip room (the strip-room check's 16 strips of reach 12 over light
blocks along a closed room's walls, standing in, from a corner inside); 256 points of `luminel:grid 256 4 8` on a white
pad from 20 up (the sky path, none standing in); and the hall of the z-bins scan (37 strips standing in over light
blocks of level 12, reach 6, a pool and a glass wall in reach, from 4 up), at the dev window (1708 by 960) and at 3400
by 1964, where half the resolution is drawn; each placed afresh, 10 s and 32 s untimed, then 22 s of timed frames. The
pass, ms, and the branch against origin/main beside it in the same pair of rounds:

| 1.21.11 NeoForge | origin/main | branch | branch against origin/main | frames a second |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 13.75, 13.75 | 11.44, 11.32 | 0.83 (0.83, 0.82) | 73 to 89 |
| 1708 by 960, floor, reach 12 | 31.77, 31.94 | 25.69, 25.62 | 0.81 (0.81, 0.80) | 32 to 39 |
| 1708 by 960, rows, reach 6 | 3.08, 3.11 | 2.59, 2.56 | 0.83 (0.84, 0.82) | 313 to 375 |
| 1708 by 960, strip room | 6.04, 5.94 | 5.57, 5.49 | 0.92 (0.92, 0.93) | 162 to 174 |
| 1708 by 960, 256 points from 20 up | 5.26, 4.51 | 3.89, 3.85 | 0.79 (0.74, 0.85) | 202 to 251 |
| 1708 by 960, hall | 7.29, 7.21 | 6.42, 6.45 | 0.89 (0.88, 0.90) | 127 to 143 |
| 3400 by 1964, floor, reach 6 | 16.35, 16.35 | 15.18, 15.15 | 0.93 (0.93, 0.93) | 58 to 62 |
| 3400 by 1964, floor, reach 12 | 34.89, 34.87 | 31.13, 31.15 | 0.89 (0.89, 0.89) | 28 to 31 |
| 3400 by 1964, rows, reach 6 | 4.97, 5.00 | 4.70, 4.66 | 0.94 (0.95, 0.93) | 174 to 184 |
| 3400 by 1964, strip room | 8.77, 8.79 | 8.93, 8.88 | 1.01 (1.02, 1.01) | 103 to 101 |
| 3400 by 1964, 256 points from 20 up | 7.06, 6.95 | 6.28, 6.34 | 0.90 (0.89, 0.91) | 127 to 140 |
| 3400 by 1964, hall | 9.88, 9.89 | 9.82, 9.80 | 0.99 (0.99, 0.99) | 86 to 87 |

1.21.1 NeoForge, the same way (its rounds at 04:51 to 05:51, the machine otherwise idle):

| 1.21.1 NeoForge | origin/main | branch | branch against origin/main | frames a second |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 13.55, 13.52 | 12.74, 12.75 | 0.94 (0.94, 0.94) | 72 to 77 |
| 1708 by 960, floor, reach 12 | 32.41, 32.60 | 29.05, 29.10 | 0.89 (0.90, 0.89) | 30 to 34 |
| 1708 by 960, rows, reach 6 | 2.94, 2.93 | 2.77, 2.77 | 0.94 (0.94, 0.94) | 322 to 342 |
| 1708 by 960, strip room | 5.76, 5.74 | 5.85, 5.86 | 1.02 (1.02, 1.02) | 164 to 162 |
| 1708 by 960, 256 points from 20 up | 5.16, 4.50 | 3.80, 3.84 | 0.79 (0.74, 0.85) | 199 to 248 |
| 1708 by 960, hall | 7.13, 7.01 | 6.99, 6.97 | 0.99 (0.98, 0.99) | 125 to 127 |
| 3400 by 1964, floor, reach 6 | 16.68, 16.50 | 15.28, 15.21 | 0.92 (0.92, 0.92) | 57 to 61 |
| 3400 by 1964, floor, reach 12 | 36.04, 36.09 | 32.07, 32.24 | 0.89 (0.89, 0.89) | 27 to 30 |
| 3400 by 1964, rows, reach 6 | 4.67, 4.66 | 4.37, 4.39 | 0.94 (0.94, 0.94) | 180 to 190 |
| 3400 by 1964, strip room | 8.48, 8.45 | 8.46, 8.49 | 1.00 (1.00, 1.00) | 103 to 104 |
| 3400 by 1964, 256 points from 20 up | 6.71, 6.66 | 6.01, 6.05 | 0.90 (0.90, 0.91) | 131 to 144 |
| 3400 by 1964, hall | 9.65, 9.63 | 9.53, 9.54 | 0.99 (0.99, 0.99) | 83 to 84 |

On 1.21.11 the floor and the rows take a sixth to a fifth off at the dev window and a twelfth to a tenth at the large
one, where a quarter of the pixels is shaded and the rest put together from them; the points a fifth and a tenth,
their places off the pad within every box; the hall a tenth at the dev window. On 1.21.1, whose shader reads ships'
shadows too, the floor takes a sixteenth off at reach 6 and a ninth at reach 12 at the dev window, a twelfth and a ninth
at the large one, the points as much as on 1.21.11 and the hall a hundredth. The strip room's lights all reach round
the camera and the mask holds them, so its boxes change nothing; it read 1.01 to 1.02 of origin/main at the large
window on 1.21.11 and at the dev window on 1.21.1, the one scene dearer.

Picture. Within one client of the branch, origin/main's include files loaded (and the boxes held to their clear cells,
`luminel:clearbox off`) against the branch's (the boxes reaching in), each loaded again in turn by `luminel:packs
reload`, three frames each twice over, in scenes holding no light block, whose light holds still from tick to tick: the
floor at reach 6 and 12 with its strips standing in over no block, the strip room likewise and the 256 points, on
1.21.11 NeoForge at the dev window, at full and half the resolution, the frame read at 1280 by 719: none of the pixels
holding still in all twelve frames apart (all of them on the floor, 99.7% in the room, 99.98% among the points). The
`clear-box` check holds the boxes held and reaching to the frame's own pixels (1196 by 864, no pixel apart, the lights
moving 83% of them, 8 of 8 boxes reaching into the pad and the wall) and `z-bins` the bins as before. Scenes lit by
light blocks were shot in bursts too, the boxes held and reaching in turn, but at this frame rate few pairs of shots
shared a tick, so they show nothing either way.

Played on the branch, 1.21.11 NeoForge: the smoke checks, `z-bins`, `room`, `walls`, `mounted`, `clear-box`, every
`glass-` check, `partial-blocks`, `colours`, `owners-room`, every `stand-in` check, `dim-room`, `own-glow`, `hall`,
`gradient-stands-in`, `wall-gradient`, `sky-path`, `strip-room` and `quiet`: every one held (114 readings). `clear-box`
fails on a build whose status counts no box reaching into solid blocks, as origin/main's; the unit test holding a
floor's and a ceiling's faces within a light's box fails on origin/main (its box read 0.496 to 5.504 for faces read at
0.484 and 5.516).

The branch as it lands, rebased onto origin/main's 0b7767ff (the volumes on workers, and the composite's fill and the
game light's rows of fewer reads), its shader differing from origin/main's only in the hue's and ship entry's
look-ups held back: the floor against origin/main, the rounds in the order origin/main, branch, branch, origin/main,
the pass, ms:

| The floor | 1.21.11 origin/main | branch | against | 1.21.1 origin/main | branch | against |
|---|---|---|---|---|---|---|
| 1708 by 960, reach 6 | 12.91, 13.05 | 11.48, 11.40 | 0.88 | 13.42, 13.39 | 11.76, 11.71 | 0.88 |
| 1708 by 960, reach 12 | 31.02, 31.11 | 26.55, 26.59 | 0.86 | 32.53, 32.48 | 27.61, 27.58 | 0.85 |
| 3400 by 1964, reach 6 | 14.74, 14.73 | 12.73, 12.68 | 0.86 | 14.70, 14.74 | 13.08, 13.08 | 0.89 |
| 3400 by 1964, reach 12 | 33.41, 33.32 | 28.07, 28.05 | 0.84 | 34.25, 34.32 | 29.21, 29.41 | 0.85 |

Its picture against origin/main's, in one client of the branch on 1.21.11, origin/main's include files loaded with the
boxes held to their clear cells and the branch's with them reaching in, each frame read in halves narrower than the
screenshot so none is scaled: the floor at reach 6 and 12 standing in over no block, the strip room likewise and the
256 points, at full and half the resolution, none of 1708 by 960 pixels apart (all of them holding still on the floor,
99.7% in the room, 99.99% among the points); the same before that rebase on 1.21.11 and 1.21.1. `clear-box` and
`walls` held on it; before it, 1.21.1's suite as 1.21.11's (113 readings, the mirrored stairs skipped as that version
places them) and its run under Sable: the smoke checks, `ship-light`, `ship-cabin`, `ship-roof`, `walls`,
`clear-box`, `partial-blocks`, `glass-tint`, `stand-in`, `hall` and `quiet` (43, Veil reading the shaders without a
word).

Not measured: the GPU's time anywhere but this Mac's; 26.x and Fabric, timed or played; the scenes but the floor
after the last rebase; the frames of scenes lit by light blocks to the bit, whose flicker no two clients share; which
change costs the strip room 1 to 2% (1.01 to 1.02 at the large window on 1.21.11 and the dev window on 1.21.1 in the
first rounds; in one client of 1.21.1 origin/main's include files read 5.82 and 5.88 ms against the branch's 5.86 to
5.92, the clear boxes not in play there); the floor's picture at reach 12 with the dim far lights left out, which was
not built.

## The second pass at half the resolution, 26 Nov 2026

The pass over translucent geometry shades at half the resolution wherever the first does, up to 26.1 (docs/plan.md 5).
This Mac's OpenGL, vsync off and `maxFps` 260, each client alone behind the shared lock, a fresh flat world at midnight.
Scenes: a wall of white stained glass 17 by 9 filling the view with 16 points of reach 8 before it (glass), a pool 21 by
21 one deep seen from 5 up with 16 points over it (pool), the same pool under one point (one light), and the 16 points
over the bare pad (none); 10 s untimed, then 25 s timed.

Played against origin/main (2e04038c) in a worktree of its own, each round a client of its own, two rounds A B, B A on
1.21.11 and 1.21.1 NeoForge, at the dev window (1708 by 960, both passes at full) and at 3400 by 1964 (both at half).
The second pass (`translucents` in the status), ms, both rounds:

| Scene | 1.21.11 main | branch | 1.21.1 main | branch |
|---|---|---|---|---|
| 1708 by 960, glass | 0.87, 0.87 | 0.88, 0.88 | 0.91, 0.91 | 0.91, 0.92 |
| 1708 by 960, pool | 0.67, 0.68 | 0.67, 0.67 | 0.70, 0.70 | 0.70, 0.70 |
| 1708 by 960, one light | 0.21, 0.20 | 0.20, 0.21 | 0.20, 0.20 | 0.21, 0.21 |
| 1708 by 960, none | 0.09, 0.09 | 0.09, 0.09 | not drawn | not drawn |
| 3400 by 1964, glass | 3.63, 3.21 | 1.80, 1.80 | 3.42, 3.32 | 1.86, 1.86 |
| 3400 by 1964, pool | 2.85, 2.44 | 1.68, 1.67 | 2.81, 2.52 | 1.72, 1.72 |
| 3400 by 1964, one light | 0.69, 0.57 | 0.85, 0.85 | 0.68, 0.57 | 0.85, 0.85 |
| 3400 by 1964, none | 0.23, 0.22 | 0.42, 0.43 | not drawn | not drawn |

Main's first round at 3400 by 1964 read dearer throughout, its first pass too (3.01 against 2.62 ms on 1.21.11), the
machine busier then; against its second round the second pass at half takes 0.56 of main's over the glass and 0.68 over
the pool on 1.21.11, 0.56 and 0.68 on 1.21.1. Where little is lit it is dearer: under one light by 0.16 to 0.28 ms on
both, and on 1.21.11, which draws the pass in every lit frame, by 0.19 to 0.21 in a frame without translucents, the
second quad reading every pixel's depth twice as the whole pass does and the kept pixels' quarter besides. 1.21.1 draws
no second pass there, no translucent terrain lying within a light's reach. At the dev window the two read alike.

Within one client of the branch at 3400 by 1964, its second pass at half against held at full
(`luminel:translucenthalf`), as the form was chosen, ms:

| Form | glass | pool | one light | none |
|---|---|---|---|---|
| at full | 3.23 to 3.27 | 2.44 to 2.48 | 0.57 to 0.61 | 0.21 to 0.22 |
| kept, put together, filled apart against marks (first build) | 1.75 | 1.60 | 0.93 | 0.48 |
| filled by the composite, a pixel no light reaches let go by its tile | 1.89 | 1.80 | 0.76 | 0.42 |
| the same, filled apart against marks | 1.90 | 1.82 | 0.80 | 0.45 |
| filled by the composite, let go where no kept pixel was lit (landed) | 1.80 | 1.67 | 0.85 | 0.42 |

The first build's whole pass read 0.32 in the scene without translucents against main's 0.21: its translucent test,
written as one expression, was worked out whole at every pixel; written as main's, two tests apart, it reads 0.21 to
0.22 again.

Picture, shot on the first build, whose pixels the landed form keeps (`translucent-half` reads alike on both). Six
scenes shot 1:1 with the first pass held at half and the second at full and at half, the game's ticks frozen and water
given one plain frame by a resource pack, three frames each (`stills.mjs`, scratch): glass set in a white wall with
glass and red panes before it and a pool (window), the wall of glass (glass), the pool (pool), a wall of glass at a
graze before a concrete wall (graze), a pond 30 blocks off (far), ice, slime and honey behind glass panes (ice). Of the
pixels the second pass lights, apart by more than 4 of 255 and by more than 16, at most a channel, 1.21.11 NeoForge and 1.21.1 NeoForge with Sable 2.0.6:

| Scene | dev window | 3400 by 1964 |
|---|---|---|
| window | 0.045%, 0.0011%, 25 | 0.025%, 0, 11 |
| glass | 0, 0, 1 | 0, 0, 1 |
| pool | 0, 0, 2 | 0, 0, 1 |
| graze | 0.013%, 0, 15 | 0.001%, 0, 5 |
| far | 0.313%, 0, 7 (91 of 1.8% lit) | 0, 0, 4 |
| ice | 0.076%, 0.0048%, 23 | 0.039%, 0.0030%, 25 |

Those beyond 16 are dots along the ice block's edge behind a pane; none of the scenes could be told apart by eye at 1:1.
On 1.21.1 NeoForge, the landed form, alike: the window 0.046% and 0.026%, the ice 0.165% and 0.084% of a smaller lit
share (5.4%), the far pool 0.341% at the dev window, by 7 at most, the others none. Edges in motion, the camera stepping
1.5 degrees at a time round the window and the pool at 3400 by 1964, 40 shots (`motion.mjs`): 3.470% of pixel-frames off
the line through their neighbours in time by more than 32 against 3.469% with the second pass at full (both passes at
full 3.455%), and 0.434% against 0.434% round the pool.

`translucent-half` read 76 pixels apart (0.040% of those the pass lights, by 25 at most) on 1.21.11 and 84 (0.045%) on
1.21.1 with Sable, the same in every form above; with a kept pixel no light reached counted wherever it lies on the
plane, 0.658%, and with pixels nothing was drawn at put together too, 0.576%, on the rebased branch as on the first
build.

Played at half the resolution (`--half-res on`), the translucent checks (`translucent-half`, `glass`, `water`,
`pushed-glass`, `overlay`, `overlay-flush`) and `quiet`: all held on 1.21.11 NeoForge, on 1.21.1 NeoForge with Sable,
with Fabulous graphics on 1.21.11 and 1.21.1 NeoForge (`translucent-half` 0.061% and 0.056%), on 26.1 Fabric (0.054%)
and on 1.21.11 and 1.21.1 Fabric, the smoke checks with them on 26.3 NeoForge and 1.21.11 Fabric. On 26.2 NeoForge with
Fabulous graphics and on 26.3 NeoForge every check held but `translucent-half`, 0.499% and 0.480%, and on 26.2 without
Fabulous 0.480%: a row by the pool's near edge, beside its rim, took no light, and dots along glass's edges. Six camera
heights a few thousandths apart over the window scene moved 1.21.11 not at all (60 to 70 pixels apart) and 26.3 by the
row's place, 108 to 120 pixels or 398 to 407 with the row. Painted by the composite's paths on 26.3, the row's pixels
summed kept pixels of no light, the rim's kept pixel counting as if lit, where the composite's own test lets that pixel
go; reading the volumes at an explicit level, in case a pixel beside one let go took a level from nothing, read 889
pixels apart as before. The cause was not found, so from 26.2 the second pass stays at full and the check skips there.

## The stand-in sums trimmed, 26 Nov 2026

What the stand-in work costs on the floor of loose strips (25 November) and what of it can go to the bit (docs/plan.md
5, "A light past its reach costs a stand-in pixel its distance alone", "What the stand-in sums keep" and "Tiles holding
no light standing in, drawn by the sky path: built, not kept"). Profiled as the floor's own scan was: scratch include
files, each with one part of the light shader changed, copied over the dev client's resources and loaded again in turn
(`luminel:packs reload`), each reading 32 s untimed, the status, 22 s of timed frames, the status again, a reading of
origin/main's own files (496d5e4e) between every two or three, at the dev window (1708 by 960), shaded at full, this
Mac's OpenGL, vsync off and `maxFps` 260, each client alone behind the shared lock. The pass, ms, and against
origin/main's readings either side:

| Left out | 1.21.11, floor at reach 6 | at reach 12 | 1.21.1, reach 6 | reach 12 |
|---|---|---|---|---|
| none, origin/main | 11.39 to 11.51 | 26.33 to 26.61 | 11.72 to 11.74 | 27.55 to 27.96 |
| the reach of the lights standing in | 7.81 (0.68) | 18.08 (0.68) | 8.72 (0.74) | 20.03 (0.72) |
| the colour of a light standing in and its direct sum | 9.72 (0.85) | 22.57 (0.85) | 10.16 (0.87) | 23.82 (0.86) |
| the look for a light's own block | 10.72 (0.93) | 25.15 (0.95) | | |
| a light's own share, strength, hue and likeness to the game light, as if free | 11.38 (0.99) | 26.30 (0.99) | | |
| none, a light past its reach let go (as landed) | 9.50, 9.54 (0.83) | 22.27, 22.54 (0.84, 0.85) | 9.73 (0.83) | 23.11 (0.84) |
| that, its reach left out | 7.58 (0.80 of it) | 17.30 (0.78) | 7.80 (0.80) | 18.14 (0.78) |
| that, its colour and direct sum left out | 8.34 (0.88 of it) | 19.60 (0.88) | 8.56 (0.88) | 20.44 (0.88) |

So on origin/main a floor pixel's reach sums took a quarter to a third of the pass, the stand-in colour with the direct
sum a seventh, its look for a light's own block a fifteenth to a twentieth, and a light's own constants, its share,
strength, hue and how far that is the game light's, nothing a uniform block holding them could save (0.99 left out, an
upper bound). Diagnostic shaders painting each lit pixel showed where the reach sums are read at all, a pixel's leftover
recoloured: 80% of the floor's at reach 6, 20% at reach 12, 77% of the hall's and 41% of the strip room's; a floor pixel
asks 3.3 times whether a light lies in its block.

The candidates, each against origin/main's readings either side in the same client:

| Against origin/main | 1.21.11 floor, reach 6 | reach 12 | hall | strip room | 1.21.1 floor, reach 6 | reach 12 | hall | strip room |
|---|---|---|---|---|---|---|---|---|
| a light past its reach let go (kept) | 0.83, 0.84 | 0.84, 0.85 | 0.90 | 0.93 | 0.83 | 0.84 | 0.89 | 0.93 |
| the reach in a walk of its own | 1.06 | 0.80 | | | | | | |
| both | 0.97 to 0.99 | 0.72 | 0.98 | 0.87 | 1.01 | 0.79 | 1.08 | 0.93 |
| the face's block found once a pixel | 0.99 | 1.00 | | | | | | |
| that and the first | 0.90 | 0.84 | 0.89 | 0.93 | | | | |
| the first, a light's reach summed before its colour | 0.84 | 0.87 | | | | | | |
| the first, the view's matrix read again for the look | 0.83 | 0.84 | | | | | | |

Kept: a light past its reach costs its distance alone, a sixth off the floor on both trees. Not kept: the reach sums in
a walk of their own over the lights standing in, only where a pixel's leftover is recoloured, which pays where few are
(the floor at reach 12, the strip room) and costs where most are (the floor at reach 6, the hall), on 1.21.1 more, the
second walk dearer than the sums it spares; the face's block found once a pixel for the look for a light's own block,
0.99 alone and 0.99 to 1.08 of the first beside it; a light's reach summed before its colour, or the view's matrix read
again for the look, within 3% of the first either way.

Tiles holding no light standing in, drawn by the sky path (local branch `standin-tiles-wip`), timed in one client of
that branch with `luminel:standintiles` on and off in turn (on, off, off, on), each reading as above: the wide mixed
pad, 256 points of `luminel:grid 256 4 8` on a white pad at midnight seen from 20 up with four strips standing in over
light blocks of level 12 at one corner of the view (99 of the 576 tiles holding them; 16% of the lit pixels shaded by
the stand-in shader, as a scratch shader painting them showed), at the dev window and at 3400 by 1964, where half the
resolution is drawn; and the hall, whose tiles all hold a light standing in, drawn whole either way. The pass, ms, each
reading:

| | 1.21.11 whole | apart | apart against whole | 1.21.1 whole | apart | apart against whole |
|---|---|---|---|---|---|---|
| 1708 by 960, mixed pad | 5.70, 5.74 | 4.67, 4.99 | 0.84 | 5.60, 5.60 | 4.83, 4.81 | 0.86 |
| 3400 by 1964, mixed pad | 7.14, 7.16 | 6.06, 6.07 | 0.85 | 6.96, 6.95 | 5.77, 5.78 | 0.83 |
| 1708 by 960, hall (whole either way) | 5.98, 5.97 | 5.98, 5.97 | 1.00 | 5.79, 5.80 | 5.81, 5.80 | 1.00 |

Before it the mixed pad's pass took 5.94 and 5.97 ms on 1.21.11 with the strips standing in and 3.99 with them told not
to, the sky path drawing the frame: the stand-in shader cost every pixel half as much again. Its first form had the
stand-in shader let the sky path's pixels go by its tile's set (`discard`), which hung this Mac's GPU on 1.21.11 at the
first frame drawn so (`kIOGPUCommandBufferCallbackErrorHang`, the client aborting), with a texture barrier between the
two draws and without, the scene read in place and from a copy; 1.21.1 never did (timed so above). In a client of its
own each on 1.21.11, the mixed pad drawn whole held (5.51 ms), as did the stand-in shader drawing every pixel and the
sky path none (5.56) and the stand-in shader every pixel and the sky path its own (4.57), but the stand-in shader
letting the sky path's go hung it, the sky path drawing none. Written back as they were instead, drawn first, with the
sky path after it letting the stand-in shader's go and both reading a copy of the scene, it held (1.21.11, timed so
above), and its play check held at full resolution on both trees, its frames none apart; but at half the resolution on
1.21.11 it read 3 pixels 1 apart, under the moon and in the dark, and the mixed pad, its flicker frozen, 6 of 1,639,680
(none at full resolution, none on 1.21.1): not at tiles' edges (0.03 to 12.5 pixels from one) but deep in the sky
path's, where the two shaders, compiled apart, work a pixel out to a different last bit, which the 16-bit target of half
the resolution keeps. So it moves the picture and is not kept.

Eight strips standing in over light blocks of level 12 in one corner of the view, at reach 6, nothing else lit: seen
from 20 up over the pad (the corner scene), and from eye height three blocks off the nearest, looking across the pad so
the strips lie low in one corner and most of the screen is pad and sky far off (the eye scene). On that branch, in the
same client, 1.21.11:

| | 1708 by 960, held whole | as players have it | 3400 by 1964, held whole | as players have it | tiles taking the sky path |
|---|---|---|---|---|---|
| corner scene | 0.74, 0.77 | 0.85, 0.87 | 1.04, 1.03 | 1.04, 1.06 | none of 576 |
| eye scene | 1.60, 1.62 | 1.63, 1.69 | 2.44, 2.45 | 2.46, 2.44 | none of 576 |

and at 3400 by 1964, the strips standing in against told not to (the sky path): the corner scene 1.04 against 0.78 ms
(519 against 607 frames a second), the eye scene 2.46 against 1.77 (278 against 346). In neither does a tile take the
sky path: seen from above, no light reaching round the camera, the quad and its 576 tiles cover only the strips'
rectangle, every tile holding them; from the eye, the nearest strip reaches round the camera and lies in every tile. The
pass is small in both, a third dearer standing in than not.

What a pixel pays there, on 1.21.1 with the branch, scratch include files loaded in one client in turn as above, each
pixel let go at one point of the light shader, and the second grid's read and the recolouring of a pixel's blocks' light
left out (the lights standing in still summed). The pass, ms:

| 1.21.1 | drawn | let go once its position is rebuilt | once its first light in reach is found | no recolouring |
|---|---|---|---|---|
| eye scene, 3400 by 1964 | 2.34, 2.45, 2.34 | 0.97 | 1.10 | 2.32 |
| eye scene, 1708 by 960 | 1.45, 1.45 | 0.18 | 0.35 | |
| corner scene, 3400 by 1964 | 0.84, 0.84, 0.81 | 0.23 | 0.28 | 0.80 |

So in the eye scene at 3400 by 1964 a millisecond is the quads of half the resolution and every pixel's depth, position
and bins, 0.13 ms the walk of every pixel past its lights' reach, 1.3 the pixels a strip reaches and under 0.1 the
recolouring: a pixel far from the strips pays standing in what it pays in any variant. What standing in adds is the
shading of the pixels a strip reaches, 2.46 ms against 1.77 by the sky path on 1.21.11 at that window. How much of such
a premium is the stand-in shader's size alone the mixed pad showed: its 84% of lit pixels with no light standing in
among their tile's took 0.87 ms less drawn by the sky path (1.21.11, 1708 by 960), the same work for them, of the 1.98
ms the four strips standing in cost that frame: about a quarter dearer for the same work, which fits a larger program
keeping fewer pixels at work at once, though this Mac's OpenGL tells no register counts. What would cut it: fewer values
kept through the walk of lights in the stand-in shader, or a smaller program for the pixels whose lights in reach stand
in for none, which the tiles above were and which, compiled apart, worked a pixel out to another last bit. The reach
sums in a walk of their own took part of the first way, and paid only where few pixels recolour; the second grid's
values read again after the walk, rather than kept through it, was not tried.

The branch as it lands, a light past its reach let go, against origin/main (496d5e4e, a worktree of its own), each round
a client of its own, in the order origin/main, branch, branch, origin/main, this Mac's OpenGL, vsync off and `maxFps`
260, each client alone behind the shared lock: the floor at reach 6 and 12, the rows, the mixed pad, the corner and eye
scenes, the strip room and the half-hour scene's hall, at the dev window (1708 by 960, shaded at full) and at 3400 by
1964, where half the resolution is drawn; each placed afresh, 10 s and 32 s untimed, then 22 s of timed frames. The
pass, ms, and the branch against origin/main beside it in the same pair of rounds:

| 1.21.11 NeoForge | main | branch | branch against main | frames a second, main and branch |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 11.44, 11.53 | 9.66, 9.54 | 0.84 (0.84, 0.83) | 86, 104 |
| 1708 by 960, floor, reach 12 | 27.61, 26.69 | 22.47, 22.27 | 0.82 (0.81, 0.83) | 37, 44 |
| 1708 by 960, rows, reach 6 | 2.65, 2.62 | 2.49, 2.48 | 0.94 (0.94, 0.95) | 360, 382 |
| 1708 by 960, mixed pad | 6.00, 6.12 | 5.55, 5.54 | 0.92 (0.92, 0.91) | 162, 178 |
| 1708 by 960, corner scene | 0.81, 0.85 | 0.75, 0.86 | 0.97 (0.92, 1.01) | 912, 996 |
| 1708 by 960, eye scene | 1.73, 1.68 | 1.59, 1.62 | 0.94 (0.92, 0.96) | 516, 551 |
| 1708 by 960, strip room | 5.60, 5.73 | 5.28, 5.32 | 0.93 (0.94, 0.93) | 168, 178 |
| 1708 by 960, hall | 6.59, 6.70 | 6.01, 5.98 | 0.90 (0.91, 0.89) | 138, 153 |
| 3400 by 1964, floor, reach 6 | 12.80, 13.05 | 11.21, 11.18 | 0.87 (0.88, 0.86) | 72, 83 |
| 3400 by 1964, floor, reach 12 | 28.16, 28.43 | 24.46, 24.17 | 0.86 (0.87, 0.85) | 34, 40 |
| 3400 by 1964, rows, reach 6 | 3.52, 3.63 | 3.46, 3.46 | 0.97 (0.98, 0.95) | 220, 228 |
| 3400 by 1964, mixed pad | 7.41, 7.59 | 7.01, 7.05 | 0.94 (0.95, 0.93) | 118, 126 |
| 3400 by 1964, corner scene | 1.10, 1.07 | 1.02, 1.03 | 0.94 (0.92, 0.97) | 502, 521 |
| 3400 by 1964, eye scene | 2.52, 2.48 | 2.42, 2.44 | 0.97 (0.96, 0.98) | 274, 282 |
| 3400 by 1964, strip room | 6.94, 7.05 | 6.70, 6.73 | 0.96 (0.96, 0.96) | 123, 128 |
| 3400 by 1964, hall | 7.98, 8.14 | 7.40, 7.44 | 0.92 (0.93, 0.91) | 100, 108 |

| 1.21.1 NeoForge | main | branch | branch against main | frames a second, main and branch |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 11.73, 11.76 | 9.75, 9.66 | 0.83 (0.83, 0.82) | 83, 100 |
| 1708 by 960, floor, reach 12 | 27.61, 27.66 | 23.36, 23.05 | 0.84 (0.85, 0.83) | 35, 42 |
| 1708 by 960, rows, reach 6 | 2.58, 2.58 | 2.42, 2.42 | 0.94 (0.94, 0.94) | 364, 388 |
| 1708 by 960, mixed pad | 6.09, 6.10 | 5.53, 5.53 | 0.91 (0.91, 0.91) | 158, 173 |
| 1708 by 960, corner scene | 0.67, 0.67 | 0.62, 0.62 | 0.92 (0.92, 0.93) | 1032, 1036 |
| 1708 by 960, eye scene | 1.55, 1.53 | 1.45, 1.44 | 0.94 (0.93, 0.94) | 570, 586 |
| 1708 by 960, strip room | 5.49, 5.47 | 5.08, 5.11 | 0.93 (0.93, 0.93) | 170, 184 |
| 1708 by 960, hall | 6.51, 6.53 | 5.84, 5.87 | 0.90 (0.90, 0.90) | 136, 148 |
| 3400 by 1964, floor, reach 6 | 13.08, 13.13 | 11.32, 11.28 | 0.86 (0.87, 0.86) | 71, 81 |
| 3400 by 1964, floor, reach 12 | 29.26, 29.27 | 25.52, 25.16 | 0.87 (0.87, 0.86) | 33, 38 |
| 3400 by 1964, rows, reach 6 | 3.45, 3.44 | 3.31, 3.29 | 0.96 (0.96, 0.96) | 230, 240 |
| 3400 by 1964, mixed pad | 7.39, 7.36 | 6.89, 6.94 | 0.94 (0.93, 0.94) | 120, 127 |
| 3400 by 1964, corner scene | 0.84, 0.84 | 0.81, 0.80 | 0.96 (0.96, 0.96) | 573, 586 |
| 3400 by 1964, eye scene | 2.34, 2.34 | 2.24, 2.24 | 0.96 (0.96, 0.96) | 304, 313 |
| 3400 by 1964, strip room | 6.90, 6.84 | 6.50, 6.47 | 0.94 (0.94, 0.95) | 124, 132 |
| 3400 by 1964, hall | 7.92, 7.94 | 7.28, 7.28 | 0.92 (0.92, 0.92) | 98, 105 |

So a light past its reach let go takes a sixth off the floor at reach 6 and reach 12 at the dev window on both trees, an
eighth at 3400 by 1964, where a quarter of the pixels is shaded; the hall and the mixed pad a tenth and less, the strip
room, the rows and the corner and eye scenes 3 to 8%, every scene dearer by none in either pair of rounds. The first
round on 1.21.11 began with another process encoding video on the machine for some three minutes, origin/main's floor at
reach 12 reading 27.61 against 26.69 in its second round.

Picture. Scenes lit by light blocks were proved to the bit as no two clients can share their flicker: within one client
of the branch whose build (not kept) zeroed the game lightmap's block-light flicker each tick, origin/main's include
files against the branch's, each loaded again in turn (`luminel:packs reload`), the game held by `tick freeze`, three
frames each twice over, each read in halves narrower than the screenshot so none is scaled, at full and half the
resolution: the floor at reach 6 and 12, the rows, the strip room, the hall, the mixed pad and the eye scene, all over
their light blocks. On 1.21.11 at the dev window none of 1,639,680 pixels apart in any, 99.7 to 100% of them still. On
1.21.1 likewise, at full and half the resolution, the half drawn in both: none apart in any. The same frames with the
stand-in provenance's 2 made 2.01 in the branch's files, a change no eye would see, read 33,638 and 38,087 pixels apart
by 1 on the floor and in the hall on 1.21.11, 24,958 and 33,197 on 1.21.1, so the frames would show a last-bit change.

Played on the branch, 1.21.11 NeoForge: `loads`, `in-world`, `lights`, `packs`, `contract`, `screen`, `z-bins`,
`texels`, `room`, `walls`, `mounted`, `clear-box`, `glass-tint`, `glass-strip`, `glass-stand-in`, `glass-doorway`,
`partial-blocks`, `colours`, `steady`, `owners-room`, every `stand-in` check, `dim-room`, `own-glow`, `hall`,
`gradient-stands-in`, `wall-gradient`, `moon-gate`, `sky-path`, `strip-room`, `particles`, `hand` and `quiet`: every one
held (136 readings; `packs` and `contract` skipped, no shader pack in use). 26.3 NeoForge: `loads`, `in-world`,
`lights`, `screen`, `stand-in`, `sky-path`, `z-bins` and `quiet`, every one held (23). 1.21.1 NeoForge: the same checks,
all held but one reading of `stand-in-jump` of 134 (`packs`, `contract` and the mirrored stairs of `partial-blocks`
skipped): back from the jump away, the spot beside the run read 176 red on its first tick back against 169 alone and 170
settled, which origin/main does as often: played again in turn, each in a client of its own, the jump away failed in 3
of 6 plays at origin/main and 5 of 7 on the branch (the suite's among them), each on its first tick back, the spot
beside the run reading 176 to 178 red against 169 to 173 alone and settled, its blocks' warm light still under the strip
as on 24 November; a jump up failed once at origin/main, a channel 5 outside settled from the sixth tick. Under `--mods
sable`: `loads`, `in-world`, `lights`, `screen`, `walls`, `clear-box`, `stand-in`, `hall`, `sky-path`, the ship checks
and `quiet`, every one held (26), the log holding nothing against the shaders of Veil's or Luminel's own.

Not measured: the GPU's time anywhere but this Mac's; 26.x and Fabric timed, and Fabric played; the owner's own world,
whose 110 frames a second fell to 70 with five to ten strips standing in (1.21.1, vsync on, a large window), which was
not played here: the corner and eye scenes cost the pass at most 2.5 ms at 3400 by 1964, a third of it for standing in;
the reach sums in a walk of their own with each frame choosing between the two ways (by whether its lights standing in
reach as far as their blocks' light, as at reach 12 over blocks of level 12, where it took 0.86 of the pass), which was
not built; an exact form of the tiles drawn by the sky path, which was not built.

## A strip standing in, back from a jump while it fades in, 27 Nov 2026

`stand-in-jump` failed on 1.21.1 NeoForge about half the plays on origin/main (3 of 6 in a series on 26 November),
always on the first tick back from the jump away: beside the run 176 to 178 red against 169 to 173 alone and settled.
In the plays logged that night, origin/main's and a branch's alike, 9 of 12 returns away drew the pad one tick in, and
each read the end 154 to 156, 100 to 101, 124 (alone 153 141 141, settled 153 79 113): green two thirds of the way
from its blocks' light to the strip's, red over both. Here, on origin/main (f91694e1) in fresh clients, with and
without Sable, 34 returns away drew the pad 2 to 5 ticks in, the strip faded in by then, and every one held, as did
the 8 of the series below.

A build not kept traced each frame for 400 frames after a jump: the strip's fade and share, how far its blocks were
taken over, whether the frame drew with the second texture, the clusters, and both textures' bytes at the two spots
against the level's light, with the chunks, light and reads round the pad; beside it the check's readings tick by
tick and `luminel:watch`'s frames. Every return, up, away and 300 straight up, drew the pad only with its cluster back,
its blocks taken over (1.00), the frame handed the second texture, which held 0 at both spots where the first held 10
and 11 as the level did. Taken 300 up, past the view distance, the strip faded out while the pad's chunks stayed, and
back it was drawn from the first frame as the strip faded in, 0.06 to 1 over three ticks, its share following its fade:
the spot beside read 177 to 178 red at a fade of about two thirds and 175 to 177 at nine tenths, the end then 155 to
156, 97 to 100, 122 to 124, the away failure's reading, then 167 settled. Removing the settled strip read alike
through its fade out, eight times in two clients: beside 175 to 179 red at a third and two thirds against 167 to 170
settled and 168 to 171 alone, the end 154 to 157 against 152 to 154 and 151 to 153.

What a light standing in replaces of its blocks' game light was reckoned from its colour as written, which carries its
fade, times its share, which carries it again: it took out its fade squared and gave back its fade of its own.
Counted once (docs/plan.md 5, 27 November), the shader's pins put a red light at every tenth of its fade within 0.74 of
a byte of its blocks' light and itself settled, against 18 over before.

The jump up 300 is now part of the check, which reads the strip mid-fade every play where the away jump did only when
the pad's chunks came back within a tick. Eight plays each, in turn, a client each, 1.21.1 NeoForge, the branch's check
and harness, origin/main's stand-in includes (0e12f174) against the branch's:

| Jump | origin/main | branch |
|---|---|---|
| up 87, south 50 | 8 held | 8 held |
| away 300 east, the pad drawn 3 to 4 ticks in | 8 held | 8 held |
| up 300, the pad drawn as the strip fades in from 0.35 to 0.43 | 1 held, 7 failed: beside 176 to 179 against 168 to 171 settled, 171 alone | 8 held: beside 169 to 173 against 169 to 171 settled, 169 to 173 alone |

The one play of origin/main that held read 176 beside, its references' most 171 alone. On the branch the first tick
back still reads up to 3 redder beside the run than both (173 against 170), which the pins' model does not show and
which was not traced further. The walk in held in all 16 plays (red 4 under to 2 over the most of alone and settled).

The branch's suites, each a client of its own: on 1.21.11 NeoForge the stand-ins topic, `hand`, `particles` and
`quiet`, every check held (75 readings), the jump up 300 reading the strip back at a fade of 0.38 and beside the run
176 then 175 red against 177 alone and settled; its most, 181, came 23 to 35 ticks on, both spots rising 5 together as
the game's block light flickered, long after the fade. On 1.21.1 NeoForge with Sable the same, every one held but the
dust of `particles` (+19 against its 20, from behind +29), which reads no light standing in and sits on its bar there,
as on 24 November: 74 readings, `quiet` among them, its log holding nothing against the shaders of Veil's or Luminel's
own. Played again alone there, two plays each in turn, `particles` held at origin/main and on the branch alike (dust
+24 to +26, from behind +20 to +27; the smoke beside the strip standing in red share 0.443 to 0.447 against 0.403 lit
plainly).

A consumer mod's own jump check (a light-blue run, the player teleported 300 east and back, 24 November) read the floor
beside the run 34 to 40 blue over the mean of red and green on its first tick drawn back (once 48) against 51 settled,
as a light half faded in would, then dipping to 38 or 39 again about ten ticks on and settled from about the
fourteenth: the first is this; the dip was not reproduced here and is not explained.

## A mod's glow handing over to a light standing in, 27 Nov 2026

With the fade counted once (above), a consumer's cross-fade check, its halo fading out by `1 - shown` as a strip's
light fades in standing in, read the first one or two fade ticks 3.8 to 6.0 under its halo alone in red on 1.21.11 and
1.21.1 Fabric, every run, where origin/main read at most 0.9 under. On the shader's pins the light shaded at its fade
sat under the straight line between its blocks' light and itself settled: a red light as bright as its blocks' share
there 14 under in green half way, one half again as bright 22 under in red, 29 at worst, as it first takes out of the
share what it gives back, filling it, and only then adds.

Traced frame by frame (a build not kept logging, for one strip, the fade the pass wrote and `shown` as the play tests'
glow reads it): through every fade in on 1.21.11 and 1.21.1 the two were the same in every frame, but the light's first,
where `shown` is 0 and the pass shows nothing of it either. Taken away, a light's handle reports 0 at once while the
pass still fades it out over three ticks, so a mod's fallback faded by `1 - shown` comes back whole over it.

`stand-in-handover` reads the hand-over every frame with Blockpilot's `flicker`, in a box shut from the sky, a white
strip of reach 12 hung a block over five light blocks of level 6 and a white glow matched to it by luma; light blocks
of level 3, 9, 12 and 15, or the strip lying on the pad, left the dip under 2.5. Two plays each, three rounds a play,
in turn, a client each, the branch's check:

| Code | 1.21.11 NeoForge, under / over, luma | 1.21.1 NeoForge |
|---|---|---|
| origin/main (0e12f174) | 1.7 to 2.4 / 6.2 to 7.4, failed | 3.1 to 3.9 / 3.7 to 4.6, failed |
| the fade counted once, shaded at it (386cd0f9) | 3.6 to 4.5 / 0.1 to 1.2, failed | 6.0 to 6.7 / 0.0 to 0.7, failed |
| crossed by its fade | 0.1 to 0.5 / 0.6 to 1.2, held | 0.3 to 0.6 / 0.0 to 1.0, held |

A light standing in is now shaded faded in whole and crossed by its fade with the pixel without it (docs/plan.md 5, 27
November), on the line between its two ends to within the pins' float; settled, every pixel reads as before. With
the cross compiled into every stand-in frame, `sky-path` on 1.21.11 NeoForge read 3 pixels on the pad and 1 on the
wall apart by 1 at half the resolution, in each of three plays, where it read none before and none on 1.21.1 with
Sable, though no light stands in in its frames and the cross is skipped there: the shader built otherwise, not its
sums. The cross is now compiled only into the stand-in shader's fading variant (`STAND_IN_FADING`), drawn in a frame in
which a light placed standing in fades; then `sky-path` read none apart at half the resolution on 1.21.11, played with
`--half-res on` and as players have it. In `stand-in-handover`, as `luminel:watch` now says which shader drew each
frame, the 12 to 15 frames each round the strip faded in were drawn by the fading variant and the 38 to 42 after by
the stand-in shader, none otherwise; `stand-in-jump` held, its jump up 300 beside the run 177 red against 181 alone.

Timed once, as a check of sense, on 1.21.11 NeoForge at the dev window: fifteen strips standing in for 75 light blocks
of level 12 on the pad, seen from 16 up, the pass 5.30 ms on average settled and 5.87 settled again, and 6.76 while
the strips were taken away and placed again every three ticks, so every frame faded (a scratch check, not kept): the
fading frames about a millisecond dearer, the settled ones running the shader as before.

The suites with the variant: on 1.21.11 NeoForge the stand-ins topic, `stand-in-handover`, `hand`, `particles` and
`quiet`, every check held (76 readings), `sky-path` among them as players have it and played again with `--half-res
on`; on 1.21.1 NeoForge with Sable the same, every check held (76), the log holding nothing against the shaders of
Veil's or Luminel's own. In `stand-in-handover` each round's fading frames were all drawn by the fading variant (14 to
15 on 1.21.11, 8 on 1.21.1) and every frame after by the stand-in shader.

## A lamp switched back on, and a light standing in replaced in a tick, 27 Nov 2026

A consumer's lamp, a light standing in over light blocks, the blocks put out and the light taken away, then both lit
again in one tick, read 132 to 142 for seven ticks and then 111, where its blocks' light alone rose to 103; and a light
standing in taken away with an equal one placed for the same blocks in the same tick read 22 to 32 over for a tick or
two, with the cross-fade as without it.

Traced frame by frame (a build not kept, the light's fade, its blocks' take-over and how often its cluster was worked
out, beside `flicker`'s luma), on 1.21.11 NeoForge. Placed in the tick its blocks reach the client, or after it, the
cluster came back at once, taken over as far as it was, and was worked out again the next frame with its light spread;
the spot then crosses from the blocks' light the game draws to the light settled as it fades in, which for the jump
check's red strip runs from 168 down to 108, its blocks' warm light the brighter. Placed before its blocks reach the
client, as a lamp's block entity turns on before the block's state arrives, its blocks gave off no light as they were
looked at, and nothing had them looked at again until half a second after that look: the light drawn plainly over the
lamp's own light meanwhile. Replaced, the two lights crossed, and a light standing in shaded faded in whole, crossed by
its fades weighed by reach, read both whole half each: 133 flat against 109 for the 13 frames of the fade.

`stand-in-relit` places a white strip over five light blocks of level 12 one, two and three ticks before the blocks, and
`stand-in-replaced` takes the jump check's red strip away and places an equal one in the same tick, four times; both
read the spot past the run's end and beside it every frame: the frames of a round more than 5 luma over both the
blocks' light alone and the strip settled, and off the strip settled, with the most over and under. Two plays each,
in turn, a client each, on 1.21.11 NeoForge:

| Code | `stand-in-relit` | `stand-in-replaced` |
|---|---|---|
| origin/main (0819d131) | 19 to 32 of about 150, 18.3 over, failed | 9 to 15 of about 100, 26.2 over, failed |
| the blocks looked at again, the place and fade taken over | none, 3.0 over | none, 1.9 over, 2.2 under |

On 1.21.1 NeoForge with Sable, the same in turn: origin/main 22 to 32 frames up to 26.7 over and 14 up to 25.5 over,
failed; with the fixes none, 1.6 over at most, and none, 2.1 over and 3.2 under at most.

The blocks the lights lie in are now looked at again in the next frame as one of them changes, and a cluster worked out
while the engine held less light at its own blocks than they give off is worked out again, unrested, as the light
round it changes (docs/plan.md 5, 27 November); a light placed just as one taken away takes over its place and fade,
and our renderer its volumes and plane of the mask, so the two are drawn as one (docs/plan.md 3, 27 November). A light
gaining or losing shadows still crosses, as the moving lights' test asks, its volume not yet worked out.

The suites with both: on 1.21.11 NeoForge the stand-ins topic, the two new checks among it, `hand`, `particles` and
`quiet`, every check held (78 readings), and the smoke checks held or were skipped, no pack in use; on 1.21.1 NeoForge
with Sable the same, 77 held, the log holding nothing against the shaders, and `particles` failed once, white dust lit
from behind +19 against its bar of 20. Played again twice with the fixes and twice at origin/main, in turn, it held
each time, the dust +21 to +31 before the light and +24 to +26 behind it either way: its scatter, as before.
`stand-in-handover` on 1.21.1 NeoForge read at most 0.6 under the lower of its ends at half the resolution and 0.5 at
full, six rounds each; a consumer read 2.2 to 2.4 under on the first fade tick at half the resolution in two of four
runs, which this scene does not show. Once, with the machine's load at 514, a settled frame of one round was drawn by
another shader than the stand-in shader; six rounds played again at a load of 2 drew none so.

## A take-over eased from the light taken away, and a first fade tick traced, 27 Nov 2026

A light taking over another's place was drawn in its own colour from its first frame, so a consumer's red run taken
over by a blue panel switched in a frame, where a set on the red one would have eased over the next tick. In a smooth
group the light taking over now takes the other's keyframes and eases from its colour as a set would (docs/plan.md 3,
27 November). `stand-in-replaced` now also replaces its red strip by a blue one and back, watched with
`luminel:watch`; two plays each, in turn, on 1.21.11 NeoForge: drawn in its own colour (1615cf49) no frame of six
replacements was part-way, the colour handed going from the red's to the blue's between two frames, and it fails;
eased, the first replacement showed five part-way frames each at its partial tick to the hundredth (0.04 at 0.04 to
0.94 at 0.94), and it holds. With it `smooth`, `fades`, `stand-in-handover`, `stand-in-relit`, `stand-in-replaced` and
`quiet` held on 1.21.11 NeoForge and on 1.21.1 NeoForge with Sable, nine readings each.

A consumer read a light standing in, back from past the cap at half the resolution on 1.21.1 Fabric, 2.4 under its
start in red on the first fade tick in two of four runs (102.8, 100.4, 102.2, 108.4). Their scene played as described
(a build not kept): four red strips one block each along z over light blocks of level 12 on grey concrete at
midnight, the cap held at 8 by the run's `maxLights`, eight white lights of reach 16 hung in a hollow under the floor
pushing the strips past it and then taken away, the pixel at the column and 10/16, the row and 2.5, the camera 3 up
looking down, red read every tick and luma every frame. Twelve rounds, three a play, half the resolution and full in
turn: red 46, 102, 150, 202 by tick at half and 46, 104, 151, 202 at full (or a tick later, 46, 55, 102, 158, 202),
on the straight line from its start to the strips settled as they fade in, no tick under the start, the luma rising
from 47 to 64.5 by a step of about 1 a frame. Laid first along x with the pixel two blocks off, where the strips
add less than a level, red rose from 41.8 to 42.6 with the fade, and ticks before the fade, nothing changing, read
40.8 to 42.3. The game's own light at that pixel, no light of Luminel's, read every tick for 100 ticks: 45.8 to 46.8 on
1.21.1 Fabric and 47.8 to 49.8 on 1.21.11 NeoForge, a tick's drop up to 1.0: the game's block light flickers in red.
At 102.8 that is 2 to 4 in red, so one tick 2.4 under the one before lies within it, and the first fade tick still
shows mostly the blocks' light, flicker and all, which the light standing in replaces as it fades in. The cross does
not bend there, at half resolution or full, and nothing was changed; read against the blocks' light as the mean of
several frames, as `readSteady` does, the first tick holds.

## The second pass at half the resolution from 26.2, 27 Nov 2026

On 26.2 and 26.3 the second pass at half read 0.48% in `translucent-half`, held to full there (26 November, above).
Played in the gate's absence on 26.3 NeoForge, this Mac's OpenGL, the window scene of that day at the dev window (1708
by 960), the first pass held at half, the game's ticks frozen and water of one plain frame, its built shader patched
and loaded again for each reading and put back after (scratch). The row left unlit is the one just past the near rim,
where the edge between the rim's top and the water beyond it falls on an odd row: there a quad of pixels straddles the
two, so the pixel's normal faces no axis, and its kept pixels are the rim's below and the water's above. Painted, each
such pixel summing to no light: the rim's kept texel held a code other than 0, counted, though nothing was drawn there
since the depth's copy (the rim's depth equal to its copy's, read inline); the water's kept texel was lit and counted
nothing, off the straddling plane; the pixel's own axis none. With each kept pixel's own place and whether it was drawn
since written into the half target in place of its light, and checked by the composite for every kept pixel round
every pixel: none of them named another pixel, and none disagreed with the composite on what was drawn since, so the
half target's rows line up with the target's and the depth reads the same in both passes. The rim's texel was no
pixel's light at all: it was the clear. The renderer cleared the half target from 26.2 with `new Vector4f()`, and
JOML's empty `Vector4f` holds a w of 1 (its constructor's bytecode puts 1 into w), a code of 1: lit, no light, no axis.

Read back, every kept pixel of the crop (854 by 960, 204,960 kept) painted where its texel is exactly (0, 0, 0, 1) and
where exactly (0, 0, 0, 0), the second pass and the first apart, two camera heights 0.004 apart:

| Clear | second pass's kept texels | first pass's kept texels |
|---|---|---|
| `new Vector4f()` | 166,240 and 166,118 at (0, 0, 0, 1), none at 0 | 65,934 and 65,995 at (0, 0, 0, 1), none at 0 |
| four zeros | 166,277 and 166,156 at 0, none at (0, 0, 0, 1) | 65,965 and 66,027 at 0, 6 at (0, 0, 0, 1) |

The six left in the first pass are lit pixels whose light is nothing and faces no axis. With the second pass at half
against full, pixels apart by more than 4: 398 and 111 with the old clear, the row among them, and 78 and 79 cleared to
four zeros, dots along glass's edges, by 29 at most. The first pass at half read the same with either clear below the
sky (0 and 4 pixels apart by more than 4; the sky's stars moved 121 to 124 between the two clients).

`translucent-half` at half the resolution (`--half-res on`), the gate lifted:

| Node | old clear | cleared to four zeros |
|---|---|---|
| 26.3 NeoForge | 889 apart, 0.479%, by 31 | 103, 0.056%, by 29 |
| 26.2 NeoForge | 889 apart, 0.479%, by 31 | 103, 0.056%, by 29 |
| 26.2 NeoForge, Fabulous graphics | | 132, 0.071%, by 36 |
| 26.3 NeoForge, improved transparency | | 103, 0.056%, by 29 |
| 26.1.2 Fabric | | 101, 0.054%, by 29 |
| 1.21.11 NeoForge | | 76, 0.040%, by 25 |
| 1.21.1 NeoForge with Sable | | 84, 0.045%, by 26 |

With it on 26.3 and 26.2 NeoForge, and 26.2 with Fabulous graphics, `glass`, `water`, `pushed-glass`, `overlay`,
`overlay-flush` and `quiet` held too, at half the resolution; `quiet` beside every row above. The unit test holding
the clear to four zeros (`LightPipelinesTest`) failed on 26.3 with `new Vector4f()`, `( 0 0 0 1)`, and held with the
fix on 26.3, 26.2, 26.1.2 and 1.21.11.

Timed on 26.3 NeoForge after the fix: 26.2 and 26.3 time no pass here (`pass untimed: no GPU timer is to be had on
this device`, as 26.2's clock asks for timestamps, which macOS's OpenGL lacks, and Vulkan does not start on this Mac),
so by the frame alone, vsync off and `maxFps` 260, in one client, the scenes of 26 November (above), 10 s untimed, then
the frame rate read once a second for 20 s and each frame's time averaged; started once the load had fallen under 3.
A first round, read while another worktree built (11:07 to 11:11), was stopped and dropped; a second, its frame rate
read once at the end of 25 s, read the pool's halves the wrong way round (93 against 115 frames a second) and is
dropped too. The second pass at half (on) against held at full (off), ms a frame, with the one-minute load:

| Scene | dev window, off | on | 3400 by 1964, off | on |
|---|---|---|---|---|
| glass | 6.70 (3.4) | 7.00 (5.2) | 9.02 (3.9) | 8.38 (3.4) |
| pool | 6.58 (2.8) | 6.54 (2.8) | 8.64 (2.4) | 8.20 (2.4) |
| one light | 4.25 (2.7) | 4.15 (2.6) | 6.50 (3.0) | 6.44 (2.8) |
| none | 5.89 (2.7) | 5.86 (3.1) | 6.82 (3.9) | 6.92 (3.2) |

At the dev window both are at full; the glass's 0.30 apart there came with the load past 5. At 3400 by 1964 the glass
gains 0.64 ms a frame and the pool 0.43, the pool under one point 0.06, and a frame without translucents loses 0.10, as
on 1.21.11, where its pass timer read 1.80 against 3.21 ms over the glass and 0.42 against 0.22 with none in view.
One round each, the frame rate 102 to 138 a second within a reading at the large window, so rough. The first pass at
half with either clear, 3400 by 1964, rounds old, fixed, fixed, old, a client each, the second pass at half: not
measured; by the frame alone the old clear read 6.98 to 8.65 ms in its first round and 9.10 to 9.61 in its last, real
input interrupting one round and the load rising to 11.9 in another, well past any difference between them.

## Lights kept by key, 27 Nov 2026

A consumer's runs of strip pieces split and join between controllers, each a group: a piece passing from one run to
another by index crossed a new light over the old one fading out, and where the receiving run listed its own pieces
after it, moved that run's lights onto other blocks, so the game light without them was worked out again. Kept by key,
in groups sharing keys, the piece keeps its light: the same light, fade, stand-in blocks and volume (docs/plan.md 3,
lights kept by key, 0.1.0-alpha.23).

`stand-in-keyed` passes the jump check's red strip, standing in over five light blocks of level 12, between the
script's two groups given their lights at once, the second holding a red strip of its own three blocks north whose
name sorts after; four passes by key, alternately each way, then two by index, each read every frame for 20 ticks at
the spots past the strip's end, beside it and beside the other strip, against the two settled:

| Node | by key | by index |
|---|---|---|
| 1.21.11 NeoForge | none of 93 to 96 frames off by more than 5, 1.6 over and 1.3 under at most | 13 and 16 of 101 and 103, 46.8 and 50.1 over |
| 1.21.1 NeoForge with Sable | none of 104 to 107, 1.4 over and 0.7 under at most | 14 and 16 of 105 and 107, 49.9 and 50.9 over |

By index the receiving group's first light moves onto the passed strip's blocks, at full, while the strip it held fades
out there, and a new light fades in at its own; both crossings read as two lights whole. Passed by index into an empty
group, read ad hoc on 1.21.1 (a scene not kept), the take-over at the frame (27 November) joins the two already: none of
106 or 107 frames off, 3.3 over at most, so the check's control lists another light after the one passed.

With it `stand-in-replaced`, `stand-in-handover`, `smooth`, `fades` and `quiet` held on both nodes, six readings each.
`SetCostTest`: 4,096 lamps setting their light by key every tick 82 to 98 ns a lamp, by index 73 to 101 in the same
runs, one group of 4,096 by key from a map built each tick 137 to 143 ns a light.

## A strip standing in switched dark with its blocks, 29 Nov 2026

A consumer's run of strips standing in, kept by key in a group sharing keys, read the floor beside a strip a tick about
43 over lit (153 against 111 on 1.21.11, 154 against 109 on 1.21.1) as a panel switched it dark: its light blocks put
out and its group cleared in the same tick. Their plain group cleared by index read no tick over lit.

`stand-in-keyed` now switches the strip dark after its passes: the strip alone in the script's first group, over five
light blocks of level 12, its blocks set to air on the client and the group cleared in one call (`luminel:light clear
<at> <to> group=a`, the client level taking the blocks as from the server), three times by key and three by index,
the spots past its end and beside it read every frame for 20 ticks. On this branch before the fix every round of both
read its first frame up to 68 to 73 luma over the strip settled (beside 176 to 181 against 106 to 110), then the moonlit
pad's dark within 1.3 to 1.7 ticks; the same by key and by index, on 1.21.11 NeoForge and on 1.21.1 NeoForge with
Sable.

Variants read ad hoc on 1.21.11 (a script not kept), first frame against lit: by key 179 against 109, by index 177, by
handle 177, the strip left placed 179, cleared a tick before its blocks went out 174, a strip not standing in 178
against its own 173, and the blocks alone with no light 167 against their own 166, then the dark pad's 64. So the
picture still showed the blocks' light in the first frame after they went out; `luminel:watch` had that frame drawn
with the first grid holding the sections the light engine had changed already (505 then 512 of 512) and the stand-ins
no longer handed over, the blocks dropped as they gave off no light. The light standing in, at a fade of 0.94, took
none of their light out of a picture that still held it. A build not kept that handed the game light grid and the
stand-ins each change of light and of block a frame later read 112 against 109 at most: the textures took a change a
frame before the terrain, which the game builds again on its workers from the light its engine changed as the frame
started and shows from the next.

Both textures now take a section's change of light, and the stand-ins a change of a block a light lies in, a frame
later (docs/plan.md 5, 29 November), and the safety net's read leaves a section whose change waits. The switch-dark
step, frames over the strip settled at most and the tick from which every frame read dark:

| Node | before, by key | before, by index | after, by key | after, by index |
|---|---|---|---|---|
| 1.21.11 NeoForge | 68.0 to 70.5, from 1.3 to 1.5 | 68.2 to 69.6, from 1.3 to 1.5 | 2.5 to 4.4, from 1.3 to 1.5 | 3.2 to 3.9, from 1.3 to 1.5 |
| 1.21.1 NeoForge with Sable | 70.7 to 73.1, from 1.3 to 1.7 | 70.5 to 72.8, from 1.5 | 3.3 to 4.0, from 1.5 | 2.8 to 4.4, from 1.4 to 1.6 |

With the fix, on 1.21.11 NeoForge `stand-in-keyed`, `stand-in-replaced`, `stand-in-handover`, `stand-in-relit`,
`smooth`, `fades`, `stand-in-fade`, `stand-in-first`, `moon-gate`, `stand-in-jump`, `level-change` and `quiet` held;
on 1.21.1 NeoForge with Sable `stand-in-keyed`, `stand-in-replaced`, `stand-in-handover`, `stand-in-relit`, `smooth`,
`fades`, `stand-in-fade`, `stand-in-first`, `stand-in-jump` and `quiet` held; 1.21.11's figures after are two plays,
the second on the commit. `stand-in-relit`, its lamp switched on a tick to three after its strip, read at most 3.2 over
on 1.21.11 and 3.3 on 1.21.1. The consumer's plain path, smooth,
was not reproduced: by index and by handle the script's strip flashed as by key.

## Textures in step with the terrain, 29 Nov 2026

f31f4ccd took every change of light and of a block a frame later. The game light textures and the stand-ins now take
a change as the terrain shows it (docs/plan.md 5, `render/TerrainShown`). `stand-in-keyed` now lays its switch-dark
across the section border along x nearest the pad, reads the floor half a block either side of it, and fails a frame
more than STILL under dark as well as over lit. A take-over step follows: a light block placed just past the piece's
east end and the piece passed by key into the second group, lengthened over it, in one call. Its rounds alternate
plain and with the piece's blocks rebuilt and told of as changed, their states kept, each frame bounded by the run
settled before and after. The table gives each step's worst frame in luma; before is 95dcb56d (f31f4ccd's code, this
check), after is 312137c6. Each cell gives the switch-dark's worst frame over lit (negative: none over) / under dark,
then the take-over's worst over / under.

| Node and setting | before | after |
|---|---|---|
| 1.21.11 NeoForge | 2.4 to 3.5 / 0.0; take-over 1.8 / 1.4 | -1.9 to -2.8 / 0.0; 1.5 / 1.5 |
| 1.21.11 NeoForge, Fully Blocking | -36.0 to -36.9 / 19.2 to 19.9; 3.8 / 1.2 | -35.4 to -36.4 / 0.0; 0.7 / 1.2 |
| 1.21.11 NeoForge, Semi Blocking, the player's flag | -35.8 to -36.7 / 19.3 to 19.6; 2.8 / 1.2 | not played |
| 1.21.11 NeoForge, 11 busy threads on 10 cores | 2.9 to 6.0 / 0.0; 1.5 / 1.4 | -3.7 to -6.9 / 0.0; 1.8 / 1.5 |
| 1.21.11 NeoForge, Sodium 0.8.14 | 2.4 to 4.3 / 0.0; 0.7 / 1.7 | -2.3 to -3.3 / 0.0; 1.8 / 2.1 |
| 1.21.11 NeoForge, Sodium, busy threads | not played | -1.9 to -3.3 / 0.0; 1.4 / 1.4 |
| 26.3 NeoForge | 67.6 to 70.3 / 0.0; 1.4 / 3.5 | -1.6 to -2.7 / 0.0; 1.3 / 2.2 |
| 26.3 NeoForge, Fully Blocking | not played | -2.3 to -2.9 / 0.0; 1.5 / 1.4 |
| 1.21.1 NeoForge with Sable | not played (interrupted) | -2.1 to -3.2 / 0.0; 0.9 / 1.5 |

On 26.3 before, the strip flashed on the second frame after the switch, the beside spot at 178 to 180 against 110 lit:
26.x begins and uploads a frame's builds once the frame is drawn, so the textures still led the terrain by a frame.
Under Semi and Fully Blocking before, the first frame dipped to 44 against 64 dark: the game built the sections at once
and drew them dark, while the textures kept the lamps' light a frame and the fading strip took it out of a picture
that no longer held it.

Two steps found on the way. With b842e163 alone, its textures in step, 26.3 still read 7.8 to 11.3 over lit on the
second frame, the strip faded to 0.83 while the picture still showed the lamps. 1.21.11 read 3.0 to 4.9 on the first
frame and 1.21.1 with Sable up to 6.5, at a fade of 0.93: the fading light gave back its share of the lamps' warmer,
brighter light. 312137c6 has a light taken over whole whose blocks are all going out take their light out whole until
the terrain shows them out. In the table after, no frame of any setting passes lit, and the frames while the picture
still shows the lamps read 104 to 108 against 110.

The take-over did not reproduce the consumer's dip on 1.21.11 or 1.21.1 before. Placed or rewritten, every round on
95dcb56d stayed within 1.8 over and 1.4 under, the placed block stood in for from its first frame. On 26.3 before it
dipped 3.0 to 3.5 under, the textures leading; after, 2.2 at most. The run settled before and after differ by at most
1.6 at the spots beside the border, as the block lies 3.5 blocks from them. Neither switch-dark nor take-over opened a
gap at the border: west and east of it read within 0.3 of each other on every frame shown, before and after.

`stand-in-relit` held in every after-run: 4.0 over at most on 1.21.11, 1.8 on 26.3 (3.7 under Fully Blocking), 2.0
on 1.21.1 with Sable, 3.8 under Sodium, 2.4 under Fully Blocking and 3.3 under busy threads. luminel:status's `terrain` read "as shown" on the
NeoForge nodes, the hook applied, and "a frame later, no swap seen" under Sodium. Sodium under busy threads was no
worse than the game's own renderer under them: its builds still landed within the frame the fallback waits, so no
hook on Sodium's own swap was built.

Not played in the turn, interrupted by input at the machine or not reached: Semi Blocking after on every node; 26.3
under busy threads; 1.21.1 with Sable before, and after under Semi and Fully Blocking and busy threads; and
`stand-in-replaced`, `stand-in-handover`, `stand-in-jump`, `level-change` and `quiet` after.

## A stand-in pixel's surface worked out once, 28 Nov 2026

What a crowd of small lights standing in costs the stand-in shader, and what of it goes to the bit (docs/plan.md 5, "A
stand-in pixel works its surface out once where every light shows on it alike"). The floor of loose strips (25
November) and the scenes of 26 November, profiled as those were: scratch include files, each with one part of the
light shader changed, copied over the dev client's resources and loaded again in turn (`luminel:packs reload`), each
reading 32 s untimed, the status, 22 s of timed frames, the status again, a reading of origin/main's own files
(45dfd846) between every two or three, 1.21.11 NeoForge at the dev window (1708 by 960, shaded at full), this Mac's
OpenGL, vsync off and `maxFps` 260, each client alone behind the shared lock. The pass, ms, and against origin/main's
readings either side:

| Left out | floor, reach 6 | at reach 12 |
|---|---|---|
| none, origin/main | 9.32 to 9.64 | 22.22 to 22.52 |
| every light shaded as not standing in | 5.95 (0.62) | 13.28 (0.60) |
| the reach sums | 7.72 (0.80) | 17.54 (0.79) |
| the reach sums' arithmetic kept, their seven totals folded into one | 8.73 (0.91) | 20.32 (0.91) |
| the colour of a light standing in and its direct sum | 8.89 (0.93) | 19.68 (0.88) |
| the colour of a light standing in | 8.61 (0.90) | 20.13 (0.90) |
| the direct sum | 9.96 (1.04) | 21.90 (0.98) |
| the look for a light's own block | 8.83 (0.93) | 21.01 (0.94) |
| every light's shading, its falloff and closed form | 8.70 (0.92) | 19.95 (0.90) |
| the provenance's exp2 and how far the light is seen | 9.45 (0.99) | 21.85 (0.98) |
| the reach sums' likeness to the game light | 9.56 (1.00) | 22.12 (0.99) |
| what the surface is worked out from, the surface worked out once before the walk | 8.47, 8.51 (0.88, 0.89) | 19.68 (0.885) |

The walk's arithmetic is not what costs: every light's whole shading takes a twelfth, while the reach sums' seven
running totals, folded into one with their arithmetic kept, give back half of what the sums cost, and the direct
sum's three left out read dearer: this Mac's GPU keeps fewer pixels at work at once the more a pixel holds through its
walk of the lights. The most the shader held there for little was what a light's surface is worked out from
(`luminelSurface`: the pixel's scene, the grid's light for no light and its block's own colour), kept so that a light
hanging in other light could work its surface out again. Left out, the surface worked out once before the walk: the
floor 0.88 to 0.89 at both reaches, the half-hour scene's hall 5.92 to 5.26 ms (0.89), the strip room 5.29 to 4.73
(0.895) and the rows at reach 6 2.51 to 2.21 (0.88).

Ways of keeping one shader for every frame, each exact, each against origin/main's readings either side (floor, reach
6 unless named):

| Tried | pass | against |
|---|---|---|
| the surface worked out once, its inputs kept live past the walk | 9.32 | 0.97 |
| the surface worked out again in the walk, from the textures, where a light's own light can change it | 9.79; reach 12 22.56 | 1.02; 1.01 |
| that, and the game light's grids read again after the walk instead of kept | 10.92; 23.78 | 1.14; 1.07 |
| that, and the scene and fog read again after the walk | 9.82; 22.76 | 1.02; 1.02 |
| the game light's grids read again after the walk alone | 10.70; 23.65 | 1.11; 1.06 |
| the inputs kept in an array indexed by a value the compiler cannot know, which it might leave in memory | 9.79; hall 6.11, room 5.51, rows 2.66 | 1.02; 1.03, 1.04, 1.06 |
| the block's own colour read before the walk, the surface worked out in it as before | 9.73 | 1.01 |
| that, and the first light's surface worked out before the walk | 9.70 | 1.01 |
| a light's hue and likeness to the game light worked out once for its colour and its reach sums | 9.37 to 9.41; 21.74 | 0.98; 0.98 |

So the surface's inputs cost as much as kept live past the walk as through it (0.97), and any code working the
surface out inside the walk costs as much as it spares: a frame whose lights cannot show on a surface apart needs a
shader without that code. A light's own light changes its surface only past 40 blocks, where the grid's light gives way
to the light it hangs in, and aboard a ship, whose light is its own; nearer, `luminelGameLightUnder` adds the light it
hangs in times 1 less the grid's weight, 0, to the grid's light. Such a frame is drawn by the stand-in shader working the
surface out once; any other, and one in which a light standing in fades, by its per-light variant. The hue worked out
once (the last row) keeps the arithmetic as it was, a fortieth off, but was not proven to the bit nor landed.

Picture. Within one client of the branch whose build (not kept) zeroed the game lightmap's block-light flicker each
tick, origin/main's include files against the branch's, each loaded again in turn, the game held by `tick freeze`,
three frames each twice over, each read in halves narrower than the screenshot so none is scaled, at full and half the
resolution, 1.21.11 NeoForge at the dev window, the frames 1708 by 960: the floor at reach 6 and 12, the rows, the
strip room and the hall over their light blocks, drawn by the stand-in shader working the surface out once, and the
wide mixed pad (256 points of `luminel:grid 256 4 8` from 20 up with four strips standing in), whose grid reaches past
40 blocks in light other than the strips', drawn by the per-light variant: none of 1,639,680 pixels apart in any,
99.7 to 100% of them still. With every frame held to the per-light variant (`luminel:surfaces each`) the floor at
reach 6, the hall and the mixed pad likewise, none apart.

Timings: in one client of the branch each node, origin/main's include files (45dfd846) and the branch's loaded in turn
for each scene, in the order origin/main, branch, branch, origin/main at the dev window (1708 by 960, shaded at full)
and branch, origin/main, origin/main, branch at 3400 by 1964, where half the resolution is drawn, each placed afresh,
32 s untimed, then 22 s of timed frames, the client alone behind the shared lock, this Mac's OpenGL, vsync off and
`maxFps` 260. In the branch's client a frame of these scenes takes the stand-in shader's pipeline, which with
origin/main's include files is origin/main's shader. The pass, ms, and the branch against origin/main:

| 1.21.11 NeoForge | origin/main | branch | against | frames a second |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 9.62, 9.60 | 8.48, 8.45 | 0.88 | 104, 117 |
| 1708 by 960, floor, reach 12 | 22.34, 22.30 | 19.81, 19.70 | 0.89 | 45, 51 |
| 1708 by 960, rows, reach 6 | 2.49, 2.50 | 2.17, 2.20 | 0.87 | 382, 432 |
| 1708 by 960, strip room | 5.33, 5.32 | 4.78, 4.75 | 0.90 | 180, 199 |
| 1708 by 960, hall | 5.96, 5.97 | 5.29, 5.29 | 0.89 | 154, 172 |
| 3400 by 1964, floor, reach 6 | 11.17, 11.13 | 10.10, 10.15 | 0.91 | 82, 90 |
| 3400 by 1964, floor, reach 12 | 24.05, 24.11 | 21.72, 21.68 | 0.90 | 39, 44 |
| 3400 by 1964, rows, reach 6 | 3.50, 3.51 | 3.18, 3.15 | 0.90 | 220, 236 |
| 3400 by 1964, strip room | 6.73, 6.72 | 6.18, 6.18 | 0.92 | 126, 135 |
| 3400 by 1964, hall | 7.48, 7.49 | 6.89, 6.93 | 0.92 | 109, 116 |

| 1.21.1 NeoForge | origin/main | branch | against | frames a second |
|---|---|---|---|---|
| 1708 by 960, floor, reach 6 | 9.66, 9.68 | 8.59, 8.60 | 0.89 | 100, 112 |
| 1708 by 960, floor, reach 12 | 23.17, 23.11 | 20.44, 20.50 | 0.89 | 42, 48 |
| 1708 by 960, rows, reach 6 | 2.41, 2.42 | 2.12, 2.12 | 0.88 | 390, 439 |
| 1708 by 960, strip room | 5.10, 5.09 | 4.53, 4.50 | 0.89 | 182, 204 |
| 1708 by 960, hall | 5.77, 5.79 | 5.22, 5.22 | 0.90 | 150, 166 |
| 3400 by 1964, floor, reach 6 | 11.31, 11.31 | 10.13, 10.32 | 0.90 | 81, 90 |
| 3400 by 1964, floor, reach 12 | 25.26, 25.25 | 22.69, 22.50 | 0.89 | 38, 42 |
| 3400 by 1964, rows, reach 6 | 3.32, 3.32 | 2.97, 2.98 | 0.90 | 238, 259 |
| 3400 by 1964, strip room | 6.52, 6.53 | 5.91, 5.92 | 0.91 | 130, 142 |
| 3400 by 1964, hall | 7.33, 7.33 | 6.72, 6.77 | 0.92 | 105, 112 |

So a ninth off the pass at the dev window on both trees and a tenth to a twelfth at 3400 by 1964, where a quarter of
the pixels is shaded, every scene, every pair of readings.

Played on the branch, 1.21.11 NeoForge: `surfaces`, every `stand-in` check, `dim-room`, `own-glow`, `hall`,
`gradient-stands-in`, `wall-gradient`, `moon-gate`, `sky-path`, `z-bins`, `texels`, `glass-stand-in`, `colours`,
`owners-room`, `strip-room` and `quiet`: every one held (101 readings, `surfaces` and `texels` in a second run after a
name the shared reading left behind was put right). `surfaces`: none of 655,872 pixels apart in any of its four
readings, every pixel still, the per-light variant and the stand-in shader each named by the status. 1.21.1 NeoForge
with Sable, its Veil reading every shader: the same checks, all held but one reading of `stand-in-handover` of 100: in
its third round one frame of 43 settled was drawn by a shader other than the stand-in shader, which the check did not
then name; played again, now naming any such shader, it held, none amiss in any round. Its one light standing in hangs
near the camera aboard no ship, so no frame of it can take the per-light variant. `surfaces` held there too, none of
655,872 pixels apart, the log holding nothing against the shaders of Veil's or Luminel's own.

Not measured: the GPU's time anywhere but this Mac's, where what a pixel keeps through its walk may cost more or less;
26.x and Fabric, timed or played; a frame drawn by the per-light variant timed (it is the stand-in shader as it was);
the proof to the bit on 1.21.1 against origin/main's include files, which `surfaces` stands in for within one build;
a pixel past 40 blocks lit by lights hanging in different light, which a frame draws by the per-light variant, proved
only by the mixed pad's frames as a whole.

## Shaders' shares of a consumer's scenes, and a fading frame's surface worked out once, 29 Nov 2026

Whether a scene gains from the stand-in shader working a pixel's surface out once (28 November) depends on how many of
its frames take that shader rather than its per-light or fading variant. The status now counts the frames each shader
lit since it was last read (`shadings`). Read over 10 s after a status, in a fresh flat world at midnight, 1.21.11
NeoForge (the floor's three at 3400 by 1964, the rest at the dev window), the share of frames by shader:

| Scene | frames | stand-in | per light | fading | fading per light |
|---|---|---|---|---|---|
| the floor of loose strips (255 at reach 6 over light blocks of level 12), from 16 up, still | 865 | 100% | | | |
| that, a strip standing in over a light block in its middle switched every 4 ticks | 758 | 32% | | 68% | |
| that, switched every 20 ticks | 844 | 88% | | 12% | |
| two runs of twelve pieces at reach 12 over light blocks of level 15 and 7, 32 blocks apart, from the side 36 off | 6319 | | 100% | | |
| those from 30 up over the middle | 4868 | | 100% | | |
| those from the first run's end, looking at the other | 3668 | 100% | | | |
| a run outdoors and one under a roof, both over level 12, 32 apart, from the side | 6493 | | 100% | | |
| those from 30 up | 4979 | | 100% | | |
| those from the first run's end | 3716 | 100% | | | |
| a walk past 40 runs of four pieces in two rows, levels 12 and 8 by turns, 320 lights, half a block a tick | 6588 | 60% | 30% | 4% | 6% |
| the walk's end, still | 11536 | 100% | | | |

A strip switched among a full floor of 256 drew no fading frame: it never took a place. Two runs in different light
both reaching past 40 blocks draw every frame by the per-light variant, as the rule of 28 November asks, though no
pixel takes both (the boxes below judge such a pair alike); seen from one of them only the other reaches that far. The
walk's runs lie two blocks apart at reach 12 and hang in light of two levels by turns, so a third of its frames are
per light, and their boxes meet. Fading frames come from the switched strip and from the walk's lights crossing the most drawn, a ninth of the
walk's frames, two fifths of them alike.

What the fading variant costs with the surface worked out once against for each light, in one client, the frames held
fading by `luminel:pause` (the game paused without its menu, so the fades and the game light's flicker hold while
frames are drawn), `luminel:surfaces each` and `once` in turn, each reading 32 s untimed, the status, 22 s of timed
frames, the status again, every frame of a reading by the shader named (`shadings`), this Mac's OpenGL, vsync off and
`maxFps` 260, the client alone behind the shared lock: "one", a strip standing in over no light block added a tick
before the pause (a full floor first giving up a strip, so the new one has a place); "all", every light taken away a
tick before it, all fading out together. The pass, ms, per light against once, in the order each, once, once, each at
the dev window (1708 by 960, shaded at full) and once, each, each, once at 3400 by 1964, where half the resolution is
drawn:

| 1.21.11 NeoForge | per light | once | against |
|---|---|---|---|
| 1708 by 960, floor, reach 6, one fading | 15.42, 15.39 | 9.90, 9.91 | 0.64 |
| 1708 by 960, floor, reach 12, one fading | 38.06, 37.89 | 23.66, 23.70 | 0.62 |
| 1708 by 960, floor, reach 6, all fading | 16.14, 16.14 | 10.98, 10.91 | 0.68 |
| 1708 by 960, hall, one fading | 9.43, 9.45 | 6.29, 6.27 | 0.67 |
| 3400 by 1964, floor, reach 6, one fading | 13.11, 13.03 | 12.62, 12.66 | 0.97 |
| 3400 by 1964, floor, reach 12, one fading | 29.41, 29.31 | 28.50, 28.40 | 0.97 |
| 3400 by 1964, floor, reach 6, all fading | 13.94, 13.97 | 13.62, 13.64 | 0.98 |
| 3400 by 1964, hall, one fading | 8.81, 8.83 | 8.59, 8.60 | 0.97 |

At the dev window the fading variant working the surface out for each light cost the floor at reach 12 38 ms against
the settled per-light variant's 22 to 25 (read by the same script while a strip found no place), and once 23.7 against
the settled once's 20.3 to 21.3: what a fading pixel keeps through its walk weighs most, and the surface worked out once
takes back most of what fading added. At half the resolution a fading pixel's surface costs little either way.

| 1.21.1 NeoForge with Sable | per light | once | against |
|---|---|---|---|
| 1708 by 960, floor, reach 6, one fading | 15.82, 15.80 | 15.38, 15.41 | 0.97 |
| 1708 by 960, floor, reach 12, one fading | 39.65, 39.61 | 38.56, 38.65 | 0.97 |
| 1708 by 960, floor, reach 6, all fading | 16.81, 16.75 | 16.37, 16.44 | 0.98 |
| 1708 by 960, hall, one fading | 9.32, 9.33 | 9.11, 9.10 | 0.98 |
| 1708 by 960, floor, reach 6, still | 9.97, 10.18 | 8.93, 9.06 | 0.89 |
| 1708 by 960, hall, still | 6.01, 6.06 | 5.41, 5.34 | 0.89 |
| 3400 by 1964, floor, reach 6, one fading | 13.10, 13.10 | 12.82, 12.85 | 0.98 |
| 3400 by 1964, floor, reach 12, one fading | 30.43, 30.43 | 29.73, 29.71 | 0.98 |
| 3400 by 1964, floor, reach 6, all fading | 13.95, 13.94 | 13.76, 13.77 | 0.99 |
| 3400 by 1964, hall, one fading | 9.34, 10.00 | 9.42, 9.38 | within the noise |

On 1.21.1 under Veil, which writes every core shader out again before it is compiled, the fading variant costs as much
for each light as on 1.21.11 but keeps nearly all of it once: a fiftieth off, where the settled stand-in shader held
still in the same client keeps its ninth off. The shares are the same on 1.21.1, the floor's strip switched every 4
ticks drawing 68% of its frames fading and every 20 ticks 12%, the two runs from the side and above all per light.

Picture: `surfaces` now adds a second strip standing in, pauses the game a tick into its fade and reads the frame
drawn by the fading variant once and for each light in turn, at full and half the resolution, under the moon and in
the dark: none of 655,872 pixels apart in any of the four readings, every pixel still, on 1.21.11 NeoForge and on
1.21.1 NeoForge under Sable's Veil.

Played on the branch, 1.21.11 NeoForge: `surfaces`, every `stand-in` check, `dim-room`, `own-glow`, `hall`,
`gradient-stands-in`, `wall-gradient`, `moon-gate`, `sky-path`, `z-bins`, `texels`, `glass-stand-in`, `colours`,
`owners-room`, `strip-room` and `quiet`: 103 readings held and one failed, `stand-in-relit`'s strip placed three
ticks before its blocks reading 34 of 330 frames more than 5 over both, 7.6 at most. Played again in the same client
seven times, three with the surface worked out once at 3400 by 1964, then for each light, once, for each light and
once at the dev window, it held every time, 4.1 over at most: the one failure is the check's race between the strip
and its blocks, either way the surface is worked out. 1.21.1
NeoForge with Sable, the same checks: all 104 readings held.

LightBlocks reads a light's reach for the surfaces' bound back from the w written for the shader, and LightBlocksTest
holds the bound to the lights' block as the shader reads it for a point, a segment, one whose colour runs, one facing
and a spot light, standing in and not, from 30 to 40 blocks off; with the bound on `reach()` and the w two blocks
larger it fails.

Far lights in other light are now alike where their boxes, each its stretch grown by its reach as written and a block,
from the camera along the world's axes, do not meet (docs/plan.md 5). LightBlocksTest holds it: points and a segment
past 40 blocks in other light are alike where their reach stops more than a block short of the other's, and not where
it comes within a block or meets it; a light short of 40 blocks meeting a far one's leaves them alike; and 256 far
lights each in its own light, all apart, are written in 0.115 to 0.128 ms against 0.076 to 0.079 in one light.

Judging them apart compares every two far lights hanging in other light (`LightBlocks.farLightsKeepApart`), on the
render thread, in a frame whose far lights hang in more than one light. Timed alone in LightBlocksTest at its worst, 256
far lights each in its own light, none meeting, in a row along the world's z, the axis judged last, so that all 32,640
pairs are compared along every axis: 54.5 to 57.2 µs in six runs on this Mac, short of the 0.1 ms that would have asked
for a sweep along one axis. The status's `choose_ms` does not hold it: it times the registry's choice of a frame's
lights, before they are written.

Played with the boxes (76230a01), 1.21.11 NeoForge, the game paused, the frames 1708 by 960 at full and half the
resolution, the surface worked out once and for each light in turn: the two runs and the run outdoors with one under a
roof, from the side and from above, drawn by the stand-in shader working the surface out once, none of 1,639,680 pixels
apart from the per-light variant's in any of the eight readings, every pixel still; two runs in other light 6 blocks
apart, whose reach meets, drawn by the per-light variant either way. Their shares, read as above: both pairs all by the
stand-in shader from the side, from above and from the first run's end; the walk 69% by it, 22% per light, 4% fading and
5% fading per light (60, 30, 4 and 6 before), its end still all by it. `surfaces` and `quiet` held.

1.21.1 NeoForge without Sable, in one client at the dev window, the order and readings as above:

| 1.21.1 NeoForge | per light | once | against |
|---|---|---|---|
| 1708 by 960, floor, reach 6, one fading | 15.80, 16.26 | 15.39, 15.48 | 0.96 |
| 1708 by 960, floor, reach 12, one fading | 40.06, 39.46 | 39.08, 38.44 | 0.97 |
| 1708 by 960, hall, one fading | 9.37, 9.35 | 9.17, 9.13 | 0.98 |
| 1708 by 960, floor, reach 6, still | 9.78, 9.80 | 8.63, 8.65 | 0.88 |
| 1708 by 960, hall, still | 5.82, 5.82 | 5.20, 5.20 | 0.89 |

So the 1.21.1 tree keeps the fading variant's cost for each light without Veil too: it is the tree's, not Veil's
writing the shaders out again, and why is not known. `surfaces` and `quiet` held there.

Not measured: the GPU's time anywhere but this Mac's; 26.x and Fabric, timed or played; the widened rule's frames on
1.21.1; a fading frame not alike, which draws by the fading per-light variant, the old shader, and was not timed apart.

## Half the resolution from two million pixels, 28 Nov 2026

Shaded at half only past four million pixels, a window of 1920 by 1080 (2.07 million) drew our renderer's first pass at
full. Whether half keeps the picture there too, and what it saves (docs/plan.md 5). This Mac's OpenGL, vsync off and
`maxFps` 260, each client alone behind the shared lock, a fresh flat world at midnight, 1.21.11 NeoForge and 1.21.1
NeoForge with Sable at 45dfd846 (1.21.1's client with the threshold changed already), every reading holding half the
resolution on or off (`luminel:halfres`), so none depends on the threshold. The window made 1920 by 1080 with
`luminel:window 960 540`, this display drawing two pixels a screen point (the frames read back 1920 by 1080), and 3400
by 1964 with `luminel:window 1700 982`.

Picture. Ten scenes: the pad under a red and a blue point beside a pillar (pad); flowers on grass, a fence, iron bars,
rails, an item frame and an armour stand before a lit white wall (thin); the strip room's 16 strips of reach 12 standing
in over no light block (room) and over light blocks of level 12 (room, lit); the hall's 37 strips standing in over no
light block (hall) and over its three runs (hall, lit), water and a glass wall at its sides; glass set in a wall, a
column of glass and one of red panes before it and a pool (window); a wall of white concrete and stone bricks seen 86
degrees off its face under four points and a strip lying on it (graze); a run standing in at a wall's foot, two points,
a spot, slabs, a lectern and a red pane (mixed); a staircase of stone bricks from 15 blocks under two points (stairs).
Each read three times at full and three at half, both passes, the game's ticks frozen and water of one plain frame, in
crops no wider than a screenshot so none is scaled, and once without its lights. Pixels apart by more than 4 of 255, of
those holding still in all six frames, as a share of the frame (the most of any crop in brackets; the bar of 22 November
is 0.2% of a crop):

| Scene | 1.21.11, 1920 by 1080 | 3400 by 1964 | 1.21.1, 1920 by 1080 | 3400 by 1964 |
|---|---|---|---|---|
| pad | 0 (0) | 0 (0) | 0 (0) | 0 (0) |
| thin | 0.067% (0.081%) | 0.033% (0.056%) | 0.071% (0.091%) | 0.038% (0.063%) |
| room | 0.211% (0.247%) | 0.113% (0.126%) | 0.213% (0.250%) | 0.114% (0.126%) |
| hall | 0.031% (0.032%) | 0.001% (0.002%) | 0.031% (0.033%) | 0.001% (0.002%) |
| window | 0.049% (0.051%) | 0.026% (0.068%) | 0.049% (0.050%) | 0.025% (0.067%) |
| graze | 0.043% (0.082%) | 0.034% (0.100%) | 0.058% (0.112%) | 0.046% (0.135%) |
| mixed | 0.032% (0.037%) | 0.020% (0.042%) | 0.033% (0.037%) | 0.021% (0.043%) |
| stairs | 0.084% (0.102%) | 0.036% (0.108%) | 0.090% (0.103%) | 0.057% (0.170%) |

The two over light blocks hold only 4 to 20% of their pixels still, the lightmap's block light flickering from tick to
tick, and were judged by eye. Of the pixels the lights change, `translucent-half`'s share, every scene keeps at most
0.10% at 1920 by 1080 but the room, 0.21%, and the stairs, 1.0 to 1.2% of the 7 to 8% their two points change (0.44 to
0.75% at 3400 by 1964): one-pixel lines where a tread meets the next riser. A pixel apart differs by 107 at most.

The room alone passes the bar, at 1920 by 1080 only: a line one pixel wide along the seams of floor, walls and ceiling,
where its strips lie. Full resolution shades a pixel straddling floor and wall darker, its normal off both faces (at its
foot 117 98 45 beside the wall's 125 95 37 and the floor's 179 135 86); half the resolution gives some such pixels the
floor's light (179 135 85), so the floor's raster steps show where the dark seam hid them. 3400 by 1964 has the same
line, a smaller share of a frame of more pixels: 0.113% times 3400 over 1920 is 0.200%. Blown up side by side the half
seam is a sawtooth and the full one smooth; at 1:1 it can just be made out on the brightest seam, and seen alone it
reads as the game's own aliased edge. The hall's 0.031% is one such row along the far wall's foot, where the lit wall
meets the dark floor a pixel higher at half. Looked at whole at 1:1, no scene showed a halo round the flowers, the
fence, the rails or the bars, a step in a light's falloff or along a shadow's edge, or a seam at a block's edge.

In motion, on 1.21.11 at both windows, 40 frames each at full and at half: a point light moved a 32nd of a block a frame
past stone bricks and past the pillar, the game held still, changes up to 3.7% of the frame by more than 2 a frame and
no pixel's second difference in time by more than 4, at full or at half (1.21.1 alike). The camera stepped 1.5 degrees
at a time round the strip room's middle, the seams sweeping across the frame: 0.257% of pixel-frames off the line
through their neighbours in time by more than 32 at half against 0.275% at full at 1920 by 1080, 0.380% against 0.404%
at 3400 by 1964, and by more than 4, 8 and 16 the same within 0.2 of a point.

The checks at 1920 by 1080, with `--half-res on` and then `off` in the same client: `sky-path`, `z-bins` and `texels`
(each at full and at half, none of 829,440 pixels apart in any), `translucent-half` (73 apart, 0.034% of the pixels the
second pass lights, on 1.21.11; 72, 0.033%, on 1.21.1; its crop scaled from 1344 to 1280 wide), `hatching`,
`wall-gradient`, `stand-in-handover`, `lights`, `walls`, `glass`, `water`, `hall`, `colours`, `stand-in` and `quiet`.
Every one held on 1.21.1 with Sable, and on 1.21.11 but for two: `translucent-half` found the still-water pack already
on, left so by a scratch script that had failed, and held played again; `stand-in-handover` had one settled frame in two
of its rounds drawn by another shader than the stand-in shader, as once on 27 November, and held played again at half.
Their readings at half are those at full within 1 of 255 on 1.21.11 and 2 on 1.21.1, frame counts aside; `hatching`'s
control, every normal rebuilt, hatched 2.91% and 2.65% of the middle at half against 4.87% and 3.54% at full on 1.21.11
(2.53% and 2.28% against 4.29% and 3.38% on 1.21.1), still past its bar of 2%.

The pass at 1920 by 1080, as the floor scenes were timed on 26 November: the floor of 256 strips standing in at reach 6,
the strip room and the hall, each placed afresh, 10 s and 32 s untimed, then 22 s timed, in one client each in the order
full, half for every scene and then back, ms, and the frames a second:

| Scene | 1.21.11 full | half | half against full | 1.21.1 with Sable full | half | half against full |
|---|---|---|---|---|---|---|
| floor | 11.84, 11.89 (81, 80) | 3.89, 3.81 (239, 239) | 0.32 | 11.99, 12.07 (79, 79) | 4.01, 3.84 (232, 237) | 0.33 |
| strip room | 6.79, 6.55 (136, 146) | 2.48, 2.23 (328, 361) | 0.35 | 6.31, 6.31 (143, 145) | 2.34, 2.21 (352, 378) | 0.36 |
| hall | 7.26, 7.27 (121, 125) | 2.63, 2.62 (294, 296) | 0.36 | 7.12, 7.12 (120, 121) | 2.64, 2.63 (282, 281) | 0.37 |

So `AUTO` now shades at half past two million pixels (docs/plan.md 5): 1920 by 1080 and 2560 by 1440 at half, the dev
window (1708 by 960) and 1680 by 1050 still at full. Not measured: Fabric and 26.x at 1920 by 1080; a GPU other than
this Mac's, where coarse derivatives may add dots along edges (22 November); the picture on a monitor of 1920 by 1080
pixels, as these were looked at on this Mac's display; the frame's time beyond the pass.

## The seam at half the resolution, 29 Nov 2026

At 1920 by 1080 the strip room read 0.211% of its pixels apart by more than 4 of 255 at half against full (28
November), past the bar of 0.2%: a line one pixel wide along the seams of floor, walls and ceiling. Why, and the fix
(docs/plan.md 5). 1.21.11 NeoForge, this Mac's OpenGL, vsync off and `maxFps` 260, each client alone behind the shared
lock, the scenes of 28 November in a fresh flat world, shot as then: three frames at full and three at half, the ticks
frozen, crops no wider than a screenshot.

The screenshots are not the frame's own pixels: Blockpilot saves every one through the game's `resizeSubRectTo`, stb's
Mitchell filter, even at its own width, so a pixel reads 16/18 of itself and 1/18 of each neighbour along each axis
(0.79 of itself, 0.05 of each side neighbour, 0.003 of each corner), as a paint of fixed codes read back showed. Solving
that filter's system row by row and column by column gives the codes back within 1. The readings below are on the
screenshots as saved, as every reading before; on the pixels as drawn they run a little higher (the room's 0.211% is
0.220%).

Cause. A scratch build had the composite paint, for each pixel, the axis of the normal the full pass shades it by
(within 0.95, as then), the axis of its quad's normal, whether a neighbour lies off its plane, and its branch. Every
pixel apart in the room lay on a seam, and 4,284 of the 4,379 had taken their kept pixels' light. In 2,204 of those the
quad's normal faced another axis than the full pass's: in 1,076 the floor's or a wall's where the full pass's faced
none, its shorter step crossing the seam, as the depth runs on unbroken across it; in 700 another axis; in 428 none.
Where the quad straddled the seam it faced none, its kept pixels lay off its plane, and it was shaded whole as at full,
so the line alternated. A model of the room's depth ray-cast at the window, with the shader's normals, gave the same
fill share, 0.053%, and put 74% of the pixels apart within a pixel of one whose full-pass normal faced off its own face.

Candidates, each held by a switch of a scratch build in one client, half against full (the frame's share apart by
more than 4, the worst crop's in brackets, and the share of the frame left to the fill). A: the full pass's normal,
sharing by an axis only where it is taken wholly for one, and a normal facing none with a neighbour off its plane
left unshared. B, the fix: the full pass's normal, the same axes, and the seam rule. C: B with A's unshared normals.
D: the quad's normal with C's rules.

| Scene | before | A | B, the fix | C | D |
|---|---|---|---|---|---|
| room | 0.211% (0.247%), 0.05% | 0.089% (0.091%), 0.10% | 0.026% (0.026%), 0.40% | 0.011% (0.011%), 0.43% | 0.013% (0.014%), 0.48% |
| room, 3400 by 1964 | 0.113% (0.126%), 0.03% | 0.046% (0.050%), 0.04% | 0.013% (0.014%), 0.24% | 0.009% (0.011%), 0.24% | 0.009% (0.011%), 0.27% |
| thin | 0.067% (0.081%), 0.70% | 0.008% (0.010%), 0.25% | 0.009% (0.013%), 0.28% | 0.005% (0.007%), 0.59% | 0.009% (0.013%), 1.31% |
| hall | 0.031% (0.032%), 0.04% | 0.003% (0.006%) | 0.000% (0.000%), 0.20% | 0.000% (0.000%), 0.22% | 0.000% (0.000%), 0.27% |
| window | 0.049% (0.051%), 0.13% | 0.017% (0.021%) | 0.003% (0.003%), 0.12% | 0.002% (0.002%), 0.12% | 0.001% (0.002%), 0.30% |
| graze | 0.043% (0.082%), 0.01% | 0.044% (0.084%), 0.01% | 0.035% (0.066%), 0.07% | 0.035% (0.065%), 0.07% | 0.034% (0.064%), 0.08% |
| mixed | 0.032% (0.037%), 0.20% | 0.009% (0.009%) | 0.001% (0.001%), 0.42% | 0.001% (0.001%), 0.44% | 0.001% (0.001%), 0.64% |
| stairs | 0.084% (0.102%), 0.07% | 0.021% (0.024%), 0.18% | 0.018% (0.024%), 0.36% | 0.018% (0.024%), 0.40% | 0.017% (0.023%), 0.53% |
| pad | 0 (0), 0.02% | 0 (0), 0.01% | 0 (0), 0.02% | 0 (0), 0.05% | 0 (0), 0.05% |

At 1920 by 1080 unless named; A's fill is left out where translucents in view spoilt its paint. A left the pixels
beside a seam taking only the kept pixels on their side, which a strip lying on the floor half a block off the wall
lights steeply (a floor pixel read 194 against 186 at full), and a pixel whose normal faced none taking a kept pixel
at the seam facing none with another normal. In both a kept pixel on the pixel's plane faced another axis: shading
such a pixel whole is the seam rule. What B leaves in the room is dots along the seams; its fill share there, 0.40%,
is the most of any scene.

The fix's own build, shot as above, half against full, on 1.21.11 NeoForge and on 1.21.1 NeoForge with Sable, and on
1.21.1 the composite before it, held by a switch of a measurement build in the same client (the shares left to the
fill, painted by that build, in brackets after the share apart; on 1.21.11 the switch's patch named a folder and
applied nothing, so there it is the fix alone, and its fill share is the scratch build's above):

| Scene | 1.21.11, 1920 by 1080 | 3400 by 1964 | 1.21.1, 1920 by 1080 | 3400 by 1964 | 1.21.1 before, 1920 by 1080 |
|---|---|---|---|---|---|
| room | 0.026% (0.026%) | 0.012% (0.014%) | 0.026% (0.027%), 0.40% | 0.012% (0.014%), 0.24% | 0.213% (0.250%), 0.05% |
| thin | 0.009% (0.013%) | 0.008% (0.017%) | 0.012% (0.015%), 0.28% | 0.009% (0.019%), 0.17% | 0.071% (0.091%), 0.71% |
| hall | 0 (0) | 0 (0) | 0 (0), 0.20% | 0 (0), 0.14% | 0.031% (0.033%), 0.04% |
| window | 0.003% (0.003%) | 0.001% (0.001%) | 0.003% (0.003%), 0.12% | 0.001% (0.001%), 0.07% | 0.049% (0.050%), 0.13% |
| graze | 0.035% (0.066%) | 0.031% (0.092%) | 0.051% (0.097%), 0.07% | 0.042% (0.126%), 0.04% | 0.058% (0.112%), 0.01% |
| mixed | 0.001% (0.001%) | 0.001% (0.002%) | 0.001% (0.001%), 0.42% | 0.001% (0.003%), 0.23% | 0.033% (0.037%), 0.20% |
| stairs | 0.018% (0.024%) | 0.006% (0.019%) | 0.024% (0.036%), 0.36% | 0.018% (0.055%), 0.25% | 0.090% (0.103%), 0.07% |
| pad | 0 (0) | 0 (0) | 0 (0), 0.02% | 0 (0), 0.01% | 0 (0), 0.02% |

The fix's build reads as the scratch build's switch did, the room 0.026% on both. Before reads as on 28 November.

The pass at 1920 by 1080, timed as on 28 November (each scene placed afresh, 32 s untimed, 22 s timed, the rounds the
other way round after), ms. 1.21.1 in the measurement build's one client, full, the fix and before; then the fix's own
build in a client of its own, full and half; 1.21.11 the fix's own build, against 28 November's half:

| Scene | 1.21.1 full | the fix | before | the fix's own build, full, half | 1.21.11 full | the fix | 28 Nov |
|---|---|---|---|---|---|---|---|
| floor | 11.86, 11.92 | 3.88, 3.90 | 3.81, 3.70 | 12.05, 12.11; 4.00, 3.91 | 11.69, 12.03 | 4.26, 4.20 | 3.89, 3.81 |
| strip room | 6.14, 6.15 | 2.28, 2.27 | 2.13, 2.14 | 6.29, 6.30; 2.38, 2.39 | 6.35, 6.54 | 2.59, 2.65 | 2.48, 2.23 |
| hall | 7.06, 7.08 | 2.65, 2.66 | 2.52, 2.51 | 7.14, 7.14; 2.74, 2.73 | 7.26, 7.29 | 3.04, 3.00 | 2.63, 2.62 |

So the fix costs the pass 0.07 to 0.20 ms at 1920 by 1080, 2 to 7%, on 1.21.1, where it was timed against before in one
client: the composite reads the four neighbours' depths of every pixel it does not keep, which the 22 November probe
found dearer than the quad's derivatives, and shades whole up to 0.42% of the frame where 0.20% was. The half pass takes
0.32 to 0.38 of the full pass's time on 1.21.1 and 0.35 to 0.42 on 1.21.11, against 0.32 to 0.37 on 28 November.

The checks at 1920 by 1080 with half the resolution held on, the fix's own build, on both nodes: `sky-path`, `z-bins`
and `texels` (none of the pixels apart in any), `translucent-half` (6 apart, 0.003% of the pixels the second pass
lights, on 1.21.11, by 8 at most; 7, 0.003%, on 1.21.1; 73 and 72 on 28 November), `hatching` (its control, every
normal rebuilt, hatched 3.69% and 2.68% of the middle on 1.21.11 and 3.22% and 2.28% on 1.21.1, past its bar of 2%),
`stand-in-handover`, `walls`, `hall`, `colours` and `quiet`, which finds nothing against the shaders of Veil's or
Luminel's. Every one held.

1.21.11 timed again in the measurement build's one client, its patch now applying, as above, ms (the first round
started a minute after another build had loaded the processor, the load's average still 42):

| Scene | full | the fix | before |
|---|---|---|---|
| floor | 11.48, 11.66 | 3.94, 3.98 | 3.87, 3.80 |
| strip room | 6.39, 6.37 | 2.36, 2.37 | 2.21, 2.20 |
| hall | 7.16, 7.17 | 2.69, 2.69 | 2.56, 2.55 |

So there too the fix costs 0.07 to 0.18 ms, 2 to 8%.

At a graze. The seam rule shades a pixel whole beside a kept pixel on its plane facing another axis than its own, or
none, so a floor whose rebuilt normals strayed across the bound of being taken wholly for up would fill. A pad of white
concrete 129 blocks wide running 205 blocks out, under four points and four strips standing in over no light block,
lit out to some 100 blocks, seen from eye height looking level to the horizon (level, the floor 49% of the frame), from
eye height 10 degrees down (down, 62%) and from 0.6 blocks up 2 degrees down (low, 52%); shot and painted as above, the
fix against the composite before it in the measurement build's one client, on both nodes. No pixel went to the fill in
any view at either window, by the fix or before: every floor pixel's normal is taken wholly for up. At a graze the
depth's error lies along the view ray, nearly in the floor's plane, and the step to the next row runs far along the
floor, so the floor's normal tilts less than face on. The fix and before drew every view alike to the bit; half
against full, the share of the frame apart by more than 4, the strips' lines and the far pools a few pixels tall by the
horizon, which half the resolution reads every other row:

| View | 1.21.11, 1920 by 1080 | 3400 by 1964 | 1.21.1, 1920 by 1080 | 3400 by 1964 |
|---|---|---|---|---|
| level | 0.070% | 0.023% | 0.070% | 0.023% |
| down | 0.056% | 0.023% | 0.056% | 0.023% |
| low | 0.071% | 0.044% | 0.072% | 0.041% |

The pass, timed as above, the rounds the other way round after, ms:

| View | 1.21.11 full | the fix | before | 1.21.1 full | the fix | before |
|---|---|---|---|---|---|---|
| level | 1.65, 1.66 | 0.96, 0.92 | 0.89, 0.89 | 1.57, 1.58 | 0.86, 0.86 | 0.82, 0.82 |
| down | 2.04, 2.02 | 1.04, 1.03 | 0.96, 1.05 | 1.97, 1.97 | 0.95, 0.94 | 0.89, 0.88 |
| level, 3400 by 1964 | 4.81, 4.80 | 2.47, 2.48 | 2.34, 2.35 | 4.75, 4.76 | 2.33, 2.56 | 2.21, 2.36 |
| down, 3400 by 1964 | 6.00, 6.01 | 2.93, 2.92 | 2.75, 2.76 | 5.98, 5.97 | 2.81, 2.99 | 2.62, 2.66 |

1.21.11's second `down` before ran as another process loaded the machine (under half the frames a second of the first).
Half takes 0.47 to 0.58 of the full pass's time here. The fix costs 0.03 to 0.08 ms at 1920 by 1080 and 0.12 to 0.33 at
3400 by 1964 (1.21.1's second rounds there unsteady), 3 to 12%: the neighbours' depths read for each pixel not kept,
growing with the pixels, as nothing fills.

Not measured: Fabric and 26.x; a GPU other than this Mac's (the composite no longer reads the quad's derivatives,
which some drivers give coarse).

## The second pass left out from 1.21.11, 29 Nov 2026

1.21.11 to 26.3 leave the depth's copy and the second pass out of a frame in which nothing that pass lights may be drawn
within a light's reach (docs/plan.md 5, The second pass left out from 1.21.11). This Mac's OpenGL, one client at a time
behind the shared lock, a fresh flat world at midnight.

`translucent-skip`, the game's ticks frozen, the middle of the frame (1280 by 719) read twice with the skip and twice
without, in turn; pixels apart among those holding still each way, and what became of the second pass:

| Scene | 1.21.11 NeoForge | 26.3 NeoForge | 1.21.1 NeoForge | 1.21.11 Fabric | 26.2 NeoForge |
|---|---|---|---|---|---|
| two points and a strip over the bare pad | 0, left out | 0, left out | 0, left out | 0, left out | 0, left out |
| a wall of glass in view, beyond reach | 0, left out | 0, left out | 0, left out | 0, left out | 0, left out |
| glass, a red pane and a pool within reach | 0, drawn | 0, drawn | 0, drawn | 0, drawn | 0, drawn |
| glass a piston pushes, held mid-push | 0, drawn | 0, drawn | 0, left out | 0, drawn | 0, drawn |
| glass dropped as an item | 0, drawn | 0, drawn | 0, left out | 0, drawn | 0, drawn |

Every pixel held still each way, and the lights moved 26 to 30% of the frame. On 1.21.1 the piston's moving block and
the glass item are drawn outside the two moments (the moving block after the pass, the item before the first, which
lights it as a surface), so its sections leave the pass out and the frame reads the same. With 26.3's improved
transparency the pass is drawn in every frame, and every scene read alike (0 apart).

Block entities the game draws whatever section is in view (a renderer drawing off screen: beacons, structure blocks,
a mod's renderer reaching far) no section's mesh holds, so the skip did not see them until a review found it; now one
the game draws keeps the pass. A beacon whose beam passes within a red light's reach, 32 blocks over the beacon and 2
east of the beam, the beacon's section beyond the reach, seen against the sky: before the fix (60ad2c28) the pass was
left out and the frame read alike (0 apart, the light moving 1% of it, the beam's core), so the scene failed on the
pass left out alone; after it (c3cacdb6) drawn and 0 apart, on 1.21.11 NeoForge and 26.3 Fabric. Vanilla's beam cannot
move a pixel there: its core is drawn among the solid features before the first pass, and its glow writes no depth.
The cost: such a renderer keeps the pass in every frame it draws, whatever it draws with. A consumer's panel drawing
runs out to the render distance, all of it cut-out geometry lit by the first pass, so its scenes save little.

Frame by frame, at a cap of 10 frames a second, the glass's face sampled every tick for 40 ticks, glass placed in front
of a black wall within a red light's reach (reach 12, 1.5 blocks before it), and from 1.21.11 pushed there by a sticky
piston from the block west: of the frames that showed the glass, none unlit, its section's first among them (36 to 38
of 40 showed it; the glass reads 30 to 32 redder lit than with `luminel:translucents off`). At reach 6 1.21.11 NeoForge
read it 18 redder, under the check's bar of 23, though no frame showed it unlit.

The checks over translucents (`glass`, `water`, `pushed-glass`, `translucent-half`, `overlay`, `overlay-flush`) held on
1.21.11 and 26.3 NeoForge, and `glass`, `water` and `pushed-glass` on 1.21.1 NeoForge, 1.21.11 Fabric, 26.2 NeoForge
and 26.3 NeoForge with improved transparency.

Timed within one client, vsync off and `maxFps` 260: two points' scenes of 26 November (none: 16 points of reach 8 over
the bare pad, seen from 5 up; glass: a wall of white stained glass filling the view, 16 points before it), the skip on
and off in turn, 10 s untimed, then the frame rate read once a second for 20 s and status read at the end; two rounds,
the second in the reverse order. 1.21.11 NeoForge, ms, first pass (with the depth's copy, timed with it) and second
pass by the GPU timer, the frame's time, and the processor's handing a lit frame to the GPU (`draw`):

| Scene | skip | first pass | second pass | frame | draw |
|---|---|---|---|---|---|
| dev window, none | on | 1.314, 1.319 | left out | 1.677, 1.679 | 0.189, 0.179 |
| | off | 1.501, 1.516 | 0.093, 0.089 | 1.721, 1.719 | 0.270, 0.273 |
| dev window, glass | on | 1.587, 1.533 | 0.914, 0.891 | 2.950, 2.867 | 0.275, 0.251 |
| | off | 1.640, 1.530 | 0.946, 0.890 | 3.105, 2.867 | 0.300, 0.274 |
| 3400 by 1964, none | on | 2.839, 2.297 | left out | 3.917, 3.315 | 0.404, 0.375 |
| | off | 3.061, 2.512 | 0.490, 0.420 | 4.500, 3.867 | 0.600, 0.522 |
| 3400 by 1964, glass | on | 2.997, 2.572 | 2.137, 1.824 | 6.261, 5.463 | 0.766, 0.645 |
| | off | 2.863, 2.555 | 2.053, 1.824 | 6.050, 5.463 | 0.631, 0.639 |

Left out, the frame drops the depth's copy, timed within the first pass (0.19 ms at the dev window, 0.21 to 0.22 at
3400 by 1964), and the second pass (0.09, and 0.42 to 0.49): the GPU's frame lighter by 0.28 to 0.29 and 0.64 to 0.71
ms, the frame 0.04 and 0.55 to 0.58 ms quicker, and the processor's `draw` 0.08 to 0.09 and 0.15 to 0.20 ms lighter.
With glass in reach the pass is drawn either way and the two read alike within the rounds' scatter, so working out
whether it may be left out costs nothing that shows. With the second pass off altogether (`luminel:translucents off`,
left so by a run's last check), blocks of 5 s on and off in turn read the frame alike within 0.03 ms on 1.21.11.

26.3 times no pass on this Mac (`pass untimed`), so by the frame alone, in blocks of 5 s with the skip on and off in
turn within each scene (a second let go after each switch, the frame rate read once a second), six blocks each way a
scene and round, three rounds, every entity but the player killed first (none was within 40 blocks); ms a frame, each
round's mean, and the processor's `draw`:

| Scene | skip on | off | `draw` on | off | second pass with the skip |
|---|---|---|---|---|---|
| dev window, none | 5.63, 6.25, 6.31 | 5.53, 5.52, 5.95 | 0.34 | 0.43 | left out, 18 of 18 |
| dev window, glass | 5.57, 5.97, 5.96 | 5.88, 6.23, 6.01 | 0.43 | 0.35 | drawn, 18 of 18 |
| 3400 by 1964, none | 6.21, 6.42, 6.59 | 6.65, 6.49, 6.83 | 0.60 | 0.76 | left out, 18 of 18 |
| 3400 by 1964, glass | 8.42, 8.53, 8.95 | 8.34, 8.26, 8.39 | 0.79 | 0.77 | drawn, 18 of 18 |

The frame cannot tell it here: over the glass, the same work either way, the two read 0.20 and 0.30 ms apart in the
mean of 18 pairs of blocks, more than over the bare pad (0.40 slower with the skip at the dev window, 0.25 quicker at
3400 by 1964), and with the second pass off altogether blocks on and off read up to 0.58 apart. 26.3's frame takes
5.5 to 6.6 ms in the scenes 1.21.11 draws in 1.7 to 3.9, the processor's part of it, so what the GPU is spared hardly
shows in it; the processor's `draw` is 0.09 and 0.15 ms lighter with the pass left out, as on 1.21.11. A first scan in
another world, 20 s a reading and nothing killed, read the bare pad's pass drawn with the skip in two of four readings
(left out every time in the play tests and in all 36 blocks here); what kept it was not found, a passive mob of the
flat world wandering into reach the likeliest.

## The first grid by its own section's build, and a lamp lit or on a clock, 29 Nov 2026

The textures in step with the terrain held a change of light until every section within one of it had shown it, but
the game builds only the section whose light changed, and under Semi Blocking it builds the player's own sections at
once and the rest on its workers: the first grid kept a lamp's light while the picture already showed it out, and the
fading strip took it out of a dark floor. afc31d64 has the first grid take a change of light as its own section's
build shows it; the stand-ins keep the rule round a block (docs/plan.md 5). `stand-in-keyed`'s switch-dark, the worst
frame over lit (negative: none over) / under dark in luma over six rounds, then its take-over's worst over / under over
every way; before is the branch's base, after the first grid's change alone, each a client of its own, played before
the branch was rebased onto main, its code the same:

| Node and setting | before | after |
|---|---|---|
| 1.21.11 NeoForge | -1.7 to -3.0 / 0.0 | -0.3 to -2.8 / 0.0; 1.8 / 1.8 |
| 1.21.11 NeoForge, Semi Blocking | -35.4 to -37.0 / 21.2 to 21.6 | -34.9 to -36.4 / 0.0; 1.5 / 1.5 |
| 1.21.11 NeoForge, Fully Blocking | -34.4 to -36.1 / 0.0; 1.6 / 1.1 | -34.9 to -37.0 / 0.0; 1.7 / 0.9 |
| 1.21.11 NeoForge, Sodium 0.8.14 | -2.3 to -3.3 / 0.0; 1.8 / 2.1 (312137c6) | -2.2 to -2.6 / 0.0; 2.0 / 2.3 |
| 26.3 NeoForge, Semi Blocking | -0.9 to -2.8 / 22.8 to 23.3; 12.5 / 7.5 | -1.3 to -2.7 / 0.0; 1.4 / 2.3 |
| 1.21.1 NeoForge with Sable, Semi Blocking | -31.4 to -32.2 / 23.1 to 23.3; 14.1 / 9.4 | -31.1 to -32.2 / 3.4 to 4.2; 3.5 / 2.9 |

Under Sodium no swap is seen, so both rules take a change a frame later alike. Before, under Semi Blocking, the
take-over ways that relevel the run read past STILL, brighter 11.7 to 14.1 over and dimmer 6.1 to 9.4 under, the first
grid trailing the player's sections by the workers' builds round them, near the size of a consumer's keyed take-over
dip on its Semi Blocking clients; after, every way held. On 1.21.1 with Sable after, the first frame dark read 3.4 to
4.2 under, two sections round the pad still on the workers' builds as watched (`2 2 6/5 5`), the limit at a section's
border (docs/plan.md 5); at the branch's tip it read 0.0.

`stand-in-relit` failed once after (afc31d64), on 1.21.1 NeoForge with Sable played after `stand-in-jump` and
`stand-in-handover`: its strip placed three ticks before its blocks read 17 of 164 frames more than 5 over both its
blocks' light alone and the strip settled, 5.4 at most. The first grid took the lamp's light as its own section's
build showed it, while the stand-ins still looked at the blocks by their state before until every section round them
showed it, so the strip stood in for none and was drawn plainly over the lamp's light. It held in the six other plays
of that code, three alone in a client each (3.0 over at most) and three after the jump and handover checks as there
(3.8): one failure in seven. df3b4d4d has the stand-ins look at a changed block as before a change waiting where that
gave off more light, and at once at one a light lies in lit; the second texture is the first lowered, never brighter,
so standing in early takes out only what the first holds. 9f7e7ba7 has the check report the watched frames of a round
that reads brighter.

A lamp on a clock faster than its builds keeps a lit state waiting, so the stand-ins count it lit throughout. The unit
tests found two faults there, neither played: a cluster worked out again with the lamp put out lowered nothing for it,
the strip drawn over the lamp's light where the first texture held it lit, so a cluster that shows a light already is
not worked out while its blocks' light is not in the engine (bf48339c), which also keeps a change round it noted
meanwhile from being lost to a working thrown away; and a section built again before its last build swapped in held
its changes for the second a change may wait, as only the latest build begun was kept, so each section now keeps the
build it last swapped in (3ced6602). StandInsKeptTest plays the clock both ways, every change waiting and a build
swapping in each frame. No play test of a clock was written.

The branch's tip (3ced6602's code), against main where a node played both, each a client of its own:

| Node and setting | main | tip |
|---|---|---|
| 26.3 Fabric, Semi Blocking, `stand-in-keyed`, four plays each | switch-dark -1.2 to -3.3 / 22.4 to 23.4 in three of four; take-over brighter 9.4 to 12.5 over and dimmer up to 8.0 under in four of four, failed | -0.9 to -2.7 / 0.0; take-over 2.4 / 1.8 at most, held |
| 26.3 NeoForge, Semi Blocking, `stand-in-keyed` | as above (before) | -2.1 to -3.0 / 0.0; 1.7 / 1.7 |
| 1.21.1 NeoForge with Sable, Semi Blocking, `stand-in-keyed` | as above (before) | -29.6 to -30.8 / 0.0; 1.5 / 1.6 |
| 1.21.1 Fabric, `stand-in-keyed` | not played | -2.1 to -2.5 / 0.0; 1.6 / 1.8 |
| 1.21.11 NeoForge, `stand-in-keyed` | as above (before) | -1.6 to -2.7 / 0.0; 2.0 / 1.2 |
| 1.21.11 NeoForge, Semi Blocking, `stand-in-keyed` | as above (before) | -34.9 to -35.7 / 0.0; 1.5 / 1.3 |

On 26.3 Fabric under Semi Blocking main's worst take-over frame, the run relevelled brighter, read 137.8 against 126.0
settled the frame six sections' builds were still in hand and twelve of the first grid's waited (`6 12 12/5 5`); at the
tip six of those twelve were taken as their own builds showed them (`6 6 12/5 5`) and the frame read 126.1. Main fails
there as on 26.3 NeoForge before: the two loaders' section hooks hand over the same moments, the build begun and the
mesh swapped in.

`stand-in-relit` at the tip held in every play: four on 1.21.1 (three NeoForge with Sable after the jump and handover
checks, 3.7 over at most, and one Fabric, 2.4), one on 26.3 NeoForge (3.2) and one on 1.21.11 NeoForge (3.6), the
code before it on 26.3 NeoForge 0.3. With it `stand-in-replaced`, `stand-in-handover`, `stand-in-jump`, `level-change`
and `quiet` held on 1.21.1 NeoForge with Sable three times and on 1.21.11 NeoForge, and `stand-in-replaced` and
`stand-in-handover` on 1.21.1 Fabric. `stand-in-jump`'s step back from a jump up failed twice on the code before the
stand-ins' changes, a channel 7 off settled from the sixth tick back on 1.21.1 NeoForge with Sable and 5 on 26.3
NeoForge, and held at the tip in every play.

## A crease pixel's normal, 29 and 30 Nov 2026

The pixel on a crease, where a floor meets a wall or two walls meet, took its normal from the shorter step to a
neighbour either side; the depth runs on unbroken there, so that step often crossed the crease and the pixel was shaded
by a blend of both faces, taken for no axis. Now a step goes to the side whose next two depths run straight on to the
pixel's own, within the bound a plane's depths keep there (docs/plan.md, Normals). This Mac's OpenGL, vsync off and
`maxFps` 260, each client alone behind the shared lock, a fresh flat world at midnight, the ticks frozen for stills;
before and after in one client of a measurement build whose play-test bits switch the normal and paint it.

Scenes, each lit by strips standing in over no light block so the lights are most of what shows: the strip room; the far
floor-wall seam of a closed room 5 wide, a red strip along the ceiling edge across from it (cove); a red strip on the
ceiling edge and a blue one on the floor edge of one wall (colours); a ceiling edge past the end of a white run, from
below, looking along it (run's end); white concrete steps and quartz slabs under a point before and above (steps); a
cyan strip inside white carpets at a wall's foot, its own thin blocks (own blocks); the graze pad of 29 November seen
level, down and low. Paint: the share of the frame on a block's face whose normal is not taken wholly for an axis,
before and after, at 1708 by 960 and 3400 by 1964, full resolution, 1.21.11 NeoForge and 1.21.1 NeoForge with Sable
2.0.6:

| Scene | 1.21.11, 1708 by 960 | 3400 by 1964 | 1.21.1 with Sable, 1708 by 960 |
|---|---|---|---|
| strip room | 0.285% to 0.004% | 0.143% to 0.002% | 0.284% to 0.003% |
| cove | 0.209% to 0.002% | 0.101% to 0.001% | 0.209% to 0.002% |
| colours | 0.292% to 0.001% | 0.144% to 0.001% | 0.292% to 0.001% |
| run's end | 0.212% to 0.001% | 0.105% to 0.001% | |
| steps | 0.382% to 0.005% | 0.192% to 0.002% | 0.382% to 0.005% |
| own blocks | 0.107% to 0.000% | 0.068% to 0.000% | 0.107% to 0.000% |
| graze pad | 0 to 0 | 0 to 0 | 0 to 0 |

The strip room ray-cast at 1708 by 960 with the shader's maths gave 0.284% and 0.002%. The pixels a light's own block
covers were the same before and after (107,407 at 1708 by 960 on 1.21.11), and the graze pad drew the same bytes both
ways. What the line looked like (red channel, or grey): the cove's far seam 84 between the floor's 71 and the wall's 54,
now 68; the ceiling past the run's end 107 against 40 to 50 either side, now 40; the strip room's seam 50,88,98 between
72,125,163 and 96,180,191, now 95,177,189; the steps' front edge 73,67,101 between the top's 93,71,86 and the front's
53,47,69, now the top's 89,69,84. Painted in these rooms, a plane's depths miss a straight line by 0 or 2 steps, none by
3; a crease's and an edge's by 8 or more (0.4 to 1% of a frame), and 4 or 6 at 0.02 to 0.5% of the strip room and the
far graze pad.

`seam`, new, closes a room 3 by 3 round the pad and stands a white strip in along the edge of its ceiling: before the
fix the far seam read 104 against the floor's 88 and the wall's 79 on 1.21.11 and 79 against 68 and 54 on 1.21.1 with
Sable, both failing; with it 80 against 88 and 79 on both.

Half against full, the scenes of 29 November shot as then with the fix's own build, the share of the frame apart by more
than 4 (the worst crop in brackets), on 1.21.11 and on 1.21.1 with Sable: at 1920 by 1080 the strip room 0.025% and
0.026% (0.026% on both on 29 November), thin 0.011% and 0.014%, graze 0.034% and 0.050% (0.095%), stairs 0.018% and
0.024%, mixed 0.002%, window, hall and pad 0; at 3400 by 1964 the room 0.018% on both (0.021%), the rest at most 0.041%
(0.123%). Every scene within the bar of 0.2%. The crease scenes above read 0 apart at half against full but the strip
room, 0.030%, as before the fix (0.031%).

The checks with the fix's own build at the dev window: `seam`, `surfaces`, `walls`, `texels`, `translucent-half`,
`hatching` (with every normal rebuilt 9.80%, 2.59% and 0.03% of the middle, past its bar of 2% at 23 and 45 blocks),
`sky-path`, `corner`, `cove`, `end`, `housing`, `stand-in-own-face`, `stand-in-first`, `turned-entity`, `tilted-entity`,
`dim-wall`, `owners-room` and `quiet` held on 1.21.11 NeoForge and on 1.21.1 NeoForge with Sable (there with every
normal rebuilt `hatching` read 8.86%, 2.23% and 0.02%; `seam` 80 against 88 and 79).

The pass in the measurement build's one client, read before, after, by a variant, by it again, after and before (the
variant reads the outer depths only where the pixel's own two neighbours do not run straight through it, and was no
cheaper), each scene placed afresh, 32 s untimed, 22 s timed, ms:

| Scene | 1.21.11 before | after | 1.21.1 with Sable before | after |
|---|---|---|---|---|
| strip room, 1708 by 960 | 4.17, 4.17 | 4.24, 4.26 | 4.07, 4.07 | 4.14, 4.13 |
| hall, 1708 by 960 | 4.97, 4.95 | 5.03, 5.05 | 4.78, 4.78 | 4.84, 4.87 |
| strip room, 3400 by 1964, half | 5.84, 5.79 | 6.00, 5.95 | 5.93, 5.94 | 6.10, 6.12 |
| hall, 3400 by 1964, half | 6.61, 6.63 | 6.82, 6.77 | 6.89, 6.89 | 7.07, 7.09 |

So the fix costs 0.06 to 0.08 ms at the dev window (2%) and 0.16 to 0.19 ms at 3400 by 1964 (3%) on both nodes: four
more depths read for each normal rebuilt, in the full pass and the composite.

The bound, 30 November. Exactly rounded reads miss a plane's line by 1 step at most, so 2 already meant more than
rounding. A paint of the measurement build gave, on each pixel, the larger side's miss on its worst axis and the plane's
slope (the smaller step either side, across and up summed), on the graze pad seen level, 10 degrees down and from 0.6
up, and on a wall 136 blocks long seen 75 degrees off its face from 1.5 blocks, at 1708 by 960 and 3400 by 1964, on
1.21.11 NeoForge and on 26.3 Fabric, whose depth is reversed and read as the float it is. Pixels within 3 of the
screen's edge, of an old blend or of a miss past 64 steps left out:

| Plane | slope, steps a pixel | 1.21.11, 99.9th percentile, most | 26.3 |
|---|---|---|---|
| floor, level, 1708 by 960 | 512 to 1,023 | 6.3, 8.5 | 5.2, 6.0 |
| floor, level, 3400 by 1964 | 256 to 511 | 4.0, 6.0 | 2.7, 3.8 |
| floor, 10 degrees down, 3400 by 1964 | 256 to 511 | 4.0, 8.1 | 2.7, 3.8 |
| floor, from 0.6 up, 1708 by 960 | 1,024 to 2,047 | 8.1, 10.3 | 7.7, 8.9 |
| wall, 1708 by 960 | 512 to 1,023 | 4.0, 8.5 | 3.8, 6.3 |
| wall, 3400 by 1964 | 256 to 511 | 4.0, 6.3 | 2.2, 4.2 |

The misses lie in rows along the blocks' edges, where one quad's plane meets the next, and grow with the slope, more
slowly than in proportion; a floor seen from one height slopes near the same at any distance. Past a flat 2: 1 to 4% of
a plane's pixels on 1.21.11, 0.1 to 3.5% on 26.3, and 9% of the strip room's at 3400 by 1964. Past 6 steps and a 128th
of the slope, the bound now: none on either node in any view, the closest 0.7 steps under it (8.1 at a slope of 361 on
the floor 10 degrees down). Of the crease pixels the old rule blended, the bound leaves to the shorter step those the
other face's plane passes within it: 0.7 to 2.4% in the strip room, the cove and the steps on 1.21.11 and 3 to 5% in the
rooms on 26.3, against 1.3 to 2.1% and 0.8 to 2.3% for a flat 2, which also left those whose own side missed past 2.

A plane's own pixels are taken wholly for its axis by both rules (the graze pad's floor: none either way; the wall: 5 of
1.6 million at 1708 by 960 by the new rule alone, at its foot), so where a plane's misses pass the bound and a pixel
takes the other step, or the shorter, it is shaded as before: a reading in the middle of a flat wall does not move by
the normal.

The fix with this bound, its measurement build in one client, 1.21.11 at 1708 by 960, the share of the frame taken for
no axis: the strip room 0.285% to 0.004%, the cove 0.209% to 0.003%, colours 0.292% to 0.002%, the run's end 0.212% to
0.002%, the steps 0.382% to 0.006%, own blocks 0.107% to 0.000%, the oblique wall to 0.001%, the graze pad 0 to 0, its
frame the same both ways; half against full 0 in every crease scene but the strip room, 0.030% as before. The pass, A B
B A in that client, the strip room: 4.32, 4.36 ms before against 4.34, 4.31 after at 1708 by 960, 5.96, 5.93 against
5.94, 5.96 at 3400 by 1964 at half, within the readings' spread. `seam`, `hatching` (every normal rebuilt 3.68% and
3.71% of the middle from 45 blocks), `corner` and `quiet` held on 1.21.11 NeoForge and 1.21.1 NeoForge with Sable, with
`cove`, `surfaces`, `texels`, `sky-path`, `translucent-half` and `walls` on 1.21.11; on 26.3 Fabric `seam` (79 against
88 and 79), `corner`, `cove`, `hatching`, `walls` and `quiet` held. Before the fix `seam` held on 26.3, 75 against 71
and 55. Two of `surfaces`' readings on 26.3 failed, a light fading in under the moon at full and at half: none of their
pixels apart, but the frame drawn by the settled stand-in shader, not the fading one, the fade not caught; that part of
`surfaces` was never played on 26.x before, and the normal does not pick the shader.

The subpixel bits, 30 November. Read from OpenGL as the first frame is readied (docs/plan.md, Normals), this Mac's
driver says 4, OpenGL's least, on 1.21.11 NeoForge, 1.21.1 NeoForge with Sable and 26.3 Fabric on OpenGL's device,
though its planes miss no more than corners snapped to a 256th of a pixel would (above). Taken at 4, the bound would be
6 steps and an eighth of the slope: of the crease pixels the old rule blended, as painted above, it would leave 1.5 to
3.6% to the shorter step in the strip room, the cove and the steps on 1.21.11 (0.7 to 2.3% at 8 bits) and 3.9 to 6.5% in
the rooms on 26.3 (2.9 to 5.3%). So a reading of 4 is taken as saying nothing, and 8 are assumed. Played taking 4 as
said: `seam` (80 against 88 and 79), `hatching` (every normal rebuilt 3.41% and 3.70% of the middle) and `quiet` held on
1.21.11, `seam` and `quiet` on 1.21.1 with Sable (80 against 88 and 79) and on 26.3 (53 against 71 and 55); the status
said `GPU: subpixel bits 4; depth 32 bits, float` on 1.21.1, `depth format D32_FLOAT` on 26.3 and `depth unknown` on
1.21.11, whose dev run wraps every texture for NeoForge's validation (it names the game's format there now). Played
taking 4 as saying nothing, on 1.21.11: `seam` (80 against 88 and 79) and `quiet` held, and the status said `GPU:
subpixel bits 8, assumed (driver says 4); depth format DEPTH32`.

Not measured: Fabric but 26.3, and 26.x but its checks; a GPU other than this Mac's, whose depth may be worked out less
exactly and so leave more crease pixels to the shorter step; a device that cannot say its subpixel bits, as Vulkan's,
where 8 are assumed; the scenes of 29 November half against full with the final bound (the strip room's crease scene
reads as before); the share of the frame half the resolution leaves to the fill.

## A fading frame's surface to the bit, 30 Nov 2026

`surfaces` read one pixel a code apart now and then under the moon, the strip held fading, the surface worked out once
against for each light (d0433bcb, one of two runs; a6b49960, a smoke). Why, and the fix (docs/plan.md 5). 1.21.11
NeoForge, this Mac's OpenGL, each client alone behind the shared lock.

Cause. Scratch include files painted in red a byte folded from a value's float bits, so a value a bit apart shows,
swapped into one client and loaded again (`luminel:packs reload`), `surfaces` played with each. Counts are of the
check's screenshots, whose filter spreads a pixel to its neighbours; none is none. Pixels apart, the per-light
variant against the stand-in variant, the strip fading, in the dark at full resolution:

| Painted | apart |
|---|---|
| the frame as written | 4,213, and 4,074 and 4,076 in a second turn (under the moon 11,985 and 12,188) |
| the pixel before the fade's mix; the pixel without the strips (`without`) | 0; 22,394 |
| the surface after the walk; the re-grow's surface; the sky's part | 0; 0; 0 |
| the lights' sum after the walk; the re-grow's sum; the base | 0; 99,556; 0 |
| any frame not fading, under the moon and in the dark | 0 |

Only the fading frame's re-grow of the lights not standing in differs: each such light is multiplied by the surface and
the headroom, and the compiler rounds that product a bit apart where its loop may write the surface (the per-light
variant) from where it cannot (the stand-in variant). The surface itself never differs; a build that only kept the
per-light variant from working it out again in this scene still read 3,636 apart. The fix (6930ad8f): the per-light
variant works the surface out first as the stand-in variant does, again only for a light whose lightmap texel or ship
changes it (`surfaceKey`, not the stand-in marks in w), and where none did re-grows by the stand-in variant's own code
in a loop that never writes it. The same paint read none apart in either fading frame, under the moon or in the dark,
nor in any other.

Played, `surfaces`, each run eight readings (under the moon and in the dark, still and fading, full and half):

| Build | runs | readings apart |
|---|---|---|
| a6b49960, a fresh client each, two turns | 2 | none |
| the fix (2d299a9c, before the rebase), a fresh client | 6 | none |
| a6b49960's include file loaded into the fix's client | 6 | none |
| the fix's include file loaded into a6b49960's client, the second run after the load | 1 | none |
| the fix, 1.21.1 NeoForge with Sable | 1 | none |
| the fix rebased on e207fac0 (132512eb), a fresh client | 1 | none |

Main read none apart in its eight runs here: the code apart comes now and then, which the paint shows the cause of and
these runs cannot. `sky-path` (four readings) and `stand-in-handover` (three rounds) held with the fix.

The fade caught. Placed a tick before the pause, the strip had faded in whole in every first run after a pack reload,
and on 26.3 Fabric from a fresh client: the fading shader's first compile stalls the frame. `surfaces` now asks the
status whether the paused frame is drawn fading and places the strip again where not, up to three times (132512eb):
every run since caught it, the six with main's include file loaded afresh among them. 26.3 not played since.

Cost. The per-light variant timed in one client, a6b49960's include file and the fix's loaded in turn, A B B A at the
dev window (1708 by 960, shaded at full) and B A A B at 3400 by 1964 (half drawn), each reading 32 s untimed, then 22 s
timed, vsync off and `maxFps` 260: the floor at reach 6, held to the per-light variant (`luminel:surfaces each`), whose
pixels all show their lights alike, and the wide mixed pad, which draws by it on its own. The pass, ms:

| 1.21.11 NeoForge | a6b49960 | fix | against |
|---|---|---|---|
| 1708 by 960, floor, reach 6 | 9.54, 9.53 | 9.64, 9.67 | 1.013 |
| 1708 by 960, wide mixed pad | 5.55, 5.63 | 5.47, 5.66 | 0.997 |
| 3400 by 1964, floor, reach 6 | 11.49, 11.49 | 11.72, 11.67 | 1.017 |
| 3400 by 1964, wide mixed pad | 7.47, 7.50 | 7.37, 7.42 | 0.988 |

A pixel whose lights show alike pays for the surface worked out before the walk, a seventieth; where lights hang in
other light it is worked out again less (the key leaves out the stand-in marks), and the pad takes as long or less.
The stand-in variant, which draws a frame whose lights show alike, is as it was.

The stray settled frame of `stand-in-handover`, in a round of most smokes: a frame by which the watched strip had faded
in whole, drawn by the fading variant. The variant is chosen (`DepthLights.standInShading`) from the very lights
`LuminelClient` hands the watcher a few lines before in the same frame, fading where any light placed standing in has
a fade under 1, a field set once a frame; the take-over plays no part. So such a frame needs another light standing in
fading then, or the pairing of each frame with the shader the next row names off by a pass. With every row dumped, 9
rounds played alone (about 56 frames each) and 6 in two plays of the sequence it failed in (`translucent-skip`,
`glass`, `water`, `pushed-glass`, `translucent-half`, `overlay`, `overlay-flush`, then it; 118 to 123 frames each),
1.21.11 NeoForge, a6b49960 and the rebased fix: none amiss, every row one light and one pass after the last. Not
reproduced, so left as it is; a round amiss now names each such frame's lights and the passes since the frame before
(7aabbbc6), which tells the two apart. Not played on 1.21.1 with Sable.

Not measured: the per-light variant's cost on 1.21.1 or 26.x; the paint on 1.21.1 or 26.x; a pixel past 40 blocks lit
by lights in different light, which the paint did not cover.

## A frame split by distance, its near pixels drawn once, 30 Nov 2026

A consumer counted its scenes' frames by shader: a lit house seen from 30 blocks or more drew all of them by the
per-light variant, its haze scene 54%. Far lights in other light whose boxes meet send the whole frame there, its near
pixels too, though a light's own light changes a surface only past 40 blocks and aboard a ship (docs/plan.md 5, "A frame
whose far lights keep it per light draws its near pixels once").

What it could save, first: three scenes lit near with a far site in view, two points of reach 8 some 50 blocks ahead,
one over a light block of level 15 and one 3,3 blocks off it in 9, so players' frames all take the per-light variant:
the strip room from inside (roomfar), the hall from its south end (hallfar) and the floor at reach 6 less two strips
seen across from its south edge 2.5 up (floorfar). Every frame held to the per-light variant (`luminel:surfaces each`)
against the once variant over the whole frame (a measurement build's `whole`, wrong past 40 blocks but as dear), in one
client each node, each placed afresh, 32 s untimed, the status, 22 s timed, the status again, at the dev window (1708 by
960) each, once, once, each and at 3400 by 1964, where half the resolution is drawn, once, each, each, once; this Mac's
OpenGL, vsync off, `maxFps` 260, the client alone behind the shared lock, the load average 3 to 7. The pass, ms:

| 1.21.11 NeoForge | per light | once | against | 3400 by 1964, per light | once | against |
|---|---|---|---|---|---|---|
| roomfar | 5.29, 5.31 | 4.68, 4.71 | 0.89 | 7.25, 7.26 | 6.63, 6.57 | 0.91 |
| hallfar | 5.91, 5.90 | 5.26, 5.26 | 0.89 | 7.96, 7.97 | 7.33, 7.35 | 0.92 |
| floorfar | 4.90, 4.82 | 4.30, 4.18 | 0.87 | 5.98, 5.98 | 5.50, 5.41 | 0.91 |

| 1.21.1 NeoForge with Sable | per light | once | against | 3400 by 1964, per light | once | against |
|---|---|---|---|---|---|---|
| roomfar | 5.09, 5.08 | 4.58, 4.58 | 0.90 | 7.02, 7.00 | 6.83, 6.87 | 0.98 |
| hallfar | 5.82, 5.79 | 5.25, 5.24 | 0.90 | 7.75, 7.74 | 7.65, 7.65 | 0.99 |
| floorfar | 4.86, 4.76 | 4.27, 4.28 | 0.89 | 5.93, 5.94 | 5.85, 5.79 | 0.98 |

So 0.5 to 0.65 ms at the dev window on both nodes, and at 3400 by 1964 0.52 to 0.65 on 1.21.11 and 0.10 to 0.16 on
1.21.1, before what marking the near pixels and a second draw would cost.

The split as it lands marks the near pixels by their quad's depth: from 1.21.11 the near draw's quad lies at 0.25 in
normalised device coordinates against the quad's 0.5 (`SPLIT_NEAR`), and 1.21.1 draws it in the depth range 0.25 to
0.25, so no shader writes a depth. A first build had the once variant write gl_FragDepth 0 in every frame; on this Mac
its once variant drew frames alike in 0.96 to 0.98 of origin/main's time, which went with the depth write, and so it
split 0.1 to 0.25 ms quicker than the build that lands.

Timed the same way, each node's scenes in one client, players' frames (split) against every frame per light, which is
how origin/main draws these scenes; and a scene alike, drawn once throughout either way, by the branch's
depth_lights.glsl against origin/main's, loaded in turn (`luminel:packs reload`), branch, main, main, branch at the dev
window and the reverse at 3400 by 1964; the readings kept with the machine's load over a minute 3 to 7, those timed
again each waiting for it to fall under 8. The pass, ms:

| 1.21.11 NeoForge | per light | split | against | 3400 by 1964, per light | split | against |
|---|---|---|---|---|---|---|
| roomfar | 5.26, 5.31 | 4.69, 4.72 | 0.89 | 7.60, 7.57 | 7.30, 7.00 | 0.94 |
| hallfar | 5.91, 5.93 | 5.37, 5.40 | 0.91 | 8.12, 7.98 | 7.86, 7.70 | 0.97 |
| floorfar | 4.90, 4.80 | 4.26, 4.25 | 0.88 | 5.97, 5.97 | 5.59, 5.44 | 0.92 |
| room, alike: main against branch | 4.75, 4.79 | 4.76, 4.75 | 1.00 | 6.77, 6.91 | 6.76, 6.82 | 0.99 |

| 1.21.1 NeoForge with Sable | per light | split | against | 3400 by 1964, per light | split | against |
|---|---|---|---|---|---|---|
| roomfar | 5.14, 5.13 | 4.45, 4.45 | 0.87 | 7.02, 7.05 | 6.89, 6.85 | 0.98 |
| hallfar | 5.84, 5.84 | 5.22, 5.24 | 0.90 | 7.76, 7.78 | 7.74, 7.73 | 1.00 |
| floorfar | 4.92, 4.83 | 4.24, 4.22 | 0.87 | 5.94, 5.95 | 5.96, 5.88 | 1.00 |
| room, alike: main against branch | 4.58, 4.64 | 4.59, 4.60 | 1.00 | 6.83, 7.09 | 6.82, 6.87 | 0.98 |

Loads from elsewhere of up to 190 came on four times across these runs, about an hour apart; the readings they reached
were timed again in clients of their own, 1.21.11's dev window and 1.21.1's hallfar, floorfar and room at 3400 by 1964.
A third 1.21.11 client at 3400 by 1964, in part loaded, read roomfar 7.27 and 7.22 per light against 6.66 and 7.00 split
(0.94) and the room alike 6.82 and 6.85 on origin/main's shader against 6.88 and 6.92 on the branch's (1.01).

So the split saves 0.54 to 0.60 ms at the dev window on 1.21.11 and 0.61 to 0.69 on 1.21.1, near all the first readings
found; at 3400 by 1964 0.27 to 0.46 on 1.21.11, of the 0.52 to 0.65 found, and 0.03 to 0.17 on 1.21.1, of 0.10 to 0.16:
there the marks and the second draw seem to take back up to a third of a millisecond on 1.21.11 and a tenth on 1.21.1,
read across clients. A frame alike takes 0.98 to 1.01 of origin/main's pass: asking each pixel's distance costs nothing
measured.

Picture: `surfaces` gains a far patch under the moon, 42 to 50 blocks off, lit by two points hanging in light of level
15 and 11 whose reach meets, beside the pad lit near, the game paused so the patch's game light holds still. 1.21.11
NeoForge: drawn split against every frame per light, none of the still pixels apart at full or half the resolution;
drawn by the once variant throughout, 364 apart by up to 6. With the shader's radius moved from 39 to 44 blocks, loaded
again in the same client, the split reads 37 pixels apart at full and 17 at half, by 1; at 60, 364 and 378 by up to 6.
1.21.1 NeoForge with Sable, its Veil writing every shader again: none apart split, 354 apart by up to 3 once throughout;
at 44 blocks 31 and 11 apart by 1, at 60 344 and 354 by up to 3. The first build read alike.

Played: on the first build before its rebase onto e207fac0, 1.21.11 NeoForge: `surfaces`, `stand-in`, `stand-in-fade`,
`stand-in-handover`, `stand-in-relit`, `dim-room`, `own-glow`, `hall`, `gradient-stands-in`, `wall-gradient`,
`moon-gate`, `sky-path`, `z-bins`, `texels`, `glass-stand-in`, `translucent-half`, `colours`, `strip-room` and `quiet`:
every one held; 1.21.1 NeoForge with Sable, the same and `ship-light` and `ship-cabin`, whose lights aboard a ship keep
their frames per light throughout: all held but `stand-in-handover`, one settled frame of 85 in its second round drawn
by the fading variant, as on 27 and 28 November, its spot level throughout; a frame of it holds no far light, so none is
split. Rebased, `surfaces`, `stand-in`, `hall` and `quiet` on both nodes: all held. The build marked by its quad's
depth, the same on both: all held but `surfaces`' strip fading in under the moon, its frame read after the fade had
ended (0 pixels apart, the shader named without `fading`), the 5-minute load 11 to 16, as in the radius-moved runs once
the resources had been loaded again; nothing here touches a fade. Rebased onto 9f3f175a, whose `surfaces` places its
fading strip again where the fade got away, the same on both nodes: every one held, the far patch none apart split and
354 apart once throughout.

Not measured: the GPU's time anywhere but this Mac's, where the per-light draw's early depth test against the marks may
cost more or less; Fabric and 26.x, timed or played; the consumer's own scenes.

## Lights kept by place, and a segment set the other way round, 30 Nov 2026

A consumer's runs keyed each piece by its ends, rounded to a 64th, put least first, the light turned to match. Luminel
now keys a light by where it lies (`LightKey`, `setByPlace`), and keeps a segment set the other way round the way it
lay, its colours with its ends (docs/plan.md 3, lights kept by place, 0.1.0-alpha.25).

`stand-in-keyed` passes its strip by place too: four passes, the second group giving the strip's ends from its far
corner, the other way round and some coordinates apart in their last bits (`-10.000000000000002`,
`-59.959999999999994`), each read every frame for 20 ticks against the two settled:

| Node | by key | by place, far corner, other way round | by index |
|---|---|---|---|
| 1.21.11 NeoForge | none of 92 to 98 frames off by more than 5, 2.4 at most | none of 99 to 103, 2.0 at most | 16 and 15 of 101 and 99, 46.7 and 50.3 over |
| 1.21.1 NeoForge with Sable | none of 104 to 107, 1.1 at most | none of 106 and 107, 2.2 at most | 16 of 106 and 107, 48.6 and 49.4 over |

`segment-turned` sets a strip running from red to blue again the other way round in its smooth group, four times, and
has `luminel:watch` record every frame from each set at its west end. Without the registry keeping a segment's way
round (the branch with f7c0ec4b reverted), on 1.21.11 NeoForge it failed: 5 or 6 frames of 61 to 78 each round handed
the west end blue, easing back to red over the tick (`0500fa@0.02 2e00d1@0.18 61009e@0.38 8f0070@0.56 b80047@0.72
e60019@0.90`). With it, none of 61 to 77 on 1.21.11 NeoForge and on 1.21.1 NeoForge with Sable. The same swap read by
luma a frame, or by colour a sample a tick, moved the pad by 2 at most, as the red and the blue end light it nearly
alike in luma and a tick's sample comes late in the tick: those readings held either way, so the check reads what is
handed.

With it `smooth`, `stand-in-handover` and `stand-in-replaced` held on both nodes, as did `stand-in-keyed`'s switch-dark
and take-over steps. Readings made from 17:19 to 17:22, while another agent's Gradle build ran, were played again
after. `SetCostTest`, one group setting 4,096 lights each tick: by record keys from a map built each tick 148 ns and
220 bytes a light, by place from lights built each tick 73 ns and 204 bytes, by place from lights kept 63 ns and 56.

Not played: Fabric and 26.x, Veil and shader packs, and the consumer's own scenes.

## A run lengthened over a block placed in its tick, 30 Nov 2026

A consumer extends a run by placing a strip beside it and lengthening the run's light over the new block in the same
tick. A probe found the floor just past the new end 7 to 8 luma low for one frame on every node and way it tried. The
light's new end was drawn a frame before the game swapped in the new block's section; a light standing in now moves
as the terrain shows the blocks it comes to lie in or leaves (`render/HeldEnds`, docs/plan.md 5).

What that frame drew, from a probe on 1.21.1 Fabric and 1.21.11 NeoForge (the jump check's red strip, 0.3 spot, two
rounds each), read every frame:

- The same strip lengthened over the placed block but not standing in read +4 to +6 at the first frame and +16 to +18
  from the second: the picture showed the new block's light only from the second frame.
- Standing in, luminel:watch as the first frame was drawn: the strip handed standing in for 6 blocks, taken over 1.00,
  the second texture handed, the stand-in shader; the first grid's change of light waiting in 6 to 8 sections, no
  build of them in hand yet; the stand-ins standing in for the 5 blocks before, one block change waiting. A frame on,
  4 to 7 builds in hand, 6 blocks stood in for; two frames on, nothing waiting.
- The strip lengthened over a light block of level 0, which gives no light, settled 7 lower (the first probe), as that
  frame read.

So the frame was the lengthened strip over a picture and textures without the new block's light: nothing was taken
out that the first texture lacked, and it was not drawn plainly. Nearer the floor past its new end, it took more of the
run's own warm light out there and left none of the new block's to recolour. Shortened off a block put out in the
tick, it read 6 to 7.5 over the strip before for a frame, the picture still showing the block.

`stand-in-lengthened` stands the stand-in check's light-blue strip in over five light blocks, places a sixth past its
east end and lengthens the strip over it in one call, by key into the other group, in its own group and by its handle,
three rounds each, and by key shortens it off that block put out; the spot half a block past the longer end is read
every frame for 20 ticks against the strip settled before and after. The frame after the change, under the lower of
the two (over the higher, shortened), and with the fix the most any frame strayed past either:

| Node | way | before the fix | with it |
|---|---|---|---|
| 1.21.1 Fabric | by key | 8.4, 8.9, 10.1 under | 3.3 under at most |
| | in its own group | 9.4, 11.3, 9.0 under | 2.8 over |
| | by its handle | 10.9, 9.4, 9.2 under | 1.9 under, 1.8 over |
| | shortened by key | 8.4, 8.8, 8.6 over | 1.4 under |
| 1.21.11 NeoForge | by key | 9.2, 7.8, 8.4 under | 2.9 under, 1.7 over |
| | in its own group | 8.9, 8.2, 9.8 under | 1.2 over, 1.0 under |
| | by its handle | 8.5, 10.2, 8.1 under | 1.8 over |
| | shortened by key | 8.8, 6.1, 8.8 over | 2.1 over, 1.4 under |

With the fix the watch marks exactly one frame held in each of the 24 rounds, the one after the change; the rest read
settled from it, as before.

With the fix, on 1.21.11 NeoForge, 1.21.1 NeoForge with Sable and 26.3 Fabric, `stand-in-keyed`, `stand-in-relit`,
`stand-in-handover`, `stand-in-replaced`, `segment-turned`, `smooth` and `quiet` held, and `stand-in-keyed` and
`stand-in-lengthened` under Semi Blocking on both NeoForge nodes. `stand-in-lengthened` held everywhere too: its strip
held one frame each round on 1.21.11 and 1.21.1, none under Semi Blocking, whose player's own change is built at once,
and two on 26.3, which begins a frame's builds once it is drawn. The worst frame of each:

| Node | keyed by key / place | switch-dark over lit / under dark | take-over over / under | relit over | lengthened |
|---|---|---|---|---|---|
| 1.21.11 NeoForge | 2.5 / 1.8 | -2.1 to -3.4 / 0.0 | 1.5 / 1.7 | 2.2 | 2.4 |
| 1.21.11 NeoForge, Semi Blocking | 2.3 / 1.7 | -35.4 to -36.2 / 4.3 to 4.7 | 3.9 / 2.5 | not played | 2.8 |
| 1.21.1 NeoForge with Sable | 1.9 / 1.1 | -1.8 to -2.8 / 0.0 | 2.2 / 2.4 | 3.4 | 1.8 |
| 1.21.1 NeoForge with Sable, Semi Blocking | 1.8 / 1.3 | -30.1 to -31.3 / 0.0 | 1.5 / 1.3 | not played | 4.2 |
| 26.3 Fabric | 1.7 / 2.6 | -1.4 to -3.3 / 0.0 | 2.3 / 2.3 | 3.7 | 1.9 |

The first Semi Blocking play on 1.21.11 read the switch-dark's first frame 4.3 to 4.7 under dark and the brighter
take-over 3.3 to 3.9 over, within STILL but more than main had read there on 29 November (0.0 and 1.5). No light moves
in either step and the watch marked none held, so HeldEnds draws them as before. Main, played first in the next turn,
read 0.0 and 1.3; then, as the first plays of another, the branch, main and the branch again read 0.0 under dark and
1.7, 2.4 and 1.8 at most on any take-over. Each world's spawn moves the scene (the first play's strip lay at z -17.5,
the others at -29.5, -28.5, -23.5 and -16.5): not seen again, and not found.

`HeldEndsTest` holds the rule (a run lengthened or shortened over a block not shown yet drawn where it was until it is,
and a light moved within its blocks, new, not standing in or gone drawn where set), and `StandInsKeptTest` a lamp lit
showing its light once its own section shows it, whatever the sections round it.

Not played: `stand-in-lengthened` on 26.3 without the fix, so whether its two frames dipped there is not known; 26.1
and 26.2; Sodium (no swap seen, so a change shows a frame later and the light is held that frame), Iris and Veil; a run
lengthened by more than one block or across sections; and the consumer's own scenes.

## A run lengthened over two blocks and across a section border, and how long a light is held, 1 Dec 2026

After a consumer's review, `stand-in-lengthened` gained two ways, by key, three rounds each: the strip lengthened over
two light blocks placed at once (`luminel:light`'s new `placeto`), and over one placed across the section border along
x nearest the pad's centre, the strip west of it, as every sixteenth block of a run lies. Played first with the
earlier ways' light blocks left lit, the border way's scene, a few blocks from the pad's centre, read under the centre's
run and never dipped; each way now clears the scenes before it, and these readings are from then. Without the hold
(HeldEnds never holding, the rest as the branch), the frame after the change under the lower of the strip before and
after, and with it the most any frame strayed past either:

| Node | way | without the hold | with it |
|---|---|---|---|
| 1.21.11 NeoForge | by two blocks | 11.8, 11.5, 13.3 under | 1.6 over |
| | across a section border | 6.5, 9.3, 7.8 under | 2.4 over |
| 1.21.1 Fabric | by two blocks | 14.0, 11.3, 13.7 under | 2.7 over, 1.3 under |
| | across a section border | 10.4, 9.3, 10.5 under | 0.6 over, 0.4 under |

The earlier four ways read as before both ways (without it 7.8 to 11.6 under, shortened 6.9 to 8.8 over; with it 3.1
at most), and the watch marked one frame held in each of the 36 rounds with the hold. Two units pin how long a light
is held (`StandInsKeptTest`): over a lamp lit whose section's build is in hand and never swapped in, every frame until
TerrainShown's longest wait, a second (63 frames of 16 ms), and let go at it; with no build of the section begun, as
for one out of sight behind the player, one frame, let go two frames on.

Not played: a run lengthened across a section border along z or y, and over more than two blocks at once.

## A run's joints and ends, 1 Dec 2026

A consumer's LED strips, each run one light standing in along thin blocks that give off light, showed a thin line
across the run at every block joint, darker and more saturated than the strip: 249 23 51 against its 249 47 63. The
face of a light's own block takes nothing from a light standing in, but whether the light lay in a pixel's block was
asked of its nearest point alone, a 64th inside: at a joint or a run's end that point lies on the border, so within a
64th of it the strip's own face was relit. Now a light lies in every block its stretch passes through a 64th inside,
and the step on along the view ray that finds a pixel's block is 32 steps of a 24-bit depth there, at most the 64th it
was (docs/plan.md 5).

`stand-in-joints` lays on the pad two runs of white carpets with light blocks of level 12 among them, `CCLCC` under
one light and `LCCL` under two pieces meeting at the middle joint, and a piece running diagonally over three cells by
two (a light block at either end, the carpet it crosses, an empty block), each lying inside the carpets a 32nd over the
pad, light blue (60C8FF), reach 12, standing in. With the camera 2.5 blocks over each scene it reads the carpets' tops
at their middles and a 128th in from every joint and end, and on the diagonal piece's carpet by the piece and in the
corner whose nearest point of it lies in the empty block, against the game's light alone: a face of the light's own
block must read as by that light, within STILL, as the middles do. The pad beside each run, the pad in the empty block
and a carpet the piece passes by must take the light's blue, by LIT. The most a channel moved, middles and the rest:

| Node | one light | two pieces | diagonal |
|---|---|---|---|
| 1.21.11 NeoForge, main | 0, 85 | 1, 85 | 1, 90 |
| 1.21.11 NeoForge, main, half the resolution | 1, 84 | 1, 85 | 1, 89 |
| 1.21.11 NeoForge, the stretch alone | 1 to 2, 74 to 77 (the ends) | 0 to 1, 0 to 1 | 0 to 2, 0 to 2 |
| 1.21.11 NeoForge | 0, 0 | 1, 1 | 3, 2 |
| 1.21.11 NeoForge, half the resolution | 0, 1 | 0, 0 | 3, 3 |
| 1.21.1 Fabric, main | 0, 77 | 1, 78 | 0, 80 |
| 1.21.1 Fabric | 3, 3 | 0, 0 | 1, 1 |
| 26.3 Fabric, main | 0, 85 | 1, 86 | 1, 91 |
| 26.3 Fabric | 1, 1 | 1, 2 | 1, 1 |

On main a joint read 190 166 164 by the game's light alone and 113 165 242 with the strip, the run's end 176 152 153 and
107 154 228; the screenshot of the diagonal piece showed its carpet kept only in a band along the piece, the rest blue.
Main is origin/main's two include files loaded into the same client (`luminel:packs reload`). "The stretch alone" kept
the 64th step along the view ray: seen from over the run's middle, it carried a pixel by either end into the block past
it. The pads and the carpet passed by took +84 to +123, and the pieces stood in for 1, 1, 1 and 2 light blocks.

`OwnBlockTest` mirrors the shader's test and holds it to a consumer's shapes (pieces meeting end to end on a border, a
run's ends, a bend, inside and outside corners, a corner strip's light a quarter block out of its edge, pieces joined
diagonally across cells, a run on a wall) seen from 1 to 20 blocks, straight on and askew, each pixel's depth 5 steps
off either way, and to a block's edge whose normal is the next face's: every face of the light's blocks is its own and
the floor and wall they lie on never, but within a pixel of where that changes. With the old 64th step 8 of its cases
fail, with a step of nothing 2, and main's shader fails it.

With the fix, on each node: `stand-in`, `stand-in-own-face` (the carpet's top 199 180 175 alone, 199 180 175 at full,
197 177 173 at half on 1.21.11), `own-glow` (tops moved 0), `stand-in-first` (the icing within 1 of its own),
`stand-in-dim`, `stand-in-glow-text`, `stand-in-item`, `stand-in-facing`, `stand-in-graze`, `wall-gradient`, `seam`,
`corner`, `end`, `housing`, `cove`, `stand-in-handover`, `stand-in-keyed`, `strip-room` and `quiet` held on 1.21.11
NeoForge, 1.21.1 Fabric and 26.3 Fabric, where the pass goes untimed and `strip-room` skips its cost.

The pixels the shader takes for a light's own block, painted magenta by a scratch include in the same client: a strip
inside five white carpets at a wall's foot (40E0FF, standing in over no light block), seen from 2.6 blocks off at 512
by 288, read 19,872 pixels on main, the carpets with a line left out at every joint and at both ends, as the consumer
saw, and 21,020 with the fix, the whole run; the wall and the floor none either way. The strip room, whose strips lie
in light blocks showing no face: none either way.

Cost, on 1.21.11 NeoForge at the dev window (1708 by 960, shaded at full), vsync off and `maxFps` 260, in one client:
origin/main's include files and the fix's loaded in turn (`luminel:packs reload`), A B B A, the status asked every 5 s
from each switch, as macOS times the pass only for 30 s after one, and read 34 and 64 s after it; each switch waited
for the machine's load over a minute to fall under 8. The floor of loose strips (25 November) at reach 6 and 12, and
the strip room. The pass, ms:

| Scene | main | fix | against |
|---|---|---|---|
| floor, reach 6 | 8.47, 8.46; 8.49, 8.49 | 9.51, 9.53; 9.52, 9.55 | 1.12 |
| floor, reach 12 | 19.88, 19.85; 19.94, 19.90 | 21.85, 21.89; 21.94, 21.99 | 1.10 |
| strip room | 4.66, 4.66; 4.66, 4.68 | 5.22, 5.23; 5.16, 5.16 | 1.11 |

Left out, the look for a light's own block had saved 0.93 of the floor at reach 6 and 0.94 to 0.95 at 12 (26 and 28
November); it now costs about two and a half times that. Where it goes, each variant timed between main's and the fix's
readings in the same client, the floor at reach 6: the stretch with the old 64th step 9.53 to 9.55, so the step costs
nothing; the thin model's block found only behind the face and the block's axes tried before the crossed ones 9.59 to
9.61 (the strip room 5.16 to 5.17); the pixel's two blocks found once before the walk 9.35; that, with the world axis
nearest the face's normal tried first, which beside a strip parts the light from both blocks, 9.37 to 9.38; the look in
a walk of its own after the sums 9.73 (the strip room 5.05 to 5.09); in a noisier run, the stretch handed over as its
middle and half its way as the fix, and that walk with the blocks found once dearer still. An ask is rare, yet every
variant holding the test in the walk costs within a sixth of the fix: this Mac's GPU keeps fewer pixels at work the more
a pixel holds through its walk (26 and 28 November), and the test's arithmetic is not what costs. The 26.x nodes go
untimed here.

Not played: the consumer's own strips, corners and diagonal pieces in game (the unit holds those shapes); NeoForge
1.21.1 and 26.x but 26.3 Fabric; Sodium, Iris and Veil; the cost on another GPU or at half the resolution. A piece
joined across an outside corner cuts the block it wraps and so lies in it: all that block's faces now keep the game's
light, where before those its nearest point fell inside did. Within a pixel of a run's end, the depth's error and the
step can still take a pixel for the block past.

## A light's own block looked up once a pixel, 1 Dec 2026

The look for a light's own block ran in the walk of a pixel's lights, a light at a time, and since the run's joints and
ends (above) it cost a stand-in frame about a ninth. It now reads a table the CPU writes each frame of the blocks the
lights standing in lie in (`render/OwnBlocks`, docs/plan.md 5): the walk loses the test.

With it, on 1.21.11 NeoForge, 1.21.1 Fabric and 26.3 Fabric: `stand-in`, `stand-in-joints` (the middles and the rest
moved 0 to 2 in a channel, as before), `stand-in-own-face` (the carpet's top 197 178 174 alone, 196 176 172 at full,
198 178 174 at half on 1.21.11), `own-glow` (tops moved 0), `stand-in-first` (the icing within 2 of its own),
`stand-in-dim`, `stand-in-glow-text`, `stand-in-item`, `stand-in-facing`, `stand-in-graze`, `wall-gradient`, `seam`,
`corner`, `end`, `housing`, `cove`, `stand-in-handover`, `stand-in-keyed`, `stand-in-lengthened`, `fades`,
`stand-in-fade`, `stand-in-jump`, `surfaces`, `strip-room` and `quiet` held, and `stand-in-joints` and
`stand-in-own-face` at half the resolution too; on 26.3, where the pass goes untimed, `strip-room` skips its cost.

The pixels each shader takes for a light's own block, painted magenta by the scratch include of the joints entry, the
includes of origin/main (7ea41213), of joint-line (ca1285b8) and of the table swapped into one client of the table's
build (`luminel:packs reload`), at 512 by 288:

| Scene | main | joint-line | table | apart |
|---|---|---|---|---|
| the joints entry's strip in carpets at a wall's foot | 19,872 | 21,020 | 21,020 | 0 |
| runs as `stand-in-joints` lays them, and its diagonal piece | 12,728 | 15,923 | 15,923 | 0 |
| strips an eighth over, a 32nd inside and up through carpets, a point over a cake | 11,533 | 18,714 | 18,713 | 1 |
| the strip room | 0 | 0 | 0 | 0 |
| the floor of loose strips | 0 | 0 | 0 | 0 |

At 1280 by 719 the joints scene read 102,324 and 102,322 and the third 120,944 and 120,939, each apart only in
joint-line's: corner pixels on a block's outline against what lies behind it, whose normal, rebuilt from the depth, tips
between faces with the shader's rounding; a corner pixel on no light's block in either moved 31 there too. The unpainted
pictures, joint-line's against the table's, moved at most 6 elsewhere, as either shader's did shot twice: the strip room
6 against 2 to 6, the joints scene 6 against 4 to 6.

Cost, as the joints entry timed it: one client (the table's build, whose CPU builds the table whichever include files
are loaded; the pass is the GPU's time), origin/main's, joint-line's and the table's include files in turn, A B C C B
A, the status read 34 and 64 s after each switch, each switch waiting for the machine's load over a minute to fall
under 8; no other client ran. The pass, ms:

| Scene | main | joint-line | table | table against main |
|---|---|---|---|---|
| floor, reach 6 | 8.47, 8.45; 8.48, 8.45 | 9.50, 9.48; 10.89 (load 8.0), 9.48 | 8.47, 8.67; 9.02, 8.91 | 1.04 |
| floor, reach 6, a turn later | 8.53, 8.55; 8.53, 8.50 | | 8.29, 8.33; 8.33, 8.33 | 0.98 |
| floor, reach 12 | 19.89, 19.87; 19.88, 19.88 | 21.86, 21.84; 21.87, 21.90 | 19.24, 19.18; 19.22, 19.19 | 0.97 |
| strip room | 4.65, 4.67; 4.66, 4.67 | 5.15, 5.12; 5.13, 5.14 | 4.66, 4.65 (load 9.6); 4.65, 4.64 | 1.00 |

Where the rest goes, a turn later, each between those readings of main and the table in the same client, A B C D D C B
A: the look left out altogether (not exact) 8.43, 8.68; 7.93, 7.93 at reach 6 and 18.86, 18.77; 18.83, 18.78 at 12; the
table looked up after the walk 8.91, 8.81; 8.33, 8.31 and 19.20, 19.16; 19.17, 19.21; its first slot read alone (not
exact) 8.63, 8.46; 8.32, 8.27; the table itself 19.22, 19.23; 19.24, 19.25 at 12. At reach 6 each load of a shader but
main's read at one of two levels about 0.4 ms apart, main's always at one: so the floor at reach 6 is the table against
main within that, at 12 it is 0.97. The lookup costs 0.3 to 0.4 ms of the floor against no look at all, its loop nothing
(one slot reads alike), and after the walk it saves nothing.

The CPU's draw, building the table among the rest, read 0.96 to 1.16 ms a frame on the floor at reach 6 with the
table's includes and 0.97 to 1.10 with main's, 3.42 to 3.70 against 3.74 to 4.05 at 12.

Not played: the consumer's own strips in game; NeoForge 1.21.1 and 26.x but 26.3 Fabric; Sodium, Iris and Veil; the
cost on another GPU or at half the resolution. What the table answers otherwise than the walk did: a light at a slant
across a thin face's layer, and a face off a 16th from its side with the light between it and the 16th (docs/plan.md
5); no check lays either.

The table's limits: it grows to 2^17 slots and holds at most a quarter that many keys, 32,768, so a key absent is told
after a read or two. Past them the lights written last, the least by the cap's ranking, lose their own blocks' faces,
and a light standing in more than 512 blocks across or 256 up or down from the camera keeps none; either way those faces
are relit as before the joints entry. Filled to its slots instead, as first built, 256 runs of 501 blocks took 2,296
probes for a key, and a key absent walks as far in every pixel. A consumer's largest scene keys under 8,000.

## A strip's edge seen at a slant, 1 Dec 2026

A consumer's red LED strips standing in, seen from 1.8 blocks up and 3 to 6 off at 1708 by 960 on 1.21.11 NeoForge,
showed single pixels at a strip's edge whiter than both the floor and the strip: 235 114 129 between 199 59 88 and
249 47 63, where the game alone drew a blend (their shots, 1280 by 719). Each lay on the crease where the strip's side,
a 16th tall, meets the floor. There the depths on each side of the pixel run straight on to its own, so each row took
its shorter step, one on the floor and the other on the strip's side: a normal of neither, turned up and towards the
camera. Its step back left the strip's block, and the game's light read for a face turned so, darkened by the floor's
corners and the face's shade, was dimmer than the picture: the pixel was taken for glowing, kept unrecoloured, and the
strip's light added. Now both steps come from one face (docs/plan.md, Normals).

Painted by a scratch include and read raw a pixel at a time with `pixels` (a screenshot's crop resamples it a little),
on a bar as the check's below, on 1.21.11 at 1708 by 960 with main's include files: each of the 6 specks in its 8 views lay on
the bar's side within a thousandth of a block of the pad, its normal 0.00 0.38 to 0.48 0.87 to 0.93, taken for no
axis, its step back in the pad's block, the glow test 1.00 at a face shade of 0.83 to 0.85. Its neighbours on the pad
(normal up) and on the bar's side (its own block) gave 0. It read 204 to 216, 147 to 155, 146 to 155 against 168 to
172, 149 to 157, 146 to 156 by the game's light alone, the pad beside 184 68 88. With the fix each took the pad's
normal, glow 0 and face shade 1, and read as the pad: 173 58 78 for the first.

`stand-in-edge` lays three runs of 13 cells on the pad, each with a red light standing in a 32nd over it (reach 4):
white carpets after a light block; lanterns drawn by a pack of the checks' own as a consumer's strip, a red bar a 16th
thick and an eighth wide along the middle of each block; and a full-bright red bar as thin over light blocks, a block
display. It shoots the part of the frame each run is in from eight cameras 1 to 2 blocks west of it, 1.4 to 2.4 up and
2.5 to 6 south of the border its fifth cell ends at, the run going on past them, twice by the game's light alone and
twice lit, at full and at half the resolution. A pixel is a speck where it reads brighter than both neighbours across
(the row, the column or a diagonal) and the light lifted it more than either, each by more than the two shots' spread
there and a step of rounding, while by the game's light alone it lies between neighbours that differ. Specks, main's
includes against the fix's swapped into one client:

| Node | main, full | main, half | fix, full | fix, half |
|---|---|---|---|---|
| 1.21.11 NeoForge | 23 | 21 | 0 | 0 |
| 1.21.1 Fabric | 21 | 21 | 0 | 0 |
| 26.3 Fabric | 27 | 28 | 0 | 0 |

Main's specks stood 60 to 120 over their brighter neighbour, on all three runs; on 26.3 a pixel of the pad by the
strip read 246 219 220 lit, 206 212 213 alone, beside the lit pad's 220 69 90. Kept with `--shots`, the crops of
each view holding specks show them.

With the fix, on 1.21.11 NeoForge, 1.21.1 Fabric and 26.3 Fabric: `stand-in`, `stand-in-joints` (the middles and the
rest moved 0 to 3 in a channel), `stand-in-own-face` (the carpet's top 197 177 173 alone, 197 178 173 at full and 198
179 175 at half on 1.21.11), `own-glow` (tops moved 0), `stand-in-first` (the icing within 1 of its own), `seam` (80
against 88 and 79, on 26.3 79), `corner`, `end`, `cove`, `housing`, `wall-gradient`, `stand-in-graze`, `hatching` (with
every normal rebuilt 3.41%, 3.67% and 0.00% of the middle on 1.21.11, 3.41% and 3.70% on 30 November), `surfaces`,
`walls`, `texels`, `translucent-half`, `sky-path`, `strip-room` and `quiet` held, and `stand-in-joints` and
`stand-in-own-face` at half the resolution too; on 26.3, where the pass goes untimed, `strip-room` skips its cost.

Cost, on 1.21.11 NeoForge at the dev window (1708 by 960, shaded at full), vsync off and `maxFps` 260, in one client:
main's include files and the fix's loaded in turn (`luminel:packs reload`), A B B A, the status read 34 and 64 s after
each switch, each switch waiting for the machine's load over a minute to fall under 8; no other client ran. The pass,
ms:

| Scene | main | fix | against |
|---|---|---|---|
| floor of loose strips, reach 6 | 8.32, 8.32; 8.39, 8.51 | 8.51, 8.50; 8.49, 8.49 | 1.01 |
| floor of loose strips, reach 12 | 19.25, 19.28; 19.27, 19.22 | 19.53, 19.58; 19.53, 19.54 | 1.02 |
| strip room | 4.65, 4.65; 4.64, 4.63 | 4.79, 4.80; 4.78, 4.79 | 1.03 |

The floors, seen from above, hold no crease, so what they pay is the crease's code, which few pixels run, as this
Mac's GPU pays for what a pixel may hold (26 and 28 November). A cheaper rule was tried in the same way: on a crease,
each row's side whose depths run straighter, with no world axis and no second normal. It left 4 of main's 21 specks on
1.21.1 Fabric at full and at half, none on 26.3: within the depth's rounding of both planes the rows still chose apart.

Not fixed: a pixel where three faces meet can still take a blend, as no side of a row runs two pixels straight there.
On 1.21.11 a floor pixel in the gap of an eighth between two pressure plates read so in 2 of 24 views before and after,
and on 26.3 a pixel where a strip's side and end meet the pad (the check's runs once ended in view) read 5 over its
brighter neighbour. Taking those steps from either side too would reach thin silhouettes, where neither side runs
either.

Not played: the consumer's own strips in game; NeoForge 1.21.1 and 26.x but 26.3 Fabric; Sodium, Iris and Veil; the
cost at half the resolution, on 26.x or on a GPU other than this Mac's.

## A still scene lit alike from frame to frame, 1 Dec 2026

A consumer's screen, drawn full-bright beside a red run standing in, moved where nothing moved: an orange swatch read
green 147 to 177 at origin/main against 137 still without Luminel, in steps of 6, each held 3 to 8 ticks. In the
consumer's own frames another panel's orange read green 83 to 113 against 137, stepping by 3 or 4: the stand-in base
half took its blocks' light out of a face the game never lit, by an amount that stepped with the lightmap. The cause and
the fix are in docs/plan.md 5 (a still scene is lit alike from frame to frame).

Shown on 1.21.11 NeoForge, in one client of the fix's build with origin/main's (508dab5e) shader files and the fix's
swapped in (`luminel:packs reload`): a white pad at midnight, five light blocks of level 15 in a row, a red strip
(FF0000) a 25th over them facing up, reach 15, standing in; squares the game draws full-bright (block displays at
brightness 15, 0.8 of a block across and a 16th high) of snow, white wool and white and orange concrete, 1 to 5 blocks
south of the row; the camera 3 up and 2 north. The green of each square's middle, 12 frames a second apart, with the
fix's first part (the steady lightmap; the steady share below came after):

| Square | origin/main | the fix | the strip taken away |
|---|---|---|---|
| snow, 3 blocks off | 94 to 130 | 119 to 120 | 250 |
| white wool, 4 off | 153 to 170 | 165 to 166 | 230 |
| white concrete, 5 off | 149 to 168 | 161 to 162 | 209 |
| orange concrete, 5 off | 48 to 55 | 54 | 95 |

A frame a tick for 20 ticks, the snow square moved 33 at main (its blue 22), 1 at the fix (its blue 2). Paused
(`luminel:pause on`, which holds the lightmap's flicker while frames are still drawn), main's snow square read 130 in
each of 8 frames a second apart, against 114 to 130 in 8 ticks unpaused. The fix's files with the steady lightmap's two
reads pointed back at the game's lightmap moved it 44 again and the wool 20: the flicker came in through the shader's
judgements, not the light or the grids. A light set again unchanged each tick by its group, by place, as the consumer
sets its runs, moved the squares as one placed once.

`stand-in-still` (tools/playtest/stand-ins.mjs) mirrors two rows of light blocks at full level with snow, white wool and
yellow wool squares drawn full-bright, a sign with glowing text and the pad, the red strip standing in for the first row
alone; the second row is the first without the light, read in the same frames. The most a spot moved over 20 frames a
tick apart, against the lit pad without the light, placed once:

| 1.21.11 NeoForge | snow, 3 off | white wool, 4 off | yellow wool, 4 off | others | lit pad without the light |
|---|---|---|---|---|---|
| origin/main | 33, 36, 45, 60 | 13, 14, 19, 21 | 9, 10, 15 | 0 to 6 | 2 to 8 |
| the fix, three rounds | 1, 2, 2 | 1, 2, 2 | 1, 1, 1 | at most 5 | 5, 7, 8 |

At the fix no spot moved more than the lit pad does without the light, give or take a step; set again each tick by its
group the most was 3 against 4. Full-bright squares judged lit, no brighter than white under the game's light there, are
relit as a lit face and move about as one does (yellow wool 2 blocks off moved 5 when the lit pad moved 7). Judged
against the flickering share, before the steady share, the lit pad beside the light moved 2 where its twin moved 0, and
such squares 2 to 5 in the same windows; with it the pad moves no more than its twin (4 against 5, 5 against 7 and 8).
`stand-in-still` held on 1.21.1 Fabric and 26.3 Fabric too, the most 4 against a lit pad of 5 there and 5 against 10.

Every other check played with the fix held. Before the steady share: on 1.21.11 NeoForge `stand-in`,
`stand-in-glow-text` (the text 252 252 252 alone, 254 252 252 at full), `own-glow` (tops moved 0), `stand-in-own-face`
(198 178 174 alone, at full and at half), `stand-in-joints`, `stand-in-item`, `stand-in-first`, `stand-in-fade`,
`fades`, `surfaces` and `sky-path` (0 pixels apart), `texels`, `glass` (+28, the pad +85), `water`, `dim-room`,
`surface`, `particles` and `quiet`, and the same with `stand-in-still` on 1.21.1 Fabric and 26.3 Fabric. With it, on all
three: `stand-in-still`, `stand-in`, `stand-in-glow-text`, `own-glow`, `stand-in-own-face`, `stand-in-item`,
`stand-in-fade`, `stand-in-dim`, `stand-in-graze`, `hall`, `particles`, `surfaces`, `sky-path` and `quiet`. Rebased onto
the crease fix (d71987d2), on all three: `stand-in-still`, `stand-in-edge` (0 specks at full and at half), `stand-in`,
`stand-in-glow-text`, `stand-in-joints`, `hatching` and `quiet`.

Cost, as the joints entry timed it: one client of the fix's build, origin/main's shader files and the fix's in turn, A B
B A, the status read 34 and 64 s after each switch, the load under 8 (2.8 to 5.9); no other client ran. The pass, ms:

| Scene | origin/main | the fix | the fix against main |
|---|---|---|---|
| floor, reach 6 | 8.255, 8.256; 8.308, 8.311 | 8.348, 8.390; 8.382, 8.399 | 1.01 |
| floor, reach 12 | 19.274, 19.313; 19.228, 19.252 | 19.244, 19.207; 19.222, 19.205 | 1.00 |
| floor, reach 6, not standing in | 5.510, 5.496; 5.479, 5.484 | 5.551, 5.561; 5.558, 5.562 | 1.01 |
| strip room | 4.678, 4.659; 4.678, 4.646 | 4.739, 4.729; 4.733, 4.731 | 1.01 |

The steady lightmap costs a pixel four more reads of a 16 by 16 texture, a stand-in pixel eight, about 0.07 to 0.1 ms of
these scenes. The second draw of the lightmap a tick, 256 pixels, falls outside the pass and was not timed.

Not played: the consumer's own screen; NeoForge 1.21.1 and 26.x but 26.3 Fabric; Sodium, Iris and Veil; a GPU other than
this Mac's. Full-bright art judged lit still divides by the flickering lightmap and moves about as a lit face does;
telling it apart needs a mark from the game's own pipelines, which Luminel does not change.

## The steady lightmap's loose ends, 2 Dec 2026

A consumer's review of the steady lightmap (above) found three loose ends. Whether the lights standing in have a share
to replace was asked of the share as it flickered, though how much they replace was judged without the flicker; it is
judged without it now, in the screened share too, below a byte where it flips, so the shader's pins show it (they
fail on the old text). Particles and the hand's lightmap, which share the stand-in maths, judged by the flickering
lightmap alone; they read the steady one too now. And should the steady lightmap's mixins not apply, nothing said so:
the log now names the lightmap the pass reads as it first reads one, and again should that change.

Played with all three on 1.21.11 NeoForge, 1.21.1 Fabric and 26.3 Fabric: `particles` (dust +36, +38 and +47 by a red
light, campfire smoke +18, +14 and +20; glowing particles kept their light), `hand` (the wool +85, +122 and +85 by a
red light at the eye, the light-blue standing in at the eye red share 0.208), `stand-in`, `stand-in-glow-text`,
`stand-in-item`, `glass` and `quiet` held, and each client's log said once "The light pass reads Luminel's steady
lightmap". `stand-in-still` held on 1.21.1 and 26.3, but failed once on 1.21.11 in a calm window: the lit pad without
the light moved 0 over its 20 frames, under a step, and a wool square judged lit, relit as a lit face, moved 2. A pad
that shows no flicker measures none, so each reading is now taken again, at most five times, until the lit pad without
the light moves two steps or more.

## Near its source by its face's colour, 5 Dec 2026

A consumer's report: a red LED strip lying on a stone wall left the wall under it a flat red. Within a block of a light
its gain was capped for each pixel at what white shows, so every texel there grew to the same colour. In a dev client
with the consumer's own strip on 1.21.1 NeoForge the wall kept 0.73 of the stone's local contrast against the strip's
blocks' light alone at the strip's own reach, 0.71 at a reach of 12. The gain is now its face's (docs/plan.md, near its
source a light grows by its face's colour).

`stone-by-strip` on main (3551b158, the check copied in) and with the fix, each node in a client of its own: main kept
0.77, 0.78 and 0.78 of the stone's contrast along the strip on 1.21.11 NeoForge, 1.21.1 NeoForge and 26.3 Fabric, and
failed; the fix kept 1.01, 1.02 and 1.03, red 108.0 to 140.1, 102.2 to 136.1 and 108.6 to 141.2, green 97.0 to 20.4,
95.8 to 21.7 and 97.9 to 20.5 as the strip took its blocks' light over. The stone's own contrast read 0.071 to 0.076
in main's runs and 0.058 in the fix's, stone's random models at the block, which the ratio leaves out. An earlier
form of the check, red over 1.1, read 0.76 on main and 1.01 to 1.02 with the fix, 1.02 at half the resolution.

With the fix on 1.21.11 NeoForge, 1.21.1 NeoForge and 26.3 Fabric, the 34 checks played held on each, none skipped:
`loads`, `in-world`, `lights`, `stone-by-strip`, `grey-wall` (+70, +70 and +71), `dim-room` (blackstone 0.36 under
the strip against 0.36 alone at level 0 on 1.21.11), `surface` (lime wool +38 and black concrete +2 on each),
`strength`, `dark-wall`, `end` (+36, +35 and +36), `cove`, `corner` (+55 to +60 by the strip, +11 and +12 0.9 blocks
off), `housing`, `seam`, `gradient`, `stand-in`, `stand-in-warm`, `stand-in-graze`, `stand-in-facing`,
`stand-in-own-face`, `own-glow`, `colours`, `steady`, `wall-gradient`, `hatching`, `texels`, `surfaces`, `room`,
`walls`, `glass-tint`, `water`, `hand`, `particles` and `quiet`. At half the resolution on 1.21.11 (`--half-res on`),
`stone-by-strip`, `grey-wall`, `dim-room`, `surface`, `own-glow` and `stand-in-own-face` held.
Under Sodium 0.8.14 on 1.21.11 Fabric, main and the fix in turn: `stone-by-strip` kept 0.76 on main, failing, and
1.02 with the fix; `grey-wall` +70, `corner` +59, +47 and +11 from the strip and `end` +36 on both, the strips on
white and grey reading alike.

The pass's cost on 1.21.11 NeoForge, main, fix, fix, main, each in a client of its own with no other running: the
timer's 64 lights seen from 48 blocks up 2.135, 2.211, 2.226 and 2.152 ms, about 0.075 ms more, not traced to a cause
(one light 0.72, 0.73, 0.64 and 0.57); the strip room standing in 5.441, 5.653, 5.446 and 5.446 ms, one fix run 0.21
ms more and the other the same, and with shadows 5.400, 5.455, 5.377 and 5.365.

Not played: a strip aboard a ship or on a contraption, where the gain is still each pixel's; Iris and Veil, NeoForge
on 26.x, Fabric on 1.21.1; other GPUs, NVIDIA's among them; daylight; the consumer's own scene with the fix; an entity
standing in a coloured block's cell, or a face whose palette colour is black, both reasoned from the shader alone.

## The debug screen and macOS's pass timer, 6 Dec 2026

On macOS the pass is timed only for 30 s after its times are read, and each frame timed, one every quarter of a
second, first waits for the GPU. The debug screen's line read the times each time it was built, so F3 kept that wait
going. In a trace of each frame's steps in a lit room on 1.21.1 NeoForge (Sodium and Sable, 100 s still and moving),
all 92 frames whose translucent pass took over 1 ms, 5 to 8 ms each, fell within 30 s of a status; Luminel's draw
otherwise averaged 0.32 ms a frame, at most 0.55, and no slow frame held a collection. Now only a status starts the
timer (docs/guide.md 12).

`timer-unread` (64 lights from 48 blocks up, a status, the debug screen shown without the game's GPU figure, a status
31 s later) on main (efd3f9c6, the check copied in) and with the fix, each node in a client of its own:

| Node | main, 31 s on | With the fix, 31 s on |
|---|---|---|
| 1.21.11 NeoForge | timed, 2.049 ms over 120 frames, draw at most 5.678 ms: fails | not timed yet, draw at most 3.492 ms |
| 1.21.11 Fabric | | not timed yet, draw at most 3.359 ms |
| 26.1.2 NeoForge | | not timed yet, draw at most 3.358 ms |
| 1.21.1 NeoForge | | skipped: the debug screen always has the game time its frames, which keeps the pass's query out |

`timer`, `timer-f3` and `quiet` held beside it on each node with the fix, `timer-f3`'s timestamps part skipped as this
Mac's OpenGL keeps none. The first run of 1.21.11 NeoForge with the fix stopped at making the world (`interrupted`);
played again, it held.

Not played: macOS on 26.2 and later, timed by timestamps and never settled; a player's own Mac.
