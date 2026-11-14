# lightspike: notes for coding agents

lightspike (a working codename) is a coloured-light library for Minecraft mods: a mod adds, moves and removes lights
through one small client API (`dev.lightspike.api.Lights`), and the library draws them with whichever backend the game
in hand supports: our own renderer, Veil's lights where Veil exists (1.21.1), or none, which the mod can ask about and
keep its own fallback for. An Iris shader pack does not switch the lights off: they are drawn over its finished
picture, once the whole level is drawn (the pack's own passes paint over anything put in sooner), and the pack is only
reported. Its first consumer is SignMod, an LED-strip mod.
`README.md` says what it is and how to try it.

The repository starts as a spike on Minecraft 1.21.11 (NeoForge, Java 21): our own renderer lighting the opaque world
from the depth buffer alone, judged in game by screenshots and frame cost. The depth-only approach patches no terrain
shader, so it never fights Sodium; its price is that depth knows nothing of walls, so light passes through them until
occlusion is added.

## Build and run

- `./gradlew build` builds the one node; the jar lands in `build/libs/lightspike-<version>+1.21.11-neoforge.jar`.
  There are no tests: the build is the automated check, and the renderer is judged in game.
- `./gradlew :lightspike:runClient` starts a dev client; `-Plightspike.blockpilot=1.3.1` adds Blockpilot
  (github.com/sparten11740/mc-blockpilot), the client mod that drives the game for screenshots and checks.
- Gradle's toolchains fetch the JDKs; the daemon runs on 25 (`gradle/gradle-daemon-jvm.properties`), the code compiles
  for 21.

## Layout

- `settings.gradle.kts` names the one node; `build.gradle.kts` pins the plugin versions. `lightspike/` is the mod's
  tree, built by `lightspike/build.gradle.kts` for the node in `lightspike/versions/1.21.11-neoforge/gradle.properties`,
  which holds that version's numbers. When more versions come, the tree is built once per node by Stonecutter as
  SignMod's is: the node's build script becomes `build.<loader>.gradle.kts`, and `versions/<node>/` the node.
- `lightspike/src/main/java/dev/lightspike`: the code the same on every version. `api/` is what consumers call
  (`Lights`, `PointLight`, `LightHandle`); `backend/` the `Backend` interface, the `Frame` a backend is handed, the
  `BackendSelector` that picks one each frame, `VeilBackend` (the slot for Veil, unavailable here) and the none
  backend (`Backend.NONE`); `LightRegistry` the lights and the active backend; `compat/Iris` the reflective shader-pack
  check, reported in the status and the log; `render/Shaping` the three ways our renderer shapes light and
  `ShapingSetting` the one in use; `client/` the `/lightspike` command and its test lights; `LightspikeClient` what
  starts on a client.
- `lightspike/src/1.21.11/java/dev/lightspike`: what only this version has, kept thin. `render/DepthLightRenderer` is
  our backend on 1.21.11's render pipeline API and `render/LightPipelines` its pipelines; `platform/neoforge/` the
  loader's entry point and event wiring. `src/1.21.11/resources` holds the fragment shader. Nothing outside `platform/`
  names a loader.

## Rules the code keeps

- **Client only.** Everything runs on the client's render thread; a server loads none of it. The API is called from
  rendering code, never from another thread.
- **Other mods.** Veil, Iris and Blockpilot are never compiled against: Iris is reached by reflection behind a mod-list
  check (`compat/Iris`), Veil will be behind one in `VeilBackend`, and Blockpilot only joins the dev client's runtime
  classpath. Nothing of the game's or Sodium's terrain shaders is patched.
- **Cost.** The pass runs once a frame, only when lights are placed, over at most `DepthLightRenderer.MAX_LIGHTS`;
  the scene is copied only for the mode that reads it. Nothing scans anything every tick without a bound. A performance
  claim is measured in game, never assumed.
- **Versions.** New rendering code goes in the version tree; the shared tree uses nothing that changed names between
  Minecraft versions where a stable name exists (JOML, Brigadier, `Vec3`, `RenderTarget`).

## Code style

- Java 21, four-space indents, lines at most 120 columns.
- Every class has javadoc, and so does every member whose purpose is not obvious: plain English with British spelling
  saying what the thing is in the game and why. No comments narrating the next line.
- Names say what things are (`PointLight`, `Shaping.HUE`, `shorterStep`). A tunable number is a named constant with its
  meaning and unit.
- Methods nest loops and ifs at most two deep; no multi-statement lambdas inside calls.

## Workflow

- **Commits** are atomic, one change each, with Conventional Commits subjects (`feat(render): ...`, `chore(build):
  ...`, `docs(readme): ...`). The body says what changed and why. Every message ends with these two lines exactly:

  ```
  Co-Authored-By: Claude Opus 5.5 <noreply@anthropic.com>
  Claude-Session: https://claude.ai/code/session_01JgEJTmmCYapo1SNQ6zQXxi
  ```

- **Push** to `origin main` after each commit.
- **Verify in game** what the build cannot show: how light falls, its colour on grey and white surfaces, what it does at
  a wall, and the frame cost at 0, 16, 64 and 256 lights. Say plainly what was not verified.
