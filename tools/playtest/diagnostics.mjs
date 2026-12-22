// The checks of what the game reports of Luminel: the pass's timer, what a room full of strips costs, the copies of the
// main target freed while nothing is lit, and a log with nothing against its shaders.
import { must, send } from "../blockpilot.mjs";
import {
  addLight, buildRoom, change, fillBlocks, layPad, LIGHT_HEIGHT, LIT, onPad, over, photograph, pos, read, ROOM_HALF,
  ROOM_HEIGHT, STRIP_BLOCK_LIGHT, volumesAtWork,
} from "./pad.mjs";
import { expect, logLines, skip } from "./run.mjs";

// The timer check's grid round the player at eye height: spacing and reach, how many lights, the camera's height
// over them, in blocks, and how long times come in before reading.
const TIMER_SPACING = 4;
const TIMER_REACH = 8;
const TIMER_MANY = 64;
const TIMER_HEIGHT = 48;
const EYE_HEIGHT = 1.62;
const TIMER_SETTLE = "100t";
// One light's pass (about 0.05 ms) is within the timer's error of nothing, so it may read this far below zero, in ms;
// and the least the many lights' pass must read more (64 cost 0.3 to 1 ms by the plan's table).
const TIMER_ERROR_MS = 0.05;
const TIMER_MORE_MS = 0.2;
// Lines against Luminel's shaders: Veil's, unable to write one out again, compile it or find a uniform (it walks every
// core shader on 1.21.1), Luminel's own of a uniform block Veil would warn of, and its own of a device refusing the
// target of half the resolution.
const SHADER_COMPLAINTS = [/Couldn't load vanilla shader from luminel:/, /Failed to recompile vanilla shader: luminel:/,
  /Shader luminel:\S+ could not find uniform/, /The light shader \S+ has \S+ in a uniform block/,
  /The device refused the target of the lights at half the resolution/];

/** The pass's average GPU time in ms and how many frames it is over, as a status says them; null while untimed. */
function timesOf(pass) {
  const times = /^pass (-?[0-9.]+) ms avg, -?[0-9.]+ ms worst, over (\d+) frames/.exec(pass);
  return times ? { average: Number(times[1]), frames: Number(times[2]) } : null;
}

/**
 * The pass's times with a grid of so many lights seen from over them, those steps run once the camera is placed; the
 * lights cleared first, which forgets the times before; null while untimed.
 */
function passTimes(node, [x, y, z], count, placed = "") {
  send(node, "?luminel:light clear");
  must(node, `wait 5t; luminel:grid ${count} ${TIMER_SPACING} ${TIMER_REACH}; `
    + `camera at ${pos([x, y + EYE_HEIGHT + TIMER_HEIGHT, z])} look ${pos([x, y, z + 0.001])}; `
    + `${placed ? `${placed}; ` : ""}wait ${TIMER_SETTLE}`);
  return timesOf(must(node, "luminel:status").pass);
}

/** The pass's average GPU time in ms with a grid of so many lights seen from over them; null while untimed. */
const passTime = (node, start, count) => passTimes(node, start, count)?.average ?? null;

function checkTimer(node, start) {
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

// How many times apart the many lights' pass may read with the debug screen shown, or hidden again, and hidden before,
// either way; the least frames it must be timed in TIMER_SETTLE with the screen shown, a quarter of the twenty due; and
// what the log says once where the driver keeps timestamps, which run beside the game's timer query.
const TIMER_SHOWN_APART = 2;
const TIMER_SHOWN_FRAMES = 5;
const TIMESTAMPS_LOGGED = /The light pass \(pass\) is timed by the GPU's timestamps/;

/** Whether the pass's times read within TIMER_SHOWN_APART times of those it is held to, either way. */
const nearTimes = (times, to) => times !== null && times.average <= to.average * TIMER_SHOWN_APART
  && times.average >= to.average / TIMER_SHOWN_APART;

/** A status's times in words, or what its pass says while untimed. */
const timesSaid = (node, times) => (times ? `${times.average} ms over ${times.frames} frames`
  : must(node, "luminel:status").pass);

/** The pass's times twice with the debug screen shown, TIMER_SETTLE apart, and whether the game times its frames. */
function timesShown(node, start) {
  const first = passTimes(node, start, TIMER_MANY, "option hud on; luminel:debugscreen on");
  const { profiling } = must(node, `wait ${TIMER_SETTLE}; luminel:debugscreen on`);
  return { first, profiling, later: timesOf(must(node, "luminel:status").pass) };
}

// The debug screen showing the GPU's use has the game time each frame with a timer query, and OpenGL keeps one open at
// a time. With the screen hidden again the pass must be timed again, near what it read before it was shown; while it
// shows, where the driver keeps timestamps, the pass must go on being timed, its times read twice, as a timer that
// stops still reports the frames it timed before. The HUD, which a placed camera hides and 1.21.1 hides the debug
// screen with, is shown once the camera is placed.
function checkTimerShown(node, start) {
  const hidden = passTimes(node, start, TIMER_MANY);
  if (hidden === null) {
    skip("timer-f3", "the pass goes untimed here", must(node, "luminel:status").pass);
    return;
  }
  let shown;
  try {
    shown = timesShown(node, start);
  } finally {
    send(node, "?luminel:debugscreen off; ?option hud off");
  }
  const again = passTimes(node, start, TIMER_MANY);
  const seen = `${TIMER_MANY} lights ${timesSaid(node, hidden)} hidden; shown, the game `
    + `${shown.profiling ? "timing" : "not timing"} its frames, ${timesSaid(node, shown.first)}, then `
    + `${timesSaid(node, shown.later)}; hidden again ${timesSaid(node, again)}`;
  expect(shown.profiling === true && nearTimes(again, hidden),
    "once the debug screen showing the GPU's use is hidden again, the pass is timed again, near what it read before",
    seen);
  if (!logLines(node).some((line) => TIMESTAMPS_LOGGED.test(line))) {
    skip("timer-f3", "the driver keeps no timestamps, and the pass's timer query cannot run beside the game's", seen);
    return;
  }
  const going = shown.first !== null && shown.later !== null
    && shown.later.frames >= shown.first.frames + TIMER_SHOWN_FRAMES;
  expect(going && nearTimes(shown.later, hidden) && shown.later.average >= TIMER_MORE_MS,
    "while the game times its frames for the debug screen, the pass goes on being timed by timestamps, within"
      + ` ${TIMER_SHOWN_APART} times of what it reads with the screen hidden`, seen);
}

// How long the pass is still timed on macOS after its times were last read (PassTiming.READ_KEEPS_NANOS), and a
// second more.
const READ_KEEPS = "620t";

// On macOS the pass is timed, on a GPU first made to finish its work, only for a while after a status: a player with
// the debug screen open must not pay for that. So with the screen shown, as the default profile shows it, the pass
// must go untimed once that while has passed. On 1.21.1 the debug screen always has the game time its frames, which
// keeps the pass's timer query out either way, so the check is skipped there.
function checkTimerUnread(node, start) {
  if (process.platform !== "darwin") {
    skip("timer-unread", "only on macOS is the pass timed only after a status");
    return;
  }
  const read = passTimes(node, start, TIMER_MANY);
  if (read === null) {
    skip("timer-unread", "the pass goes untimed here", must(node, "luminel:status").pass);
    return;
  }
  let profiling;
  let unread;
  try {
    ({ profiling } = must(node, "option hud on; luminel:debugscreen plain"));
    unread = must(node, `wait ${READ_KEEPS}; luminel:status`).pass;
  } finally {
    send(node, "?luminel:debugscreen off; ?option hud off");
  }
  const seen = `${TIMER_MANY} lights ${timesSaid(node, read)} after a status; the debug screen shown, the game `
    + `${profiling ? "timing" : "not timing"} its frames, then ${READ_KEEPS} on: ${unread}`;
  if (profiling) {
    skip("timer-unread", "the game times its frames whenever the debug screen shows here", seen);
    return;
  }
  expect(timesOf(unread) === null, "on macOS the debug screen shown keeps the pass timed no longer than a status does",
    seen);
}

// The strip room: how far off the ceiling and the floor its strips lie and their reach, that of their blocks' light
// level, in blocks; how often, and at most how many times, the status is looked at until no volume is at work, which
// takes the longer the fewer frames the client draws; how long its lights are left after that before the pass is read,
// the mask marked half a second after the volumes are worked out and the timer taking a frame every quarter of a
// second; how many times as long as the same strips not standing in, without shadows, the pass may take with them
// standing in and shadowed (2.7 to 2.8 played, 3.7 to 4.0 before the mask and with every light's reach summed at every
// pixel); and the colors the strips are set to, a tick each.
const STRIPS_OFF = 1 / 32;
const STRIPS_REACH = 12;
const STRIPS_LOOK = "20t";
const STRIPS_LOOKS = 30;
const STRIPS_SETTLE = "160t";
const STRIPS_TIMES = 3.3;
const STRIPS_COLORS = ["ff3030", "30ff30", "ffb030", "ff40ff", "60c8ff"];

/**
 * The strips of the room buildRoom builds round that center, as luminel:light takes them: one along each wall at the
 * ceiling's edge and one at the floor's, each in two halves; and the cells they lie in, as a fill takes them.
 */
function stripRoom(center) {
  const [x, y, z] = center.map(Math.floor);
  const [least, most, top] = [-ROOM_HALF, ROOM_HALF + 1, y + ROOM_HEIGHT - 1];
  const strips = [];
  const cells = [];
  for (const [layer, high, facing] of [[top, top + 1 - STRIPS_OFF, "0,-1,0"], [y, y + STRIPS_OFF, "0,1,0"]]) {
    for (const side of [least + 0.5, most - 0.5]) {
      strips.push(`${pos([x + least, high, z + side])} ${pos([x + 0.5, high, z + side])} facing=${facing}`,
        `${pos([x + 0.5, high, z + side])} ${pos([x + most, high, z + side])} facing=${facing}`,
        `${pos([x + side, high, z + least])} ${pos([x + side, high, z + 0.5])} facing=${facing}`,
        `${pos([x + side, high, z + 0.5])} ${pos([x + side, high, z + most])} facing=${facing}`);
      const at = Math.floor(side);
      cells.push(`${x + least} ${layer} ${z + at} ${x + most - 1} ${layer} ${z + at}`,
        `${x + at} ${layer} ${z + least} ${x + at} ${layer} ${z + most - 1}`);
    }
  }
  return { strips, cells };
}

/** Places the strips afresh in that color, or each in one of its own, standing in or not. */
function placeStrips(strips, standIn, color) {
  return strips.map((strip, at) => `luminel:light add strip${at} ${strip} reach=${STRIPS_REACH} `
    + `color=${color ?? STRIPS_COLORS[at % STRIPS_COLORS.length]} standin=${standIn}`).join("; ");
}

/**
 * What the status says of the pass once the strips, placed afresh, have settled: no volume at work, then left a
 * while; with how many were still at work where the looks ran out, and the frames a second either way.
 */
function stripsPass(node, strips, standIn) {
  send(node, "?luminel:light clear");
  must(node, `wait 5t; ${placeStrips(strips, standIn)}`);
  let looked = must(node, `wait ${STRIPS_LOOK}; luminel:status`);
  for (let look = 1; look < STRIPS_LOOKS && volumesAtWork(looked.pass) > 0; look++) {
    looked = must(node, `wait ${STRIPS_LOOK}; luminel:status`);
  }
  const working = volumesAtWork(looked.pass);
  const status = must(node, `wait ${STRIPS_SETTLE}; luminel:status`);
  return `${status.pass}; ${status.fps} fps`
    + `${working > 0 ? `; ${working} still at work after ${STRIPS_LOOKS} looks at ${looked.fps} fps` : ""}`;
}

/** The pass's average GPU time in ms as a status says it, or null while untimed. */
const averageOf = (pass) => timesOf(pass)?.average ?? null;

// Sixteen strips of reach 12 along the walls of the room check's room, over light blocks, the camera inside: every
// strip reaches round the camera, so each must hold a plane of the mask, and the pass with them standing in and
// shadowed must not cost many times what it costs with neither. Read back to back, as other clients share the GPU.
function checkStripRoom(node, start) {
  withStripRoom(node, start, ({ strips }) => {
    const plain = averageOf(stripsPass(node, strips, "off"));
    const standingIn = averageOf(stripsPass(node, strips, "on"));
    must(node, "luminel:shadows on");
    const report = stripsPass(node, strips, "on");
    photograph(node, "strip-room");
    const [, masked, round] = /(\d+) of (\d+) round the camera masked/.exec(report) ?? [];
    expect(Number(masked) === strips.length && Number(round) === strips.length,
      "every strip reaching round the camera has the mask say where it may be shadowed", report);
    const made = (pass) => Number(/(\d+) made/.exec(pass)?.[1]);
    const after = must(node, STRIPS_COLORS.map((color) => placeStrips(strips, "on", color)).join("; wait 1t; ")
      + "; wait 5t; luminel:status").pass;
    expect(made(after) === made(report), "changing the strips' colors works no volume out again",
      `${made(report)} volumes made before ${STRIPS_COLORS.length} colors, ${made(after)} after`);
    if (plain === null) {
      skip("strip-room", "the pass goes untimed here, so its cost is not read", report);
      return;
    }
    const shadowed = averageOf(report);
    expect(shadowed <= plain * STRIPS_TIMES,
      `strips standing in, with shadows, cost at most ${STRIPS_TIMES} times the same strips with neither`,
      `${plain} ms with neither, ${standingIn} ms standing in, ${shadowed} ms with shadows too`);
  });
}

/** Builds the strip room with the camera inside and shadows off, clearing its strips and light blocks after use. */
export function withStripRoom(node, start, run) {
  const center = buildRoom(node, start);
  const { strips, cells } = stripRoom(center);
  try {
    cells.forEach((corners) => fillBlocks(node, corners, `light[level=${STRIP_BLOCK_LIGHT}]`));
    const camera = over(onPad(center, -ROOM_HALF + 0.7, -ROOM_HALF + 0.7), EYE_HEIGHT);
    const look = over(onPad(center, ROOM_HALF, ROOM_HALF), 1);
    must(node, `camera at ${pos(camera)} look ${pos(look)}; luminel:shadows off`);
    run({ center, strips, place: (standing) => placeStrips(strips, standing), camera, look });
  } finally {
    send(node, "?luminel:light clear");
    cells.forEach((corners) => send(node, `?server fill ${corners} minecraft:air`));
  }
}

// How long the pad is left unlit before the copies must be freed: the five seconds they are kept, and two more.
const COPIES_IDLE = "140t";

function checkCopies(node, start) {
  const center = layPad(node, start);
  const spots = { under: center };
  try {
    const before = read(node, "?luminel:light clear", spots);
    const lit = read(node, addLight("copies", over(center, LIGHT_HEIGHT), "red"), spots);
    const held = must(node, "luminel:status").copies;
    const freed = must(node, `luminel:light remove copies; wait ${COPIES_IDLE}; luminel:status`).copies;
    const again = read(node, addLight("copies", over(center, LIGHT_HEIGHT), "red"), spots);
    const remade = must(node, "luminel:status").copies;
    const [first, second] = [change(before, lit, "under", "r"), change(before, again, "under", "r")];
    expect(held === true && freed === false && remade === true && first >= LIT && second >= LIT,
      "the copies of the main target are freed once nothing has been lit a while, and made again as a light is",
      `held ${held}, unlit ${COPIES_IDLE} ${freed ? "held" : "freed"}, lit again ${remade}; `
        + `tint +${first}, then +${second}`);
  } finally {
    send(node, "?luminel:light clear");
  }
}

// Played last, so that it reads the whole run's log.
function checkQuiet(node) {
  const complaints = logLines(node).filter((entry) => SHADER_COMPLAINTS.some((complaint) => complaint.test(entry)));
  expect(complaints.length === 0, "the log holds nothing against Luminel's shaders, of Veil's or Luminel's own",
    complaints.length ? `${complaints.length} lines, the first: ${complaints[0].trim()}` : "");
}

export const CHECKS = [
  { name: "timer", needs: ["drawing"], run: checkTimer,
    about: "the pass's timer reads above zero, and more for more lights" },
  { name: "timer-f3", needs: ["drawing"], run: checkTimerShown,
    about: "the pass is timed while the debug screen shows the GPU's use, with timestamps, and again once hidden" },
  { name: "timer-unread", needs: ["drawing"], run: checkTimerUnread,
    about: "on macOS the debug screen alone does not keep the pass timed, nor the GPU made to finish its work" },
  { name: "strip-room", needs: ["drawing", "own-shading", "shadows", "stand-ins"], run: checkStripRoom,
    about: "a closed room full of strips standing in, with shadows, costs few times what it costs with neither" },
  { name: "copies", needs: ["drawing", "own-shading"], run: checkCopies,
    about: "the copies of the main target are freed five seconds after the last lit frame and made again by the next" },
  { name: "quiet", smoke: true, run: checkQuiet, about: "the log holds nothing against Luminel's shaders" },
];
