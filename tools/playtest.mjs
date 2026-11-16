#!/usr/bin/env node
// Plays Luminel in its dev client through Blockpilot (github.com/sparten11740/mc-blockpilot), a client mod that lets a
// script drive the game and read back what it drew, and says what held. In development runs Luminel gives Blockpilot
// commands of its own (src/playtest): luminel:light places lights by names the script chooses, through the public API,
// luminel:status says which backend draws and how, and luminel:backend holds the backend's pick for a negative
// control. The checks of light measure what a light does to the picture with Blockpilot's pixels, on a white concrete
// pad at midnight, seen from straight above so that no sky is in it.
//
//   node tools/playtest.mjs [--node <node> | --nodes all] [--smoke] [--keep] [--backend <id>]
//     [--renderer <setup>] [--mods <mod,...>] [--ship-shadows off] [--shots <folder>] [--blockpilot-jar <jar>]
//     [--list] [check...]
//
// --node names the node to play (default the checked-in node); --nodes all plays every node Blockpilot has a jar for,
// one after another. --smoke plays only the smoke checks, which say a node starts and draws light at all; naming checks
// plays only those. With no dev client of the node running, one is started (./gradlew :luminel:<node>:runClient with
// Blockpilot's release, or with the jar --blockpilot-jar names, to try one built locally) and closed again at the end,
// unless --keep. --backend holds the backend's pick to the one of that id for the whole run, as luminel:backend does:
// under --backend none the checks of light must fail wherever a renderer could draw. Under a renderer or shader pack
// where nothing can draw (luminel:status says none is available), the lights check expects nothing drawn instead, and
// the checks of light say they were skipped; in a plain run every tree's renderer draws, so there they fail. --renderer
// plays under a renderer or shader pack as players run them, a setup of tools/renderers.mjs (sodium, embeddium,
// iris:complementary, ...): its pinned builds are put into the node's run folder for the run, which starts a client of
// its own, and taken out again once it has closed. Under a shader pack no light is drawn by default: the packs check
// plays that default, and every other check asks for the lights under the pack (luminel:shaderpacks draw), so it reads
// them over the pack's picture; but a pack declaring Luminel's contract (docs/shader-packs.md) draws them itself, which
// the contract, fog and bloom checks read under the test pack (iris:luminel-test), its fog and bloom seen to act on the
// lights, and under the packs Luminel for Shader Packs patches (iris:photon+luminel, iris:makeup+luminel), whose bloom
// they leave be. --mods brings other mods tools/renderers.mjs pins into the run the same way, beside any renderer:
// sable, whose ships the ship checks build (skipped without it), create, whose contraption the contraption check
// builds (skipped without it), or veil, Veil 4.4 alone, whose spot lights --backend
// veil draws with. --ship-shadows off holds the shadows of Sable's ships off for the whole run, as luminel:shipshadows
// does: under it the checks of a ship's shadow must fail.
// --shots keeps a screenshot of each lit scene in a folder, named for the node, setup and scene: the pad under a red
// light and a blue, the spot light's pool, the room, the wall's shadow with shadows on and off, the strips on and by
// the wall, lights standing in, a mod's glow, the debug overlay, ships, a contraption, and vanilla's glowing blocks and
// mobs with the built-in pack off and on. The checks play in a fresh flat world, made for them and deleted again once
// every check held; a failed run leaves it to be looked at. The exit code is 0 when every check held or was skipped, 1
// when one failed, and 2 when a game could not be started or reached.
import { spawn, spawnSync } from "node:child_process";
import { copyFileSync, existsSync, mkdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { basename, join, resolve } from "node:path";
import { answers, GameGone, launcher, must, REPLY_SECONDS, send } from "./blockpilot.mjs";
import { checkedIn, CLIENT_STARTED, nodeProperties, nodes, ROOT, runDir, treeProperties } from "./nodes.mjs";
import { clearRenderer, described, otherModsOn, prepareRenderer, rendererLeft, setupOn } from "./renderers.mjs";

// The Blockpilot release the dev clients run, from its GitHub releases (see luminel/blockpilot.gradle.kts), as
// luminel/gradle.properties pins it for the play tests' commands too.
const BLOCKPILOT_VERSION = treeProperties().blockpilot_release;
// The test world the checks play in, made afresh for each run.
const WORLD = "luminel-test";
// How long a client may take to start, and a world to be made or left, in seconds.
const START_SECONDS = 600;
const WORLD_SECONDS = 120;
// How long a client told to quit may take to close, in seconds, before what a renderer run put in is taken out.
const QUIT_SECONDS = 60;
// The time of day the checks of light play at, midnight, in ticks, and what 26.3 answers when the clock shows it
// already.
const MIDNIGHT = 18000;
const ALREADY_SET = "is already set to";
// Where the checks' pad lies, in blocks north of where the player starts (past the grid the cap check lays round the
// player, with its reach), and how far it stretches each way from its centre.
const PAD_NORTH = 24;
const PAD_HALF = 8;
// How high over the pad the camera hangs looking straight down, in blocks: every spot the checks read, at most six
// blocks from the pad's centre, is in the picture.
const CAMERA_HEIGHT = 10;
// A test light: how high over the pad it hangs and how far it reaches, in blocks.
const LIGHT_HEIGHT = 1.5;
const LIGHT_REACH = 3;
// How far from a light's spot a control spot lies, in blocks: past the light's reach.
const CONTROL_OFF = 5;
// The blocks a chunk spans, by which the game's render distance counts.
const CHUNK = 16;
// How far each spot read reaches to each side, in blocks.
const SPOT = 0.3;
// How far over the pad's surface a spot is named, in blocks: Blockpilot takes a whole coordinate for a block's centre.
const SURFACE = 0.01;
// How much a light must raise its own colour at its spot, 0-255 of that channel over the mean of the other two; and
// the most a spot past its reach, or its spot once it is gone, may move.
const LIT = 40;
const STILL = 5;
// How long to wait after each change before reading the picture: a light fades in and out over three ticks and the
// renderer's uniforms go through a three-deep ring, so at least ten frames, which 20 ticks give from 10 frames a
// second up.
const SETTLE = "20t";
// A light moved: how far each side of the pad's centre it is first and then, in blocks, beyond each other's reach.
const MOVE_OFF = 3;
// A removed light's fade: how many ticks it is sampled for once removed, a tick apart, and by which it must be gone
// (it fades over three); and the share of its tint a sample must keep, more than none and less than all, to be seen
// between, so that the light is seen to fade rather than pop.
const FADE_SAMPLES = 8;
const FADE_GONE_BY = 6;
const FADE_BETWEEN = [0.15, 0.85];
// The glow check: how high over the pad a mod's glow lies, in blocks, over the spots read; how red it must show alone;
// and how far over the redder of the glow alone and the light alone a sample may read as the two cross.
const GLOW_HEIGHT = 0.02;
const GLOW_SEEN = 20;
const GLOW_OVER = 6;
// The smooth check: how long the frames are watched once a light is recoloured, long enough for the tick's keyframe and
// the tick it is eased over, with a frame after it at ten frames a second; the share of the way from the old colour to
// the new a frame's colour must lie strictly within to count as part-way; how far a part-way frame's share may stray
// from its partial tick, which it eases by, a channel's rounding to a whole 255th among it; how many rounds at most set
// the light from red to blue and back, each change watched, until a frame part-way is seen; and over how many ticks the
// rounds' changes are spread. A change is eased over the tick after it, so only a frame within that tick shows it
// part-way. At fewer frames than ticks the game runs its ticks in a batch before each frame (two at its least frame
// cap, ten a second), and a script's first step lands on a batch's first tick, whose change the batch's next tick
// finishes before any frame is drawn; so each round waits a tick more before its changes than the last, up to two.
const WATCH = "5t";
const PART_WAY = [0.05, 0.95];
const EASED_WITHIN = 0.02;
const SMOOTH_ROUNDS = 6;
const SMOOTH_SPREAD = 3;
// Its light's two colours, rrggbb, pure red and pure blue, so that a frame's blue share is how far it was eased.
const SMOOTH_RED = "ff0000";
const SMOOTH_BLUE = "0000ff";
// A segment light: half its length, how high over the pad it runs, and how far it reaches, in blocks. A point light
// at its middle with this reach would not reach the pad under its ends.
const SEGMENT_HALF = 3;
const SEGMENT_HEIGHT = 1;
const SEGMENT_REACH = 2.5;
// How far past a segment's end, and beside its middle, its control spots lie, in blocks.
const SEGMENT_BEYOND = 3;
const SEGMENT_BESIDE = 4;
// The spot check's light, hung higher than the others and reaching farther, so that a light without a cone lights the
// pad beside the spot under it clearly: its height and reach in blocks, its inner and outer cones in degrees from its
// aim (lighting a disc about two blocks across round the spot under it), how far east of the centre the spot beside
// lies, within its reach but some 40 degrees from its aim, and how much a light without a cone must tint that spot
// there for the spot light's leaving it be to mean anything.
const SPOT_HEIGHT = 3;
const SPOT_REACH = 6;
const SPOT_CONE = [10, 20];
const SPOT_BESIDE = 2.5;
const BESIDE_LIT = 20;
// Under a pack drawing the lights whose bloom carries a pool past its edge, the most of what the point light gives the
// spot beside that the spot light may leave there: its pool's bloom, where the light drawn without its cone gives it
// all.
const SPOT_BLOOM_SHARE = 0.25;
// The overlap check: how many lights of one colour hang together over the pad's centre, enough that adding them would
// clip every channel to 255; and the least a channel may read below 255 under them, 0-255.
const STACKED = 3;
const HEADROOM = 5;
// The strength check: the least share of what a red light adds to the red of the closed room's white floor, which the
// night leaves near black, that it must add to the moonlit pad's: grown, the pad keeps 91% of it on every tree (+100
// against +110), white concrete's own faint blue taken on (its red 0.81 against its blue 0.84); screened alone, filling
// only the three quarters of the pad's red the moonlight leaves, it would keep less than 80%.
const KEEPS_ON_GREY = 0.85;
// The surface check: how far west of the pad's centre its red light over lime wool hangs and how far east its red
// light over black concrete, the pad's own light hanging over its centre between them; how far each patch stretches
// each way from the spot under its light, in blocks; and the most of what the light adds to the pad's red that it may
// add to the lime's redness, and to the black concrete's red.
const SURFACE_OFF = 3;
const PATCH_HALF = 1;
const LIME_KEEPS = 0.7;
const BLACK_KEEPS = 0.35;
// The cap check's grid: how many lights it places past the backend's cap, their spacing and reach in blocks, small
// enough that the grid round the player lights nothing of the pad.
const CAP_EXTRA = 44;
const CAP_SPACING = 1;
const CAP_REACH = 4;
// The sight check's grid, as many lights as the cap check's: how far over the camera the player's feet are put to
// place it round their eye, and its spacing and reach in blocks, so that it lies wholly over the camera, out of its
// sight looking straight down, and each of its lights, nearer the camera than the light over the pad and reaching
// farther, outranks that light by what it adds to the picture.
const SIGHT_ABOVE = 4;
const SIGHT_SPACING = 0.5;
const SIGHT_REACH = 3.5;
// The debug check's light, nearly black so that it adds least of all, so far under the camera that it is the light
// nearest it, and its reach in blocks; and the owner the script's lights are placed as.
const DIM = "010101";
const DIM_BELOW = 0.5;
const DIM_REACH = 0.5;
const SCRIPT_OWNER = "luminel-test";
// What the game's log puts before each chat line.
const CHAT = "[CHAT] ";
// The room check's closed room: how far south of where the player starts its centre lies, in blocks, clear of the pad
// and of the cap check's grid; how far its white floor stretches each way from its centre, and how high it is inside.
const ROOM_SOUTH = 24;
const ROOM_HALF = 4;
const ROOM_HEIGHT = 6;
// Its red light hangs so far west of its centre and its blue so far east, in blocks, beyond each other's reach; its
// control spot lies so far south of its centre, past both reaches and still in the camera's picture.
const ROOM_LIGHT_OFF = 2.5;
const ROOM_CONTROL_OFF = 2;
// How high over the room's floor the camera that reads it hangs, looking straight down, in blocks: under its ceiling.
const ROOM_CAMERA_HEIGHT = 5.5;
// The checks of light inside a shader pack that declares Luminel's contract (docs/shader-packs.md), under the test pack
// (iris:luminel-test) with its fog and bloom, or a pack patched for it: the backend that draws then; how high over the
// pad the camera hangs for the far look at a red pool, as a share of the render distance, where every pack's distance
// fog has closed in (the test pack's from 16 blocks, Photon's and MakeUp's only near the edge of what is drawn), and
// the most of its near tint the pool may keep there (drawn over the pack's picture it keeps it whole); how far east of
// a red light's spot the bloom check reads the pad, past the light's reach (it lights 2.6 blocks of the pad round its
// spot), and the least the pack's bloom must raise that spot's redness.
const INSIDE_PACK = "shaderpack";
const FOG_SHARE = 0.99;
const FOGGED_KEEPS = 0.5;
const BLOOM_OFF = 3;
const SPILLED = 8;
// The timer check reads the pass's time as docs/plan.md 5 measures its cost: a grid of lights round the player at eye
// height, so many blocks apart and of such a reach, seen from so many blocks over them, first one light and then many,
// each read once its times have come in for so long (a light fades in over three ticks). One light's pass, about 0.05
// ms on 1.21.1, is within the timer's error of nothing, so it may read a little below zero, by no more than so many
// milliseconds (it read as low as -0.024 settled, -0.17 before the timer settled the GPU); the many lights' pass must
// read at least so many milliseconds more than the one's (64 lights cost 0.3 to 1 ms by the plan's table).
const TIMER_SPACING = 4;
const TIMER_REACH = 8;
const TIMER_MANY = 64;
const TIMER_HEIGHT = 48;
const EYE_HEIGHT = 1.62;
const TIMER_SETTLE = "100t";
const TIMER_ERROR_MS = 0.05;
const TIMER_MORE_MS = 0.2;

// How this run plays, as its options set it: the folder lit scenes are photographed into (or null), the setup of
// tools/renderers.mjs it is played under, or plain for none, the other mods it pins that the run brings, and whether
// the shadows of Sable's ships are drawn (on) or held off (off).
const PLAIN = "plain";
const RUN = { shots: null, setup: PLAIN, mods: [], shipShadows: "on" };

const failures = [];
const skipped = [];

/** Records a check's outcome and prints it, with what was seen. */
function expect(held, what, seen = "") {
  console.log(`  ${held ? "ok  " : "FAIL"} ${what}${seen ? `: ${seen}` : ""}`);
  if (!held) {
    failures.push(what);
  }
}

/** Records a check that could not play its part here and why, which is not a failure. */
function skip(what, why, seen = "") {
  console.log(`  skip ${what}: skipped: ${why}${seen ? ` (${seen})` : ""}`);
  skipped.push(`${what}: ${why}`);
}

/** The nodes Blockpilot has a jar for: those marked `blockpilot=true` in their gradle.properties. */
function blockpilotNodes() {
  return nodes().filter((node) => nodeProperties(node).blockpilot === "true");
}

/**
 * Whether a child process still runs. This script blocks Node's event loop, so a child that has exited is never reaped:
 * it stays a zombie, which still answers a signal, and only ps tells the two apart.
 */
function alive(pid) {
  const { stdout } = spawnSync("ps", ["-o", "stat=", "-p", String(pid)], { encoding: "utf8" });
  return stdout === null || (stdout.trim() !== "" && !stdout.trim().startsWith("Z"));
}

/** Starts a node's dev client with Blockpilot, as its Gradle properties ask, unless one answers; whether it did. */
function reachGame(node, clientProperties) {
  if (answers(node)) {
    return false;
  }
  console.log(`  starting ${node}'s dev client`);
  if (process.platform === "darwin") {
    // With the display asleep a window cannot open, so keep it awake while the client runs.
    spawn("caffeinate", ["-u", "-t", "3600"], { detached: true, stdio: "ignore" }).unref();
  }
  const gradle = spawn("./gradlew", [`:luminel:${node}:runClient`, ...clientProperties, "--console=plain"],
    { cwd: ROOT, detached: true, stdio: "ignore" });
  gradle.unref();
  const deadline = Date.now() + START_SECONDS * 1000;
  while (Date.now() < deadline) {
    spawnSync("sleep", ["5"]);
    if (!alive(gradle.pid)) {
      throw new GameGone(`${node}'s dev client closed as it started: `
        + `run ./gradlew :luminel:${node}:runClient to see why`);
    }
    const ready = existsSync(launcher(node))
      && spawnSync(launcher(node), ["--json", "--wait-ready", "5", "status"], { encoding: "utf8" }).status === 0;
    if (ready) {
      return true;
    }
  }
  throw new GameGone(`${node}'s dev client did not come up within ${START_SECONDS} s`);
}

/**
 * A fresh flat world, the player standing in it, with the chunks in view arrived, at midnight with the daylight cycle
 * and mob spawning off (the rules' names changed in 1.21.11, so both are tried): bats, which spawn in the dark even in
 * peaceful, would otherwise fly through the pictures the checks read. A world already open is saved and left first.
 * Where the player stands in it: where every check starts.
 */
function freshWorld(node) {
  send(node, "?leave", WORLD_SECONDS);
  send(node, `?delete world ${WORLD}`);
  must(node, `create world ${WORLD} flat peaceful`, WORLD_SECONDS);
  send(node, "?server gamerule doDaylightCycle false; ?server gamerule advance_time false; "
    + "?server gamerule doMobSpawning false; ?server gamerule spawn_mobs false");
  midnight(node);
  return must(node, `wait 40t; settle timeout=${WORLD_SECONDS}s; status`, WORLD_SECONDS + REPLY_SECONDS).pos;
}

/**
 * Sets midnight on the server, which the client hears of within a second. 26.3 refuses to set the clock to the time it
 * shows already, which is midnight all the same.
 */
function midnight(node) {
  const [reply] = send(node, `server time set ${MIDNIGHT}`);
  if (reply.ok === false && !String(reply.arg).includes(ALREADY_SET)) {
    throw new Error(`midnight could not be set: ${reply.err} ${reply.arg ?? ""}`);
  }
}

/**
 * Puts everything back as every check starts: no test lights, glow or debug overlay, the backend picked as the run
 * asks, the lights drawn under a shader pack where the run has one (the packs check alone plays the setting's
 * default), shadows on and ships' shadows as the run asks, the script's lights smooth, the camera the player's own and
 * the player on the spot they joined the world on, at midnight.
 */
function backToStart(node, [x, y, z], backend) {
  send(node, "?luminel:light clear; ?luminel:glow off; ?cmd luminel debug off; ?camera reset");
  midnight(node);
  must(node, `luminel:backend ${backend}; luminel:shaderpacks draw; luminel:shadows on; `
    + `luminel:shipshadows ${RUN.shipShadows}; luminel:smooth on; server tp @p ${x} ${y} ${z} 0 0; wait 5t`);
}

/** Leaves the test world, and deletes it when every check on the node held. */
function leaveWorld(node, held) {
  send(node, "?leave", WORLD_SECONDS);
  if (held) {
    send(node, `?delete world ${WORLD}`);
  }
}

/**
 * Plays a check from where every check starts: one that throws has failed, but the others still play; only losing the
 * game ends the node.
 */
function runCheck(name, node, start, backend) {
  try {
    backToStart(node, start, backend);
    CHECKS[name].run(node, start);
  } catch (error) {
    if (error instanceof GameGone) {
      throw error;
    }
    expect(false, `${name} could not finish`, error.message);
  }
}

/** Quits a node's client, which saves the world and waits for the game to exit. */
function closeGame(node) {
  try {
    send(node, "quit");
  } catch (error) {
    if (!(error instanceof GameGone)) {
      throw error;
    }
  }
}

// --- The pad ---------------------------------------------------------------------------------------------------------

/** A position as Blockpilot takes it, x,y,z, to a thousandth of a block. */
function pos([x, y, z]) {
  return [x, y, z].map((coordinate) => Number(coordinate.toFixed(3))).join(",");
}

/** The centre of the pad's surface for a check starting there: the player's feet are level with it. */
function padCentre(start) {
  const [x, y, z] = start.map(Math.floor);
  return [x + 0.5, y, z - PAD_NORTH + 0.5];
}

/** A point of the pad's surface so far east and south of its centre, in blocks. */
function onPad([x, y, z], east = 0, south = 0) {
  return [x + east, y, z + south];
}

/** A point so high over a point of the pad, in blocks. */
function over([x, y, z], height) {
  return [x, y + height, z];
}

/**
 * Lays a square of a block level with the ground round a point of its surface, reaching so many blocks each way,
 * unless an earlier check has (the game refuses a fill that changes nothing).
 */
function layPatch(node, at, half, block) {
  const [x, y, z] = at.map(Math.floor);
  send(node, `?server fill ${x - half} ${y - 1} ${z - half} ${x + half} ${y - 1} ${z + half} minecraft:${block}`);
  const laid = must(node, `block ${x},${y - 1},${z}`).id;
  if (laid !== block) {
    throw new Error(`the ground at ${x},${y - 1},${z} is ${laid}, not ${block}`);
  }
}

/** Lays the white concrete pad and hangs the camera over its centre looking straight down; the pad's centre. */
function layPad(node, start) {
  const centre = padCentre(start);
  layPatch(node, centre, PAD_HALF, "white_concrete");
  must(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`);
  return centre;
}

/**
 * Runs a script of steps, if any, waits for the picture to settle, and reads the spots named, each a point of the pad's
 * surface: each one's mean colour by its name.
 */
function read(node, steps, spots) {
  const lifted = Object.fromEntries(Object.entries(spots).map(([name, at]) => [name, over(at, SURFACE)]));
  return readPoints(node, steps, lifted, SPOT);
}

/**
 * Runs a script of steps, if any, waits for the picture to settle, and reads the spots named, each a point in the
 * world as given and as far round it as the radius, in blocks: each one's mean colour by its name.
 */
function readPoints(node, steps, points, radius) {
  const regions = Object.entries(points).map(([name, at]) => `${name}=@${pos(at)}`).join(" ");
  return must(node, `${steps ? `${steps}; ` : ""}wait ${SETTLE}; pixels ${regions} r=${radius}`);
}

/** How much a spot shows a colour's channel ("r" or "b") over the mean of the other two, 0-255. */
function tint(region, channel) {
  const others = ["r", "g", "b"].filter((other) => other !== channel);
  return region[channel] - (region[others[0]] + region[others[1]]) / 2;
}

/** How much a spot's tint in a channel changed from one reading to another. */
function change(before, after, name, channel) {
  return Math.round(tint(after[name], channel) - tint(before[name], channel));
}

/**
 * Keeps a screenshot of what the camera sees now, when the run keeps them: in its folder, named for the node, the
 * renderer and the scene.
 */
function photograph(node, scene) {
  if (!RUN.shots) {
    return;
  }
  const { file } = must(node, "screenshot 1280 hud=off");
  const kept = join(RUN.shots, `${node}-${RUN.setup.replace(":", "-")}-${scene}.png`);
  copyFileSync(file, kept);
  console.log(`    screenshot: ${kept}`);
}

/**
 * Prints what luminel:status says of the drawing now: the backend, the shader pack, whether the lights are drawn under
 * one, and the pass's cost.
 */
function tellStatus(node) {
  const status = must(node, "luminel:status");
  console.log(`    status: backend ${status.backend}, drawing ${status.drawing}, iris ${status.iris}, `
    + `shader pack ${status.shader_pack}, under packs ${status.under_packs}, ${status.pass}`);
}

/** A light's step, as luminel:light takes it: a point light added by that name, of that colour and reach. */
function addLight(name, at, colour, reach = LIGHT_REACH) {
  return `luminel:light add ${name} ${pos(at)} colour=${colour} reach=${reach}`;
}

/**
 * Whether light can be drawn on this node: luminel:status names a backend available, held or not. Where none is, the
 * check is skipped or failed, as {@link noBackend} says, and the caller plays no further.
 */
function drawsHere(node, check) {
  const status = must(node, "luminel:status");
  if (status.available === "none") {
    noBackend(check, status);
    return false;
  }
  return true;
}

/**
 * A check finding no backend available: skipped under a renderer or shader pack, saying so, but failed in a plain run,
 * where every tree's renderer draws.
 */
function noBackend(check, status) {
  const seen = `backend ${status.backend}, drawing ${status.drawing}, available none`;
  if (RUN.setup === PLAIN) {
    expect(false, `${check}: a backend is available in a plain run, as every tree's renderer is`, seen);
  } else {
    skip(check, "no backend draws here", seen);
  }
}

/**
 * Whether Luminel's own renderer shades the light on this node: not where a shader pack declaring Luminel's contract
 * draws the lights itself, in its own lighting, fog and bloom (backend shaderpack). The checks of how the renderer
 * shapes light (a segment's ends, overlapping lights' headroom, strength on a lit surface, the surface's colour, a
 * strip's end wall, cove, corner and housing, a strip on a grey wall, a dim room's texture) judge Luminel's maths,
 * which the pack does not share, so they are skipped there, saying so; the checks of what any backend must do still
 * play.
 */
function ownShadingHere(node, check) {
  if (!drawsHere(node, check)) {
    return false;
  }
  const status = must(node, "luminel:status");
  if (status.backend === INSIDE_PACK) {
    skip(check, "the shader pack shades the lights itself", `backend ${status.backend}`);
    return false;
  }
  return true;
}

// --- Checks ----------------------------------------------------------------------------------------------------------

/** The lines of the node's client's log so far, none where there is no log. */
function logLines(node) {
  const log = join(runDir(node), "logs", "latest.log");
  return existsSync(log) ? readFileSync(log, "utf8").split("\n") : [];
}

/** How far the client's log runs now, for {@link loggedSince} to read only what is logged after. */
function logMark(node) {
  return logLines(node).join("\n").length;
}

/** The lines the client has logged since the mark was taken. */
function loggedSince(node, mark) {
  return logLines(node).join("\n").slice(mark).split("\n");
}

// The game starts with Luminel in it: its client half logs that it started, and the play tests' commands answer.
function checkLoads(node) {
  const line = logLines(node).find((entry) => entry.includes(CLIENT_STARTED));
  const status = must(node, "luminel:status");
  expect(Boolean(line) && typeof status.backend === "string",
    "the game starts with Luminel, whose commands answer for Blockpilot",
    `${line ? line.slice(line.indexOf(CLIENT_STARTED)) : "no line in the log"}; backend ${status.backend}`);
}

/**
 * What the log holds against Luminel's shaders: Veil's lines where it could not write one out again, compile what it
 * wrote or look up a uniform of one (it walks every core shader, on 1.21.1), and Luminel's own of a uniform block Veil
 * would warn of.
 */
const SHADER_COMPLAINTS = [/Couldn't load vanilla shader from luminel:/, /Failed to recompile vanilla shader: luminel:/,
  /Shader luminel:\S+ could not find uniform/, /The light shader \S+ has \S+ in a uniform block/];

// The log holds nothing against Luminel's shaders, played last so that it reads the whole run's log.
function checkQuiet(node) {
  const complaints = logLines(node).filter((entry) => SHADER_COMPLAINTS.some((complaint) => complaint.test(entry)));
  expect(complaints.length === 0, "the log holds nothing against Luminel's shaders, of Veil's or Luminel's own",
    complaints.length ? `${complaints.length} lines, the first: ${complaints[0].trim()}` : "");
}

// A world can be made and played: the player stands in it, alive.
function checkInWorld(node) {
  const status = must(node, "status");
  expect(Array.isArray(status.pos) && status.hp > 0, "a fresh world is joined, the player standing in it",
    status.pos ? status.pos.join(", ") : "");
}

/**
 * A light of that colour, hung over the pad's centre, tints the spot under it in its colour, leaves a spot past its
 * reach as it was, and leaves no tint once it is removed.
 */
function lightsAndGoes(node, colour, centre) {
  const channel = colour === "red" ? "r" : "b";
  const spots = { lit: centre, control: onPad(centre, CONTROL_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight(colour, over(centre, LIGHT_HEIGHT), colour), spots);
  tellStatus(node);
  photograph(node, `pad-${colour}`);
  const gone = read(node, `luminel:light remove ${colour}`, spots);
  const [rise, control, back] = [change(before, lit, "lit", channel), change(before, lit, "control", channel),
    change(before, gone, "lit", channel)];
  expect(rise >= LIT && Math.abs(control) < STILL && Math.abs(back) < STILL,
    `a ${colour} light over the white pad tints the spot under it ${colour}, not one past its reach, `
      + "and leaves no tint once removed",
    `tint under it +${rise}, past its reach ${control}, once removed ${back}`);
}

/**
 * With no backend to draw with, the status says nothing draws, and a red light placed changes nothing on the pad: the
 * check is skipped or failed, as {@link noBackend} says.
 */
function nothingDrawn(node, centre, status) {
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const after = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const rise = change(before, after, "lit", "r");
  if (!status.drawing && Math.abs(rise) < STILL) {
    noBackend("lights", status);
    return;
  }
  expect(false, "with no backend to draw with, the status says nothing draws and nothing is drawn",
    `drawing ${status.drawing}, a red light moved its spot ${rise}`);
}

// Light is drawn where it falls and nowhere else (docs/plan.md 5): on a white concrete pad at midnight, seen from
// straight above, a red light tints the spot under it red, a spot past its reach not at all, and once removed the spot
// is as it was; a blue light likewise in blue. Where nothing can draw, the status must say so and nothing be drawn,
// and in a plain run the check fails all the same.
function checkLights(node, start) {
  const status = must(node, "luminel:status");
  const centre = layPad(node, start);
  if (status.available === "none") {
    nothingDrawn(node, centre, status);
    return;
  }
  lightsAndGoes(node, "red", centre);
  lightsAndGoes(node, "blue", centre);
}

// Under a shader pack no light is drawn unless the player asks for it (docs/plan.md 5): with the setting at its
// default, every backend stands down, so the status says nothing draws and a red light leaves its spot on the pad as
// it was; told to draw under packs, the same light tints its spot, over the pack's picture. A pack declaring Luminel's
// contract draws the lights itself whatever the setting (docs/shader-packs.md). Skipped without a pack.
function checkPacks(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const before = read(node, "luminel:shaderpacks skip", spots);
  const status = must(node, "luminel:status");
  if (!status.shader_pack) {
    skip("packs", "no shader pack in use", `iris ${status.iris}`);
    return;
  }
  if (status.available === INSIDE_PACK) {
    packDrawsItself(node, centre, before);
    return;
  }
  const hidden = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const standing = must(node, "luminel:status");
  const drawn = read(node, "luminel:shaderpacks draw", spots);
  const [unseen, seen] = [change(before, hidden, "lit", "r"), change(before, drawn, "lit", "r")];
  expect(!standing.drawing && standing.available === "none" && Math.abs(unseen) < STILL && seen >= LIT,
    "under a shader pack no light is drawn by default, and asked for, it is drawn over the pack's picture",
    `by default drawing ${standing.drawing}, available ${standing.available}, a red light moved its spot ${unseen}; `
      + `asked for, +${seen}`);
}

/**
 * Under a pack declaring Luminel's contract, the setting at its default, the pack draws the lights itself: the status
 * names the backend drawing inside it, and a red light tints its spot; asked to draw over packs, the pack still does.
 */
function packDrawsItself(node, centre, before) {
  const spots = { lit: centre };
  const lit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const byDefault = must(node, "luminel:status");
  const asked = must(node, `luminel:shaderpacks draw; wait ${SETTLE}; luminel:status`);
  const rise = change(before, lit, "lit", "r");
  expect(byDefault.backend === INSIDE_PACK && byDefault.drawing && asked.backend === INSIDE_PACK && rise >= LIT,
    "under a shader pack declaring Luminel's contract the pack draws the lights itself, by default and asked to draw"
      + " over packs",
    `by default ${byDefault.backend}, drawing ${byDefault.drawing}, a red light +${rise}; asked to draw over packs `
      + `${asked.backend}`);
}

/**
 * Whether the shader pack in use declares Luminel's contract, so that the pack draws the lights itself: luminel:status
 * names that backend as the one that would draw, held or not. Where none does, the check is skipped, saying so, and
 * the caller plays no further.
 */
function insidePack(node, check) {
  const status = must(node, "luminel:status");
  if (status.available !== INSIDE_PACK) {
    skip(check, "no shader pack declaring Luminel's contract", `shader pack ${status.shader_pack}, available `
      + status.available);
    return false;
  }
  return true;
}

// A shader pack declaring Luminel's contract draws the lights itself (docs/shader-packs.md): the status says the
// backend drawing inside the pack draws, and a red light over the pad tints the spot under it red, lit by the pack's
// own lighting. Skipped without such a pack.
function checkContract(node, start) {
  if (!insidePack(node, "contract")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { lit: centre, control: onPad(centre, CONTROL_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const status = must(node, "luminel:status");
  tellStatus(node);
  photograph(node, "contract-pad-red");
  const [rise, control] = [change(before, lit, "lit", "r"), change(before, lit, "control", "r")];
  expect(status.backend === INSIDE_PACK && status.drawing && rise >= LIT && Math.abs(control) < STILL,
    "a pack declaring Luminel's contract draws the lights itself: a red light tints the pad under it, not past its"
      + " reach",
    `backend ${status.backend}, drawing ${status.drawing}; tint under it +${rise}, past its reach ${control}`);
}

/** How far the game draws, in blocks: its render distance in chunks, as Blockpilot reads the option. */
function renderDistance(node) {
  return Number(must(node, "option renderDistance").value) * CHUNK;
}

// Inside a pack the lights go through its fog (docs/shader-packs.md): the same red pool, seen from just over the pad
// and then from near the edge of what the game draws, through the pack's distance fog, keeps at most half its tint far
// off, as the fog thins it with the pad it lies on; light drawn over the pack's finished picture keeps all of it.
// Skipped without a pack declaring the contract.
function checkFog(node, start) {
  if (!insidePack(node, "fog")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const height = Math.round(FOG_SHARE * renderDistance(node));
  const nearBefore = read(node, "", spots);
  const nearLit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const farLit = read(node, `camera at ${pos(over(centre, height))} look ${pos(centre)}`, spots);
  photograph(node, "contract-pad-red-far");
  const farBefore = read(node, "luminel:light remove red", spots);
  const [near, far] = [change(nearBefore, nearLit, "lit", "r"), change(farBefore, farLit, "lit", "r")];
  expect(near >= LIT && far <= FOGGED_KEEPS * near,
    `a red pool seen through the pack's fog from ${height} blocks keeps at most half the tint it shows near`,
    `near +${near}, from ${height} blocks +${far}`);
}

// Inside a pack the lights go through its bloom (docs/shader-packs.md): a red light over the pad lights its pool past
// the test pack's bloom threshold, and the bloom spills red onto the pad beside the pool, past the light's reach,
// where light drawn over the pack's finished picture adds nothing. Skipped without a pack declaring the contract, and
// under a pack whose bloom never carries a light's pool past its edge, as tools/renderers.mjs says of it.
function checkBloom(node, start) {
  if (!insidePack(node, "bloom")) {
    return;
  }
  if (setupOn(RUN.setup, node).pack?.blooms === false) {
    skip("bloom", "the pack's bloom does not carry a light's pool past its edge", RUN.setup);
    return;
  }
  const centre = layPad(node, start);
  const spots = { lit: centre, beside: onPad(centre, BLOOM_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight("red", over(centre, LIGHT_HEIGHT), "red"), spots);
  const [pool, spill] = [change(before, lit, "lit", "r"), change(before, lit, "beside", "r")];
  expect(pool >= LIT && spill >= SPILLED,
    "a red pool blooms through the pack: the pad beside it, past the light's reach, turns red",
    `pool +${pool}, ${BLOOM_OFF} blocks off +${spill}`);
}

// A light moved by its handle lights where it is now and no longer where it was: a red light over the pad west of its
// centre tints the spot under it, and moved east, the spot under it there, the western spot as it was.
function checkMoves(node, start) {
  if (!drawsHere(node, "moves")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -MOVE_OFF), east: onPad(centre, MOVE_OFF) };
  const before = read(node, "", spots);
  const lit = read(node, addLight("mover", over(spots.west, LIGHT_HEIGHT), "red"), spots);
  const moved = read(node, `luminel:light move mover ${pos(over(spots.east, LIGHT_HEIGHT))}`, spots);
  const [westLit, eastLit, eastMoved, westMoved] = [change(before, lit, "west", "r"),
    change(before, lit, "east", "r"), change(before, moved, "east", "r"), change(before, moved, "west", "r")];
  expect(westLit >= LIT && Math.abs(eastLit) < STILL && eastMoved >= LIT && Math.abs(westMoved) < STILL,
    "a light moved lights the pad where it is now and no longer where it was",
    `west +${westLit}, east ${eastLit}; moved east: east +${eastMoved}, west ${westMoved}`);
}

/** The tints a sample's rows read of a spot, oldest first. */
function sampledTints(reply, name, channel) {
  return reply.rows.map((row) => Math.round(tint(row[name], channel)));
}

// A removed light fades out over three ticks rather than popping (docs/plan.md 3): sampled a tick apart once removed,
// the spot under a red light shows its tint part gone on the way, and none by the sixth tick.
function checkFades(node, start) {
  if (!drawsHere(node, "fades")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const lit = read(node, addLight("fading", over(centre, LIGHT_HEIGHT), "red"), spots);
  const reply = must(node, `luminel:light remove fading; sample pixels lit=@${pos(over(centre, SURFACE))} r=${SPOT} `
    + `every 1t x${FADE_SAMPLES}`);
  const base = tint(before.lit, "r");
  const full = tint(lit.lit, "r") - base;
  const left = sampledTints(reply, "lit", "r").map((value) => value - base);
  const between = left.some((tinted) => tinted > FADE_BETWEEN[0] * full && tinted < FADE_BETWEEN[1] * full);
  const gone = left.slice(FADE_GONE_BY - 1).every((tinted) => Math.abs(tinted) < STILL);
  expect(full >= LIT && between && gone, "a removed light fades out over a few ticks, no pop",
    `lit +${Math.round(full)}, then a tick apart ${left.map(Math.round).join(" ")}`);
}

/**
 * A mod's glow crossing with its light: the glow, giving way to the light named, is drawn over Luminel's light or
 * under it, a red light is hung over it, and the spot is sampled a tick apart as the light fades in and the glow out.
 * The redness sampled, over what the bare pad showed, and that of the light alone once it has settled; the light is
 * taken away again.
 */
function glowCrossing(node, centre, where, base) {
  const glow = `luminel:glow ${where} ${pos(over(centre, GLOW_HEIGHT))} light=crossing`;
  const spot = `lit=@${pos(over(centre, SURFACE))} r=${SPOT}`;
  must(node, `${glow}; wait ${SETTLE}`);
  const reply = must(node, `${addLight("crossing", over(centre, LIGHT_HEIGHT), "red")}; sample pixels ${spot} `
    + `every 1t x${FADE_SAMPLES}`);
  const light = tint(read(node, "", { lit: centre }).lit, "r") - base;
  must(node, `luminel:light remove crossing; wait ${SETTLE}`);
  return { samples: sampledTints(reply, "lit", "r").map((value) => value - base), light };
}

// A mod's own glow, drawn from the moment Luminel announces once its light is on the picture and cross-faded with a
// light by how strongly that is shown, never reads redder than the redder of the glow alone and the light alone as the
// light fades in (docs/plan.md 4). Drawn under the light instead, as a mod's renderer draws it without the moment,
// Luminel takes the glow for the pad's own colour and lights it too; that reading is shown beside it, not judged.
function checkGlow(node, start) {
  if (!drawsHere(node, "glow")) {
    return;
  }
  const status = must(node, "luminel:status");
  if (!status.after_lights) {
    skip("glow", "the moment after the lights is not announced here", `backend ${status.backend}`);
    return;
  }
  const centre = layPad(node, start);
  const base = tint(read(node, "", { lit: centre }).lit, "r");
  const over = glowCrossing(node, centre, "over", base);
  const glow = tint(read(node, "", { lit: centre }).lit, "r") - base;
  photograph(node, "glow");
  const under = glowCrossing(node, centre, "under", base);
  must(node, "luminel:glow off");
  const most = Math.max(glow, over.light) + GLOW_OVER;
  expect(glow >= GLOW_SEEN && over.light >= LIT && over.samples.every((seen) => seen <= most),
    "a glow drawn from the announced moment crosses with its light without a flash",
    `glow +${Math.round(glow)}, light +${Math.round(over.light)}, crossing ${over.samples.map(Math.round).join(" ")}; `
    + `drawn under the light instead ${under.samples.map(Math.round).join(" ")}, light +${Math.round(under.light)}`);
}

/** How far a colour, rrggbb, lies from red to blue: its blue over its red and blue together, 0 red to 1 blue. */
function blueShare(colour) {
  const [red, blue] = [parseInt(colour.slice(0, 2), 16), parseInt(colour.slice(4, 6), 16)];
  return red + blue === 0 ? 0 : blue / (red + blue);
}

// A light changes smoothly between ticks, as groups do unless told not to (docs/plan.md 3): a red light over the pad
// set blue is handed to the backend frame by frame red until the tick's keyframe, then part-way from red to blue by
// each frame's partial tick, then blue, and set back red likewise; the pad under it turns blue; set back red with its
// group no longer smooth, every frame from the change on is handed it red, and the pad turns red. Blockpilot's pixels
// read only the last frame before a tick, near its end, so the frames are read as handed (luminel:watch) and the pad
// once settled. At a low frame rate the tick a change is eased over may hold no frame, so the light goes from red to
// blue and back, its changes put on later ticks round by round, until a frame part-way is seen, every change held to
// its partial ticks.
function checkSmooth(node, start) {
  if (!drawsHere(node, "smooth")) {
    return;
  }
  const centre = layPad(node, start);
  const at = over(centre, LIGHT_HEIGHT);
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const red = read(node, addLight("smoother", at, SMOOTH_RED), spots);
  const changes = [];
  for (let round = 0; round < SMOOTH_ROUNDS && !changes.some((watched) => watched.partWay.length > 0); round++) {
    const delay = round % SMOOTH_SPREAD;
    changes.push(watchChange(node, at, SMOOTH_BLUE, delay), watchChange(node, at, SMOOTH_RED, delay));
  }
  const blue = read(node, `luminel:light move smoother ${pos(at)} colour=${SMOOTH_BLUE}`, spots);
  const hard = must(node, `luminel:smooth off; luminel:watch start ${pos(at)}; `
    + `luminel:light move smoother ${pos(at)} colour=${SMOOTH_RED}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const redAgain = read(node, "", spots);
  const partWay = changes.reduce((count, watched) => count + watched.partWay.length, 0);
  const frames = changes.reduce((count, watched) => count + watched.frames.length, 0);
  const shown = changes.find((watched) => watched.partWay.length > 0 || !watched.held) ?? changes[changes.length - 1];
  expect(partWay > 0 && changes.every((watched) => watched.held),
    "a light set from red to blue and back is eased between them over the tick, each frame by its partial tick",
    `${changes.length} changes, ${frames} frames, ${partWay} part-way; to ${shown.to}: `
      + shown.frames.map((frame) => `${frame.colour}@${Number(frame.partial).toFixed(2)}`).join(" "));
  const allRed = hard.length > 0 && hard.every((frame) => frame.colour === SMOOTH_RED);
  expect(allRed, "with smoothing off, every frame from the change on is handed the light as set",
    `${hard.length} frames: ${[...new Set(hard.map((frame) => frame.colour))].join(" ")}`);
  const [redTint, blueTint, redAgainTint] = [change(before, red, "lit", "r"), change(before, blue, "lit", "b"),
    change(before, redAgain, "lit", "r")];
  expect(redTint >= LIT && blueTint >= LIT && redAgainTint >= LIT, "the pad under it turns red, blue and red again",
    `red +${redTint}, blue +${blueTint}, red again +${redAgainTint}`);
}

/**
 * Sets the smooth check's light at a place to a colour, red or blue, the other before, so many ticks after watching
 * starts, and watches the frames handed to the backend: the colour set, the frames, those part-way between the two
 * colours, and whether the change held as easing has it: each part-way frame as far on as its partial tick, no frame
 * further back than the one before, and the last at the colour set.
 */
function watchChange(node, at, to, delay) {
  const rows = must(node, `luminel:watch start ${pos(at)}; ${delay > 0 ? `wait ${delay}t; ` : ""}`
    + `luminel:light move smoother ${pos(at)} colour=${to}; wait ${WATCH}; luminel:watch stop`).rows ?? [];
  const frames = rows.map((frame) => ({ ...frame,
    share: to === SMOOTH_BLUE ? blueShare(frame.colour) : 1 - blueShare(frame.colour) }));
  const partWay = frames.filter((frame) => frame.share > PART_WAY[0] && frame.share < PART_WAY[1]);
  const byPartialTick = partWay.every((frame) => Math.abs(frame.share - frame.partial) <= EASED_WITHIN);
  const inOrder = frames.every((frame, index) => index === 0 || frame.share >= frames[index - 1].share);
  const endsSet = frames.length > 0 && frames[frames.length - 1].share === 1;
  return { to, frames, partWay, held: byPartialTick && inOrder && endsSet };
}

// A segment light lights a band along its whole length (docs/plan.md 3): a red segment over the pad lights the spots
// under both its ends and its middle, though a point at its middle with its reach would light neither end, and not the
// pad past its end or beside it.
function checkSegment(node, start) {
  if (!ownShadingHere(node, "segment")) {
    return;
  }
  const centre = layPad(node, start);
  const [west, east] = [onPad(centre, -SEGMENT_HALF), onPad(centre, SEGMENT_HALF)];
  const spots = { west, middle: centre, east, beyond: onPad(east, SEGMENT_BEYOND), beside: onPad(centre, 0,
    SEGMENT_BESIDE) };
  const before = read(node, "", spots);
  const lit = read(node, `luminel:light add band ${pos(over(west, SEGMENT_HEIGHT))} ${pos(over(east, SEGMENT_HEIGHT))} `
    + `colour=red reach=${SEGMENT_REACH}`, spots);
  const rises = Object.fromEntries(Object.keys(spots).map((name) => [name, change(before, lit, name, "r")]));
  const band = ["west", "middle", "east"].every((name) => rises[name] >= LIT);
  const outside = ["beyond", "beside"].every((name) => Math.abs(rises[name]) < STILL);
  expect(band && outside, "a segment light lights the pad along its whole length and not past it or beside it",
    Object.entries(rises).map(([name, rise]) => `${name} ${rise}`).join(", "));
}

// A spot light shines in its cone and nowhere else (docs/plan.md 3): hung over the pad, a red point light tints the
// spot under it and one beside it, within its reach; turned into a spot aimed straight down, it tints the spot under
// it and leaves the one beside it, outside its cone, as it was, but for its pool's bloom under a pack drawing the
// lights whose bloom carries that far; aimed sideways, it leaves the spot under it as it was too. Skipped where the
// backend drawing draws lights but not spot lights (luminel:status's kinds).
function checkSpot(node, start) {
  if (!drawsHere(node, "spot")) {
    return;
  }
  const status = must(node, "luminel:status");
  if (status.drawing && !status.kinds.includes("SpotLight")) {
    skip("spot", "the backend drawing draws no spot lights", `backend ${status.backend}, kinds ${status.kinds}`);
    return;
  }
  const centre = layPad(node, start);
  const spots = { under: centre, beside: onPad(centre, SPOT_BESIDE) };
  const lamp = `luminel:light add lamp ${pos(over(centre, SPOT_HEIGHT))} colour=red reach=${SPOT_REACH}`;
  const before = read(node, "", spots);
  const point = read(node, lamp, spots);
  const down = read(node, `${lamp} aim=0,-1,0 cone=${SPOT_CONE.join(",")}`, spots);
  photograph(node, "spot");
  const sideways = read(node, `luminel:light move lamp ${pos(over(centre, SPOT_HEIGHT))} aim=1,0,0`, spots);
  send(node, "?luminel:light remove lamp");
  const [pointBeside, under, beside, turned] = [change(before, point, "beside", "r"),
    change(before, down, "under", "r"), change(before, down, "beside", "r"), change(before, sideways, "under", "r")];
  const blooms = status.backend === INSIDE_PACK && setupOn(RUN.setup, node).pack?.blooms !== false;
  const besideBelow = blooms ? pointBeside * SPOT_BLOOM_SHARE : STILL;
  expect(pointBeside >= BESIDE_LIT && under >= LIT && Math.abs(beside) < besideBelow && Math.abs(turned) < STILL,
    "a spot light aimed down tints the pad under it and not beside it, where a point light tints both, and aimed "
      + "sideways leaves the pad under it as it was",
    `a point beside +${pointBeside}; the spot under +${under}, beside ${beside}`
      + `${blooms ? ` (its pool's bloom, below ${Math.round(besideBelow)})` : ""}; aimed sideways, under ${turned}`);
}

// Overlapping lights share the headroom a surface has left rather than add past white (docs/plan.md 5): three warm
// lights hung together over the pad light the spot under them more than one alone, yet leave every channel short of
// 255, where adding them would clip the spot to flat white.
function checkOverlap(node, start) {
  if (!ownShadingHere(node, "overlap")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const at = over(centre, LIGHT_HEIGHT);
  const one = read(node, addLight("warm0", at, "warm"), spots).lit;
  const more = Array.from({ length: STACKED - 1 }, (_, i) => addLight(`warm${i + 1}`, at, "warm"));
  const all = read(node, more.join("; "), spots).lit;
  const brightness = (region) => region.r + region.g + region.b;
  const colour = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  expect(brightness(all) >= brightness(one) + LIT && Math.max(all.r, all.g, all.b) <= 255 - HEADROOM,
    `${STACKED} warm lights together light the pad more than one, every channel short of white`,
    `one ${colour(one)}, ${STACKED} ${colour(all)}`);
}

// A lone light keeps its strength on a surface the night already lights (docs/plan.md 5): screened, light fills only
// the headroom a surface has left, which took a fifth of a red light's strength on the moonlit pad, a quarter of whose
// red is filled already, so the renderer grows each light by the share the surface had filled. A red light over the
// pad raises its red nearly as much as the same light raises the red of the closed room's white floor, which the night
// leaves near black, so that screening takes almost nothing there, and too dark for the floor's colour to be known, so
// that the light keeps its own colour.
function checkStrength(node, start) {
  if (!ownShadingHere(node, "strength")) {
    return;
  }
  const centre = layPad(node, start);
  const onPad = { pad: centre };
  const padBefore = read(node, "", onPad);
  const padLit = read(node, addLight("onPad", over(centre, LIGHT_HEIGHT), "red"), onPad);
  const room = buildRoom(node, start);
  const onFloor = { floor: room };
  must(node, `luminel:light clear; camera at ${pos(over(room, ROOM_CAMERA_HEIGHT))} look ${pos(room)}`);
  const floorBefore = read(node, "", onFloor);
  const floorLit = read(node, addLight("onFloor", over(room, LIGHT_HEIGHT), "red"), onFloor);
  const pad = Math.round(padLit.pad.r - padBefore.pad.r);
  const floor = Math.round(floorLit.floor.r - floorBefore.floor.r);
  expect(floor >= LIT && pad >= KEEPS_ON_GREY * floor,
    "a red light brightens the moonlit pad's red nearly as much as a dark room's white floor",
    `pad ${Math.round(padBefore.pad.r)} +${pad}, the closed room's floor ${Math.round(floorBefore.floor.r)} +${floor}`);
}

// Light takes on the surface's own colour, as light multiplied by it does (docs/plan.md 5): the renderer takes the
// game's own light out of what a surface shows, by the game's light round the camera through its lightmap, and
// multiplies each light by what is left. A red light over a patch of lime wool raises its redness well under what the
// same light raises the moonlit pad's, where, the moonlight's lavender taken out, the pad counts as white and the
// light keeps all its colour, and one over a patch of black concrete barely raises its red at all; with each light
// keeping its own colour on every surface the lime's redness rises at least as much as the pad's, and the black
// concrete's red as much.
function checkSurface(node, start) {
  if (!ownShadingHere(node, "surface")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { pad: centre, lime: onPad(centre, -SURFACE_OFF), black: onPad(centre, SURFACE_OFF) };
  layPatch(node, spots.lime, PATCH_HALF, "lime_wool");
  layPatch(node, spots.black, PATCH_HALF, "black_concrete");
  const before = read(node, "", spots);
  const lit = read(node, [addLight("onPad", over(spots.pad, LIGHT_HEIGHT), "red"),
    addLight("onLime", over(spots.lime, LIGHT_HEIGHT), "red"),
    addLight("onBlack", over(spots.black, LIGHT_HEIGHT), "red")].join("; "), spots);
  const [pad, lime] = ["pad", "lime"].map((name) => change(before, lit, name, "r"));
  const [padRed, blackRed] = ["pad", "black"].map((name) => Math.round(lit[name].r - before[name].r));
  expect(pad >= LIT && lime <= LIME_KEEPS * pad && blackRed <= BLACK_KEEPS * padRed,
    "a red light reddens lime wool much less than the moonlit pad and barely reddens black concrete, taking on each"
      + " surface's own colour",
    `redness: pad ${Math.round(tint(before.pad, "r"))} +${pad}, lime wool ${Math.round(tint(before.lime, "r"))} `
      + `+${lime}; red: pad +${padRed}, black concrete ${Math.round(before.black.r)} +${blackRed}`);
}

// More lights than the backend takes are capped, the best drawn (docs/plan.md 3): with a red light over the pad and a
// grid of more than the cap round the player, the backend is handed just its cap, the red light, adding most to the
// picture, still lights its spot, and once they are cleared every place is given up; the client goes on answering.
function checkCap(node, start) {
  if (!drawsHere(node, "cap")) {
    return;
  }
  const centre = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("best", over(centre, LIGHT_HEIGHT), "red")}; `
    + `luminel:grid ${max + CAP_EXTRA} ${CAP_SPACING} ${CAP_REACH}`, spots);
  const full = must(node, "luminel:status");
  const cleared = must(node, `luminel:light clear; wait ${SETTLE}; luminel:status`);
  const rise = change(before, lit, "lit", "r");
  expect(full.drawn === max && full.test === max + CAP_EXTRA + 1 && rise >= LIT && cleared.drawn === 0,
    "more lights than the cap draw the cap, the best among them, and clearing them gives every place up",
    `${full.test} placed, ${full.drawn} drawn of at most ${max}, the best's spot +${rise}; `
      + `${cleared.drawn} drawn once cleared`);
}

/**
 * Runs a client command through Blockpilot and gives the chat lines it answered with, as the client's log has them:
 * Blockpilot's own message log hears only what the server sends.
 */
function chat(node, command) {
  const mark = logMark(node);
  must(node, `cmd ${command}; wait 5t`);
  return loggedSince(node, mark).filter((line) => line.includes(CHAT))
    .map((line) => line.slice(line.indexOf(CHAT) + CHAT.length));
}

/**
 * Keeps a screenshot of the debug overlay over a light of each kind, when the run keeps them: a red point, a green
 * segment facing up and a yellow spot aimed down, seen from over the pad's south edge.
 */
function photographOverlay(node, centre) {
  if (!RUN.shots) {
    return;
  }
  must(node, `luminel:light clear; ${addLight("point", onPad(over(centre, LIGHT_HEIGHT), -4), "red")}; `
    + `luminel:light add strip ${pos(onPad(over(centre, 1), 0, -2))} ${pos(onPad(over(centre, 1), 5, -2))} `
    + `colour=00ff80 reach=2 facing=0,1,0; luminel:light add spot ${pos(onPad(over(centre, 3), 4, 3))} `
    + `colour=ffcc00 reach=5 aim=0,-1,0 cone=15,30; `
    + `camera at ${pos(onPad(over(centre, CAMERA_HEIGHT), 0, PAD_HALF - 2))} look ${pos(centre)}; wait ${SETTLE}`);
  photograph(node, "debug-overlay");
}

// The debugging commands say why a light is not drawn (docs/guide.md): with more lights than the backend takes in
// sight under the camera, and a nearly black light at the camera itself adding least of them all, /luminel lights
// lists that light first, not drawn and ranked below the backend's cap, /luminel owners counts the script's lights
// placed and as many drawn as the cap, and /luminel debug turns the overlay on and off.
function checkDebug(node, start) {
  if (!drawsHere(node, "debug")) {
    return;
  }
  const centre = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const [onPad, back] = [centre, start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `server tp @p ${onPad}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${CAP_SPACING} ${CAP_REACH}; `
    + `server tp @p ${back}; luminel:light add dim ${pos(over(centre, CAMERA_HEIGHT - DIM_BELOW))} colour=${DIM} `
    + `reach=${DIM_REACH}; wait ${SETTLE}`);
  const nearest = chat(node, `luminel lights ${SCRIPT_OWNER}`).find((line) => line.startsWith(`${SCRIPT_OWNER} #`));
  const owner = chat(node, "luminel owners").find((line) => line.startsWith(`${SCRIPT_OWNER}:`));
  const on = chat(node, "luminel debug on");
  photograph(node, "debug-capped");
  photographOverlay(node, centre);
  const off = chat(node, "luminel debug off");
  const placed = max + CAP_EXTRA + 1;
  const capped = new RegExp(`not drawn, (out of sight, )?ranked below the backend's cap of ${max}$`);
  expect(Boolean(nearest?.includes(DIM) && capped.test(nearest)),
    "/luminel lights lists the light nearest the camera first and says it is ranked below the backend's cap",
    nearest ?? "no light listed");
  expect(Boolean(owner?.startsWith(`${SCRIPT_OWNER}: ${placed} placed, ${max} drawn,`)),
    "/luminel owners counts the script's lights placed and drawn", owner ?? "no owner listed");
  expect(Boolean(on[0]?.startsWith("Debug overlay on") && off[0]?.startsWith("Debug overlay off")),
    "/luminel debug turns the overlay on and off", `${on[0]}; ${off[0]}`);
}

// The lights in sight take the backend's places before lights out of view (docs/plan.md 3): with more lights than the
// cap hung over the camera, out of its sight as it looks straight down at the pad, each nearer than a red light over
// the pad and so adding more by the ranking's estimate, the red light still lights its spot, where ranked by that
// estimate alone it would lose its place to them.
function checkSight(node, start) {
  if (!drawsHere(node, "sight")) {
    return;
  }
  const centre = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const [above, back] = [over(centre, CAMERA_HEIGHT + SIGHT_ABOVE), start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `fly on; server tp @p ${above}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${SIGHT_SPACING} `
    + `${SIGHT_REACH}; server tp @p ${back}; fly off`);
  const lit = read(node, addLight("seen", over(centre, LIGHT_HEIGHT), "red"), spots);
  const { drawn } = must(node, "luminel:status");
  const rise = change(before, lit, "lit", "r");
  expect(rise >= LIT && drawn === max,
    "a light in sight is drawn before more lights than the cap out of sight, though each of them ranks higher",
    `${drawn} drawn of at most ${max}, the light in sight's spot +${rise}`);
}

/**
 * Builds the closed room south of where the check starts, unless an earlier check has: grey concrete walls and
 * ceiling round a white concrete floor level with the ground, shut off from the sky. The centre of its floor.
 */
function buildRoom(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const [cx, cz] = [x, z + ROOM_SOUTH];
  const wall = ROOM_HALF + 1;
  send(node, `?server fill ${cx - wall} ${y - 1} ${cz - wall} ${cx + wall} ${y + ROOM_HEIGHT} ${cz + wall} `
    + "minecraft:gray_concrete hollow");
  send(node, `?server fill ${cx - ROOM_HALF} ${y - 1} ${cz - ROOM_HALF} ${cx + ROOM_HALF} ${y - 1} ${cz + ROOM_HALF} `
    + "minecraft:white_concrete");
  const laid = must(node, `block ${cx},${y + ROOM_HEIGHT},${cz}`).id;
  if (laid !== "gray_concrete") {
    throw new Error(`the room's ceiling is ${laid}, not grey concrete`);
  }
  return [cx + 0.5, y, cz + 0.5];
}

// Lights of two colours side by side in a closed room each light the floor under them in their own colour
// (docs/plan.md 5): in a room shut off from the sky at midnight, a red light west of its centre and a blue east tint
// the white floor under each in its colour, and a spot between them past both reaches not at all. Seen from a corner
// too, for a screenshot, when the run keeps them.
function checkRoom(node, start) {
  if (!drawsHere(node, "room")) {
    return;
  }
  const centre = buildRoom(node, start);
  const spots = { red: onPad(centre, -ROOM_LIGHT_OFF), blue: onPad(centre, ROOM_LIGHT_OFF),
    control: onPad(centre, 0, ROOM_CONTROL_OFF) };
  must(node, `camera at ${pos(over(centre, ROOM_CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`);
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("red", over(spots.red, LIGHT_HEIGHT), "red")}; `
    + addLight("blue", over(spots.blue, LIGHT_HEIGHT), "blue"), spots);
  const [red, blue] = [change(before, lit, "red", "r"), change(before, lit, "blue", "b")];
  const control = [change(before, lit, "control", "r"), change(before, lit, "control", "b")];
  if (RUN.shots) {
    const corner = onPad(centre, -ROOM_HALF + 0.5, -ROOM_HALF + 0.5);
    must(node, `camera at ${pos(over(corner, ROOM_CAMERA_HEIGHT))} look ${pos(onPad(centre, ROOM_HALF, ROOM_HALF))}; `
      + `wait ${SETTLE}`);
    photograph(node, "room");
  }
  expect(red >= LIT && blue >= LIT && control.every((moved) => Math.abs(moved) < STILL),
    "a red and a blue light side by side in a closed room each tint the floor under them in their own colour",
    `red +${red} under the red, blue +${blue} under the blue; between them past both reaches ${control.join(", ")}`);
}

// --- Shadows ---------------------------------------------------------------------------------------------------------

// The wall the shadow checks stand on the pad: grey concrete one block thick, this far east of the pad's centre block,
// this many blocks high and reaching this many blocks north and south of the centre.
const WALL_EAST = 1;
const WALL_HIGH = 3;
const WALL_HALF = 3;
// The red light beside the wall, hung over the pad's centre (half a block from the wall's face), its reach, and how
// far west and east of it the spots on either side of the wall lie.
const WALL_REACH = 6;
const WALL_SPOT_OFF = 2.5;
// How much the spot east of the wall rises at least where nothing stops the light: before the wall stands, and through
// it with shadows off. It lies as far from the light as the western spot but reads dimmer (+34 against +75 on 1.21.11
// NeoForge, the same with no grid at all), so it is held to less than LIT.
const EAST_LIT = 20;
// A strip lying on the wall's western face, facing out: how high on the wall, how far it runs north and south of the
// centre, and its reach.
const STRIP_HEIGHT = 2;
const STRIP_HALF = 2;
const MOUNTED_REACH = 4;
// A lamp block of white concrete on the pad, with a light set inside it: how far west of the pad's centre it stands,
// and the spot beside it, one block east of its centre, on the pad.
const LAMP_WEST = 3;
const LAMP_SPOT_EAST = 1;

/**
 * Whether shadows are drawn on this node: luminel:status says so once the play's start has turned them on. Where they
 * are not, the check is skipped, saying so, and the caller plays no further.
 */
function shadowsHere(node, check) {
  if (!drawsHere(node, check)) {
    return false;
  }
  const status = must(node, "luminel:status");
  if (status.shadows !== true) {
    skip(check, "no shadows drawn here", `backend ${status.backend}, shadows ${status.shadows}`);
    return false;
  }
  return true;
}

/** The corners of the wall east of the pad's centre, as a fill takes them: x y z x y z. */
function wallBlocks(centre) {
  const [x, y, z] = centre.map(Math.floor);
  return `${x + WALL_EAST} ${y} ${z - WALL_HALF} ${x + WALL_EAST} ${y + WALL_HIGH - 1} ${z + WALL_HALF}`;
}

/**
 * Fills the blocks between two corners, x y z x y z, with a block, which may name its state (light[level=12]), and
 * checks the first corner took it.
 */
function fillBlocks(node, corners, block) {
  send(node, `?server fill ${corners} minecraft:${block}`);
  const [x, y, z] = corners.split(" ");
  const laid = must(node, `block ${x},${y},${z}`).id;
  if (laid !== block.split("[")[0]) {
    throw new Error(`the block at ${x},${y},${z} is ${laid}, not ${block}`);
  }
}

// Solid blocks stop light (docs/plan.md 5): a red light hung beside where a wall will stand tints a spot on the pad
// west of it and one east of it alike; with a grey concrete wall between the light and the eastern spot, the western
// spot is still tinted and the eastern not at all; and with shadows turned off, light passes the wall to it again.
function checkWalls(node, start) {
  if (!shadowsHere(node, "walls")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { west: onPad(centre, -WALL_SPOT_OFF), east: onPad(centre, WALL_SPOT_OFF) };
  const light = addLight("lamp", over(centre, LIGHT_HEIGHT), "red", WALL_REACH);
  try {
    const open = [read(node, "", spots), read(node, light, spots)];
    must(node, "luminel:light remove lamp");
    fillBlocks(node, wallBlocks(centre), "gray_concrete");
    const walled = [read(node, "", spots), read(node, light, spots)];
    photograph(node, "walls");
    const passed = read(node, "luminel:shadows off", spots);
    photograph(node, "walls-shadows-off");
    const [west, east] = [change(...open, "west", "r"), change(...open, "east", "r")];
    const [shadowedWest, shadowedEast] = [change(...walled, "west", "r"), change(...walled, "east", "r")];
    const through = change(walled[0], passed, "east", "r");
    expect(west >= LIT && east >= EAST_LIT && shadowedWest >= LIT && Math.abs(shadowedEast) < STILL
      && through >= EAST_LIT,
    "a wall keeps a light off the pad behind it, and passes it with shadows off",
    `without the wall west +${west}, east +${east}; with it west +${shadowedWest}, east ${shadowedEast}; `
      + `shadows off, east +${through}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// A light's own block shadows nothing (docs/plan.md 5): a strip lying on a wall's face itself, facing out of it, tints
// the pad at the wall's foot, and a light set inside a lamp block of white concrete tints the pad beside the lamp,
// where a march that counted the light's own block would leave both dark.
function checkMounted(node, start) {
  if (!shadowsHere(node, "mounted")) {
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const lamp = `${x - LAMP_WEST} ${y} ${z} ${x - LAMP_WEST} ${y} ${z}`;
  const spots = { strip: centre, lamp: onPad(centre, -LAMP_WEST + LAMP_SPOT_EAST) };
  const face = x + WALL_EAST;
  const strip = `luminel:light add strip ${pos([face, y + STRIP_HEIGHT, z + 0.5 - STRIP_HALF])} `
    + `${pos([face, y + STRIP_HEIGHT, z + 0.5 + STRIP_HALF])} colour=red reach=${MOUNTED_REACH} facing=-1,0,0`;
  const inLamp = addLight("lamp", [x - LAMP_WEST + 0.5, y + 0.5, z + 0.5], "red", MOUNTED_REACH);
  try {
    fillBlocks(node, wallBlocks(centre), "gray_concrete");
    fillBlocks(node, lamp, "white_concrete");
    const before = read(node, "", spots);
    const lit = read(node, `${strip}; ${inLamp}`, spots);
    photograph(node, "mounted");
    const [onWall, inside] = [change(before, lit, "strip", "r"), change(before, lit, "lamp", "r")];
    expect(onWall >= LIT && inside >= LIT,
      "a strip on a wall's face and a light inside a lamp block light round them, their own blocks hiding nothing",
      `pad under the strip +${onWall}, beside the lamp +${inside}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

// --- Strips ----------------------------------------------------------------------------------------------------------

// How far over the pad a strip lying on it lies, in blocks: half a pixel, as an LED strip's light does.
const STRIP_OFF_PAD = 1 / 32;
// A strip lying on the pad, facing up, run west from the wall's face to end at it: how far it runs and its reach, and
// how high over the pad the spot on the wall over its end lies, in blocks.
const END_LENGTH = 4;
const END_REACH = 4;
const END_SPOT_HIGH = 1.1;
// The housing check's strip: its height over the pad, under a carpet's top, its half length and reach, in blocks.
const HOUSING_OFF_PAD = 1 / 128;
const HOUSING_HALF = 2;
const HOUSING_REACH = 6;
// A carpet's height over the block it lies on, in blocks.
const CARPET_HIGH = 1 / 16;
// A strip lying on the pad along the wall's foot, facing up, as a cove light lies: how far it runs north and south of
// the pad's centre, how far from the wall's face it lies (the middle of the block before the wall), its reach and its
// intensity, low enough that the wall's red stays short of 255 by the strip; and how high over the pad the two spots
// on the wall over its middle lie, in blocks.
const COVE_HALF = 2;
const COVE_OFF = 0.5;
const COVE_REACH = 4;
const COVE_INTENSITY = 0.4;
const COVE_LOW = 0.15;
const COVE_HIGH = 0.6;
// How much more, at least, a cove strip raises the wall's redness at the lower spot than at the higher.
const COVE_BRIGHTER = 5;
// How far west of the wall's face and how high over the pad the camera looks at the face from, in blocks, and the
// radius of a spot read on the face, small enough that a spot by the wall's foot takes nothing of the pad.
const FACE_CAMERA_OFF = 4;
const FACE_CAMERA_HIGH = 1.5;
const FACE_SPOT = 0.1;
// A strip lying on the wall's western face itself, facing out of it, as an LED strip at full glow lies: how high over
// the pad it runs, how far north and south of the pad's centre, its reach and the game's own light its blocks give
// off, as a strip block's does (light blocks of that level in the cells it lies in); how far over the strip the spot
// read on the wall lies, in blocks; and the least the strip must raise the redness of a grey concrete wall there,
// where light multiplied by the wall's own colour alone, known as the strip's own game light shows it, raised it by 43.
const GREY_STRIP_HIGH = 1.5;
const GREY_STRIP_HALF = 2;
const GREY_STRIP_REACH = 12;
const STRIP_BLOCK_LIGHT = 12;
const GREY_SPOT_OVER = 0.35;
const GREY_LIT = 90;

/** A point of the wall's western face so high over the pad, just off the face, at the pad's centre north to south. */
function onFace(centre, high) {
  return [Math.floor(centre[0]) + WALL_EAST - SURFACE, centre[1] + high, centre[2]];
}

/**
 * Stands the wall on the pad, of white concrete unless another block is named, as white takes a light whole, so that
 * what is read is how far the light reaches the wall and not how dark the wall is, and turns the camera to its western
 * face from the pad, looking at its middle.
 */
function faceTheWall(node, centre, block = "white_concrete") {
  fillBlocks(node, wallBlocks(centre), block);
  const camera = [Math.floor(centre[0]) + WALL_EAST - FACE_CAMERA_OFF, centre[1] + FACE_CAMERA_HIGH, centre[2]];
  must(node, `camera at ${pos(camera)} look ${pos(onFace(centre, FACE_CAMERA_HIGH / 2))}; wait ${SETTLE}`);
}

/** A strip's step, as luminel:light takes it: a red segment between two points, facing up, of that reach. */
function addStrip(name, from, to, reach, more = "") {
  return `luminel:light add ${name} ${pos(from)} ${pos(to)} colour=red reach=${reach} facing=0,1,0${more}`;
}

// A strip lights a wall square to it at its end with the light along its length (docs/plan.md 5): a red strip lying on
// the pad, facing up, run west to end at the wall's face, tints the wall over its end, where light taken from its
// nearest point, the end itself, would only graze the wall and leave it dark however long the strip.
function checkEnd(node, start) {
  if (!ownShadingHere(node, "end")) {
    return;
  }
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const spots = { end: onFace(centre, END_SPOT_HIGH) };
  const [y, z] = [centre[1] + STRIP_OFF_PAD, centre[2]];
  try {
    faceTheWall(node, centre);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, addStrip("end", [face, y, z], [face - END_LENGTH, y, z], END_REACH), spots,
      FACE_SPOT);
    photograph(node, "end");
    const rise = change(before, lit, "end", "r");
    expect(rise >= LIT, "a strip lying on the pad lights the wall it ends at",
      `the wall ${END_SPOT_HIGH} blocks over its end +${rise}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// A strip lights what it lies on but not its own housing (docs/plan.md 5): a red strip lying on the pad under a row of
// white carpet leaves the carpet's top over it as it was and still tints the bare pad beside the carpet.
function checkHousing(node, start) {
  if (!ownShadingHere(node, "housing")) {
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const cells = `${x - HOUSING_HALF} ${y} ${z} ${x + HOUSING_HALF} ${y} ${z}`;
  const spots = { top: over(centre, CARPET_HIGH + SURFACE), beside: over(onPad(centre, 0, 1), SURFACE) };
  const strip = addStrip("housing", [x - HOUSING_HALF, y + HOUSING_OFF_PAD, centre[2]],
    [x + HOUSING_HALF + 1, y + HOUSING_OFF_PAD, centre[2]], HOUSING_REACH);
  try {
    fillBlocks(node, cells, "white_carpet");
    const before = readPoints(node, "", spots, SPOT);
    const lit = readPoints(node, strip, spots, SPOT);
    photograph(node, "housing");
    const [top, beside] = [change(before, lit, "top", "r"), change(before, lit, "beside", "r")];
    expect(Math.abs(top) < STILL && beside >= LIT, "a strip under a carpet lights the pad beside it, not the carpet",
      `the carpet's top over it +${top}, the pad beside it +${beside}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

// A strip lying along a wall's foot lights the wall brightest by the strip, as cove light is (docs/plan.md 5): a red
// strip lying on the pad before the wall, facing up, reddens the wall a little over the pad more than half a block
// higher, where a light taken from half a block over the strip would light the wall brightest half a block up.
function checkCove(node, start) {
  if (!ownShadingHere(node, "cove")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { low: onFace(centre, COVE_LOW), high: onFace(centre, COVE_HIGH) };
  const [x, y] = [Math.floor(centre[0]) + WALL_EAST - COVE_OFF, centre[1] + STRIP_OFF_PAD];
  const strip = addStrip("cove", [x, y, centre[2] - COVE_HALF], [x, y, centre[2] + COVE_HALF], COVE_REACH,
    ` intensity=${COVE_INTENSITY}`);
  try {
    faceTheWall(node, centre);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, strip, spots, FACE_SPOT);
    photograph(node, "cove");
    const [low, high] = [change(before, lit, "low", "r"), change(before, lit, "high", "r")];
    expect(high >= LIT && low >= high + COVE_BRIGHTER,
      "a strip lying along a wall's foot lights the wall brightest by the strip",
      `the wall ${COVE_LOW} blocks over the pad +${low}, ${COVE_HIGH} blocks over it +${high}`);
  } finally {
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// A corner strip, facing out of the corner: its offset from each surface, half length, reach and intensity (no surface
// at 255); the three spots' distances from the edge and radius, in blocks; the least redness step from spot to spot.
const CORNER_OFF = 1 / 32;
const CORNER_HALF = 2;
const CORNER_REACH = 4;
const CORNER_INTENSITY = 0.4;
const CORNER_SPOTS = [0.1, 0.3, 0.9];
const CORNER_SPOT = 0.05;
const CORNER_BRIGHTER = 5;
// How far the ceiling and end wall reach west of the wall's face, and the camera's distance from the edge, in blocks.
const CORNER_WIDE = 3;
const CORNER_CAMERA_OFF = 2.5;

/** The three spots on a surface beside a corner strip: from edge along the surface, lifted off it along out. */
function cornerSpots(edge, along, out) {
  return CORNER_SPOTS.map((off) => edge.map((at, axis) => at + along[axis] * off + out[axis] * SURFACE));
}

/**
 * Lights a corner with a red strip along its edge (run) and checks both surfaces (first and second, the unit ways from
 * the edge over each) are brightest at the edge and fall off spot by spot.
 */
function lightCorner(node, scene, edge, run, first, second) {
  const facing = first.map((at, axis) => (at + second[axis]) * Math.SQRT1_2);
  const middle = edge.map((at, axis) => at + (first[axis] + second[axis]) * CORNER_OFF);
  const ends = [-CORNER_HALF, CORNER_HALF].map((off) => pos(middle.map((at, axis) => at + run[axis] * off)));
  const points = Object.fromEntries([[first, second], [second, first]].flatMap(([along, out], surface) =>
    cornerSpots(edge, along, out).map((at, spot) => [`s${surface}${spot}`, at])));
  const eye = edge.map((at, axis) => at + (first[axis] + second[axis]) * CORNER_CAMERA_OFF);
  must(node, `camera at ${pos(eye)} look ${pos(edge)}; wait ${SETTLE}`);
  const before = readPoints(node, "", points, CORNER_SPOT);
  const lit = readPoints(node, `luminel:light add corner ${ends.join(" ")} colour=red reach=${CORNER_REACH} `
    + `intensity=${CORNER_INTENSITY} facing=${pos(facing)}`, points, CORNER_SPOT);
  photograph(node, scene);
  must(node, "luminel:light remove corner");
  const rises = [0, 1].map((surface) => CORNER_SPOTS.map((off, spot) => change(before, lit, `s${surface}${spot}`,
    "r")));
  const falls = (rise) => rise[0] >= LIT && rise.every((at, spot) => spot === 0 || rise[spot - 1] >= at
    + CORNER_BRIGHTER);
  expect(rises.every(falls), `a strip in a ${scene.replace("corner-", "")} corner lights both surfaces beside it `
    + "brightest at the strip", rises.map((rise) => rise.map((at, spot) => `${CORNER_SPOTS[spot]}: +${at}`)
    .join(", ")).join("; "));
}

// A strip in a corner lights both surfaces brightest at the strip: at a ceiling edge, a wall's foot and between two
// walls (docs/plan.md 5).
function checkCorner(node, start) {
  if (!ownShadingHere(node, "corner")) {
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const face = x + WALL_EAST;
  const ceiling = `${face - CORNER_WIDE} ${y + WALL_HIGH} ${z - WALL_HALF} ${face} ${y + WALL_HIGH} ${z + WALL_HALF}`;
  const north = `${face - CORNER_WIDE} ${y} ${z - WALL_HALF} ${face - 1} ${y + WALL_HIGH - 1} ${z - WALL_HALF}`;
  try {
    fillBlocks(node, wallBlocks(centre), "white_concrete");
    lightCorner(node, "corner-floor", [face, y, centre[2]], [0, 0, 1], [0, 1, 0], [-1, 0, 0]);
    fillBlocks(node, ceiling, "white_concrete");
    lightCorner(node, "corner-ceiling", [face, y + WALL_HIGH, centre[2]], [0, 0, 1], [0, -1, 0], [-1, 0, 0]);
    send(node, `?server fill ${ceiling} minecraft:air`);
    fillBlocks(node, north, "white_concrete");
    lightCorner(node, "corner-walls", [face, y + WALL_HIGH / 2, z - WALL_HALF + 1], [0, 1, 0], [0, 0, 1],
      [-1, 0, 0]);
  } finally {
    send(node, `?server fill ${ceiling} minecraft:air`);
    send(node, `?server fill ${north} minecraft:air`);
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// A strip on a grey wall lights the wall by it in its colour, as near its source a light shows on a surface nearly as
// on white (docs/plan.md 5): a red strip lying on the face of a grey concrete wall, facing out of it, its cells giving
// off the game's own light a strip block does, raises the wall's redness just over the strip by at least 90, where
// light only multiplied by the wall's own colour, which the strip's own game light lets the renderer know, left it a
// dim smear.
function checkGreyWall(node, start) {
  if (!ownShadingHere(node, "grey-wall")) {
    return;
  }
  const centre = layPad(node, start);
  const face = Math.floor(centre[0]) + WALL_EAST;
  const [y, z] = [centre[1] + GREY_STRIP_HIGH, centre[2]];
  const cells = `${face - 1} ${Math.floor(y)} ${Math.floor(z) - GREY_STRIP_HALF} ${face - 1} ${Math.floor(y)} `
    + `${Math.floor(z) + GREY_STRIP_HALF - 1}`;
  const spots = { over: onFace(centre, GREY_STRIP_HIGH + GREY_SPOT_OVER) };
  const strip = `luminel:light add grey ${pos([face - STRIP_OFF_PAD, y, z - GREY_STRIP_HALF])} `
    + `${pos([face - STRIP_OFF_PAD, y, z + GREY_STRIP_HALF])} colour=red reach=${GREY_STRIP_REACH} facing=-1,0,0`;
  try {
    faceTheWall(node, centre, "gray_concrete");
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const before = readPoints(node, "", spots, FACE_SPOT);
    const lit = readPoints(node, strip, spots, FACE_SPOT);
    photograph(node, "grey-wall");
    const rise = change(before, lit, "over", "r");
    expect(rise >= GREY_LIT, "a strip on a grey concrete wall lights the wall by it in its colour",
      `the wall ${GREY_SPOT_OVER} blocks over the strip ${Math.round(before.over.r)} +${rise}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// The stand-in check: a strip lying on the pad, half as long as this each way from the pad's centre, whose colour, a
// light blue, comes out pale over its blocks' own warm game light; how far over the pad it lies and the reach it is
// given, that of its blocks' light level; how blue the pad beside it must read with the strip standing in for that
// game light, its blue over the mean of its red and green, 0-255, and how far under the red the game's light alone
// showed its red must then lie; and how often the strip then changes colour, which must have nothing worked out again.
const STAND_IN_HALF = 2;
const STAND_IN_OVER = 0.04;
const STAND_IN_COLOUR = "60c8ff";
const STAND_IN_BLUE = 50;
const STAND_IN_RED_LESS = 30;
const STAND_IN_COLOURS = ["ff3030", "30ff30", "ffb030", "ff40ff", STAND_IN_COLOUR];
// How long the game's light without the strip's blocks may take to be read and worked out before the picture is read.
const STAND_IN_SETTLE = "80t";

/** The cells of the stand-in check's strip, as a fill takes them, and its two ends, as luminel:light takes them. */
function standInStrip(centre) {
  const [x, y, z] = centre.map(Math.floor);
  return {
    cells: `${x - STAND_IN_HALF} ${y} ${z} ${x + STAND_IN_HALF} ${y} ${z}`,
    first: [x - STAND_IN_HALF, y + STAND_IN_OVER, z + 0.5],
    ends: `${pos([x - STAND_IN_HALF, y + STAND_IN_OVER, z + 0.5])} `
      + `${pos([x + STAND_IN_HALF + 1, y + STAND_IN_OVER, z + 0.5])}`,
  };
}

// A light standing in for its block's game light shows in its own colour (docs/plan.md 5): a light-blue strip lying on
// the white pad, its cells giving off the game's own light a strip block does, leaves the pad beside it pale, its warm
// game light under the blue; told to stand in, it stands in for each of its blocks, the pad beside it reads blue and
// its red falls well under what the game's light alone showed. Changing the strip's colour then works nothing out
// again; and told to stand in no longer, the pad is as it was.
function checkStandIn(node, start) {
  if (!drawsHere(node, "stand-in")) {
    return;
  }
  if (!must(node, "luminel:status").stand_ins) {
    skip("stand-in", "the backend drawing has no light stand in");
    return;
  }
  const centre = layPad(node, start);
  const { cells, ends } = standInStrip(centre);
  const spots = { beside: onPad(centre, 0, 1) };
  const blueness = (reading) => Math.round(tint(reading.beside, "b"));
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    const over = read(node, `luminel:light add strip ${ends} colour=${STAND_IN_COLOUR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0; wait ${STAND_IN_SETTLE}`, spots);
    const standing = read(node, `luminel:light move strip ${ends} standin=on; wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "stand-in");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1, "a strip told to stand in stands in for each block it"
      + " lies in that gives off light", `${placed.stands_in_for} blocks; ${must(node, "luminel:status").standing_in}`);
    expect(blueness(standing) >= STAND_IN_BLUE
      && standing.beside.r <= alone.beside.r - STAND_IN_RED_LESS,
      "standing in for its blocks' game light, a light-blue strip leaves the pad beside it blue, not pale",
      `blueness ${blueness(alone)} by the game's light alone, ${blueness(over)} with the strip over it, `
      + `${blueness(standing)} standing in; red ${Math.round(alone.beside.r)}, ${Math.round(over.beside.r)}, `
      + `${Math.round(standing.beside.r)}`);
    const workedOut = must(node, "luminel:status").worked_out;
    for (const colour of STAND_IN_COLOURS) {
      must(node, `luminel:light move strip ${ends} colour=${colour}; wait 5t`);
    }
    const after = must(node, "luminel:status").worked_out;
    expect(after === workedOut, "changing a stand-in light's colour works the game's light out no further",
      `worked out ${workedOut} times before ${STAND_IN_COLOURS.length} colours, ${after} after`);
    const back = read(node, `luminel:light move strip ${ends} standin=off; wait ${STAND_IN_SETTLE}`, spots);
    expect(Math.abs(blueness(back) - blueness(over)) <= STILL && Math.abs(back.beside.r - over.beside.r) <= STILL,
      "told to stand in no longer, the strip lies over its blocks' game light as before",
      `blueness ${blueness(back)}, red ${Math.round(back.beside.r)}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

// The block-lights checks (docs/light-files.md): Luminel's built-in resource pack, by any part of its id, and the
// pack the check writes into the run folder, whose file outranks the built-in one's; the block the checks read, a soul
// lantern on the pad's centre, and how far east of it the pad is read; how blue the built-in pack's light must leave
// that spot, its blue over its red, 0-255 (cyan raises green with blue, so the tint over both says little); and how
// long the game may take to load its resources again, in tries a second apart.
const VANILLA_PACK = "coloured_vanilla_lights";
const TEST_PACK = "luminel-test-lights";
const LISTED_BLOCK = "soul_lantern";
const LISTED_SPOT_EAST = 1.5;
const BLUER = 30;
const RELOAD_TRIES = 60;

/** How much bluer than red a reading is, 0-255. */
function blueOverRed(region) {
  return Math.round(region.b - region.r);
}

// The description the checks' resource pack carries, by which a pack of its name in the run folder is known as theirs.
const TEST_PACK_DESCRIPTION = "Luminel's play tests";

/**
 * The folder of the checks' resource pack in a node's run folder, which they write and delete; refused where a pack of
 * that name is there already and not theirs.
 */
function testPackFolder(node) {
  const folder = join(runDir(node), "resourcepacks", TEST_PACK);
  const meta = join(folder, "pack.mcmeta");
  if (existsSync(folder) && !(existsSync(meta) && readFileSync(meta, "utf8").includes(TEST_PACK_DESCRIPTION))) {
    throw new Error(`${folder} is not the checks' own pack, and they would replace it and then delete it: move it `
      + "out of the run folder first");
  }
  return folder;
}

/** Writes the check's resource pack into its folder, giving the listed block a light as written. */
function writeTestPack(folder, light) {
  const lights = join(folder, "assets", "luminel_test", "luminel", "lights");
  mkdirSync(lights, { recursive: true });
  writeFileSync(join(folder, "pack.mcmeta"), JSON.stringify({ pack: { description: TEST_PACK_DESCRIPTION,
    pack_format: 34, supported_formats: [34, 999], min_format: 34, max_format: 999 } }));
  writeFileSync(join(lights, "test.json"), `{\n  "format_version": 1,\n  "priority": 10,\n`
    + `  "luminel:block_lights": {\n    "minecraft:${LISTED_BLOCK}": ${light}\n  }\n}\n`);
}

/** Waits until luminel:status says of the block lights what is asked, as the game loads its resources; whether so. */
function blockLightsSay(node, asked) {
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    if (asked(must(node, "wait 20t; luminel:status").block_lights)) {
      return true;
    }
  }
  return false;
}

/** Runs a step that has the game load its resources, and waits until the packs' block lights are read again. */
function loadingResources(node, step) {
  const before = must(node, "luminel:status").block_lights_read;
  must(node, step);
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    if (must(node, "wait 20t; luminel:status").block_lights_read > before) {
      return;
    }
  }
  throw new Error(`the game did not load its resources again after ${step}`);
}

/** How many lights luminel:status says are placed for blocks. */
function blockLightsPlaced(report) {
  return Number(/(\d+) lights placed/.exec(report)?.[1] ?? 0);
}

// The glowing blocks the screenshots show, in two rows across the pad, so far apart and so far north and south of its
// centre, and where the camera stands for them, east, up and south of the centre.
const GLOWING_ROWS = [
  ["torch", "soul_lantern", "glowstone", "sea_lantern", "end_rod", "verdant_froglight", "redstone_torch"],
  ["pearlescent_froglight", "amethyst_cluster", "soul_campfire", "candle[candles=4,lit=true]", "shroomlight",
    "crying_obsidian", "copper_bulb[lit=true]"],
];
const GLOWING_APART = 2;
const GLOWING_ROW_OFF = 3;
const GLOWING_CAMERA = [0, 7, 13];

/**
 * Keeps two screenshots, when the run keeps them, of a night scene of vanilla's glowing blocks on the pad: as the game
 * lights them, and with the built-in pack on.
 */
function photographGlowingBlocks(node, centre) {
  if (!RUN.shots) {
    return;
  }
  const [x, y, z] = centre.map(Math.floor);
  const south = (row) => (row === 0 ? -GLOWING_ROW_OFF : GLOWING_ROW_OFF);
  const places = GLOWING_ROWS.flatMap((blocks, row) => blocks.map((block, along) => ({ block,
    at: [x + (along - (blocks.length - 1) / 2) * GLOWING_APART, y, z + south(row)] })));
  try {
    places.forEach(({ block, at }) => send(node, `?server setblock ${at.join(" ")} minecraft:${block}`));
    must(node, `camera at ${pos(GLOWING_CAMERA.map((off, axis) => centre[axis] + off))} look ${pos(centre)}; `
      + `wait ${STAND_IN_SETTLE}`);
    photograph(node, "block-lights-off");
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    blockLightsSay(node, (report) => blockLightsPlaced(report) === places.length);
    must(node, `wait ${STAND_IN_SETTLE}`);
    console.log(`    ${must(node, "luminel:status").block_lights}`);
    photograph(node, "block-lights-on");
  } finally {
    places.forEach(({ at }) => send(node, `?server setblock ${at.join(" ")} minecraft:air`));
  }
}

// A resource pack gives a block a light (docs/light-files.md): a soul lantern on the pad leaves it as the game lights
// it while no pack lists it; with Luminel's built-in pack on, the pad beside it turns blue; a pack of the check's own
// outranking it turns it red, and blue once its file is changed and the game's resources are loaded again, a mistake
// in the file then logged with its line; and with both packs off the pad is as it was and no light is placed.
function checkBlockLights(node, start) {
  if (!drawsHere(node, "block-lights")) {
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const spots = { beside: onPad(centre, LISTED_SPOT_EAST, 0) };
  const placed = (count) => (report) => blockLightsPlaced(report) === count;
  const pack = testPackFolder(node);
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    must(node, `server setblock ${x} ${y} ${z} minecraft:${LISTED_BLOCK}`);
    const off = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    expect(blockLightsPlaced(must(node, "luminel:status").block_lights) === 0,
      "with no pack listing blocks, no light is placed for one", must(node, "luminel:status").block_lights);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(blockLightsSay(node, placed(1)), "the built-in pack on, the soul lantern is given a light",
      must(node, "luminel:status").block_lights);
    const on = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    expect(blueOverRed(on.beside) - blueOverRed(off.beside) >= BLUER,
      "the built-in pack on, a soul lantern turns the pad beside it blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(on.beside)} with it`);
    writeTestPack(pack, `{ "light_color": "#FF2020" }`);
    loadingResources(node, `luminel:packs on ${TEST_PACK}`);
    const red = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    expect(change(off, red, "beside", "r") >= BESIDE_LIT, "a pack outranking the built-in one turns the pad red",
      `redness ${change(off, red, "beside", "r")} over the game's light alone`);
    writeTestPack(pack, `{ "light_color": "#2040FF" }`);
    loadingResources(node, "luminel:packs reload");
    const blue = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    expect(blueOverRed(blue.beside) - blueOverRed(off.beside) >= BLUER,
      "its file changed and the resources loaded again, blue", `blue over red ${blueOverRed(blue.beside)}`);
    writeTestPack(pack, `{\n      "light_color": "no colour"\n    }`);
    const mark = logMark(node);
    loadingResources(node, "luminel:packs reload");
    const told = loggedSince(node, mark)
      .some((line) => line.includes(`${TEST_PACK}, line 6:`) && line.includes("light_color"));
    expect(told, "a mistake in a pack's file is logged with the file and its line");
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    expect(blockLightsSay(node, placed(0)), "with the packs off again, no light is placed",
      must(node, "luminel:status").block_lights);
    const back = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    expect(Math.abs(blueOverRed(back.beside) - blueOverRed(off.beside)) <= STILL,
      "with the packs off again, the pad is as the game lights it",
      `blue over red ${blueOverRed(back.beside)}, ${blueOverRed(off.beside)} before`);
    photographGlowingBlocks(node, centre);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    send(node, `?server setblock ${x} ${y} ${z} minecraft:air`);
    rmSync(pack, { recursive: true, force: true });
  }
}

// The entity-lights check (docs/light-files.md): what its pack lists, an item lit blue and an entity lit red, both of
// a reach that leaves the far spot dark; how far east of the thing lit the pad is read; how far east of the pad's
// centre the armour stand is moved; and the tag the check's entities carry.
const LISTED_ITEM = "stick";
const LISTED_ENTITY = "armor_stand";
const MOVING_REACH = 5;
const MOVING_SPOT_EAST = 1.2;
const ENTITY_MOVE = 7;
const TEST_TAG = "luminel_test";

/** Writes the check's resource pack into its folder, giving the listed item and entity a light each. */
function writeMovingPack(folder) {
  const lights = join(folder, "assets", "luminel_test", "luminel", "lights");
  mkdirSync(lights, { recursive: true });
  writeFileSync(join(folder, "pack.mcmeta"), JSON.stringify({ pack: { description: TEST_PACK_DESCRIPTION,
    pack_format: 34, supported_formats: [34, 999], min_format: 34, max_format: 999 } }));
  writeFileSync(join(lights, "moving.json"), JSON.stringify({ format_version: 1, priority: 10,
    "luminel:item_lights": { [`minecraft:${LISTED_ITEM}`]: { light_color: "#2040FF", reach: MOVING_REACH } },
    "luminel:entity_lights": { [`minecraft:${LISTED_ENTITY}`]: { light_color: "#FF2020", reach: MOVING_REACH } },
  }, null, 2));
}

/** Waits until luminel:status says so many lights are placed for items and entities; whether it does. */
function movingLightsPlaced(node, count) {
  for (let tries = 0; tries < RELOAD_TRIES; tries++) {
    const report = must(node, "wait 5t; luminel:status").entity_lights;
    if (Number(/(\d+) lights placed/.exec(report)?.[1] ?? 0) === count) {
      return true;
    }
  }
  return false;
}

/** What the player holds in a hand, as a step: an item of the game's, or nothing. */
function holds(hand, item) {
  return `server item replace entity @p weapon.${hand} with minecraft:${item}`;
}

// The scene the screenshots show, round the pad's centre: where the player stands with a torch, the mobs (hostile ones
// need a difficulty above peaceful), the pool the glow squid floats in, one block deep over a floor of the pad's
// concrete, the dropped items, and the camera.
const NIGHT_MOBS = [
  { mob: "blaze", at: [-5, 1, -3], nbt: "NoAI:1b" },
  { mob: "magma_cube", at: [5, 0, -4], nbt: "NoAI:1b,Size:1" },
  { mob: "zombie", at: [5, 0, 2], nbt: "NoAI:1b,HasVisualFire:1b" },
  { mob: "allay", at: [0, 2, -5], nbt: "NoAI:1b,NoGravity:1b" },
  { mob: "glow_squid", at: [-4.5, -0.9, 2.5], nbt: "NoAI:1b,NoGravity:1b" },
];
const NIGHT_POOL = [[-6, -1, 1], [-4, -1, 3]];
const NIGHT_DROPPED = [["torch", [1.5, 0.2, 3]], ["soul_torch", [2.5, 0.2, 4]], ["glowstone", [-1.5, 0.2, 4]]];
const NIGHT_CAMERA = [0, 5, 11];

/** The step that summons something at a place from the pad's centre, tagged so that the check can take it away. */
function summon(centre, entity, at, nbt) {
  const [x, y, z] = at.map((off, axis) => Number((centre[axis] + off).toFixed(2)));
  return `server summon minecraft:${entity} ${x} ${y} ${z} {${nbt ? `${nbt},` : ""}Tags:["${TEST_TAG}"]}`;
}

/** A dropped item that stays where it is, as an item entity's data. */
function droppedItem(item) {
  return `Item:{id:"minecraft:${item}",count:1},PickupDelay:32767,Age:-32768,NoGravity:1b`;
}

/**
 * Keeps three screenshots, when the run keeps them, of a night scene on the pad: the player with a torch, a blaze, a
 * magma cube, a burning zombie, an allay, a glow squid in a pool and dropped torches, as the game lights them, with
 * the built-in pack on, and then as the player sees it, torch in hand.
 */
function photographNightScene(node, centre) {
  if (!RUN.shots) {
    return;
  }
  const [x, y, z] = centre.map(Math.floor);
  const pool = NIGHT_POOL.map(([east, up, south]) => `${x + east} ${y + up} ${z + south}`).join(" ");
  const floor = NIGHT_POOL.map(([east, up, south]) => `${x + east} ${y + up - 1} ${z + south}`).join(" ");
  try {
    must(node, `server difficulty easy; server fill ${floor} minecraft:white_concrete; `
      + `server fill ${pool} minecraft:water`);
    NIGHT_MOBS.forEach(({ mob, at, nbt }) => must(node, summon(centre, mob, at, nbt)));
    NIGHT_DROPPED.forEach(([item, at]) => must(node, summon(centre, "item", at, droppedItem(item))));
    must(node, `server tp @p ${pos(centre).replaceAll(",", " ")} 180 0; ${holds("mainhand", "torch")}; `
      + `camera at ${pos(NIGHT_CAMERA.map((off, axis) => centre[axis] + off))} look ${pos(over(centre, 1))}; `
      + `wait ${STAND_IN_SETTLE}`);
    photograph(node, "entity-lights-off");
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    movingLightsPlaced(node, NIGHT_MOBS.length + NIGHT_DROPPED.length + 1);
    must(node, `wait ${STAND_IN_SETTLE}`);
    console.log(`    ${must(node, "luminel:status").entity_lights}`);
    photograph(node, "entity-lights-on");
    must(node, `camera reset; wait ${SETTLE}`);
    photograph(node, "entity-lights-held");
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?server kill @e[tag=${TEST_TAG}]; ?${holds("mainhand", "air")}`);
    send(node, `?server kill @e[type=item,distance=..64]; ?server difficulty peaceful; `
      + `?server fill ${pool} minecraft:white_concrete`);
  }
}

// Resource packs give items and entities lights that follow them (docs/light-files.md): the player holding a soul torch
// on the pad leaves it as the game lights it while no pack lists the torch, and turns it blue with Luminel's built-in
// pack on; with a pack of the check's own, a listed item held in either hand lights the pad round the player blue, a
// listed entity lights it red, there and where it is moved to, a listed item dropped lights it blue, and with the packs
// off no light is placed and the pad is as it was.
function checkEntityLights(node, start) {
  if (!drawsHere(node, "entity-lights")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { beside: onPad(centre, MOVING_SPOT_EAST, 0),
    moved: onPad(centre, ENTITY_MOVE - MOVING_SPOT_EAST, 0) };
  const [x, y, z] = pos(centre).split(",");
  const home = start.join(" ");
  const pack = testPackFolder(node);
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    const off = read(node, `server tp @p ${x} ${y} ${z} 0 0; ${holds("mainhand", "soul_torch")}; wait ${SETTLE}`,
      spots);
    expect(movingLightsPlaced(node, 0), "with no pack listing items, no light is placed for a held one",
      must(node, "luminel:status").entity_lights);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(movingLightsPlaced(node, 1), "the built-in pack on, the soul torch the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const torch = read(node, "", spots);
    expect(blueOverRed(torch.beside) - blueOverRed(off.beside) >= BLUER,
      "the built-in pack on, a held soul torch turns the pad round the player blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(torch.beside)} with it`);
    must(node, `luminel:packs off ${VANILLA_PACK}; ${holds("mainhand", LISTED_ITEM)}`);
    writeMovingPack(pack);
    loadingResources(node, `luminel:packs on ${TEST_PACK}`);
    expect(movingLightsPlaced(node, 1), "a pack listing an item, the one the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const held = read(node, "", spots);
    expect(change(off, held, "beside", "b") >= LIT && Math.abs(change(off, held, "moved", "b")) <= STILL,
      "a listed item in the player's hand lights the pad round them in its colour, and not past its reach",
      `blueness ${change(off, held, "beside", "b")} beside, ${change(off, held, "moved", "b")} far off`);
    const other = read(node, `${holds("mainhand", "air")}; ${holds("offhand", LISTED_ITEM)}`, spots);
    expect(change(off, other, "beside", "b") >= LIT, "held in the other hand, it lights the pad as well",
      `blueness ${change(off, other, "beside", "b")}`);
    must(node, `${holds("offhand", "air")}; server tp @p ${home} 0 0`);
    expect(movingLightsPlaced(node, 0), "the item put away, its light is taken away",
      must(node, "luminel:status").entity_lights);
    const stand = read(node, summon(centre, LISTED_ENTITY, [0, 0, 0], "NoGravity:1b,Invisible:1b"), spots);
    expect(change(off, stand, "beside", "r") >= LIT && Math.abs(change(off, stand, "moved", "r")) <= STILL,
      "a listed entity lights the pad round it in its colour",
      `redness ${change(off, stand, "beside", "r")} beside, ${change(off, stand, "moved", "r")} far off`);
    const moved = read(node, `server tp @e[tag=${TEST_TAG}] ${Number(x) + ENTITY_MOVE} ${y} ${z}`, spots);
    expect(change(off, moved, "moved", "r") >= LIT && Math.abs(change(off, moved, "beside", "r")) <= STILL,
      "moved, its light goes with it", `redness ${change(off, moved, "moved", "r")} where it is now, `
      + `${change(off, moved, "beside", "r")} where it was`);
    must(node, `server kill @e[tag=${TEST_TAG}]`);
    const dropped = read(node, summon(centre, "item", [0, 0.2, 0], droppedItem(LISTED_ITEM)), spots);
    expect(change(off, dropped, "beside", "b") >= LIT, "a listed item dropped on the pad lights it in its colour",
      `blueness ${change(off, dropped, "beside", "b")}`);
    must(node, `luminel:packs off ${TEST_PACK}`);
    expect(movingLightsPlaced(node, 0), "with the packs off again, no light is placed",
      must(node, "luminel:status").entity_lights);
    const back = read(node, "", spots);
    expect(Math.abs(change(off, back, "beside", "b")) <= STILL, "with the packs off again, the pad is as it was",
      `blueness ${change(off, back, "beside", "b")}`);
    must(node, `server kill @e[tag=${TEST_TAG}]`);
    photographNightScene(node, centre);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?luminel:packs off ${TEST_PACK}`);
    send(node, `?server kill @e[tag=${TEST_TAG}]; ?${holds("mainhand", "air")}; ?${holds("offhand", "air")}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

// Where the level-change check takes the player in the nether: onto its bedrock roof, clear of every block.
const NETHER_ROOF = "8 128 8";

/** Takes the player into a dimension at a place, and waits until the client has the level and its chunks round them. */
function travel(node, dimension, place) {
  must(node, `camera reset; server execute in minecraft:${dimension} run tp @p ${place} 0 0; wait 40t; `
    + `settle timeout=${WORLD_SECONDS}s`, WORLD_SECONDS + REPLY_SECONDS);
}

// The lights of light files come back after a portal (docs/light-files.md): the player holding a soul torch on the pad
// with Luminel's built-in pack on turns it blue; taken to the nether and back, the light is placed again and the pad
// turns blue again.
function checkLevelChange(node, start) {
  if (!drawsHere(node, "level-change")) {
    return;
  }
  const centre = layPad(node, start);
  const spots = { beside: onPad(centre, MOVING_SPOT_EAST, 0) };
  const pad = pos(centre).replaceAll(",", " ");
  const camera = `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}; wait ${SETTLE}`;
  try {
    send(node, `?luminel:packs off ${VANILLA_PACK}`);
    const off = read(node, `server tp @p ${pad} 0 0; ${holds("mainhand", "soul_torch")}; wait ${SETTLE}`, spots);
    must(node, `luminel:packs on ${VANILLA_PACK}`);
    expect(movingLightsPlaced(node, 1), "the built-in pack on, the soul torch the player holds is given a light",
      must(node, "luminel:status").entity_lights);
    const before = read(node, "", spots);
    expect(blueOverRed(before.beside) - blueOverRed(off.beside) >= BLUER,
      "before the trip, a held soul torch turns the pad round the player blue",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(before.beside)} with it`);
    travel(node, "the_nether", NETHER_ROOF);
    travel(node, "overworld", pad);
    must(node, camera);
    expect(movingLightsPlaced(node, 1), "back from the nether, the soul torch is given a light again",
      must(node, "luminel:status").entity_lights);
    const after = read(node, "", spots);
    expect(blueOverRed(after.beside) - blueOverRed(off.beside) >= BLUER,
      "back from the nether, the held soul torch turns the pad blue again",
      `blue over red ${blueOverRed(off.beside)} without the pack, ${blueOverRed(after.beside)} back from the nether`);
  } finally {
    send(node, `?luminel:packs off ${VANILLA_PACK}; ?${holds("mainhand", "air")}`);
  }
}

// Warm white, about the game's own block light on white.
const WARM_WHITE = "ffe2b0";

// A warm-white strip standing in reads no cooler or darker beside it than its blocks' game light alone (plan 5).
function checkStandInWarm(node, start) {
  if (!drawsHere(node, "stand-in-warm")) {
    return;
  }
  if (!must(node, "luminel:status").stand_ins) {
    skip("stand-in-warm", "the backend drawing has no light stand in");
    return;
  }
  const centre = layPad(node, start);
  const { cells, ends } = standInStrip(centre);
  const spots = { beside: onPad(centre, 0, 1) };
  const warmth = (reading) => Math.round(reading.beside.r - reading.beside.b);
  const colour = ({ beside }) => [beside.r, beside.g, beside.b].map(Math.round).join(" ");
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    const standing = read(node, `luminel:light add strip ${ends} colour=${WARM_WHITE} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "stand-in-warm");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1, "the warm-white strip stands in for each of its blocks",
      `${placed.stands_in_for} blocks; ${must(node, "luminel:status").standing_in}`);
    expect(warmth(standing) >= warmth(alone) && standing.beside.r >= alone.beside.r - STILL,
      "standing in for its blocks' game light, a warm-white strip leaves the pad beside it as warm as that light did",
      `${colour(alone)} by the game's light alone, red ${warmth(alone)} over blue; ${colour(standing)} standing in, `
      + `red ${warmth(standing)} over blue`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

// The dim room check: a red strip hung this many blocks over the middle of the closed room's floor, facing down, half
// as long as this each way, its reach, and the game light levels its cells give off in turn, from none, at each of the
// brightness settings named, Moody and the default; the blackstone laid under it, read texel by texel at every other
// texel of a block's 16, each spot a square reaching this far; how much of its texture's contrast, the texels'
// deviation over their mean, under the game's light alone at the highest of those levels and the default brightness,
// where the picture holds it best, the block must keep under the strip, and at most show; how much brighter, 0-255,
// it may read under the strip at a lower level than at the next higher, as its hue comes to count from level 6 and
// takes a little of the red; and how far south of the strip the white floor is read, at the level and the setting
// named.
const DIM_ROOM_STRIP_HIGH = 2;
const DIM_ROOM_STRIP_HALF = 2;
const DIM_ROOM_REACH = 6;
const DIM_ROOM_LEVELS = [0, 2, 4, 6];
const DIM_ROOM_BRIGHTNESS = { default: 0.5, Moody: 0 };
const TEXELS = 16;
const TEXEL_SPOT = 1 / 40;
const TEXTURE_KEPT = [0.85, 1.15];
const DIM_ROOM_RISE = 2;
const DIM_ROOM_WHITE_SOUTH = 2;
const DIM_ROOM_WHITE_AT = { level: 4, brightness: "default" };

/** The spots at every other texel of the block under a point of its top face, by name. */
function texelSpots(at) {
  const [x, y, z] = [Math.floor(at[0]), at[1] + SURFACE, Math.floor(at[2])];
  const along = Array.from({ length: TEXELS / 2 }, (_, texel) => (2 * texel + 1.5) / TEXELS);
  return Object.fromEntries(along.flatMap((east, column) => along.map((south, row) =>
    [`t${column}_${row}`, [x + east, y, z + south]])));
}

/** A texture's contrast in a reading of its texels: their brightnesses' deviation over their mean, and that mean. */
function contrast(reading, spots) {
  const lumas = Object.keys(spots).map((name) => reading[name].luma);
  const mean = lumas.reduce((sum, luma) => sum + luma, 0) / lumas.length;
  const deviation = Math.sqrt(lumas.reduce((sum, luma) => sum + (luma - mean) ** 2, 0) / lumas.length);
  return { mean, contrast: deviation / mean };
}

/**
 * The dim room with the strip's cells giving off a level of game light: the blackstone's texels and the white floor
 * by that light alone and under the strip standing in, which is taken away again.
 */
function dimRoomAt(node, level, strip, spots) {
  fillBlocks(node, strip.cells, `light[level=${level}]`);
  const alone = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots.texels, TEXEL_SPOT);
  const whiteAlone = readPoints(node, "", spots.white, SPOT).white;
  must(node, `luminel:light add strip ${strip.ends} colour=ff0000 reach=${DIM_ROOM_REACH} facing=0,-1,0 standin=on`);
  const under = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots.texels, TEXEL_SPOT);
  const whiteUnder = readPoints(node, "", spots.white, SPOT).white;
  must(node, "luminel:light remove strip");
  return { level, alone: contrast(alone, spots.texels), under: contrast(under, spots.texels), whiteAlone, whiteUnder };
}

/**
 * Whether the blackstone kept its texture at every level, against its contrast where the picture holds it best, and
 * read no brighter under the strip at a lower level.
 */
function dimRoomHeld(rows, best) {
  const kept = rows.every(({ alone, under }) => under.contrast >= TEXTURE_KEPT[0] * best
    && under.contrast <= TEXTURE_KEPT[1] * best && under.mean > alone.mean);
  const falling = rows.every((row, at) => at === 0 || rows[at - 1].under.mean <= row.under.mean + DIM_ROOM_RISE);
  return kept && falling;
}

// A dim room keeps its textures under a light (docs/plan.md 5): in the closed room, at the default and the Moody
// brightness, a red strip over the floor standing in for cells of each low game light level, from none, leaves the
// blackstone under it its texture, as contrasty as the game's light alone shows it and brighter, and no brighter at a
// lower level than at a higher, where a light kept its own colour on every surface of a dim room and the blackstone
// read flat, the brighter the dimmer the room; and the white floor beside it reddens with no more green than the
// game's light alone showed.
function checkDimRoom(node, start) {
  if (!ownShadingHere(node, "dim-room")) {
    return;
  }
  const centre = buildRoom(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const high = y + DIM_ROOM_STRIP_HIGH;
  const strip = {
    cells: `${x - DIM_ROOM_STRIP_HALF} ${high} ${z} ${x + DIM_ROOM_STRIP_HALF} ${high} ${z}`,
    ends: `${pos([x - DIM_ROOM_STRIP_HALF, high + 0.5, z + 0.5])} `
      + `${pos([x + DIM_ROOM_STRIP_HALF + 1, high + 0.5, z + 0.5])}`,
  };
  const spots = { texels: texelSpots(centre),
    white: { white: over(onPad(centre, 0, DIM_ROOM_WHITE_SOUTH), SURFACE) } };
  try {
    layPatch(node, centre, 1, "blackstone");
    must(node, `camera at ${pos(over(centre, ROOM_CAMERA_HEIGHT))} look ${pos(centre)}`);
    let best;
    for (const [brightness, gamma] of Object.entries(DIM_ROOM_BRIGHTNESS)) {
      must(node, `option gamma ${gamma}`);
      const rows = DIM_ROOM_LEVELS.map((level) => dimRoomAt(node, level, strip, spots));
      best ??= rows.at(-1).alone.contrast;
      expect(dimRoomHeld(rows, best), `at ${brightness} brightness, blackstone in a dim room keeps its texture under `
        + "a strip over it, and reads no brighter the dimmer the game's light",
        rows.map(({ level, alone, under }) => `level ${level}: contrast ${alone.contrast.toFixed(2)} alone, `
          + `${under.contrast.toFixed(2)} under the strip, brightness ${alone.mean.toFixed(1)}, `
          + `${under.mean.toFixed(1)}`).join("; "));
      if (brightness === DIM_ROOM_WHITE_AT.brightness) {
        const { whiteAlone, whiteUnder } = rows.find(({ level }) => level === DIM_ROOM_WHITE_AT.level);
        const redder = Math.round(tint(whiteUnder, "r") - tint(whiteAlone, "r"));
        expect(redder >= LIT && whiteUnder.g <= whiteAlone.g + STILL,
          "the white floor beside it reddens, with no more green than the game's light alone showed",
          `redness +${redder}, green ${Math.round(whiteAlone.g)} by the game's light alone, `
          + `${Math.round(whiteUnder.g)} under the strip`);
      }
    }
    must(node, `luminel:light add strip ${strip.ends} colour=ff0000 reach=${DIM_ROOM_REACH} facing=0,-1,0 standin=on; `
      + `wait ${STAND_IN_SETTLE}`);
    photograph(node, "dim-room");
  } finally {
    send(node, "?option reset");
    send(node, `?server fill ${strip.cells} minecraft:air`);
    send(node, `?server fill ${x - 1} ${y - 1} ${z - 1} ${x + 1} ${y - 1} ${z + 1} minecraft:white_concrete`);
  }
}

// A removed light gives its blocks' game light back as it fades (docs/plan.md 5): the light-blue strip of the stand-in
// check, standing in for its blocks and removed, is handed to the backend standing in for them on every frame of its
// fade (luminel:watch), and the pad beside it, sampled a tick apart, turns from the strip's blue back to the warm game
// light alone, part of the way on the way and never redder than that light, where letting its blocks go at once put
// their warm light back at once under the fading blue, paler and redder than either.
function checkStandInFade(node, start) {
  if (!drawsHere(node, "stand-in-fade")) {
    return;
  }
  if (!must(node, "luminel:status").stand_ins) {
    skip("stand-in-fade", "the backend drawing has no light stand in");
    return;
  }
  const centre = layPad(node, start);
  const { cells, first, ends } = standInStrip(centre);
  const spots = { beside: onPad(centre, 0, 1) };
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = read(node, `wait ${STAND_IN_SETTLE}`, spots);
    const standing = read(node, `luminel:light add strip ${ends} colour=${STAND_IN_COLOUR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const replies = send(node, `luminel:watch start ${pos(first)}; luminel:light remove strip; sample pixels `
      + `beside=@${pos(over(spots.beside, SURFACE))} r=${SPOT} every 1t x${FADE_SAMPLES}; luminel:watch stop`);
    const failed = replies.find((reply) => reply.ok === false);
    if (failed) {
      throw new Error(`watching the strip's fade: ${failed.err} ${failed.arg ?? ""}`);
    }
    const fading = (replies.at(-1).rows ?? []).filter((frame) => frame.fade > 0 && frame.fade < 1);
    expect(fading.length > 0 && fading.every((frame) => frame.stands_in > 0),
      "a removed stand-in light is handed standing in for its blocks on every frame of its fade",
      `${fading.length} frames: ` + fading.map((frame) => `${Number(frame.fade).toFixed(2)}:${frame.stands_in}`)
        .join(" "));
    const [blue, warm] = [standing.beside.r, alone.beside.r];
    const reds = replies.at(-2).rows.map((row) => Math.round(row.beside.r));
    const between = reds.some((red) => red > blue + FADE_BETWEEN[0] * (warm - blue)
      && red < blue + FADE_BETWEEN[1] * (warm - blue));
    const neverRedder = reds.every((red) => red <= warm + STILL);
    const back = reds.slice(FADE_GONE_BY - 1).every((red) => Math.abs(red - warm) <= STILL);
    expect(warm - blue >= STAND_IN_RED_LESS && between && neverRedder && back,
      "as it fades, the pad beside it turns from its blue back to the warm game light, no pop",
      `red ${Math.round(warm)} by the game's light alone, ${Math.round(blue)} standing in, then a tick apart `
        + reds.join(" "));
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

// The facing stand-in check: a pink strip before the white wall's face, facing away from it, its cells giving off the
// game's light, as far from the wall as a facing light fades out behind itself (LUMINEL_BEHIND_FADE). How high over
// the pad the rows of spots read on the wall lie, how far each row runs north and south of the pad's centre, the
// spots' spacing and radius, in blocks; the most a channel may differ between neighbours in a row, 0-255, and the
// least share of a spot's brightest channel its red and blue must show over its green; and where the second camera
// stands, west and north of the wall's middle, looking along the face.
const BEHIND_COLOUR = "ff3aa0";
const BEHIND_OFF = 0.5;
const BEHIND_ROWS = [0.6, 1.2, 1.8, 2.4];
const BEHIND_HALF = 1.5;
const BEHIND_STEP = 0.25;
const BEHIND_SPOT = 0.05;
const BEHIND_SMOOTH = 8;
const BEHIND_PINK = 0.3;
const BEHIND_ASKEW = [1.5, 3.5];

/** The spots read on the wall behind the facing stand-in strip: row by row, each from north to south. */
function behindSpots(centre) {
  const count = Math.round(2 * BEHIND_HALF / BEHIND_STEP) + 1;
  return BEHIND_ROWS.map((high) => Array.from({ length: count }, (_, at) => {
    const [x, y, z] = onFace(centre, high);
    return [x, y, z - BEHIND_HALF + at * BEHIND_STEP];
  }));
}

/**
 * Reads those spots, after a script of steps: the most a channel steps between neighbours in a row, and the least
 * pink a spot shows, its red and blue over its green as a share of its brightest channel.
 */
function readBehind(node, steps, rows) {
  const points = Object.fromEntries(rows.flatMap((row, high) => row.map((at, spot) => [`r${high}s${spot}`, at])));
  const reading = readPoints(node, steps, points, BEHIND_SPOT);
  const seen = rows.map((row, high) => row.map((_, spot) => reading[`r${high}s${spot}`]));
  const pink = ({ r, g, b }) => ((r + b) / 2 - g) / Math.max(r, g, b, 1);
  const step = (one, other) => Math.max(...["r", "g", "b"].map((channel) => Math.abs(one[channel] - other[channel])));
  return {
    step: Math.round(Math.max(...seen.flatMap((row) => row.slice(1).map((spot, at) => step(spot, row[at]))))),
    pink: Number(Math.min(...seen.flat().map(pink)).toFixed(2)),
  };
}

// The wall behind a facing light standing in for its blocks is smooth (docs/plan.md 5): the blocks' game light on it
// reads the strip's pink at every spot, neighbours alike, face on and askew, where pixels the strip's facing let go
// by the depth buffer's noise kept the warm game light in streaks.
function checkStandInFacing(node, start) {
  if (!drawsHere(node, "stand-in-facing")) {
    return;
  }
  if (!must(node, "luminel:status").stand_ins) {
    skip("stand-in-facing", "the backend drawing has no light stand in");
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const face = x + WALL_EAST;
  const cells = `${face - 1} ${y + 1} ${z - STAND_IN_HALF} ${face - 1} ${y + 1} ${z + STAND_IN_HALF}`;
  const strip = `luminel:light add strip ${pos([face - BEHIND_OFF, y + 1.5, z - STAND_IN_HALF])} `
    + `${pos([face - BEHIND_OFF, y + 1.5, z + STAND_IN_HALF + 1])} colour=${BEHIND_COLOUR} reach=${STRIP_BLOCK_LIGHT} `
    + "facing=-1,0,0 standin=on";
  const rows = behindSpots(centre);
  const askew = [face - BEHIND_ASKEW[0], centre[1] + FACE_CAMERA_HIGH, centre[2] - BEHIND_ASKEW[1]];
  try {
    faceTheWall(node, centre);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const front = readBehind(node, `${strip}; wait ${STAND_IN_SETTLE}`, rows);
    photograph(node, "stand-in-facing");
    const side = readBehind(node, `camera at ${pos(askew)} look ${pos(onFace(centre, FACE_CAMERA_HIGH))}`, rows);
    photograph(node, "stand-in-facing-askew");
    expect([front, side].every((seen) => seen.step <= BEHIND_SMOOTH && seen.pink >= BEHIND_PINK),
      "the wall behind a facing strip standing in for its blocks reads the strip's colour smoothly",
      `face on, neighbours within ${front.step}, pink at least ${front.pink}; askew, within ${side.step}, at least `
        + `${side.pink}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${wallBlocks(centre)} minecraft:air`);
  }
}

// The glowing blocks of the own-glow check, each so far east of the pad's centre and so high over it: the sea lantern
// hangs over the glowstone's top, which its light reaches; the reach of their lights, that of their light level; and
// how far past each block's outer face the pad beside it is read, in blocks.
const OWN_GLOW_BLOCKS = [["glowstone", -1, 0], ["sea_lantern", 1, 2]];
const OWN_GLOW_REACH = 15;
const OWN_GLOW_BESIDE = 1;

// A glowing block's light standing in leaves the block's own faces as the game lights them (docs/plan.md 5): a
// glowstone on the pad and a sea lantern hung over it to one side, each with a light-blue light standing in for it,
// keep their tops as they were, where their own light and each other's washed their glow out, while the pad beside
// each turns blue.
function checkOwnGlow(node, start) {
  if (!drawsHere(node, "own-glow")) {
    return;
  }
  if (!must(node, "luminel:status").stand_ins) {
    skip("own-glow", "the backend drawing has no light stand in");
    return;
  }
  const centre = layPad(node, start);
  const [x, y, z] = centre.map(Math.floor);
  const spots = Object.fromEntries(OWN_GLOW_BLOCKS.flatMap(([block, east, up]) => [
    [`${block}_top`, over(onPad(centre, east), up + 1 + SURFACE)],
    [`${block}_beside`, over(onPad(centre, east + Math.sign(east) * (0.5 + OWN_GLOW_BESIDE)), SURFACE)],
  ]));
  const lights = OWN_GLOW_BLOCKS.map(([block, east, up]) => `luminel:light add ${block} `
    + `${pos(onPad(over(centre, up + 0.5), east))} colour=${STAND_IN_COLOUR} reach=${OWN_GLOW_REACH} standin=on`);
  const moved = (before, after, name) => Math.max(...["r", "g", "b"].map((channel) =>
    Math.abs(Math.round(after[name][channel] - before[name][channel]))));
  try {
    OWN_GLOW_BLOCKS.forEach(([block, east, up]) => must(node,
      `server setblock ${x + east} ${y + up} ${z} minecraft:${block}`));
    const alone = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots, SPOT);
    const standing = readPoints(node, `${lights.join("; ")}; wait ${STAND_IN_SETTLE}`, spots, SPOT);
    photograph(node, "own-glow");
    for (const [block] of OWN_GLOW_BLOCKS) {
      const [top, beside] = [`${block}_top`, `${block}_beside`];
      expect(moved(alone, standing, top) <= STILL && change(alone, standing, beside, "b") >= BLUER,
        `a ${block.replace("_", " ")} standing in keeps its own top as the game lights it, the pad beside it blue`,
        `its top moved ${moved(alone, standing, top)} in a channel from the game's light alone, the pad beside it `
        + `blueness +${change(alone, standing, beside, "b")}`);
    }
  } finally {
    OWN_GLOW_BLOCKS.forEach(([, east, up]) => send(node, `?server setblock ${x + east} ${y + up} ${z} minecraft:air`));
  }
}

// --- Ships -----------------------------------------------------------------------------------------------------------

// The deck of the ship the ship checks build: white concrete one block thick on the pad, reaching so many blocks each
// way from its centre, which lies so far west of the pad's centre; and how far east the ship is then moved, in blocks,
// so that the deck's centre lies as far east of the pad's centre, its old place past the reach of a light over it.
const DECK_HALF = 2;
const DECK_WEST = 4;
const SHIP_MOVE = 8;
// How far a ship's deck lies over the pad it rests on, in blocks: its top face, one block up.
const DECK_HEIGHT = 1;
// How far from the player, who stands south of the pad, the ship just assembled is looked for, in blocks.
const SHIP_SEARCH = 64;

/**
 * Whether Sable's ships are read on this run: luminel:status says so where Sable is installed beside a companion
 * Luminel reads (--mods sable brings it). Where they are not, the check is skipped, saying so, and the caller plays no
 * further.
 */
function sableHere(node, check) {
  const status = must(node, "luminel:status");
  if (status.sable !== true) {
    skip(check, "no Sable here, whose ships it builds (--mods sable brings it)", `sable ${status.sable}`);
    return false;
  }
  return true;
}

/**
 * Lays a deck of white concrete on the pad centred on a point of its surface and assembles it into a ship with Sable's
 * command, which rests on the pad: its id, Sable's UUID for it, and where its pose puts it, as Blockpilot lists it.
 */
function buildShip(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const corners = `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y} ${z + DECK_HALF}`;
  fillBlocks(node, corners, "white_concrete");
  return assembleShip(node, corners);
}

/**
 * Assembles the blocks between two corners, x y z x y z, into a ship with Sable's command, which comes to rest on the
 * pad: its id and where its pose puts it, as Blockpilot lists the nearest ship.
 */
function assembleShip(node, corners) {
  must(node, `server sable assemble area ${corners}; wait 20t`);
  const nearest = must(node, `sable:list ${SHIP_SEARCH}`).rows?.[0];
  if (!nearest) {
    throw new Error(`no ship was assembled from the blocks between ${corners}`);
  }
  return { id: nearest.id, at: nearest.at_abs };
}

/** Where a place in a ship's plot is in the world now, as Blockpilot's sable:world finds it. */
function inWorld(node, plot) {
  return must(node, `sable:world ${pos(plot)}`).world;
}

// A light given at a block of a Sable ship's plot is drawn where the ship shows that block (docs/plan.md 3): a red
// light hung over a ship's white deck, at its place in the ship's plot, tints the deck under it, and once the ship is
// moved eight blocks east, the deck where it is then, the pad where it was as it was. Skipped without Sable.
function checkShipLight(node, start) {
  if (!drawsHere(node, "ship-light") || !sableHere(node, "ship-light")) {
    return;
  }
  const centre = layPad(node, start);
  const ship = buildShip(node, onPad(centre, -DECK_WEST));
  try {
    const spots = { west: over(onPad(centre, -DECK_WEST), DECK_HEIGHT),
      east: over(onPad(centre, SHIP_MOVE - DECK_WEST), DECK_HEIGHT) };
    const before = read(node, "", spots);
    const { plot } = must(node, `sable:plot ${ship.id} ${pos(over(spots.west, LIGHT_HEIGHT))}`);
    const lit = read(node, `luminel:light add aboard ${pos(plot)} colour=red reach=${LIGHT_REACH}`, spots);
    const [x, y, z] = ship.at;
    const moved = read(node, `server sable teleport ${ship.id} ${x + SHIP_MOVE} ${y} ${z}`, spots);
    const [westLit, eastLit, eastMoved, westMoved] = [change(before, lit, "west", "r"),
      change(before, lit, "east", "r"), change(before, moved, "east", "r"), change(before, moved, "west", "r")];
    expect(westLit >= LIT && Math.abs(eastLit) < STILL && eastMoved >= LIT && Math.abs(westMoved) < STILL,
      "a light at a block of a ship's plot lights the ship's deck where the ship is, and moves with it",
      `deck +${westLit}, pad ${SHIP_MOVE} blocks east ${eastLit}; ship moved east: deck there +${eastMoved}, `
        + `where it was ${westMoved}`);
  } finally {
    send(node, `?server sable remove ${ship.id}`);
  }
}

// --- Create's contraptions -------------------------------------------------------------------------------------------

// The contraption the check builds at the pad's centre: a creative motor on the pad under a mechanical bearing facing
// up, which turns an arm of slime blocks, a block of smooth quartz at its end so many blocks from the axis. The motor
// turns at so many rpm (0.3 degrees a tick each) for so many ticks a turn, about a quarter turn, and the bearing never
// places its blocks back (its third mode), so the arm rests where the motor is taken away.
const ARM = 3;
const ARM_HEIGHT = 2;
const MOTOR_RPM = 8;
const TURN_WAIT = "40t";
const NEVER_PLACE = 2;
// How far apart the arm's end must come to rest from one turn to the next for the check to tell the places apart.
const ARM_MOVED = 1.5;

/** Whether the run brings Create, whose contraption the check builds; where not, the check is skipped, saying so. */
function createHere(check) {
  if (!RUN.mods.includes("create")) {
    skip(check, "no Create here, whose contraption it builds (--mods create brings it)");
    return false;
  }
  return true;
}

/** Builds the bearing and its arm, east of it, over the block of the pad's centre, without the motor. */
function buildArm(node, [x, y, z]) {
  const high = y + ARM_HEIGHT;
  must(node, `server setblock ${x} ${y + 1} ${z} create:mechanical_bearing[facing=up]{ScrollValue:${NEVER_PLACE}}; `
    + `server fill ${x} ${high} ${z} ${x + ARM - 1} ${high} ${z} minecraft:slime_block; `
    + `server setblock ${x + ARM} ${high} ${z} minecraft:smooth_quartz`);
}

/**
 * Turns the arm on: sets the motor under the bearing, lets it turn and takes it away again, so the arm rests. Where
 * Create says the middle of the top of the arm's end is in the world then.
 */
function turnArm(node, [x, y, z]) {
  must(node, `server setblock ${x} ${y} ${z} create:creative_motor[facing=up]{ScrollValue:${MOTOR_RPM}}; `
    + `wait ${TURN_WAIT}; server setblock ${x} ${y} ${z} minecraft:air; wait ${SETTLE}`);
  const top = must(node, `luminel:contraption world ${x},${y + ARM_HEIGHT},${z} ${ARM + 0.5},1,0.5`).world;
  return over(top, SURFACE);
}

/** How far apart two places are, in blocks. */
function apart(one, other) {
  return Math.hypot(...one.map((coordinate, at) => coordinate - other[at]));
}

// A lamp on a Create contraption, lit as the guide has mods light theirs (docs/guide.md 5: from its movement
// behaviour's client tick, a leased group following the contraption's pose), lights the contraption where it is: the
// smooth quartz at the end of an arm on a bearing, made such a lamp with a red light over it, reads as it was while
// the lamps are out and red once lit; once the arm has turned on, its end reads red there, and the place it left not
// at all. Skipped without Create.
function checkContraption(node, start) {
  if (!drawsHere(node, "contraption") || !createHere("contraption")) {
    return;
  }
  const centre = layPad(node, start);
  const block = centre.map(Math.floor);
  const [x, y, z] = block;
  try {
    must(node, "luminel:contraption lamps off");
    buildArm(node, block);
    const first = turnArm(node, block);
    const before = readPoints(node, "", { first }, SPOT);
    const lit = readPoints(node, "luminel:contraption lamps on", { first }, SPOT);
    photograph(node, "contraption");
    const second = turnArm(node, block);
    const moved = readPoints(node, "", { first, second }, SPOT);
    photograph(node, "contraption-turned");
    const dark = readPoints(node, "luminel:contraption lamps off", { first, second }, SPOT);
    const [firstLit, secondLit, firstLeft] = [change(before, lit, "first", "r"), change(dark, moved, "second", "r"),
      change(dark, moved, "first", "r")];
    expect(apart(first, second) >= ARM_MOVED && firstLit >= LIT && secondLit >= LIT && Math.abs(firstLeft) < STILL,
      "a lamp on a Create contraption, lit by a pose of the contraption's, lights it where it is and moves with it",
      `arm's end +${firstLit}; arm turned on, its end ${apart(first, second).toFixed(1)} blocks off: `
        + `+${secondLit} there, where it was ${firstLeft}`);
  } finally {
    send(node, `?luminel:contraption lamps off; ?server setblock ${x} ${y} ${z} minecraft:air; `
      + `?server setblock ${x} ${y + 1} ${z} minecraft:air; ?wait 5t; ?server fill ${x - ARM} ${y} ${z - ARM} `
      + `${x + ARM} ${y + ARM_HEIGHT} ${z + ARM} minecraft:air`);
  }
}

// --- Ships' shadows --------------------------------------------------------------------------------------------------

// The ship the cabin check builds: a deck of grey concrete five blocks square on the pad, the deck's middle of white
// concrete, under a closed cabin of grey concrete round its edge, its walls one block thick and so many blocks high
// inside, roofed; the red light inside hangs in the middle of the cabin, of this reach, and the camera inside so high
// over its floor, looking down at it. The pad spot the cabin must keep dark lies so far beyond the outer face of its
// east wall, in blocks, within the light's reach; and the ship is then turned by so many degrees about the vertical.
const CABIN_HIGH = 3;
const CABIN_REACH = 8;
const CABIN_CAMERA = 2.6;
const CABIN_OUTSIDE = 2.5;
const CABIN_TURN = 45;
// How far the floor's tint under the light posed by the ship, in its plot's coordinates, may stray from its tint under
// the light given in the plot, as a share of that: the same light aboard, it lights the floor alike. One posed but not
// known to be aboard is lit as a light in the open world round the ship would be (+77 against +196).
const CABIN_POSED_LIKE = 0.1;
// The ship the roof check builds: a table, its top of grey concrete five blocks square on four legs so many blocks high
// at its corners; a red light two blocks over its top, of this reach, so far out that the pad past the table's
// shadow lies within it; the pad spot past the table's edge so far east of the light, in blocks, and how far west the
// table is then moved, in blocks, the light's spot no longer under it. The camera looks under the table from so far
// east of the light and so high over the pad.
const TABLE_HALF = 2;
const TABLE_LEGS = 2;
const TABLE_LIGHT = 2;
const TABLE_REACH = 16;
const TABLE_EDGE = 7.5;
const TABLE_MOVE = 4;
const TABLE_CAMERA_EAST = 9.5;
const TABLE_CAMERA_HEIGHT = 1.2;
// How much the pad past the table's edge must redden at least: it lies near the end of the light's reach.
const EDGE_LIT = 20;

/**
 * Whether ships' shadows can be checked on this run: light is drawn with shadows, and Sable's ships are read. Where
 * either is not, the check is skipped, saying so, and the caller plays no further.
 */
function shipShadowsHere(node, check) {
  return shadowsHere(node, check) && sableHere(node, check);
}

/**
 * Builds the cabin on the pad, centred on a point of its surface, and assembles it into a ship: the ship, and the
 * places in its plot of the light inside, the floor under it and the camera over it.
 */
function buildCabin(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const shell = `${x - DECK_HALF} ${y} ${z - DECK_HALF} ${x + DECK_HALF} ${y + CABIN_HIGH + 1} ${z + DECK_HALF}`;
  send(node, `?server fill ${shell} minecraft:gray_concrete hollow`);
  fillBlocks(node, `${x - DECK_HALF + 1} ${y} ${z - DECK_HALF + 1} ${x + DECK_HALF - 1} ${y} ${z + DECK_HALF - 1}`,
    "white_concrete");
  const ship = assembleShip(node, shell);
  const floor = [x + 0.5, y + 1, z + 0.5];
  const plot = (place) => must(node, `sable:plot ${ship.id} ${pos(place)}`).plot;
  return { ship, light: plot(over(floor, LIGHT_HEIGHT)), floor: plot(floor), eye: plot(over(floor, CABIN_CAMERA)) };
}

/**
 * Runs a script of steps, then reads the cabin's floor from inside it, where the ship shows it now, and the pad spot
 * outside from over the pad: each one's mean colour by its name.
 */
function readCabin(node, steps, cabin, outside, centre) {
  if (steps) {
    must(node, steps);
  }
  const [eye, floor] = [inWorld(node, cabin.eye), inWorld(node, cabin.floor)];
  const inside = read(node, `camera at ${pos(eye)} look ${pos(floor)}`, { floor });
  const pad = read(node, `camera at ${pos(over(centre, CAMERA_HEIGHT))} look ${pos(centre)}`, { outside });
  return { ...inside, ...pad };
}

// A ship's blocks stop light as the world's do (docs/plan.md 5): a red light in a closed cabin aboard a ship tints the
// cabin's floor and leaves the pad outside the cabin's wall, within its reach, as it was; again once the ship is turned
// 45 degrees, and again given in a pose of the ship in its plot's coordinates, as a mod's own may be, which lights the
// floor as the light given in the plot does. Without ships' shadows the light passes the cabin's walls to the pad.
// Skipped without Sable.
function checkShipCabin(node, start) {
  if (!shipShadowsHere(node, "ship-cabin")) {
    return;
  }
  const centre = layPad(node, start);
  const deck = onPad(centre, -DECK_WEST);
  const cabin = buildCabin(node, deck);
  const outside = onPad(deck, DECK_HALF + 0.5 + CABIN_OUTSIDE);
  try {
    const before = readCabin(node, "", cabin, outside, centre);
    const lit = readCabin(node, `luminel:light add cabin ${pos(cabin.light)} colour=red reach=${CABIN_REACH}`, cabin,
      outside, centre);
    photographCabin(node, cabin, "cabin");
    const [x, y, z] = cabin.ship.at;
    const turnedLit = readCabin(node, `server sable teleport ${cabin.ship.id} ${x} ${y} ${z} ${CABIN_TURN} 0; `
      + `wait ${SETTLE}`, cabin, outside, centre);
    photographCabin(node, cabin, "cabin-turned");
    const turned = readCabin(node, "luminel:light remove cabin", cabin, outside, centre);
    const posedLit = readCabin(node, `luminel:pose ship ${pos(cabin.light)}; luminel:light add cabin `
      + `${pos(cabin.light)} colour=red reach=${CABIN_REACH}`, cabin, outside, centre);
    const [floor, pad] = [change(before, lit, "floor", "r"), change(before, lit, "outside", "r")];
    const [turnedFloor, turnedPad] = [change(turned, turnedLit, "floor", "r"),
      change(turned, turnedLit, "outside", "r")];
    const [posedFloor, posedPad] = [change(turned, posedLit, "floor", "r"), change(turned, posedLit, "outside", "r")];
    expect(floor >= LIT && Math.abs(pad) < STILL && turnedFloor >= LIT && Math.abs(turnedPad) < STILL,
      "a light in a closed cabin aboard a ship lights its floor and not the pad outside its wall, turned or not",
      `floor +${floor}, pad outside ${pad}; turned ${CABIN_TURN} degrees: floor +${turnedFloor}, pad outside `
        + `${turnedPad}`);
    expect(Math.abs(posedFloor - turnedFloor) <= turnedFloor * CABIN_POSED_LIKE && Math.abs(posedPad) < STILL,
      "posed by the ship in its plot's coordinates, as a mod's own pose may, the light is still aboard, lit alike",
      `floor +${posedFloor} against +${turnedFloor} given in the plot, pad outside ${posedPad}`);
  } finally {
    send(node, `?luminel:light clear; ?luminel:pose none; ?server sable remove ${cabin.ship.id}`);
  }
}

/** Keeps a screenshot of the lit cabin from a corner inside it, when the run keeps them. */
function photographCabin(node, cabin, scene) {
  if (!RUN.shots) {
    return;
  }
  const [eye, floor] = [inWorld(node, cabin.eye), inWorld(node, cabin.floor)];
  must(node, `camera at ${pos(eye)} look ${pos(onPad(floor, 0.9, 0.9))}; wait ${SETTLE}`);
  photograph(node, scene);
}

/**
 * Builds the table on the pad, its top centred over a point of the pad's surface, and assembles it into a ship: the
 * ship.
 */
function buildTable(node, at) {
  const [x, y, z] = at.map(Math.floor);
  const top = y + TABLE_LEGS;
  for (const [legX, legZ] of [[-1, -1], [-1, 1], [1, -1], [1, 1]]) {
    const [lx, lz] = [x + legX * TABLE_HALF, z + legZ * TABLE_HALF];
    fillBlocks(node, `${lx} ${y} ${lz} ${lx} ${top - 1} ${lz}`, "gray_concrete");
  }
  fillBlocks(node, `${x - TABLE_HALF} ${top} ${z - TABLE_HALF} ${x + TABLE_HALF} ${top} ${z + TABLE_HALF}`,
    "gray_concrete");
  return assembleShip(node, `${x - TABLE_HALF} ${y} ${z - TABLE_HALF} ${x + TABLE_HALF} ${top} ${z + TABLE_HALF}`);
}

// A ship's blocks shadow a light in the world, and the shadow follows the ship (docs/plan.md 5): a red light two
// blocks over a table assembled into a ship leaves the pad under it as it was and tints the pad past the table's edge;
// once the table is moved four blocks west, the light still, the pad under the light is tinted. Without ships'
// shadows the light passes the table's top; with a ship volume not worked out again as the ship moves, the old shadow
// moves with the table and keeps the pad under the light dark. Skipped without Sable.
function checkShipRoof(node, start) {
  if (!shipShadowsHere(node, "ship-roof")) {
    return;
  }
  const centre = layPad(node, start);
  const middle = onPad(centre, -DECK_WEST);
  const ship = buildTable(node, middle);
  const light = over(middle, TABLE_LEGS + 1 + TABLE_LIGHT);
  const spots = { under: middle, edge: onPad(middle, TABLE_EDGE) };
  try {
    must(node, `camera at ${pos(over(onPad(middle, TABLE_CAMERA_EAST), TABLE_CAMERA_HEIGHT))} `
      + `look ${pos(middle)}; wait ${SETTLE}`);
    const before = read(node, "", spots);
    const lit = read(node, addLight("roof", light, "red", TABLE_REACH), spots);
    photograph(node, "roof");
    const [x, y, z] = ship.at;
    const moved = read(node, `server sable teleport ${ship.id} ${x - TABLE_MOVE} ${y} ${z}`, spots);
    photograph(node, "roof-moved");
    const bare = read(node, "luminel:light remove roof", spots);
    const [under, edge, uncovered] = [change(before, lit, "under", "r"), change(before, lit, "edge", "r"),
      change(bare, moved, "under", "r")];
    expect(Math.abs(under) < STILL && edge >= EDGE_LIT && uncovered >= LIT,
      "a ship's table keeps a light over it off the pad under it, and its shadow goes with the table",
      `under the light ${under}, past the table's edge +${edge}; table moved ${TABLE_MOVE} blocks west: under the `
        + `light +${uncovered}`);
  } finally {
    send(node, `?luminel:light clear; ?server sable remove ${ship.id}`);
  }
}

/**
 * The pass's average time on the GPU in milliseconds, as luminel:status reports it, with a grid of that many lights in
 * view from high over them; null while the pass goes untimed.
 */
function passTime(node, [x, y, z], count) {
  send(node, "?luminel:light clear");
  must(node, `wait 5t; luminel:grid ${count} ${TIMER_SPACING} ${TIMER_REACH}; `
    + `camera at ${pos([x, y + EYE_HEIGHT + TIMER_HEIGHT, z])} look ${pos([x, y, z + 0.001])}; wait ${TIMER_SETTLE}`);
  const average = /^pass (-?[0-9.]+) ms avg/.exec(must(node, "luminel:status").pass);
  return average ? Number(average[1]) : null;
}

// The pass's timer measures the pass (docs/plan.md 5): with a grid of reach-8 lights seen from 48 blocks over it, as
// the plan's costs are measured, one light's pass reads no less than the timer's error below nothing, and 64 lights'
// clearly more than one's. A timer that brackets the pass badly reads well below zero, and further under a shader
// pack, as 1.21.11's did on macOS's OpenGL once each light drew only its own part of the screen. Where the status says
// the pass goes untimed, it is skipped.
function checkTimer(node, start) {
  if (!drawsHere(node, "timer")) {
    return;
  }
  const one = passTime(node, start, 1);
  const many = passTime(node, start, TIMER_MANY);
  if (one === null || many === null) {
    skip("timer", "the pass goes untimed here", must(node, "luminel:status").pass);
    return;
  }
  expect(one > -TIMER_ERROR_MS && many >= one + TIMER_MORE_MS,
    `the pass's timer reads one light within its error of nothing or more, and ${TIMER_MANY} clearly more`,
    `1 light ${one} ms, ${TIMER_MANY} lights ${many} ms`);
}

// The checks, in the order they play: what each says held, and whether it is a smoke check, played on every node.
const CHECKS = {
  loads: { run: checkLoads, smoke: true, about: "the game starts with Luminel, whose commands answer for Blockpilot" },
  "in-world": { run: checkInWorld, smoke: true, about: "a fresh flat world is made and joined" },
  lights: {
    run: checkLights, smoke: true,
    about: "a red light, then a blue, tints the pad under it and nothing past its reach, and goes once removed",
  },
  packs: {
    run: checkPacks, smoke: true,
    about: "under a shader pack no light is drawn by default, and asked for, it is drawn over the pack's picture",
  },
  contract: {
    run: checkContract, smoke: true,
    about: "a shader pack declaring Luminel's contract draws the lights itself, tinting the pad under each",
  },
  fog: { run: checkFog, smoke: false, about: "inside a pack, a far red pool is thinned by the pack's fog" },
  bloom: { run: checkBloom, smoke: false, about: "inside a pack, a red pool blooms onto the pad beside it" },
  moves: { run: checkMoves, smoke: false, about: "a light moved lights where it is now and no longer where it was" },
  fades: { run: checkFades, smoke: false, about: "a removed light fades out over a few ticks, no pop" },
  glow: {
    run: checkGlow, smoke: false,
    about: "a mod's glow drawn from the announced moment crosses with its light without a flash",
  },
  smooth: {
    run: checkSmooth, smoke: false,
    about: "a light recoloured is eased over the tick, frame by frame, unless its group is not smooth",
  },
  segment: { run: checkSegment, smoke: false, about: "a segment light lights a band along its whole length" },
  spot: { run: checkSpot, smoke: false, about: "a spot light lights the pad within its cone and nowhere else" },
  overlap: {
    run: checkOverlap, smoke: false,
    about: "overlapping lights share the headroom the surface has left rather than clip to white",
  },
  strength: {
    run: checkStrength, smoke: false,
    about: "a lone light keeps its strength on a surface the night already lights, as on a dark room's floor",
  },
  surface: {
    run: checkSurface, smoke: false,
    about: "light takes on a surface's own colour: less on lime wool, little on black, all of it on the white pad",
  },
  cap: { run: checkCap, smoke: false, about: "more lights than the cap draw the best ones, and nothing crashes" },
  sight: {
    run: checkSight, smoke: false,
    about: "a light in sight is drawn before more lights than the cap out of sight",
  },
  debug: {
    run: checkDebug, smoke: false,
    about: "the debugging commands name a light past the backend's cap, count an owner's lights, toggle the overlay",
  },
  room: { run: checkRoom, smoke: false, about: "a red and a blue light in a closed room tint the floor, each its own" },
  walls: { run: checkWalls, smoke: false, about: "a wall keeps a light off the pad behind it, unless shadows are off" },
  mounted: {
    run: checkMounted, smoke: false,
    about: "a strip on a wall's face and a light inside a lamp block light round them",
  },
  end: { run: checkEnd, smoke: false, about: "a strip lying on the pad lights the wall it ends at" },
  cove: { run: checkCove, smoke: false, about: "a strip along a wall's foot lights the wall brightest by the strip" },
  housing: {
    run: checkHousing, smoke: false, about: "a strip under a carpet lights the pad beside it, not the carpet's top",
  },
  corner: {
    run: checkCorner, smoke: false,
    about: "a strip flush in a corner lights both surfaces beside it brightest at the strip",
  },
  "grey-wall": {
    run: checkGreyWall, smoke: false,
    about: "a strip on a grey wall, its blocks giving off the game's light, lights the wall by it in its colour",
  },
  "stand-in": {
    run: checkStandIn, smoke: false,
    about: "a light standing in for its blocks' game light shows in its own colour, not pale over their warm white",
  },
  "stand-in-warm": {
    run: checkStandInWarm, smoke: false,
    about: "a warm-white light standing in for its blocks' game light reads as warm as that light did",
  },
  "stand-in-fade": {
    run: checkStandInFade, smoke: false,
    about: "a removed stand-in light gives its blocks' warm game light back as it fades, not at once",
  },
  "stand-in-facing": {
    run: checkStandInFacing, smoke: false,
    about: "the wall behind a facing light standing in for its blocks reads the light's colour smoothly, no streaks",
  },
  "dim-room": {
    run: checkDimRoom, smoke: false,
    about: "a dim room's blackstone keeps its texture under a strip, and reads no brighter the dimmer the room",
  },
  "own-glow": {
    run: checkOwnGlow, smoke: false,
    about: "a glowing block's light standing in leaves the block's own faces as the game lights them",
  },
  "block-lights": {
    run: checkBlockLights, smoke: false,
    about: "a resource pack gives a block a light in its colour, read again as the game loads its resources",
  },
  "entity-lights": {
    run: checkEntityLights, smoke: false,
    about: "a resource pack gives a held item, an entity and a dropped item lights in its colours, which follow them",
  },
  "level-change": {
    run: checkLevelChange, smoke: false,
    about: "a held item's light from a resource pack comes back after a trip to the nether and back",
  },
  "ship-light": {
    run: checkShipLight, smoke: false,
    about: "a light at a block of a Sable ship's plot lights the ship's deck where it is, and moves with it",
  },
  "ship-cabin": {
    run: checkShipCabin, smoke: false,
    about: "a light in a closed cabin aboard a Sable ship lights its floor and not the pad outside, turned or posed",
  },
  "ship-roof": {
    run: checkShipRoof, smoke: false,
    about: "a Sable ship's table shadows the pad under a light over it, and its shadow goes with the table",
  },
  contraption: {
    run: checkContraption, smoke: false,
    about: "a lamp on a Create contraption, lit by a pose of the contraption's, lights it where it is and moves along",
  },
  timer: { run: checkTimer, smoke: false, about: "the pass's timer reads above zero, and more for more lights" },
  quiet: { run: checkQuiet, smoke: true, about: "the log holds nothing against Luminel's shaders" },
};

/** What the run brings, as messages name it: its setup and other mods, "sodium with sable", or plain for neither. */
function runSetup() {
  return described(RUN.setup === PLAIN ? null : RUN.setup, RUN.mods) || PLAIN;
}

/** Whether the run brings nothing into the run folder: no renderer and no other mod. */
function plainRun() {
  return RUN.setup === PLAIN && RUN.mods.length === 0;
}

/**
 * Readies a node's run folder for the run: takes out whatever an earlier renderer run left there, and puts the run's
 * renderer and other mods in; whether it did. A client already running cannot be given them, nor be trusted to have
 * none when some were left in, so the run plays on it only when it was started under just what the run brings.
 */
async function prepareRun(node) {
  if (answers(node)) {
    if ((rendererLeft(node) ?? PLAIN) !== runSetup()) {
      throw new GameGone(`${node}'s dev client runs already, under ${rendererLeft(node) ?? "no renderer"}: close it, `
        + `so that the run starts one under ${runSetup()}`);
    }
    return false;
  }
  clearRenderer(node);
  if (plainRun()) {
    return false;
  }
  let prepared;
  try {
    prepared = await prepareRenderer(node, RUN.setup === PLAIN ? null : RUN.setup, RUN.mods);
  } catch (error) {
    clearRenderer(node);
    throw new GameGone(`${runSetup()} could not be put into ${node}'s run folder: ${error.message}`);
  }
  console.log(`  with ${[...prepared.mods, prepared.pack].filter(Boolean).map((build) => build.name).join(", ")}`
    + `${prepared.beside.length ? `; beside them in run/mods: ${prepared.beside.join(", ")}` : ""}`);
  return true;
}

/**
 * Takes the run's renderer out of a node's run folder once its client has closed, or, when the client is kept
 * running, says how to once it is closed.
 */
function finishRun(node, kept) {
  if (kept) {
    console.log(`  ${runSetup()} stays in ${node}'s run folder while its client runs: once it is closed, `
      + `node tools/renderers.mjs --clear ${node}, or the next play test, takes it out`);
    return;
  }
  const deadline = Date.now() + QUIT_SECONDS * 1000;
  while (answers(node) && Date.now() < deadline) {
    spawnSync("sleep", ["1"]);
  }
  clearRenderer(node);
}

/** Plays the checks chosen on one node, starting its client if need be and closing it again unless kept. */
async function playNode(node, chosen, clientProperties, keep, backend) {
  console.log(`\n${node}${plainRun() ? "" : ` under ${runSetup()}`}`);
  let prepared = false;
  let started = false;
  let reached = true;
  const failedBefore = failures.length;
  const skippedBefore = skipped.length;
  try {
    prepared = await prepareRun(node);
    started = reachGame(node, clientProperties);
    const start = freshWorld(node);
    chosen.forEach((name) => runCheck(name, node, start, backend));
    leaveWorld(node, failures.length === failedBefore);
  } catch (error) {
    if (error instanceof GameGone) {
      console.error(`  ${error.message}`);
      reached = false;
    } else {
      expect(false, "the test world is made ready for the checks", error.message);
    }
  }
  for (let failed = failedBefore; failed < failures.length; failed++) {
    failures[failed] = `${node}: ${failures[failed]}`;
  }
  for (let passed = skippedBefore; passed < skipped.length; passed++) {
    skipped[passed] = `${node}: ${skipped[passed]}`;
  }
  if (started && !keep) {
    closeGame(node);
  }
  if (prepared) {
    finishRun(node, started && keep);
  }
  return reached;
}

async function main() {
  const args = process.argv.slice(2);
  if (args.includes("--list")) {
    const row = ([name, check]) => `${name.padEnd(12)}${check.smoke ? "smoke " : "      "}${check.about}`;
    Object.entries(CHECKS).forEach((check) => console.log(row(check)));
    return 0;
  }
  const valueOf = (option) => (args.includes(option) ? args[args.indexOf(option) + 1] : undefined);
  if (args.includes("--nodes") && valueOf("--nodes") !== "all") {
    console.error("--nodes takes only all, to play every Blockpilot node; --node <node> plays one");
    return 2;
  }
  const nodesPlayed = args.includes("--nodes") ? blockpilotNodes() : [valueOf("--node") ?? checkedIn()];
  const unknownNodes = nodesPlayed.filter((node) => !nodes().includes(node));
  if (unknownNodes.length) {
    console.error(`No such node: ${unknownNodes.join(", ")}. The nodes are ${nodes().join(", ")}.`);
    return 2;
  }
  // A jar is built for one Minecraft version and loader, named for it (blockpilot-<version>+<node>.jar), so it plays
  // that one node; Gradle would read a relative path from the node's folder, so it goes on whole.
  const blockpilotJar = valueOf("--blockpilot-jar") && resolve(valueOf("--blockpilot-jar"));
  const forNode = blockpilotJar && nodesPlayed.length === 1
    && basename(blockpilotJar).endsWith(`+${nodesPlayed[0]}.jar`);
  if (blockpilotJar && (!existsSync(blockpilotJar) || !forNode || args.includes("--nodes"))) {
    console.error("--blockpilot-jar takes one node and a jar there for it, blockpilot-<version>+<node>.jar: "
      + blockpilotJar);
    return 2;
  }
  const backend = valueOf("--backend") ?? "auto";
  RUN.setup = valueOf("--renderer") ?? PLAIN;
  RUN.mods = valueOf("--mods")?.split(",") ?? [];
  const unfit = nodesPlayed.flatMap((node) => [RUN.setup === PLAIN ? null : setupOn(RUN.setup, node).reason,
    otherModsOn(RUN.mods, node).reason]).filter(Boolean);
  if (unfit.length) {
    console.error(`${runSetup()}: ${unfit.join("; ")}. See node tools/renderers.mjs.`);
    return 2;
  }
  RUN.shipShadows = valueOf("--ship-shadows") ?? "on";
  if (!["on", "off"].includes(RUN.shipShadows)) {
    console.error("--ship-shadows takes on or off");
    return 2;
  }
  RUN.shots = valueOf("--shots") ? resolve(valueOf("--shots")) : null;
  if (RUN.shots) {
    mkdirSync(RUN.shots, { recursive: true });
  }
  const takesValue = ["--node", "--nodes", "--blockpilot-jar", "--backend", "--renderer", "--mods", "--ship-shadows",
    "--shots"];
  const named = args.filter((arg, i) => !arg.startsWith("--") && !takesValue.includes(args[i - 1]));
  const unknown = named.filter((name) => !CHECKS[name]);
  if (unknown.length) {
    console.error(`No such check: ${unknown.join(", ")}. See --list.`);
    return 2;
  }
  const wanted = (name) => (named.length ? named.includes(name) : !args.includes("--smoke") || CHECKS[name].smoke);
  const chosen = Object.keys(CHECKS).filter(wanted);
  const clientProperties = [blockpilotJar ? `-Pluminel.blockpilotJar=${blockpilotJar}`
    : `-Pluminel.blockpilot=${BLOCKPILOT_VERSION}`];
  const unreached = [];
  for (const node of nodesPlayed) {
    if (!(await playNode(node, chosen, clientProperties, args.includes("--keep"), backend))) {
      unreached.push(node);
    }
  }
  if (skipped.length) {
    console.log(`\n${skipped.length} skipped:\n  ${skipped.join("\n  ")}`);
  }
  if (failures.length) {
    console.log(`\n${failures.length} failed:\n  ${failures.join("\n  ")}`);
  }
  if (unreached.length) {
    console.log(`\nNot played, the game not reached: ${unreached.join(", ")}.`);
    return 2;
  }
  if (failures.length === 0) {
    console.log(skipped.length ? "\nEvery check held or was skipped." : "\nEvery check held.");
  }
  return failures.length === 0 ? 0 : 1;
}

process.exit(await main());
