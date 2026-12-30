package com.gtnewhorizons.horizonqa.examples;

import com.gtnewhorizons.horizonqa.examples.tests.MultiplayerChestActions;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;

public class ClientProxy extends CommonProxy {

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        MultiplayerChestActions.register();
        if (Boolean.getBoolean("horizonqaexamples.checkLab")) {
            FMLCommonHandler.instance()
                .bus()
                .register(new LabLifecycle());
        }
    }
}
