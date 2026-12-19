// Plan one job per destination and jar. A manual run uses the assets and notes from an existing GitHub release.
import { execFileSync } from "node:child_process";
import { appendFileSync, mkdirSync, writeFileSync } from "node:fs";
import { loaderOf, nodeProperties, nodes, parseProperties, ROOT, supportedReleases } from "./nodes.mjs";

const LOADERS = { fabric: "Fabric", forge: "Forge", neoforge: "NeoForge" };

function jar(version, node, properties) {
  const { minecraft_version, java_version: java } = properties;
  const loader = loaderOf(node);
  if (!Object.hasOwn(LOADERS, loader) || node !== `${minecraft_version}-${loader}` || !/^\d+$/.test(java)) {
    throw new Error(`Invalid build properties for ${node} in v${version}`);
  }
  const minecraft = supportedReleases(properties).map((release) => release.minecraft_version).join(", ");
  const number = `${version}+${node}`;
  // NeoForge on 1.20.1 reports Forge 47.1. The original 1.1.0 jar required a newer Forge.
  const shared = node === "1.20.1-forge" && properties.forge_version_range === "[47.1,)";
  return {
    node, minecraft, java, number, file: `luminel-${number}.jar`,
    title: `Luminel ${version} for ${LOADERS[loader]} ${minecraft}`,
    loaders: shared ? "forge, neoforge" : loader,
    dependencies: loader === "fabric" ? "fabric-api:required" : "",
  };
}

// The tag check before the build and both upload paths use the same release rules.
export function releaseType(tag) {
  const match = /^v\d+\.\d+\.\d+(?:-(alpha|beta)(?:\.?\d+)?)?$/.exec(tag);
  if (!match) {
    throw new Error("Expected a tag such as v1.2.4, v1.2.4-beta.2 or v1.2.4-alpha.1");
  }
  return match[1] ?? "release";
}

function taggedProperties(tag, node) {
  const path = `refs/tags/${tag}:luminel/versions/${node}/gradle.properties`;
  return parseProperties(execFileSync("git", ["show", path], { cwd: ROOT, encoding: "utf8" }));
}

function releasedNodes(version, assets) {
  const prefix = `luminel-${version}+`;
  const names = [];
  for (const { name } of assets) {
    if (!name.startsWith("luminel-") || name.startsWith("luminel-packs-") || !name.endsWith(".jar")) {
      continue;
    }
    const node = name.slice(prefix.length, -4);
    if (!name.startsWith(prefix) || !/^\d+\.\d+(?:\.\d+)?-(?:fabric|forge|neoforge)$/.test(node)) {
      throw new Error(`Unrecognized Luminel jar in v${version}: ${name}`);
    }
    names.push(node);
  }
  return names.sort();
}

export function plan({ tag, platform, node, projectId, release }, readTagged = taggedProperties) {
  if (releaseType(tag) === "alpha") {
    throw new Error("Alphas go to GitHub only");
  }
  const version = tag.slice(1);
  let platforms = projectId ? ["curseforge", "modrinth"] : ["curseforge"];
  let builds;
  if (release === undefined) {
    builds = nodes().map((name) => jar(version, name, nodeProperties(name)));
  } else {
    if (!["curseforge", "modrinth"].includes(platform)) {
      throw new Error("Choose exactly one platform");
    }
    platforms = [platform];
    if (release.tagName !== tag || release.isDraft || !release.body?.trim()) {
      throw new Error(`Expected a published GitHub release with notes for ${tag}`);
    }
    builds = releasedNodes(version, release.assets)
      .filter((name) => node === "all" || node === name)
      .map((name) => jar(version, name, readTagged(tag, name)));
    if (!builds.length) {
      throw new Error(`No Luminel jar for ${node} in ${tag}`);
    }
  }
  if (platforms.includes("modrinth") && !/^[a-zA-Z0-9]{8}$/.test(projectId ?? "")) {
    throw new Error("Set MODRINTH_PROJECT_ID to the eight-character project ID in the release environment");
  }
  return { include: platforms.flatMap((platform) => builds.map((build) => ({ platform, ...build }))) };
}

function run() {
  if (process.argv[2] === "--release-type") {
    console.log(releaseType(process.argv[3]));
    return;
  }
  const { TAG: tag, PLATFORM: platform, BUILD_NODE: node, MODRINTH_PROJECT_ID: projectId } = process.env;
  const manual = process.env.GITHUB_EVENT_NAME === "workflow_dispatch";
  const gh = (command, ...args) => execFileSync("gh",
    ["release", command, tag, "--repo", process.env.GITHUB_REPOSITORY, ...args], { encoding: "utf8" });
  const type = releaseType(tag);
  const release = manual ? JSON.parse(gh("view", "--json", "tagName,isDraft,body,assets")) : undefined;
  const matrix = plan({ tag, platform, node, projectId, release });
  if (manual) {
    mkdirSync("dist", { recursive: true });
    gh("download", "--dir", "dist", ...matrix.include.flatMap(({ file }) => ["--pattern", file]));
    writeFileSync("dist/release-notes.md", release.body);
  } else if (!projectId) {
    console.log("::notice::Modrinth uploads are off until MODRINTH_PROJECT_ID is configured.");
  }
  appendFileSync(process.env.GITHUB_OUTPUT, `matrix=${JSON.stringify(matrix)}\nrelease-type=${type}\n`);
}

if (import.meta.main) {
  run();
}
