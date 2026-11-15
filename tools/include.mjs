#!/usr/bin/env node
// Writes the shader-pack include, luminel.glsl (docs/shader-packs.md), from Luminel's own lighting maths, so that a
// light a shader pack draws keeps the falloff, nearest point and facing Luminel's renderer gives it. The renderer's
// shared include (lighting.glsl) marks the parts packs need between the lines `// <shared with luminel.glsl>` and
// `// </shared with luminel.glsl>`; luminel.glsl has as many such pairs, and this copies each part of lighting.glsl
// into its place there, in order, leaving the rest of luminel.glsl as it is written. The jar's copy is the one written;
// the copies beside it (docs/luminel.glsl, the test pack's) are made the same. A unit test of every node's build
// (ShaderPackIncludeTest) fails while any of them differs from what this would write.
//
//   node tools/include.mjs [--check]
//
// --check writes nothing and exits 1 when a file would change.
import { existsSync, readFileSync, writeFileSync } from "node:fs";
import { join, relative } from "node:path";
import { ROOT } from "./nodes.mjs";

// The renderer's lighting maths, and the include packs copy, as the jar holds them.
const RESOURCES = join(ROOT, "luminel", "src", "main", "resources", "assets", "luminel");
const LIGHTING = join(RESOURCES, "shaders", "include", "lighting.glsl");
const INCLUDE = join(RESOURCES, "shaderpack", "luminel.glsl");
// The include's copies beside the jar's: for pack authors reading the docs, and for the test pack Iris loads.
const COPIES = [join(ROOT, "docs", "luminel.glsl"),
  join(ROOT, "testpacks", "luminel-test", "shaders", "lib", "luminel.glsl")];
// The lines a shared part lies between.
const BEGIN = "// <shared with luminel.glsl>";
const END = "// </shared with luminel.glsl>";

/** The parts of a file between each pair of markers, without the markers, in order. */
function sharedParts(text, file) {
  const parts = [];
  const lines = text.split("\n");
  let open = -1;
  lines.forEach((line, at) => {
    if (line === BEGIN && open < 0) {
      open = at;
    } else if (line === END && open >= 0) {
      parts.push(lines.slice(open + 1, at));
      open = -1;
    } else if (line === BEGIN || line === END) {
      throw new Error(`${relative(ROOT, file)}:${at + 1}: ${line} out of turn`);
    }
  });
  if (open >= 0) {
    throw new Error(`${relative(ROOT, file)}:${open + 1}: ${BEGIN} is never closed`);
  }
  return parts;
}

/** The include with each shared part put in its place, in order. */
function generated(include, parts) {
  const lines = include.split("\n");
  const out = [];
  let part = 0;
  let skipping = false;
  for (const line of lines) {
    if (line === END) {
      skipping = false;
    }
    if (!skipping) {
      out.push(line);
    }
    if (line === BEGIN) {
      out.push(...parts[part++]);
      skipping = true;
    }
  }
  return out.join("\n");
}

function main() {
  const check = process.argv.includes("--check");
  const parts = sharedParts(readFileSync(LIGHTING, "utf8"), LIGHTING);
  const include = readFileSync(INCLUDE, "utf8");
  const holes = sharedParts(include, INCLUDE).length;
  if (holes !== parts.length) {
    console.error(`${relative(ROOT, LIGHTING)} shares ${parts.length} parts, but ${relative(ROOT, INCLUDE)} has `
      + `places for ${holes}`);
    return 1;
  }
  const wanted = generated(include, parts);
  const stale = [INCLUDE, ...COPIES].filter((file) => !existsSync(file) || readFileSync(file, "utf8") !== wanted);
  if (check) {
    stale.forEach((file) => console.error(`${relative(ROOT, file)} is not as tools/include.mjs writes it`));
    return stale.length ? 1 : 0;
  }
  stale.forEach((file) => {
    writeFileSync(file, wanted);
    console.log(`wrote ${relative(ROOT, file)}`);
  });
  return 0;
}

process.exit(main());
