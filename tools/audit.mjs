#!/usr/bin/env node
// Audits the jars in build/libs: every node has one, with only its own loader's metadata and classes, the metadata
// pinning its Minecraft versions, marking it client-only (Fabric's environment) and naming a mixin config that lists
// every mixin, nothing of Blockpilot's, Veil's or Mod Menu's, and the API's classes with the same surface as
// luminel-api's jar, so a mod built against it links against every node. Luminel for Shader Packs' jars likewise,
// holding none of Luminel's classes and no shader but Luminel's include; and no jar in build/libs or build/devlibs but
// the packs' dev jars, judged by their paths, holding a patch held from players.
//
//   node tools/audit.mjs
//
// Exits 0 when every jar holds up, 1 when one does not.
import { spawnSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { basename, join } from "node:path";
import { apiJar, heldPatches, jarOf, loaderOf, nodeProperties, nodes, PACKS_LOADERS, packsDevJarOf, packsJarOf,
  packsProperties, ROOT, supportedReleases, treeProperties } from "./nodes.mjs";

const LIBS = join(ROOT, "build", "libs");
const DEVLIBS = join(ROOT, "build", "devlibs");

// Each loader's metadata and the other loader's half its jar must not hold. NeoForge marks client-only on the entry
// point's @Mod instead, which the boots prove.
const METADATA = {
  fabric: {
    file: "fabric.mod.json",
    version: (text) => JSON.parse(text).version,
    pins: (text, range) => JSON.parse(text).depends?.minecraft === range,
    clientOnly: (text) => JSON.parse(text).environment === "client",
    mixinConfigs: (text) => (JSON.parse(text).mixins ?? []).map((entry) => entry.config ?? entry),
    foreign: ["neoforge", "forge"],
  },
  neoforge: {
    file: "META-INF/neoforge.mods.toml",
    version: (text) => text.match(/^version\s*=\s*"([^"]*)"/m)?.[1],
    pins: (text, range) => dependencyRange(text, "minecraft") === range,
    mixinConfigs: (text) => [...text.matchAll(/^config\s*=\s*"([^"]*)"/gm)].map((match) => match[1]),
    foreign: ["fabric", "forge"],
  },
  forge: {
    file: "META-INF/mods.toml",
    version: (text) => text.match(/^version\s*=\s*"([^"]*)"/m)?.[1],
    pins: (text, range) => dependencyRange(text, "minecraft") === range,
    clientOnly: (text) => /^displayTest\s*=\s*"IGNORE_ALL_VERSION"/m.test(text),
    mixinConfigs: (text, jar) => entryText(jar, "META-INF/MANIFEST.MF")
      .match(/^MixinConfigs: (.+)$/m)?.[1].split(",") ?? [],
    foreign: ["fabric", "neoforge"],
  },
};
// The most output an unzip may give, in bytes.
const UNZIP_OUTPUT = 1 << 26;

// What no jar may hold: Blockpilot, which only drives the dev client, and Veil and Mod Menu, reached only where
// installed.
const NEVER = [/blockpilot/i, /^foundry\/veil\//, /^com\/terraformersmc\//];
const API_PACKAGE = "dev/luminel/api/";
// The version LuminelApi.version() reads, beside the API's classes.
const API_VERSION = `${API_PACKAGE}version.txt`;

const failures = [];

function fault(jar, what) {
  failures.push(`${jar}: ${what}`);
}

/** The versionRange of a dependency in Forge or NeoForge metadata. */
function dependencyRange(toml, id) {
  const block = toml.split("[[dependencies.").slice(1).find((part) => part.match(/modId\s*=\s*"([^"]*)"/)?.[1] === id);
  return block?.match(/versionRange\s*=\s*"([^"]*)"/)?.[1];
}

/** Lists a jar or reads one entry as bytes. Windows ships bsdtar, which reads ZIP files too. */
function unzip(jar, path) {
  const [command, options] = process.platform === "win32"
    ? [join(process.env.SystemRoot, "System32", "tar.exe"), path ? "-xOf" : "-tf"]
    : ["unzip", path ? "-p" : "-Z1"];
  const result = spawnSync(command, path ? [options, jar, path] : [options, jar], { maxBuffer: UNZIP_OUTPUT });
  if (result.status !== 0) {
    throw new Error(`${jar}: ${result.error ?? result.stderr}`);
  }
  return result.stdout;
}

function entries(jar) {
  return unzip(jar).toString().split(/\r?\n/).filter(Boolean);
}

function entryText(jar, path) {
  return unzip(jar, path).toString();
}

/**
 * Checks a jar's own metadata: there, at the mod's version as it is, pinning its Minecraft versions, and client-only.
 * A "+node" on the version would break a consumer's exact pin on NeoForge, which reads it as a qualifier.
 */
function auditMetadata(jar, name, paths, own, version, range) {
  if (!paths.includes(own.file)) {
    fault(name, `no ${own.file}`);
    return;
  }
  const text = entryText(jar, own.file);
  if (own.version(text) !== version) {
    fault(name, `${own.file} gives version ${own.version(text)}, not ${version}`);
  }
  if (!own.pins(text, range)) {
    fault(name, `${own.file} does not pin Minecraft ${range}`);
  }
  if (own.clientOnly && !own.clientOnly(text)) {
    fault(name, `${own.file} does not mark the library client-only`);
  }
}

/** Dedicated servers skip client dependencies. Check the jar against the versions we publish and boot. */
function auditSharedJar(name, loader, text, properties) {
  const releases = supportedReleases(properties);
  if (releases.length === 1) {
    return;
  }
  const first = releases[0];
  const from = first.minecraft_version;
  const to = releases.at(-1).minecraft_version;
  const fabric = loader === "fabric";
  const range = fabric ? `>=${from} <=${to}` : `[${from},${to}]`;
  if (properties.minecraft_version_range !== range) {
    fault(name, `expected Minecraft ${range} for the advertised versions`);
  }
  const required = fabric ? JSON.parse(text).depends?.["fabric-api"] : dependencyRange(text, "neoforge");
  const expected = fabric ? `>=${first.fabric_api_version.split("+")[0]}` : `[${first.neo_version},)`;
  if (required !== expected) {
    fault(name, `expected ${fabric ? "Fabric API" : "NeoForge"} ${expected} for Minecraft ${from}, found ${required}`);
  }
}

/** Checks the mixin configs the metadata names, without which no block or light change reaches the grids. */
function auditMixins(jar, name, paths, configs) {
  if (configs.length === 0) {
    fault(name, "names no mixin config");
  }
  for (const config of configs.filter((config) => !paths.includes(config))) {
    fault(name, `lacks its mixin config ${config}`);
  }
  for (const config of configs.filter((config) => paths.includes(config))) {
    auditMixinConfig(name, paths, config, entryText(jar, config));
  }
}

/** Checks one mixin config against the jar's classes: each it lists there, and each in its package listed. */
function auditMixinConfig(name, paths, config, text) {
  let read;
  try {
    read = JSON.parse(text);
  } catch (error) {
    fault(name, `${config} is not JSON: ${error.message}`);
    return;
  }
  if (typeof read.package !== "string") {
    fault(name, `${config} names no package`);
    return;
  }
  const root = `${read.package.replaceAll(".", "/")}/`;
  const listed = [...(read.mixins ?? []), ...(read.client ?? [])].map((mixin) => `${root}${mixin}.class`);
  listed.filter((path) => !paths.includes(path)).forEach((path) => fault(name, `${config} names ${path}, not in it`));
  paths.filter((path) => path.startsWith(root) && path.endsWith(".class") && !path.includes("$")
    && !listed.includes(path)).forEach((path) => fault(name, `${config} does not list ${path}`));
}

/** Audits one node's jar against its loader and Minecraft versions, and its API classes against the API's. */
function audit(node, api) {
  const jar = jarOf(node);
  const name = basename(jar);
  if (!existsSync(jar)) {
    fault(name, "missing");
    return;
  }
  const loader = loaderOf(node);
  const paths = entries(jar);
  const own = METADATA[loader];
  const version = treeProperties().mod_version;
  const properties = nodeProperties(node);
  auditMetadata(jar, name, paths, own, version, properties.minecraft_version_range);
  if (!paths.includes(API_VERSION)) {
    fault(name, `lacks ${API_VERSION}, which LuminelApi.version() reads`);
  } else if (entryText(jar, API_VERSION).trim() !== version) {
    fault(name, `${API_VERSION} says ${entryText(jar, API_VERSION).trim()}, not ${version}`);
  }
  if (paths.includes(own.file)) {
    const text = entryText(jar, own.file);
    auditSharedJar(name, loader, text, properties);
    const configs = own.mixinConfigs(text, jar);
    auditMixins(jar, name, paths, configs);
    if (loader === "forge") {
      if (!paths.includes("pack.mcmeta")) {
        fault(name, "missing the resource pack metadata Forge needs");
      }
      for (const config of configs.filter((path) => paths.includes(path))) {
        const { refmap } = JSON.parse(entryText(jar, config));
        const map = paths.includes(refmap) && JSON.parse(entryText(jar, refmap));
        if (!map || !Object.keys(map.mappings ?? {}).length) {
          fault(name, `${config} needs a populated refmap in the player jar`);
        }
      }
    }
  }
  const othersMetadata = Object.entries(METADATA).filter(([other]) => other !== loader).map(([, meta]) => meta.file);
  const strays = paths.filter((path) => othersMetadata.includes(path)
    || own.foreign.some((half) => path.startsWith(`dev/luminel/platform/${half}/`))
    || NEVER.some((pattern) => pattern.test(path)));
  strays.forEach((path) => fault(name, `holds ${path}`));
  if (api) {
    auditApi(name, apiClasses(jar, paths), api);
  }
}

/** Checks the API's classes in a node's jar against luminel-api's. */
function auditApi(name, own, api) {
  [...api.keys()].filter((path) => !own.has(path)).forEach((path) => fault(name, `lacks ${path}`));
  for (const [path, lines] of own) {
    const theirs = api.get(path);
    if (!theirs) {
      fault(name, `holds ${path}, which luminel-api lacks`);
      continue;
    }
    lines.filter((line) => !theirs.includes(line)).forEach((line) => fault(name, `${path} adds ${line}`));
    theirs.filter((line) => !lines.includes(line)).forEach((line) => fault(name, `${path} lacks ${line}`));
  }
}

/** The API's classes in a jar, by path, each with its surface. */
function apiClasses(jar, paths) {
  return new Map(paths.filter((path) => path.startsWith(API_PACKAGE) && path.endsWith(".class"))
    .map((path) => [path, surface(unzip(jar, path))]));
}

/** The API's classes in luminel-api's jar, or null, with a fault, when it is missing or empty. */
function apiOfItsOwnJar() {
  const jar = apiJar();
  const api = existsSync(jar) ? apiClasses(jar, entries(jar)) : new Map();
  if (api.size === 0) {
    fault(basename(jar), "missing, or without the API's classes; run ./gradlew build");
    return null;
  }
  return api;
}

// Luminel for Shader Packs' package, and its only shader, Luminel's include: any other would be a pack's.
const PACKS_PACKAGE = "dev/luminel/packs/";
const PACKS_INCLUDE = `${PACKS_PACKAGE}luminel.glsl`;
const SHADER = /\.(glsl|fsh|vsh|gsh|csh|tcs|tes)$/;

/** Audits Luminel for Shader Packs' jar for a loader. */
function auditPacks(loader) {
  const jar = packsJarOf(loader);
  const name = basename(jar);
  if (!existsSync(jar)) {
    fault(name, "missing");
    return;
  }
  const paths = entries(jar);
  const own = METADATA[loader];
  const packs = packsProperties();
  auditMetadata(jar, name, paths, own, packs.mod_version, packs[`minecraft_version_range_${loader}`]);
  const othersMetadata = Object.entries(METADATA).filter(([other]) => other !== loader).map(([, meta]) => meta.file);
  const strays = paths.filter((path) => othersMetadata.includes(path)
    || own.foreign.some((half) => path.startsWith(`${PACKS_PACKAGE}platform/${half}/`))
    || (path.startsWith("dev/") && !path.startsWith(PACKS_PACKAGE) && !path.endsWith("/"))
    || (SHADER.test(path) && path !== PACKS_INCLUDE)
    || NEVER.some((pattern) => pattern.test(path)));
  strays.forEach((path) => fault(name, `holds ${path}`));
}

/** Refuses a held patch's file, in any folder, in every jar of build/libs and build/devlibs but the dev jars. */
function auditHeld() {
  const held = new Set(heldPatches());
  const devJars = new Set(PACKS_LOADERS.map(packsDevJarOf));
  const jars = [LIBS, DEVLIBS].filter((folder) => existsSync(folder)).flatMap((folder) => readdirSync(folder)
    .filter((name) => name.endsWith(".jar")).map((name) => join(folder, name)));
  for (const jar of jars.filter((path) => held.size > 0 && !devJars.has(path))) {
    entries(jar).filter((path) => held.has(basename(path)))
      .forEach((path) => fault(basename(jar), `holds ${path}, a patch held from players, for the dev jars alone`));
  }
}

// --- Class files -----------------------------------------------------------------------------------------------------

// The constant pool's tags this reads, and how many bytes each other entry takes after its tag.
const UTF8 = 1;
const CLASS = 7;
const CONSTANT_BYTES = {
  3: 4, 4: 4, 5: 8, 6: 8, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2,
};
// Long and double take two slots of the pool.
const WIDE = new Set([5, 6]);
// The members a mod compiled against a class can reach: public and protected.
const REACHABLE = 0x0001 | 0x0004;
// The class access flags a mod sees: public, final, interface, abstract, annotation, enum.
const CLASS_ACCESS = 0x0001 | 0x0010 | 0x0200 | 0x0400 | 0x2000 | 0x4000;

/** Reads a class file's big-endian numbers in order from a cursor. */
function reader(bytes) {
  let at = 0;
  const take = (length) => {
    at += length;
    return at - length;
  };
  return {
    u1: () => bytes[take(1)],
    u2: () => bytes.readUInt16BE(take(2)),
    u4: () => bytes.readUInt32BE(take(4)),
    bytes: (length) => bytes.subarray(take(length), at),
    skip: (length) => take(length),
  };
}

/** The constant pool, by index: texts and class entries' name indices only. */
function constantPool(read) {
  const pool = [];
  const count = read.u2();
  for (let index = 1; index < count; index += 1) {
    const tag = read.u1();
    pool[index] = constant(read, tag);
    index += WIDE.has(tag) ? 1 : 0;
  }
  return pool;
}

function constant(read, tag) {
  if (tag === UTF8) {
    return read.bytes(read.u2()).toString("utf8");
  }
  if (tag === CLASS) {
    return { nameIndex: read.u2() };
  }
  read.skip(CONSTANT_BYTES[tag]);
  return undefined;
}

/** Attributes, by name, as bytes. */
function attributes(read, pool) {
  const found = {};
  const count = read.u2();
  for (let index = 0; index < count; index += 1) {
    const name = pool[read.u2()];
    found[name] = read.bytes(read.u4());
  }
  return found;
}

function signature(found, pool) {
  return found.Signature ? pool[found.Signature.readUInt16BE(0)] : "";
}

/** The public and protected fields or methods next in a class file, each as access, name, type and signature. */
function members(read, pool) {
  const reachable = [];
  const count = read.u2();
  for (let index = 0; index < count; index += 1) {
    const access = read.u2();
    const name = pool[read.u2()];
    const descriptor = pool[read.u2()];
    const generic = signature(attributes(read, pool), pool);
    if (access & REACHABLE) {
      reachable.push(`${access.toString(16)} ${name} ${descriptor} ${generic}`.trim());
    }
  }
  return reachable.sort();
}

function permitted(attribute, className) {
  const count = attribute ? attribute.readUInt16BE(0) : 0;
  return Array.from({ length: count }, (_, index) => className(attribute.readUInt16BE(2 + 2 * index))).sort();
}

/** A class file's surface as a mod compiled against it sees it, as lines, without the Java version it targets. */
function surface(bytes) {
  const read = reader(bytes);
  read.skip(8);
  const pool = constantPool(read);
  const className = (index) => (index === 0 ? "" : pool[pool[index].nameIndex]);
  const access = (read.u2() & CLASS_ACCESS).toString(16);
  const self = className(read.u2());
  const parent = className(read.u2());
  const interfaces = Array.from({ length: read.u2() }, () => className(read.u2()));
  const fields = members(read, pool).map((field) => `field ${field}`);
  const methods = members(read, pool).map((method) => `method ${method}`);
  const own = attributes(read, pool);
  const heading = ["class", access, self, "extends", parent, "implements", ...interfaces, signature(own, pool)];
  return [heading.filter(Boolean).join(" "), ["permits", ...permitted(own.PermittedSubclasses, className)].join(" "),
    ...fields, ...methods];
}

function main() {
  const every = nodes();
  const api = apiOfItsOwnJar();
  every.forEach((node) => audit(node, api));
  const expected = new Set(every.map((node) => basename(jarOf(node))));
  const built = existsSync(LIBS) ? readdirSync(LIBS) : [];
  const { mod_id: id, mod_version: version } = treeProperties();
  const ofThisVersion = built.filter((name) => name.startsWith(`${id}-${version}+`));
  ofThisVersion.filter((name) => !expected.has(name)).forEach((name) => fault(name, "belongs to no node"));
  PACKS_LOADERS.forEach(auditPacks);
  const packsJars = new Set(PACKS_LOADERS.map((loader) => basename(packsJarOf(loader))));
  built.filter((name) => name.startsWith(`luminel-packs-${packsProperties().mod_version}+`) && !packsJars.has(name))
    .forEach((name) => fault(name, "belongs to no loader"));
  auditHeld();
  console.log(failures.length === 0
    ? `Every jar holds up: ${every.length} nodes, each with luminel-api's ${api.size} classes, and Luminel for `
      + `Shader Packs' ${packsJars.size} jars; no held patch outside its dev jars.`
    : `${failures.length} faults:\n  ${failures.join("\n  ")}`);
  return failures.length === 0 ? 0 : 1;
}

process.exit(main());
