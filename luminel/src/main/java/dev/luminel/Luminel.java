package dev.luminel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The mod's id and log, shared by every part of the library. */
public final class Luminel {
    /** The mod id, and the namespace of its resources and the name of its command. */
    public static final String MOD_ID = "luminel";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    private Luminel() {
    }
}
