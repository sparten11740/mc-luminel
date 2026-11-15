// The room in the 1.21.1 light shader's uniform blocks, as LightBlocks.MAX_LIGHTS, imported by both its stages: the
// vertex shader's volumes' block (core/depth_lights.vsh) and the light shader's lights' block (depth_lights.glsl); and
// in its ships' shadows' block, as VisibilityVolumes.MOST_SHIP_ENTRIES. The renderer checks each block's size against
// what it writes as the shader loads.
#define MAX_LIGHTS 256
#define MAX_SHIP_SHADOWS 128
