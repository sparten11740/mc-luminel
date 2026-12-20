// The opt-in depth benchmark. Only the harness owns launching, world creation, options and shutdown.
import { spawnSync } from "node:child_process";
import { copyFileSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { must, mustAll, send } from "../blockpilot.mjs";
import { checkSample, GRIDS, MODES, SCENES, SECONDS, STRESS_SCENES } from "../depth-suite.mjs";
import { minecraftAtLeast, ROOT, sleep, treeProperties } from "../nodes.mjs";
import { withStripRoom } from "./diagnostics.mjs";
import { fillBlocks, pos, readPicture, stillApart, volumesAtWork } from "./pad.mjs";
import { logLines, OWN_RENDERER } from "./run.mjs";
import { withFarSurfaces, withOwnBlocks } from "./shading.mjs";
import { withStressBase } from "./stress.mjs";

// The window's size in pixels; luminel:window takes screen points, two pixels a point on a Retina screen, one on most
// others.
const PIXELS = [1920, 1080];
const SWITCH = { full: "off", half: "on" };
const SETTLE = "wait 65t";
const BUFFER = "wait 10t";
const GPU_WINDOW = "wait 160t";
const CLOCK_WINDOW = "wait 100t";

/** Refuse to mix a dedicated measurement with other checks, or write over a previous result. */
export function depthRun(options, named, node) {
  const folder = resolve(options["depth-run"]);
  const count = options.samples ?? "3";
  const samples = Number(count);
  if (!options["depth-run"] || !Number.isSafeInteger(samples) || !/^\d+$/.test(count)) {
    throw new Error("--depth-run needs a new folder and --samples a non-negative integer");
  }
  if (options.nodes || options.keep || options.smoke || options.shots || named.length
      || !["auto", OWN_RENDERER].includes(options.backend) || options.renderer || options.mods || options.graphics
      || options["blockpilot-jar"]) {
    throw new Error("--depth-run plays alone on one plain client with its own checks and screenshots");
  }
  if (!minecraftAtLeast(node, "1.21.11")) {
    throw new Error("--depth-run requires the split pipelines from Minecraft 1.21.11 onwards");
  }
  if (options.cells && !options.stress) {
    throw new Error("--cells times the stress base, with --stress");
  }
  mkdirSync(dirname(folder), { recursive: true });
  mkdirSync(folder);
  const [stress, cells] = [Boolean(options.stress), Boolean(options.cells)];
  return { name: "depth-run", fresh: true, run: (client, start, status, startup) =>
    capture(client, start, { folder, samples, startup, stress, cells }) };
}

/** Launch can include Gradle work. The optional warm-up measures elapsed time through the final completion poll. */
function launch(node, startup) {
  const line = logLines(node).find((text) => text.includes("Luminel compiled its "));
  const match = /compiled its (\d+) shaders ahead in ([\d.]+) s/.exec(line ?? "");
  return { readyMs: startup, warmUp: match ? { programs: Number(match[1]), seconds: Number(match[2]) } : null };
}

function capture(node, start, { folder, samples, startup, stress, cells }) {
  const origin = [0.5, start[1], 0.5];
  mustAll(node, "option enableVsync off; option maxFps 260");
  const [width, height] = PIXELS;
  must(node, `server tp @p ${origin.join(" ")} 0 0; luminel:window ${width / 2} ${height / 2}; wait 30t`);
  const pointsPerPixel = width / 2 / must(node, "luminel:display").width;
  must(node, `luminel:window ${Math.round(width * pointsPerPixel)} ${Math.round(height * pointsPerPixel)}; wait 30t`);
  const display = must(node, "luminel:display");
  if (stress && (display.width !== width || display.height !== height)) {
    throw new Error(`a stress run needs a ${width} x ${height} window, the screen gave ${display.width} x `
      + `${display.height}`);
  }
  const revision = spawnSync("git", ["rev-parse", "HEAD"], { cwd: ROOT, encoding: "utf8" }).stdout?.trim();
  const report = { format: 1, node, revision, display, origin, samples, startup: launch(node, startup),
    blockpilot: treeProperties().blockpilot_release, ...stress && { suite: "stress" }, timings: {}, pictures: {} };
  console.log(`  ${display.renderer}, ${display.width} x ${display.height}, ready in ${startup} ms`);
  if (stress) {
    measureBase(node, folder, report, origin, cells);
  } else {
    if (samples) {
      grids(node, origin, report);
    }
    withFarSurfaces(node, origin, () => photograph(node, folder, report, "split"));
    withStripRoom(node, origin, (room) => measureRoom(node, folder, report, room));
    withOwnBlocks(node, origin, () => {
      must(node, "luminel:surfaces each");
      photograph(node, folder, report, "own");
    });
  }
  writeFileSync(join(folder, "run.json"), JSON.stringify(report, null, 2) + "\n", { flag: "wx" });
  console.log(`  saved ${folder}`);
}

/** Fail on a different pass or workload instead of timing a silent fallback. */
function check(node, report, mode, lights, shader) {
  const status = must(node, "luminel:status");
  const { width, height } = must(node, "luminel:display");
  const expected = SWITCH[mode] + (lights && mode === "half" ? ", drawn" : ", not drawn");
  if (status.backend !== OWN_RENDERER || !status.drawing || status.shader_pack || status.drawn !== lights
      || (lights && !status.shadows) || status.half_res !== expected || (shader && status.shader !== shader)
      || volumesAtWork(status.pass)
      || width !== report.display.width || height !== report.display.height) {
    throw new Error(`expected depth, ${lights} lights at ${mode} resolution (${shader ?? "grid"}), got `
      + `${status.backend}, ${status.drawn}, ${status.half_res}, ${status.shader}, ${width} x ${height}, `
      + status.pass);
  }
  return status;
}

function time(node, report, scene, mode, lights, shader) {
  report.timings[`${scene}-${mode}`] = timed(node, report, `${scene}-${mode}`, mode, lights, shader);
}

/** One workload's timings, logged by `key`. */
function timed(node, report, key, mode, lights, shader) {
  must(node, `luminel:halfres ${SWITCH[mode]}; ${SETTLE}`);
  const status = check(node, report, mode, lights, shader);
  const runs = [];
  for (let i = 0; i < report.samples; i++) {
    const { summary } = must(node, `perf ${SECONDS}s lum${Date.now()}`, 120);
    // perf times each whole frame on the GPU too (gpu_ms), and waits for it, so frame ms is about CPU plus GPU.
    const { frames, fps, frame_ms: frame, gpu_ms: gpu } = summary.client;
    const sample = { frames, fps, frame, gpu, seconds: summary.duration_s };
    checkSample(sample, key);
    runs.push(sample);
    console.log(`  ${key}  ${frames} frames  ${frame.avg} ms avg  ${frame.p95} ms p95  ${fps.avg} fps`
      + `  gpu ${gpu?.avg ?? "-"} ms`);
  }
  // The frames' time with no GPU timer running: perf's makes each frame wait for the GPU, and so does the pass's.
  const clock = must(node, `luminel:frameclock start; ${CLOCK_WINDOW}; luminel:frameclock stop`, 60);
  const untimed = { frames: clock.frames, avg: clock.avg_ms, p95: clock.p95_ms, max: clock.max_ms };
  console.log(`  ${key}  untimed ${untimed.frames} frames  ${untimed.avg?.toFixed(3)} ms avg`
    + `  ${untimed.p95?.toFixed(3)} ms p95`);
  // The pass's own GPU time, steadier than the whole frame's, taken apart from perf, whose timer query keeps the
  // pass's from opening, over this workload's frames alone: the timer keeps one a quarter second, its last 120. A
  // status first, as macOS times the pass only for a while after one.
  must(node, `luminel:status; luminel:forgettimes; ${GPU_WINDOW}`);
  const { pass, bins } = check(node, report, mode, lights, shader);
  const gpu = Number(/^pass ([\d.]+) ms avg/.exec(pass)?.[1] ?? NaN);
  console.log(`  ${key}  pass ${Number.isFinite(gpu) ? gpu + " ms" : "untimed"}`);
  // lights counts the lights drawn (check holds the status to it) and drawnSet says which; the stress base places more.
  return { lights, placed: status.lights, drawnSet: status.drawn_set, shader: status.shader, shadows: status.shadows,
    runs, untimed, pass, gpu, bins };
}

function grids(node, [x, y, z], report) {
  try {
    must(node, `camera at ${pos([x, y + 49.62, z])} look ${pos([x, y, z + 0.001])}; wait 40t`);
    time(node, report, "idle", "full", 0);
    for (const count of GRIDS) {
      must(node, `luminel:light clear; ${BUFFER}; luminel:grid ${count} 4 8`);
      for (const mode of MODES) {
        time(node, report, `grid${count}`, mode, count);
      }
    }
  } finally {
    send(node, "?luminel:light clear; ?camera reset; ?luminel:halfres auto; wait 20t");
  }
}

function measureRoom(node, folder, report, { center, strips, place }) {
  const [x, y, z] = center.map(Math.floor);
  const room = (scene) => {
    must(node, SETTLE);
    if (report.samples && SCENES[scene].timed) {
      for (const mode of MODES) {
        time(node, report, scene, mode, strips.length, SCENES[scene].shader);
      }
    }
    photographPaused(node, folder, report, scene);
  };
  try {
    room("unlit");
    must(node, "luminel:shadows on; " + place("off"));
    room("sky");
    must(node, place("on") + "; luminel:surfaces once");
    room("strips");
    must(node, "luminel:surfaces each");
    room("each");
    must(node, "luminel:surfaces once");
    fillBlocks(node, `${x - 1} ${y} ${z} ${x + 1} ${y} ${z}`, "stone_slab");
    room("slab");
    fillBlocks(node, `${x} ${y + 1} ${z} ${x} ${y + 1} ${z}`, "lectern");
    room("lectern");
    fillBlocks(node, `${x - 1} ${y + 1} ${z} ${x - 1} ${y + 1} ${z}`, "blue_stained_glass");
    room("glass");
  } finally {
    send(node, "?luminel:shadows on; ?luminel:surfaces once; ?luminel:halfres auto; ?camera reset");
  }
}

/**
 * The dense base timed lit by its blocks' lights, then thinned to fewer than a frame draws and photographed, then
 * photographed in the game's light alone.
 */
function measureBase(node, folder, report, origin, cells) {
  const { stress: { lights, shader }, thinned } = STRESS_SCENES;
  withStressBase(node, origin, { drawn: lights, shader, thinned }, (status, { thin, unlit }) => {
    console.log(`  stress  ${status.lights} lights placed, ${status.drawn} drawn; ${status.block_lights}`);
    if (report.samples) {
      MODES.forEach((mode) => time(node, report, "stress", mode, lights, shader));
    }
    if (cells) {
      measureCells(node, folder, report, lights, shader);
    }
    thin();
    photographPaused(node, folder, report, "thinned", STRESS_SCENES);
    unlit();
    photographPaused(node, folder, report, "vanilla", STRESS_SCENES);
  });
}

/**
 * Times the base at each resolution with luminel:zcells off, on, on and off, twice, if samples are asked, and reads it
 * paused with the cells off and on, two frames each, at each resolution; into cells.txt.
 */
function measureCells(node, folder, report, lights, shader) {
  const cells = { timings: [], pictures: {} };
  report.cells = cells;
  try {
    for (const mode of report.samples ? MODES : []) {
      for (const setting of ["off", "on", "on", "off", "off", "on", "on", "off"]) {
        must(node, `luminel:zcells ${setting}`);
        cells.timings.push({ mode, cells: setting,
          ...timed(node, report, `stress-${mode}-cells-${setting}`, mode, lights, shader) });
      }
    }
    must(node, "luminel:pause on");
    for (const mode of MODES) {
      must(node, `luminel:halfres ${SWITCH[mode]}`);
      const read = (setting) => {
        must(node, `luminel:zcells ${setting}`);
        sleep(0.5);
        must(node, "luminel:steady");
        const status = check(node, report, mode, lights, shader);
        return [1, 2].map((n) => {
          const file = join(folder, `cells-${mode}-${setting}-${n}.png`);
          copyFileSync(must(node, "screenshot 1920 hud=off").file, file);
          return { picture: readPicture(file), bins: status.bins };
        });
      };
      const [off, on] = [read("off"), read("on")];
      const compared = stillApart(off.map((r) => r.picture), on.map((r) => r.picture));
      const cut = (reads) => Number(/(\d+) cut into cells/.exec(reads[0].bins)?.[1] ?? NaN);
      cells.pictures[mode] = { still: compared.still, apart: compared.apart, most: compared.most,
        cut: [off, on].map(cut) };
    }
  } finally {
    send(node, "?luminel:pause off; ?luminel:zcells on; ?luminel:halfres auto");
  }
  const lines = cellsSummary(cells);
  writeFileSync(join(folder, "cells.txt"), lines.join("\n") + "\n");
  lines.forEach((line) => console.log(`  ${line}`));
}

/** The cells run's lines: each resolution's pass off and on, mean (min-max), and the pictures. */
export function cellsSummary({ timings, pictures }) {
  const fixed = (n, places = 2) => (Number.isFinite(n) ? n.toFixed(places) : "-");
  const lines = ["luminel:zcells off and on, A B B A twice in one build: the light pass's GPU ms, mean (min-max); the"
    + " CPU's ms a frame cutting into cells and drawing (uploads in), mean"];
  const mean = (ms) => ms.reduce((sum, v) => sum + v, 0) / ms.length;
  for (const mode of MODES.filter((m) => timings.some((t) => t.mode === m))) {
    const [off, on] = ["off", "on"].map((setting) => {
      const runs = timings.filter((t) => t.mode === mode && t.cells === setting);
      const ms = runs.map((t) => t.gpu);
      const cpu = (text, pattern) => mean(runs.map((t) => Number(pattern.exec(t[text])?.[1] ?? NaN)));
      return { mean: mean(ms), min: Math.min(...ms), max: Math.max(...ms),
        cutting: cpu("bins", /cutting ([\d.]+) ms/), drawing: cpu("pass", /draw ([\d.]+) ms/) };
    });
    lines.push(`stress ${mode}: off ${fixed(off.mean)} (${fixed(off.min)}-${fixed(off.max)}), on ${fixed(on.mean)} `
      + `(${fixed(on.min)}-${fixed(on.max)}), on/off ${fixed(on.mean / off.mean)}; CPU cutting `
      + `${fixed(on.cutting, 3)}, drawing off ${fixed(off.drawing, 3)}, on ${fixed(on.drawing, 3)}`);
  }
  for (const [mode, p] of Object.entries(pictures)) {
    lines.push(`paused ${mode}: of the ${(p.still * 100).toFixed(1)}% of pixels holding still, ${p.apart} differ off `
      + `to on, by ${p.most} at most; bins cut ${p.cut[0]} against ${p.cut[1]}`);
  }
  return lines;
}

/** photograph with the game paused, so the lights' flicker and the world hold still. */
function photographPaused(node, folder, report, scene, scenes = SCENES) {
  try {
    must(node, "luminel:pause on");
    photograph(node, folder, report, scene, scenes);
  } finally {
    send(node, "?luminel:pause off");
  }
}

/** Server ticks stop during pause. Let the client redraw between switches and capture two independent frames. */
function photograph(node, folder, report, scene, scenes = SCENES) {
  const { lights, shader } = scenes[scene];
  sleep(0.5);
  must(node, "luminel:steady");
  for (const mode of MODES) {
    const key = `${scene}-${mode}`;
    must(node, `luminel:halfres ${SWITCH[mode]}`);
    sleep(0.5);
    check(node, report, mode, lights, shader);
    for (const n of [1, 2]) {
      const { file } = must(node, "screenshot 1280 hud=off");
      copyFileSync(file, join(folder, `${key}-${n}.png`));
    }
    report.pictures[key] = { lights, shader };
    console.log(`  captured ${key}`);
  }
}
