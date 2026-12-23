// The checks of lights standing in for their blocks' game light: in their own color, warm white, fading, facing away
// from a wall, dim along a wall they graze, in a dim room, right by stone, over a glowing block's own faces, across the
// joints of a strip's own thin blocks and where they meet the pad seen at a slant, beside text the game draws
// full-bright, the hue of the nearest light's blocks where their game light is left, a hall's floor out to where that
// light ends, a strip whose color runs from one end to the other, on the pad and on a wall, a strip read every tick
// once the camera is back from a jump, and one passed between groups by key or place and switched dark with its blocks,
// or taken over by another group as a block is placed beside it, a run lengthened over a block placed in the same tick
// or shortened off one put out; the sky path drawing a moonlit frame with no light standing in as the stand-in shader
// did; and a still scene beside a light standing in held still.
import { copyFileSync, mkdirSync, rmSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import { must, mustAll, REPLY_SECONDS, send } from "../blockpilot.mjs";
import { itemStack, loadingResources, testPackFolder, writePackMeta } from "./light-files.mjs";
import {
  apart, buildRoom, CAMERA_HEIGHT, change, channels, displayState, EASED_WITHIN, FACE_CAMERA_HIGH, faceTheWall,
  FADE_BETWEEN, FADE_GONE_BY, FADE_SAMPLES, fillBlocks, gateScene, layPad, layPatch, letTheSkyIn, LIGHT_HEIGHT, LIT,
  litShare, meanOf, onFace, onPad, over, PAD_HALF, PART_WAY, photograph, pos, read, readPicture, readPoints,
  readPointsSteady, readSteady, ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, shownRgb, shutTheSky, SPOT, STILL, stillApart,
  STRIP_BLOCK_LIGHT, SURFACE, tint, untilDark, volumesAtWork, wallBlocks, WALL_EAST,
} from "./pad.mjs";
import { detailStep, expect, RUN } from "./run.mjs";

// The strip lying on the pad: its half length and height over the pad, in blocks, and its light blue.
const STAND_IN_HALF = 2;
const STAND_IN_OVER = 0.04;
const STAND_IN_COLOR = "60c8ff";
// Standing in, the least blueness (blue over the mean of red and green) beside it and the least its red falls, 0-255.
const STAND_IN_BLUE = 50;
const STAND_IN_RED_LESS = 30;
// The colors it then takes, which must work nothing out again, and how long the light without its blocks may take.
const STAND_IN_COLORS = ["ff3030", "30ff30", "ffb030", "ff40ff", STAND_IN_COLOR];
const STAND_IN_SETTLE = "80t";
// Warm white, about the game's own block light on white.
const WARM_WHITE = "ffe2b0";
// A pink strip facing away from the white wall, as far before it as a facing light fades out behind itself, in blocks.
const BEHIND_COLOR = "ff3aa0";
const BEHIND_OFF = 0.5;
// The rows of spots on the wall behind it: their heights over the pad, half length, spacing and radius, in blocks.
const BEHIND_ROWS = [0.6, 1.2, 1.8, 2.4];
const BEHIND_HALF = 1.5;
const BEHIND_STEP = 0.25;
const BEHIND_SPOT = 0.05;
// The most a channel may step between neighbors, 0-255, and the least red and blue over green, of the brightest.
const BEHIND_SMOOTH = 8;
const BEHIND_PINK = 0.3;
// The askew camera, west and north of the wall's middle, in blocks.
const BEHIND_ASKEW = [1.5, 3.5];
// A cyan strip along the edge of the room's south wall, laid white, and a plank ceiling so high over the floor, a
// sixteenth of a block from both, as a corner strip lies, facing down and out of the edge: its color, at full
// strength, its cells' light level and reach, and the intensity it is dimmed to, as a strip whose pieces are mostly
// dark.
const GRAZE_COLOR = "37ffed";
const GRAZE_LEVEL = 9;
const GRAZE_DIM = 0.2;
const GRAZE_CEILING = 3;
const GRAZE_OFF = 1 / 16;
// How far under its line the wall is read, in blocks; how far its red over green, each above its reading in the
// dark, may lie from the color's own; and the least share of the game light's brightest channel it keeps at full.
const GRAZE_UNDER = [0.6, 1.3, 2];
const GRAZE_HUE = 0.08;
const GRAZE_KEPT = 0.9;
// Dimmed to this share of its strength, by color and then by intensity, the light-blue strip on the pad must lift
// each spot, read so far south of it in blocks, over the pad without its blocks by that share of what it lifts it at
// full strength, within this.
const DIM_SHARE = 0.5;
const DIM_SOUTH = [1, 3];
const DIM_WITHIN = 0.15;
// stand-in-share: how many lights part the strip's blocks' light, each standing in for a share of one over that.
const SHARE_LIGHTS = 4;
// stand-in-box: the reach of a light lying in the strip's west cell alone, in blocks, short of the pad beside the
// east cell, so only the strip given as its box recolors there.
const BOX_REACH = 3;
// A white carpet in the middle of the strip's cells, the strip lying inside it so high over the pad, as a strip's
// light lies inside the bars of its own thin model, and the carpet's top, in blocks.
const OWN_FACE_OVER = 1 / 32;
const CARPET_TOP = 1 / 16;
// The joints: runs of white carpets (C) with light blocks (L) among them giving their game light, laid along z so many
// blocks east of the pad's center from so far north of it, each run's pieces from and to its cells' borders, lying
// inside the carpets as above; the camera so high over each scene; the spots at a joint or a run's end so far in from
// the border, inside the 64th where a light's nearest point lies outside their block, and their radius, a pixel or
// two; the pad read a block east of each run.
const JOINT_NORTH = 2;
const JOINT_RUNS = [
  { name: "one light", east: -3, cells: "CCLCC", pieces: [[0, 5]] },
  { name: "two pieces", east: 0, cells: "LCCL", pieces: [[0, 2], [2, 4]] },
];
const JOINT_CAMERA_HIGH = 2.5;
const JOINT_BLOCKS = { C: "white_carpet", L: `light[level=${STRIP_BLOCK_LIGHT}]` };
const JOINT_IN = 1 / 128;
const JOINT_SPOT = 1 / 512;
// A piece joined across cells, running diagonally: its ends east and south of its first cell, its cells in columns
// east (a space for none), and its spots likewise: on the carpet it crosses, by the piece and in the corner whose
// nearest point of it lies in the empty block next; the pad in that block, and a carpet it passes by.
const JOINT_DIAGONAL = {
  name: "diagonal", east: 3, from: [0.25, 0.25], to: [1.75, 2.75], cells: ["LCC", "C L"],
  own: { by: [0.8, 1.2], corner: [0.6, 1.9] }, beside: { empty: [1.75, 1.75], passed: [0.3, 2.5] },
};
// A strip's edge seen at a slant, as a consumer's camera sees it: runs of thin blocks from north to south so many
// blocks east of the pad's center, a light standing in along each a 32nd over the pad: white carpets after a light
// block; lanterns, which give off light, drawn by a pack of the checks' own as a consumer's strip, a red bar a 16th
// thick and an eighth wide along the middle of each block (its name, description and model); and a full-bright red
// bar as thin over light blocks, a block display (its block, size and tag). The cameras so far west of a run's middle,
// up and south of the southern border of its cell numbered EDGE_LOOK, looking at the pad there, in blocks, the run
// going on south past them, so its end, where a strip's side and end meet the pad, lies behind them; the part of the
// frame read, in fractions; the light's color and reach.
const EDGE_RUNS = [
  { name: "carpets", east: -6, cells: "LCCCCCCCCCCCC" },
  { name: "strip", east: 0, cells: "SSSSSSSSSSSSS" },
  { name: "bar", east: 6, cells: "LLLLLLLLLLLLL", bar: true },
];
const EDGE_LOOK = 5;
const EDGE_STRIP = { block: "lantern", pack: "luminel-test-strips", description: "Luminel's play tests: strips",
  model: { ambientocclusion: false, textures: { strip: "minecraft:block/red_concrete",
    particle: "minecraft:block/red_concrete" },
    elements: [{ from: [7, 0, 0], to: [9, 1, 16], shade: false, faces: Object.fromEntries(["down", "up", "north",
      "south", "west", "east"].map((face) => [face, { texture: "#strip" }])) }] } };
const EDGE_BLOCKS = { ...JOINT_BLOCKS, S: EDGE_STRIP.block };
const EDGE_CAMERAS = [[1.5, 1.8, 3], [1.5, 1.8, 4.5], [1.5, 2.2, 6], [1.2, 1.6, 3.5], [1.8, 1.8, 3.5], [1, 1.4, 2.5],
  [2, 2.4, 5], [1.3, 2, 4]];
const EDGE_CROP = "0.45,0.2,0.8,0.7";
const EDGE_COLOR = "ff3030";
const EDGE_REACH = 4;
const EDGE_BAR = { block: "red_concrete", west: 7 / 16, wide: 1 / 8, thick: 1 / 16, tag: "luminel_edge" };
// The ways across a pixel its neighbors are read: along the row, the column and both diagonals.
const EDGE_ACROSS = [[1, 0], [0, 1], [1, 1], [1, -1]];
// The noise of a pixel's reading beyond the two shots' spread: a step of the picture's rounding.
const EDGE_ROUNDING = 1;
// How many of the outliers found a check names.
const EDGE_NAMED = 3;
// The dim room's red strip, facing down: its height over the floor, half length and reach, in blocks (12, keeping 0.56
// of the strength 6 gave the blackstone before the falloff of 19 November).
const DIM_ROOM_STRIP_HIGH = 2;
const DIM_ROOM_STRIP_HALF = 2;
const DIM_ROOM_REACH = 12;
// The game light levels its cells give off in turn, at each brightness setting (the option's gamma).
const DIM_ROOM_LEVELS = [0, 2, 4, 6];
const DIM_ROOM_BRIGHTNESS = { default: 0.5, Moody: 0 };
// The blackstone under it, read at every other texel of a block's 16, each spot this wide, in blocks.
const TEXELS = 16;
const TEXEL_SPOT = 1 / 40;
// The share of a texture's contrast a light must keep: the dim room's against level 6 at default brightness, the stone
// by a strip's against its blocks' light alone; and how much brighter the dim room may read a level down, 0-255 (its
// hue comes to count from level 6).
const TEXTURE_KEPT = [0.85, 1.15];
const DIM_ROOM_RISE = 2;
// Where the white floor is read, south of the strip in blocks, and at which level and setting.
const DIM_ROOM_WHITE_SOUTH = 2;
const DIM_ROOM_WHITE_AT = { level: 4, brightness: "default" };
// The stone-by-strip check's red strip, standing in for light blocks of a strip block's full glow: how far over the
// floor and north of the stone block's edge it lies inside its cells, and the camera's height, in blocks; how many
// times as red the stone must read under it, and how much of its green it may keep, as the strip takes that light over.
const STONE_OFF = 0.06;
const STONE_CAMERA_HIGH = 4;
const STONE_REDDER = 1.2;
const STONE_GREEN_KEPT = 0.8;
// The entity-by-strip check, stone of block displays in the stone's place: how many times as red it must read, less
// than the stone, as it grows less (1.18 on 1.21.11), and the displays' tag. While each texel grew to white alone it
// kept 0.74 of its contrast.
const DISPLAY_REDDER = 1.1;
const DISPLAY_TAG = "luminel_stone";
// The own-glow check's blocks, east of the center and up (the sea lantern over the glowstone's top), their lights'
// reach, how far past each outer face the pad is read, in blocks, and how much bluer it must turn.
const OWN_GLOW_BLOCKS = [["glowstone", -1, 0], ["sea_lantern", 1, 2]];
const OWN_GLOW_REACH = 15;
const OWN_GLOW_BESIDE = 1;
const BESIDE_BLUER = 30;
// The first-frames check's lit candle cake, a low block giving off light: how high its icing lies and how far over
// it, in its own block, a red light hangs, the light's reach (12, keeping 0.56 of the strength 6 gave the pad beside
// before the falloff of 19 November), where on the icing it is read (off the candle) and how far round, in blocks; how
// many ticks it is sampled once placed and once removed, and how often it is placed again.
const CAKE = "candle_cake[lit=true]";
const CAKE_HIGH = 0.5;
const CAKE_LIGHT_OVER = 0.25;
const CAKE_REACH = 12;
const CAKE_READ_OFF = 0.25;
const CAKE_SPOT = 0.1;
const FIRST_SAMPLES = 4;
const FIRST_ROUNDS = 8;
// The item check's frame, hung on the white wall's western face a block over a run of cells at its foot: the item in
// it, the camera's distance west of the face, and where the item's blade and the wall beside are read from the
// frame's middle (west, up, south), each so far round, in blocks.
const FRAME_ITEM = "diamond_sword";
const FRAME_CAMERA_OFF = 1.2;
const FRAME_BLADE = [0.05, 0.09, 0.09];
const FRAME_WALL = [SURFACE, 0, 0.7];
const FRAME_SPOT = 0.025;
// The run's lights: white, cooler than the game's warm light, then red. Under the white the item must turn bluer by
// at least this share of what the wall beside it does; under the red keep the wall's share of its green, within this.
const FRAME_WHITE = "ffffff";
const FRAME_RED = "ff2030";
const FRAME_TINT_SHARE = 0.5;
const FRAME_GREEN_KEPT = 0.1;
// The glow-text check's oak sign, standing this far south of the strip's cells and facing them, each line glowing
// white full blocks, which the game draws full-bright; how high over the pad its text's middle lies, how far east of
// that its wood is read, each spot so far round, and the camera's distance north of it, in blocks.
const SIGN_SOUTH = 2;
const SIGN_LINE = "███";
const SIGN_TEXT_HIGH = 0.9;
const SIGN_WOOD_EAST = 0.3;
const SIGN_SPOT = 0.02;
const SIGN_CAMERA_OFF = 1.7;
// The strip's red at full and at half strength, and the least it takes off the wood's green standing in, 0-255.
const SIGN_RED = "ff0000";
const SIGN_RED_HALF = "800000";
const SIGN_GREEN_LESS = 20;
// The still scene: two rows of light blocks at full level, each with white squares the game draws full-bright lying on
// the pad south of it (block displays at full brightness, a column of each block, mirrored in the second row), a sign
// north of it whose glowing text faces south, and the pad beside, all mirrored about the pad's middle; a red strip
// standing in for the first row's blocks alone, at a reach short of the second row, so the second row is what the
// first shows without the light, in the same frames under the same flicker of the game's block light. The rows'
// cells west of the middle (their first and last column), the row south of the center, the squares' rows south of
// the cells, the sign's column and its row from the cells', the pad's spot east of the first row's last column, the
// squares' share of a block and height, how far round each spot is read, and the camera south of and over the
// middle. Each spot is read a frame a tick for so many ticks, as the light is placed once and as its group sets it
// again unchanged each tick, as a mod does.
const STILL_LEVEL = 15;
const STILL_REACH = 8;
const STILL_CELLS = [-7, -5];
const STILL_ROW = -3;
const STILL_SQUARES = ["snow_block", "white_wool", "yellow_wool"];
const STILL_SOUTH = [1, 2, 3, 4];
const STILL_SIGN = [-6, -2];
const STILL_PAD = [-3.5, 1.5];
const STILL_SQUARE = 0.8;
const STILL_SQUARE_HIGH = 1 / 16;
const STILL_SPOT = 0.12;
const STILL_CAMERA = [7, 7];
const STILL_TICKS = 20;
// How long the scene is let settle once the light is placed and no volume is at work, as the strip room's pass is,
// how often that is looked for and how many times at most.
const STILL_SETTLE = "160t";
const STILL_LOOK = "20t";
const STILL_LOOKS = 30;
// The one step of the picture's rounding by which two readings' movements may differ, each rounded on its own.
const STILL_ROUNDING = 1;
// How far the lit pad without the light must move over a reading for the game's flicker to show past that rounding,
// and how many readings are taken at most for it to: in a calm window it moves less than a step, and a comparison
// against it shows nothing of the flicker.
const STILL_FLICKER_SHOWN = 2;
const STILL_READS = 5;

// The light-blue strip on the pad standing in with its color running from end to end: red to blue, then light blue
// to this share of it, a chase's tail; the spots beside it, at its first end, its middle and just past its second end
// (each a hundredth east, as Blockpilot takes a whole coordinate for a block's center), so many blocks south of it.
const GRADIENT_RED = "ff3030";
const GRADIENT_BLUE = "3030ff";
const GRADIENT_TAIL = 0.25;
const GRADIENT_SOUTH = [1, 3];
// The least the ends' spots lie apart in their lead (red less blue), 0-255, the moonlight casting all of them blue;
// and how far the middle's lead may lie from the ends' mean, as a share of that. Each end of the tail must read within
// this, in every channel, of a strip of that end's one color standing in.
const GRADIENT_APART = 60;
const GRADIENT_MIDDLE = 0.15;
const GRADIENT_AS_ONE = STILL;
// A consumer's gradient on a wall: a piece running from red to blue along so many light blocks of STRIP_BLOCK_LIGHT
// at the white wall's foot, a 32nd over the pad and facing up, standing in for them; the wall read beside the middle
// of each end's block so high over the pad, low, where the piece's own light is most of what it adds, and high, where
// most is its blocks' game light given back in its hue, so far round, at full intensity and dimmed, out under the moon
// and then in a box of white concrete shutting it out, which reaches so far west of the wall, north and south of the
// pad's center and up from the pad, in blocks.
const WALL_GRADIENT_RED = "ff3040";
const WALL_GRADIENT_BLUE = "4070ff";
const WALL_GRADIENT_CELLS = 4;
const WALL_GRADIENT_OVER = 1 / 32;
const WALL_GRADIENT_HEIGHTS = [0.6, 2.4];
const WALL_GRADIENT_SPOT = 0.1;
const WALL_GRADIENT_INTENSITIES = [1, 0.5];
const WALL_GRADIENT_BOX = [7, 5, 3];
// How far the light the piece adds beside each end shut in from the moon, the wall less the wall without it and its
// blocks, may lie from the nearest point's mix in its other color over its own (blue over red by the red end, red
// over blue by the blue end). Judged on the wall's whole reading, the moonlit wall's own blue fails it (0.77 by the
// red end). Under the moon, whose light yields to the piece's, the wall reads as shut in plus no more of the moon's
// light than the wall without the piece shows, to within a reading's flicker, channel by channel.
const WALL_GRADIENT_WITHIN = 0.1;
// The most of the moon's light, by luminance, the wall may keep low beside each end of the piece at full intensity,
// where the piece far outshines it: its reading under the moon less shut in, over the wall without the piece under the
// moon less shut in. With the moon's light whole (--moon-yield off) it kept 0.85 and 0.88.
const WALL_GRADIENT_MOON_KEPT = 0.4;

// The sky path check: a moonlit frame with no light standing in, drawn by the sky path and by the stand-in shader as
// before it (luminel:skypath standin), read pixel by pixel, the middle of the frame cut to half its width so the
// screenshot keeps the frame's own pixels, so many times by each in turn, at full and at half the resolution: on the
// pad from over it, a red and a blue point, a green strip lying on it facing up and a white spot aimed down, round a
// pillar of white concrete so high that shadows them; then on the wall the wall gradient's run, its color running red
// to blue, without its light blocks, whose game light would flicker. No pixel holding still in each shader's frames
// may differ from one shader to the other, at least so many of the pixels must hold still, and the lights must move at
// least so many.
const SKY_PATH_CROP = "0.25,0.1,0.75,0.9";
const SKY_PATH_READS = 3;
const SKY_PATH_PILLAR = 2;
const SKY_PATH_LIT_SHARE = 0.05;
const SKY_PATH_STILL = 0.5;

// The gate check, in the box shutting the sky out of the game light's whole window (gateScene): a light on the floor so
// far east of the camera and south of its path, and one so far past the box's east wall, each of this reach and 1.5
// over the floor; the walk east, half a block a tick, past the wall to so far beyond it; and the most a lit spot may
// step from one tick to the next while it is seen, and the least the moon's blue must yield outside, 0-255.
const GATE_INSIDE = [35, 3];
const GATE_OUTSIDE = 10;
const GATE_REACH = 6;
const GATE_WALK_PAST = 6;
const GATE_STEP = STILL;
// How far the camera walks inside while the window takes in the sky outside, its spot inside on screen, in blocks.
const GATE_FLIP_WALK = 10;

// The provenance check: a stone wall this far north of the pad's center, its half length and height, in blocks; two
// runs of strip standing in for light blocks of STRIP_BLOCK_LIGHT, red and cyan, each this long; how far west and east
// of the center the wall's back is read, the camera's distance north of the wall, and how high both are; the least
// each end of the back leads by its nearer run's hue (its red less the mean of its green and blue, or that the other
// way), past a reading's flicker; and the least the face in cyan's room leads by cyan, there far the nearer, 0-255.
const SOURCE_WALL_NORTH = 2;
const SOURCE_WALL_HALF = 6;
const SOURCE_WALL_HIGH = 3;
const SOURCE_RUN = 3;
const SOURCE_RED = "ff3030";
const SOURCE_CYAN = "30ffff";
const SOURCE_READ_OFF = 5;
const SOURCE_CAMERA_NORTH = 6;
const SOURCE_HIGH = 1;
const SOURCE_LEADS = STILL;
const SOURCE_ROOM_LEADS = 30;

// The hall check: a closed hall of white concrete, the middle of its floor so far east and south of the start (west of
// the closed room, clear of every other check's), its inside so wide, deep and high, in blocks; light blocks of
// STRIP_BLOCK_LIGHT along its north wall at floor level, and a cyan strip through their middles, as far reaching,
// standing in for them.
const HALL_AWAY = [-32, 24];
const HALL_WIDE = 16;
const HALL_DEEP = 16;
const HALL_HIGH = 5;
const HALL_COLOR = "40e0ff";
// The floor along its middle line, read every half block from a block off the lit wall to one off the far wall, from a
// camera this far under the ceiling looking straight down at the line's middle, with a field of view wide enough to
// see the whole line, in degrees.
const HALL_FROM = 1;
const HALL_STEP = 0.5;
const HALL_CAMERA_UNDER = 0.2;
const HALL_FOV = 110;
// Where its blocks' game light is left past the strip's own light, in blocks from the wall, the floor must read in
// the strip's hue, its green and blue each over its red by more than a reading's flicker; no place within the strip's
// reach may read warmer (red less blue) than the floor on both sides of it by more than this, 0-255 (past it the
// game's smooth lighting spreads its blocks' last level half a block on, where no light reaches); and from here on,
// past the blocks' game light and the strip's reach, the floor must read as the game's light alone.
const HALL_HUED_AT = [7, 9];
const HALL_LEADS = STILL;
const HALL_BAND = 2;
const HALL_PAST = 13;

// The jump check: the red strip on the pad standing in for its blocks, the camera taken away and back, as by a
// teleport. The spots read past the run's east end and beside it; the jumps, so far up and south of the pad's center
// looking back at it from beyond the grids round the camera, its blocks out of their window, so far east, past the
// view distance, the chunks round the pad gone from the client meanwhile, and so far straight up, past the view
// distance too, the chunks kept, so the pad is drawn from the first frame back while the strip fades in; how long the
// camera is away and how many ticks are read once it is back, in ticks.
const JUMP_COLOR = "ff3030";
const JUMP_PAST_END = 1.5;
const JUMP_UP = [87, 50];
const JUMP_EAST = 300;
const JUMP_HIGH = 300;
const JUMP_AWAY_TICKS = 60;
const JUMP_TICKS = 40;
// How many ticks back the strip may still be fading in and taking its blocks over: its three ticks of fade and the
// 150 ms of its take-over; from then on the pad must read as settled.
const JUMP_FADE_TICKS = 6;
// The sections of the window round the camera the game light's grids keep, 8 a side, as luminel:watch counts them.
const SECTIONS_IN_WINDOW = 512;
// The ticks the references are read over, a frame a tick as the checks read their own, to take in the game's block
// light flickering a few of 255 in red from one tick to the next.
const JUMP_BAND_TICKS = 20;
// The hand-over: a white strip standing in for a row of light blocks dimmer than its reach, hung so high over the pad
// along their middles, so brighter past its east end than their light alone, in a box shut from the sky so far round
// the pad's center and so high, the camera in it; a mod's
// white glow added there as strong as the strip is not shown (luminel:glow's light=), lying a 50th over the pad and
// matched by luma to the strip settled from its own strength; the strip placed again so many times, the spot read
// every frame drawn for so long each (flicker), its last frames the strip settled; how far under the lower of the two
// ends a frame may read, in luma, a few as the game's block light flickers.
const HANDOVER_COLOR = "ffffff";
const HANDOVER_BLOCK_LIGHT = 6;
const HANDOVER_HEIGHT = 1;
const HANDOVER_BOX_HALF = PAD_HALF + 1;
const HANDOVER_BOX_HIGH = CAMERA_HEIGHT + 2;
const HANDOVER_GLOW_HEIGHT = 0.02;
const HANDOVER_ROUNDS = 3;
const HANDOVER_READ = "12t";
const HANDOVER_SETTLED_FRAMES = 15;
const HANDOVER_UNDER = 2.5;
// The glow's strength unless told, as luminel:glow has it.
const DEFAULT_GLOW_STRENGTH = 0.35;
// A lamp switched back on: the jump check's strip in white and its blocks, both taken away, then the strip placed again
// so many ticks before its blocks reach the client, each round held dark so long first, the spots read every frame for
// so long after.
const RELIT_COLOR = "ffffff";
const RELIT_LEADS = [1, 2, 3];
const RELIT_DARK = "80t";
const RELIT_READ = "30t";
// A round with a frame brighter than both reports so many frames, from so many before the first.
const RELIT_WATCHED = 12;
const RELIT_WATCHED_BEFORE = 2;
// A light replaced: the jump check's strip taken away and an equal one placed for the same blocks in the same tick, so
// many times, the spots read every frame for so long after.
const REPLACED_ROUNDS = 4;
const REPLACED_READ = "20t";
// Then replaced by one of another color and back, at most so many times until a frame is seen part-way, over so many
// ticks as a round's start spreads, each watched for so long: the keyframe, the tick eased over and a frame after.
const REPLACED_OTHER_COLOR = "3030ff";
const RECOLORED_ROUNDS = 6;
const RECOLORED_SPREAD = 3;
const RECOLORED_WATCH = "5t";
// A light passed on by key: the jump check's strip standing in for its blocks, passed in a tick between the script's
// two groups given their lights at once (luminel:groups), both sharing keys, the second holding a strip of its own over
// light blocks so far north of it whose name sorts after, so passed by index it takes that one's place in its list;
// the spots read every frame for so long after each pass, so many passes by key, alternately each way, then by index.
const KEYED_REST_NORTH = 3;
const KEYED_ROUNDS = 4;
const KEYED_ORDER_ROUNDS = 2;
const KEYED_READ = "20t";
// Then switched dark as a mod switches a run off: the piece alone in the first group, its blocks set to air on the
// client and the group cleared in one call, so many times each way, the spots read every frame for so many ticks; no
// frame may pass the strip settled by more than STILL in luma, nor fall under the dark settled by more, and by key the
// spots reach the dark, within STILL, no later than so many ticks after they do by index.
const DARK_ROUNDS = 3;
const DARK_READ_TICKS = 20;
const DARK_SLACK_TICKS = 1;
// The first frames of each round the report shows.
const DARK_WATCHED = 8;
// The switch-dark and take-over steps lay the piece across the section border along x nearest the pad's center, a
// section's edge in blocks, its first two cells west of the border; the spots beside it read half a block either side
// of the border, as a seam would show there.
const SECTION = 16;
// Taken over: a light block placed just past the piece's east end and the piece passed by key from the first group to
// the second in the same call, lengthened over that block, as a mod's panel placed beside a run takes the run's light
// over; in turn with the piece's blocks rebuilt and told of as changed too, their states kept, as the mod rewrites
// them; and the piece passed as it lies, its blocks rewritten with another light level, brighter or dimmer, and its
// reach following them or kept, as a panel taking a run over sets its strips' light. So many rounds of each, the spots
// read every frame for so many ticks: no frame may pass the higher of the run settled before and after by more than
// STILL in luma, nor fall under the lower by more.
const TAKE_ROUNDS = 3;
const TAKE_READ_TICKS = 20;
const TAKE_WAYS = [
  { name: "placed", place: true }, { name: "rewritten", place: true, touch: true },
  { name: "brighter", level: 15, reach: 15 }, { name: "dimmer", level: 9, reach: 9 },
  { name: "brighter, reach kept", level: 15 }, { name: "dimmer, reach kept", level: 9 },
];
// Lengthened: the stand-in check's light-blue strip standing in, then in one call a light block placed just past its
// east end and the strip lengthened over it, as a mod placing a strip beside a run lengthens the run's light: given
// again by key in the other group, in its own group, or moved by its handle; by key, the strip so lengthened shortened
// off that block put out in the same call; lengthened over two blocks placed at once; and lengthened over a block
// placed across the section border along x nearest the pad's center, the strip's west of it. So many rounds of each,
// the spot so far past the longer strip's end, in blocks, read every frame for so many ticks: no frame may pass the
// higher of the strip settled before and after by more than STILL in luma, nor fall under the lower by more.
const LENGTHENED_PAST = 0.5;
const LENGTHENED_ROUNDS = 3;
const LENGTHENED_READ_TICKS = 20;
const LENGTHENED_WAYS = [
  { name: "by key", op: "add", from: "a", to: "b" }, { name: "in its own group", op: "add", from: "a", to: "a" },
  { name: "by its handle", op: "move" }, { name: "shortened by key", op: "add", from: "a", to: "b", shorten: true },
  { name: "by two blocks, by key", op: "add", from: "a", to: "b", added: 2 },
  { name: "across a section border, by key", op: "add", from: "a", to: "b", border: true },
];
// The walk in: a run of light blocks along x through the pad's center, so many pieces of strip so long standing in for
// them, the floor beside it white for so far each side of the center and so far north and south; the camera walking
// toward the run's east end from so far past it, outside the grids' window, to so far past it, so high, so far a tick,
// looking at the run's middle; and how near the camera a spot must lie for the grids round it to count wholly
// (luminelGameLightNear), all in blocks. The run is long enough that its last section comes into the window, 64 to
// 79 blocks off, with the spot by its east end within that nearness wherever the sections' edges fall.
const WALK_PIECES = 10;
const WALK_PIECE = 5;
const WALK_FLOOR = [27, 2];
const WALK_FROM = 100;
const WALK_TO = 8;
const WALK_HIGH = 8;
const WALK_STEP = 0.5;
const WALK_NEAR = 40;
// Game ticks a second, for how long the walk's reply may take.
const TICKS_A_SECOND = 20;

/** The cells of the strip lying on the pad, as a fill takes them, its first end and both ends as luminel:light does. */
function standInStrip(center) {
  const [x, y, z] = center.map(Math.floor);
  return {
    cells: `${x - STAND_IN_HALF} ${y} ${z} ${x + STAND_IN_HALF} ${y} ${z}`,
    first: [x - STAND_IN_HALF, y + STAND_IN_OVER, z + 0.5],
    ends: `${pos([x - STAND_IN_HALF, y + STAND_IN_OVER, z + 0.5])} `
      + `${pos([x + STAND_IN_HALF + 1, y + STAND_IN_OVER, z + 0.5])}`,
  };
}

function checkStandIn(node, start) {
  const center = layPad(node, start);
  const { cells, ends } = standInStrip(center);
  const spots = { beside: onPad(center, 0, 1) };
  const blueness = (reading) => Math.round(tint(reading.beside, "b"));
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    const over = readSteady(node, `luminel:light add strip ${ends} color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0; wait ${STAND_IN_SETTLE}`, spots);
    const standing = readSteady(node, `luminel:light move strip ${ends} standin=on; wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "stand-in");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1, "a strip told to stand in stands in for each block it"
      + " lies in that gives off light", `${placed.stands_in_for} blocks; ${must(node, "luminel:status").standing_in}`);
    expect(blueness(standing) >= STAND_IN_BLUE
      && standing.beside.r <= alone.beside.r - STAND_IN_RED_LESS,
      "standing in for its blocks' game light, a light-blue strip leaves the pad beside it blue, not pale",
      `blueness ${blueness(alone)} by the game's light alone, ${blueness(over)} with the strip over it, `
      + `${blueness(standing)} standing in; red ${Math.round(alone.beside.r)}, ${Math.round(over.beside.r)}, `
      + `${Math.round(standing.beside.r)}`);
    const workedOut = must(node, "luminel:status").worked_out;
    for (const color of STAND_IN_COLORS) {
      must(node, `luminel:light move strip ${ends} color=${color}; wait 5t`);
    }
    const after = must(node, "luminel:status").worked_out;
    expect(after === workedOut, "changing a stand-in light's color works the game's light out no further",
      `worked out ${workedOut} times before ${STAND_IN_COLORS.length} colors, ${after} after`);
    const back = readSteady(node, `luminel:light move strip ${ends} standin=off; wait ${STAND_IN_SETTLE}`, spots);
    expect(Math.abs(blueness(back) - blueness(over)) <= STILL && Math.abs(back.beside.r - over.beside.r) <= STILL,
      "told to stand in no longer, the strip lies over its blocks' game light as before",
      `blueness ${blueness(back)}, red ${Math.round(back.beside.r)}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

function checkStandInWarm(node, start) {
  const center = layPad(node, start);
  const { cells, ends } = standInStrip(center);
  const spots = { beside: onPad(center, 0, 1) };
  const warmth = (reading) => Math.round(reading.beside.r - reading.beside.b);
  const color = ({ beside }) => shownRgb(beside);
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    const standing = readSteady(node, `luminel:light add strip ${ends} color=${WARM_WHITE} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "stand-in-warm");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1, "the warm-white strip stands in for each of its blocks",
      `${placed.stands_in_for} blocks; ${must(node, "luminel:status").standing_in}`);
    expect(warmth(standing) >= warmth(alone) && standing.beside.r >= alone.beside.r - STILL,
      "standing in for its blocks' game light, a warm-white strip leaves the pad beside it as warm as that light did",
      `${color(alone)} by the game's light alone, red ${warmth(alone)} over blue; ${color(standing)} standing in, `
      + `red ${warmth(standing)} over blue`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

function checkStandInFade(node, start) {
  const center = layPad(node, start);
  const { cells, first, ends } = standInStrip(center);
  const spots = { beside: onPad(center, 0, 1) };
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    const standing = readSteady(node, `luminel:light add strip ${ends} color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const replies = send(node, `luminel:watch start ${pos(first)}; luminel:light remove strip; sample pixels `
      + `beside=@${pos(over(spots.beside, SURFACE))} r=${SPOT} every 1t x${FADE_SAMPLES}; luminel:watch stop`);
    const failed = replies.find((reply) => reply.ok === false);
    if (failed) {
      throw new Error(`watching the strip's fade: ${failed.err} ${failed.arg ?? ""}`);
    }
    const fading = (replies.at(-1).rows ?? []).filter((frame) => frame.fade > 0 && frame.fade < 1);
    expect(fading.length > 0 && fading.every((frame) => frame.stands_in > 0),
      "a removed stand-in light is handed standing in for its blocks on every frame of its fade",
      `${fading.length} frames: ` + fading.map((frame) => `${Number(frame.fade).toFixed(2)}:${frame.stands_in}`)
        .join(" "));
    const [blue, warm] = [standing.beside.r, alone.beside.r];
    const reds = replies.at(-2).rows.map((row) => Math.round(row.beside.r));
    const between = reds.some((red) => red > blue + FADE_BETWEEN[0] * (warm - blue)
      && red < blue + FADE_BETWEEN[1] * (warm - blue));
    const neverRedder = reds.every((red) => red <= warm + STILL);
    const back = reds.slice(FADE_GONE_BY - 1).every((red) => Math.abs(red - warm) <= STILL);
    expect(warm - blue >= STAND_IN_RED_LESS && between && neverRedder && back,
      "as it fades, the pad beside it turns from its blue back to the warm game light, no pop",
      `red ${Math.round(warm)} by the game's light alone, ${Math.round(blue)} standing in, then a tick apart `
        + reds.join(" "));
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/** The spots read on the wall behind the facing strip: row by row, each from north to south. */
function behindSpots(center) {
  const count = Math.round(2 * BEHIND_HALF / BEHIND_STEP) + 1;
  return BEHIND_ROWS.map((high) => Array.from({ length: count }, (_, at) => {
    const [x, y, z] = onFace(center, high);
    return [x, y, z - BEHIND_HALF + at * BEHIND_STEP];
  }));
}

/**
 * Reads those spots after steps: the most a channel steps between neighbors in a row, and the least pink a spot
 * shows, its red and blue over its green as a share of its brightest channel.
 */
function readBehind(node, steps, rows) {
  const points = Object.fromEntries(rows.flatMap((row, high) => row.map((at, spot) => [`r${high}s${spot}`, at])));
  const reading = readPoints(node, steps, points, BEHIND_SPOT);
  const seen = rows.map((row, high) => row.map((_, spot) => reading[`r${high}s${spot}`]));
  const pink = ({ r, g, b }) => ((r + b) / 2 - g) / Math.max(r, g, b, 1);
  const step = (one, other) => Math.max(...["r", "g", "b"].map((channel) => Math.abs(one[channel] - other[channel])));
  return {
    step: Math.round(Math.max(...seen.flatMap((row) => row.slice(1).map((spot, at) => step(spot, row[at]))))),
    pink: Number(Math.min(...seen.flat().map(pink)).toFixed(2)),
  };
}

function checkStandInFacing(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const cells = `${face - 1} ${y + 1} ${z - STAND_IN_HALF} ${face - 1} ${y + 1} ${z + STAND_IN_HALF}`;
  const strip = `luminel:light add strip ${pos([face - BEHIND_OFF, y + 1.5, z - STAND_IN_HALF])} `
    + `${pos([face - BEHIND_OFF, y + 1.5, z + STAND_IN_HALF + 1])} color=${BEHIND_COLOR} reach=${STRIP_BLOCK_LIGHT} `
    + "facing=-1,0,0 standin=on";
  const rows = behindSpots(center);
  const askew = [face - BEHIND_ASKEW[0], center[1] + FACE_CAMERA_HIGH, center[2] - BEHIND_ASKEW[1]];
  try {
    faceTheWall(node, center);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const front = readBehind(node, `${strip}; wait ${STAND_IN_SETTLE}`, rows);
    photograph(node, "stand-in-facing");
    const side = readBehind(node, `camera at ${pos(askew)} look ${pos(onFace(center, FACE_CAMERA_HIGH))}`, rows);
    photograph(node, "stand-in-facing-askew");
    expect([front, side].every((seen) => seen.step <= BEHIND_SMOOTH && seen.pink >= BEHIND_PINK),
      "the wall behind a facing strip standing in for its blocks reads the strip's color smoothly",
      `face on, neighbors within ${front.step}, pink at least ${front.pink}; askew, within ${side.step}, at least `
        + `${side.pink}`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

/** Red over green: of the grazing strip's color, or of a spot of the wall above its reading in the dark. */
function redOverGreen(spot, dark) {
  const [red, green] = spot ? [spot.r - dark.r, spot.g - dark.g]
    : [parseInt(GRAZE_COLOR.slice(0, 2), 16), parseInt(GRAZE_COLOR.slice(2, 4), 16)];
  return red / Math.max(green, 1);
}

/** Whether the wall under the grazing strip reads its hue at every spot, keeping that share of the game's light. */
function grazeHeld(dark, alone, under, spots, kept) {
  const brightest = ({ r, g, b }) => Math.max(r, g, b);
  return Object.keys(spots).every((name) => Math.abs(redOverGreen(under[name], dark[name]) - redOverGreen())
    <= GRAZE_HUE && brightest(under[name]) >= kept * brightest(alone[name]));
}

/** What the wall under the grazing strip read at each spot: its color and its red over green. */
function grazeSeen(dark, under, spots) {
  return Object.keys(spots).map((name) => `${["r", "g", "b"].map((channel) => Math.round(under[name][channel]))
    .join(" ")} (${redOverGreen(under[name], dark[name]).toFixed(2)})`).join(", ");
}

function checkStandInGraze(node, start) {
  const center = buildRoom(node, start);
  const [x, y, z] = center.map(Math.floor);
  const [face, high] = [z + ROOM_HALF + 1, y + GRAZE_CEILING];
  const wall = `${x - ROOM_HALF} ${y} ${face} ${x + ROOM_HALF} ${high - 1} ${face}`;
  const ceiling = `${x - ROOM_HALF} ${high} ${face - 3} ${x + ROOM_HALF} ${high} ${face - 1}`;
  const cells = `${x - ROOM_HALF} ${high - 1} ${face - 1} ${x + ROOM_HALF} ${high - 1} ${face - 1}`;
  const line = [high - GRAZE_OFF, face - GRAZE_OFF];
  const strip = (step, intensity) => `luminel:light ${step} strip ${pos([x - ROOM_HALF, ...line])} `
    + `${pos([x + ROOM_HALF + 1, ...line])} color=${GRAZE_COLOR} reach=${GRAZE_LEVEL} intensity=${intensity} `
    + "facing=0,-1,-1 standin=on";
  const spots = Object.fromEntries(GRAZE_UNDER.map((under, at) =>
    [`h${at}`, [center[0], line[0] - under, face - SURFACE]]));
  try {
    fillBlocks(node, wall, "white_concrete");
    fillBlocks(node, ceiling, "oak_planks");
    must(node, `camera at ${pos([center[0], y + GRAZE_CEILING / 2, face - ROOM_HALF - 2])} `
      + `look ${pos([center[0], y + GRAZE_CEILING / 2, face])}`);
    const dark = readPoints(node, "", spots, SPOT / 2);
    fillBlocks(node, cells, `light[level=${GRAZE_LEVEL}]`);
    const alone = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots, SPOT / 2);
    const dim = readPoints(node, `${strip("add", GRAZE_DIM)}; wait ${STAND_IN_SETTLE}; wait ${STAND_IN_SETTLE}`,
      spots, SPOT / 2);
    photograph(node, "stand-in-graze");
    const full = readPoints(node, `${strip("move", 1)}; wait ${STAND_IN_SETTLE}`, spots, SPOT / 2);
    expect(grazeHeld(dark, alone, dim, spots, 0) && grazeHeld(dark, alone, full, spots, GRAZE_KEPT),
      "the wall a strip standing in for its blocks grazes reads the strip's hue, dim or not, as bright as the game's "
        + "light at full",
      `red over green ${redOverGreen().toFixed(2)} in its color; under its line by ${GRAZE_UNDER.join(", ")} blocks, `
        + `by the game's light alone ${grazeSeen(dark, alone, spots)}; dimmed to ${GRAZE_DIM}, `
        + `${grazeSeen(dark, dim, spots)}; at full, ${grazeSeen(dark, full, spots)}`);
  } finally {
    send(node, "?luminel:light remove strip");
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${ceiling} minecraft:air`);
    send(node, `?server fill ${wall} minecraft:gray_concrete`);
  }
}

/** A color as luminel:light takes it, each channel times a share. */
function scaled(color, share) {
  return [0, 2, 4].map((at) => Math.round(parseInt(color.slice(at, at + 2), 16) * share).toString(16)
    .padStart(2, "0")).join("");
}

function checkStandInDim(node, start) {
  const center = layPad(node, start);
  const { cells, ends } = standInStrip(center);
  const spots = Object.fromEntries(DIM_SOUTH.map((south) => [`south${south}`, onPad(center, 0, south)]));
  const strip = (color, intensity) => `luminel:light move strip ${ends} color=${color} intensity=${intensity}; `
    + `wait ${STAND_IN_SETTLE}`;
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  try {
    const dark = read(node, "", spots);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const full = read(node, `luminel:light add strip ${ends} color=${STAND_IN_COLOR} reach=${STRIP_BLOCK_LIGHT} `
      + `facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    const byColor = read(node, strip(scaled(STAND_IN_COLOR, DIM_SHARE), 1), spots);
    const byIntensity = read(node, strip(STAND_IN_COLOR, DIM_SHARE), spots);
    photograph(node, "stand-in-dim");
    const lifts = Object.keys(spots).map((name) => {
      const channel = ["r", "g", "b"].reduce((most, one) =>
        full[name][one] - dark[name][one] > full[name][most] - dark[name][most] ? one : most);
      const lift = (seen) => seen[name][channel] - dark[name][channel];
      return { name, atFull: lift(full), shares: [byColor, byIntensity].map((seen) => lift(seen) / lift(full)) };
    });
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1 && lifts.every(({ atFull }) => atFull >= LIT),
      "at full strength the strip stands in for its blocks and lifts the pad beside it",
      `${placed.stands_in_for} blocks; ` + lifts.map(({ name, atFull }) => `${name} +${Math.round(atFull)}`)
        .join(", "));
    expect(lifts.every(({ shares }) => shares.every((share) => Math.abs(share - DIM_SHARE) <= DIM_WITHIN)),
      `dimmed to ${DIM_SHARE} by color or by intensity, a strip standing in lifts the pad beside it by as much less`,
      Object.keys(spots).map((name) => `${name}: ${shown(dark[name])} without its blocks, ${shown(full[name])} at `
        + `full, ${shown(byColor[name])} by color, ${shown(byIntensity[name])} by intensity`).join("; ")
        + "; lifted by " + lifts.map(({ name, shares }) => `${name} ${shares.map((share) => share.toFixed(2))
        .join(" and ")}`).join(", ") + " of full");
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

function checkStandInShare(node, start) {
  const center = layPad(node, start);
  const { cells, ends } = standInStrip(center);
  const spots = Object.fromEntries(DIM_SOUTH.map((south) => [`south${south}`, onPad(center, 0, south)]));
  const parts = Array.from({ length: SHARE_LIGHTS }, (_, at) => `part${at}`);
  const each = (op, options) => parts.map((name) => `luminel:light ${op} ${name} ${ends} ${options}; `).join("")
    + `wait ${STAND_IN_SETTLE}`;
  const brightest = (seen) => Math.max(...Object.keys(spots).map((name) => Math.max(seen[name].r, seen[name].g,
    seen[name].b)));
  try {
    const dark = readSteady(node, "", spots);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const whole = readSteady(node, `luminel:light add strip ${ends} color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const parted = readSteady(node, `luminel:light remove strip; ` + each("add", `color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on share=${1 / SHARE_LIGHTS}`), spots);
    const standing = must(node, "luminel:lights").rows.filter((row) => parts.includes(row.name))
      .map((row) => row.stands_in_for);
    photograph(node, "stand-in-share");
    const divided = readSteady(node, each("move", `share=1 intensity=${1 / SHARE_LIGHTS}`), spots);
    const added = readSteady(node, each("move", "intensity=1"), spots);
    const readings = Object.keys(spots).map((name) => `${name}: ${shownRgb(dark[name])} dark, `
      + `${shownRgb(whole[name])} whole, ${shownRgb(parted[name])} parted, ${shownRgb(divided[name])} by intensity, `
      + `${shownRgb(added[name])} without shares`).join("; ");
    expect(standing.length === SHARE_LIGHTS && standing.every((count) => count === 2 * STAND_IN_HALF + 1)
      && brightest(whole) >= brightest(dark) + LIT && apart(parted, whole) <= STILL,
      `${SHARE_LIGHTS} lights standing in for a strip's blocks at a share of 1/${SHARE_LIGHTS} each read as one light`
        + " standing in whole", `standing in for ${standing.join(", ")} blocks; ${readings}`);
    expect(brightest(divided) < brightest(whole) - STILL && brightest(added) > brightest(whole) + STILL,
      "the controls: dividing intensity among them instead gives their blocks' light back dimmer, and lights without"
        + " shares add up brighter beside them", readings);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

function checkStandInBox(node, start) {
  const center = layPad(node, start);
  const { cells, first } = standInStrip(center);
  const spots = { beside: onPad(center, STAND_IN_HALF, 1) };
  const ends = `${pos(first)} ${pos([first[0] + 1, first[1], first[2]])}`;
  const box = cells.split(" ").join(",");
  const blueness = (reading) => Math.round(tint(reading.beside, "b"));
  const color = ({ beside }) => shownRgb(beside);
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    const own = readSteady(node, `luminel:light add end ${ends} color=${STAND_IN_COLOR} reach=${BOX_REACH} `
      + `facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const ownBlocks = must(node, "luminel:lights").rows.find((row) => row.name === "end").stands_in_for;
    const boxed = readSteady(node, `luminel:light move end ${ends} box=${box}; wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "stand-in-box");
    const boxBlocks = must(node, "luminel:lights").rows.find((row) => row.name === "end").stands_in_for;
    const readings = `${color(alone)} by the game's light alone, ${color(own)} standing in for its own block, `
      + `${color(boxed)} with the strip as its box; blueness ${blueness(alone)}, ${blueness(own)}, `
      + `${blueness(boxed)}`;
    expect(ownBlocks === 1 && boxBlocks === 2 * STAND_IN_HALF + 1, "a light given the strip as its box stands in"
      + " for every block of it, its own alone without", `${ownBlocks} blocks, then ${boxBlocks}; `
      + `${must(node, "luminel:status").standing_in}`);
    expect(blueness(boxed) >= STAND_IN_BLUE && boxed.beside.r <= own.beside.r - STAND_IN_RED_LESS,
      "past its own reach, the pad beside the strip's far end takes the light's color from its box, not the warm"
        + " game light it keeps without one", readings);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

function checkStandInOwnFace(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const { cells } = standInStrip(center);
  const ends = `${pos([x - STAND_IN_HALF, y + OWN_FACE_OVER, z + 0.5])} `
    + `${pos([x + STAND_IN_HALF + 1, y + OWN_FACE_OVER, z + 0.5])}`;
  const spots = { face: over(center, CARPET_TOP), beside: onPad(center, 0, 1) };
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  const moved = (from, to) => Math.max(...["r", "g", "b"].map((channel) =>
    Math.abs(Math.round(to.face[channel] - from.face[channel]))));
  try {
    const dark = readSteady(node, "", spots);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `server setblock ${x} ${y} ${z} minecraft:white_carpet`);
    const alone = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    const full = readSteady(node, `luminel:light add strip ${ends} color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    const half = readSteady(node, `luminel:light move strip ${ends} intensity=${DIM_SHARE}; wait ${STAND_IN_SETTLE}`,
      spots);
    photograph(node, "stand-in-own-face");
    const channel = ["r", "g", "b"].reduce((most, one) =>
      full.beside[one] - dark.beside[one] > full.beside[most] - dark.beside[most] ? one : most);
    const [atFull, atHalf] = [full, half].map((seen) => seen.beside[channel] - dark.beside[channel]);
    expect(placed.stands_in_for === 2 * STAND_IN_HALF && atFull >= LIT
      && Math.abs(atHalf / atFull - DIM_SHARE) <= DIM_WITHIN,
      `the strip stands in for the light blocks it lies in, and dimmed to ${DIM_SHARE} lifts the pad beside it as much`
        + " less", `${placed.stands_in_for} blocks; the pad beside ${shown(dark.beside)} without them, `
        + `${shown(full.beside)} at full, ${shown(half.beside)} at half: ${(atHalf / atFull).toFixed(2)} of the lift`);
    expect(moved(alone, full) <= STILL && moved(alone, half) <= STILL,
      "the top of a carpet a strip standing in lies inside, as in its own thin model, keeps the game's light at full"
        + " strength and at half", `${shown(alone.face)} by the game's light alone, ${shown(full.face)} at full, `
        + `${shown(half.face)} at half`);
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/** What lies at a run's cell border: its end, or a joint, where two pieces meet if they do. */
function borderOf(run, border) {
  if (border === 0 || border === run.cells.length) {
    return "the run's end";
  }
  const meet = run.pieces.some(([from]) => from === border) ? ", where two pieces meet" : "";
  return `the joint with ${run.cells[border - 1] === run.cells[border] ? "a carpet" : "a light block"}${meet}`;
}

/**
 * A run of the joints check from a block on: its blocks as setblock takes them, its pieces' ends as luminel:light
 * takes them with the light blocks each lies in, the middle the camera hangs over, its x and z off whole coordinates
 * (Blockpilot takes those for a block's center), and its spots by name, each a point and what it is: on its carpets'
 * tops at their middles and either edge, and the pad beside.
 */
function jointRun(index, run, [x, y, z]) {
  const top = (south) => [x + 0.5, y + CARPET_TOP, z + south];
  const own = {};
  [...run.cells].forEach((cell, at) => {
    if (cell === "C") {
      own[`r${index}c${at}n`] = { at: top(at + JOINT_IN), what: `carpet ${at + 1}'s edge at ${borderOf(run, at)}` };
      own[`r${index}c${at}m`] = { at: top(at + 0.5), what: `carpet ${at + 1}'s middle`, middle: true };
      own[`r${index}c${at}s`] = { at: top(at + 1 - JOINT_IN),
        what: `carpet ${at + 1}'s edge at ${borderOf(run, at + 1)}` };
    }
  });
  const length = run.cells.length;
  return {
    name: run.name, own,
    beside: { [`r${index}pad`]: { at: [x + 1.5, y + SURFACE, z + length / 2 + 0.25], what: "the pad beside" } },
    blocks: [...run.cells].map((cell, at) => `${x} ${y} ${z + at} minecraft:${JOINT_BLOCKS[cell]}`),
    lights: run.pieces.map(([from, to]) => ({
      ends: `${pos([x + 0.5, y + OWN_FACE_OVER, z + from])} ${pos([x + 0.5, y + OWN_FACE_OVER, z + to])}`,
      lightBlocks: [...run.cells.slice(from, to)].filter((cell) => cell === "L").length })),
    middle: [x + 0.75, y, z + length / 2 + 0.25],
  };
}

/** The joints check's diagonal piece from a block on, as jointRun gives a run. */
function jointDiagonal(diagonal, [x, y, z]) {
  const spot = ([east, south], high, what, middle = false) => ({ at: [x + east, y + high, z + south], what, middle });
  const cells = diagonal.cells.flatMap((column, east) => [...column].map((cell, south) => ({ cell, east, south })));
  return {
    name: diagonal.name,
    own: { dby: spot(diagonal.own.by, CARPET_TOP, "by the piece", true),
      dcorner: spot(diagonal.own.corner, CARPET_TOP, "the corner whose nearest point lies in the empty block") },
    beside: { dempty: spot(diagonal.beside.empty, SURFACE, "the pad in the empty block it crosses"),
      dpassed: spot(diagonal.beside.passed, CARPET_TOP, "the carpet it passes by") },
    blocks: cells.filter(({ cell }) => cell !== " ")
      .map(({ cell, east, south }) => `${x + east} ${y} ${z + south} minecraft:${JOINT_BLOCKS[cell]}`),
    lights: [{ ends: [diagonal.from, diagonal.to].map(([east, south]) => pos([x + east, y + OWN_FACE_OVER,
      z + south])).join(" "), lightBlocks: cells.filter(({ cell }) => cell === "L").length }],
    middle: [x + 1.05, y, z + 1.5],
  };
}

/** A joints scene's spots read steadily with the camera over it, after steps if any. */
function readJointScene(node, scene, steps) {
  const points = Object.fromEntries(Object.entries({ ...scene.own, ...scene.beside })
    .map(([name, { at }]) => [name, at]));
  return readPointsSteady(node, `${steps ? `${steps}; ` : ""}camera at ${pos(over(scene.middle, JOINT_CAMERA_HIGH))} `
    + `look ${pos(scene.middle)}`, points, JOINT_SPOT);
}

/**
 * Whether a joints scene's own carpets kept the game's light, every spot within STILL of its reading by that light
 * alone, as a face of a light's own block takes nothing from a light standing in; and what was seen.
 */
function jointsKept(scene, alone, standing) {
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  const moves = Object.entries(scene.own).map(([name, { what, middle }]) => ({ what, middle, seen:
    `${shown(alone[name])} to ${shown(standing[name])}`, by: Math.max(...["r", "g", "b"].map((channel) =>
    Math.abs(Math.round(standing[name][channel] - alone[name][channel])))) }));
  const most = (middles) => Math.max(...moves.filter(({ middle }) => Boolean(middle) === middles).map(({ by }) => by));
  return { held: moves.every(({ by }) => by <= STILL), seen: `${scene.name}: the middles moved at most ${most(true)}, `
    + `the rest at most ${most(false)}${moves.filter(({ by }) => by > STILL).map(({ what, seen }) => `; ${what} `
    + seen).join("")}` };
}

function checkStandInJoints(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const scenes = [...JOINT_RUNS.map((run, index) => jointRun(index, run, [x + run.east, y, z - JOINT_NORTH])),
    jointDiagonal(JOINT_DIAGONAL, [x + JOINT_DIAGONAL.east, y, z - JOINT_NORTH])];
  const lights = scenes.flatMap((scene) => scene.lights);
  const blocks = scenes.flatMap((scene) => scene.blocks);
  const readAll = (shots) => scenes.map((scene, at) => {
    const seen = readJointScene(node, scene, at === 0 ? `wait ${STAND_IN_SETTLE}` : "");
    if (shots) {
      photograph(node, `stand-in-joints-${scene.name.replaceAll(" ", "-")}`);
    }
    return seen;
  });
  try {
    must(node, blocks.map((block) => `server setblock ${block}`).join("; "));
    const alone = readAll(false);
    must(node, lights.map((light, at) => `luminel:light add joint${at} ${light.ends} color=${STAND_IN_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on`).join("; "));
    const standing = readAll(true);
    const rows = must(node, "luminel:lights").rows;
    const standsIn = lights.map((light, at) => rows.find((row) => row.name === `joint${at}`)?.stands_in_for);
    expect(lights.every((light, at) => standsIn[at] === light.lightBlocks),
      "each piece stands in for the light blocks it lies in", `${standsIn.join(", ")} blocks, of `
        + lights.map((light) => light.lightBlocks).join(", "));
    const kept = scenes.map((scene, at) => jointsKept(scene, alone[at], standing[at]));
    expect(kept.every(({ held }) => held), "a strip's own thin blocks keep the game's light across every joint, where"
      + " two pieces meet, at a run's ends and wherever a diagonal piece crosses them, as at their middles",
    kept.map(({ seen }) => seen).join("; "));
    const lifts = scenes.flatMap((scene, at) => Object.entries(scene.beside).map(([name, { what }]) =>
      `${scene.name}, ${what} +${change(alone[at], standing[at], name, "b")}`));
    expect(scenes.every((scene, at) => Object.keys(scene.beside).every((name) =>
      change(alone[at], standing[at], name, "b") >= LIT)), "the pad beside each run, the pad in the empty block the"
      + " diagonal piece crosses and a carpet it passes by take the light's blue", lifts.join(", "));
  } finally {
    send(node, "?luminel:light clear");
    send(node, blocks.map((block) => `?server setblock ${block.split(" ").slice(0, 3).join(" ")} minecraft:air`)
      .join("; "));
  }
}

/** A picture's luma at each pixel, row by row. */
function lumas({ width, height, channels: step, bytes }) {
  return Float32Array.from({ length: width * height }, (_, at) => 0.2126 * bytes[at * step]
    + 0.7152 * bytes[at * step + 1] + 0.0722 * bytes[at * step + 2]);
}

/**
 * How far the light made a speck of a pixel, across one way (dx, dy): how much brighter it is than the brighter
 * neighbor, where it is brighter than both and lit more than either, each by more than the two shots' spread there and
 * a step of rounding, and by the game's light alone lies between neighbors that differ, an edge; else 0. shots: the
 * lumas of two lit shots and two of the game's light alone.
 */
function speckAcross([lit1, lit2, alone1, alone2], width, pixel, [dx, dy]) {
  const at = [pixel - dy * width - dx, pixel, pixel + dy * width + dx];
  const lit = at.map((one) => (lit1[one] + lit2[one]) / 2);
  const alone = at.map((one) => (alone1[one] + alone2[one]) / 2);
  const litNoise = Math.max(...at.map((one) => Math.abs(lit1[one] - lit2[one]))) + EDGE_ROUNDING;
  const aloneNoise = Math.max(...at.map((one) => Math.abs(alone1[one] - alone2[one]))) + EDGE_ROUNDING;
  const added = lit.map((value, side) => value - alone[side]);
  const over = lit[1] - Math.max(lit[0], lit[2]);
  const speck = over > litNoise && added[1] > litNoise + aloneNoise
    && added[1] - Math.max(added[0], added[2]) > litNoise + aloneNoise
    && alone[1] - Math.max(alone[0], alone[2]) <= aloneNoise && Math.abs(alone[0] - alone[2]) > aloneNoise;
  return speck ? over : 0;
}

/**
 * The pixels of a view the light made specks of (speckAcross, the most any way across), each its place, its luma lit
 * and alone and how far it stands over its brighter neighbor.
 */
function edgeSpecks(lit, alone) {
  const [{ width, height }] = lit;
  const shots = [...lit, ...alone].map(lumas);
  const specks = [];
  for (let pixel = width + 1; pixel < width * (height - 1) - 1; pixel++) {
    const over = pixel % width > 0 && pixel % width < width - 1
      ? Math.max(...EDGE_ACROSS.map((way) => speckAcross(shots, width, pixel, way))) : 0;
    if (over > 0) {
      specks.push({ x: pixel % width, y: Math.floor(pixel / width), lit: Math.round(shots[0][pixel]),
        alone: Math.round(shots[2][pixel]), over: Math.round(over) });
    }
  }
  return specks;
}

/** A run of the edge check from a block on: its blocks as setblock takes them, its light's ends, the bar's summon. */
function edgeRun(run, [x, y, z]) {
  const north = z - EDGE_LOOK + 1;
  const { block, west, wide, thick, tag } = EDGE_BAR;
  return {
    ...run, middle: x + 0.5, y, south: z + 1, lightBlocks: [...run.cells].filter((cell) => cell !== "C").length,
    blocks: [...run.cells].map((cell, at) => `${x} ${y} ${north + at} minecraft:${EDGE_BLOCKS[cell]}`),
    ends: `${pos([x + 0.5, y + OWN_FACE_OVER, north])} ${pos([x + 0.5, y + OWN_FACE_OVER, north + run.cells.length])}`,
    summon: run.bar ? `server summon minecraft:block_display ${x + west} ${y} ${north} {Tags:["${tag}"],block_state:`
      + `{Name:"minecraft:${block}"},brightness:{block:15,sky:15},transformation:{left_rotation:[0f,0f,0f,1f],`
      + `right_rotation:[0f,0f,0f,1f],translation:[0f,0f,0f],scale:[${wide}f,${thick}f,${run.cells.length}f]}}` : null,
  };
}

/** A shot of the part of the frame the edge check reads, at its own resolution: its picture and its file. */
function edgeCrop(node) {
  const { file } = must(node, `screenshot 1280 hud=off crop=${EDGE_CROP}`);
  return { ...readPicture(file), file };
}

/** The edge check's two shots of the part of the frame it reads from each camera, after steps; kept under a name. */
function edgeShots(node, run, steps, name = "") {
  must(node, `${steps}; wait ${SETTLE}`);
  const views = [];
  for (const [west, up, south] of EDGE_CAMERAS) {
    must(node, `camera at ${pos([run.middle - west, run.y + up, run.south + south])} `
      + `look ${pos([run.middle - west, run.y, run.south])}; wait ${SETTLE}`);
    views.push([0, 1].map(() => edgeCrop(node)));
    if (name && views.length === 1) {
      photograph(node, name);
    }
  }
  return views;
}

/** Keeps a view's crops where the run keeps screenshots and the view holds specks, named for the node and view. */
function keepSpeckled(node, view, lit, alone, specks) {
  if (RUN.shots && specks.length) {
    [...lit, ...alone].forEach(({ file }, at) => copyFileSync(file, join(RUN.shots,
      `${node}-${view}-${at < 2 ? "lit" : "alone"}${at % 2 + 1}.png`)));
  }
}

/** What an edge reading found: how many specks, and the first few by run, camera and place. */
function edgeSeen(runs, specks) {
  const found = runs.flatMap((run, at) => specks[at].flatMap((inView, view) => inView.map((speck) =>
    `${run.name} from camera ${view + 1} at ${speck.x},${speck.y}, luma ${speck.lit} (${speck.alone} alone), `
      + `${speck.over} over its brighter neighbor`)));
  return `${found.length} specks${found.length ? `: ${found.slice(0, EDGE_NAMED).join("; ")}` : ""}`;
}

/** Writes the strip pack into its folder: the strip's block drawn in every state by the strip's model. */
function writeStripPack(folder) {
  const { block, description, model } = EDGE_STRIP;
  writePackMeta(folder, description);
  const blockstates = join(folder, "assets", "minecraft", "blockstates");
  const models = join(folder, "assets", "luminel_test", "models", "block");
  [blockstates, models].forEach((made) => mkdirSync(made, { recursive: true }));
  writeFileSync(join(blockstates, `${block}.json`), JSON.stringify({ variants: { "": { model:
    "luminel_test:block/edge_strip" } } }));
  writeFileSync(join(models, "edge_strip.json"), JSON.stringify(model));
}

function checkStandInEdge(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const runs = EDGE_RUNS.map((run) => edgeRun(run, [x + run.east, y, z]));
  const pack = testPackFolder(node, EDGE_STRIP.pack, EDGE_STRIP.description);
  try {
    writeStripPack(pack);
    loadingResources(node, `luminel:packs on ${EDGE_STRIP.pack}`);
    must(node, runs.flatMap((run) => run.blocks).map((block) => `server setblock ${block}`).join("; "));
    runs.filter((run) => run.summon).forEach((run) => must(node, run.summon));
    const alone = runs.map((run) => edgeShots(node, run, "luminel:detail whole"));
    must(node, runs.map((run, at) => `luminel:light add edge${at} ${run.ends} color=${EDGE_COLOR} `
      + `reach=${EDGE_REACH} facing=0,1,0 standin=on`).join("; "));
    const rows = must(node, "luminel:lights").rows;
    const standsIn = runs.map((run, at) => rows.find((row) => row.name === `edge${at}`)?.stands_in_for);
    expect(runs.every((run, at) => standsIn[at] === run.lightBlocks), "each run's light stands in for its light blocks",
      `${standsIn.join(", ")} blocks, of ${runs.map((run) => run.lightBlocks).join(", ")}`);
    for (const resolution of ["full", "half"]) {
      const lit = runs.map((run) => edgeShots(node, run, detailStep(resolution),
        `stand-in-edge-${run.name}-${resolution}`));
      const specks = runs.map((run, at) => lit[at].map((shots, view) => edgeSpecks(shots, alone[at][view])));
      runs.forEach((run, at) => specks[at].forEach((inView, view) => keepSpeckled(node,
        `stand-in-edge-${run.name}-${resolution}-camera${view + 1}`, lit[at][view], alone[at][view], inView)));
      expect(specks.flat(2).length === 0, "no pixel where a strip's thin blocks meet the pad, seen at a slant, reads"
        + ` brighter than both neighbors across and lit more than either, at ${resolution} resolution`,
      edgeSeen(runs, specks));
    }
  } finally {
    send(node, `?luminel:light clear; ?${detailStep(RUN.detail)}; ?server kill @e[tag=${EDGE_BAR.tag}]`);
    send(node, runs.flatMap((run) => run.blocks).map((block) => `?server setblock `
      + `${block.split(" ").slice(0, 3).join(" ")} minecraft:air`).join("; "));
    send(node, `?luminel:packs off ${EDGE_STRIP.pack}`);
    rmSync(pack, { recursive: true, force: true });
  }
}

/** The spots at every other texel of the block under a point of its top face, by name. */
function texelSpots(at) {
  const [x, y, z] = [Math.floor(at[0]), at[1] + SURFACE, Math.floor(at[2])];
  const along = Array.from({ length: TEXELS / 2 }, (_, texel) => (2 * texel + 1.5) / TEXELS);
  return Object.fromEntries(along.flatMap((east, column) => along.map((south, row) =>
    [`t${column}_${row}`, [x + east, y, z + south]])));
}

/**
 * A texture's contrast in a reading of its texels: their brightnesses' deviation over their mean, that mean, and their
 * mean red.
 */
function contrast(reading, spots) {
  const names = Object.keys(spots);
  const lumas = names.map((name) => reading[name].luma);
  const mean = lumas.reduce((sum, luma) => sum + luma, 0) / lumas.length;
  const deviation = Math.sqrt(lumas.reduce((sum, luma) => sum + (luma - mean) ** 2, 0) / lumas.length);
  const red = names.reduce((sum, name) => sum + reading[name].r, 0) / names.length;
  return { mean, contrast: deviation / mean, red };
}

/** The dim room at one game light level: the blackstone's texels and the white floor alone and under the strip. */
function dimRoomAt(node, level, strip, spots) {
  fillBlocks(node, strip.cells, `light[level=${level}]`);
  const alone = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots.texels, TEXEL_SPOT);
  const whiteAlone = readPoints(node, "", spots.white, SPOT).white;
  must(node, `luminel:light add strip ${strip.ends} color=ff0000 reach=${DIM_ROOM_REACH} facing=0,-1,0 standin=on`);
  const under = readPoints(node, `wait ${STAND_IN_SETTLE}`, spots.texels, TEXEL_SPOT);
  const whiteUnder = readPoints(node, "", spots.white, SPOT).white;
  must(node, "luminel:light remove strip");
  return { level, alone: contrast(alone, spots.texels), under: contrast(under, spots.texels), whiteAlone, whiteUnder };
}

/**
 * Whether the blackstone kept its texture at every level, lit by the strip in its own red (in brightness a red light
 * standing in for warm game light may read darker), and read no brighter under the strip at a lower level.
 */
function dimRoomHeld(rows, best) {
  const kept = rows.every(({ alone, under }) => under.contrast >= TEXTURE_KEPT[0] * best
    && under.contrast <= TEXTURE_KEPT[1] * best && under.red > alone.red);
  const falling = rows.every((row, at) => at === 0 || rows[at - 1].under.mean <= row.under.mean + DIM_ROOM_RISE);
  return kept && falling;
}

function checkDimRoom(node, start) {
  const center = buildRoom(node, start);
  const [x, y, z] = center.map(Math.floor);
  const high = y + DIM_ROOM_STRIP_HIGH;
  const strip = {
    cells: `${x - DIM_ROOM_STRIP_HALF} ${high} ${z} ${x + DIM_ROOM_STRIP_HALF} ${high} ${z}`,
    ends: `${pos([x - DIM_ROOM_STRIP_HALF, high + 0.5, z + 0.5])} `
      + `${pos([x + DIM_ROOM_STRIP_HALF + 1, high + 0.5, z + 0.5])}`,
  };
  const spots = { texels: texelSpots(center),
    white: { white: over(onPad(center, 0, DIM_ROOM_WHITE_SOUTH), SURFACE) } };
  try {
    layPatch(node, center, 1, "blackstone");
    must(node, `camera at ${pos(over(center, ROOM_CAMERA_HEIGHT))} look ${pos(center)}`);
    let best;
    for (const [brightness, gamma] of Object.entries(DIM_ROOM_BRIGHTNESS)) {
      must(node, `option gamma ${gamma}`);
      const rows = DIM_ROOM_LEVELS.map((level) => dimRoomAt(node, level, strip, spots));
      best ??= rows.at(-1).alone.contrast;
      expect(dimRoomHeld(rows, best), `at ${brightness} brightness, blackstone in a dim room keeps its texture under `
        + "a strip over it, and reads no brighter the dimmer the game's light",
        rows.map(({ level, alone, under }) => `level ${level}: contrast ${alone.contrast.toFixed(2)} alone, `
          + `${under.contrast.toFixed(2)} under the strip, brightness ${alone.mean.toFixed(1)}, `
          + `${under.mean.toFixed(1)}, red ${alone.red.toFixed(1)}, ${under.red.toFixed(1)}`).join("; "));
      if (brightness === DIM_ROOM_WHITE_AT.brightness) {
        const { whiteAlone, whiteUnder } = rows.find(({ level }) => level === DIM_ROOM_WHITE_AT.level);
        const redder = Math.round(tint(whiteUnder, "r") - tint(whiteAlone, "r"));
        expect(redder >= LIT && whiteUnder.g <= whiteAlone.g + STILL,
          "the white floor beside it reddens, with no more green than the game's light alone showed",
          `redness +${redder}, green ${Math.round(whiteAlone.g)} by the game's light alone, `
          + `${Math.round(whiteUnder.g)} under the strip`);
      }
    }
    must(node, `luminel:light add strip ${strip.ends} color=ff0000 reach=${DIM_ROOM_REACH} facing=0,-1,0 standin=on; `
      + `wait ${STAND_IN_SETTLE}`);
    photograph(node, "dim-room");
  } finally {
    send(node, "?option reset");
    send(node, `?server fill ${strip.cells} minecraft:air`);
    send(node, `?server fill ${x - 1} ${y - 1} ${z - 1} ${x + 1} ${y - 1} ${z + 1} minecraft:white_concrete`);
  }
}

/**
 * A texture's contrast along a strip lying east and west by it: the contrast of each row of spots at one distance
 * south, which the strip's light reaches alike, averaged over the rows, so the light falling off away from the strip
 * counts for none of it; and the spots' mean color.
 */
function contrastAlong(reading, spots) {
  const names = Object.keys(spots);
  const rows = [...Map.groupBy(names, (name) => spots[name][2]).values()]
    .map((row) => contrast(reading, Object.fromEntries(row.map((name) => [name, spots[name]]))).contrast);
  const meanContrast = rows.reduce((sum, row) => sum + row, 0) / rows.length;
  return { contrast: meanContrast, ...meanOf(names.map((name) => reading[name])) };
}

/**
 * Reads the stone by a strip on the pad, `lay` laying the stone in the pad's middle, by its blocks' light alone and
 * under the strip, and has `judge` say what must hold of the two and the share of contrast kept.
 */
function readStoneByStrip(node, start, { name, lay, about, judge }) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const cells = `${x - 1} ${y} ${z - 1} ${x + 1} ${y} ${z - 1}`;
  const ends = [x - 1, x + 2].map((east) => pos([east, y + STONE_OFF, z - STONE_OFF])).join(" ");
  const spots = texelSpots(center);
  try {
    lay(center);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `camera at ${pos(over(center, STONE_CAMERA_HIGH))} look ${pos(center)}`);
    const alone = contrastAlong(readPoints(node, `wait ${STAND_IN_SETTLE}`, spots, TEXEL_SPOT), spots);
    must(node, `luminel:light add strip ${ends} color=ff0000 reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on`);
    const under = contrastAlong(readPoints(node, `wait ${STAND_IN_SETTLE}`, spots, TEXEL_SPOT), spots);
    photograph(node, name);
    const kept = under.contrast / alone.contrast;
    expect(judge(alone, under, kept), about,
      `contrast along the strip ${alone.contrast.toFixed(3)} by its blocks' light alone, ${under.contrast.toFixed(3)} `
      + `under it (${kept.toFixed(2)} kept), red ${alone.r.toFixed(1)}, ${under.r.toFixed(1)}, green `
      + `${alone.g.toFixed(1)}, ${under.g.toFixed(1)}`);
  } finally {
    send(node, "?luminel:light remove strip");
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${x - 1} ${y - 1} ${z - 1} ${x + 1} ${y - 1} ${z + 1} minecraft:white_concrete`);
  }
}

function checkStoneByStrip(node, start) {
  readStoneByStrip(node, start, { name: "stone-by-strip", lay: (center) => layPatch(node, center, 1, "stone"),
    about: "stone right by a strip standing in keeps its texture, lit in the strip's red",
    judge: (alone, under, kept) => kept >= TEXTURE_KEPT[0] && kept <= TEXTURE_KEPT[1]
      && under.r >= STONE_REDDER * alone.r && under.g <= STONE_GREEN_KEPT * alone.g });
}

/** The same stone as block displays in holes in the pad, whose cells hold no block and so no block's color. */
function checkEntityByStrip(node, start) {
  const lay = (center) => {
    layPatch(node, center, 1, "air");
    const [x, y, z] = center.map(Math.floor);
    for (let at = 0; at < 9; at++) {
      const place = [x - 1 + at % 3, y - 1, z - 1 + Math.floor(at / 3)].join(" ");
      must(node, `server summon block_display ${place} {block_state:${displayState(node, "stone")},`
        + `brightness:{sky:0,block:${STRIP_BLOCK_LIGHT}},Tags:["${DISPLAY_TAG}"]}`);
    }
  };
  try {
    readStoneByStrip(node, start, { name: "entity-by-strip", lay,
      about: "an entity right by a strip keeps its texture, lit in the strip's red",
      judge: (alone, under, kept) => kept >= TEXTURE_KEPT[0] && kept <= TEXTURE_KEPT[1]
        && under.r >= DISPLAY_REDDER * alone.r && under.g <= STONE_GREEN_KEPT * alone.g });
  } finally {
    send(node, `?server kill @e[tag=${DISPLAY_TAG}]`);
  }
}

function checkOwnGlow(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const spots = Object.fromEntries(OWN_GLOW_BLOCKS.flatMap(([block, east, up]) => [
    [`${block}_top`, over(onPad(center, east), up + 1 + SURFACE)],
    [`${block}_beside`, over(onPad(center, east + Math.sign(east) * (0.5 + OWN_GLOW_BESIDE)), SURFACE)],
  ]));
  const lights = OWN_GLOW_BLOCKS.map(([block, east, up]) => `luminel:light add ${block} `
    + `${pos(onPad(over(center, up + 0.5), east))} color=${STAND_IN_COLOR} reach=${OWN_GLOW_REACH} standin=on`);
  const moved = (before, after, name) => Math.max(...["r", "g", "b"].map((channel) =>
    Math.abs(Math.round(after[name][channel] - before[name][channel]))));
  try {
    OWN_GLOW_BLOCKS.forEach(([block, east, up]) => must(node,
      `server setblock ${x + east} ${y + up} ${z} minecraft:${block}`));
    const alone = readPointsSteady(node, `wait ${STAND_IN_SETTLE}`, spots, SPOT);
    const standing = readPointsSteady(node, `${lights.join("; ")}; wait ${STAND_IN_SETTLE}`, spots, SPOT);
    photograph(node, "own-glow");
    for (const [block] of OWN_GLOW_BLOCKS) {
      const [top, beside] = [`${block}_top`, `${block}_beside`];
      expect(moved(alone, standing, top) <= STILL && change(alone, standing, beside, "b") >= BESIDE_BLUER,
        `a ${block.replace("_", " ")} standing in keeps its own top as the game lights it, the pad beside it blue`,
        `its top moved ${moved(alone, standing, top)} in a channel from the game's light alone, the pad beside it `
        + `blueness +${change(alone, standing, beside, "b")}`);
    }
  } finally {
    OWN_GLOW_BLOCKS.forEach(([, east, up]) => send(node, `?server setblock ${x + east} ${y + up} ${z} minecraft:air`));
  }
}

/**
 * The red of the icing and of the pad beside the cake, a tick apart, over a light placed afresh and then removed, each
 * for FIRST_SAMPLES ticks.
 */
function redsPlacedAfresh(node, light, points) {
  const regions = Object.entries(points).map(([name, at]) => `${name}=@${pos(at)}`).join(" ");
  const sample = `sample pixels ${regions} r=${CAKE_SPOT} every 1t x${FIRST_SAMPLES}`;
  const replies = send(node, `${light}; ${sample}; luminel:light remove cake; ${sample}`);
  const failed = replies.find((reply) => reply.ok === false);
  if (failed) {
    throw new Error(`sampling the cake: ${failed.err} ${failed.arg ?? ""}`);
  }
  const rows = [...replies[1].rows, ...replies[3].rows];
  return Object.fromEntries(Object.keys(points).map((name) => [name, rows.map((row) => Math.round(row[name].r))]));
}

function checkStandInFirst(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const icing = [x + 0.5 - CAKE_READ_OFF, y + CAKE_HIGH + SURFACE, z + 0.5 - CAKE_READ_OFF];
  const points = { icing, beside: over(onPad(center, 1.5), SURFACE) };
  const light = `luminel:light add cake ${pos([x + 0.5, y + CAKE_HIGH + CAKE_LIGHT_OVER, z + 0.5])} color=ff0000 `
    + `reach=${CAKE_REACH} standin=on`;
  try {
    must(node, `server setblock ${x} ${y} ${z} minecraft:${CAKE}`);
    const alone = readPointsSteady(node, `wait ${STAND_IN_SETTLE}`, points, CAKE_SPOT);
    const rounds = Array.from({ length: FIRST_ROUNDS }, () => redsPlacedAfresh(node, light, points));
    const steady = readPointsSteady(node, `${light}; wait ${STAND_IN_SETTLE}`, points, CAKE_SPOT);
    photograph(node, "stand-in-first");
    const told = (name) => rounds.map((round) => round[name].join(" ")).join("; ");
    const most = Math.max(...rounds.flatMap((round) => round.icing));
    const [red, redder] = [Math.round(steady.icing.r), change(alone, steady, "beside", "r")];
    expect(most <= red + STILL && Math.abs(red - alone.icing.r) <= STILL && redder >= LIT,
      "a light standing in, placed afresh in a glowing block, never lights that block's own faces",
      `the icing's red ${Math.round(alone.icing.r)} by the game's light alone, ${red} with the light settled, the pad `
      + `beside it redness +${redder}; a tick apart, placed and removed every ${FIRST_SAMPLES} ticks, `
      + told("icing"));
    const [dark, lit] = [alone.beside.r, steady.beside.r];
    const beside = rounds.flatMap((round) => round.beside);
    expect(beside.every((seen) => seen >= dark - STILL && seen <= lit + STILL),
      "as it fades in and out, the pad beside its block never reads past what it reads without it and settled",
      `red ${Math.round(dark)} without it, ${Math.round(lit)} settled, a tick apart ${told("beside")}`);
  } finally {
    send(node, "?luminel:light remove cake");
    send(node, `?server setblock ${x} ${y} ${z} minecraft:air`);
  }
}

function checkStandInItem(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const face = x + WALL_EAST;
  const cells = `${face - 1} ${y} ${z - STAND_IN_HALF} ${face - 1} ${y} ${z + STAND_IN_HALF}`;
  const run = (step, color) => `luminel:light ${step} run ${pos([face - 0.5, y + STAND_IN_OVER, z - STAND_IN_HALF])} `
    + `${pos([face - 0.5, y + STAND_IN_OVER, z + STAND_IN_HALF + 1])} color=${color} reach=${STRIP_BLOCK_LIGHT} `
    + "facing=0,1,0 standin=on";
  const middle = [face, y + 1.5, z + 0.5];
  const from = ([west, up, south]) => [middle[0] - west, middle[1] + up, middle[2] + south];
  const points = { item: from(FRAME_BLADE), wall: from(FRAME_WALL) };
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  try {
    faceTheWall(node, center);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `server summon minecraft:item_frame ${face - 1} ${y + 1} ${z} {Facing:4b,Fixed:1b,`
      + `Item:${itemStack(node, FRAME_ITEM)}}`);
    must(node, `camera at ${pos([face - FRAME_CAMERA_OFF, middle[1], middle[2]])} look ${pos(middle)}`);
    const unlit = readPoints(node, `wait ${STAND_IN_SETTLE}`, points, FRAME_SPOT);
    const white = readPoints(node, `${run("add", FRAME_WHITE)}; wait ${STAND_IN_SETTLE}`, points, FRAME_SPOT);
    const red = readPoints(node, `${run("move", FRAME_RED)}; wait ${STAND_IN_SETTLE}`, points, FRAME_SPOT);
    photograph(node, "stand-in-item");
    const noDarker = ["r", "g", "b"].every((channel) => white.item[channel] >= unlit.item[channel] - STILL);
    const [itemBluer, wallBluer] = ["item", "wall"].map((name) => change(unlit, white, name, "b"));
    expect(noDarker && itemBluer >= FRAME_TINT_SHARE * wallBluer,
      "a white light standing in for its blocks' warm game light leaves an item in a frame no darker, and bluer as the"
        + " wall beside it",
      `the item ${shown(unlit.item)} by the game's light alone, ${shown(white.item)} under the white, `
        + `blueness +${itemBluer} against the wall's +${wallBluer}`);
    const [itemGreen, wallGreen] = ["item", "wall"].map((name) => red[name].g / Math.max(unlit[name].g, 1));
    expect(Math.abs(itemGreen - wallGreen) <= FRAME_GREEN_KEPT,
      "under a red light standing in, the item keeps the share of its green the wall beside it keeps",
      `the item ${shown(red.item)} under the red, keeping ${itemGreen.toFixed(2)} of its green; the wall `
        + `${shown(unlit.wall)} by the game's light alone, ${shown(red.wall)} under the red, keeping `
        + `${wallGreen.toFixed(2)}`);
  } finally {
    send(node, "?server kill @e[type=minecraft:item_frame]");
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

function checkStandInGlowText(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const { cells, ends } = standInStrip(center);
  const sign = `${x} ${y} ${z + SIGN_SOUTH}`;
  const text = [x + 0.5, y + SIGN_TEXT_HIGH, z + SIGN_SOUTH + 0.5];
  const points = { text, wood: [text[0] + SIGN_WOOD_EAST, text[1], text[2]] };
  const lines = Array(4).fill(`"${SIGN_LINE}"`).join(",");
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  const moved = (from, to) => Math.max(...["r", "g", "b"].map((channel) =>
    Math.abs(Math.round(to.text[channel] - from.text[channel]))));
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `server setblock ${sign} minecraft:oak_sign[rotation=8]{front_text:{has_glowing_text:1b,`
      + `color:"white",messages:[${lines}]}}`);
    must(node, `camera at ${pos([text[0], text[1], text[2] - SIGN_CAMERA_OFF])} look ${pos(text)}`);
    const alone = readPoints(node, `wait ${STAND_IN_SETTLE}`, points, SIGN_SPOT);
    const full = readPoints(node, `luminel:light add strip ${ends} color=${SIGN_RED} reach=${STRIP_BLOCK_LIGHT} `
      + `facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, points, SIGN_SPOT);
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    const half = readPoints(node, `luminel:light move strip ${ends} color=${SIGN_RED_HALF}; wait ${STAND_IN_SETTLE}`,
      points, SIGN_SPOT);
    photograph(node, "stand-in-glow-text");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1 && alone.wood.g - full.wood.g >= SIGN_GREEN_LESS,
      "a red strip standing in takes its blocks' warm light off the wood of a sign beside it",
      `${placed.stands_in_for} blocks; the wood ${shown(alone.wood)} by the game's light alone, `
        + `${shown(full.wood)} at full`);
    expect(moved(alone, full) <= STILL && moved(alone, half) <= STILL,
      "the sign's glowing text, drawn full-bright, keeps its own light beside the strip at full strength and at half",
      `${shown(alone.text)} by the game's light alone, ${shown(full.text)} at full, ${shown(half.text)} at half`);
  } finally {
    send(node, `?server setblock ${sign} minecraft:air`);
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/**
 * The still scene round the pad's center (STILL_LEVEL): summons and fills it, and gives the strip's ends and each spot
 * of the first row by name with its twin of the second, mirrored about the pad's middle.
 */
function stillScene(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const mirror = (east) => -east;
  const row = z + STILL_ROW;
  const inset = (1 - STILL_SQUARE) / 2;
  const spots = {};
  const twin = (name, [east, high, south]) => {
    spots[name] = [x + east, y + high, row + south];
    spots[`${name}Twin`] = [x + 1 - east, y + high, row + south];
  };
  for (const cells of [STILL_CELLS, STILL_CELLS.map(mirror).reverse()]) {
    fillBlocks(node, `${x + cells[0]} ${y} ${row} ${x + cells[1]} ${y} ${row}`, `light[level=${STILL_LEVEL}]`);
  }
  STILL_SQUARES.forEach((block, column) => {
    const east = STILL_CELLS[0] + column;
    for (const south of STILL_SOUTH) {
      for (const at of [east, mirror(east)]) {
        const corner = [x + at, y, row + south].map((coordinate) => coordinate.toFixed(3)).join(" ");
        must(node, `server summon block_display ${corner} {block_state:${displayState(node, block)},`
          + "brightness:{block:15,sky:15},transformation:{left_rotation:[0f,0f,0f,1f],"
          + `right_rotation:[0f,0f,0f,1f],translation:[${inset}f,0f,${inset}f],`
          + `scale:[${STILL_SQUARE}f,${STILL_SQUARE_HIGH}f,${STILL_SQUARE}f]}}`);
      }
      twin(`${block.split("_").map((word, at) => at ? word[0].toUpperCase() + word.slice(1) : word).join("")}${south}`,
        [east + 0.5, STILL_SQUARE_HIGH + SURFACE, south + 0.5]);
    }
  });
  const lines = Array(4).fill(`"${SIGN_LINE}"`).join(",");
  for (const east of [STILL_SIGN[0], mirror(STILL_SIGN[0])]) {
    must(node, `server setblock ${x + east} ${y} ${row + STILL_SIGN[1]} minecraft:oak_sign[rotation=0]`
      + `{front_text:{has_glowing_text:1b,color:"orange",messages:[${lines}]}}`);
  }
  twin("text", [STILL_SIGN[0] + 0.5, SIGN_TEXT_HIGH, STILL_SIGN[1] + 0.5]);
  twin("pad", [STILL_PAD[0], SURFACE, STILL_PAD[1]]);
  return {
    ends: `${pos([x + STILL_CELLS[0], y + STAND_IN_OVER, row + 0.5])} `
      + `${pos([x + STILL_CELLS[1] + 1, y + STAND_IN_OVER, row + 0.5])}`,
    spots, camera: [x + 0.5, y + STILL_CAMERA[1], z + STILL_CAMERA[0]], look: [x + 0.5, y, row + 2],
    clear: [`${x + STILL_CELLS[0]} ${y} ${row} ${x + mirror(STILL_CELLS[0])} ${y} ${row + STILL_SIGN[1]}`],
  };
}

/** Runs steps placing a light, then waits until no light's volume is at work and the scene has settled. */
function stillSettled(node, steps) {
  must(node, `${steps}; wait ${STAND_IN_SETTLE}`);
  for (let look = 0; look < STILL_LOOKS && volumesAtWork(must(node, "luminel:status").pass) > 0; look++) {
    must(node, `wait ${STILL_LOOK}`);
  }
  must(node, `wait ${STILL_SETTLE}`);
}

/** Readings by read until the lit pad without the light shows the game's flicker, at most STILL_READS of them. */
function whileFlickering(read) {
  let rows = read();
  for (let tries = 1; tries < STILL_READS && spreadOf(rows, "padTwin") < STILL_FLICKER_SHOWN; tries++) {
    rows = read();
  }
  return rows;
}

/** The most a spot's reading moves between frames, in its most moving channel, 0-255. */
const spreadOf = (rows, name) => Math.max(...["r", "g", "b"].map((channel) =>
  Math.round(Math.max(...rows.map((row) => row[name][channel])) - Math.min(...rows.map((row) => row[name][channel])))));

function checkStandInStill(node, start) {
  const center = layPad(node, start);
  const scene = stillScene(node, center);
  const strip = `luminel:light add still ${scene.ends} color=${SIGN_RED} reach=${STILL_REACH} facing=0,1,0 standin=on`;
  const regions = Object.entries(scene.spots).map(([name, at]) => `${name}=@${pos(at)}`).join(" ");
  const pixels = `pixels ${regions} r=${STILL_SPOT}`;
  const names = Object.keys(scene.spots).filter((name) => !name.endsWith("Twin"));
  const squares = names.filter((name) => name !== "pad" && name !== "text");
  const judged = (rows, way) => {
    const flicker = (name) => Math.max(spreadOf(rows, `${name}Twin`), spreadOf(rows, "padTwin"));
    const drifting = names.filter((name) => spreadOf(rows, name) > flicker(name) + STILL_ROUNDING);
    const shown = (name) => `${name} ${spreadOf(rows, name)} (${spreadOf(rows, `${name}Twin`)})`;
    expect(drifting.length === 0, `a still scene beside a light standing in ${way} moves from frame to frame no more`
      + " than the game's flicker moves it without the light, its twin or the lit pad there",
    `the most each spot moved over ${rows.length} frames a tick apart, its twin's in brackets, the lit pad's without `
      + `the light ${spreadOf(rows, "padTwin")}: ${(drifting.length ? drifting : names).map(shown).join(", ")}`);
  };
  try {
    must(node, `camera at ${pos(scene.camera)} look ${pos(scene.look)}`);
    const unlit = must(node, `wait ${STAND_IN_SETTLE}; ${pixels}`);
    stillSettled(node, strip);
    const placed = whileFlickering(() => must(node, `sample ${pixels} every 1t x${STILL_TICKS}`).rows);
    photograph(node, "stand-in-still");
    const lit = placed.at(-1);
    const twinsStill = squares.every((name) => spreadOf(placed, `${name}Twin`) === 0);
    expect(change({ pad: unlit.pad }, { pad: lit.pad }, "pad", "r") >= LIT && twinsStill,
      "the red strip standing in reddens the pad beside its row, and the full-bright squares of the other row hold"
        + " still", `the pad's redness +${change({ pad: unlit.pad }, { pad: lit.pad }, "pad", "r")}, the other row's`
        + ` squares ${twinsStill ? "still" : "moving"}`);
    judged(placed, "placed once");
    must(node, "luminel:light clear; luminel:groups place");
    stillSettled(node, `${strip} group=a`);
    const ticks = Array(STILL_TICKS).fill(`${strip} group=a; wait 1t; ${pixels}`).join("; ");
    const again = whileFlickering(() => mustAll(node, ticks).filter((reply) => reply[names[0]]));
    judged(again, "and set again unchanged each tick by its group");
  } finally {
    send(node, "?luminel:light clear; ?luminel:groups key; ?server kill @e[type=minecraft:block_display]");
    scene.clear.forEach((corners) => send(node, `?server fill ${corners} minecraft:air`));
  }
}

/** How far a reading leads by red over the mean of its green and blue, 0-255: below 0 where cyan leads. */
const redLead = (reading) => Math.round(reading.r - (reading.g + reading.b) / 2);

/** A run of strip lying on the pad from x along x, SOURCE_RUN long, at z: its cells and its ends. */
function sourceRun([x, y, z]) {
  return {
    cells: `${x} ${y} ${z} ${x + SOURCE_RUN - 1} ${y} ${z}`,
    ends: `${pos([x, y + STAND_IN_OVER, z + 0.5])} ${pos([x + SOURCE_RUN, y + STAND_IN_OVER, z + 0.5])}`,
  };
}

/** Lays two runs standing in, red and cyan, facing as given, and reads the points once settled. */
function readRuns(node, red, cyan, facings, points) {
  [red, cyan].forEach((run) => fillBlocks(node, run.cells, `light[level=${STRIP_BLOCK_LIGHT}]`));
  const lights = [[red, SOURCE_RED, facings[0]], [cyan, SOURCE_CYAN, facings[1]]].map(([run, color, facing], at) =>
    `luminel:light add source${at} ${run.ends} reach=${STRIP_BLOCK_LIGHT} facing=${facing} standin=on `
      + `color=${color}`);
  return readPoints(node, `${lights.join("; ")}; wait ${STAND_IN_SETTLE}`, points, SPOT);
}

function checkStandInProvenance(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const wallZ = z - SOURCE_WALL_NORTH;
  const wall = `${x - SOURCE_WALL_HALF} ${y} ${wallZ} ${x + SOURCE_WALL_HALF} ${y + SOURCE_WALL_HIGH - 1} ${wallZ}`;
  const back = (east) => [x + 0.5 + east, y + SOURCE_HIGH, wallZ - SURFACE];
  const runs = [];
  try {
    fillBlocks(node, wall, "stone");
    must(node, `camera at ${pos([x + 0.5, y + SOURCE_HIGH + 0.5, wallZ - SOURCE_CAMERA_NORTH])} `
      + `look ${pos([x + 0.5, y + SOURCE_HIGH, wallZ])}; wait 5t`);
    // Both runs south of the wall, red at its west end and cyan at its east: its back, turned from both, is lit only
    // by their blocks' game light round its ends.
    runs.push(sourceRun([x - SOURCE_WALL_HALF, y, z]), sourceRun([x + SOURCE_WALL_HALF - SOURCE_RUN + 1, y, z]));
    const ends = readRuns(node, runs[0], runs[1], ["0,1,0", "0,1,0"],
      { west: back(-SOURCE_READ_OFF), east: back(SOURCE_READ_OFF) });
    photograph(node, "stand-in-provenance");
    send(node, "?luminel:light clear");
    runs.splice(0).forEach((run) => send(node, `?server fill ${run.cells} minecraft:air`));
    // Red just south of the wall, cyan a little farther north of it, turned away: the wall's north face is cyan's room.
    runs.push(sourceRun([x - 1, y, wallZ + 1]), sourceRun([x - 1, y, wallZ - SOURCE_WALL_NORTH - 1]));
    const shared = readRuns(node, runs[0], runs[1], ["0,1,0", "0,0,-1"], { face: back(0) });
    expect(redLead(ends.west) >= SOURCE_LEADS && -redLead(ends.east) >= SOURCE_LEADS,
      "the back of a wall turned from two runs standing in takes the hue of the nearer run's blocks at each end",
      `west lead red ${redLead(ends.west)}, east lead red ${redLead(ends.east)}`);
    expect(-redLead(shared.face) >= SOURCE_ROOM_LEADS,
      "a wall between two runs standing in takes, on each side, the hue of that side's run, not the hidden one's",
      `the face in cyan's room lead red ${redLead(shared.face)}`);
  } finally {
    send(node, "?luminel:light clear");
    runs.forEach((run) => send(node, `?server fill ${run.cells} minecraft:air`));
    send(node, `?server fill ${wall} minecraft:air`);
  }
}

/**
 * Builds the hall: the box a fill takes, the cells of its light blocks, the strip's ends as luminel:light takes them
 * and how far from the lit wall its reach ends, the camera and where it looks, and the points of its floor's middle
 * line by name with their distances from the lit wall.
 */
function buildStandInHall(node, start) {
  const [x, y, z] = start.map(Math.floor);
  const [west, north] = [x + HALL_AWAY[0] - HALL_WIDE / 2, z + HALL_AWAY[1] - HALL_DEEP / 2];
  const [east, south] = [west + HALL_WIDE - 1, north + HALL_DEEP - 1];
  const box = `${west - 1} ${y - 1} ${north - 1} ${east + 1} ${y + HALL_HIGH} ${south + 1}`;
  send(node, `?server fill ${box} minecraft:white_concrete hollow`);
  const laid = must(node, `block ${west},${y + HALL_HIGH},${north}`).id;
  if (laid !== "white_concrete") {
    throw new Error(`the hall's ceiling is ${laid}, not white concrete`);
  }
  const middle = west + HALL_WIDE / 2 + 0.5;
  const looked = [middle, y + SURFACE, north + HALL_DEEP / 2 + SURFACE];
  const count = Math.round((HALL_DEEP - 1 - HALL_FROM) / HALL_STEP) + 1;
  const offs = Array.from({ length: count }, (_, at) => HALL_FROM + at * HALL_STEP);
  return {
    box,
    cells: `${west} ${y} ${north} ${east} ${y} ${north}`,
    ends: `${pos([west + 0.5, y + 0.5, north + 0.5])} ${pos([east + 0.5, y + 0.5, north + 0.5])}`,
    reachEnds: 0.5 + STRIP_BLOCK_LIGHT,
    camera: `camera at ${pos([middle, y + HALL_HIGH - HALL_CAMERA_UNDER, looked[2]])} `
      + `look ${pos([looked[0] + 0.001, looked[1], looked[2]])}`,
    offs,
    points: Object.fromEntries(offs.map((off, at) => [`p${at}`, [middle, y + SURFACE, north + off + SURFACE]])),
  };
}

/** How far each place along a line reads warmer than the floor on both sides of it: than the coolest on each side. */
function warmerThanBothSides(warmths) {
  return warmths.map((warmth, at) => (at === 0 || at === warmths.length - 1 ? -Infinity
    : warmth - Math.max(Math.min(...warmths.slice(0, at)), Math.min(...warmths.slice(at + 1)))));
}

function checkHall(node, start) {
  const hall = buildStandInHall(node, start);
  const names = Object.keys(hall.points);
  const at = (off) => names[hall.offs.indexOf(off)];
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(",");
  const past = names.filter((_, place) => hall.offs[place] >= HALL_PAST);
  try {
    must(node, `option fov ${HALL_FOV}; ${hall.camera}`);
    fillBlocks(node, hall.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readPointsSteady(node, `wait ${STAND_IN_SETTLE}`, hall.points, SPOT);
    const standing = readPointsSteady(node, `luminel:light add hall ${hall.ends} color=${HALL_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} standin=on; wait ${STAND_IN_SETTLE}`, hall.points, SPOT);
    photograph(node, "hall");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "hall");
    const farthest = at(HALL_HUED_AT.at(-1));
    expect(placed.stands_in_for === HALL_WIDE && alone[farthest].r - alone[past[0]].r > STILL,
      "the hall's strip stands in for each of its light blocks, whose game light reaches the floor "
        + `${HALL_HUED_AT.at(-1)} blocks off`, `${placed.stands_in_for} blocks; by the game's light alone `
        + `${shown(alone[farthest])} there, ${shown(alone[past[0]])} ${HALL_PAST} blocks off`);
    for (const off of HALL_HUED_AT) {
      const seen = standing[at(off)];
      expect(seen.g - seen.r >= HALL_LEADS && seen.b - seen.r >= HALL_LEADS,
        `standing in, the floor ${off} blocks from the lit wall, where its blocks' game light is left, reads in the `
          + "strip's cyan, not warm", `${shown(alone[at(off)])} by the game's light alone, ${shown(seen)} standing in`);
    }
    const warmths = names.map((name) => Math.round(standing[name].r - standing[name].b));
    const humps = warmerThanBothSides(warmths).map((hump, place) => (hall.offs[place] < hall.reachEnds ? hump
      : -Infinity));
    const most = humps.indexOf(Math.max(...humps));
    expect(humps[most] <= HALL_BAND,
      "standing in, no place along the floor in the strip's reach reads warmer than the floor on both sides of it: no"
        + " warm band",
      `${humps[most]} warmer ${hall.offs[most]} blocks from the lit wall; red less blue every ${HALL_STEP} from `
        + `${HALL_FROM}: ${warmths.join(" ")}`);
    const moved = Math.max(...past.flatMap((name) => ["r", "g", "b"].map((channel) =>
      Math.abs(Math.round(standing[name][channel] - alone[name][channel])))));
    expect(moved <= STILL, "past its blocks' game light and its reach, the floor reads as the game's light alone",
      `${HALL_PAST} blocks off and on, a channel moved at most ${moved}: `
        + past.map((name) => `${shown(alone[name])} against ${shown(standing[name])}`).join(", "));
  } finally {
    send(node, "?luminel:light remove hall");
    send(node, "?option reset");
    send(node, `?server fill ${hall.box} minecraft:air`);
  }
}

/** The spots beside the strip on the pad, at its first end, middle and second end, each distance south of it. */
function alongStrip(center) {
  const spots = {};
  for (const south of GRADIENT_SOUTH) {
    spots[`first${south}`] = onPad(center, -STAND_IN_HALF - 0.5 + SURFACE, south);
    spots[`middle${south}`] = onPad(center, 0, south);
    spots[`second${south}`] = onPad(center, STAND_IN_HALF + 0.5 + SURFACE, south);
  }
  return spots;
}

function checkGradientStandsIn(node, start) {
  const center = layPad(node, start);
  const { cells, ends } = standInStrip(center);
  const spots = alongStrip(center);
  const lead = (seen) => Math.round(seen.r - seen.b);
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(" ");
  const strip = (colors) => `luminel:light move strip ${ends} ${colors}; wait ${STAND_IN_SETTLE}`;
  const tail = scaled(STAND_IN_COLOR, GRADIENT_TAIL);
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    must(node, `luminel:light add strip ${ends} color=${GRADIENT_RED} endcolor=${GRADIENT_BLUE} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on`);
    const running = readSteady(node, `wait ${STAND_IN_SETTLE}`, spots);
    photograph(node, "gradient-stands-in");
    const placed = must(node, "luminel:lights").rows.find((row) => row.name === "strip");
    expect(placed.stands_in_for === 2 * STAND_IN_HALF + 1, "a strip whose color runs stands in for its blocks",
      `${placed.stands_in_for} blocks; ${must(node, "luminel:status").standing_in}`);
    for (const south of GRADIENT_SOUTH) {
      const [first, middle, second] = ["first", "middle", "second"].map((end) => lead(running[`${end}${south}`]));
      expect(first - second >= GRADIENT_APART
        && Math.abs(middle - (first + second) / 2) <= GRADIENT_MIDDLE * (first - second),
        `standing in, a strip running red to blue turns its blocks' light ${south} south of it red, mixed and blue`
        + " along it", `red less blue ${first} by the red end, ${middle} by the middle, ${second} by the blue end`);
    }
    const tailing = readSteady(node, strip(`color=${STAND_IN_COLOR} endcolor=${tail}`), spots);
    const bright = readSteady(node, strip(`color=${STAND_IN_COLOR}`), spots);
    const dark = readSteady(node, strip(`color=${tail}`), spots);
    for (const south of GRADIENT_SOUTH) {
      const [head, end] = [`first${south}`, `second${south}`];
      expect(apart(tailing[head], bright[head]) <= GRADIENT_AS_ONE && apart(tailing[end], dark[end]) <= GRADIENT_AS_ONE,
        `standing in, a strip running from light blue to a quarter of it reads ${south} south of each end as a strip`
        + " of that end's one color", `by the bright end ${shown(tailing[head])} against ${shown(bright[head])}, by `
        + `the dark end ${shown(tailing[end])} against ${shown(dark[end])}`);
    }
  } finally {
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/**
 * The wall gradient's scene: its light blocks' cells, as a fill takes them, its ends as luminel:light takes them, the
 * wall's spots by name, each with its end, its height and where it lies, how far along the piece each lies from its own
 * end, and the box shutting the moon out.
 */
function wallGradient(center) {
  const face = Math.floor(center[0]) + WALL_EAST;
  const [y, z] = [center[1], Math.floor(center[2])];
  const [column, first] = [face - 1, z - WALL_GRADIENT_CELLS / 2];
  const last = first + WALL_GRADIENT_CELLS - 1;
  const [west, across, up] = WALL_GRADIENT_BOX;
  const spots = {};
  for (const [row, high] of WALL_GRADIENT_HEIGHTS.entries()) {
    for (const [end, block] of [["red", first], ["blue", last]]) {
      spots[`${end}${row}`] = { end, high, at: [face - SURFACE, y + high, block + 0.5] };
    }
  }
  return {
    cells: `${column} ${y} ${first} ${column} ${y} ${last}`,
    ends: `${pos([column + 0.5, y + WALL_GRADIENT_OVER, first])} `
      + `${pos([column + 0.5, y + WALL_GRADIENT_OVER, last + 1])}`,
    spots,
    along: 0.5 / WALL_GRADIENT_CELLS,
    box: `${face - west} ${y - 1} ${z - across} ${face} ${y + up} ${z + across}`,
    opened: `${face - west} ${y} ${z - across} ${face} ${y + up} ${z + across}`,
  };
}

/**
 * How far a reading leans to the other end's color by an end, red or blue: its blue over its red by the red end, its
 * red over its blue by the blue end.
 */
function leanAt(end, seen) {
  return end === "red" ? seen.b / Math.max(seen.r, 1) : seen.r / Math.max(seen.b, 1);
}

/** Rec. 709's luminance of a reading's 0-255 channels, or of the difference of two readings. */
function luminance(seen, less = { r: 0, g: 0, b: 0 }) {
  return 0.2126 * (seen.r - less.r) + 0.7152 * (seen.g - less.g) + 0.0722 * (seen.b - less.b);
}

/**
 * The wall gradient played in one scenery: the wall read without the piece and its blocks, then lit by it standing in
 * at each intensity, photographed; the readings, by intensity.
 */
function wallGradientLit(node, scene, scenery, read) {
  const dark = read(`wait ${STAND_IN_SETTLE}`);
  fillBlocks(node, scene.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
  const lit = {};
  for (const intensity of WALL_GRADIENT_INTENSITIES) {
    lit[intensity] = read(`luminel:light add gradient ${scene.ends} color=${WALL_GRADIENT_RED} `
      + `endcolor=${WALL_GRADIENT_BLUE} reach=${STRIP_BLOCK_LIGHT} intensity=${intensity} facing=0,1,0 `
      + `standin=on; wait ${STAND_IN_SETTLE}`);
    photograph(node, `wall-gradient-${scenery}-${intensity}`);
    send(node, "?luminel:light remove gradient");
  }
  send(node, `?server fill ${scene.cells} minecraft:air`);
  return { dark, lit };
}

function checkWallGradient(node, start) {
  const center = layPad(node, start);
  const scene = wallGradient(center);
  const [red, blue] = [channels(WALL_GRADIENT_RED), channels(WALL_GRADIENT_BLUE)];
  const mixAt = (share) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
    (1 - share) * red[channel] + share * blue[channel]]));
  const mixed = { red: mixAt(scene.along), blue: mixAt(1 - scene.along) };
  const shown = (seen) => ["r", "g", "b"].map((channel) => Math.round(seen[channel])).join(",");
  const added = (seen, dark) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
    seen[channel] - dark[channel]]));
  const points = Object.fromEntries(Object.entries(scene.spots).map(([name, spot]) => [name, spot.at]));
  const read = (steps) => readPointsSteady(node, steps, points, WALL_GRADIENT_SPOT);
  let moonlit;
  let shut;
  try {
    faceTheWall(node, center);
    moonlit = wallGradientLit(node, scene, "moonlit", read);
    send(node, `?server fill ${scene.box} minecraft:white_concrete hollow`);
    shut = wallGradientLit(node, scene, "shut", read);
  } finally {
    send(node, "?luminel:light remove gradient");
    send(node, `?server fill ${scene.cells} minecraft:air`);
    send(node, `?server fill ${scene.opened} minecraft:air`);
  }
  for (const intensity of WALL_GRADIENT_INTENSITIES) {
    for (const [spot, { end, high }] of Object.entries(scene.spots)) {
      const lit = shut.lit[intensity][spot];
      const [lean, mix] = [leanAt(end, added(lit, shut.dark[spot])), leanAt(end, mixed[end])];
      expect(Math.abs(lean - mix) <= WALL_GRADIENT_WITHIN,
        `shut in from the moon, a piece running red to blue standing in at ${intensity} adds to the wall ${high} up `
          + `by its ${end} end the light of its nearest point`, `${shown(lit)} against ${shown(shut.dark[spot])} `
          + `without it, its ${end === "red" ? "blue over red" : "red over blue"} ${lean.toFixed(2)} against the `
          + `mix's ${mix.toFixed(2)} (the wall's own ${leanAt(end, lit).toFixed(2)})`);
      const [kept, moon] = [added(moonlit.lit[intensity][spot], lit), added(moonlit.dark[spot], shut.dark[spot])];
      expect(["r", "g", "b"].every((channel) => kept[channel] >= -STILL && kept[channel] <= moon[channel] + STILL),
        `under the moon, the piece at ${intensity} lights the wall ${high} up by its ${end} end as shut in, the moon `
          + "adding no more than its own light", `${shown(moonlit.lit[intensity][spot])} against ${shown(lit)} shut `
          + `in, the moon's own ${shown(moon)}`);
    }
  }
  const full = WALL_GRADIENT_INTENSITIES[0];
  const low = Object.entries(scene.spots).filter(([, { high }]) => high === WALL_GRADIENT_HEIGHTS[0]);
  for (const [spot, { end, high }] of low) {
    const [lit, dark] = [moonlit.lit[full][spot], moonlit.dark[spot]];
    const kept = luminance(lit, shut.lit[full][spot]) / luminance(dark, shut.dark[spot]);
    expect(kept <= WALL_GRADIENT_MOON_KEPT,
      `the moon's light yields to the piece at ${full} on the wall ${high} up by its ${end} end, which outshines it`,
      `${kept.toFixed(2)} of the moon's light kept: ${shown(lit)} against ${shown(shut.lit[full][spot])} shut in, `
        + `the wall without it ${shown(dark)} against ${shown(shut.dark[spot])}`);
  }
}

/**
 * Reads the jump check's spots every tick once the camera is back over the pad from a jump (steps placing it away),
 * watching the strip: the ticks from the first that draws the pad again (both spots as bright as the moonlit pad), how
 * many ticks came before it, the strip's fade in the first frame watched, and in which frame the game light's textures
 * first held every section, and the second was first handed to the frame.
 */
function jumpBack(node, center, first, spots, moon, away) {
  must(node, `${away}; wait ${JUMP_AWAY_TICKS}t`);
  const lifted = (at) => pos(over(at, SURFACE));
  const replies = mustAll(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; luminel:watch `
    + `start ${pos(first)}; sample pixels end=@${lifted(spots.end)} beside=@${lifted(spots.beside)} r=${SPOT} `
    + `every 1t x${JUMP_TICKS}; luminel:watch stop`);
  const brightest = (region) => Math.max(region.r, region.g, region.b);
  const drawn = (tick) => Object.keys(spots).every((spot) => brightest(tick[spot]) >= brightest(moon[spot]) - STILL);
  const rows = replies.at(-2).rows;
  const unseen = rows.findIndex(drawn);
  const frames = replies.at(-1).rows ?? [];
  const at = (seen) => {
    const frame = frames.findIndex(seen);
    return frame < 0 ? "never" : `frame ${frame}`;
  };
  const whole = `${SECTIONS_IN_WINDOW} `;
  return {
    ticks: unseen < 0 ? [] : rows.slice(unseen),
    unseen: unseen < 0 ? rows.length : unseen,
    faded: unseen < 0 ? [] : rows.slice(Math.max(unseen, JUMP_FADE_TICKS)),
    fadeBack: frames[0]?.fade ?? 1,
    grids: `first grid whole by ${at((frame) => frame.grids.startsWith(whole))}, second handed by `
      + `${at((frame) => frame.grids.endsWith(" handed"))} and whole by `
      + `${at((frame) => frame.grids.endsWith(`${whole}handed`))} of ${frames.length}`,
  };
}

/**
 * Reads the named spots of the pad's surface a frame a tick for JUMP_BAND_TICKS once steps, if any, have settled: each
 * one's mean, and the least and most each channel read.
 */
function readBand(node, steps, spots) {
  const regions = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const { rows } = must(node, `${steps ? `${steps}; ` : ""}wait ${SETTLE}; sample pixels ${regions} r=${SPOT} `
    + `every 1t x${JUMP_BAND_TICKS}`);
  const pick = (name, choose) => Object.fromEntries(["r", "g", "b"].map((channel) => [channel,
    choose(...rows.map((row) => row[name][channel]))]));
  return Object.fromEntries(Object.keys(spots).map((name) => [name,
    { ...meanOf(rows.map((row) => row[name])), least: pick(name, Math.min), most: pick(name, Math.max) }]));
}

/** Whether a reading lies within STILL of what a spot read settled, from its least to its most, in every channel. */
function asSettled(seen, settled) {
  return ["r", "g", "b"].every((channel) => seen[channel] >= settled.least[channel] - STILL
    && seen[channel] <= settled.most[channel] + STILL);
}

/**
 * The least blue of the moon a spot by a strip standing in may keep: the moonlit pad's, or what the strip settled
 * leaves of it where the moon's light yields to the strip's.
 */
function keptBlue(moon, settled) {
  return Math.min(moon.b, settled.least.b);
}

/** How far a reading lies outside what a spot read settled, from its least to its most, in its farthest channel. */
function offSettled(seen, settled) {
  return Math.max(0, ...["r", "g", "b"].map((channel) => Math.max(settled.least[channel] - seen[channel],
    seen[channel] - settled.most[channel])));
}

/**
 * Walks the camera in from outside the grids' window toward a run of pieces standing in, reading the floor beside each
 * piece every tick: each spot within WALK_NEAR of the camera keeps the moon's blue and reads no redder than its blocks
 * alone or the run settled, every reference read from where the walk ends; how far a reading lies from settled is
 * told, the view moving it by up to 7.
 */
function checkWalkIn(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const west = x - WALK_PIECES * WALK_PIECE / 2;
  const east = west + WALK_PIECES * WALK_PIECE;
  const cells = `${west} ${y} ${z} ${east - 1} ${y} ${z}`;
  const strips = (from, to) => `${from} ${y - 1} ${z - WALK_FLOOR[1]} ${to} ${y - 1} ${z + WALK_FLOOR[1]}`;
  const beyondPad = [strips(x - WALK_FLOOR[0], x - PAD_HALF - 1), strips(x + PAD_HALF + 1, x + WALK_FLOOR[0])];
  const ground = must(node, `block ${x - WALK_FLOOR[0]},${y - 1},${z}`).id;
  const spots = Object.fromEntries(Array.from({ length: WALK_PIECES }, (_, piece) =>
    [`p${piece}`, [west + piece * WALK_PIECE + WALK_PIECE / 2, y, z + 1.5]]));
  const look = pos([x + 0.5, y, z + 0.5]);
  const to = [east + WALK_TO, y + WALK_HIGH, z + 0.5];
  const ticks = Math.round((WALK_FROM - WALK_TO) / WALK_STEP);
  const pieces = Array.from({ length: WALK_PIECES }, (_, piece) => `luminel:light add walk${piece} `
    + `${pos([west + piece * WALK_PIECE, y + STAND_IN_OVER, z + 0.5])} `
    + `${pos([west + (piece + 1) * WALK_PIECE, y + STAND_IN_OVER, z + 0.5])} color=${JUMP_COLOR} `
    + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on`);
  try {
    beyondPad.forEach((corners) => fillBlocks(node, corners, "white_concrete"));
    must(node, `camera at ${pos(to)} look ${look}; wait ${SETTLE}`);
    const moon = readSteady(node, "", spots);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readBand(node, `wait ${STAND_IN_SETTLE}`, spots);
    must(node, `camera at ${pos([east + WALK_FROM, y + WALK_HIGH, z + 0.5])} look ${look}; wait ${JUMP_AWAY_TICKS}t; `
      + `${pieces.join("; ")}; wait ${SETTLE}`);
    const regions = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
    const replies = mustAll(node, `camera move ${pos(to)} look ${look} over ${ticks}t background; sample pixels `
      + `${regions} r=${SPOT} every 1t x${ticks}; camera wait`, REPLY_SECONDS + ticks / TICKS_A_SECOND);
    const settled = readBand(node, `wait ${STAND_IN_SETTLE}`, spots);
    const near = (row, spot) => Math.hypot(...row.camera.map((at, axis) => at - spots[spot][axis])) <= WALK_NEAR;
    const read = replies.at(-2).rows.flatMap((row) => Object.keys(spots).filter((spot) => row.camera
      && near(row, spot)).map((spot) => ({ spot, seen: row[spot], off: offSettled(row[spot], settled[spot]) })));
    const bluest = read.every((one) => one.seen.b >= keptBlue(moon[one.spot], settled[one.spot]) - STILL);
    const redOver = (one) => one.seen.r - Math.max(alone[one.spot].most.r, settled[one.spot].most.r);
    const reddest = read.every((one) => redOver(one) <= STILL);
    const redMost = read.reduce((most, one) => redOver(one) > redOver(most) ? one : most, read[0]);
    const furthest = Math.round(Math.max(0, ...read.map((one) => one.off)));
    const worst = read.reduce((most, one) => one.off > most.off ? one : most, { off: -1 });
    const shown = (region) => [region.r, region.g, region.b].map(Math.round).join(",");
    expect(read.length > 0 && bluest && reddest, "walked in toward a run of pieces standing in, the floor beside each,"
      + ` within ${WALK_NEAR} blocks, never loses the moon's blue nor reads redder than its blocks alone or the run`
      + " settled, tick by tick",
    `${read.length} readings over ${ticks} ticks`
      + (redMost ? `; red ${Math.round(redOver(redMost))} over the most of alone and settled at most `
      + `(${redMost.spot}: ${shown(redMost.seen)})` : "")
      + `; a channel ${furthest} outside settled at most`
      + (worst.spot ? ` (${worst.spot}: ${shown(worst.seen)} against ${shown(settled[worst.spot])})` : "")
      + `; moon blue ${Object.keys(spots).map((spot) => Math.round(moon[spot].b)).join(" ")}`);
  } finally {
    send(node, Array.from({ length: WALK_PIECES }, (_, piece) => `?luminel:light remove walk${piece}`).join("; "));
    send(node, `?server fill ${cells} minecraft:air`);
    beyondPad.forEach((corners) => send(node, `?server fill ${corners} minecraft:${ground}`));
  }
}

function checkStandInJump(node, start) {
  const center = layPad(node, start);
  const { cells, first, ends } = standInStrip(center);
  const spots = { end: onPad(center, STAND_IN_HALF + 0.5 + JUMP_PAST_END, 0), beside: onPad(center, 0, 1) };
  const shown = (region) => [region.r, region.g, region.b].map(Math.round).join(",");
  try {
    const moon = readSteady(node, "", spots);
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const alone = readBand(node, `wait ${STAND_IN_SETTLE}`, spots);
    const settled = readBand(node, `luminel:light add strip ${ends} color=${JUMP_COLOR} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on; wait ${STAND_IN_SETTLE}`, spots);
    const jumps = {
      up: `camera at ${pos([center[0], center[1] + JUMP_UP[0], center[2] + JUMP_UP[1]])} look ${pos(center)}`,
      away: `camera at ${pos([center[0] + JUMP_EAST, center[1] + CAMERA_HEIGHT, center[2]])} `
        + `look ${pos([center[0] + JUMP_EAST, center[1], center[2]])} away`,
      high: `camera at ${pos([center[0], center[1] + JUMP_HIGH, center[2]])} look ${pos(center)}`,
    };
    for (const [jump, away] of Object.entries(jumps)) {
      const { ticks, unseen, faded, fadeBack, grids } = jumpBack(node, center, first, spots, moon, away);
      const fadesIn = jump !== "high" || fadeBack < 1;
      const worst = (spot, channel, pick) => pick(...ticks.map((tick) => tick[spot][channel]));
      const blueOk = Object.keys(spots).every((spot) => worst(spot, "b", Math.min)
        >= keptBlue(moon[spot], settled[spot]) - STILL);
      const redOk = Object.keys(spots).every((spot) => worst(spot, "r", Math.max)
        <= Math.max(alone[spot].most.r, settled[spot].most.r) + STILL);
      const settles = faded.every((tick) => Object.keys(spots).every((spot) => asSettled(tick[spot], settled[spot])));
      const offs = faded.flatMap((tick) => Object.keys(spots).map((spot) => offSettled(tick[spot], settled[spot])));
      const furthest = Math.round(Math.max(0, ...offs));
      expect(ticks.length > 0 && blueOk && redOk && settles && fadesIn, `back from a jump ${jump}, the pad by a strip`
        + " standing in never loses the moon's blue nor reads redder than its blocks' light alone or the strip standing"
        + " in, tick by tick, and reads as settled once the strip has faded in"
        + (jump === "high" ? ", the pad drawn while it fades in" : ""),
      Object.keys(spots).map((spot) => `${spot}: blue at least ${Math.round(worst(spot, "b", Math.min))} against the `
        + `moonlit ${Math.round(moon[spot].b)}, red at most ${Math.round(worst(spot, "r", Math.max))} against `
        + `${Math.round(alone[spot].most.r)} alone and ${Math.round(settled[spot].most.r)} settled at most`).join("; ")
        + `; from the ${JUMP_FADE_TICKS}th tick back a channel ${furthest} outside settled at most`
        + `; the strip back at a fade of ${fadeBack.toFixed(2)}; ${grids}; the end and beside tick by tick once the`
        + ` pad is drawn again, ${unseen} ticks in, ${ticks.map((tick) => `${shown(tick.end)}/${shown(tick.beside)}`)
          .join(" ")}`);
    }
  } finally {
    send(node, "?luminel:light remove strip");
    send(node, `?server fill ${cells} minecraft:air`);
  }
  checkWalkIn(node, center);
}

/**
 * A mod handing a spot over from its own glow to a strip standing in, shut from the sky, the glow drawn as strong as
 * the strip is not shown, matched to the strip settled by luma: the spot read every frame as the strip is placed again,
 * taken over already, and fades in, over several rounds; no frame dips under the lower of the glow alone and the strip
 * settled by more than HANDOVER_UNDER, nor passes the higher by more than STILL; and the strip is drawn by the stand-in
 * shader's fading variant in each frame it fades in, by the stand-in shader once it has (luminel:watch's shader).
 */
function checkStandInHandover(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const high = y + HANDOVER_HEIGHT;
  const cells = `${x - STAND_IN_HALF} ${high} ${z} ${x + STAND_IN_HALF} ${high} ${z}`;
  const ends = `${pos([x - STAND_IN_HALF, high + 0.5, z + 0.5])} ${pos([x + STAND_IN_HALF + 1, high + 0.5, z + 0.5])}`;
  const [west, north, east, south] = [x - HANDOVER_BOX_HALF, z - HANDOVER_BOX_HALF, x + HANDOVER_BOX_HALF,
    z + HANDOVER_BOX_HALF];
  const box = `${west} ${y - 1} ${north} ${east} ${y + HANDOVER_BOX_HIGH} ${south}`;
  const ground = must(node, `block ${east},${y - 1},${z}`).id;
  const spot = onPad(center, STAND_IN_HALF + 0.5 + JUMP_PAST_END, 0);
  const at = pos(over(spot, HANDOVER_GLOW_HEIGHT));
  const glow = `luminel:glow over ${at} blend=add color=${HANDOVER_COLOR}`;
  const strip = `luminel:light add handover ${ends} color=${HANDOVER_COLOR} reach=${STRIP_BLOCK_LIGHT} standin=on`;
  const flicker = `flicker ${HANDOVER_READ} end=@${pos(over(spot, SURFACE))} r=${SPOT}`;
  const frames = (steps) => mustAll(node, `${steps ? `${steps}; ` : ""}${flicker}`).at(-1).rows.map((row) => row.end);
  const mean = (values) => values.reduce((sum, value) => sum + value, 0) / values.length;
  try {
    must(node, `server fill ${box} minecraft:white_concrete hollow`);
    fillBlocks(node, cells, `light[level=${HANDOVER_BLOCK_LIGHT}]`);
    const bare = mean(frames(`wait ${STAND_IN_SETTLE}`));
    const trial = mean(frames(`${glow}; wait ${SETTLE}`));
    const settled = mean(frames(`luminel:glow off; ${strip}; wait ${STAND_IN_SETTLE}`));
    const strength = DEFAULT_GLOW_STRENGTH * (settled - bare) / Math.max(trial - bare, 1);
    must(node, `${glow} light=handover strength=${Math.min(strength, 1).toFixed(3)}`);
    const rounds = [];
    for (let round = 0; round < HANDOVER_ROUNDS; round++) {
      const glowAlone = mean(frames(`luminel:light remove handover; wait ${STAND_IN_SETTLE}`));
      const replies = mustAll(node, `wait ${round + 1}t; luminel:watch start ${pos([x - STAND_IN_HALF, high + 0.5,
        z + 0.5])}; ${strip}; ${flicker}; luminel:watch stop`);
      const read = replies.at(-2).rows.map((row) => row.end);
      const lightAlone = mean(read.slice(-HANDOVER_SETTLED_FRAMES));
      const lower = Math.min(glowAlone, lightAlone);
      rounds.push({ glowAlone, lightAlone, under: lower - Math.min(...read),
        over: Math.max(...read) - Math.max(glowAlone, lightAlone), frames: read.length,
        ...shadersBy(replies.at(-1).rows ?? []) });
    }
    const shown = (value) => value.toFixed(1);
    expect(strength <= 1 && rounds.every((round) => round.under <= HANDOVER_UNDER && round.over <= STILL
      && round.fading > 0 && round.fadingAmiss === 0 && round.settledAmiss === 0),
      "a mod's glow given way to a strip standing in as the strip is shown keeps the spot level as the strip fades in,"
        + " frame by frame, never dipping under both", `luma: blocks alone ${shown(bare)}, strip settled `
        + `${shown(settled)}, glow at its default ${shown(trial)}, matched at strength ${strength.toFixed(3)}; `
        + rounds.map((round) => `glow alone ${shown(round.glowAlone)}, strip ${shown(round.lightAlone)}, at most `
        + `${shown(round.under)} under the lower and ${shown(round.over)} over the higher in ${round.frames} frames, `
        + `${round.fading} fading by the fading shader (${round.fadingAmiss} not), ${round.settled} settled by the `
        + `stand-in shader (${round.settledAmiss} not${round.amissBy ? `, by ${round.amissBy}` : ""})`
        + `${round.amiss ? `: ${round.amiss}` : ""}`).join("; "));
  } finally {
    send(node, "?luminel:light remove handover; ?luminel:glow off");
    send(node, `?server fill ${west} ${y} ${north} ${east} ${y + HANDOVER_BOX_HIGH} ${south} minecraft:air; `
      + `?server fill ${west} ${y - 1} ${north} ${east} ${y - 1} ${south} minecraft:${ground}`);
    layPatch(node, center, PAD_HALF, "white_concrete");
  }
}

/**
 * A lamp switched back on, as a mod does one: its strip standing in placed a tick or more before its light blocks
 * reach the client, as its block entity turns on before the block's state arrives. The spots past the run's end and
 * beside it, read every frame for a while after, never read brighter than both the blocks' own light and the strip
 * settled by more than STILL in luma: the strip drawn plainly over its blocks' light, not yet standing in, does. A
 * round with a brighter frame reports luminel:watch's frames for the strip from the first such frame.
 */
function checkStandInRelit(node, start) {
  const center = layPad(node, start);
  const { cells, ends, first } = standInStrip(center);
  const spots = { end: onPad(center, STAND_IN_HALF + 0.5 + JUMP_PAST_END, 0), beside: onPad(center, 0, 1) };
  const parts = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const blocks = `server fill ${cells} minecraft:light[level=${STRIP_BLOCK_LIGHT}]`;
  const strip = `luminel:light add relit ${ends} color=${RELIT_COLOR} reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 `
    + "standin=on";
  const dark = `server fill ${cells} minecraft:air; luminel:light remove relit; wait ${RELIT_DARK}`;
  const frames = (steps, read) => mustAll(node, `${steps}; flicker ${read} ${parts} r=${SPOT}`).at(-1).rows;
  const means = (rows) => Object.fromEntries(Object.keys(spots).map((spot) => [spot,
    rows.reduce((sum, row) => sum + row[spot], 0) / rows.length]));
  try {
    const own = means(frames(`${blocks}; wait ${STAND_IN_SETTLE}`, `${JUMP_BAND_TICKS}t`));
    const settled = means(frames(`${strip}; wait ${STAND_IN_SETTLE}`, `${JUMP_BAND_TICKS}t`));
    const most = Object.fromEntries(Object.keys(spots).map((spot) => [spot, Math.max(own[spot], settled[spot])]));
    const rounds = RELIT_LEADS.map((lead) => {
      must(node, dark);
      const rows = frames(`luminel:watch start ${pos(first)}; ${strip}; wait ${lead}t; ${blocks}`, RELIT_READ);
      const watched = must(node, "luminel:watch stop").rows ?? [];
      const overs = rows.map((row) => Math.max(...Object.keys(spots).map((spot) => row[spot] - most[spot])));
      const brighter = overs.filter((over) => over > STILL);
      return { lead, over: Math.max(...overs), brighter: brighter.length, frames: rows.length,
        told: brighter.length ? toldRelit(overs, watched) : "" };
    });
    const shown = (values) => Object.entries(values).map(([spot, value]) => `${spot} ${value.toFixed(1)}`).join(", ");
    expect(rounds.every((round) => round.brighter === 0), "a lamp standing in switched back on, its strip placed before"
      + " its blocks reach the client, never reads brighter than the blocks' own light and the strip settled, frame by"
      + " frame", `luma: blocks alone ${shown(own)}, strip settled ${shown(settled)}; `
      + rounds.map((round) => `strip ${round.lead}t first: ${round.brighter} of ${round.frames} frames brighter than`
      + ` both by more than ${STILL}, at most ${round.over.toFixed(1)} over${round.told}`).join("; "));
  } finally {
    send(node, "?luminel:light remove relit");
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/**
 * A relit round's frames from RELIT_WATCHED_BEFORE before the first brighter than both by more than STILL,
 * RELIT_WATCHED of them: how far over, then luminel:watch's frame (toldWatched), its frames matched to those read from
 * the last, as both end together.
 */
function toldRelit(overs, watched) {
  const from = Math.max(0, overs.findIndex((over) => over > STILL) - RELIT_WATCHED_BEFORE);
  const tail = watched.slice(-overs.length);
  const offset = overs.length - tail.length;
  const watchedAt = (at) => (tail[at - offset] ? toldWatched([tail[at - offset]]) : "-");
  return `; from frame ${from}: ` + overs.slice(from, from + RELIT_WATCHED)
    .map((over, at) => `${over.toFixed(1)}@${watchedAt(from + at)}`).join(" ");
}

/**
 * A light standing in replaced by an equal one in the same tick, as a mod placing its lights afresh does: one fades
 * out as the other fades in over the same blocks; the spots past the run's end and beside it read every frame, against
 * the strip settled, within STILL in luma either way. Then replaced by one of another color and back, the frames
 * handed for it, as luminel:watch records them, ease from the first's color to its own over the tick, as a set does.
 */
function checkStandInReplaced(node, start) {
  const center = layPad(node, start);
  const { cells, ends, first } = standInStrip(center);
  const spots = { end: onPad(center, STAND_IN_HALF + 0.5 + JUMP_PAST_END, 0), beside: onPad(center, 0, 1) };
  const parts = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const strip = (name, color = JUMP_COLOR) => `luminel:light add ${name} ${ends} color=${color} `
    + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on`;
  const frames = (steps, read) => mustAll(node, `${steps}; flicker ${read} ${parts} r=${SPOT}`).at(-1).rows;
  const mean = (rows, spot) => rows.reduce((sum, row) => sum + row[spot], 0) / rows.length;
  try {
    fillBlocks(node, cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const settledRows = frames(`${strip("replaced0")}; wait ${STAND_IN_SETTLE}`, `${JUMP_BAND_TICKS}t`);
    const settled = Object.fromEntries(Object.keys(spots).map((spot) => [spot, mean(settledRows, spot)]));
    const rounds = [];
    for (let round = 0; round < REPLACED_ROUNDS; round++) {
      const rows = frames(`wait ${round + 1}t; luminel:light remove replaced${round}; ${strip(`replaced${round + 1}`)}`,
        REPLACED_READ);
      const fromSettled = (row) => Object.keys(spots).map((spot) => row[spot] - settled[spot]);
      const changes = rows.flatMap(fromSettled);
      const off = rows.filter((row) => fromSettled(row).some((change) => Math.abs(change) > STILL));
      rounds.push({ over: Math.max(...changes), under: -Math.min(...changes), off: off.length, frames: rows.length });
      must(node, `wait ${STAND_IN_SETTLE}`);
    }
    const shown = (value) => value.toFixed(1);
    expect(rounds.every((round) => round.off === 0), "a light standing in replaced by an equal one in the same tick"
      + " reads as one settled, frame by frame",
    `luma settled ${Object.entries(settled).map(([spot, value]) => `${spot} ${shown(value)}`).join(", ")}; `
      + rounds.map((round) => `${round.off} of ${round.frames} frames off by more than ${STILL}, at most `
      + `${shown(round.over)} over and ${shown(round.under)} under`).join("; "));
    const recolored = [];
    for (let round = 0; round < RECOLORED_ROUNDS && !recolored.some((watched) => watched.partWay > 0); round++) {
      const [from, to] = round % 2 === 0 ? [JUMP_COLOR, REPLACED_OTHER_COLOR] : [REPLACED_OTHER_COLOR, JUMP_COLOR];
      const at = REPLACED_ROUNDS + round;
      const rows = must(node, `luminel:watch start ${pos(first)}; wait ${round % RECOLORED_SPREAD + 1}t; `
        + `luminel:light remove replaced${at}; ${strip(`replaced${at + 1}`, to)}; wait ${RECOLORED_WATCH}; `
        + "luminel:watch stop").rows ?? [];
      recolored.push({ to, ...easedBetween(rows, from, to) });
      must(node, `wait ${STAND_IN_SETTLE}`);
    }
    const watched = recolored.find((round) => round.partWay > 0 || !round.held) ?? recolored.at(-1);
    expect(recolored.some((round) => round.partWay > 0) && recolored.every((round) => round.held), "a light"
      + " standing in replaced by one of another color in the same tick eases from the first's color to its own over"
      + " the tick, each frame by its partial tick",
    `${recolored.length} replaced, ${recolored.reduce((count, round) => count + round.frames, 0)} frames, `
      + `${recolored.reduce((count, round) => count + round.partWay, 0)} part-way; to ${watched.to}: `
      + watched.shares.map((frame) => `${frame.share.toFixed(2)}@${frame.partial.toFixed(2)}`).join(" "));
  } finally {
    send(node, "?luminel:light clear");
    send(node, `?server fill ${cells} minecraft:air`);
  }
}

/**
 * A light standing in passed from one group to another in a tick by key, as a mod passes a piece of a run between the
 * runs that hold it: the spots past the piece's end, beside it and beside the other group's own strip, read every
 * frame, stay within STILL in luma of the two settled, each pass either way. So too by place, the second group giving
 * the piece's ends from its far corner, the other way round and apart in their last bits, as another owner works them
 * out. Passed by index, the other group listing its own strip after it, the lights move and cross, and some frame
 * strays further: the scene's control. Then switched dark with its blocks in a tick, its group cleared (switchDark), by
 * key and by index alike.
 */
function checkStandInKeyed(node, start) {
  const center = layPad(node, start);
  const piece = standInStrip(center);
  const rest = standInStrip(onPad(center, 0, -KEYED_REST_NORTH));
  const spots = { end: onPad(center, STAND_IN_HALF + 0.5 + JUMP_PAST_END, 0), beside: onPad(center, 0, 1),
    rest: onPad(center, 0, -KEYED_REST_NORTH - 1) };
  const parts = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const strip = (name, ends, group) => `luminel:light add ${name} ${ends} color=${JUMP_COLOR} `
    + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on group=${group}`;
  const frames = (steps, read) => mustAll(node, `${steps}; flicker ${read} ${parts} r=${SPOT}`).at(-1).rows;
  const mean = (rows, spot) => rows.reduce((sum, row) => sum + row[spot], 0) / rows.length;
  const turned = fromFarCorner(piece);
  const play = (way, rounds, endsIn = () => piece.ends) => {
    const settledRows = frames(`luminel:groups ${way}; ${strip("piece", endsIn("a"), "a")}; `
      + `${strip("rest", rest.ends, "b")}; wait ${STAND_IN_SETTLE}`, `${JUMP_BAND_TICKS}t`);
    const settled = Object.fromEntries(Object.keys(spots).map((spot) => [spot, mean(settledRows, spot)]));
    const passes = [];
    for (let round = 0; round < rounds; round++) {
      const group = round % 2 === 0 ? "b" : "a";
      const rows = frames(`wait ${round + 1}t; ${strip("piece", endsIn(group), group)}`, KEYED_READ);
      const fromSettled = (row) => Object.keys(spots).map((spot) => row[spot] - settled[spot]);
      const changes = rows.flatMap(fromSettled);
      const off = rows.filter((row) => fromSettled(row).some((change) => Math.abs(change) > STILL));
      passes.push({ over: Math.max(...changes), under: -Math.min(...changes), off: off.length, frames: rows.length });
      must(node, `wait ${STAND_IN_SETTLE}`);
    }
    return { settled, passes };
  };
  const shown = (value) => value.toFixed(1);
  const told = ({ settled, passes }) => `luma settled ${Object.entries(settled).map(([spot, value]) => `${spot} `
    + shown(value)).join(", ")}; ` + passes.map((pass) => `${pass.off} of ${pass.frames} frames off by more than `
    + `${STILL}, at most ${shown(pass.over)} over and ${shown(pass.under)} under`).join("; ");
  try {
    fillBlocks(node, piece.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    fillBlocks(node, rest.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const keyed = play("key", KEYED_ROUNDS);
    const placed = play("place", KEYED_ROUNDS, (group) => (group === "b" ? turned : piece.ends));
    const ordered = play("order", KEYED_ORDER_ROUNDS);
    expect(keyed.passes.every((pass) => pass.off === 0) && ordered.passes.some((pass) => pass.off > 0),
      "a light standing in passed between groups in a tick by key reads as one settled, frame by frame, where passed"
        + " by index the lights cross", `by key: ${told(keyed)}; by index: ${told(ordered)}`);
    expect(placed.passes.every((pass) => pass.off === 0), "a light standing in passed between groups in a tick by"
      + " place, the second giving its ends from the far corner the other way round, reads as one settled, frame by"
      + " frame", `ends ${piece.ends} and ${turned}: ${told(placed)}`);
    send(node, "?luminel:light clear");
    fillBlocks(node, rest.cells, "air");
    fillBlocks(node, piece.cells, "air");
    const border = borderScene(node, center);
    try {
      const darkByKey = switchDark(node, border, "key");
      const darkByIndex = switchDark(node, border, "order");
      const slowest = (rounds) => Math.max(...rounds.map((round) => round.darkBy));
      expect([...darkByKey, ...darkByIndex].every((round) => round.over <= STILL && round.under <= STILL)
        && slowest(darkByKey) <= slowest(darkByIndex) + DARK_SLACK_TICKS, "a light standing in switched dark with"
        + " its blocks in a tick across a section border, its group cleared, never reads brighter than settled nor"
        + " darker than dark, frame by frame either side of the border, and is dark as soon by key as by index",
      `by key: ${toldDark(darkByKey)}; by index: ${toldDark(darkByIndex)}`);
      const taken = takeOver(node, border);
      expect(taken.every((round) => round.over <= STILL && round.under <= STILL), "a light standing in taken over by"
        + " another group by key as a block is placed beside it, in a tick across a section border, reads between the"
        + " run settled before and after, frame by frame either side of the border",
      `changes taken ${must(node, "luminel:status").terrain}; ${toldTaken(taken)}`);
    } finally {
      send(node, "?luminel:light clear; ?luminel:groups key");
      send(node, `?server fill ${border.span} minecraft:air`);
    }
  } finally {
    send(node, "?luminel:light clear; ?luminel:groups key");
    send(node, `?server fill ${piece.cells} minecraft:air; ?server fill ${rest.cells} minecraft:air`);
  }
}

/**
 * A run's light lengthened over a block placed in the same tick, or shortened off one put out, LENGTHENED_ROUNDS times
 * each of LENGTHENED_WAYS: the spot just past the longer strip's end, read every frame, stays between the strip settled
 * before and after, within STILL in luma. Each round reports its first frames from before and luminel:watch's frames.
 */
function checkStandInLengthened(node, start) {
  const center = layPad(node, start);
  const border = Math.round(center[0] / SECTION) * SECTION;
  const strip = (op, ends, group) => `luminel:light ${op} piece ${ends} color=${STAND_IN_COLOR} `
    + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0 standin=on${group ? ` group=${group}` : ""}`;
  const mean = (values) => values.reduce((sum, value) => sum + value, 0) / values.length;
  const scenes = [];
  const rounds = [];
  try {
    must(node, "luminel:groups key");
    for (const way of LENGTHENED_WAYS) {
      scenes.forEach((earlier) => clearScene(node, earlier));
      const scene = lengthenedScene(node, way.border ? [border - STAND_IN_HALF - 0.5, center[1], center[2]] : center,
        way.added ?? 1, way.border);
      scenes.push(scene);
      const spot = `end=@${pos(over(scene.spot, SURFACE))}`;
      const frames = (steps, ticks) => mustAll(node, `${steps}; flicker ${ticks}t ${spot} r=${SPOT}`).at(-1).rows
        .map((row) => row.end);
      const [from, to, level] = way.shorten ? [scene.longer, scene.piece.ends, 0]
        : [scene.piece.ends, scene.longer, STRIP_BLOCK_LIGHT];
      for (let round = 0; round < LENGTHENED_ROUNDS; round++) {
        send(node, "?luminel:light clear");
        fillBlocks(node, scene.past, way.shorten ? `light[level=${STRIP_BLOCK_LIGHT}]` : "air");
        fillBlocks(node, scene.piece.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
        const before = mean(frames(`${strip("add", from, way.from)}; wait ${STAND_IN_SETTLE}`, JUMP_BAND_TICKS));
        const read = frames(`wait ${round + 1}t; luminel:watch start ${pos(scene.piece.first)}; `
          + `${strip(way.op, to, way.to)} place=${pos(scene.first)} placeto=${pos(scene.last)} placelevel=${level}`
          + immediately(), LENGTHENED_READ_TICKS);
        const watched = must(node, "luminel:watch stop").rows ?? [];
        fillBlocks(node, scene.past, `light[level=${level}]`);
        const after = mean(frames(`wait ${STAND_IN_SETTLE}`, JUMP_BAND_TICKS));
        rounds.push({ way: way.name, before, after, over: Math.max(...read) - Math.max(before, after),
          under: Math.min(before, after) - Math.min(...read), read, watched });
      }
    }
  } finally {
    send(node, "?luminel:light clear; ?luminel:groups key");
    scenes.forEach((scene) => clearScene(node, scene));
  }
  const shown = (value) => value.toFixed(1);
  expect(rounds.every((round) => round.over <= STILL && round.under <= STILL), "a run's light standing in lengthened"
    + " over a block placed in the same tick, by key, in its own group or by its handle, over two, or across a section"
    + " border, or shortened off one put out, reads between the run before and after just past the longer end, frame"
    + " by frame",
  rounds.map((round) => `${round.way}: before ${shown(round.before)}, after ${shown(round.after)}, at most `
    + `${shown(round.over)} over and ${shown(round.under)} under in ${round.read.length} frames; from before `
    + round.read.slice(0, DARK_WATCHED).map((value) => shown(value - round.before)).join(" ")
    + `; watched ${toldWatched(round.watched)}`).join("; "));
}

/** Sets a lengthened scene's blocks to air, so the light blocks left by its last round light no other scene. */
function clearScene(node, scene) {
  send(node, `?server fill ${scene.piece.cells} minecraft:air; ?server fill ${scene.past} minecraft:air`);
}

/**
 * The lengthened check's scene round a point of the pad: the strip standing in as standInStrip lays it there, the
 * cells just past its east end blocks are placed in, so many, as places and as a fill takes them, the strip lengthened
 * over them, and the spot LENGTHENED_PAST past the longer end; moved, a patch of the pad's white laid there first and
 * the camera moved over it.
 */
function lengthenedScene(node, at, added, moved) {
  if (moved) {
    layPatch(node, at, PAD_HALF, "white_concrete");
    must(node, `camera at ${pos(over(at, CAMERA_HEIGHT))} look ${pos(at)}; wait ${SETTLE}`);
  }
  const piece = standInStrip(at);
  const [x, y, z] = at.map(Math.floor);
  const first = [x + STAND_IN_HALF + 1, y, z];
  const last = [x + STAND_IN_HALF + added, y, z];
  return { piece, first, last, past: `${first.join(" ")} ${last.join(" ")}`,
    longer: `${pos(piece.first)} ${pos([x + STAND_IN_HALF + 1 + added, y + STAND_IN_OVER, z + 0.5])}`,
    spot: onPad(at, STAND_IN_HALF + 0.5 + added + LENGTHENED_PAST, 0) };
}

/**
 * A strip's ends as another owner works them out from its far corner: the other way round, and each coordinate through
 * a sum that leaves some apart from the first owner's in their last bits, printed whole and without an exponent, which
 * a position refuses (a coordinate of 0 comes out 5.55e-17).
 */
function fromFarCorner(piece) {
  const far = [piece.first[0] + 2 * STAND_IN_HALF + 1, piece.first[1], piece.first[2]];
  const whole = (value) => (Math.abs(value) < 1e-6 ? value.toFixed(20) : String(value));
  const worked = (end) => end.map((value) => whole(value + 0.1 + 0.2 - 0.3)).join(",");
  return `${worked(far)} ${worked(piece.first)}`;
}

/**
 * The piece of the switch-dark and take-over steps laid across the section border along x nearest the pad's center,
 * on a patch of the pad's white laid there, the camera over it: the piece as standInStrip has it, the cell just past
 * its east end a block is placed in, as a place and as a fill takes it, every cell either step fills, the piece
 * lengthened over that cell, and the spots past its end and beside it either side of the border.
 */
function borderScene(node, center) {
  const border = Math.round(center[0] / SECTION) * SECTION;
  const at = [border + 0.5, center[1], center[2]];
  layPatch(node, at, PAD_HALF, "white_concrete");
  must(node, `camera at ${pos(over(at, CAMERA_HEIGHT))} look ${pos(at)}; wait ${SETTLE}`);
  const piece = standInStrip(at);
  const [x, y, z] = at.map(Math.floor);
  const pastAt = [x + STAND_IN_HALF + 1, y, z];
  return { ...piece, pastAt, past: `${pastAt.join(" ")} ${pastAt.join(" ")}`,
    span: `${x - STAND_IN_HALF} ${y} ${z} ${pastAt.join(" ")}`,
    longer: `${pos(piece.first)} ${pos([x + STAND_IN_HALF + 2, y + STAND_IN_OVER, z + 0.5])}`,
    spots: { end: onPad(at, STAND_IN_HALF + 1 + JUMP_PAST_END, 0), west: onPad(at, -1, 1), east: onPad(at, 0, 1) } };
}

/** Whether the run's block changes reach the client as the player's own, as a run under Semi Blocking asks. */
function immediately() {
  return RUN.graphics.includes("semiblocking") ? " immediate=on" : "";
}

/**
 * A strip standing in switched dark as a mod switches a run off, DARK_ROUNDS times, given in the first of the script's
 * two groups by key or by index ({@code way}): its blocks set to air on the client and its group cleared in one call,
 * the spots read every frame for DARK_READ_TICKS. Each round: how far a frame passed the strip settled, in luma; the
 * tick from which every frame lies within STILL of the dark; and luminel:watch's frames for the strip (its fade, its
 * blocks, whether the second texture was handed over before it and the shader before it).
 */
function switchDark(node, piece, way) {
  const { spots } = piece;
  const parts = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const corners = piece.cells.split(" ");
  const span = `${corners.slice(0, 3).join(",")} ${corners.slice(3).join(",")}`;
  const read = (steps) => mustAll(node, `${steps}; flicker ${DARK_READ_TICKS}t ${parts} r=${SPOT}`);
  const mean = (rows, spot) => rows.reduce((sum, row) => sum + row[spot], 0) / rows.length;
  const means = (rows) => Object.fromEntries(Object.keys(spots).map((spot) => [spot, mean(rows, spot)]));
  const rounds = [];
  must(node, `luminel:groups ${way}`);
  for (let round = 0; round < DARK_ROUNDS; round++) {
    fillBlocks(node, piece.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
    const lit = means(read(`luminel:light add piece ${piece.ends} color=${JUMP_COLOR} reach=${STRIP_BLOCK_LIGHT} `
      + `facing=0,1,0 standin=on group=a; wait ${STAND_IN_SETTLE}`).at(-1).rows);
    const replies = read(`wait ${round + 1}t; luminel:watch start ${pos(piece.first)}; luminel:light clear ${span} `
      + `group=a${immediately()}`);
    const watched = must(node, "luminel:watch stop").rows ?? [];
    const rows = replies.at(-1).rows;
    const dark = means(read(`server fill ${piece.cells} minecraft:air; wait ${STAND_IN_SETTLE}`).at(-1).rows);
    const over = Math.max(...rows.flatMap((row) => Object.keys(spots).map((spot) => row[spot] - lit[spot])));
    const under = Math.max(...rows.flatMap((row) => Object.keys(spots).map((spot) => dark[spot] - row[spot])));
    const lastOff = rows.findLastIndex((row) => Object.keys(spots).some((spot) => row[spot] > dark[spot] + STILL));
    rounds.push({ lit, dark, over, under, darkBy: (lastOff + 1) * DARK_READ_TICKS / rows.length, frames: rows.length,
      west: rows.map((row) => row.west), east: rows.map((row) => row.east), watched });
  }
  return rounds;
}

/** What switchDark's rounds read, for the check's report. */
function toldDark(rounds) {
  const shown = (value) => value.toFixed(1);
  return rounds.map((round) => `lit ${shown(round.lit.west)}/${shown(round.lit.east)} beside west/east of the border,`
    + ` dark ${shown(round.dark.west)}/${shown(round.dark.east)}, at most ${shown(round.over)} over lit and`
    + ` ${shown(round.under)} under dark, dark from tick ${shown(round.darkBy)} of ${round.frames} frames; beside `
    + round.west.slice(0, DARK_WATCHED).map((west, at) => `${shown(west)}/${shown(round.east[at])}`).join(" ")
    + `; watched ${toldWatched(round.watched)}`).join("; ");
}

/**
 * The first frames luminel:watch recorded for a light: tick, fade, blocks stood in for, second texture, shader, what
 * waited, how far taken over, and held where the frame before drew it where it was drawn before.
 */
function toldWatched(watched) {
  return watched.slice(0, DARK_WATCHED).map((frame) => `${frame.tick}:${Number(frame.fade).toFixed(2)}/`
    + `${frame.stands_in}/${frame.grids}/${frame.shader}/${frame.waiting}/${Number(frame.taken).toFixed(2)}`
    + (frame.held ? "/held" : "")).join(" ");
}

/**
 * The take-over step, TAKE_ROUNDS times each of TAKE_WAYS: the piece standing in over its blocks in the first group,
 * then in one call passed by key to the second group, either lengthened over a light block placed past its east end,
 * with the piece's blocks rebuilt as changed, their states kept, where the way says, or as it lies with its blocks
 * rewritten at another light level and its reach following them where the way says; the spots read every frame for
 * TAKE_READ_TICKS; blocks releveled on the client alone are cleared through the server after their round, so the
 * next round's reach the client. Each round: how far a frame passed the higher of the run settled before and after,
 * and fell under the lower, in luma, and luminel:watch's frames for the piece.
 */
function takeOver(node, scene) {
  const { spots } = scene;
  const parts = Object.entries(spots).map(([name, at]) => `${name}=@${pos(over(at, SURFACE))}`).join(" ");
  const read = (steps, ticks) => mustAll(node, `${steps}; flicker ${ticks}t ${parts} r=${SPOT}`);
  const means = (rows) => Object.fromEntries(Object.keys(spots).map((spot) => [spot,
    rows.reduce((sum, row) => sum + row[spot], 0) / rows.length]));
  const piece = (ends, group, reach = STRIP_BLOCK_LIGHT) => `luminel:light add piece ${ends} color=${JUMP_COLOR} `
    + `reach=${reach} facing=0,1,0 standin=on group=${group}`;
  const rounds = [];
  must(node, "luminel:light clear; luminel:groups key");
  for (const way of TAKE_WAYS) {
    for (let round = 0; round < TAKE_ROUNDS; round++) {
      fillBlocks(node, scene.past, "air");
      fillBlocks(node, scene.cells, `light[level=${STRIP_BLOCK_LIGHT}]`);
      const before = means(read(`${piece(scene.ends, "a")}; wait ${STAND_IN_SETTLE}`, JUMP_BAND_TICKS).at(-1).rows);
      const changes = way.place ? `${piece(scene.longer, "b")} place=${pos(scene.pastAt)} `
        + `placelevel=${STRIP_BLOCK_LIGHT}${way.touch ? " touch=on" : ""}`
        : `${piece(scene.ends, "b", way.reach)} relevel=${way.level}`;
      const replies = read(`wait ${round + 1}t; luminel:watch start ${pos(scene.first)}; ${changes}`
        + immediately(), TAKE_READ_TICKS);
      const watched = must(node, "luminel:watch stop").rows ?? [];
      const rows = replies.at(-1).rows;
      if (way.place) {
        fillBlocks(node, scene.past, `light[level=${STRIP_BLOCK_LIGHT}]`);
      }
      const after = means(read(`wait ${STAND_IN_SETTLE}`, JUMP_BAND_TICKS).at(-1).rows);
      if (!way.place) {
        fillBlocks(node, scene.cells, "air");
      }
      const off = (row, spot) => [row[spot] - Math.max(before[spot], after[spot]),
        Math.min(before[spot], after[spot]) - row[spot]];
      const overs = rows.flatMap((row) => Object.keys(spots).map((spot) => off(row, spot)));
      rounds.push({ way: way.name, before, after, over: Math.max(...overs.map(([over]) => over)),
        under: Math.max(...overs.map(([, under]) => under)), frames: rows.length,
        west: rows.map((row) => row.west), east: rows.map((row) => row.east), watched });
      must(node, `luminel:light clear; wait ${SETTLE}`);
    }
  }
  fillBlocks(node, scene.past, "air");
  return rounds;
}

/** What takeOver's rounds read, for the check's report. */
function toldTaken(rounds) {
  const shown = (value) => value.toFixed(1);
  return rounds.map((round) => `${round.way}: before ${shown(round.before.west)}/${shown(round.before.east)}, after `
    + `${shown(round.after.west)}/${shown(round.after.east)} beside west/east of the border, at most `
    + `${shown(round.over)} over and ${shown(round.under)} under in ${round.frames} frames; beside `
    + round.west.slice(0, DARK_WATCHED).map((west, at) => `${shown(west)}/${shown(round.east[at])}`).join(" ")
    + `; watched ${toldWatched(round.watched)}`).join("; ");
}

/**
 * How far each frame luminel:watch recorded was handed its light from one color to another, by its red, and whether
 * it eased as easing has it: each part-way frame as far on as its partial tick, none further back than the one before,
 * the last at the color set.
 */
function easedBetween(rows, from, to) {
  const [fromRed, toRed] = [channels(from).r, channels(to).r];
  const shares = rows.map((row) => ({ share: (fromRed - channels(row.color).r) / (fromRed - toRed),
    partial: Number(row.partial) }));
  const partWay = shares.filter(({ share }) => share > PART_WAY[0] && share < PART_WAY[1]);
  const held = shares.length > 0 && shares.at(-1).share === 1
    && partWay.every(({ share, partial }) => Math.abs(share - partial) <= EASED_WITHIN)
    && shares.every((frame, index) => index === 0 || frame.share >= shares[index - 1].share);
  return { frames: shares.length, partWay: partWay.length, held, shares };
}

/**
 * How the frames luminel:watch recorded were drawn, each by the shader the next one names: those the strip faded in at
 * by the stand-in shader's fading variant, and those it was whole at by the stand-in shader, with how many were not.
 * Fading is the watch's own flag, as the backend judges it: the printed fade is rounded, so 0.996 reads as 1.
 */
function shadersBy(watched) {
  const drawn = watched.slice(0, -1).map((frame, at) => ({ at, fading: frame.fading, by: watched[at + 1].shader,
    passes: watched[at + 1].lit - frame.lit, fade: frame.fade, lights: frame.lights, tick: frame.tick }));
  const fading = drawn.filter((frame) => frame.fading);
  const settled = drawn.filter((frame) => !frame.fading);
  const amiss = [...fading.filter((frame) => frame.by !== "stand-in fading"),
    ...settled.filter((frame) => frame.by !== "stand-in")];
  return { fading: fading.length, fadingAmiss: fading.filter((frame) => frame.by !== "stand-in fading").length,
    settled: settled.length, settledAmiss: settled.filter((frame) => frame.by !== "stand-in").length,
    amissBy: [...new Set(amiss.map((frame) => frame.by))].join("/"),
    amiss: amiss.map((frame) => `frame ${frame.at} of ${drawn.length} at tick ${frame.tick}, fade `
      + `${Number(frame.fade).toFixed(3)}, ${frame.lights} lights, by ${frame.by}, ${frame.passes} passes`)
      .join(", ") };
}

/**
 * Draws a moonlit frame with no light standing in by the sky path and by the stand-in shader, on the pad and on the
 * wall, at full and at half the resolution: the sky path's frames move no pixel further from the stand-in shader's
 * than either's move from frame to frame, and each shader is the one the status names.
 */
function checkSkyPath(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const pillar = `${x} ${y} ${z} ${x} ${y + SKY_PATH_PILLAR - 1} ${z}`;
  const scene = wallGradient(center);
  try {
    fillBlocks(node, pillar, "white_concrete");
    const unlit = skyPathPicture(node, "auto");
    must(node, `luminel:light add red ${pos(over(onPad(center, -2, -1), LIGHT_HEIGHT))} color=ff3030 reach=6; `
      + `luminel:light add blue ${pos(over(onPad(center, 2, 1), LIGHT_HEIGHT))} color=3050ff reach=6; `
      + `luminel:light add green ${pos(over(onPad(center, -1.5, 2.5), SURFACE * 3))} `
      + `${pos(over(onPad(center, 1.5, 2.5), SURFACE * 3))} color=30ff60 reach=6 facing=0,1,0; `
      + `luminel:light add spot ${pos(over(onPad(center, 0, -2.5), 3))} color=ffffff reach=8 aim=0,-1,0 `
      + "cone=20,40");
    skyPathJudged(node, "on the pad round a pillar", unlit);
    send(node, "?luminel:light clear");
    send(node, `?server fill ${pillar} minecraft:air`);
    faceTheWall(node, center);
    const dark = skyPathPicture(node, "auto");
    must(node, `luminel:light add gradient ${scene.ends} color=${WALL_GRADIENT_RED} endcolor=${WALL_GRADIENT_BLUE} `
      + `reach=${STRIP_BLOCK_LIGHT} facing=0,1,0`);
    skyPathJudged(node, "on the wall the gradient's run lights", dark);
  } finally {
    send(node, "?luminel:light clear; ?luminel:skypath auto; ?luminel:detail auto");
    send(node, `?server fill ${pillar} minecraft:air; ?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

/** The middle of the frame shown once the sky path is set so and the picture has settled, and the status's shader. */
function skyPathPicture(node, setting) {
  const { file } = must(node, `luminel:skypath ${setting}; wait ${SETTLE}; screenshot 1280 hud=off `
    + `crop=${SKY_PATH_CROP}`);
  return { picture: readPicture(file), shader: must(node, "luminel:status").shader };
}

/**
 * Reads the frame as lit now by the stand-in shader and the sky path in turn, at full and at half the resolution, and
 * holds the sky path to the stand-in shader's frames: no pixel that holds still in each shader's frames may differ from
 * one shader to the other, and most must hold still; unlit, the frame without the lights.
 */
function skyPathJudged(node, scene, unlit) {
  for (const detail of ["full", "half"]) {
    send(node, detailStep(detail));
    const frames = { standin: [], auto: [] };
    for (let at = 0; at < SKY_PATH_READS; at++) {
      frames.standin.push(skyPathPicture(node, "standin"));
      frames.auto.push(skyPathPicture(node, "auto"));
    }
    const pictures = (setting) => frames[setting].map((frame) => frame.picture);
    const compared = stillApart(pictures("standin"), pictures("auto"));
    const lit = litShare(unlit.picture, pictures("auto")[0]);
    const shaders = [...new Set(frames.standin.map((frame) => frame.shader))].join("/") + " against "
      + [...new Set(frames.auto.map((frame) => frame.shader))].join("/");
    const held = shaders === "stand-in against sky" && compared.apart === 0 && compared.still >= SKY_PATH_STILL
      && lit >= SKY_PATH_LIT_SHARE;
    expect(held, `${scene}, at ${detail} resolution, the sky path draws the moonlit frame`
      + " as the stand-in shader did, pixel by pixel",
    `${shaders}; of the ${(compared.still * 100).toFixed(1)}% of pixels holding still in both shaders' frames, `
      + `${compared.apart} differ from one shader to the other, by ${compared.most} at most; the lights move `
      + `${(lit * 100).toFixed(0)}% of ${compared.width} by ${compared.height}`);
  }
}

/** The largest step of a spot's reading from one tick to the next in any channel, over the rows it was seen in. */
function largestStep(rows, spot) {
  const seen = rows.map((row) => row[spot]).filter((region) => region && Number.isFinite(region.r));
  return Math.max(0, ...seen.slice(1).flatMap((region, at) => ["r", "g", "b"].map((channel) =>
    Math.abs(region[channel] - seen[at][channel]))));
}

/**
 * Walks the camera east out of a box shutting the sky out of the game light's whole window round it, past a light
 * inside and one outside: as the window takes in the sky's light the sky starts to yield, which must change no lit
 * spot on screen at once, and outside, the moon yielding to the light, every frame must yield alike.
 */
function checkMoonGate(node, start) {
  const scene = gateScene(start);
  const [x, y, z] = scene.camera;
  const floor = scene.floor;
  const inside = [x + GATE_INSIDE[0], floor, z + GATE_INSIDE[1]];
  const outside = [scene.east + GATE_OUTSIDE + 0.5, floor, z];
  const lightAt = (spot) => pos(over(spot, LIGHT_HEIGHT));
  const walk = (from, to, spot) => {
    const ticks = Math.round((to[0] - from[0]) / WALK_STEP);
    const replies = mustAll(node, `camera move ${pos(to)} look ${pos(outside)} over ${ticks}t background; sample `
      + `pixels spot=@${pos(over(spot, SURFACE))} r=${SPOT} every 1t x${ticks}; camera wait`,
    REPLY_SECONDS + ticks / TICKS_A_SECOND);
    return replies.at(-2).rows ?? [];
  };
  try {
    shutTheSky(node, scene);
    must(node, `luminel:light add gate-in ${lightAt(inside)} color=ff3030 reach=${GATE_REACH}; `
      + `luminel:light add gate-out ${lightAt(outside)} color=ff3030 reach=${GATE_REACH}; `
      + `camera at ${pos(scene.camera)} look ${pos(outside)}`);
    const gate = untilDark(node);
    const flipAt = [x + GATE_FLIP_WALK, y, z];
    const flipping = walk(scene.camera, flipAt, inside);
    const flipped = must(node, "luminel:status").moon_yield;
    const out = walk(flipAt, [scene.east + GATE_WALK_PAST + 0.5, y, z], outside)
      .filter((row) => row.camera && row.camera[0] > scene.east + 1);
    const spot = { spot: over(outside, SURFACE) };
    const [yielded, whole] = ["on", "off"].map((setting) =>
      readPoints(node, `luminel:moonyield ${setting}`, spot, SPOT).spot);
    send(node, "?luminel:moonyield on");
    const [stepIn, stepOut] = [largestStep(flipping, "spot"), largestStep(out, "spot")];
    const held = gate.startsWith("no sky") && flipped.startsWith("on") && stepIn <= GATE_STEP && out.length > 0
      && stepOut <= GATE_STEP && whole.b - yielded.b >= GATE_STEP;
    expect(held, "walked out of a box shutting the sky from the game light's whole window, the sky starts to yield as"
      + " the window takes it in, changing no lit spot on screen at once, and outside every frame yields",
    `the sky's yield ${gate} in the box, ${flipped} ${GATE_FLIP_WALK} blocks on; a lit spot inside steps `
      + `${stepIn.toFixed(1)} a tick at most over ${flipping.length} ticks, one outside ${stepOut.toFixed(1)} over `
      + `${out.length}, its blue ${Math.round(yielded.b)} against ${Math.round(whole.b)} with the moon's light whole`);
  } finally {
    send(node, "?luminel:light remove gate-in; ?luminel:light remove gate-out");
    letTheSkyIn(node, scene);
    send(node, `?server tp @p ${start.join(" ")}`);
  }
}

export const CHECKS = [
  { name: "stand-in", needs: ["drawing", "stand-ins"], run: checkStandIn,
    about: "a light standing in for its blocks' game light shows in its own color, not pale over their warm white" },
  { name: "stand-in-warm", needs: ["drawing", "stand-ins"], moonWhole: true, run: checkStandInWarm,
    about: "a warm-white light standing in for its blocks' game light reads as warm as that light did" },
  { name: "stand-in-fade", needs: ["drawing", "stand-ins"], run: checkStandInFade,
    about: "a removed stand-in light gives its blocks' warm game light back as it fades, not at once" },
  { name: "stand-in-facing", needs: ["drawing", "stand-ins"], run: checkStandInFacing,
    about: "the wall behind a facing light standing in for its blocks reads the light's color smoothly, no streaks" },
  { name: "stand-in-graze", needs: ["drawing", "stand-ins"], run: checkStandInGraze,
    about: "the wall a dim strip standing in for its blocks only grazes reads the strip's hue, none of it left warm" },
  { name: "stand-in-dim", needs: ["drawing", "stand-ins"], run: checkStandInDim,
    about: "a light standing in, dimmed by color or intensity, gives its blocks' light back as much dimmer" },
  { name: "stand-in-share", needs: ["drawing", "stand-ins"], run: checkStandInShare,
    about: "lights parting their blocks' light by their shares read as one light standing in for it whole" },
  { name: "stand-in-box", needs: ["drawing", "stand-ins"], run: checkStandInBox,
    about: "a light given a strip's blocks as its box stands in for all of them and recolors beside the far end" },
  { name: "stand-in-own-face", needs: ["drawing", "stand-ins"], run: checkStandInOwnFace,
    about: "the face of the block a light standing in lies in keeps the game's light, however thin, however dim" },
  { name: "stand-in-joints", needs: ["drawing", "stand-ins"], run: checkStandInJoints,
    about: "a strip's own thin blocks keep the game's light across the joints between them, where two pieces meet, at"
      + " a run's ends and under a piece running diagonally, the pad beside them taking the light" },
  { name: "stand-in-edge", needs: ["drawing", "own-normals", "stand-ins"], run: checkStandInEdge,
    about: "no pixel where a strip's thin blocks meet the pad, seen at a slant, reads brighter than both neighbors"
      + " across, at full and at half resolution" },
  { name: "stand-in-item", needs: ["drawing", "stand-ins"], run: checkStandInItem,
    about: "an item in a frame under a light standing in takes it as the wall beside it does, no darker under white" },
  { name: "stand-in-glow-text", needs: ["drawing", "stand-ins"], run: checkStandInGlowText,
    about: "a sign's glowing text beside a light standing in keeps its full-bright light, however dim the light" },
  { name: "stand-in-still", needs: ["drawing", "stand-ins"], run: checkStandInStill,
    about: "squares drawn full-bright, glowing text and the pad beside a light standing in hold as still from frame to"
      + " frame as their twins without it, under the same flicker of the game's block light, placed once or set again"
      + " each tick" },
  { name: "dim-room", needs: ["drawing", "own-shading"], run: checkDimRoom,
    about: "a dim room's blackstone keeps its texture under a strip, and reads no brighter the dimmer the room" },
  { name: "stone-by-strip", needs: ["drawing", "stand-ins"], run: checkStoneByStrip,
    about: "stone right by a strip standing in keeps its texture, lit in the strip's red" },
  { name: "entity-by-strip", needs: ["drawing", "stand-ins"], run: checkEntityByStrip,
    about: "an entity right by a strip keeps its texture, lit in the strip's red" },
  { name: "own-glow", needs: ["drawing", "stand-ins"], run: checkOwnGlow,
    about: "a glowing block's light standing in leaves the block's own faces as the game lights them" },
  { name: "stand-in-provenance", needs: ["drawing", "stand-ins", "shadows"], run: checkStandInProvenance,
    about: "where their game light is left, a surface takes the hue of the nearer run's blocks, not the runs' mix" },
  { name: "hall", needs: ["drawing", "stand-ins"], run: checkHall,
    about: "a hall's floor takes a lamp row's hue wherever its blocks' game light is left, no warm band before the"
      + " dark" },
  { name: "gradient-stands-in", needs: ["drawing", "stand-ins"], run: checkGradientStandsIn,
    about: "a strip whose color runs, standing in, turns its blocks' light to the color by each part of it, a"
      + " chase's dark tail as a dark strip would" },
  { name: "wall-gradient", needs: ["drawing", "stand-ins"], run: checkWallGradient,
    about: "a strip running red to blue, standing in, adds to a wall by each end the light of its nearest point,"
      + " shut in from the moon and under it, where the moon's light yields to it" },
  { name: "stand-in-jump", needs: ["drawing", "stand-ins"], run: checkStandInJump,
    about: "back from a jump, as a teleport, the pad by a strip standing in reads as settled once it has faded in,"
      + " never paler nor robbed of the moon's blue, nor redder while it fades in" },
  { name: "stand-in-handover", needs: ["drawing", "stand-ins", "after-lights"], run: checkStandInHandover,
    about: "a mod's glow given way to a strip standing in as it is shown keeps the spot between the two as the strip"
      + " fades, never dipping under both" },
  { name: "stand-in-relit", needs: ["drawing", "stand-ins"], run: checkStandInRelit,
    about: "a lamp standing in switched back on, its strip placed before its blocks reach the client, reads no brighter"
      + " than its blocks' own light and the strip settled, frame by frame" },
  { name: "stand-in-replaced", needs: ["drawing", "stand-ins"], run: checkStandInReplaced,
    about: "a light standing in replaced by an equal one in the same tick reads as one settled, frame by frame, and"
      + " replaced by one of another color eases from the first's color to its own over the tick" },
  { name: "stand-in-keyed", needs: ["drawing", "stand-ins"], run: checkStandInKeyed,
    about: "a light standing in passed between groups in a tick by key, or by place from the far corner the other way"
      + " round, reads as one settled, frame by frame, where passed by index into a group listing another light after"
      + " it the lights cross; across a section border,"
      + " switched dark with its blocks in a tick, by key or by index, it reads between lit and dark, and taken over by"
      + " key as a block is placed beside it, between the run before and after, frame by frame either side" },
  { name: "stand-in-lengthened", needs: ["drawing", "stand-ins"], run: checkStandInLengthened,
    about: "a run's light standing in lengthened over a block placed in the same tick, by key, in its own group or by"
      + " its handle, over two, or across a section border, or shortened off one put out, reads between the run before"
      + " and after just past the longer end, frame by frame" },
  { name: "moon-gate", needs: ["drawing", "stand-ins"], run: checkMoonGate,
    about: "walked out of a box shutting the sky from the game light's window, the sky's yield starts with no lit spot"
      + " changing at once, and every frame outside yields alike" },
  { name: "stand-in-first", needs: ["drawing", "stand-ins"], run: checkStandInFirst,
    about: "a light standing in never lights its own block's faces, from the first frame it is placed" },
  { name: "sky-path", needs: ["drawing", "stand-ins"], run: checkSkyPath,
    about: "a moonlit frame with no light standing in, drawn by the sky path, reads as the stand-in shader drew it,"
      + " pixel by pixel" },
];
