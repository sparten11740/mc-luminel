#version 330

// The depth renderer's light shader for only the pixels the light detail keeps, a
// light's volume partial, a cell of it keeping its share by side.
#define HALF_LIGHT
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
