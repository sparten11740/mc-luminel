import assert from "node:assert/strict";
import test from "node:test";
import { bootsOf } from "./boot.mjs";
import { jarOf, loaderOf, nodeProperties, nodes, parseProperties } from "./nodes.mjs";
import { plan, releaseType } from "./upload.mjs";

const tag = "v1.2.4";
const projectId = "abcd1234";
const release = {
  tagName: tag, isDraft: false, body: "A fix",
  assets: [
    { name: "luminel-1.2.4+26.4-fabric.jar" },
    { name: "luminel-1.2.4+1.20.1-forge.jar" },
    { name: "luminel-packs-0.1.0-alpha.26+fabric.jar" },
  ],
};
const manual = { tag, release, projectId, platform: "modrinth", node: "all" };

// Keep these tests runnable in a shallow checkout without historical tags.
function propertiesAt(ref, node) {
  if (node === "1.20.1-forge") {
    const range = ref === "v1.1.0" ? "" : "forge_version_range=[47.1,)";
    return parseProperties(`minecraft_version=1.20.1\njava_version=17\n${range}`);
  }
  assert.equal(ref, tag);
  assert.equal(node, "26.4-fabric");
  return parseProperties("minecraft_version=26.4\njava_version=25");
}

test("the pre-build tag check and upload planner agree on releases, betas and GitHub-only alphas", () => {
  assert.equal(releaseType(tag), "release");
  for (const beta of ["v1.2.5-beta", "v1.2.5-beta.2", "v1.2.5-beta2"]) {
    assert.equal(releaseType(beta), "beta");
    assert.ok(plan({ tag: beta }).include.every((job) => job.number.startsWith(beta.slice(1) + "+")));
  }
  assert.equal(releaseType("v1.2.5-alpha.1"), "alpha");
  assert.throws(() => plan({ tag: "v1.2.5-alpha.1" }), /GitHub only/);
  for (const invalid of ["1.2.5", "v1.2", "v1.2.5-beta.", "v1.2.5-rc.1", "--help"]) {
    assert.throws(() => releaseType(invalid), /Expected a tag/);
    assert.throws(() => plan({ tag: invalid }), /Expected a tag/);
  }
});

test("automatic uploads keep CurseForge and add a separate Modrinth job per jar when configured", () => {
  const existing = plan({ tag }).include;
  assert.deepEqual(existing.map((job) => job.node), nodes());
  assert.ok(existing.every((job) => job.platform === "curseforge"));
  const both = plan({ tag, projectId }).include;
  assert.deepEqual(both, [...existing, ...existing.map((job) => ({ ...job, platform: "modrinth" }))]);
  assert.equal(new Set(existing.map((job) => job.number)).size, nodes().length);
});

// The builds whose one jar serves several Minecraft versions, with those versions.
const SHARED_JARS = {
  "26.1.2-fabric": ["26.1", "26.1.1", "26.1.2"],
  "26.1.2-neoforge": ["26.1", "26.1.1", "26.1.2"],
  "26.4-neoforge": ["26.4", "26.4.1"],
};

test("a shared jar covers all its releases on both platforms", () => {
  const jobs = plan({ tag: "v1.2.5", projectId }).include;
  const shared = jobs.filter((job) => job.minecraft.includes(","));
  assert.deepEqual([...new Set(shared.map((job) => job.node))], Object.keys(SHARED_JARS));
  for (const [node, versions] of Object.entries(SHARED_JARS)) {
    const uploads = jobs.filter((job) => job.node === node);
    assert.deepEqual(uploads.map((job) => job.platform), ["curseforge", "modrinth"]);
    for (const job of uploads) {
      assert.equal(job.minecraft, versions.join(", "));
      assert.equal(job.file, `luminel-1.2.5+${node}.jar`);
    }
  }
});

test("each server of a shared jar uses that jar and matching dependencies", () => {
  for (const [node, versions] of Object.entries(SHARED_JARS)) {
    const loader = loaderOf(node);
    const boots = bootsOf(node);
    assert.deepEqual(boots.map((boot) => boot.name), versions.map((mc) => `${mc}-${loader}`));
    for (const [index, { jars, server }] of boots.entries()) {
      assert.equal(jars[0], jarOf(node));
      const mc = versions[index];
      if (loader === "fabric") {
        assert.ok(server.launcher.includes(`/loader/${mc}/`));
        assert.ok(server.extraMods[0].endsWith(`+${mc}.jar`));
      } else {
        assert.ok(server.installer.includes(`/neoforge/${mc.split(".").length === 2 ? `${mc}.0` : mc}.`));
      }
    }
  }
});

test("a retry advertises only the Minecraft versions supported at that tag", () => {
  const node = "26.1.2-fabric";
  const assets = [{ name: `luminel-1.2.4+${node}.jar` }];
  const options = { ...manual, release: { ...release, assets } };
  const old = { minecraft_version: "26.1.2", java_version: "25" };
  assert.equal(plan(options, () => old).include[0].minecraft, "26.1.2");
  assert.equal(plan(options, () => nodeProperties(node)).include[0].minecraft, "26.1, 26.1.1, 26.1.2");
});

test("a manual upload only sends the chosen platform the Luminel jars in that release", () => {
  const jobs = plan(manual, propertiesAt).include;
  assert.equal(jobs.length, 2);
  assert.ok(jobs.every((job) => job.platform === "modrinth"));
  assert.deepEqual(jobs.find((job) => job.node === "26.4-fabric"), {
    platform: "modrinth", node: "26.4-fabric", number: "1.2.4+26.4-fabric", title: "Luminel 1.2.4 for Fabric 26.4",
    file: "luminel-1.2.4+26.4-fabric.jar", loaders: "fabric", java: "25", minecraft: "26.4",
    dependencies: "fabric-api:required",
  });
});

test("a single CurseForge retry keeps both 1.20.1 loaders without needing Modrinth credentials", () => {
  const options = { ...manual, platform: "curseforge", projectId: "", node: "1.20.1-forge" };
  const jobs = plan(options, propertiesAt).include;
  assert.equal(jobs.length, 1);
  assert.equal(jobs[0].platform, "curseforge");
  assert.equal(jobs[0].loaders, "forge, neoforge");
  assert.equal(jobs[0].dependencies, "");
  const old = { ...release, tagName: "v1.1.0", assets: [{ name: "luminel-1.1.0+1.20.1-forge.jar" }] };
  assert.equal(plan({ ...options, tag: old.tagName, release: old }, propertiesAt).include[0].loaders, "forge");
});

test("all includes retired builds and reads the metadata at the release tag", () => {
  const assets = [{ name: "luminel-1.2.4+1.20.4-fabric.jar" }, release.assets[0]];
  const jobs = plan({ ...manual, release: { ...release, assets } }, (ref, node) => {
    assert.equal(ref, tag);
    return node === "1.20.4-fabric"
      ? { minecraft_version: "1.20.4", java_version: "17" }
      : { minecraft_version: "26.4", java_version: "25" };
  }).include;
  assert.deepEqual(jobs.map((job) => [job.file, job.java]), [[assets[0].name, "17"], [assets[1].name, "25"]]);
});

test("a manual upload fails before publishing a partial or mislabeled release", () => {
  for (const name of ["luminel-1.2.4+26.4-quilt.jar", "luminel-1.2.3+26.4-fabric.jar", "luminel-1.2.4+../x.jar"]) {
    const assets = [...release.assets, { name }];
    assert.throws(() => plan({ ...manual, release: { ...release, assets } }), /Unrecognized Luminel jar/);
  }
  for (const invalid of [{ minecraft_version: "26.4" }, { minecraft_version: "26.3", java_version: "25" }]) {
    assert.throws(() => plan({ ...manual, node: "26.4-fabric" }, () => invalid), /Invalid build properties/);
  }
});

test("manual runs reject incomplete or ambiguous requests instead of falling back to automatic uploads", () => {
  for (const change of [{ platform: "" }, { platform: "both" }, { node: "26.3-fabric" }, { node: "" },
    { projectId: "" }, { projectId: "slug" }, { tag: "v1.2.4-alpha.1" }, { tag: "--help" },
    { release: { ...release, tagName: "v1.2.3" } }, { release: { ...release, isDraft: true } },
    { release: { ...release, body: " " } }]) {
    assert.throws(() => plan({ ...manual, ...change }, propertiesAt));
  }
});
