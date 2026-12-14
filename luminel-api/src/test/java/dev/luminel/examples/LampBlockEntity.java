package dev.luminel.examples;

/** Client lighting for a lamp block entity. */
class LampBlockEntity extends BlockEntity {
    /** Created on the first client tick with Luminel active. */
    private LuminelLamp light;

    /** Updates the light from the block's client ticker. */
    void clientTick() {
        if (!LuminelCheck.lightsIn(getLevel())) {
            return;
        }
        if (light == null) {
            light = new LuminelLamp();
        }
        light.tick(getBlockPos());
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        if (light != null) {
            light.removed();
        }
    }

    /** Returns full halo strength when the lamp has no visible light. */
    float haloStrength() {
        return light == null ? 1F : 1F - light.visibility();
    }
}
