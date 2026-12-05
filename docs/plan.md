# Luminel: plan

Luminel is a client-side library mod that lets any mod draw coloured light, on every Minecraft version and loader it
supports, through one small API. This plan records what it is for, the decisions behind it and the order of work. The
decisions come from a panel of three agents (API and ecosystem; rendering and performance; delivery and testing) on
14 November 2026, after a spike on Minecraft 1.21.11 NeoForge showed depth-buffer lighting working in game.

## 1. What it is for

- One API any mod calls to add, move and remove coloured lights; Luminel draws them with whichever backend the game
  in hand can run, or says plainly that none can, so the mod keeps its own fallback.
- The foundation others build on: the API stays the same on every node and changes only by semantic versioning.
- Consumers use Luminel when it is installed and keep their own fallback otherwise.
- Client only. A dedicated server with Luminel installed starts and runs as if it were not there.

## 2. Nodes

Minecraft 1.21.1, 1.21.11, 26.1.2, 26.2 and 26.3, each on Fabric and NeoForge: ten nodes, built by Stonecutter.
Older versions (1.20.1) and Forge after 1.20.1 come when asked.

## 3. The API (`dev.luminel.api`)

- **Entry point**: `LuminelApi`. `LuminelApi.owner("mymod")` gives a `LightOwner`; `owner.group()` a `LightGroup`;
  `group.add(light)` a `LightHandle` with `set(light)`, `light()`, `remove()` and `removed()`. `owner.clear()` and
  `group.clear()` take lights away together. Leaving a level clears every light; its handles go dead.
- **A group's lights at once**: `group.set(List<? extends Light>)` makes the group's lights exactly those given, matched
  by index with the group's lights in the order they were placed (a `List` since 16 November 2026, as a `HashSet`
  need not keep its order from one call to the next; `set(Collection)` stays, deprecated, a minor version): a light
  moved, recoloured or dimmed keeps its place and fade, only indices added fade in and those dropped fade out, and an
  empty list clears the group. Setting a group's lights says it is alive, so it starts the group's lease over (decided
  after a consumer's test the same night). It returns nothing (decided 15 November 2026): the indices are the
  identity, so a mod keeps no handles, a group cleared by its lease or by leaving a level takes the lights again as new
  at the next call, and a call makes no list of handles each tick. A consumer's own bookkeeping of handles, added,
  re-added and removed by index, becomes `group.set(lights);`. A group is given its lights one way, by `add` or by
  `set`: a group given both, `set` then taking the places of the lights added, is logged once for its mod (16 November
  2026), told by the API's group itself, as the calls kept before Luminel starts hand a set's lights over as added
  ones; a flash counts as neither, and a group left without lights, by `clear()`, an empty `set`, its owner's clear,
  its lease or the level being left (the group asks the engine, `LightEngine.hasLights`), starts afresh.
- **Light kinds**: `PointLight`, `SegmentLight` (two ends, reach measured from the nearest point on the segment, so a
  straight run of 40 strips is one light) and `SpotLight` (15 November 2026, the panel's largest gap: flashlights,
  weapon lights, headlights and searchlights), one point shining in a cone round its aim,
  `SpotLight.at(x, y, z).aim(dx, dy, dz).cone(innerDegrees, outerDegrees)`: full strength within the inner angle, fading
  smoothly to nothing at the outer, each measured from the aim and the outer at most 90 degrees, on top of the falloff
  by distance, aimed straight down in a cone of 20 and 30 degrees unless told otherwise. A spot's aim is its facing
  (`facing` is the same step), so every light has one direction, which every backend already turns with a pose and
  draws; its reach is capped at 32 as the others' are, the panel's 64 left out while a spot's visibility volume is a
  point's, whose cost grows with the cube of the reach. A backend draws the kinds it says it draws (`Backend.kinds`, the
  status's kinds), approximately where it must (Veil draws a segment as points half its reach apart, and before 4.4 a
  spot as an area light no wider than a point), and is handed only those; the shader-pack backend draws spots too,
  their cones in the contract's texture from its version 2.
  A segment's colour may run from one end to the other (20 November 2026, asked for by the first consumer, whose
  strips were cut into four-block pieces of one colour each, a step showing on the wall at each cut):
  `SegmentLight.colours(start, end)`, a place taking the colour of the stretch's point nearest it, mixed straight
  between the ends, `colour(rgb)` setting both and `colour()` answering the first's for code reading one. Standing in,
  each place stands in at the strength of the colour there, so a chase's dark tail looks as a dark strip would; the
  brighter end ranks the light at the cap. Each end eases on its own, and both are part of the light's value, so a
  change at one end alone is never taken as no change. Two ends only: a rainbow is still cut into pieces, now each a
  gradient, so one runs into the next.
  Area lights not before a backend draws them well.
- **Fields**: position in world blocks as doubles (Sable plots lie 2e7 blocks out); colour `0xRRGGBB` as it looks on
  a block; intensity 0 to 1, apart from colour so dimming keeps the hue; reach in blocks, a hard cutoff, clamped to
  32; an optional facing normal, so a strip on a wall does not light the room behind it. Light levels are not the
  unit (`reachOfLevel(int)` converts), and `standingInFor(level)` (20 November 2026) is a light standing in at the
  reach of its blocks' level, the colour given at full brightness and dimmed by intensity, as standing in measures
  its strength by both. Values are immutable final classes built fluently
  (`PointLight.at(x, y, z).colour(0xFFAA33).intensity(0.8F).reach(9)`), not records, so fields can be added later.
- **Groups tied to a level** (20 November 2026, asked for by the first consumer, which checked on every call that
  its block's level was the client's and cleared its groups itself as the player left): `owner.group(level)` makes a
  group whose lights belong to that level, typed `Object` as the API names nothing of the game's and compared by
  identity, held weakly so a group a mod keeps keeps no level alive. Luminel clears it as it clears every light on
  leaving a level, and the group itself places nothing while the client is not in its level (`LightEngine.level()`,
  the client's level now): for good from the first call that finds the client in another level, so a block entity of
  the old level ticking once more never lights the new one, but only until the client enters it while the client is
  in none, as between levels, so a group made then lights once its level opens (the first consumer's review). One
  made for another object, such as an integrated server's level, places nothing and is logged once for the mod, as it
  is made or once the client is in a level, so the mistake shows. The test kit enters and leaves levels (`enterLevel`,
  `leaveLevel`).
- **Groups kept for a key** (23 November 2026, asked for by a consumer and approved by the owner; 0.1.0-alpha.17): every
  mod lighting block entities it cannot give a field kept a `WeakHashMap` of groups, renewing their leases each tick.
  `owner.groupFor(key, level)` keeps one group a key, made as `group(level)` makes one, in an identity map of weak
  references with a queue (`KeyedGroups`): keys by identity, so a key class that later gains value equality cannot merge
  two keys, and held weakly, as is the level. Asked with another level than its group's, the key's group is cleared and
  one made for the new level, as a group whose level was left places nothing for good. `owner.keptGroup(key)` looks the
  group up without making one, null where none is kept, as the API answers absence elsewhere: the consumer's halo asks
  every frame with no level at hand, and a lookup that made a group would undo `forget`. Decided: any thread may ask, as
  for `group()`, but clearing a group follows `clear()`, so a call that must clear a lit group off the main thread
  throws, the map unchanged; a key the collector lets go has its group cleared by a sweep of at most 16 such keys on a
  later `groupFor`, `keptGroup` or `forget` on the main thread, so a mod that only looks up still sweeps, but not each
  tick, as no tick reaches the API without a new call on Luminel's side and a lease is the prompt exit anyway;
  `forget(key)` clears the group at once and drops it, as a removed block entity should not wait for the collector; and
  a pose is held strongly, as groups hold theirs, so a pose capturing its key keeps the key alive, which the javadoc
  says, pointing to `forget` and leases (a weak pose would drop a group's pose whenever the mod held nothing else of
  it). Settings stay with the group: a lease given every tick, as the consumer does, renews it, its ticks replacing the
  last and the others kept, as `lease()` always did in the registry and the kit, so groupFor takes no lease of its own.
  `KeyedGroupTest` holds each, a collected key by the collector itself within 50 rounds of `System.gc()`, swept by each
  of the three calls; `KitContractTest` plays it against both engines.
- **Lights kept by key** (27 November 2026, asked for by a consumer whose runs of strip pieces split and join between
  controllers, each a group, and approved by the owner; 0.1.0-alpha.23): `group.set(Map<?, ? extends Light>)` keeps
  each light by a key of the mod's, the same `PlacedLight` object for as long as the key is given, so its fade,
  keyframes, stand-in blocks and visibility volume carry over whatever the map's order; a new key fades in, one left
  out fades out, an empty map clears. Keys compare by `equals`, unlike `groupFor`'s, as they are values the mod builds
  each tick (the consumer's: a record of a piece's ends, least first, rounded to a 64th), so the javadoc asks for values
  that never change. A light taken away by key, left out, cleared, by its owner or its lease, waits under its key while
  it fades out, and always until the next frame's choice, however many catch-up ticks pass: setting the key again then
  continues it (`continued(key)`, true for the one set that took it). `shareKeys(true)`, off by default so groups
  keyed alike by chance (every lamp's `"glow"`) never trade lights, has the waiting light wait in the owner's map, so
  any group of the owner's sharing keys, alike in shadows and in following a pose or not, takes it. A light another
  group holds is never taken, so two groups setting one key each keep their own and nothing ping-pongs; claimed before
  it is released, a key gets a light of its own and the two cross, unless they lie exactly alike, when the take-over at
  the frame (above) joins them, as the consumer's one such case, a run splitting, does. A second release of a key
  before a claim waits in place of the first, which fades alone; a take counts against the owner's most kept and a
  waiting light does not; leaving the level keeps none waiting. `shownFor(key)` and `drawnFor(key)` answer by key and
  a keyed group answers 0 by index. Where the group holds no light for the key, `shownFor` answers the fade of the light
  waiting under it that the group's next set would continue (the consumer's amendment, adopted for groups sharing keys
  and kept for a group's own keys too, the same rule), so a fallback drawn at `1 - shownFor` meets a light another
  group let go until the first set takes it; asked before its first light, a group hands its settings over first, so a
  group made as a run splits, sharing keys, sees it too. One way per group: a set by key takes away lights given by
  `add` or a list first, and they take keyed lights away, logged once for the mod (`add` and a list together are still
  matched by index, as before). The registry keeps `byKey` and a count of keyed sets on each `Group` (each light stamped
  with the set that last gave it), the waiting lights in the group's map or the owner's `Tally`, and the key, the
  waiting map and a mutable group on `PlacedLight`; a light taken is put back in the tally and in play as a placed one
  is, so `Selection`, `InPlay`, `StandInPlaces`, `VisibilityVolumes` and the backends are unchanged. Each frame, after
  the choice and before the changes made after it, lights no longer drawn stop waiting; a waiting light keeps standing
  in for its blocks until then, so a pass costs the stand-ins nothing. A steady set is one `HashMap.get` and a stamp a
  key; the group's lights are walked only where fewer keys are found than it holds, and a key new to the group looked
  up a second time: 4,096 lamps each setting its light by key every tick took 82 to 98 ns a lamp against 73 to 101 by
  index in the same runs, and one group setting all 4,096 by key from a map built each tick 137 to 143 ns a light, the
  map's building and copy among it (`SetCostTest`, the median of 200 ticks in the thread's CPU time, beside other
  sessions' builds and a game client, 27 November 2026). `PendingLights` keeps each group's last map before Luminel
  starts, within its bound.
  The test kit keeps lights by key (`keyedLights`, `shownFor(group, key, fade)`, `Settings.shareKeys`) and passes them
  between groups sharing keys, a light taken away waiting three ticks there, Luminel's fade with a frame a tick, and
  shown at 0 at once; `KitContractTest` plays a keyed script against both engines. `KeyedLightsTest` holds the
  registry's rules, `KeyedSetTest` the API's, and the `stand-in-keyed` play check a strip standing in passed between
  groups in a tick by key, frame by frame: on 1.21.11 NeoForge and on 1.21.1 NeoForge with Sable every frame of four
  passes read within 1.6 luma of the two strips settled, where passed by index into a group listing its own strip after
  the one passed, the check's control, 13 to 16 frames of about 100 read up to 51 over, that group's own light moved
  onto the passed strip's blocks while the passed one faded out there and a new light faded in at its own. Passed by
  index into an empty group, the take-over at the frame joins the two already (3.3 over at most, read ad hoc on
  1.21.1). A consumer's run switched dark, its keyed group cleared in the tick its light blocks went out, read a tick
  about 43 over lit; the check's switch-dark step showed a frame as bright by index and by handle, the light standing
  in drawn over its blocks' light the terrain still showed, which the textures now wait a frame for (section 5, 29
  November), so the keys were not its cause.
- **Lights kept by place** (30 November 2026, asked for by the consumer of lights kept by key, whose 55-line key
  class rounded a piece's ends to a 64th, put them least first and turned the light to match, and which reviewed the
  design; 0.1.0-alpha.25): `LightKey.at(light)` is a light's kind, its point or two ends and its facing, rounded to
  64ths of a block, for `set(Map)`, `shownFor`, `drawnFor` and `continued` like any key, and `setByPlace(list)` keys
  each light so. A segment's ends key least first by x, then y, then z of the rounded ends, a tie as given; a facing
  keys by its unit normal, which a light keeps already (`Shine.facing` divides by the length), so `facing(0, 2, 0)`
  keys as `facing(0, 1, 0)`, the review's ask; a spot keys by its place alone, as spots turn. Colour, intensity, reach,
  cone and standing in are the light's value. A 64th: scaling a double by a power of two is exact, so a place on the
  grid rounds alike whenever its error is under 1/128, while a double's ulp 20 million blocks out is 2^-28 and a float
  worked out near a block is within 2e-6; model places lie on halves and quarters of pixels, 1/32 and 1/64, which a
  32nd would put on a rounding edge; and a light within a 64th of a block touches it for standing in
  (`StandInPlaces.TOUCH`), a volume refitted only past an 8th. A place off the grid splits only within its error of a
  rounding edge, about 2 x 64 x the error a coordinate; places worked out in floats in world coordinates far out are
  not exact to a 64th, which no step mends. Places are ints held to their range, past which they saturate (beyond 33
  million blocks), facings bytes; the key is worked out once a light and kept on it (`Light.placeKey`, a race working
  an equal key twice). `setByPlace` builds its map itself and hands an unmodifiable view, no copy; lights lying alike
  are told apart by their order (`LightKey.next`) and logged once for the group, and a group set by place that keeps
  none of its keys for twenty sets running, a light kept by place that moves, is logged once for the group by the
  registry (`noteMoving`). Kept by a `LightKey`, a light passes between groups following poses only under the same
  pose object (`Group.alike(other, key)`, the kit's alike), so two contraptions with a lamp at one place in their own
  coordinates never trade it, and a key of the mod's own still passes as before, the opt-in for passing lights
  between poses (`record Aboard(UUID thing, LightKey at)`); given separate lambdas, one thing's groups cross-fade. In
  every set, a segment whose ends lie nearer its last ends swapped is kept the way it lay, colours with ends
  (`PlacedLight.turned`), a tie as given and `light()` as set: set the other way round it had eased each end towards
  the other's colour over the tick and had its volume refitted, as `VisibilityVolume.fits` compares ends in order.
  `SetCostTest`, one group setting 4,096 lights a tick: by record keys from a map built each tick 148 ns and 220 bytes
  a light, by place from lights built each tick 73 ns and 204 bytes, by place from lights kept 63 ns and 56 bytes.
  `LightKeyTest`, `PlaceKeyedSetTest`, `KeyedLightsTest`, `SmoothTest` and `KitContractTest` hold it; the play checks
  `stand-in-keyed`, by place from the far corner the other way round, and `segment-turned` read it (docs/checks.md).
- **Threading**: the client's main thread only, for whatever places, changes, reads back or takes away lights or gives a
  group its settings; making an owner or a group and reading the status place nothing and may be done on any thread at
  any time (one rule, decided 15 November 2026: owners and groups were bound to the main thread too, so a mod making its
  group in a field as its classes loaded on a mod-loading thread threw once Luminel had started and not before). A
  group's settings are taken on any thread too until its first light is placed, kept on the group and handed to Luminel
  with that light (decided 16 November 2026), so a field holding `owner.group().lease(20)` in an object made off the
  main thread, as the integrated server makes its copy of a block entity, no longer throws, and clearing or renewing a
  group before its first light does nothing on any thread; from its first light on, its settings are the main thread's,
  as its lights are. A group's settings travel as one value, giving only what the mod gave (`LightEngine.GroupSettings`,
  Luminel's side, 16 November 2026): the group keeps it until its first light, `PendingLights` the last given of each
  before Luminel starts, and the registry's `Group` takes it in one call and holds the defaults, so a new setting
  touches the value, `Group` and its setter. Luminel learns the main thread on the client's first tick, before any level
  can be opened, so the integrated server's thread is always refused. Calls before Luminel starts are buffered, at most
  4096 lights and as many groups' settings (`PendingLights.MOST_KEPT`), past which calls are let go and the log says so
  once; on a server, where Luminel never starts, they are never drawn, and the bound keeps what a mod calling there
  every tick leaves small. Changes between two passes are drawn together. A `set` is a write at each index, with no
  scan of the group or the owner: 4,096 lamps, each a group setting its one light every tick, built afresh as the
  guide's lamp builds it, took 0.23 to 0.32 ms a tick in the calls alone (the median of 200 ticks, `SetCostTest`, on an
  M1 Max with a load average over 100 from other builds, 16 November 2026), 60 to 80 ns a lamp, the same light or a
  recoloured one alike. A set by key is one look-up more a light (section 3, lights kept by key).
- **Status**: `LuminelApi.status()` gives the backend's id, whether light is drawn, the cap, the kinds drawn,
  whether a shader pack is on (under one nothing is drawn unless the player asks, section 5) and whether solid blocks
  stop light (`shadows()`: false where the backend cannot, or the player turned shadows off); `LuminelApi.drawing()`
  is the short form, polled each frame (a volatile read). No events in 1.0. A status is a value made from
  `LightStatus.none()` by withers (`none().backend("depth").drawing(true).maxLights(256)`), decided 15 November 2026
  in place of a factory whose overloads grew with every field: a new field adds a wither, never an overload, and a
  wither changing nothing gives the same status back, so Luminel makes nothing new each frame while nothing changes.
- **Shadows**: `group.shadows(boolean)`, on for every group unless it says otherwise: a full opaque block between a
  light and a surface keeps that light off it, and a light's own block shadows nothing, so a light set in a lamp block
  lights round the lamp. The plan first said shadows would be marched only for lights that ask; decided otherwise on
  15 November 2026, as light through walls is the fault the owner reported and a mod should not have to opt in to
  correct light. The default is settled and frozen with the API (decided the same night): no public constant holds
  it, as a constant is compiled into every mod that reads it and could not be flipped under them; the javadoc says
  groups start with shadows on, and the registry's `Group` is the one place holding it. Kept by `PendingLights` before
  Luminel starts only once a group says otherwise, and carried to each `DrawnLight`; the player's `"shadows"` setting
  and `/luminel shadows on|off` switch them off for every group.
- **Beyond the cap**: lights outside the view are dropped; the rest are ranked by group priority (low, normal,
  high), then by estimated contribution (the colour's luminance times intensity times reach squared over distance
  squared), lights drawn last frame favoured; lights fade in and out over at least three ticks, so nothing pops or
  flickers at the cap. The luminance (Rec. 709 weights on the colour as given) came in on 15 November 2026, after a
  consumer's test: ranked by intensity alone, a dim colour at full intensity ranked as high as white, so mods split
  their colours into a full hue and an intensity by hand. A light placed just as one taken away is drawn (its kind,
  ends, facing, cone and reach, standing in and casting shadows alike) takes over its place and fade, and the one taken
  away goes at once (since 27 November): a mod placing its lights afresh, or one taken away and placed again in a
  tick, crossed two lights for three ticks, which a light standing in reads as both whole, half each (+24 luma flat for
  the whole fade, a red strip replaced by an equal one over its light blocks). Backends are told which light the new
  one took over (`DrawnLight.tookOver`), and our renderer hands it that one's volumes and plane of the mask, so it
  waits for none. Colour and intensity may differ: in a smooth group the new light takes the old one's keyframes, so
  it eases from the old one's colour and intensity to its own over the next tick, as a set on the old one would, and
  out of one it is drawn as set (since 27 November; before, it was drawn in its own colour from its first frame, a red
  run taken over by a blue one switching in a frame). A light gaining or losing shadows still crosses, its volume not
  yet worked out.
- **Moving things**: `group.follow(PoseSource)`, `boolean pose(float partialTick, Matrix4d localToWorld)`, asked just
  before the pass, the group's lights given in the contraption's or plot's own coordinates; false hides the group, and
  so does a pose that throws, logged once for the group, so one mod's bug never stops the frame for the others. A
  pose reads its entity afresh each frame, as the game makes a new player on respawn (the guide's flashlight).
  Sable's ships need no pose (decided 15 November 2026): a light at a block of a ship's plot, where a block entity
  aboard has its own position, in a group without a pose, is drawn where the ship shows that block, Luminel finding
  the ship through Sable's companion API by reflection (`compat/Sable`) and placing it by the pose Sable draws it by;
  its ship gone, the light fades out. A group following a pose keeps it, but a light it gives in a ship's plot, the
  pose in the plot's coordinates, still lies aboard that ship, for the ship's shadows and the game's light, as the
  design of ships' shadows meant (16 November 2026: until then it was lit as a light in the open world round the ship,
  a closed cabin's floor +77 where the light given in the plot gave +196). The game's light where such a light hangs is
  read at its place in the plot, as Sable lights the ship's blocks with the plot's light. Whether a light lies in the
  plot grid is asked of Sable for each light each frame, posed or not (`isInPlotGrid`), a reflective call timed at 50
  to 80 ns in a bare JVM (13 to 21 µs a frame for 256 lights; not timed in game), kept rather than a test of the grid's
  extent written into Luminel, which Sable's container sets.
  Create's contraptions take a pose the mod builds (decided 16 November 2026), and nothing of Luminel's. Create
  6.0 (1.21.1, read at 6.0.10 and its source) keeps a contraption's blocks out of the client level: its entity holds
  them by their place in the contraption, the block entities are made anew in a level of the contraption's own
  (`VirtualRenderWorld`) and are drawn, by their renderer or a Flywheel visual, but never ticked, and the real block
  entity is removed at assembly. So a lamp lit from its block entity's tick goes dark, and nothing reaches Luminel
  that it could place: a place in a contraption is a small number like any place near the world's origin, where a
  ship's plot is told by its coordinates, and the API names no level or entity to tell it by. What Create does offer
  is `MovementBehaviour`, registered for a block, whose `tick` runs on the client too with the contraption and the
  block's place in it; a mod that supports Create compiles against that anyway, and from there the pose is four
  lines: the entity's place between ticks, then `applyLocalTransforms`, the transform Create's renderer draws by, for
  every kind of contraption. The guide's section 5 has it as a compiled example, and the `contraption` play test
  lights a lamp that way through a proxy of Create's interface, on a bearing: +102 where the arm's end is, 0 where
  it was. Not done: shadows of a contraption's blocks (they are in no level Luminel reads), and block lights from
  resource packs on contraptions, which Luminel could place itself, reading each contraption's blocks and transform
  by reflection as it reads Sable's ships; left until asked for.
- **Whether a light was drawn** (decided 15 November 2026, after a consumer's test): `handle.drawn()` and
  `group.drawn(index)` say whether a light is drawn, false past the cap, while a backend holds it back (a light with
  shadows waiting for its first visibility volume, `Backend.showed`), where nothing draws and before Luminel starts, so
  a mod keeps its fallback for each light missing rather than for all or none. The group answers by index, as `set`
  matches, since lights given at once have no handles; no count or share is offered, as a mod asks of the lights it
  cares about and nothing need be counted each frame. `handle.shown()` and `group.shown(index)` (decided 16 November
  2026, by a panel on API stability, mod authors and engine cost) give the fade the light is drawn at, from 0 to 1, and
  0 wherever it is not drawn, so a mod cross-fades its fallback, drawing it at `1 - shown`, rather than switching it as
  the light comes and goes. `drawn()` is exactly `shown() > 0`, so a light taking its place on a frame with no time
  passed, at no fade yet, is not yet drawn. Both speak of the frame being drawn, not the last (16 November 2026): a
  mod's renderer asks before Luminel's pass chooses that frame's lights and fades them, so the last frame's fade left a
  fallback a frame behind, a lamp's halo dipping by a frame's share of the fade each frame its light faded out. A fade
  moves by the time since the last frame, in or out as the light was chosen or not, so the registry works it out ahead
  by the game's timer, set as the frame begins (`getGameTimeDeltaPartialTick(false)`, as the render events give it).
  Advancing the fades as the frame begins would need a moment before every mod's renderer, which 1.21.11 on does not
  give (the first Luminel hears of a frame comes once the block entities' render states are extracted), and choosing the
  lights then would draw every change made from a renderer a frame late. What it cannot know is a change of the choice
  itself: on the frame a light takes a place, or leaves the lights chosen, `shown` says what it would be had nothing
  changed, a frame's share of the fade off, and right from the next.
- **The moment after the lights** (decided 16 November 2026, at the owner's request, after a consumer's cross-fade
  flashed): `LuminelApi.afterLights(Consumer<LitFrame>)` has a mod called each frame once our renderer has laid the
  frame's light on the picture, lights placed or not, and `LightStatus.afterLights()` says whether it will be, so a
  mod draws its fallback glow there, over the light, and in its own pass otherwise. The glow must not be in the
  picture as the pass runs (section 5), and the pass runs at another moment on every tree and loader, after the whole
  level on 26.3 and under a shader pack; a mod keeping that order itself needed two hooks a version range, each
  ordered after Luminel's by priority or phase, and broke whenever Luminel moved its pass. The moment is announced
  only where our renderer draws (`Backend.drawsOntoPicture`): Veil and a shader pack draw the lights at moments of
  their own, and with no backend there is no light to draw over. `LitFrame`, a final class, holds the level's view
  and the camera's place in JOML's and Java's terms and the partial tick; the game's model-view matrix holds that
  view during the call, which the game has taken off again where the lights follow the level. Weighed and left out:
  firing the moment under every backend, which under a shader pack would put a mod's glow over the pack's finished
  picture; a new interface for mods to implement; and compiled examples of each version's hooks in place of an API,
  which would have kept the order the consumer's to keep. A listener that throws is logged and dropped.
- **Quads at that moment** (decided 17 November 2026, at the owner's request, the design reviewed by the consumer;
  0.1.0-alpha.6). Handing a way to draw was first left out, as it would name Minecraft's types (a buffer source up to
  26.1, a staged vertex buffer from 26.2, a render pass on 26.3); the consumer then held a drawing of its own for each
  of those, about sixty lines a tree, for nothing but flat coloured quads. So `LitFrame` takes those itself, in Java's
  terms: `quads()` and `additiveQuads()` each give a `LitQuads`, a final class with `corner(x, y, z, argb)`, four
  corners a quad. Corners, as a trapezoid has no centre and two axes; at places in the world in doubles, as lights
  are, the camera taken off in doubles before the floats are stored; a colour with alpha a corner, so two corners at
  alpha 0 make a halo's soft edge with no texture. Colours are stored times their alpha, an adding quad's alpha 0,
  so one draw blending ONE, ONE_MINUS_SRC_ALPHA takes both, and a quad may mix corners of both.
  Luminel draws every mod's quads once, after the last call: tested against the scene's depth and never writing it,
  both sides, alpha left as the picture has it. Fog: by the game's own lightning shader, position and colour faded by
  the game's fog (1 less the fog's value times the whole colour, which for colours times their alpha is the fade our
  own light takes, section 5), under the same switch as the lights' fog and unfogged, by the game's position-colour
  shader, under a shader pack; so no shader of ours is added and Veil's rules for 1.21.1 are untouched. At most 8,192
  quads a frame, every mod's together (512 KB), `corner` answering false past it, the first call to fill a frame
  logged once by its class. One mod's mistake stays its own: the API wraps what a mod hands `afterLights`
  (`OwnCall`), so each call starts on a fresh quad and one it leaves short, returning or throwing, is dropped; a
  frame takes no corner once its calls have returned, nor off the thread it was made on. The corners lie in a buffer
  on the heap made for the frame as its first corner comes (1 KB, doubling), so a frame without quads makes none and
  draws no pass, and a mod holding a frame too long writes nowhere. Each tree draws through one method,
  `DepthGpu.drawQuads`: 1.21.1 through the game's tesselator, the others from a vertex buffer three deep and the
  game's index buffer for quads, in a pass of their own onto the level's colour and depth. Not offered where the
  moment is not announced: there a glow belongs inside the game's own pass, before translucent terrain and inside a
  pack's gbuffers, which only the game's layers reach, so a mod keeps that path and shares its geometry between the
  two. For that choice `LightStatus.afterLights()` must be the frame's own: the backend is picked once a frame,
  before the level is drawn (`FramePick`), where it was picked again as the frame was drawn and could answer
  otherwise (Veil's ten seconds ending, a held pick let go), showing a glow twice or not at all for a frame.
  Rejected: a radial falloff (a texture coordinate and a shader of ours on three trees), a centre with two axes, a
  blend mode set on the frame (one mod's would change the next mod's quads), textures, lines, a depth bias, a cap for
  each mod, and Minecraft's own drawing types. The moment comes ahead of translucent terrain (on 26.3 too, since
  its lights moved to the end of the main pass's solid part), so a glow hung in mid-air in front of water or stained
  glass farther back is drawn over by it; after the translucents every glow under water would be hidden instead, so
  the order stands (the consumer's review).
- **A handle for each drawing** (decided 17 November 2026, at the owner's request, after the consumer's review;
  0.1.0-alpha.7). A drawing that threw was dropped for the session while `LightStatus.afterLights()`, one answer for
  the client, stayed true, so its glow was drawn neither by Luminel nor in the mod's own pass unless the mod caught in
  its own call. `LuminelApi.drawAfterLights` hands back a `LitDrawing`, a final class: `called()` is true while the
  status says the moment is announced and the engine still holds the drawing, false for good once it has thrown or
  been `remove()`d. The engine's list is the one record (`LightEngine.callsAfterLights`, `stopAfterLights`), so the
  handle, the registry and the test kit cannot disagree; any thread may ask or remove, as any may hand over.
  `afterLights(Consumer)` returned void, and a mod compiled against alpha.6 links to that exact signature, return type
  included, so it stays, deprecated for removal, handing its drawing over as before. Rejected: an answer per drawing
  on `LightStatus`, a value for the whole client; a `removed()`, as `called()` is what a mod acts on; and calling a
  drawing again after it threw, as a mod's mistake would then throw every frame.
- **Quads back to front** (decided 17 November 2026, at the owner's request). Drawn in the order added, two blended
  quads overlapping on screen showed the one added last on top, and a mod adds its nearest first, so that the nearest
  survive the cap: the farther covered the nearer. `render/QuadOrder` sorts the frame's quads by the squared distance
  of each one's middle from the camera, farthest first, on the CPU before upload, a quad's corners kept together and
  quads as far off in the order added; the frame's `corners()` still reads them as added, for a mod's tests, and the
  cap still drops the last added. The sort is exact and costs the same whatever order the quads came in: a radix sort
  of three passes over a long a quad, its distance's float bits over its index. In game on 1.21.11 (M1 Max, other
  clients running), the play test's glow, its squares added row by row: 0.20 ms a frame at the cap of 8,192 and 0.01
  at 256, where `Arrays.sort` over the same keys took 0.38 and 0.014 (it is quick only on keys nearly in order: 0.07
  ms outside the game for quads added exactly nearest first, 0.35 otherwise); uploading and drawing them takes 0.05.
  A counting sort into 1,024 buckets by distance, outside the game, took about what the radix sort takes (0.07 to
  0.15 ms against 0.10 to 0.14 at the cap), so a partial order would be enough for the picture but saves nothing.
  Sorting by middles can still put a large quad over a small one that lies in front of part of it; only cutting quads
  would fix that.
- **A halo's batch** (17 November 2026, from a consumer's readings): the fallback halo of a light that stands in is
  blended (`quads()`), not added. Where it shows, past the cap or during a fade, nothing stands in for the block's
  warm game light, which added colour clips channel by channel towards pink-white, as it greyed particles; blended,
  it pulls towards the light's colour, matches a halo drawn without Luminel and keeps a crossfade flat (103.8
  throughout). Added quads suit a glow over dark surfaces or one wanted always (docs/guide.md 7).
- **Overlay quads** (decided 17 November 2026, at the owner's request). `quads()` go ahead of translucent blocks so that
  a halo on a face shows through water; a placement preview, a selection box or a marker wants the opposite, its own
  colour over water and glass. `LitFrame.overlayQuads()` is a second batch of the same `LitQuads`: the same shader,
  blend, depth test without write, fog and sort, drawn once the translucent terrain is, after our second pass. The three
  batches share the one cap of 8,192 (`QuadBudget`: a quad takes its room with its first corner and gives it back if
  left short), so a mod's order still says which quads it loses; each batch keeps its own corners, and `size()` counts
  the frame's. The moment (`Backend.OverlayMoment`): after the translucent terrain on 1.21.1 to 26.2 with Fast or Fancy
  graphics and on 26.3 with either transparency, where that terrain is in the main target's depth by then, so a window
  nearer than an overlay hides it as in vanilla. With Fabulous graphics before 26.3 the translucents lie in a target of
  their own until the level's end, so the overlay quads wait for the level's end and are tested against that target's
  depth, which began as a copy of the main one's and so holds both: from 1.21.11 the target is the game's only while the
  level is drawn, so its depth is copied once the terrain is in it (one copy a frame with overlay quads, none
  otherwise); on 1.21.1 it lasts, and a framebuffer of the main colour over that depth is drawn into, the fog's start
  kept from the same moment as the game puts it out of reach before the level's end. Tested against the main depth
  there, an overlay behind a window showed in front of it (+240 against 0, docs/checks.md). From 1.21.11 the quads drawn
  against that copy draw into a view of the main colour of Luminel's own, closed with the copy and as soon as the
  target's colour is another texture: 1.21.11's view of a texture keeps a framebuffer for each depth it was drawn
  against, by the depth's GL name, and keeps it when that depth is deleted, so a copy given the name again was tested as
  the dead one, a window over an overlay hiding it after the window had gone (`overlay` after `glass`, two plays of
  three with the items' target read in place; +0 three plays of three, the copy given its GL name back each time in
  `overlay-flush`). Where no moment after the translucents is handed over (26.3 without its mixin, a shader pack's
  frame) they are drawn right after `quads()`. What it does not do: with Fabulous graphics particles, dropped items,
  clouds and weather, in targets of their own, do not hide an overlay behind them; no additive overlay, no lines, no
  writing of depth (it would cut later translucents). Rejected: a cap of its own, which hides which batch loses quads;
  drawing after the GUI.
- **Mods' quads a hair nearer** (22 November 2026). A quad lying exactly on a block's face fought the face for the depth
  test, the face from section-relative vertices and the quad from camera-relative corners: a 24-bit depth under a
  standard projection (1.21.1, 1.21.11, 26.1) steps every 2^-24 d² / near blocks at a distance d, and from 26.2 the
  reversed depth loses as much before it is written where the driver cannot keep it at zero to one (this Mac's OpenGL
  4.1). So a lift that holds near fights far off, 0.002 failing square-on at 60 blocks on every version played, and a
  depth bias does not travel: two units held on 1.21.11 and did nothing on 26.3, whose float depth sizes a unit from the
  small value it stores. Each corner sent to the GPU is instead pulled toward the camera along its own view ray, which
  moves its depth and not its place on the screen, by two such steps, k d² with k = 2^-23 / 0.05 = 2.38e-6 per block,
  held at a 32nd of a block from about 115 blocks so a quad under a cover a 16th thick stays under it
  (`render/QuadDepthPull`); the sort, the frame's quads as mods and tests read them, and the corners handed in keep
  their places. Played on 26.3, 1.21.11 and 1.21.1, the coverage of nine red overlay squares in a crop of the screen
  against unpulled ones 0.05 off, at 60 degrees from 50 to 70 blocks and square-on at 30, 60 and 120: with the pull
  every view held 0.991 or more, lying flush and 0.002 off; without it, lying flush read 0.009 to 0.80 on 26.3, 0.40 to
  0.95 on 1.21.11 and 0.52 to 0.93 on 1.21.1. A snow layer, a slab floor seen from below and a wall's inside corner at a
  graze kept every square hidden, as did a wall 0.05 or 0.25 before one at 5 to 120 blocks; one 0.01 behind a wall
  showed from 60 blocks, as anything nearer a surface than the 32nd may far off. On a 24-bit depth (1.21.x) past about
  114 blocks four steps no longer fit in a 16th, so no pull both wins a tie with a face and stays under a cover that
  thick: the 32nd favours the glow, a block there still 13 pixels wide at 3400 by 1968 where stripes would show, and a
  quad under a carpet seen square-on showed 3% through it at 115 blocks and 24 to 61% at 180 (none at 15 degrees, none
  on 26.3 here, none without the pull). The 0.05 near plane is assumed: a mod moving it changes the step. Rejected: a
  fixed lift (it moves the fight farther out), a polygon offset (its unit is a different size on each format), a
  per-version bias.
- **When the light and the quads go on** (17 November 2026, the guide's table in section 7, read from `LevelFrame`, the
  loaders' wiring, `SolidPass` and `Backend.OverlayMoment`). Our renderer lights the opaque world at NeoForge's
  `AFTER_BLOCK_ENTITIES` (1.21.1), `AfterEntities` (1.21.11) and `AfterOpaqueFeatures` (26.1, 26.2), Fabric's
  `BEFORE_DEBUG_RENDER`, `BEFORE_TRANSLUCENT` and `AFTER_SOLID_FEATURES`, and on 26.3 at the end of the main pass's
  solid part; the second pass follows at NeoForge's `AFTER_TRANSLUCENT_BLOCKS` / `AfterTranslucentBlocks`, Fabric's
  mixin after the translucent layer (1.21.1), `END_MAIN` (1.21.11) and `AFTER_TRANSLUCENT_TERRAIN` (26.1, 26.2), and on
  26.3 right after the translucent terrain or, with improved transparency, after its passes, the overlay quads with it
  but for Fabulous graphics before 26.3, where they wait for the level's end. A consumer measured the rows of Fast and
  Fancy graphics on 1.21.1, 1.21.11 and 26.3, and of Fabulous on 1.21.11 and 1.21.1, overlay ghosts showing in front of
  glass and hidden behind a pane; not the shader pack's or 26.3's improved transparency. It also found that what a mod
  draws in its own pass after the translucent terrain takes the second pass's light where it writes depth (on 26.3 a
  ghost block went from 206,182,143 to 186,94,124), which is why the guide sends unlit markers to `overlayQuads()`.
- **Room for a shape, and a call that throws** (decided 17 November 2026, the design reviewed by the consumer;
  0.1.0-alpha.9). A mod drawing a box or a preview at the cap drew part of it: `corner` answers a corner at a time,
  and a mod kept the state across its quads. `LitQuads.room(quads)` says whether that many more whole quads fit, a
  quad begun counting, every batch's together; a query, as nothing else adds during a mod's call. A quad was already
  whole or nothing at the cap, its room taken with its first corner, which the javadoc now says. A call that throws
  now loses every quad it added, in all three batches, its room given back (`QuadBatch.dropCall`, from a mark at the
  call's start), where its whole quads stayed and one frame could show part of a shape before the drawing was
  dropped. Not played in game: the unit tests and the kit's contract test hold it, and no picture changes but a
  throwing mod's. Rejected: `quad(...)` with one colour for its twelve coordinates, which `room` makes unneeded and
  which cannot draw a halo's fade; a `box`, as mods want different faces (all six, those facing the camera, edges);
  corners given from the camera, one addition in the mod and no precision lost.
- **Corners from the camera** (decided 23 November 2026, asked for by a consumer; 0.1.0-alpha.16), where 17 November
  rejected them: every mod's renderer holds its geometry from the camera (a block entity's pose stack, the game's
  buffers), so each corner had the camera added back for Luminel to take off again. `LitQuads.cornerFromCamera(dx, dy,
  dz, argb)` takes one along the world's axes in floats, stored as given, otherwise as `corner` (room, a quad left
  short, the thread and the call), and a quad may mix the two. A name of its own, not an overload of `corner`: ints
  would pick the float overload, a place in the world read as one from the camera. Not played in game: the floats
  Luminel draws are those `corner` stores for the same place, as the unit tests hold.
- **Batches named by their moment** (30 November 2026, asked for by a consumer; 0.1.0-alpha.24). `quads()` and
  `overlayQuads()` said nothing of when each is drawn, and a consumer restated it in three javadocs and renamed them
  locally. They are now `LitFrame.beforeTranslucents()`, `additiveBeforeTranslucents()` and `afterTranslucents()`, and
  the kit's readers `cornersBeforeTranslucents` and `cornersAfterTranslucents`; the old names stay, deprecated, not
  for removal within 0.1. Rejected: under and over translucents, as a batch drawn after them still hides behind a
  window nearer than it.
- **Flashes** (decided 15 November 2026): `group.flash(light, ticks)` lights a light for a moment with no handle, for
  muzzle flashes, sparks and spells' impacts: drawn at full strength at once (the one light that does not fade in),
  it stays its ticks from the first frame that draws it, then fades out over three as a removed light does (counted
  from the first frame that saw it until 16 November 2026, when a short flash with shadows was found to run out while
  its backend held it back for its first shadow; a flash waits so at most a second). It belongs
  to its group (pose, priority, shadows, clearing, lease) but holds no index among its lights, so `set` leaves it
  be; before Luminel starts it is let go. Flicker and pulse on a light can come later, worked out in `Selection`.
- **Smoothing between ticks** (decided 16 November 2026, by a panel on API stability, mod authors and engine cost):
  `group.smooth(boolean)`, on for every group, its default held by the registry's `Group` alone and no public
  constant, as with shadows. Mods animate their lights from a client tick, twenty times a second, never from a
  renderer, whose culling by the block's own box lets a lease lapse while the light it casts is on screen; frames come
  faster, so a light dimmed or recoloured a step a tick stepped on screen. Smooth, the colour and intensity last set in
  a client tick, by the group's `set` or a handle's, are that tick's keyframe, taken as the registry ticks at the end
  of the client tick, after the level's block entities and entities have ticked, and each frame draws them eased from
  the keyframe before by its partial tick, at most a tick behind. Ends, facing, cone and reach are never eased but
  drawn as set from the next frame, so a list given in another order never sweeps a light across a room and shadows'
  visibility volumes, keyed on place and reach, are refitted no more often than before; lights added or dropped fade as
  ever, a flash is drawn whole at once, and the cap ranks lights as set, not as eased, so the ranking moves only as a
  mod sets its lights. `smooth(false)` draws each light as set from the next frame, for a chase or a strobe that wants
  hard edges. The rule for mods is one: set and renew from the client tick.
- **Standing in for a block's game light** (decided 16 November 2026, unanimously by a panel on API stability, mod
  authors and the engine, after a consumer's test and a prototype): `light.standingIn(boolean)` and `standsIn()` on the
  sealed `Light`, with covariant overrides, the flag kept in `Shine` so that equality, the hash and the text carry
  it, and `LightStatus.standIns()` beside `shadows()`. A lamp's block must give off the game's light, which is warm
  white, and a coloured light over it came out pale; a light told to stand in stands in for the light-emitting blocks
  that hold its point or that its stretch passes through, a block it only touches (within a sixty-fourth) included,
  so a machine's light on its front face counts, but not the block past a stretch's end (its blocks are found a
  thirty-second in from each end, so a strip across whole blocks leaves a torch past its end alone), and our renderer
  changes those blocks' game light in the picture (section 5), never the world's light. Off unless a light asks, for the
  whole major version. The other shape weighed, a group naming blocks (`group.standInFor(x, y, z)`), was right for a
  light outside its block but left mods to keep blocks and lights in step. The registry works out each placed light's
  blocks as it is placed or moved (`lights.StandInPlaces`), never from the frame's choice, so the cap, sight and fades
  change nothing; a flash, a light in a group that follows a pose and one in a ship's plot stand in for nothing; a light
  takes its blocks over as it fades in, or over 150 ms once their light is worked out if that comes later, and one taken
  away gives them back as it fades out, keeping them until its fade ends (section 5), but one told to stand in no longer
  lets them go at once; and a light whose blocks change twice within a second stands in for nothing until it has rested
  one. The status and `luminel:lights` say how many blocks the lights stand in for, how many lights are out of range
  (none of their blocks in the grid of the game's light round the camera, in a loaded chunk and among the nearest 256
  stood in for) and how many stand in for none, which only a light lying in or touching no block that gives off light
  does.
- **Each owner's lights are capped** (decided 15 November 2026, the farthest set aside from 16 November): a frame
  looks at no more than 4,096 of one owner's lights (`LightRegistry.MOST_LIGHTS_PER_OWNER`, sixteen times what a
  backend draws). Refused in order of arrival, as at first, a big build's lamps were lit by the order its chunks
  ticked in, near ones left dark and the log blaming the mod; now the owner's nearest the camera are in play and the
  rest set aside, their handles live but neither placed nor looked at (`lights.InPlay`), chosen again by quickselect
  over the owner's own list once the camera has moved four blocks or its count changed, at most every half second and
  at least every two, for lights that move; a light placed between choices comes into play if nearer than the
  farthest kept. Past 65,536 (`MOST_KEPT_PER_OWNER`) a light is refused as before, its handle removed and the log
  naming the mod once, so a mod that never removes its lights cannot fill the memory or slow each choice. The lights
  resource packs give blocks stay at 1,024, their own nearest first, so the registry never sets theirs aside.
- **Player's cap** (16 November 2026): `"maxLights"` in `config/luminel.json`, `"auto"` by default for the backend's
  own cap, draws fewer at once on a weaker machine; the status's `maxLights()` is the lower of the two.
- **Player's translucents** (17 November 2026): `"translucents"` in `config/luminel.json`, true by default; false
  turns the second pass off, its depth copy with it, for a weaker machine, as `/luminel translucents off` does until
  restart. Kept out of the API's status, as no mod's fallback depends on it.
- **Debugging tools** (16 November 2026): a mod author whose light does not show is told why in game, by client
  commands in the shipped jar rather than the play tests' alone. `/luminel lights [owner]` lists the ten lights nearest
  the last frame's camera with the one reason each was not drawn, the first of `Selection`'s own checks it failed
  (nothing draws, a kind the backend does not draw, hidden by its pose, no ship holds its plot, out of reach, then how
  far its choice got: below the cap in sight or not, waiting for a place or for its first shadow volume);
  `/luminel owners` counts each owner's lights, with those refused past its cap and cleared by a lease, which leave no
  light to list; `/luminel debug on` draws the nearest 64 within 48 blocks as lines with the game's own debug drawing,
  off until asked and never saved; and the debug screen has a line. All of it reads what the registry and the last
  frame's choice keep already (`lights.Inspection`), between frames, so the frame pays three assignments for it.
- **Why a light fared as it did, by key** (30 November 2026, the same consumer, which read hand-overs' reasons from
  pixel traces; 0.1.0-alpha.25): `group.whyFor(key)` gives a `LightState`, how the light fared in the last frame
  drawn: drawn, new, waiting for its shadow, past the cap, not drawable, waiting under its key, the group's level left,
  or none. Each of the debugging commands' reasons (`LightReason`, renamed from `LightState`) is one of them, read from
  what the frame keeps already; a light placed since the last frame is told by a frame count stamped on it as placed
  (`PlacedLight.placedAt`), as its unplaced fields read as a ship missing. Coarse, so it promises no renderer's
  internals, open-ended, so a switch keeps a default, and for logs and checks only: from a renderer it is a frame
  behind `shownFor`, which a fallback is drawn by. Per-owner counts were rejected for naming no key. Before Luminel
  starts it is none, the group answers another level itself, and the kit answers what a test stages
  (`TestLuminel.whyFor`), else by its fade and the status. `/luminel lights` gives each light's place key before its
  outcome, as the consumer's harness follows lights by it.
- **Leases**: `group.lease(ticks)` with `renew()` or `set(...)`: a group not renewed in time is cleared, so lights
  die when what keeps them alive stops. Renewed from the client tick of what holds the lights, not from its renderer
  (decided 15 November 2026): the game culls a block entity's renderer by the block's own box, so a lamp just out of
  view would lose the light it casts on what is in view. As a level's ticks stop while a single-player game is paused,
  so do the registry's: leases, fades and flashes stand still behind the pause screen.
- Input is checked: positions not finite, or reach not positive, are refused.

## 4. Stability and versioning

- The api package has no Minecraft or loader types, compiles for Java 17, and is also built alone as
  `dev.luminel:luminel-api`, as Blockpilot builds blockpilot-api; consumers compile against it (`compileOnly`) and
  never bundle it. A build check refuses Stonecutter comments in `api/`. A mod that bundles or shades it puts a second
  copy beside Luminel's, and whichever loads first serves every mod; Luminel looks once as it starts and warns,
  naming the jars (`compat/ApiCopies`, decided 15 November 2026), when its class loader finds the API twice (Fabric's
  sees every jar) or the API it runs with came from a jar not its own.
- The API's version is the mod's major.minor. 0.x until a second consumer has proved it, then
  1.0. Within a major version nothing public is removed or changed; types Luminel implements are final
  and may gain methods; `PoseSource`, the one interface consumers implement, never gains abstract methods.
  Deprecations name their replacement and stay a minor version at least; a real break goes into
  `dev.luminel.api.v2`, v1 kept as a shim. `LuminelApi.atLeast(major, minor)` says whether the Luminel running carries
  at least that version, so a mod built against a later API than the oldest it supports asks before calling what came
  later; it answers from two private numbers in `LuminelApi` (never a public constant, which mods would compile into
  themselves), which luminel-api's tests hold to `mod_version`, so a new minor version changes them too.
- No compile-time constants (16 November 2026): a `static final` field set to a literal is compiled into every mod
  that reads it, so the API's limits and defaults (`Light.MAX_REACH`, the `DEFAULT_*` values, `SpotLight.MAX_ANGLE`
  and the default cone) are set through a call (`Light.atRunTime`), and a mod reads those of the Luminel installed: the
  reach may rise to 64 under a mod compiled at 32. Mods compiled against an earlier alpha keep the values they inlined.
- Consumers declare it optional, NeoForge `type="optional"` with a `versionRange`, Fabric `suggests` with `breaks` on
  either side of the range, and pin the range (decided 16 November 2026): during 0.x, when a minor version may change
  the API, to the minor they compiled against, `[0.1.0-alpha,0.2-alpha)`, and `suggests` `>=0.1.0- <0.2.0-` with
  `breaks` `["<0.1.0-alpha.N", ">=0.2.0-"]`, for 0.1; from 1.0, when nothing public changes within a major version, to
  the major, `[1.0.0-alpha,2-alpha)` and `>=1.0.0- <2.0.0-`. Fabric never enforces `suggests`, so with `breaks` past the
  range alone an older alpha loaded and drew nothing (a consumer, 17 November 2026); a list in `breaks` breaks on any of
  its ranges (Fabric Loader's `ModDependencyImpl.matches`, checked against 0.16.14). Each bound sits below its version's
  first alpha, as Maven and Fabric both put a version's alphas before it: `[0.1.0-alpha,0.2)` would take 0.2's alphas,
  whose API may differ (checked against Maven's `VersionRange`). The ranges documented until then ran to 1, which let a
  0.x minor change the API under a mod that had declared it. The lower bound is the version the mod compiled against,
  and every change to the API raises the version, an alpha number while in alphas (the owner, 16 November 2026: the API
  changed all night under 0.1.0-alpha.0, so a range from it admitted jars without what a consumer called); apiDump
  refuses to write a changed API under the version the dump already names. 0.1.0-alpha.1 is the API as of that morning.
  0.1.0-alpha.2 adds the moment after the lights (section 3). 0.1.0-alpha.3 changes no API, only the dump's text, which
  now records sealed classes and deprecations. 0.1.0-alpha.4 reads the limits and defaults at run time, hands a group's
  settings over as one value and sets a group's lights from a list. 0.1.0-alpha.5 changes only Luminel's own side,
  `LightEngine`: `hasLights`, so that a group emptied by its owner, its lease or the level is not logged as given lights
  both ways, and `GroupSettings.defaults()`, the one place a group's defaults are held, which the engine and the test
  kit both start from. 0.1.0-alpha.6 adds the quads a mod draws at the moment after the lights (`LitQuads`, section 3).
  0.1.0-alpha.7 adds a handle for each drawing after the lights (`LitDrawing`, section 3), keeping the call that
  returned none, deprecated. 0.1.0-alpha.8 adds the quads drawn once translucent blocks are (`LitFrame.overlayQuads`,
  section 3). 0.1.0-alpha.9 adds `LitQuads.room` (section 3). 0.1.0-alpha.10 changes no API but holds the test kit's
  `TestLuminel.corners`, first published under alpha.9's coordinates, so a machine holding the earlier alpha.9 kit
  failed to compile against it with no clue why (17 November 2026): a new public symbol in the kit raises it too.
  0.1.0-alpha.11 changes no API but how every light looks, the falloff and brightness the owner chose (section 5, 19
  November 2026), so that a jar of either look says which it is. 0.1.0-alpha.12 adds a segment's colour running
  from one end to the other (`SegmentLight.colours`), standing in for blocks of a light level (`Light.standingInFor`)
  and groups tied to a level (`LightOwner.group(Object)`, with `LightEngine.level()` on Luminel's side and the kit's
  `enterLevel` and `leaveLevel`): three additions the first consumer asked for and reviewed as one release, so one
  version (20 November 2026). 0.1.0-alpha.16 adds corners given from the camera (`LitQuads.cornerFromCamera`,
  section 3). 0.1.0-alpha.17 adds groups kept for a key (`LightOwner.groupFor`, `keptGroup`, `forget`, section 3).
  0.1.0-alpha.23 adds lights kept by key (`LightGroup.set(Map)`, `shownFor`, `drawnFor`, `continued` and `shareKeys`,
  with `LightEngine`'s keyed calls and `GroupSettings.shareKeys`, and the kit's `keyedLights`, `shownFor` and
  `Settings.shareKeys`, section 3). 0.1.0-alpha.24 names the batches of quads by when they are drawn
  (`LitFrame.beforeTranslucents` and the others, and the kit's corner readers alike), the old names deprecated
  (section 3), and the kit's `start()` drops the drawings after the lights (below). 0.1.0-alpha.25 adds lights kept by
  place (`LightKey`, `LightGroup.setByPlace`) and why a light fared as it did (`LightGroup.whyFor`, `LightState`, with
  `LightEngine.whyFor` and the kit's `whyFor`), section 3.
- A compatibility gate (decided 15 November 2026): `luminel-api/api/luminel-api.api` holds the API's public and
  protected signatures, read from the compiled classes by the toolchain's javap with constants' values, a sealed
  class with what it permits and deprecations marked (javap's verbose text alone says them), each class's members
  sorted; `checkApiDump`, part of the build, fails when the API differs from it, and `apiDump` writes it
  afresh, committed with the change it records, so no change to the API goes unseen. Both refuse signatures changed
  from the dump at git's HEAD under the version it names (skipped without git), a missing dump, and a compile-time
  constant, which javap prints with its value. Once a release is published, a check against the last published jar
  (japicmp) can join it.
- The README's Java examples are what consumers copy, so each is held verbatim in luminel-api's tests
  (`dev.luminel.examples`, outside the API's package), compiled against the API's public types alone and run: a lamp
  set from its block entity's client tick, and a glow following an entity by a pose interpolated by partial tick. So
  are the guide's (`docs/guide.md`, 16 November 2026), a task a section, which a panel found the documentation mod
  authors lacked: each runs against the test kit below, the few classes of Minecraft's it names stood in for under
  the game's own names, so an example that compiles but no longer does what its section says fails too.
- A test kit for mods (16 November 2026, asked for by the owner after the day's look at other libraries):
  `dev.luminel:luminel-api-testkit` (`luminel-api-testkit/`), at the library's version, Java 17, depending on the API
  alone and on no test framework, so a mod unit-tests its Luminel code without the game. `TestLuminel.start()` starts
  the API with the kit's engine in Luminel's place the first time in a JVM, the API starting once, and resets the kit
  on every later call, so a mod calls it before each test and its test classes share the JVM; the thread that first
  calls it is the client's main thread from then on. The kit holds lights by owner, group and index with their
  handles, settings (Luminel's defaults where none were given), leases and flashes, run down by `tick()`, notes each
  call, and answers the status and each light's fade as the test sets them: Luminel's own renderer drawing every light
  whole until told otherwise, and 0 for a light whose kind the status does not draw. A reset does what leaving a level
  does, groups' settings and what was handed to `afterLights` kept, as the API hands both over only once. luminel-api's
  own tests and the guide's examples run against it in place of the recording engine they had. It is not the API, but
  its public signatures have a dump of their own, checked as the API's is (17 November 2026, once `corners` had shipped
  unseen under alpha.9); like the API it goes only to the local Maven repository for now. The kit cannot reach
  the registry, so its set and lease follow the registry's in code of its own, its defaults are the API's
  (`GroupSettings.defaults()`), and every node's `KitContractTest` plays one script against both through the API,
  comparing lights, flashes, handles and settings after each step and tick (16 November 2026, after an independent
  review found them drifting). It draws no frames, so a flash's ticks run from its placing, it keeps every light
  placed, and a drawing after the lights that throws is dropped as in Luminel but its failure thrown to the test.
  `dropAfterLights()` (0.1.0-alpha.9, asked for by a consumer) drops every drawing as Luminel drops one that throws,
  so a mod's test sees its own pass take over, which it could not stage before: its drawing's handle is its own and
  its drawing never throws on cue; and its test classes start without the drawings of those before them, where each
  had handed over a drawing that did nothing and removed it after. `reset()` still keeps drawings, so code handing
  its drawing over once a JVM, as the guide teaches, and the tests already written keep working. From 0.1.0-alpha.24
  (30 November 2026, asked for by a consumer, every one of whose tests began with `dropAfterLights()`) a later
  `start()` drops them too, and `reset()` alone keeps them; no test here needed them kept. Rejected: a frame
  whose corners throw, which tests the mod's catch rather than Luminel's and needs a hook in `LitFrame`.
  `TestLuminel.corners(frame)` and `overlayCorners(frame)` (17 November 2026, after a mod author with no prior
  knowledge decoded `LitQuads.corners()` by hand) read a frame's quads back as corners at their places in the world,
  their colours as drawn, times their alpha and alpha 0 where they add; `Corner.blended` and `Corner.added` give what
  a colour a mod passes reads, rounded as Luminel rounds it. Rejected: un-multiplying the alpha back out, which
  rounds a channel off by more than one at a low alpha and cannot recover an adding quad's alpha.
- Maven: `publishToMavenLocal` now, the api jar with its sources and javadoc jars (both licences in each), so a mod's
  IDE shows the API's own words; the api jar attached to releases later. Maven Central for the API and the kit from
  the owner's first release (set up 1 December 2026): the build signs both given a key and uploads them as one
  deployment, never releasing it, through the hand-started publish workflow ([releasing.md](releasing.md)). The POM
  names JOML at the version the API compiles against (17 November 2026), so a plain unit test has it without the
  game; a mod's compile classpath takes the game's own, the newer of the two.

## 5. Rendering

- **One renderer, written once** (16 November 2026): `render/DepthLights` in the shared tree keeps the renderer's
  state and runs each frame's sequence, and the light shader's body is one shared include
  (`assets/luminel/shaders/include/depth_lights.glsl`, in the form Veil accepts). A version tree holds only the GPU
  calls behind `render/DepthGpu` (an RGBA8 texture made and written, a uniform block written, the scene copied, the
  pass drawn and timed) and a shader header of about twenty lines. Before, each of three trees held the whole
  renderer and the whole shader, every feature was written three times (cones, surface colour, stand-ins), and the
  copies drifted: 26.3's lacked `showed()` and its timer stopped collecting. Two trees: `src/1.21.1` (plain GL: a
  `ShaderInstance`, the depth texture's GL id, raw GL uniform buffers, drawn into a framebuffer of our own holding
  only the main colour, never sampling depth from the framebuffer being drawn); `src/1.21.11` for every version from
  1.21.11 on (`RenderPipeline`, `RenderPass`, `MappableRingBuffer`, the pipeline builder's changes behind Stonecutter
  conditions; 26.2's Vulkan path, its zero-to-one depth range and its reversed depth, cleared to 0, told to the
  shader, never assumed; 26.3's GPU API under `com.mojang.renderpearl`, renames Stonecutter makes, and its one open
  main pass). A fallback tree for 26.3 was weighed against folding it in with `//? if >=26.3`: the fold left no file
  behind, where the fallback would have kept eight and a rule in the build for which tree wins.
- **Where**: after opaque features, so entities are lit and water draws over a lit floor (NeoForge 1.21.1
  `AFTER_BLOCK_ENTITIES`, 1.21.11 `AfterEntities`, 26.1 and 26.2 `AfterOpaqueFeatures`, 26.3 `AfterLevel`; Fabric
  `BEFORE_DEBUG_RENDER`, `BEFORE_TRANSLUCENT`, `AFTER_SOLID_FEATURES`, `END_MAIN`). Translucent terrain is lit by a
  second pass after it (Translucent geometry, below), particles in their own shader (Particles, below); clouds and
  weather stay unlit. 26.3's main pass
  runs from the opaque terrain through the translucent as one open render pass, whose depth cannot be read inside
  it and which no event may close, so there a mixin hands over the end of its solid part and the translucent terrain
  drawn, and the pass is closed and opened again round each of our two (26.3, below); `AfterLevel` and `END_MAIN`
  stay as what draws the frame should the mixin not apply. Matrices: the game's own projection buffer (with view
  bobbing)
  inverted in the shader from 1.21.11 on; on 1.21.1 the game's projection (`RenderSystem`'s, with view bobbing)
  inverted in the shader too, and the events' view.
- **Items under the first pass** (17 November 2026). A consumer saw a diamond sword in a frame go dark slate under a red
  run standing in, on 26.3. That is the stand-in working: the sword kept the wall's share of each channel (green 0.52 of
  the game's against the wall's 0.51), a cyan blade reflecting little red. The fault lay on 1.21.1 and NeoForge's
  1.21.11, where the game holds the items in the level (in frames, dropped, held, on display) back past the opaque
  moment, in a translucent batch of its own, with shields' patterns (and banners' on 1.21.1): they kept the warm game
  light, lit on 1.21.11 only by the second pass at 0.4 and on 1.21.1 not at all, as the depth for that pass was copied
  after them. `LevelFrame.atOpaque` now ends those batches before the lights, in a frame that may draw; 26.x draws its
  items cutout among the solid features, and Fabric's 1.21.11 moment came after them already. On 1.21.11 truly
  translucent block items (stained glass) have a batch of their own and stay with the second pass; on 1.21.1 without
  Fabulous graphics the game puts them in the items' batch, so the first pass lights them too, as surfaces. Either way
  that batch is drawn before the translucent terrain and writes depth, so the game hides the water or glass behind a
  glass item as before. With Fabulous graphics 1.21.11 draws items into a target of their own, its depth
  begun as the opaque terrain's and composited by depth once the level is drawn (1.21.1's keeps them in the main target,
  as 26.x does its cutout items): there the first pass is drawn a second time, by the shader's `ITEMS` variant, into
  that target from a copy of its colour, lighting only the pixels it holds whole, so the items are lit as surfaces,
  stand-ins and all, and its alpha is left as the game drew it for the game's composite. It costs the copy and a texel a
  pixel, 0.03 to 0.09 ms on the dev client under other agents' load (docs/checks.md). Rejected: a mixin moving the
  moment to just before the translucent terrain, which would light the block outline and the gizmos too; the second
  pass's `TRANSLUCENT` variant over the items' target, which would light them at 0.4 without stand-ins, the warm game
  light kept; a mixin drawing items into the main target with Fabulous graphics, changing the game's composite.
- **Shading**: additive (the light's own colour, but for some of a strongly coloured surface's, below). The scene and
  hue shapings, which multiplied the light by the scene's colour or hue and were kept for comparison behind
  `/luminel shaping`, went on 16 November 2026: no play test played them, and surface colour, stand-ins and the gain
  near a source had been built for additive alone. The renderer screens each light into
  the headroom the surface has left,
  `out=1-(1-scene)*(1-light)`, in any order and never past white, where plain adding blew overlapping lights out (the
  panel, 15 November; fixed in the renderer, not an API field, and stated in `Light`'s javadoc): on every tree the
  blend `ONE, ONE_MINUS_SRC_COLOR`, a quad's lights screened into one another in the shader. It weakens light on
  mid-bright surfaces (night floor pools, noon pools most). Every tree gives some of it back: each light first grows
  by the share of each channel the surface showed before any light, `min(light*(1+scene), 1)` from a copy of the
  scene, so a lone light gives `scene+light*(1-scene^2)`, and the lights still meet in any order and never pass white;
  measured against adding on the moonlit white floor, 97% of a red pool and 77% of a blue on 26.3 (81% and 50%
  screened alone), 97% and 78% on 1.21.11 (81% and 52%), 96% and 81% on 1.21.1 (79% and 56%), noon pools about twice
  as strong as screened and unclipped, strip cores 246 and 254 where screened they stopped near 211 and 225. On 26.3
  it costs 0.05 ms more at 16 and 64 lights and 0.3 ms at 256 seen from above, 0.2 to 0.6 ms with the lights round the
  camera; on 1.21.11 the copy and the growth are lost in the noise between two rounds (0.16 to 0.18, 0.30 to 0.42,
  0.80 to 0.96 ms at 16, 64 and 256 from above and 1.16 to 1.18 ms for 32 round the camera, with or without them), and
  1.21.1 with them reads 0.24, 0.45 to 0.48, 0.83 to 0.92 and 1.19 to 1.21 ms against the table's 0.22, 0.40, 0.91 and
  1.20 without. Growing more clipped the noon floor under many lights. Before it grows, each light is multiplied by the
  surface's own colour, as every renderer that knows that colour multiplies by it (16 November, every tree): the scene
  copy divided by the game's own light on the surface as the game lit it (`luminelSurface`), taken against white
  concrete's own colour (its brightest channel, 0.84, counting as white, so a white surface takes a light whole), so a
  white light leaves black wool dark and shows bricks' mortar and grass's blades through it, and a red light barely
  shows on lime. The game's light comes from the grid of it round the camera (`render.GameLightGrid`: block and sky
  light a byte a block in the occlusion grid's window, `render.SectionWindow`, read from the light engine's stored
  nibbles within a quarter of a millisecond a frame (a section takes some tens of microseconds, so the window round a
  camera arriving fills within some tens of frames), told of chunks and, by a mixin at `ClientChunkCache.onLightUpdate`,
  of each section whose light the engine changes; each section a 64 by 16 rectangle of an RGBA8 texture of 512 by 1024,
  uploaded as its bytes change, at most 64 a frame), read in the layer of air before each pixel's face as the game's
  smooth lighting reads it (`game_light.glsl`: each corner the mean of its four blocks' levels, a block giving none
  taking the face's own and darkening the corner by 0.2 of 1 as the game's ambient occlusion does, the corners blended
  over the face), through the lightmap read as each version's terrain shader reads it, times the face's shade for its
  facing (0.5 down, 1 up, 0.8 and 0.6 across, the Nether's 0.9 from the dimension). Interpolated straight between the
  blocks' middles instead, it left bright lines along the valleys between torches; with the corners as the game makes
  them, a white concrete room lit by four torches comes back as 0.81, 0.83, 0.84 at every spot read, from its darkest
  middle to beside a torch, and the palette's wools as their textures. Three gates remain: the game's light on the
  surface dimmer than any room's (its brightest channel from 0.015 to 0.03, as under the Darkness effect), where the
  surface is taken for a mid grey (0.4 of white); that light too dim to show colours (from 0.2 to 0.35; a closed room
  at night reads 0.1, moonlight 0.49), where a surface gives only its brightness, so a lamp in a dark room keeps its
  own colour on walls as dark as they are (until 16 November 2026 it kept its strength there too, see the dim room
  below; since 17 November a block's brightness comes from the surface grid below where the picture is too dim, its
  hue behind the same gate);
  and a pixel too dark for its hue to be more than 8-bit rounding (0.04 to 0.08) gives only its
  brightness. Beyond the grid's 48 blocks, fading in from 40, and for a light aboard one of Sable's ships,
  whose blocks the game lights by their plot's light, a surface is taken to lie in the light that light hangs in
  (`render.GameLight`; the grid is read once a pixel, and each light takes its own from that), as the whole term did
  before: it multiplied a light only by a strongly
  coloured surface's hue (`mix(1, hue^1.5, gate)`, gated on saturation from 0.25 to 0.5), which kept grass green but
  painted black wool, a black cow and dark grass in the light's full strength and washed every texture under it flat.
  The panel's per-pixel proposal was prototyped on 1.21.11 NeoForge and shot against that term, both in turn in one
  session through a switch since removed, with four other variants: the old term with the game's light per pixel
  (which changed nothing visible but in mixed light), the surface's colour with a floor of 0.3 (which put a grey glow
  back on black wool and pink on grass), and the old saturated hue times half or all of the colour's brightness (between
  the two), judged by sheets of each scene side by side and beside the night's Veil shots, kept outside the repository;
  the committed form shoots within 5 of 255 of the variant chosen on every lit pixel but a crease's line. The closed
  stone room (a red light and a blue, and a blue alone), the strip room (16 strips, closed) and the orange room (8
  strips round the stone room) are lit the same to the bit; the rest below. The lights hang 1.5 blocks over the floor,
  so the pools are stronger than in the table above; texture kept is the mean local contrast of the pixels a light
  raised, lit over unlit, 1 keeping the surface as the night showed it:

  | 1.21.11 NeoForge | before | per pixel |
  |---|---|---|
  | red and blue pools on the moonlit white floor | +163, +109 | +159, +109 |
  | the same at noon | +43, +33 | +42, +33 |
  | a blue lamp in a closed red wool room | +84 | +84 |
  | a blue light in a white room lit by torches | blueness +148 | +149 |
  | strip cores on the floor; on a wall | 81 250 146; 73 255 133 | 80 249 146; 72 255 133 |
  | 32 green strips on a white wall: green at 255; saturation | 35.7%; 0.48 | 34.6%; 0.48 |
  | 64 lights at midnight: lit grass green-hued; its rise; floor at 255 | 61.9%; +60; none | 61.1%; +38; none |
  | the same at noon | 65.5%; +52; none | 66.4%; +34; none |
  | texture kept: the palette under white, red, blue light; at noon | 0.59, 0.55, 0.56; 0.65 | 0.92, 0.90, 0.96; 0.92 |
  | texture kept: the grid's grass at midnight, at noon; entities | 0.35, 0.47; 0.94 | 0.94, 0.83; 1.22 |
  | a white light on black wool (the rise of each channel) | +161 +161 +160 | +20 +20 +20 |
  | a red light on red wool; on lime wool (red's rise) | +95; +66 | +73; +75 |
  | a blue light on blue wool; on black wool (blue's rise) | +69; +160 | +52; +20 |

  Cost on 1.21.11 NeoForge, by the pass's timer at the dev client's window, frame rate unlimited, the two taken in turn
  in one session through a switch since removed, four rounds, the grids and the strip room as in Occlusion below. It
  could not be timed with the GPU to itself: other agents' game clients ran throughout (two of Luminel's and one other
  mod's), so the times wander between rounds by up to a millisecond, and only a round's difference counts, in ms:

  | | before | per pixel | per pixel over before, round by round |
  |---|---|---|---|
  | the strip room | 2.22, 2.05, 2.27, 2.41 | 2.48, 2.40, 2.35, 2.64 | +0.26, +0.35, +0.08, +0.23 |
  | 16 lights from 48 blocks up | 0.35, 0.36, 0.36, 0.38 | 0.43, 0.40, 0.39, 0.36 | +0.08, +0.04, +0.03, -0.02 |
  | 64 lights from 48 blocks up | 1.11, 1.18, 1.19, 1.17 | 1.11, 1.13, 1.21, 0.91 | lost in the noise |
  | 256 lights from 48 blocks up | 2.57, 2.40, 1.92, 3.94 | 2.30, 2.74, 3.31, 4.01 | lost in the noise |
  | 32 lights round the camera, moonlit | 5.44, 5.62, 5.48, 5.67 | 6.30, 6.63, 6.36, 6.38 | +0.86, +1.01, +0.88, +0.71 |

  Reading the corners costs most where every pixel of the screen is lit by two quads under the open sky; in a closed
  room at night a face's own block, read first, showed it too dark for the corners to matter, and the strip room cost
  0.4 to 1.0 ms more before that was so; since the dim room below a dark room's corners matter, and that first read
  is gone. Read with an array of the nine blocks, as first written, the 32 lights round
  the camera cost +0.4 to +2.3 ms. The grid costs the CPU 0.010 ms a frame once read (0.06 ms at worst), 0.016 to
  0.023 ms while a light is carried across sections, at most 0.36 to 0.40 ms in the frames of a crossing and 0.48 ms
  after flying 200 blocks; the play tests read 0.02 ms a frame on every tree. Not timed on 26.3 or 1.21.1.

  Light on a dark surface the game lights is weaker than it was, as it is under every renderer that multiplies: red on
  red wool keeps 77% of what it had, the grass under the grid two thirds, grey stone about 60%; on white surfaces the
  light is as strong and saturated as before (as it was, until the dim room below, on any surface in a dark room). 26.3
  (NeoForge on OpenGL) adds within 4 of 255 of the light 1.21.11 adds in the same scenes on 99.8% of the picture or
  more, and 1.21.1 NeoForge matches 1.21.11's measures (lit grass green-hued 60.9%, its rise +37, texture kept 0.92
  under the grid and 0.93 on the palette). The `surface` play test's red light raises lime wool's redness by 50 against
  the pad's 88 and black concrete's red by 5 to 8 against the pad's 100 on every node played, where the old term raised
  black concrete's by 111 against 105; the `strength` play test compares the pad with the closed room's dark floor, +100
  against +110. The ungated form, each light times every surface's own colour as Veil draws it, is still not taken: it
  left the blue lamp in the red wool room +8 on 1.21.11, as dim as under Veil, where the game shows the wool too dark to
  have a colour. Since the dim room below a surface in dim light gives its brightness, not its hue, and that lamp
  reads +89.
  Near its source a light shows on a surface more than the surface's own colour lets it (16 November, every tree,
  `luminelOnSurface`): by `1 + 6 b exp(-d^2)`, b the share of white the surface's own colour reaches and d the distance
  in blocks from the nearest point of the light's stretch, never past what white shows. A real light's strength climbs
  steeply as its source nears, where ours stays flat within a block or two of it, so a dark surface never showed a
  light's colour strongly however near. It matters for LED strips: a strip block gives off the game's light (level 12 at
  full glow), which lifts the wall it lies on past the gate, so the multiplied look applied in just the rooms that
  script lights, giving off none, had left as saturated as ever: a red strip raised the red of the grey concrete it lay
  on by +49 by it, where with no game light it raised it by +199. Weighed by a panel, then played on 1.21.11 NeoForge
  through a dev switch since removed, every variant in turn in one session: a red strip of reach 12, four blocks long,
  lying on a wall's face with light blocks of level 12 in its cells, on grey concrete, deepslate, dark oak and white
  concrete, under the night sky and in a closed room, with torches three blocks off its ends and without (which changed
  nothing within two blocks of the strip, its own light lifting the wall past the gate either way); a strip lying on the
  floor along a grey wall's foot; the strip room with light blocks along its strips; and as guards the palette under
  white and red lights half a block off it and under a white strip along it, the grid over grass, the night floor and
  the dark stone room. Variants: the surface's brightness floored at 0.3, 0.4 and 0.5, its hue kept, which lit a strip's
  whole wash (grey +86 to +110 by it, +47 to +61 a block up) but put a grey disc back on black wool under a white light
  (+67 to +97 against +21; the term before the surface's colour, +161), took some green off grass (60.0 to 60.3% of it
  green-hued against 61.4%) and washed textures out (texture kept on the palette 0.62 to 0.69 against 0.92); an exposure
  curve, `1-(1-y)^a` on each channel, white exact, weaker by a strip (grey +79) and whitening coloured wool by a white
  one; the light itself grown near its source, which burnt coloured wool to white by a white strip; the surface grown
  near its source up to white, its hue kept, which lit grey +164 by a strip but black wool +67 by a white one, any gain
  in proportion to the surface's own colour lifting black wool by as much as grey; and the form taken, whose gain grows
  with the surface's brightness, so black stays near black. Gains of 2 to 8 and reaches of 0.35 to 1 block were tried (a
  reach of 0.5 left a hot line that read as the strip itself rather than its light on the wall); 6 and 1 block are
  taken. The sheets of every scene under every variant are kept outside the repository (the night's look-experiment
  folder, sheets, sheets2 and sheets3). The redness a red strip adds (red's rise for the walls), 1.21.11 NeoForge:

  | spot | as landed | near the source |
  |---|---|---|
  | grey concrete 0.35 blocks over the strip; a block over it | +49; +27 | +125; +45 |
  | deepslate, the same | +62; +42 | +153; +81 |
  | dark oak planks, the same | +59; +33 | +151; +56 |
  | white concrete, the same (white is held to what it showed) | +109; +74 | +109; +74 |
  | grey concrete over a strip on the floor along its foot, 0.15 and 0.6 blocks up | +61, +41 | +142, +82 |
  | black wool under a white light half a block off (each channel) | +21 | +30 |
  | black wool 0.35 and 1 block over a white strip | +20, +12 | +32, +15 |
  | texture kept: palette, white light; white strip; oak; deepslate | 0.92; 0.92; 1.00; 0.99 | 0.90; 0.84; 1.07; 0.99 |
  | lit grass under the grid green-hued; its rise | 61.4%; +37 | 61.4%; +37 |

  On white and wherever the gate leaves a light its own colour the gain is held to 1, so the night floor's pools and the
  dark stone room are lit as before (the form with a reach of 0.75 shot the floor within 5 of as landed), and the closed
  room and the torches read within 2 of the open wall under every variant of the first round. The `grey-wall` play test
  holds the strip on grey to at least +90 0.35 blocks over it (+108 to +109 on 1.21.1, 1.21.11 and 26.3 NeoForge, +43 as
  landed on 1.21.11); the `surface` check's lime wool rises +58 against the pad's +88 to +89 where it rose +50, still
  within its 70%, and black concrete +8 as before; `end` and `cove`, on white, read as before. It costs a nearest point
  and an exponential a light at each pixel it reaches: by the pass's timer at the dev client's window on 1.21.11
  NeoForge, the two taken in turn in one session (the shader swapped and the game's resources reloaded between them),
  three rounds, with another agent's game client running throughout, 0.05 to 0.11 ms more for 64 lights seen from 48
  blocks up (1.1 to 1.2 ms), 0.14 and 0.16 ms more (once 0.65) in the strip room with light blocks along its strips (2.7
  to 3.3 ms), and lost in the noise for 256 lights from above and 32 round the camera.
  Near its source a light grows by its face's colour (5 December 2026, every tree, `luminelNearSource`). The cap was
  worked out for each pixel from its own surface, so right by a strip every texel of a textured face grew to the same
  colour and its texture went: in a dev client a consumer's red strip lying on a stone wall left the wall 0.73 of the
  stone's local contrast at the strip's own reach and 0.71 at a reach of 12, on 1.21.1 NeoForge. b is now the share of
  white the face's own colour reaches, its palette entry (`luminelBlockColour`), as far as that colour is known
  (`LuminelBlock.known`, read at any brightness, where `counts` still gives way to a bright picture) and the pixel reads
  as one of the face's texels, weighed by exp(-(a / (4 c + 0.1))^2), a the pixel's own share over the face's less 1 and
  c the face's contrast: a sheep on black carpet, in the carpet's cell, grows by its own. A face's texels grow alike and
  keep their ratio, the face's colour held to what white shows and a brighter texel passing it by its ratio as far as
  the headroom lets each channel in; blackstone's texels by a light keep 0.28 and 1.54 of its mean where the cap for
  each pixel gave 0.18 and 1.91. The two aims meet near the cap: a texel 2 to 3 deviations off its face's colour grows
  less than one nearer it, by up to 0.14 of white on stone and 0.3 to 0.45 on faces of contrast 0.3 and more, bright
  specks above the colour (ore in deepslate) and, on a bright face, pixels just under it. No one curve keeps both a
  texel's ratio and an outlier's own gain; it shows only within about a block of the light, plainest where the game's
  light is dim. A share of 0 grows by at most 1, not 1 / 0.0001, as one may now come with a surface that is not black. A
  dark pixel in a textured block's cell, a mob on a brick slab, keeps some of the face's pull (at contrast 0.25, a black
  one 0.37 of the face's share). Where the surface grid holds no colour the gain is still each pixel's own, so a strip
  still flattens a stone deck aboard one of Sable's ships, a moving Create contraption, a block entity drawn without the
  block's quads, a plant, and anything past 48 blocks. `stone-by-strip` keeps 1.01 to 1.03 of a stone block's contrast
  along a strip standing in, where main keeps 0.76 to 0.78, on 1.21.11 and 1.21.1 NeoForge, 26.3 Fabric and under
  Sodium; every check played held, `grey-wall` at +70 to +71. The palette is now read for bright pixels too, two texels
  once a pixel, and a texel's light passing 1 by a source sends a few more pixels between two strong lights through the
  stand-in shader's light-by-light path: 64 lights seen from 48 blocks up cost 2.21 and 2.23 ms against 2.14 and 2.15
  (main, fix, fix, main, on 1.21.11 NeoForge), about 0.075 ms not traced to a cause, and the strip room standing in read
  0.21 ms more in one fix run of two and the same in the other (docs/checks.md, 5 December).
  No RGBA16F light buffer until every tree has a float colour format. The spike's falloff was too steep;
  it now falls by the distance as a share of the reach, tuned by screenshots, so a light keeps 45% of its strength
  halfway to its reach and a longer reach lights its middle more strongly.
- **The moon yields to the lights, the owner's choice** (23 November 2026, every tree, the play tests'
  `luminel:moonyield off` its control): at midnight a strong coloured light did not own the wall beside it, as the
  moonlight there stayed whole under it. A consumer's piece running red to blue, standing in at the foot of a white
  wall, read the wall by its red end 105,48,81, pink, where shut in from the moon it read 92,31,42, and the owner's
  room read pastel for the same look. An eye near a lamp adapts to it and the dim moonlight on what it lights stops
  counting. So the sky's part of each lit pixel's base, the game's light at its sky level over its light at sky level
  0, through the lightmap and read at the face's corners as smooth lighting reads them, as the stand-in maths take a
  block's light out, keeps sky^2 / (sky^2 + added^2) of itself, by luminance in the light the screen gives off (gamma
  2.2) against what the lights add there (`skyYielded`): all of it away from the lights, little under a strong one,
  and never more yielded than leaves the pixel, the lights screened into the lowered base as ever, as bright by
  luminance as unlit, whatever the light's colour against the surface's. That wall now reads 93,32,50, keeping 0.09
  of the moon's light. No threshold and no time of day: a closed room or a cave holds no sky light and reads as
  before, and by day a strong light on white concrete reads 2 to 4 levels less than without the yield, still above
  the unlit wall; by the model's own bound a light can still move a sunlit face a few levels, so nothing gates it off
  by day. The first form, sky / (sky + added), yielded as fast as a light began to add, so a ring 0.8% darker than
  the moonlight rounded the pad's red light; starting soft, the yield is at most 0.65 of what the lights add, and in
  sweeps of one to eight white lights and a strip at noon and midnight, yellow and red concrete under blue lights at
  noon, the pad's red light and a wall lit by a strip, no pixel reads below the unlit picture (docs/checks.md,
  23 November). Lowering the base needs the unblended write, so a lit frame is drawn unblended while the game light's
  texture holds sky light anywhere round the camera, each section as last uploaded: a lit pixel reads the lightmap at
  sky level 0 at its four corners where its face holds sky light. It was the stand-in shader's at first; the sky path
  draws such a frame with no light standing in since 24 November (below). A frame whose texture holds none, deep
  underground or in the Nether, draws by the plain shader as before. Translucent surfaces, particles and the hand keep
  the moon whole.
- **The sky path** (24 November 2026, every tree, the play tests' `luminel:skypath standin` its control): since the
  moon yielded every lit frame under open sky was drawn by the stand-in shader, and the cost scan of 23 November found
  the plain shader drawing the same lights in half its time at the dev window and 0.60 to 0.66 of it at 3400 by 1964,
  the yield's own maths costing nothing: the rest was the stand-in shader's sums, its look through every light for one
  standing in and its size, registers held for code a pixel no light stands in at never runs. A frame whose sky's light
  yields with no light drawn placed standing in is drawn by a variant of its own (`SKY_YIELD`): the stand-in variant's
  way with such a pixel, the first grid read for the sky's part, each light summed once and grown whole, or added again
  where it cannot be, written unblended, without the second grid, the look or the rest. It draws such a frame to the
  bit as the stand-in shader did, pixel by pixel on the pad, round a pillar and on a wall, at full and half resolution
  (`sky-path`). Each light's boosted light added one by one, as the plain shader adds it, was 5 to 10% faster still but
  moved 1.6% of the pad's pixels by a level, the closed form's rounding against the loop's, so it is not used. On
  1.21.11 at 64 and 256 points under the moon the pass took 4.76 and 8.57 ms by the stand-in shader and 3.02 and 5.42
  by the sky path at the dev window (0.63 to 0.64, the same from the eye), and 0.68 to 0.74 of it at 3400 by 1964,
  where the plain shader takes 0.51 to 0.52 and 0.62 to 0.66; on 1.21.1 0.63 to 0.65 and 0.68 to 0.72 (docs/checks.md,
  24 November).
- **A pixel tries only the lights that can reach it** (24 November 2026, every tree): the cost scan found a light a
  pixel tries but lies out of reach of costing half one reaching it, its shading worked out before its falloff says
  it gives nothing, and from the eye among 256 lights 78 tried of 12 reaching, as every light within reach of the plane
  through the eye is tried by every pixel and the tile grid was laid out to four slopes either side, past the screen.
  So a light whose reach the pixel lies past now costs its nearest point alone (`pastReach`, exact, as the falloff is
  nothing there); a light whose reach lies wholly past one of the screen's side planes is left out of the frame; and
  the tile grid is held to the screen's slopes, a fiftieth wider each side, a light reaching past them listed in the
  edge tiles, where a pixel past them looks it up, so no pixel loses a light whatever the margin. The screen is read
  from the projection the level is drawn through each frame, view bobbing, a hurt camera's tilt and the nausea's warp
  in it, not from the options: 1.21.1's `RenderSystem` holds it, and from 1.21.11, where the game keeps it on the GPU
  alone, each loader's mixin takes it as the game writes it there (`LevelProjection`); where it cannot, no light is
  left out and the grid is laid as before. On 1.21.1, against the sky path before it, the pass from the eye among 256
  points took 0.54 of its time at the dev window and 0.65 at 3400 by 1964, among 64 0.73 and 0.83, and from 20 up 0.80
  and 0.86 at 256 points, 0.90 and 0.96 at 64; the stand-in shader's 0.59 and 0.65 from the eye and 0.87 and 0.88 from
  above at 256. Both together, from the eye among 256 points a moonlit frame's pass fell from 7.59 to 2.58 ms at the
  dev window. What it leaves out it never drew: those frames matched pixel for pixel from either commit's client.
- **Depth bins** (24 November 2026, every tree, the play tests' `luminel:zbins off` its control): a tile is a
  rectangle of view slopes, a wedge from the eye to the horizon, so it lists lights at every depth, and a pixel read
  every listed light's entry and worked out its nearest point though most lay far past its reach (the profile of 24
  November found the loop over a pixel's lights about half the pass). The owner chose z-binning (Drobot, "Improved
  Culling for Tiled and Clustered Shading", SIGGRAPH 2017), built without compute shaders, which macOS's OpenGL 4.1 has
  none of: each tile holds its lights as a set, a bit a light by its place in the lights' block, eight words of 32 in
  RGBA8 texels; the view's depth is cut into 32 bins widening from about two blocks before the eye (`16 (2^(k/6) - 1)`
  blocks, as a tile widens with depth), each the set of the lights whose reach meets its slab, in the frame's block;
  a pixel walks its tile's words a word at a time, reading one only where its bin's word holds any light of it, ANDs
  the two and takes the set bits lowest first, the bit's place read off its exponent as a float, as GLSL before 4.00
  has no `findLSB`. Of the two forms the one kept leaves the lights' order as it was, so the sums add in the order
  they did and a light a pixel's bin leaves out lies past its reach there, where it added nothing (`pastReach`): the
  picture is the same to the bit, frames from before and after matching pixel for pixel on 1.21.11 and 1.21.1, and
  `z-bins` holding it in every run. Drobot's own sorts the lights by depth, so a bin is a range of them and a pixel
  reads only the words that range covers; it changes the order the lights add in, which moved 1.6% of the pad's
  pixels by a level when the sky path tried an order of its own, and its saving is in reads that cost little: reading
  every tile word twice cost 0 to 3% of the pass. It is not built. A light placed standing in was held in its bins
  out to two blocks from its stretch whatever its reach, as the shader asked that far whether it lay in a surface's
  block, until a table told it once a pixel (1 December, below); whether a light standing in is among a pixel's is
  read from its tile alone, as before, so the stand-in shader draws as it did. The particle shader walks its tile's
  lights without the bins; the hand, the shadow mask's
  planes and the ships' entries keep the lights' places, unchanged; the shader-pack contract's texture keeps its
  format. From the eye among 256 points the pass took 0.82 of origin/main's at the dev window on 1.21.11 and 0.81 on
  1.21.1, 0.93 and 0.83 at 3400 by 1964, among 64 0.96 and 0.90; in the half-hour scene's hall 0.93 to 0.97; from 20
  up, where the pad lies at one depth and the bins leave nothing out, within 5% either way. A first form, the words
  gathered into a set and each next light found by looking through it again, cost a fifth more than the tiles' lists
  from 20 up and was walked a word at a time instead (docs/checks.md, 24 November).
- **A light's clear box holds the places off the faces round it** (25 November 2026, every tree, the play tests'
  `luminel:clearbox off` its control): the shader reads a light's visibility volume only for a place outside its
  clear box, and the box held only places between its clear cells' middles. A surface's place lies half a block less
  a 64th off its face, between the middle of its own solid block and the middle of the air before it, so no place off
  a floor, wall or ceiling lay within any light's box: every light with shadows read its volume at every such pixel,
  bar the first 32 reaching round the camera, which the mask holds. On 256 strips a block apart standing in on a floor
  seen from 16 up, a consumer's floor, that read and the entry's were a third of the pass. A side of the box whose next
  layer holds only blocks stopping light wholly, or cells past the reach, and whose own outer layer holds no block
  filled in part, now reaches into that layer, short of its middle by a quarter and two of the filter's 8-bit steps: a
  place there weighs the clear cells at least a quarter along each axis, so at least the 1/64 of an open cell the shader
  counts across three, and reads them alone, whole, as inside the box. The shader is unchanged and the picture with
  it, to the bit (`clear-box`). With it a light's entry is looked up for its hue or its ship entry only in a frame
  holding a coloured volume or a ship entry. Reading a light's volume from one call in the stand-in sums, where its
  shading and its reach each had one inlined, took 0.95 of the floor's pass on 1.21.11 and 1.05 on 1.21.1, the body
  being the trees', and was taken back. On origin/main's 0b7767ff the floor's pass took 0.88 of origin/main's at
  reach 6 and 0.85 to 0.86 at reach 12 at the dev window, on 1.21.11 and 1.21.1 alike (12.98 to 11.44 ms and 31.07 to
  26.57 on 1.21.11), and 0.84 to 0.89 at 3400 by 1964; on the base before, the one-call read among it, 256 points
  from 20 up took 0.79 and the half-hour scene's hall 0.89 on 1.21.11, and the strip room, whose lights the mask holds,
  1.01 to 1.02 in one window each tree, the one scene dearer. What is left on that floor, knocking one part of the
  shader out at a time, is each light's own work as standing in: shaded as not standing in the pass takes 0.56 of
  itself, its shadows left out 0.85 and its reach 0.87. Leaving out the lights too far off to show alone would move the
  picture where many add up, and is not done (docs/checks.md, 25 November).
- **A light past its reach costs a stand-in pixel its distance alone** (26 November 2026, every tree): on the floor of
  loose strips a pixel tries about twice the lights that reach it, and the stand-in variant and the sky path worked out
  each light's colour, and for one standing in its undimmed delivery, stand-in colour and the start of its reach,
  before finding that it gave nothing. Such a light now costs its nearest point, and whether one standing in lies in
  the pixel's block, as in the plain shader; a light in reach reuses the distance its reach test found. What it left
  out added nothing, and the picture holds to the bit (docs/checks.md, 26 November). Against origin/main the floor's
  pass took 0.82 to 0.84 at reach 6 and 12 at the dev window and 0.86 to 0.87 at 3400 by 1964 on 1.21.11 and 1.21.1
  alike, the half-hour scene's hall 0.90 to 0.92, the strip room, the rows and a few strips in a corner of the view
  0.92 to 0.97. What is left of the stand-in work on that floor, knocking one part out at a time, is a light's reach
  sums (0.78 to 0.80 of the pass left out) and its colour with its direct sum (0.88).
- **What the stand-in sums keep** (26 November 2026): their reach sums, worked out in a second walk over the lights
  standing in only where a pixel's leftover is recoloured, gave the floor at reach 12 0.86 of the pass and the strip
  room 0.94 on 1.21.11, but the floor at reach 6 1.17 and the hall 1.09, where most pixels recolour, and on 1.21.1 less
  and more (0.95, 1.00, 1.21, 1.21): the second walk costs more than the sums it spares. A light's own share, strength
  and hue cost the pass nothing a uniform block holding them could take back (0.99 left out), and the face's block
  found once a pixel for the look for a light's own block cost it more than it saved beside the rest (0.99 to 1.08), so
  each light still works them out (docs/checks.md, 26 November).
- **Tiles holding no light standing in, drawn by the sky path: built, not kept** (26 November 2026): once any light
  stands in, the whole screen runs the stand-in shader (four strips standing in at one corner of 256 points seen from 20
  up: 5.97 ms against 3.99 with them not standing in, on 1.21.11). Drawn twice over the quad, the stand-in shader for
  the pixels whose tile holds a light standing in and the sky path for the rest, that scene's pass took 0.84 to 0.86 of
  drawn whole on both trees at both windows (local branch `standin-tiles-wip`): the stand-in shader's size alone costs a
  pixel no light standing in reaches about a quarter more than the sky path, for the same work. It is not kept: on
  1.21.11 the stand-in shader letting the sky path's pixels go (`discard`) hung this Mac's GPU at the first frame drawn
  so, so it wrote them back as they were instead; and the two shaders, compiled apart, do not work a pixel out to the
  same last bit, which the 16-bit target of half the resolution carries into the picture: 3 to 6 pixels a frame 1 apart
  on 1.21.11, none on 1.21.1 nor at full resolution. The everyday scene it was meant for gains nothing either: with a
  handful of strips in one corner of the view the quad covers only their tiles, every tile holding them, and one
  reaching round the camera lies in every tile (docs/checks.md, 26 November). An exact form would need the two to share
  every float a pixel works out, as one shader does.
- **A stand-in pixel works its surface out once where every light shows on it alike** (28 November 2026, every tree,
  the play tests' `luminel:surfaces each` its control): on the floor of loose strips what the stand-in shader keeps
  through its walk of a pixel's lights costs more than most of what it works out: knocked out in turn at reach 6, the
  reach sums cost the pass a fifth, half of which came back with their arithmetic kept but their seven running totals
  folded into one (0.91 against 0.80), where every light's whole shading, its falloff and closed form, cost 0.92. This
  Mac's GPU keeps fewer pixels at work at once the more a pixel holds. The most the shader held for little was what a
  light's surface is worked out from (`luminelSurface`: the pixel's scene, the grid's light for no light, its block's
  own colour), kept through the walk so that a light hanging in other light could work its surface out again; with
  the surface worked out once and nothing kept for it, the floor's pass took 0.88 to 0.89 at reach 6 and 12, and the
  half-hour scene's hall, the strip room and the rows 0.88 to 0.90. A light's own light changes its surface only past
  40 blocks, where the grid's light gives way to the light a light hangs in, and aboard a ship, whose light is its own:
  nearer, `luminelGameLightUnder` gives every light the grid's light to the bit. So a frame with no light aboard a ship,
  and whose lights that may reach past 40 blocks (their farther end, the reach written for the shader, which every
  test of reach there reads, and a block's margin) all hang in the same light, or since 29 November lie apart (below),
  works a stand-in pixel's surface out once, before its lights (`LightBlocks.surfacesAlike`), and any other is drawn by
  the stand-in shader's per-light variant (`SURFACE_PER_LIGHT`), as before; a frame in which a light standing in fades
  likewise since 29 November (below). Ways that kept one shader were tried and lost: the surface worked out again inside
  the walk from the textures for such a light (1.02, its code at the walk's busiest), the inputs kept in an array the
  compiler might leave in memory (1.02 to 1.07), the block's colour or the first surface worked out before the walk
  with the inputs kept (1.01), the game light's grids read again after the walk instead of kept (1.11). The picture
  holds to the bit: origin/main's include files against these in one client whose game light held still, every pixel
  of the floor at reach 6 and 12, the rows, the strip room, the hall and a pad drawn by the per-light variant, at full
  and half the resolution, none apart; and `surfaces` holds the two variants alike on 1.21.11 and on 1.21.1 under Veil.
  Against origin/main the floor at reach 6 and 12, the rows, the strip room and the hall took 0.87 to 0.90 of the pass
  at the dev window and 0.89 to 0.92 at 3400 by 1964, on 1.21.11 and 1.21.1 alike (docs/checks.md, 28 November).
- **A fading stand-in frame works its surface out once too** (29 November 2026, every tree, `luminel:surfaces each` its
  control): the play tests count the frames each shader lit since last asked (`luminel:shadings`), which showed a
  consumer's scenes taking the fading variant often: an indicator strip switched every 4 ticks on the floor of loose
  strips drew 68% of its frames fading, every 20 ticks 12%, a walk past more pieces than are drawn 11%. Held fading by
  the game paused, the fading variant working the surface out for each light took the floor at reach 12 38 ms at the
  dev window, against 22 to 25 for the settled per-light one: what a fading pixel keeps through its walk weighs most.
  So a fading frame whose lights show on every surface alike takes a fading variant working the surface out once, and
  any other the fading per-light variant (`STAND_IN_FADING_PER_LIGHT`): 0.62 to 0.68 of the pass at the dev window on
  1.21.11, 0.96 to 0.98 on 1.21.1, with Sable's Veil or without, and 0.97 to 0.99 at 3400 by 1964 on both, where half
  the resolution is drawn; never dearer. `surfaces` holds the two alike pixel by pixel with a light held part-way
  through its fade, on 1.21.11 and on 1.21.1 under Veil (docs/checks.md, 29 November). It read a code apart now and
  then: the fading frame's re-grow of the lights not standing in multiplies each by the surface and the headroom, and
  this Mac's compiler rounds that product a bit apart where its loop may write the surface. So since 30 November the
  per-light variant works the surface out first as the stand-in variant does, again only for a light whose lightmap
  texel or ship changes it (`surfaceKey`), and where none did re-grows by the stand-in variant's code in a loop that
  never writes it: the two then draw such a frame to the bit (docs/checks.md, 30 November).
- **Far lights in other light show on every surface alike where no place takes both** (29 November 2026, every tree):
  two runs in different light both reaching past 40 blocks, 32 blocks apart, drew every frame by the per-light variant,
  seen from the side or from above, though no pixel took both. A frame is now judged alike unless two such lights have
  boxes that meet, each its stretch grown by its reach as written and a block, from the camera along the world's axes:
  the view turns and moves every place alike, so a place both reach lies in both boxes. Exact, as it asks only where the
  per-light variant could differ (those runs, and a run outdoors beside one under a roof, now draw by the stand-in
  shader, none of their pixels apart from the per-light variant's); cheap, the boxes compared only when far lights hang
  in more than one light, at worst 256 far lights each in its own light, none meeting and every pair compared along
  every axis, in 55 to 57 µs a frame. It gains nothing where lights in other light lie side by side, as a run under a
  window and a roof, or runs at different glows within each other's reach: there a pixel takes both, and only the
  per-light variant draws it (docs/checks.md, 29 November).
- **A frame whose far lights keep it per light draws its near pixels once** (30 November 2026, every tree,
  `luminel:surfaces whole` its control): a consumer's lit house seen from 30 blocks drew every frame by the per-light
  variant, its haze scene 54%, as far lights in other light whose boxes meet sent the whole frame there, its near pixels
  too. Nearer than 40 blocks every light not aboard a ship takes the grid's light to the bit, so such a frame with no
  light aboard a ship is split at the draw, not by a branch in the shader, which would keep the per-light variant's
  registers in a pass held by how many pixels it keeps at work: the once variant draws the pixels nearer than 39 blocks
  (`LightBlocks.ONCE_WITHIN`, the grid's 40 less the block's margin the boxes take against the floats' rounding) and
  lets the rest go, its quad lying nearer than the rest's (from 1.21.11 at 0.25 in normalised device coordinates against
  0.5, `SPLIT_NEAR`; on 1.21.1 in the depth range 0.25 to 0.25), so the depth it writes in a depth of its own, cleared
  to 1, marks each pixel it draws; then the per-light variant draws where its quad lies short of the mark. No pixel is
  drawn twice or left out, whatever either shader rounds, and no shader writes a depth, which on NVIDIA and AMD usually
  leaves the coarse depth unknown to the second draw and was untried on 26.2's Vulkan. It is the pixel's distance, as a
  flat depth would keep the once variant only to about 23 blocks at a 16:9 frame's corners at a field of view of 70. At
  half the resolution both keep pixels into the half target against marks of its size; the fill, few pixels, and the
  items' target keep the per-light variant. The status counts a frame split as drawn, not as meant. On the consumer's
  kind of scene, a room, a hall or the floor of strips lit near with two lights in other light 50 blocks off, it takes
  0.87 to 0.91 of the pass at the dev window on 1.21.11 and 1.21.1, near all the once variant over the whole frame
  saves; at 3400 by 1964 0.92 to 0.97 on 1.21.11 and 0.98 to 1.00 on 1.21.1, where the marks and the second draw take
  back up to a third of a millisecond. A frame alike costs 0.98 to 1.01 of origin/main's pass, A B B A in one client.
  `surfaces` holds a frame split by distance to every frame per light pixel for pixel, with a far patch the once variant
  draws apart, and fails with the radius at 44 or 60 blocks (docs/checks.md, 30 November).
- **A light standing in recolours all of its blocks' game light** (20 November 2026, every tree): what is left of the
  blocks' share was turned to the lights' hue only as far as 8 times each light's falloff, held to 1, which since the
  falloff of 19 November ends about half way to the reach, so past it the leftover came back warm. In a closed hall of
  white concrete at midnight, 16 light blocks of level 12 along its north wall and a cyan strip (40E0FF, reach 12)
  through them standing in, the floor on its middle line read 53,79,79 and 55,52,44 7 and 9 blocks out, against
  88,69,49 and 62,49,38 by the game's light alone, its red less blue rising to 13 at 9.5 blocks and falling back to -1
  in the dark: a warm brown band, as if the lamp had a warm halo. What is left is the game light of exactly the blocks
  the light stands in for, its own wherever it lies, so it is now recoloured wholly wherever those blocks may give
  light, the light's reach being their level, fading over the last level (`luminelStandInReachedAt`), times the cone
  and how far the light stands in as before. Whose light it is, among several, is weighed by provenance as before, and
  the strength it comes back at is weighed alike (strength times reach times provenance, over reach times provenance),
  so a dim light's leftover is not lit by a bright light farther off whose blocks reach too. Provenance's detour round
  what hides a light weighs whose light it is but does not hold the recolouring back, which would leave a warm rim
  wherever the game's light finds a shorter way round. The leftover keeps its brightest channel and takes the hue; the
  light's own falloff is unchanged. The same floor now reads 37,82,90 and 31,58,63, red less blue rising steadily to
  the dark's; past the light's reach the game's smooth lighting spreads its blocks' last level half a block on, where
  no light reaches, a byte or two warm (`hall`). The stills the owner chose the look of 19 November from were drawn with
  the leftover warm in the far corners; it is now the lights' colour, dim. How far it is recoloured is no knob to tune:
  the leftover is the light's own out to its reach, and any cut-off short of that brings the band back.
- **Past a reach shorter than its blocks' level, the leftover stays the blocks' own** (24 November 2026, the owner's
  choice): a light standing in at a reach shorter than its blocks' level (`standingInFor(12).reach(6)`, which the
  first consumer gives its strips for frame rate) recolours the leftover out to its own reach, and past it the blocks'
  warm light shows as the game draws it. Recolouring it out to the blocks' level instead was built and played (local
  branch `standin-reach`: the frame's choice, the screen and tiles, the volumes and ships' shadows all by the farther
  reach) and held every check, but a light then reaches every pixel within its blocks' reach, so at reach 6 it cost
  0.84 to 0.95 of reach 12's pass where left as it is cost 0.42 to 0.55 (docs/checks.md, 24 November), which is
  nearly all the frame rate the shorter reach is for. A cheaper hue would have to keep walls: deciding whose blocks a
  leftover is by distance alone tints the next room through a wall.
- **A light standing in gives back on a surface what it takes out** (20 November 2026, every tree): the stand-in pass
  cut its blocks' share of the picture by what the lights deliver against it, linearly, and screened the lights back
  over what was left, grown by the headroom boost, so a light short of its blocks' light gave back (1 + b)(1 - b) of
  what it took, b what was left: up to 19 of 255 darker than the game's light alone, hidden while every light
  delivered past its blocks'. The share taken out on a surface is now what the lights give back screened in, channel
  by channel (`luminelStandInScreenedReplaced`, a quadratic in it); particles and the hand, which add their lights as
  they are, take it out linearly (`luminelStandInReplaced`).
- **Falloff and brightness, the owner's choice** (19 November 2026, every tree, no setting): in a room with three runs
  standing in, red, cyan and orange, every wall read one cream where the owner expected each to take its nearest
  run's colour. The falloff at 1 counted a far light nearly as much as a near one, and at full brightness the walls
  ran into the headroom's white. From a grid of stills of falloffs and brightnesses he chose the one fading fastest at
  60%: `LUMINEL_DISTANCE_FALLOFF` 16, a light keeping 11% of its strength halfway to its reach, and each light drawn
  at 0.6 of its colour and intensity (`LightBlocks.BRIGHTNESS`, the shader-pack texture's intensity too, and Veil's
  lights, still matched to ours halfway to the reach, handed 0.9 times their intensity where it was 3.6, and so 0.87 of
  ours a quarter of the way), its strength for standing in unscaled, so a light replaces only
  part of its blocks' game light and what is left takes the hue of the nearest light's blocks
  (`luminelStandInProvenance`). A light standing in recoloured that leftover as far as 8 times its falloff, wholly
  out to about half its reach where it had been three quarters; the stills were drawn so (since 20 November it
  recolours all of it, above). What it costs: every light
  is dimmer; the play checks' standard light, reach 3 at 1.5 over the pad, tinted it +13 where it gave +88, so the
  checks' lights reach far enough to keep 0.55 to 0.6 of their old strength where they are read, and a bar that sat on
  a reading is the old one times the share the falloff leaves there (docs/checks.md, 19 November). `owners-room` plays
  the owner's room: on the look before, its walls read cream and it fails. Lights standing in cost more, as a light
  replaces only part of its blocks' share on more pixels, where the pass sums every light's reach a second time: by the
  pass's timer on 1.21.11 the strip room standing in 3.05 ms against 4.0 (3.29 with the stand-in fixes alone), the lag
  scene's four strips 1.6 against 1.95 (1.75); lights not standing in cost the same. The owner chose the look for how
  it looks. Summing the reach as each light is shaded (20 November) took back 0.3 ms of the strip room's 1.2 with
  shadows and 0.1 standing in, and the lag scene's four strips none past their spread (docs/checks.md).
- **Lights of many colours** (17 November 2026, at the owner's request, every tree): screened into one another, six
  coloured strips left a closed room pastel. A consumer measured each wall at 0.55 to 0.84 of full saturation under
  its own strip and 0.28 to 0.39 under all six; the hall of the `colours` check reads the same way. Three ways of
  combining a pixel's lights were played against screening that day, and the third stays:

  1. The colour of the sum of each light times its own brightest channel, the strongest light's mostly, at the
     brightness screening gave (fd89b1d). The hall kept 0.66 of its strips' saturation where screening kept 0.45, but
     the pale band where magenta and green balance on a wall narrowed from 2.25 blocks to 1.25, a contour line; green
     and magenta met in brown; and a light beating beside a steady one pulled the steady one's colour down with it.
  2. The plain sum, scaled as a whole by the least of what screening would leave each channel (ad8c8bf). No seam,
     0.53 kept, lights of one colour never paler. But the factor bit from the first overlap, so overlaps read 6 to
     23% darker than screened, and a channel two lights shared held the others down: red under a steady magenta
     light fell from 174 to 133 as a cyan one beside it came up.
  3. The plain sum, each channel by itself, untouched up to three quarters full (`LUMINEL_ADD_KNEE`) and eased from
     there into the headroom left as `x/(1+x)` fills it, never past 1 (`luminelTogether` in `lighting.glsl`). Where
     one light alone fills a channel further, the knee is that light's own, taken as the fourth root of the lights'
     fourth powers summed, which no added light lowers and which has no edge where the strongest light changes. So
     one light comes out as before to the bit, adding or brightening a light lowers no channel, no channel shows
     less than screening its lights would (within 1 of 255), and two colours mix as light does, through a band as
     wide as their falloffs overlap. The stand-in shader shares the code.

  What the third gives up is the colour of a dense overlap: with every channel near full the knee holds the
  brightest back most, as screening did, and since the sum is brighter than screening below the knee it gets there
  sooner. In the hall on 1.21.11 NeoForge the surfaces keep 0.47 of their strips' saturation on average, a quarter
  brighter than screened (0.45), but the west wall, where five strips meet at near full strength, 0.10 against 0.18;
  three warm lights of the `overlap` check read 241 237 231 against 230 214 203. Lights with a channel at nothing
  keep their colour whatever stacks (two magenta lights 249 59 253). Keeping the sum's hue there would mean scaling
  the channels together, which is the second way's dip. The `colours` check holds the saturation (0.44 on average,
  0.07 each), the band (2 blocks paler than 0.3; 2.5 played) and the saturation's change over a block (0.33; 0.26
  played, 0.43 the first way); `steady` holds that a light coming up beside another lowers no channel by more than 2,
  which the first two ways fail. Cost: three multiplies and two adds a light, two square roots and a division a
  pixel; not timed.
- **A glow already in the picture** (16 November 2026, after a consumer's cross-fade flashed): the surface's colour is
  read off the picture as it stands when the pass runs, so a mod's own fallback glow drawn into the picture sooner
  reads as a brighter surface in the light's own colour, and the light over it comes out stronger, most by the
  near-source gain, which grows with the surface's brightness. A halo fading out under a light fading in so passes
  what the light alone gives: on grey concrete by a red strip, 130, 132, 149, 180, then 149 with the halo gone (every
  tree alike, docs/checks.md). The pass cannot tell such a glow from a surface: a quarter of that halo raised the
  pixel's red from 49 to 70, no more than a lighter block shows in the same game light, so no bound on what a surface
  can reflect catches it, yet it already took the light from 149 to 232; and its hue is the light's, as a red carpet's
  is. Reading the surface from before the glow is drawn needs a moment between the opaque world and the glow that is
  not there: on 1.21.11 entities and block entities are drawn in one go, their translucent layers with them, and on
  26.3 the pass followed the whole main pass when this was decided. So a fallback glow
  is drawn after the pass, over the lit picture, where it only blends, from the moment Luminel announces
  (`LuminelApi.afterLights`, section 3; docs/guide.md 7). A block entity renderer's translucent layer is
  not: on 1.21.11 it is drawn with the features before the pass; on 26.3 with the translucent features, after the
  pass and before the second (from 17 November); on 1.21.1 it waits
  in the buffer past `AFTER_BLOCK_ENTITIES` only while no other batch follows it, so one glowing block entity alone
  in view escapes and the first of two does not (read from the game's source, not played). Translucent terrain
  follows the pass and is lit by the second pass (below), as is whatever a mod draws with depth between the two, in a
  frame that draws that pass (The second pass left out from 1.21.11, below); what a mod draws after it goes unlit.
  Until 17 November 26.3's one pass followed the whole main pass and lit whatever wrote depth in it (stained glass
  under a light: +0 on 1.21.1 and 1.21.11 before the second pass, +85 on 26.3, docs/checks.md).
- **Standing in for a block's game light** (16 November 2026, every tree; section 3): the game draws a surface as its
  own colour times the lightmap's colour for its block and sky light, and the block light is the most any source
  gives, a level less a block, so a lamp's share cannot be subtracted. The CPU works out the block light without the
  blocks stood in for as the light engine would on their removal (`render.LightWithout`): their light is flooded from
  them by the engine's rule (the dimming of each block entered, faces that stop it), a block the engine holds
  brighter is lit by something else and keeps its level, and the rest are cleared and lit again from the kept blocks
  round them and other emitters among them, so a torch beside a lamp keeps every level it gives. The blocks that come
  out dimmer are patched into a second `GameLightGrid`, and the shader reads both as the game's smooth lighting reads
  the first: the blocks' share of a pixel is the scene times (with - without) / with. As far as the stand-in lights'
  own light there, facing, cone and shadow counted, is as strong as that share of the game's light, the share is
  taken out, and the lights are screened into the lowered base; what is left of it is turned from the lightmap's warm
  hue to the lights' hue (weighted by distance falloff alone, whole to three quarters of the reach; since 20 November
  whole wherever their blocks' light reaches, above) at the brightness
  it had (at the light's strength since 17 November, below), so the lamp's game light round corners, on faces turned
  away and in the light's shadow is its colour too, and at full strength no pixel is darker than the game drew it in
  its brightest channel. The screen blend cannot lower what it
  screens into, so a frame with a stand-in is drawn unblended by a variant of the light shader that
  writes the finished colour from the scene's copy; other frames are drawn as before, and lights not standing in come
  out within 1 of 255 in a stand-in frame. Three variants were shot side by side on 1.21.11 NeoForge, sheets kept
  outside the repository: replacing alone left the game's warm light wherever the light itself was weaker (a strip
  on a floor it only grazes), recolouring alone kept the pool pale where the light was strong (under a red lamp 255
  204 162), and both, taken, read as the light alone does near it and as the game's light in its colour beyond. On
  white concrete, the game's light alone, the light over it as before, standing in, and the light with its blocks
  gone:

  | 1.21.11 NeoForge | game | before | standing in | no game light |
  |---|---|---|---|---|
  | a light-blue strip (60C8FF) under the night sky, one block beside it | 178 165 162 | 198 215 229 | 106 162 217 | 97 143 199 |
  | the same in a closed room; six blocks off | 164 149 115; 96 76 53 | 188 208 206; 99 83 62 | 81 149 183; 49 83 101 | 65 115 141; 24 29 31 |
  | three lamps, red, green and blue: under the red; between red and green | 175 163 132; 162 144 108 | 255 233 191; 255 255 187 | 244 147 99; 197 203 121 | 251 149 100; 203 205 121 |
  | a lamp behind a wall: under it; round the corner, in its shadow | 176 166 136; 67 53 39 | 223 255 255; 68 54 40 | 105 202 253; 38 60 71 | 108 203 253; 20 21 21 |
  | a lamp eight blocks from a torch: by the torch; between; under the lamp | 143 122 86; 95 75 52; 136 114 78 | 147 131 99; 121 134 132; 194 252 255 | 148 131 100; 116 130 129; 117 202 247 | 145 128 97; 115 130 129; 120 204 247 |

  1.21.1 and 26.3 play the `stand-in` check to the same picture (blueness beside the strip +24 to +74 and +22 to +84,
  1.21.11 +21 to +82), 1.21.1 also with Veil 4.3.2 installed and our renderer held, its log quiet: Veil's writer fails
  on a function without a value returning early, so the shader has none. Kept by `render.StandIns` for the level:
  of the registry's blocks those in the grid that give off light, the nearest 256 to the camera (the cap; a strip
  round a nine by nine room is 32, a run of 80 fits three times), gathered into clusters whose light may meet (within
  30 blocks along the axes), each worked out apart over arrays kept from one cluster to the next and grown only for
  a larger box, in steps of at most a millisecond a frame (clearing the arrays and listing the blocks dimmed among
  them, so the frame that finishes one stays within it too), the last
  finished light shown meanwhile, which is safe as the shader only takes out and recolours what the two grids differ
  by where stand-in lights fall. A cluster is worked out when its blocks change, and when the game's light changes in
  a section within 15 blocks of it or a chunk arrives there, but then at most twice a second, so a redstone clock
  cannot hammer it; a light changing colour, the cap, sight and fades never do. The blocks are looked at again in the
  next frame as a chunk holding one arrives with its light (since 23 November; before, once half a second had passed
  since the last look): a block counts as in range only once the client holds its chunk's light, which it takes after
  the chunk, as a cluster worked out before it would lose none of its light and wait half a second to be again; and a
  cluster worked out while a chunk its light reaches lacked its light is worked out again, unrested, as that comes,
  and meanwhile keeps, in each such chunk it had the light of before, the light it showed there, so that chunk's light
  is lowered from the frame the first grid holds it (since 24 November). Until that work, the sections whose light came
  round through the missing chunk are lowered too little, and a chunk changed while it was gone keeps its old light: a
  frame or three. A block a light lies in changing has the blocks looked at again as soon as the terrain shows it, and a
  cluster worked out while the engine held less light at its own blocks than they are stood in for giving off is worked
  out again, unrested, as the light round it changes (since 27 November): a lamp a mod switches on, its light placed
  standing in just before its block's state reaches the client, gave off no light as its blocks were looked at, so the
  light was drawn over the lamp's own light until half a second had passed since that look (a white strip over five
  light blocks of level 12, placed a tick to three before them: up to 18 luma over both its blocks' light alone and
  itself settled for 19 to 32 frames). A cluster that shows a light already keeps it, still due, and is not worked out
  while the engine holds less light at its blocks than they are stood in for giving off (since 29 November): worked out
  while a lamp on a clock was put out, it lowered nothing for the lamp, and the strip was drawn over the lamp's light
  where the first texture still held it lit. A cluster new while a lamp in it is put out, as a strip placed beside a
  lamp on a clock, first worked out then still lowers nothing for that lamp until it is worked out with the lamp lit, at
  most half the clock's period. Both textures take a section's change of light, and the
  stand-ins a change of a block, as the game's terrain shows it (`render/TerrainShown`, since 29 November): the game
  builds a changed section again, on its workers or at once (`prioritizeChunkUpdates`), and draws the new mesh from the
  frame it swaps it in, before that frame's terrain is drawn up to 26.1 and after it from 26.2, which begins and uploads
  a frame's builds once the frame is drawn. Each tree's `RenderSectionMixin` hands over each build begun
  (`createCompileTask`) and each mesh swapped in (`setCompiled`, `setSectionMesh`), on whichever thread, and each change
  is stamped with a count each build begun carries. A change of light is taken once its own section has swapped in a
  build begun after it, whatever builds begun since are in hand, or has none in hand begun after it: the game builds
  only that section for it (`onLightUpdate`), and the light engine names the section of every block round one whose
  light changed, so a section beside it takes a change of its own. A change the stand-ins take, of a block or of light,
  waits for every section within one of its own to do so, as far as a block's light reaches, so no block is let go while
  the picture still shows its light; meanwhile they look at a changed block as before a change waiting where that gave
  off more light, and at once at one a light lies in that gives off more light, so a lamp lit is stood in for from the
  frame it is lit and one on a clock throughout: the first grid takes its light section by section as each is built with
  it, and the second texture, never brighter than the first, takes out only what the first holds. Either way the game
  must have begun its builds since, or two frames have passed, as for a section out of sight; a build in hand is waited
  for a second at most. Each change of a section is taken by itself, so a section changed again is read again as each
  build shows; before, held back while any build begun after it was in hand, a section built again before its last build
  swapped in, as beside a clock faster than a build, held its changes for the second's wait. Until the second change of
  29 November the first grid waited for the sections round it too, so under Semi Blocking, which builds the player's own
  sections at once and the rest on the workers, their change of light waited for the workers' builds round them: a
  lamp switched off with the strip standing in for it read 21 luma under dark on the first frame on 1.21.11 (42
  against 64), the fading strip taking the lamp's light out of a picture that no longer held it. With that change
  alone the stand-ins still looked at a lamp lit by its state before until every section round it showed it, so its
  strip, placed first, was drawn plainly over the lamp's light the first grid already held (`stand-in-relit` on 1.21.1
  NeoForge with Sable, its strip placed three ticks first: 17 of 164 frames more than 5 luma over both in one of seven
  plays, 5.4 at most). A light taken over whole whose blocks are all going out takes their light out whole, its fade
  marked whole, until the terrain shows them out (`LightBlocks.KEPT_WHOLE`). While no swap is seen, under a renderer
  replacing the game's (Sodium, whose deferred builds land a frame later) or should the mixin no longer apply, a change
  is taken a frame later, as from f31f4ccd. Taken at once, before f31f4ccd, a lamp switched off in the tick its light
  standing in was taken away had both textures and the stand-ins without it a frame before the picture was, and the
  light, fading, was drawn over the lamp's light still on screen, none of it taken out (a red strip over five light
  blocks of level 12: +68 to +73 luma over itself settled for that frame, by key and by index alike); taken a frame
  later, 26.3 still did so a frame later (+68 to +70), and 26.3 and 1.21.11 read the fading light's leftover share of
  the lamp's light over it while the picture still showed it (+8 to +11 on 26.3's second frame, +3 to +5 on 1.21.11's
  first). Known limits: the grids read the light as it is, so a change noted after a build began shows as soon as an
  earlier change of its section does, at most a build early; a face on a section's border lit from a block beside it
  whose light changed shows the change as its own section's build lands, which the texture may lead or trail by a frame
  or two under Semi Blocking; a build cancelled by a newer one whose mesh 26.x swaps in
  anyway lets the newer one's change be taken a frame early; a section out of sight whose change was taken is drawn with
  its old mesh as it comes into sight until it is built again, as with the frame's lag before. A cluster whose blocks go
  out of range, the camera taken away, is kept with its light and how long its blocks had been
  taken over, for half a minute and, the nearest the camera first, up to 256 blocks in all; back in range its blocks
  are taken over as far as they were from the frame it is back, rather than worked out anew and taken over afresh:
  where the second texture holds its sections they are taken over, and where it does not yet, both textures hold the
  same and nothing is taken out, as at a share of none. Until 24 November they waited for the second texture to hold
  every section again, which waited for the first grid to read them within its budget, after the window moved back or
  the chunks' light arriving round them had them read again, while the picture showed the blocks' warm light already
  (their chunks never gone, or on 1.21.1, which draws a section near the player once its own chunk's light has come,
  without its neighbours'), so the light was drawn over it at a share of none for a few frames.
  Measured on 1.21.11 NeoForge: 16 lamps of level 15 placed at once, one cluster of 13,364 blocks, 5.8 ms over 6
  frames; a run of 80 strip blocks, 2.5
  ms over 3 frames (12,532 blocks), and 40 ticks of every strip changing colour worked nothing out again; a strip
  round a nine by nine room 0.6 ms in one frame; 256 lamps two blocks apart, the cap in one cluster, 7.1 ms over 8
  frames; otherwise 0.01 ms a frame.

  A light standing in follows the picture of its blocks as the textures do (`render/HeldEnds`, 30 November, every tree):
  moved so that it comes to lie in a block, or lies in one no longer, whose change of the light it gives off that
  block's own section does not show yet (`StandIns.showsLightOf`, by the rule for a change of light above), it is drawn
  where it was until the section does, for its light blocks and the second pass's reach alike; the blocks it stands in
  for are taken at once as above, and a light new, moved within its blocks or not standing in is drawn where set. A
  consumer extends a run by placing a strip beside it and lengthening the run's light over the new block in the same
  tick: the new end was drawn from the next frame, a frame before the block's section swapped in, so neither the picture
  nor the textures held the block's light, and the light, nearer the floor past its new end, took more of the run's own
  warm light out there and left none of the new block's to recolour, as when lengthened over an empty cell
  (`stand-in-lengthened`, its light-blue strip: 7.8 to 11.3 luma under the run before and after for that one frame on
  1.21.1 Fabric and 1.21.11 NeoForge); shortened off a block put out in the tick, it read 6.1 to 8.8 over. Held, that
  frame reads as the run before, within 3.3 of both. It is held no longer than TerrainShown holds a change: while the
  block's section has a build in hand begun after it, a second at most, or, with none begun, as for a section out of
  sight behind the player, until the game begins its builds after it or two frames have passed (`StandInsKeptTest`). Its
  visibility volume is worked out for where it is set, as for any light moved, on the workers, so a held frame mostly
  draws the volume it had; one taken back within the frame, or on the second frame 26.x holds (it begins a frame's
  builds once the frame is drawn), casts that frame's shadows from the stretch as set, only for a light with shadows.
  Under a shader pack nothing stands in, so `ShaderPackLights` takes the ends as set: such a light lengthened is drawn a
  frame before the block shows, as any light is, with no game light of its blocks taken out to dip (not played).

  A stand-in light of the game's own colour keeps the hue the game's light had (16 November 2026, every tree). The
  lightmap is no sum of block and sky light: on white concrete under the midnight sky (57 59 104) a lamp of level 12
  a block off adds 117 101 54, far warmer than the 164 149 115 it shows in a closed room, as the moon has filled the
  blue. A warm-white strip (FFE2B0, about the closed room's hue) standing in for such lamps read cool: the lamps'
  share taken out left the moonlit floor, the strip's own light screened in added 101 92 64, blue at 63% of its red
  where the lamps added 46%, and what was left of the share was turned to the strip's hue against the share's own, its
  blue grown by half: 182 173 183 a block beside the strip where the game's light alone read 176 162 160, and 150 144
  168 against 151 132 136 three blocks off. The surface's colour and the gain near the source took no part, the pad
  taking a light whole. So as far as a stand-in light's hue is the game's block light's (`luminelLikeGameLight`:
  wholly at `LUMINEL_BLOCK_LIGHT_HUE`, 1 0.9 0.7, and close by, not at all from 0.3 off it in any channel), the light
  is drawn, and what is left of its blocks' share recoloured, in the hue that share has at the pixel
  (`luminelStandInGameHue`, `luminelStandInColour`): what the lamps added there, known from a share of 8 of 255 up,
  so the strip's light joins the moonlight as the lamps' did. The same strip then reads 182 168 158 a block off, 162
  146 144 two and 150 133 136 three, against 178 165 163, 166 149 148 and 154 136 138 by the game's light alone, red
  over blue 24, 18 and 14 against 15, 18 and 16; a light-blue strip (60C8FF) 106 161 216 and a red one 180 59 104 a
  block off, as before (106 161 215, 182 59 104), their hues wholly their own; lights not standing in are not
  touched. `stand-in-warm` checks it, and failed before (red -2 over blue against 16).

  A light stands in as far as its colour's w says, in 63 steps (`LightBlocks.STANDS_IN`, `luminelStandInShare`;
  255 until its strength joined it there, below): how far it has taken its blocks over, over 150 ms from the frame
  the second texture first holds every section its cluster's light changed without them (`StandIns.takenOver`), times
  its fade; its recolouring and what it delivers to
  replace the blocks' share are scaled by it. So a light fades in over its blocks' warm light, and takes them over as
  smoothly when their light is worked out after it has faded in (the first in half a minute waits while the second
  texture is written whole: since 23 November it takes each section the first grid uploads in the same frame, and up
  to 64 more a frame the first texture holds, so the two never hold different sections); and a light taken away while
  drawn keeps its blocks until its fade ends
  (`LightRegistry`), the warm light coming back as its colour fades: on 1.21.11 NeoForge the pad beside the removed
  light-blue strip read red 106 standing in, then a tick apart 120, 155, 175 and 176 against 178 by the game's light
  alone, where letting the blocks go at once read 105 then 190, redder than either (`stand-in-fade`). Letting them go as
  the fade ends works out what letting them go at once would have, so nothing more is worked out.

  A stand-in light recolours its blocks' game light whichever way it faces (16 November 2026, every tree): a pixel
  was let go, the scene left as it was, unless a light reached it by its facing too, so a strip half a block before
  a wall, facing away, left the wall pink or warm pixel by pixel as the depth buffer's noise put it before or past
  where its facing ends, in streaks that moved with the camera. Played on 1.21.11 with the strip 0.45 and 0.49 blocks
  from the wall every spot read pink (0.5 of its brightest channel), at 0.51 and 0.55 every spot warm (0.02), at 0.5
  both. Now a stand-in light reaches a pixel by its reach and cone alone (`luminelStandInReaches`), and recolours
  by its cone's share too, so the recolouring ends at neither edge at a step: pink at every distance
  (`stand-in-facing`). Such a light's pixels behind it are now shaded, which was not timed.

  A dim stand-in light recolours all of its blocks' game light (17 November 2026, every tree). How far a light
  recoloured that light was held to four times its strength (colour times intensity and fade, in its brightest
  channel), from before its share carried its fade, so a light under a quarter of full strength, a strip whose pieces
  are mostly dark, say, left the rest warm wherever it gave less itself than its blocks' game light: a wall it only
  grazes read half cyan, half warm. The hold is now a 64th (`LUMINEL_STAND_IN_STRENGTH`), there only as a light gone
  black has no hue; the fade still goes by the share. The brightness stays the game light's (`stand-in-graze`).

  A stand-in light gives its blocks' light back at its own strength (17 November 2026, every tree), replacing the
  hue alone. Recoloured at the brightness the game gave it, a stand-in light's light on what it lit moved no more
  than the game's light when a mod dimmed it: a consumer mod's red run of four strips over light blocks of level 12,
  on white concrete at midnight on 26.3 NeoForge, read every 4 ticks for 120, its face 89 to 254 breathing, the floor
  beside it 170 to 182 against 176 to 181 with the backend held to none; flickering and chasing alike. The colour's w
  now carries the light's strength beside its share, in 255 steps (`LightBlocks.STAND_IN_STRENGTH_STEPS`,
  `luminelStandInStrength`): its colour times intensity in its brightest channel, without its fade, held to 1. What is
  left of the blocks' share is given back in the lights' hue at their strength (`luminelStandInTint`: hues weighed by
  strength times reach, strength by reach), and the share a light replaces is reckoned from what it would deliver
  undimmed (`luminelStandInUndimmed`), so the lift over the light without those blocks scales with the strength and
  keeps the game light's falloff. The fade stays in the share alone, so a fading light's blocks' light comes back as
  before, not dimmed twice; at full strength nothing changes. The 64th's hold is gone, as a black light now gives
  that light back black. The block's light level sets the light's brightness at full, so a mod gives its colour at
  full brightness for the steady look (guide 9); `stand-in-graze`'s cyan, 24A89C at 0.66 of full, became 37FFED, and
  the built-in pack's block colours under it (soul, copper, two froglights, glow lichen, sculk catalyst) were raised
  to it, as they would have given vanilla's light back 3 to 12% dimmer. The
  light-blue strip on the pad (60C8FF), at half strength by colour and by intensity, lifts the pad a block and three
  blocks beside it by:

  | | before, by colour, 1 and 3 blocks | by intensity | now, by colour | by intensity |
  |---|---|---|---|---|
  | 26.3 NeoForge | 0.93, 1.02 | 0.96, 1.07 | 0.53, 0.53 | 0.54, 0.54 |
  | 1.21.11 NeoForge | 0.96, 1.07 | 0.95, 1.05 | 0.52, 0.52 | 0.52, 0.52 |
  | 1.21.1 NeoForge, Sable 2.0.6 | 0.93, 1.04 | 0.91, 1.02 | 0.52, 0.53 | 0.52, 0.54 |

  of what it lifts it at full (`stand-in-dim`).

  A light standing in counts its fade once in what it takes out (27 November 2026, every tree). What it replaces of
  its blocks' game light was reckoned from its colour as written, which carries its fade, times its share, which
  carries it again (`luminelStandInUndimmed`), so while it faded it took out its fade squared of that light and gave
  back its fade of its own: a red strip over light blocks of level 12 read up to 9 redder beside it than both its
  blocks' light alone and itself settled, half way through its three ticks. That was the flash back from a jump
  whose return drew the pad before the strip had faded in again (`stand-in-jump`), and it showed through every fade of
  a light taken over, its removal among them. Its colour is now taken to full strength and faded in whole there, so
  the share alone carries the fade, as the 17 November change meant; particles and the hand, which share it, alike.
  A light whose blocks are still being taken over (150 ms from the frame the second texture holds them) still gives
  back more than it takes out until it is done, as it fades in over their warm light by design.

  A light standing in on a surface fades as a cross between the pixel without it and itself faded in whole (27
  November 2026, every tree). Shaded at its fade, it first took out of its blocks' share what it gave back, filling
  that share, and only then added: below the straight line between its blocks' light and itself settled, so a mod's
  glow fading out by `1 - shown` as it came dipped the hand-over under both ends (a consumer's red 3.8 to 6.0 under its
  halo alone on the first ticks; on the shader's pins, a red light half again as bright as its blocks' share 22 under
  the line half way). The colour's w now holds how far it has taken its blocks over apart from its fade
  (`luminelStandInTakenOver`); a pixel shades the lights standing in faded in whole (`luminelStandInWhole`, the
  replacement from their whole colour, the reach at their take-over), the others as they are, and crosses that with
  the same pixel lit by the others alone over its scene, by the standing-in lights' fades weighed by how far each
  reaches there (`standInWritten`). Settled, nothing changes; while one fades it is on the line between its two ends,
  and the cross shades the others again, one by one over the scene, only in a pixel some light standing in still
  fades at. The cross is compiled only into a variant of the stand-in shader (`STAND_IN_FADING`, beside the partial
  and wrapping variants and their half-resolution forms) drawn in a frame in which a light placed standing in fades,
  as the status's `shader` says (`stand-in fading`); every other frame runs the stand-in shader as it was, as the cross
  compiled into every stand-in frame moved 1 to 3 pixels of `sky-path` by 1 at half the resolution on 1.21.11 though
  none faded there, the shader built otherwise.
  `LightGroup#shown` matched the fade the pass drew with in every frame of a fade in, traced (0 on a light's first
  frame, which the pass shows nothing of either). Particles and the hand keep shading a light standing in at its
  fade, summed as they are, which is not crossed.

  A segment whose colour runs (20 November 2026) is packed in the light's four vec4s as they were, as a fifth would
  make the lights' block 20 KB at 256 lights, past the 16 KB every GPU allows. Its colour holds the brighter end's
  colour (by its brightest channel), and its second w, a cone's cosine no segment uses, the other end's bytes against
  that brightest channel, never coarser than the colour's own bytes, with two bits above them: one marking the colour
  as running, which makes the w 2 to 32 as a float, past any cosine and never a denormal a GPU might flush to 0, and
  one saying which end is written (`LightBlocks.runningColours`, `luminelColourAlong`). The brighter end is the one
  written as the shader knows neither the light's intensity nor its fade apart from its colour, so the other end must
  be kept against something not black. Every shader reads a light's colour at its place (`colourAt`), a light of one
  colour costing a compare. The colour's w now carries the light's fade, in 255 steps, where it carried its strength
  (`LightBlocks.STAND_IN_FADE_STEPS`), and the shader takes the strength at a place from the colour there over that
  fade and the brightness lights are drawn at (`LUMINEL_BRIGHTNESS`, 0.6): the same at full fade as the strength was,
  within a step of 255 while fading, and following the colour along a running segment, for the undimmed delivery, the
  replaced share and the weights of the reach alike. Veil's points each take the colour where they lie; a strip
  facing one way is one of Veil's area lights, which has one colour, so it takes its middle's.

  A thin model's face keeps its own light too (17 November 2026, every tree). A consumer mod's strip is a bar a
  sixteenth of a block thick against its block's far side, its light along the bar's middle, a 32nd off that side,
  and its faces emissive, drawn at the strength its mode shows. A pixel stepped a sixteenth back from the bar's face
  landed in the block behind, so the face was not the light's own and was dimmed again with the light: on 26.3
  NeoForge, read against the backend held to none, the face breathed 49 to 254 against 90 to 254 and the brightest
  bar of a chase read 206 against 244. A pixel now also steps back a 32nd, as the surface grid does, and a light
  found in that block counts where it lies behind the face, inside the model, so a light lying over a carpet's top
  still lights it. Telling an emissive pixel by the picture instead was weighed and set aside: a face brighter than
  its game light can explain shows itself, but one its mod has dimmed reads as any lit face, so the test would have
  held only at full brightness, where nothing was wrong. `stand-in-own-face` lays a white carpet among the light
  blocks, the strip lying inside it a 32nd over the pad: on 1.21.11 NeoForge its top read 199 181 176 by the game's
  light alone, 115 172 247 at full and 90 118 183 at half before, and now 196 177 173, 196 177 172 and 197 178 174
  (within 2 on 26.3 and 1.21.1 too); the pad beside dims to 0.50 to 0.53 of its lift either way.

  What the game draws full-bright keeps its light while it shows brighter than white would (17 November 2026, every
  tree). Glowing sign text is drawn at full light whatever block it lies in, but a light standing in took its blocks'
  share out of it as out of any surface: white glow-ink text two blocks from a red strip over light blocks of level
  12 read 247 96 174 at full and 166 97 174 at half against 252 252 252 on 1.21.11 NeoForge, a sign on a wall
  likewise, and 26.3 alike (1.21.1 draws the text after the light). The test the thin model's face set aside serves
  here, where the text never dims: a pixel showing past what white would under the game's light there, by 0.1 and
  wholly by 0.2 in its farthest channel, keeps its picture under the lights instead of the relit one
  (`luminelStandInBase`), and reads 255 252 252 and 254 252 252; the text shows past 0.32. The test began at 0.05
  and was moved to 0.1 for a consumer's corner strip at a wall's foot, whose wall and floor read brighter beside the
  strip with the test (on 26.3, red 165 46 72 against 171 49 74), taken for lit surfaces keeping warm light. That was
  wrong, and the move changed nothing there: the pixels that moved are the strip's own emissive faces in the rows
  where they meet the wall and the floor. Their normal comes from the neighbouring face, so the step back leaves the
  strip's block and the own face goes unfound; relit, those rows dimmed with the light (on 1.21.11, 179 20 44 where
  the game drew 252 47 63), and the test keeps them, as they show past 0.25. Strips dimmed below that still have
  those rows relit. The 0.1 is kept for its margin (docs/checks.md). Glowstone's face is lit as before. What
  full-bright drawing shows no brighter than that is still relit, as a lit surface would be: an item in a glow item
  frame, drawn full-bright but shaded as items are, about half (a diamond sword's blade 38 108 97 read 38 51 69 at full
  and 27 52 69 at half), and dark full-bright art. Telling those apart needs a mark from the game's own item, entity
  and text pipelines, which Luminel does not change.

  A still scene is lit alike from frame to frame, however the game's block light flickers (1 December 2026, every tree).
  The game walks its block light's brightness a little each tick, about 2% either way, and bakes it into its 8-bit
  lightmap; what it draws full-bright, as glowing sign text, display entities at full brightness or a consumer's screen,
  takes no lightmap and holds still. The shader read the game's light through that lightmap and judged by it with ramps
  a tenth of a light or so wide: whether a pixel glows by its own light, how far a surface's hue and its picture count.
  A lightmap step moved such a judgement by up to 6%, and full-bright art beside a light standing in moved with it in
  whole squares where the game had not moved it: a consumer's orange swatch read green 147 to 177 in steps of 6, each
  held 3 to 8 ticks, where the game drew 137 throughout. The game now draws its lightmap a second time as it draws it,
  by its own code with the flicker held at 0, into a texture of Luminel's (`SteadyLightmap`; from 1.21.2 its lightmap
  pass drawn into that texture from a uniform ring of Luminel's, from 26.1 at the factor its state carries less the
  flicker; on 1.21.1 its CPU lightmap worked out into it), and the shader judges by that one: the glow, in the stand-in
  base, the sky's yield and a surface's colour, the hue's and the picture's shares, and how far the lights standing in
  replace their blocks' share, whether there is one and their delivery against it as it stands without the flicker, so a
  light as strong as its blocks' light replaces it whole however it flickers and a weaker one leaves the rest flickering
  as much less. What divides the picture stays the lightmap as it flickers, which a lit face's picture carries alike, so
  the lights on a lit face hold still and the flicker stays in what is left of the game's light. A pixel judged to glow
  by its own light was drawn in full light, as the game draws such art, so its surface's colour is its picture, not the
  picture over a light it never had, and it takes the lights screened into its headroom as any surface. Full-bright art
  judged lit, no brighter than white under the game's light, is relit as a lit face and moves with the flicker about as
  a lit face does there; a pixel between, from 0.1 past white to 0.2, takes some of each. Particles and the hand's
  lightmap, which share the stand-in maths, read the steady lightmap too (1 December 2026). The log says which lightmap
  the pass reads as it first reads one, and again should that change: "The light pass reads Luminel's steady lightmap",
  or the game's own in its place where the mixins have not drawn it.

  A glowing block's own faces keep its own glow (16 November 2026, every tree). The game lights such a block's faces
  by its own light in the air before them, so its stand-in light took that share out and recoloured it, so did every
  other stand-in light in reach, their hues mixed, and those its faces turned towards lit them besides: under the
  built-in pack glowstone, sea lanterns and froglights two blocks apart washed out to pale, flat squares. A pixel now
  steps back into its surface, 1/16 of a block against its normal and 1/64 on along the view ray (so a pixel at a
  block's edge whose normal is the next face's lands in its own block too), and where a light standing in lies at
  least 1/64 inside the block it lands in (`OwnBlocks`, below; a strip lying on a wall lies in neither block), no
  light standing in recolours it, takes its game light out or adds to it: the game's own light at a face is the most
  any lamp gives there, not their sum, so a neighbour's lamp adds nothing to a face the block's own glow lights.
  Lights not standing in still light it, and the floor beside a lamp or the wall behind a strip, in other blocks, keep
  it all. On 1.21.11 NeoForge, a glowstone among the fourteen blocks of the `block-lights` scene against the game's
  light alone, its top 169 130 84 and its south face 133 101 64: before, 145 114 87 and 223 196 147; now as the game
  lights them; with only the recolouring left out, the top kept, the south face lit by its neighbours to 243 220 163.
  It costs a pixel of a stand-in frame two matrix products, and each stand-in light until one is found a 3-by-3
  product and six comparisons; not timed (`own-glow`).

  A run's joints and ends are its light's own blocks too (1 December 2026, every tree). A consumer's LED strips, each
  run one light standing in, showed a thin line across the run at every block joint, darker and more saturated than the
  strip (249 23 51 against 249 47 63). Whether a light lay in a pixel's block was asked of its nearest point, which at a
  joint or a run's end lies on the border, so within a 64th of it the strip's own face was relit. Now a light lies in a
  block where its stretch passes through it at least a 64th inside (a segment against the block, clipped slab by slab,
  `OwnBlocks` below; at first a separating-axis test in the shader), so pieces meeting on a border, a run's
  ends and a piece joined diagonally across cells lie in every block they run through. The step on along the view ray
  (above) is now 32 steps of a 24-bit depth at the pixel's distance, six times the most a pixel lies off its plane at
  the steepest slopes measured, and at most the 64th it was: the 64th carried a pixel by a run's end along its face into
  the block past it, so with the stretch alone the ends kept their line, and took a face beside a light's block for that
  block's. A strip lying on a wall still lies in neither block. A piece joined across an outside corner cuts the block
  it wraps and so lies in it, all that block's faces keeping the game's light, as those its nearest point fell inside
  already did. `stand-in-joints`: on main the carpets' tops by every joint and end moved 77 to 91 in a channel from the
  game's light alone on 1.21.11 NeoForge, 1.21.1 Fabric and 26.3 Fabric, now 3 at most. It costs a frame of many strips
  standing in about a ninth more on this Mac, the strip room 4.67 to 5.19 ms and the floor of loose strips 8.48 to 9.53
  at reach 6 and 19.89 to 21.92 at 12, though few pixels ask: finding the pixel's blocks once saves a sixth of that, and
  neither trying one axis first nor a walk of its own after the sums saves more (docs/checks.md).

  A light's own block is told once a pixel, from a table of the frame (1 December 2026, every tree). The look above ran
  in the walk of a pixel's lights, a light at a time, and its test held through the walk cost a stand-in frame about a
  ninth on this Mac. `render.OwnBlocks` now works out, each frame the stand-in shader draws, the blocks every light
  written placed standing in lies in, at the ends it is drawn at (`HeldEnds`), by the same rule in doubles: its stretch
  passes through the block a 64th inside. For each such block it notes too each side the stretch's part there lies less
  than a 16th from, which is where a light lies behind a thin model's face before that side. They go to the GPU as a
  table of keys after the tiles' rows in the tiles' texture, written every frame through its ring of three, a key the
  block's offset from the camera's block and its kind, found by a hash and the slots after it, the table's row, size and
  longest probe in the frame block's last row. The shader finds the pixel's block by the face's step, and where a thin
  model's shorter step finds another, that one with the side its normal turns from, and looks each up once before the
  walk, where a light standing in is among its tile's. The walk loses the test, and a light standing in is held in its
  bins by its reach alone. Built from the lights as written, the table changes in the frame a light moves, is held,
  fades or is replaced, as the lights' block does; it keys blocks 512 across and 256 up or down from the camera, where a
  grid round it would hold 48 and lose the faces of lights standing in farther off, which still light past the grid. It
  answers as the walk did for a light along a face or straight through it; a light at a slant across a thin face's
  layer, or a face off a 16th from its side with the light between, it can tell apart, and a light with a cone or a
  reach under two blocks now keeps its own block's faces whatever its place among the lights, where the walk asked only
  those after the first reaching the pixel. Every check round a light's own block held on 1.21.11 NeoForge, 1.21.1
  Fabric and 26.3 Fabric; the pixels each shader takes for a light's own block, painted, are joint-line's in five scenes
  but for a pixel or two on a block's outline corner, where the normal rebuilt from the depth tips with the shader's
  rounding. On this Mac the strip room's pass went from 5.14 ms with the look in the walk to 4.65 (origin/main's 4.66),
  the floor of loose strips at reach 12 from 21.87 to 19.21 (main's 19.88) and at reach 6 from 9.49 to main's 8.5,
  within the 0.4 ms by which each load of the shader reads there; the lookup itself costs about 0.35 ms of that floor
  against no look at all (docs/checks.md).

  From a light's first frame (17 November 2026, every tree). The colour's w marked a light as standing in only by its
  share, how far it had taken its blocks over times its fade, so at a share of 0 the shader took it for a light not
  standing in and it lit its own block: on every frame before the grid showed the light without its blocks (all of
  them while the second grid is read whole, the first in half a minute), on those of a light resting after two moves,
  and without the second grid the plain shader drew the frame. A mod that clears a group and sets it again as things
  switch saw its block flash. The mark is now one step for a light placed standing in
  (`DrawnLight.placedStandingIn`, kept through its fade) and one more for each step of the share, so
  `luminelStandsIn`, by which a face tells its own block's light, holds from the first frame to the last, and the
  share scales only the recolouring and the light taken out, as before; a frame with such a light and no second grid
  yet is drawn by the stand-in shader with the first grid in its place, which changes nothing but those faces. On
  1.21.11 NeoForge a lit candle cake with a red light a quarter block over its icing, standing in, placed and removed
  every few ticks: the icing's red, 101 by the game's light alone, read 132 and 185 on the light's first ticks and
  185 and 129 as it faded while the second grid was read, and 120 to 137 for a tick on five of seven later
  placements; now 100 to 103 throughout (`stand-in-first`). A light told to stand in in a block giving off no light
  leaves that block's faces alone too.

  A dim room keeps its textures (16 November 2026, every tree). Below 0.2 of the game's light a light kept its own
  colour and strength, as on white, so that a lamp in a dark room lit its walls whatever they are made of; but block
  light of level 7 and less reads below that, so a basement lit by strips at a low glow lost every texture to a flat
  fog, the brighter the dimmer the game's light (a blackstone room with four strips over light blocks of level 4,
  standing in or not: its floor's contrast, deviation over mean, 0.10 against 0.38 by the game's light alone, its
  brightness 36 of 255 against 14 with level 12). The picture holds a dark room well enough to divide by: a white
  floor at level 0 reads 8 of 255 at the Moody brightness, 20 at the default and 32 at the brightest (the game's light
  0.037, 0.093 and 0.15). So the surface's brightness is taken out of the picture in every room, and only its hue
  waits for the game's light to show it (0.2 to 0.35, the old gate): a light on a dark room's wall is as dark and as
  textured as the wall and still its own colour. With the hue taken too, the blue lamp in the red wool room read +46
  where it read +90 before and reads +89 now. Under every room, at 0.015 to 0.03, the surface is unknown and taken
  for a mid grey, not white. Read so dark, the grid cannot tell air from a solid block, both holding no light, and
  darkening every corner of a dark room for them lit it 2.5 times too bright; so a block without light darkens a
  corner only where one of the corner's four blocks holds level 3 or more, which would have lit it were it air
  (`luminelCornerShade`), and elsewhere the corner keeps the game's own darkening. The corner decides, not the face,
  as the faces sharing it must agree: decided by each face's own block, grey concrete at a wall's foot stepped from
  48 to 39 of 255 across the block edge where the game's light falls from 3 to 2, and reads 48 and 46 now. The room
  of four strips keeps its floor's contrast at 0.38 at level 4 and at level 0 alike and reads 11 of 255, no brighter
  than with level 12 (14, standing in); the `dim-room` play test holds blackstone's texels to it at levels 0 to 6, at
  the default and the Moody brightness (their contrast 0.02 to 0.15 before, its brightness under a red strip 47.6 at
  level 0 and 21.3 at level 6; now 13.4 and 13.1, at most 1.1 brighter at a lower level, where the hue comes to
  count at level 6). Dark walls in a dark room are dark under a light now, as in a lit one: the `room`
  check's grey concrete walls, lit as white before, read near black beside its white floor. What the 8-bit picture
  holds of a dark surface shows: at the Moody brightness with no game light blackstone reads 0 to 2 of 255 and comes
  out in those few steps, its darkest texels black, and plain grey concrete in a dim room (5 to 10 of 255) shows
  faint contours under a light where the game's light crosses a step. The closed room's pixels read nine blocks of
  the grid where they read one or two: the pass in that room on 1.21.11 NeoForge, by its timer, before and after in
  turn, three rounds, read 1.77 and 1.88 ms at level 0 and 2.02 and 2.07 at level 4 (medians), within the rounds'
  spread, another client running beside, the first read still made then.

  A surface's colour comes from the world where the picture cannot give it (17 November 2026, every tree): the
  surface grid. Those contours were the picture's rounding: grey concrete at 5 to 10 of 255 is a step of a tenth to a
  fifth of its colour each time the game's light crosses one, and a prototype that read a face's light more exactly,
  or the picture round the pixel, cost three times the pass and did not smooth it, while a hardcoded colour did. So
  the client keeps each block's own colour beside the game's light (`render.LevelSurfaces`: a second grid laid out as
  the game light's, a byte a block, in the same window, read from the chunks' sections in what the game's light
  leaves of its quarter millisecond, half of it while both fill, told of chunks and of every block the level
  changes). The byte names an entry of a palette (`render.SurfacePalette`, a 256 by 6 RGBA8 texture): six colours, a
  face each, so a log's ends and a grass block's top are their own, each the mean of its quads' sprites as the game
  draws them (`render.FaceColours`: a sprite's pixels read from its texture's file, weighted by their alpha, an
  overlay laid over the quad under it by what it covers, tinted quads times the game's tint where the block stands,
  so grass and leaves are their biome's; the tint is asked once for each four by four columns, as the game blends
  every column's from the biomes round it, which is most of what a first reading costs),
  kept to six bits a channel, with the face's contrast in alpha (the
  deviation of its texels' brightest channels over their mean, in 15 steps up to 0.5). A state's colours are worked
  out once (`render.SurfaceColours`, within the frame's budget, a section with a state still to come read again, and
  one taking longer than the frame has, but a tenth of a millisecond at least, cut short after a layer and read
  again),
  only for blocks one can run into, as a plant or a torch shares its cell with whoever stands in it, and forgotten
  when the game loads its models again; a state whose sprites come from no file takes its map colour. Past 255
  entries a face takes the nearest, and a full palette is cleared, the grid read again, at most every five minutes.
  The shader finds a pixel's block a thirty-second of a block behind its surface and reads two texels, the byte and
  the entry's face (`luminelBlockColour`), as the pixel's first light is added, however bright the picture shows it
  (since 5 December, for the gain near a light; the colour gives way to the reading where its brightest channel shows
  from 0.4 to 0.6 of white). It then weighs the picture's reading against the block's colour (`luminelSurface`,
  `luminelPictureCounts`), both told
  in the picture's 8-bit steps by the colour's brightest channel as the game's light shows it: the reading counts by
  t^2 / (t^2 + 0.15^2), t the face's contrast times those steps, what the texture itself varies by against the
  rounding; and what that leaves out counts again as the steps grow many, half of it where the colour spans 64 of
  them, as a step so small shows no contour and the picture knows what the grid does not (an entity's shadow on the
  floor, someone standing in a slab's cell). Plain concrete (contrast 0.01) is its one colour
  in a dim room, and blackstone (0.38) keeps the picture's pattern down to two levels of it: at 0.29 of a step, the
  deviation of rounding itself, 26.3 at Moody kept 0.29 to 0.30 of blackstone's contrast of 0.36, under `dim-room`'s
  bar. Stone (0.09), planks and bricks (0.14 to 0.21) read off the picture in that room much as before, their
  texture hiding its steps. In the open, at noon and at midnight, ten blocks under a white light read within 2 of 255
  with the grid and without (black concrete at midnight 7 10 16 against 11 12 16). The colour's hue waits for
  the game's light as the picture's does (0.2 to 0.35): dimmer, the block's colour is a grey as bright as its
  brightest channel, so a lamp in a dark room still keeps its own colour on a wall of any other, the decision of 16
  November. As first landed the hue counted in the dark too, and the blue lamp in the red wool room left its floor
  16 4 28 of 255; with the grey it reads 29 31 113, blueness +89, as before the grid, and the `dark-wall` play test
  holds it to +70 on every tree. A pixel in no block with a colour
  (an entity, a block entity, a plant, anything beyond the grid's 48 blocks or aboard a ship) is read as before; one
  standing in a slab's or a stair's cell, and a decal thinner than a thirty-second of a block (redstone dust, glow
  lichen), takes that block's colour as far as the picture is too dim to say otherwise. The `dim-wall` play test
  reads the grey concrete wall of the closed room every eighth of a block under a red light: the largest step from
  the slope round it 0.5 to 1.3 of 255 at the default and the Moody brightness, 5.1 to 19.5 read off the picture
  alone (`--surface-grid off`); the wall's red rises to 64 to 67 with the block a grey, 56 to 59 while its hue
  counted; `dim-room`'s blackstone keeps its contrast (0.34 to 0.37 under the strip, 0.30 to 0.40 alone). The pass
  in that room on 1.21.11 NeoForge (one light, every pixel of the view lit and reading the grid), by
  its timer at the dev client's window, main's shaders and these in turn, five rounds, other agents' clients running
  throughout: 1.63 to 2.02 ms before and 1.90 to 2.24 with the grid, 0.22 to 0.28 more each round, about an eighth
  of the pass, and more than two texels should cost. Shaders cut short in turn put it on the read: with no block
  read the pass costs what it did (2.00 to 2.02 against 2.01 to 2.12), with the byte read and the palette not, as
  much as with both (2.31 to 2.38 against 2.31 to 2.40); taking the weighing down from three channels to one, and
  the grid's divisions to shifts, saved nothing that showed. A second look (below) ruled the texels out; what does
  cost was not found. The grid
  costs the CPU 0.01 to 0.02 ms a frame once read (0.06 to 0.09 at worst); in the first frames a light is drawn after
  a world is joined, as it fills, about half a millisecond a frame, and one frame of 2 ms as the first states' sprites
  are read (10 ms with three clients starting at once). Not timed on 26.3, whose device has no GPU timer here, nor on
  1.21.1 beyond `strip-room`, which read 3.2 to 3.3 ms with neither, 4.4 to 4.7 standing in and 4.3 to 5.5 with
  shadows too, three clients playing at once.

  Under saturated strips standing in, what stays uncoloured in a closed room is the game's own least light, which no
  block gives: a red strip's pool on a stone wall reads 99 7 7 at the default brightness, 88 3 3 at Moody and
  111 11 11 at the brightest, the wall without any light 7 7 7, 3 3 3 and 11 11 11; not standing in, the pool reads
  133 53 41 over level 12 (red 2.8 times the mean of green and blue, against 14) and 97 20 16 over level 4 (5.4
  against 12), the screen blend leaving the game's light under it as it was. Blocks past the nearest 256 stood in for
  keep their light: with 324 light blocks of level 4 in the room, the floor by the camera read 182 12 12 and the far
  end 189 29 25, of the game's 38 35 28.

  A pixel of a stand-in frame with a light standing in among its lights reads the nine blocks of both grids once
  (`luminelStandInLight`; since 25 November each texel once, the three blocks of a row along x, four to a texel, read
  as one texel or two, as every pixel reads the first grid, `luminelGameLightRow`: timed on 26 November, the texels
  shared read alike with every block's, 0.98 to 1.01, so the fetches save nothing here, as the look below found, but
  the read by rows took 3 to 5% off the stand-in shader's pass at both windows and added 1 to 2% to the sky path's at
  half the resolution, against the composite's change of that day alone; docs/checks.md), and a pixel of such a frame
  shades each of its lights once where
  it can (`addStandIns`, since 17 November): what each shows on the surface is summed before it grows by the base it is
  screened into, which is known only once all are shaded, with the sum of the fourth powers and, channel by channel, the
  most any one light shows and the next most. The base is then set from what those standing in delivered undimmed
  (`luminelStandInBase`), and the sums grow by it exactly as each light grows alone, as in a channel only the light most
  in it can reach white once the next cannot; where the next can too, or a light standing in lies in the block of the
  pixel's surface, whose face keeps its own glow, each light is shaded again and grown alone. How far each light
  standing in reaches, to recolour what its blocks' share is left, is summed in the same loop (since 20 November,
  reusing the distance and the volume's read its shading took), and used only where more than a byte is left. Before the
  look of 19 November left a light short of its blocks' share on most pixels it was summed in a second loop, only where
  the lights delivered too little to replace that share. Before (dense stand-ins, below), it shaded the lights standing
  in first, only until they replaced that share (`luminelStandInEnough`), kept how much of its colour each of the first
  16 delivered, four to a vector, for the loop adding every light, and lit a pixel again from the start once a light
  standing in turned out to lie in its block;
  until the morning of 17 November it summed the reach first, for every light at every pixel, a third pass over the
  lights that nothing read where the share was replaced wholly, as on nearly every pixel of a room lit by its strips.
  Kept in an array indexed as the shader runs, which the GPU holds in slower memory, those deliveries cost more than
  shading twice (16 lamps +5.6 ms against +3.5). The pass of that morning's change, by its timer, standing in against
  not, in ms, on 1.21.11 NeoForge in one session with no other client running, each reading 120 ticks after the average
  was begun afresh (a scratch build, not committed, timing a frame every 50 ms rather than every 250), the earlier
  shader against it in turn, four rounds, medians; the 16 lamps from a second such session, as the first's last two
  rounds read every variant slower:

  | 1.21.11 NeoForge | not standing in | before | now |
  |---|---|---|---|
  | a light-blue strip in a closed room | 1.56 | 3.73 (+2.17) | 3.05 (+1.49) |
  | the strip under the night sky | 1.39 | 3.18 (+1.79) | 2.61 (+1.22) |
  | three lamps in a closed room | 2.36 | 5.21 (+2.86) | 4.42 (+2.07) |
  | 16 lamps filling the screen | 4.22 | 8.10 (+3.87) | 7.07 (+2.84) |

  Once rebased on each light's cheaper maths (`luminelShadeMeasured`, the near-source gain worked out once a
  surface), a light kept from the sum finding its distance again, the same sessions' way gave, standing in against
  not, four rounds: the strip in the room 1.55 to 3.11 ms (+1.56), under the sky 1.41 to 2.64 (+1.24), three lamps
  2.18 to 4.55 (+2.37), 16 lamps 4.05 to 7.04 (+2.99).

  A later session looked for where that time goes and landed nothing (1.21.11 NeoForge, the strip in the room and the
  three lamps alone, one session with no other client, medians of two rounds, the same scratch timer, its average
  begun afresh for each reading). Each variant was a shader of its own, loaded in turn: a switch read from the
  frame's block as the shader runs cost up to 0.9 ms itself (the lamps +2.95 with such branches against +2.03 to
  +2.12 without) and hid what it compared. Not standing in the two scenes read 1.55 and 2.20 ms, standing in +1.72 to
  +1.74 and +2.03 to +2.12. The texels read are not the cost: with each row of the nine blocks that runs along x read
  as two texels a grid, four blocks a texel (12 texels for 18 on floors and on walls facing along z), they read +1.69
  and +2.10, and with a block's place found by shifts and masks too +1.49 and +2.17 (a first version of both left
  every pixel of the five scenes as it was, the lightmap held still), so packing both grids into one texture is not
  expected to pay. By parts, over not standing in: the unblended pipeline with the stand-in path left out +0.22 and
  +0.21; with how far the lights reach summed too +0.28 and +0.37; with both grids read and blended over the face,
  nothing taken out, +1.06 and +1.37; with the game's light recoloured but no light shaded for what it replaces
  +1.19 and +1.44; whole +1.74 and +2.12. So the read of both grids with its corners costs about 0.8 to 1.0 ms, and
  shading the lights until they replace their blocks' share 0.55 to 0.7 though no light is shaded more often for it:
  shading each light twice and keeping nothing read the same (+1.61 to +1.76 and +2.02 to +2.08), as did keeping each
  delivery by comparing its place without a branch (within 0.1 ms). Not tried: the corners' maths itself, sharing the
  first grid's read with a pixel not standing in, the strip under the sky, the 16 lamps and the other trees.

  A second look, at the surface grid's read and the strip room (17 November, 1.21.11 NeoForge), landed nothing
  either. The GPU was never quiet (two to four other clients; the room's pass standing in read 7 to 10 ms where it
  reads 3.9 alone), so each comparison was compiled side by side: a scratch build, not committed, gave the light
  shader a second and a third pipeline with a define of their own, switched between frames by a file, each read from
  the timer's last 120 frames (a frame every 40 ms) 5.5 s after the switch, 8 to 12 rounds in alternating order, the
  median of each round's ratio to main given. The same shader twice read 0.99 to 1.02, so nothing under 3% shows.
  The surface grid's quarter millisecond is no one read: with no block looked up the dim room's pass read 0.93 of
  itself, with the lookup left out but the weighing kept, on a constant colour, 0.96; the palette's texel costs
  nothing (the grid blanked, so no pixel reads it, read 1.00), and reading the byte from the game light's own
  texture read the same within the rounds' spread (shaders loaded in turn), so one fetch serving both is not
  expected to save anything. Where the rest goes was not found; none of these saved anything: a block's place by
  shifts and masks (1.02), the block read before the lights' loop (1.02), each of the nine blocks' levels decoded
  once (0.97 and 1.01 in two runs) and the lightmap read once a face from the corners' blended levels, which is not
  the game's own way (no change by a switch as the shader ran, not compiled apart).
  In the strip room, standing in, the second grid's nine texels with all they feed cost at most 2% (the first
  grid's bytes used for both: 0.98), both grids and the base 4%, the reach summed where the lights fall short
  nothing (1.00), a light's stand-in colour 2%; the same room shaded by the plain path alone read 0.84. So packing
  both grids into one texture, or reading four blocks at once, has at most 2% to give, and was not built. One change
  was built and dropped: each light shaded once, summed ungrown (the lights standing in apart) and grown by the base
  once that is known, exact wherever no single light is held to white and shaded again only there, which needs no
  kept deliveries and no second start for a face of a light's own block. Every pixel of the strip room, with and
  without shadows, the same strips not standing in and the dim room came out as before, and 1.21.1 NeoForge with
  Sable held every check with it, `quiet` among them; it read 0.96, 0.96, 0.98 and 0.97 of main in four runs and
  1.01 in a fifth, 0.98 and 1.00 with shadows: two or three per cent at best, under what this method can show. A
  light's facing and falloff asked before its costlier maths, so a light not reaching a pixel leaves early, read
  1.00 with 64 lights seen from above, 0.97 with 256 and 1.00 in the room. A switch read from the frame's block
  misled here too: the plain path taken by such a switch inside the stand-in shader read no cheaper than the
  stand-in path. Not done: any of it on a quiet GPU, on 26.3 or timed on 1.21.1.

  A third look (19 November, 1.21.11 NeoForge, no other client, the pass's timer on a settled GPU, 53 frames a
  reading, each begun with no light so the average starts afresh, two rounds) found the stand-in path's cost to be
  the shading itself, not a loop done twice. The scene was a player's lag scene copied with Luminel's own lights:
  four pieces of strip in a run, standing in for light blocks of level 5, colour ff6080, reach 5, seen from 2.2 up.
  The pass read 1.58 to 1.70 ms standing in against 1.03 to 1.15 not, and each scratch shader, never committed,
  against it: the first grid's bytes taken for both 1.39 and 1.40 (the second grid's reads with all they feed, 0.19);
  never summing how far the lights reach no change (1.56 and 1.58); never growing the lights again 1.28 and 1.30,
  but only because grownWhole was then never called, so the compiler dropped the summed shading of every light
  standing in, the surface grid's reads and `luminelSurface` among it: shading them again only on a face of a light's
  own block, the sums still grown, read 1.57 and 1.64, as main. So no duplicate is there to take away. Keeping a
  third strongest light, so that two past white grow from the sums (within 1/255 of each grown alone, bit for bit
  where one is), changes nothing here, where that case does not come up, and was shelved; packing both grids into one
  texture could take at most the fetch half of the 0.19, as the looks above found for the strip room, and was not
  built. A probe then built the packing's read (19 November, `probe-standin-packed`, never pushed: the stand-in pass
  taking both bytes from one fetch, as one texture holding both grids would): at most 0.11 ms off the lag scene's
  1.6 ms pass, so packing stays shelved. Cutting the scene's and the depth's copies to the lights' quad is parked: the
  rectangle would have to be worked out with the game's projection, view bobbing in it, which only the game's buffer
  holds, and the copies' cost does not show on this Mac's timer.

  Where the fixed cost goes (20 November, 1.21.11 and 1.21.1 NeoForge, a scratch probe timing one part a frame in
  turn on a settled GPU, and the frame by `perf 5s`, at 1708 by 960, 2560 by 1440 and 3400 by 1968, two rounds): the
  pass's quad is nearly all of it and grows with the pixels lit, 0.47 ms a million for one light in a closed room
  reaching round the camera and 1.08 for the lag scene's four strips standing in on 1.21.1 (3.8 and 8.7 ms at 3840 by
  2054 by fit), against the second pass's 0.03 ms a million, a copy of the scene or the depth 0.015 to 0.022 each (the
  timer reads copies as nothing, so 16 more a frame were timed by the frame), the hand's lightmap 0.07 ms and the
  CPU's 0.2 to 0.27 ms a lit frame, most of it the copies' calls; particles, 4,000 of them, cost nothing that shows.
  On 1.21.1 the pass now reads the main colour in place where the driver has a texture barrier, as the shader reads only
  a pixel's own texel of it: timed on a quiet machine in two rounds, the second in the reverse order, the frame lit 0.03
  to 0.09 ms quicker at 1708 by 960 and 0.13 to 0.73 at 3400 by 1968 in every scene of both rounds, the picture the same
  to the bit where no block light flickers. 1.21.11 and later read it in place too where the device is OpenGL's, whose
  calls the game issues at once (from 26.2 too), and its driver has a barrier; elsewhere, Vulkan's device among them,
  which has no context for the barrier, the colour is copied as before. The items' target, which 1.21.11 lights with
  Fabulous graphics, is still copied. Read in place, a mod's overlay square over water went unshown (+0 against +260 in
  `overlay`) in three of five plays of lights, stand-in-item, glass and overlay, with a barrier just before the items'
  draw as without, and raised no GL error; copied, in none of seven, and overlay played alone held all four times in
  place. Why is not known: by the barrier's rules the items' target read in place is as defined as the main colour. On
  1.21.1 the depth's copy and the second pass are left out of a frame in which no section of translucent terrain the
  game draws, nor a ship of Sable's (whose blocks Sable draws inside that layer), lies within a light's reach: the copy
  is taken as the layer begins and the pass drawn as it ends, NeoForge's listener now first of all at its stage (a mod's
  listener there was lit before only when it happened to come first; it no longer is) and Fabric's mixin round the
  layer's draw, so what lies between is that draw alone. Flywheel draws nothing in it, Create without Flywheel flushes
  before it, Veil's own layers and its flush of moving blocks come after the stage, and tripwire after the pass, which
  never lit it (`pushed-glass` pins the moving blocks). The sections count only where some of them are compiled, and
  under Sodium or Embeddium, which draw the terrain themselves, both are drawn as before. Where both are left out the GL
  commands are flushed there instead, so the GPU starts on the frame's work as the copy had it do on this Mac: without,
  the lag scenes' frame lit 0.11 to 0.20 ms slower at 1708 by 960, though quicker at 3400 by 1968, its work going to the
  GPU in one piece at the frame's end. 1.21.11 copies the depth at the first pass, before translucent items and entities
  as well as the terrain, so the sections alone cannot tell it; from 29 November it reads those too (The second pass
  left out from 1.21.11, below).

  At half the resolution (22 November, 1.21.1 NeoForge): past two million pixels since 28 November, four million before
  (`render/HalfResolution`; 3400 by 1968 is 6.7 million, 2560 by 1440 3.7, 1920 by 1080 2.07, the dev window's 1708 by
  960 1.64) the first pass shades every other pixel of every other row into an RGBA16F target
  half the size, keeping the light each adds divided by its picture as far as its surface's colour follows the picture,
  with its normal's world axis and whether it lies on a light's own block; a second quad then gives a kept pixel its own
  light and each other pixel the light of the up to four kept pixels round it that lie within 0.01 blocks of its plane,
  and 0.001 more a block away, and face its axis, times its own picture, so a pattern keeps its own texels, and shades
  it whole where none does or one lies on a light's own block, whose faces keep their own glow. That quad first cost
  about as much as shading a pixel by one light (0.41 to 0.52 ms a million pixels beyond a quarter of the full pass,
  against 0.40 for the whole full pass of a closed room's one light, which lost 0.7 ms at half), most of it the pixel's
  own normal rebuilt from four neighbours' depths; taken from the position's derivatives across its quad of pixels
  instead, it costs 0.26 to 0.34 (one session, a scratch probe of each variant: the room, the lag scene's four strips
  standing in and not), and a kept pixel taking its own texel and the code read by bits change nothing. A quad of pixels
  straddling an edge gets a normal off both surfaces, which its kept pixels then refuse; with derivatives a quad coarse,
  as some drivers give them, the picture holds within a half more of the dots along edges. Twelve scenes shot at 3400 by
  1968 and compared 1:1 (a strip across a step's edge, a pillar's silhouette, an item frame and a pig before a lit wall,
  the hand, glass over water, a lectern, a strip standing in, a cove, a corner, a red strip on grey concrete, a
  staircase from 15 blocks, a fence and a block's edge at a graze): against full resolution at most 0.2% of a crop's
  pixels differ by more than 4 of 255, one pixel wide on silhouettes and seams, and the derivatives' normal adds at most
  0.019% by more than 16, dots along silhouettes; none could be told apart by eye at 1:1, and at most 0.07% of the lit
  pixels are shaded whole. In motion, the camera orbiting the lectern and the fence, edges crawl as much at half as at
  full (2.384% of pixel-frames off the line through their neighbours in time by more than 32, against 2.385%, round the
  lectern; 2.837% against 2.836% round the fence), and a point light moved along stone bricks shimmers as much on as
  off. Timed against main at 3400 by 1968, two rounds the other way round: one strip standing in 1.58 to 1.76 ms quicker
  a lit frame, four 3.04 to 3.23, the room and glass level, a far view 0.08 to 0.57 dearer; in one session off against
  on, eight plain lights in the room 2.0 to 2.2 ms quicker and the room level; at 1708 by 960, where it shades at full,
  every scene level against main. Rejected: deciding by whether a light stands in (eight plain lights in the room gained
  0.6 to 1.2 ms at half, four plain strips nothing), and shading at once a pixel none of whose kept pixels a light
  reached (0.4 to 0.6 ms dearer where light reaches every pixel).

  The GPU API's tree has it from 23 November, by the same shader body and pipelines of its `HALF_LIGHT` and
  `HALF_COMPOSITE` variants. The kept pixels need a float target, as their light over the picture runs past 1 and below
  0 and their code to 511: 26.2 and 26.3 offer `GpuFormat.RGBA16_FLOAT` (GL_RGBA16F, VK_FORMAT_R16G16B16A16_SFLOAT),
  which a pipeline names and the render pass checks, but 1.21.11's and 26.1's `TextureFormat` holds RGBA8, RED8, RED8I
  and depth alone, and their command encoder one colour attachment, and no 8-bit packing keeps a kept pixel exact. There
  OpenGL, the API's one device, makes the RGBA16F texture and hands it to the API as a `GlTexture` of Luminel's,
  whose constructor and its view's are protected on both loaders; the API reads no format of a texture it only draws
  into and samples, and binds a view NeoForge's checking device did not make as it is. On 1.21.11 NeoForge at 3400 by
  1968, the rounds alternating: one strip standing in 3.53 to 3.76 ms at half against 5.16 to 5.21 at full, four 4.26
  to 4.38 against 7.35 to 7.60, eight plain lights over the pad 3.58 to 3.64 against 5.25 to 5.29 (three rounds); the
  strip room 4.66 to 4.69 against 8.00 to 9.06 with neither, 6.87 to 6.88 against 16.48 to 18.23 standing in and 7.14
  to 7.16 against 16.86 to 17.84 with shadows too (two). The checks played with it held on at the dev window read
  within 2 of 255 of their readings at full, particles aside, which take no part in it; hatching's control, every
  normal rebuilt, hatched 4.30% of the middle at half against 5.65% at full, still past its bar of 2%.
  A device wrapping the game's to check or change its calls may refuse a texture it did not make, as NeoForge's
  checking device in development refuses to make its view: the renderer then logs one line and shades the first pass
  at full for the rest of the session, and the status says half the resolution was refused. Provoked so on 1.21.11
  NeoForge, the lights drew at full (+52, +42), the log held the one line, and `debug` and `quiet` failed on it.
  The half target is cleared to nothing before every half pass (a float clear of zeros, so its RGBA8 label plays no
  part; from 26.2 a vector of four zeros, its w given, 27 November, below), as the pass lets go of pixels no light
  reaches and the composite reads a code of 0 as no light: a red light between two others jumping out of reach,
  uneased, leaves its spot as it read before (57,59,104, lit 72,61,106, three rounds), where with the clear left out the
  spot keeps the light it had, 72,61,106, and keeps it into the next round.
  The pixels the composite cannot give are shaded whole by a third quad of their own (25 November, `HALF_FILL`): the
  composite writes their picture back as it was and marks them in a depth of the target's size, cleared to 1 before it
  each frame, 0 where it leaves a pixel, and the third quad, drawn at a depth between, passes the depth test only there,
  so its shader runs on those pixels alone. Shading them inside the composite, as before, cost its every pixel the
  registers of a whole pixel's shading for the 0.07% that need it: on 1.21.1 at 3400 by 1964 a probe that let those
  pixels go took 1.6 ms off a 10 ms pass among 37 strips standing in (24 November, a scratch build). The composite no
  longer depends on the frame's shader, so one serves every frame. On 1.21.1 the marks are a texture of OpenGL's beside
  the main colour in a framebuffer of their own; from 1.21.11 a texture of the device's in the target's depth format,
  drawn against through a view of the main colour closed with it, as the overlay's is. Where the scene is read in place
  the fill has a texture barrier of its own, as it reads what the composite wrote. Timed against main at 3400 by 1964
  on 1.21.1 and 1.21.11 NeoForge, two rounds the other way round (docs/checks.md, 26 November): with the game light's
  rows (above), the pass at half costs 0.80 to 0.88 of main's among 256 points, the hall's 37 strips standing in and the
  strip room, 0.9 to 1.7 ms; this change alone 0.84 to 0.92 on 1.21.1, and nothing at full, where no composite is
  drawn. The frames of the points and of the dark box read as main's to the bit at full and at half.

  The second pass shades at half the resolution too, wherever the first does (26 November, from 26.2 on 27): the same
  `render/HalfResolution` and setting, by its `TRANSLUCENT` variants of `HALF_LIGHT` and `HALF_COMPOSITE`, into the same
  half target. Its light owes nothing to the picture, as `LUMINEL_TRANSLUCENT_STRENGTH` stands in for the surface's
  colour, so a kept pixel keeps it as shaded and the composite writes the light alone, screened in by the blend, reading
  no scene. Translucent pixels have depths of their own: the composite lets go a pixel nothing was drawn at since the
  depth's copy (`drawnSince`, the whole pass's test), and a kept pixel no light reached counts only where something was
  drawn there since too, as a wall a pane is set in lies in the pane's plane and would darken its rim; behind a
  silhouette the kept pixels lie off the plane, and the composite shades that pixel whole itself. The second pass's
  shading holds few enough registers for that: drawn apart against marks, as the first pass's fill is, it read the same
  (a wall of glass 1.90 against 1.89 ms, a scene without translucents 0.45 against 0.42, at 3400 by 1964 on 1.21.11
  NeoForge), so no marks are drawn and Fabulous graphics, where the pass draws into the translucents' own target, need
  nothing more. A pixel none of whose kept pixels was lit is let go as soon as one of them counts for it. Weighed and
  dropped: letting a pixel no light reaches go first, by its tile, which cost every lit pixel the tile's reads (the wall
  of glass 1.89 against 1.80 ms, a pool under 16 points 1.80 against 1.67) to spare a pool under one light 0.09. Timed
  against main at 3400 by 1964, two rounds the other way round (docs/checks.md, 26 November): over a wall of glass
  filling the view under 16 points the second pass takes 1.80 ms against 3.21 to 3.63 on 1.21.11 NeoForge and 1.86
  against 3.32 to 3.42 on 1.21.1, over a pool under 16 points 1.67 to 1.68 against 2.44 to 2.85 and 1.72 against 2.52 to
  2.81. Where little is lit it costs more: a pool under one point 0.85 against 0.57 to 0.69 on both, and on 1.21.11,
  which draws the pass in every lit frame, a frame with no translucents in view 0.42 to 0.43 against 0.22 to 0.23, its
  every pixel read by a second quad; 1.21.1 leaves the pass out of such a frame where no translucent terrain lies within
  reach. At the dev window, shaded at full, it reads as main's. The picture: glass set in a wall, a pane's column, glass
  before the world, a pool, ice, slime, honey and panes, a pool 30 blocks off and a wall of glass at a graze, shot 1:1
  with the first pass held at half and the second at full and at half, the game held still: at 3400 by 1964 at most
  0.039% of the pixels the second pass lights differ by more than 4 of 255 and 0.003% by more than 16, dots along an ice
  block's edge behind a pane; at the dev window at most 0.076% (0.313% of the far pool's few lit pixels, by 7 at most);
  none could be told apart by eye. Edges crawl as much in motion, the camera stepping round the glass and the pool:
  3.470% of pixel-frames off the line through their neighbours by more than 32 against 3.469% with the second pass at
  full, 0.434% against 0.434%. From 26.2 it was held to full from 26 November to 27: there a row of pixels by the near
  edge of water, beside the rim before it, took no light at half, and dots lay along glass's edges (0.48% of the
  pixels the pass lights apart by more than 4 in `translucent-half`, against the bar of 0.2%, on 26.2 and 26.3 alike,
  with and without Fabulous graphics; 26.1 and 1.21.x read 0.04 to 0.06%). The half target was cleared to
  (0, 0, 0, 1): from 26.2 the GPU API takes the clear as a vector, and JOML's empty `Vector4f` holds a w of 1, so
  every kept pixel a pass let go read a code of 1, lit by no light and facing no axis, where the composite reads 0 as
  no light reached. So the second pass never let a pixel go for want of a lit kept pixel, and wherever a pixel's own
  normal faced no axis it counted such a kept pixel, which unlike one of code 0 it never asked whether anything was
  drawn there since: a quad of pixels straddling the rim and the water beyond it, whose normal lies off both, summed
  the rim's kept pixel to no light, and pixels along glass's edges took in the wall's. Read back on 26.3
  (docs/checks.md, 27 November), each of the 166,240 kept pixels the second pass let go held exactly (0, 0, 0, 1), as
  did 65,934 of the first's, and none held 0; cleared to four zeros, every one holds 0 and none (0, 0, 0, 1), and the
  check reads 0.056% on 26.2 and 26.3, 0.071% on 26.2 with Fabulous graphics. The first pass, which counts such a kept
  pixel only where its pixel's normal faces no axis either and shades whole a pixel whose kept pixels all fail, read
  the same at half with either clear below the sky. 26.2 and 26.3 time no pass on this Mac's OpenGL, which keeps no
  timestamps (Vulkan does not start here), so the second pass was timed on 26.3 NeoForge by the frame alone, its rate
  read each second for 20 s in one client, the processor quiet: at 3400 by 1964 at half against full, a wall of glass
  under 16 points 8.38 against 9.02 ms a frame, a pool under 16 points 8.20 against 8.64, the pool under one point
  6.44 against 6.50 and no translucents 6.92 against 6.82; at the dev window, at full either way, within 0.03 to 0.11
  ms (0.30 for the glass, the load past 5). What either clear costs the first pass was not measured: by the frame
  alone the same build read up to 2.6 ms apart from one round to the next.

  From two million pixels (28 November): shaded at half only past four million, a window of 1920 by 1080 drew at full.
  Shot 1:1 at 1920 by 1080 and at 3400 by 1964, half against full, on 1.21.11 and 1.21.1 NeoForge (docs/checks.md, 28
  November), seven of the eight scenes counted keep at most 0.09% of the frame's pixels apart by more than 4 of 255 (a
  crop 0.11%), as at 3400 by 1964 (0.06%, a crop 0.17%). The eighth, a closed room whose 16 strips lie along the seams
  of its floor, walls and ceiling, reads 0.21% (a crop 0.25%) against 0.11%, past the 0.2% held above: a line one pixel
  wide along those seams, where full resolution shades a pixel straddling floor and wall darker, its normal off both
  faces, and half the resolution gives some such pixels the floor's light, so the floor's raster steps show where the
  dark seam hid them. It is the line 3400 by 1964 has, its share of a frame of fewer pixels grown as a pixel's width
  (0.113% times 3400 over 1920 is 0.20%); side by side at 1:1 it can just be made out on the brightest seam, and seen
  alone it reads as the game's own aliased edge. No halo round flowers, fences, rails or bars, and no step in a light's
  falloff or along a shadow's edge; a light moved a 32nd of a block a frame changes no pixel unevenly at either, and the
  camera stepped round that room crawls no more at half (0.257% of pixel-frames against 0.275%). Played at 1920 by 1080
  with half the resolution held on and off, the checks read within 2 of 255, and `translucent-half` 0.033 to 0.034%. The
  pass there takes about a third of its time at full: the floor of 256 strips standing in 3.8 to 4.0 ms against 11.8 to
  12.1, the strip room 2.2 to 2.5 against 6.3 to 6.8, the hall 2.6 against 7.1 to 7.3. So `AUTO` shades at half past two
  million pixels: 1920 by 1080 and 2560 by 1440 now at half, 1680 by 1050 and the dev window still at full.

  The seam (29 November): the composite took a pixel's normal from its own quad of pixels, the full pass from the
  shorter step to a neighbour either side (`normalAt`). The depth runs on unbroken across a seam where floor meets wall,
  so there the shorter step often crosses it: the full pass shades the pixel beside the seam by a normal off both faces,
  darker, or tilted a few degrees and still within 0.95 of the floor's axis. A quad lying wholly on the floor gave such
  a pixel the floor's normal, and it took its kept floor pixels' light; a quad straddling the seam was shaded whole.
  Quads alternating along the seam drew the sawtooth. Read back from a scratch build that painted each pixel's branch,
  every pixel apart in the strip room lay on a seam and had taken kept pixels' light, half of them where the quad's
  normal faced another axis than the full pass's, a quarter where it faced the floor's or a wall's and the full pass's
  none (docs/checks.md, 29 November). Now the composite takes the normal the full pass shades by (`shadingNormal`, which
  `shade()` calls too), a pixel shares light by a world axis only where that normal is taken wholly for it
  (`luminelFaceShare` at 1, in place of `LUMINEL_HALF_AXIS`, 0.95), and a pixel with a kept pixel on its plane facing
  another axis is shaded whole, as a seam runs between them and the kept pixels on its side would light it from one side
  only. At 1920 by 1080 the strip room reads 0.026% apart against 0.211% on 1.21.11 and 0.213% on 1.21.1 with Sable,
  every other scene the same or less, and 0.40% of its pixels are shaded whole against 0.05%, at most 0.42% of any
  scene's. The pass costs 0.07 to 0.20 ms more there, timed against before in one client on each node (2 to 8%), the
  composite reading the four neighbours' depths of each pixel it does not keep; at half it takes 0.32 to 0.42 of the
  full pass's time, and the half-resolution checks hold. Weighed: without the seam rule, a normal facing none with a
  neighbour off its plane left unshared instead (0.089%, the pixels beside the seam lit from one side); both (0.011%,
  but 0.59% of the thin scene filled against 0.28%); the quad's normal with both, no neighbour read (0.013%, up to 1.3%
  filled).

  The figures first given here (+0.35 to +0.58, +0.46 to +0.76, +0.88 to +1.23) were read 10 s after each change
  from the timer's average over its last 120 timed frames, a quarter of a second apart, so each still held 20 s of
  the frames before it. The picture is the earlier one's within 1 of 255 on every pixel of the four scenes, shot at
  1280 wide with the lightmap's flicker held still. The +0.2 ms aimed at is not met: a pixel the stand-in lights reach
  reads the nine blocks of both grids and eight colours of the lightmap where a pixel in the game's dim night light,
  not standing in, reads one block, and lights of several colours seldom add up in one channel to enough to stop
  shading early. What it does not do: past a light's reach the game's light keeps its warm colour (a light is to be
  given `reachOfLevel` of its block's level); where several lamps' light overlaps the hue is mixed by distance, not
  by whose light it is; a spot light recolours only in its cone; translucents keep the game's colour, and particles
  the stood-in blocks' game light too;
  the engine's rule is copied, so a mod changing how light spreads would make the second grid drift; and under a shader
  pack, Veil's backend, a pose or aboard a ship nothing is changed, the game's light drawn as it was.

  Dense stand-ins (17 November, evening; 1.21.11 NeoForge). A consumer's 64 strips standing in for level-12 blocks
  and filling the view read 14 to 24 ms of pass under load, against about 3.5 for 8 lights over the same strips as
  runs. Played alike: a wall of light grey concrete 18 by 10 blocks, 64 strips a block long and of reach 12 in four
  rows just off its face over light blocks of level 12, in eight colours, seen face on from 6.5 blocks, so that every
  strip reaches round the camera and is tried at every pixel; the dev client's window (1708 by 960), the frame rate
  and the game's idle cap lifted, shadows off. No other client ran for two of four rounds and one for the others;
  medians, the pass by its timer and the frame by `perf 5s`, in ms:

  | the wall | pass before | pass now | frame before | frame now |
  |---|---|---|---|---|
  | 64 strips standing in | 11.56 | 8.40 | 13.44 | 10.25 |
  | 64 strips not standing in | 5.69 | | 7.27 | |
  | 8 runs standing in | 2.92 | 2.19 | 4.19 | 3.54 |
  | 8 runs not standing in | 1.36 | | 2.73 | |
  | the backend held to none | | | 1.72 | |

  So half of the 64 strips' cost is their number, every pixel shading every strip as the plain pass does too, and the
  stand-in path doubled it. Merging strips into runs is the mod's to choose: a strip lights by its nearest point
  whatever its length, so 8 runs give less light than 64 strips. The parts were read by the pass's timer with shader
  variants compiled side by side and switched timed frame by timed frame, each variant's frames averaged apart, so all
  see the same load (a scratch build, not committed; the same shader twice read 1.000 to 1.014 of itself), each left out
  of the shader before and read against it: the 16 deliveries kept, the lights shaded twice instead, 0.82, the registers
  they held costing more than the shading they spared, as a pixel shaded 5 strips (7.5 on average) before enough was
  delivered and 0.1% of pixels never got there; the look for a light in the pixel's block, with the start again it
  brings, 0.85; the shading until enough, without which nothing was kept, 0.75; each light's stand-in colour, 0.92; the
  whole stand-in path, the plain path drawn unblended, 0.46. A loop of its own for the block look, before the lights,
  cost more than it spared (1.13). What landed read 0.72 of the shader before on the wall, 0.73 with shadows, 0.75 to
  0.77 on the 8 runs and, a second client running, 0.72 and 0.74 in the strip room without and with shadows; at noon,
  the wall and the strip room, where more pixels may shade again, 0.80 and 0.73. The frame on the wall read 0.76 of
  before (13.4 to 10.2 ms, six more rounds) and in the strip room with shadows 0.84 (6.8 to 5.6 ms, a second client
  running). Re-shading wherever any one light might reach white, as first built, sent 6% of the wall's pixels, round the
  strips, through every light again and cost 13%; with the strongest kept whole, by its brightest channel, none did at
  night, and 0.8% of a wall of red and green strips at noon (below). What is left over the plain path is about half as
  much again: the block look, 8%; each light's colour, 8% (worked out without its hue 2% less, and only where the light
  delivers anything no less: neither kept); both grids' reads, 3%. Shots of the wall and the strip room, with and
  without shadows, under both shaders in turn differed by at most 2 of 255, as two shots under one did, but along the
  row where the wall meets the floor, which two shots of one shader read up to 3 apart and the two shaders up to 4. Not
  tried: the parts of the colour that are the light's own (how like the game's light its hue is, its share and strength)
  worked out by the CPU, the light's four vec4s having no room left; and a cap on the lights whose reach is summed,
  which ran on 0.1% of the wall's pixels. Not timed on 26.3 or 1.21.1.

  Since later on 17 November the strongest and the next are kept channel by channel, as a light is held to white channel
  by channel: a red strip beside a green one, each near white in its own channel only, no longer sends a pixel through
  every light again. On a wall of 64 strips standing in, red and green in turn, the pixels grown whole went from 100% to
  100% at night and from 99.2% to 100% at noon; the pass read 0.99 at night and 0.97 at noon of the strongest kept by
  its brightest channel (the same shader twice 1.00), six readings each with another client running, and the frame
  times, under a load of 30 to 64, could not tell them apart (0.98 and 1.00, spread 0.85 to 1.21). Shots under both,
  night and noon, within 1 to 3 of 255, as two under one.
- **The game's fog** (16 November 2026, every tree): the game fogs terrain and entities in their own shaders, so
  light added to the finished picture stood out of it: at noon a red pool seen from 99% of the render distance kept
  +34 of the +34 it shows near while the pad under it had gone the fog's pale blue, and through 12 blocks of water
  +96 of +96. Dark fog hid it by accident, the fogged scene being read as a dark surface, though not by the fog's own
  measure (blindness from 2 blocks: +90 where the fog lets 80% of +88 through). Each tree's shader now gives the
  game's fog at a pixel as the game's own shaders work it out (`luminelFog`); the body takes it out of the scene's
  copy, lights the unfogged surface, and writes what the lights change times the share the fog lets through, exactly
  what the game would have shown had it lit the surface before fogging it; the stand-in shader, which writes the
  finished colour, fogs its recolouring the same way. A pixel the fog hides to 99% is let go before any light is
  shaded. Read after: water +63, +54, +42, +36 from 3, 6, 10 and 12 blocks (the fog's share of +96: 63, 54, 42, 36);
  noon +17, +11, +4 from 95, 97 and 99% of the render distance (18, 11, 4); blindness +71, +47, +23 from 2, 3 and 4
  blocks (70, 47, 23), on 1.21.11; 26.3 reads alike, and 1.21.1, whose fog eases in (smoothstep), water +69 and +31
  from 3 and 12 blocks. A light-blue strip standing in, the pad beside it 106,160,217 in clear air, reads 83,127,171,
  56,85,114 and 27,42,57 through blindness from 2, 3 and 4 blocks, the fog's 79, 53 and 26% of it, where unfogged it
  read 91,145,198, 75,126,172 and 33,55,78. Under a shader pack nothing is fogged: the pack's fog is its own.
  `--game-fog off` (`luminel:gamefog off`) draws the lights unfogged, the control of the `game-fog` check.
- **Translucent geometry** (17 November 2026): the pass runs before
  translucent terrain, so that the floor under water is lit, which left water, stained glass, ice, slime and honey
  unlit. A second pass after that terrain lights them: the depth is copied (at the first pass from 1.21.11; on 1.21.1
  just before the translucent terrain, by a mixin, as NeoForge draws its opaque particles between the two, which their
  own shader lights and the second pass would light again, a flame among them), and the quad is drawn again by the
  shader's `TRANSLUCENT` variant over the pixels whose depth has
  come nearer since. Geometry that writes no depth (beams, glints, the breaking decal) is not lit twice, and what
  lies within a 32nd of a block of the surface behind it is left alone, which is a block's outline, drawn a 256th of
  its distance nearer. The same lights, tiles, cones, fog and shadows, from either side of the surface, as light
  passes through it. No surface colour, near-source gain, headroom growth or stand-ins: the picture there is the
  surface blended over the lit floor behind it, and reading it as a surface would repeat the glow fault above; so
  each light is scaled by one constant, `LUMINEL_TRANSLUCENT_STRENGTH`, 0.4 by eye (at 0.5 a window between the
  camera and a lamp hazes over, at 0.35 a lit pool reads weak), and screened in. Patching the game's
  translucent shaders was weighed and dropped: Sodium, Iris, Veil and any resource pack replace them. What it costs
  (docs/checks.md): the depth's copy every frame lights are drawn, translucents in view or not (about 0.1 to 0.2 ms
  on 1.21.11, read on a busy machine; from 29 November only where anything it lights may lie within reach, below),
  then two texels of depth a pixel of the quad, and
  the first pass's shading less its surface reads on what is translucent. What it does not do: only the nearest
  translucent layer is lit; stained glass takes the light's colour, not its own; clouds and weather stay unlit; on
  1.21.11 NeoForge banners, shields and translucent items, drawn between the two moments, take the second
  pass's plain light, where the first never reached them (read from the game's source, not played). Its pipeline,
  like the hand's lightmap's, names only the samplers its shader reads before 26.2, as OpenGL drops the rest and
  warns of each named, and from 26.2 every one it declares, as Vulkan refuses a pipeline without one (from 26.2's
  source; 26.2 asked for Vulkan started on OpenGL here, so not played). Each pass binds only the samplers its
  pipeline names (`LightPipelines.samplers`), so the second pass in a frame with a light standing in leaves the
  stand-in grid it does not name unbound.
- **Fabulous graphics** (17 November 2026; 1.21.1 to 26.2): the game draws translucent terrain into a target of its
  own, its depth begun as a copy of the main target's, and composites the targets by depth afterwards. The second
  pass goes into that target once the terrain is in it, reading its depth against the main target's, which stays as
  the first pass found it, so no copy is taken. That target's colour is premultiplied and the composite adds it over
  what lies behind, so light screened into it lands on the picture as light added: it is screened against the
  translucent layer alone, not against the lit floor behind it, and a pool reads a little redder than with Fancy
  graphics (+88 against +77, docs/checks.md). Weather and clouds have targets of their own too and stay unlit, as
  with Fancy graphics; 1.21.11's items in theirs are lit again (Items under the first pass, above), and particles in
  theirs take the lights in their own shader (Particles, below).
- **The second pass left out from 1.21.11** (29 November 2026): 1.21.11 to 26.3 copy the depth at the first pass, so
  their second pass lights whatever is drawn with depth between the two passes, not the translucent terrain alone: on
  1.21.11 NeoForge the outline of the block looked at, gizmos, glass block items and boats' water masks, which wait in
  batches of their own; on Fabric's 1.21.11, whose first pass comes just before the translucent terrain, tripwire and a
  translucent block's outline after it; from 26.1 the translucent features of entities and block entities (translucent
  layers and items, name tags, text, blocks a piston moves), the outline and gizmos; on 26.3 the blocks a piston has
  just moved too, drawn until their section is built again. So the sections alone cannot tell it. A frame leaves the
  depth's copy and the pass out where none of what can be drawn there meets a light's stretch grown by its reach
  (`render/Reaches`), as `render/TranslucentDraws` reads it at the first pass: a section the game draws whose mesh
  holds translucent terrain (on 1.21.11 tripwire too), one holding block entities, grown by a block, any block entity
  the game draws whatever section is in view (a beacon, a structure block, a mod's renderer reaching far: those whose
  renderer draws off screen, which no section holds) wherever it is, while the game draws it, a block a piston
  has just moved, grown by a block, every entity of the level by its hitbox and where it was a tick before, grown by 4
  blocks (past an illusioner's images, the farthest vanilla's culling lets an entity draw), a fishing hook's to its
  owner, and any dragon, bolt of lightning or display entity drawn without culling wherever it is; the block looked
  at, grown by a block; and any gizmo, as the level renderer last drained them (this frame's from 26.2, the frame
  before's until then, as it drains them after the first pass) or holds them now with the game's and its server's of
  the tick. Mixins on the level renderer and the gizmo collector, not required, hand over the sections, the moved blocks
  and the gizmos; without them, under Sodium or Embeddium and under 26.3's improved transparency, whose passes draw
  rain, clouds and the world border with the translucents, the pass is drawn in every frame as before. It holds back
  more than it must: an entity or block entity in reach keeps the pass though it draw nothing translucent (on 1.21.11
  only its glass items and boats' water masks come after the first pass), and so does the block looked at (the pass
  lights its outline's lines off the block's silhouette). What a mod draws with depth at the stages between (after
  Luminel's listener at `AfterEntities`, at `AfterTranslucentFeatures`, as custom geometry, at Fabric's events there),
  a block entity drawn with its section that draws more than a block past its own, or a name tag of more than some 50
  letters, is not known to it: there such a frame leaves out light the pass gave before. So geometry that glows of
  itself belongs over the light (`LuminelApi.drawAfterLights`, as its javadoc says), and geometry a mod draws in that
  window takes the second pass's light only where Luminel sees it; no call keeps the pass, as a mod asking for it in
  every frame would undo the skip. Rejected: copying the depth just before the
  translucent terrain, as 1.21.1 does, which would take the pass's light off translucent features, glass items and
  water masks, a change to the picture; reading the features' submits, whose extents nothing keeps and whose storage
  changed in each of 26.1, 26.2 and 26.3, and whose render states 26.2 clears before the main pass; and copying the
  depth only before the first draw that writes it, inside 26.3's one open pass. Timed on 1.21.11 NeoForge
  (docs/checks.md, 29 November), lights with nothing translucent near: the GPU's frame 0.28 ms lighter at 1708 by 960
  and 0.64 to 0.71 at 3400 by 1964, the depth's copy 0.19 to 0.22 of it, the frame 0.04 and 0.55 to 0.58 ms quicker and
  the processor's `draw` 0.08 to 0.20 lighter; with glass in reach the two read alike. On 26.3 the frame, the
  processor's here, cannot tell it, and `draw` is 0.09 and 0.15 lighter. `translucent-skip` holds the frames to the
  pass drawn in every frame.
- **What Fabulous graphics cost, and the far cap** (17 November 2026; NeoForge, the dev client's window, a scratch
  build timing a frame every 40 ms and switching state by command, each state read 5.5 s after the switch, five to ten
  rounds alternating, medians; other agents' clients ran throughout, the load 2 to 100). Nothing landed.

  The 5.1 and 10.8 ms read with 16 and 64 lights under Fabulous graphics (docs/checks.md, Items with Fabulous
  graphics) were the view, not Fabulous. Rebuilt as a white wall 1.2 blocks off filling the screen, three swords in
  frames, a strip standing in and the grid's lights round the camera, whose reach covers the whole view, Fancy reads
  the same there. In ms:

  | | 1.21.11 Fancy | Fabulous | Fabulous, item pass off | 1.21.1 Fancy | Fabulous |
  |---|---|---|---|---|---|
  | the wall, the strip and 1 light | 5.37 | 5.71 | 5.53 | 4.28 | 3.99 |
  | the wall, the strip and 16 | 9.67 | 9.73 | 9.45 | 5.35 | 4.77 |
  | the wall, the strip and 64 | 16.7 | 16.8 | 16.2 | 8.09 | 8.09 |
  | 1 light from 48 blocks up | 0.26 | 0.22 | 0.17 | 0.12 | 0.13 |
  | 16 from above | 0.56 | 0.55 | 0.46 | 0.46 | 0.46 |
  | 64 from above | 1.18 | 1.16 | 1.11 | 1.30 | 1.30 |

  1.21.11's Fancy times hold the depth's copy for the second pass; its Fabulous times hold the items' copy and pass
  instead, 0.05 to 0.08 ms with no item in view and 0.2 to 0.3 with the three swords, whose pixels are lit twice,
  behind the items in the main target and on them in theirs. Not built: the first pass leaving the pixels the
  items' target covers whole. 1.21.1's pass, which copies no depth and has no item pass, reads Fabulous at 0.89 to
  1.02 of Fancy (an A/A pair 0.96 to 1.02). The two trees were read in different hours and do not compare.

  The far cap (the quad set at the farthest depth any light reaches and tested against the scene's depth, the pass
  reading the depth's copy) was built as a scratch on 1.21.11. At night on a superflat world, one light of reach 8 at
  the eye looking at the horizon, it read 0.82 ms against 1.03, but as far below main where it culls nothing: looking
  down 1.79 against 1.99, 64 lights from above 0.94 against 1.19. That was the depth's copy taken before the quad
  rather than after it: the copy first without the test read 0.80, 1.75 and 0.96, and with the pass reading the
  target's own depth after copying it first 1.85 looking down and 0.97 from above. With the copy first, a discard
  beyond 8.5 blocks right after the pixel's position read 0.99 of it (an A/A pair 1.01): pixels beyond every light
  cost too little to see, so neither the cap nor a discard by depth was built.

  The copy first was then built and read 0.82 to 0.92 of the copy after by the pass's timer (the horizon 0.87 against
  1.06 ms, 64 from above 1.12 against 1.28, the wall with 16 lights standing in 8.10 against 8.85), but frame times
  said the opposite. With the frame rate and the game's idle cap lifted, the wall took 6.6 ms a frame with the copy
  first against 6.0 after it while the timer timed a frame every 40 ms, and 5.9 against 5.8 timing one every quarter
  second as it ships (0.96 of it, an A/A pair 0.99); the horizon and 64 from above, at 1.9 and 1.6 ms a frame, read
  the same. So it did not land. The timer waits for the GPU to finish before the frame it times (`QueryPassTimer`),
  and the wall's pass read 8 ms by it where whole frames took 6: it compares variants of the shader, but a change in
  where a copy goes is to be read by frame time. The items' copy on 1.21.11 with Fabulous graphics, taken before the
  pass likewise, read as before by the timer (5.79 against 5.90 ms, 1.22 against 1.31). Not read: 26.x, Vulkan, a
  1080p window, a quiet GPU.
- **26.3** (17 November 2026): its main pass draws the solid world and, with classic transparency, the translucent
  one in a single open render pass, and until now our one pass followed it: translucents were lit as surfaces and
  the floor under water not at all. A mixin (`SolidPassMixin`, each loader's, not required) now hands over the end of
  the solid part and the translucent terrain drawn. A render pass cannot be opened inside another, so `SolidPass`
  closes the game's, has the frame drawn, and opens one onto the same target with the default uniforms bound, which
  the game goes on with: twice a frame, and only in a frame with something to draw. The game's own passes follow one
  another the same way; each of ours costs the target's colour and depth being stored and loaded again, which on
  Vulkan read as less than the frame time scatters, some tenths of a millisecond at most (docs/checks.md). With improved
  transparency the solid pass has closed by itself and its order-independent passes composite the nearest translucent
  depth into the main target, so the lights go on before them and the second pass after, with nothing closed. Rain and
  clouds go through those passes too and take the second pass's light where they lie in a light's reach: rain by a red
  light shows faintly pink (played). Weighed and dropped: reading the solid depth from a copy made by the game (there is
  none with classic transparency), and lighting everything once the main pass has closed with the translucent strength
  (the floor under water would stay dark). Should the mixin not apply, the frame is drawn once the main pass has closed,
  as before.
- **Particles** (17 November 2026, every tree): the game lights a particle by the lightmap's colour for the light
  where it is, worked out once a vertex, from every side, so none took Luminel's lights. While our renderer draws a
  frame's lights, outside a shader pack, the game draws its particles by Luminel's particle pipelines in place of its
  own (`ParticleLights`, handed each layer's pipeline by each loader's `ParticleDrawMixin`, not required): the game's
  fragment shader after a vertex shader (`core/particle.vsh`, `particle_light.glsl`) whose colour is
  `Color * min(lightmap(UV2) + L * (1 - glow), 1)`. L adds the lights round the camera and those of the vertex's tile as
  the light shader adds them (`luminelTogether`), each by its falloff, facing and cone, with no surface to face it
  (`luminelShadeAround`), dimmed by its shadows (`seenPastBlocks`, the same mask and volumes; on 1.21.1 ships' too).
  Capped at white, a particle is never brighter than full daylight makes it, so smoke by a strong red light is
  reddish smoke, not a red flash. glow is how far the particle's own block light stands above that of its block in
  the game light's grid, a sixteenth of a level being all of it: flames, lava, end rods' and electric sparks, which
  raise their own light, partly or wholly as they age, keep their colour. From 26.1 the game draws opaque particles,
  and block and item bits with opaque sprites, among its solid features before the first pass, and so does Iris
  without a shader pack on 1.21.11, whose mixed particle order draws them among the main pass's. Left to that pass, lit
  as surfaces facing the camera, a light behind white dust left it dark (-1 against +90 before it) and smoke by a
  strong red light read brighter than at noon (32 against 20, docs/checks.md). So they take Luminel's pipeline too,
  lit by the frame before's blocks and textures, still bound, from where that frame's camera was (the camera's offset
  in a block of its own, `LuminelParticleCamera`, written as the level's frame is handed over): a light moving a frame
  late on them alone. Their alpha, which an opaque particle uses only to cut its sprite, is set to 254 of 255, and
  the pass leaves such pixels alone (`luminelMarkedParticle`), where the game's opaque geometry writes 255, but only
  in a frame that drew such particles, as a cutout entity's or a resource pack's texel of 254 is lit otherwise. On 26.3
  with improved transparency translucent particles go through the order-independent passes, whose composite writes
  their depth, and the second pass lights them as it lights rain (their OIT pipelines are kept); on 26.3 without its
  mixin the lights' blocks are written only after the particles, which take the frame before's. A resource pack
  replacing the game's particle shaders keeps them, unlit (`ParticleShaders`, read as the game loads its resources).
  The pass's uniform blocks and textures are bound on the game's own render pass, so nothing is copied or drawn
  again; the shader runs four times a particle, at the game's cap of 16,384 a group 65,536 vertices: among 16 lights
  of reach 8 it added 0.1 ms to the particles' draw at the cap, among 64 each reaching every particle 0.55 to 0.6 ms,
  two thirds of it their shadow entries (docs/checks.md). Weighed and dropped: the second pass moved after the
  particles (one strength whatever a particle's colour, faint smoke lit whole out to the edge its alpha is cut at, a
  flame tinted unless the picture is copied again to tell its own glow), and tinting each particle's vertex colour on
  the CPU (8-bit and capped at 1, so brightening needs the lightmap, which the GPU builds from 1.21.2, and about
  1.5 ms for 16,384 particles). Beside a light standing in for its blocks' game light, a particle's light from its
  lightmap still held those blocks' warm light, and added to it the red light clipped in red and went grey (smoke by
  a red strip over light blocks of level 12 read red share 0.35 where beside the strip lit plainly it reads 0.47), so
  it takes their share out and recolours it as a surface does (`luminelStandInBase`, `luminelStandInColour`, in
  `stand_in.glsl`, which both shaders import), the game's light without those blocks read at its block from the
  second grid (the first again while there is none), as the first light standing in among its lights is added, each
  such light shaded once for its own light and for what it replaces; a particle glowing by its own light keeps its
  own. What it does not do: particles of mods' own render types and shaders, and
  an item picked up. `luminel:particles off` leaves particles unlit, the control of the `particles` check.
- **The hand** (17 November 2026, every tree): the game draws the first-person hand and what it holds after the level,
  over a cleared depth, lit by the lightmap's colour for the light where the player stands, so in a red room the hand
  stayed moonlit. While our renderer draws a frame's lights, outside a shader pack, it draws a second lightmap, 16 by 16
  as the game's (`hand_light.glsl`, a triangle over a texture of its own): each texel the game's with the lights
  reaching the eye added, `min(lightmap + L, 1)`, L the lights round the camera added as the light shader adds them
  (`luminelTogether`), each by its falloff, facing and cone from every side and dimmed by its shadows at the eye, as a
  particle's, and by the player's body (`luminelHandShare`): seen from their back, 0.3 blocks behind the eye, a light
  before, beside or over them reaches the hand whole, and one behind them fades out to none within 45 degrees of
  straight behind, as the body would shadow it. Lights standing in for their blocks' game light do as on a particle
  (`particle_light.glsl`): each texel's share of those blocks' warm light, read from the second grid at the eye's block,
  is taken out as far as the lights deliver as much and the rest turned to their hue, the body's shadow dimming only
  what the lights deliver, so beside a light-blue run standing in the held item is blue, not lavender. The game then
  draws the hand by that lightmap in place of its own (`HandLight`): each loader's `HandDrawMixin` marks the hand's
  drawing in the game renderer (up to 26.1 from the hand's first call to the flush of the level's buffers that draws it,
  renderLevel's last but the 3D crosshair), and the lightmap the game asks for meanwhile is swapped (26.1 on in the same
  mixin, at `GameRenderer.lightmap`; before, each loader's `HandLightmapMixin` at the light texture), none required. No
  shader of the game's is replaced, so every render type the hand draws by takes it, a mod's own item renderer too, as
  far as it reads the lightmap: the arm, items, held blocks, a map; the glint, which reads none, is as it was, and the
  spyglass's and other overlays are the HUD's. The texels of block light 15 keep the game's light: the game draws what
  glows at full block light, and the lightmap is all but white there. Capped at white, the hand is never brighter than
  full daylight makes it. One colour for the whole hand, as the game's own light on it is, shaded by the game's own two
  fixed lights. Weighed and dropped: the lights added a vertex by its normal in the shaders the hand draws by, as
  particles take them, which would shade a held block's faces apart: on 1.21.1 that is a copy of each entity and item
  core shader the hand draws by (kept Veil-safe), swapped at every draw inside the hand's, from 1.21.11 the entity and
  item pipelines, and a mod's own render type would stay unlit; and one colour worked out on the CPU, which still needs
  the lightmap, built on the GPU from 1.21.2, to add it to. Cost: one pass of 256 pixels in a frame a light reaches
  round the camera, none in any other (docs/checks.md). The status's `hand` counts how often the game took that lightmap
  last frame (`lit N`), which the `hand` check requires; `luminel:hand off` leaves the hand in the game's light, its
  control.
- **Line lights** (16 November 2026, every tree, through the shared maths): a segment's strength falls from the
  nearest point of its stretch, as a point's does, so a segment of no length is a point, a strip's core is as bright
  however long the strip, and reach means what the API says; but how squarely a surface faces it is taken from the
  whole stretch (`luminelStretchLambert`): the cosine between the surface's normal and the bisector of the ways to the
  stretch's two ends, the part behind the surface cut off first, which is how the irradiance of a uniform diffuse line
  falls off as a surface turns from it (Picott's closed form). Taken from the nearest point alone, a wall square to a
  strip at the strip's end took its light at a graze: in an LED-strip mod's room with strips along the tops of two
  walls the end walls stayed as black as unlit (18.6 against 18.2) while the side walls rose from 30 to 139. A facing
  light shines on a surface turned its way from half a block off the surface, straight out from it over the stretch
  (`LUMINEL_FACING_LIFT`), so a strip lying on a floor lights the floor round it, but on a surface turned square to it
  from the stretch itself, and on one between from part of the way out (the lift times the cosine between the normal
  and the facing): lifted for every surface, a strip lying along a wall's foot lit the wall brightest half a block up,
  a glow floating off the wall, where cove light is brightest by its strip; and lifted along the light's facing, not
  the surface's normal, a strip flush in a corner, facing diagonally out of it, lit both surfaces beside it brightest
  a quarter of a block from the edge, a dim line along the edge between two bands (the redness of white concrete 0.1,
  0.3 and 0.9 blocks from the edge +70, +84, +31 on each surface, at a ceiling's edge, a wall's foot and a corner of
  two walls alike; now +83, +70, +30: `corner`). The lift goes only to a surface the light lies on or before, fading
  out within 1/32 of a block behind its plane (`LUMINEL_LIFT_BEHIND`): given to every surface turned its way, it lit
  the top of a strip's own housing, over the light, with its whole colour, so a housing dimming with its light jumped
  most of the way in one tick (an LED-strip mod's fade: 41, 80, 198, 254), and a carpet over a strip read +165
  (`housing`, now +0). A light with no facing never lit its own block's faces, which see it from behind. Reach and
  the fade behind a facing light are still measured from the strip, and the visibility volumes still march to its
  nearest point lifted half a block. Integrating the falloff
  along the stretch as well, so that a longer strip lights more, is the option not taken: at a strength a block, a
  segment of no length would light nothing, where the API says it lights as a point, and a short strip's core would
  dim with its length; at a strength spread over its length, a longer strip would light its surroundings less, not
  more. Seen on 1.21.11 NeoForge, the old shading and the new taken in turn in one session through a switch since
  removed, a channel's reading from 0 to 255 at midnight: a closed room 7 by 7 and 4 high with warm strips of reach 12
  along the tops of two walls (unlit, its walls read 3); a light-blue strip of reach 12 lying along a wall's foot and
  an orange one on the ceiling along its top, the wall read 0.1, 0.3, 0.5, 0.75, 1 and 2 blocks from each; a green
  strip 12 long of reach 8 on a wall, facing out, and the same lying on a floor; and an 80-block corridor lit by a
  magenta run of reach 12 along a wall's top in 20 pieces of 4:

  | scene | old | new |
  |---|---|---|
  | the room's end wall: low, middle, by a strip | 3, 4, 3 | 134, 152, 175 |
  | the room's side wall; its floor's middle, by the end wall | 116; 193, 181 | 117; 185, 170 |
  | green up the wall over the floor strip | 160, 190, 207, 191, 156, 81 | 205, 183, 156, 125, 104, 64 |
  | red down the wall under the ceiling strip | 200, 236, 255, 238, 193, 94 | 254, 230, 192, 154, 127, 74 |
  | the wall strip's core; a block over it; a block past it | 242; 144; 143 | 242; 144; 101 |
  | the floor strip's core; 1, 2, 4 blocks beside; a block past it | 237; 158, 106, 72; 150 | 237; 158, 106, 72; 111 |
  | the corridor's end wall, which the run ends at: high, middle, low | 181, 142, 97 | 220, 186, 140 |

  The floor under the room's strips is a little dimmer by the end walls, and a strip's glow past its ends shorter,
  as a line's light falls off there; the beads the corridor run's joints left along its wall are all but gone. The
  `segment` play test reads 95 under the segment's ends where it read 124 (126 at its middle both ways); `end` (+0
  before, +109) and `cove` (+67 at 0.15 blocks against +79 at 0.6 before, +82 against +53) check both faults. The pass,
  the two taken in turn six rounds each with four or five other clients running: the strip room 1.08 ms both ways, 64
  segments of reach 8 seen from 48 blocks up 1.33 and 1.34 ms, the same from 6 blocks up 9.6 and 9.7 ms, within the
  noise between rounds.
- **Spot lights** (15 November 2026, every tree): a spot is drawn as a facing point light whose share fades by the angle
  between its aim and the way from it to the surface, `smoothstep` in the cosine from the outer cone to the inner
  (`luminelConeShare` in `lighting.glsl`, shared with the shader-pack include since the contract's version 2), its
  shadows a facing point's. The cosines of a light's two cones go in the w of its second end and of its
  facing in the lights' block, spare until then, -1 for every other light, so the shared maths reads every light as
  before and the block keeps its 16 KB. A pixel outside every cone of its quad is let go before its normal is rebuilt,
  and a spot's quad is held by its cone where that is smaller than its reach (`LightVolume.measureCone`): the smallest
  sphere round the part of its reach within a cone narrower than 60 degrees has its middle on the aim at reach / (2 cos
  outer), its radius the same, so a cone of 20 degrees takes about a third of its reach's rectangle; a wider cone keeps
  its reach. Seen on 1.21.11, 26.3 and 1.21.1 NeoForge: the `spot` play test reads +95 under a red spot three blocks
  over the pad and 0 beside it on every tree, where a point light tints the same place +25, and 0 under it aimed
  sideways; with the trees' calls leaving the cone out, beside +23 and sideways +79 to +80. A flashlight-like cone
  lights a round disc on a stone wall at night, a searchlight an ellipse on the grass round a pillar that casts its
  shadow, and a spot behind a wall lights nothing past it, where shadows off let its pool through, alike on the three
  trees. Its cost is not timed cleanly yet: the one session (1.21.11 NeoForge, by the pass's timer, three rounds taken
  in turn) ran beside four other agents' clients at a load average of about 500, so it says only how the kinds compare:
  a light of reach 16 four blocks over a flat world, seen from twelve up, read 0.59 to 0.89 ms as a point, 0.50 to 0.88
  as a spot in a cone of 60 to 80 degrees, whose quad is the point's, and 0.19 to 0.24 as a spot in a cone of 20 to 30
  degrees, its quad held by its cone; 64 points of reach 8 seen from 48 blocks up 0.65 to 1.38 ms, 64 spots in cones of
  30 to 45 degrees 0.24 to 0.64. The cone's maths is lost in the noise; the pixels its quad covers are what a spot
  costs.
- **Normals**: rebuilt from depth, checked on 15 November against Veil 4.5.2's own normal buffer in the same frame
  (1.21.1 NeoForge, nine views): they agree on block faces (99% within 2.1 degrees) and entity bodies, and differ only
  on the one-pixel line of a crease (since 30 November given the face the pixel lies on), on entities' outlines (2 to
  4% of their pixels by more than 45 degrees) and on plants a few pixels wide in the distance (22 to 33%), whose normal
  depth cannot know.
  Veil's entities look more natural not for its normals (shading ours with them changes nothing measurable) but for
  light times the surface's own colour and a wrap that still lights faces turned away at 29%: with both, our light on
  entities follows Veil's at a correlation of 0.94, against 0.77 as it is. The surface's own colour is taken since 16
  November without a buffer of the game's, from the scene with the game's light at each pixel taken out (Shading,
  above; stand-ins from the scene alone had done worse, 0.74); the wrap is not, as it would light walls turned away
  from a light. Our N·L is already the stronger, 3.6 times Veil's light on entities.
  Since 20 November a rebuilt normal within the depth's noise of a world axis takes that axis (`luminelFaceNormal`):
  a 24-bit depth at 3840 by 2054, as NVIDIA's, tilts a wall's rebuilt normal by up to 0.9 degrees from 10 blocks, 1.8
  from 20 and 5.6 from 40 (99th percentiles, read on a Mac with its depth rounded as coarsely), and a light grazing
  the wall, as a strip lying on it does a few blocks out, then goes behind the tilted surface and back pixel by pixel,
  a binary hatching. The axis is taken wholly within 3 degrees and not past 10, smoothly between, those bounds growing
  farther off to 1.5 and 5 times the most one step of the depth tilts a normal there (2^-24 over twice the near
  plane, times the distance over a pixel's angle; the measured 99.9th percentile was 1.06 times it at 20 blocks), so a
  wall at 40 blocks is taken wholly, though never past 15 and 25 degrees, so a free surface far off keeps its own.
  Within the surface grid's 48 blocks only a pixel in a block with colours may be
  taken so (`luminelMayBeBlockFace`, its byte found a 16th along the view ray, which needs no normal, so the read
  waits on nothing: 0.1 ms in the strip room standing in, as the angle alone): an entity in the air, as a ship's block
  drawn where the world holds air, keeps its normal. A
  cube turned 6 degrees with a strip lying on it, snapped by the angle alone, moved 32% of its pixels, the strip
  behind the flattened face on one side. Marking blocks made wholly along the axes in the palette, read before the
  normal, cost the strip room 0.4 to 0.5 ms; reading the block's byte a 32nd behind the rebuilt normal cost 0.2 to
  0.3; the angle's bound keeps a lectern's 22.5-degree board off without either. A surface truly tilted 3 to 10
  degrees in a block, or anything so tilted past 48 blocks, is shaded as flat.
  Since 30 November each step to a neighbour goes to the side whose next two depths run straight on to the pixel's own
  within the bound a plane's depths keep (`luminelPlaneStep`), as a plane's depth runs straight across the screen; where
  both sides or neither do, the shorter step as before, so a step changes only where its neighbour is shown on the
  pixel's plane. The bound is 6 steps of a 24-bit depth and a 128th of the depth's slope a pixel, the smaller step
  either side across and up summed: 2 for the reads, rounded on a grid of 2 steps as this Mac's depth is (exactly
  rounded reads miss by 1 at most); 4 for the depth at the corners of the quads the three pixels lie in, each worked out
  in single precision up to a step out, four times over across three quads; and for corners snapped to the GPU's
  subpixel steps, 2^-bits of a pixel, which put a quad's plane up to half a step's share of the slope off, again four
  times over: 4/2^(bits+1) of the slope, a 128th for the 8 bits nearly every GPU has. The bits are read once from OpenGL
  (`GL_SUBPIXEL_BITS`, render.DeviceFacts) and handed to the shader in the frame's block. Where a device cannot be
  asked, as Vulkan's from 26.2, or its driver says only OpenGL's least, 4, 8 are assumed: the game's OpenGL 3.2 runs on
  Direct3D 10 hardware, held to 8 bits, so a driver saying 4 quotes the floor and says no more than one that cannot be
  asked, and either error of the bound only hands crease pixels back to the shorter step. This Mac's OpenGL says 4, and
  its planes miss no more than corners snapped to a 256th of a pixel would; taken at 4, the slope's share would be an
  eighth, leaving 1.5 to 3.6% of the painted crease pixels to the shorter step on 1.21.11 against 0.7 to 2.3%. `/luminel
  status` says the bits taken, the driver's own where they were not, and the depth's format on a line of its own (`GPU:
  subpixel bits 8, assumed (driver says 4); depth 32 bits, float`). Painted on a floor at eye height out to the horizon
  and a wall seen 75 degrees off its face, at 1708 by 960 and 3400 by 1964, on 1.21.11 and on 26.3's reversed depth, a
  plane's misses came in rows along the blocks' edges and grew with the slope (256 to 1,100 steps a pixel there, near
  the same at any distance for a floor seen from one height) to 10 steps at most; none passed the bound, the closest 0.7
  steps under it, where 0.1 to 9% of a plane's pixels passed a flat 2. The depth runs on unbroken across a crease, so
  the shorter step often crossed it and the pixel took a blend of both faces, taken for no axis: a line a pixel wide
  along every crease, brighter where a strip lights the seam along its bisector, darker in the strip room. Painted at
  1708 by 960, 0.21 to 0.38% of the frame in five lit scenes were such pixels, 0.006% at most since: the bound leaves a
  crease pixel to the shorter step where the other face's plane passes within it, 0.7 to 2.4% of crease pixels in the
  lit rooms and steps on 1.21.11 (a flat 2 left 1.3 to 2.1%, more of them where their own side missed past it) and 3 to
  5% in the rooms on 26.3 (0.8 to 2.3%). A floor at a graze draws the same bytes, a light's own block's faces are as
  before, half against full stays within its bar, and the pass costs 0 to 0.08 ms more at the dev window and 0 to 0.19
  at 3400 by 1964 (docs/checks.md, 29 and 30 November; `seam` holds the far seam across a room).
  Since 1 December a pixel on a crease of block faces takes both its steps from one face. Where the depths on each side
  of a pixel run straight on to its own but not on through it, it lies on both faces (`luminelOnCrease`), and each row
  took its shorter step apart from the other: beside a consumer's LED strip one step lay on the floor and the other on
  the strip's side, a normal of neither, turned up and towards the camera. Its step back left the strip's block, and
  the game's light read for a face turned that way, darkened by the floor's corners and the face's shade, was dimmer
  than the picture, so the pixel was taken for glowing: kept unrecoloured, the strip's light added, a speck whiter than
  the floor and the strip. Now, on what may be a block's face, of the ways to take a crease's steps from either side,
  those taken wholly for a world axis are faces, and the pixel takes the one whose sides' depths run straightest on to
  its own (`creaseNormal`); every other pixel is as before. It costs the pass 1 to 3% on this Mac, though few pixels
  take it; taking each row's straighter side alone was cheaper but left a fifth of the specks. A pixel where three
  faces meet, as a floor in a narrow gap between thin blocks, where no side runs two pixels straight, can still take a
  blend (docs/checks.md, 1 December; `stand-in-edge`).
- **Cost**: screen-space light volumes, on every tree. The CPU works out the part of the screen each light reaches as
  a rectangle of view-space slopes (`render.LightVolume`: the tangent planes through the eye of the sphere round each
  end of its stretch, a quarter block wider for the view bobbing), set up at the farthest depth the light reaches; the
  vertex shader projects its corners through the game's own projection buffer (on 1.21.1 the game's projection,
  `RenderSystem`'s, as the shader's `ProjMat`), so the bobbing, the hurt tilt and the screen effects move the quad with
  the light. The CPU never holds the projection the depth was drawn with (no loader hands it over, and on 1.21.11 it
  lives only in the game's buffer), which is why the rectangle is worked out without it. A
  light reaching round the camera, or near the plane through the eye, covers the whole screen; one wholly behind the
  camera is not drawn. Every light is drawn with one quad (`render.TiledLights`, since 16 November; before, lights
  crowding the same part of the screen shared a quad, at most 16 a quad, and the quads overlapped): over the whole
  screen when a light reaches round the camera, else over the rectangle holding every light's. A pixel of it tries the
  lights round the camera, the first in the lights' block, and those its tile lists: the view is cut into 32 by 18
  tiles, rectangles of view slopes laid over the lights' rectangles, each listing the lights whose rectangle meets it
  in a texture (RGBA8, 256 texels a row, a texel a tile and then a texel an entry, written each frame: a few KB for a
  few hundred lights). The pixel finds its tile from its own view-space position, so the tiles need no projection
  either. It is let go if none of those lights reaches it (an exact reach test, tighter than a view-depth range for one
  more multiply) before it rebuilds the normal, so its position and normal, the dear part, are rebuilt once however
  many lights crowd it. The quad is drawn through the game's sequential index buffer from 1.21.11 to 26.1, without one
  on 1.21.1 and from 26.2, and blended into the main target; its two vec4s have a block of their own.
  The CPU leaves out lights beyond the view distance and their reach, ranks the lights within the frustum the
  game culled the level by before those outside it (out of sight they keep their places while the cap has room, so
  turning to face one never shows it fading in), then by priority and contribution, caps at 256 (a 16 KB uniform block,
  which every target guarantees) and fades. Budgets at 1080p, by the GPU timer: 16 lights within 0.3 ms, 64 within 1 ms,
  256 within 3 ms. Measured (15 November, M1 Max, macOS OpenGL, the dev client's window about 1708 pixels wide, by the
  pass's timer, which times a frame every quarter of a second on a settled GPU (`render.GlPassTimer`), its average over
  the frames timed; the GPU is settled only on macOS's OpenGL and only while the times are read, as a player must
  never pay for the measurement (`render.PassTiming`, 18 November); `/luminel grid` lights of reach 8 four blocks
  apart at eye height on a superflat world, seen from 48
  blocks straight above, every light on screen and none round the camera; "round the camera": `grid 32 1`, 32 lights a
  block apart round the eye, looking 45 degrees down). macOS runs the GPU only as fast as its load asks, so the same
  pass takes up to three times as long at the game's usual vsync and 120 frames a second (about 105 here) as with the
  frame rate unlimited (vsync off, about 1,000 frames a second); both are given, with the frame time over the same view
  held to `none` (Blockpilot's `perf 10s`, twice each, frame rate unlimited, where the CPU sets the pace, so it shows
  less than the pass costs the GPU). The loop is b2eda33's renderer with today's timer, on 1.21.1 that tree's renderer
  just before its volumes, with the same timer; in ms:

  | lights | 1 | 16 | 64 | 256 | 32 round the camera |
  |---|---|---|---|---|---|
  | 1.21.11 NeoForge, one loop over every light, unlimited | 0.24 | 0.49 | 1.38 | 4.84 | 1.10 |
  | 1.21.11 NeoForge, light volumes, unlimited | 0.07 | 0.17 | 0.34 | 0.99 | 1.20 |
  | 1.21.11 NeoForge, one loop over every light, vsync | 0.59 | 1.44 | 3.91 | 5.78 | 3.40 |
  | 1.21.11 NeoForge, light volumes, vsync | 0.10 | 0.31 | 0.96 | 3.00 | 3.46 |
  | 1.21.11 NeoForge, loop, frame time over none | +0.10 | +0.10 | +0.79 | +4.23 | +0.52 |
  | 1.21.11 NeoForge, volumes, frame time over none | +0.04 | +0.11 | +0.13 | +0.33 | +0.59 |
  | 26.1.2 Fabric, volumes, by the timer before 22687c3 | too short to time | 0.18 | 0.63 | 2.14 | 2.93 |
  | 26.3 NeoForge on Vulkan, one loop over every light | 0.39 | 0.95 | 2.77 | 8.76 | 2.41 |
  | 26.3 NeoForge on Vulkan, volumes | 0.10 | 0.23 | 0.65 | 1.64 | 2.36 |
  | 1.21.1 NeoForge, one loop over every light, unlimited | 0.30 | 0.56 | 1.58 | 5.60 | 1.19 |
  | 1.21.1 NeoForge, light volumes, unlimited | 0.08 | 0.22 | 0.40 | 0.91 | 1.20 |
  | 1.21.1 NeoForge, one loop over every light, vsync | 0.68 | 1.54 | 2.27 | 5.58 | 2.49 |
  | 1.21.1 NeoForge, light volumes, vsync | 0.09 | 0.32 | 0.87 | 1.89 | 2.47 |
  | 1.21.1 NeoForge, loop, frame time over none | +0.11 | +0.07 | +0.94 | +4.75 | +0.52 |
  | 1.21.1 NeoForge, volumes, frame time over none | +0.02 | +0.10 | +0.10 | +0.15 | +0.55 |

  The 1.21.11 rows first given here (the loop 0.44, 1.20, 3.51, 9.58 and 2.89; the volumes too short to time, 0.17 to
  0.19, 0.63 to 0.71, 1.81 to 2.07 and 2.68 to 2.73) were wrong, and 26.1.2 Fabric's, by the same timer, is wrong the
  same way (not measured again): a timer query begun while the GPU still ran the frame's earlier passes read short on
  macOS's OpenGL, by about a tenth of a millisecond and more under load, so taken as they were with vsync on, the
  volumes read 0.13 to 1.1 ms under their cost. 26.3's rows are timed by the device's timestamps on Vulkan through
  MoltenVK, as macOS's OpenGL gives none on 26.x, at the game's 30 frames a second idle limit, the grid seen from 50
  blocks up. Scaled by pixels to 1080p (1.27 times as many) the volumes come to about 0.21, 0.43 and 1.3 ms for 16, 64
  and 256 on 1.21.11 with the GPU at speed, within the budgets, but about 0.39, 1.2 and 3.8 ms at vsync, where the GPU
  runs slower, past all three. Measured at a real 1920 by 1080 window on 15 November (docs/checks.md), the frame rate
  unlimited, they read 0.25 to 0.48, 1.0 to 1.25 and 2.9 to 4.1 ms, past all three budgets on average (16 lights
  narrowly, at 0.34 ms): the figures scaled at speed were too low. Lights round the camera still cost what the loop
  did, or a little more, as every pixel is lit by all of them. The pictures match the loop's, on 26.3 and 1.21.1 too:
  one light alone to the bit (within 1 of 255 on 1.21.1), overlapping lights in separate quads within 2 of 255 where
  each quad's light is rounded to the target's 8 bits before the next is added.

  Where the pass's time goes, and the one quad with its tiles (16 November; 1.21.11 NeoForge, a real 1920 by 1080
  frame, shadows off unless said, by the pass's timer). Three to ten other sessions' clients shared the GPU all night,
  which more than doubled some readings from one hour to the next, so nothing here compares two sessions: a scratch
  build, not committed, switched the light shader between variants from a file while the client ran, the timer
  forgotten at each switch, and each view was read under every variant in turn, three or four rounds, the median
  given. The views: the grids of reach-8 lights seen from 48 blocks up, 32 lights round the camera, and the strip room
  (16 segments of reach 8 along a closed room's walls, the camera inside). The shader cut short after each stage, each
  row less the one before, in ms:

  | stage | strip room | 32 round the camera | 64 from above | 256 from above |
  |---|---|---|---|---|
  | the quads drawn and blended, nothing read | 0.12 | 0.09 | 0.04 | 0.15 |
  | the pixel's depth and position | 0.47 | 0.20 | 0.22 | 0.67 |
  | the reach tests up to the first light in reach | 0.11 | 0.09 | 0.21 | 0.62 |
  | the normal, from four neighbours | 0.50 | 0.21 | 0.23 | 0.74 |
  | the scene's copy read and the surface term | 0.22 | 0.17 | 0.09 | 0.31 |
  | each light's falloff, facing and N·L | 1.64 | 3.52 | 0.25 | 0.69 |
  | each light grown and screened | 0.20 | 0.49 | 0.08 | 0.02 |
  | each light's entry in the shadows' block, read though shadows are off | 0.62 | 1.00 | 0.14 | 0.42 |
  | the whole pass | 3.88 | 5.76 | 1.24 | 3.61 |

  With shadows on the entries and volumes cost 0.9 ms in the strip room and with 32 lights round the camera, against the
  same shader reading neither. The scene's copy, which the timer does not see, cost 0.05 ms (0.03 to 0.16) by the clock
  round it between two `glFinish`, less the same round a copy of one pixel. So seen from above, where few lights reach a
  pixel, seven tenths of the pass was what a pixel does once for each quad over it (position, reach tests, normal,
  surface term), several quads overlapping; with lights all round, where every light reaches every pixel, it is the
  lights' own maths, which no culling spares.

  What was tried, each against the pass as it was in the same rounds: growing each light by a factor worked out once
  a pixel, nothing (3.79 against 3.71, 5.96 against 5.76); positions from one ray a pixel instead of a matrix a
  neighbour, nothing (within 0.1 ms); the lights' reciprocals packed by the CPU, 0 to 5%, and the spot lights' cosines
  have those floats now; reading no light's entry in the shadows' block in a frame without shadows, 12 to 15% less in
  the room and round the camera (3.25 against 3.79, 5.08 against 5.96), kept; asking whether shadows can show before a
  light's entry is read, with shadows on, no steady gain (the room 4.6 against 3.6, 256 from above 2.4 against 2.9),
  dropped. Each light's maths swapped for a few multiplies, its four vec4s still read, took 32 lights round the camera
  from 4.4 to 2.6 ms: the uniform block's reads are not what costs. The one quad with its tiles, against the quads:

  | | 16 from above | 64 from above | 256 from above | strip room | 32 round the camera |
  |---|---|---|---|---|---|
  | quads, shadows off | 0.36 | 1.11 | 3.57 | 1.26 | 5.33 |
  | one quad and tiles, shadows off | 0.25 | 0.67 | 2.36 | 1.24 | 4.43 |
  | quads, shadows on | | | 1.61 | 1.32 | 5.69 |
  | one quad and tiles, shadows on | | | 1.18 | 1.44 | 5.64 |

  (The room's readings fell to a third within the hour as other sessions' clients closed, in both variants alike. A
  first cut of the tiles, which looked every light up through one loop, read 256 from above with shadows on 2.62 against
  3.63, the room 4.18 against 3.68 and the lights round the camera 6.80 against 5.74; the two loops that landed, the
  lights round the camera apart from the tile's, took that loss back.) So the tiles take 30 to 40% off the views from
  above, where the budgets are measured; in the room and with lights round the camera they spare only the shadows'
  entries when shadows are off, and with shadows on leave both as they were. Not built: per-tile depth bounds from a
  min/max pass over the depth, as the lights of these views hang at their surfaces' depth and an exact reach test is all
  a light out of reach costs a pixel; and lighting at half resolution, which cannot keep the picture: the default
  shaping multiplies each light by the surface term and the headroom, which follow the block textures pixel by pixel,
  before it screens the lights into one another, so a half-resolution buffer of the lights is exact for one light only:
  two lights of 0.6 and 0.1 on a surface whose term is 1.5, estimated from their sum and their screened sum, come out 4
  of 255 off. From the stages above it would spare about half of the strip room's pass at most, before what placing the
  samples costs, the position and normal still being rebuilt for every pixel.

  The picture, on 1.21.11 NeoForge at 1920 by 1080, main's renderer against the tiles' in two sessions, each shot
  twice to tell what moves by itself (clouds, and the player's own model until it stood out of view): the strip room
  with shadows on and off, a wall with a strip and a lamp at it, a cow, a villager and an armour stand between a blue,
  a red and a green light, a pillar's shadow and 32 lights round the camera within 1 of 255 on every pixel; 64 lights
  from 48 blocks up and 256 from 20 within 2, as overlapping lights in separate quads were each rounded to 8 bits
  before the next was added and are now added in the shader. No seam shows along a tile's edge. Each light now takes
  the game's light where it hangs itself, not its quad's first light's, which these scenes, lit alike throughout, do
  not show.

  After, in one session of the build that landed (16 November, six or seven other clients running, the load 12 to
  23), four rounds each, shadows on and off: 16 lights from above 0.24 and 0.28 ms (budget 0.3, met), 64 lights 0.41
  and 0.81 ms (budget 1, met), 256 lights 3.06 and 2.64 ms (budget 3: at it, 2.8 to 3.1 with shadows on, not met in
  three rounds of four), the strip room 3.36 and 2.88 ms, 32 lights round the camera 6.2 and 4.85 ms. Main's renderer
  an hour before, shadows on, under a heavier load: 0.37, 1.13, 2.51, 4.32 and 5.68 ms.

  Then each light came to be multiplied by the surface's own colour pixel by pixel (above), which the tiles were
  rebased onto: the grid of the game's light is read once a pixel, and each light takes its own light from that by
  where it hangs (`luminelGameLightUnder`), where a quad's lights took its first light's. Main's renderer and the
  tiles' were then timed in turn, a client session each, twice, three rounds a view; one to seven other clients ran,
  the load 7 to 220, so not clean either. Shadows off, main's two sessions then the tiles' two, in ms: 16 lights from
  above 0.53 and 0.54 against 0.45 and 0.42; 64 lights 1.45 and 1.45 against 1.05 and 0.91; 256 lights 4.79 and 4.58
  against 3.36 and 3.77; the strip room 5.54 and 5.51 against 5.07 and 4.54; 32 lights round the camera 9.14 and 9.05
  against 8.48 and 7.87. So the tiles take 18, 32 and 24% off the views from above and a tenth off the two with lights
  all round, which is the shadows' entries left unread. With shadows on the sessions scatter more than the two
  renderers differ (64 lights read 0.45 and 1.38 under main's, 1.02 and 0.40 under the tiles'; the room 5.48 and 5.57
  against 5.72 and 5.13; round the camera 9.22 and 8.74 against 9.31 and 9.56), and nothing is claimed of them. The
  budgets, by the tiles' two sessions with shadows on and off: 16 lights 0.27 to 0.45 ms, not met (0.3); 64 lights 0.40
  to 1.05 ms, at its edge (1); 256 lights 2.2 to 4.0 ms, not met (3). The per-pixel surface colour took what the tiles
  gave, and the strip room and the lights round the camera, 5 and 8 to 9.5 ms, are where the pass is dearest still:
  every light reaches every pixel there, and what is left to spare is in each light's own maths. 26.3 and 1.21.1 draw
  the same way and pass the play tests; their passes were not timed again.

  Each light's own maths (16 November, the second round; 1.21.11 NeoForge, a real 1920 by 1080 frame, a scratch build
  switching the light shader between variants from a file as before, each view read under every variant in turn, three
  to six rounds, the median given; one or two other clients ran throughout and the load ran from 3 to 96, so one
  hour's readings stand at half or twice another's and only variants read in the same rounds compare). By then each
  light also shaded a stretch from both its ends, took on the surface's colour and grew near its source. With every
  light's maths cut out but its vec4s still read, the strip room took 1.4 to 1.6 ms of 4.8 to 5.7 and 32 lights round
  the camera 1.9 to 2.6 of 8.6 to 8.8: seven tenths of both passes was the lights' maths, and of 256 lights seen from
  above 2.7 ms of 3.8. No one step holds it. Cut short stage by stage, roughly and across two sessions, in the room
  and round the camera: a light's nearest point, falloff and facing with a plain cosine 0.9 and 1.8 ms; the stretch's
  cosine from both ends with its lift, and the cone's share, 1.6 and 2.2 more; the surface term, the growing and the
  screening 1.0 and 1.5; the near-source gain 0.2 and 0.8. Two more inverse square roots, two more divisions or an
  `exp` a light, added to the short loop, each read within half a millisecond either way, so no single costly call was
  there to swap for a cheaper one: the loop costs by how much it does. What was tried, each pair read in the same
  rounds, the room and then round the camera: a light the pixel takes nothing from let go before its shadow, surface
  and screening, with the nearest point found once a light, where the near-source gain found it again, and the gain's
  brightest channel and cap worked out once a surface (4.88 against 5.17 ms and 7.77 against 8.77); on top of those
  the stretch's cosine from the two ways' heights, lengths squared and dot product, two square roots where it
  normalised three vectors, and the falloff over one denominator (4.69 against 5.40 and 7.28 against 8.09); the same
  without letting such a light go (5.25 against 4.69 and 7.72 against 7.28, so that counts). Those landed together.
  Not kept, as nothing held past the scatter: the cone's share asked only of a light with a cone (the room 3.95
  against 4.46, but 4.66 against 4.73 with shadows on, and round the camera 5.47 against 5.33); the surface term
  worked out before the loop rather than at the first light (4.78 against 4.46 and 5.33 against 5.33); and no
  near-source gain read beyond three and a half blocks (5.10 against 4.88 and 7.70 against 7.85). Not tried: the
  lights' reciprocals and segment directions packed by the CPU, which need a fifth vec4 a light, a new layout for
  shader packs too, and gave 0 to 5% in the first round.

  What landed against the shader before it, in one session, alternating, six rounds with shadows off and five with
  them on, one other client running, the load 3 to 5, in ms:

  | | strip room | 32 round the camera | 256 from above | 64 from above | 16 from above |
  |---|---|---|---|---|---|
  | before, shadows off | 1.89 | 8.10 | 3.17 | 0.72 | 0.21 |
  | after, shadows off | 1.59 | 7.29 | 2.92 | 0.63 | 0.20 |
  | before, shadows on | 5.22 | 5.90 | 2.76 | 0.77 | 0.38 |
  | after, shadows on | 4.34 | 5.14 | 2.32 | 0.67 | 0.34 |

  So 5 to 17% off every view, the room 16 and 17%. (The room with shadows off read 4.4 to 5.7 ms an hour before, under
  a heavier load, and round the camera read more with shadows off than on: the sessions' hours differ, the pairs do
  not.) The budgets by that session: 16 lights 0.20 and 0.34 ms (0.3: met with shadows off, not with them on); 64
  lights 0.63 and 0.67 ms (1: met); 256 lights 2.92 and 2.32 ms (3: met, narrowly with shadows off). The strip room and
  the lights round the camera, 1.6 to 4.3 and 5.1 to 7.3 ms, stay the dearest. The picture, each scene shot under both
  shaders in turn in one session at 1920 by 1080: the strip room with shadows on and off, a strip and a lamp at a
  wall, a cow, a villager and an armour stand between three lights, two spot lights, two strips lying on grey
  concrete, 64 lights from above, 256 from 20 blocks up and 32 round the camera all within 1 of 255, a few dozen
  pixels of two million differing at all. A strip standing in for light blocks, the sky over 100 lights seen from low
  and one quarter of a pillar's shot differed by as much between two shots under the same shader as between the two
  shaders (3, 10 and 102 of 255: the game's block light flickers and the sky moves), so they show nothing either way.
  26.3 and 1.21.1 take the same maths from the shared include and pass the play tests, 1.21.1 beside Sable with
  Veil reading its shaders; their passes were not timed.

  An hour on, the same way, six rounds, the GPU busier (one other client, the load 3 to 6): a light's shading left as
  soon as the pixel lies out of its reach, alone and with a point light's cosine worked out apart from a stretch's,
  read no steady gain against the shader that landed (the room 5.13 and 5.47 against 5.21 ms with shadows off, 32
  lights round the camera 7.71 and 6.66 against 7.04, 256 from above with shadows on 3.68 and 3.40 against 3.87), so
  neither landed. With shadows on, a shader reading no light's shadow entry or volume at all took the room from 6.24
  to 5.15 ms and the lights round the camera from 8.32 to 7.30, which is all the shadows hold there; the volumes read
  with `textureLod`, and their slices found without dividing integers, read as before (6.27 and 6.14 in the room).
  That session read the landed shader's room at 5.2 and 6.2 ms and 256 lights from above at 1.2 and 3.9, where the
  hour before read 1.59 and 4.34, and 2.92 and 2.32: the budgets above are one session's, and another's readings
  stand at up to three times them or under half.
- **Occlusion** (15 November 2026; drawn on the 1.21.11 tree, so on 1.21.11, 26.1.2 and 26.2, on 26.3 and on 1.21.1,
  under Veil's lights too, so on every node): solid blocks stop light, for every group unless it says otherwise (section
  3). The client keeps a grid of the blocks round the camera that stop light, a full opaque cube each (`canOcclude` and
  `isSolidRender`, as Veil counts them, or since 17 November one the game's own light cannot pass, as tinted glass;
  glass and leaves let light through, stained glass tinting it, and slabs, stairs, snow, doors and trapdoors stop it
  by their shapes, both below), one bit a block in 8 by 8 by
  8 sections round the camera's, 128 blocks a side and 256 KB (`render.OcclusionGrid`). As the camera moves into another
  section only the 64 sections coming in are read (the slots reused round like a torus); sections are read nearest first
  within half a millisecond a frame, block by block where the palette holds both kinds (a section's own `getAll` hands
  each different state over once, not each block, so it cannot be used); a block's change flips its bit (a mixin at the
  head of `ClientLevel.setBlocksDirty`, which every client block change reaches on every version and no loader's event
  hands over), chunks arriving are read again and leaving cleared (NeoForge's `ChunkEvent`, Fabric's
  `ClientChunkEvents`), one section a frame is read again in turn as a safety net, and each slot notes when it last
  changed. The grid exists only while lights with shadows are drawn, and half a minute after, so a strip turned away
  from and back to finds it read.

  From the grid the CPU works out each light's visibility volume (`render.VisibilityVolume`): for every block within
  its reach of its stretch (17 by 17 by 17 for a point of reach 8), the share of the light seen from the block's
  middle, by a ray walked block by block (Amanatides and Woo) to the light's nearest point, lifted half a block before a
  facing light (`LUMINEL_FACING_LIFT`, the most the shader lifts it): none at the first block that stops light, all at
  the first of the light's own
  blocks; a segment hidden there tries two more points, as far along it either way as the block is from it, for a soft
  edge behind posts. A light's own block never hides it: one set deep in a solid block, as in a lamp, shines from that
  block; one within a quarter block of a solid block's face from the block beyond that face, so the end of a strip run
  into a room's corner does not light the next room. Blocks that stop light and blocks beyond the reach get no ray.
  Each volume comes with its clear box, the largest box round the light whose blocks all see the whole of it or lie
  beyond its reach (for a strip in a closed room, the room). Volumes are kept by light (`render.VisibilityVolumes`, by
  the `DrawnLight` object, which stays the same while a light is placed) and worked out again only when the light
  moves an eighth of a block, changes its reach or facing, or a block in its box changes (a section its box touches
  having changed, the box's blocks are read again and compared with those the volume was worked out from, so a section
  read again as the camera comes back, or changed outside the box, costs no volume), within a millisecond a frame, that
  look included, lights without a volume first, then the nearest; a volume too large for one frame is worked on over
  several, as the walk can stop at any block. Since 25 November the workers do it, off the render thread (below). A
  light no longer drawn keeps its volume for half a minute, the 256 last drawn at most, so one trading places at the
  backend's cap, or seen again, shows the volume it had. A light with shadows is not drawn until its first volume is
  ready, so it never shines through a wall meanwhile; one beyond 48 blocks needs none. The volumes go into one RGBA8
  texture
  (`render.VisibilityAtlas`: rectangles on shelves, 1024 by 1024 at first, growing to 4096 by 4096; the trees' GPU APIs
  make no 3D textures; a volume finding no room, even once packed again, leaves its light without shadows and is tried
  again each frame), a volume's slices along z side by side, each texel holding a block and the one above it, each
  as its share where it lets light through and whether it does. The shader reads a light's volume half a block off the
  lit surface, in the middle of the air before a block's face, with one linear-filtered read for the eight blocks round
  that place, the share over those that let light through, so a wall beside a lit floor does not darken it and the dark
  side of a wall takes nothing from the wall; a place inside the light's clear box reads nothing. Each light's entry
  (`LuminelShadow`, 48 bytes in a 12 KB uniform block of its own beside the lights') holds the clear box as places from
  the camera's block, a light without shadows having one holding every place, then the volume's place, size and
  rectangle. Shadows' edges come out soft over about a block, like the game's smooth light; they fade out from 40 to 48
  blocks from the camera, the grid's reach, beyond which light passes walls, as Veil's does past its own grid.

  Seen in game on 1.21.11 NeoForge, the same scenes under the march (below), the volumes and shadows off, and unlit: a
  light behind a wall leaves the room in front of it as dark as unlit, to the bit; the room beside a strip room
  through a doorway as the march leaves it, to the bit by the shared wall and within 1 of 255 in the doorway; strips
  on a wall and on a floor, a light inside a lamp block and entities by a wall exactly as with shadows off and under the
  march. A pillar one block across, a light 2.5 blocks over the floor beside it: from about 2.5 blocks behind it the
  shadow is as wide and as dark as the march's; nearer, where the march's wedge is only one to one and a half blocks
  wide, the filter's block either side lets light back in at its edges (beside the pillar the floor reads 81 of red at
  the wedge's edge where the march leaves 53 and shadows off 90, 54 on its middle), so a small block's shadow is
  narrower near it and soft-edged, as the game's smooth light is. 1.21.1 draws the same volumes in plain OpenGL (a GL
  texture of its own, RGBA8 with linear filtering, written with `glTexSubImage2D`; the entries in a fourth uniform
  buffer; the frame's block carrying the view's inverse and the camera's place in its block), and the same scenes shot
  on 1.21.1 NeoForge, shadows off, volumes and unlit, read as 1.21.11's: the leak room unlit to the bit, the
  neighbouring room unlit by the shared wall and 18,20,19 in the doorway against unlit 17,18,18, as on 1.21.11, the
  strips, the lamp and entities as with shadows off, and the pillar's shadow adding within 1 of 255 of what it adds on
  1.21.11 at every spot read (its core +3,+2,+2 over unlit, its edge +16,+12,+7, 1.21.11 +3,+2,+1 and +15,+12,+7);
  1.21.1 Fabric to the bit as NeoForge. Tried and dropped on the way, each in the same scenes: spreading the share
  outward from the light, each block taking it from its neighbours a step nearer the light weighed by the light's
  direction (the first design, a cost per block where the walk costs one per block per step) cost as much at a reach of
  8 (0.23 ms against the walk's 0.12 in Java) but blurred a pillar's shadow to a point within a few blocks and spilt
  light beside it, and interpolating a layer back along the ray left it narrower still; taking the nearest block a step
  back alone let the rays drift past the pillar; walking only a few blocks and then taking the share of the block
  reached left specks of light inside shadows. Sharpening the filter made the steps between blocks show. Marching per
  pixel only where a light's eight blocks disagree matched the march to the bit for about what the volumes then cost in
  the strip room, but kept the grid and the march on the GPU, and with 32 lights round the camera cost twice what they
  did: the way to exact edges, which the owner chose not to take (15 November): the soft, block-sized edges stay, as
  exact ones are not worth what they cost with many lights round the camera.

  On 26.3 (15 November) the same renderer draws them, its pass once the main pass has closed: the volumes' texture and
  the shadows' block go in its bind group layout and are written in the command stream as its other blocks are, and its
  shader includes the shared maths with `#include`. The same scenes, shot on 26.3 NeoForge on Vulkan through MoltenVK,
  read as 1.21.11's: what shadows take away, volumes against shadows off, agrees with 1.21.11's within 2 of 255 on
  99.9% of the picture in every scene, within 3 on the entities, which stir, and the light each scene adds over its
  unlit shot within 2 (within 4 on the entities), the screen's outermost pixels left out, which differ between the
  versions alike with shadows off, as the moonlight does by up to 4. The leak room is unlit to the bit, the
  neighbouring room as unlit to the bit by the shared wall and within 2 in the doorway, the strips, the lamp and the
  pillar as on 1.21.11, the pillar's floor reading the same numbers less the moonlight's. On 26.3 Fabric on OpenGL
  every spot read the same as on NeoForge on Vulkan, to the bit, and the shots agree within 1 on 99.9% of the picture.

  The volumes' CPU cost, warm, in Java, in a scene of a floor, a wall and a pillar: a point light of reach 8 0.12 to
  0.16 ms, a segment of 6 blocks of reach 8 (two more rays behind blocks) 0.35 to 0.39 ms, a point of reach 32 17 ms,
  worked on over about 17 frames; in game, a frame with nothing moving 0.01 ms, one light moving every frame 0.25 ms,
  16 moving 1.0 ms (held to the millisecond, each worked out again every few frames), the strip room's 16 strips placed
  at once ready within a few frames.

  Workers (25 November 2026). The volumes, and the mask's planes, are worked out off the render thread by a few
  threads of Luminel's own (`render.Workers`: one for every four cores, at least one and at most three, so a four-core
  machine keeps three for the game, its server and its chunk builders; daemon threads a step below normal priority).
  What a worker reads is handed to it and holds still: a copy of the sections of the grid a volume's box touches
  (`render.OccupancyCopy`: a section's 512 bytes of bits, copied again only once the section has changed, and its
  tints and shapes, which the grid now replaces rather than changes in place), the shapes named (written once each,
  before a section names one), and a volume it copies, checks against or marks the mask from, which nothing works
  into while one reads it. It writes only a volume of its own, a spare beside the one shown, or a copy of the mask,
  and says so last through a volatile flag; the render thread then takes it back, shows it and uploads it. So a worker
  touches nothing of the game's, nor the light engine, the GPU or the registry's lights, to whose places the render
  thread fits a volume before handing it over. Jobs are handed over in the order the volumes are due (missing first,
  then the ship volumes of lights in the world, then the nearest), the waiting ranked so too, at most 16 a worker in
  hand, which bounds the queue and keeps each copy fresh; one whose light has moved on, gone or whose grid was
  replaced is asked to give up, which the march looks at every 256 cells, and dropped. A volume maybe stale, a section
  of its box having changed, is checked by a job as before, its box's blocks compared with the copy and worked out
  anew only where they differ; and the mask's planes due go to a worker together, in a copy of the mask that takes
  its place once done, emptied if the window moved meanwhile. The results are the same texel for texel as worked out
  at once (`VolumeWorkersTest`); what changes is when: a light's first volume is shown the frame after it was handed
  over at the soonest, where a small one used to be finished within the frame it was due. Measured on 1.21.11
  (docs/checks.md, 25 November): 64 points of reach 12 among pillars, the camera jumping in, had every volume in 3
  frames instead of 36 and cost the render thread 3.9 ms in all instead of 39; 64 lights moving every tick had 18 of
  them at work on average instead of 55, the render thread spending 0.04 ms a frame on them instead of the full
  millisecond; the pass and the picture the same to the pixel.

  A light placed just as another is, or was lately, at the same place with the same reach, facing and kind, takes a copy
  of that one's volume (a worker copies it) while no section of its box has changed since, so a mod that takes a light
  away and places an equal one each tick, or a light that blinks, has it marched once. The stand-ins' light without
  their blocks (`LightWithout`) stays on the render thread: its flood reads the level's block states and the light
  engine's levels as it reaches them, and a copy of its box taken beforehand would cost the render thread several times
  the reads the flood itself makes (a cube round the diamond it floods).

  Past the cap (16 November, 1.21.11 NeoForge): 384 lights of reach 8 with shadows, four blocks apart on a superflat
  world, 128 more than are drawn, the player flown 80 blocks over them and back, twice, in some ten seconds. While a
  volume was forgotten 120 frames after its light was last drawn, and worked out again whenever a section its box
  touches had changed, 814 volumes were worked out on the way, the frame's millisecond spent on most frames of every leg
  (0.5 to 0.7 ms a frame on average). Kept for the lights that left the frame's choice, 700; with the box's blocks
  compared before a volume counts as changed, since the grid reads a section again each time the camera comes back
  within 64 blocks of it, 376, and 0.1 to 0.24 ms a frame on average. What is left is the first volume of each of the
  lights not yet seen within 48 blocks, about 140 by where they stand, and lights met from the side the grid's window
  reaches least far on, 48 to 63 blocks, whose first volume is worked out before the last section of its box is read and
  again once it is. Ranking the lights that hold a volume higher was not done: the choice is made in `lights/`, which
  knows nothing of a renderer's volumes, a light drawn last frame already counts half as much again, and a light that
  comes back now finds its volume kept.

  A closed room full of strips (17 November; 1.21.11 NeoForge, by the pass's timer, shader variants switched from a
  file while the client ran and read in turn, three to five rounds, the median given; two or three other clients ran
  throughout and the load stood at 200 to 330, so only readings of the same rounds compare, and those within about
  half a millisecond). The room: 11 by 9 by 4 inside, 23 segment lights of reach 12 along its walls, ceiling, floor
  and corners, standing in for 105 light blocks, the camera inside, so every light reaches every pixel; the CPU's
  parts came to under 0.1 ms a frame, and changing every light's colour every tick worked no volume out again. At
  1708 by 960, shadows off, the pass took 8.2 to 8.7 ms with the strips standing in and 2.8 with the same strips not:
  the stand-in shader's own work was two thirds of it. Cut short part by part: summing every light's reach at every
  pixel about 2 ms, the two grids and the base about 1.9, each stand-in light's colour 0.7, the lights kept 0.4.
  Shadows added 1.5 to 2 ms in the empty room, where every pixel lies in every light's clear box and no volume is
  read: each light's entry and box test, 23 times a pixel. With two pillars in the room they added 2.4.

  What landed. The mask (`render.ShadowMask`): the lights reaching round the camera, the first 32, each hold a bit
  in a texel a block over a window of 64 by 32 by 64 blocks round the camera, kept in the volumes' texture, set where
  the light's volume may show a shadow (a block that sees less than all of it, with the blocks round it, as the
  shader reads eight cells; and the blocks that stop light). A pixel reads one texel and then only the entries and
  volumes of the lights whose bit is set, so the picture is the same. A plane is marked from its volume once that has
  stood half a second, within half a millisecond a frame, and a light keeps its plane while it reaches round the
  camera, the lights written in the planes' order. And the reach summed only where the lights standing in fall short
  (above). At 1920 by 1080 in the empty room, shadows on, five rounds: 13.2 ms before (11.8 to 14.6), 11.9 with the
  mask (11.2 to 12.6), 9.9 with both (8.7 to 10.4); before, with shadows off, 10.8. With the two pillars the mask
  spared nothing that could be told from the scatter (12.6 against 12.7): a third to a half of the lights are still
  flagged at most pixels, each pillar's wedge from each of 23 lights being a few blocks wide once grown a block.
  Shots under the old and the new shader differed by no more than two shots under the old (the player's model and the
  game's flicker move).

  Tried and not kept, each against the shader before it in the same rounds: every stand-in light measured once and
  kept for the adding, sharing the way to its nearest point (13.2 ms against 9.8: sixteen more floats kept and picked
  by place cost more than the passes they spared, and less with them in globals, 12.5); twice as many kept (9.0
  against 8.2); the look for a light in the pixel's block only within two blocks, the grid's texels found by shifts,
  nothing kept at all (9.6 to 9.9 against 9.6). So on this GPU a stand-in light costs by how often it is gone
  through and by what is kept between passes, not by its arithmetic. Not done: the strips' own shading, which is
  what is left (the same strips not standing in 2.3 to 3 ms, standing in and shadowed 2.7 times that).

  The CPU's share of a frame (16 November, a flight recording of 40 seconds, 1.21.11 NeoForge, Sable absent): 256
  lights by four owners round the camera, 64 still, 64 segments in four groups turning by their poses, 64 points
  moved by their handles every frame and 64 set anew by their group every frame with another colour and intensity, all
  with shadows. Of the render thread's samples in Java, half lay in Luminel, and seven tenths of those in working
  volumes out for the 128 lights that move, within the frame's millisecond (0.78 ms a frame by the status); the
  registry's choice of the frame's lights took one sample in thirty-two and writing the blocks three. Luminel's own
  code made no object the recorder sampled but an array a volume makes as it finds its clear box (4 MB of the render
  thread's 9 GB in those 40 seconds); the lights the test's owners made each frame, as a mod animating them must, came
  to 19 MB. Nothing there was worth changing.

  Choosing the lights with many placed (16 November, 1.21.11's unit test `FrameCostTest`, the thread's own processor
  time, other agents' builds and clients running, so rough): lamps two blocks apart round the camera, each a group of
  its own, three frames a tick, the camera gliding over them. Before, each frame walked, placed and sorted every light
  and each tick walked every group: 1,024 lamps 0.23 ms a frame, 4,096 1.05 ms, 16,384 shared by four owners 8.6 ms a
  frame and 0.69 ms a tick; one owner's 16,384 stopped at 4,096 placed. Now a frame walks only the lights in play and
  takes the backend's 256 from a heap, and a tick touches only the lights easing and the groups leased: 0.13, 0.26
  and 1.2 ms a frame, a tick under 0.01 ms; one owner's 16,384 0.33 ms, 4,096 of them in play, its nearest chosen
  again in about 0.6 ms (4 to 5 ms at 65,536, the most it may keep), at most every half second while the camera moves
  and every two seconds while it stands. In game (1.21.11 NeoForge, `luminel:grid` lights two blocks apart of reach 8
  in one group, `choose_ms` over 240 frames): 1,024 0.12 ms a frame, 4,096 0.43 ms, 16,384 0.41 ms standing (1.1 ms
  at most) and 0.39 to 0.42 ms sprint-flying over them (2.1 ms at most). The game was not timed before, as the status
  had no timer then.

  Cost, by the pass's timer at the dev client's window (about 1708 pixels wide, 1.27 times fewer pixels than 1080p),
  the frame rate unlimited, both client slots held and no other client running, two rounds each, in ms (the strip room
  is a closed room about 9 by 9 by 4 with 16 segment lights of reach 8 along its walls at the ceiling's edge, facing
  in, the camera inside; the grids as the table above; the same session's off and on, as the GPU's pace drifted
  between sessions by up to twice):

  | | shadows off | volumes | volumes over off | the march over off, four sessions |
  |---|---|---|---|---|
  | the strip room, two sessions' rounds | 2.46, 2.36; 2.89, 2.81 | 2.86, 2.95; 3.04, 3.02 | +0.5; +0.2 | +5.2 to +6.8 |
  | 16, 64, 256 lights from 48 blocks up | 0.25, 0.78, 2.46 | 0.28, 0.85, 2.47 | within the noise | nothing |
  | 16 lights from 20 blocks up | 0.84 | 0.88 | +0.05 | +0.2 to +0.5 |
  | 64 lights from 20 blocks up | 2.99 | 2.68 | -0.3 | +0.9 to +2.6 |
  | 256 lights from 20 blocks up | 6.25 | 6.67 | +0.4 | +1.7 to +2.4 |
  | 32 lights round the camera | 4.21 | 4.22 | nothing | +5.1 to +5.4 |
  | 26.3: the strip room | 2.68, 2.74; 1.34, 2.74 | 2.92, 2.89; 1.34, 2.80 | +0.24, +0.15; 0, +0.06 | not built |
  | 26.3: 16, 64, 256 lights from 48 blocks up | 0.47, 0.96, 2.46 | 0.48, 0.98, 2.44 | within the noise | not built |
  | 26.3: 16 lights from 20 blocks up | 1.07; 1.15 | 1.08; 1.11 | +0.02; -0.04 | not built |
  | 26.3: 64 lights from 20 blocks up | 2.85; 2.84 | 2.86; 2.78 | +0.02; -0.06 | not built |
  | 26.3: 256 lights from 20 blocks up | 5.57; 5.78 | 5.79; 5.60 | +0.2; -0.2 | not built |
  | 26.3: 32 lights round the camera | 4.30; 4.31 | 4.33; 4.44 | +0.04; +0.13 | not built |
  | 1.21.1: the strip room | 1.11, 1.19 | 1.22, 1.23 | +0.11, +0.04 | not built |
  | 1.21.1: 16, 64, 256 lights from 48 blocks up | 0.37, 0.62, 1.05 | 0.34, 0.65, 1.06 | within the noise | not built |
  | 1.21.1: 16 lights from 20 blocks up | 0.55 | 0.59 | +0.04 | not built |
  | 1.21.1: 64 lights from 20 blocks up | 1.16 | 1.20 | +0.04 | not built |
  | 1.21.1: 256 lights from 20 blocks up | 2.81 | 2.98 | +0.17 | not built |
  | 1.21.1: 32 lights round the camera | 1.78 | 1.90 | +0.12 | not built |

  On 1.21.11 at 1080p, scaled by pixels, shadows add 0.2 to 0.6 ms to the strip room, within the 1 ms allowed it,
  where the march added 6.6 to 8.6; measured at a real 1920 by 1080 window (docs/checks.md), they add 0.0 to 0.8 ms,
  round by round. The budgets at 16, 64 and 256 lights, measured from 48 blocks up where shadows have faded, do not
  hold at 1080p, with shadows or without: 0.25 to 0.48, 1.0 to 1.25 and 2.9 to 4.1 ms there, the time the light pass's
  own, as neither the timer nor the scene copy adds any it reports. As first built, each light at each pixel decoded
  its volume's packed ints to test the clear box, whether or not it then read the texture, which cost the strip room
  +1.2 ms and 32 lights round the camera +2.0 in the same conditions; the CPU now writes the clear box as places, and
  a pixel inside it tests six floats.

  The rows marked 26.3 are 26.3 NeoForge on Vulkan through MoltenVK, by the device's timestamps, in two sessions of the
  same conditions, a session's readings parted by a semicolon (the strip room's twice a session, before the grids and
  after, each the mean of two rounds; the GPU's pace halved and came back within the second session, off and on alike).
  Shadows add 0 to 0.24 ms to the strip room, 0 to 0.3 ms at 1080p by pixels, within the 1 ms allowed it; elsewhere
  what they add is lost in the noise, from -0.2 to +0.2 ms, and 32 lights round the camera +0.04 and +0.13. The grids
  read higher than 26.3's row in the table above with shadows off as well, 0.47, 0.96 and 2.46 ms at 16, 64 and 256
  lights from 48 blocks up against 0.23, 0.65 and 1.64 there, which at 1080p by pixels (0.6, 1.2 and 3.1 ms) pass the
  budgets; shadows, faded out at that distance, take no part in it, and these sessions ran the frame rate unlimited
  while other applications kept the machine busy, so what the light volumes cost on 26.3 is not settled by them. The
  volumes cost the CPU 0.003 to 0.03 ms a frame on average, 0.25 ms at worst.

  The rows marked 1.21.1 are 1.21.1 NeoForge on macOS's OpenGL, by the pass's timer, in one session of the same
  conditions (the strip room's twice, before the grids and after, each the mean of two rounds; another agent's
  game-test servers, no game client, started and stopped beside it). Shadows add 0.04 to 0.11 ms to the strip room,
  0.05 to 0.14 ms at 1080p by pixels, within the 1 ms allowed it; 0.04 to 0.17 ms from 20 blocks up and 0.12 ms with
  32 lights round the camera, where two rounds of one setting differ by up to 0.26 ms; nothing from 48 blocks up,
  where shadows have faded. As on 26.3, the grids from 48 blocks up read higher than 1.21.1's volumes row in the table
  above with shadows off as well, 0.37, 0.62 and 1.05 ms against 0.22, 0.40 and 0.91 there (0.47, 0.79 and 1.33 ms at
  1080p by pixels, 16 lights past their 0.3 ms budget), which this session does not explain. The volumes cost the CPU
  0.001 to 0.014 ms a frame on average, 0.025 ms at worst.

  The per-pixel march it replaced (d911f2b, 15 November): for each light with shadows adding at least 1/255 to a pixel
  a ray walked block by block through the grid, uploaded to texel buffers, from just off the surface to the light,
  leaping bricks of 4 by 4 by 4 blocks of air, at most 64 steps, with the same rules for a light's own block; edges hard
  and exact for whole blocks. Its cost over shadows off, in four timed sessions of the same day: the strip room +5.2 to
  +6.8 ms, 32 lights round the camera +5.1 to +5.4, from 20 blocks up +0.2 to +0.5, +0.9 to +2.6 and +1.7 to +2.4 at 16,
  64 and 256 lights, nothing from 48. The bricks cut a ray's steps threefold in open air but not in a room bounded by
  walls, and cheaper steps made no difference, so it was bound by its chain of dependent reads; the strip room's earlier
  +2.3 ms (1.2 to 3.5) was one run whose shadows-off reading every later session put at 2.4 to 3.5 ms.

  Sable's ships cast shadows on 1.21.1 (15 November 2026; the one version Sable exists on, so the other trees' shaders
  leave them out). A ship's blocks lie in its plot, 20 million blocks out, where the grid round the camera never holds
  them, so a light passed a hull as if it were air. A light one of the ships may shadow (`render.ShipShadows`: the
  ship it lies aboard, else the nearest ship near the camera whose box in the world meets the box round its reach; one
  ship a light, none past shadows' 48 blocks) keeps its volume in the world and gains a second, its ship volume:
  `VisibilityVolume` unchanged, fitted to the light's place in the ship's frame and read from the ship's grid
  (`render.ShipGrid`), so the rules of a light's own block hold aboard. The shader multiplies the two; a ray is clear
  when clear of both kinds of block, so for whole blocks the product is exact. A light aboard stands still in that
  frame (its place in the plot, as given), so its ship volume is worked out once, while its world volume moves with
  the ship; a light in the world is turned back into the plot by the inverse of the ship's pose in doubles
  (`render.ShipPlace`) and its ship volume worked out again as it moves an eighth of a block in that frame, the one it
  had shown meanwhile, which the shader places by the ship's pose each frame, so the shadow stays on the hull and only
  its slant lags. Counting ship blocks into world volumes was dropped: a stale volume would leave the shadow behind, a
  still light's whole volume would be redone, and turned blocks put into world cells leak at diagonals or thicken. A
  light aboard is not shown until its ship volume is ready; a light in the world is drawn without the ship's shadow
  until its is. Both kinds share the texture and the millisecond: volumes missing first, then lights in the world's
  ship volumes, then the nearest. A ray missing the box round a volume's solid blocks is clear without being marched,
  which halves the walk where the solid blocks lie in a corner of the volume, as a hull beside a light in the world
  does (0.13 against 0.07 ms for a five by five hull, a point of reach 8, warm in Java), and is skipped where the
  light's stretch lies inside that box, every ray ending there (a floor, a wall and a pillar, 0.117 and 0.114 ms); the
  shares are the march's, which a unit test holds it to.

  A fifth uniform block, `LuminelShipShadows`, holds the ship entries, 128 of 96 bytes, the nearest lights': three
  rows of a matrix taking a place, counted from the camera's block, straight to the ship volume's cells, composed each
  frame in doubles from the ship's pose (the camera's block less the pose's position and the rotation point less the
  volume's corner are both small, so no float holds a plot coordinate; a place 20 million blocks out comes through the
  float matrix within a thousandth of a cell, a unit test), the clear box in cells, and size, slices a row and
  rectangle. A light's entry in the shadows' block names its ship entry in its spare fourth int.
  `luminel:occlusion.glsl` factors out the filtered read and adds `luminelShipVisibility`; for Veil the block is rows
  of ivec4, as the others.
  A facing now counts as changed past the move tolerance in a part, which moves the place a facing light shines from by
  half that, so a strip turning in a turning ship's frame is not worked out again every frame. Caps: 8 ships near the
  camera, a grid at most 512 sections (256 KB, as many as a cube of 128 blocks) and 2 MB in all, a larger ship casting
  nothing (logged once), one ship a light, 128 ship entries a frame. Left out: Create's contraptions, whose blocks are
  not in the client level; ships touching or inside one another (one ship a light); partial blocks, as in the world;
  Sable's scale; the Veil backend, whose occlusion counts only blocks round the camera; shader packs; the other trees;
  the game's light for a light aboard reads its place in the plot. Seen on 1.21.1 NeoForge with Sable 2.0.6: a red
  light in a closed cabin aboard lights the cabin and leaves the pad outside its wall as it was, turned 45 degrees or
  not (with ships' shadows held off the pad outside rises by 17); a light over a table assembled into a ship leaves
  the pad under it dark, the table's shadow soft-edged over about a block, and once the table is moved four blocks the
  pad under the light is lit (+132; +17 where a world light's ship volume was never worked out again). The same
  checks hold under Sodium 0.8.13 beside Sable, so the hull's depth is in the main target before the pass there too.

  Cost, the design's case and the strip room aboard, on 1.21.1 NeoForge with Sable 2.0.6, 16 November, by the pass's
  timer and the volumes' report in `luminel:status`, the frame rate unlimited, two rounds, each setting read back to
  back with ships' shadows on and held off (`luminel:shipshadows`). Not clean: four other clients ran throughout (one
  of another project, driven by another agent, which never closed in an hour's wait), and two readings of one setting
  differ by up to 0.5 ms on the GPU. The ship is a hull of 4,736 blocks (40 by 18 by 20: a double bottom, walls, a
  deck between, half a top deck, bulkheads and a deckhouse), 20 point lights of reach 8 aboard and 10 in the world
  beside it, seen from 20 blocks off its side and from inside its lower deck, still and moving back and forth along x
  half a block a tick (10 blocks a second); the strip room is the plan's above, a closed room 9 by 9 by 4 inside with
  16 segments of reach 8 at the ceiling's edge facing in, assembled into a ship, the camera inside, and the same room
  in the world. In ms, the rounds parted by a comma:

  | | pass, ship shadows on | pass, held off | volumes on the CPU a frame, on | held off |
  |---|---|---|---|---|
  | the hull, from outside, still | 0.68, 1.16 | 0.72, 1.00 | 0.014, 0.018 | 0.007, 0.007 |
  | the hull, from outside, moving | 0.90, 0.89 | 0.92, 0.89 | 0.15, 0.15 (worst 1.0) | 0.10, 0.09 (worst 1.0) |
  | the hull, from inside, still | 1.05, 1.18 | 1.22, 1.66 | 0.018, 0.033 | 0.010, 0.013 |
  | the hull, from inside, moving | 1.39, 2.49 | 1.33, 2.41 | 0.17, 0.25 (worst 1.0) | 0.09, 0.16 (worst 1.0) |
  | the strip room aboard | 2.92, 2.22 | 2.70, 2.28 (shadows off 2.52, 2.30) | 0.011, 0.017 | 0.007, 0.009 |
  | the strip room in the world | shadows on 1.92, 1.57 | shadows off 1.65, 1.47 | 0.007, 0.006 | |

  On the CPU ships' shadows add 0.01 to 0.02 ms a frame while the ship is still (its 30 lights noted and their
  entries written) and 0.05 to 0.09 ms on average while it moves at 10 blocks a second, the busiest frames held to the
  millisecond, far under the design's estimate of 3.5 to 4.5 ms a round: the volumes are cheaper in open air than the
  plan's floor, wall and pillar, and the box test halves those whose solid blocks lie to one side. What they add on the
  GPU, -0.5 to +0.2 ms between back-to-back readings, is lost in this session's noise; the strip room read higher
  aboard than in the world with shadows off as well, which these unclean readings do not explain. A clean session is
  still owed.
- **Light through stained glass** (17 November 2026; our renderer's volumes, so every node, not Veil's lights, the
  shader-pack backend, ships' volumes or lights without shadows). A white light behind a red window lit the floor
  beyond it white, glass being clear to the volumes. Now light through stained glass or its panes takes the glass's
  colour, and tinted glass stops it, as it stops the game's own light (`Occluders`: a block dimming the game's light
  by 15 levels stops ours, and so shuts in a lamp's block light as walls do; one colouring a beacon's beam tints it).
  Veil's lights keep Veil's own rule for a light inside a block, a full opaque cube (`Occluders.fullCube`).

  The occlusion grid keeps each block's tint for the few sections holding such glass, an int a block, none for any other
  section (`Occupancy`; ships' grids keep none), read in the same pass and told of block changes, and read again whole
  once the game loads its models again. A tint is worked out once a state from the most opaque of its model's sprites
  (`GlassTints`, the sprites' means shared with the surfaces' colours in `SpriteMeans`), times the game's tint where the
  block stands for a sprite the game tints: its hue, full in its brightest channel, mixed in by twice its alpha, times
  its brightness mixed in by its alpha. Vanilla's red glass (a mean of 153, 51, 51 at alpha 0.46) lets through 0.82,
  0.31 and 0.31 of the channels, black glass 0.58 of each; white glass comes to 1.00, and any glass letting 250 of 255
  of every channel through counts as clear, so its box reads as without glass. The hue alone, as first designed, let
  black and grey glass through whole.

  A volume whose box holds such glass is coloured. Each ray multiplies in the tint of each run of glass of one tint it
  crosses: once for a wall it slants through or two blocks thick, as the game draws no face between two blocks of the
  same glass, and again where the colour changes. Its texel holds one cell, the share of each channel that reaches it
  and 1 where light gets in, so the shader reads two texels for that light where it read one; the glass's own cells let
  nothing in, so a place beside a pane reads only its own side, and a strip lying on glass, facing away, lights the room
  it faces in its own colour. A light within a quarter block of a glass face shines from beyond it, and its rays aim
  just past that face, so a slanted one does not cross the glass first (nor, for a solid face, the block, which left
  such cells dark before); one deeper shines from its glass block untinted, as from a lamp. The clear box stops short of
  glass and the mask marks the glass and what it tints. A light standing in delivers the tinted light, and the game's
  light it leaves past the glass, which the game passes untinted, turns to the tinted hue (`hueAt`, a read of its volume
  where its reach is summed), so nothing warm is left behind a red pane. Where its delivery is tinted it is shaded again
  rather than kept among the 16 deliveries kept, which stay floats: up to six texels for such a light. Keeping the
  tinted hue among those floats instead, so the reach read nothing more, was built and taken out: under load it showed
  no gain (64 strips standing in on a glass wall, +3.4 to +3.8 ms over clear glass with either), and its hue code
  decoded white to black, so a doorway's light past coloured glass turned yellow-green (`glass-doorway`). Glass placed
  or broken works the volume out again with the old one shown meanwhile, so the light is never held back.

  Played on 1.21.11, 26.3 and 1.21.1 NeoForge (docs/checks.md): a white light of reach 6 behind red glass or red
  panes turns the pad past them +18 redder than the open pad, keeping 0.81 to 0.82 of its red (before, +0 and 1.00);
  tinted glass stops it; a strip lying on red glass or a pane lights the room before it as on clear glass, to the bit;
  a white light standing in behind a red pane leaves the pad past it +46 to +47 redder and no warmer than the light
  alone. Its cost, 64 strips along a glass wall on 1.21.11 under load: a volume past red glass 0.08 to 0.16 ms on the
  CPU, as past a concrete wall (0.13 to 0.16); frame times with the wall in view 7.3 to 7.6 ms after and 7.3 to 7.9
  before, so nothing that shows. That glass wall's 3.5 ms a frame over none is the second pass's over the translucent
  wall, which its timer reads at 1.7 to 2.2 ms, before as after; not looked into.
- **Slabs, stairs, snow, doors and trapdoors** (17 November 2026; our renderer's volumes, ships' too, so every node, not
  Veil's lights). Only full opaque cubes stopped light, so a light under a floor of bottom slabs lit the walls of the
  room over it from the floor up (+33 on 1.21.11), one under top slabs likewise (+22), a closed door let through what an
  open one did, and a closed trapdoor in a ceiling lit the ceiling of the dark room over it (+59). A first rule
  (c6b693b, reverted) stopped rays at the full faces the game's light engine stops block light at and counted such
  blocks' cells closed in the texels and the mask: where a thin block lies on the ground the eight cells round a place
  just over it were all closed, so a wall in snow one layer deep, or beside closed bottom trapdoors, read dark from the
  layer's top to half a block up (89 to 124 of red against 247 on 26.3). The owner chose to march against the real shape
  instead and never to close a part-filled cell.

  So a block stops light by its shape (`ShapedBlocks`, worked out once a state): the shape the game's light engine asks
  of slabs, stairs, snow, paths, lecterns and the like, and a door's or trapdoor's collision shape, so a closed one
  stops light and an open one lets it by, though the game's own light passes both. A shape is named once
  (`BlockShapes`): its boxes in sixteenths, the quarters of the block's faces its open part touches, how much of the
  block is open, and the middle of that open part, or where that falls within the shape, the middles of the open cubes
  nearest it, the block's share the mean over them, so it is seen alike from every side and never from within the shape
  (with the one point within a lectern's post, its post took 0.82 of its light with shadows off on every side, and with
  it on the post's north side 0.82 from the south). The grids keep a byte a block naming the shape for the sections
  holding such blocks (4 KB a section; ships' grids too, within their 2 MB, a section past it letting light through its
  shapes). The march tests a ray against the boxes of each such block it crosses, and a part-filled cell's share is seen
  from the middle of its open part. A light within a shape shines from just past the nearest face of its box that leads
  out into the open, in its cell or the next. Stand-ins need nothing new: past a closed door the game's light, which the
  door passes, is turned to the hue of a light standing in, as its reach is summed whatever stands between.

  A shape whose open part wraps it, its middle within the shape, keeps a share for each side of x and z too
  (`BlockShapes.wraps`, `sidePoints`), each from its open part in that half of the block: of the vanilla shapes the
  light engine asks of, the lectern's post, an end portal frame's eye and a piston head's arm (a brewing stand or a bell
  stops no light here). One share round the core lost the shadow the core casts on the floor behind it and darkened its
  lit side: in a replay of 50ad99b on 26.3 by a mod using Luminel, with a red strip a block south of a lectern, the
  floor 0.2 north of it took as much light as open floor (63.6 of about 64; ef56ef1 36.7, 13b6e4e 30.8), the base behind
  the post 49.8 (24.5, 7.5) and its lit edge 69.0 against ef56ef1's 87.2. The volume of a light holding such a block has
  a third layer, a texel a cell, its four side shares, every byte whole for any other cell; a place within a block of
  one, as bit 26 of its own cell's mask says, leaves the one filtered read and reads it by the side it lies on, along x
  and z by how far it lies along each, toward the four's mean within a quarter block of its middle so the read goes on
  smoothly over it (`luminelSideShare`); a coloured one holds its tint alone, times the side's share. With a strip
  facing down a block across, 3 over the block south of a lectern, in Java the floor 0.05, 0.2 and 0.4 north of it reads
  0.640, 0.773 and 0.929 of the light against 0.910, 0.943 and 0.982 with one share (the lectern's 0.749), the base
  behind the post 0.559 against 0.889, the floor between it and the strip 1 against 0.943, and a strip north gives the
  mirror image; ef56ef1's 0.715, 0.762 and 0.911 came from one open cube north of the post, the first by number. In
  `partial-blocks` the floor 0.2 behind takes 0.78 to 0.79 of what it takes with shadows off on 26.3, 1.21.11 and
  1.21.1, alike from a strip south and one north, and the base's lit edge all of it, where with one share they took 0.95
  and 0.90 to 0.91, and ef56ef1 0.77 from the south but 1.00 from the north; a lectern's post lit from a strip on the
  floor beside it now takes all its light with shadows off on each side (0.95 with one share). The code reading the
  sides costs every pixel the partial read serves, a lectern in sight or not: over slabs among pillars the pass took
  2.19 to 2.22 ms against 2.04 to 2.12 on fcdbf1b, frames 2.78 to 2.84 against 2.62 to 2.81, played there and back on
  1.21.11 NeoForge, and over full blocks alike (1.59 to 1.66 against 1.54 to 1.69). So that code is in the pass only in
  a frame drawing a volume whose cells keep shares by side (`WRAPPING_VOLUMES`, beside `PARTIAL_VOLUMES`, a third
  variant of each pipeline and of 1.21.1's core shaders); a frame drawing slabs, stairs and the like alone runs
  without it. Its first build left a function every partial frame calls inside the new define, so a frame with partial
  volumes and no wrapping one failed to compile and the client crashed at start, which no unit test caught: a test now
  preprocesses every core shader under every set of defines its pipelines and headers choose among and holds each
  call of Luminel's functions, by name and number of arguments, to a definition above it. A place within a block of a
  wrapping cell read the side texels of all eight cells round it, for every light that may shadow it; as wrapping
  cells are few and seldom side by side, each cell's mask now names, in its last five bits, the one wrapping cell
  within a block of it by its step, or many where two or more are, worked out as the volume is written, and the read
  takes that cell's sides alone: exact, as only a wrapping cell's sides change the read.

  Even so, near a lectern the read left the fast path: in a room of 16 lecterns and 16 brewing stands under a light
  each, 52.5% of the floor's places, counted for each volume they lie in, lie within a block of a lectern, where
  50ad99b read every one by the first layer's one filtered fetch. Now such a place keeps that fetch (or its eight read
  apart, where its own cell does not reach them all) and adds what the named cell changes once read by its side, its
  weight times its side's share less its first layer's (`luminelSidesCorrection`), nothing where that cell is not among
  its eight; one loop of as many cells as the mask names, one, none or all eight, so the compiler keeps one copy of its
  body. The corner swapped out still carries the hardware filter's fixed-point weight in the fetch, about a 256th off
  the weight worked out in floats that takes it out, at most 0.4% of that corner's share, as the fast path carries it
  everywhere. Timed provisionally on 1.21.11 NeoForge's pass timer while the machine was loaded by other work (short
  sessions in rounds, the builds' order turned each round, three readings a session; n=9 each), the room's pass took
  3.87 ms (3.60 to 4.41) against 3.14 (2.96 to 3.56) on 50ad99b, where before this the wrapping read took 5.64 (4.69 to
  6.84, an earlier set, n=6); a row of 16 lecterns side by side, every place naming many, 3.02 (2.96 to 3.40) against
  2.22 (2.13 to 2.66); slabs among pillars 2.05 against 1.97, full blocks 1.71 against 1.70. Most of what is left lies
  in the wrapping code being there at all: with its branch compiled but never taken the room took 3.67 (3.44 to 4.11);
  the marks for the shadow mask and the clear box, the third layer's larger texture and the reads of the side texels
  were each ruled out by builds without them. An open item, to be confirmed on a quiet machine.

  A known limit: a wrapping block's top reads its sides' share. A lectern's board is read half a block off its face,
  mostly in the cell over the lectern, and where that place takes the lectern's cell, about a sixteenth of its weight
  at the board's north edge, it reads it by the side it lies on, behind the post. From the strip south of it, in Java
  the board reads 0.948, 0.954, 0.973, 1 and 1 of the light at 0.1, 0.3, 0.5, 0.7 and 0.9 of the way from its north
  edge. Under a strip standing in, which takes its block's light out as far as its shadowed light replaces it, a mod's
  replay on 26.3 read the board's north edge from straight above at 142.4 in red against 145.9 with one share round
  the post (127.1 and 128.1 with no light drawn, about 147.5 with shadows off), 2.4% darker, 2.3% at a quarter of the
  way, the same from 0.55 on, and its south edge 228.5 against 219.0. Too little beside a lit strip for the share over
  the core in a fourth layer, which read 1 along the whole board in Java: another branch and more reads near lecterns,
  shelved on `work-fourth-layer`.

  The shader's eight-cell blend weighed a part-filled cell first by the share of its block left open (3d72194), which
  left a place within half a block of the block, past its solid side, still reading it: a light lying on a slab reddened
  the wall of the room under the floor 0.1 and 0.3 under its ceiling by 18 and 19, and lit from under the ceiling, the
  wall's top read +97 against +116 under full blocks. So a volume holding such blocks is partial: each texel holds one
  cell, its share and the box its open part fills, a byte an axis, and the shader reads the eight cells round a place
  apart, each weighed by how much of its open box the block-wide footprint round the place covers
  (`luminelVolumePartial`), which for open air is the blend's own weight and for a solid block none. A place past a
  slab's solid half so reads nothing of its open half: 0, 0 and 0 under a slab carrying a light, +114 against +116 under
  a ceiling of slabs lit from under it, and a wall over snow, slabs, paths and trapdoors as over the bare pad. A thin
  plate still let the footprint across it: a light lying on a ceiling of closed trapdoors reddened the wall of the room
  under it 0.1 under the ceiling by 41, and the pad within a closed door's block, 0.3 past its plate, by 9. So a cell
  counts for nothing across a face its open box falls short of, or the place's own cell's does (a cell letting no
  light in, where only an awry normal puts a place, reaching every face): 0 and 0 since. Open air's box reaches every
  face, so that is the old blend, and a slab's open half falls short of its lower face, which keeps a place under it
  from it as the overlap alone did.

  The open boxes and the face rule were then put aside for a simpler model (below). A threshold closing cells at least
  half filled held every floor of `partial-blocks` too: once a place is past its
  cell's middle the filter reads the cell above, so only a block whose top lies under its cell's middle bands, and a
  closed half-filled cell bands nothing. The check does not prove such a threshold wrong. The shape rule was kept, as
  the owner chose, for the rays it stops at the real boxes (a slab stopping a ray through its solid half, a light inside
  a shape shining out of its nearest face) and the open parts the read now follows.

  Played on 1.21.11, 26.3 and 1.21.1 NeoForge, Sable's ships too (docs/checks.md). Its cost, on 1.21.11 NeoForge under
  load (another agent's client, load 5 to 10): a volume of reach 8 over a floor, a wall and a pillar, warm in Java, 0.23
  to 0.25 ms over a floor of slabs and 0.22 to 0.23 over stairs against 0.17 to 0.19 over full blocks; in game, 16
  lights of reach 8 over a floor 17 blocks square swapped between slabs and full blocks under them, the 16 volumes made
  again in 3.6 to 5.0 ms of work over slabs against 3.1 to 4.5 over full blocks, held to the millisecond a frame; frame
  times, the frame rate and idle cap lifted, alternated three times, 5.2, 5.9 and 4.3 ms over slabs against 6.2, 6.3 and
  4.5 over full blocks, so nothing that shows. The partial read, played on 1.21.11 NeoForge (load 3 to 4): 16 lights of
  reach 8 over a floor of slabs among pillars, whose shadows have the floor read throughout, the pass 2.65 to 2.81 ms
  against 1.61 to 1.67 with 3d72194's single read, and 1.77 to 2.02 over full blocks; frame times 3.2 to 3.4 ms against
  2.1 to 2.3. Where nothing round a part-filled block is shadowed nothing is read, as before, and a volume holding none
  reads as before.

  The eight texels were read at every place of a volume holding any such block, and one slab, path, snow layer, door
  or trapdoor anywhere in its box makes a volume partial, which in villages and snow is nearly every one. A fast box a
  cell (515f200) let the old filtered read serve where the weighing gave the same, but the read had grown to 27
  texels chained three deep where the fast box failed, a shape's top lay on that box's edge, and a review found two
  faults in the picture: the face rule, keyed on the place's own cell, stepped across an open door's face (-15 beyond
  the slope in `partial-blocks` on ef56ef1), where the cell beside the wall was cut from the door's side and not from
  the next; and the largest open box
  (38c1315) kept one arm of an outer corner's L by the order it was found in, mirrored stairs reading differently,
  and a lectern a sliver.

  So the read is now the old blend's eight cells by its own weights, each times how much of the cell is open (a byte,
  a slab's 128), counting only the cells the place's own cell reaches. A cell reaches a neighbour, of its 26, by a
  path stepping from cell to cell along each axis at most once, each step through a face where both open parts touch
  the same quarter of it (`BlockShapes.openQuarters`, four bits a face), and reaches every neighbour letting no light
  in, which weighs nothing, and, as the old blend reads them, every neighbour whose box with it holds no part-filled
  block; a cell letting no light in, where only an awry normal puts a place, reaches all. Each
  cell's second-layer texel holds its 26 bits (`VisibilityVolume.pairMask`). Where the place's own cell reaches the
  other seven of its eight, the shader takes the first layer's one filtered read, the hardware weighing each cell by
  how open it is, and elsewhere reads four texels of two slices (eight in a coloured volume). The open door's cell,
  the next and the cell beside the wall reach each other, so its doorway has no seam; an outer corner's L and a
  lectern touch every face but their floor, so mirrored builds read alike; the tops of snow, slabs and paths reach the
  air over them and take the one read; and the plates, a slab's underside and the band under a ceiling of slabs hold
  as before, the open part touching no quarter of that face.

  A first form of this, never pushed, labelled the cells joined within the eight a place reads, any path among them. A
  review found that the labels then hung on which eight were read, and a face read half a block off at a whole block
  lies exactly where that choice flips with rounding: under a one-deep shelf of bottom slabs against a wall, the slab
  cell joined the wall's cell round through the room in one choice and not the other, so the wall under a lit shelf,
  lit from a strip on the floor before it, read darker than without the shelf (+60 against +69 in `partial-blocks` on
  1.21.11 NeoForge, where this model reads +70) and could speckle. The reach of a pair depends on the pair alone, and
  the volumes are now read a 64th short of half a block off a surface (`LUMINEL_VOLUME_LIFT`), so a place off a face or
  a half block's top lies within a cell, never on an edge. Faces were joined wherever both open parts touched them at
  all, so a bottom slab beside a top slab, their open halves meeting along a line, joined and let half the light across;
  the quarters keep them apart. A partial volume is two layers tall, 8 bytes a cell where 13b6e4e's was 4, as a coloured
  one was: in snow or a village, where nearly every volume holds a part-filled block, the atlas holds half as many
  volumes before it grows. Working out the masks, skipped for a cell with no part-filled block round it, is done within
  the frame's millisecond with the march, a step at a time: over a field of snow or slabs, warm in Java, a volume of
  reach 8 takes 0.47 to 0.64 ms with them against 0.24 to 0.37 without, and one of reach 16 3.2 to 3.3 ms against 1.9
  to 2.0, spread over frames. The texels are written into a buffer of their own, which takes the place of the shown
  volume's only once whole, so the shown volume, uploaded again as the texture grows or the volumes are packed again,
  stays whole meanwhile; the old buffer is kept as the next one's spare while the volume is worked out again, and let
  go once it has rested two seconds, so a light on the move writes into the same two and one at rest holds one.

  Three limits are known and pinned by tests, not fixed. A gap between two solid blocks meeting along an edge, which
  the old blend reads through as open air, is shut where a part-filled block lies beside it, the two open cells across
  it reaching each other only through the solid ones, so a slab or a door at the foot of a diagonal wall changes its
  shadow a little there. Shutting the gap in plain volumes too would put the second layer in every volume, doubling
  every volume's room in the atlas, for a leak the old blend has always had.

  A cell reached only round a corner darkens a band beside the face between two cells that reach each other. Where a
  shelf
  of bottom slabs ends against a side wall, the air under the shelf reaches the slab's cell over it only straight up,
  through the slab, and not at all, while the air before the shelf reaches it up and over (B to D to C):

             before      under the shelf
      up     [ D  air ][ C  slab, dark from below ]
             [ B  air ][ A  air                   ]   side wall behind, the shelf's face between B and A

  so the side wall, read just under the shelf with a light under its top before it, counts the slab's dark cell from
  before the face and not from under it: 0.05 under the shelf it reads 0.873 at the face against 1 under the shelf,
  rising to 0.901, 0.927 and 0.953 at 0.1, 0.2 and 0.3 before it and to 1 half a block before it (0.933 at the face
  0.25 under), where with every cell reached it reads 0.873 either side; a free-standing closed door's plate end and a
  slab ceiling's or a balcony's edge beside a wall do the same. In a replay of 50ad99b on 26.3 by a mod using Luminel,
  the side wall 1.9 blocks up read 39 to 43 of red out to 0.3 past the shelf's edge against 50 to 51 under it, a band
  about 10 lower. In `partial-blocks`, whose walls there are light grey concrete, the side wall 0.05 under the shelf
  reads +72 and +66 before the face and +71 and +67 under it, a step of 10 beyond its slope, alike in five fresh worlds
  on 1.21.11 and on 26.3 and 1.21.1 (+68 there); with stone walls, whose texture turns four ways by the block's place,
  each side read +78 and +73 or +71 and +66 by where the pad lay, steps of 3 to 17, and ef56ef1 stepped by 0 in one
  such run. This is a regression against main, traded for what the reach buys against ef56ef1, the seam at an open
  doorway gone (a step of -15 on ef56ef1, 2 now), mirrored stairs alike under a shadow edge (0 against 13 on ef56ef1, 17
  and 17 now) and the pad either side of a lectern lit from over it too (58 against 69, 58 and 58), and the read outside
  the one filtered texel down from 27 texels chained three deep to 5. The cure, blending a place's reach toward its
  neighbour's, is a smoothing, not a model: it needs every cell's mask round a place where the read now needs one, and a
  flag per block for the one read, which no longer fits beside the 26 bits. `partial-blocks` bounds the step at 0.18
  of the wall's reading and a byte.

  And a step lower than the cell a place is read in leaves a band behind it from a light below its top: with a strip
  facing every way a 32nd over the floor before a row of bottom slabs, the slab's cell, its open half seeing over the
  step, is lit and the floor's cell behind it dark, and a floor place, read half a block over the floor, takes the
  slab's cell at the filter's weight times its half: 0.29, 0.21, 0.11, 0.03 and 0 of the light at 0.05, 0.15, 0.3, 0.45
  and 0.8 past the row (0.45 to 0 counting the slab's cell whole). In game it reads 13, 9, 4, 1 and 0 there, and
  ef56ef1 the same, the box model's block-wide footprint, half a block over the floor, spanning the slab's open half.
  Behind snow seven deep, a path or a full block the floor reads dark. The band would go only by joining across a face
  where the open parts touch it at the height of the surface itself, not of the place half a block over it: a join
  for each pixel by its normal, eight corners joined anew per pixel, which was turned down as more than the band is
  worth. `partial-blocks` bounds it at 0.35, 0.27, 0.15 and 0.06 of what the spots take with shadows off, a guard
  against it growing, not a sign that it is right. A strip facing up a 32nd over the floor shadows from half a block
  over it (`VisibilityVolume.FACING_LIFT`), so steps lower than that do not shade it: it lights the wall behind a row of
  bottom slabs two deep as if they were not there (241 red against 238 bare), the price of not shadowing the face a
  strip lies on, and the game's own light floods over slabs too; snow seven deep and paths do shade it.

  The partial read's code cost every shadowed pixel, a partial volume drawn or not: on 1.21.11 NeoForge, another
  agent's client running (load 4 to 6), the pillar scene over full blocks took the pass 1.85 to 1.96 ms with it in the
  shader and 1.56 to 1.58 without. So the light shader has a variant reading partial volumes
  (`ShaderContract.PARTIAL_DEFINE`), and the pass is drawn by it only in a frame that wrote a partial volume's entry
  (`VisibilityVolumes.partialWritten`); the particles and the hand, cheap, always read them. Played there and back
  (docs/checks.md), over full blocks the pass took 1.51 to 1.61 ms with the variant against 1.91 to 1.96 with the read
  always in the shader (ef56ef1) and 1.56 to 1.74 with 3d72194's single read, frame times 2.10 to 2.12 ms against 2.45
  to 2.55 and 2.02 to 2.35; over slabs among pillars the pass 2.04 to 2.12 ms against 2.13 to 2.26 and 1.52 to 1.73,
  frame times 2.66 to 2.70 against 2.70 to 2.77 and 2.00 to 2.38, where 13b6e4e's eight texels a place took 3.23 to
  3.49. In a closed room 17 blocks square over slabs, nothing to shadow, every read times alike.

  The reach read costs what main's fast box did. Played there and back on 1.21.11 NeoForge (load 2.3 to 6, 19 and
  falling as the first began, no other client), over slabs among pillars the pass took 2.09 to 2.12 ms and frames 2.69
  to 2.73, against 2.09 to 2.14 and 2.69 to 2.77 on main (2cce437) and 1.48 to 1.58 and 2.18 to 2.24 with 3d72194's
  single read; over full blocks, where no partial volume is drawn, the pass took 1.52 to 1.65 ms with each. Testing a
  place's eight cells against its own cell's mask one by one, in a loop, took the pass over slabs to 2.36 to 2.40 ms
  (frames 2.99 to 3.06): the seven bits a place needs are now one mask, the eight cells' bits shifted by the number of
  the least among its own cell's neighbours (`LUMINEL_EIGHT_CELLS`), tested at once.
- **Under shader packs**: switched off by default, a setting draws them anyway (the owner, 15 November 2026). Drawn,
  the lights can only go over the pack's finished picture (NeoForge `AfterLevel`; Fabric through one game-renderer
  mixin after the level is rendered), its translucents lit too, but untouched by the pack's grading, bloom, fog and
  shadows, so they look pasted on (docs/checks.md). So while Iris says a pack is in use every backend stands down,
  the status says nothing is drawn (`drawing` false, `shaderPack` true) and mods keep their own fallbacks;
  `"drawUnderShaderPacks": true` in `config/luminel.json` draws the lights over the pack's picture as before, and
  `/luminel shaderpacks draw|skip` switches it until the game restarts. Inside a pack's own lighting, before its fog,
  bloom and tone mapping, the light goes by a contract (the owner, 15 November 2026; docs/shader-packs.md): Luminel
  writes each frame's lights, before the level is drawn, into a texture it registers in the game's texture manager,
  `luminel:lights`, which Iris binds live for a pack that names it (RGBA8, a 32-bit word a texel: a header, the lights
  relative to the camera, and per tile of the view the lights reaching it, at most 32, a tile found by Luminel's own
  view whatever the pack's resolution, render scale or jitter), and a pack adds one properties line, the include
  `luminel.glsl` (CC0 for now, its maths generated from `lighting.glsl`; GLSL 3.30, though under Iris 1.8 it also
  compiled in a `#version 120` program) and one call on its block-light line. A pack declaring it is drawn by the
  backend `shaderpack`, which stands up under packs whatever the setting, so the API says light is drawn.
  Phase 1, done: the contract, the test pack in `testpacks/luminel-test` and
  its play tests. Phase 2, done: patches for Photon v1.4 and MakeUp Ultra Fast 9.6, applied on the player's machine
  as a patched copy the player picks in Iris's list, by Luminel for Shader Packs, a separate optional jar
  (`luminel-packs/`, docs/shader-packs.md). Spot lights (16 November 2026): version 2 of the contract adds a light's
  two cone cosines, the outer in its spare word 15 and the inner in a new word 16, -1 for any other light, so a light
  takes 17 words and the texture 38 rows; `luminelConeShare` joined the maths the include shares, which reads the
  cones only from lights that long, so it still reads a version 1 texture, while a version 1 include draws a spot as
  a light facing its aim. A spot is listed in the tiles its cone reaches (`LightVolume.measureCone`), as the
  renderer's quads hold it. `spot` played on 1.21.11 NeoForge under the test pack, Photon and MakeUp, and on 1.21.1
  under the test pack: +187, +135, +127 and +184 under the spot; beside it 18, 0, 0 and 17, the test pack's bloom of
  the pool, where the point gave +109, +85, +104 and +108; with the test pack's include reading no cone, beside +109.
  A segment's colour running (20 November 2026): version 3 adds each light's colour at its other end, linear, in words
  17 to 19, so a light takes 20 words and the texture 41 rows; the include mixes it in by the stretch's nearest point
  where the header says 3 or more, and reads it only for a stretch, while a version 2 include, stepping by the header's
  words a light, draws such a segment in its first end's colour.
  BSL v10.1.8 (23 November 2026), whose terms on its Modrinth page allow modifying it for personal use; Complementary
  Reimagined has no patch, as its licence (1.7, in r5.9.3) counts changing the pack's code outside the use it grants
  and reserves the rest. BSL lights every surface as it is drawn, through `GetLighting`, which its terrain, block
  entity, entity, hand, particle, water and translucent programs share, so the light goes on its block-light line there
  once. BSL multiplies albedo raised to 2.2 by linear light, its block light the square of its chosen colour, so
  Luminel's linear Rec. 709 light goes in unconverted, scaled by `BLOCKLIGHT_I` squared, as BSL's own block light grows
  with that setting, times 4.4: on stone bricks at midnight a torch-coloured light of Luminel's (ffa040, reach 8, 0.6
  over the floor) leaves the floor two blocks off as red as a torch does (114 against 115) and one block off as bright
  (luminance 129 against 130), but three blocks off dimmer (74 against 96 red), as Luminel's light falls off faster
  than BSL's light levels and no one scale matches all three. BSL greys what neither the sun nor block light reaches,
  by the block-light level in its lightmap, which would grey Luminel's colours where no block light is; so that level
  is raised to the one whose own block light is as bright as Luminel's there, BSL's curve turned round where it is
  dim, the only levels the greying reads, and held to the lightmap's top, past which the greying, by the square of
  the level's distance from 1, comes back. BSL hands `GetLighting` no normal for the hand, so the hand program's own
  vertex normal stands in (taken from its position's derivatives, the hand faced the camera, as BSL rebuilds its
  position from a biased depth: a light behind the player lit it, one before it never); Voxy's distant terrain, beyond
  any light's reach, takes none. BSL's files break lines with CRLF, so a patch matches lines without their breaks and
  writes the file's own back. BSL's terms ask its author's permission to publish a modified version, so the owner
  decided (23 November 2026) to ask its author, Capt Tatsu, first: until the permission comes BSL's patch is held
  (`PackPatch.HELD`), kept ready on main and tested against the pinned zip like the shipped ones, but its file lies in
  `luminel-packs/src/held`, which no jar a player gets holds: only the tests and a dev jar, built outside `build/libs`
  and named apart from the release jars, which the play tests' `iris:bsl+luminel` runs; the audit refuses it in any
  other jar.
- **Veil**: on 1.21.1, with Veil 4.3 up to 5 installed and Iris not installed at all (Veil adds no buffers whenever the
  mod id iris is loaded, pack or not), Veil's light renderer is a backend too: point lights, a segment as points half
  its reach apart, a facing light as an area light half a block behind it, or nearer where a solid block stands behind
  it (below). Decided 15 November 2026 from the same scenes drawn by both, with their cost (16, 64, 256 lights: ours
  +0.16, +0.82, +4.28 ms a frame, Veil +1.51, +3.52, +4.84 ms, on an M1 Max): our renderer stays first on 1.21.1
  (`"backend": "auto"`), Veil the player's opt-in (`"veil"`). The same light looked far dimmer under Veil (cubic
  falloff, times the surface's colour), until matched to ours half way to its reach (below); Veil also costs more,
  cannot draw beside Iris and waits ten seconds after joining (Skyliners crashed when Veil's buffers went on while the
  player was still joining, never after that wait). Its strengths, colour following the surface and true normals, are
  for our renderer to learn. Its shadows (15 November 2026) are
  Veil's own occlusion (`setOcclusionEnabled`, from 4.3): a ray marched per pixel through a grid of the blocks round the
  camera, 64 a side, that Veil keeps itself, so the client keeps none for it (`Backend.needsOcclusionGrid`); a light
  takes it when its group asks for shadows and the player has them on, the same two settings as our renderer's. Veil's
  march counts the block the light lies in, its last step, where ours never hides a light by its own block: passed
  through as it comes, it stopped the leak room's light at its wall, but a light inside a lamp block, a strip lying on a
  wall and a strip on a floor went wholly dark (the `mounted` check +0 and +0). So a point inside a solid block is drawn
  without occlusion, passing walls as before, and an area light is drawn not half a block behind its strip but only as
  far as its ends (a quarter block in, for a strip run into a corner) and middle lie clear of solid blocks, a
  hundred-and-twenty-eighth of a block short of a wall behind it (`backend.ClearOfBlocks`), with or without shadows, so
  turning them on changes nothing else. Seen on 1.21.1 NeoForge with Veil 4.5.2: the leak room unlit to the bit; the
  lamp, the strips on a wall and a floor and the strip room the same with shadows on as off, to the bit; the room beside
  the strip room unlit to the bit, where shadows off leave +4 to +18; a hairline along a strip lying on a surface, just
  behind the light's plane, stays dark, where a strip's own model lies. Veil's occlusion costs far more than our
  volumes: by the frame time, as Veil's pass goes untimed, the frame rate unlimited, both client slots held and no other
  client running, two rounds each against the same view with no backend, Veil's lights cost the strip room 1.9 ms a
  frame with shadows off and 4.3 ms with them on, 64 lights seen from 20 blocks up 3.9 and 5.3 ms, and 32 lights round
  the camera 3.2 and 7.2 ms: its occlusion adds 2.3 to 2.5, 0.8 to 2.1 and 3.8 to 4.1 ms, where shadows add 0.04 to 0.12
  ms to our renderer's pass in the same scenes by its timer (the cost table above). Veil also takes our own
  renderer's core shaders through its GLSL processor (0.2.3 in Veil 4.3.2, which Sable 2.0.6 carries) and looks up
  every uniform of the linked program (`ShaderInstanceMixin.updateLocations`): it threw on a function declared without
  its body, wrote a while loop's body without semicolons, and warned of every uniform block member that is not an
  array of a kind it knows, 2,322 lines a start. The 1.21.1 shaders now avoid all three, their blocks rows of ints or
  floats, which the play tests' `quiet` check holds them to. Its writer also puts every sum and product in parentheses
  but no conditional, so a conditional inside a sum is written out as another expression, which compiles: the face's
  shade, `squared.y * (y < 0 ? down : up)`, shaded every wall as if it faced up, so light on walls kept 60% of its
  strength under Veil (`cove` +47 against +30, `end` +61 where it reads +102); a conditional now stands alone.
  Spot lights: Veil 4.4 added its own (`SpotLightData`, FoundryMC/Veil pull request 175), which take a spot light whole:
  our outer cone is Veil's size and the band from it to the inner cone Veil's angle (at least a thousandth of a radian,
  as Veil's shader divides by it), full strength within the inner cone and a smooth fade to nothing at the outer, by the
  angle where ours goes by its cosine. Since 16 November 2026 a spot light is one of them wherever `compat/Veil` finds
  4.4 on (`hasSpotLights`), made in a class of its own (`VeilLights.Spots`) that 4.3 never loads. The node compiles
  against 4.4.0: every other call compiles to the same bytes as against 4.3.0, and Veil's light classes and shaders are
  unchanged from 4.4.0 to 4.5.2. Veil 4.3, which Sable 2.0.6 carries, has no spot light, so there a spot is still an
  area light no wider than a point at its place, its angle the outer cone, which keeps full strength only straight along
  the aim, as it has no inner cone: a spot looks narrower. Either takes Veil's occlusion unless it lies inside a solid
  block, as a point does, and the status's pass says which Veil draws (`Veil 4.4.2, spot lights as cones`). Seen on
  1.21.1 NeoForge, a red spot light of reach 6 hung three blocks over the pad, read 0.05, 0.6, 1.1, 1.6, 2.1 and 2.6
  blocks from the spot under it in a cone of 30 and 40 degrees: Veil 4.4.2 +23, +22, +18, +14, +5, 0, our renderer +92,
  +86, +76, +62, +26, 0, the same pool a quarter as bright; Veil 4.3.2 +23, +17, +9, +3, +1, 0. In the `spot` check's
  cone of 10 and 20 degrees, 0.05 to 1.3 blocks out, Veil 4.4.2 reads +23, +23, +20, +10, +1, 0 against ours +92, +90,
  +84, +49, +7, 0; `spot`, `walls` and `mounted` failed under `--backend veil` on brightness alone.
  Brightness, since 16 November 2026: Veil's light falls off as (1 - d/R)^3, ours as (1 - s)^2 / (1 + s), and Veil adds
  it times the surface's colour where ours screens it in. Each light stays one of Veil's, the light's reach its radius,
  handed 3.6 times its intensity, which reads as ours half way to the reach, and 1.1 times that again for white
  concrete's colour; a segment's points are dimmed by how much they overlap half the reach beside its middle; an area
  light drawn from behind its strip reaches that much farther (at most 0.4 of the reach) and is brighter by the cube of
  the ratio, so straight out of its facing it falls off from the strip. Two of Veil's lights at one place, one of them
  negative, matched our falloff to within 0.006 of the light's strength at 1.7 times Veil's cost (64 lights +7.2 ms
  against +4.3); the owner chose the cost. So one light reads brighter than ours nearer than half its reach (1.3 times
  at 0.4 of it, 1.8 at a quarter, 3.6 at the light) and dimmer farther (0.77 at 0.6, 0.56 at 0.7, 0.36 at 0.8), and
  never past it. Read on 1.21.1 NeoForge, ours in brackets: a red point of reach 3, 1.5 blocks up, 0.05 to 2.6 blocks
  out, +85 +65 +34 +11 +2 0 (+88 +72 +44 +20 +5 0); one of reach 6, 3 up, out to 3.6, +89 +83 +70 +53 +37 +23 +13 +6
  (+91 +86 +76 +62 +48 +34 +22 +12); the spot above +89 +83 +71 +55 +22 +1 under 4.4.2 (+91 +86 +76 +61 +27 +1), +86
  +66 +36 +13 +2 0 under 4.3.2; the segment check's segment 129, 147, 129 (91, 120, 91); a strip of reach 3 a block up
  facing down +164 +157 +99 +45 +15 +3 (+141 +109 +63 +29 +9 +1); a strip lying on the pad, 0.35 to 2.1 blocks out,
  +150 +121 +61 +25 +7 (+148 +116 +57 +25 +9). Veil's shading still differs: a surface turned away from a point keeps
  0.4/1.4 of its light (the top of `mounted`'s lamp glows), and an area light shines half way round behind its plane
  (a strip a block up facing up lights the pad under it +81 a little aside, ours 0). The `spot` check fails under
  `--backend veil` on its control alone, the point 2.5 blocks beside +14 (ours +24); the other checks hold with both
  Veils (docs/checks.md). The cost is Veil's own as before: by the frame time with 4.3.2, shadows off and other
  sessions' clients running, 16, 64 and 256 lights from 48 blocks up +1.8, +3.6 and +8.1 ms over no backend.

## 6. Testing

- **Unit tests**: the registry (handles, dead handles, leases, clearing on leaving, lights given in a Sable ship's plot
  drawn where it shows them, each kind of light as backends are handed it, the blocks lights stand in for), the
  game's light without such blocks and as the client keeps it, ranking and culling, the colour parser,
  packing sizes against the shader's uniform block, the api jar free of Minecraft, groups' shadows, the occlusion grid
  (addressing, rows, its window and reading budget, slots reused, bits flipped, chunks, the changes each slot notes), a
  Sable ship's grid as kept (addressing in plot coordinates, bits flipped, change counts, the caps), the visibility
  volumes (a wall's shadow, a pillar's as wide as it hides, a lamp's and a strip's own block, a light near a face, the
  clear box, the box test against the march, entries, the budget, working out again, forgetting, the texture's shelves),
  ships' shadows (each light's ship, a light aboard waiting, the ship entry's matrix 20 million blocks out, ship volumes
  kept or worked out again as the ship moves, the cap of 128 entries), and where Veil's backend draws a strip from,
  clear of solid blocks.
- **Server boots** of every node: start, stop, no Luminel error.
- **Blockpilot**: custom commands (`luminel:status`, `luminel:light add|move|remove|clear`, `luminel:lights`,
  `luminel:grid`, `luminel:backend auto|none|depth`) in a development source set, reached behind a mod-loaded check;
  smoke checks (loads, in a world, a light colours a white floor: its redness rises, a spot beyond its reach does
  not, removed it returns) on every node, with the backend forced to none as the negative control; a spot light
  lighting the pad within its cone and nowhere else (`spot`), seen to fail without the cone; and, where shadows are
  drawn, a wall keeping a light off the pad behind it (`walls`) and a light's own block shadowing nothing round it
  (`mounted`), each seen to fail without the shadows it checks; a light-blue strip standing in for its blocks' game
  light leaving the pad beside it blue (`stand-in`), which the same strip not standing in fails in the same play
  (blueness +21 where 50 is asked), a warm-white one leaving it as warm as the game's light did (`stand-in-warm`),
  and the light-blue one giving its blocks' warm light back as it fades out, removed (`stand-in-fade`), which letting
  the blocks go at once fails; a strip flush in a corner lighting both surfaces beside it brightest at the strip
  (`corner`), each seen to fail before its fix; with Sable (`--mods sable`), a light at a block of a
  ship's plot lighting the ship's deck where it is, and where it has been moved to (`ship-light`), seen to fail
  without the placement of lights aboard, a light in a closed cabin aboard leaving the pad outside dark, turned or not
  (`ship-cabin`), and a ship's table shadowing the pad under a light over it, its shadow going with the table
  (`ship-roof`), both seen to fail with ships' shadows held off (`--ship-shadows off`); and the debugging commands
  naming a light below the backend's cap as such, read from the client's log (`debug`).
- **Renderers and shader packs**: Sodium on every node; Iris with Complementary Reimagined per Iris line; BSL,
  Photon, Sildur's Vibrant and MakeUp on one node; downloads pinned and checked against Modrinth's hashes, never in
  git (`tools/renderers.mjs`, `tools/playtest.mjs --renderer`), recorded in `docs/checks.md`. NeoForge's development
  validation layer crashes Sodium, so Sodium runs set `enableB3DValidationLayer=false`.

## 7. Order of work (night of 14 November 2026)

1. Rename to Luminel (done).
2. Ten-node build, platform layer, metadata, audit, server boots, CI.
3. API hardening as section 3, the api jar, unit tests, local Maven.
4. Blockpilot commands and the smoke on 1.21.11.
5. Renderer on every tree: 1.21.11 and 26.x first, then 1.21.1, where Veil's backend comes too: the same scenes
   drawn by both, side by side, with their cost, for the owner to compare (his ask, 14 November).
6. The renderer and shader-pack matrix.
7. Performance: light volumes, culling, measured before and after.
8. Docs and the morning report, saying plainly what was not verified.

Cut first if time runs short: performance work (keep the measurements), packs beyond Complementary. Never cut: ten
nodes building, server boots, a smoke on every node, a review before every commit, no release.

## 8. Block lights from resource packs (16 November 2026)

Most lamp blocks have no block entity, so a mod had to add a ticking one to give a lamp a Luminel light, and a
resource pack or modpack could not colour vanilla's or another mod's glowing blocks at all. Players' other light mods
read such lights from data, and Bedrock gives blocks coloured point lights through `local_lighting.json`. So blocks
get lights from data too. The Java API is untouched; a hook for mods to list blocks in code can come later.

- **Nothing by default.** Luminel lists no block. A player who has it because another mod needs it sees no change.
  The jar carries a resource pack, "Luminel: coloured vanilla lights" (`resourcepacks/coloured_vanilla_lights`), which
  each loader offers as a built-in pack, off until turned on: torches, lanterns, glowstone, sea lanterns, lit redstone
  lamps and copper bulbs, candles, froglights, end rods, fire, campfires, furnaces, amethyst, beacons, portals and a
  few more. Lava is left out: it fills caves, and only the nearest of it would be lit.
- **The format** (`docs/light-files.md`, format 1) is Bedrock's shape, a map from block id to `light_color` and
  `light_type`, so its entries paste in, with what a block needs beyond a colour: tags, `when` on block-state
  properties, `reach` (the state's own light level unless written, so unlit states need no condition), `intensity`,
  where in the block the light is (`at`), a second end for a rod (`to`), a `facing`, `rotate_by` a facing or axis
  property, and `stand_in`, on by default: the light stands in for the block's game light, so the block's warm light
  turns the pack's colour. One light a state. A block's own entry beats a tag's; between files the higher `priority`
  wins, then the file id; `[]` takes a light away. Files are `assets/<namespace>/luminel/lights/*.json`, read
  with the game's resources, so F3+T reads them again. A mistake is logged with file and line and costs its own light
  only; unknown keys are logged and passed over, so a later format can add keys; ids naming no block here are only
  counted, as a pack serving several versions or optional mods must list them.
- **Finding the blocks.** `render/BlockLightSections` keeps its own slots over the window of 8 by 8 by 8 sections the
  grids use (`SectionWindow`), read nearest first within its budget. A section whose palette holds no listed state is
  passed without a look at its blocks. It is read again when a block changes in a section that holds listed blocks
  (or to a listed state), when its chunk arrives, and in turn, one a frame, as the grids' safety net. A solid block
  shut in by solid blocks within its section gets no light. Blocks side by side along x that share a point light are
  one segment light, which stands in for every block it passes through, so a lit floor is a light a row.
- **Placing.** The lights go through the public API as the owner `luminel-blocks` (an owner's id takes no colon), a
  group a section, each light by its handle, so a change in a section touches only the lights that changed. The groups
  rank low, so among the lights in view a mod's rank first (one out of view still ranks below a block light in
  view). At most 1,024 are placed, the nearest sections' first (a section's nearest where it gets only some), chosen
  again when the blocks found change, or the camera has moved four blocks while more are found than placed, those no
  longer wanted taken away before any is placed; the registry's own cap of 4,096, past which it sets the farthest
  aside, is never reached.
  1,024 is four times what a backend draws, so those in sight are placed however the camera turns, and each frame's
  ranking stays a quarter of what the cap would let it be. Nothing is kept or read while no pack lists a block or no
  backend draws, so under a shader pack that draws no lights there are none.
- **Bounds.** 0.3 ms a frame for reading and placing together (a section being read, or sixteen lights being placed,
  may run past it); 256 lights kept of a section, so 512 slots hold at most 131,072 entries of 12 bytes and a record.
- **Not done.** Blocks aboard Sable's ships; particles (items and entities came with 9); a Java hook; a block lit
  only by a tag the server sends later than the level (tags are read as a state is first met, and forgotten with the
  level).
- **Cost, measured** on 1.21.11 NeoForge, a flat world at midnight, a square field of lanterns side by side on the
  ground seen whole from 45 blocks up, frame rate unlimited, the built-in pack off and on, two rounds each, with other
  agents' clients running on the same GPU throughout, so the frame times are rough. Without the pack nothing changes:
  about 1,050 frames a second with the pack off or on over bare ground, and 0.001 ms a frame for the search. 100
  lanterns (20 lights): the pass 1.6 and 1.7 ms by its timer, the frame from 0.9 to 4.5 ms. 1,024 lanterns (96
  lights): the pass 3.9 and 4.0 ms, the frame 0.9 to 5.0 ms. 4,096 lanterns (320 lights placed, 256 drawn): the pass
  8.7 ms twice, the frame from between 1.1 and 3.4 ms to 10 ms. Finding and placing took 0.001 to 0.005 ms a frame
  on average and 0.03 to 0.06 ms at most once the window was read. This is the worst kind of scene: every pixel within
  reach of dozens of lights of reach 15, each standing in. Before runs of blocks were lit as one segment, a light a
  block, the same fields read 10 ms for 100 lanterns and 17 to 19 ms for 1,024 (256 drawn), though with the game's
  idle cap holding it to ten frames a second. A village or a fortress, lights far apart, was not measured.
- **Played** (`block-lights`, with the smoke checks) on 1.21.11, 26.3 and 1.21.1 NeoForge and 1.21.11 and 1.21.1
  Fabric: the pad beside a soul lantern read its blue over its red at -7, 6, -3, -6 and -3 without the pack and 91,
  95, 78, 92 and 78 with it; the outranking pack's red raised its redness by 32 to 42, and its file changed to blue
  and read again gave 95 to 113. The first frame after a pack is turned on spent 2 to 8 ms, once, which was not
  traced; frames after it stayed under 0.06 ms. Whether the game's pack screen shows the built-in pack as made for
  another version was not looked at: one `pack.mcmeta` serves 1.21.1 to 26.3 by naming both the old and the new range
  of formats, and no log complained.

## 9. Item and entity lights from resource packs (16 November 2026)

Light that moves is what players install LambDynamicLights for: a torch in the hand, a blaze, a glow squid, a burning
zombie, a dropped lantern. It raises the game's own block light round them, white, and shows under any shader pack.
Luminel had block lights from data (8) but nothing that moves without a mod's code. Now the same files list items and
entities. The Java API is untouched.

- **One family of files.** `assets/<namespace>/luminel/lights/*.json` (`docs/light-files.md`, still format 1) holds
  any of `luminel:block_lights`, `luminel:item_lights` and `luminel:entity_lights`, with the conventions of 8: ids and
  `#tags`, one light or a list, `[]` for none, `priority` between files, mistakes logged with pack, file and line,
  read with the game's resources. The code moved from `blocks/` to `lightfiles/` with it.
- **An item's light** shows while a living entity holds it in either hand and while it lies dropped. Its `reach` is
  the light level of the item's block unless written, as LambDynamicLights does it, so a pack's glowing block needs
  only a colour. **An entity's light** needs a `reach`; `"*"` is every entity without an entry, for burning ones.
  `when` holds conditions on the entity or holder, `on_fire`, `in_water` and `glowing`: enough for a torch that goes
  out under water and a zombie on fire, each one call on the entity, and a later format can add names. An entity
  gets one light, the farther reaching of its own and what it holds, as LambDynamicLights takes the higher
  luminance: two lights a mob would double the cost for a brighter pool nobody asked for. Not done: `at` for held
  items (the light sits at 0.6 of the holder's height, not in the hand, which would need the body's turn each
  frame), item frames, armour, display entities, projectiles' thrown items, a luminance that changes (a creeper
  swelling, a magma cube's squish).
- **LambDynamicLights' files are read, when a light file says so.** `"luminel:dynamiclights": { "light_color": ... }`
  has every `dynamiclights/item/*.json` and `entity/*.json` of the packs in use read and lit in that colour, behind
  every light file's own entries. For: mods and packs already ship these files, so their torches and mobs light up
  the day a player turns Luminel's pack on, with no work by their authors. Against: the files hold no colour, so all
  of it is one warm white; their `match` is the game's item and entity predicates and their luminances are code, of
  which Luminel reads the plain part (ids, a tag, a number, `block_self`, the two water-sensitive kinds, `wet` counted
  only under water, not in rain) and passes the rest over, counted in the log; and reading them unasked would break
  "nothing by default", a mod's file lighting things for a player who never chose it. So it is a pack's choice, and
  the built-in pack makes it.
- **Following the entity.** Each lit entity has a group of its own that follows a pose, the entity's position at the
  frame's partial tick, with the light at the group's origin. The engine's smoothing eases only colour and
  intensity, never place, so the choice was a pose or setting every light every frame; a pose costs one call and
  one matrix a group a frame, makes no garbage but the game's own `Vec3`, and is what the guide tells mods to do.
  The entities are looked at once a client tick, not a frame: what they hold changes by ticks.
- **Bounds.** Entities within 64 blocks of the camera are looked at each tick, at most 2,048, found by the level's
  own search of the box round the camera (`Level.getEntities` with a cap, into a list kept from tick to tick, so
  nothing is made an entity), which walks only the sections of that box: taking the first 2,048 of all the level's
  entities, as at first, left new ones near the camera unlit in a crowded level. The nearest 128 found lit are
  placed, as the owner `luminel-entities`, at low priority like block lights. Nothing is looked at while no pack
  lists an item or entity or no backend draws.
- **Shadows: the nearest four.** A light that moves an eighth of a block has its visibility volume worked out again,
  within the millisecond a frame all volumes share. Measured (below): a volume of reach 14 among walls takes about
  0.9 ms, so four lights that never stop moving fill a third to half of the budget at 60 frames a second, and
  sixteen fill all of it, every frame, which leaves every other light's shadows waiting behind them. Lights that
  mostly stand, as mobs do, cost far less: 128 wandering chickens of reach 8, all with shadows, 0.05 ms. So the
  nearest four cast shadows, where a wall between the player and a torch is seen, and the rest shine through walls,
  as LambDynamicLights' light does not but Luminel's unshadowed lights do. A light keeps its shadows until it falls
  two places past the fourth, and one that gains or loses them is placed anew in another group, so the two
  cross-fade over three ticks: a light given shadows in place is hidden until its first volume is ready, a blink.
  Shadows off for all was the alternative; a torch carried through a doorway lighting the next room is the first
  thing a player would see.
- **With LambDynamicLights installed too** both light what both list: its white in the game's light, Luminel's
  colour over it, brighter and paler than either. Luminel cannot stand in for that light: a stand-in takes out the
  share of block light the game's light engine holds, and LambDynamicLights adds its light as chunks are meshed,
  outside the engine. Turning its entity lights off from outside means writing its settings. So Luminel warns once
  a load, naming the mod (`lambdynlights`, `sodiumdynamiclights`, `ryoamiclights`), and the page says to turn one
  off. Nothing is lit until the player turns a pack on, so they meet this by their own choice.
- **The built-in pack** gains `lights/items_and_entities.json`: the torches (out under water), lanterns, glowstone,
  sea lantern, shroomlight, froglights, end rod, campfires, beacon, conduit, crying obsidian, magma block, glow
  lichen, sea pickle, amethyst cluster, lava bucket, fire charge, blaze rod and powder, glowstone dust, glow
  berries, glow ink sac, prismarine crystals, spectral arrow, nether star and end crystal as items; blaze, glow
  squid, magma cube, allay, spectral arrow, the fireballs, wither skull, firework rocket, end crystal and every
  burning entity; and LambDynamicLights' files in warm white. Still off by default.
- **Cost, measured** on 1.21.11 NeoForge, a flat world at midnight seen from 38 blocks up, chickens given a light of
  reach 8 by a pack, in a square three blocks apart; other agents' clients ran on the same GPU throughout, so frame
  times are rough. Nothing lit, the pack off or on: 0.9 ms a frame both, the look 0.000 ms. 16, 64 and 128 standing,
  no shadows: the pass 0.29, 0.70 and 1.19 ms by its timer, the frame 1.3, 3.0 and 3.2 ms; wandering the same (0.41,
  0.64, 1.19). The look took 0.001 to 0.003 ms a frame on average and 0.07 at most with 128 lit. Among walls three
  high every five blocks, wandering, all 128 with shadows: volumes 0.05 ms a frame, 0.37 at most. Bats of reach 14
  under a glass roof among those walls, held to 60 frames a second, about 100 staying near: no shadows, volumes
  nothing and the pass 4.5 ms; four with shadows, volumes 0.34 to 0.51 ms a frame and 1.05 at most; sixteen, 1.01 ms
  every frame, the budget. 4,096 armour stands on one spot, which the game itself drew at 1.4 seconds a frame: the
  look 0.25 ms, which is why it stops at 2,048.
- **Played** (`entity-lights`, with the smoke checks, `block-lights`, `own-glow` and `quiet`) on 1.21.11, 26.3 and
  1.21.1 NeoForge and 1.21.11 Fabric; the readings are in docs/checks.md. Under `--backend none` every reading is 0
  and the check fails. Not played: 26.1.2 and 26.2, the other Fabric nodes, Sodium, a shader pack, Sable; with
  LambDynamicLights installed (its files' shapes are in the unit tests, from its source, and the warning was not seen
  in a game); a wall between a lit entity and the floor; a projectile in flight; whether a light keeps up with a
  sprinting player frame by frame, which rests on the pose reading the entity's own interpolated position.
