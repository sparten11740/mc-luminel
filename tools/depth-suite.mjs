// The workloads a complete depth run must contain. Capture and offline comparisons use the same definitions.
export const MODES = ["full", "half"];
export const GRIDS = [1, 16, 64, 256];
export const SECONDS = 6;
export const SCENES = {
  split: { lights: 4, shader: "stand-in per light split" },
  unlit: { lights: 0, shader: null },
  sky: { lights: 16, shader: "sky", timed: true },
  strips: { lights: 16, shader: "stand-in", timed: true },
  each: { lights: 16, shader: "stand-in per light" },
  slab: { lights: 16, shader: "stand-in" },
  lectern: { lights: 16, shader: "stand-in" },
  glass: { lights: 16, shader: "stand-in" },
};

export function checkSample({ frames, fps, frame, seconds }, key) {
  const values = [frames, fps.avg, frame.avg, frame.p95, frame.max, seconds];
  if (!values.every((n) => n > 0 && Number.isFinite(n)) || seconds < SECONDS - 0.25 || !Number.isFinite(fps.low_1pct)) {
    throw new Error(`incomplete sample for ${key}`);
  }
}
