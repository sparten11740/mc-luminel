// The opt-in depth benchmark. Only the harness owns launching, world creation, options and shutdown.
import { spawnSync } from "node:child_process";
import { copyFileSync, mkdirSync, writeFileSync } from "node:fs";
import { dirname, join, resolve } from "node:path";
import { must, mustAll, send } from "../blockpilot.mjs";
import {
  checkSample, FOLIAGE_SCENES, GRIDS, MODES, SCENES, SECONDS, SPACINGS, STRESS_SCENES,
} from "../depth-suite.mjs";
import { minecraftAtLeast, ROOT, sleep, treeProperties } from "../nodes.mjs";
import { withStripRoom } from "./diagnostics.mjs";
import { withFoliage } from "./foliage.mjs";
import { fillBlocks, frameParts, pos, readPicture, sizeWindow, stillApart, volumesAtWork } from "./pad.mjs";
import { detailStep, logLines, OWN_RENDERER } from "./run.mjs";
import { withFarSurfaces, withOwnBlocks } from "./shading.mjs";
import { withLampEntities, withStressBase } from "./stress.mjs";

// The window's size in pixels unless --window gives one.
const PIXELS = "1920x1080";
const SETTLE = "wait 65t";
const BUFFER = "wait 10t";
const GPU_WINDOW = "wait 160t";
const CLOCK_WINDOW = "wait 100t";
// The play-test switches a stress run can time off and on in one build, keyed by their option. Each names its command.
// With warm, the GPU first warms for WARM_MINUTES, so its clocks settle before the first timing. Scenes are read too,
// each set up round its reading. The rest adds to the lines: to the header, to a resolution's timings and to a paused
// reading.
const SWITCHES = {
  cells: { command: "zcells", header: "; the CPU's ms a frame cutting into cells and drawing (uploads in), mean",
    timed: cellsTimed, pictured: cellsPictured },
  ownskip: { command: "ownskip", warm: true, scenes: { entities: withLampEntities } },
};
const A_B_B_A = ["off", "on", "on", "off", "off", "on", "on", "off"];
const WARM_MINUTES = 3;
// The share of pixels that must hold still each way for a paused reading to tell the two apart.
const SWITCH_STILL = 0.99;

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
  const switches = Object.keys(SWITCHES).filter((option) => options[option]);
  if (options.stress && options.foliage) {
    throw new Error("--stress and --foliage are runs of their own");
  }
  if (switches.length && !options.stress) {
    const flags = switches.map((option) => `--${option}`).join(" and ");
    throw new Error(`${flags} ${switches.length > 1 ? "time" : "times"} the stress base, with --stress`);
  }
  const modes = options.detail === "auto" ? MODES : options.detail.split(",");
  if (!modes.every((mode, at) => mode in SPACINGS && modes.indexOf(mode) === at)) {
    throw new Error(`--depth-run's --detail takes ${Object.keys(SPACINGS).join(", ")}, or several with commas between`);
  }
  const pixels = /^(\d+)x(\d+)$/.exec(options.window ?? PIXELS)?.slice(1).map(Number);
  if (!pixels?.every((side) => side > 0 && side % 2 === 0)) {
    throw new Error("--window takes an even size in pixels, as 2560x1440");
  }
  mkdirSync(dirname(folder), { recursive: true });
  mkdirSync(folder);
  const suite = ["stress", "foliage"].find((named) => options[named]);
  return { name: "depth-run", fresh: true, run: (client, start, status, startup) =>
    capture(client, start, { folder, samples, startup, suite, switches, modes, pixels }) };
}

/** Launch can include Gradle work. The optional warm-up measures elapsed time through the final completion poll. */
function launch(node, startup) {
  const line = logLines(node).find((text) => text.includes("Luminel compiled its "));
  const match = /compiled its (\d+) shaders ahead in ([\d.]+) s/.exec(line ?? "");
  return { readyMs: startup, warmUp: match ? { programs: Number(match[1]), seconds: Number(match[2]) } : null };
}

function capture(node, start, { folder, samples, startup, suite, switches, modes, pixels }) {
  const origin = [0.5, start[1], 0.5];
  mustAll(node, "option enableVsync off; option maxFps 260");
  const [width, height] = pixels;
  must(node, `server tp @p ${origin.join(" ")} 0 0`);
  const { display } = sizeWindow(node, pixels);
  if (!display.renderer) {
    throw new Error("a depth run needs an OpenGL device");
  }
  const asked = `${width}x${height}` !== PIXELS;
  if ((suite || asked) && (display.width !== width || display.height !== height)) {
    throw new Error(`the run needs a ${width} x ${height} window, the screen gave ${display.width} x `
      + `${display.height}`);
  }
  const revision = spawnSync("git", ["rev-parse", "HEAD"], { cwd: ROOT, encoding: "utf8" }).stdout?.trim();
  const report = { format: 1, node, revision, display, origin, samples, startup: launch(node, startup),
    blockpilot: treeProperties().blockpilot_release, ...suite && { suite },
    ...modes !== MODES && { modes }, timings: {}, pictures: {} };
  console.log(`  ${display.renderer}, ${display.width} x ${display.height}, ready in ${startup} ms`);
  if (suite === "stress") {
    measureBase(node, folder, report, origin, switches);
  } else if (suite === "foliage") {
    measureFoliage(node, folder, report, origin);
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
  save(folder, report);
}

/** The light details a run times and photographs. */
function modesOf(report) {
  return report.modes ?? MODES;
}

/** Writes the run's report, once. */
function save(folder, report) {
  writeFileSync(join(folder, "run.json"), JSON.stringify(report, null, 2) + "\n", { flag: "wx" });
  console.log(`  saved ${folder}`);
}

/** Fail on a different pass or workload instead of timing a silent fallback. */
function check(node, report, mode, lights, shader) {
  const status = must(node, "luminel:status");
  const { width, height } = must(node, "luminel:display");
  const expected = `${mode}, ${lights ? SPACINGS[mode] : "not drawn"}`;
  if (status.backend !== OWN_RENDERER || !status.drawing || status.shader_pack || status.drawn !== lights
      || (lights && !status.shadows) || status.light_detail !== expected || (shader && status.shader !== shader)
      || volumesAtWork(status.pass)
      || width !== report.display.width || height !== report.display.height) {
    throw new Error(`expected depth, ${lights} lights at ${mode} resolution (${shader ?? "grid"}), got `
      + `${status.backend}, ${status.drawn}, ${status.light_detail}, ${status.shader}, ${width} x ${height}, `
      + status.pass);
  }
  return status;
}

function time(node, report, scene, mode, lights, shader) {
  report.timings[`${scene}-${mode}`] = timed(node, report, `${scene}-${mode}`, mode, lights, shader);
}

/** One workload's timings, logged by `key`. */
function timed(node, report, key, mode, lights, shader) {
  must(node, `${detailStep(mode)}; ${SETTLE}`);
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
      for (const mode of modesOf(report)) {
        time(node, report, `grid${count}`, mode, count);
      }
    }
  } finally {
    send(node, "?luminel:light clear; ?camera reset; ?luminel:detail auto; wait 20t");
  }
}

function measureRoom(node, folder, report, { center, strips, place }) {
  const [x, y, z] = center.map(Math.floor);
  const room = (scene) => {
    must(node, SETTLE);
    if (report.samples && SCENES[scene].timed) {
      for (const mode of modesOf(report)) {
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
    send(node, "?luminel:shadows on; ?luminel:surfaces once; ?luminel:detail auto; ?camera reset");
  }
}

/**
 * The dense base timed lit by its blocks' lights, then thinned to fewer than a frame draws and photographed, then
 * photographed in the game's light alone.
 */
function measureBase(node, folder, report, origin, switches) {
  const { stress: { lights, shader }, thinned } = STRESS_SCENES;
  withStressBase(node, origin, { drawn: lights, shader, thinned }, (status, { thin, unlit }) => {
    console.log(`  stress  ${status.lights} lights placed, ${status.drawn} drawn; ${status.block_lights}`);
    if (report.samples) {
      modesOf(report).forEach((mode) => time(node, report, "stress", mode, lights, shader));
    }
    switches.forEach((option) => measureSwitch(node, folder, report, { lights, shader, origin }, option));
    thin();
    photographPaused(node, folder, report, "thinned", STRESS_SCENES);
    unlit();
    photographPaused(node, folder, report, "vanilla", STRESS_SCENES);
  });
}

/** The field photographed in the game's light alone, then timed and photographed lit. */
function measureFoliage(node, folder, report, origin) {
  withFoliage(node, origin, ({ light }) => {
    photographPaused(node, folder, report, "dark", FOLIAGE_SCENES);
    must(node, `${light}; ${SETTLE}`);
    if (report.samples) {
      const { lights, shader } = FOLIAGE_SCENES.foliage;
      modesOf(report).forEach((mode) => time(node, report, "foliage", mode, lights, shader));
    }
    photographPaused(node, folder, report, "foliage", FOLIAGE_SCENES);
  });
}

/**
 * Times the base at each resolution with a play-test switch off, on, on and off, twice, if samples are asked, and reads
 * it paused off and on at each resolution, then in each of the switch's scenes; writes <option>.txt. If any reading
 * differs off to on or holds too few pixels still to tell, it saves the report so far and fails.
 */
function measureSwitch(node, folder, report, base, option) {
  const { command, warm, scenes = {} } = SWITCHES[option];
  const run = { timings: [], pictures: {} };
  report[option] = run;
  try {
    if (warm && report.samples) {
      must(node, `luminel:${command} off; luminel:detail half`);
      for (let minute = 0; minute < WARM_MINUTES; minute++) {
        must(node, "wait 1200t", 90);
      }
    }
    for (const mode of report.samples ? modesOf(report) : []) {
      for (const setting of A_B_B_A) {
        must(node, `luminel:${command} ${setting}`);
        run.timings.push({ mode, setting,
          ...timed(node, report, `stress-${mode}-${option}-${setting}`, mode, base.lights, base.shader) });
      }
    }
    readSwitch(node, folder, report, base, option, "");
    for (const [name, scene] of Object.entries(scenes)) {
      scene(node, base.origin, () => readSwitch(node, folder, report, base, option, `${name}-`));
    }
  } finally {
    send(node, `?luminel:pause off; ?luminel:${command} on; ?luminel:detail auto`);
  }
  const lines = switchLines(option, run);
  writeFileSync(join(folder, `${option}.txt`), lines.join("\n") + "\n");
  lines.forEach((line) => console.log(`  ${line}`));
  const apart = Object.entries(run.pictures).filter(([, p]) => p.apart > 0 || p.still < SWITCH_STILL);
  if (apart.length) {
    save(folder, report);
    throw new Error(`luminel:${command} off and on drew apart, or too few pixels held still, in `
      + apart.map(([key]) => key).join(", "));
  }
}

/**
 * Reads the base paused with a switch off and on, two frames each, at each resolution, into its run's pictures under
 * `prefix` and the resolution.
 */
function readSwitch(node, folder, report, { lights, shader }, option, prefix) {
  const { command, pictured = () => "" } = SWITCHES[option];
  try {
    must(node, "luminel:pause on");
    for (const mode of modesOf(report)) {
      must(node, detailStep(mode));
      const read = (setting) => {
        must(node, `luminel:${command} ${setting}`);
        sleep(0.5);
        must(node, "luminel:steady");
        const status = check(node, report, mode, lights, shader);
        const frames = [1, 2].map((n) => frameParts(node).map((shot, part) => {
          const file = join(folder, `${option}-${prefix}${mode}-${setting}-${n}-${part}.png`);
          copyFileSync(shot, file);
          return readPicture(file);
        }));
        return { status, frames };
      };
      const [off, on] = [read("off"), read("on")];
      const parts = off.frames[0].map((_, part) => stillApart(off.frames.map((frame) => frame[part]),
        on.frames.map((frame) => frame[part])));
      report[option].pictures[prefix + mode] = { still: mean(parts.map((part) => part.still)),
        apart: parts.reduce((sum, part) => sum + part.apart, 0), most: Math.max(...parts.map((part) => part.most)),
        note: pictured(off.status, on.status) };
    }
  } finally {
    send(node, "?luminel:pause off");
  }
}

/** A switch's lines: each resolution's pass off and on, mean (min-max), and its paused readings. */
function switchLines(option, { timings, pictures }) {
  const { command, header = "", timed: timedNote = () => "" } = SWITCHES[option];
  const fixed = (n) => n.toFixed(2);
  const modes = Object.keys(SPACINGS).filter((m) => timings.some((t) => t.mode === m));
  const lines = modes.length ? [`luminel:${command} off and on, A B B A twice in one build: the light pass's GPU ms, `
    + `mean (min-max)${header}`] : [];
  for (const mode of modes) {
    const [off, on] = ["off", "on"].map((setting) => timings.filter((t) => t.mode === mode && t.setting === setting));
    if (![...off, ...on].every((t) => Number.isFinite(t.gpu))) {
      lines.push(`stress ${mode}: untimed`);
      continue;
    }
    const [a, b] = [off, on].map((runs) => {
      const ms = runs.map((t) => t.gpu);
      return { mean: mean(ms), min: Math.min(...ms), max: Math.max(...ms) };
    });
    const ranges = b.max < a.min || a.max < b.min ? "ranges apart" : "ranges overlap";
    lines.push(`stress ${mode}: off ${fixed(a.mean)} (${fixed(a.min)}-${fixed(a.max)}), on ${fixed(b.mean)} `
      + `(${fixed(b.min)}-${fixed(b.max)}), on/off ${fixed(b.mean / a.mean)}, ${ranges}${timedNote(off, on)}`);
  }
  for (const [key, p] of Object.entries(pictures)) {
    lines.push(`paused ${key}: of the ${(p.still * 100).toFixed(1)}% of pixels holding still, ${p.apart} differ off `
      + `to on, by ${p.most} at most${p.note}`);
  }
  return lines;
}

/** What a resolution's cells timings add: the CPU's ms a frame cutting into cells and drawing, uploads in, mean. */
function cellsTimed(off, on) {
  const cpu = (runs, text, pattern) => {
    const ms = mean(runs.map((t) => Number(pattern.exec(t[text])?.[1] ?? NaN)));
    return Number.isFinite(ms) ? ms.toFixed(3) : "-";
  };
  return `; CPU cutting ${cpu(on, "bins", /cutting ([\d.]+) ms/)}, drawing off `
    + `${cpu(off, "pass", /draw ([\d.]+) ms/)}, on ${cpu(on, "pass", /draw ([\d.]+) ms/)}`;
}

/** What a paused cells reading adds: the bins cut off and on. */
function cellsPictured(off, on) {
  const cut = (status) => /(\d+) cut into cells/.exec(status.bins)?.[1] ?? "-";
  return `; bins cut ${cut(off)} against ${cut(on)}`;
}

/** The mean of some numbers. */
function mean(values) {
  return values.reduce((sum, v) => sum + v, 0) / values.length;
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
  for (const mode of modesOf(report)) {
    const key = `${scene}-${mode}`;
    must(node, detailStep(mode));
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
