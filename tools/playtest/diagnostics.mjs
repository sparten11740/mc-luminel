// The checks of what the game reports of Luminel: the pass's timer, and a log with nothing against its shaders.
import { must, send } from "../blockpilot.mjs";
import { pos } from "./pad.mjs";
import { expect, logLines, skip } from "./run.mjs";

// The timer check's grid round the player at eye height, as docs/plan.md 5 measures cost: spacing and reach, how many
// lights, the camera's height over them, in blocks, and how long times come in before reading.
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
// core shader on 1.21.1), and Luminel's own of a uniform block Veil would warn of.
const SHADER_COMPLAINTS = [/Couldn't load vanilla shader from luminel:/, /Failed to recompile vanilla shader: luminel:/,
  /Shader luminel:\S+ could not find uniform/, /The light shader \S+ has \S+ in a uniform block/];

/** The pass's average GPU time in ms with a grid of so many lights seen from over them; null while untimed. */
function passTime(node, [x, y, z], count) {
  send(node, "?luminel:light clear");
  must(node, `wait 5t; luminel:grid ${count} ${TIMER_SPACING} ${TIMER_REACH}; `
    + `camera at ${pos([x, y + EYE_HEIGHT + TIMER_HEIGHT, z])} look ${pos([x, y, z + 0.001])}; wait ${TIMER_SETTLE}`);
  const average = /^pass (-?[0-9.]+) ms avg/.exec(must(node, "luminel:status").pass);
  return average ? Number(average[1]) : null;
}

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

// Played last, so that it reads the whole run's log.
function checkQuiet(node) {
  const complaints = logLines(node).filter((entry) => SHADER_COMPLAINTS.some((complaint) => complaint.test(entry)));
  expect(complaints.length === 0, "the log holds nothing against Luminel's shaders, of Veil's or Luminel's own",
    complaints.length ? `${complaints.length} lines, the first: ${complaints[0].trim()}` : "");
}

export const CHECKS = [
  { name: "timer", needs: ["drawing"], run: checkTimer,
    about: "the pass's timer reads above zero, and more for more lights" },
  { name: "quiet", smoke: true, run: checkQuiet, about: "the log holds nothing against Luminel's shaders" },
];
