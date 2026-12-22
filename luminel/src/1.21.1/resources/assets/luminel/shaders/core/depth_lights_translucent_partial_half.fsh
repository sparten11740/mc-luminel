#version 330

// The depth renderer's light shader for its second pass, for only the pixels the light detail keeps, a light's volume partial.
#define TRANSLUCENT
#define HALF_LIGHT
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
