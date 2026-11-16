package dev.luminel.examples;

/**
 * A lamp's block entity, as far as its light goes: the guide shows the members a mod adds to its own, which the game
 * makes with its type, position and state.
 */
class LampBlockEntity extends BlockEntity {
    /** The lamp's light: made at its first client tick where Luminel is in use, so never on a server. */
    private LuminelLamp light;

    /** Each tick of the client's lamp, from the block's client ticker, seen or not. */
    void clientTick() {
        if (!LuminelCheck.lightsIn(getLevel())) {
            return;
        }
        if (light == null) {
            light = new LuminelLamp();
        }
        light.tick(getBlockPos());
    }

    /** As the lamp is broken or its chunk unloads: its light goes with it. */
    @Override
    public void setRemoved() {
        super.setRemoved();
        if (light != null) {
            light.removed();
        }
    }

    /**
     * How strongly the lamp's renderer draws its own halo this frame, from 0 to 1: whole wherever Luminel's light is
     * missing, and fading out as that light fades in, so that neither pops.
     */
    float haloStrength() {
        return light == null ? 1F : 1F - light.shown();
    }
}
