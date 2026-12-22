// The play tests' run: how it plays, as its options set it, what its checks found, and the client's log.
import { existsSync, readFileSync } from "node:fs";
import { join } from "node:path";
import { runDir } from "../nodes.mjs";
import { setupOn } from "../renderers.mjs";

/** The setup of a run under no renderer or shader pack. */
export const PLAIN = "plain";

/**
 * How this run plays: the folder lit scenes are photographed into (or null), its setup of tools/renderers.mjs, the
 * other mods it brings, the graphics settings it asks for, and whether the shadows of Sable's ships, the game's
 * fog on the lights, the surface grid, block faces' own normals and the sky's light yielding to the lights are on or
 * off, and which pixels our renderer shades (luminel:detail).
 */
export const RUN = {
  shots: null, setup: PLAIN, mods: [], graphics: [], shipShadows: "on", gameFog: "on", surfaceGrid: "on",
  faceNormals: "on", detail: "auto", moonYield: "on", graphicsApi: null,
};

/** The step setting the light detail of that name: Blockpilot keeps the word full, so the command takes whole. */
export function detailStep(detail) {
  return `luminel:detail ${detail === "full" ? "whole" : detail}`;
}

/** The backend drawing inside a shader pack that declares Luminel's contract (docs/shader-packs.md). */
export const INSIDE_PACK = "shaderpack";

/** Luminel's own renderer, whose visibility volumes alone tint light through glass. */
export const OWN_RENDERER = "depth";

/** How long a world may take to be made, joined or left, in seconds. */
export const WORLD_SECONDS = 120;

/** What failed and what was skipped, as printed; the harness puts the node before each once the node is played. */
export const failures = [];
export const skipped = [];

/** Records a check's outcome and prints it, with what was seen. */
export function expect(held, what, seen = "") {
  console.log(`  ${held ? "ok  " : "FAIL"} ${what}${seen ? `: ${seen}` : ""}`);
  if (!held) {
    failures.push(what);
  }
}

/** Records a check that could not play its part here and why, which is not a failure. */
export function skip(what, why, seen = "") {
  console.log(`  skip ${what}: skipped: ${why}${seen ? ` (${seen})` : ""}`);
  skipped.push(`${what}: ${why}`);
}

/** A check finding no backend available: skipped under a renderer or pack, failed in a plain run, where all draw. */
export function noBackend(check, status) {
  const seen = `backend ${status.backend}, drawing ${status.drawing}, available none`;
  if (RUN.setup === PLAIN) {
    expect(false, `${check}: a backend is available in a plain run, as every tree's renderer is`, seen);
  } else {
    skip(check, "no backend draws here", seen);
  }
}

/** Whether the run's shader pack, if any, blooms a light's pool past its edge, as tools/renderers.mjs says of it. */
export function packBlooms(node) {
  return setupOn(RUN.setup, node).pack?.blooms !== false;
}

/** The lines of the node's client's log so far, none where there is no log. */
export function logLines(node) {
  const log = join(runDir(node), "logs", "latest.log");
  return existsSync(log) ? readFileSync(log, "utf8").split("\n") : [];
}

/** How far the client's log runs now, for {@link loggedSince}. */
export function logMark(node) {
  return logLines(node).join("\n").length;
}

/** The lines the client has logged since the mark was taken. */
export function loggedSince(node, mark) {
  return logLines(node).join("\n").slice(mark).split("\n");
}
