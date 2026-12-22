// The checks of which lights are drawn when there are more than the backend takes, of the commands saying why, and of
// the lights a pixel tries by its depth's bin drawing as every light its tile lists did.
import { must, mustHear, send } from "../blockpilot.mjs";
import {
  addLight, CAMERA_HEIGHT, change, fillBlocks, gateScene, layPad, layPatch, letTheSkyIn, LIGHT_HEIGHT, LIT, litShare,
  onPad, over, PAD_HALF, photograph, pos, read, readPicture, SETTLE, shutTheSky, stillApart, untilDark,
} from "./pad.mjs";
import { detailStep, expect, RUN } from "./run.mjs";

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
// How many places /luminel lights cap lists each side of the backend's cap.
const AROUND_CAP = 10;
// The bins check: points of this reach in a grid so many across and deep, so many blocks apart, so far south of the
// pad's center at most and at the lights' height, seen from so high over the pad's south edge looking down at the pad
// so far north, so they lie at every depth before the camera and no sky shows, whose clouds move; with them a white
// spot aimed down, a strip lying on the pad whose color runs, a row of bottom slabs, a lectern and a column of red
// panes, and then a strip told to stand in over no light block, so the stand-in shader draws without its blocks'
// flicker. Read under the moon and in the dark box, each picture the middle of the frame cut to half its width so the
// screenshot keeps the frame's own pixels, so many times with every bin holding every light and with the bins in turn,
// at full and half the resolution: no pixel holding still in both's pictures may differ, at least so many must hold
// still and the lights move at least so many, and at least so many bins must hold lights.
const BINS_ACROSS = 5;
const BINS_DEEP = 6;
const BINS_APART = 3;
const BINS_SOUTH = 6;
const BINS_REACH = 6;
const BINS_HIGH = 4;
const BINS_AHEAD = 6;
const BINS_CROP = "0.25,0.1,0.75,0.9";
const BINS_READS = 2;
const BINS_STILL = 0.5;
const BINS_LIT_SHARE = 0.05;
const BINS_HOLDING = 3;
const BINS_COLORS = ["ff3030", "30ff60", "3050ff", "ffd030", "30ffff", "ff40ff"];
// How far south of the dark box's camera the player stands meanwhile, out of the camera's sight, in blocks.
const BINS_PLAYER_SOUTH = 10;

function checkCap(node, start) {
  const center = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: center };
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("best", over(center, LIGHT_HEIGHT), "red")}; `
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
  const center = layPad(node, start);
  const { max } = must(node, "luminel:status");
  const spots = { lit: center };
  const before = read(node, "", spots);
  const [above, back] = [over(center, CAMERA_HEIGHT + SIGHT_ABOVE), start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `fly on; server tp @p ${above}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${SIGHT_SPACING} `
    + `${SIGHT_REACH}; server tp @p ${back}; fly off`);
  const lit = read(node, addLight("seen", over(center, LIGHT_HEIGHT), "red"), spots);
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
  const center = layPad(node, start);
  const spots = { lit: center };
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("seen", over(center, LIGHT_HEIGHT), "red")}; `
    + addLight("beside", onPad(over(center, CAMERA_HEIGHT), BESIDE_EAST), "blue", BESIDE_REACH), spots);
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
function photographOverlay(node, center) {
  if (!RUN.shots) {
    return;
  }
  must(node, `luminel:light clear; ${addLight("point", onPad(over(center, LIGHT_HEIGHT), -4), "red")}; `
    + `luminel:light add strip ${pos(onPad(over(center, 1), 0, -2))} ${pos(onPad(over(center, 1), 5, -2))} `
    + `color=00ff80 reach=2 facing=0,1,0; luminel:light add spot ${pos(onPad(over(center, 3), 4, 3))} `
    + `color=ffcc00 reach=5 aim=0,-1,0 cone=15,30; `
    + `camera at ${pos(onPad(over(center, CAMERA_HEIGHT), 0, PAD_HALF - 2))} look ${pos(center)}; wait ${SETTLE}`);
  photograph(node, "debug-overlay");
}

function checkDebug(node, start) {
  const center = layPad(node, start);
  const { max, backend } = must(node, "luminel:status");
  const [onPad, back] = [center, start].map((at) => pos(at).replaceAll(",", " "));
  must(node, `server tp @p ${onPad}; wait 5t; luminel:grid ${max + CAP_EXTRA} ${CAP_SPACING} ${CAP_REACH}; `
    + `server tp @p ${back}; luminel:light add dim ${pos(over(center, CAMERA_HEIGHT - DIM_BELOW))} color=${DIM} `
    + `reach=${DIM_REACH}; wait ${SETTLE}`);
  const nearest = chat(node, `luminel lights ${SCRIPT_OWNER}`).find((line) => line.startsWith(`${SCRIPT_OWNER} #`));
  const owner = chat(node, "luminel owners").find((line) => line.startsWith(`${SCRIPT_OWNER}:`));
  const capped = new RegExp(`not drawn, (out of sight, )?ranked below the backend's cap of ${max}$`);
  const atCap = capWindow(chat(node, "luminel lights cap"), max, capped);
  const ownAtCap = capWindow(chat(node, `luminel lights ${SCRIPT_OWNER} cap`), max, capped);
  const on = chat(node, "luminel debug on");
  photograph(node, "debug-capped");
  photographOverlay(node, center);
  const off = chat(node, "luminel debug off");
  const placed = max + CAP_EXTRA + 1;
  expect(Boolean(nearest?.includes(DIM) && capped.test(nearest)),
    "/luminel lights lists the light nearest the camera first and says it is ranked below the backend's cap",
    nearest ?? "no light listed");
  expect(atCap.marked && runs(atCap.inside, max - AROUND_CAP, max) && runs(atCap.past, max + 1, max + AROUND_CAP)
    && atCap.drawn && atCap.capped, "/luminel lights cap lists the places from ten below the backend's cap to ten past"
    + " it, the cap marked between the lights drawn and those ranked below it", atCap.said);
  expect(ownAtCap.marked && ownAtCap.owners.join() === SCRIPT_OWNER
    && runs(ownAtCap.inside, max - AROUND_CAP + 1, max) && runs(ownAtCap.past, max + 1, max + AROUND_CAP),
    "/luminel lights <owner> cap lists that owner's lights nearest the cap, ten each side, by their places among"
      + " all", ownAtCap.said);
  expect(Boolean(owner?.startsWith(`${SCRIPT_OWNER}: ${placed} placed, ${max} drawn,`)),
    "/luminel owners counts the script's lights placed and drawn", owner ?? "no owner listed");
  expect(Boolean(on[0]?.startsWith("Debug overlay on") && off[0]?.startsWith("Debug overlay off")),
    "/luminel debug turns the overlay on and off", `${on[0]}; ${off[0]}`);
  checkLightDetail(node, backend, center);
}

/**
 * What /luminel lights cap answered: the places listed before the cap's line and after it, whether each light before
 * it was drawn and each after it says it is capped, the owners named, and the answer in short.
 */
function capWindow(lines, max, capped) {
  const cap = lines.indexOf(`--- the backend's cap of ${max} ---`);
  const listed = (part) => part.filter((line) => /^\d+\. /.test(line));
  const [inside, past] = cap < 0 ? [[], []] : [listed(lines.slice(0, cap)), listed(lines.slice(cap + 1))];
  const placeOf = (line) => Number(line.slice(0, line.indexOf(".")));
  const span = (part) => (part.length ? `${placeOf(part[0])} to ${placeOf(part.at(-1))}` : "none");
  return {
    marked: cap >= 0, inside: inside.map(placeOf), past: past.map(placeOf),
    drawn: inside.every((line) => /: drawn(, fading in at [0-9.]+)?$/.test(line)),
    capped: past.every((line) => capped.test(line)),
    owners: [...new Set([...inside, ...past].map((line) => line.split(" ")[1]))],
    said: `${lines[0] ?? "nothing said"} places ${span(inside)} drawn, ${span(past)} past the cap`,
  };
}

/** Whether the places run one by one from first to last. */
const runs = (places, first, last) => places.length === last - first + 1
  && places.every((place, at) => place === first + at);

/**
 * Switches /luminel halfres off, then auto, with lights lit: the status says half is not in use, then in use, and not
 * in use once none is lit. Then /luminel detail third: the status names the pixels shaded. Puts the setting back.
 */
function checkLightDetail(node, backend, center) {
  const before = String(must(node, "luminel:status").light_detail).split(",")[0];
  try {
    const toOff = chat(node, `luminel halfres off; wait ${SETTLE}`);
    const off = halfSaid(node);
    const toAuto = chat(node, `luminel halfres auto; wait ${SETTLE}`);
    const lit = halfSaid(node);
    must(node, `luminel:light clear; wait ${SETTLE}`);
    const unlit = halfSaid(node);
    const litWanted = backend === "depth" ? "in use" : "not in use";
    expect(Boolean(toOff[0]?.startsWith("Half resolution off") && toAuto[0]?.startsWith("Half resolution auto"))
      && off.startsWith("half resolution off, not in use") && lit.startsWith(`half resolution auto, ${litWanted}`)
      && unlit.startsWith("half resolution auto, not in use"),
      "/luminel halfres off shades at full and auto at half, and /luminel status says whether half is in use now",
      `${toOff[0]}; ${toAuto[0]}; lit off: ${off}; lit auto: ${lit}; nothing lit: ${unlit}`);
    const toThird = chat(node, `luminel detail third; ${addLight("detail", over(center, LIGHT_HEIGHT), "red")}; `
      + `wait ${SETTLE}`);
    const third = halfSaid(node);
    const thirdWanted = backend === "depth" ? "every 3rd pixel of every 3rd row"
      : "for Luminel's own renderer only";
    expect(Boolean(toThird[0]?.startsWith("Light detail third"))
      && third.startsWith(`half resolution on, ${litWanted};`) && third.includes(`light detail third, ${thirdWanted}`),
      "/luminel detail third shades every 3rd pixel of every 3rd row, and /luminel status says so",
      `${toThird[0]}; ${third}`);
  } finally {
    send(node, `?${detailStep(before)}`);
  }
}

/** What /luminel status says of half the resolution, from those words on. */
function halfSaid(node) {
  const line = chat(node, "luminel status").find((said) => said.includes("half resolution")) ?? "";
  return line.slice(line.indexOf("half resolution")) || "no half resolution in the status";
}

/**
 * Draws a scene of lights at every depth before the camera with every bin holding every light and with the bins, under
 * the moon and in the dark, with and without a light standing in, at full and half the resolution: the bins move no
 * pixel holding still in both's frames, and each frame is drawn by the shader the scene asks.
 */
function checkBins(node, start) {
  const moonlit = layPad(node, start);
  binsJudged(node, moonlit, "under the moon", ["sky", "stand-in"]);
  const scene = gateScene(start);
  const [x, , z] = scene.camera;
  const dark = [Math.floor(x) + 0.5, scene.floor, Math.floor(z) - PAD_HALF + 0.5];
  try {
    shutTheSky(node, scene);
    layPatch(node, dark, PAD_HALF, "white_concrete");
    must(node, `server tp @p ${x} ${scene.floor} ${z + BINS_PLAYER_SOUTH}; ${binsCamera(dark)}; `
      + addLight("dark", over(dark, LIGHT_HEIGHT), "ffffff"));
    const sky = untilDark(node);
    expect(sky.startsWith("no sky"), "the dark box shuts the sky out of the game light's window", sky);
    binsJudged(node, dark, "in the dark", ["plain", "stand-in"]);
  } finally {
    letTheSkyIn(node, scene);
    const [px, py, pz] = dark.map(Math.floor);
    send(node, `?server fill ${px - PAD_HALF} ${py - 1} ${pz - PAD_HALF} ${px + PAD_HALF} ${py - 1} ${pz + PAD_HALF} `
      + "minecraft:grass_block");
    send(node, `?server tp @p ${start.join(" ")}`);
  }
}

/**
 * Builds the bins scene round the center of a white patch and reads it with the bins held whole and not, without and
 * then with a light standing in, each drawn by the shader named; the blocks and lights taken away after.
 */
function binsJudged(node, center, where, shaders) {
  const [x, y, z] = center.map(Math.floor);
  const blocks = [[`${x - 3} ${y} ${z + 4} ${x + 3} ${y} ${z + 4}`, "smooth_quartz_slab[type=bottom]"],
    [`${x + 4} ${y} ${z - 1} ${x + 4} ${y} ${z - 1}`, "lectern[facing=south]"],
    [`${x - 5} ${y} ${z - 2} ${x - 5} ${y + 2} ${z - 2}`, "red_stained_glass_pane"]];
  try {
    blocks.forEach(([corners, block]) => fillBlocks(node, corners, block));
    send(node, "?luminel:light clear");
    must(node, `${binsCamera(center)}; wait ${SETTLE}`);
    const unlit = binsPicture(node, "on").picture;
    must(node, binsLights(center).join("; "));
    binsRead(node, `${where}, ${shaders[0]}`, shaders[0], unlit);
    must(node, `luminel:light add standing ${pos(over(onPad(center, 1, 2), 0.04))} `
      + `${pos(over(onPad(center, 3, 2), 0.04))} color=60c8ff reach=${BINS_REACH} facing=0,1,0 standin=on`);
    binsRead(node, `${where}, a light standing in`, shaders[1], unlit);
  } finally {
    send(node, "?luminel:light clear; ?luminel:zbins on; ?luminel:zcells on; ?luminel:detail auto; ?camera reset");
    blocks.forEach(([corners]) => send(node, `?server fill ${corners} minecraft:air`));
  }
}

/** The step putting the camera over the patch's south edge, looking down at the patch north of it. */
function binsCamera(center) {
  const edge = PAD_HALF + 0.4;
  return `camera at ${pos(over(onPad(center, 0, edge), BINS_HIGH))} look ${pos(onPad(center, 0, edge - BINS_AHEAD))}`;
}

/** The steps adding the bins scene's lights round the center of its patch. */
function binsLights(center) {
  const steps = [];
  for (let across = 0; across < BINS_ACROSS; across++) {
    for (let deep = 0; deep < BINS_DEEP; deep++) {
      const east = (across - (BINS_ACROSS - 1) / 2) * BINS_APART;
      const at = over(onPad(center, east, BINS_SOUTH - deep * BINS_APART), LIGHT_HEIGHT);
      steps.push(addLight(`bins${across}_${deep}`, at,
        BINS_COLORS[(across + deep) % BINS_COLORS.length], BINS_REACH));
    }
  }
  steps.push(`luminel:light add spot ${pos(over(onPad(center, -1.5, 1.5), 3))} color=ffffff reach=8 aim=0,-1,0 `
    + "cone=20,40");
  steps.push(`luminel:light add run ${pos(over(onPad(center, -2, -4.5), 0.03))} `
    + `${pos(over(onPad(center, 2, -4.5), 0.03))} color=ff3030 endcolor=3050ff reach=${BINS_REACH} facing=0,1,0`);
  return steps;
}

/**
 * Reads the frame with the bins held whole, with them and with them cut into cells in turn, at full and half the
 * resolution, and holds the whole and the uncut each alike with the cells, pixel by pixel: unlit, the frame without
 * the lights.
 */
function binsRead(node, scene, shader, unlit) {
  for (const detail of ["full", "half"]) {
    send(node, detailStep(detail));
    const frames = { off: [], uncut: [], on: [] };
    for (let at = 0; at < BINS_READS; at++) {
      Object.entries(frames).forEach(([setting, read]) => read.push(binsPicture(node, setting)));
    }
    const pictures = (setting) => frames[setting].map((frame) => frame.picture);
    const lit = litShare(unlit, pictures("on")[0]);
    const said = (setting, key) => [...new Set(frames[setting].map((frame) => frame[key]))].join("/");
    const holding = Math.min(...frames.on.map((frame) => Number(frame.bins.split(" ")[1])));
    const cut = Math.min(...frames.on.map((frame) => Number(/(\d+) cut into cells/.exec(frame.bins)?.[1] ?? 0)));
    const ran = Object.keys(frames).every((setting) => said(setting, "shader") === shader)
      && said("off", "bins").startsWith("off, 32 of") && / 0 cut into cells /.test(said("off", "bins"))
      && frames.uncut.every((frame) => frame.bins.startsWith("on,") && / 0 cut into cells /.test(frame.bins))
      && frames.on.every((frame) => frame.bins.startsWith("on,")) && holding >= BINS_HOLDING && cut >= 1
      && lit >= BINS_LIT_SHARE;
    for (const [setting, against] of [["off", "every light the tiles list"], ["uncut", "the bins uncut"]]) {
      const compared = stillApart(pictures(setting), pictures("on"));
      expect(ran && compared.apart === 0 && compared.still >= BINS_STILL, `${scene}, at `
        + `${detail} resolution, the depth bins cut into cells draw the frame as ${against} `
        + "did, pixel by pixel",
      `${said(setting, "shader")} against ${said("on", "shader")}; bins ${said(setting, "bins")} against `
        + `${said("on", "bins")}; of the ${(compared.still * 100).toFixed(1)}% of pixels holding still in both's `
        + `frames, ${compared.apart} differ, by ${compared.most} at most; the lights move ${(lit * 100).toFixed(0)}% `
        + `of ${compared.width} by ${compared.height}`);
    }
  }
}

/** Each setting binsRead reads: the bins held whole, the bins uncut and the bins cut into cells, as players have it. */
const BINS_SETTINGS = { off: "luminel:zbins off", uncut: "luminel:zbins on; luminel:zcells off",
  on: "luminel:zbins on; luminel:zcells on" };

/** The middle of the frame once the bins are set so and the picture has settled, and the status's shader and bins. */
function binsPicture(node, setting) {
  const { file } = must(node, `${BINS_SETTINGS[setting]}; wait ${SETTLE}; screenshot 1280 hud=off crop=${BINS_CROP}`);
  const status = must(node, "luminel:status");
  return { picture: readPicture(file), shader: status.shader, bins: status.bins };
}

export const CHECKS = [
  { name: "cap", needs: ["drawing"], run: checkCap,
    about: "more lights than the cap draw the best ones, and nothing crashes" },
  { name: "sight", needs: ["drawing"], run: checkSight,
    about: "a light in sight is drawn before more lights than the cap out of sight" },
  { name: "screen", smoke: true, needs: ["drawing", "own-renderer"], run: checkScreen,
    about: "the screen is read from the projection the level is drawn through, a light wholly past its side left out" },
  { name: "z-bins", needs: ["drawing", "own-pass"], run: checkBins,
    about: "a scene of lights at every depth, drawn by each pixel's depth bin cut into cells, reads as every light its"
      + " tile lists and the bins uncut drew, pixel by pixel, under the moon and in the dark, with and without a light"
      + " standing in" },
  { name: "debug", needs: ["drawing"], run: checkDebug,
    about: "the debugging commands name a light past the backend's cap, list the ranking around the cap, count an"
      + " owner's lights, toggle the overlay, switch half the resolution off and to auto, and say when it is in use" },
];
