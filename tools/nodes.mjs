// The Stonecutter tree as the tools see it: its nodes, each named <minecraft>-<loader> by its folder in
// luminel/versions, with its versions in the gradle.properties there, beside the tree's own (the library's id, name and
// version) in luminel/gradle.properties. Shared by the tools so each reads them, and downloads a file, the one way.
import { existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

/** The repository's root, and the tree's folder in it. */
export const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
export const TREE = join(ROOT, "luminel");

// The line Luminel logs as its client half starts (LuminelClient): a dedicated server must never log it.
export const CLIENT_STARTED = "Luminel started";

/** Every node, by name, in order: each folder in luminel/versions with its gradle.properties, not a leftover. */
export function nodes() {
  return readdirSync(join(TREE, "versions")).filter((node) => existsSync(join(nodeDir(node), "gradle.properties")))
    .sort();
}

/** A node's folder, where its build and runs are. */
export function nodeDir(node) {
  return join(TREE, "versions", node);
}

/** A node's run folder, where its dev client plays: its world, logs, settings and mods. */
export function runDir(node) {
  return join(nodeDir(node), "run");
}

/** The node the sources are checked in for, as stonecutter.gradle.kts names it active. */
export function checkedIn() {
  return readFileSync(join(TREE, "stonecutter.gradle.kts"), "utf8").match(/^stonecutter active "([^"]+)"/m)[1];
}

/** A node's loader: the part of its name after the last dash. */
export function loaderOf(node) {
  return node.slice(node.lastIndexOf("-") + 1);
}

/** A node's gradle.properties, as a map. */
export function nodeProperties(node) {
  return readProperties(join(nodeDir(node), "gradle.properties"));
}

/** The tree's gradle.properties, as a map: the library's id, name and version. */
export function treeProperties() {
  return readProperties(join(TREE, "gradle.properties"));
}

/** The jar a node's build leaves in build/libs, for the library's version now. */
export function jarOf(node) {
  return join(ROOT, "build", "libs", `${treeProperties().mod_id}-${treeProperties().mod_version}+${node}.jar`);
}

/** The API's own jar, which luminel-api's build leaves in its build/libs, for the library's version now. */
export function apiJar() {
  const { mod_id: id, mod_version: version } = treeProperties();
  return join(ROOT, `${id}-api`, "build", "libs", `${id}-api-${version}.jar`);
}

// Luminel for Shader Packs, the optional jar that writes patched copies of shader packs for Luminel's lights: its
// folder, the line its client half logs as it starts (LuminelPacks), which a dedicated server must never log, and its
// loaders, a jar for each.
const PACKS_PROJECT = join(ROOT, "luminel-packs");
export const PACKS_STARTED = "Luminel for Shader Packs started";
export const PACKS_LOADERS = ["neoforge", "fabric"];

/** Luminel for Shader Packs' gradle.properties, as a map: its id, name, version and the versions it accepts. */
export function packsProperties() {
  return readProperties(join(PACKS_PROJECT, "gradle.properties"));
}

/** The jar Luminel for Shader Packs' build leaves in build/libs for a loader, for its version now. */
export function packsJarOf(loader) {
  return join(ROOT, "build", "libs", `luminel-packs-${packsProperties().mod_version}+${loader}.jar`);
}

/**
 * Downloads a file to the path given through a part file beside it, renamed into place once whole and once the check
 * given, from the part file to a fault or null, finds no fault: so a cut or wrong download never stands for the file.
 */
export async function downloadTo(url, file, { headers = {}, check = async () => null } = {}) {
  const response = await fetch(url, { headers });
  if (!response.ok) {
    throw new Error(`could not download ${url}: ${response.status}`);
  }
  mkdirSync(dirname(file), { recursive: true });
  const part = `${file}.part`;
  writeFileSync(part, Buffer.from(await response.arrayBuffer()));
  const fault = await check(part);
  if (fault) {
    rmSync(part);
    throw new Error(`the download from ${url} ${fault}`);
  }
  renameSync(part, file);
  return file;
}

/** A gradle.properties file as a map, comments left out. */
function readProperties(file) {
  const lines = readFileSync(file, "utf8").split("\n").filter((line) => line.includes("=") && !line.startsWith("#"));
  const pairs = lines.map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]);
  return Object.fromEntries(pairs.map(([key, value]) => [key.trim(), value.trim()]));
}
