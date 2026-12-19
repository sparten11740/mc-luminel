// The Stonecutter tree's nodes, their properties and jars, and downloading a file, shared by the tools.
import { execFileSync } from "node:child_process";
import { existsSync, mkdirSync, readdirSync, readFileSync, renameSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

/** The repository's root, and the tree's folder in it. */
export const ROOT = join(dirname(fileURLToPath(import.meta.url)), "..");
export const TREE = join(ROOT, "luminel");

// Git for Windows ships the shell that both gradlew and Blockpilot's Windows sh launcher expect.
let bash;

/** Keeps each argument intact, including a whole Blockpilot script, for spawn or spawnSync. */
export function shellScript(file, args) {
  if (process.platform !== "win32") {
    return [file, args];
  }
  bash ??= join(execFileSync("git", ["--exec-path"], { encoding: "utf8" }).trim(), "../../../bin/bash.exe");
  return [bash, [file, ...args]];
}

/** Waits between synchronous game commands, including while the game is paused and ticks do not advance. */
export function sleep(seconds) {
  Atomics.wait(new Int32Array(new SharedArrayBuffer(4)), 0, 0, seconds * 1000);
}

// Logged as Luminel's client half starts: a dedicated server must never log it.
export const CLIENT_STARTED = "Luminel started";

/** Every node, by name, in order: each folder in luminel/versions with a gradle.properties. */
export function nodes() {
  return readdirSync(join(TREE, "versions")).filter((node) => existsSync(join(nodeDir(node), "gradle.properties")))
    .sort();
}

export function nodeDir(node) {
  return join(TREE, "versions", node);
}

/** Where a node's dev client plays: its world, logs, settings and mods. */
export function runDir(node) {
  return join(nodeDir(node), "run");
}

/** The node the sources are checked in for. */
export function checkedIn() {
  return readFileSync(join(TREE, "stonecutter.gradle.kts"), "utf8").match(/^stonecutter active "([^"]+)"/m)[1];
}

export function loaderOf(node) {
  return node.slice(node.lastIndexOf("-") + 1);
}

export function nodeProperties(node) {
  return readProperties(join(nodeDir(node), "gradle.properties"));
}

/** Supported Minecraft releases, oldest first, with the matching Fabric API or NeoForge for each server boot. */
export function supportedReleases(properties) {
  const releases = [properties];
  for (const [key, version] of Object.entries(properties)) {
    const match = /^(fabric_api_version|neo_version)\.(\d+\.\d+(?:\.\d+)?)$/.exec(key);
    if (match) {
      releases.push({ ...properties, minecraft_version: match[2], [match[1]]: version });
    }
  }
  return releases.sort((a, b) => a.minecraft_version.localeCompare(b.minecraft_version, "en", { numeric: true }));
}

/** Whether a node's Minecraft version is the one given or later, as "26.3" against 26.2 or 1.21.11. */
export function minecraftAtLeast(node, version) {
  const have = nodeProperties(node).minecraft_version.split(".").map(Number);
  const want = version.split(".").map(Number);
  const differs = [...have.keys(), ...want.keys()].find((at) => (have[at] ?? 0) !== (want[at] ?? 0));
  return differs === undefined || (have[differs] ?? 0) > (want[differs] ?? 0);
}

/** The library's id, name and version. */
export function treeProperties() {
  return readProperties(join(TREE, "gradle.properties"));
}

export function jarOf(node) {
  return join(ROOT, "build", "libs", `${treeProperties().mod_id}-${treeProperties().mod_version}+${node}.jar`);
}

export function apiJar() {
  const { mod_id: id, mod_version: version } = treeProperties();
  return join(ROOT, `${id}-api`, "build", "libs", `${id}-api-${version}.jar`);
}

// Luminel for Shader Packs: its folder, the line its client half logs (never on a server) and its loaders.
const PACKS_PROJECT = join(ROOT, "luminel-packs");
export const PACKS_STARTED = "Luminel for Shader Packs started";
export const PACKS_LOADERS = ["neoforge", "fabric"];

export function packsProperties() {
  return readProperties(join(PACKS_PROJECT, "gradle.properties"));
}

export function packsJarOf(loader) {
  return join(ROOT, "build", "libs", `luminel-packs-${packsProperties().mod_version}+${loader}.jar`);
}

/** Luminel for Shader Packs' dev jar for a loader, with the held patches: for the play tests, never for players. */
export function packsDevJarOf(loader) {
  return join(ROOT, "build", "devlibs", `dev-held-luminel-packs-${packsProperties().mod_version}+${loader}.jar`);
}

/** The file names of the patches held from players, which only the dev jars may carry. */
export function heldPatches() {
  const folder = join(PACKS_PROJECT, "src", "held", "resources", "dev", "luminel", "packs", "patches");
  return existsSync(folder) ? readdirSync(folder).filter((name) => name.endsWith(".patch")) : [];
}

/**
 * Downloads a file through a part file renamed into place once whole and `check` (part file to a fault or null) finds
 * no fault, so a cut or wrong download never stands for the file.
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

/** The middle of some numbers, or the mean of the middle two where they are even in count. */
export function median(values) {
  const sorted = values.toSorted((a, b) => a - b);
  const mid = Math.floor(values.length / 2);
  return sorted.length % 2 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

function readProperties(file) {
  return parseProperties(readFileSync(file, "utf8"));
}

/** A gradle.properties file from the working tree or a release tag, as a map. */
export function parseProperties(text) {
  const lines = text.split("\n").filter((line) => line.includes("=") && !line.startsWith("#"));
  const pairs = lines.map((line) => [line.slice(0, line.indexOf("=")), line.slice(line.indexOf("=") + 1)]);
  return Object.fromEntries(pairs.map(([key, value]) => [key.trim(), value.trim()]));
}
