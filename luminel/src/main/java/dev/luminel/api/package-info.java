/**
 * Luminel's public API: colored light for any mod, drawn by whichever backend the client in hand can run.
 *
 * <pre>{@code
 * HandleLightGroup lamps = LuminelApi.owner("mymod").newHandleGroup();
 * LightHandle lamp = lamps.add(PointLight.at(x, y, z).color(0xFFAA33).intensity(0.8F).reach(9));
 * lamp.set(PointLight.at(x, y + 1, z).color(0xFFAA33).reach(9));
 * lamp.remove();
 * if (!LuminelApi.drawing()) {
 *     // draw the mod's own fallback: nothing on this client draws real light
 * }
 * }</pre>
 *
 * <p>It names nothing of Minecraft's or any loader's, so one jar, {@code dev.luminel:luminel-api} (Java 17), serves
 * every version and loader; mods compile against it and never bundle it, as Luminel carries the same classes.
 * {@link dev.luminel.api.PoseSource} is the one interface mods implement and never gains a method they must write;
 * every other type is Luminel's own, final or sealed ({@link dev.luminel.api.Light}, which may gain kinds, and
 * {@link dev.luminel.api.AbstractLightGroup}, a group by list, by key or by handles). {@code dev.luminel.api.engine}
 * is Luminel's own side, which mods never touch.
 *
 * <p>While Luminel is at 1.0.0's alphas, any alpha may break anything, so a mod pins the exact alpha it was built
 * against. From 1.0.0 on, types may gain methods in a minor version, and nothing public is removed or changed within
 * a major version, {@code dev.luminel.api.engine} aside.
 */
package dev.luminel.api;
