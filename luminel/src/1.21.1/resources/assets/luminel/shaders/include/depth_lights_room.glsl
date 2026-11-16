// The room in the 1.21.1 light shader's uniform blocks, as its core shaders take no defines: LightBlocks.MAX_LIGHTS
// and VisibilityVolumes.MOST_SHIP_ENTRIES, ships' shadows being read on this version alone. The renderer checks each
// block's size as the shader loads.
#define MAX_LIGHTS 256
#define MAX_SHIP_SHADOWS 128
#define LUMINEL_SHIP_SHADOWS
