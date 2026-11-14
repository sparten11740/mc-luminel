package dev.luminel.api;

/**
 * A mod's share of the lights, from {@link LuminelApi#owner(String)}: it makes the mod's groups, and clears every light
 * of the mod at once. The same mod id always gives the same owner, and clearing it leaves it in use.
 */
public final class LightOwner {
    private final String modId;

    LightOwner(String modId) {
        this.modId = modId;
    }

    /** The id of the mod whose lights these are. */
    public String modId() {
        return modId;
    }

    /** A new, empty group of the mod's lights, at normal priority, in world coordinates, with no lease. */
    public LightGroup group() {
        LuminelApi.checkThread();
        return new LightGroup(this);
    }

    /** Takes away every light of every group of the mod; their handles are removed. */
    public void clear() {
        LuminelApi.engine().clear(this);
    }

    @Override
    public String toString() {
        return "LightOwner[" + modId + "]";
    }
}
