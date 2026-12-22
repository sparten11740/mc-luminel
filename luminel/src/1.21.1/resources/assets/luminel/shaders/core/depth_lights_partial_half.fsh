#version 330

// The depth renderer's light shader for only the pixels the light detail keeps, a
// light's volume partial.
#define HALF_LIGHT
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
