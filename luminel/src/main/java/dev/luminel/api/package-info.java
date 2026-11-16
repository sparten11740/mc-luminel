/**
 * Luminel's public API: coloured light for any mod, drawn by whichever backend the client in hand can run.
 *
 * <pre>{@code
 * LightGroup lamps = LuminelApi.owner("mymod").group();
 * LightHandle lamp = lamps.add(PointLight.at(x, y, z).colour(0xFFAA33).intensity(0.8F).reach(9));
 * lamp.set(PointLight.at(x, y + 1, z).colour(0xFFAA33).reach(9));
 * lamp.remove();
 * if (!LuminelApi.drawing()) {
 *     // draw the mod's own fallback: nothing on this client draws real light
 * }
 * }</pre>
 *
 * <p>It names nothing of Minecraft's or any loader's, so one jar, {@code dev.luminel:luminel-api} (Java 17), serves
 * every version and loader; mods compile against it and never bundle it, as Luminel carries the same classes.
 * {@link dev.luminel.api.PoseSource} is the one interface mods implement and never gains a method they must write;
 * every other type is Luminel's own (final, or the sealed {@link dev.luminel.api.Light}) and may gain methods in a
 * minor version. Nothing public is removed or changed within a major version, except
 * {@link dev.luminel.api.LightEngine}, Luminel's side, which mods never touch.
 */
package dev.luminel.api;
