#!/usr/bin/env node
// Audits the jars a build made, before anyone plays them: every node has its jar, and each jar holds only what its own
// loader and game version should load. It carries its loader's metadata and no other's, that metadata pins the node's
// Minecraft versions and marks the library client-only where the loader has such a mark (Fabric's environment), and it
// holds none of the other loader's classes and nothing of Blockpilot's.
//
//   node tools/audit.mjs
//
// Reads build/libs as ./gradlew assemble leaves it. The exit code is 0 when every jar holds up and 1 when one does not.
import { spawnSync } from "node:child_process";
import { existsSync, readdirSync } from "node:fs";
import { basename, join } from "node:path";
import { jarOf, loaderOf, nodeProperties, nodes, ROOT, treeProperties } from "./nodes.mjs";

const LIBS = join(ROOT, "build", "libs");

// Each loader's metadata file, how it names the Minecraft versions the jar accepts, whether it marks the library
// client-only where the metadata can (NeoForge marks it on the entry point's @Mod instead, which the boots prove), and
// the other loader's half of dev/luminel/platform, which its jar must not hold.
const METADATA = {
  fabric: {
    file: "fabric.mod.json",
    pins: (text, range) => JSON.parse(text).depends?.minecraft === range,
    clientOnly: (text) => JSON.parse(text).environment === "client",
    foreign: ["neoforge"],
  },
  neoforge: {
    file: "META-INF/neoforge.mods.toml",
    pins: (text, range) => minecraftRange(text) === range,
    foreign: ["fabric"],
  },
};
// The most output an unzip may give, in bytes: far more than a jar's listing or any one entry of it.
const UNZIP_OUTPUT = 1 << 26;

// What no jar may hold: Blockpilot, which only drives the development client.
const NEVER = [/blockpilot/i];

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

/** Audits one node's jar against its node's loader and Minecraft versions. */
function audit(node) {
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
  const othersMetadata = Object.entries(METADATA).filter(([other]) => other !== loader).map(([, meta]) => meta.file);
  const strays = paths.filter((path) => othersMetadata.includes(path)
    || own.foreign.some((half) => path.startsWith(`dev/luminel/platform/${half}/`))
    || NEVER.some((pattern) => pattern.test(path)));
  strays.forEach((path) => fault(name, `holds ${path}`));
}

function main() {
  const every = nodes();
  every.forEach(audit);
  const expected = new Set(every.map((node) => basename(jarOf(node))));
  const built = existsSync(LIBS) ? readdirSync(LIBS) : [];
  const { mod_id: id, mod_version: version } = treeProperties();
  const ofThisVersion = built.filter((name) => name.startsWith(`${id}-${version}+`));
  ofThisVersion.filter((name) => !expected.has(name)).forEach((name) => fault(name, "belongs to no node"));
  console.log(failures.length === 0
    ? `Every jar holds up: ${every.length} nodes.`
    : `${failures.length} faults:\n  ${failures.join("\n  ")}`);
  return failures.length === 0 ? 0 : 1;
}

process.exit(main());
