package dev.luminel;

import net.minecraft.resources.ResourceLocation;

/** Resource location factories for games exposing only constructors. */
public final class Locations {
    private Locations() {
    }

    public static ResourceLocation fromNamespaceAndPath(String namespace, String path) {
        return new ResourceLocation(namespace, path);
    }

    public static ResourceLocation parse(String id) {
        return new ResourceLocation(id);
    }

    public static ResourceLocation withDefaultNamespace(String path) {
        return new ResourceLocation("minecraft", path);
    }
}
