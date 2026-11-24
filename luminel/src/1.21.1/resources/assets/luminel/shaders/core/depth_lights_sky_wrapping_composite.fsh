#version 330

// The depth renderer's light shader putting together the light kept at half the resolution, shading whole the pixels it
// cannot give, for the sky path: a frame whose sky's light yields to the lights, no light standing in, a light's volume
// partial, a cell of it keeping its share by side.
#define HALF_COMPOSITE
#define SKY_YIELD
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
