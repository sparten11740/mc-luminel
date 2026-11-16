// The room in the 1.21.1 light shader's uniform blocks, which 1.21.1's core shaders take no defines for: in its lights'
// block and their shadows', as LightBlocks.MAX_LIGHTS, and in its ships' shadows' block, as
// VisibilityVolumes.MOST_SHIP_ENTRIES, which this version alone reads (LUMINEL_SHIP_SHADOWS). The renderer checks each
// block's size against what it writes as the shader loads.
#define MAX_LIGHTS 256
#define MAX_SHIP_SHADOWS 128
#define LUMINEL_SHIP_SHADOWS
