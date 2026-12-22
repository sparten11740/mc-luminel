// The check of the full-bright mark: while a mod says it marks (the test owner, by luminel:marks), a surface drawn
// opaque at alpha 253 is left as drawn, at full and half resolution, and the wall round it is lit as before. Three
// surfaces carry the mark: a painting whose texture's alpha is 253, a block entity renderer's panel whose vertices'
// alpha is 253, as a sign mod draws its faces, and on versions drawing it opaque a block whose texture's alpha is 253.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, send } from "../blockpilot.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import { loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import {
  addLight, apart, change, faceTheWall, layPad, LIT, photograph, pos, readPoints, SETTLE, shownRgb, STILL, wallBlocks,
  WALL_EAST,
} from "./pad.mjs";
import { detailStep, expect, OWN_RENDERER, skip } from "./run.mjs";
import { plainPng } from "./shading.mjs";

// The check's pack: a painting, and on versions drawing it opaque a block, both light gray at the mark's alpha.
const MARK_PACK = "luminel-test-full-bright";
const MARK_PACK_DESCRIPTION = "Luminel's play tests: a painting and a block at the full-bright mark's alpha";
const MARK_TEXEL = [200, 200, 200, 253];
const MARK_SIDE = 16;
const MARK_PAINTING = "kebab";
const MARK_BLOCK = "light_gray_concrete";
// From 26.1 the game draws a block whose texture's alpha falls short of 255 as translucent terrain, blended.
const LAYERS_BY_TEXTURE = "26.1";
// The block whose west face the play tests' panel covers (src/playtest MarkedPanel), and how far north of the wall's
// middle it stands, in blocks.
const PANEL_BLOCK = "jukebox";
const PANEL_NORTH = 2;
// The panel drawn dark gray, darker than the night shows its white texture, so the pass doesn't take it for glowing.
const PANEL = "luminel:panel color=282828";
// The red light before each surface: how far out and its reach, in blocks.
const MARK_LIGHT_OFF = 1.5;
const MARK_REACH = 6;
// How far in front of the wall a painting's face lies, a little over its depth, and the radius read on it, in blocks.
const PAINTING_FRONT = 0.07;
const MARK_SPOT = 0.15;
// The wall read beside a marked surface flush in it: just past its edge, where half the resolution would seam, and a
// block and a half on.
const EDGE_OFF = 0.02;
const EDGE_SPOT = 0.02;
const BESIDE_OFF = 1.5;
// The camera, this far from the wall's face, level with the marked surfaces.
const MARK_CAMERA_OFF = 3;

/** Writes the check's pack into its folder. */
function writeMarkPack(folder) {
  writePackMeta(folder, MARK_PACK_DESCRIPTION);
  for (const [kind, name] of [["painting", MARK_PAINTING], ["block", MARK_BLOCK]]) {
    const textures = join(folder, "assets", "minecraft", "textures", kind);
    mkdirSync(textures, { recursive: true });
    writeFileSync(join(textures, `${name}.png`), plainPng(MARK_SIDE, MARK_TEXEL));
  }
}

/** Whether two readings of a spot are within STILL in every channel. */
const alike = (first, second) => apart(first, second) <= STILL;

/** Reads the spots with the test owner marking or not and half the resolution as asked, after any other steps. */
function readMarked(node, points, radius, marks, half, steps = "") {
  return readPoints(node, `${steps ? `${steps}; ` : ""}luminel:marks ${marks ? "on" : "off"}; `
    + `${detailStep(half ? "half" : "full")}`, points, radius);
}

/** The camera before the wall's face, looking at a point on it. */
const cameraOn = (face, at) => `camera at ${pos([face - MARK_CAMERA_OFF, at[1], at[2]])} look ${pos(at)}; `
  + `wait ${SETTLE}`;

/**
 * The painting, its texture at the mark's alpha: lit with the mark off, as drawn with it on, at full and half
 * resolution, lit again with the player's switch off; the wall beside it lit alike either way. Where the status keeps
 * no mark, it is lit with the mark on too.
 */
function checkMarkedPainting(node, center, keeps) {
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const middle = [face, y + 1.5, z + 0.5];
  const points = { painting: [face - PAINTING_FRONT, middle[1], middle[2]],
    wall: [face - 0.01, middle[1], middle[2] + BESIDE_OFF] };
  must(node, `server summon minecraft:painting ${face - 1} ${y + 1} ${z} `
    + `{facing:1b,variant:"minecraft:${MARK_PAINTING}"}`);
  must(node, cameraOn(face, middle));
  const unlit = readMarked(node, points, MARK_SPOT, false, false);
  must(node, addLight("mark", [face - MARK_LIGHT_OFF, middle[1], middle[2]], "red", MARK_REACH));
  const lit = readMarked(node, points, MARK_SPOT, false, false);
  const litHalf = readMarked(node, points, MARK_SPOT, false, true);
  const marked = readMarked(node, points, MARK_SPOT, true, false);
  photograph(node, "full-bright-painting");
  const half = readMarked(node, points, MARK_SPOT, true, true);
  const switchedOff = readMarked(node, points, MARK_SPOT, true, false, "cmd luminel fullbright off");
  const offStatus = must(node, "luminel:status").keeps_full_bright;
  must(node, "cmd luminel fullbright on");
  const rise = change(unlit, lit, "painting", "r");
  const seen = `the painting ${shownRgb(unlit.painting)} unlit, ${shownRgb(lit.painting)} lit (red +${rise}), `
    + `${shownRgb(marked.painting)} marked, ${shownRgb(half.painting)} marked at half resolution, `
    + `${shownRgb(switchedOff.painting)} marked with the switch off`;
  expect(rise >= LIT && alike(switchedOff.painting, lit.painting) && offStatus === false,
    "a painting drawn at the full-bright mark's alpha is lit with the mark off, and with the player's switch off,"
      + " which the status says", `${seen}; keeps full-bright with the switch off: ${offStatus}`);
  if (keeps) {
    expect(alike(marked.painting, unlit.painting) && alike(half.painting, unlit.painting),
      "and left as drawn with it on, at full and half resolution", seen);
  } else {
    expect(alike(marked.painting, lit.painting), "where the status keeps no mark, it is lit with the mark on too",
      seen);
  }
  expect(alike(marked.wall, lit.wall) && alike(half.wall, litHalf.wall) && change(unlit, lit, "wall", "r") > STILL,
    "the wall beside it is lit as with the mark off, at full and half resolution",
    `the wall ${shownRgb(unlit.wall)} unlit, ${shownRgb(lit.wall)} lit, ${shownRgb(marked.wall)} marked; at half`
      + ` resolution ${shownRgb(litHalf.wall)} lit, ${shownRgb(half.wall)} marked`);
  send(node, "?luminel:light remove mark; ?server kill @e[type=minecraft:painting]");
}

/**
 * The panel a block entity renderer draws at full brightness over a jukebox flush in the wall, entityCutout of the
 * game's white concrete texture, its vertices' alpha the mark's, as a sign mod draws its faces: lit with the mark off
 * and drawn opaque, as drawn with the mark on, at full and half resolution; the wall along its edge lit as with the
 * mark off.
 */
function checkMarkedPanel(node, center, keeps) {
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const north = z - PANEL_NORTH;
  const middle = [face, y + 1.5, north + 0.5];
  const points = { panel: [face - 0.01, middle[1], middle[2]], edge: [face - 0.01, middle[1], north + 1 + EDGE_OFF] };
  const panel = must(node, `server setblock ${face} ${y + 1} ${north} minecraft:${PANEL_BLOCK}; ${PANEL}`);
  if (!panel.joined) {
    expect(false, "the play tests' panel renderer is in the game's, so a jukebox shows the panel", "it joined none");
    send(node, `?server setblock ${face} ${y + 1} ${north} minecraft:white_concrete`);
    return;
  }
  must(node, cameraOn(face, middle));
  const unlit = readMarked(node, { panel: points.panel }, MARK_SPOT, false, false);
  must(node, addLight("mark", [face - MARK_LIGHT_OFF, middle[1], middle[2]], "red", MARK_REACH));
  const lit = readMarked(node, { panel: points.panel }, MARK_SPOT, false, false);
  const marked = readMarked(node, { panel: points.panel }, MARK_SPOT, true, false);
  photograph(node, "full-bright-panel");
  const half = readMarked(node, { panel: points.panel }, MARK_SPOT, true, true);
  const opaque = readMarked(node, { panel: points.panel }, MARK_SPOT, true, false, `${PANEL} alpha=255`);
  must(node, PANEL);
  const edges = Object.fromEntries([[false, false], [true, false], [false, true], [true, true]].map(([marks, at]) =>
    [`${marks ? "marked" : "lit"}${at ? " half" : ""}`, readMarked(node, { edge: points.edge }, EDGE_SPOT, marks, at)
      .edge]));
  const rise = change(unlit, lit, "panel", "r");
  const seen = `the panel ${shownRgb(unlit.panel)} unlit, ${shownRgb(lit.panel)} lit (red +${rise}), `
    + `${shownRgb(marked.panel)} marked, ${shownRgb(half.panel)} marked at half resolution, `
    + `${shownRgb(opaque.panel)} marked but drawn opaque`;
  expect(rise >= LIT && alike(opaque.panel, lit.panel),
    "a block entity's panel drawn full-bright, entityCutout, is lit with the mark off, and with it on where its"
      + " vertices' alpha is 255", seen);
  if (keeps) {
    expect(alike(marked.panel, unlit.panel) && alike(half.panel, unlit.panel),
      "and left as drawn where its vertices' alpha is the mark's, at full and half resolution", seen);
  } else {
    expect(alike(marked.panel, lit.panel), "where the status keeps no mark, it is lit at the mark's alpha too", seen);
  }
  expect(alike(edges.marked, edges.lit) && alike(edges["marked half"], edges["lit half"]),
    "the wall along the panel's edge is lit as with the mark off, at full and half resolution, no dark seam",
    Object.entries(edges).map(([name, edge]) => `${name} ${shownRgb(edge)}`).join(", "));
  send(node, `?luminel:light remove mark; ?server setblock ${face} ${y + 1} ${north} minecraft:white_concrete`);
}

/** The block whose texture's alpha is the mark's, flush in the wall, on versions drawing it opaque. */
function checkMarkedBlock(node, center, keeps) {
  if (minecraftAtLeast(node, LAYERS_BY_TEXTURE)) {
    skip("full-bright-block", "from 26.1 a block whose texture's alpha is under 255 is translucent terrain");
    return;
  }
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const middle = [face, y + 1.5, z + 0.5];
  const points = { block: [face - 0.01, middle[1], middle[2]],
    edge: [face - 0.01, middle[1], z + 1 + EDGE_OFF] };
  must(node, `server setblock ${face} ${y + 1} ${z} minecraft:${MARK_BLOCK}`);
  must(node, cameraOn(face, middle));
  const unlit = readMarked(node, { block: points.block }, MARK_SPOT, false, false);
  must(node, addLight("mark", [face - MARK_LIGHT_OFF, middle[1], middle[2]], "red", MARK_REACH));
  const lit = readMarked(node, points, EDGE_SPOT, false, true);
  const marked = readMarked(node, points, EDGE_SPOT, true, true);
  const block = readMarked(node, { block: points.block }, MARK_SPOT, true, true);
  photograph(node, "full-bright-block");
  const rise = change(unlit, lit, "block", "r");
  const seen = `the block ${shownRgb(unlit.block)} unlit, ${shownRgb(lit.block)} lit (red +${rise}), `
    + `${shownRgb(block.block)} marked; the wall at its edge ${shownRgb(lit.edge)} with the mark off, `
    + `${shownRgb(marked.edge)} with it on`;
  expect(rise >= LIT && (keeps ? alike(block.block, unlit.block) : !alike(block.block, unlit.block))
    && alike(marked.edge, lit.edge), `at half resolution a block flush in a wall at the mark's alpha is lit with the`
    + ` mark off and ${keeps ? "left as drawn" : "lit, as the status keeps no mark,"} with it on, and the wall along`
    + " its edge is lit as with the mark off, no dark seam", seen);
  send(node, `?luminel:light remove mark; ?server setblock ${face} ${y + 1} ${z} minecraft:white_concrete`);
}

function checkFullBright(node, start) {
  const center = layPad(node, start);
  const pack = testPackFolder(node, MARK_PACK, MARK_PACK_DESCRIPTION);
  writeMarkPack(pack);
  const before = must(node, "luminel:status");
  const detail = String(before.light_detail).split(",")[0];
  try {
    faceTheWall(node, center);
    loadingResources(node, `luminel:packs on ${MARK_PACK}`);
    const status = must(node, "cmd luminel fullbright on; luminel:marks on; wait 2t; luminel:status");
    const own = status.backend === OWN_RENDERER && !status.shader_pack;
    expect(status.marks_full_bright === true && status.keeps_full_bright === own,
      "a mod marking, the status keeps full-bright marks only where Luminel's own renderer draws outside a shader"
        + " pack", `backend ${status.backend}, shader pack ${status.shader_pack}, keeps full-bright `
        + `${status.keeps_full_bright}, marking ${status.marks_full_bright}`);
    const keeps = status.keeps_full_bright === true;
    checkMarkedPainting(node, center, keeps);
    checkMarkedPanel(node, center, keeps);
    checkMarkedBlock(node, center, keeps);
  } finally {
    send(node, `?luminel:light remove mark; ?luminel:marks off; ?luminel:panel; ?cmd luminel fullbright on; `
      + `?${detailStep(detail)}`);
    send(node, `?server kill @e[type=minecraft:painting]; ?server fill ${wallBlocks(center)} minecraft:air`);
    loadingResources(node, `luminel:packs off ${MARK_PACK}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

export const CHECKS = [
  { name: "full-bright", needs: ["drawing"], run: checkFullBright,
    about: "while a mod marks, a surface drawn opaque at the full-bright mark's alpha is left as drawn where the"
      + " status says so: a painting's texture, a block entity's panel's vertices and a block's texture" },
];
