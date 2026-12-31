package dev.luminel.playtest;

import dev.blockpilot.api.ArgType;
import dev.blockpilot.api.Args;
import dev.blockpilot.api.BlockpilotApi;
import dev.blockpilot.api.CommandContext;
import dev.blockpilot.api.CommandException;
import dev.blockpilot.api.CommandSpec;
import dev.blockpilot.api.Fields;
import dev.blockpilot.api.Position;
import dev.blockpilot.api.Result;
import dev.blockpilot.api.Row;
import dev.luminel.Luminel;
import dev.luminel.LuminelClient;
import dev.luminel.api.BlockBox;
import dev.luminel.api.Light;
import dev.luminel.api.LightStatus;
import dev.luminel.api.LuminelApi;
import dev.luminel.api.PointLight;
import dev.luminel.api.SegmentLight;
import dev.luminel.api.SpotLight;
import dev.luminel.api.SpotMask;
import dev.luminel.backend.BackendSelector;
import dev.luminel.client.Colors;
import dev.luminel.client.LightGrid;
import dev.luminel.compat.Sable;
import dev.luminel.lights.DrawnLight;
import dev.luminel.lights.Inspection;
//? if fabric && >=26.4
/*import dev.luminel.playtest.platform.PassDraws;*/
import dev.luminel.playtest.platform.SetupMask;
import dev.luminel.render.DepthLights;
import dev.luminel.render.LightDetail;
import dev.luminel.render.MovingLights;
import dev.luminel.render.PassTiming;
import dev.luminel.render.ShadingCounts;
import dev.luminel.render.ShapeCensus;
import dev.luminel.render.StandIns;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
//? if >=1.21.11 {
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.gui.components.debug.DebugScreenEntryStatus;
//?}
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
//? if <26.3 {
import org.lwjgl.glfw.GLFW;
//?} else
/*import org.lwjgl.sdl.SDLVideo;*/

/**
 * The commands Luminel gives Blockpilot for the play tests (tools/playtest.mjs), in its {@code luminel:} namespace,
 * each described by its help: they place a script's lights by name through the public API as the test owner
 * {@value ScriptLights#OWNER}, hold the settings a check needs and report what is drawn. Built only into development
 * runs, and handed the client by {@code dev.luminel.PlayTests} when Blockpilot is loaded.
 */
public final class PlayTestCommands {
    /** The group Blockpilot's help lists the commands under. */
    private static final String HELP_GROUP = "luminel";
    /** The word that lets the backend's pick go back to the order of preference. */
    private static final String AUTO = "auto";
    /** The setting holding a frame the sky path would draw to the stand-in shader. */
    private static final String STAND_IN = "standin";
    /** The settings reading a texel of the game light's grids once for the blocks sharing it, or once for each. */
    private static final String ONCE = "once";
    private static final String EACH = "each";
    private static final String ASKED = "asked";
    private static final String ALWAYS = "always";
    private static final String WHOLE = "whole";
    private static final String SPACED = "spaced";
    /** The prefix of the names a grid's lights are placed by: grid0, grid1, ... */
    private static final String GRID_NAME = "grid";
    /** The words that draw the lights under a shader pack, or leave them out under one. */
    private static final String DRAW = "draw";
    private static final String SKIP = "skip";
    /** What parts the numbers of an option holding several: a spot light's two cone angles, a box's six corners. */
    private static final String LIST_SEPARATOR = ",";
    /** The numbers of a box option: its two corners' x, y and z. */
    private static final int BOX_NUMBERS = 6;
    /** How finely drawn_set takes a light's ends: to a 16th of a block. */
    private static final double SIXTEENTHS = 16;
    /** The words that turn shadows on and off. */
    private static final String ON = "on";
    private static final String OFF = "off";
    /** The word that shows the debug screen without the game's figure for the GPU's use, where the game lets it. */
    private static final String PLAIN = "plain";
    /** The word that draws the play tests' glow over Luminel's light. */
    private static final String OVER = "over";
    /** The blend that adds the glow to the picture. */
    private static final String ADD = "add";
    /** The blend that draws the glow as overlay quads. */
    private static final String OVERLAY = "overlay";
    /** The facing of a glow standing upright. */
    private static final String WEST = "west";
    /** The texture words for the play tests' own two texels ({@link TexelPair}): green and blue, white and clear. */
    private static final String PAIR = "pair";
    private static final String CLEAR = "clear";
    /** The word that has the game load its resources again. */
    private static final String RELOAD = "reload";
    /** The words that have the script's lights follow a ship's pose, or none. */
    private static final String SHIP = "ship";
    private static final String NONE = "none";
    /** The word that has the script's lights sway to and fro along x, a step a tick. */
    private static final String SWAY = "sway";
    /** The words that have the player bear the script's lights, and that leave them where they were last drawn. */
    private static final String BEARER = "bearer";
    private static final String HELD = "held";
    /** The words that have the script's two groups set at once give their lights by key, by index or by place. */
    private static final String KEY = "key";
    private static final String ORDER = "order";
    private static final String PLACE = "place";
    /** The words that light the lamps on Create's contraptions, or ask where a place of one is in the world. */
    private static final String LAMPS = "lamps";
    private static final String WORLD = "world";
    /** The word for a mask made at run time, a ring; its side in pixels and its edges, in shares of the side. */
    private static final String RING = "ring";
    private static final int RING_SIDE = 64;
    private static final double RING_INNER = 0.3;
    private static final double RING_OUTER = 0.45;
    /** How the client level takes a block's change from the server: updating all and keeping the shape it knows. */
    private static final int SERVER_BLOCK_CHANGE = Block.UPDATE_ALL | Block.UPDATE_KNOWN_SHAPE;
    /** The light level of a block luminel:light places beside a light it passes, unless given. */
    private static final int PLACED_LEVEL = 12;

    private final LuminelClient client;
    private final ScriptLights lights = new ScriptLights();
    /** The glow luminel:glow draws, as a mod draws its own. */
    private final Glow glow = new Glow(lights);
    /** The debug screen luminel:debugscreen shows and hides. */
    private final DebugScreen debugScreen = new DebugScreen();
    /** The frames by light shader since luminel:shadings last answered, which no status read cuts. */
    private final ShadingCounts.Window shadings;
    /** The lamps on Create's contraptions, once a script has first asked for them. */
    private ContraptionLamps contraptionLamps;
    /** The frames recorded since luminel:watch started, or null while nothing is watched. */
    private WatchedFrames watched;
    /** The frames' work recorded since luminel:work started, or null while none is. */
    private WorkFrames work;
    /** The pose by which the player last bore the script's lights. */
    private BearerPose bearer = new BearerPose(0);

    private PlayTestCommands(LuminelClient client) {
        this.client = client;
        shadings = client.depthLights().shadingWindow();
    }

    /** Gives Blockpilot the commands, while the mod loads (see {@code dev.luminel.PlayTests}). */
    public static void register(LuminelClient client) {
        PlayTestCommands commands = new PlayTestCommands(client);
        MarkedPanel.register();
        SetupMask.register();
        //? if fabric && >=26.4
        /*PassDraws.register(HELP_GROUP);*/
        DepthCapture.register(HELP_GROUP, client);
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("status", (context, args) -> commands.status())
            .group(HELP_GROUP)
            .help("which backend draws and how: the one drawing, whether it draws, the one that would draw were the"
                + " pick not held, the lights placed and drawn, the pass's cost, whether a shader pack is in use and"
                + " the ships near")
            .field("backend", "the backend that drew the last frame: depth, veil, shaderpack (the shader pack draws"
                + " the lights itself) or none")
            .field("drawing", "whether light is drawn, as the API tells mods")
            .field("kinds", "the kinds of light drawn, as the API tells mods: PointLight, SegmentLight, SpotLight")
            .field("available", "the backend that would draw were the pick not held; none where nothing can draw")
            .field("held", "the backend the pick is held to by luminel:backend, or auto")
            .field("max", "the most lights drawn at once: the backend's cap, or the player's maxLights where lower")
            .field("lights", "the lights placed by every owner")
            .field("test", "the lights placed by luminel:light and luminel:grid")
            .field("drawn", "the lights the last frame handed its backend, fading ones among them")
            .field("drawn_set", "a hash of where the lights the last frame drew lie, the same for the same lights in"
                + " any order")
            .field("quads", "the quads mods added to the last frame after its lights, every mod's together")
            .field("fps", "the frames the game drew in the last second, which its frame-rate limit for a client"
                + " without input cuts")
            .field("choose_ms", "what choosing each frame's lights cost the processor of late, in ms a frame")
            .field("choose_most_ms", "the longest a frame's choice of its lights took of late, in ms")
            .field("pass", "what the backend's pass costs, as its report says, or none")
            .field("iris", "whether Iris is loaded")
            .field("shader_pack", "whether an Iris shader pack is in use")
            .field("under_packs", "draw where the lights are drawn under a shader pack, skip where every backend"
                + " stands down under one, the default")
            .field("shadows", "whether solid blocks stop light, as the API tells mods: false where the backend"
                + " drawing cannot, or luminel:shadows has turned them off")
            .field("stand_ins", "whether a light told to stand in for its block's game light does, as the API tells"
                + " mods: only under Luminel's own renderer")
            .field("after_lights", "whether mods are told once each frame's light is on the picture, as the API tells"
                + " mods: only while Luminel's own renderer draws")
            .field("spot_masks", "whether spot lights shine through their masks, as the API tells mods")
            .field("haze", "whether spot lights' beams show in the air, as the API tells mods")
            .field("keeps_full_bright", "whether pixels marked full-bright are left as drawn once a mod marks, as the"
                + " API tells mods")
            .field("marks_full_bright", "whether any mod marks pixels full-bright, the test owner by luminel:marks")
            .field("standing_in", "the lights told to stand in, the blocks they stand in for, how many of them are"
                + " out of range and how many stand in for none")
            .field("worked_out", "how often the game's light without a cluster of such blocks has been worked out")
            .field("terrain", "how Luminel's own renderer's game light grids and stand-ins take a change of light or of"
                + " a block: as the game's terrain shows it, with the sections it is building, or a frame later while"
                + " no swap of a built section is seen, as under a renderer replacing the game's")
            .field("copies", "whether Luminel's own renderer holds its copies of the main target, which it frees five"
                + " seconds after the last lit frame")
            .field("light_detail", "which pixels Luminel's own renderer is set to shade (auto, full, half, third or"
                + " quarter), and how far apart those lay in the frame last lit, 1 for every one: not drawn with none"
                + " lit, and refused where the device refused the target for fewer")
            .field("translucents_half", "whether the frame Luminel's own renderer last lit drew its second pass, over"
                + " translucent geometry, at only some pixels")
            .field("second_pass", "what became of that frame's second pass: drawn; left out, nothing it would light"
                + " lying within a light's reach, and the depth's copy with it; or none, the frame having no such pass")
            .field("moon_yield", "what the sky's light did in the frame Luminel's own renderer last lit: on, yielding"
                + " to the lights; kept whole, as luminel:moonyield off holds it; or no sky, the game light round the"
                + " camera holding none")
            .field("screen", "what the screen held in the frame Luminel's own renderer last lit: the view slopes it"
                + " spans, from the projection the level is drawn through, or unknown where the version cannot say;"
                + " and how many of the frame's lights were written, those wholly past its sides or behind the camera"
                + " left out")
            .field("shader", "the light shader Luminel's own renderer drew the frame last lit by: plain, screened into"
                + " the scene; sky, the sky path, the sky's light yielding to the lights with none standing in;"
                + " stand-in, a light standing in; or stand-in fading, one standing in still fading; each followed by"
                + " per light where the lights may show on a surface apart; none before any")
            .field("shadings", "how many frames Luminel's own renderer lit by each of those shaders since"
                + " luminel:shadings last answered, and how many of them at half the resolution where any were; this"
                + " read leaves them counting")
            .field("bins", "whether a pixel of Luminel's own renderer tries only the lights its depth's bin holds of"
                + " those its tile lists (on) or every one (off, as luminel:zbins off holds it), how many of the"
                + " bins held any light in the frame last lit, how many it cut into cells (luminel:zcells), and what"
                + " cutting has cost the CPU of late, its upload left out")
            .field("sable", "whether Sable's ships are read: Sable installed beside a companion Luminel reads, and"
                + " reading them has not failed")
            .field("ships", "how many of Sable's ships the last frame saw near the camera, at most "
                + Sable.MOST_NEAR + " within " + (int) Sable.NEAR_BLOCKS + " blocks; 0 without Sable")
            .field("ship_grids", "how many ships' grids of the blocks that stop light are kept, for the lights with"
                + " shadows aboard them or near them")
            .field("ship_blocks", "how many blocks that stop light those grids hold, as read so far")
            .field("ship_shadows", "whether the blocks of Sable's ships stop light: the backend drawing draws ships'"
                + " shadows, and luminel:shipshadows has not held them off")
            .field("translucents", "whether a second pass lights translucent geometry drawn after the lights, as water"
                + " and stained glass: our renderer draws, where the version has that pass, and neither the player's"
                + " setting translucents nor luminel:translucents has turned it off")
            .field("shader_transparency", "whether the game's transparency by shader is on: Fabulous graphics, or"
                + " 26.3's improved transparency")
            .field("particles", "whether the game's particles take the lights: lit and how many batches of them"
                + " Luminel's particle shader drew last frame, on with none drawn by it, or off, where our renderer"
                + " does not draw, a shader pack is in use, a resource pack replaces the game's particle shaders or"
                + " luminel:particles holds it off")
            .field("hand", "the first-person hand and what it holds: lit and how often the game took Luminel's"
                + " lightmap for the hand last frame, on with none taken, or off, where our renderer does not draw, a"
                + " shader pack is in use or luminel:hand holds it off")
            .field("block_lights", "the lights resource packs give blocks: the blocks and tags listed, and while any"
                + " is, the blocks found round the camera, the lights placed for them and what a frame spends on it")
            .field("entity_lights", "the lights resource packs give items and entities: the items, entities and tags"
                + " listed, and while any is, the entities looked at, those found lit, the lights placed and what a"
                + " frame spends on it")
            .field("block_lights_read", "how often the packs' light files have been read, once each time the game"
                + " loads its resources"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shadings", (context, args) -> commands.shadings())
            .group(HELP_GROUP)
            .help("how many frames Luminel's own renderer lit by each light shader since luminel:shadings last"
                + " answered, then counts afresh: the share of a scene's frames each shader draws, which no status"
                + " read cuts")
            .field("shadings", "each shader's frames, named as the status's shader names them, and how many of them"
                + " at half the resolution where any were"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("light", commands::light)
            .group(HELP_GROUP)
            .form(form -> form.keyword("op", "add", "move").arg("name", ArgType.WORD).arg("at", ArgType.POSITION)
                .optionalArg("to", ArgType.POSITION))
            .form(form -> form.keyword("op", "remove").arg("name", ArgType.WORD))
            .form(form -> form.keyword("op", "clear")
                .optional(blocks -> blocks.arg("at", ArgType.POSITION).arg("to", ArgType.POSITION)))
            .option("color", "a name (" + String.join(", ", Colors.names()) + ") or rrggbb; white unless given")
            .option("endcolor", "a segment's color at <to>, a name or rrggbb, its color running from <at>'s; the"
                + " same as color unless given")
            .option("reach", "how far the light reaches, in blocks; " + Light.DEFAULT_REACH + " unless given",
                ArgType.NUMBER)
            .option("falloff", "how much a point or spot light dims on the way to its reach, from 0 for the gentlest"
                + " to 1; 1 unless given", ArgType.NUMBER)
            .option("intensity", "how bright, from 0 to 1; 1 unless given", ArgType.NUMBER)
            .option("facing", "the way it faces, nx,ny,nz, lighting nothing behind it", ArgType.POSITION)
            .option("standin", "on to have it stand in for the game light of the blocks it lies in, off not to; off"
                + " unless given")
            .option("share", "its share of its blocks' game light standing in, from 0 to 1; 1 unless given",
                ArgType.NUMBER)
            .option("count", "how many lights it counts as, from 1 to " + (int) Light.MAX_COUNT + "; 1 unless given",
                ArgType.NUMBER)
            .option("box", "the blocks it also stands in for, two corner blocks x1,y1,z1,x2,y2,z2, or none; none"
                + " unless given")
            .option("aim", "a spot light's aim, dx,dy,dz, the same as its facing; makes the light at <at> a spot",
                ArgType.POSITION)
            .option("cone", "a spot light's inner and outer cones, degrees from its aim, inner,outer; makes the light"
                + " at <at> a spot, " + SpotLight.DEFAULT_INNER_ANGLE + LIST_SEPARATOR + SpotLight.DEFAULT_OUTER_ANGLE
                + " unless given")
            .option("mask", "the image a spot light shines through: a texture's id, " + RING + " for one made at run"
                + " time or none; none unless given")
            .option("maskangle", "the half-angle the image's longer side covers, in degrees; the outer cone's unless"
                + " given", ArgType.NUMBER)
            .option("maskoutside", "the share of light let past the image's edge, from 0 to 1; 0 unless given",
                ArgType.NUMBER)
            .option("maskup", "the way the image's top points, x,y,z; up unless given", ArgType.POSITION)
            .option("haze", "how thick the air looks in a spot light's beam, from 0 to 1", ArgType.NUMBER)
            .option("lens", "the radius of a spot light's lens, which its beam starts as wide as, in blocks",
                ArgType.NUMBER)
            .option("group", "a or b: places it in that one of the script's two groups given their lights at once, as"
                + " luminel:groups says, passing it from the other in the same tick, which sets its lights first; one"
                + " by one with a handle unless given, but moved in the group it is in; with clear, clears that group"
                + " alone")
            .option("place", "with add or move, first sets the client level's block there to a light block of"
                + " placelevel, as a block placed beside a run reaches the client in the tick its lights are passed",
                ArgType.POSITION)
            .option("placelevel", "the light level of the block place sets, 0 to 15; " + PLACED_LEVEL + " unless given",
                ArgType.NUMBER)
            .option("placeto", "with place, the far corner of the light blocks it sets, from place to there; place's"
                + " block alone unless given", ArgType.POSITION)
            .option("touch", "on, with add or move, first has the client level rebuild the blocks from <at> to <to> and"
                + " tell of each as changed, its state kept, as a mod rewriting its run's states without changing the"
                + " light they give; off unless given")
            .option("relevel", "with add or move, first sets the client level's light blocks from <at> to <to> to light"
                + " blocks of that level, 0 to 15, after place, as a mod rewriting its run's states with another light",
                ArgType.NUMBER)
            .option("immediate", "on to set the client's blocks, with clear's corners or place, as the player's own"
                + " change (Block.UPDATE_IMMEDIATE), which the game builds at once where prioritizeChunkUpdates says;"
                + " off unless given")
            .help("places a light by a name of the script's (a point at <at>, a segment from <at> to <to>, or a spot at"
                + " <at> given an aim or a cone), sets the one placed by it already, moves it keeping what is not"
                + " given, or takes it away; clear takes every light of the script's away, given <at> and <to> first"
                + " setting the client's blocks between them to air in the same call, as a lamp switched off reaches"
                + " the client with its mod's lights taken away")
            .field("group", "the group given its lights at once that holds it, a or b, where one does")
            .field("name", "the light's name")
            .field("kind", "point, segment or spot")
            .field("at", "the point, the segment's first end or the spot")
            .field("to", "the segment's other end")
            .field("end_color", "the segment's color at its other end, where its color runs from the first's")
            .field("cone", "the spot's inner and outer cones, in degrees from its aim")
            .field("mask", "the image the spot shines through with its settings, where it has one")
            .field("stands_in_for", "for a light told to stand in, how many blocks' game light it stands in for now")
            .field("in_range", "for a light told to stand in, whether it lies near enough the camera to stand in: in"
                + " the grid of the game's light round it, in a loaded chunk, among the nearest blocks stood in for")
            .field("count", "the script's lights placed now")
            .example("luminel:light add lamp 10.5,-58.5,3.5 color=red reach=3"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("groups", commands::groups)
            .group(HELP_GROUP)
            .keyword("way", KEY, ORDER, PLACE)
            .help("has the script's two groups given their lights at once, a and b, both sharing keys, give them by"
                + " key, each light's name, as lists in the order of the names, or by where each lies, emptying both,"
                + " so that a light passed from one to the other can be seen kept by its key or place or matched by"
                + " index")
            .field("way", "key, order or place, as asked")
            .example("luminel:groups order"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("lights", (context, args) -> commands.lights())
            .group(HELP_GROUP)
            .help("the script's lights placed, a row each by name: kind, ends, color, reach, intensity, the lights it"
                + " counts as where not 1, facing, and for a light told to stand in how many blocks' game light it"
                + " stands in for")
            .field("count", "the script's lights placed now"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shapes", (context, args) -> commands.shapes())
            .group(HELP_GROUP)
            .help("walks every block state the game registers through the shapes Luminel's grids name, a row for each"
                + " block whose open part wraps its shape: how many of its states do, of how many, and the property"
                + " values only those share")
            .field("states", "the block states walked")
            .field("shapes", "the shapes named among them")
            .field("most_shapes", "the most shapes the grids can name, past which a block's shape lets light through")
            .field("most_points", "the most open points any shape keeps, its own or on a side")
            .field("cap", "the most a shape may keep, past which it would lose its mirror symmetry")
            .field("brewing_stand", "why a brewing stand lets light through whole, or what stops it")
            .field("bell", "why a bell lets light through whole, or what stops it"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("grid", commands::grid)
            .group(HELP_GROUP)
            .form(form -> form.arg("count", ArgType.INT)
                .optional(more -> more.arg("spacing", ArgType.NUMBER).optionalArg("reach", ArgType.NUMBER)))
            .help("places <count> lights, named grid0, grid1, ..., in a square round the player at their eye height,"
                + " <spacing> blocks apart (" + LightGrid.DEFAULT_SPACING + " unless given), of that reach")
            .field("count", "the script's lights placed now")
            .example("luminel:grid 300 2 4"));
        List<String> holds = Stream.concat(Stream.of(AUTO), client.selector().ids().stream()).toList();
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("backend", commands::backend)
            .group(HELP_GROUP)
            .keyword("backend", holds.toArray(String[]::new))
            .help("holds the pick of the backend to one by its id from the next frame, none drawing nothing, so a"
                + " check that light is drawn can be seen to fail; auto lets it pick the best again")
            .field("held", "the backend the pick is held to, or auto")
            .field("available", "the backend that would draw were the pick not held")
            .example("luminel:backend none"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shaderpacks", commands::shaderPacks)
            .group(HELP_GROUP)
            .keyword("under_packs", DRAW, SKIP)
            .help("from the next frame draws the lights under a shader pack, over its picture, or leaves them out"
                + " under one, every backend standing down, as the player's setting drawUnderShaderPacks does")
            .field("under_packs", "draw or skip")
            .field("available", "the backend that would draw were the pick not held; none under a pack skipped")
            .example("luminel:shaderpacks draw"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shadows", commands::shadows)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame lets solid blocks stop the lights of the groups that ask, or lets every light"
                + " pass walls to its reach, as the player's setting shadows does")
            .field("setting", "on or off, as asked")
            .field("shadows", "whether shadows are drawn now, as the status will say from the next frame: false"
                + " where the backend drawing cannot")
            .example("luminel:shadows off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shipshadows", commands::shipShadows)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame lets the blocks of Sable's ships stop the lights, or holds ships' shadows off,"
                + " so that a check of a ship's shadow can be seen to fail")
            .field("setting", "on or off, as asked")
            .field("ship_shadows", "whether ships' shadows are drawn now, as the status will say from the next frame:"
                + " false where the backend drawing draws none")
            .example("luminel:shipshadows off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("gamefog", commands::gameFog)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer fog the lights as the game fogged the surfaces they"
                + " light, or draw them unfogged, so that the check of the game's fog can be seen to fail")
            .field("setting", "on or off, as asked")
            .example("luminel:gamefog off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("borders", commands::borders)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("shows the chunk borders or hides them, as F3 and G do; the game draws them on top of everything")
            .field("setting", "on or off, as asked")
            .example("luminel:borders on"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("translucents", commands::translucents)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer light translucent geometry by its second pass, or"
                + " leave it unlit, as the player's setting translucents does, so that a check of lit water or glass"
                + " can be seen to fail")
            .field("setting", "on or off, as asked")
            .field("translucents", "whether translucent geometry is lit now, as the status will say")
            .example("luminel:translucents off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("particles", commands::particles)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has the game's particles take the lights, or leaves them in the game's light"
                + " alone, so that the check of lit particles can be seen to fail")
            .field("setting", "on or off, as asked")
            .field("particles", "whether particles are lit now, as the status will say")
            .example("luminel:particles off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("hand", commands::hand)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has the first-person hand and what it holds take the lights, or leaves them in"
                + " the game's light alone, so that the check of the lit hand can be seen to fail")
            .field("setting", "on or off, as asked")
            .field("hand", "whether the hand is lit now, as the status will say")
            .example("luminel:hand off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("translucentskip", commands::translucentSkip)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer leave its second pass out of a frame in which"
                + " nothing it would light lies within a light's reach, as players have it, or draw it in every frame,"
                + " so that what the pass lights can be seen not to change")
            .field("setting", "on or off, as asked")
            .example("luminel:translucentskip off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("translucenthalf", commands::translucentHalf)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer shade its second pass, over translucent geometry, at"
                + " half the resolution wherever it shades the first so, as players have it, or always at full, so"
                + " that the two can be held alike")
            .field("setting", "on or off, as asked")
            .example("luminel:translucenthalf off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("quadpull", commands::quadPull)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer draw mods' quads a hair nearer than they lie, as"
                + " players have it, or where they lie, so that a quad exactly on a block's face is seen to fight it")
            .field("setting", "on or off, as asked")
            .example("luminel:quadpull off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("window", commands::window)
            .group(HELP_GROUP)
            .form(form -> form.arg("width", ArgType.INT).arg("height", ArgType.INT))
            .help("resizes the game's window to <width> by <height> screen points, as a player dragging its corner, so"
                + " that what Luminel keeps at the window's size is seen made again")
            .field("was_width", "the window's width before, in screen points")
            .field("was_height", "its height before")
            .example("luminel:window 800 450"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("haze", commands::haze)
            .group(HELP_GROUP)
            .keyword("setting", SPACED, WHOLE)
            .help("from the next frame has spot lights' beams worked out as far apart as players have them, or at"
                + " every pixel to hold those to; answers what the last frame drew")
            .field("beams", "the beams the last frame drew")
            .field("target", "the size of the target beams add up in, or none while none is kept")
            .example("luminel:haze whole"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("surfacegrid", commands::surfaceGrid)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer take surfaces' colors from the grid of the blocks'"
                + " own colors where the picture is too dim to tell them, or read them off the picture alone, so"
                + " that the check of a dim wall can be seen to fail")
            .field("setting", "on or off, as asked")
            .example("luminel:surfacegrid off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("facenormals", commands::faceNormals)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer take a surface within the depth's noise of a world"
                + " axis for facing along it, or keep every normal as rebuilt from the depth, so that the check of"
                + " hatching on a wall can be seen to fail")
            .field("setting", "on or off, as asked")
            .example("luminel:facenormals off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("moonyield", commands::moonYield)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer lower the sky's light on a surface as far as the"
                + " lights add to it, as an eye adapted to them sees it and as players have it, or keep it whole on"
                + " the same path, so that the wall gradient's moon can be seen to stay")
            .field("setting", "on or off, as asked")
            .example("luminel:moonyield off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("skypath", commands::skyPath)
            .group(HELP_GROUP)
            .keyword("setting", AUTO, STAND_IN)
            .help("from the next frame has Luminel's own renderer draw a frame whose sky's light yields to the lights,"
                + " with none standing in, by the sky path, as players have it, or by the stand-in shader, as before"
                + " that path, so that the two can be seen to draw it alike")
            .field("setting", "auto or standin, as asked")
            .example("luminel:skypath standin"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("shipstandins", commands::shipStandIns)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has a light of Luminel's own renderer standing in aboard a Sable ship light the"
                + " world round the ship as its blocks' game light would there, as players have it, or not, so that"
                + " the check of a wall beside a ship can be seen to fail")
            .field("setting", "on or off, as asked")
            .example("luminel:shipstandins off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("zbins", commands::depthBins)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has a pixel of Luminel's own renderer try only the lights both its tile and its"
                + " depth's bin hold, as players have it, or every light its tile lists, every bin holding every"
                + " light, as before the bins, so that the two can be seen to draw alike")
            .field("setting", "on or off, as asked")
            .example("luminel:zbins off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("zcells", commands::depthCells)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has a pixel of Luminel's own renderer read its tile's set cut to its depth's"
                + " bin, as players have it, or its tile's whole set, cut by the bin alone, as before the cells, so"
                + " that the two can be seen to draw alike and be timed apart")
            .field("setting", "on or off, as asked")
            .example("luminel:zcells off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("ownskip", commands::ownSkip)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has a pixel of Luminel's own renderer on a light's own block skip the lights"
                + " standing in, and the half-resolution pass leave it as shown where only they reach it, as players"
                + " have it, or shade it with them, as before, so that the two can be seen to draw alike")
            .field("setting", "on or off, as asked")
            .example("luminel:ownskip off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("masks", commands::masks)
            .group(HELP_GROUP)
            .keyword("setting", ASKED, ALWAYS)
            .help("from the next frame has the programs drawing lights through their masks draw only a frame with such"
                + " a light, as players have it, or every frame, so that they can be seen to draw the others alike")
            .field("setting", "asked or always, as asked")
            .field("drawn", "whether those made for the last frame that asked for them are compiled and drew it")
            .example("luminel:masks always"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("texels", commands::texels)
            .group(HELP_GROUP)
            .keyword("setting", ONCE, EACH)
            .help("from the next frame has Luminel's own renderer read a texel of the game light's grids once for"
                + " the blocks sharing it, as players have it, or once for each block, as before, so that the two can"
                + " be seen to draw alike")
            .field("setting", "once or each, as asked")
            .example("luminel:texels each"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("surfaces", commands::surfaces)
            .group(HELP_GROUP)
            .keyword("setting", ONCE, EACH, WHOLE)
            .help("from the next frame has Luminel's own renderer work a pixel's surface out once in a frame with a"
                + " light standing in whose lights show on every surface alike, and once near the camera in one whose"
                + " lights show alike there, as players have it; for each light, as before, so that the two can be"
                + " seen to draw alike; or once throughout, wrong far off where lights hang in other light, which"
                + " such a frame must be seen to draw apart")
            .field("setting", "once, each or whole, as asked")
            .example("luminel:surfaces each"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("pause", commands::pause)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("pauses the game without its menu, as F3+Esc does, holding the lights' fades and the game light's"
                + " flicker while frames are still drawn, so that a frame with a light fading can be read twice"
                + " alike; or lets it go on. Waits counted in server ticks cannot run while it is paused")
            .field("setting", "on or off, as asked")
            .field("paused", "whether the game's pause screen is open now")
            .example("luminel:pause on"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("clearbox", commands::clearBox)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has each light's clear box in Luminel's own renderer reach into a whole layer"
                + " of solid blocks beside it, so the places read off their faces are seen whole unread, as players"
                + " have it, or stop at its clear cells' middles, as before, so that the two can be seen to draw alike")
            .field("setting", "on or off, as asked")
            .example("luminel:clearbox off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("detail", commands::lightDetail)
            .group(HELP_GROUP)
            .keyword("setting", Stream.of(LightDetail.values()).map(PlayTestCommands::detailWord)
                .toArray(String[]::new))
            .help("from the next frame has Luminel's own renderer shade its lights at every pixel (whole), or at every"
                + " 2nd, 3rd or 4th pixel of every such row (half, third, quarter), giving the rest the light of those"
                + " round them; auto picks by the window's size, as players have it")
            .field("setting", "the detail, as asked")
            .example("luminel:detail third"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("marks", commands::marks)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("has the test owner say through the API that its mod marks pixels full-bright, so the frames leave"
                + " those at the mark's alpha as drawn where the status keeps them, or that it marks none")
            .field("setting", "on or off, as asked")
            .field("marking", "whether any mod marks pixels full-bright now")
            .example("luminel:marks on"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("panel", commands::panel)
            .group(HELP_GROUP)
            .option("color", "the panel's color, a name or rrggbb; f0e0c0 unless given")
            .option("alpha", "its vertices' alpha, 0 to 255; the full-bright mark's unless given", ArgType.NUMBER)
            .help("from the next frame draws the full-bright panel every jukebox shows on its west face, a block"
                + " entity renderer's entityCutout square of the game's white texture at full brightness, as a sign"
                + " mod draws its faces, in that color and vertex alpha")
            .field("color", "the panel's color, rrggbb")
            .field("alpha", "its vertices' alpha")
            .field("joined", "whether the game made the panel's renderer, at a resource reload after it joined")
            .example("luminel:panel alpha=255"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("coarsedepth", commands::coarseDepth)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame has Luminel's own renderer read the depth as coarse as a 24-bit buffer holds it"
                + " at 3840 by 2054 pixels, against this window's pixels, or as it is")
            .field("setting", "on or off, as asked")
            .example("luminel:coarsedepth on"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("debugscreen", commands::debugScreen)
            .group(HELP_GROUP)
            .keyword("setting", ON, PLAIN, OFF)
            .help("shows the debug screen with the game's figure for the GPU's use, for which the game times each frame"
                + " with a timer query of its own, or without it (plain, from 1.21.11), or hides it as it was, so that"
                + " the pass's timer is seen beside it")
            .field("setting", "on, plain or off, as asked")
            .field("profiling", "whether the game times its frames now, as it does while the GPU's use shows")
            .example("luminel:debugscreen on"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("entityshadows", commands::entityShadows)
            .group(HELP_GROUP)
            .arg("most", ArgType.INT)
            .help("has that many of the nearest lights of items and entities cast shadows from the next tick, for"
                + " measuring what they cost; below 0 for as many as Luminel has cast them")
            .field("most", "how many cast shadows now: as asked, or Luminel's usual number for below 0")
            .example("luminel:entityshadows 16"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("packs", commands::packs)
            .group(HELP_GROUP)
            .form(form -> form.keyword("op", ON, OFF).arg("pack", ArgType.WORD))
            .form(form -> form.keyword("op", RELOAD))
            .help("turns the resource packs whose id holds <pack> on or off, as the player does on the resource pack"
                + " screen (colored_vanilla_lights is Luminel's built-in one), or has the game load its resources"
                + " again, as F3+T does; the game takes some ticks to load them")
            .field("in_use", "the ids of the resource packs in use once turned on or off")
            .field("reloading", "true once the game was told to load its resources again")
            .example("luminel:packs on colored_vanilla_lights"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("workers", commands::workers)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("from the next frame works the lights' visibility volumes out and marks the shadow mask on the"
                + " client's workers, as players have it, or on the render thread at once as each is handed over, every"
                + " one due in the frame, for comparing pictures")
            .field("setting", "on or off, as asked")
            .example("luminel:workers off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("smooth", commands::smooth)
            .group(HELP_GROUP)
            .keyword("setting", ON, OFF)
            .help("eases the color and intensity of the script's lights between ticks, as every group does unless"
                + " told not to, or draws each as set from the next frame")
            .field("setting", "on or off, as asked")
            .example("luminel:smooth off"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("pose", commands::pose)
            .group(HELP_GROUP)
            .form(form -> form.keyword("pose", SHIP).arg("at", ArgType.POSITION))
            .form(form -> form.keyword("pose", SWAY).arg("blocks", ArgType.NUMBER).arg("ticks", ArgType.INT))
            .form(form -> form.keyword("pose", BEARER, HELD))
            .form(form -> form.keyword("pose", NONE))
            .option("turning", "how fast a bearer's lights turn about them besides, in degrees a second; 0 unless"
                + " given", ArgType.NUMBER)
            .help("from the next frame has the script's lights follow the pose of the Sable ship whose plot holds"
                + " <at>, the lights read in its plot's coordinates, as a mod's own pose for a ship may give them; or"
                + " sway <blocks> to and fro along x over <ticks>, moved once a tick as a mod moving its lights from"
                + " its tick would, for timing the volumes of lights on the move; or bearer, which has the player bear"
                + " them, read from their feet and turned as they look, moved each frame as a mod's headlamp is; or"
                + " held, which leaves a bearer's lights where they were last drawn; or puts them back in the world's"
                + " coordinates")
            .field("pose", "ship, sway, bearer, held or none, as asked")
            .field("at", "for held, the place in the world of the bearer's feet as the lights were last drawn")
            .example("luminel:pose ship 20481034.5,130.5,20481034.5"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("contraption", commands::contraption)
            .group(HELP_GROUP)
            .form(form -> form.keyword("op", LAMPS).keyword("setting", ON, OFF))
            .form(form -> form.keyword("op", WORLD).arg("at", ArgType.POSITION).arg("local", ArgType.POSITION))
            .help("makes smooth quartz a lamp on Create's contraptions assembled from then on, lit as the guide has"
                + " mods light theirs (a red light 1.5 blocks over the block, following the contraption's pose) or"
                + " put out; or says where Create puts a place given in the coordinates of the contraption nearest"
                + " <at> in the world now, for a check to read the picture there")
            .field("lamps", "on or off, as asked")
            .field("world", "the place in the world, x, y and z in blocks")
            .example("luminel:contraption world 8.5,-58,-15.5 3.5,1,0.5"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("watch", commands::watch)
            .group(HELP_GROUP)
            .form(form -> form.keyword("op", "start").arg("at", ArgType.POSITION))
            .form(form -> form.keyword("op", "stop"))
            .help("from the next frame records, frame by frame, the colors, intensity and fade the light whose first"
                + " end lies at <at>, or else whose second end does, is handed to the backend with, the color at <at>"
                + " (at_color), how many blocks it is handed standing in for,"
                + " whether the backend showed it in the frame before rather than holding it back, the client tick"
                + " and partial tick the frame falls at, and how many sections of the window round the camera the game"
                + " light's textures held as read as the frame before was drawn, the first's and the second's, and"
                + " whether the second was handed to it, the shader that frame before was drawn by, what waited for the"
                + " terrain to show it then (builds in hand, the first grid's sections whose change of light waits, the"
                + " stand-ins' sections and blocks, the blocks stood in for, * while unsettled) and how far the light"
                + " has taken its blocks over (2 kept whole), how many frames our renderer's pass has been drawn in,"
                + " how many lights the frame has and whether the frame before drew it where it was drawn before"
                + " (held), as a block it came to lie in or left was not shown yet; stop ends it and answers a row a"
                + " frame, as its light was eased between ticks")
            .field("frames", "the frames recorded, at most ten seconds of them")
            .example("luminel:watch start 10.5,-58.5,3.5"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("work", commands::work)
            .group(HELP_GROUP)
            .keyword("op", "start", "stop")
            .help("from the next frame records, frame by frame, what our renderer's frame before cost the render thread"
                + " (the whole draw, the volumes, the mask and the stand-ins, in milliseconds) and what it left to do"
                + " (the volumes at work, the mask's planes marked of those held, the volumes made so far, whether the"
                + " stand-ins have settled and how often they were worked out), in place of any luminel:watch; stop"
                + " ends it and answers a row a frame")
            .field("frames", "the frames recorded, at most a minute of them")
            .example("luminel:work start"));
        BlockpilotApi.register(Luminel.MOD_ID, CommandSpec.query("glow", commands::glow)
            .group(HELP_GROUP)
            .form(form -> form.keyword("where", OVER).arg("at", ArgType.POSITION))
            .form(form -> form.keyword("where", OFF))
            .option("light", "the script's light the glow gives way to, drawn as strongly as that is not shown; at"
                + " full strength unless given")
            .option("quads", "how many such squares, side by side in a square centered at <at>; 1 unless given",
                ArgType.NUMBER)
            .option("blend", "alpha to blend the glow over the picture, add to add it, overlay to draw it once"
                + " translucent blocks are (LitFrame.afterTranslucents); alpha unless given")
            .option("strength", "how much of the glow shows, from 0 to 1; 0.35 unless given", ArgType.NUMBER)
            .option("facing", "up for squares lying flat, west for one standing upright with its middle at <at>,"
                + " facing west and east; up unless given")
            .option("color", "the glow's color, a name or rrggbb; red unless given")
            .option("above", "the color, a name or rrggbb, of a square a block above each, nearer a camera looking"
                + " down and added first, as a mod adds its nearest first; none unless given")
            .option("texture", "the id of a texture each square shows whole, tinted by its color, its top to the"
                + " north or, standing, up; the squares above stay untextured; pair for the play tests' own, a green"
                + " texel left of a blue one, clear for a white texel left of a clear black one, each registered as"
                + " first asked for; none unless given")
            .help("from the next frame draws a red translucent square two blocks wide flat at <at>, as a mod draws"
                + " its own glow: over Luminel's light, as quads of the frame the API announces; off"
                + " draws it no longer")
            .field("where", "over or off, as asked")
            .field("announced", "whether Luminel calls the glow's drawing after the lights, as its handle tells")
            .example("luminel:glow over 10.5,-59.98,3.5 light=lamp"));
    }

    /** What luminel:status answers. */
    private Result status() {
        LightStatus status = LuminelApi.status();
        PassTiming.GAME.read(System.nanoTime());
        String report = client.activeBackend().report();
        String pass = report == null ? "none" : report;
        StandIns kept = client.depthLights().standInsKept();
        return Result.ok(new Fields()
            .put("backend", status.backend())
            .put("drawing", status.drawing())
            .put("kinds", status.kinds().stream().map(Class::getSimpleName).sorted().toList())
            .put("available", client.selector().best().id())
            .put("held", heldName())
            .put("max", status.maxLights().orElse(0))
            .put("lights", client.registry().count())
            .put("test", lights.lights().size())
            .put("drawn", client.drawnLights())
            .put("drawn_set", drawnSet())
            .put("quads", client.drawnQuads())
            .put("fps", Minecraft.getInstance().getFps())
            .put("choose_ms", client.registry().choiceCost().averageMillis())
            .put("choose_most_ms", client.registry().choiceCost().mostMillis())
            .put("pass", pass, "pass=\"" + pass + "\"")
            .put("iris", client.iris().present())
            .put("shader_pack", status.shaderPack())
            .put("under_packs", underPacksName())
            .put("shadows", status.shadows())
            .put("stand_ins", status.standIns())
            .put("after_lights", status.afterLights())
            .put("spot_masks", status.spotMasks())
            .put("haze", status.haze())
            .put("keeps_full_bright", status.keepsFullBright())
            .put("marks_full_bright", client.registry().marksFullBright())
            .put("standing_in", client.depthLights().standInsSummary())
            .put("worked_out", kept == null ? 0 : kept.workedOut())
            .put("terrain", client.depthLights().terrainSummary())
            .put("copies", client.depthLights().holdsCopies())
            .put("light_detail", client.depthLights().lightDetail().word() + spacingDrawn())
            .put("translucents_half", client.depthLights().drewTranslucentHalf())
            .put("second_pass", client.depthLights().secondPassSummary())
            .put("moon_yield", client.depthLights().moonYieldSummary())
            .put("shader", client.depthLights().shadingSummary())
            .put("shadings", shadings.peek())
            .put("bins", client.depthLights().binsSummary())
            .put("screen", client.depthLights().screenSummary())
            .put("sable", client.sable().on())
            .put("ships", client.sable().near().size())
            .put("ship_grids", client.depthLights().shipGrids().count())
            .put("ship_blocks", client.depthLights().shipGrids().blocksStoppingLight())
            .put("ship_shadows", client.depthLights().shipShadows()
                && client.activeBackend().capabilities().shipShadows())
            .put("translucents", client.translucentsLit())
            .put("shader_transparency", client.depthLights().shaderTransparency())
            .put("particles", particlesName())
            .put("hand", handName())
            .put("block_lights", client.blockLights().report())
            .put("entity_lights", client.entityLights().report())
            .put("block_lights_read", client.lightFiles().timesRead()));
    }

    /** What luminel:packs answers: a resource pack turned on or off, or the game's resources loaded again. */
    private Result packs(CommandContext context, Args args) throws CommandException {
        if (args.word("op").equals(RELOAD)) {
            ResourcePacks.reload();
            return Result.ok(new Fields().put("reloading", true));
        }
        List<String> inUse = ResourcePacks.turn(args.word("pack"), args.word("op").equals(ON));
        if (inUse == null) {
            throw new CommandException("no_pack", "no resource pack's id holds " + args.word("pack"));
        }
        return Result.ok(new Fields().put("in_use", inUse));
    }

    /** What luminel:light answers, by its first word. */
    private Result light(CommandContext context, Args args) throws CommandException {
        String name = args.has("name") ? args.word("name") : null;
        String in = args.option("group");
        if (in != null && !ScriptLights.SET_GROUPS.contains(in)) {
            throw new CommandException("bad_group", in);
        }
        return switch (args.word("op")) {
            case "add" -> place(name, changingBlocks(context, args, lightOf(context, args, null)), in);
            case "move" -> place(name, changingBlocks(context, args, lightOf(context, args, placed(name))),
                in == null ? lights.setGroupOf(name) : in);
            case "remove" -> remove(name);
            default -> clear(context, args, in);
        };
    }

    /**
     * What luminel:light clear answers: every script light taken away, or that group's; given two corners, the client
     * level's blocks between them set to air first, as a lamp switched off reaches it from the server.
     */
    private Result clear(CommandContext context, Args args, String in) throws CommandException {
        if (args.has("at")) {
            unlight(context.resolve(args.position("at")), context.resolve(args.position("to")), blockChange(args));
        }
        int cleared = in == null ? lights.clear() : lights.clear(in);
        return Result.ok(new Fields().put("cleared", cleared).put("count", lights.lights().size()));
    }

    /**
     * Sets the client level's blocks from one corner to the other to air, as the server's change of them would, or the
     * player's own with {@code flags} holding {@link Block#UPDATE_IMMEDIATE}.
     */
    private static void unlight(Position from, Position to, int flags) {
        ClientLevel level = Minecraft.getInstance().level;
        for (BlockPos block : BlockPos.betweenClosed(from.blockX(), from.blockY(), from.blockZ(), to.blockX(),
            to.blockY(), to.blockZ())) {
            level.setServerVerifiedBlockState(block, Blocks.AIR.defaultBlockState(), flags);
        }
    }

    /** How the client level takes the block changes a call makes: from the server, or as the player's own. */
    private static int blockChange(Args args) {
        return ON.equals(args.option("immediate")) ? SERVER_BLOCK_CHANGE | Block.UPDATE_IMMEDIATE : SERVER_BLOCK_CHANGE;
    }

    /**
     * Makes the block changes an add or move asks for before its light is placed, in the same call: light blocks set
     * from {@code place} to {@code placeto}, the light blocks from {@code <at>} to {@code <to>} set to the level
     * {@code relevel} says, and those blocks rebuilt and told of as changed, their states kept; answers the light.
     */
    private static Light changingBlocks(CommandContext context, Args args, Light light) throws CommandException {
        ClientLevel level = Minecraft.getInstance().level;
        String place = args.option("place");
        if (place != null) {
            Position at = context.resolve(Position.parse(place));
            String placeTo = args.option("placeto");
            Position to = placeTo == null ? at : context.resolve(Position.parse(placeTo));
            BlockState placed = lightBlock((int) args.numberOption("placelevel", PLACED_LEVEL));
            int flags = blockChange(args);
            BlockPos.betweenClosed(at.blockX(), at.blockY(), at.blockZ(), to.blockX(), to.blockY(), to.blockZ())
                .forEach(block -> level.setServerVerifiedBlockState(block, placed, flags));
        }
        if (args.option("relevel") != null) {
            BlockState relit = lightBlock((int) args.numberOption("relevel", PLACED_LEVEL));
            int flags = blockChange(args);
            blocksAlong(context, args).forEach(block -> relight(level, block, relit, flags));
        }
        if (ON.equals(args.option("touch"))) {
            for (BlockPos block : blocksAlong(context, args)) {
                BlockState state = level.getBlockState(block);
                level.setBlocksDirty(block, state, state);
                level.sendBlockUpdated(block, state, state, SERVER_BLOCK_CHANGE);
            }
        }
        return light;
    }

    /** Sets a block of the client level to {@code relit} if it is a light block, as the server's change would. */
    private static void relight(ClientLevel level, BlockPos block, BlockState relit, int flags) {
        if (level.getBlockState(block).is(Blocks.LIGHT)) {
            level.setServerVerifiedBlockState(block, relit, flags);
        }
    }

    /** A light block of that level, refusing a level past 0 to 15. */
    private static BlockState lightBlock(int lit) throws CommandException {
        if (lit < 0 || lit > LightBlock.MAX_LEVEL) {
            throw new CommandException("bad_level", Integer.toString(lit));
        }
        return Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, lit);
    }

    /** The blocks from a call's {@code <at>} to its {@code <to>}, or {@code <at>}'s alone. */
    private static Iterable<BlockPos> blocksAlong(CommandContext context, Args args) throws CommandException {
        Position from = context.resolve(args.position("at"));
        Position to = args.has("to") ? context.resolve(args.position("to")) : from;
        return BlockPos.betweenClosed(from.blockX(), from.blockY(), from.blockZ(), to.blockX(), to.blockY(),
            to.blockZ());
    }

    /** The light a call places, as it asks and the rest as {@code before} had it, or the API's defaults if new. */
    private static Light lightOf(CommandContext context, Args args, Light before) throws CommandException {
        Position at = context.resolve(args.position("at"));
        Position to = args.has("to") ? context.resolve(args.position("to")) : null;
        try {
            Light light = colored(shapeOf(at, to, args, before), args, before)
                .reach((float) args.numberOption("reach", before == null ? Light.DEFAULT_REACH : before.reach()))
                .intensity((float) args.numberOption("intensity",
                    before == null ? Light.DEFAULT_INTENSITY : before.intensity()));
            String standsIn = args.option("standin");
            light = light.standsIn(standsIn == null ? before != null && before.standsIn() : standsIn.equals(ON))
                .standInShare((float) args.numberOption("share", before == null ? 1 : before.standInShare()))
                .countsAs((float) args.numberOption("count", before == null ? 1 : before.countsAs()))
                .standInBox(boxOf(args.option("box"), before));
            return hazed(masked(fallingOff(facing(light, args, before), args, before), args, before), args, before);
        } catch (IllegalArgumentException e) {
            throw new CommandException("bad_light", e.getMessage());
        }
    }

    /** A point or spot light with the falloff a call gives, or {@code before}'s; any other as it is. */
    private static Light fallingOff(Light light, Args args, Light before) throws CommandException {
        double kept = 1;
        if (before instanceof PointLight point) {
            kept = point.falloff();
        } else if (before instanceof SpotLight spot) {
            kept = spot.falloff();
        }
        float falloff = (float) args.numberOption("falloff", kept);
        if (light instanceof PointLight point) {
            return point.falloff(falloff);
        }
        return light instanceof SpotLight spot ? spot.falloff(falloff) : light;
    }

    /** A spot light with the haze and the lens a call gives, or {@code before}'s; any other as it is. */
    private static Light hazed(Light light, Args args, Light before) throws CommandException {
        if (!(light instanceof SpotLight spot)) {
            return light;
        }
        SpotLight kept = before instanceof SpotLight earlier ? earlier : spot;
        return spot.haze((float) args.numberOption("haze", kept.haze()))
            .lens((float) args.numberOption("lens", kept.lens()));
    }

    /** A spot light through the mask a call gives, or {@code before}'s, with the settings given; any other as it is. */
    private static Light masked(Light light, Args args, Light before) throws CommandException {
        if (!(light instanceof SpotLight spot)) {
            return light;
        }
        SpotMask mask = maskOf(args.option("mask"), before);
        if (mask == null) {
            return spot;
        }
        if (args.option("maskangle") != null) {
            mask = mask.angle((float) args.numberOption("maskangle", 0));
        }
        Position up = args.option("maskup") == null ? null : Position.parse(args.option("maskup"));
        if (up != null) {
            mask = mask.up(up.x(), up.y(), up.z());
        }
        return spot.mask(mask.outside((float) args.numberOption("maskoutside", mask.outside())));
    }

    /** The mask named: none, the ring made at run time or a texture; {@code before}'s where none is named. */
    private static SpotMask maskOf(String given, Light before) {
        if (given == null) {
            return before instanceof SpotLight earlier ? earlier.mask().orElse(null) : null;
        }
        if (given.equals(NONE)) {
            return null;
        }
        return given.equals(RING) ? SpotMask.draw(RING_SIDE, RING_SIDE, PlayTestCommands::ring) : SpotMask.of(given);
    }

    /** A white ring on black, three quarters of the image across. */
    private static int ring(int x, int y) {
        double middle = (RING_SIDE - 1) / 2.0;
        double off = Math.hypot(x - middle, y - middle) / RING_SIDE;
        return off > RING_INNER && off < RING_OUTER ? 0xFFFFFFFF : 0xFF000000;
    }

    /** The light's shape: a segment given two ends, a spot given an aim, a cone or a spot before, else a point. */
    private static Light shapeOf(Position at, Position to, Args args, Light before) throws CommandException {
        if (to != null) {
            return SegmentLight.between(at.x(), at.y(), at.z(), to.x(), to.y(), to.z());
        }
        String cone = args.option("cone");
        if (args.option("aim") == null && cone == null && !(before instanceof SpotLight)) {
            return PointLight.at(at.x(), at.y(), at.z());
        }
        SpotLight spot = SpotLight.at(at.x(), at.y(), at.z());
        if (cone != null) {
            return spot.cone(angle(cone, 0), angle(cone, 1));
        }
        return before instanceof SpotLight earlier ? spot.cone(earlier.innerAngle(), earlier.outerAngle()) : spot;
    }

    /** The box a call gives, x1,y1,z1,x2,y2,z2 or none, or {@code before}'s if it gives none. */
    private static BlockBox boxOf(String given, Light before) throws CommandException {
        if (given == null) {
            return before == null ? null : before.standInBox().orElse(null);
        }
        if (given.equals(NONE)) {
            return null;
        }
        String[] corners = given.split(LIST_SEPARATOR);
        try {
            int[] at = Arrays.stream(corners).mapToInt(Integer::parseInt).toArray();
            if (at.length != BOX_NUMBERS) {
                throw new CommandException("bad_box", given);
            }
            return BlockBox.of(at[0], at[1], at[2], at[3], at[4], at[5]);
        } catch (NumberFormatException e) {
            throw new CommandException("bad_box", given);
        }
    }

    /** One of the two angles of a cone option, inner,outer, in degrees, by its place: 0 inner, 1 outer. */
    private static float angle(String cone, int place) throws CommandException {
        String[] angles = cone.split(LIST_SEPARATOR);
        try {
            return Float.parseFloat(angles[place]);
        } catch (NumberFormatException | ArrayIndexOutOfBoundsException e) {
            throw new CommandException("bad_cone", cone);
        }
    }

    /**
     * The light in the color a call asks for, or the one {@code before} had, or white; a segment's color running to
     * the end color asked for, or to its color, or as {@code before}'s ran while neither is asked for.
     */
    private static Light colored(Light light, Args args, Light before) throws CommandException {
        int color = color(args, before);
        if (!(light instanceof SegmentLight segment)) {
            return light.color(color);
        }
        String end = args.option("endcolor");
        int endColor = color;
        if (end != null) {
            endColor = parsedColor(end);
        } else if (args.option("color") == null && before instanceof SegmentLight earlier) {
            endColor = earlier.endColor();
        }
        return segment.colors(color, endColor);
    }

    /** The color a call asks for, or the one {@code before} had, or white. */
    private static int color(Args args, Light before) throws CommandException {
        String word = args.option("color");
        if (word == null) {
            return before == null ? Light.DEFAULT_COLOR : before.color();
        }
        return parsedColor(word);
    }

    /** A color named or given as rrggbb. */
    private static int parsedColor(String word) throws CommandException {
        int rgb = Colors.parse(word);
        if (rgb < 0) {
            throw new CommandException("bad_color", word);
        }
        return rgb;
    }

    /** The light facing as the call asks (a spot's aim is its facing), else as {@code before} faced, else as made. */
    private static Light facing(Light light, Args args, Light before) {
        String given = args.option("aim") == null ? args.option("facing") : args.option("aim");
        Position facing = given == null ? null : Position.parse(given);
        if (facing != null) {
            return facedTo(light, facing.x(), facing.y(), facing.z());
        }
        double[] faced = before == null ? null : facingOf(before);
        return faced == null ? light : facedTo(light, faced[0], faced[1], faced[2]);
    }

    /** The light facing that way, a spot aimed there. */
    private static Light facedTo(Light light, double x, double y, double z) {
        if (light instanceof PointLight point) {
            return point.facing(x, y, z);
        } else if (light instanceof SegmentLight segment) {
            return segment.facing(x, y, z);
        } else if (light instanceof SpotLight spot) {
            return spot.aim(x, y, z);
        }
        throw new IllegalArgumentException("Unknown light " + light);
    }

    /** A light's facing, a spot's aim, as x, y and z, or null where it faces every way. */
    private static double[] facingOf(Light light) {
        if (light instanceof PointLight point) {
            return point.hasFacing() ? new double[] {point.facingX(), point.facingY(),
                point.facingZ()} : null;
        } else if (light instanceof SegmentLight segment) {
            return segment.hasFacing() ? new double[] {segment.facingX(), segment.facingY(),
                segment.facingZ()} : null;
        } else if (light instanceof SpotLight spot) {
            return new double[] {spot.aimX(), spot.aimY(), spot.aimZ()};
        }
        throw new IllegalArgumentException("Unknown light " + light);
    }

    /** The light placed by that name, or a failure naming it when there is none. */
    private Light placed(String name) throws CommandException {
        Light light = lights.get(name);
        if (light == null) {
            throw new CommandException("no_light", name);
        }
        return light;
    }

    /**
     * Places a light by that name, one by one or in that group given its lights at once, or sets the one placed by it,
     * and answers with it.
     */
    private Result place(String name, Light light, String in) {
        if (in == null) {
            lights.put(name, light);
        } else {
            lights.putIn(in, name, light);
        }
        return Result.ok(standIn(name, describe(name, light)).put("count", lights.lights().size()));
    }

    /** What luminel:groups answers: the script's two groups set at once give their lights by key, index or place. */
    private Result groups(CommandContext context, Args args) {
        String way = args.word("way");
        lights.way(way.equals(KEY) ? ScriptLights.Way.KEY : way.equals(ORDER) ? ScriptLights.Way.ORDER
            : ScriptLights.Way.PLACE);
        return Result.ok(new Fields().put("way", way));
    }

    private Result remove(String name) throws CommandException {
        if (!lights.remove(name)) {
            throw new CommandException("no_light", name);
        }
        return Result.ok(new Fields().put("name", name).put("count", lights.lights().size()));
    }

    /** What luminel:shadings answers: the frames by light shader since it last answered, counted afresh from now. */
    private Result shadings() {
        return Result.ok(new Fields().put("shadings", shadings.take()));
    }

    /** What luminel:lights answers: a row for each of the script's lights. */
    private Result lights() {
        Map<String, Light> placed = lights.lights();
        List<Row> rows = new ArrayList<>();
        placed.forEach((name, light) -> rows.add(Row.of(name, standIn(name, describe(name, light)))));
        return Result.ok(new Fields().put("count", placed.size())).withRows(rows);
    }

    /** What luminel:shapes answers, once every block state is walked. */
    private Result shapes() {
        ShapeCensus.Census census = ShapeCensus.walk();
        List<Row> rows = census.wrapping().stream().map(block -> Row.of(block.block(), new Fields()
            .put("block", block.block()).put("wrapping", block.wrapping()).put("states", block.states())
            .put("by", block.by()))).toList();
        return Result.ok(new Fields().put("states", census.states()).put("shapes", census.shapes())
            .put("most_shapes", census.mostShapes())
            .put("most_points", census.mostPoints()).put("cap", census.cap())
            .put("brewing_stand", ShapeCensus.whyItPasses(Blocks.BREWING_STAND))
            .put("bell", ShapeCensus.whyItPasses(Blocks.BELL))).withRows(rows);
    }

    /**
     * A light's fields with the group given its lights at once that holds it, or with how many blocks' game light it
     * stands in for now, for a light placed one by one told to stand in.
     */
    private Fields standIn(String name, Fields fields) {
        Light light = lights.get(name);
        String setGroup = lights.setGroupOf(name);
        if (setGroup != null) {
            fields.put("group", setGroup);
        } else if (light != null && light.standsIn()) {
            long[] blocks = client.registry().standInBlocks(lights.handle(name));
            fields.put("stands_in_for", client.depthLights().standsInFor(blocks))
                .put("in_range", client.depthLights().standsInRange(blocks));
        }
        return fields;
    }

    /** What luminel:grid answers, once its lights are placed round the player. */
    private Result grid(CommandContext context, Args args) throws CommandException {
        int count = args.integer("count", 0);
        if (count < 1 || count > LightGrid.MOST_LIGHTS) {
            throw new CommandException("bad_count", "1 to " + LightGrid.MOST_LIGHTS);
        }
        float spacing = (float) args.number("spacing", LightGrid.DEFAULT_SPACING);
        float reach = (float) args.number("reach", Light.DEFAULT_REACH);
        Vec3 eye = Minecraft.getInstance().player.getEyePosition();
        try {
            List<PointLight> grid = LightGrid.round(eye, count, spacing, reach);
            for (int i = 0; i < grid.size(); i++) {
                lights.put(GRID_NAME + i, grid.get(i));
            }
        } catch (IllegalArgumentException e) {
            throw new CommandException("bad_light", e.getMessage());
        }
        return Result.ok(new Fields().put("count", lights.lights().size()));
    }

    /** What luminel:backend answers, once the pick is held or let go. */
    private Result backend(CommandContext context, Args args) {
        String asked = args.word("backend");
        BackendSelector selector = client.selector();
        selector.hold(asked.equals(AUTO) ? null : asked);
        return Result.ok(new Fields().put("held", heldName()).put("available", selector.best().id()));
    }

    /** What luminel:shaderpacks answers: draws the lights under a shader pack, or leaves them out under one. */
    private Result shaderPacks(CommandContext context, Args args) {
        BackendSelector selector = client.selector();
        selector.drawUnderShaderPacks(args.word("under_packs").equals(DRAW));
        return Result.ok(new Fields().put("under_packs", underPacksName()).put("available", selector.best().id()));
    }

    /** What luminel:shadows answers: solid blocks stop the lights, or every light passes walls. */
    private Result shadows(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.shadows(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF)
            .put("shadows", on && client.activeBackend().capabilities().shadows()));
    }

    /** What luminel:shipshadows answers: the blocks of ships stop the lights, or ships' shadows are held off. */
    private Result shipShadows(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().shipShadows(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF)
            .put("ship_shadows", on && client.activeBackend().capabilities().shipShadows()));
    }

    /** What luminel:gamefog answers: our renderer fogs the lights with the game's fog, or draws them unfogged. */
    private Result gameFog(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().gameFog(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:borders answers: the chunk borders are shown, or hidden. */
    private Result borders(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        //? if >=1.21.11 {
        Minecraft.getInstance().debugEntries.setStatus(DebugScreenEntries.CHUNK_BORDERS,
            on ? DebugScreenEntryStatus.ALWAYS_ON : DebugScreenEntryStatus.NEVER);
        //?} else {
        /*if (Minecraft.getInstance().debugRenderer.switchRenderChunkborder() != on) {
            Minecraft.getInstance().debugRenderer.switchRenderChunkborder();
        }
        *///?}
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:translucents answers: a second pass lights translucent geometry, or it is left unlit. */
    private Result translucents(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().translucents(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF).put("translucents", client.translucentsLit()));
    }

    /** What luminel:particles answers: the game's particles take the lights, or keep the game's light alone. */
    private Result particles(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().particles(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF).put("particles", particlesName()));
    }

    /** What luminel:hand answers: the first-person hand takes the lights, or keeps the game's light alone. */
    private Result hand(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().hand(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF).put("hand", handName()));
    }

    /** What luminel:haze answers: the beams the last frame drew and their target. */
    private Result haze(CommandContext context, Args args) {
        DepthLights drawing = client.depthLights();
        drawing.hazeAtEveryPixel(args.word("setting").equals(WHOLE));
        String target = drawing.hazeTarget();
        return Result.ok(new Fields().put("beams", drawing.hazeBeams()).put("target", target == null ? NONE : target));
    }

    /** What luminel:surfacegrid answers: surfaces' colors come from the surface grid, or off the picture alone. */
    private Result surfaceGrid(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().surfaceGrid(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:facenormals answers: surfaces near a world axis face along it, or keep the rebuilt normal. */
    private Result faceNormals(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().faceNormals(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:moonyield answers: the sky's light yields to the lights, or stays whole. */
    private Result moonYield(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().moonYield(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:skypath answers: a frame the sky path would draw is drawn by it, or by the stand-in shader. */
    private Result skyPath(CommandContext context, Args args) {
        boolean auto = args.word("setting").equals(AUTO);
        client.depthLights().skyPath(auto);
        return Result.ok(new Fields().put("setting", auto ? AUTO : STAND_IN));
    }

    /** What luminel:shipstandins answers: a light standing in aboard a ship lights the world round it, or not. */
    private Result shipStandIns(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().shipStandIns(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:zbins answers: a pixel tries the lights its tile and depth's bin hold, or all its tile lists. */
    private Result depthBins(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().depthBins(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:zcells answers: a pixel reads its tile's set cut to its depth's bin, or its tile's whole. */
    private Result depthCells(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().depthCells(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:ownskip answers: a pixel on a light's own block skips the lights standing in, or not. */
    private Result ownSkip(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().ownSkip(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:masks answers: the masks' programs draw the frames asking for them, or every one. */
    private Result masks(CommandContext context, Args args) {
        String setting = args.word("setting");
        return Result.ok(new Fields().put("setting", setting)
            .put("drawn", client.depthLights().masksAlways(setting.equals(ALWAYS))));
    }

    /** What luminel:texels answers: a texel of the game light's grids is read once for its blocks, or once each. */
    private Result texels(CommandContext context, Args args) {
        boolean once = args.word("setting").equals(ONCE);
        client.depthLights().texelsShared(once);
        return Result.ok(new Fields().put("setting", once ? ONCE : EACH));
    }

    /** What luminel:surfaces answers: how a stand-in pixel's surface is worked out. */
    private Result surfaces(CommandContext context, Args args) {
        String setting = args.word("setting");
        client.depthLights().surfaceWork(DepthLights.SurfaceWork.valueOf(setting.toUpperCase(Locale.ROOT)));
        return Result.ok(new Fields().put("setting", setting));
    }

    /** What luminel:pause answers: the game paused without its menu, or going on, and whether it is paused now. */
    private Result pause(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        Minecraft minecraft = Minecraft.getInstance();
        if (on) {
            minecraft.pauseGame(true);
        } else {
            //? if <26.2 {
            minecraft.setScreen(null);
            //?} else
            /*minecraft.gui.setScreen(null);*/
        }
        //? if <26.2 {
        boolean paused = minecraft.screen instanceof PauseScreen;
        //?} else
        /*boolean paused = minecraft.gui.screen() instanceof PauseScreen;*/
        return Result.ok(new Fields().put("setting", on ? ON : OFF).put("paused", paused));
    }

    /** What luminel:clearbox answers: clear boxes reach into the solid blocks beside them, or stop at clear cells. */
    private Result clearBox(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().clearBoxesIntoSolid(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:quadpull answers: mods' quads are drawn a hair nearer than they lie, or where they lie. */
    private Result quadPull(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().quadPull(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** The current OpenGL window, zero on another backend. */
    static long glWindow() {
        //? if <26.3 {
        return GLFW.glfwGetCurrentContext();
        //?} else
        /*return SDLVideo.SDL_GL_GetCurrentWindow();*/
    }

    /** The game's window, on any device. */
    private static long gameWindow() {
        //? if <1.21.11 {
        /*return Minecraft.getInstance().getWindow().getWindow();
        *///?} else
        return Minecraft.getInstance().getWindow().handle();
    }

    /** What luminel:window answers: the size the game's window had before it was resized as asked (SDL's from 26.3). */
    private Result window(CommandContext context, Args args) throws CommandException {
        int width = args.integer("width", 0);
        int height = args.integer("height", 0);
        long window = gameWindow();
        if (width < 1 || height < 1) {
            throw new CommandException("bad_window", "a width and a height of 1 or more");
        }
        int[] wasWidth = new int[1];
        int[] wasHeight = new int[1];
        //? if <26.3 {
        GLFW.glfwGetWindowSize(window, wasWidth, wasHeight);
        GLFW.glfwSetWindowSize(window, width, height);
        //?} else {
        /*try (org.lwjgl.system.MemoryStack stack = org.lwjgl.system.MemoryStack.stackPush()) {
            java.nio.IntBuffer was = stack.mallocInt(2);
            SDLVideo.SDL_GetWindowSize(window, was.slice(0, 1), was.slice(1, 1));
            wasWidth[0] = was.get(0);
            wasHeight[0] = was.get(1);
        }
        SDLVideo.SDL_SetWindowSize(window, width, height);
        *///?}
        return Result.ok(new Fields().put("was_width", wasWidth[0]).put("was_height", wasHeight[0]));
    }

    /** What luminel:translucentskip answers: the second pass is left out where it would light nothing, or not. */
    private Result translucentSkip(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().translucentSkip(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:translucenthalf answers: the second pass is shaded at half where the first is, or at full. */
    private Result translucentHalf(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().translucentHalf(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** The status's word on how far apart the frame last lit shaded its pixels, or that the device refused it. */
    private String spacingDrawn() {
        if (client.depthLights().halfRefused()) {
            return ", refused";
        }
        int spacing = client.depthLights().drawnSpacing();
        return spacing == 0 ? ", not drawn" : ", " + spacing;
    }

    /** What luminel:detail answers: which pixels the passes shade. */
    private Result lightDetail(CommandContext context, Args args) {
        String asked = args.word("setting");
        client.depthLights().lightDetail(Stream.of(LightDetail.values())
            .filter(detail -> detailWord(detail).equals(asked)).findFirst().orElseThrow());
        return Result.ok(new Fields().put("setting", asked));
    }

    /** A light detail's word in luminel:detail: its own, but for "full", which Blockpilot keeps for itself. */
    private static String detailWord(LightDetail detail) {
        return detail == LightDetail.FULL ? "whole" : detail.word();
    }

    /** What luminel:marks answers: the test owner marks pixels full-bright, or marks none. */
    private Result marks(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        LuminelApi.owner(ScriptLights.OWNER).marksFullBright(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF)
            .put("marking", client.registry().marksFullBright()));
    }

    /**
     * What luminel:panel answers: the full-bright panel's color and vertex alpha from the next frame, and whether its
     * renderer is in the game's.
     */
    private Result panel(CommandContext context, Args args) throws CommandException {
        String color = args.option("color");
        int rgb = color == null ? MarkedPanel.CREAM : parsedColor(color);
        int alpha = (int) args.numberOption("alpha", LuminelApi.FULL_BRIGHT_ALPHA);
        MarkedPanel.look(rgb, alpha);
        return Result.ok(new Fields().put("color", String.format(Locale.ROOT, "%06x", rgb)).put("alpha", alpha)
            .put("joined", MarkedPanel.joined()));
    }

    /** What luminel:coarsedepth answers: the pass reads the depth as a 24-bit buffer's at 3840 by 2054, or as it is. */
    private Result coarseDepth(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().coarseDepth(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:debugscreen answers: whether the game times its frames, with the debug screen shown or hidden. */
    private Result debugScreen(CommandContext context, Args args) {
        String setting = args.word("setting");
        boolean profiling = setting.equals(OFF) ? debugScreen.hide() : debugScreen.show(setting.equals(ON));
        return Result.ok(new Fields().put("setting", setting).put("profiling", profiling));
    }

    /** What luminel:entityshadows answers: how many of the nearest lights of items and entities cast shadows. */
    private Result entityShadows(CommandContext context, Args args) {
        int asked = args.integer("most", -1);
        int most = asked < 0 ? MovingLights.MOST_SHADOWED : asked;
        client.entityLights().mostShadowed(most);
        return Result.ok(new Fields().put("most", most));
    }

    /** What luminel:workers answers: the volumes worked out on the client's workers, or on the render thread. */
    private Result workers(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        client.depthLights().volumesOnWorkers(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:smooth answers: the script's lights eased between ticks, or drawn as set. */
    private Result smooth(CommandContext context, Args args) {
        boolean on = args.word("setting").equals(ON);
        lights.smooth(on);
        return Result.ok(new Fields().put("setting", on ? ON : OFF));
    }

    /** What luminel:pose answers: the script's lights follow a ship's pose in its plot's coordinates, or none. */
    private Result pose(CommandContext context, Args args) throws CommandException {
        if (args.word("pose").equals(NONE)) {
            lights.follow(null);
            return Result.ok(new Fields().put("pose", NONE));
        }
        if (args.word("pose").equals(SWAY)) {
            lights.follow(new SwayPose(args.number("blocks", 1), Math.max(1, args.integer("ticks", 1))));
            return Result.ok(new Fields().put("pose", SWAY));
        }
        if (args.word("pose").equals(BEARER)) {
            bearer = new BearerPose(args.numberOption("turning", 0));
            lights.follow(bearer);
            return Result.ok(new Fields().put("pose", BEARER));
        }
        if (args.word("pose").equals(HELD)) {
            return Result.ok(new Fields().put("pose", HELD).put("at", bearer.hold()));
        }
        Position at = context.resolve(args.position("at"));
        lights.follow(new ShipPose(client.sable(), at.x(), at.z()));
        return Result.ok(new Fields().put("pose", SHIP));
    }

    /** What luminel:work answers: recording each frame's work starts, or stops with a row for each frame seen. */
    private Result work(CommandContext context, Args args) {
        if (args.word("op").equals("start")) {
            work = new WorkFrames(client.depthLights()::frameWork);
            client.watchFrames(work);
            return Result.ok(new Fields().put("frames", 0));
        }
        client.watchFrames(null);
        List<Row> rows = work == null ? List.of() : work.rows();
        work = null;
        return Result.ok(new Fields().put("frames", rows.size())).withRows(rows);
    }

    /** What luminel:contraption answers: the lamps on Create's contraptions lit or put out, or a place of one. */
    private Result contraption(CommandContext context, Args args) throws CommandException {
        try {
            return args.word("op").equals(LAMPS) ? contraptionLamps(args.word("setting").equals(ON))
                : contraptionPlace(context.resolve(args.position("at")), args.position("local"));
        } catch (ReflectiveOperationException | LinkageError e) {
            throw new CommandException("Create's contraptions could not be reached: " + e);
        }
    }

    /** Lights the lamps on Create's contraptions or puts them out, registering them with Create the first time. */
    private Result contraptionLamps(boolean on) throws ReflectiveOperationException {
        if (contraptionLamps == null) {
            contraptionLamps = ContraptionLamps.register();
        }
        contraptionLamps.lit(on);
        return Result.ok(new Fields().put("lamps", on ? ON : OFF));
    }

    /** Where Create puts a place, given in the coordinates of the contraption nearest a place, in the world. */
    private static Result contraptionPlace(Position at, Position local)
            throws ReflectiveOperationException, CommandException {
        ContraptionPose pose = ContraptionPose.nearest(Minecraft.getInstance().level,
            new Vec3(at.x(), at.y(), at.z()));
        if (pose == null) {
            throw new CommandException("no Create contraption near " + at);
        }
        Vec3 world = pose.inWorld(new Vec3(local.x(), local.y(), local.z()));
        return Result.ok(new Fields().put("world", List.of(world.x, world.y, world.z)));
    }

    /** What luminel:watch answers: watching starts at a light's place, or stops with a row for each frame seen. */
    private Result watch(CommandContext context, Args args) throws CommandException {
        if (args.word("op").equals("start")) {
            Position at = context.resolve(args.position("at"));
            watched = new WatchedFrames(at.x(), at.y(), at.z(), light -> client.activeBackend().showed(light),
                client.depthLights()::gridsShown, client.depthLights()::shadingSummary,
                client.depthLights()::changesWaiting, client.depthLights()::takenOverNow,
                client.depthLights()::litFrames, client.depthLights()::heldEnds);
            client.watchFrames(watched);
            return Result.ok(new Fields().put("frames", 0));
        }
        client.watchFrames(null);
        List<Row> rows = watched == null ? List.of() : watched.rows();
        watched = null;
        return Result.ok(new Fields().put("frames", rows.size())).withRows(rows);
    }

    /** What luminel:glow answers: the glow over the light, or off. */
    private Result glow(CommandContext context, Args args) throws CommandException {
        String where = args.word("where");
        if (where.equals(OFF)) {
            glow.hide();
        } else {
            Position at = context.resolve(args.position("at"));
            int quads = Math.max(1, (int) args.numberOption("quads", 1));
            glow.show(at.x(), at.y(), at.z(), args.option("light"), quads, glowLook(args),
                glowColor(args, "color", Glow.RED), glowColor(args, "above", null));
        }
        return Result.ok(new Fields().put("where", where).put("announced", glow.announced()));
    }

    /** How a glow is drawn, as its options ask. */
    private static Glow.Look glowLook(Args args) throws CommandException {
        String blend = args.option("blend");
        Glow.Blend drawnAs = ADD.equals(blend) ? Glow.Blend.ADD
            : OVERLAY.equals(blend) ? Glow.Blend.OVERLAY : Glow.Blend.ALPHA;
        float strength = (float) Math.clamp(args.numberOption("strength", Glow.STRENGTH), 0, 1);
        String texture = args.option("texture");
        return new Glow.Look(drawnAs, strength, WEST.equals(args.option("facing")),
            PAIR.equals(texture) ? TexelPair.GREEN_BLUE.id() : CLEAR.equals(texture) ? TexelPair.WHITE_CLEAR.id()
                : texture);
    }

    /** The color, rrggbb, a glow's option asks for, or {@code otherwise}. */
    private static Integer glowColor(Args args, String option, Integer otherwise) throws CommandException {
        String word = args.option(option);
        return word == null ? otherwise : Integer.valueOf(parsedColor(word));
    }

    /** Whether particles take the lights and how many batches Luminel's particle shader drew last frame. */
    private String particlesName() {
        if (!client.particlesLit()) {
            return OFF;
        }
        int batches = client.depthLights().particleBatches();
        return batches > 0 ? "lit " + batches : "on, none swapped";
    }

    /** Whether the hand takes the lights and how often the game took Luminel's lightmap for it last frame. */
    private String handName() {
        if (!client.handLit()) {
            return OFF;
        }
        int swaps = client.depthLights().handSwaps();
        return swaps > 0 ? "lit " + swaps : "on, none swapped";
    }

    /** A hash of where the lights the last frame drew lie, their ends to a 16th of a block, in any order. */
    private String drawnSet() {
        List<String> ends = new ArrayList<>();
        for (Inspection.LightRow row : Inspection.lights(client.registry(), null, Integer.MAX_VALUE).rows()) {
            DrawnLight light = row.light();
            if (row.state().drawn()) {
                ends.add(Stream.of(light.x1(), light.y1(), light.z1(), light.x2(), light.y2(), light.z2())
                    .map(end -> Long.toString(Math.round(end * SIXTEENTHS)))
                    .collect(Collectors.joining(LIST_SEPARATOR)));
            }
        }
        ends.sort(null);
        return String.format(Locale.ROOT, "%08x", ends.hashCode());
    }

    /** Whether the lights are drawn under a shader pack: draw or skip. */
    private String underPacksName() {
        return client.selector().drawsUnderShaderPacks() ? DRAW : SKIP;
    }

    /** The backend the pick is held to, or auto. */
    private String heldName() {
        String held = client.selector().held();
        return held == null ? AUTO : held;
    }

    /** A light's name and what it is, as its row gives it. */
    private static Fields describe(String name, Light light) {
        Fields fields = new Fields().put("name", name);
        if (light instanceof SegmentLight segment) {
            fields.put("kind", "segment")
                .put("at", List.of(segment.x1(), segment.y1(), segment.z1()))
                .put("to", List.of(segment.x2(), segment.y2(), segment.z2()));
        } else if (light instanceof PointLight point) {
            fields.put("kind", "point").put("at", List.of(point.x(), point.y(), point.z()));
        } else if (light instanceof SpotLight spot) {
            fields.put("kind", "spot").put("at", List.of(spot.x(), spot.y(), spot.z()))
                .put("cone", List.of((double) spot.innerAngle(), (double) spot.outerAngle()));
            spot.mask().ifPresent(mask -> fields.put("mask", mask.toString()));
        }
        fields.put("color", String.format("%06x", light.color()));
        if (light instanceof SegmentLight segment && segment.endColor() != segment.color()) {
            fields.put("end_color", String.format("%06x", segment.endColor()));
        }
        fields.put("reach", (double) light.reach())
            .put("intensity", (double) light.intensity());
        if (light.countsAs() != 1F) {
            fields.put("counts_as", (double) light.countsAs());
        }
        double[] facing = facingOf(light);
        if (facing != null) {
            fields.put("facing", List.of(facing[0], facing[1], facing[2]));
        }
        return fields;
    }
}
