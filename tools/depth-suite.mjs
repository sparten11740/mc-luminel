// The workloads a complete depth run must contain. Capture and offline comparisons use the same definitions.
export const MODES = ["full", "half"];
// Every light detail a run may time instead (--detail), and how many pixels apart each shades.
export const SPACINGS = { full: 1, half: 2, third: 3, quarter: 4 };
export const GRIDS = [1, 16, 64, 256];
export const SECONDS = 6;
// sky: the top four ninths show the sky, which moves from run to run. own: light blocks with lights standing in,
// lit by plain lights near the camera and past where the grid's light fades, shaded light by light.
export const SCENES = {
  split: { lights: 4, shader: "stand-in per light split", sky: true },
  own: { lights: 11, shader: "stand-in per light", sky: true },
  unlit: { lights: 0, shader: null },
  sky: { lights: 16, shader: "sky", timed: true },
  strips: { lights: 16, shader: "stand-in", timed: true },
  each: { lights: 16, shader: "stand-in per light" },
  slab: { lights: 16, shader: "stand-in" },
  lectern: { lights: 16, shader: "stand-in" },
  glass: { lights: 16, shader: "stand-in" },
};

// The share of a picture's pixels that may differ by a level between two runs, since fresh runs round some sums apart.
export const ROUNDING = 1 / 10000;

// The stress run's scenes (--stress). The dense base of tools/playtest/stress.mjs is only timed, because which of its
// lights draw varies. It's photographed thinned to 253 lights (36 cells of 7 and the one over the camera), lit and in
// the game's light alone. The thinned pictures allow twice the usual rounding.
export const STRESS_SCENES = {
  vanilla: { lights: 0, shader: null },
  stress: { lights: 256, shader: "stand-in per light split", timed: true, photographed: false },
  thinned: { lights: 253, shader: "stand-in per light split", rounding: 2 / 10000 },
};

// The foliage run's scenes (--foliage): the field of tools/playtest/foliage.mjs, in the game's light alone, then lit.
export const FOLIAGE_SCENES = {
  dark: { lights: 0, shader: null },
  foliage: { lights: 16, shader: "sky", timed: true },
};

/** What a run of its suite holds: the scenes it photographs, and the grids it times beside them, idle first. */
export function suiteOf(run) {
  return {
    stress: { scenes: STRESS_SCENES, grids: [], contrast: ["vanilla", "thinned"] },
    foliage: { scenes: FOLIAGE_SCENES, grids: [], contrast: ["dark", "foliage"] },
  }[run.suite] ?? { scenes: SCENES, grids: GRIDS, contrast: ["unlit", "strips"] };
}

export function checkSample({ frames, fps, frame, seconds }, key) {
  const values = [frames, fps.avg, frame.avg, frame.p95, frame.max, seconds];
  if (!values.every((n) => n > 0 && Number.isFinite(n)) || seconds < SECONDS - 0.25 || !Number.isFinite(fps.low_1pct)) {
    throw new Error(`incomplete sample for ${key}`);
  }
}
