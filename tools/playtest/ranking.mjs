// The checks of which lights are drawn when there are more than the backend takes, and of the commands saying why.
import { must, mustHear, send } from "../blockpilot.mjs";
import {
  addLight, CAMERA_HEIGHT, change, layPad, LIGHT_HEIGHT, LIT, onPad, over, PAD_HALF, photograph, pos, read, SETTLE,
} from "./pad.mjs";
import { expect, RUN } from "./run.mjs";

// The cap check's grid round the player: how many lights past the backend's cap, their spacing and reach in blocks,
// small enough to light nothing of the pad.
const CAP_EXTRA = 44;
const CAP_SPACING = 1;
const CAP_REACH = 4;
// The sight check's grid, laid round the player's eye this far over the camera, its spacing and reach in blocks: out
// of the camera's sight looking down, each light nearer it than the light over the pad and outranking it.
const SIGHT_ABOVE = 4;
const SIGHT_SPACING = 0.5;
const SIGHT_REACH = 3.5;
// The debug check's nearly black light, adding least of all, this far under the camera, and its reach in blocks.
const DIM = "010101";
const DIM_BELOW = 0.5;
const DIM_REACH = 0.5;
// The screen check's second light, so far east of the camera over the pad, at its height, and its reach in blocks:
// wholly past the screen's side, looking down, where it once reached round the camera.
const BESIDE_EAST = 40;
const BESIDE_REACH = 6;
// The owner the script's lights are placed as.
const SCRIPT_OWNER = "luminel-test";

function checkCap(node, start) {
  const centre = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("best", over(centre, LIGHT_HEIGHT), "red")}; `
    + `luminel:grid ${max + CAP_EXTRA} ${CAP_SPACING} ${CAP_REACH}`, spots);
  const full = must(node, "luminel:status");
  const cleared = must(node, `luminel:light clear; wait ${SETTLE}; luminel:status`);
  const rise = change(before, lit, "lit", "r");
  expect(full.drawn === max && full.test === max + CAP_EXTRA + 1 && rise >= LIT && cleared.drawn === 0,
    "more lights than the cap draw the cap, the best among them, and clearing them gives every place up",
    `${full.test} placed, ${full.drawn} drawn of at most ${max}, the best's spot +${rise}; `
      + `${cleared.drawn} drawn once cleared`);
}

function checkSight(node, start) {
  const centre = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const [above, back] = [over(centre, CAMERA_HEIGHT + SIGHT_ABOVE), start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `fly on; server tp @p ${above}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${SIGHT_SPACING} `
    + `${SIGHT_REACH}; server tp @p ${back}; fly off`);
  const lit = read(node, addLight("seen", over(centre, LIGHT_HEIGHT), "red"), spots);
  const { drawn } = must(node, "luminel:status");
  const rise = change(before, lit, "lit", "r");
  expect(rise >= LIT && drawn === max,
    "a light in sight is drawn before more lights than the cap out of sight, though each of them ranks higher",
    `${drawn} drawn of at most ${max}, the light in sight's spot +${rise}`);
}

/**
 * The screen is read from the projection the level is drawn through: a light wholly past its side, though within reach
 * of the plane through the eye, is left out of the frame, and one over the pad drawn.
 */
function checkScreen(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("seen", over(centre, LIGHT_HEIGHT), "red")}; `
    + addLight("beside", onPad(over(centre, CAMERA_HEIGHT), BESIDE_EAST), "blue", BESIDE_REACH), spots);
  const { screen } = must(node, "luminel:status");
  const rise = change(before, lit, "lit", "r");
  expect(!screen.startsWith("unknown") && screen.endsWith(" 1 of 2 lights written") && rise >= LIT,
    "the screen is read from the projection the level is drawn through, a light wholly past its side left out and one"
      + " over the pad drawn", `${screen}; the pad's spot +${rise}`);
}

/** Runs a client command and gives the chat lines it answered. */
function chat(node, command) {
  return mustHear(node, `cmd ${command}; wait 5t`);
}

/** Keeps a screenshot of the debug overlay over a red point, a green strip facing up and a yellow spot aimed down. */
function photographOverlay(node, centre) {
  if (!RUN.shots) {
    return;
  }
  must(node, `luminel:light clear; ${addLight("point", onPad(over(centre, LIGHT_HEIGHT), -4), "red")}; `
    + `luminel:light add strip ${pos(onPad(over(centre, 1), 0, -2))} ${pos(onPad(over(centre, 1), 5, -2))} `
    + `colour=00ff80 reach=2 facing=0,1,0; luminel:light add spot ${pos(onPad(over(centre, 3), 4, 3))} `
    + `colour=ffcc00 reach=5 aim=0,-1,0 cone=15,30; `
    + `camera at ${pos(onPad(over(centre, CAMERA_HEIGHT), 0, PAD_HALF - 2))} look ${pos(centre)}; wait ${SETTLE}`);
  photograph(node, "debug-overlay");
}

function checkDebug(node, start) {
  const centre = layPad(node, start);
  const { max, backend } = must(node, "luminel:status");
  const [onPad, back] = [centre, start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `server tp @p ${onPad}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${CAP_SPACING} ${CAP_REACH}; `
    + `server tp @p ${back}; luminel:light add dim ${pos(over(centre, CAMERA_HEIGHT - DIM_BELOW))} colour=${DIM} `
    + `reach=${DIM_REACH}; wait ${SETTLE}`);
  const nearest = chat(node, `luminel lights ${SCRIPT_OWNER}`).find((line) => line.startsWith(`${SCRIPT_OWNER} #`));
  const owner = chat(node, "luminel owners").find((line) => line.startsWith(`${SCRIPT_OWNER}:`));
  const on = chat(node, "luminel debug on");
  photograph(node, "debug-capped");
  photographOverlay(node, centre);
  const off = chat(node, "luminel debug off");
  const placed = max + CAP_EXTRA + 1;
  const capped = new RegExp(`not drawn, (out of sight, )?ranked below the backend's cap of ${max}$`);
  expect(Boolean(nearest?.includes(DIM) && capped.test(nearest)),
    "/luminel lights lists the light nearest the camera first and says it is ranked below the backend's cap",
    nearest ?? "no light listed");
  expect(Boolean(owner?.startsWith(`${SCRIPT_OWNER}: ${placed} placed, ${max} drawn,`)),
    "/luminel owners counts the script's lights placed and drawn", owner ?? "no owner listed");
  expect(Boolean(on[0]?.startsWith("Debug overlay on") && off[0]?.startsWith("Debug overlay off")),
    "/luminel debug turns the overlay on and off", `${on[0]}; ${off[0]}`);
  checkHalfResolution(node, backend);
}

/**
 * /luminel halfres holds half the resolution on, and /luminel status says it is in use while lights are lit at half and
 * not once none is lit; put back as it was afterwards.
 */
function checkHalfResolution(node, backend) {
  const before = String(must(node, "luminel:status").half_res).split(",")[0];
  try {
    const held = chat(node, `luminel halfres on; wait ${SETTLE}`);
    const lit = halfSaid(node);
    must(node, `luminel:light clear; wait ${SETTLE}`);
    const unlit = halfSaid(node);
    const litWanted = backend === "depth" ? "in use" : "not in use";
    expect(Boolean(held[0]?.startsWith("Half resolution on")) && lit.startsWith(`half resolution on, ${litWanted}`)
      && unlit.startsWith("half resolution on, not in use"),
      "/luminel halfres holds half the resolution on, and /luminel status says whether it is in use now",
      `${held[0]}; lit: ${lit}; nothing lit: ${unlit}`);
  } finally {
    send(node, `?luminel:halfres ${before}`);
  }
}

/** What /luminel status says of half the resolution, from those words on. */
function halfSaid(node) {
  const line = chat(node, "luminel status").find((said) => said.includes("half resolution")) ?? "";
  return line.slice(line.indexOf("half resolution")) || "no half resolution in the status";
}

export const CHECKS = [
  { name: "cap", needs: ["drawing"], run: checkCap,
    about: "more lights than the cap draw the best ones, and nothing crashes" },
  { name: "sight", needs: ["drawing"], run: checkSight,
    about: "a light in sight is drawn before more lights than the cap out of sight" },
  { name: "screen", smoke: true, needs: ["drawing", "own-renderer"], run: checkScreen,
    about: "the screen is read from the projection the level is drawn through, a light wholly past its side left out" },
  { name: "debug", needs: ["drawing"], run: checkDebug,
    about: "the debugging commands name a light past the backend's cap, count an owner's lights, toggle the overlay,"
      + " hold half the resolution and say whether it is in use" },
];
