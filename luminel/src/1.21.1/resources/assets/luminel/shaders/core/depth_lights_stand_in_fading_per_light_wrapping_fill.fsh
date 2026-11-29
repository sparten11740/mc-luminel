#version 330

// The depth renderer's light shader shading whole the pixels the light kept at half the resolution cannot give, as
// putting it together marked them, for a frame in which a light standing in for its block's own game light still fades
// and lights may show on one surface apart, a pixel's surface worked out for each light, a light's volume partial, a
// cell of it keeping its share by side.
#define HALF_FILL
#define STAND_IN
#define STAND_IN_FADING
#define SURFACE_PER_LIGHT
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
