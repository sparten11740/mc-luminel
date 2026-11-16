#!/usr/bin/env node
// Boots each built jar on a real dedicated server of its loader, as players install it, and says whether the server
// came through: Luminel is client-only, so a server with it in its mods folder must start, run and stop as if it were
// not there. Each node's jar in build/libs boots on the loader version its node names (Fabric on the oldest loader the
// jar accepts, with the node's Fabric API), beside Luminel for Shader Packs' jar for its loader, client-only too, which
// one jar a loader serves every node with. A boot holds when the server treats both jars as client-only (NeoForge
// lists the mods, Fabric leaves them out of its list), finishes starting, never starts either's client half ("Luminel
// started" and "Luminel for Shader Packs started" never logged) and stops cleanly when told to.
//
//   node tools/boot.mjs [node...]
//   node tools/boot.mjs --matrix
//
// With no node named, every node boots. --matrix prints the nodes and their Java versions as a GitHub Actions matrix,
// for CI to boot each in a job of its own. Servers are installed under build/boot/<node>/ and kept for the next run;
// each boot starts with a fresh world and mods folder, and leaves its log in build/boot/<node>/logs/latest.log. Java
// comes from JAVA_HOME_<version>_* (as GitHub's setup-java sets them), Gradle's toolchains in ~/.gradle/jdks, or
// macOS's java_home. The exit code is 0 when every boot held and 1 when one failed.
import { spawn, spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { once } from "node:events";
import { closeSync, copyFileSync, existsSync, mkdirSync, openSync, readdirSync, readFileSync, rmSync, writeFileSync }
  from "node:fs";
import { homedir } from "node:os";
import { basename, join } from "node:path";
import { createInterface } from "node:readline";
import { CLIENT_STARTED, downloadTo, jarOf, loaderOf, nodeProperties, nodes as allNodes, PACKS_STARTED, packsJarOf,
  packsProperties, ROOT, treeProperties } from "./nodes.mjs";

const BOOTS = join(ROOT, "build", "boot");
// How long a server may take to start, the first time with the game and its libraries to fetch, in seconds.
const BOOT_SECONDS = 600;
// The Fabric installer whose server launcher Fabric boots start from.
const FABRIC_INSTALLER = "1.1.2";
// The argument file an installed NeoForge server starts from, by system.
const ARGS_FILE = process.platform === "win32" ? "win_args.txt" : "unix_args.txt";
// The Maven repository the NeoForge installers come from.
const NEOFORGED_MAVEN = "https://maven.neoforged.net/releases";
// Where Fabric API's builds come from.
const FABRIC_API_MAVEN = "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api";

/**
 * A NeoForge server: its installer, a Maven artifact of the version given, and the argument file the installer writes,
 * which the server starts from.
 */
function neoForgeServer(node) {
  const version = node.neo_version;
  const argsFile = `libraries/net/neoforged/neoforge/${version}/${ARGS_FILE}`;
  return {
    installer: `${NEOFORGED_MAVEN}/net/neoforged/neoforge/${version}/neoforge-${version}-installer.jar`,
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

// The server a jar boots on, by loader, made from its node's properties.
const SERVERS = { fabric: fabricServer, neoforge: neoForgeServer };

/** The boot of one node: its jar on a server of its own loader. */
function bootOf(name) {
  const node = nodeProperties(name);
  const loader = loaderOf(name);
  return { name, loader, java: node.java_version, jars: [jarOf(name), packsJarOf(loader)],
    server: SERVERS[loader](node) };
}

// --- Java ------------------------------------------------------------------------------------------------------------

/** The java binaries under a folder, a few levels down, as JDKs lay them out (bin/java, Contents/Home/bin/java). */
function javasUnder(folder, depth = 4) {
  const binary = join(folder, "bin", "java");
  if (existsSync(binary)) {
    return [binary];
  }
  if (depth === 0 || !existsSync(folder)) {
    return [];
  }
  return readdirSync(folder, { withFileTypes: true }).filter((entry) => entry.isDirectory())
    .flatMap((entry) => javasUnder(join(folder, entry.name), depth - 1));
}

/** The major version a java binary runs, read from its own report. */
function majorVersion(java) {
  const report = spawnSync(java, ["-XshowSettings:properties", "-version"], { encoding: "utf8" }).stderr ?? "";
  return report.match(/java\.specification\.version = (\d+)/)?.[1];
}

/** A java binary of the major version given, or nothing. */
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

/**
 * Downloads a file, once: kept under build/boot/downloads, named by its whole address, for the next run, and checked as
 * it arrives by the check given, if any.
 */
async function download(url, check) {
  const file = join(BOOTS, "downloads", new URL(url).pathname.slice(1).replace(/[^\w.+-]/g, "_"));
  return existsSync(file) ? file : downloadTo(url, file, { check });
}

/** The check of a download from a Maven repository: its SHA-256 must be the one the repository publishes beside it. */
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

/** Installs a boot's server into its folder, unless it is there from an earlier run. */
async function install(boot, folder, java) {
  mkdirSync(folder, { recursive: true });
  // Fabric's launcher is made for each request, so no hash is published for it.
  if (boot.server.launcher) {
    copyFileSync(await download(boot.server.launcher), join(folder, "fabric-server-launch.jar"));
    return;
  }
  // Written once the installer has finished, so a server cut off part-way through installing is installed afresh.
  const installed = join(folder, "installed.ok");
  if (existsSync(installed)) {
    return;
  }
  const installer = await download(boot.server.installer, mavenSha256(boot.server.installer));
  // The installer reports every file it patches, far more than a pipe's buffer holds, so it reports to a file.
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

/** A fresh world and mods folder for a boot: its jars and what the server needs beside them. */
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

// How each loader's server treats a client-only jar, as its log's list of mods shows: NeoForge lists the mod, by its
// name (which may hold spaces), version and id, and makes none of its entry point on a server; Fabric leaves a mod
// marked for clients out of the list altogether.
const LISTED = {
  neoforge: { line: (id) => new RegExp(`^\\s+\\S.* \\S+ \\(${id}\\)$`), expected: true },
  fabric: { line: (id) => new RegExp(`^\\s*- ${id} `), expected: false },
};

/**
 * Notes what a server's log line says: Luminel and Luminel for Shader Packs in its loader's list, either's client half
 * starting, or the server up.
 */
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

/**
 * Starts a boot's server, stops it once it is up, and says what it saw: each mod listed, either's client half, its
 * exit.
 */
async function run(boot, folder, java) {
  const ids = [treeProperties().mod_id, packsProperties().mod_id];
  const seen = { listed: ids.map(() => false), clientStarted: false, up: false };
  const listedLines = ids.map((id) => LISTED[boot.loader].line(id));
  const server = spawn(java, boot.server.launch(), { cwd: folder, stdio: ["pipe", "pipe", "pipe"] });
  const timer = setTimeout(() => server.kill("SIGKILL"), BOOT_SECONDS * 1000);
  createInterface({ input: server.stdout }).on("line", (line) => note(line, seen, server, listedLines));
  createInterface({ input: server.stderr }).on("line", (line) => note(line, seen, server, listedLines));
  const [exit] = await once(server, "exit");
  clearTimeout(timer);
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
  for (const item of nodes.map(bootOf)) {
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

process.exit(await main());
