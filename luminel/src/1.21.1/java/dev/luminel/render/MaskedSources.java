package dev.luminel.render;

import com.google.gson.JsonObject;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.GsonHelper;
import org.apache.commons.io.IOUtils;

/**
 * The game's resources with a twin of each light shader drawing lights through their masks: its files with
 * {@link ShaderContract#MASKS_DEFINE} and the masks' sampler added, as 1.21.1 gives shaders no defines. The fragment
 * shader takes a name of its own too, as the game keeps one compiled by it.
 */
record MaskedSources(ResourceProvider resources) implements ResourceProvider {
    private static final String TWIN = "_masked";
    private static final String JSON = TWIN + ".json";
    private static final String FRAGMENT = TWIN + ".fsh";

    /** The name of a shader's twin. */
    static ResourceLocation twin(ResourceLocation shader) {
        return shader.withPath(shader.getPath() + TWIN);
    }

    @Override
    public Optional<Resource> getResource(ResourceLocation file) {
        if (file.getPath().endsWith(JSON)) {
            return changed(file, MaskedSources::json);
        }
        return file.getPath().endsWith(FRAGMENT) ? changed(file, MaskedSources::fragment) : resources.getResource(file);
    }

    private Optional<Resource> changed(ResourceLocation twin, UnaryOperator<String> change) {
        return resources.getResource(twin.withPath(twin.getPath().replace(TWIN, ""))).map(resource -> new Resource(
            resource.source(), () -> new ByteArrayInputStream(change.apply(text(resource))
                .getBytes(StandardCharsets.UTF_8))));
    }

    private static String text(Resource resource) {
        try (BufferedReader reader = resource.openAsReader()) {
            return IOUtils.toString(reader);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static String json(String text) {
        JsonObject json = GsonHelper.parse(text);
        json.addProperty("fragment", GsonHelper.getAsString(json, "fragment") + TWIN);
        JsonObject sampler = new JsonObject();
        sampler.addProperty("name", ShaderContract.MASK_SAMPLER);
        GsonHelper.getAsJsonArray(json, "samplers").add(sampler);
        return json.toString();
    }

    /** The define goes after the version, which a shader starts with. */
    static String fragment(String text) {
        return text.replaceFirst("(?m)^#version .*$", "$0\n#define " + ShaderContract.MASKS_DEFINE);
    }
}
