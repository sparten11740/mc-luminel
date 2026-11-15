// The test pack's settings, shared by its programs.

// How strong Luminel's light is against the game's block light: what the pack multiplies its block light by at level
// 15, which is 1 for the game's own lightmap, times how much brighter a light of Luminel's should look here, so that a
// light of intensity 1 lights white concrete past the bloom's threshold.
const float LUMINEL_BLOCKLIGHT_SCALE = 3.0;
// The distance fog: how far from the camera it starts, in blocks; how far past that it takes to thicken to 63% of the
// way, in blocks; and its colour, linear, a moonlit haze.
const float FOG_START = 16.0;
const float FOG_LENGTH = 16.0;
const vec3 FOG_COLOUR = vec3(0.02, 0.022, 0.03);
// The bloom: the linear brightness above which a pixel glows; the blur's spread as a share of the screen's height, its
// standard deviation; how many taps it takes each side of a pixel in each direction; the mip level of the bright parts
// it reads, so that each tap stands for a patch of them; and how strongly the glow is added back.
const float BLOOM_THRESHOLD = 0.5;
const float BLOOM_SPREAD = 0.1;
const int BLOOM_TAPS = 24;
const float BLOOM_LOD = 3.0;
const float BLOOM_STRENGTH = 6.0;
// The sRGB curve, roughly, by which the game's colours are made linear and the picture is shown.
const float GAMMA = 2.2;
