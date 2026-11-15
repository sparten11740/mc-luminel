// A Gaussian blur along one direction (across or up) over a mip level of a buffer, for the bloom: BLOOM_TAPS taps each
// side, spread so that its standard deviation is BLOOM_SPREAD of the screen's height; aspect is the screen's width over
// its height.

vec3 blur(sampler2D bright, vec2 texcoord, vec2 direction, float aspect) {
    float sigma = BLOOM_SPREAD;
    vec2 stride = direction * (3.0 * sigma / float(BLOOM_TAPS)) * vec2(1.0 / aspect, 1.0);
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    for (int tap = -BLOOM_TAPS; tap <= BLOOM_TAPS; tap++) {
        float along = 3.0 * sigma * float(tap) / float(BLOOM_TAPS);
        float weight = exp(-0.5 * along * along / (sigma * sigma));
        sum += textureLod(bright, texcoord + stride * float(tap), BLOOM_LOD).rgb * weight;
        weights += weight;
    }
    return sum / weights;
}
