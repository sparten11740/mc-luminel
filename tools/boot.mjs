#!/usr/bin/env node
// Boots each built jar, with Luminel for Shader Packs where supported, on a real dedicated server of its loader:
// both are client-only, so the server must start and stop cleanly, treat them as client-only and never start either's
// client half.
//
//   node tools/boot.mjs [node...]
//   node tools/boot.mjs --matrix
//
// Each node boots on all Minecraft releases its jar serves. --matrix lists one GitHub Actions job per build node.
// Servers are kept in build/boot/<minecraft>-<loader>/, each boot with a fresh world and mods folder. Java comes from
// JAVA_HOME_<version>_*, ~/.gradle/jdks or macOS's java_home. Exits 0 when every boot held, 1 when one failed.
import { spawn, spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { once } from "node:events";
import { closeSync, copyFileSync, existsSync, mkdirSync, openSync, readdirSync, readFileSync, rmSync, writeFileSync }
  from "node:fs";
import { homedir } from "node:os";
import { basename, join, resolve } from "node:path";
import { createInterface } from "node:readline";
import { fileURLToPath } from "node:url";
import { CLIENT_STARTED, downloadTo, jarOf, loaderOf, nodeProperties, nodes as allNodes, PACKS_STARTED, packsJarOf,
  packsProperties, ROOT, supportedReleases, treeProperties } from "./nodes.mjs";

const BOOTS = join(ROOT, "build", "boot");
// How long a server may take to start, the first time fetching the game, in seconds.
const BOOT_SECONDS = 600;
// The Fabric installer whose server launcher Fabric boots start from.
const FABRIC_INSTALLER = "1.1.2";
const ARGS_FILE = process.platform === "win32" ? "win_args.txt" : "unix_args.txt";
const NEOFORGED_MAVEN = "https://maven.neoforged.net/releases";
const FABRIC_API_MAVEN = "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api";

/** Forge and NeoForge both launch with the argument file written by the installer. */
function installedServer(maven, path, version) {
  const artifact = path.split("/").at(-1);
  const argsFile = `libraries/${path}/${version}/${ARGS_FILE}`;
  return {
    installer: `${maven}/${path}/${version}/${artifact}-${version}-installer.jar`,
    argsFile,
    launch: () => [`@${argsFile}`, "nogui"],
    extraMods: [],
  };
}

/** A Fabric server on the oldest loader the node's jar accepts, with the node's Fabric API beside Luminel. */
function fabricServer(node) {
  const launcher = `https://meta.fabricmc.net/v2/versions/loader/${node.minecraft_version}/`
    + `${node.fabric_loader_min_version}/${FABRIC_INSTALLER}/server/jar`;
  const fabricApi = node.fabric_api_version;
  return {
    launcher,
    launch: () => ["-jar", "fabric-server-launch.jar", "nogui"],
    extraMods: [`${FABRIC_API_MAVEN}/${fabricApi}/fabric-api-${fabricApi}.jar`],
  };
}

const SERVERS = {
  fabric: fabricServer,
  neoforge: (node) => installedServer(NEOFORGED_MAVEN, "net/neoforged/neoforge", node.neo_version),
  forge: (node) => installedServer("https://maven.minecraftforge.net", "net/minecraftforge/forge",
    `${node.minecraft_version}-${node.forge_version}`),
};

/** Keep the same jars for every release of the node, with separate server installs and worlds. */
export function bootsOf(name) {
  const properties = nodeProperties(name);
  const loader = loaderOf(name);
  const jars = [jarOf(name)];
  const ids = [treeProperties().mod_id];
  if (Number(properties.java_version) >= Number(packsProperties().java_version)) {
    jars.push(packsJarOf(loader));
    ids.push(packsProperties().mod_id);
  }
  return supportedReleases(properties).map((node) => ({
    name: `${node.minecraft_version}-${loader}`, loader, java: node.java_version, jars, ids,
    server: SERVERS[loader](node),
  }));
}

// --- Java ------------------------------------------------------------------------------------------------------------

/** The java binaries a few levels under a folder, as JDKs lay them out (bin/java, Contents/Home/bin/java). */
function javasUnder(folder, depth = 4) {
  const binary = join(folder, "bin", process.platform === "win32" ? "java.exe" : "java");
  if (existsSync(binary)) {
    return [binary];
  }
  if (depth === 0 || !existsSync(folder)) {
    return [];
  }
  return readdirSync(folder, { withFileTypes: true }).filter((entry) => entry.isDirectory())
    .flatMap((entry) => javasUnder(join(folder, entry.name), depth - 1));
}

function majorVersion(java) {
  const report = spawnSync(java, ["-XshowSettings:properties", "-version"], { encoding: "utf8" }).stderr ?? "";
  return report.match(/java\.specification\.version = (\d+)/)?.[1];
}

function javaFor(version) {
  const fromCi = Object.entries(process.env).filter(([key]) => key.startsWith(`JAVA_HOME_${version}_`))
    .map(([, home]) => home);
  const fromMac = process.platform === "darwin"
    ? [spawnSync("/usr/libexec/java_home", ["-v", version], { encoding: "utf8" }).stdout.trim()]
    : [];
  const homes = [...fromCi, join(homedir(), ".gradle", "jdks"), ...fromMac, process.env.JAVA_HOME].filter(Boolean);
  return homes.flatMap((home) => javasUnder(home)).find((java) => majorVersion(java) === version);
}

// --- Installing ------------------------------------------------------------------------------------------------------

/** Downloads a file once, kept under build/boot/downloads for the next run. */
async function download(url, check) {
  const file = join(BOOTS, "downloads", new URL(url).pathname.slice(1).replace(/[^\w.+-]/g, "_"));
  return existsSync(file) ? file : downloadTo(url, file, { check });
}

/** Checks a Maven download against the SHA-256 the repository publishes beside it. */
function mavenSha256(url) {
  return async (file) => {
    const response = await fetch(`${url}.sha256`);
    if (!response.ok) {
      return `has no SHA-256 published beside it (${response.status})`;
    }
    const published = (await response.text()).trim().split(/\s+/)[0];
    const actual = createHash("sha256").update(readFileSync(file)).digest("hex");
    return actual === published ? null : `has SHA-256 ${actual}, not the ${published} published beside it`;
  };
}

/** Installs a boot's server, unless an earlier run did. */
async function install(boot, folder, java) {
  mkdirSync(folder, { recursive: true });
  // Fabric's launcher is made for each request, so no hash is published for it.
  if (boot.server.launcher) {
    copyFileSync(await download(boot.server.launcher), join(folder, "fabric-server-launch.jar"));
    return;
  }
  // Written once the installer has finished, naming it, so a cut-off install or another NeoForge starts afresh.
  const installed = join(folder, "installed.ok");
  if (existsSync(installed) && readFileSync(installed, "utf8").trim() === boot.server.installer
    && existsSync(join(folder, boot.server.argsFile))) {
    return;
  }
  const installer = await download(boot.server.installer, mavenSha256(boot.server.installer));
  // The installer's report outgrows a pipe's buffer.
  const log = join(folder, "installer.log");
  const output = openSync(log, "w");
  const done = spawnSync(java, ["-jar", installer, "--installServer", folder],
    { cwd: folder, stdio: ["ignore", output, output] });
  closeSync(output);
  if (done.status !== 0 || !existsSync(join(folder, boot.server.argsFile))) {
    throw new Error(`the installer failed, exit ${done.status}: see ${log}`);
  }
  writeFileSync(installed, `${boot.server.installer}\n`);
}

/** A fresh world and mods folder for a boot. */
async function prepare(boot, folder) {
  for (const stale of ["mods", "world", "logs"]) {
    rmSync(join(folder, stale), { recursive: true, force: true });
  }
  mkdirSync(join(folder, "mods"));
  boot.jars.forEach((jar) => copyFileSync(jar, join(folder, "mods", basename(jar))));
  for (const url of boot.server.extraMods) {
    copyFileSync(await download(url, mavenSha256(url)), join(folder, "mods", basename(new URL(url).pathname)));
  }
  writeFileSync(join(folder, "eula.txt"), "eula=true\n");
  // A small flat world on any free port, so boots start quickly and beside a running game.
  writeFileSync(join(folder, "server.properties"), ["online-mode=false", "server-port=0", "level-type=minecraft\\:flat",
    "generate-structures=false", "spawn-protection=0", "view-distance=4", "simulation-distance=4", ""].join("\n"));
}

// --- Booting ---------------------------------------------------------------------------------------------------------

// How each loader's log lists a client-only mod: NeoForge lists it by name (which may hold spaces), version and id;
// Fabric leaves it out.
const LISTED = {
  forge: { line: (id) => new RegExp(`\\b${id}-[\\w.+-]+\\.jar`), expected: true },
  neoforge: { line: (id) => new RegExp(`^\\s+\\S.* \\S+ \\(${id}\\)$`), expected: true },
  fabric: { line: (id) => new RegExp(`^\\s*- ${id} `), expected: false },
};

/** Notes what a server's log line says: either mod listed, either's client half starting, or the server up. */
function note(line, seen, server, listedLines) {
  listedLines.forEach((listedLine, at) => {
    seen.listed[at] ||= listedLine.test(line);
  });
  seen.clientStarted ||= line.includes(CLIENT_STARTED) || line.includes(PACKS_STARTED);
  if (!seen.up && /Done \(\d/.test(line)) {
    seen.up = true;
    server.stdin.write("stop\n");
  }
}

/** Starts a boot's server, stops it once it is up, and says what it saw. */
async function run(boot, folder, java) {
  const { ids } = boot;
  const seen = { listed: ids.map(() => false), clientStarted: false, up: false };
  const listedLines = ids.map((id) => LISTED[boot.loader].line(id));
  const server = spawn(java, boot.server.launch(), { cwd: folder, stdio: ["pipe", "pipe", "pipe"] });
  const timer = setTimeout(() => server.kill("SIGKILL"), BOOT_SECONDS * 1000);
  createInterface({ input: server.stdout }).on("line", (line) => note(line, seen, server, listedLines));
  createInterface({ input: server.stderr }).on("line", (line) => note(line, seen, server, listedLines));
  const [exit] = await once(server, "exit");
  clearTimeout(timer);
  // Forge 47 reports the discovered mod files at debug level.
  const debug = join(folder, "logs", "debug.log");
  if (boot.loader === "forge" && existsSync(debug)) {
    const text = readFileSync(debug, "utf8");
    listedLines.forEach((pattern, at) => { seen.listed[at] ||= pattern.test(text); });
  }
  return { ...seen, exit };
}

/** Boots one jar on its server; whether it held. */
async function boot(item) {
  const folder = join(BOOTS, item.name);
  const java = javaFor(item.java);
  if (!java) {
    console.log(`  FAIL ${item.name}: no Java ${item.java} found`);
    return false;
  }
  const missing = item.jars.find((jar) => !existsSync(jar));
  if (missing) {
    console.log(`  FAIL ${item.name}: no jar at ${missing}; run ./gradlew assemble`);
    return false;
  }
  await install(item, folder, java);
  await prepare(item, folder);
  const seen = await run(item, folder, java);
  const listedAsExpected = seen.listed.every((listed) => listed === LISTED[item.loader].expected);
  const held = listedAsExpected && !seen.clientStarted && seen.up && seen.exit === 0;
  const listing = seen.listed.every(Boolean) ? "listed" : seen.listed.some(Boolean) ? "one listed" : "not listed";
  const what = [listing, seen.clientStarted ? "client half STARTED" : "client half idle",
    seen.up ? "up" : "never up", `exit ${seen.exit ?? "none"}`].join(", ");
  console.log(`  ${held ? "ok  " : "FAIL"} ${item.name}: ${what}`);
  return held;
}

/** The nodes and the Java each runs on, as a GitHub Actions matrix. */
function matrix(nodes) {
  const include = nodes.map((node) => ({ node, java: nodeProperties(node).java_version }));
  return JSON.stringify({ include });
}

async function main() {
  const named = process.argv.slice(2).filter((arg) => !arg.startsWith("--"));
  const nodes = named.length ? named : allNodes();
  if (process.argv.includes("--matrix")) {
    console.log(matrix(nodes));
    return 0;
  }
  const failed = [];
  for (const item of nodes.flatMap(bootsOf)) {
    try {
      if (!(await boot(item))) {
        failed.push(item.name);
      }
    } catch (error) {
      console.log(`  FAIL ${item.name}: ${error.message}`);
      failed.push(item.name);
    }
  }
  console.log(failed.length === 0
    ? "\nEvery jar booted."
    : `\n${failed.length} failed (logs in build/boot/<boot>/logs):\n  ${failed.join("\n  ")}`);
  return failed.length === 0 ? 0 : 1;
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  process.exit(await main());
}
