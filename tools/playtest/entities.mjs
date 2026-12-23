// The check of light on entities the game draws blended, a slime's outer body and a player's skin: from 26.1 the game
// draws those apart from the opaque ones, just before the translucent terrain, and they are to be lit as the opaque
// and to lie under the quads a mod draws after the lights.
import { mkdirSync, rmSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { must, send } from "../blockpilot.mjs";
import { minecraftAtLeast } from "../nodes.mjs";
import { loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import { addLight, apart, change, layPad, LIT, photograph, pos, readPoints, shownRgb, STILL } from "./pad.mjs";
import { expect, skip } from "./run.mjs";
import { paintedPng } from "./shading.mjs";

// The check's pack: both skins opaque and striped, every other four texels dark and pale, so each face of a slime's
// body and of a player's is dark on one half and pale on the other. Past the body the slime's skin is left clear: its
// eyes and the inner cube.
const PACK = "luminel-test-striped-skins";
const PACK_DESCRIPTION = "Luminel's play tests: a slime's and a player's skin, striped dark and pale";
const STRIPE = 4;
const DARK = [70, 70, 70, 255];
const PALE = [210, 210, 210, 255];
const CLEAR = [0, 0, 0, 0];
const SKIN_WIDE = 64;
const SLIME_BODY = [32, 16];
const PLAYER_SKIN = "entity/player/luminel_striped";
// The version whose mannequins wear a player's skin.
const MANNEQUINS = "1.21.9";
// The subjects, facing west at the pad's center: their data, the height of the face read over their feet and how far
// west of their middle it lies, how far north and south of its middle its halves are read and how far round each, and
// the camera's distance from it, in blocks. None is read on a whole coordinate, which Blockpilot takes for a block's
// middle.
const TAG = "luminel_entity";
const SUBJECTS = [
  { name: "a slime", entity: "slime", data: "Size:3,NoAI:1b,Silent:1b,PersistenceRequired:1b", high: 1.05, front: 1.04,
    half: 0.45, spot: 0.2, camera: 4 },
  { name: "a player's skin", entity: "mannequin", since: MANNEQUINS,
    data: `profile:{texture:"minecraft:${PLAYER_SKIN}"},immovable:1b,hide_description:1b`, high: 1.05, front: 0.13,
    half: 0.12, spot: 0.06, camera: 2 },
];
// The light: how far west of the face it hangs and over the spots read, in blocks, and its reach.
const LIGHT_OFF = 1.5;
const LIGHT_OVER = 0.8;
const REACH = 6;
// The most of the light the pale half takes that the dark one may: a third by their texels, near all under a veil.
const DARK_TAKES = 0.6;
// How far west of the face a mod's red square stands, added to the picture, in blocks.
const GLOW_OFF = 0.3;

/** Writes the check's pack into its folder. */
function writePack(folder) {
  writePackMeta(folder, PACK_DESCRIPTION);
  const stripes = (x) => x % (2 * STRIPE) < STRIPE ? DARK : PALE;
  const slime = (x, y) => x < SLIME_BODY[0] && y < SLIME_BODY[1] ? stripes(x) : CLEAR;
  for (const [name, high, texelAt] of [["entity/slime/slime", 32, slime], [PLAYER_SKIN, SKIN_WIDE, stripes]]) {
    const file = join(folder, "assets", "minecraft", "textures", `${name}.png`);
    mkdirSync(dirname(file), { recursive: true });
    writeFileSync(file, paintedPng(SKIN_WIDE, high, texelAt));
  }
}

/**
 * Lights a subject red from before its face and holds its pale half to taking more of it than its dark one; and holds a
 * mod's square before its face to show over both, where mods draw after the lights.
 */
function checkSubject(node, center, subject, afterLights) {
  const [x, y, z] = center;
  const face = [x - subject.front, y + subject.high, z];
  const points = { north: [face[0], face[1], z - subject.half], south: [face[0], face[1], z + subject.half] };
  const read = (steps) => readPoints(node, steps, points, subject.spot);
  try {
    must(node, `server difficulty easy; server summon minecraft:${subject.entity} ${x} ${y} ${z} `
      + `{${subject.data},Rotation:[90f,0f],Tags:["${TAG}"]}; `
      + `camera at ${pos([face[0] - subject.camera, face[1], z])} look ${pos(face)}`);
    const unlit = read("wait 40t");
    if (afterLights) {
      const under = read(`luminel:glow over ${pos([face[0] - GLOW_OFF, face[1], z])} blend=add facing=west`);
      photograph(node, `entity-${subject.entity}-glow`);
      must(node, "luminel:glow off");
      const shown = Object.keys(points).map((half) => change(unlit, under, half, "r"));
      expect(shown.every((redder) => redder >= LIT), `a mod's square added to the picture before ${subject.name} shows`
        + " over it", `its halves +${shown.join(", +")}`);
    }
    const lit = read(addLight("entity", [face[0] - LIGHT_OFF, face[1] + LIGHT_OVER, z], "red", REACH));
    photograph(node, `entity-${subject.entity}`);
    const held = read("luminel:translucents off");
    photograph(node, `entity-${subject.entity}-translucents-off`);
    const [dark, pale] = unlit.north.g < unlit.south.g ? ["north", "south"] : ["south", "north"];
    const took = (reading, half) => change(unlit, reading, half, "r");
    expect(took(lit, pale) >= LIT && took(lit, dark) <= DARK_TAKES * took(lit, pale) && apart(lit, held) <= STILL,
      `${subject.name}, drawn blended, takes a red light by its texture, its pale half more than its dark one, and as`
        + " much with the pass over translucents held off",
      `the pale half +${took(lit, pale)}, the dark +${took(lit, dark)}; held off +${took(held, pale)}, `
        + `+${took(held, dark)}; pale ${shownRgb(unlit[pale])} unlit, ${shownRgb(lit[pale])} lit, dark `
        + `${shownRgb(unlit[dark])} unlit, ${shownRgb(lit[dark])} lit`);
  } finally {
    // Peace takes the slime away whole; killed, it would split.
    send(node, "?luminel:glow off; ?luminel:translucents on; ?luminel:light remove entity; "
      + `?server difficulty peaceful; wait 5t; ?server kill @e[tag=${TAG}]`);
  }
}

function checkEntityTexture(node, start, status) {
  if (minecraftAtLeast(node, "26.3") && status.shader_transparency) {
    skip("entity-texture", "26.3's improved transparency draws blended entities and water in one, after the lights");
    return;
  }
  const center = layPad(node, start);
  const pack = testPackFolder(node, PACK, PACK_DESCRIPTION);
  writePack(pack);
  try {
    loadingResources(node, `luminel:packs on ${PACK}`);
    SUBJECTS.filter(({ since }) => !since || minecraftAtLeast(node, since))
      .forEach((subject) => checkSubject(node, center, subject, Boolean(status.after_lights)));
  } finally {
    send(node, "?camera reset");
    loadingResources(node, `luminel:packs off ${PACK}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

export const CHECKS = [
  { name: "entity-texture", needs: ["drawing", "own-shading"], run: checkEntityTexture,
    about: "a slime and a player's skin, which the game draws blended, keep their texture under a light and"
      + " lie under a mod's glow" },
];
