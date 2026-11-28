#version 330

// The depth renderer's light shader for a frame with a light standing in for its block's own game light and lights that
// may show on one surface apart, a pixel's surface worked out for each light, a light's volume partial, a cell of it
// keeping its share by side.
#define STAND_IN
#define SURFACE_PER_LIGHT
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
