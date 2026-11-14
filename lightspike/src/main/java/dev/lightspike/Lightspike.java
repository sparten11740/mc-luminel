package dev.lightspike;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * What every part of the library shares: its id, by which the game knows the mod, its resources and its command, and
 * its log.
 */
public final class Lightspike {
    /** The mod id, and the namespace of its resources and the name of its command. */
    public static final String MOD_ID = "lightspike";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private Lightspike() {
    }
}
