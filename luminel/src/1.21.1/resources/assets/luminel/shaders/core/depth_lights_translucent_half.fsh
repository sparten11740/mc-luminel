#version 330

// The depth renderer's light shader for its second pass, for only the pixels the light detail keeps.
#define TRANSLUCENT
#define HALF_LIGHT

#moj_import <luminel:depth_lights_header.glsl>
