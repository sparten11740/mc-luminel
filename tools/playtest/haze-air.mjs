// What a spot light's beam in the air does far off, behind a wall far off, and in the game's fog.
import { must, send } from "../blockpilot.mjs";
import { cone, frame, hazeHall, NONE, PLAYERS, readHall, see, undone, WINDOW } from "./haze-hall.mjs";
import { layPad, sizeWindow } from "./pad.mjs";
import { detailStep, expect } from "./run.mjs";

// The haze beams are read at: near the most a beam shows, a step of 255 is a tenth of its sum and more.
const FAINT = 0.1;
// How far its lamp lies off as a beam is read whole and halfway gone: by half for its lamp, and by half again for the
// air shown, as far off; and how far that may lie off a quarter.
const [WHOLE, HALFWAY] = [39, 44];
const FADE_OFF = 0.06;
// How far off blindness is read: before it, within it and past its end.
const BLIND = [2, 4, 12];
// The far wall's lamp, its beam square across the view, its wall 16 blocks along, and what shows past that on the
// frame, in frame heights right of its middle, as far above and below as the beam reaches: the player stands lower and
// moves; and the most steps of 255 the beam may add there, and must before it.
const LAMP_AT = [-15, 6, 0.5];
const LAMP_OFF = 38;
const PAST_WALL = 0.37;
const BEAM_HALF = 0.15;
const MOST_PAST = 1;
const LEAST_BEFORE = 20;

/**
 * The most a beam adds to a frame, by `more` at each pixel: in the whole of it, or in the rows a beam across it takes,
 * left and right of so many frame heights off its middle.
 */
function most(node, more, off = null) {
  const kept = off === null ? null : "far-wall";
  const [lit, without] = [frame(node, PLAYERS, kept), frame(node, NONE)];
  const whole = lit.reduce((sum, { width }) => sum + width, 0);
  const read = { left: 0, right: 0 };
  let before = 0;
  lit.forEach(({ bytes, channels, width, height }, part) => {
    const split = off === null ? whole : whole / 2 + off * height;
    const top = off === null ? 0 : Math.round((0.5 - BEAM_HALF) * height);
    for (let at = top * width; at < (height - top) * width; at++) {
      const side = before + at % width < split ? "left" : "right";
      read[side] = Math.max(read[side], more(bytes[at * channels], without[part].bytes[at * channels]));
    }
    before += width;
  });
  return read;
}

/** The beam's sum before it is eased, at the pixel that shows it most. */
function strongest(node) {
  const { left } = most(node, (lit, without) => (lit - without) / (255 - without));
  return -0.5 * Math.log(1 - 2 * Math.min(left, 0.499));
}

/** Seen straight on, a beam has gone to a quarter as its lamp lies 44 blocks off. */
function fadesFarOff(node, spot) {
  const [east, up, south] = LAMP_AT;
  must(node, cone("lamp", spot(...LAMP_AT), "1,0,0", { reach: 8, haze: FAINT }));
  const [whole, halfway] = [WHOLE, HALFWAY].map((far) => {
    must(node, see(spot(east, up, south + far), spot(...LAMP_AT)));
    return strongest(node);
  });
  expect(Math.abs(halfway / whole - 0.25) <= FADE_OFF, `${HALFWAY} blocks off a beam has gone to a quarter`,
    `${(halfway / whole).toFixed(2)} of it at ${WHOLE}`);
}

/** No beam passes a wall, however far off: past 40 blocks, where a surface's shadows fade out, it goes dark. */
function stoppedFarOff(node, { spot, fill }) {
  const [east, up, south] = LAMP_AT;
  must(node, `${fill([east + 16, 1, -3], [east + 16, 11, 4], "stone")}; `
    + `${cone("lamp", spot(...LAMP_AT), "1,0,0", { angles: "8,12", haze: 1 })} intensity=4; `
    + see(spot(east, up, south + LAMP_OFF), spot(...LAMP_AT), "80t"));
  const { left, right } = most(node, (lit, without) => lit - without, PAST_WALL);
  expect(left >= LEAST_BEFORE && right <= MOST_PAST, `${LAMP_OFF} blocks off a wall stops a beam`,
    `${left} steps before it, ${right} past it`);
  must(node, fill([east + 16, 1, -3], [east + 16, 11, 4], "air"));
}

/** No beam passes a closed door whose plate stands on the far side of its block, open toward the lamp. */
function stoppedByADoor(node, { spot, fill }) {
  const [east, up, south] = LAMP_AT;
  const wall = [[east + 6, 1, -3], [east + 6, 11, 4]];
  const [x, y, z] = spot(east + 6, up - 1, 0);
  const door = (half, at) => `server setblock ${x} ${at} ${z} minecraft:spruce_door[facing=west,half=${half}]`;
  must(node, `${fill(...wall, "stone")}; server fill ${x} ${y} ${z} ${x} ${y + 1} ${z} minecraft:air; `
    + `${door("lower", y)}; ${door("upper", y + 1)}; ${cone("lamp", spot(...LAMP_AT), "1,0,0", { angles: "10,20" })}; `
    + see(spot(east + 9, up + 0.5, south + 4), spot(east + 6.6, up, south), "80t"));
  const { left } = most(node, (lit, without) => lit - without);
  expect(left <= MOST_PAST, "a closed door stops a beam", `${left} steps past it`);
  must(node, fill(...wall, "air"));
}

/** How much of a beam blindness leaves, against the same beam unfogged. */
function yieldsToFog(node, spot) {
  const [east, up, south] = LAMP_AT;
  must(node, `${cone("lamp", spot(...LAMP_AT), "1,0,0", { haze: FAINT })}; `
    + "server effect give @p minecraft:blindness infinite 0 true");
  const left = BLIND.map((away) => {
    must(node, see(spot(east + 1, up, south + away), spot(east + 1, up, south)));
    const fogged = strongest(node);
    must(node, "luminel:gamefog off; wait 5t");
    const clear = strongest(node);
    must(node, "luminel:gamefog on; wait 5t");
    return fogged / clear;
  });
  expect(left[0] > left[1] && left[1] > 0.02 && left[2] < 0.02, "a beam yields to blindness, whole past its end",
    left.map((share, at) => `${BLIND[at]} blocks: ${share.toFixed(2)}`).join(", "));
}

function checkAir(node, start) {
  const hall = hazeHall(layPad(node, start));
  const { spot, fill } = hall;
  const { back } = sizeWindow(node, WINDOW);
  const room = [[-17, 0, -4], [16, 12, 46]];
  try {
    must(node, `cmd luminel debugline off; ${detailStep("full")}; ${fill(...room, "gray_concrete hollow")}`);
    readHall(node, hall);
    fadesFarOff(node, spot);
    stoppedFarOff(node, hall);
    stoppedByADoor(node, hall);
    yieldsToFog(node, spot);
  } finally {
    send(node, `?server effect clear @p; ?luminel:gamefog on; ${undone(back, fill(...room, "air"))}`);
  }
}

export const CHECKS = [
  { name: "haze-air", needs: ["own-pass", "spot-lights", "shadows", "haze"], run: checkAir,
    about: "a beam in the air fades 40 to 48 blocks away, is stopped by a wall there and by a closed door, and yields"
      + " to the game's fog" },
];
