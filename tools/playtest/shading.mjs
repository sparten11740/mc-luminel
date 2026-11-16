// The checks of how Luminel's renderer shades light on a surface: overlapping lights' headroom, a light's strength on
// a lit surface, and the surface's own colour.
import { must } from "../blockpilot.mjs";
import {
  addLight, buildRoom, change, layPad, layPatch, LIGHT_HEIGHT, LIT, onPad, over, pos, read, ROOM_CAMERA_HEIGHT, tint,
} from "./pad.mjs";
import { expect } from "./run.mjs";

// How many warm lights hang together, enough that adding them would clip every channel, and the least a channel must
// stay below 255 under them.
const STACKED = 3;
const HEADROOM = 5;
// The least share of what a red light adds to the dark room's white floor that it must add to the moonlit pad: grown,
// the pad keeps 91% (+100 against +110); screened alone it kept under 80%.
const KEEPS_ON_GREY = 0.85;
// The surface check: how far west of the centre its lime wool lies and east its black concrete, each patch's half
// width, in blocks; and the most of the pad's rise the lime's redness, and the black concrete's red, may show.
const SURFACE_OFF = 3;
const PATCH_HALF = 1;
const LIME_KEEPS = 0.7;
const BLACK_KEEPS = 0.35;

function checkOverlap(node, start) {
  const centre = layPad(node, start);
  const spots = { lit: centre };
  const at = over(centre, LIGHT_HEIGHT);
  const one = read(node, addLight("warm0", at, "warm"), spots).lit;
  const more = Array.from({ length: STACKED - 1 }, (_, i) => addLight(`warm${i + 1}`, at, "warm"));
  const all = read(node, more.join("; "), spots).lit;
  const brightness = (region) => region.r + region.g + region.b;
  const colour = (region) => [region.r, region.g, region.b].map(Math.round).join(" ");
  expect(brightness(all) >= brightness(one) + LIT && Math.max(all.r, all.g, all.b) <= 255 - HEADROOM,
    `${STACKED} warm lights together light the pad more than one, every channel short of white`,
    `one ${colour(one)}, ${STACKED} ${colour(all)}`);
}

function checkStrength(node, start) {
  const centre = layPad(node, start);
  const onPad = { pad: centre };
  const padBefore = read(node, "", onPad);
  const padLit = read(node, addLight("onPad", over(centre, LIGHT_HEIGHT), "red"), onPad);
  const room = buildRoom(node, start);
  const onFloor = { floor: room };
  must(node, `luminel:light clear; camera at ${pos(over(room, ROOM_CAMERA_HEIGHT))} look ${pos(room)}`);
  const floorBefore = read(node, "", onFloor);
  const floorLit = read(node, addLight("onFloor", over(room, LIGHT_HEIGHT), "red"), onFloor);
  const pad = Math.round(padLit.pad.r - padBefore.pad.r);
  const floor = Math.round(floorLit.floor.r - floorBefore.floor.r);
  expect(floor >= LIT && pad >= KEEPS_ON_GREY * floor,
    "a red light brightens the moonlit pad's red nearly as much as a dark room's white floor",
    `pad ${Math.round(padBefore.pad.r)} +${pad}, the closed room's floor ${Math.round(floorBefore.floor.r)} +${floor}`);
}

function checkSurface(node, start) {
  const centre = layPad(node, start);
  const spots = { pad: centre, lime: onPad(centre, -SURFACE_OFF), black: onPad(centre, SURFACE_OFF) };
  layPatch(node, spots.lime, PATCH_HALF, "lime_wool");
  layPatch(node, spots.black, PATCH_HALF, "black_concrete");
  const before = read(node, "", spots);
  const lit = read(node, [addLight("onPad", over(spots.pad, LIGHT_HEIGHT), "red"),
    addLight("onLime", over(spots.lime, LIGHT_HEIGHT), "red"),
    addLight("onBlack", over(spots.black, LIGHT_HEIGHT), "red")].join("; "), spots);
  const [pad, lime] = ["pad", "lime"].map((name) => change(before, lit, name, "r"));
  const [padRed, blackRed] = ["pad", "black"].map((name) => Math.round(lit[name].r - before[name].r));
  expect(pad >= LIT && lime <= LIME_KEEPS * pad && blackRed <= BLACK_KEEPS * padRed,
    "a red light reddens lime wool much less than the moonlit pad and barely reddens black concrete, taking on each"
      + " surface's own colour",
    `redness: pad ${Math.round(tint(before.pad, "r"))} +${pad}, lime wool ${Math.round(tint(before.lime, "r"))} `
      + `+${lime}; red: pad +${padRed}, black concrete ${Math.round(before.black.r)} +${blackRed}`);
}

export const CHECKS = [
  { name: "overlap", needs: ["drawing", "own-shading"], run: checkOverlap,
    about: "overlapping lights share the headroom the surface has left rather than clip to white" },
  { name: "strength", needs: ["drawing", "own-shading"], run: checkStrength,
    about: "a lone light keeps its strength on a surface the night already lights, as on a dark room's floor" },
  { name: "surface", needs: ["drawing", "own-shading"], run: checkSurface,
    about: "light takes on a surface's own colour: less on lime wool, little on black, all of it on the white pad" },
];
