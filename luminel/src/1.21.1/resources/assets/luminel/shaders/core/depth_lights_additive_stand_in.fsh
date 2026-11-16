#version 330

// The depth renderer's light shader in the additive mode for a frame with a light standing in for its block's own game
// light: as depth_lights_additive.fsh, and taking that block's game light out of the picture where the light falls,
// by a second grid of the game's light, that without such blocks; drawn unblended, it writes the finished colour.
#define SHAPING 0
#define STAND_IN

#moj_import <luminel:depth_lights.glsl>
