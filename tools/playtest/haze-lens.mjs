// A beam in the air from a lamp with a lens starts as wide as the lens, not in a point.
import { must } from "../blockpilot.mjs";
import { added, cone, see, WINDOW } from "./haze-hall.mjs";
import { expect } from "./run.mjs";

// The lens's radius and how far off the camera looks at it from beside, level with it, so that its near edge lies no
// further to the side than its middle, in blocks.
const LENS = 0.5;
const OFF = 8;
const PIXELS = WINDOW[1] / 2 / (OFF * Math.tan(35 * Math.PI / 180));
// Where the beam is measured, in blocks before the lamp: at the lens, and where a lens may no longer show.
const AT_LENS = 0.1;
const FAR = 5;
// What counts as the beam, a share of the brightest of its column, and the least that is, in steps of 255.
const EDGE = 0.15;
const LEAST = 10;
// How wide the beam may be at the lens, over the lens, with it and at most without; how much wider it may be far out,
// in blocks; and the least share of the brightest the middle of the lens may show, for no dark notch.
const WIDTHS = [0.6, 1.15];
const POINT_WIDTH = 0.4;
const WIDER_FAR = 0.15;
const NOTCH = 0.4;

/** The red the beam adds to a column so many blocks before the lamp, from the top. */
function column(parts, ahead) {
  const x = Math.round(WINDOW[0] / 2 + ahead * PIXELS);
  const width = WINDOW[0] / parts.length;
  const part = parts[Math.floor(x / width)];
  return Array.from({ length: WINDOW[1] }, (_, y) => part[(y * width + x % width) * 3]);
}

/** How wide a column's beam is, in blocks, and how much it shows. */
function measured(rows) {
  const most = Math.max(...rows);
  const lit = rows.map((red, y) => (red >= Math.max(EDGE * most, 1) ? y : -1)).filter((y) => y >= 0);
  return { most, wide: (lit.at(-1) - lit[0] + 1) / PIXELS };
}

/** With a full block over the air before the lamp, whose shadow falls into the beam but not onto the lens. */
export function startsAtTheLens(node, { spot, fill }) {
  const lamp = [[-15, 11, 0], [-15, 11, 0]];
  const beside = [[-14, 12, 0], [-14, 12, 0]];
  const at = spot(-13.98, 11.5, 0.5);
  const seen = (lens) => {
    must(node, `luminel:light clear; ${cone("lamp", at, "1,0,0")} lens=${lens}; `
      + see([at[0], at[1], at[2] + OFF], at, "80t"));
    return added(node, `lens-${lens}`);
  };
  must(node, `${fill(...lamp, "stone")}; ${fill(...beside, "stone")}`);
  const [wide, point] = [seen(LENS), seen(0)];
  must(node, `luminel:light clear; ${fill(...lamp, "air")}; ${fill(...beside, "air")}`);
  const [start, before] = [measured(column(wide, AT_LENS)), measured(column(point, AT_LENS))];
  const over = start.wide / (2 * LENS);
  expect(start.most >= LEAST && over >= WIDTHS[0] && over <= WIDTHS[1] && before.wide <= POINT_WIDTH * 2 * LENS,
    "a beam starts as wide as its lamp's lens", `${start.wide.toFixed(2)} blocks at a lens of ${2 * LENS}, `
    + `${before.wide.toFixed(2)} without, ${start.most} steps`);
  const middle = WINDOW[1] / 2;
  const half = Math.round(LENS / 2 * PIXELS);
  const least = Math.min(...column(wide, AT_LENS).slice(middle - half, middle + half));
  expect(least >= NOTCH * start.most, "no notch in it beside a block", `${least} of ${start.most} steps at least`);
  const behind = Math.max(...[-0.1, -0.3, -0.6].flatMap((ahead) => column(wide, ahead)));
  expect(behind <= 1, "and none behind the lamp", `${behind} steps at most`);
  const [far, farPoint] = [measured(column(wide, FAR)), measured(column(point, FAR))];
  expect(Math.abs(far.wide - farPoint.wide) <= WIDER_FAR, `${FAR} blocks out it is as wide as from a point`,
    `${far.wide.toFixed(2)} and ${farPoint.wide.toFixed(2)} blocks`);
}
