#!/usr/bin/env node
// Writes the pack's light file: node light-packs/simply-light/generate.mjs
// Change a color or a lamp's place here, not in the file it writes. The format is in docs/light-files.md.
import { mkdirSync, writeFileSync } from "node:fs";
import { dirname, join } from "node:path";
import { fileURLToPath } from "node:url";

const FILE = join(dirname(fileURLToPath(import.meta.url)),
  "pack/assets/luminel_simply_light/luminel/lights/lamps.json");

// The light of each lamp color. A brightest channel under 255 would leave the lamp darker than without the pack.
// Black, gray and light gray have no color to give, so those lamps aren't listed and keep the game's own light.
const COLORS = {
  white: "#FFFFFF",
  orange: "#FFA32E",
  magenta: "#F04DFF",
  light_blue: "#8FE4FF",
  yellow: "#FFEC4A",
  lime: "#A8FF3D",
  pink: "#FFA3EC",
  cyan: "#1FC4FF",
  purple: "#B45AFF",
  blue: "#4A78FF",
  brown: "#FFC48A",
  green: "#4DFF4A",
  red: "#FF3B3B",
};

// An edge light's light sits this far from the floor or ceiling and from its wall, so it lights both evenly.
const EDGE = 0.2;

/** An edge light's lights by the sides its strip runs along; the first that holds is taken. */
function edgeLights(y) {
  const near = EDGE;
  const far = 1 - EDGE;
  // Half as strong as other lamps: strips run around whole rooms, and at full strength they wash the color out.
  const along = (sides, at, to) => ({
    ...sides.length && { when: Object.fromEntries(sides.map((side) => [side, true])) },
    intensity: 0.5, at, ...to && { to },
  });
  return [
    // Two opposite sides, or more: in the middle.
    along(["north", "south"], [0.5, y, 0.5]),
    along(["east", "west"], [0.5, y, 0.5]),
    along(["north", "east"], [far, y, near]),
    along(["south", "east"], [far, y, far]),
    along(["south", "west"], [near, y, far]),
    along(["north", "west"], [near, y, near]),
    along(["north"], [0.1, y, near], [0.9, y, near]),
    along(["south"], [0.1, y, far], [0.9, y, far]),
    along(["east"], [far, y, 0.1], [far, y, 0.9]),
    along(["west"], [near, y, 0.1], [near, y, 0.9]),
    // No side at all is drawn as a strip round all four.
    along([], [0.5, y, 0.5]),
  ];
}

const full = (color) => color === "white" ? "illuminant_block" : `illuminant_${color}_block`;
const named = (lamp) => (color) => color === "white" ? lamp : `${lamp}_${color}`;

// Each kind of lamp: its block's name by color, and where its light sits, written for facing north or the z axis.
const LAMPS = [
  [full, {}],
  [(color) => `${full(color)}_on`, {}],
  [named("illuminant_slab"), { at: [0.5, 0.5, 0.75], rotate_by: "facing" }],
  [named("illuminant_panel"), { at: [0.5, 0.5, 0.875], rotate_by: "facing" }],
  [named("wall_lamp"), { at: [0.5, 0.5, 0.91], rotate_by: "facing" }],
  [named("lightbulb"), { at: [0.5, 0.5, 0.84], rotate_by: "facing" }],
  // Rods are set end to end, so each is a little weaker.
  [named("rodlamp"), { intensity: 0.7, at: [0.5, 0.5, 0.1], to: [0.5, 0.5, 0.9], rotate_by: "axis" }],
  [named("lamp_post"), { at: [0.5, 0.69, 0.5] }],
  [named("edge_light"), edgeLights(EDGE)],
  [named("edge_light_top"), edgeLights(1 - EDGE)],
];

const inline = (light) => JSON.stringify(light, null, 1).replace(/\n */g, " ").replace(/\[ /g, "[")
  .replace(/ \]/g, "]");

function entry(name, lights, color) {
  const written = [lights].flat().map((light) => inline({ light_color: color, ...light }));
  const value = written.length === 1 ? written[0] : `[\n      ${written.join(",\n      ")}\n    ]`;
  return `    "simplylight:${name}": ${value}`;
}

const entries = LAMPS.flatMap(([name, lights]) => Object.entries(COLORS)
  .map(([color, hex]) => entry(name(color), lights, hex)));
mkdirSync(dirname(FILE), { recursive: true });
// Below every other file, so a player's own colors win.
writeFileSync(FILE, `{
  "format_version": 1,
  "priority": -1,
  "luminel:block_lights": {
${entries.join(",\n")}
  }
}
`);
console.log(`${entries.length} lamps`);
