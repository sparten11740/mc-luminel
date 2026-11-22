#version 330

// The depth renderer's light shader keeping the light of every other pixel of every other row at half the resolution,
// for a frame with a light standing in for its block's own game light, a light's volume partial, a cell of it keeping
// its share by side.
#define HALF_LIGHT
#define STAND_IN
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
