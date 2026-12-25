// What a light's beam in the air sends the eye along a view ray (render.Haze), the same on every version: the light
// the haze scatters along the ray's part within the cone, the reach and the depth. Imported after light_blocks.glsl,
// each version's level_fog.glsl and haze_quad.glsl, with MASKS after haze_mask.glsl too.

// The nearest and the farthest depth of each texel's pixels (luminelHazeDepths).
uniform sampler2D HazeDepthSampler;

// The places a ray is read at, at equal angles as seen from the lamp: so spread they cancel the haze's own falloff,
// one over one more than the distance squared, and lie closest where the beam is brightest.
const int LUMINEL_HAZE_PLACES = 8;
// How often each step of a ray reads the shadows where they hold colored glass: there the light turns from one cell to
// the next, and a step read once that ends at a pane leaves a ring. That, the masks and
// the lenses are compiled with MASKS alone, for the beams with any of them (render.HazeBlock.Beams): a branch by the
// light would have every other beam pay.
const int LUMINEL_HAZE_GLASS_READS = 3;
// How far one looks along with the light, as a cosine, for a place to start to show less, and to show nothing: one's
// own headlamp shows almost none of its beam.
const float LUMINEL_HAZE_ALONG_LESS = 0.5;
const float LUMINEL_HAZE_ALONG_NONE = 0.9;
#ifdef MASKS
// What a lens's radius is told over, in the fraction of its light's place (render.HazeBlock.told), and how far before
// the light its beam then starts, in blocks.
const float LUMINEL_HAZE_LENS_PART = 8.0;
const float LUMINEL_HAZE_LENS_LEAST = 0.01;
// How far behind the light the beam's edges would meet if they ran as they do at the lens, squared: a lens's radius
// over the tangent of the cone, which its edge nears further out as tangent * sqrt(ahead^2 + this). 0 without a lens.
float luminelHazeSetBack;
// The place of that light in the lights' block.
int luminelHazeLight;

// The way from the light to a place in a beam from a lens, its part beside the aim drawn in to where that light would
// pass in a beam from a point. So the cone, the mask and the shadows are read as without a lens.
vec3 luminelHazeDrawnIn(vec3 away) {
    if (luminelHazeSetBack <= 0.0) {
        return away;
    }
    vec3 aim = Lights[luminelHazeLight * 4 + 3].xyz;
    float ahead = dot(away, aim);
    return mix(ahead * aim, away, ahead / sqrt(ahead * ahead + luminelHazeSetBack));
}
#endif

// The part of a ray from the eye, by its distances, within a light's reach and cone and short of `far`, `lamp` the way
// from the eye to the light; its end before its start for none. The ray meets the cone's edge where t^2 a + 2 t b + c
// is 0, each root taken without subtracting near numbers, so a ray running along the edge finds both.
vec2 luminelHazeSpan(vec3 ray, vec3 lamp, vec3 aim, float cosine, float reach, float far) {
    float nearest = dot(lamp, ray);
    float lampSquared = dot(lamp, lamp);
    float within = reach * reach - lampSquared + nearest * nearest;
    float chord = sqrt(max(within, 0.0));
    float from = max(nearest - chord, 0.0);
    float to = min(nearest + chord, far);
#ifdef MASKS
    if (luminelHazeSetBack > 0.0) {
        float ahead = dot(ray, aim);
        float start = LUMINEL_HAZE_LENS_LEAST + dot(lamp, aim);
        from = ahead > 0.0 ? max(from, start / ahead) : from;
        to = ahead < 0.0 ? min(to, start / ahead) : ahead == 0.0 && start > 0.0 ? from : to;
    }
#endif
    if (within <= 0.0 || to <= from) {
        return vec2(1.0, 0.0);
    }
    float rayAim = dot(ray, aim);
    float eyeAim = -dot(lamp, aim);
    float cosineSquared = cosine * cosine;
    float a = rayAim * rayAim - cosineSquared;
    float b = rayAim * eyeAim + cosineSquared * nearest;
    float c = eyeAim * eyeAim - cosineSquared * lampSquared;
#ifdef MASKS
    c += (1.0 - cosineSquared) * luminelHazeSetBack;
#endif
    float under = b * b - a * c;
    // Where rounding leaves a ray that touches the edge no root, as at the lens, it is parted at its nearest place.
    vec2 roots = vec2(clamp(nearest, from, to));
    if (under > 0.0) {
        float side = b < 0.0 ? -1.0 : 1.0;
        float rootSum = -b - side * sqrt(under);
        roots = vec2(a == 0.0 ? to : rootSum / a, rootSum == 0.0 ? to : c / rootSum);
        roots = clamp(vec2(min(roots.x, roots.y), max(roots.x, roots.y)), from, to);
    }
    vec4 edges = vec4(from, roots, to);
    vec2 span = vec2(to, from);
    for (int part = 0; part < 3; part++) {
        vec3 away = ray * (0.5 * (edges[part] + edges[part + 1])) - lamp;
#ifdef MASKS
        away = luminelHazeDrawnIn(away);
#endif
        if (edges[part + 1] > edges[part] && dot(away, aim) > cosine * length(away)) {
            span = vec2(min(span.x, edges[part]), edges[part + 1]);
        }
    }
    return span;
}

// How much of a light the air at a view-space place sends the eye, seen along `ray`, the haze's own falloff and the
// shadows left out: what its cone and its reach let through, none where one looks along with it, and through the game's
// fog as the lights on surfaces are.
float luminelHazeShare(int light, vec3 at, vec3 ray, mat4 viewToWorld) {
    vec4 first = Lights[light * 4];
    vec3 away = at - first.xyz;
    float awaySquared = dot(away, away);
    float window = max(1.0 - awaySquared / (first.w * first.w), 0.0);
    float along = dot(ray, away) * inversesqrt(max(awaySquared, 1e-8));
    float share = luminelConeShare(at, first, Lights[light * 4 + 1], Lights[light * 4 + 3]) * window * window
        * (1.0 - smoothstep(LUMINEL_HAZE_ALONG_LESS, LUMINEL_HAZE_ALONG_NONE, along));
    if (share > 0.0 && (Frame[1].z & LUMINEL_SCENE_FOGGED) != 0) {
        share *= 1.0 - luminelFog(mat3(viewToWorld) * at).a;
    }
    return share;
}

// How much of each channel of a light the blocks let reach a view-space place in the air. Where a surface's shadows
// fade out far from the camera the air goes dark, as a beam lit there would show past every wall.
vec3 luminelHazeSeen(int light, vec3 at, mat4 viewToWorld) {
    LuminelVolumePlace place = luminelVolumePlace(at, vec3(0.0), viewToWorld, intBitsToFloat(Frame[6].xyz));
    int mayBeShadowed = Frame[1].y != 0 ? luminelMayBeShadowed(place, Frame[11], Frame[1].w) : 0;
    float near = luminelShadowsCount(light, place.weight);
    place.weight = 1.0;
    return near * seenPastBlocks(light, place, mayBeShadowed, vec3(1.0));
}

// A view ray as seen from the lamp: where the eye is, the way it looks, how far along it the lamp lies nearest, and how
// far off it, a block added in square.
struct LuminelHazeRay {
    vec3 eye;
    vec3 way;
    float nearest;
    float wide;
};

// The view-space place on a ray at an angle from its nearest to the lamp; in a beam from a lens the one whose light it
// shows.
vec3 luminelHazePlace(LuminelHazeRay ray, float angle) {
#ifdef MASKS
    if (luminelHazeSetBack > 0.0) {
        vec3 lamp = Lights[luminelHazeLight * 4].xyz;
        return lamp + luminelHazeDrawnIn(ray.eye + ray.way * (ray.nearest + ray.wide * tan(angle)) - lamp);
    }
#endif
    return ray.eye + ray.way * (ray.nearest + ray.wide * tan(angle));
}

// What a step of a ray sends the eye, told `at` its middle, by the angle it starts at and the one it turns by.
vec3 luminelHazeStep(int light, LuminelHazeRay ray, vec3 at, float start, float turn, mat4 viewToWorld) {
    float share = luminelHazeShare(light, at, ray.way, viewToWorld);
    if (share <= 0.0) {
        return vec3(0.0);
    }
#ifdef MASKS
    if (Frame[1].y != 0 && (Shadows[light * SHADOW_ROWS + 2].x & LUMINEL_VOLUME_COLORED) != 0) {
        vec3 seen = vec3(0.0);
        for (int read = 0; read < LUMINEL_HAZE_GLASS_READS; read++) {
            float part = (float(read) + 0.5) / float(LUMINEL_HAZE_GLASS_READS);
            seen += luminelHazeSeen(light, luminelHazePlace(ray, start + part * turn), viewToWorld);
        }
        return share / float(LUMINEL_HAZE_GLASS_READS) * seen;
    }
#endif
    return share * luminelHazeSeen(light, at, viewToWorld);
}

// The light of a light's beam reaching the eye along `ray`, for a haze of `strength`: from all the air short of `far`,
// and in alpha, its channels summed, from the part of it short of `near`, so that beams add up in both. Each place
// counts toward that part by how much of the step it stands for lies before `near`. The eye is where the view ray
// starts, off view space's origin as view bobbing moves it.
vec4 luminelHaze(int light, float strength, vec3 eye, vec3 ray, float near, float far) {
    vec3 lamp = Lights[light * 4].xyz - eye;
    vec4 facing = Lights[light * 4 + 3];
#ifdef MASKS
    bool masked = luminelHazeMasked(light);
    LuminelSpotMask mask;
    vec2 size;
    if (masked) {
        mask = luminelSpotMask(light);
        size = luminelMaskSize(mask);
        facing.w = max(facing.w, luminelHazeMaskCosine(mask, size));
    }
#endif
    vec2 span = luminelHazeSpan(ray, lamp, facing.xyz, facing.w, Lights[light * 4].w, far);
    if (span.y <= span.x) {
        return vec4(0.0);
    }
    mat4 viewToWorld = mat4(intBitsToFloat(Frame[2]), intBitsToFloat(Frame[3]), intBitsToFloat(Frame[4]),
        intBitsToFloat(Frame[5]));
    float nearest = dot(lamp, ray);
    float wide = sqrt(max(dot(lamp, lamp) - nearest * nearest, 0.0) + 1.0);
    float start = atan((span.x - nearest) / wide);
    float turn = (atan((span.y - nearest) / wide) - start) / float(LUMINEL_HAZE_PLACES);
    // A span too short for its angles to differ but by atan's error, as at a surface a hair past the cone's edge.
    if (turn <= 0.0) {
        return vec4(0.0);
    }
    float stepsBefore = (atan((near - nearest) / wide) - start) / turn;
    LuminelHazeRay seenRay = LuminelHazeRay(eye, ray, nearest, wide);
    vec3 whole = vec3(0.0);
    vec3 before = vec3(0.0);
#ifdef MASKS
    vec2 passes = masked ? luminelHazeMaskPlace(mask, size, luminelHazeDrawnIn(ray * span.x - lamp)) : vec2(0.0);
#endif
    for (int step = 0; step < LUMINEL_HAZE_PLACES; step++) {
        vec3 at = luminelHazePlace(seenRay, start + (float(step) + 0.5) * turn);
        vec3 seen = luminelHazeStep(light, seenRay, at, start + float(step) * turn, turn, viewToWorld);
#ifdef MASKS
        if (masked) {
            vec3 end = luminelHazePlace(seenRay, start + float(step + 1) * turn);
            vec2 next = luminelHazeMaskPlace(mask, size, end - eye - lamp);
            seen *= luminelHazeMaskShare(mask, size, passes, next);
            passes = next;
        }
#endif
        whole += seen;
        before += seen * clamp(stepsBefore - float(step), 0.0, 1.0);
    }
    // A narrow beam holds less air than a wide one and would fade away as it narrows, while the spot it lights does
    // not. So haze 1 shows a light of the longest reach in its own color 5 blocks out, seen square across, whatever its
    // cone: by the mean of the cone's cosines, within 6% of what a ray adds up there.
    float rim = 0.5 * (Lights[light * 4 + 1].w + Lights[light * 4 + 3].w);
    strength *= 4.5 / sqrt(max(1.0 - rim * rim, 3e-4));
    vec3 color = Lights[light * 4 + 2].rgb * (strength * turn / wide / luminelCountsAs(light, luminelCounted()));
    return vec4(color * whole, dot(color, before));
}

// What a texel of the beams' sum takes of the beam of its view (luminelHazeView), by gl_FragCoord: the light along the
// view ray through the middle of the pixels it stands for, as far as the nearest and the farthest of them.
vec4 luminelHazeTexel(vec2 at, mat4 inverseProjection) {
    vec2 screen = intBitsToFloat(Frame[0].xy);
    vec2 clip = at * luminelHazeSpacing() / screen * 2.0 - 1.0;
    // The game puts view bobbing into the projection, so the eye lies off view space's origin: a place so far before
    // the eye is the eye and as many times `way`.
    vec3 eye = inverseProjection[2].xyz / inverseProjection[2].w;
    vec3 way = (inverseProjection * vec4(clip, 0.0, 1.0)).xyz - eye * inverseProjection[3].w;
    vec2 range = texelFetch(HazeDepthSampler, ivec2(at), 0).rg * length(way);
#ifdef MASKS
    float lens = fract(inverseProjection[0].w) * LUMINEL_HAZE_LENS_PART;
    luminelHazeLight = int(inverseProjection[0].w);
    float cosine = Lights[luminelHazeLight * 4 + 3].w;
    luminelHazeSetBack = lens * lens * cosine * cosine / max(1.0 - cosine * cosine, 1e-6);
#endif
    return luminelHaze(int(inverseProjection[0].w), inverseProjection[1].w, eye, normalize(way), range.x, range.y);
}
