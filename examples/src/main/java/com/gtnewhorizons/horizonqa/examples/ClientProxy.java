package com.gtnewhorizons.horizonqa.examples;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        if (Boolean.getBoolean("horizonqaexamples.checkLab")) {
            FMLCommonHandler.instance()
                .bus()
                .register(new LabLifecycle());
        }
    }

}
