#version 330

// Lights the opaque world from its depth alone, one full-screen triangle after the terrain: each pixel's view-space
// position comes back from its depth, its normal from its neighbours' positions, and every light in reach adds to it.
// Every light shines from the stretch between its two ends, lit from the nearest point of it: a point light's ends are
// the same point. SHAPING and MAX_LIGHTS are defined by the pipeline: 0 adds the light's colour, 1 is blended against
// the scene's colour by the pipeline's blend function, 2 reads the scene's colour and keeps only its hue.

layout(std140) uniform LuminelFrame {
    mat4 InvProj;
    vec2 ScreenSize;
    int LightCount;
    float Pad;
};

layout(std140) uniform LuminelLights {
    // Four vec4s a light, in view space and blocks: xyz one end, w the reach; xyz the other end; rgb the colour times
    // the intensity and fade, w 1 when the light faces one way; xyz that facing, of unit length.
    vec4 Lights[MAX_LIGHTS * 4];
};

uniform sampler2D DepthSampler;
#if SHAPING == 2
uniform sampler2D SceneSampler;
#endif

in vec2 texCoord;

out vec4 fragColor;

// How fast light fades with distance beyond the window to its reach, per block squared: 0 is flat, higher is sharper
// about the source.
const float DISTANCE_FALLOFF = 0.15;
// Below this brightness a pixel's hue is too noisy to trust, so the hue mode fades it towards white.
const float HUE_FLOOR = 0.08;
// Depth of the far plane, where nothing was drawn and nothing is lit.
const float SKY_DEPTH = 1.0;
// How far behind a facing light a surface fades out, in blocks: the wall a strip lies on is lit, the room behind the
// wall is not.
const float BEHIND_FADE = 0.5;

// The view-space position of a pixel, from its depth and the inverse projection.
vec3 viewPosition(ivec2 pixel) {
    ivec2 clamped = clamp(pixel, ivec2(0), ivec2(ScreenSize) - 1);
    float depth = texelFetch(DepthSampler, clamped, 0).r;
    vec2 uv = (vec2(clamped) + 0.5) / ScreenSize;
    vec4 clip = vec4(uv * 2.0 - 1.0, depth * 2.0 - 1.0, 1.0);
    vec4 view = InvProj * clip;
    return view.xyz / view.w;
}

// The shorter of the two steps to a pixel's neighbours, so an edge between near and far surfaces takes the normal of
// the surface it belongs to, not one spanning the gap.
vec3 shorterStep(vec3 centre, vec3 before, vec3 after) {
    vec3 forward = after - centre;
    vec3 backward = centre - before;
    return dot(forward, forward) < dot(backward, backward) ? forward : backward;
}

// The point of the stretch from start to end nearest a position: one end when they are the same point.
vec3 nearestOnStretch(vec3 position, vec3 start, vec3 end) {
    vec3 along = end - start;
    float lengthSquared = dot(along, along);
    float t = lengthSquared > 0.0 ? clamp(dot(position - start, along) / lengthSquared, 0.0, 1.0) : 0.0;
    return start + along * t;
}

// How much of a facing light reaches a position from its nearest point: all of it before the light and level with it,
// fading out over BEHIND_FADE behind it; all of it for a light facing every way.
float facingShare(vec3 position, vec3 nearest, vec4 colour, vec3 facing) {
    if (colour.w < 0.5) {
        return 1.0;
    }
    return clamp(1.0 + dot(position - nearest, facing) / BEHIND_FADE, 0.0, 1.0);
}

void main() {
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float depth = texelFetch(DepthSampler, pixel, 0).r;
    if (depth >= SKY_DEPTH) {
        discard;
    }
    vec3 position = viewPosition(pixel);
    vec3 dx = shorterStep(position, viewPosition(pixel + ivec2(-1, 0)), viewPosition(pixel + ivec2(1, 0)));
    vec3 dy = shorterStep(position, viewPosition(pixel + ivec2(0, -1)), viewPosition(pixel + ivec2(0, 1)));
    vec3 normal = normalize(cross(dx, dy));

    vec3 light = vec3(0.0);
    for (int i = 0; i < LightCount; i++) {
        vec4 start = Lights[i * 4];
        vec3 nearest = nearestOnStretch(position, start.xyz, Lights[i * 4 + 1].xyz);
        vec3 toLight = nearest - position;
        float distanceSquared = dot(toLight, toLight);
        float reach = start.w;
        if (distanceSquared >= reach * reach) {
            continue;
        }
        float distance = max(sqrt(distanceSquared), 1e-4);
        float lambert = max(dot(normal, toLight / distance), 0.0);
        float window = 1.0 - distanceSquared / (reach * reach);
        float falloff = window * window / (1.0 + DISTANCE_FALLOFF * distanceSquared);
        vec4 colour = Lights[i * 4 + 2];
        light += colour.rgb * (lambert * falloff * facingShare(position, nearest, colour, Lights[i * 4 + 3].xyz));
    }

#if SHAPING == 2
    vec3 scene = texelFetch(SceneSampler, pixel, 0).rgb;
    float brightest = max(max(scene.r, scene.g), scene.b);
    vec3 hue = mix(vec3(1.0), scene / max(brightest, 1e-4), smoothstep(0.0, HUE_FLOOR, brightest));
    light *= hue;
#endif

    fragColor = vec4(light, 1.0);
}
