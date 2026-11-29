#!/usr/bin/env node
// The renderers, shader packs and other mods Luminel is played under, each pinned to a Modrinth build by version id
// and SHA-1 (mods per node, packs once). A setup is `sodium`, `embeddium`, `iris` (Iris with the Sodium it requires,
// shaders off), `iris:<pack>`, or `iris:<pack>+luminel`, a pinned pack's copy patched by Luminel for Shader Packs.
//
//   node tools/renderers.mjs [--list] [--check] [--fetch [<pack>...]] [--clear <node>...]
//
// --list (the default) prints every setup and the builds it brings on each node, then the other mods. --check asks
// Modrinth whether every pin exists, is for its node's game version and loader, and has the SHA-1 pinned. --fetch
// downloads every pinned file, or only the packs named, into build/renderers. --clear takes out of a node's run folder
// whatever a renderer run left there.
//
// tools/playtest.mjs uses prepareRenderer and clearRenderer: files are checked against Modrinth before every use and
// copied into the run folder, with every file and setting noted in run/renderers.json so clearing undoes them all.
import { createHash } from "node:crypto";
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { basename, dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { downloadTo, loaderOf, nodeProperties, nodes, packsDevJarOf, ROOT, runDir } from "./nodes.mjs";

// Where pinned files are kept once downloaded, each under its version id.
const CACHE = join(ROOT, "build", "renderers");
// Modrinth asks every client to name itself.
const MODRINTH = "https://api.modrinth.com/v2";
const USER_AGENT = "luminel-tools/renderers.mjs (github.com/sparten11740/mc-luminel)";
// In the run folder, naming what a renderer run copied and changed.
const MANIFEST = "renderers.json";
// NeoForge's development validation layer, which crashes Sodium.
const VALIDATION_LAYER = "enableB3DValidationLayer";
// NeoForge's early loading window, which finds no monitor while the display sleeps and hangs on a dialog.
const EARLY_WINDOW = "earlyWindowControl";
// The options every play run sets in options.txt: the game's cap on frames while no one plays the window (30 a second
// after a minute without real input, 10 after ten) held off, so a long run's frames come as its first did.
const PLAY_OPTIONS = { inactivityFpsLimit: '"minimized"' };
// The graphics settings a run can ask for, each as the lines of options.txt that turn it on: Fabulous graphics is
// the graphics mode on 1.21.1 and improved transparency from 1.21.11, which a preset would otherwise set; Vulkan is
// there from 26.2; Semi Blocking and Fully Blocking chunk updates have the game build a section the player changed,
// and every section near the camera, at once (prioritizeChunkUpdates; Sodium passes over it).
export const GRAPHICS = {
  fabulous: { graphicsMode: "2", graphicsPreset: '"custom"', improvedTransparency: "true" },
  vulkan: { preferredGraphicsBackend: '"vulkan"' },
  semiblocking: { prioritizeChunkUpdates: "1" },
  blocking: { prioritizeChunkUpdates: "2" },
};

// The mods by Modrinth project, a build per node as [version id, version, SHA-1]. Sodium's are the builds Iris
// requires on each node, but for 26.3 NeoForge, which has a beta of Sodium and no Iris (docs/checks.md).
const MODS = {
  sodium: {
    name: "Sodium",
    builds: {
      "1.21.1-fabric": ["SMxNOGZ6", "0.8.13", "003c114c85ca88ef3362e018deb6aca0c682d6a1"],
      "1.21.1-neoforge": ["uMOpc5uV", "0.8.13", "1757289be21ed18db5b0d90703fa3db1b2de5693"],
      "1.21.11-fabric": ["rkdTcxoT", "0.8.14", "4a8733fe544168068d12fa94b2ab03e6c0c7bf91"],
      "1.21.11-neoforge": ["sC6wj32u", "0.8.14", "de0cd8d51567dc64ccce584ab43e59db6116679e"],
      "26.1.2-fabric": ["tZQ3jqnf", "0.9.2", "d107b02081262e243e80559192a2de86007155d6"],
      "26.1.2-neoforge": ["zg4YQ9EL", "0.9.2", "e03e21bf6553fc517241d59c2c116b8e5cc882f8"],
      "26.2-fabric": ["xJZxADzI", "0.9.2", "62a70961a5b3e06938e06ab5f2dc4c5a51cf3323"],
      "26.2-neoforge": ["DmnNKsfS", "0.9.2", "e0a7838c8f733fecf0f2cb729e3439f70c21809f"],
      "26.3-fabric": ["bAZQdGpg", "0.9.2", "9acfe851e36f4fb27d7c5baa224e8bd4e0334283"],
      "26.3-neoforge": ["CT6qQx01", "0.9.3-beta.5", "bf3860fda533ae409116f3303c139cd91cb77fa3"],
    },
  },
  iris: {
    name: "Iris",
    builds: {
      "1.21.1-fabric": ["bAo1Qhte", "1.8.14-beta.1", "6776c0340845887477bfa463acc736ce7fcb6de5"],
      "1.21.1-neoforge": ["KduFYu4t", "1.8.14-beta.1", "1bd129cf7bce65d6b1c0543045f0620c98a0f885"],
      "1.21.11-fabric": ["ka9PDlsN", "1.10.8", "acfbe6d065b6c35d85c14da04d35e073363f3acf"],
      "1.21.11-neoforge": ["6zJsI0eO", "1.10.8", "c9a291081c4fba35397e1b30d9b77fc2bffc198c"],
      "26.1.2-fabric": ["sZbVsl2Q", "1.11.4", "6a345caf8850e38dccd076f984cf02d6ec39ed83"],
      "26.1.2-neoforge": ["qE5Y7GrZ", "1.11.4", "15ac52fe7b35c66bb799f0f13021f549bf302c3c"],
      "26.2-fabric": ["gxZWWnKH", "1.11.4", "bd0b24731a94b8fe164531e6345718d30ab08ed2"],
      "26.2-neoforge": ["k55HdONq", "1.11.4", "decfbe06505849620da8f1381c88af1e122ecdd3"],
      "26.3-fabric": ["vTN4NRGW", "1.11.7", "fa03640ba1e4ef2f7ae3619c6373a06e46d0ba2c"],
    },
  },
  embeddium: {
    name: "Embeddium",
    builds: {
      "1.21.1-neoforge": ["J7b96IEd", "1.0.15", "56063839172a000d079272794bad366f2ad4cbbd"],
    },
  },
};

// The other mods a run may bring beside any setup, pinned alike, with the mods each carries inside it, which a run may
// not bring beside it: Sable carries its own Veil. Veil 4.4.2 is the last of 4.4, the first with spot lights of its
// own; Create 6.0.10 is what the contraption check builds with; Distant Horizons has a shader pack build its
// programs for distant terrain too.
const OTHER_MODS = {
  create: {
    name: "Create",
    builds: {
      "1.21.1-neoforge": ["UjX6dr61", "6.0.10", "0e97e49837bed766e6f28a4c95b04885d6acc353"],
    },
  },
  distanthorizons: {
    name: "Distant Horizons",
    builds: {
      "1.21.11-neoforge": ["oNqCUHFk", "3.3.3-1.21.11", "4f9a777741b064442e8f9dbea561aaf8bcc7d759"],
    },
  },
  sable: {
    name: "Sable",
    carries: ["veil"],
    builds: {
      "1.21.1-neoforge": ["fg9dTRz9", "2.0.6", "cf46f7e8c1511f170abcdbee739944f0540549bf"],
    },
  },
  veil: {
    name: "Veil",
    builds: {
      "1.21.1-fabric": ["2u2pRGbA", "4.4.2", "1f409a4b618042c951253fb1091e3763027ba1c3"],
      "1.21.1-neoforge": ["lqnq1zbg", "4.4.2", "2d915634e13b2c5c78c0495faa81a69d706e0800"],
    },
  },
};

// The shader packs by setup name: Modrinth project and one build for every game version, as [version id, version,
// SHA-1]. Sildur's Vibrant High is its middle strength.
const PACKS = {
  complementary: { project: "complementary-reimagined", name: "Complementary Reimagined",
    build: ["Bqen1mJX", "r5.9.3", "838139b54cddb56b2e83cd260d8efd960ac536d6"] },
  bsl: { project: "bsl-shaders", name: "BSL",
    build: ["Y68yiql9", "10.1.8", "e89818c8827d0131c102fb480c3c3446624db0df"] },
  photon: { project: "photon-shader", name: "Photon",
    build: ["BnGklH5y", "v1.4", "96c7730f5891a42e39bbf1f0f5a98fa99628a7fe"] },
  sildurs: { project: "sildurs-vibrant-shaders", name: "Sildur's Vibrant High",
    build: ["U71uLBqm", "2.02", "8ed755ae1397c9c17869a74cba8f529cb8eab7be"] },
  makeup: { project: "makeup-ultra-fast-shaders", name: "MakeUp Ultra Fast",
    build: ["t4YRxQug", "9.6", "e2a930f1ffb7ca6a56cf466c13c9e36193425a38"] },
};

// The shader packs kept in this repository, copied into the run as they are.
const LOCAL_PACKS = {
  "luminel-test": { name: "Luminel's test pack", folder: join(ROOT, "testpacks", "luminel-test") },
};

// The pinned packs Luminel for Shader Packs patches, for iris:<pack>+luminel: the options written for the copy, and
// whether the pack's bloom carries a light's pool past its edge (the bloom check is skipped where not). Photon runs
// on macOS only with these four off: SH_SKYLIGHT needs compute shaders, and shadows take more samplers than allowed.
// BSL fogs the edge of what the game draws in the overworld only with its far vanilla fog set to 3, which the fog
// check's far look needs.
const PATCHED = {
  photon: {
    options: { SHADOW: "false", CLOUD_SHADOWS: "false", SHADOW_COLOR: "false", SH_SKYLIGHT: "false" },
    blooms: false,
  },
  makeup: { options: {}, blooms: false },
  bsl: { options: { FAR_VANILLA_FOG: "3" }, blooms: false },
};
// What a setup's pack name adds for the patched copy, and what the copy's name adds to the zip's (as PackCopies).
const PATCHED_SETUP = "+luminel";
const PATCHED_COPY = " + Luminel";

function pinned([id, version, sha1], name, project) {
  return { id, version, sha1, project, name: `${name} ${version}` };
}

/** Every mod pinned, as [node, build]. */
function modPins() {
  return Object.entries({ ...MODS, ...OTHER_MODS }).flatMap(([project, mod]) => Object.entries(mod.builds)
    .map(([node, build]) => [node, pinned(build, mod.name, project)]));
}

/** Every shader pack pinned, as [null, build]: a pack serves every node. */
function packPins() {
  return Object.values(PACKS).map((pack) => [null, pinned(pack.build, pack.name, pack.project)]);
}

/** The setups there are, by name. */
export function setups() {
  const packs = [...Object.keys(PACKS), ...Object.keys(PATCHED).map((pack) => `${pack}${PATCHED_SETUP}`),
    ...Object.keys(LOCAL_PACKS)];
  return ["sodium", "embeddium", "iris", ...packs.map((pack) => `iris:${pack}`)];
}

/** A setup's shader pack by name: a pinned build, a folder kept here, null for none, or undefined if unknown. */
function packNamed(name) {
  if (name === undefined) {
    return null;
  }
  if (LOCAL_PACKS[name]) {
    return LOCAL_PACKS[name];
  }
  const base = name.endsWith(PATCHED_SETUP) ? name.slice(0, -PATCHED_SETUP.length) : name;
  const patched = base === name ? null : PATCHED[base];
  if (!PACKS[base] || patched === undefined) {
    return undefined;
  }
  return { ...pinned(PACKS[base].build, PACKS[base].name, PACKS[base].project), patched, blooms: patched?.blooms };
}

/** Luminel for Shader Packs' dev jar for a node's loader, built here rather than pinned, with the held patches. */
function packsJar(node) {
  return { name: "Luminel for Shader Packs", file: packsDevJarOf(loaderOf(node)) };
}

/** A setup on a node: the mods it brings and its shader pack or null; or a reason it cannot run there. */
export function setupOn(setup, node) {
  const [base, packName] = setup.split(":");
  const modIds = base === "iris" ? ["sodium", "iris"] : [base];
  const pack = packNamed(packName);
  if (!MODS[base] || pack === undefined || (base !== "iris" && pack)) {
    return { reason: `no setup ${setup}: the setups are ${setups().join(", ")}` };
  }
  const missing = modIds.filter((mod) => !MODS[mod].builds[node]);
  if (missing.length) {
    return { reason: `${missing.map((mod) => MODS[mod].name).join(" and ")} has no build pinned for ${node}` };
  }
  const mods = modIds.map((mod) => pinned(MODS[mod].builds[node], MODS[mod].name, mod));
  return { mods: pack?.patched ? [...mods, packsJar(node)] : mods, pack };
}

/** Other mods by their names on a node: their pinned builds; or a reason one cannot run there. */
export function otherModsOn(names, node) {
  const unknown = names.filter((name) => !OTHER_MODS[name]);
  if (unknown.length) {
    return { reason: `no other mod ${unknown.join(", ")}: the others are ${Object.keys(OTHER_MODS).join(", ")}` };
  }
  const missing = names.filter((name) => !OTHER_MODS[name].builds[node]);
  if (missing.length) {
    return { reason: `${missing.map((name) => OTHER_MODS[name].name).join(" and ")} has no build pinned for ${node}` };
  }
  const carrier = names.find((name) => OTHER_MODS[name].carries?.some((carried) => names.includes(carried)));
  if (carrier) {
    const carried = OTHER_MODS[carrier].carries.map((name) => OTHER_MODS[name].name).join(", ");
    return { reason: `${OTHER_MODS[carrier].name} carries its own ${carried}: bring one or the other` };
  }
  return { mods: names.map((name) => pinned(OTHER_MODS[name].builds[node], OTHER_MODS[name].name, name)) };
}

// --- Modrinth and the cache ------------------------------------------------------------------------------------------

async function modrinth(path) {
  const response = await fetch(`${MODRINTH}${path}`, { headers: { "User-Agent": USER_AGENT } });
  if (!response.ok) {
    throw new Error(`Modrinth answered ${response.status} for ${path}`);
  }
  return response.json();
}

function hashesOf(file) {
  const bytes = readFileSync(file);
  const digest = (algorithm) => createHash(algorithm).update(bytes).digest("hex");
  return { sha1: digest("sha1"), sha512: digest("sha512") };
}

function fileWithSha1(version, sha1) {
  return version.files.find((file) => file.hashes.sha1 === sha1) ?? null;
}

/** A pinned build's file in the cache, downloaded once and kept only when both its hashes are Modrinth's. */
async function cached(build) {
  const folder = join(CACHE, build.id);
  const present = existsSync(folder) ? readdirSync(folder).filter((file) => !file.endsWith(".part")) : [];
  if (present.length === 1) {
    return join(folder, present[0]);
  }
  const listed = fileWithSha1(await modrinth(`/version/${build.id}`), build.sha1);
  if (!listed) {
    throw new Error(`${build.name}: Modrinth's version ${build.id} has no file with the SHA-1 pinned`);
  }
  return downloadTo(listed.url, join(folder, listed.filename),
    { headers: { "User-Agent": USER_AGENT }, check: listedBy(listed) });
}

function listedBy(listed) {
  return async (file) => {
    const hashes = hashesOf(file);
    return hashes.sha1 === listed.hashes.sha1 && hashes.sha512 === listed.hashes.sha512 ? null
      : "is not the file Modrinth lists";
  };
}

/**
 * A pinned build's file from the cache, checked before use: its SHA-1 must be the one pinned and name the pinned
 * version on Modrinth, and its SHA-512 match Modrinth's.
 */
async function checkedFile(build) {
  const file = await cached(build);
  const hashes = hashesOf(file);
  const refused = `${build.name}: ${file} is not the file pinned; delete it from the cache to download it again`;
  if (hashes.sha1 !== build.sha1) {
    throw new Error(refused);
  }
  const version = await modrinth(`/version_file/${hashes.sha1}?algorithm=sha1`);
  if (version.id !== build.id || fileWithSha1(version, hashes.sha1)?.hashes.sha512 !== hashes.sha512) {
    throw new Error(`${refused} (Modrinth names it version ${version.id})`);
  }
  return file;
}

// --- The run folder --------------------------------------------------------------------------------------------------

/** What a renderer run left in a node's run folder, or null when it left nothing. */
function manifestOf(node) {
  const file = join(runDir(node), MANIFEST);
  return existsSync(file) ? JSON.parse(readFileSync(file, "utf8")) : null;
}

/** What a run brings, as messages name it: "sodium with sable", "sodium with fabulous graphics". */
export function described(setup, others, graphics = []) {
  return [setup, ...others, graphics.length && `${graphics.join(" and ")} graphics`].filter(Boolean).join(" with ");
}

/** What a renderer run left in a node's run folder, as {@link described} names it, or null when it left nothing. */
export function rendererLeft(node) {
  const manifest = manifestOf(node);
  return manifest ? described(manifest.setup, manifest.mods ?? [], manifest.graphics ?? []) : null;
}

/** Written as the run goes, so a run cut off midway is still undone. */
function writeManifest(node, manifest) {
  writeFileSync(join(runDir(node), MANIFEST), `${JSON.stringify(manifest, null, 2)}\n`);
}

/** Changes a settings file of the run, noting what it held first in the manifest. */
function changeSetting(node, manifest, file, contents) {
  manifest.settings.push({ file, before: existsSync(file) ? readFileSync(file, "utf8") : null });
  writeManifest(node, manifest);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, contents);
}

/** Refuses to replace a file the developer put in the run folder, which clearing would delete. */
function refuseOwn(target) {
  if (existsSync(target)) {
    throw new Error(`${relative(ROOT, target)} is there already, and the run would replace it and then delete it: `
      + "move it out of the run folder first");
  }
}

/** Copies a file or folder into the run, noting it in the manifest first. */
function copyIn(node, manifest, file, folder) {
  const target = join(folder, basename(file));
  refuseOwn(target);
  manifest.copied.push(target);
  writeManifest(node, manifest);
  mkdirSync(folder, { recursive: true });
  cpSync(file, target, { recursive: true });
}

/**
 * The game's options with every run's PLAY_OPTIONS and the graphics settings of GRAPHICS on, every version's keys
 * given, as the game passes over those it does not know.
 */
function withOptions(file, graphics) {
  const set = Object.assign({ ...PLAY_OPTIONS }, ...graphics.map((setting) => GRAPHICS[setting]));
  const kept = existsSync(file) ? readFileSync(file, "utf8").split("\n")
    .filter((line) => line && !(line.slice(0, line.indexOf(":")) in set)) : [];
  return `${[...kept, ...Object.entries(set).map(([key, value]) => `${key}:${value}`)].join("\n")}\n`;
}

/** A NeoForge settings file with a switch of its off; the one line when there are none yet. */
function switchedOff(file, key) {
  if (!existsSync(file)) {
    return `${key} = false\n`;
  }
  return readFileSync(file, "utf8").replace(new RegExp(`^${key} = true$`, "m"), `${key} = false`);
}

/** A mod's file for a run: a pinned build checked against Modrinth, or a jar built here. */
async function modFile(build) {
  if (!build.file) {
    return checkedFile(build);
  }
  if (!existsSync(build.file)) {
    throw new Error(`${build.name}: no ${relative(ROOT, build.file)}; run ./gradlew :luminel-packs:assemble`);
  }
  return build.file;
}

/**
 * Notes the patched copy the game will write beside a pack in the manifest, so clearing takes it out, and writes its
 * options; returns the copy's name for Iris's settings.
 */
function patchedCopy(node, manifest, pack, patched) {
  const copy = `${basename(pack).replace(/\.zip$/i, "")}${PATCHED_COPY}`;
  const shaderpacks = join(runDir(node), "shaderpacks");
  const options = Object.entries(patched.options).map(([option, value]) => `${option}=${value}\n`).join("");
  refuseOwn(join(shaderpacks, copy));
  manifest.copied.push(join(shaderpacks, copy));
  writeManifest(node, manifest);
  if (options) {
    changeSetting(node, manifest, join(shaderpacks, `${copy}.txt`), options);
  }
  return copy;
}

function jarsIn(node) {
  const mods = join(runDir(node), "mods");
  return existsSync(mods) ? readdirSync(mods).filter((file) => file.endsWith(".jar")) : [];
}

/**
 * Takes out of a node's run folder whatever a renderer run left there. Only once the client has exited, as Iris writes
 * its settings as the game closes.
 */
export function clearRenderer(node) {
  const manifest = manifestOf(node);
  if (!manifest) {
    return false;
  }
  manifest.copied.forEach((file) => rmSync(file, { force: true, recursive: true }));
  for (const { file, before } of manifest.settings.reverse()) {
    if (before === null) {
      rmSync(file, { force: true });
    } else {
      writeFileSync(file, before);
    }
  }
  rmSync(join(runDir(node), MANIFEST));
  return true;
}

/**
 * Puts a setup (or null) and other mods into a node's run folder for its next run, refusing where mods/ already holds
 * a jar of a mod the run brings or carries. Returns what it brought, with the jars mods/ held already.
 */
export async function prepareRenderer(node, setup, others = [], graphics = []) {
  const chosen = setup ? setupOn(setup, node) : { mods: [], pack: null };
  const withOthers = otherModsOn(others, node);
  if (chosen.reason || withOthers.reason) {
    throw new Error(chosen.reason ?? withOthers.reason);
  }
  clearRenderer(node);
  const beside = jarsIn(node);
  const brought = others.flatMap((name) => [name, ...OTHER_MODS[name].carries ?? []]);
  const clashing = beside.filter((jar) => brought.some((name) => new RegExp(`^${name}[-_]`, "i").test(jar)));
  if (clashing.length) {
    throw new Error(`run/mods holds ${clashing.join(", ")} already, beside what the run brings: move it out first`);
  }
  const mods = [...chosen.mods, ...withOthers.mods];
  const files = await Promise.all(mods.map(modFile));
  const manifest = { setup, mods: others, graphics, copied: [], settings: [] };
  const run = runDir(node);
  mkdirSync(run, { recursive: true });
  files.forEach((file) => copyIn(node, manifest, file, join(run, "mods")));
  if (chosen.pack) {
    const pack = chosen.pack.folder ?? await checkedFile(chosen.pack);
    copyIn(node, manifest, pack, join(run, "shaderpacks"));
    const selected = chosen.pack.patched ? patchedCopy(node, manifest, pack, chosen.pack.patched) : basename(pack);
    changeSetting(node, manifest, join(run, "config", "iris.properties"),
      `enableShaders=true\nshaderPack=${selected}\n`);
  } else if (chosen.mods.some((mod) => mod.project === "iris")) {
    changeSetting(node, manifest, join(run, "config", "iris.properties"), "enableShaders=false\n");
  }
  if (setup && loaderOf(node) === "neoforge") {
    const settings = join(run, "config", "neoforge-client.toml");
    changeSetting(node, manifest, settings, switchedOff(settings, VALIDATION_LAYER));
  }
  if (loaderOf(node) === "neoforge") {
    const loading = join(run, "config", "fml.toml");
    changeSetting(node, manifest, loading, switchedOff(loading, EARLY_WINDOW));
  }
  const options = join(run, "options.txt");
  changeSetting(node, manifest, options, withOptions(options, graphics));
  return { mods, pack: chosen.pack, beside };
}

// --- The command line ------------------------------------------------------------------------------------------------

/** Prints every setup and what it brings on each node, or why it cannot run there; then the other mods. */
function list() {
  const row = (node, chosen) => console.log(`  ${node.padEnd(17)} ${chosen.reason ?? [...chosen.mods, chosen.pack]
    .filter(Boolean).map((build) => `${build.name} (${build.id ?? relative(ROOT, build.folder ?? build.file)})`)
    .join(", ")}`);
  for (const setup of setups()) {
    console.log(setup);
    nodes().forEach((node) => row(node, setupOn(setup, node)));
  }
  for (const other of Object.keys(OTHER_MODS)) {
    console.log(`--mods ${other}`);
    nodes().forEach((node) => row(node, otherModsOn([other], node)));
  }
}

/** What is wrong with a pin by Modrinth's record of its version and project, or null. */
function pinFault(version, project, build, node) {
  if (version.project_id !== project.id || !fileWithSha1(version, build.sha1)) {
    return `not ${build.project}'s, or no file with the SHA-1 pinned`;
  }
  const minecraft = node && nodeProperties(node).minecraft_version;
  if (node && !version.game_versions.includes(minecraft)) {
    return `not for Minecraft ${minecraft}`;
  }
  return !node || version.loaders.includes(loaderOf(node)) ? null : `not for ${loaderOf(node)}`;
}

function report(what, fault) {
  console.log(`${fault ? "FAIL" : "ok  "} ${what}${fault ? `: ${fault}` : ""}`);
  return !fault;
}

/** Asks Modrinth about every pin; whether every one holds. */
async function check() {
  let held = true;
  for (const [node, build] of [...modPins(), ...packPins()]) {
    const [version, project] = await Promise.all([modrinth(`/version/${build.id}`),
      modrinth(`/project/${build.project}`)]);
    held = report(`${node ? `${node} ` : ""}${build.name}`, pinFault(version, project, build, node)) && held;
  }
  return held;
}

/** Downloads every pinned file into the cache, or only the packs named, checking each against Modrinth. */
async function fetchPinned(packs) {
  const unknown = packs.filter((pack) => !PACKS[pack]);
  if (unknown.length) {
    throw new Error(`no pinned pack ${unknown.join(", ")}: the packs are ${Object.keys(PACKS).join(", ")}`);
  }
  const named = packs.map((pack) => pinned(PACKS[pack].build, PACKS[pack].name, PACKS[pack].project));
  for (const build of packs.length ? named : [...modPins(), ...packPins()].map(([, pin]) => pin)) {
    console.log(`  ${build.name}: ${await checkedFile(build)}`);
  }
}

function failed(error) {
  console.error(error.message);
  return 1;
}

async function main() {
  const args = process.argv.slice(2);
  if (args.includes("--clear")) {
    const named = args.filter((arg) => !arg.startsWith("--"));
    named.forEach((node) => console.log(`${node}: ${clearRenderer(node) ? "cleared" : "nothing left to clear"}`));
    return 0;
  }
  if (args.includes("--check")) {
    return (await check()) ? 0 : 1;
  }
  if (args.includes("--fetch")) {
    await fetchPinned(args.filter((arg) => !arg.startsWith("--")));
    return 0;
  }
  list();
  return 0;
}

// Run as a command, not when tools/playtest.mjs imports it.
if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  process.exit(await main().catch(failed));
}
