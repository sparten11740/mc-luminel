#!/usr/bin/env node
// Audits the jars a build made, before anyone plays them: every node has its jar, and each jar holds only what its own
// loader and game version should load. It carries its loader's metadata and no other's, that metadata pins the node's
// Minecraft versions and marks the library client-only where the loader has such a mark (Fabric's environment), and it
// holds none of the other loader's classes and nothing of Blockpilot's or Veil's. The metadata names a mixin config the
// jar holds, which lists every class in its package, each there. It carries the API's classes as
// luminel-api's jar has them, which mods compile against: the same classes, each with the same access, supertypes and
// public and protected members, so a mod built against the one links against every node. Their bytes differ, as each
// node compiles them for its own Java.
//
//   node tools/audit.mjs
//
// It audits Luminel for Shader Packs' jars too, one a loader: each with its own loader's metadata only, pinning the
// Minecraft versions luminel-packs/gradle.properties names, Fabric's marking it client-only, none of the other
// loader's half, none of Luminel's own classes, nothing of Blockpilot's or Veil's, and no shader but Luminel's include:
// it carries what its patches put into packs, never a pack's code.
//
// Reads build/libs and luminel-api/build/libs as ./gradlew assemble leaves them. The exit code is 0 when every jar
// holds up and 1 when one does not.
import { spawnSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { basename, join } from "node:path";
import { apiJar, jarOf, loaderOf, nodeProperties, nodes, PACKS_LOADERS, packsJarOf, packsProperties, ROOT,
  treeProperties } from "./nodes.mjs";

const LIBS = join(ROOT, "build", "libs");

// Each loader's metadata file, how it names the Minecraft versions the jar accepts, whether it marks the library
// client-only where the metadata can (NeoForge marks it on the entry point's @Mod instead, which the boots prove), the
// mixin configs it names, and the other loader's half of dev/luminel/platform, which its jar must not hold.
const METADATA = {
  fabric: {
    file: "fabric.mod.json",
    pins: (text, range) => JSON.parse(text).depends?.minecraft === range,
    clientOnly: (text) => JSON.parse(text).environment === "client",
    mixinConfigs: (text) => (JSON.parse(text).mixins ?? []).map((entry) => entry.config ?? entry),
    foreign: ["neoforge"],
  },
  neoforge: {
    file: "META-INF/neoforge.mods.toml",
    pins: (text, range) => minecraftRange(text) === range,
    mixinConfigs: (text) => [...text.matchAll(/^config\s*=\s*"([^"]*)"/gm)].map((match) => match[1]),
    foreign: ["fabric"],
  },
};
// The most output an unzip may give, in bytes: far more than a jar's listing or any one entry of it.
const UNZIP_OUTPUT = 1 << 26;

// What no jar may hold: Blockpilot, which only drives the development client, and Veil, which the 1.21.1 nodes compile
// against and reach only where a player has installed it.
const NEVER = [/blockpilot/i, /^foundry\/veil\//];
// The API's package in a jar, whose classes every node's jar carries as luminel-api's jar has them.
const API_PACKAGE = "dev/luminel/api/";

const failures = [];

/** Records a jar's fault. */
function fault(jar, what) {
  failures.push(`${jar}: ${what}`);
}

/** The versionRange of the minecraft dependency in a neoforge.mods.toml. */
function minecraftRange(toml) {
  const block = toml.split("[[dependencies.").find((part) => /modId\s*=\s*"minecraft"/.test(part)) ?? "";
  return block.match(/versionRange\s*=\s*"([^"]*)"/)?.[1];
}

/** The paths of the entries in a jar. */
function entries(jar) {
  const listing = spawnSync("unzip", ["-Z1", jar], { encoding: "utf8", maxBuffer: UNZIP_OUTPUT });
  return listing.stdout.split("\n").filter(Boolean);
}

/** One entry of a jar, as text. */
function entryText(jar, path) {
  return spawnSync("unzip", ["-p", jar, path], { encoding: "utf8", maxBuffer: UNZIP_OUTPUT }).stdout;
}

/** One entry of a jar, as bytes. */
function entryBytes(jar, path) {
  return spawnSync("unzip", ["-p", jar, path], { maxBuffer: UNZIP_OUTPUT }).stdout;
}

/** Checks a jar's own metadata: there, pinning the node's Minecraft versions, and client-only. */
function auditMetadata(jar, name, paths, own, range) {
  if (!paths.includes(own.file)) {
    fault(name, `no ${own.file}`);
    return;
  }
  const text = entryText(jar, own.file);
  if (!own.pins(text, range)) {
    fault(name, `${own.file} does not pin Minecraft ${range}`);
  }
  if (own.clientOnly && !own.clientOnly(text)) {
    fault(name, `${own.file} does not mark the library client-only`);
  }
}

/**
 * Checks the mixins the metadata names, without which no block or light change reaches the grids: a config at least,
 * each in the jar, every mixin it lists a class in it, and every class in its package listed.
 */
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

/** Audits one node's jar against its node's loader and Minecraft versions, and its API classes against the API's. */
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
  auditMetadata(jar, name, paths, own, nodeProperties(node).minecraft_version_range);
  if (paths.includes(own.file)) {
    auditMixins(jar, name, paths, own.mixinConfigs(entryText(jar, own.file)));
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

/** Checks the API's classes in a node's jar against luminel-api's: the same classes, with the same surfaces. */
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
    .map((path) => [path, surface(entryBytes(jar, path))]));
}

/** The API's classes as luminel-api's jar has them, or null, with a fault, when the jar is missing or empty. */
function apiOfItsOwnJar() {
  const jar = apiJar();
  const api = existsSync(jar) ? apiClasses(jar, entries(jar)) : new Map();
  if (api.size === 0) {
    fault(basename(jar), "missing, or without the API's classes; run ./gradlew build");
    return null;
  }
  return api;
}

// The classes Luminel for Shader Packs' jars hold, all of them its own, and the one shader they may: Luminel's include,
// which the copies it writes take. Any other shader file would be a pack's.
const PACKS_PACKAGE = "dev/luminel/packs/";
const PACKS_INCLUDE = `${PACKS_PACKAGE}luminel.glsl`;
const SHADER = /\.(glsl|fsh|vsh|gsh|csh|tcs|tes)$/;

/** Audits Luminel for Shader Packs' jar for a loader: its metadata, and nothing in it that is not its own. */
function auditPacks(loader) {
  const jar = packsJarOf(loader);
  const name = basename(jar);
  if (!existsSync(jar)) {
    fault(name, "missing");
    return;
  }
  const paths = entries(jar);
  const own = METADATA[loader];
  auditMetadata(jar, name, paths, own, packsProperties()[`minecraft_version_range_${loader}`]);
  const othersMetadata = Object.entries(METADATA).filter(([other]) => other !== loader).map(([, meta]) => meta.file);
  const strays = paths.filter((path) => othersMetadata.includes(path)
    || own.foreign.some((half) => path.startsWith(`${PACKS_PACKAGE}platform/${half}/`))
    || (path.startsWith("dev/") && !path.startsWith(PACKS_PACKAGE) && !path.endsWith("/"))
    || (SHADER.test(path) && path !== PACKS_INCLUDE)
    || NEVER.some((pattern) => pattern.test(path)));
  strays.forEach((path) => fault(name, `holds ${path}`));
}

// --- Class files -----------------------------------------------------------------------------------------------------

// The constant pool's tags this reads (text and class names) and how many bytes each other entry takes after its tag.
const UTF8 = 1;
const CLASS = 7;
const CONSTANT_BYTES = {
  3: 4, 4: 4, 5: 8, 6: 8, 8: 2, 9: 4, 10: 4, 11: 4, 12: 4, 15: 3, 16: 2, 17: 4, 18: 4, 19: 2, 20: 2,
};
// The tags of the constants that take two slots of the pool: long and double.
const WIDE = new Set([5, 6]);
// The members a mod compiled against a class can reach: public and protected.
const REACHABLE = 0x0001 | 0x0004;
// A class's access flags that a mod sees (public, final, interface, abstract, annotation, enum), leaving out what
// only the compiler marks.
const CLASS_ACCESS = 0x0001 | 0x0010 | 0x0200 | 0x0400 | 0x2000 | 0x4000;

/** Reads a class file's bytes in order, as the JVM lays them out: big-endian numbers from a cursor. */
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

/** The constant pool, by index: each text entry's text and each class entry's name's index; the rest left out. */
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

/** One constant after its tag: text, a class's name's index, or nothing for what the surface does not need. */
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

/** Attributes, by name, each as its bytes. */
function attributes(read, pool) {
  const found = {};
  const count = read.u2();
  for (let index = 0; index < count; index += 1) {
    const name = pool[read.u2()];
    found[name] = read.bytes(read.u4());
  }
  return found;
}

/** The generic signature an element's attributes hold, or nothing. */
function signature(found, pool) {
  return found.Signature ? pool[found.Signature.readUInt16BE(0)] : "";
}

/** The public and protected fields or methods next in a class file, each as its access, name, type and signature. */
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

/** The names of the classes a sealed class permits, from its attribute's bytes. */
function permitted(attribute, className) {
  const count = attribute ? attribute.readUInt16BE(0) : 0;
  return Array.from({ length: count }, (_, index) => className(attribute.readUInt16BE(2 + 2 * index))).sort();
}

/**
 * A class file's surface as a mod compiled against it sees it, as lines: its access, supertypes and generic signature,
 * the classes it permits, and its public and protected fields and methods. The version it was compiled for is left
 * out.
 */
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
  console.log(failures.length === 0
    ? `Every jar holds up: ${every.length} nodes, each with luminel-api's ${api.size} classes, and Luminel for `
      + `Shader Packs' ${packsJars.size} jars.`
    : `${failures.length} faults:\n  ${failures.join("\n  ")}`);
  return failures.length === 0 ? 0 : 1;
}

process.exit(main());
