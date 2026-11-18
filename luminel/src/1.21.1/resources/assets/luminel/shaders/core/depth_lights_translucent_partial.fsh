#version 330

// The depth renderer's light shader for its second pass, over translucent geometry drawn since the first, a light's
// volume partial.
#define TRANSLUCENT
#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
