// The check of the settings screen: a choice made on it is seen at once, though the game is paused behind it, and kept
// in config/luminel.json, alone, and the file is left as it is once it is broken.
import { existsSync, readFileSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must } from "../blockpilot.mjs";
import { runDir } from "../nodes.mjs";
import { layPad, photograph } from "./pad.mjs";
import { expect } from "./run.mjs";

// The lights placed, more than the slider's first step, and how far apart and how far each reaches, in blocks.
const LIGHTS = 24;
const FEWEST = 8;
const GRID = `cmd luminel grid ${LIGHTS} 3 8`;
// How long a light takes to fade in or out, and a screen to open, with some to spare.
const FADED = "wait 10t";
const BROKEN = "{ \"shadows\": ";
const SLIDER = "Lights Drawn";
// Every other setting's button, clicked through its choices, and the most any has.
const BUTTONS = ["Light Detail", "Shadows", "Water", "Light Beams", "Force", "Keep", "F3", "Renderer"];
const MOST_CHOICES = 5;

function settingsFile(node) {
  return join(runDir(node), "config", "luminel.json");
}

function kept(node) {
  return JSON.parse(readFileSync(settingsFile(node), "utf8"));
}

/** The widget on the screen whose label starts so, or undefined. */
function found(node, label) {
  return must(node, "screen").rows.find((row) => row.label?.startsWith(label));
}

function widget(node, label) {
  const row = found(node, label);
  if (!row) {
    throw new Error(`no widget "${label}…" on the screen`);
  }
  return row;
}

/** Clicks a widget by the start of its label, that share of the way along it; its label then. */
function click(node, label, along = 0.5) {
  const { bounds: [x, y, width, height] } = widget(node, label);
  must(node, `click ${Math.round(x + 2 + along * (width - 4))},${y + height / 2}; ${FADED}`);
  return widget(node, label).label;
}

function labels(node) {
  return Object.fromEntries([SLIDER, ...BUTTONS].map((name) => [name, widget(node, name).label]));
}

/** Puts every setting back to what its label showed. */
function putBack(node, before) {
  for (let step = 0; step <= 40 && widget(node, SLIDER).label !== before[SLIDER]; step++) {
    click(node, SLIDER, step / 40);
  }
  for (const name of BUTTONS) {
    for (let choice = 0; choice < MOST_CHOICES && widget(node, name).label !== before[name]; choice++) {
      click(node, name);
    }
  }
  const after = labels(node);
  const left = Object.keys(before).filter((name) => after[name] !== before[name]);
  if (left.length) {
    throw new Error(`the client's settings were not put back: ${left.map((name) => after[name]).join(", ")}`);
  }
}

/** Fewer lights while a command holds the shadows off: both show and are drawn, and the file takes the lights alone. */
function checkChoice(node) {
  must(node, `close; cmd luminel shadows off; cmd luminel settings; ${FADED}`);
  const shadows = widget(node, "Shadows").label;
  const lights = click(node, SLIDER, 0);
  const status = must(node, "luminel:status");
  const file = kept(node);
  expect(lights === `${SLIDER}: ${FEWEST}` && status.drawn === FEWEST && file.maxLights === FEWEST,
    "the slider's left end draws the fewest lights while the game is paused, and is kept",
    `${lights}, ${status.drawn} of ${LIGHTS} drawn, the file ${file.maxLights}`);
  expect(shadows === "Shadows: OFF" && status.shadows === false && file.shadows === true,
    "what a command holds shows on the screen, but is not kept with another choice",
    `${shadows}, drawn ${status.shadows}, the file ${file.shadows}`);
  photograph(node, "settings", true);
}

// The light details in the order the button clicks through them, by their labels.
const DETAILS = [["Every 2nd Pixel", "half"], ["Every 3rd Pixel", "third"], ["Every 4th Pixel", "quarter"],
  ["Every Pixel", "full"], ["Auto", "auto"]];

/** Every light detail clicked through from auto: each is drawn at once and kept. */
function checkDetail(node) {
  const seen = DETAILS.map(([name, word]) => {
    const label = click(node, "Light Detail");
    const drawn = String(must(node, "luminel:status").light_detail).split(",")[0];
    return { right: label === `Light Detail: ${name}`, label, word, drawn, file: kept(node).lightDetail };
  });
  expect(seen.every(({ right, word, drawn, file }) => right && drawn === word && file === word),
    "each light detail is drawn at once, though the game is paused, and is kept",
    seen.map(({ label, drawn, file }) => `${label}, drawn ${drawn}, the file ${file}`).join("; "));
}

/** The renderer off, then back to auto. */
function checkRenderer(node) {
  const seen = ["Renderer: Off", "Renderer: Auto"].map((wanted) => {
    let label = "";
    for (let choice = 0; choice < MOST_CHOICES && label !== wanted; choice++) {
      label = click(node, "Renderer");
    }
    return { label, drawing: must(node, "luminel:status").drawing, backend: kept(node).backend };
  });
  const [off, auto] = seen;
  expect(off.label === "Renderer: Off" && !off.drawing && off.backend === "none"
    && auto.label === "Renderer: Auto" && auto.drawing && auto.backend === "auto",
    "the renderer goes off and back on at once, and is kept",
    seen.map(({ label, drawing, backend }) => `${label}, drawing ${drawing}, the file ${backend}`).join("; "));
}

function checkReset(node) {
  click(node, "Reset");
  const now = [widget(node, SLIDER).label, widget(node, "Shadows").label];
  const { drawn, shadows } = must(node, "luminel:status");
  const { maxLights, shadows: keptShadows } = kept(node);
  expect(now.join() === `${SLIDER}: Max (256),Shadows: ON` && drawn === LIGHTS && shadows
    && maxLights === "auto" && keptShadows,
    "the reset puts the defaults back, on the screen, in the frame and in the file",
    `${now.join(", ")}; ${drawn} drawn, shadows ${shadows}; the file ${maxLights}, ${keptShadows}`);
}

/** A broken file is left alone and told of; mended, it takes the next choice and those it missed. */
function checkBroken(node) {
  const whole = readFileSync(settingsFile(node), "utf8");
  writeFileSync(settingsFile(node), BROKEN);
  const label = click(node, "Shadows");
  const { shadows } = must(node, "luminel:status");
  const notice = found(node, "config/luminel.json has")?.label;
  expect(label === "Shadows: OFF" && shadows === false && Boolean(notice)
    && readFileSync(settingsFile(node), "utf8") === BROKEN,
    "a file that is no JSON is left alone, and the screen says so and that the choice lasts only until a restart",
    `${label}, drawn ${shadows}, "${notice}"`);
  photograph(node, "settings-not-kept", true);
  writeFileSync(settingsFile(node), whole);
  click(node, "F3");
  const { shadows: keptShadows, debugLine } = kept(node);
  expect(keptShadows === false && debugLine === false && !found(node, "config/luminel.json has"),
    "once the file is mended, the next choice is kept with the one it missed, and the notice goes",
    `the file shadows ${keptShadows}, debugLine ${debugLine}`);
}

function checkSettings(node, start) {
  layPad(node, start);
  const file = existsSync(settingsFile(node)) ? readFileSync(settingsFile(node), "utf8") : null;
  let before = null;
  try {
    must(node, `${GRID}; cmd luminel settings; ${FADED}`);
    const { title } = must(node, "screen");
    expect(title === "Luminel Settings", "/luminel settings opens the settings screen", title);
    before = labels(node);
    click(node, "Reset");
    checkChoice(node);
    checkDetail(node);
    checkRenderer(node);
    checkReset(node);
    checkBroken(node);
  } finally {
    if (before) {
      must(node, `?close; cmd luminel settings; ${FADED}`);
      putBack(node, before);
    }
    must(node, "?close; cmd luminel clear");
    if (file === null) {
      rmSync(settingsFile(node), { force: true });
    } else {
      writeFileSync(settingsFile(node), file);
    }
  }
}

export const CHECKS = [
  { name: "settings", needs: ["own-pass", "shadows"], run: checkSettings,
    about: "the settings screen's choices are seen at once and kept, its reset too, and a broken file is left alone" },
];
