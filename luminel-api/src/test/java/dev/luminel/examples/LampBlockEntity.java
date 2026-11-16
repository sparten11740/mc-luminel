package dev.luminel.examples;

/** The parts of a lamp's block entity that deal with its light; the game makes it with its type, position and state. */
class LampBlockEntity extends BlockEntity {
    /** Made at the first client tick, and only where Luminel is in use. */
    private LuminelLamp light;

    /** From the block's client ticker. */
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

    /** How strongly the lamp's renderer draws its own halo: whole where Luminel's light is missing. */
    float haloStrength() {
        return light == null ? 1F : 1F - light.shown();
    }
}
