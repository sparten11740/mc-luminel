// The checks of lights among walls: two lights in a closed room, a wall's shadow, lights on a wall or in a block, lamps
// set in a floor or a wall, light through stained glass, beside it and standing in behind it, and past slabs, stairs,
// doors and trapdoors.
import { must, mustAll, send } from "../blockpilot.mjs";
import { VANILLA_PACK } from "./light-files.mjs";
import {
  addLight, apart, buildRoom, CAMERA_HEIGHT, change, faceTheWall, fillBlocks, holds, layPad, LIGHT_HEIGHT,
  LIGHT_REACH, litShare, LIT, onPad, over, photograph, pos, read, readPicture, readPoints, readPointsSteady,
  ROOM_CAMERA_HEIGHT, ROOM_HALF, SETTLE, SPOT, STILL, stillApart, SURFACE, tint, volumesAtWork, wallBlocks, WALL_EAST,
  WALL_HALF, WALL_HIGH,
} from "./pad.mjs";
import { expect, RUN, skip } from "./run.mjs";

// The room's red light west of its center and blue east, beyond each other's reach, their reach, short of the pad's
// lights' so the room holds a spot past both, and its control spot south, past both reaches yet on the floor, in
// blocks.
const ROOM_LIGHT_OFF = 3;
const ROOM_REACH = 5;
const ROOM_CONTROL_OFF = 4;
// The light beside the wall, over the pad's center half a block from its face: its reach, and how far west and east of
// it the spots either side of the wall lie, in blocks.
const WALL_REACH = 16;
const WALL_SPOT_OFF = 2.5;
// The least the spot east of the wall rises with nothing stopping the light: it reads dimmer than the western spot at
// the same distance (+34 against +75 on 1.21.11 NeoForge, with or without the grid), so it is held below LIT: 20 before
// the falloff of 19 November times the share of its strength the light keeps there (0.78 at reach 16 of reach 6).
const EAST_LIT = 15;
// A strip on the wall's western face, facing out: its height over the pad, half length and reach, in blocks.
const STRIP_HEIGHT = 2;
const STRIP_HALF = 2;
const MOUNTED_REACH = 8;
// A lamp block of white concrete with a light inside: how far west of the center it stands, and the spot beside it
// east of its center, in blocks.
const LAMP_WEST = 3;
const LAMP_SPOT_EAST = 1;
// Lamps set among blocks, lit by the built-in pack, west of the start: the floor's north-west block so far from the
// corner of the start's section, x and z, and from its feet, y; a floor of sea lanterns so many blocks square, a wall
// of them along its east edge so high, and a stone wall along its north edge so high, its face read so far along and
// up from cameras placed and aimed from the floor's corner. The player stands so far from that corner.
const LAMPS_CORNER = [-64, -1, -16];
const LAMP_FLOOR = 32;
const LAMP_WALL_HIGH = 4;
const STONE_HIGH = 5;
const LAMP_FACE_ALONG = [1, 5, 9, 13, 17, 21, 25, 29];
const LAMP_FACE_UP = [1.5, 2.5, 3.5, 4.5];
// The first camera is at a player's eye height over the floor: 1.62 over the floor's top, which is 1 over the corner.
const FACE_CAMERAS = [["lamp-floor-17", [-17, 2.62, 16], [16, 1, 16], "along the floor from 17 blocks off"],
  ["lamp-beside-20", [-20, 4, 10], [10, 2, 0], "from 20 blocks off beside it"]];
const LAMPS_STAND = [-24, 1, 16];
// How far a sea lantern's light reaches: the pack lists no reach for it, so it follows the block's light level, 15.
// Spots on the stone wall further than this from the wall of lamps get light from the floor only.
const LANTERN_REACH = 15;
// A glowstone so far from the floor's corner in a stone wall a block thick, so long either side; the ground before it
// read so far along and out, from a camera placed and aimed from the glowstone.
const LONE_LAMP = [-40, 2, -24];
const LONE_WALL_HALF = 4;
const LONE_ALONG = [-2, 0, 2];
const LONE_OUT = [1, 2, 3];
const LONE_CAMERA = [[0.5, 2, 9], [0.5, -0.5, 2]];
// Two rooms so far south of the floor, so wide and deep inside, either side of a wall of sea lanterns two thick, seen
// from so high over the wall; the room behind read so far along and out from so high over its middle.
const ROOMS_SOUTH = 48;
const ROOM_INSIDE = 7;
const ROOM_SPOTS_ALONG = [-2, 0, 2];
const ROOM_SPOTS_OUT = [0, 2, 4];
const ROOMS_CAMERA_HIGH = 24;
const BEHIND_CAMERA_HIGH = 20;
// How many times the lamps' lights are looked at, a second apart, before they must have settled.
const LAMP_LOOKS = 60;
// How long the pack's lights take to come or go.
const PACK_TURN = "40t";
// Glass: the wall's blocks, the white light hung where `walls` hangs its own; how much redder than the open pad the
// spot past red glass reads (10 before the falloff of 19 November, times the light's share there as EAST_LIT) and the
// share of the open pad's rise in red it keeps; the share of every channel's rise clear glass keeps; the windows
// photographed and the camera east of the wall, its place from the pad's center.
const RED_GLASS = "red_stained_glass";
const RED_PANE = "red_stained_glass_pane";
const GLASS_REDDER = 8;
const GLASS_KEEPS_RED = 0.7;
const CLEAR_KEEPS = 0.9;
const WINDOWS = ["red", "blue", "green"];
const WINDOW_CAMERA = [7, 4, -5];
// A white strip lying on the glass's western face, facing west, as on a window's room side: its height over the pad,
// half length and reach, and how far west of it the pad is read, in blocks; a pane's face lies so far into its block.
// Each red wall is held to the clear one of its shape, which tints nothing, and that must light the pad by LIT.
const ON_GLASS_HIGH = 1.5;
const ON_GLASS_HALF = 2;
const ON_GLASS_REACH = 12;
const ON_GLASS_SPOTS = [0.4, 2.5];
const PANE_FACE = 7 / 16;
const ON_GLASS_WALLS = [[RED_GLASS, "glass", 0], [RED_PANE, "glass_pane", PANE_FACE]];
// A white light standing in for a light block in its block, west of red panes: the block's level, and the most the
// pad may read warmer (green over blue) past the pane or before it than under the same light with no block, 0-255.
const STAND_IN_GLASS_LEVEL = 12;
const WARM_LEFT = 8;
// A cool white light, blue its brightest channel, standing in for such a block west of a wall of red glass, with a
// doorway through the wall, a block wide and as high, in line with it, and the spots read past it along its
// line, from its center and how far round, in blocks: each must keep the hue it has through the same doorway in clear
// glass, its redness and blueness within STILL, and its blue raised over the block's light alone by DOORWAY_BLUER,
// 0-255, as the light turns that light to its hue (20 before the falloff of 19 November, times the share of its
// strength a light keeps at the nearest spot, 0.68 at reach 16 of reach 6); with the doorway shut the red glass reddens
// those from DOORWAY_PAST_WALL on by GLASS_REDDER, where the camera sees the pad past the wall's top and not the glass.
const DOORWAY_COLOR = "e8f0ff";
const DOORWAY_BLUER = 14;
const DOORWAY_SPOTS = [1.75, 2, 2.25, 2.5, 2.75, 3, 3.25, 3.5, 3.75, 4, 4.25];
const DOORWAY_SPOT = 0.06;
const DOORWAY_PAST_WALL = 2.25;
// The glass placed and broken by the lit light, and how long each stands, in ticks; the strip standing in lies a
// sixteenth of a block off the wall's face, over light blocks of this level in its cells.
const BLINK_BLOCKS = [RED_GLASS, "air", RED_PANE, "air"];
const BLINK_TICKS = 10;
const BLINK_STRIP_OFF = 1 / 16;
const BLINK_STRIP_LEVEL = 12;
// Partial blocks: a closed room of white concrete on the pad under an open room, the ceiling between them of bottom
// slabs, stairs, full blocks, or slabs round a closed trapdoor: the rooms' inner half width, the ceiling's layer over
// the pad, the red light under it and its reach; the spot on the upper room's west wall, how high over the pad, and
// those on the lower room's, so far under the ceiling, read from cameras so far east of the pad's center and so high;
// a block against the lower room's west wall under its spots, so high, which keeps the light's clear box off that
// wall, and one a block east of the wall and north of them, so high, whose shadow beside them marks their blocks as
// shadowed, so they read the light's volume; a light lying on a slab, on a closed trapdoor, and on a full block, and
// one a 32nd under the trapdoor; in blocks.
const PART_HALF = 2;
const PART_CEILING = 3;
const PART_LIGHT_HIGH = 2;
const PART_REACH = 16;
const PART_ABOVE = 3.7;
const PART_UNDER_CEILING = [0.1, 0.3, 0.6];
const PART_BELOW = PART_CEILING - PART_UNDER_CEILING[0];
const PART_CAMERA_EAST = 2;
const PART_CAMERAS = { above: 5.5, below: 1.3 };
const PART_POST_HIGH = 1;
const PART_BEAM_HIGH = 2;
const PART_ON_SLAB = 3.55;
const PART_ON_TRAPDOOR = PART_CEILING + 3 / 16 + 0.05;
// The radius the wall is read over under the trapdoors, in blocks: short of the ceiling, so no spot takes in the room
// over it seen through the trapdoors' holes.
const PART_UNDER_HOLES = 0.08;
const PART_ON_FULL = 4.05;
const PART_UNDER_HATCH = PART_CEILING - 1 / 32;
const CEILINGS = { slabs: "smooth_quartz_slab[type=bottom]", stairs: "smooth_quartz_stairs[facing=east,half=bottom]",
  full: "white_concrete" };
const HATCH = "oak_trapdoor[facing=north,half=bottom,open=false]";
// A door in the wall east of the pad's center, its plate along the wall's west face, the light so far west of that face
// and so high, the spot so far east of the wall's other face, one on the pad within the door's block so far east of
// the west face, past the plate, and the camera so far east of the east face and so high, as the wall hides the pad by
// it from over the pad's center; the light block a light standing in there stands in for, how long its light without
// that block may take to be worked out, and the least it must redden what the game's light leaves past the closed door
// over that light alone, 0-255; in blocks.
const DOOR_LIGHT_WEST = 0.5;
const DOOR_LIGHT_HIGH = 1.8;
const DOOR_SPOT_EAST = 0.75;
const DOOR_SPOT_WITHIN = 0.3;
// The spot within the closed door's block so wide; with the door open, the pad read at these places off its block's
// east face, so far south of the block's north edge, along which the open door's plate lies, each spot so wide, where
// a seam is the step across the face less the slope either side of it; in blocks.
const DOOR_WITHIN_SPOT = 0.08;
const DOOR_SEAM_OFF = [-0.18, -0.06, 0.06, 0.18];
const DOOR_SEAM_ALONG = 0.24;
const DOOR_SEAM_SPOT = 0.03;
const DOOR_CAMERA = [4, 3];
const DOOR_LEVEL = 12;
const DOOR_STAND_IN_SETTLE = "80t";
const DOOR_REDDER = 10;
// A strip lying a 32nd over a row of rails, facing up and standing in, so far west of the pad's center, its half length
// and reach, and the spots beside it, so far east of it; and leaves, which stop a player but not light, so far west of
// it, a light hung so high over the strip's middle, and the spot past the leaves, so far west, in blocks.
const RAILS_WEST = 4;
const RAILS_HALF = 2.5;
const RAILS_REACH = 16;
const RAILS_SPOTS = [0.9, 1.4];
const LEAVES = "oak_leaves[persistent=true]";
const LEAVES_WEST = 1;
const OVER_LEAVES = 1.5;
const PAST_LEAVES = 2.4;
// Tops beside a light: a row of bottom slabs east from the pad's center, and stairs climbing east, each block a block
// higher; how many blocks, the light's place north of the row's middle, east of the pad's center and over the pad,
// and the spot's radius on a stair's half-block tread, in blocks.
const TREAD_SLABS = 5;
const TREAD_SLAB_LIGHT = [2, 2, -1.5];
const TREAD_STAIRS = 3;
const TREAD_STAIR_LIGHT = [1, 3.5, -1.5];
const TREAD_SPOT = 0.12;
// Floors beside a wall: snow one, four and seven layers deep, bottom slabs, dirt paths and closed bottom trapdoors on
// the pad west of the `walls` wall, so far west of it, each with how high its top lies; the red light so far west of
// the wall's face and so high, and the face read so far over each floor's top, each spot so wide, in blocks.
const FLOORS = [["snow[layers=1]", 2 / 16], ["snow[layers=4]", 8 / 16], ["snow[layers=7]", 14 / 16],
  ["smooth_quartz_slab[type=bottom]", 8 / 16], ["dirt_path", 15 / 16],
  ["oak_trapdoor[facing=north,half=bottom,open=false]", 3 / 16]];
const FLOOR_WEST = 3;
const FLOOR_LIGHT = [2, 1.5];
const OVER_FLOOR = [0.1, 0.25, 0.4];
const FLOOR_SPOT = 0.05;
// Low steps: a row of each block, so long either side of the pad's center, a red strip facing every way so far west of
// the row's west face and so high, under a slab's top, its reach and intensity; the pad read so far east of the row's
// east face, and once so far west of its west face, each spot so wide; the camera so far east of the row's east face
// and so high; the most a slab row may raise each spot past it, as a share of what it raises with shadows off, a
// byte more for the picture's rounding: the known limit, a band behind a step lower than the cell a place is read in
// a little over the level 2cce437 holds, which counting the slab's cell whole passes; in blocks.
const STEPS = ["white_concrete", "smooth_quartz_slab[type=bottom]", "snow[layers=7]", "dirt_path"];
const STEP_HALF = 2;
const STEP_LIGHT = [0.5, 0.45];
const STEP_REACH = 12;
const STEP_INTENSITY = 5;
const STEP_PAST = [0.05, 0.15, 0.3, 0.45, 0.8];
const STEP_BEFORE = 1.5;
const STEP_SPOT = 0.04;
const STEP_CAMERA = [0.5, 6];
const STEP_BAND = [0.35, 0.27, 0.15, 0.06, 0];
// A shelf: bottom slabs one deep against the `walls` wall, so high, and a red strip facing up a 32nd over the pad so
// far west of the wall's face, so long; the wall under the shelf read at these heights and these places along it, each
// spot so wide, from a camera so far west of the face and so high; the most the light the shelf leaves on it may
// differ from what it leaves with the shelf taken away, 0-255; in blocks.
const SHELF_HIGH = 2;
const SHELF_LIGHT_WEST = 2;
const SHELF_LIGHT_HALF = 2.5;
const SHELF_HEIGHTS = [1.55, 1.65, 1.75, 1.85, 1.95];
const SHELF_ALONG = [-0.4, -0.2, 0, 0.2, 0.4];
const SHELF_SPOT = 0.03;
const SHELF_CAMERA = [3, 1.2];
const SHELF_SAME = 3;
// The shelf's end against a side wall of a block of one model, its texture alike on every block where stone's turns by
// the block's place, so the spots read the same wherever the pad lies; the shelf running so far north of the pad's
// center to it, a red light so far west of the shelf's face, so high, under its top, and so far north of the pad's
// center; the side wall read so far under the shelf at these places off the shelf's face, west of it negative, each
// spot so wide, from a camera so far north of the side wall and so high; the most the read may step across the face
// beyond its slope either side, as a share of what it reads under the shelf, and a byte: the known limit, a cell
// reached only round a corner, a little over the level the reach holds; in blocks.
const SHELF_END_WALL = "light_gray_concrete";
const SHELF_END_NORTH = 3;
const SHELF_END_LIGHT = [1.5, 1.3, 1.5];
const SHELF_END_UNDER = 0.05;
const SHELF_END_OFF = [-0.18, -0.06, 0.06, 0.18];
const SHELF_END_SPOT = 0.03;
const SHELF_END_CAMERA = [2.5, 1.8];
const SHELF_END_STEP = 0.18;
// How far a share of the light with shadows off read in game may lie from what the volume mirror (VisibilityVolumeTest)
// predicts for its place: the pad 0.2 behind a lectern read 0.78 to 0.79 on 26.3, 1.21.11 and 1.21.1 against its
// 0.773, and a floor 0.45 behind one 0.97 against 0.965. Shares read alike may lie as far apart, and a byte of their
// readings more for the picture's rounding.
const PREDICTED_WITHIN = 0.03;
// A lectern facing east lit by a red strip facing up a 32nd over the pad, in turn in the block east, north and south of
// it, along it; the face of its post towards the strip read at these heights over the pad and places along it, each
// spot so wide, from a camera so far out from the lectern's middle and so high; the post's half width; the share of
// what the post takes with shadows off the mirror predicts on each side, all of it, its side toward the strip seeing
// the strip whole over the base; in blocks.
const LECTERN_LIT_SIDES = { east: [1, 0], north: [0, -1], south: [0, 1] };
const LECTERN_LIT_SPOTS = [[0.35, 0.4], [0.5, 0.4], [0.65, 0.4], [0.35, 0.6], [0.5, 0.6], [0.65, 0.6]];
const LECTERN_LIT_SPOT = 0.03;
const LECTERN_LIT_CAMERA = [2, 0.5];
const LECTERN_POST_HALF = 4 / 16;
// A lectern turned to each facing, the axis it faces along (x as [1, 0], z as [0, 1]), lit by a red strip facing down,
// a block across, so high over the pad, over the block on either side of it along that axis, in turn; the pad read so
// near and so far past the lectern on the other side, from a camera so high over the lectern, and the top of its base
// so far in from its edge on the lit side, from a camera so far out and so high; each spot so wide; the share of the
// light with shadows off the mirror predicts for the near spot, where the read takes the lectern's cell by its side
// behind the post, which sees none of the strip, three tenths of the filter's weight times its open share against the
// lit cell beyond, (1 - 0.3) / (1 - 0.3 + 0.3 * 0.686); and for the far spot, past the lectern's cell, and the base's
// lit edge, all of it; the mirror reads every way alike, the lectern's shape the same whichever way it faces; in
// blocks.
const BEHIND_FACINGS = { north: [0, 1], east: [1, 0], south: [0, 1], west: [1, 0] };
const BEHIND_HIGH = 3 - 1 / 32;
const BEHIND_NEAR = 0.2;
const BEHIND_FAR = 0.6;
const BEHIND_CAMERA = 10;
const BEHIND_EDGE = 0.05;
const BEHIND_EDGE_CAMERA = [2.5, 0.6];
const BEHIND_SPOT = 0.04;
const BEHIND_NEAR_PREDICTED = 0.773;
// The most share the near spot may take: between the prediction and the lightest fault, every build that lost the
// post's shadow reading 0.95 or more (fcdbf1b 0.95, ef56ef1 1.00 lit from the north). Its least is the prediction less
// PREDICTED_WITHIN, against a shadow darkened past the mirror. The game reads 0.78 to 0.79, steadily 0.01 to 0.02 over
// the prediction, for no cause known: the mirror reads the shader's own bytes, and near a wrapping cell the shader
// weighs the cells itself in floats rather than by the texture's filter.
const BEHIND_NEAR_MOST = 0.85;
const BEHIND_LIT_PREDICTED = 1;
const LECTERN_LIT_PREDICTED = 1;
// Mirrors: outer corners of stairs either side of the pad's center, so far east of it and so far north and south, a
// block so far east, so high and so far north and south whose shadow edge falls beside each, a light on the plane
// between them so far east and so high, the pad read beside each at these places east of the pad's center, so far
// into its block's span; a lectern so far east, facing east so that its model is its own mirror image, a light so far
// east of the center, so high and so far north for the pad north of it and its mirror image south for the pad south,
// and one as high over the plane between, the pad read so far past its block's north and south faces at these places
// east of the center, and a block of red glass so far west, on that plane; each spot so wide; each camera so high over
// the spots' middle, on the plane; the least the brightest of the stairs' spots, in and by the shadow, must rise (10
// before the falloff of 19 November, times the 0.59 of its strength the light keeps there at reach 16 of 8), and the
// most a pair of theirs may differ, 0-255; in blocks.
// The game's own blocks whose open part wraps their shape, as the walk of every block state must find them, others'
// told as found: how many of each
// one's states wrap, of how many, and the property values only those share. A lectern's post, in every state; an end
// portal frame's eye, only where it holds one; a piston head's arm, in every state, short or not, as the block clips
// it.
const GAME_NAMESPACE = "minecraft:";
const WRAPPING_BLOCKS = {
  "minecraft:end_portal_frame": [4, 8, "eye=true"],
  "minecraft:lectern": [16, 16, ""],
  "minecraft:piston_head": [24, 24, ""],
};
// The blocks the walk must find letting light through whole, with the start of the reason it gives: a brewing stand
// occludes nothing and a bell takes no shape for light, so neither dims light at all.
const PASSING_BLOCKS = { brewing_stand: "passes whole: it occludes nothing", bell: "passes whole: it occludes, but" };
const MIRROR_STAIRS = ["smooth_quartz_stairs[facing=east,half=bottom,shape=outer_left]",
  "smooth_quartz_stairs[facing=east,half=bottom,shape=outer_right]"];
const MIRROR_STAIRS_AT = [2, 2];
// The version whose setblock shapes stairs by their neighbors, setting both of the mirrored stairs straight.
const RESHAPING_STAIRS = "1.21.1-";
const MIRROR_EDGE = [3, 1, 1];
const MIRROR_STAIRS_LIGHT = [3.5, 3.5];
const MIRROR_STAIRS_SPOTS = [3.05, 3.15, 3.25];
const MIRROR_STAIRS_INTO = 0.55;
const MIRROR_LECTERN = 2;
const MIRROR_LECTERN_LIGHT = [3, 2.5, 1.5];
const MIRROR_LECTERN_SPOTS = [2.15, 2.3, 2.45];
const MIRROR_PAST = 0.05;
const MIRROR_GLASS_WEST = 2;
const MIRROR_SPOT = 0.04;
const MIRROR_CAMERA = 10;
const MIRROR_STAIRS_LIT = 6;
const MIRROR_STAIRS_SAME = 3;
// What each part leaves cleared as it ends: the blocks so far round the pad's center, from the pad up so high.
const PAD_CLEAR = 6;
const PAD_CLEAR_HIGH = 7;

function checkRoom(node, start) {
  const center = buildRoom(node, start);
  const spots = { red: onPad(center, -ROOM_LIGHT_OFF), blue: onPad(center, ROOM_LIGHT_OFF),
    control: onPad(center, 0, ROOM_CONTROL_OFF) };
  must(node, `camera at ${pos(over(center, ROOM_CAMERA_HEIGHT))} look ${pos(center)}; wait ${SETTLE}`);
  const before = read(node, "", spots);
  const lit = read(node, `${addLight("red", over(spots.red, LIGHT_HEIGHT), "red", ROOM_REACH)}; `
    + addLight("blue", over(spots.blue, LIGHT_HEIGHT), "blue", ROOM_REACH), spots);
  const [red, blue] = [change(before, lit, "red", "r"), change(before, lit, "blue", "b")];
  const control = [change(before, lit, "control", "r"), change(before, lit, "control", "b")];
  if (RUN.shots) {
    const corner = onPad(center, -ROOM_HALF + 0.5, -ROOM_HALF + 0.5);
    must(node, `camera at ${pos(over(corner, ROOM_CAMERA_HEIGHT))} look ${pos(onPad(center, ROOM_HALF, ROOM_HALF))}; `
      + `wait ${SETTLE}`);
    photograph(node, "room");
  }
  expect(red >= LIT && blue >= LIT && control.every((moved) => Math.abs(moved) < STILL),
    "a red and a blue light side by side in a closed room each tint the floor under them in their own color",
    `red +${red} under the red, blue +${blue} under the blue; between them past both reaches ${control.join(", ")}`);
}

function checkWalls(node, start) {
  const center = layPad(node, start);
  const spots = { west: onPad(center, -WALL_SPOT_OFF), east: onPad(center, WALL_SPOT_OFF) };
  const light = addLight("lamp", over(center, LIGHT_HEIGHT), "red", WALL_REACH);
  try {
    const open = [read(node, "", spots), read(node, light, spots)];
    must(node, "luminel:light remove lamp");
    fillBlocks(node, wallBlocks(center), "gray_concrete");
    const walled = [read(node, "", spots), read(node, light, spots)];
    photograph(node, "walls");
    const passed = read(node, "luminel:shadows off", spots);
    photograph(node, "walls-shadows-off");
    const [west, east] = [change(...open, "west", "r"), change(...open, "east", "r")];
    const [shadowedWest, shadowedEast] = [change(...walled, "west", "r"), change(...walled, "east", "r")];
    const through = change(walled[0], passed, "east", "r");
    expect(west >= LIT && east >= EAST_LIT && shadowedWest >= LIT && Math.abs(shadowedEast) < STILL
      && through >= EAST_LIT,
    "a wall keeps a light off the pad behind it, and passes it with shadows off",
    `without the wall west +${west}, east +${east}; with it west +${shadowedWest}, east ${shadowedEast}; `
      + `shadows off, east +${through}`);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

// The clear box: lights over the pad, east and west of the wall, none reaching round the camera over the pad's
// center, a strip lying on the pad standing in among them; their places from the center, east and south, in blocks, and
// colors; the frames read at each setting, the part of the frame read, the least share of it holding still in every
// frame and the least the lights move from the frame without them.
const CLEAR_PLACES = [[-4, -4], [-4, 0], [-4, 4], [-1, -3], [-1, 3], [3, -3], [3, 3]];
const CLEAR_COLORS = ["ff3030", "30ff60", "3050ff", "ffd030", "30ffff", "ff40ff"];
const CLEAR_READS = 2;
const CLEAR_CROP = "0.15,0.05,0.85,0.95";
const CLEAR_STILL = 0.5;
const CLEAR_LIT_SHARE = 0.05;

// Lights with shadows over the pad and the wall, seen from over the pad's center: with each light's clear box reaching
// into the pad and the wall beside it, the frame reads as with the boxes held to their clear cells, pixel by pixel, at
// full and half the resolution, and the status says every light's box reaches into them.
function checkClearBox(node, start) {
  const center = layPad(node, start);
  try {
    fillBlocks(node, wallBlocks(center), "gray_concrete");
    must(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(onPad(center, 0, 0.001))}; wait ${SETTLE}`);
    const unlit = clearBoxPicture(node, "on").picture;
    const lights = CLEAR_PLACES.map(([east, south], at) =>
      addLight(`clear${at}`, over(onPad(center, east, south), LIGHT_HEIGHT), CLEAR_COLORS[at % CLEAR_COLORS.length]));
    lights.push(`luminel:light add clearstrip ${pos(over(onPad(center, -2, 1), 1 / 32))} `
      + `${pos(over(onPad(center, 0, 1), 1 / 32))} color=60c8ff reach=${LIGHT_REACH} facing=0,1,0 standin=on`);
    must(node, lights.join("; "));
    for (const half of ["off", "on"]) {
      send(node, `luminel:halfres ${half}`);
      const frames = { off: [], on: [] };
      for (let at = 0; at < CLEAR_READS; at++) {
        frames.off.push(clearBoxPicture(node, "off"));
        frames.on.push(clearBoxPicture(node, "on"));
      }
      const pictures = (setting) => frames[setting].map((frame) => frame.picture);
      const compared = stillApart(pictures("off"), pictures("on"));
      const lit = litShare(unlit, pictures("on")[0]);
      const into = Math.min(...frames.on.map((frame) => frame.into));
      const held = into >= lights.length && compared.apart === 0 && compared.still >= CLEAR_STILL
        && lit >= CLEAR_LIT_SHARE;
      expect(held, `at ${half === "on" ? "half" : "full"} resolution, every light's clear box reaches into the pad and`
        + " the wall beside it, and the frame reads as with the boxes held to their clear cells, pixel by pixel",
      `${frames.on.map((frame) => frame.into).join("/")} of ${lights.length} boxes into solid blocks; of the `
        + `${(compared.still * 100).toFixed(1)}% of pixels holding still in both's frames, ${compared.apart} differ, `
        + `by ${compared.most} at most; the lights move ${(lit * 100).toFixed(0)}% of ${compared.width} by `
        + compared.height);
    }
  } finally {
    send(node, "?luminel:light clear; ?luminel:clearbox on; ?luminel:halfres auto; ?camera reset");
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
  }
}

/**
 * The frame's middle once the clear boxes are set so and the picture has settled, and how many lights' boxes the
 * status says reach into solid blocks (NaN where it says none).
 */
function clearBoxPicture(node, setting) {
  const steps = `luminel:clearbox ${setting}; wait ${SETTLE}; screenshot 1280 hud=off crop=${CLEAR_CROP}`;
  const { file } = must(node, steps);
  const pass = must(node, "luminel:status").pass ?? "";
  return { picture: readPicture(file), into: Number(/(\d+) clear into solid blocks/.exec(pass)?.[1]) };
}

function checkMounted(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const lamp = `${x - LAMP_WEST} ${y} ${z} ${x - LAMP_WEST} ${y} ${z}`;
  const spots = { strip: center, lamp: onPad(center, -LAMP_WEST + LAMP_SPOT_EAST) };
  const face = x + WALL_EAST;
  const strip = `luminel:light add strip ${pos([face, y + STRIP_HEIGHT, z + 0.5 - STRIP_HALF])} `
    + `${pos([face, y + STRIP_HEIGHT, z + 0.5 + STRIP_HALF])} color=red reach=${MOUNTED_REACH} facing=-1,0,0`;
  const inLamp = addLight("lamp", [x - LAMP_WEST + 0.5, y + 0.5, z + 0.5], "red", MOUNTED_REACH);
  try {
    fillBlocks(node, wallBlocks(center), "gray_concrete");
    fillBlocks(node, lamp, "white_concrete");
    const before = read(node, "", spots);
    const lit = read(node, `${strip}; ${inLamp}`, spots);
    photograph(node, "mounted");
    const [onWall, inside] = [change(before, lit, "strip", "r"), change(before, lit, "lamp", "r")];
    expect(onWall >= LIT && inside >= LIT,
      "a strip on a wall's face and a light inside a lamp block light round them, their own blocks hiding nothing",
      `pad under the strip +${onWall}, beside the lamp +${inside}`);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, `?server fill ${lamp} minecraft:air`);
  }
}

/** A reading's luma, 0-255. */
const luma = ({ r, g, b }) => 0.2126 * r + 0.7152 * g + 0.0722 * b;

/** The corners of a fill between two places, each x, y, z, and its block. */
const lampFill = ([x1, y1, z1], [x2, y2, z2], block) => [`${x1} ${y1} ${z1} ${x2} ${y2} ${z2}`, block];

/** Waits till the lamps' lights are placed, the same count three looks running, and no volume of theirs at work. */
function lampsSettle(node) {
  let [same, last] = [0, -1];
  for (let look = 0; look < LAMP_LOOKS; look++) {
    const status = must(node, "wait 20t; luminel:status");
    const placed = Number(/(\d+) lights placed/.exec(status.block_lights)?.[1] ?? 0);
    same = placed > 0 && placed === last && !volumesAtWork(status.pass) ? same + 1 : 0;
    last = placed;
    if (same >= 2) {
      return;
    }
  }
  throw new Error(`the lamps' lights did not settle: ${must(node, "luminel:status").block_lights}`);
}

/** The spots' mean luma in a reading, 0-255. */
const meanLuma = (read) => Object.values(read).reduce((sum, seen) => sum + luma(seen), 0) / Object.keys(read).length;

/** The spots read with shadows on and then off, each time photographed from where the camera is. */
function bothWays(node, scene, spots) {
  lampsSettle(node);
  const on = readPointsSteady(node, "", spots, SPOT);
  photograph(node, scene);
  const off = readPointsSteady(node, "luminel:shadows off", spots, SPOT);
  photograph(node, `${scene}-shadows-off`);
  must(node, "luminel:shadows on");
  return { on, off };
}

/**
 * Whether the spots read the same with shadows on and off, within STILL in every channel, and what the readings say.
 * A hidden lamp standing in leaves the game's whiter light at near the same brightness, so its color shows it more than
 * its luma.
 */
function sameWithoutShadows(node, scene, spots) {
  const { on, off } = bothWays(node, scene, spots);
  const moved = apart(on, off);
  return { held: moved <= STILL, seen: `luma ${meanLuma(on).toFixed(1)} with shadows, ${meanLuma(off).toFixed(1)} `
    + `without, a channel moved ${moved.toFixed(1)} at most` };
}

/** How far the spots move in some channel when the pack is turned off, 0-255. */
function packApart(node, spots) {
  lampsSettle(node);
  const lit = readPointsSteady(node, "", spots, SPOT);
  const unlit = readPointsSteady(node, `luminel:packs off ${VANILLA_PACK}; wait ${PACK_TURN}`, spots, SPOT);
  must(node, `luminel:packs on ${VANILLA_PACK}; wait ${PACK_TURN}`);
  return apart(lit, unlit);
}

/** A step turning the camera to look from one place to another, each offset from a corner, x, y, z. */
const lookFrom = (corner, [from, to]) => `camera at ${pos(corner.map((at, axis) => at + from[axis]))} `
  + `look ${pos(corner.map((at, axis) => at + to[axis]))}`;

/** A spot for each pair of offsets from two lists, named by a prefix and their indexes, at the place `place` gives. */
const spotsAlong = (prefix, firsts, seconds, place) => Object.fromEntries(firsts.flatMap((first, i) =>
  seconds.map((second, j) => [`${prefix}${i}_${j}`, place(first, second)])));

/**
 * The lamps' scenes west of the start for checkLampFaces: the fills that build and clear them, and the cameras and
 * spots read.
 */
function lampScenes(start) {
  const [x, y, z] = [Math.floor(start[0] / 16) * 16, Math.floor(start[1]), Math.floor(start[2] / 16) * 16]
    .map((at, axis) => at + LAMPS_CORNER[axis]);
  const [lx, ly, lz] = [x + LONE_LAMP[0], y + LONE_LAMP[1], z + LONE_LAMP[2]];
  const rooms = z + ROOMS_SOUTH;
  const [behind, wall, near, south] = [rooms + ROOM_INSIDE, rooms + ROOM_INSIDE + 1, rooms + ROOM_INSIDE + 2,
    rooms + 2 * ROOM_INSIDE + 3];
  const [top, east, middle] = [y + STONE_HIGH, x + ROOM_INSIDE + 1, x + (ROOM_INSIDE + 2) / 2];
  const lone = [lx - LONE_WALL_HALF, lx + LONE_WALL_HALF, lz + Math.max(...LONE_OUT) + 1];
  const floor = [x + LAMP_FLOOR - 1, z + LAMP_FLOOR - 1];
  const face = spotsAlong("f", LAMP_FACE_ALONG, LAMP_FACE_UP, (along, up) => [x + along + 0.5, y + up, z + SURFACE]);
  return {
    build: [lampFill([x, y, z], [floor[0], y, floor[1]], "sea_lantern"),
      lampFill([x + LAMP_FLOOR, y + 1, z], [x + LAMP_FLOOR, y + LAMP_WALL_HIGH, floor[1]], "sea_lantern"),
      lampFill([x, y + 1, z - 1], [floor[0], top, z - 1], "stone_bricks"),
      lampFill([lone[0], y + 1, lz], [lone[1], top, lz], "stone_bricks"),
      lampFill([lx, ly, lz], [lx, ly, lz], "glowstone"),
      lampFill([lone[0], y, lz + 1], [lone[1], y, lone[2]], "white_concrete"),
      lampFill([x, y + 1, rooms], [east, top, south], "stone_bricks"),
      lampFill([x + 1, y, rooms + 1], [east - 1, y, south - 1], "white_concrete"),
      lampFill([x + 1, y + 1, rooms + 1], [east - 1, top, behind], "air"),
      lampFill([x + 1, y + 1, near + 1], [east - 1, top, south - 1], "air"),
      lampFill([x + 1, y + 1, wall], [east - 1, top, near], "sea_lantern")],
    clear: [lampFill([x, y + 1, z - 1], [x + LAMP_FLOOR, top, floor[1]], "air"),
      lampFill([x, y, z], [x + LAMP_FLOOR, y, floor[1]], "grass_block"),
      lampFill([lone[0], y + 1, lz], [lone[1], top, lz], "air"),
      lampFill([lone[0], y, lz + 1], [lone[1], y, lone[2]], "grass_block"),
      lampFill([x, y + 1, rooms], [east, top, south], "air"),
      lampFill([x, y, rooms], [east, y, south], "grass_block")],
    stand: LAMPS_STAND.map((off, axis) => [x, y, z][axis] + off),
    faceCameras: FACE_CAMERAS.map(([scene, from, to, seen]) => [scene, lookFrom([x, y, z], [from, to]), seen]),
    face,
    floorOnly: Object.fromEntries(Object.entries(face).filter(([, [at]]) => x + LAMP_FLOOR - at > LANTERN_REACH)),
    lone: lookFrom([lx, ly, lz], LONE_CAMERA),
    ground: spotsAlong("g", LONE_ALONG, LONE_OUT, (along, out) => [lx + 0.5 + along, y + 1 + SURFACE, lz + 0.5 + out]),
    rooms: lookFrom([middle, y, near], [[0, ROOMS_CAMERA_HIGH, 0], [0, 0, 0]]),
    behind: lookFrom([middle, y, rooms + (ROOM_INSIDE + 2) / 2], [[0, BEHIND_CAMERA_HIGH, 0], [0, 0, 0]]),
    room: spotsAlong("r", ROOM_SPOTS_ALONG, ROOM_SPOTS_OUT, (along, out) =>
      [middle + along, y + 1 + SURFACE, behind + 0.5 - out]),
    stone: lampFill([x + 1, y + 1, near], [east - 1, top, near], "stone_bricks"),
  };
}

function checkLampFaces(node, start) {
  const scenes = lampScenes(start);
  try {
    must(node, `server tp @p ${scenes.stand.join(" ")} 0 0; wait 60t`);
    scenes.build.forEach(([corners, block]) => fillBlocks(node, corners, block));
    must(node, `luminel:packs on ${VANILLA_PACK}; wait ${PACK_TURN}`);
    for (const [scene, camera, seenFrom] of scenes.faceCameras) {
      must(node, camera);
      const face = sameWithoutShadows(node, scene, scenes.face);
      expect(face.held, "a floor of lamps lights the stone wall beside it the same as with shadows off, seen "
        + seenFrom, face.seen);
    }
    const packMoved = packApart(node, scenes.floorOnly);
    expect(packMoved > STILL, "the control: the stone wall reads otherwise with the pack off, where only the floor's "
      + "lamps reach it", `apart by ${packMoved.toFixed(1)}`);
    must(node, scenes.lone);
    const ground = sameWithoutShadows(node, "lamp-in-wall", scenes.ground);
    expect(ground.held, "a lamp set in a stone wall lights the ground before it the same as with shadows off, color "
      + "too", ground.seen);
    must(node, scenes.rooms);
    lampsSettle(node);
    photograph(node, "lamp-rooms");
    must(node, `luminel:shadows off; wait ${SETTLE}`);
    photograph(node, "lamp-rooms-shadows-off");
    must(node, "luminel:shadows on");
    must(node, scenes.behind);
    const lamps = bothWays(node, "lamp-behind", scenes.room);
    fillBlocks(node, ...scenes.stone);
    const stone = bothWays(node, "lamp-behind-stone", scenes.room);
    const [open, shut] = [apart(lamps.off, stone.off), apart(lamps.on, stone.on)];
    expect(open > STILL, "the control: with shadows off, the near layer of lamps lights the room behind",
      `apart by ${open.toFixed(1)}`);
    expect(shut <= STILL, "a wall of lamps two thick lights nothing past its second layer: the room behind reads the "
      + "same whether the near layer is lamps or stone", `apart by ${shut.toFixed(1)}`);
  } finally {
    send(node, `?luminel:shadows on; ?luminel:packs off ${VANILLA_PACK}; ?camera reset; `
      + scenes.clear.map(([corners, block]) => `?server fill ${corners} minecraft:${block}; `).join("")
      + `?server tp @p ${start.join(" ")}`);
  }
}

/** How much a spot reads warmer, green over blue, than another reading, 0-255. */
function warmer(before, after, name) {
  return Math.round(after[name].g - after[name].b - (before[name].g - before[name].b));
}

function checkGlassTint(node, start) {
  const center = layPad(node, start);
  const spots = { west: onPad(center, -WALL_SPOT_OFF), east: onPad(center, WALL_SPOT_OFF) };
  const wall = wallBlocks(center);
  try {
    const dark = read(node, "", spots);
    const open = read(node, addLight("lamp", over(center, LIGHT_HEIGHT), "white", WALL_REACH), spots);
    const through = {};
    for (const block of [RED_GLASS, RED_PANE, "glass", "tinted_glass"]) {
      fillBlocks(node, wall, block);
      through[block] = read(node, "", spots);
    }
    fillBlocks(node, wall, RED_GLASS);
    const unshadowed = read(node, "luminel:shadows off", spots);
    must(node, "luminel:shadows on");
    photographWindows(node, center);
    const rise = (after, channel) => after.east[channel] - dark.east[channel];
    const red = (block) => [change(open, through[block], "east", "r"), rise(through[block], "r") / rise(open, "r")];
    const [[glassRedder, glassKept], [paneRedder, paneKept]] = [red(RED_GLASS), red(RED_PANE)];
    const clearKept = Math.min(...["r", "g", "b"].map((channel) => rise(through.glass, channel) / rise(open, channel)));
    const clearRedder = change(open, through.glass, "east", "r");
    const tinted = rise(through.tinted_glass, "r");
    const westMoved = change(open, through[RED_GLASS], "west", "r");
    const offMoved = change(open, unshadowed, "east", "r");
    expect(glassRedder >= GLASS_REDDER && glassKept >= GLASS_KEEPS_RED && paneRedder >= GLASS_REDDER
      && paneKept >= GLASS_KEEPS_RED && Math.abs(westMoved) < STILL,
    "a white light behind red stained glass, or red panes, lights the pad beyond it red and the pad before it white",
    `past the glass +${glassRedder} redder than the open pad, ${glassKept.toFixed(2)} of its red kept; past the panes`
      + ` +${paneRedder}, ${paneKept.toFixed(2)}; before the glass ${westMoved}`);
    expect(Math.abs(clearRedder) < STILL && clearKept >= CLEAR_KEEPS && Math.abs(tinted) < STILL
      && Math.abs(offMoved) < STILL,
    "clear glass passes the light as it is, tinted glass stops it, and with shadows off red glass tints nothing",
    `clear glass ${clearRedder} redder, ${clearKept.toFixed(2)} of each channel kept; past tinted glass ${tinted}; `
      + `shadows off ${offMoved}`);
  } finally {
    send(node, `?server fill ${wall} minecraft:air`);
    send(node, "luminel:shadows on; luminel:light remove lamp");
  }
}

/** Keeps screenshots of the light behind a window of each color, from above and from beyond it, if the run does. */
function photographWindows(node, center) {
  if (!RUN.shots) {
    return;
  }
  const [east, up, south] = WINDOW_CAMERA;
  const above = `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${SETTLE}`;
  for (const color of WINDOWS) {
    fillBlocks(node, wallBlocks(center), `${color}_stained_glass`);
    must(node, above);
    photograph(node, `glass-${color}`);
    must(node, `camera at ${pos(onPad(over(center, up), east, south))} look ${pos(onPad(center, WALL_SPOT_OFF))}; `
      + `wait ${SETTLE}`);
    photograph(node, `glass-${color}-beyond`);
  }
  must(node, above);
}

function checkGlassStrip(node, start) {
  const center = layPad(node, start);
  const face = Math.floor(center[0]) + WALL_EAST;
  const lit = {};
  const dark = {};
  try {
    for (const [red, clear, into] of ON_GLASS_WALLS) {
      const lies = face + into;
      const ends = [-ON_GLASS_HALF, ON_GLASS_HALF].map((off) => [lies, center[1] + ON_GLASS_HIGH, center[2] + off]);
      const spots = Object.fromEntries(ON_GLASS_SPOTS.map((off, at) => [`w${at}`, [lies - off, center[1], center[2]]]));
      const strip = `luminel:light add strip ${ends.map(pos).join(" ")} color=white reach=${ON_GLASS_REACH} `
        + "facing=-1,0,0";
      fillBlocks(node, wallBlocks(center), clear);
      send(node, "?luminel:light remove strip");
      dark[clear] = read(node, "", spots);
      for (const block of [clear, red]) {
        fillBlocks(node, wallBlocks(center), block);
        lit[block] = read(node, strip, spots);
      }
      photograph(node, `glass-strip-${red}`);
    }
    const spotNames = ON_GLASS_SPOTS.map((off, at) => `w${at}`);
    const channels = (red, clear, spot) => ["r", "g", "b"].map((ch) => Math.abs(lit[red][spot][ch]
      - lit[clear][spot][ch]));
    const moved = ON_GLASS_WALLS.map(([red, clear]) => Math.round(Math.max(...spotNames
      .flatMap((spot) => channels(red, clear, spot)))));
    const lights = ON_GLASS_WALLS.map(([, clear]) => Math.round(Math.min(...spotNames
      .map((spot) => lit[clear][spot].r - dark[clear][spot].r))));
    expect(moved.every((most) => most < STILL) && lights.every((least) => least >= LIT),
      "a white strip lying on red glass or a red pane, facing away, lights the room before it as on clear glass",
      `the most a channel moves from clear glass: on the red glass ${moved[0]}, on the red pane ${moved[1]}; `
        + `on clear glass the strip raises red by at least ${lights[0]}, on clear panes ${lights[1]}`);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, "luminel:light remove strip");
  }
}

function checkGlassStandIn(node, start) {
  const center = layPad(node, start);
  const spots = { west: onPad(center, -WALL_SPOT_OFF), east: onPad(center, WALL_SPOT_OFF) };
  const [x, y, z] = over(center, LIGHT_HEIGHT).map(Math.floor);
  const cell = `${x} ${y} ${z} ${x} ${y} ${z}`;
  try {
    fillBlocks(node, wallBlocks(center), RED_PANE);
    const light = addLight("lamp", over(center, LIGHT_HEIGHT), "white", WALL_REACH);
    const dark = read(node, "", spots);
    const white = read(node, light, spots);
    must(node, "luminel:light remove lamp");
    fillBlocks(node, cell, `light[level=${STAND_IN_GLASS_LEVEL}]`);
    const game = read(node, "", spots);
    const stood = read(node, `${light} standin=on`, spots);
    photograph(node, "glass-stand-in");
    const gameWarm = warmer(dark, game, "east");
    const [eastWarm, westWarm] = [warmer(white, stood, "east"), warmer(white, stood, "west")];
    const [eastRed, westRed] = [change(dark, stood, "east", "r"), change(white, stood, "west", "r")];
    expect(gameWarm >= WARM_LEFT && eastRed >= GLASS_REDDER && eastWarm < WARM_LEFT && westWarm < WARM_LEFT
      && Math.abs(westRed) < WARM_LEFT,
    "a white light standing in behind a red pane takes its block's warm light out past the pane, leaving red",
    `the game's light alone ${gameWarm} warmer past the pane; standing in, past it ${eastRed} redder than dark and `
      + `${eastWarm} warmer than the light alone, before it ${westWarm} warmer and ${westRed} redder`);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, `?server fill ${cell} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

/** The corners of a box round the pad's center block, x y z x y z: so far either way, from one height to another. */
function aroundCenter(center, half, low, high) {
  const [x, y, z] = center.map(Math.floor);
  return `${x - half} ${y + low} ${z - half} ${x + half} ${y + high} ${z + half}`;
}

/** Builds the two rooms over the pad's center, the ceiling between them of a block; the walls' spots and cameras. */
function buildPartRooms(node, center) {
  const wall = PART_HALF + 1;
  send(node, `?server fill ${aroundCenter(center, wall, -1, PART_CEILING)} minecraft:white_concrete hollow`);
  fillBlocks(node, aroundCenter(center, wall, PART_CEILING + 1, PART_CEILING + 2), "white_concrete");
  fillBlocks(node, aroundCenter(center, PART_HALF, PART_CEILING + 1, PART_CEILING + 2), "air");
  const [x, y, z] = center.map(Math.floor);
  fillBlocks(node, `${x - PART_HALF} ${y + PART_POST_HIGH} ${z} ${x - PART_HALF} ${y + PART_POST_HIGH} ${z}`,
    "white_concrete");
  fillBlocks(node, `${x - PART_HALF + 1} ${y + PART_BEAM_HIGH} ${z - 1} ${x - PART_HALF + 1} ${y + PART_BEAM_HIGH} `
    + `${z - 1}`, "white_concrete");
  const face = Math.floor(center[0]) - PART_HALF + SURFACE;
  const spot = (high) => [face, center[1] + high, center[2]];
  const camera = (high) => `camera at ${pos([center[0] + PART_CAMERA_EAST, center[1] + high, center[2]])} `
    + `look ${pos(spot(high))}`;
  const lower = Object.fromEntries(PART_UNDER_CEILING.map((under, at) => [`u${at}`, spot(PART_CEILING - under)]));
  return { above: { at: spot(PART_ABOVE), camera: camera(PART_CAMERAS.above) },
    below: { at: spot(PART_BELOW), camera: camera(PART_CAMERAS.below) },
    lower: { spots: lower, camera: camera(PART_CAMERAS.below) } };
}

/**
 * Reads the lower room's west wall under its ceiling, after the steps given, over spots of that radius: its spots'
 * redness over another's.
 */
function readLower(node, rooms, steps, before, radius = SPOT) {
  const seen = readPoints(node, `${steps ? `${steps}; ` : ""}${rooms.lower.camera}`, rooms.lower.spots, radius);
  return before ? Object.keys(rooms.lower.spots).map((name) => change(before, seen, name, "r")) : seen;
}

/** Sets the ceiling's inner blocks to a block, and its center to another if given. */
function setCeiling(node, center, block, middle) {
  fillBlocks(node, aroundCenter(center, PART_HALF, PART_CEILING, PART_CEILING), block);
  if (middle) {
    fillBlocks(node, aroundCenter(center, 0, PART_CEILING, PART_CEILING), middle);
  }
}

/** Reads one room's west wall, after the steps given, from that room's camera. */
function readWall(node, room, steps = "") {
  return readPoints(node, `${steps ? `${steps}; ` : ""}${room.camera}`, { wall: room.at }, SPOT);
}

/** How much redder a wall reading is than another, 0-255. */
function redder(before, after) {
  return change(before, after, "wall", "r");
}

function checkPartialRooms(node, center) {
  const rooms = buildPartRooms(node, center);
  const under = addLight("lamp", over(center, PART_LIGHT_HIGH), "red", PART_REACH);
  setCeiling(node, center, CEILINGS.slabs);
  const unlit = { above: readWall(node, rooms.above), below: readWall(node, rooms.below),
    lower: readLower(node, rooms, "") };
  const slabs = readWall(node, rooms.above, under);
  photograph(node, "partial-slab-floor");
  const leaking = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  setCeiling(node, center, CEILINGS.stairs);
  const stairs = readWall(node, rooms.above);
  const stairsLeaking = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  setCeiling(node, center, CEILINGS.full);
  // Unlit under its own ceiling: under slabs the lower wall's top is moonlit, under full blocks it is dark.
  const unlitFull = readLower(node, rooms, "luminel:light remove lamp");
  const underFull = readLower(node, rooms, under, unlitFull);
  const onFull = readLower(node, rooms, `luminel:light move lamp ${pos(over(center, PART_ON_FULL))}`, unlitFull);
  setCeiling(node, center, CEILINGS.slabs);
  const underSlabs = readLower(node, rooms, `luminel:light move lamp ${pos(over(center, PART_LIGHT_HIGH))}`,
    unlit.lower);
  const onSlab = { above: readWall(node, rooms.above, `luminel:light move lamp ${pos(over(center, PART_ON_SLAB))}`),
    lower: readLower(node, rooms, "", unlit.lower) };
  setCeiling(node, center, HATCH);
  const unlitTrapdoors = readLower(node, rooms, "luminel:light remove lamp", null, PART_UNDER_HOLES);
  const onTrapdoor = readLower(node, rooms, `${under}; luminel:light move lamp ${pos(over(center, PART_ON_TRAPDOOR))}`,
    unlitTrapdoors, PART_UNDER_HOLES);
  photograph(node, "partial-trapdoor-ceiling");
  setCeiling(node, center, CEILINGS.slabs, HATCH);
  must(node, `luminel:light move lamp ${pos(over(center, PART_UNDER_HATCH))}`);
  const hatch = { above: readWall(node, rooms.above), below: readWall(node, rooms.below) };
  const hatchLeak = readWall(node, rooms.above, "luminel:shadows off");
  must(node, "luminel:shadows on");
  const [overSlabs, overStairs, open, stairsOpen] = [slabs, stairs, leaking, stairsLeaking]
    .map((seen) => redder(unlit.above, seen));
  expect(Math.abs(overSlabs) < STILL && Math.abs(overStairs) < STILL && open >= LIT && stairsOpen >= LIT,
    "a floor of bottom slabs or stairs keeps a light under it from the room over it, unless shadows are off",
    `the wall over the floor: slabs ${overSlabs}, stairs ${overStairs}; with shadows off +${open}, +${stairsOpen}`);
  const lying = redder(unlit.above, onSlab.above);
  const leaks = onSlab.lower.map((rise, at) => rise - onFull[at]);
  expect(lying >= LIT && leaks.every((leak) => Math.abs(leak) < STILL),
    "a light lying on a slab lights the room it lies in, and the room under it as little as on a full block",
    `the wall over the floor +${lying}; the wall under it ${PART_UNDER_CEILING.join(", ")} under the ceiling, `
      + `on the slab ${onSlab.lower.join(", ")}, on a full block ${onFull.join(", ")}`);
  const plates = onTrapdoor.map((rise, at) => rise - onFull[at]);
  expect(plates.every((leak) => Math.abs(leak) < STILL),
    "a light lying on a ceiling of closed trapdoors lights the room under it as little as on a full block",
    `the wall under it ${PART_UNDER_CEILING.join(", ")} under the ceiling, on the trapdoors ${onTrapdoor.join(", ")}, `
      + `on a full block ${onFull.join(", ")}`);
  const bands = underSlabs.map((rise, at) => rise - underFull[at]);
  expect(underFull.every((rise) => rise >= LIT) && bands.every((band) => Math.abs(band) < STILL),
    "the wall's top under a ceiling of slabs, lit from under it, reads as under a full one: no dark band",
    `${PART_UNDER_CEILING.join(", ")} under the ceiling, under slabs +${underSlabs.join(", +")}, under full blocks `
      + `+${underFull.join(", +")}`);
  const [hatchAbove, hatchBelow, hatchOpen] = [[unlit.above, hatch.above], [unlit.below, hatch.below],
    [unlit.above, hatchLeak]].map(([before, after]) => redder(before, after));
  expect(Math.abs(hatchAbove) < STILL && hatchBelow >= LIT && hatchOpen >= LIT,
    "a light a 32nd under a closed trapdoor lights the room under it and nothing over it, unless shadows are off",
    `over the floor ${hatchAbove}, under it +${hatchBelow}; over it with shadows off +${hatchOpen}`);
}

/**
 * Sets the door in the wall east of the pad's center, open or closed: cleared first, as 1.21.1 places a half as its
 * other half has it.
 */
function setDoor(node, center, open) {
  const [x, y, z] = center.map(Math.floor);
  const door = (half) => `minecraft:oak_door[facing=east,hinge=left,open=${open},half=${half}]`;
  send(node, `?server fill ${x + WALL_EAST} ${y} ${z} ${x + WALL_EAST} ${y + 1} ${z} minecraft:air; `
    + `?server setblock ${x + WALL_EAST} ${y} ${z} ${door("lower")}; `
    + `?server setblock ${x + WALL_EAST} ${y + 1} ${z} ${door("upper")}`);
  const set = must(node, `block ${x + WALL_EAST},${y + 1},${z}`);
  if (set.id !== "oak_door" || set.props.open !== String(open)) {
    throw new Error(`the door is ${set.id} ${JSON.stringify(set.props)}, not ${open ? "open" : "closed"}`);
  }
}

function checkPartialDoor(node, center) {
  const face = Math.floor(center[0]) + WALL_EAST;
  const at = [face - DOOR_LIGHT_WEST, center[1] + DOOR_LIGHT_HIGH, center[2]];
  const cell = at.map(Math.floor).join(" ");
  const spots = { past: [face + 1 + DOOR_SPOT_EAST, center[1], center[2]],
    within: [face + DOOR_SPOT_WITHIN, center[1], center[2]] };
  const light = addLight("lamp", at, "red", PART_REACH);
  fillBlocks(node, wallBlocks(center), "gray_concrete");
  setDoor(node, center, false);
  must(node, `camera at ${pos([face + 1 + DOOR_CAMERA[0], center[1] + DOOR_CAMERA[1], center[2]])} `
    + `look ${pos(spots.past)}`);
  const dark = read(node, "", spots);
  const closed = read(node, light, spots);
  photograph(node, "partial-door");
  const leaking = read(node, "luminel:shadows off", spots);
  must(node, "luminel:shadows on");
  const withinSpot = { within: over(spots.within, SURFACE) };
  const withinRead = [
    readPoints(node, "luminel:light remove lamp", withinSpot, DOOR_WITHIN_SPOT),
    readPoints(node, light, withinSpot, DOOR_WITHIN_SPOT),
    readPoints(node, "luminel:shadows off", withinSpot, DOOR_WITHIN_SPOT)];
  must(node, "luminel:shadows on");
  setDoor(node, center, true);
  const open = read(node, "", spots);
  const seamZ = Math.floor(center[2]) + DOOR_SEAM_ALONG;
  const seamSpots = Object.fromEntries(DOOR_SEAM_OFF.map((off, at) => [`s${at}`,
    [face + 1 + off, center[1] + SURFACE, seamZ]]));
  const seamLit = readPoints(node, "", seamSpots, DOOR_SEAM_SPOT);
  photograph(node, "partial-door-open");
  const seamDark = readPoints(node, "luminel:light remove lamp", seamSpots, DOOR_SEAM_SPOT);
  must(node, light);
  setDoor(node, center, false);
  must(node, "luminel:light remove lamp");
  fillBlocks(node, `${cell} ${cell}`, `light[level=${DOOR_LEVEL}]`);
  const game = read(node, "", spots);
  const standing = read(node, `${light} standin=on; wait ${DOOR_STAND_IN_SETTLE}`, spots);
  const [shut, through, passed] = [closed, leaking, open].map((seen) => change(dark, seen, "past", "r"));
  expect(Math.abs(shut) < STILL && through >= LIT && passed >= LIT,
    "a closed door keeps a light off the pad past it, an open one lets it by, as shadows off does the closed one",
    `past the closed door ${shut}, the open one +${passed}; closed with shadows off +${through}`);
  const [within, withinOpen] = withinRead.slice(1).map((seen) => change(withinRead[0], seen, "within", "r"));
  expect(Math.abs(within) < STILL && withinOpen >= LIT,
    "the pad within a closed door's block, past its plate, takes nothing of a light before the plate",
    `${DOOR_SPOT_WITHIN} past the wall's face ${within}; with shadows off +${withinOpen}`);
  const seam = Object.keys(seamSpots).map((name) => change(seamDark, seamLit, name, "r"));
  const step = seam[2] - seam[1] - (seam[1] - seam[0] + seam[3] - seam[2]) / 2;
  expect(seam.every((rise) => rise >= LIT) && Math.abs(step) < STILL,
    "the pad through an open doorway steps across the door's block's face no more than either side: no seam",
    `${DOOR_SEAM_OFF.join(", ")} off the face +${seam.join(", +")}, a step of ${Math.round(step)} beyond the slope`);
  const hue = change(game, standing, "past", "r");
  const [gameWarm, standingWarm] = [warmer(dark, game, "past"), warmer(dark, standing, "past")];
  expect(hue >= DOOR_REDDER && gameWarm >= WARM_LEFT && standingWarm < WARM_LEFT,
    "standing in, the game's light past a closed door takes the light's hue, none of it left warm",
    `the light block's light alone ${gameWarm} warmer than dark; standing in ${hue} redder than it, `
      + `${standingWarm} warmer than dark`);
}

function checkPartialRails(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const [north, south] = [z - Math.floor(RAILS_HALF), z + Math.floor(RAILS_HALF)];
  const rails = `${x - RAILS_WEST} ${y} ${north} ${x - RAILS_WEST} ${y} ${south}`;
  const line = center[0] - RAILS_WEST;
  const ends = [-RAILS_HALF, RAILS_HALF].map((off) => [line, center[1] + 1 / 32, center[2] + off]);
  const strip = `luminel:light add strip ${ends.map(pos).join(" ")} color=red reach=${RAILS_REACH} facing=0,1,0 `
    + "standin=on";
  const spots = Object.fromEntries(RAILS_SPOTS.map((off, at) => [`s${at}`, onPad(center, off - RAILS_WEST)]));
  const dark = read(node, "", { ...spots, past: onPad(center, -RAILS_WEST - PAST_LEAVES) });
  const overAir = read(node, strip, spots);
  const leaves = `${x - RAILS_WEST - LEAVES_WEST} ${y} ${north} ${x - RAILS_WEST - LEAVES_WEST} ${y} ${south}`;
  const pastLeaves = { past: onPad(center, -RAILS_WEST - PAST_LEAVES) };
  fillBlocks(node, rails, "rail");
  const overRails = read(node, "", spots);
  photograph(node, "partial-rails");
  const lamp = addLight("lamp", [line, center[1] + OVER_LEAVES, center[2]], "red", RAILS_REACH);
  const beforeLeaves = read(node, `luminel:light remove strip; ${lamp}`, pastLeaves);
  fillBlocks(node, leaves, LEAVES);
  const throughLeaves = read(node, "", pastLeaves);
  const names = Object.keys(spots);
  const lit = names.map((name) => change(dark, overAir, name, "r"));
  const moved = names.map((name) => change(overAir, overRails, name, "r"));
  const past = [change(dark, beforeLeaves, "past", "r"), change(beforeLeaves, throughLeaves, "past", "r")];
  expect(lit.every((rise) => rise >= LIT) && moved.every((most) => Math.abs(most) < STILL) && past[0] >= LIT
    && Math.abs(past[1]) < STILL,
  "a strip standing in a 32nd over rails lights the pad beside them as over air, and a light past leaves as past none",
  `over air +${lit.join(", +")}; over rails moved ${moved.join(", ")}; past where the leaves stand +${past[0]}, `
    + `with them moved ${past[1]}`);
}

/**
 * Reads tops lit by a light from the camera over the pad, with shadows on, photographed as the scene named, and off:
 * their rises and their gaps.
 */
function readTops(node, light, spots, scene) {
  const names = Object.keys(spots);
  const dark = readPoints(node, "", spots, TREAD_SPOT);
  const shadowed = readPoints(node, light, spots, TREAD_SPOT);
  photograph(node, scene);
  const unshadowed = readPoints(node, "luminel:shadows off", spots, TREAD_SPOT);
  must(node, "luminel:shadows on; luminel:light remove lamp");
  return { lit: names.map((name) => change(dark, unshadowed, name, "r")),
    gaps: names.map((name) => change(unshadowed, shadowed, name, "r")) };
}

function checkPartialTreads(node, center) {
  const [x, y, z] = center.map(Math.floor);
  fillBlocks(node, `${x} ${y} ${z} ${x + TREAD_SLABS - 1} ${y} ${z}`, CEILINGS.slabs);
  const slabSpots = Object.fromEntries([...Array(TREAD_SLABS).keys()].map((k) => [`slab${k}`,
    [center[0] + k, center[1] + 0.5 + SURFACE, center[2]]]));
  const lamp = ([east, high, south]) => addLight("lamp", onPad(over(center, high), east, south), "red", PART_REACH);
  const slabs = readTops(node, lamp(TREAD_SLAB_LIGHT), slabSpots, "partial-slab-tops");
  send(node, `?server fill ${x} ${y} ${z} ${x + TREAD_SLABS - 1} ${y} ${z} minecraft:air`);
  const stairSpots = {};
  for (let k = 0; k < TREAD_STAIRS; k++) {
    fillBlocks(node, `${x + k} ${y + k} ${z} ${x + k} ${y + k} ${z}`, CEILINGS.stairs);
    stairSpots[`low${k}`] = [x + k + 0.25, y + k + 0.5 + SURFACE, center[2]];
    stairSpots[`high${k}`] = [x + k + 0.75, y + k + 1 + SURFACE, center[2]];
  }
  const stairs = readTops(node, lamp(TREAD_STAIR_LIGHT), stairSpots, "partial-stair-treads");
  const lit = [...slabs.lit, ...stairs.lit];
  const gaps = [...slabs.gaps, ...stairs.gaps];
  expect(lit.every((rise) => rise >= LIT) && gaps.every((gap) => Math.abs(gap) < STILL),
    "the tops of slabs and the treads of stairs beside a light read as lit as with shadows off: no dark tread",
    `slabs lit +${slabs.lit.join(", +")}, with shadows ${slabs.gaps.join(", ")}; stair treads lit `
      + `+${stairs.lit.join(", +")}, with shadows ${stairs.gaps.join(", ")}`);
}

function checkPartialFloors(node, center) {
  faceTheWall(node, center, "white_concrete");
  const face = Math.floor(center[0]) + WALL_EAST;
  const [x, y, z] = center.map(Math.floor);
  const floor = `${x - FLOOR_WEST} ${y} ${z - WALL_HALF} ${x} ${y} ${z + WALL_HALF}`;
  const spotsOver = (top) => Object.fromEntries(OVER_FLOOR.map((over, at) => [`t${Math.round(top * 16)}o${at}`,
    [face - SURFACE, center[1] + top + over, center[2]]]));
  const everySpot = Object.assign({}, ...FLOORS.map(([, top]) => spotsOver(top)));
  const dark = readPoints(node, "", everySpot, FLOOR_SPOT);
  const [west, high] = FLOOR_LIGHT;
  const bare = readPoints(node, addLight("lamp", [face - west, center[1] + high, center[2]], "red", PART_REACH),
    everySpot, FLOOR_SPOT);
  const lit = Object.keys(everySpot).map((name) => change(dark, bare, name, "r"));
  const gaps = [];
  for (const [block, top] of FLOORS) {
    fillBlocks(node, floor, block);
    const seen = readPoints(node, "", spotsOver(top), FLOOR_SPOT);
    gaps.push(Object.keys(spotsOver(top)).map((name) => change(bare, seen, name, "r")));
    photograph(node, `partial-floor-${block.split("[")[0]}-${Math.round(top * 16)}`);
  }
  expect(lit.every((rise) => rise >= LIT) && gaps.flat().every((gap) => Math.abs(gap) < STILL),
    "a wall over snow, slabs, paths or closed trapdoors reads as over the bare pad, no dark band over the floor",
    `the wall ${OVER_FLOOR.join(", ")} over each floor's top, lit over the bare pad +${Math.min(...lit)} at least; `
      + FLOORS.map(([block], at) => `over ${block} ${gaps[at].join(", ")}`).join("; "));
}

function checkPartialSteps(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const row = `${x} ${y} ${z - STEP_HALF} ${x} ${y} ${z + STEP_HALF}`;
  const spots = Object.fromEntries(STEP_PAST.map((past, at) => [`p${at}`, [x + 1 + past, y + SURFACE, center[2]]]));
  spots.before = [x - STEP_BEFORE, y + SURFACE, center[2]];
  const ends = [-1, 1].map((side) => [x - STEP_LIGHT[0], y + STEP_LIGHT[1], center[2] + side * (STEP_HALF + 0.5)]);
  const strip = `luminel:light add steps ${ends.map(pos).join(" ")} color=red reach=${STEP_REACH} `
    + `intensity=${STEP_INTENSITY}`;
  must(node, `camera at ${pos([x + 1 + STEP_CAMERA[0], y + STEP_CAMERA[1], center[2] + 0.01])} `
    + `look ${pos([x + 1 + STEP_PAST[2], y, center[2]])}`);
  const rises = {};
  let open = null;
  for (const block of STEPS) {
    fillBlocks(node, row, block);
    const dark = readPoints(node, "luminel:light clear", spots, STEP_SPOT);
    const lit = readPoints(node, strip, spots, STEP_SPOT);
    rises[block] = Object.keys(spots).map((name) => change(dark, lit, name, "r"));
    if (!open) {
      const unshadowed = readPoints(node, "luminel:shadows off", spots, STEP_SPOT);
      open = Object.keys(spots).map((name) => change(dark, unshadowed, name, "r"));
      must(node, "luminel:shadows on");
    }
    photograph(node, `partial-step-${block.split("[")[0]}`);
  }
  const behind = (block) => rises[block].slice(0, -1);
  const [full, slab, snow, path] = STEPS.map(behind);
  const bars = STEP_BAND.map((band, at) => Math.ceil(band * open[at]) + 1);
  const dark = [full, snow, path].flat().every((rise) => Math.abs(rise) < STILL);
  const banded = slab.every((rise, at) => rise <= bars[at]);
  expect(rises[STEPS[0]].at(-1) >= LIT && open[0] >= LIT && dark && banded,
    "the pad behind a full block, snow 7 or a path lit by a light lower than a slab before it reads dark, and behind a"
      + " slab no brighter than the known band",
    `${STEP_PAST.join(", ")} past the row: behind a full block ${full.join(", ")}, snow 7 ${snow.join(", ")}, a path `
      + `${path.join(", ")}; behind a slab ${slab.join(", ")} against at most ${bars.join(", ")}; before the row `
      + `+${rises[STEPS[0]].at(-1)}, with shadows off +${open.slice(0, -1).join(", +")}`);
}

function checkPartialShelf(node, center) {
  const face = Math.floor(center[0]) + WALL_EAST;
  const [y, z] = [Math.floor(center[1]), Math.floor(center[2])];
  fillBlocks(node, wallBlocks(center), "stone");
  const shelf = `${face - 1} ${y + SHELF_HIGH} ${z - WALL_HALF} ${face - 1} ${y + SHELF_HIGH} ${z + WALL_HALF}`;
  const spots = Object.fromEntries(SHELF_HEIGHTS.flatMap((high, row) => SHELF_ALONG.map((along, at) =>
    [`h${row}a${at}`, [face - SURFACE, center[1] + high, center[2] + along]])));
  const ends = [-1, 1].map((side) => [face - SHELF_LIGHT_WEST, center[1] + 1 / 32,
    center[2] + side * SHELF_LIGHT_HALF]);
  const strip = `luminel:light add shelf ${ends.map(pos).join(" ")} color=red reach=${PART_REACH} facing=0,1,0`;
  must(node, `camera at ${pos([face - SHELF_CAMERA[0], center[1] + SHELF_CAMERA[1], center[2]])} `
    + `look ${pos([face, center[1] + (SHELF_HEIGHTS[0] + SHELF_HEIGHTS.at(-1)) / 2, center[2]])}`);
  const meanRise = () => {
    const dark = readPoints(node, "luminel:light clear", spots, SHELF_SPOT);
    const lit = readPoints(node, strip, spots, SHELF_SPOT);
    const rises = Object.keys(spots).map((name) => change(dark, lit, name, "r"));
    return Math.round(rises.reduce((sum, rise) => sum + rise, 0) / rises.length);
  };
  fillBlocks(node, shelf, CEILINGS.slabs);
  const under = meanRise();
  photograph(node, "partial-shelf");
  send(node, `?server fill ${shelf} minecraft:air`);
  const bare = meanRise();
  expect(bare >= LIT && Math.abs(under - bare) <= SHELF_SAME,
    "the wall under a shelf of slabs, lit from a strip on the floor before it, takes the light it takes without them",
    `the light added to the wall ${SHELF_HEIGHTS[0]} to ${SHELF_HEIGHTS.at(-1)} over the pad: under the shelf `
      + `+${under}, without it +${bare}`);
}

function checkPartialShelfEnd(node, center) {
  const face = Math.floor(center[0]) + WALL_EAST;
  const edge = face - 1;
  const [y, z] = [Math.floor(center[1]), Math.floor(center[2])];
  fillBlocks(node, wallBlocks(center), SHELF_END_WALL);
  fillBlocks(node, `${edge - SHELF_END_NORTH} ${y} ${z + 1} ${edge} ${y + WALL_HIGH - 1} ${z + 1}`, SHELF_END_WALL);
  fillBlocks(node, `${edge} ${y + SHELF_HIGH} ${z - SHELF_END_NORTH} ${edge} ${y + SHELF_HIGH} ${z}`, CEILINGS.slabs);
  const spots = Object.fromEntries(SHELF_END_OFF.map((off, at) => [`s${at}`,
    [edge + off, center[1] + SHELF_HIGH - SHELF_END_UNDER, z + 1 - SURFACE]]));
  const light = addLight("end", [edge - SHELF_END_LIGHT[0], center[1] + SHELF_END_LIGHT[1],
    center[2] - SHELF_END_LIGHT[2]], "red", PART_REACH);
  must(node, `camera at ${pos([edge, center[1] + SHELF_END_CAMERA[1], z + 1 - SHELF_END_CAMERA[0]])} `
    + `look ${pos([edge, center[1] + SHELF_HIGH - SHELF_END_UNDER, z + 1])}`);
  const dark = readPoints(node, "luminel:light clear", spots, SHELF_END_SPOT);
  const lit = readPoints(node, light, spots, SHELF_END_SPOT);
  photograph(node, "partial-shelf-end");
  const reads = Object.keys(spots).map((name) => change(dark, lit, name, "r"));
  const step = reads[2] - reads[1] - (reads[1] - reads[0] + reads[3] - reads[2]) / 2;
  const most = Math.ceil(SHELF_END_STEP * reads[2]) + 1;
  expect(reads[2] >= LIT && Math.abs(step) <= most,
    "the side wall under a shelf's end steps across the shelf's face no more than the known limit",
    `${SHELF_END_OFF.join(", ")} off the face +${reads.join(", +")}, a step of ${Math.round(step)} beyond the slope `
      + `against at most ${most}`);
}

/**
 * Lights a lectern's post from a strip on the floor in the block on one side of it and reads the post's face towards
 * it: what each spot rises by, and what it rises by with shadows off.
 */
function lecternSide(node, center, middle, side) {
  const [dx, dz] = LECTERN_LIT_SIDES[side];
  const at = (out, along, high) => [middle[0] + dx * out + Math.abs(dz) * along, center[1] + high,
    middle[1] + dz * out + Math.abs(dx) * along];
  const spots = Object.fromEntries(LECTERN_LIT_SPOTS.map(([high, along], index) => [`p${index}`,
    at(LECTERN_POST_HALF + SURFACE, along - 0.5, high)]));
  const ends = [-0.45, 0.45].map((along) => at(1, along, 1 / 32));
  const strip = `luminel:light add lit ${ends.map(pos).join(" ")} color=red reach=${PART_REACH} facing=0,1,0`;
  const [out, high] = LECTERN_LIT_CAMERA;
  must(node, `camera at ${pos(at(out, 0, high))} look ${pos(at(LECTERN_POST_HALF, 0, high))}`);
  const dark = readPoints(node, "luminel:light clear", spots, LECTERN_LIT_SPOT);
  const lit = readPoints(node, strip, spots, LECTERN_LIT_SPOT);
  photograph(node, `partial-lectern-lit-${side}`);
  const open = readPoints(node, "luminel:shadows off", spots, LECTERN_LIT_SPOT);
  must(node, "luminel:shadows on");
  return [lit, open].map((seen) => Object.keys(spots).map((name) => change(dark, seen, name, "r")));
}

function checkPartialLecternLit(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const at = x + MIRROR_LECTERN;
  fillBlocks(node, `${at} ${y} ${z} ${at} ${y} ${z}`, "lectern[facing=east]");
  const sides = Object.keys(LECTERN_LIT_SIDES).map((side) => [side, lecternSide(node, center, [at + 0.5, z + 0.5],
    side)]);
  const shares = sides.map(([, [rises, opens]]) => Math.min(...rises.map((rise, index) => rise
    / Math.max(opens[index], 1))));
  expect(sides.every(([, [, opens]]) => opens.every((rise) => rise >= LIT))
    && Math.min(...shares) >= LECTERN_LIT_PREDICTED - PREDICTED_WITHIN,
    "a lectern's post beside a strip on the floor against it, east, north or south, takes the light as with shadows "
      + "off, its block seen alike from round the post",
    sides.map(([side, [rises, opens]], index) => `${side} +${rises.join(", +")}, with shadows off +${opens.join(", +")}`
      + `, at least ${shares[index].toFixed(2)} of it`).join("; "));
}

/**
 * Lights a lectern from a strip over the block on one side of it along an axis, the more (1) or the less (-1), and
 * reads the pad past it on the other side, near and far, from over it, and the top of its base by its edge on the lit
 * side, from that side: what each takes of the light it takes with shadows off, and what each rises by.
 */
function behindLectern(node, center, at, axis, side) {
  const middle = [at + 0.5, Math.floor(center[2]) + 0.5];
  const place = (along, across, high) => [middle[0] + axis[0] * along + axis[1] * across, center[1] + high,
    middle[1] + axis[1] * along + axis[0] * across];
  const ends = [-0.45, 0.45].map((across) => place(side, across, BEHIND_HIGH));
  const strip = `luminel:light add behind ${ends.map(pos).join(" ")} color=red reach=${PART_REACH} facing=0,-1,0`;
  const floor = {
    near: place(-side * (0.5 + BEHIND_NEAR), 0, SURFACE),
    far: place(-side * (0.5 + BEHIND_FAR), 0, SURFACE),
  };
  const edge = { edge: place(side * (0.5 - BEHIND_EDGE), 0, 2 / 16 + SURFACE) };
  must(node, `camera at ${pos(place(0, 0, BEHIND_CAMERA))} look ${pos(place(0.01, 0, 0))}`);
  const over = shadowedAndOpen(node, strip, floor);
  const [out, high] = BEHIND_EDGE_CAMERA;
  must(node, `camera at ${pos(place(side * out, 0, high))} look ${pos(edge.edge)}`);
  const beside = shadowedAndOpen(node, strip, edge);
  return { ...over, edge: beside.near };
}

/** Reads spots dark, lit, then lit with shadows off: each spot's rise, its rise with shadows off, their share. */
function shadowedAndOpen(node, light, spots) {
  const dark = readPoints(node, "luminel:light clear", spots, BEHIND_SPOT);
  const lit = readPoints(node, light, spots, BEHIND_SPOT);
  const open = readPoints(node, "luminel:shadows off", spots, BEHIND_SPOT);
  must(node, "luminel:shadows on");
  const read = (name) => {
    const [rise, unshadowed] = [lit, open].map((seen) => change(dark, seen, name, "r"));
    return { rise, unshadowed, share: rise / Math.max(unshadowed, 1) };
  };
  return Object.fromEntries(Object.keys(spots).map((name) => [name === "edge" ? "near" : name, read(name)]));
}

/** The compass side a strip lies on, by the axis it lies along and the side along it. */
const sideName = (axis, side) => (axis[0] ? (side > 0 ? "east" : "west") : (side > 0 ? "south" : "north"));

function checkPartialLecternBehind(node, center) {
  const [x, y, z] = center.map(Math.floor);
  const at = x + MIRROR_LECTERN;
  const ways = {};
  for (const [facing, axis] of Object.entries(BEHIND_FACINGS)) {
    fillBlocks(node, `${at} ${y} ${z} ${at} ${y} ${z}`, `lectern[facing=${facing}]`);
    for (const side of [1, -1]) {
      ways[`facing ${facing}, from the ${sideName(axis, side)}`] = behindLectern(node, center, at, axis, side);
      photograph(node, `partial-lectern-behind-${facing}-${sideName(axis, side)}`);
    }
  }
  const lit = (spots) => spots.every((spot) => spot.unshadowed >= LIT);
  const held = Object.values(ways).every(({ near, far, edge }) => lit([near, far, edge])
    && near.share >= BEHIND_NEAR_PREDICTED - PREDICTED_WITHIN && near.share <= BEHIND_NEAR_MOST
    && [far, edge].every((spot) => spot.share >= BEHIND_LIT_PREDICTED - PREDICTED_WITHIN));
  const nears = Object.values(ways).map(({ near }) => near.share);
  const rounding = 1 / Math.min(...Object.values(ways).map(({ near }) => near.unshadowed));
  const told = (spot) => `+${spot.rise} of +${spot.unshadowed}, ${spot.share.toFixed(2)}`;
  expect(held && Math.max(...nears) - Math.min(...nears) <= PREDICTED_WITHIN + rounding,
    "the pad just past a lectern from a strip over its far side lies in its post's shadow, and its base's lit edge"
      + " takes the light as with shadows off, alike whichever way it faces and is lit",
    Object.entries(ways).map(([way, { near, far, edge }]) => `${way}: the pad ${BEHIND_NEAR} past it `
      + `${told(near)}, ${BEHIND_FAR} past it ${told(far)}; the base's lit edge ${told(edge)}`).join("; "));
}

/** The mirror image of a place across the plane through the middle of the pad's center block along z. */
function mirrored(center, at) {
  return [at[0], at[1], 2 * (Math.floor(center[2]) + 0.5) - at[2]];
}

/**
 * Reads spots lit by a light at a place, and their mirror images across that plane lit by one at its mirror image,
 * each against them dark: the most a pair's rises differ by, the most any rises, and each pair's rises.
 */
function mirrorPairs(node, center, lightAt, spots) {
  const images = Object.fromEntries(Object.entries(spots).map(([name, at]) => [name, mirrored(center, at)]));
  const light = (at) => addLight("mirror", at, "red", PART_REACH);
  const darkSpots = readPoints(node, "luminel:light clear", spots, MIRROR_SPOT);
  const darkImages = readPoints(node, "", images, MIRROR_SPOT);
  const litSpots = readPoints(node, light(lightAt), spots, MIRROR_SPOT);
  const litImages = readPoints(node, `luminel:light clear; ${light(mirrored(center, lightAt))}`, images, MIRROR_SPOT);
  const rises = Object.keys(spots).map((name) => [change(darkSpots, litSpots, name, "r"),
    change(darkImages, litImages, name, "r")]);
  return { most: Math.max(...rises.map(([a, b]) => Math.abs(a - b))), lit: Math.max(...rises.flat()), rises };
}

/** Puts the camera over the middle of spots east of the pad's center, on the plane between their mirror images. */
function overSpots(node, center, spots) {
  const middle = [center[0] - 0.5 + (spots[0] + spots.at(-1)) / 2, center[1], center[2]];
  must(node, `camera at ${pos(over(middle, MIRROR_CAMERA))} look ${pos([middle[0] + 0.01, middle[1], middle[2]])}`);
}

function checkPartialMirrors(node, center) {
  const [x, y, z] = center.map(Math.floor);
  overSpots(node, center, MIRROR_STAIRS_SPOTS);
  const [east, off] = MIRROR_STAIRS_AT;
  send(node, `?server setblock ${x + east} ${y} ${z - off} minecraft:${MIRROR_STAIRS[0]}; `
    + `?server setblock ${x + east} ${y} ${z + off} minecraft:${MIRROR_STAIRS[1]}`);
  const set = [-off, off].map((side) => must(node, `block ${x + east},${y},${z + side}`));
  const shapes = set.map((block) => `${block.id} ${block.props?.shape}`);
  const outer = set.every((block, at) => holds(block, MIRROR_STAIRS[at]));
  const reshaped = node.startsWith(RESHAPING_STAIRS) && set.every((block) => block.props?.shape === "straight");
  const [edgeEast, edgeHigh, edgeOff] = MIRROR_EDGE;
  for (const side of [-edgeOff, edgeOff]) {
    const block = `${x + edgeEast} ${y + edgeHigh} ${z + side}`;
    fillBlocks(node, `${block} ${block}`, "stone");
  }
  const stairLight = [x + MIRROR_STAIRS_LIGHT[0], y + MIRROR_STAIRS_LIGHT[1], center[2]];
  const stairSpots = Object.fromEntries(MIRROR_STAIRS_SPOTS.map((east, at) => [`s${at}`,
    [x + east, y + SURFACE, z - off + MIRROR_STAIRS_INTO]]));
  const stairs = mirrorPairs(node, center, stairLight, stairSpots);
  photograph(node, "partial-mirrored-stairs");
  send(node, `?server fill ${x + east} ${y} ${z - off} ${x + east} ${y} ${z + off} minecraft:air; `
    + `?server fill ${x + edgeEast} ${y + edgeHigh} ${z - edgeOff} ${x + edgeEast} ${y + edgeHigh} ${z + edgeOff} `
    + "minecraft:air");
  fillBlocks(node, `${x + MIRROR_LECTERN} ${y} ${z} ${x + MIRROR_LECTERN} ${y} ${z}`, "lectern[facing=east]");
  overSpots(node, center, MIRROR_LECTERN_SPOTS);
  const [lecternEast, lecternHigh, lecternNorth] = MIRROR_LECTERN_LIGHT;
  const lecternLight = [x + lecternEast, y + lecternHigh, center[2] - lecternNorth];
  const overLectern = [lecternLight[0], lecternLight[1], center[2]];
  const lecternSpots = Object.fromEntries(MIRROR_LECTERN_SPOTS.map((east, at) => [`l${at}`,
    [x + east, y + SURFACE, z - MIRROR_PAST]]));
  const lectern = mirrorPairs(node, center, lecternLight, lecternSpots);
  const overhead = mirrorPairs(node, center, overLectern, lecternSpots);
  photograph(node, "partial-lectern");
  fillBlocks(node, `${x - MIRROR_GLASS_WEST} ${y} ${z} ${x - MIRROR_GLASS_WEST} ${y} ${z}`, RED_GLASS);
  const colored = mirrorPairs(node, center, overLectern, lecternSpots);
  const tinted = volumesOf(must(node, "luminel:status")).colored;
  if (reshaped) {
    skip("partial-blocks mirrored stairs", "this version's setblock shapes stairs by their neighbors",
      `set as ${shapes.join(" and ")}`);
  } else {
    expect(outer && stairs.lit >= MIRROR_STAIRS_LIT && stairs.most <= MIRROR_STAIRS_SAME,
      "the pad beside an outer corner of stairs reads as beside its mirror image under a mirrored shadow edge",
      `set as ${shapes.join(" and ")}; the pairs ${stairs.rises.map(([a, b]) => `+${a} and +${b}`).join(", ")}`);
  }
  expect(lectern.lit >= LIT && lectern.most < STILL,
    "the pad north of a lectern lit from the north reads as south of it lit from the south",
    `the pairs ${lectern.rises.map(([a, b]) => `+${a} and +${b}`).join(", ")}`);
  expect(overhead.lit >= LIT && overhead.most < STILL,
    "the pad north of a lectern reads as south of it, lit from over it",
    `the pairs ${overhead.rises.map(([a, b]) => `+${a} and +${b}`).join(", ")}`);
  expect(tinted >= 1 && colored.lit >= LIT && colored.most < STILL,
    "with red glass in its volume, both colored and partial, the pad north of the lectern still reads as south",
    `${tinted} volumes colored; the pairs ${colored.rises.map(([a, b]) => `+${a} and +${b}`).join(", ")}`);
}

function checkPartialBlocks(node, start) {
  const center = layPad(node, start);
  const parts = [checkPartialRooms, checkPartialDoor, checkPartialRails, checkPartialTreads, checkPartialFloors,
    checkPartialSteps, checkPartialShelf, checkPartialShelfEnd, checkPartialLecternLit, checkPartialLecternBehind,
    checkPartialMirrors];
  for (const part of parts) {
    try {
      part(node, center);
    } finally {
      send(node, `?server fill ${aroundCenter(center, PAD_CLEAR, 0, PAD_CLEAR_HIGH)} minecraft:air; `
        + "luminel:shadows on; ?luminel:light clear");
      must(node, `camera at ${pos(over(center, CAMERA_HEIGHT))} look ${pos(center)}; wait ${SETTLE}`);
    }
  }
}

/** The volumes worked out so far and those shown colored, as the status reports them. */
function volumesOf(status) {
  const [, made, colored] = /(\d+) made, \d+ held, (\d+) colored/.exec(status.pass);
  return { made: Number(made), colored: Number(colored) };
}

/**
 * Places and breaks glass by a lit light, watched from its first end, `at`: every frame must show it whole, standing
 * in for its blocks if it `standsIn`, and each change must work its volume out again, colored while glass stands.
 */
function blink(node, center, at, what, standsIn = false) {
  const steps = BLINK_BLOCKS.map((block) => `server fill ${wallBlocks(center)} minecraft:${block}; `
    + `wait ${BLINK_TICKS}t; luminel:status`);
  const replies = mustAll(node, `luminel:status; luminel:watch start ${pos(at)}; ${steps.join("; ")}`);
  const { rows } = must(node, "luminel:watch stop");
  const volumes = replies.filter((reply) => reply.pass !== undefined).map(volumesOf);
  const held = rows.filter((row) => !row.showed || row.fading);
  const plain = standsIn ? rows.filter((row) => row.stands_in === 0).length : 0;
  const remade = volumes.slice(1).every((now, step) => now.made > volumes[step].made);
  const colored = volumes.slice(1).map((now) => now.colored);
  const glassAt = BLINK_BLOCKS.map((block) => block !== "air");
  expect(rows.length >= BLINK_TICKS && held.length === 0 && plain === 0 && remade
    && colored.every((count, step) => (count > 0) === glassAt[step]),
  `glass placed and broken by ${what} leaves it shown throughout, its volume worked out again, colored by glass`,
  `${rows.length} frames, ${held.length} held back or faded${standsIn ? `, ${plain} standing in for none` : ""}; `
    + `volumes made ${volumes.map((v) => v.made).join(", ")}, colored after each change ${colored.join(", ")}`);
}

function checkGlassDoorway(node, start) {
  const center = layPad(node, start);
  const spots = Object.fromEntries(DOORWAY_SPOTS.map((off, at) => [`p${at}`, over(onPad(center, off), SURFACE)]));
  const [x, y, z] = over(center, LIGHT_HEIGHT).map(Math.floor);
  const cell = `${x} ${y} ${z} ${x} ${y} ${z}`;
  const floor = Math.floor(center[1]);
  const doorway = `${x + WALL_EAST} ${floor} ${z} ${x + WALL_EAST} ${floor + WALL_HIGH - 1} ${z}`;
  try {
    fillBlocks(node, cell, `light[level=${STAND_IN_GLASS_LEVEL}]`);
    fillBlocks(node, wallBlocks(center), "glass");
    fillBlocks(node, doorway, "air");
    const dark = readPoints(node, "", spots, DOORWAY_SPOT);
    must(node, `${addLight("lamp", over(center, LIGHT_HEIGHT), DOORWAY_COLOR, WALL_REACH)} standin=on; `
      + `wait ${SETTLE}`);
    const through = {};
    const walls = [["clear", "glass", true], ["red", RED_GLASS, true], ["shut", RED_GLASS, false]];
    for (const [name, block, door] of walls) {
      fillBlocks(node, wallBlocks(center), block);
      if (door) {
        fillBlocks(node, doorway, "air");
      }
      through[name] = readPoints(node, "", spots, DOORWAY_SPOT);
      photograph(node, `glass-doorway-${name}`);
    }
    const names = Object.keys(spots);
    const apart = (name) => Math.max(...["r", "b"].map((ch) => Math.abs(tint(through.red[name], ch)
      - tint(through.clear[name], ch))));
    const moved = names.map((name) => Math.round(apart(name)));
    const bluer = names.map((name) => Math.round(through.clear[name].b - dark[name].b));
    const pastWall = names.filter((name, at) => DOORWAY_SPOTS[at] >= DOORWAY_PAST_WALL);
    const reddened = Math.round(Math.max(...pastWall.map((name) => tint(through.shut[name], "r")
      - tint(through.clear[name], "r"))));
    const lit = bluer.every((rise) => rise >= DOORWAY_BLUER);
    expect(moved.every((most) => most < STILL) && lit && reddened >= GLASS_REDDER,
      "a cool white light standing in lights the pad past a doorway in red glass in the hue it has past clear glass",
      `along the doorway's line, the most its redness or blueness moves from clear glass ${moved.join(", ")}; `
        + `past clear glass the light raises blue by ${bluer.join(", ")}; with the doorway shut, red glass reddens it `
        + `past the wall's top by ${reddened}`);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, `?server fill ${cell} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

function checkGlassBlink(node, start) {
  const center = layPad(node, start);
  const at = over(center, LIGHT_HEIGHT);
  try {
    must(node, `${addLight("lamp", at, "white", WALL_REACH)}; wait ${SETTLE}`);
    blink(node, center, at, "a lit light");
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, "luminel:light remove lamp");
  }
}

function checkGlassBlinkStrip(node, start) {
  const center = layPad(node, start);
  const [x, y, z] = center.map(Math.floor);
  const lies = x + WALL_EAST - BLINK_STRIP_OFF;
  const ends = [-ON_GLASS_HALF, ON_GLASS_HALF].map((off) => [lies, center[1] + ON_GLASS_HIGH, center[2] + off]);
  const high = Math.floor(center[1] + ON_GLASS_HIGH);
  const cells = `${x} ${high} ${z - ON_GLASS_HALF} ${x} ${high} ${z + ON_GLASS_HALF}`;
  try {
    fillBlocks(node, cells, `light[level=${BLINK_STRIP_LEVEL}]`);
    must(node, `luminel:light add strip ${ends.map(pos).join(" ")} color=white reach=${ON_GLASS_REACH} `
      + `facing=-1,0,0 standin=on; wait ${SETTLE}`);
    blink(node, center, ends[0], "a strip standing in on its face", true);
  } finally {
    send(node, `?server fill ${wallBlocks(center)} minecraft:air`);
    send(node, `?server fill ${cells} minecraft:air`);
    send(node, "luminel:light remove strip");
  }
}

function checkBlockShapes(node) {
  const census = must(node, "luminel:shapes", 120);
  const rows = census.rows ?? [];
  const told = (row) => `${row.block} ${row.wrapping} of ${row.states}${row.by ? ` (${row.by})` : ""}`;
  const game = rows.filter((row) => row.block.startsWith(GAME_NAMESPACE));
  const found = Object.fromEntries(game.map((row) => [row.block, [row.wrapping, row.states, row.by]]));
  const others = rows.filter((row) => !row.block.startsWith(GAME_NAMESPACE));
  expect(JSON.stringify(found) === JSON.stringify(WRAPPING_BLOCKS),
    "of every block state of the game's own, those whose open part wraps their shape are a lectern's, an end portal"
      + " frame's with its eye and a piston head's", game.map(told).join(", ")
      + (others.length ? `; of other mods' ${others.map(told).join(", ")}` : ""));
  expect(census.shapes < census.most_shapes && census.most_points < census.cap,
    "every shape is named, short of the most the grids can name, and none keeps as many open points as the cap",
    `${census.shapes} shapes of at most ${census.most_shapes}, of ${census.states} states; ${census.most_points} open`
      + ` points at most, of ${census.cap}`);
  const passing = Object.entries(PASSING_BLOCKS).map(([block, why]) => [block, census[block], why]);
  expect(passing.every(([, said, why]) => said.startsWith(why)), "a brewing stand and a bell let light through whole",
    passing.map(([block, said]) => `${block}: ${said}`).join("; "));
}

export const CHECKS = [
  { name: "room", needs: ["drawing"], run: checkRoom,
    about: "a red and a blue light in a closed room tint the floor, each its own" },
  { name: "walls", needs: ["drawing", "shadows"], run: checkWalls,
    about: "a wall keeps a light off the pad behind it, unless shadows are off" },
  { name: "mounted", needs: ["drawing", "shadows"], run: checkMounted,
    about: "a strip on a wall's face and a light inside a lamp block light round them" },
  { name: "lamp-faces", needs: ["drawing", "volumes"], run: checkLampFaces,
    about: "lamps in a floor and in a wall light what their open faces see: a stone wall beside them the same as with"
      + " shadows off, and nothing past a second layer of lamps" },
  { name: "clear-box", needs: ["drawing", "volumes"], run: checkClearBox,
    about: "lights' clear boxes reaching into the pad and a wall beside them draw the frame as held to their clear"
      + " cells, pixel by pixel" },
  { name: "glass-tint", needs: ["drawing", "glass-tint"], run: checkGlassTint,
    about: "a white light behind red glass or panes lights the pad beyond red; clear glass passes, tinted stops it" },
  { name: "glass-strip", needs: ["drawing", "glass-tint"], moonWhole: true, run: checkGlassStrip,
    about: "a white strip lying on red glass or a pane, facing away, lights the room before it white" },
  { name: "glass-stand-in", needs: ["drawing", "glass-tint", "stand-ins"], run: checkGlassStandIn,
    about: "a white light standing in behind a red pane leaves red past it, none of its block's warm light" },
  { name: "glass-doorway", needs: ["drawing", "glass-tint", "stand-ins"], moonWhole: true,
    run: checkGlassDoorway,
    about: "a cool white light standing in keeps its hue past a doorway in red glass, as past one in clear glass" },
  { name: "glass-blink", needs: ["drawing", "glass-tint"], run: checkGlassBlink,
    about: "glass placed and broken by a lit light leaves it shown every frame, its volume worked out again" },
  { name: "glass-blink-strip", needs: ["drawing", "glass-tint", "stand-ins"], run: checkGlassBlinkStrip,
    about: "glass placed and broken by a strip standing in on its face leaves it shown every frame, likewise" },
  { name: "block-shapes", needs: [], run: checkBlockShapes,
    about: "every block state walked: only a lectern, an eyed end portal frame and a piston head wrap their shape" },
  { name: "partial-blocks", needs: ["drawing", "shadows", "stand-ins"], run: checkPartialBlocks,
    about: "slabs, stairs, closed doors and trapdoors keep a light from the room past them, the open side lit" },
];
