import assert from "node:assert/strict";
import { test } from "node:test";
import { compatible, startupLines, timing, visual } from "./compare-depth.mjs";
import { checkSample, MODES, SCENES, SPACINGS, STRESS_SCENES } from "./depth-suite.mjs";

function run(scenes = SCENES, modes = MODES) {
  const pictures = {};
  for (const [name, { lights, shader, photographed }] of Object.entries(scenes)) {
    for (const mode of photographed === false ? [] : modes) {
      pictures[`${name}-${mode}`] = { lights, shader };
    }
  }
  return { format: 1, node: "1.21.11-fabric", blockpilot: "test", startup: { readyMs: 2000 }, origin: [0.5, -60, 0.5],
    display: { width: 1920, height: 1080, renderer: "test", version: "1" }, samples: 0, timings: {}, pictures };
}

test("a stress run holds its own workloads and compares only with another", () => {
  const stress = { ...run(STRESS_SCENES), suite: "stress" };
  compatible(stress, stress, true);
  assert.throws(() => compatible(stress, run(), true), /suite/);
  assert.throws(() => compatible({ ...stress, suite: undefined }, stress, true), /visual workload/);
  const timed = (lights, placed = 545) => ({ lights, placed, shadows: true, shader: STRESS_SCENES.stress.shader,
    runs: [sample(1)] });
  const sampled = { ...stress, samples: 1, timings: { "stress-full": timed(256), "stress-half": timed(256) } };
  compatible(sampled, sampled);
  assert.throws(() => compatible({ ...sampled, timings: { ...sampled.timings, "stress-half": timed(64) } }, sampled),
    /stress-half/);
  assert.throws(() => compatible({ ...sampled, timings: { ...sampled.timings, "stress-full": timed(256, 544) } },
    sampled), /placed in stress-full/);
  compatible({ ...sampled, timings: { ...sampled.timings, "stress-full": timed(256, undefined) } }, sampled);
});

test("missing cases fail even if absent on both sides, and mismatched displays never compare", () => {
  compatible(run(), run(), true);
  assert.throws(() => compatible(run(), run()), /positive sample counts/);
  const a = run();
  a.display.width = 960;
  assert.throws(() => compatible(a, run()), /display/);
  delete a.pictures["strips-half"];
  assert.throws(() => compatible(a, a), /strips-half/);
  const b = run();
  b.samples = 1;
  assert.throws(() => compatible(b, b), /workload count/);
});

test("a run of other light details holds those and compares only with a run of the same", () => {
  const modes = Object.keys(SPACINGS);
  const every = { ...run(SCENES, modes), modes };
  compatible(every, every, true);
  assert.throws(() => compatible(every, run(), true), /modes/);
  assert.throws(() => compatible({ ...run(), modes }, every, true), /-third/);
});

test("the launch report distinguishes an unavailable driver timer from a short warm-up", () => {
  const [ready, warm] = startupLines([{ readyMs: 2000, warmUp: null },
    { readyMs: 1200, warmUp: { seconds: 0, programs: 43 } }]);
  assert.match(ready, /2000 → 1200/);
  assert.match(warm, /rounded to 0\.1 s.*unavailable → 0 s \(43 programs\)/);
});

function sample(avg) {
  return { frame: { avg, p95: avg + 1, max: avg + 5 }, frames: 500, seconds: 6, fps: { avg: 100, low_1pct: 80 } };
}

test("median frame time resists outliers and the limit is inclusive", () => {
  const scene = (...times) => ({ shader: "sky", runs: times.map(sample) });
  const a = scene(10, 100, 10);
  const b = scene(12, 10);
  assert.deepEqual(timing(a, b, 10), { avg: [10, 11], p95: [11, 12], change: 10, sameDrawn: null, passed: true });
  assert.equal(timing(a, b, 9).passed, false);
  assert.throws(() => timing(a, { ...b, shader: "plain" }, 10), /shading/);
  assert.throws(() => checkSample({ ...sample(1), seconds: 2 }, "grid"), /incomplete/);
  assert.throws(() => checkSample(sample(NaN), "grid"), /incomplete/);
});

test("a timing tells whether both runs drew the same lights, where both say", () => {
  const scene = (drawnSet) => ({ shader: "sky", drawnSet, runs: [sample(10)] });
  assert.equal(timing(scene("1"), scene("1"), 10).sameDrawn, true);
  assert.equal(timing(scene("1"), scene("2"), 10).sameDrawn, false);
  assert.equal(timing(scene("1"), scene(undefined), 10).sameDrawn, null);
});

function pair(changes = []) {
  const bytes = Buffer.alloc(100 * 100 * 3);
  for (const [pixel, level] of changes) {
    bytes[pixel * 3] = level;
  }
  return [1, 2].map(() => ({ bytes: Buffer.from(bytes), channels: 3, width: 100, height: 100 }));
}

test("only sparse one-level rounding noise passes", () => {
  const check = (changes) => visual("glass-half", pair(), pair(changes)).passed;
  assert.ok(check([]));
  assert.ok(check([[0, 1]]));
  assert.ok(!check([[0, 1], [1, 1]]));
  assert.ok(!check([[9999, 2]]));
});

test("the thinned stress base allows the rounding fresh runs of one build show", () => {
  const { rounding } = STRESS_SCENES.thinned;
  const apart = (count) => pair([...Array(count).keys()].map((pixel) => [pixel, 1]));
  const allowed = Math.floor(100 * 100 * rounding);
  assert.ok(allowed > 1 && !visual("thinned-half", pair(), apart(allowed)).passed);
  assert.ok(visual("thinned-half", pair(), apart(allowed), STRESS_SCENES.thinned).passed);
  assert.ok(!visual("thinned-half", pair(), apart(allowed + 1), STRESS_SCENES.thinned).passed);
});

test("a scene's sky is reported separately and changes on the lit floor still fail", () => {
  const row = visual("split-full", pair(), pair([[0, 10]]), SCENES.split);
  assert.equal(row.sky, 1);
  assert.equal(row.changed, 0);
  assert.ok(row.passed);
  assert.ok(!visual("split-full", pair(), pair([[5000, 10]]), SCENES.split).passed);
  assert.equal(visual("own-full", pair(), pair([[0, 10]]), SCENES.own).sky, 1);
  assert.ok(!visual("glass-full", pair(), pair([[0, 10]]), SCENES.glass).passed);
});

test("unstable or resized captures are invalid", () => {
  const frames = pair();
  frames[0].bytes[1] = 100;
  assert.throws(() => visual("each-half", pair(), frames), /unstable/);
  frames[0].width++;
  assert.throws(() => visual("each-half", frames, pair()), /incompatible/);
});
