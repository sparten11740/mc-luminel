#!/usr/bin/env node
// Plays a light standing in, a strip, a wall, masks and a beam in the air with every division of Luminel's shaders a
// hair too great, then a hair too small, as another graphics card may round them: a power or root of a number just
// below 0 is NaN there, a black patch no check sees here. Each way is a resource pack made from the shaders as they
// are. For before a release that touches the shaders' arithmetic; it takes some minutes. Fails where a check does.
//
//   node tools/slips.mjs [--node <node>] [check...]
import { spawnSync } from "node:child_process";
import { mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { parseArgs } from "node:util";
import { answers, closeGame } from "./blockpilot.mjs";
import { checkedIn, ROOT, sleep } from "./nodes.mjs";
import { loadingResources, testPackFolder, writePackMeta } from "./playtest/light-files.mjs";

const INCLUDES = join("assets", "luminel", "shaders", "include");
const PACK = "luminel-slips";
const DESCRIPTION = "Luminel's divisions, rounded otherwise";
// What a divisor is multiplied by, some steps of a float off 1, for quotients that much greater or smaller.
const SLIPS = { greater: "0.9999998", smaller: "1.0000002" };
// The first finds the black patch of 1.5.1; masks and beams have programs of their own, haze-air's beams run along
// walls and past them; quiet, that the packs' shaders compile.
const CHECKS = ["stand-in", "cove", "walls", "mask-letter", "haze-air", "quiet"];

// How many times at most the client is asked to quit, and how long it is given each time, in seconds.
const QUITS = 10;
const QUIT_SECONDS = 5;

/** The function a divisor goes through, for every type the shaders divide by; whole numbers divide exactly. */
const slipBy = (factor) => `#ifndef LUMINEL_SLIP
#define LUMINEL_SLIP
${["float", "vec2", "vec3", "vec4"].map((type) => `${type} slip(${type} by) { return by * ${factor}; }`).join("\n")}
${["int", "ivec2", "ivec3"].map((type) => `${type} slip(${type} by) { return by; }`).join("\n")}
#endif
`;

/** Where the operand starting there ends: a name with its calls, indices and members, or parentheses. */
function operandEnd(text, from) {
  let at = from + (text[from] === "-" ? 1 : 0);
  for (let depth = 0; depth > 0 || /[\w.([]/.test(text[at]); at++) {
    depth += "([".includes(text[at]) ? 1 : ")]".includes(text[at]) ? -1 : 0;
  }
  return at;
}

/** A shader with its divisors slipped, but for literals and those in constants, which the compiler works out. */
function slipped(text) {
  const left = [...text.matchAll(/\/\/.*|^#.*|\bconst [^;]*;/gm)].map((match) => [match.index, match[0].length]);
  const divisions = [...text.matchAll(/ \/ (?!\d)/g)].map(({ index }) => index)
    .filter((at) => !left.some(([from, length]) => at >= from && at < from + length));
  // From the last, as a divisor may hold divisions of its own.
  return divisions.reverse().reduce((made, at) => {
    const [from, end] = [at + 3, operandEnd(made, at + 3)];
    return `${made.slice(0, from)}slip(${made.slice(from, end)})${made.slice(end)}`;
  }, text);
}

/** Writes the pack with that factor on every divisor into its folder. */
function writeSlips(folder, factor) {
  const from = join(ROOT, "luminel", "src", "main", "resources", INCLUDES);
  mkdirSync(join(folder, INCLUDES), { recursive: true });
  writePackMeta(folder, DESCRIPTION);
  for (const file of readdirSync(from)) {
    writeFileSync(join(folder, INCLUDES, file), slipBy(factor) + slipped(readFileSync(join(from, file), "utf8")));
  }
}

const { values: { node }, positionals } = parseArgs({ allowPositionals: true,
  options: { node: { type: "string", default: checkedIn() } } });
const play = (checks) => spawnSync(process.execPath, [join(ROOT, "tools", "playtest.mjs"), "--node", node, "--keep",
  ...checks], { stdio: "inherit" }).status !== 0;
const folder = testPackFolder(node, PACK, DESCRIPTION);
// Starts the client.
let failed = play(["loads"]);
try {
  for (const [way, factor] of failed ? [] : Object.entries(SLIPS)) {
    console.log(`\nevery quotient ${way}`);
    writeSlips(folder, factor);
    loadingResources(node, `luminel:packs on ${PACK}`);
    failed = play(positionals.length ? positionals : CHECKS) || failed;
    loadingResources(node, `luminel:packs off ${PACK}`);
  }
} finally {
  rmSync(folder, { recursive: true, force: true });
  // Asked while the game still loads its resources, the client may miss it.
  for (let tries = 0; tries < QUITS && answers(node); tries++) {
    closeGame(node);
    sleep(QUIT_SECONDS);
  }
}
process.exit(failed ? 1 : 0);
