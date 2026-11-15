// Luminel's lighting maths, the same on every Minecraft version: each version's light shader imports it with
// #moj_import <luminel:lighting.glsl> (#include on 26.3, whose shaders go through shaderc) and keeps only what
// differs between versions (its uniform blocks, how it reads the depth buffer, its shaping). Everything here works in
// view space, in blocks, and reads no uniform or sampler of its own, so the shader that imports it decides how its
// inputs arrive.
//
// A light is packed as four vec4s, the same in every version's uniform block, so that luminelShade can read it whole:
//   [0] xyz one end of the stretch it shines from, w its reach in blocks, measured from the nearest point of it;
//   [1] xyz the other end, the first again for a point light; w unused;
//   [2] rgb its colour times its intensity and fade; w unused;
//   [3] xyz the way it faces, of unit length, or zero for a light facing every way; w unused.
//
// A renderer drawing lights over only the part of the screen they reach also hands over a volume for each light, two
// vec4s more in a block of its own beside the lights' (render.LightBlocks), as the CPU works them out
// (render.LightVolume, render.LightQuads). Lights crowding the same part of the screen share one quad: its first
// light's volume carries it, and the others' volumes a quad lighting none.
//   [0] the rectangle of view-space slopes the quad covers, x and y over the distance in front of the camera: least
//       x, least y, most x, most y;
//   [1] x how far in front of the camera the rectangle is set up, in blocks; y 1 when the quad covers the whole screen
//       instead, 0 when it does not; z how many lights the quad lights, from this one on in the lights' block, 0 for
//       none; w unused.

// How tightly light gathers about its source beyond the smooth window to its reach, against the square of the distance
// as a share of the reach: 0 leaves only the window; 1 leaves light at 45% of its strength halfway to its reach and 12%
// three quarters of the way. A longer reach spreads the same shape farther, so it lights its middle more strongly too.
const float LUMINEL_DISTANCE_FALLOFF = 1.0;
// How far behind a facing light a surface fades out, in blocks: the wall a strip lies on is lit, the room behind the
// wall is not.
const float LUMINEL_BEHIND_FADE = 0.5;
// How far before its nearest point, along its facing, a facing light seems to shine from when a surface turns to it,
// in blocks: a strip lying on a floor lights the floor round it, as an LED strip does, where light from the floor's own
// plane would only graze it. Its distance and reach are still measured from the strip itself.
const float LUMINEL_FACING_LIFT = 0.5;
// Below this brightness a pixel's hue is too noisy to trust, so luminelHue fades it towards white.
const float LUMINEL_HUE_FLOOR = 0.08;
// The vertices of the quad over the part of the screen a light reaches: two triangles.
const int LUMINEL_QUAD_VERTICES = 6;
// Where each of those vertices falls on the light's rectangle, from its least corner (0, 0) to its most (1, 1).
const vec2 LUMINEL_QUAD_CORNERS[LUMINEL_QUAD_VERTICES] = vec2[](vec2(0.0, 0.0), vec2(1.0, 0.0), vec2(1.0, 1.0),
    vec2(0.0, 0.0), vec2(1.0, 1.0), vec2(0.0, 1.0));

// The view-space position of a point on screen: screenUv its place, from (0, 0) at the bottom left of the projection's
// clip space to (1, 1) at the top right; depth as the depth buffer holds it, from 0 to 1; inverseProjection the inverse
// of the projection the depth was drawn with. depthZeroToOne says the depth buffer holds clip-space depth as it is
// (Vulkan, or a device in zero-to-one depth); otherwise it holds it moved from -1..1 to 0..1, as OpenGL does.
vec3 luminelViewPosition(vec2 screenUv, float depth, mat4 inverseProjection, bool depthZeroToOne) {
    float clipDepth = depthZeroToOne ? depth : depth * 2.0 - 1.0;
    vec4 view = inverseProjection * vec4(screenUv * 2.0 - 1.0, clipDepth, 1.0);
    return view.xyz / view.w;
}

// The shorter of the two steps from a pixel to its neighbours either side, so that at an edge between near and far
// surfaces the normal is the surface's own, not one spanning the gap.
vec3 luminelShorterStep(vec3 centre, vec3 before, vec3 after) {
    vec3 forward = after - centre;
    vec3 backward = centre - before;
    return dot(forward, forward) < dot(backward, backward) ? forward : backward;
}

// A surface's view-space normal, of unit length and facing the camera, from the view-space positions of a pixel and
// of its four neighbours on screen. Which way the screen's rows run does not matter, as the normal is turned to the
// camera.
vec3 luminelNormal(vec3 centre, vec3 left, vec3 right, vec3 below, vec3 above) {
    vec3 across = luminelShorterStep(centre, left, right);
    vec3 up = luminelShorterStep(centre, below, above);
    vec3 normal = normalize(cross(across, up));
    return dot(normal, centre) > 0.0 ? -normal : normal;
}

// The point of the stretch from start to end nearest a position: start when the two are the same point.
vec3 luminelNearestOnStretch(vec3 position, vec3 start, vec3 end) {
    vec3 along = end - start;
    float lengthSquared = dot(along, along);
    float t = lengthSquared > 0.0 ? clamp(dot(position - start, along) / lengthSquared, 0.0, 1.0) : 0.0;
    return start + along * t;
}

// How much of a light reaches a position from its nearest point, by the way it faces: all of it before the light and
// level with it, fading out over LUMINEL_BEHIND_FADE behind it, and all of it for a light facing every way (a zero
// facing).
float luminelFacingShare(vec3 position, vec3 nearest, vec3 facing) {
    return clamp(1.0 + dot(position - nearest, facing) / LUMINEL_BEHIND_FADE, 0.0, 1.0);
}

// How much of a light's strength is left at a distance (squared, in blocks) from its nearest point: 1 at the light,
// falling smoothly to 0 at its reach and nothing beyond.
float luminelFalloff(float distanceSquared, float reach) {
    float reachSquared = reach * reach;
    if (distanceSquared >= reachSquared) {
        return 0.0;
    }
    float share = distanceSquared / reachSquared;
    float window = 1.0 - share;
    return window * window / (1.0 + LUMINEL_DISTANCE_FALLOFF * share);
}

// The colour one light adds to a surface at a view-space position with that normal, from the light's four vec4s as
// packed above: its falloff from the nearest point of its stretch, how squarely the surface faces that point (lifted
// LUMINEL_FACING_LIFT along a facing light's facing), and how much of it the way it faces lets through.
vec3 luminelShade(vec3 position, vec3 normal, vec4 first, vec4 second, vec4 colour, vec4 facing) {
    vec3 nearest = luminelNearestOnStretch(position, first.xyz, second.xyz);
    vec3 toLight = nearest - position;
    float falloff = luminelFalloff(dot(toLight, toLight), first.w);
    if (falloff <= 0.0) {
        return vec3(0.0);
    }
    vec3 toShine = toLight + facing.xyz * LUMINEL_FACING_LIFT;
    float lambert = max(dot(normal, toShine * inversesqrt(max(dot(toShine, toShine), 1e-8))), 0.0);
    return colour.rgb * (lambert * falloff * luminelFacingShare(position, nearest, facing.xyz));
}

// The clip-space position of vertex `vertex` (0 to LUMINEL_QUAD_VERTICES - 1) of the quad over the part of the screen
// some lights reach, from a volume's two vec4s as packed above and the projection the scene was drawn with: that
// corner of the rectangle set up at its depth in view space and projected, so that the view bobbing and screen effects
// the projection carries move the quad with the lights; the screen's own corner, for a quad covering it all; or one
// point, leaving no quad at all, for a volume lighting none.
vec4 luminelQuadCorner(int vertex, vec4 slopes, vec4 placing, mat4 projection) {
    vec2 corner = LUMINEL_QUAD_CORNERS[vertex];
    if (placing.z < 0.5) {
        return vec4(0.0, 0.0, 0.0, 1.0);
    }
    if (placing.y > 0.5) {
        return vec4(corner * 2.0 - 1.0, 0.0, 1.0);
    }
    return projection * vec4(mix(slopes.xy, slopes.zw, corner) * placing.x, -placing.x, 1.0);
}

// Whether a light can add anything at a view-space position: within its reach of the nearest point of its stretch,
// and not wholly behind the way it faces. A shader drawing a quad's lights lets a pixel go that no light of the quad
// reaches before it rebuilds the pixel's normal, the costly part of lighting it.
bool luminelReaches(vec3 position, vec4 first, vec4 second, vec4 facing) {
    vec3 nearest = luminelNearestOnStretch(position, first.xyz, second.xyz);
    vec3 toLight = nearest - position;
    return dot(toLight, toLight) < first.w * first.w && luminelFacingShare(position, nearest, facing.xyz) > 0.0;
}

// The hue of a colour on screen with its brightness taken out, for shaping light by what a surface shows: a dark red
// carpet gives full red, and a near-black surface, whose hue cannot be trusted, gives white.
vec3 luminelHue(vec3 scene) {
    float brightest = max(max(scene.r, scene.g), scene.b);
    return mix(vec3(1.0), scene / max(brightest, 1e-4), smoothstep(0.0, LUMINEL_HUE_FLOOR, brightest));
}

// One light's colour grown, channel by channel, by how much of that channel the surface already showed before any light
// fell on it, for light screened into the scene: scene is the colour on screen then, from a copy taken before the pass,
// and boost how much the light grows for all of a channel filled. Screened, a light fills only the headroom
// (1 - scene) a surface has left, so on a mid-grey surface it loses much of the strength it would have added; grown by
// (1 + boost * scene) a lone light gives scene + light * (1 + boost * scene) * (1 - scene), which with boost 1 is
// scene + light * (1 - scene^2). It is held to 1, so screened lights still meet in any order and never pass white, and
// every light of a pixel is grown by the same scene, whichever quad draws it.
vec3 luminelHeadroomBoost(vec3 light, vec3 scene, float boost) {
    return clamp(light * (1.0 + boost * scene), 0.0, 1.0);
}

// How saturated a colour on screen must be (1 less its darkest channel over its brightest) before light on it takes on
// some of its colour, and how saturated before it takes on all luminelSurface gives: below the first a surface counts
// as grey or white and keeps the light's own colour. The scene is read as lit, not as painted, so the game's own light
// shifts it: at midnight white concrete shows 0.38, lavender enough to be taken for colour, and grass only 0.26, too
// grey to be, which is why the surface term is off unless the player asks for it.
const float LUMINEL_SURFACE_GREY = 0.25;
const float LUMINEL_SURFACE_COLOURED = 0.5;
// How strongly light on a fully coloured surface follows the surface's hue, as the power the hue is raised to: 1 would
// keep only the surface's hue, as the hue shaping does; higher lets less of the channels the surface lacks through.
const float LUMINEL_SURFACE_PULL = 1.5;

// What each light is multiplied by on a surface showing that colour on screen, so that light on a strongly coloured
// surface takes on some of its colour, as real light takes on the colour of what it falls on: rainbow light over grass
// in daylight leaves it mostly green, and a blue lamp barely shows on red wool. Grey, white and dark surfaces, and
// those only faintly tinted, give white, so light on them keeps its own colour and a lone light in a dark room is as
// strong and saturated as without it.
vec3 luminelSurface(vec3 scene) {
    float brightest = max(max(scene.r, scene.g), scene.b);
    float darkest = min(min(scene.r, scene.g), scene.b);
    float saturation = 1.0 - darkest / max(brightest, 1e-4);
    vec3 pulled = pow(luminelHue(scene), vec3(LUMINEL_SURFACE_PULL));
    return mix(vec3(1.0), pulled, smoothstep(LUMINEL_SURFACE_GREY, LUMINEL_SURFACE_COLOURED, saturation));
}
