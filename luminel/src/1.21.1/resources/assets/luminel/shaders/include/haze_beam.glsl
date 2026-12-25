// What 1.21.1 gives a beam in the air's shared body (luminel:haze.glsl), imported by each of its fragment shaders.

#define PARTIAL_VOLUMES

#moj_import <luminel:depth_lights_room.glsl>
#moj_import <luminel:lighting.glsl>
#moj_import <luminel:light_inputs.glsl>
#moj_import <luminel:occlusion.glsl>
#moj_import <luminel:light_blocks.glsl>

#ifdef MASKS
// The images lights shine through, a slot each (render.MaskImages).
uniform sampler2D MaskSampler;

#moj_import <luminel:spot_mask.glsl>
#moj_import <luminel:haze_mask.glsl>
#endif
#moj_import <luminel:level_fog.glsl>
#moj_import <luminel:haze_quad.glsl>
#moj_import <luminel:haze.glsl>

flat in mat4 inverseProjection;

out vec4 fragColor;

void main() {
    fragColor = luminelHazeTexel(gl_FragCoord.xy, inverseProjection);
}
