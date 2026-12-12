# Benchmarking the depth renderer

Use the same machine, GPU, driver, display scale, power mode and resource packs for both runs. Close other GPU-heavy
apps and let the machine settle. Use a clean checkout for each revision so the recorded Git HEAD identifies the code.
Keep the benchmark code and Blockpilot version the same. Save the first run outside `build` if you plan to run
`gradlew clean` between revisions.

On a shared machine, use its GPU queue for every client launch. Keep other builds and clients out of the
measurement window. For close results alternate the two revisions (A, B, A, B) and compare both pairs.

## Capture two runs

Run from the repo root with Node 24, a working Gradle dev client and a visible OpenGL display. The playtest harness
uses Unix commands. Pick a Blockpilot-enabled version and loader with the split shaders (Minecraft 1.21.11 or later).
The example below was tested on macOS. The harness launches the client with the project's Blockpilot release.

**Close the dev client and reserve its `luminel-test` world for the harness.** Each run deletes and recreates that
world. Leave the node's `run/mods` empty. Keep the window on the same display and leave the controls alone.

On the reference revision run

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/depth-before --samples 3
```

After applying the change run

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/depth-after --samples 3
node tools/compare-depth.mjs build/depth-before build/depth-after --html build/depth.html --json build/depth.json
```

Choose new paths each time. A completed capture contains 32 PNGs and a final `run.json`. The two report flags are
optional. Open the standalone HTML file locally, select a view and move the slider to inspect the two images.
The JSON report contains the measurements and verdicts without the images. Comparisons work offline.

For screenshots alone use `--samples 0` on both captures, then run

```sh
node tools/compare-depth.mjs build/depth-before build/depth-after --visual-only --html build/visual.html
```

## Interpret the results

- **Frame times.** Each sample lasts six seconds. The 13 workloads cover an idle view, grids of 1, 16, 64 and
  256 lights, and the sky and stand-in paths in a 16-light strip room. All lit workloads run at full and half
  lighting resolution with shadows. The default is three samples per workload. Use `--samples 1` for a quick
  check. Single samples can be noisy. Repeat a flagged result with the revision order reversed.
- **Threshold.** The comparison flags any workload whose median average frame time rises by more than 10%.
  Set a different budget with `--max-slowdown PERCENT`. Inspect the median of the per-sample p95 values for stutter.
  The p95 and startup figures are informational.
- **Startup.** Launch to Blockpilot ready includes Gradle work and client initialization. Only clients that log
  Luminel's ahead-of-time shader compilation provide a separate warm-up duration. This elapsed time includes
  submission, compilation, polling and cleanup. The unrounded interval gives an upper bound on compiler time.
  The log rounds to tenths of a second, so a short warm-up can read as zero. The pipeline timer stops before the
  reload barrier. The separate 1.21.1 loader waits at that barrier before checking completion, so its log includes
  the wait. Compare cold launches with cold launches on the same driver. Increasing `--samples` repeats frame
  measurements within one launch.
- **Visuals.** Both lighting resolutions cover the distant split surfaces, unlit room, sky, strips, per-light
  shading, slab, lectern and glass. Two consecutive paused captures must match exactly within each run. The lit
  room must also differ visibly from the unlit room. Across runs, at most 0.01% of assessed pixels may differ,
  by at most one level per RGB channel. The split view reports the moving sky in the top four ninths separately
  and excludes it from the verdict. The cutoff and rounding tolerance were checked on an Apple M1 Max.

Exit code 0 means all requested checks passed, 1 means a threshold failed and 2 means the comparison could
not complete. Incompatible displays, different nodes, incomplete runs and unstable images invalidate a comparison.
Timing comparisons require matching positive sample counts. Run the offline tests with
`node --test tools/compare-depth.test.mjs`. Live GPU captures are manual.
