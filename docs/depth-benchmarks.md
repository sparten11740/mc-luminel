# Benchmarking the depth renderer

Compare two revisions on the same machine. The harness captures the same views at full and half light
detail and times 13 workloads, or 2 in a stress run. It records startup separately. The comparison runs
offline.

## Before you start

**Each capture deletes and recreates the dev client's `luminel-test` world.** Reserve that world for the
harness. Close the dev client and empty its `run/mods` folder before you start.

- Use Node 24, a working Gradle dev client and a visible OpenGL display. On Windows, install Git for Windows
  so the runner can use its shell. Run the commands from the repository root.
- Pick a Minecraft version and loader with Blockpilot and the split pipelines (1.21.11 or later).
  The harness launches the client with the project's pinned Blockpilot release.
- Use clean checkouts so the recorded Git revision identifies the code. Keep the harness and Blockpilot
  versions, GPU, driver, display scale, power mode and resource packs the same.
- The harness sizes the window to 1920 by 1080 pixels, whatever the display scale, unless you pass `--window`. You
  need a screen bigger than that, because the title bar has to fit too. On a smaller screen the window comes out
  smaller. A stress run stops then, and so does a run with `--window`. The comparison refuses runs of different sizes.
- On a shared machine, book the GPU for each launch. Let the machine settle, pause other builds and GPU
  work, keep the window on the same display and leave the controls alone.

## Capture two runs

On the reference revision, run

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/depth-before --samples 3
```

On the revision you're testing, capture the same node and compare the two folders.

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/depth-after --samples 3
node tools/compare-depth.mjs build/depth-before build/depth-after --html build/depth.html --json build/depth.json
```

Choose fresh output paths each time. If you switch checkouts or run `gradlew clean`, keep the first
capture somewhere safe and adjust the paths. A complete capture holds 36 PNGs (8 for a stress run) and a final
`run.json`.

A capture from before the own-face pictures won't compare with a newer one, not even with `--visual-only`. To compare
against an older reference, check it out in a worktree and cherry-pick the depth-run commits "time a dense lit base
in a stress depth run", "size the depth run's window in pixels" and "photograph light blocks' own faces in the depth
run". Then capture it there.

Both report flags are optional. Open the standalone HTML file locally, select a view and drag the slider
to compare the images. The JSON file gives you the measurements and verdicts without the pictures.

For screenshots alone, use `--samples 0` on both captures and compare them with

```sh
node tools/compare-depth.mjs build/depth-before build/depth-after --visual-only --html build/visual.html
```

## Other light details and window sizes

A run captures full and half light detail. Pass `--detail` to pick others, and `--window` for another size in pixels.
This times all four at 1440p.

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/depth-1440 --samples 3 \
  --window 2560x1440 --detail full,half,third,quarter
```

The log prints a line per workload and detail, such as `strips-third  pass 0.41 ms`. `run.json` holds the same number
as `timings["strips-third"].gpu`. Both flags work with `--stress` and `--foliage` too. The comparison takes two runs
only if they have the same details and window.

Add `--foliage` to time a field of ferns and flowers instead: lots of small surfaces, seen low across the field.

## Stress run

Add `--stress` to time a dense lit base instead. It places about 550 lights from the built-in pack around the
camera, more than the 256 a frame draws, and the far pixels get shaded light by light. The run times the base at both
resolutions. Which 256 lights get drawn can change from run to run, and the comparison tells you when two runs drew
different ones. For the pictures, the run first removes the wall and the outer ring of cells. That leaves 253 lights,
and every one of them is drawn. It photographs that base lit and in the game's light alone. Compare two stress runs
the same way.

```sh
node tools/playtest.mjs --node 1.21.11-neoforge --depth-run build/stress-before --samples 3 --stress
```

Add `--cells` or `--ownskip` to also run the base with `luminel:zcells` or `luminel:ownskip` off and on. The run
times both off, on, on, off, twice, at each resolution. With `--ownskip`, the GPU first warms for three minutes. Then
the run compares paused pictures off and on, pixel by pixel. With `--ownskip`, it compares them again with entities
hung on lamps. It writes `cells.txt` or `ownskip.txt`. It fails if any picture differs, or if too few pixels hold
still to compare, but saves `run.json` first. Both settings run the same shader, so for a decision, also compare
against a build of the commit before.

## Interpret the results

### Frame times

Each sample lasts six seconds. The workloads cover an idle view, grids of 1, 16, 64 and 256 lights, and
the sky and stand-in paths in a 16-light strip room. Each lit workload runs at both light details
with shadows. Three samples per workload is the default. Use `--samples 1` for a quick check.

A workload fails if the median of its samples' mean frame times rises by **more than 10%**. Set a different
budget with `--max-slowdown PERCENT`. For close results repeat in reverse order (A, B, B, A).
Check the median of the per-sample p95 values too. A steady mean can hide stutter. Neither p95 nor
startup time affects the verdict.

### Startup

Time to Blockpilot ready includes Gradle and client initialization. When the client logs a shader warm-up,
the report also shows that interval. Compare cold launches with cold launches on the same driver, then
check cached launches separately. Increasing `--samples` repeats measurements inside one launch.

Warm-up includes submission, compilation, polling and cleanup. The unrounded interval is an upper bound
on compiler time. The log rounds to tenths of a second, so a short warm-up can read as zero. The pipeline
timer stops before the reload barrier. When reading separate 1.21.1 logs, remember that its loader waits
at the barrier before checking completion, so that time includes the wait.

### Visuals

At both resolutions, check the distant split surfaces, the light blocks' own faces, unlit room, sky, strips,
per-light shading, slab, lectern and glass. Each pair of consecutive paused captures within a run must match exactly.
The lit room must also differ visibly from the unlit room.

Across revisions, at most **0.01%** of assessed pixels may differ, each by at most **one level per RGB
channel**. The thinned stress base allows **0.02%**, because two fresh runs of the same build already differ on up
to 0.011% of its pixels. The sky moves in the split and own-face views, so the report shows their top four ninths
separately and leaves them out of the verdict. The cutoff and rounding tolerance were checked on an Apple M1 Max.

## Exit codes

| Code | Meaning |
| --- | --- |
| 0 | All requested checks passed. |
| 1 | At least one threshold failed. |
| 2 | The comparison could not finish. Check for different nodes, displays, suites or lights placed, incomplete captures or unstable images. Timing needs matching positive sample counts. |

Run `node --test tools/compare-depth.test.mjs` for the offline tests. Live GPU captures are manual.
