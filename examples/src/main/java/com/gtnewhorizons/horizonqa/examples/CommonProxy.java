package com.gtnewhorizons.horizonqa.examples;

import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

/** Receives Forge lifecycle events on both sides. Client-only registrations belong in {@link ClientProxy}. */
public class CommonProxy {

    /**
     * Loads the greeting and logs the running examples version.
     *
     * @param event supplies the suggested configuration file
     */
    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());

        ExamplesMod.LOG.info(Config.greeting);
        ExamplesMod.LOG.info("I am GTNH GameTest Examples at version " + Tags.VERSION);
    }

    /**
     * Provides the initialization hook that the client extends to register its actions.
     *
     * @param event Forge initialization event
     */
    public void init(FMLInitializationEvent event) {}

    /**
     * Provides a hook for work that requires all mods to have initialized. The examples need none.
     *
     * @param event Forge post-initialization event
     */
    public void postInit(FMLPostInitializationEvent event) {}

    /**
     * Leaves test discovery and command registration to Horizon-QA.
     *
     * @param event startup of a dedicated or integrated server
     */
    public void serverStarting(FMLServerStartingEvent event) {}
}
