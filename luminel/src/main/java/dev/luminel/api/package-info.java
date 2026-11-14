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
 * <p>It holds no type of Minecraft's or of any loader's, so one jar, {@code dev.luminel:luminel-api}, serves every
 * Minecraft version and loader, and it compiles for Java 17. Mods compile against that jar and never bundle it; the
 * Luminel mod carries the same classes. {@link dev.luminel.api.PoseSource} is the one interface mods implement, and it
 * never gains a method they must write; every other type is Luminel's own (final classes, and the sealed
 * {@link dev.luminel.api.Light}) and may gain methods in a minor version. Nothing public is removed or changed within a
 * major version, save {@link dev.luminel.api.LightEngine}, Luminel's side of the API, which mods never touch.
 */
package dev.luminel.api;
