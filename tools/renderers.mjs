#!/usr/bin/env node
// The renderers and shader packs Luminel is played under, as players run it beside them: Sodium, Iris and Embeddium,
// and the shader packs Iris runs, each pinned to a build on Modrinth by its version id and its file's SHA-1, per node
// for the mods and once for each pack, which serves every game version, beside the packs kept in this repository (the
// test pack). A setup names what a run brings: `sodium`, `embeddium`, or `iris:<pack>`, Iris with the Sodium build it
// requires and the pack switched on; `iris:<pack>+luminel` brings a pinned pack Luminel for Shader Packs patches, with
// that jar, and switches on the patched copy it writes beside the pack as the client starts. Other mods Luminel works
// with are pinned the same way, per node, for a run to bring beside any setup: Sable, whose ships carry lights, and
// Veil, whose lights draw Luminel's.
//
//   node tools/renderers.mjs [--list] [--check] [--fetch [<pack>...]] [--clear <node>...]
//
// --list (the default) prints every setup and the builds it brings on each node, then the other mods. --check asks
// Modrinth about every pin: that the version exists and is for the node's game version and loader, and that its file
// has the SHA-1 pinned. --fetch downloads every pinned file into the cache, build/renderers, checking each, or only the
// packs named (photon makeup, the releases Luminel for Shader Packs' patches are for, which its unit tests patch
// there). --clear takes out of a node's run folder whatever a renderer run left there, as the next run would anyway.
//
// tools/playtest.mjs --renderer <setup> plays a node under a setup, and --mods <mod,...> with other mods, through
// prepareRenderer and clearRenderer: each file is downloaded into the cache once, and before every use checked against
// Modrinth (the file's SHA-1 must name the pinned version, and its SHA-512 match Modrinth's), then copied into the
// node's run folder: the mods into mods/, the pack into shaderpacks/, and Iris's settings (config/iris.properties)
// written to switch the pack on; on NeoForge, under a setup, the development validation layer, which crashes Sodium,
// is switched off in config/neoforge-client.toml. A manifest in the run folder (renderers.json) names every file copied
// and every setting changed, and clearRenderer removes the one and puts the other back, so no later run is tainted by a
// jar left behind; it runs before every run as well, in case one before it died midway.
import { createHash } from "node:crypto";
import { cpSync, existsSync, mkdirSync, readdirSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { basename, dirname, join, relative, resolve } from "node:path";
import { fileURLToPath } from "node:url";
import { downloadTo, loaderOf, nodeProperties, nodes, packsJarOf, ROOT, runDir } from "./nodes.mjs";

// Where pinned files are kept once downloaded, each under its version id; outside git, as build/ is.
const CACHE = join(ROOT, "build", "renderers");
// Modrinth's API, and how the tools name themselves to it, as it asks every client to.
const MODRINTH = "https://api.modrinth.com/v2";
const USER_AGENT = "luminel-tools/renderers.mjs (github.com/sparten11740/mc-luminel)";
// The manifest of a renderer run, in the run folder, naming what it copied and changed.
const MANIFEST = "renderers.json";
// NeoForge's development validation layer, which crashes Sodium, as its client settings name it.
const VALIDATION_LAYER = "enableB3DValidationLayer";

// The mods, each by its Modrinth project: a build per node, as [version id, version, SHA-1 of its file]. Sodium's are
// the builds Iris names as its requirement on each node, so Sodium alone and under Iris are the same build, but for
// NeoForge 26.3: Sodium 0.9.2, which Iris 1.11.7 names, fails a mixin on the node's NeoForge (26.3.0.101), and the
// 0.9.3 betas, which start, refuse Iris below 1.12.1, which has no release yet; so 26.3 NeoForge has a beta of
// Sodium and no Iris.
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

// The other mods a run may bring beside any setup, each by its Modrinth project, a build per node it serves, as the
// renderers' are, and the other mods it carries inside it, which a run may not bring beside it. Sable 2.0.6 carries
// the companion API Luminel reads its ships through, and its own Veil (4.3.2), so a run with it must have no other
// Veil in run/mods, where two would clash. Veil 4.4.2 is the last of 4.4, the first with spot lights of its own.
// Create 6.0.10 carries Flywheel, Ponder and Registrate, and is what the contraption check builds with.
const OTHER_MODS = {
  create: {
    name: "Create",
    builds: {
      "1.21.1-neoforge": ["UjX6dr61", "6.0.10", "0e97e49837bed766e6f28a4c95b04885d6acc353"],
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

// The shader packs, each by the name a setup gives it: its Modrinth project, and its one build for every game
// version, as [version id, version, SHA-1 of its file]. Sildur's Vibrant comes in several strengths; High is its
// middle one.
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

// The shader packs kept in this repository, each by the name a setup gives it: its folder, copied into the run as it
// is, with nothing to fetch or check. Luminel's test pack declares Luminel's shader-pack contract
// (docs/shader-packs.md) and has a fog and a bloom for the checks of light inside a pack to read.
const LOCAL_PACKS = {
  "luminel-test": { name: "Luminel's test pack", folder: join(ROOT, "testpacks", "luminel-test") },
};

// The pinned packs Luminel for Shader Packs (luminel-packs) patches on the player's machine, each by its name above:
// a setup iris:<pack>+luminel brings the pinned pack and the jar for the node's loader that ./gradlew
// :luminel-packs:assemble builds, and switches on the copy the jar writes beside the pack, named as
// PackCopies.copyName names it. Each gives the options the run writes into Iris's file of the copy's options, if any,
// and whether the pack's bloom carries a light's pool past its edge, which tools/playtest.mjs's bloom check reads:
// neither's does, Photon's being faint and MakeUp's taking only what is nearly white, so that check is skipped under
// them. Photon's compute pass for its sky light (SH_SKYLIGHT) needs compute shaders, which macOS's OpenGL lacks, and
// its deferred lighting samples more textures than macOS allows a program unless its shadows (with the cloud shadows
// and shadow colour they bring) are off; so Iris runs it here only with all four off.
const PATCHED = {
  photon: {
    options: { SHADOW: "false", CLOUD_SHADOWS: "false", SHADOW_COLOR: "false", SH_SKYLIGHT: "false" },
    blooms: false,
  },
  makeup: { options: {}, blooms: false },
};
// What a setup's pack name adds for the patched copy, and what the copy's name adds to its zip's name without ".zip".
const PATCHED_SETUP = "+luminel";
const PATCHED_COPY = " + Luminel";

/** A pinned build as a file to fetch: its version id, version and SHA-1, its project, and what it is, for messages. */
function pinned([id, version, sha1], name, project) {
  return { id, version, sha1, project, name: `${name} ${version}` };
}

/** Every mod pinned, renderers and other mods, a build for each node, as [node, build]. */
function modPins() {
  return Object.entries({ ...MODS, ...OTHER_MODS }).flatMap(([project, mod]) => Object.entries(mod.builds)
    .map(([node, build]) => [node, pinned(build, mod.name, project)]));
}

/** Every shader pack pinned, as [null, build]: a pack serves every node. */
function packPins() {
  return Object.values(PACKS).map((pack) => [null, pinned(pack.build, pack.name, pack.project)]);
}

/** The setups there are, by name: Sodium, Embeddium, and Iris with each pack, pinned, patched or kept here. */
export function setups() {
  const packs = [...Object.keys(PACKS), ...Object.keys(PATCHED).map((pack) => `${pack}${PATCHED_SETUP}`),
    ...Object.keys(LOCAL_PACKS)];
  return ["sodium", "embeddium", ...packs.map((pack) => `iris:${pack}`)];
}

/**
 * A setup's shader pack by its name: a pinned build to fetch, with what patching it takes for a patched copy and
 * whether its bloom carries a light's pool past its edge (false where it does not), a folder kept here, or null for
 * none.
 */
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

/** Luminel for Shader Packs' jar for a node's loader, as a mod a setup brings, built here rather than pinned. */
function packsJar(node) {
  return { name: "Luminel for Shader Packs", file: packsJarOf(loaderOf(node)) };
}

/** A setup on a node: the mods it brings and its shader pack or null; or a reason it cannot run there. */
export function setupOn(setup, node) {
  const [base, packName] = setup.split(":");
  const modIds = base === "iris" ? ["sodium", "iris"] : [base];
  const pack = packNamed(packName);
  if (!MODS[base] || (base === "iris") !== Boolean(pack)) {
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

/** Modrinth's answer at a path of its API, as JSON. */
async function modrinth(path) {
  const response = await fetch(`${MODRINTH}${path}`, { headers: { "User-Agent": USER_AGENT } });
  if (!response.ok) {
    throw new Error(`Modrinth answered ${response.status} for ${path}`);
  }
  return response.json();
}

/** A file's SHA-1 and SHA-512, as Modrinth writes them. */
function hashesOf(file) {
  const bytes = readFileSync(file);
  const digest = (algorithm) => createHash(algorithm).update(bytes).digest("hex");
  return { sha1: digest("sha1"), sha512: digest("sha512") };
}

/** The file of a Modrinth version that has that SHA-1, or null. */
function fileWithSha1(version, sha1) {
  return version.files.find((file) => file.hashes.sha1 === sha1) ?? null;
}

/**
 * A pinned build's file in the cache, downloaded once, from the address Modrinth gives its version, and kept only when
 * both its hashes are Modrinth's.
 */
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

/** The check of a download from Modrinth: both its hashes must be those Modrinth lists for the file. */
function listedBy(listed) {
  return async (file) => {
    const hashes = hashesOf(file);
    return hashes.sha1 === listed.hashes.sha1 && hashes.sha512 === listed.hashes.sha512 ? null
      : "is not the file Modrinth lists";
  };
}

/**
 * A pinned build's file, from the cache, checked against Modrinth before it is used: its SHA-1 must be the one pinned
 * and name the pinned version on Modrinth, and its SHA-512 be the one Modrinth gives that file.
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

/** What a run brings, as messages name it: its setup (null for none) with its other mods, "sodium with sable". */
export function described(setup, others) {
  return [setup, ...others].filter(Boolean).join(" with ");
}

/** What a renderer run left in a node's run folder, as {@link described} names it, or null when it left nothing. */
export function rendererLeft(node) {
  const manifest = manifestOf(node);
  return manifest ? described(manifest.setup, manifest.mods ?? []) : null;
}

/** Writes what a renderer run has copied and changed so far, so that a run cut off midway is still undone. */
function writeManifest(node, manifest) {
  writeFileSync(join(runDir(node), MANIFEST), `${JSON.stringify(manifest, null, 2)}\n`);
}

/** Changes a settings file of the run, noting what it held first (null when there was none) in the manifest. */
function changeSetting(node, manifest, file, contents) {
  manifest.settings.push({ file, before: existsSync(file) ? readFileSync(file, "utf8") : null });
  writeManifest(node, manifest);
  mkdirSync(dirname(file), { recursive: true });
  writeFileSync(file, contents);
}

/** Refuses a file the run would put in place where the run folder has one already, the developer's own. */
function refuseOwn(target) {
  if (existsSync(target)) {
    throw new Error(`${relative(ROOT, target)} is there already, and the run would replace it and then delete it: `
      + "move it out of the run folder first");
  }
}

/**
 * Copies a file, or a folder with all it holds, into a folder of the run, noting it in the manifest first; refused
 * where the run folder has one of that name already, which clearing the run would delete.
 */
function copyIn(node, manifest, file, folder) {
  const target = join(folder, basename(file));
  refuseOwn(target);
  manifest.copied.push(target);
  writeManifest(node, manifest);
  mkdirSync(folder, { recursive: true });
  cpSync(file, target, { recursive: true });
}

/**
 * NeoForge's client settings with the development validation layer off, which crashes Sodium: the run's own, changed
 * where it names the layer, or the one line when the run has none yet, which NeoForge fills out as it starts.
 */
function withoutValidationLayer(file) {
  if (!existsSync(file)) {
    return `${VALIDATION_LAYER} = false\n`;
  }
  return readFileSync(file, "utf8").replace(new RegExp(`^${VALIDATION_LAYER} = true$`, "m"),
    `${VALIDATION_LAYER} = false`);
}

/** A mod's file for a run: a pinned build checked against Modrinth, or a jar built here, which must be there. */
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
 * Readies the patched copy of a pack for a run: the copy the game will write beside the pack is noted in the manifest,
 * so that clearing the run takes it out too, and its options file, if the setup gives it options, changed as a
 * setting is; the copy's name, which Iris's settings select.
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

/** The jars in a node's run folder's mods/, by name. */
function jarsIn(node) {
  const mods = join(runDir(node), "mods");
  return existsSync(mods) ? readdirSync(mods).filter((file) => file.endsWith(".jar")) : [];
}

/**
 * Takes out of a node's run folder whatever a renderer run left there: removes the files it copied in and puts every
 * setting it changed back as it was. Nothing to do when no run left anything. Only once the client has exited, as Iris
 * writes its settings as the game closes.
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
 * Puts a setup, or none (null), and other mods by their names into a node's run folder for its next run, once
 * whatever an earlier run left is cleared: the mods into mods/, the shader pack into shaderpacks/ with Iris's settings
 * switching it on, and on NeoForge, under a setup, the validation layer off. Each file is checked against Modrinth
 * first; refused where mods/ holds a jar of a mod the run brings, or one it carries, as the two would clash. What the
 * run brings, its mods and pack, with the jars the run folder's mods/ held already (Veil's, say), which play beside
 * them.
 */
export async function prepareRenderer(node, setup, others = []) {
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
  const manifest = { setup, mods: others, copied: [], settings: [] };
  const run = runDir(node);
  mkdirSync(run, { recursive: true });
  files.forEach((file) => copyIn(node, manifest, file, join(run, "mods")));
  if (chosen.pack) {
    const pack = chosen.pack.folder ?? await checkedFile(chosen.pack);
    copyIn(node, manifest, pack, join(run, "shaderpacks"));
    const selected = chosen.pack.patched ? patchedCopy(node, manifest, pack, chosen.pack.patched) : basename(pack);
    changeSetting(node, manifest, join(run, "config", "iris.properties"),
      `enableShaders=true\nshaderPack=${selected}\n`);
  }
  if (setup && loaderOf(node) === "neoforge") {
    const settings = join(run, "config", "neoforge-client.toml");
    changeSetting(node, manifest, settings, withoutValidationLayer(settings));
  }
  return { mods, pack: chosen.pack, beside };
}

// --- The command line ------------------------------------------------------------------------------------------------

/** Prints every setup and what it brings on each node, or why it cannot run there; then the other mods likewise. */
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

/**
 * What is wrong with a pin by Modrinth's record of its version and project, or null: the version must be the
 * project's, hold a file with the SHA-1 pinned, and be for the node's game version and loader, where it has a node.
 */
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

/** Prints what Modrinth says of a pin, and whether it holds. */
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

/** Says why the command failed, as Modrinth or the cache refused it; its exit code. */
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
