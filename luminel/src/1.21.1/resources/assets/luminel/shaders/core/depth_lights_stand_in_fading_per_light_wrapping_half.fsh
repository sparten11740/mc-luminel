#version 330

// The depth renderer's light shader keeping the light of every other pixel of every other row at half the resolution,
// for a frame in which a light standing in for its block's own game light still fades and lights may show on one
// surface apart, a pixel's surface worked out for each light, a light's volume partial, a cell of it keeping its share
// by side.
#define HALF_LIGHT
#define STAND_IN
#define STAND_IN_FADING
#define SURFACE_PER_LIGHT
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
