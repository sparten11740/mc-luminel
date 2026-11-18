#version 330

// The depth renderer's light shader for a frame without stand-ins, a light's volume partial, a cell of it keeping
// its share by side.
#define PARTIAL_VOLUMES
#define WRAPPING_VOLUMES

#moj_import <luminel:depth_lights_header.glsl>
