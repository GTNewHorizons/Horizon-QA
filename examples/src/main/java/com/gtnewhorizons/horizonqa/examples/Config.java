package com.gtnewhorizons.horizonqa.examples;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

/** Forge configuration for the examples mod's startup message. */
public class Config {

    private Config() {}

    /** Message logged during pre-initialization. Its initial value supplies the configuration default. */
    public static String greeting = "Hello from examples";

    /**
     * Reads the greeting and saves any defaults added to the configuration.
     *
     * @param configFile configuration file suggested by Forge
     */
    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

        greeting = configuration.getString("greeting", Configuration.CATEGORY_GENERAL, greeting, "How shall I greet?");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
