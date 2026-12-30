package com.gtnewhorizons.horizonqa.examples;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

/** Forge entry point for the runnable Horizon-QA examples. HQA discovers test holders independently. */
@Mod(
    modid = ExamplesMod.MODID,
    version = Tags.VERSION,
    name = "Horizon QA Examples",
    acceptedMinecraftVersions = "[1.7.10]")
public class ExamplesMod {

    /** Shared namespace for example test IDs and structure resources. */
    public static final String MODID = "horizonqaexamples";
    /** Logger for example startup messages and laboratory checks. */
    public static final Logger LOG = LogManager.getLogger(MODID);

    /** Forge selects the proxy for the physical side before delivering lifecycle events. */
    @SidedProxy(
        clientSide = "com.gtnewhorizons.horizonqa.examples.ClientProxy",
        serverSide = "com.gtnewhorizons.horizonqa.examples.CommonProxy")
    public static CommonProxy proxy;

    /**
     * Delegates configuration loading to the active proxy.
     *
     * @param event configuration and startup context from Forge
     */
    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        proxy.preInit(event);
    }

    /**
     * Dispatches initialization so client launches can register multiplayer actions and lab checks.
     *
     * @param event Forge initialization event
     */
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

    /**
     * Forwards the final initialization phase to the active proxy.
     *
     * @param event Forge post-initialization event
     */
    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
    }

    /**
     * Forwards each server start, including integrated worlds opened in the same client.
     *
     * @param event Forge event for the server being started
     */
    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        proxy.serverStarting(event);
    }
}
