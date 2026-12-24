#!/usr/bin/env node
// Plays Luminel in its dev client through Blockpilot (github.com/sparten11740/mc-blockpilot) and says what held. This
// is the harness; the checks live in tools/playtest/ by topic. Luminel's commands for Blockpilot (src/playtest) place
// lights through the public API and report how they are drawn, and the checks of light read what a light does to a
// white concrete pad at midnight, seen from straight above, with Blockpilot's pixels.
//
//   node tools/playtest.mjs [--node <node> | --nodes all] [--smoke] [--keep] [--backend <id>]
//     [--renderer <setup>] [--mods <mod,...>] [--graphics <setting,...>] [--ship-shadows off] [--game-fog off]
//     [--surface-grid off] [--face-normals off] [--detail full|half|third|quarter|auto] [--moon-yield off]
//     [--shots <folder>] [--blockpilot-jar <jar>] [--list] [check...]
//
//   node tools/playtest.mjs --depth-run <new-folder> [--node <node>] [--samples <count>]
//     [--stress [--cells] [--ownskip] | --foliage] [--detail <detail,...>] [--window <width>x<height>]
//
// --node plays one node (by default the checked-in one), --nodes all every node Blockpilot has a jar for; --smoke plays
// only the smoke checks and naming checks only those; --list names every check and what it plays. A client is started
// (with Blockpilot's release, or the jar --blockpilot-jar names) unless one answers, and quit at the end unless --keep.
// --backend holds the backend's pick for the run (none is the negative control), --ship-shadows off holds Sable ships'
// shadows off, --game-fog off draws the lights unfogged (game-fog's control), --surface-grid off reads surfaces' colors
// off the picture alone (dim-wall's control), and --face-normals off keeps every normal as rebuilt from the depth
// (hatching's control), and --detail has our renderer shade every pixel, or every 2nd, 3rd or 4th of every such row (by
// default auto, by the window's size as players have it; a depth run takes several), and --moon-yield off keeps the
// sky's light whole under the lights (wall-gradient's control). --renderer plays under a setup of tools/renderers.mjs
// (sodium, iris:<pack>, ...) and --mods with other mods it pins (sable, create, veil), put into the run folder for the
// run and taken out once the client has closed. From 26.2, --graphics vulkan or opengl selects the API at launch and
// checks the client's choice. The other --graphics settings go in options.txt for the run, including fabulous (Improved
// Transparency on 26.3+), semiblocking and blocking (chunk updates). Every run disables the idle frame cap and
// NeoForge's early loading window, which hangs while the display sleeps. --shots keeps a screenshot of each lit scene
// in a folder. The checks play in a fresh flat world, deleted once every check held. The exit code is 0 when every
// check held or was skipped, 1 when one failed, and 2 when a game could not be started or reached; a client the run
// started is quit, or else its Gradle run interrupted and ended, once it cannot be reached, does not close on quitting,
// or the run is stopped.
import { spawn, spawnSync } from "node:child_process";
import { existsSync, mkdirSync } from "node:fs";
import { basename, resolve } from "node:path";
import { parseArgs } from "node:util";
import { answers, GameGone, must, ready, REPLY_SECONDS, send } from "./blockpilot.mjs";
import {
  checkedIn, minecraftAtLeast, nodeProperties, nodes, ROOT, shellScript, sleep, treeProperties,
} from "./nodes.mjs";
import {
  clearRenderer, described, GRAPHICS, otherModsOn, prepareRenderer, rendererLeft, setupOn,
} from "./renderers.mjs";
import { SPACINGS } from "./depth-suite.mjs";
import * as bearers from "./playtest/bearers.mjs";
import * as colors from "./playtest/colors.mjs";
import * as counts from "./playtest/counts.mjs";
import { depthRun } from "./playtest/depth.mjs";
import * as detail from "./playtest/detail.mjs";
import * as diagnostics from "./playtest/diagnostics.mjs";
import * as entities from "./playtest/entities.mjs";
import * as fullBright from "./playtest/full-bright.mjs";
import * as hand from "./playtest/hand.mjs";
import * as lightFiles from "./playtest/light-files.mjs";
import * as lights from "./playtest/lights.mjs";
import * as motion from "./playtest/motion.mjs";
import * as packs from "./playtest/packs.mjs";
import * as particles from "./playtest/particles.mjs";
import * as ranking from "./playtest/ranking.mjs";
import {
  detailStep, expect, failures, INSIDE_PACK, logLines, noBackend, OWN_RENDERER, packBlooms, PLAIN, RUN, skip,
  skipped, WORLD_SECONDS,
} from "./playtest/run.mjs";
import * as settingsScreen from "./playtest/settings.mjs";
import * as shading from "./playtest/shading.mjs";
import * as ships from "./playtest/ships.mjs";
import * as standIns from "./playtest/stand-ins.mjs";
import * as start from "./playtest/start.mjs";
import * as strips from "./playtest/strips.mjs";
import * as translucents from "./playtest/translucents.mjs";
import * as walls from "./playtest/walls.mjs";

/**
 * Every check in the order they play: each `{name, about, run, smoke, needs, moonWhole}`, run with the node, where the
 * player starts and luminel:status as it starts. A smoke check plays on every node; needs are named in {@link NEEDS};
 * one judging what a light adds over the moonlit pad against the pad without it plays with the moon's light whole.
 */
const CHECKS = [start, packs, lights, shading, colors, ranking, walls, translucents, entities, particles, hand, strips,
  standIns, counts, fullBright, detail, motion, bearers, lightFiles, ships, settingsScreen,
  diagnostics].flatMap((topic) => topic.CHECKS);

/** A need judged from luminel:status, skipping the check with why and what was seen where it is not met. */
function need(met, why, seen = () => "") {
  return { met, missed: (check, status) => skip(check, why, seen(status)) };
}

/** What a check may need, judged from luminel:status as it starts; the first unmet one skips it, or fails it. */
const NEEDS = {
  drawing: { met: (status) => status.available !== "none", missed: noBackend },
  "own-shading": need((status) => status.backend !== INSIDE_PACK, "the shader pack shades the lights itself",
    (status) => `backend ${status.backend}`),
  shadows: need((status) => status.shadows === true, "no shadows drawn here",
    (status) => `backend ${status.backend}, shadows ${status.shadows}`),
  "own-renderer": need((status) => status.backend === OWN_RENDERER,
    "only Luminel's own renderer leaves out the lights past the screen", (status) => `backend ${status.backend}`),
  "own-pass": need((status) => status.backend === OWN_RENDERER && !status.shader_pack,
    "only Luminel's own renderer draws the pass whose shaders the check names, played outside a pack",
    (status) => `backend ${status.backend}, shader pack ${status.shader_pack}`),
  "own-normals": need((status) => status.backend === OWN_RENDERER,
    "only Luminel's own renderer rebuilds a surface's normal from the depth", (status) => `backend ${status.backend}`),
  volumes: need((status) => status.backend === OWN_RENDERER && status.shadows === true,
    "only Luminel's own renderer reads the lights' visibility volumes", (status) => `backend ${status.backend}`),
  "glass-tint": need((status) => status.backend === OWN_RENDERER && status.shadows === true,
    "glass tints only the shadows of Luminel's own renderer", (status) => `backend ${status.backend}`),
  translucents: need((status) => status.translucents === true,
    "no second pass lights translucent geometry here", (status) => `backend ${status.backend}`),
  particles: need((status) => status.particles !== "off", "the game's particles take no light here",
    (status) => `backend ${status.backend}, shader pack ${status.shader_pack}`),
  hand: need((status) => status.hand !== "off", "the first-person hand takes no light here",
    (status) => `backend ${status.backend}, shader pack ${status.shader_pack}`),
  "stand-ins": need((status) => Boolean(status.stand_ins), "the backend drawing has no light stand in"),
  "spot-lights": need((status) => !status.drawing || status.kinds.includes("SpotLight"),
    "the backend drawing draws no spot lights", (status) => `backend ${status.backend}, kinds ${status.kinds}`),
  "after-lights": need((status) => Boolean(status.after_lights), "the moment after the lights is not announced here",
    (status) => `backend ${status.backend}`),
  sable: need((status) => status.sable === true, "no Sable here, whose ships it builds (--mods sable brings it)",
    (status) => `sable ${status.sable}`),
  create: need(() => RUN.mods.includes("create"),
    "no Create here, whose contraption it builds (--mods create brings it)"),
  "shader-pack": need((status) => Boolean(status.shader_pack), "no shader pack in use",
    (status) => `iris ${status.iris}`),
  "no-pack": need((status) => !status.shader_pack, "a shader pack's frame has no moment after its translucent blocks",
    (status) => `shader pack ${status.shader_pack}`),
  contract: need((status) => status.available === INSIDE_PACK, "no shader pack declaring Luminel's contract",
    (status) => `shader pack ${status.shader_pack}, available ${status.available}`),
  "pack-bloom": need((status, node) => packBlooms(node), "the pack's bloom does not carry a light's pool past its edge",
    () => RUN.setup),
};

/** What --detail takes for the checks: auto, or one light detail held. */
const DETAILS = ["auto", ...Object.keys(SPACINGS)];

/** The options the command line takes; any other is refused. */
const OPTIONS = {
  node: { type: "string" },
  nodes: { type: "string" },
  smoke: { type: "boolean" },
  keep: { type: "boolean" },
  backend: { type: "string", default: "auto" },
  renderer: { type: "string" },
  mods: { type: "string" },
  graphics: { type: "string" },
  "ship-shadows": { type: "string", default: "on" },
  "game-fog": { type: "string", default: "on" },
  "surface-grid": { type: "string", default: "on" },
  detail: { type: "string", default: "auto" },
  window: { type: "string" },
  foliage: { type: "boolean" },
  "face-normals": { type: "string", default: "on" },
  "moon-yield": { type: "string", default: "on" },
  shots: { type: "string" },
  "depth-run": { type: "string" },
  samples: { type: "string" },
  stress: { type: "boolean" },
  cells: { type: "boolean" },
  ownskip: { type: "boolean" },
  "blockpilot-jar": { type: "string" },
  list: { type: "boolean" },
};

// The Blockpilot release the dev clients run, as luminel/gradle.properties pins it.
const BLOCKPILOT_VERSION = treeProperties().blockpilot_release;
// The test world the checks play in, made afresh for each run.
const WORLD = "luminel-test";
// How long a client may take to start, and to close once told to quit, in seconds.
const START_SECONDS = 600;
const QUIT_SECONDS = 60;
// How long the process tree of a client's Gradle run may take to end at each signal before the next, in seconds.
const KILL_SECONDS = 15;
// How long a backend the run holds may take to draw once the world is joined, in seconds: Veil's draws ten seconds in.
const HELD_SECONDS = 20;
// Midnight in ticks, and what 26.3 answers when the clock shows it already.
const MIDNIGHT = 18000;
// The signals that stop a run, as a timeout or Ctrl-C sends them, which stop the client it started too.
const STOPPING_SIGNALS = ["SIGINT", "SIGTERM", "SIGHUP"];
const ALREADY_SET = "is already set to";

/** The nodes Blockpilot has a jar for: those marked `blockpilot=true` in their gradle.properties. */
function blockpilotNodes() {
  return nodes().filter((node) => nodeProperties(node).blockpilot === "true");
}

/** Whether a child process still runs. On Unix ps tells a zombie apart during synchronous waits. */
function alive(pid) {
  if (process.platform === "win32") {
    try {
      process.kill(pid, 0);
      return true;
    } catch (error) {
      return error.code !== "ESRCH";
    }
  }
  const { stdout } = spawnSync("ps", ["-o", "stat=", "-p", String(pid)], { encoding: "utf8" });
  return stdout === null || (stdout.trim() !== "" && !stdout.trim().startsWith("Z"));
}

/**
 * Starts a node's dev client with Blockpilot, as its Gradle properties ask: what was started, by the Gradle process it
 * spawned, whose process tree alone the run ever stops.
 */
function startClient(node, clientProperties) {
  console.log(`  starting ${node}'s dev client`);
  if (process.platform === "darwin") {
    // A window cannot open with the display asleep.
    spawn("caffeinate", ["-u", "-t", "3600"], { detached: true, stdio: "ignore" }).unref();
  }
  const args = [`:luminel:${node}:runClient`, ...clientProperties, "--console=plain"];
  // Keep the game in this launch's own process tree on Windows, even when another build has a daemon running.
  if (process.platform === "win32") {
    args.push("--no-daemon");
  }
  const gradle = spawn(...shellScript("./gradlew", args),
    { cwd: ROOT, detached: true, stdio: "ignore" });
  gradle.unref();
  return { node, gradle, spawned: new Set(), reached: false };
}

/**
 * Waits that many seconds without blocking, so a stopping signal's handler runs, which a blocking wait or step holds
 * back until the run next waits so.
 */
function pause(seconds) {
  return new Promise((resolve) => setTimeout(resolve, seconds * 1000));
}

/** Waits until a client started answers Blockpilot, at most START_SECONDS, noting that it was reached. */
async function awaitClient(client, measuring) {
  const { node, gradle } = client;
  const deadline = Date.now() + START_SECONDS * 1000;
  while (Date.now() < deadline) {
    await pause(measuring ? 0.25 : 5);
    if (!alive(gradle.pid)) {
      throw new GameGone(`${node}'s dev client closed as it started: `
        + `run ./gradlew :luminel:${node}:runClient to see why`);
    }
    if (ready(node)) {
      client.reached = true;
      return;
    }
  }
  throw new GameGone(`${node}'s dev client did not come up within ${START_SECONDS} s`);
}

/** The process a pid names and its descendants, by their parents as ps lists them now; none once it has gone. */
function processTree(root) {
  const { stdout } = spawnSync("ps", ["-ax", "-o", "pid=,ppid="], { encoding: "utf8" });
  const rows = (stdout ?? "").trim().split("\n").map((line) => line.trim().split(/\s+/).map(Number));
  const tree = rows.some(([pid]) => pid === root) ? [root] : [];
  for (let at = 0; at < tree.length; at++) {
    rows.filter(([, parent]) => parent === tree[at]).forEach(([pid]) => tree.push(pid));
  }
  return tree;
}

/**
 * The processes of a client started that still run: the Gradle process the run spawned and every descendant of it
 * seen so far, kept once seen, as one orphaned by its parent's end is no longer found by the tree.
 */
function stillRunning(client) {
  if (process.platform === "win32") {
    // taskkill /T follows the launcher while it lives. A client orphaned before then is visible only to Blockpilot.
    return alive(client.gradle.pid) ? [client.gradle.pid] : [];
  }
  processTree(client.gradle.pid).forEach((pid) => client.spawned.add(pid));
  return [...client.spawned].filter(alive);
}

/** Waits at most so many seconds for a client started to close; whether it has. */
function closedWithin(client, seconds) {
  const deadline = Date.now() + seconds * 1000;
  while (stillRunning(client).length && Date.now() < deadline) {
    sleep(1);
  }
  return stillRunning(client).length === 0;
}

/** Sends a signal to a process, which may have gone already. */
function signal(pid, name) {
  try {
    process.kill(pid, name);
  } catch {
    // Gone already.
  }
}

/**
 * Stops a client this run started, once done with it, unreachable or as the run is stopped: asks it to quit where it
 * answered this run; else, or if it does not close, interrupts the Gradle run spawned, which cancels the build and so
 * ends the game Gradle forked, then ends and kills what is left of that process tree, KILL_SECONDS apart. Nothing
 * outside the tree is touched, so another client, of the same node and checkout or not, keeps running.
 */
function stopClient(client) {
  if (client.reached && answers(client.node)) {
    closeGame(client.node);
    if (closedWithin(client, QUIT_SECONDS)) {
      return;
    }
  }
  console.error(`  stopping ${client.node}'s dev client, which this run started`);
  if (process.platform === "win32") {
    if (alive(client.gradle.pid)) {
      spawnSync("taskkill.exe", ["/PID", String(client.gradle.pid), "/T", "/F"]);
    }
    if (closedWithin(client, KILL_SECONDS)) {
      return;
    }
  } else {
    for (const name of ["SIGINT", "SIGTERM", "SIGKILL"]) {
      stillRunning(client).forEach((pid) => signal(pid, name));
      if (closedWithin(client, KILL_SECONDS)) {
        return;
      }
    }
  }
  throw new Error(`could not stop ${client.node}'s dev client, leaving its run folder in place`);
}

// The game rules the test world is held by, each by its name before 1.21.11 and from then on, both sent as the game
// refuses a name it does not know: the day and the weather stand still (rain thickens the game's fog), no mob spawns
// (bats would fly through the pictures), none grazes and nothing grows by random ticks, so the world changes only
// where a check changes it. Without the last two, the animals a flat world is made with turned grass to dirt that grew
// back, each change rebuilding a section of the terrain.
const WORLD_RULES = [
  ["doDaylightCycle", "advance_time", false],
  ["doWeatherCycle", "advance_weather", false],
  ["doMobSpawning", "spawn_mobs", false],
  ["mobGriefing", "mob_griefing", false],
  ["randomTickSpeed", "random_tick_speed", 0],
];
// How long the day must stand still once the world has settled, as proof its rules took.
const DAY_STILL_TICKS = 20;

/**
 * A fresh flat world at midnight, held by WORLD_RULES, the weather clear, the animals it was made with and what they
 * drop gone, its chunks in view arrived. Where the player stands. Refuses a world whose day goes on.
 */
function freshWorld(node) {
  send(node, "?leave", WORLD_SECONDS);
  send(node, `?delete world ${WORLD}`);
  must(node, `create world ${WORLD} flat peaceful`, WORLD_SECONDS);
  const rules = WORLD_RULES.flatMap(([old, now, value]) => [old, now]
    .map((name) => `?server gamerule ${name} ${value}`));
  send(node, `${rules.join("; ")}; ?server weather clear`);
  midnight(node);
  const { pos, time } = must(node, `wait 40t; settle timeout=${WORLD_SECONDS}s; status`, WORLD_SECONDS + REPLY_SECONDS);
  send(node, "?server kill @e[type=!minecraft:player]; wait 2t; ?server kill @e[type=!minecraft:player]");
  const later = must(node, `wait ${DAY_STILL_TICKS}t; status`).time;
  if (later !== time) {
    throw new Error(`the test world's day went on, from ${time} to ${later}: its game rules did not take`);
  }
  return pos;
}

/** Sets midnight on the server; 26.3 refuses to set the time it shows already. */
function midnight(node) {
  const [reply] = send(node, `server time set ${MIDNIGHT}`);
  if (reply.ok === false && !String(reply.arg).includes(ALREADY_SET)) {
    throw new Error(`midnight could not be set: ${reply.err} ${reply.arg ?? ""}`);
  }
}

/** Check the graphics the client actually chose, since either API can fall back to the other. */
function graphicsOn(node) {
  if (RUN.graphicsApi) {
    const backend = logLines(node).findLast((line) => line.includes("Using graphics backend "));
    if (!backend?.includes(`Using graphics backend ${RUN.graphicsApi}`)) {
      throw new Error(`asked for ${RUN.graphicsApi}, but ${backend ?? "the client logged no graphics backend"}`);
    }
  }
  if (RUN.graphics.includes("fabulous") && must(node, "luminel:status").shader_transparency !== true) {
    throw new Error("the client draws without Fabulous graphics, which the run asked for");
  }
}

/**
 * Holds the backend the run asks for and waits, at most HELD_SECONDS, until it draws, under a shader pack too, as the
 * checks have it; refuses to play under another, whose readings would pass for the held one's.
 */
function awaitHeld(node, backend) {
  if (backend === "auto" || backend === "none") {
    return;
  }
  must(node, `luminel:backend ${backend}; luminel:shaderpacks draw`);
  const deadline = Date.now() + HELD_SECONDS * 1000;
  let drawing = must(node, "luminel:status").backend;
  while (drawing !== backend && Date.now() < deadline) {
    must(node, "wait 20t");
    drawing = must(node, "luminel:status").backend;
  }
  if (drawing !== backend) {
    throw new Error(`the backend ${backend} did not draw within ${HELD_SECONDS} s; ${drawing} drew instead`);
  }
}

/**
 * Puts everything back as every check starts: no test lights, glow or overlay, the backend as the run asks, lights
 * drawn under a shader pack, shadows on, ships' shadows, the game's fog, the surface grid, block faces' normals and the
 * sky's yield as the run asks (the moon's light whole for a check that asks it), the sky path, lights standing in
 * aboard ships, the depth bins, the game light's texels read once for the blocks sharing them, a light's own block
 * skipping the lights standing in, the depth read as it is, translucents, particles and the hand lit, smoothing on,
 * the test owner marking nothing full-bright, the player's own camera and the player where they joined, at midnight.
 */
function backToStart(node, [x, y, z], backend, moonWhole) {
  send(node, "?luminel:light clear; ?luminel:glow off; ?cmd luminel debug off; ?camera reset");
  midnight(node);
  must(node, `luminel:backend ${backend}; luminel:shaderpacks draw; luminel:shadows on; `
    + `luminel:shipshadows ${RUN.shipShadows}; luminel:gamefog ${RUN.gameFog}; luminel:translucents on; `
    + `luminel:quadpull on; luminel:particles on; luminel:hand on; luminel:surfacegrid ${RUN.surfaceGrid}; `
    + `luminel:smooth on; `
    + `luminel:facenormals ${RUN.faceNormals}; luminel:coarsedepth off; ${detailStep(RUN.detail)}; `
    + `luminel:moonyield ${moonWhole ? "off" : RUN.moonYield}; luminel:skypath auto; luminel:shipstandins on; `
    + `luminel:zbins on; luminel:zcells on; luminel:texels once; luminel:ownskip on; luminel:marks off; `
    + `server tp @p ${x} ${y} ${z} 0 0; wait 5t`);
}

/** Leaves the test world, and deletes it when every check on the node held. */
function leaveWorld(node, held) {
  send(node, "?leave", WORLD_SECONDS);
  if (held) {
    send(node, `?delete world ${WORLD}`);
  }
}

/**
 * Plays a check from where every check starts, unless a need of its is unmet: one that throws has failed, but the
 * others still play; only losing the game ends the node.
 */
function runCheck(check, node, startedAt, backend, startup) {
  try {
    backToStart(node, startedAt, backend, check.moonWhole);
    const status = must(node, "luminel:status");
    const unmet = (check.needs ?? []).find((named) => !NEEDS[named].met(status, node));
    if (unmet) {
      NEEDS[unmet].missed(check.name, status);
      return;
    }
    check.run(node, startedAt, status, startup);
  } catch (error) {
    if (error instanceof GameGone) {
      throw error;
    }
    expect(false, `${check.name} could not finish`, error.message);
  }
}

/** Quits a node's client, which saves the world and waits for the game to exit, its reply maybe cut off. */
function closeGame(node) {
  try {
    send(node, "quit");
  } catch (error) {
    if (!(error instanceof GameGone || error instanceof SyntaxError)) {
      throw error;
    }
  }
}

/** What the run brings, as messages name it: its setup and other mods, "sodium with sable", or plain for neither. */
function runSetup() {
  return described(RUN.setup === PLAIN ? null : RUN.setup, RUN.mods, RUN.graphics) || PLAIN;
}

/** Whether the run brings nothing to the run folder but its options: no renderer, no other mod, no graphics setting. */
function plainRun() {
  return RUN.setup === PLAIN && RUN.mods.length === 0 && RUN.graphics.length === 0;
}

/**
 * Readies a node's run folder: takes out what an earlier run left and puts this run's options, renderer and mods in;
 * whether it did. A client already running is played on only when it was started under just what the run brings.
 */
async function prepareRun(node, fresh) {
  if (answers(node)) {
    if (fresh) {
      throw new GameGone("close the client before measuring a fresh launch");
    }
    if ((rendererLeft(node) || PLAIN) !== runSetup()) {
      throw new GameGone(`${node}'s dev client runs already, under ${rendererLeft(node) || "no renderer"}: close it, `
        + `so that the run starts one under ${runSetup()}`);
    }
    return false;
  }
  clearRenderer(node);
  let prepared;
  try {
    prepared = await prepareRenderer(node, RUN.setup === PLAIN ? null : RUN.setup, RUN.mods, RUN.graphics);
    if (fresh && prepared.beside.length) {
      throw new Error(`the plain benchmark needs an empty run/mods, found ${prepared.beside.join(", ")}`);
    }
  } catch (error) {
    clearRenderer(node);
    throw new GameGone(`${runSetup()} could not be put into ${node}'s run folder: ${error.message}`);
  }
  const brought = [...prepared.mods, prepared.pack].filter(Boolean).map((build) => build.name);
  if (!plainRun()) {
    console.log(`  with ${[...brought, ...RUN.graphics.map((setting) => `${setting} graphics`)].join(", ")}`
      + `${prepared.beside.length ? `; beside them in run/mods: ${prepared.beside.join(", ")}` : ""}`);
  }
  return true;
}

/** Takes the run's renderer out once the client has closed, or, while it is kept running, says how to later. */
function finishRun(node, kept) {
  if (kept) {
    const left = plainRun() ? "the run's options stay" : `${runSetup()} stays`;
    console.log(`  ${left} in ${node}'s run folder while its client runs: once it is closed, `
      + `node tools/renderers.mjs --clear ${node}, or the next play test, takes it out`);
    return;
  }
  const deadline = Date.now() + QUIT_SECONDS * 1000;
  while (answers(node)) {
    if (Date.now() >= deadline) {
      throw new Error(`${node}'s client still answers, leaving its run folder in place`);
    }
    sleep(1);
  }
  clearRenderer(node);
}

/**
 * Plays the checks chosen on one node, starting its client if need be and closing it again unless kept; a client it
 * started but cannot reach, or that the run is stopped beside, it stops.
 */
async function playNode(node, chosen, clientProperties, keep, backend) {
  console.log(`\n${node}${plainRun() ? "" : ` under ${runSetup()}`}`);
  let prepared = false;
  let started = null;
  let reached = true;
  const failedBefore = failures.length;
  const skippedBefore = skipped.length;
  const stopOnSignal = () => {
    try {
      if (started) {
        stopClient(started);
      }
      if (prepared) {
        finishRun(node, false);
      }
    } catch (error) {
      console.error(error.message);
    }
    process.exit(2);
  };
  STOPPING_SIGNALS.forEach((signal) => process.on(signal, stopOnSignal));
  try {
    const fresh = chosen.some((check) => check.fresh);
    prepared = await prepareRun(node, fresh);
    let startup = null;
    if (!answers(node)) {
      const launch = performance.now();
      started = startClient(node, clientProperties);
      await awaitClient(started, fresh);
      startup = Math.round(performance.now() - launch);
    } else if (fresh) {
      throw new GameGone("a client started before the measured launch");
    }
    const startedAt = freshWorld(node);
    graphicsOn(node);
    awaitHeld(node, backend);
    for (const check of chosen) {
      await pause(0);
      runCheck(check, node, startedAt, backend, startup);
    }
    await pause(0);
    leaveWorld(node, failures.length === failedBefore);
  } catch (error) {
    if (error instanceof GameGone) {
      console.error(`  ${error.message}`);
      reached = false;
    } else {
      expect(false, "the test world is made ready for the checks", error.message);
    }
  }
  await pause(0);
  STOPPING_SIGNALS.forEach((signal) => process.off(signal, stopOnSignal));
  for (let failed = failedBefore; failed < failures.length; failed++) {
    failures[failed] = `${node}: ${failures[failed]}`;
  }
  for (let passed = skippedBefore; passed < skipped.length; passed++) {
    skipped[passed] = `${node}: ${skipped[passed]}`;
  }
  if (started && (!reached || !keep)) {
    stopClient(started);
  }
  if (prepared) {
    finishRun(node, Boolean(started) && reached && keep);
  }
  return reached;
}

/** Mistakes in how the checks are declared: a name used twice, or a need not in {@link NEEDS}. */
function declarationFaults() {
  const names = CHECKS.map((check) => check.name);
  const twice = names.filter((name, at) => names.indexOf(name) !== at).map((name) => `${name} is declared twice`);
  const unknown = CHECKS.flatMap(({ name, needs = [] }) => needs.filter((named) => !NEEDS[named])
    .map((named) => `${name} needs ${named}, which is not known`));
  return [...twice, ...unknown];
}

async function main() {
  const faults = declarationFaults();
  if (faults.length) {
    console.error(`The checks are declared wrongly: ${faults.join("; ")}.`);
    return 2;
  }
  let parsed;
  try {
    parsed = parseArgs({ options: OPTIONS, allowPositionals: true });
  } catch (error) {
    console.error(error.message);
    return 2;
  }
  const { values: options, positionals: named } = parsed;
  if (options.list) {
    const row = (check) => `${check.name.padEnd(12)}${check.smoke ? "smoke " : "      "}${check.about}`;
    CHECKS.forEach((check) => console.log(row(check)));
    return 0;
  }
  if (options.nodes !== undefined && options.nodes !== "all") {
    console.error("--nodes takes only all, to play every Blockpilot node; --node <node> plays one");
    return 2;
  }
  const nodesPlayed = options.nodes ? blockpilotNodes() : [options.node ?? checkedIn()];
  const unknownNodes = nodesPlayed.filter((node) => !nodes().includes(node));
  if (unknownNodes.length) {
    console.error(`No such node: ${unknownNodes.join(", ")}. The nodes are ${nodes().join(", ")}.`);
    return 2;
  }
  // A jar plays the one node it is named for (blockpilot-<version>+<node>.jar); Gradle takes its path whole.
  const blockpilotJar = options["blockpilot-jar"] && resolve(options["blockpilot-jar"]);
  const forNode = blockpilotJar && nodesPlayed.length === 1
    && basename(blockpilotJar).endsWith(`+${nodesPlayed[0]}.jar`);
  if (blockpilotJar && (!existsSync(blockpilotJar) || !forNode || options.nodes)) {
    console.error("--blockpilot-jar takes one node and a jar there for it, blockpilot-<version>+<node>.jar: "
      + blockpilotJar);
    return 2;
  }
  RUN.setup = options.renderer ?? PLAIN;
  RUN.mods = options.mods?.split(",") ?? [];
  const unfit = nodesPlayed.flatMap((node) => [RUN.setup === PLAIN ? null : setupOn(RUN.setup, node).reason,
    otherModsOn(RUN.mods, node).reason]).filter(Boolean);
  if (unfit.length) {
    console.error(`${runSetup()}: ${unfit.join("; ")}. See node tools/renderers.mjs.`);
    return 2;
  }
  RUN.graphics = options.graphics?.split(",") ?? [];
  if (!RUN.graphics.every((setting) => setting in GRAPHICS)) {
    console.error(`--graphics takes ${Object.keys(GRAPHICS).join(", ")}, or several with commas between`);
    return 2;
  }
  RUN.shipShadows = options["ship-shadows"];
  RUN.gameFog = options["game-fog"];
  RUN.surfaceGrid = options["surface-grid"];
  RUN.faceNormals = options["face-normals"];
  RUN.moonYield = options["moon-yield"];
  // A depth run sets each of the details it is given itself.
  RUN.detail = options["depth-run"] === undefined ? options.detail : "auto";
  if (!DETAILS.includes(RUN.detail)) {
    console.error(`--detail takes ${DETAILS.join(", ")}`);
    return 2;
  }
  const settings = [RUN.shipShadows, RUN.gameFog, RUN.surfaceGrid, RUN.faceNormals, RUN.moonYield];
  if (!settings.every((setting) => ["on", "off"].includes(setting))) {
    console.error("--ship-shadows, --game-fog, --surface-grid, --face-normals and --moon-yield take on or off");
    return 2;
  }
  RUN.shots = options.shots ? resolve(options.shots) : null;
  if (RUN.shots) {
    mkdirSync(RUN.shots, { recursive: true });
  }
  const unknown = named.filter((name) => !CHECKS.some((check) => check.name === name));
  if (unknown.length) {
    console.error(`No such check: ${unknown.join(", ")}. See --list.`);
    return 2;
  }
  let chosen = CHECKS.filter((check) => (named.length ? named.includes(check.name) : !options.smoke || check.smoke));
  if (options["depth-run"] !== undefined) {
    try {
      if (settings.includes("off")) {
        throw new Error("--depth-run sets its own rendering controls");
      }
      chosen = [depthRun(options, named, nodesPlayed[0])];
      options.backend = OWN_RENDERER;
    } catch (error) {
      console.error(error.message);
      return 2;
    }
  } else if (options.samples !== undefined || options.window || options.stress || options.foliage || options.cells
      || options.ownskip) {
    console.error("--samples, --window, --stress, --foliage, --cells and --ownskip need --depth-run");
    return 2;
  }
  const clientProperties = [blockpilotJar ? `-Pluminel.blockpilotJar=${blockpilotJar}`
    : `-Pluminel.blockpilot=${BLOCKPILOT_VERSION}`];
  const apis = ["Vulkan", "OpenGL"].filter((api) => RUN.graphics.includes(api.toLowerCase()));
  if (apis.length > 1) {
    console.error("--graphics takes only one of vulkan and opengl");
    return 2;
  }
  RUN.graphicsApi = apis[0];
  if (RUN.graphicsApi) {
    const unsupported = nodesPlayed.filter((node) => !minecraftAtLeast(node, "26.2"));
    if (unsupported.length) {
      console.error(`Selecting a graphics API requires 26.2+. Unsupported nodes: ${unsupported.join(", ")}`);
      return 2;
    }
    clientProperties.push(`-Pluminel.${RUN.graphicsApi.toLowerCase()}`);
  }
  const unreached = [];
  for (const node of nodesPlayed) {
    try {
      if (!(await playNode(node, chosen, clientProperties, options.keep, options.backend))) {
        unreached.push(node);
      }
    } catch (error) {
      // Another game could distort every later reading. Stop here, keeping the summary of the checks already run.
      expect(false, `${node}: the test run closes cleanly`, error.message);
      break;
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
