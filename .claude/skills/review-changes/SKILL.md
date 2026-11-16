---
name: review-changes
description: Review Luminel's uncommitted changes (staged, unstaged and untracked) against this repo's own rules (AGENTS.md, docs/plan.md) for correctness, open/closed design, the layers of shared code, version trees and loader halves, simplicity, consistency, duplication and hygiene, and report ranked findings. Use before every commit, when asked to check or review the working tree. Pass "fix" to apply the findings afterwards.
---

# Review changes

Review everything that is not committed yet and report what should change before it is. This is a review, not a
rewrite: do not edit files unless the arguments contain `fix` (see the end).

## 0. Project rules

Read `AGENTS.md` at the repo root first: it holds the rules this review enforces (client only, the layout of shared
code, version trees and loader halves, other mods, cost, code style and workflow). Then read the sections of
`docs/plan.md` the change touches: what it decides is what the change must do, and a change that does otherwise must
say so in the plan. The checks below apply on top of the general ones; where they are more specific, they win.

If the directory is not a git repository, or has no commits yet, say so and stop: there is nothing to diff against.

## 1. Collect the change set

From the repo root:

```sh
git status --short
git diff HEAD --stat
git diff HEAD
```

`git diff HEAD` misses untracked files, so read every untracked file in full (`git status --short` lists them with
`??`; expand untracked directories with `git ls-files --others --exclude-standard`). For modified files, read enough
of the surrounding code to judge the change in context, not just the hunks. Skip binary files but note whether a
script wrote them.

## 2. Mechanical checks

Run these and treat any failure as a finding:

- **Build:** `./gradlew build --console=plain` compiles all ten nodes. Report compiler errors and new warnings in
  changed files. A quicker `./gradlew :luminel:<node>:build` helps while fixing, but the verdict needs the full build:
  a change in shared code reaches every node, and a change in `src/1.21.11` reaches 1.21.11 and every 26.x node.
- **Jar audit:** after the build, `node tools/audit.mjs` prints `Every jar holds up`.
- **Server boots:** when the change touches a loader's build, a metadata template, an entry point or anything a server
  might load, `node tools/boot.mjs` (every node, or those touched) boots each jar on a real dedicated server, which
  must start and stop cleanly without starting Luminel's client half.
- **Boundaries:** these print nothing:
  - loaders are reached only from their own halves:
    `git grep -nlE '^import (net\.neoforged|net\.fabricmc)' -- luminel/src | grep -v '/platform/'`;
  - other mods are never compiled against, Blockpilot's API only by the play tests' source set and Veil only by the
    one class of the 1.21.1 tree that calls it:
    `git grep -nlE '^import (foundry\.veil|net\.irisshaders|dev\.blockpilot)' -- luminel/src ':!luminel/src/playtest'
    ':!luminel/src/1.21.1/java/dev/luminel/render/VeilLights.java'`;
  - dependencies point one way (AGENTS.md, Rules): no package outside the tests imports one above it, nor the client
    at the root of `dev.luminel` (`Luminel` aside), with `P='luminel/src/*/java/dev/luminel'`,
    `T=':!luminel/src/test'` and `R='(client|platform)\.|[A-Z]'`:
    `git grep -nE "^import dev\.luminel\.((backend|compat|lightfiles|render)\.|$R)" -- "$P/lights/*" "$T"`,
    `git grep -nE "^import dev\.luminel\.(render\.|$R)" -- "$P/backend/*" "$P/compat/*" "$P/lightfiles/*" "$T"` and
    `git grep -nE "^import dev\.luminel\.($R)" -- "$P/render/*" "$T"`, each `| grep -v '\.Luminel;'`.
- **Width:** no comment line passes 120 columns, and code lines stay within it too:
  `git diff HEAD --name-only --diff-filter=d | grep -E '\.(java|kts|mjs)$' |
  xargs awk 'length > 120 {print FILENAME": "FNR}'` (add untracked files to the list).
- **Stonecutter:** the checked-in node is still `1.21.11-neoforge` (`stonecutter active` in
  `luminel/stonecutter.gradle.kts`), every `//? if` block is closed, and a version tree holds no condition for versions
  outside its range.
- **Docs:** `README.md` (short), `AGENTS.md` (agents) and `docs/plan.md` still say what the code does.

## 3. Review

Go through the diff for each area below. Report only real problems with a concrete reason, not preferences the
surrounding code does not share.

### Correctness
- Logic errors, wrong space (world, camera-relative, view, clip), wrong matrix or depth convention, `@Nullable`
  results used unchecked.
- **Client only:** nothing a dedicated server loads touches a client class; the NeoForge entry point stays
  `dist = Dist.CLIENT` and fabric.mod.json `"environment": "client"`; the boots prove it.
- **Every node:** shared code means ten nodes. Behaviour a version tree implements agrees across its siblings
  (`src/1.21.1`, `src/1.21.11`); a fix in one tree is checked in the others, and on both loaders.
- **Cost:** the pass runs once a frame and only when lights are placed; nothing scans anything every tick without a
  bound; a performance claim is measured in game, never assumed.

### Architecture and modularity
- **Layers, dependencies pointing inward:** `dev.luminel.api` is what consumers call and holds no loader or version
  types; shared code in `luminel/src/main` is the same on every version; a version tree holds only what differs
  between Minecraft versions (the renderer, the loaders' render wiring, the shader), thin and delegating to shared
  code; `dev.luminel.platform.<loader>` holds only what differs between loaders.
- **Thin edges:** a version-tree or loader class that holds logic a sibling would need too is a finding: it belongs
  in shared code.

### Open/closed
- Adding a backend, a light kind or a node extends a list, an enum or a file, and edits no chain of
  `if`/`switch` over kinds. Such a chain, or a growing set of boolean flag parameters, is a finding.
- Loader and version differences sit behind the platform package or a version-tree class. `//? if` in shared code
  only adapts a name or an import, never branches logic; an `if (fabric)` in shared code is a finding.

### Simplicity
- The fewest concepts that do the job: no abstraction with one user "for later", no unused parameters or options, no
  indirection that does not pay for itself. Prefer deleting code to adding it.

### Consistency
- Names say what things are (light, backend, frame, stretch), and the same thing has the same name everywhere: Java,
  the command, the tools, docs.
- New code follows the patterns already here: how builds wire a source set, how a tool reads the nodes, how a
  version tree's class stands beside its sibling. A second way of doing what the codebase already does one way is a
  finding.

### Duplication
- Before calling something new, grep for it. The same logic in two version trees or two loader halves belongs in
  shared code; a helper repeated across `tools/` scripts belongs in `tools/nodes.mjs`; the same constant in two places
  is one constant.

### Quality and hygiene
- Every class has javadoc, and so does every member whose purpose is not obvious: plain English with British spelling,
  saying what the thing is and why. No comments narrating the next line.
- Comments are concise: one line where it suffices, rarely more than two sentences. A comment that restates the code,
  tells its history or carries rationale that belongs in docs/plan.md or the commit message is a finding; suggest the
  trimmed text.
- Methods nest loops and ifs at most two deep; no multi-statement lambdas inside calls; a tunable number is a named
  constant with its meaning and unit.
- No unused imports, fields, methods or files; no debug output, commented-out code (beyond Stonecutter's), TODOs
  without an owner, or stray files (logs, jars, worlds).

## 4. Report

Lead with a one-line verdict: ready to commit, or not and why. Then list findings ranked by severity:

1. **Blocking**: wrong behaviour, crashes, a node that does not build, a server that a jar breaks.
2. **Should fix**: open/closed, architecture, duplication, consistency and quality problems that will cost later.
3. **Nits**: hygiene and small polish.

Each finding gives `path:line`, what is wrong, why it matters and the suggested fix, in a sentence or two. Finish with
what was checked mechanically (build, audit, boots, boundaries, width, Stonecutter, docs) and the result of each. If
nothing is wrong in an area, say so in one line.

Then say what the change still needs checked in game that the build cannot show (how light falls, its colour, what it
does at a wall, the frame cost, the lights under a shader pack), or that it needs none.

If the change set splits naturally into several commits, suggest the split (one atomic commit per change, Conventional
Commits subjects), but do not commit.

## Fix mode

If the arguments contain `fix`, apply the Blocking and Should fix findings after reporting them, plus nits that are
unambiguous. Then rebuild and repeat the mechanical checks. Report what was changed and anything left undone. Never
commit.
