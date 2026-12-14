/**
 * Internal bridge between the API and its implementations in Luminel and the test kit. Public access lets those
 * artifacts share the bridge. It can change in any release. Integrations should use {@link dev.luminel.api} and
 * the test kit's {@code dev.luminel.testkit} package.
 */
package dev.luminel.api.engine;
