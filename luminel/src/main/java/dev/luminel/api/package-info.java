/**
 * Colored lights for Minecraft mods. Compile against {@code dev.luminel:luminel-api} on Java 17 or later.
 * Luminel supplies the classes on the client. Leave them out of your jar and check for a compatible Luminel
 * before loading your integration.
 *
 * <p>Keep one group for each lamp. Set its light from the block entity's client tick, even when the lamp is
 * behind the player. A short lease takes care of a chunk unloading without a final tick.
 *
 * <pre>{@code
 * LightOwner mod = LuminelApi.owner("mymod");
 * LightGroup lamp = mod.newGroup(level).lease(20);
 *
 * // Each client tick
 * lamp.set(PointLight.at(x, y, z).color(0xFFAA33).standsInFor(14));
 *
 * // When the block entity goes away
 * lamp.clear();
 * }</pre>
 *
 * <p>Use {@link dev.luminel.api.LightGroup} for a stable list, {@link dev.luminel.api.KeyedLightGroup} for
 * pieces that change order and {@link dev.luminel.api.HandleLightGroup} for lights you add and remove one
 * at a time. See {@link dev.luminel.api.LuminelApi} for startup and threading. To keep a glow of your own,
 * check the light's visibility and the registration returned by
 * {@link dev.luminel.api.LuminelApi#drawAfterLights}.
 *
 * <p>Pin the exact alpha you compile against. From 1.0.0 through 1.x, the compatibility promise covers
 * this package and {@code dev.luminel.testkit}. Use the test kit at the same version as the API.
 * The internal {@code dev.luminel.api.engine} bridge may change in any release.
 *
 * <p>Minor versions can add methods, light shapes, group types and light states. Include a default branch
 * when switching on shapes, groups or states. {@link dev.luminel.api.LightPriority} keeps its three values
 * throughout 1.x, and {@link dev.luminel.api.PoseSource} keeps one abstract method.
 */
package dev.luminel.api;
