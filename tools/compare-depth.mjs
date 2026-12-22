#!/usr/bin/env node
// Compare two saved depth runs without a client. See docs/depth-benchmarks.md.
import { readFileSync, writeFileSync } from "node:fs";
import { join, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { isDeepStrictEqual, parseArgs } from "node:util";
import { checkSample, MODES, ROUNDING, suiteOf } from "./depth-suite.mjs";
import { median } from "./nodes.mjs";
import { litShare, readPicture, stillApart } from "./playtest/pad.mjs";


/** The pictures and timings a run of its suite holds. */
function workloads(run) {
  const { scenes, grids } = suiteOf(run);
  const both = (scene) => (run.modes ?? MODES).map((mode) => `${scene}-${mode}`);
  const pictures = Object.keys(scenes).filter((name) => scenes[name].photographed !== false).flatMap(both);
  const timings = [...grids.length ? ["idle-full"] : [], ...grids.flatMap((n) => both(`grid${n}`)),
    ...Object.keys(scenes).filter((name) => scenes[name].timed).flatMap(both)];
  return { scenes, pictures, timings };
}

/** Fail closed even when both manifests are missing the same workload. */
function validate(run) {
  const { width, height, renderer, version } = run.display;
  if (run.format !== 1 || !run.node || !run.blockpilot || !renderer || !version || !Array.isArray(run.origin)
      || !(width > 0 && height > 0) || !Number.isSafeInteger(run.samples) || run.samples < 0
      || !(run.startup?.readyMs > 0)) {
    throw new Error("invalid depth run metadata");
  }
  const { scenes, pictures, timings } = workloads(run);
  for (const key of pictures) {
    const { lights, shader } = scenes[key.split("-")[0]];
    if (!isDeepStrictEqual(run.pictures[key], { lights, shader })) {
      throw new Error(`missing or unexpected visual workload ${key}`);
    }
  }
  const timed = run.samples ? timings : [];
  if (Object.keys(run.timings).length !== timed.length || Object.keys(run.pictures).length !== pictures.length) {
    throw new Error("unexpected workload count");
  }
  for (const key of timed) {
    const entry = run.timings[key];
    const scene = key.split("-")[0];
    const lights = scenes[scene]?.lights ?? (scene === "idle" ? 0 : Number(scene.slice(4)));
    if (!entry || entry.lights !== lights || !entry.shadows || entry.runs?.length !== run.samples
        || !entry.shader || (scenes[scene] && entry.shader !== scenes[scene].shader)) {
      throw new Error(`missing or unexpected timing workload ${key}`);
    }
    entry.runs.forEach((sample) => checkSample(sample, key));
  }
}

export function compatible(before, after, visualOnly) {
  validate(before);
  validate(after);
  for (const key of ["node", "display", "origin", "blockpilot", "suite", "modes"]) {
    if (!isDeepStrictEqual(before[key], after[key])) {
      throw new Error(`different ${key} in the two runs`);
    }
  }
  if (!visualOnly && (!before.samples || before.samples !== after.samples)) {
    throw new Error("matching positive sample counts required, use --visual-only to compare just the pictures");
  }
  for (const key of visualOnly ? [] : Object.keys(before.timings)) {
    const placed = [before, after].map((run) => run.timings[key].placed);
    if (!placed.includes(undefined) && placed[0] !== placed[1]) {
      throw new Error(`different lights placed in ${key}`);
    }
  }
}

export function timing(before, after, limit) {
  if (before.shader !== after.shader) {
    throw new Error(`different shading paths, ${before.shader} and ${after.shader}`);
  }
  const measure = (entry, field) => median(entry.runs.map((run) => run.frame[field]));
  const avg = [measure(before, "avg"), measure(after, "avg")];
  const p95 = [measure(before, "p95"), measure(after, "p95")];
  const change = 100 * (avg[1] - avg[0]) / avg[0];
  // Whether both runs drew the same lights, where both record it. The stress base's ranking can pick others each run.
  const sameDrawn = before.drawnSet && after.drawnSet ? before.drawnSet === after.drawnSet : null;
  return { avg, p95, change, sameDrawn, passed: change <= limit + 1e-9 };
}

/**
 * Require all four frames to be the same size. A scene with sky has it reported apart, since the sky moves. rounding
 * is the share of pixels allowed a level apart.
 */
export function visual(key, before, after, { sky = false, rounding = ROUNDING } = {}) {
  const { width, height, channels } = before[0];
  const frames = [...before, ...after];
  if (!width || !height || before.length !== 2 || after.length !== 2 || ![3, 4].includes(channels)
      || frames.some((p) => p.width !== width || p.height !== height || p.channels !== channels
        || p.bytes.length !== width * height * channels)) {
    throw new Error(`incompatible captures for ${key}`);
  }
  if (!before[0].bytes.equals(before[1].bytes) || !after[0].bytes.equals(after[1].bytes)) {
    throw new Error(`unstable repeated capture for ${key}`);
  }
  const first = sky ? Math.floor(height * 4 / 9) : 0;
  const crop = (p) => ({ ...p, height: height - first, bytes: p.bytes.subarray(first * width * channels) });
  const scene = stillApart([crop(before[0])], [crop(after[0])]);
  const all = first ? stillApart([before[0]], [after[0]]) : scene;
  // A fresh run can round a few channels differently near partial blocks. Never forgive a larger channel change.
  return { width, height, first, sky: all.apart - scene.apart, changed: scene.apart, max: scene.most,
    passed: scene.most <= 1 && scene.apart <= scene.width * scene.height * rounding };
}

/** Identical black screenshots would otherwise pass every pixel comparison. */
function checkContrast(folder, run) {
  const [dark, lighted] = suiteOf(run).contrast;
  for (const mode of run.modes ?? MODES) {
    const read = (scene) => readPicture(join(folder, `${scene}-${mode}-1.png`));
    const unlit = read(dark);
    const lit = read(lighted);
    if (lit.width !== unlit.width || lit.height !== unlit.height || lit.channels !== unlit.channels
        || litShare(unlit, lit) < 0.1) {
      throw new Error(`the ${lighted} scene's lights did not visibly light it at ${mode} resolution in ${folder}`);
    }
  }
}

/** Both reports distinguish elapsed warm-up time from time spent by the shader compiler alone. */
export function startupLines(startup) {
  const warm = ({ warmUp }) => warmUp ? `${warmUp.seconds} s (${warmUp.programs} programs)` : "unavailable";
  return [
    `Launch to Blockpilot ready (ms)  ${startup.map((s) => s.readyMs).join(" → ")}`,
    `Elapsed shader warm-up (rounded to 0.1 s)  ${startup.map(warm).join(" → ")}`,
  ];
}

function compare(folders, limit, visualOnly) {
  const [before, after] = folders.map((folder) => JSON.parse(readFileSync(join(folder, "run.json"), "utf8")));
  compatible(before, after, visualOnly);
  folders.forEach((folder, at) => checkContrast(folder, at ? after : before));
  const { scenes, pictures, timings } = workloads(before);
  const startup = [before.startup, after.startup];
  const { node, display } = before;
  const samples = visualOnly ? null : before.samples;
  const results = { node, display, samples, revisions: [before.revision, after.revision], startup, limit,
    timings: {}, pictures: {} };
  console.log(startupLines(startup).join("\n"));
  if (samples === 1) {
    console.warn("Single sample per workload. Repeat with --samples 3 before drawing performance conclusions.");
  }
  for (const key of visualOnly ? [] : timings) {
    const row = timing(before.timings[key], after.timings[key], limit);
    results.timings[key] = row;
    console.log(`${row.passed ? "ok" : "FAIL"}  ${key}  avg ${row.avg.join(" → ")} ms (${row.change.toFixed(1)}%)`
      + `  p95 ${row.p95.join(" → ")} ms` + (row.sameDrawn === false ? "  (other lights drawn)" : ""));
  }
  for (const key of pictures) {
    const pair = (folder) => [1, 2].map((n) => readPicture(join(folder, `${key}-${n}.png`)));
    const row = visual(key, pair(folders[0]), pair(folders[1]), scenes[key.split("-")[0]]);
    results.pictures[key] = row;
    console.log(`${row.passed ? "ok" : "FAIL"}  ${key}  ${row.changed} pixels changed, max ${row.max}/255`
      + (row.first ? `, ${row.sky} above the scene` : ""));
  }
  return results;
}

/** Embed the first of each checked pair so the report works away from both clients and capture folders. */
function html(results, folders) {
  const template = readFileSync(new URL("./depth-report.html", import.meta.url), "utf8");
  const images = {};
  for (const key of Object.keys(results.pictures)) {
    images[key] = folders.map((folder) =>
      "data:image/png;base64," + readFileSync(join(folder, `${key}-1.png`)).toString("base64"));
  }
  const data = JSON.stringify({ results, images, launch: startupLines(results.startup) }).replaceAll("<", "\\u003c");
  return template.replace('id="data">{}', () => 'id="data">' + data);
}

function main() {
  const { values, positionals } = parseArgs({ allowPositionals: true, options: {
    "max-slowdown": { type: "string", default: "10" }, "visual-only": { type: "boolean" },
    json: { type: "string" }, html: { type: "string" },
  } });
  const limit = Number(values["max-slowdown"]);
  if (positionals.length !== 2 || !Number.isFinite(limit) || limit < 0 || !values["max-slowdown"].trim()) {
    throw new Error("node tools/compare-depth.mjs BEFORE AFTER [--visual-only] [--max-slowdown PERCENT]"
      + " [--json FILE] [--html FILE]");
  }
  const results = compare(positionals, limit, values["visual-only"]);
  if (values.json) {
    writeFileSync(values.json, JSON.stringify(results, null, 2) + "\n", { flag: "wx" });
  }
  if (values.html) {
    writeFileSync(values.html, html(results, positionals), { flag: "wx" });
  }
  return [...Object.values(results.timings), ...Object.values(results.pictures)].every((row) => row.passed) ? 0 : 1;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    process.exitCode = main();
  } catch (error) {
    console.error(error.message);
    process.exitCode = 2;
  }
}
