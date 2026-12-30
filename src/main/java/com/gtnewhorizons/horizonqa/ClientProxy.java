package com.gtnewhorizons.horizonqa;

import net.minecraftforge.client.event.GuiScreenEvent;
import net.minecraftforge.common.MinecraftForge;

import com.gtnewhorizons.horizonqa.client.ClientSession;
import com.gtnewhorizons.horizonqa.client.MultiplayerClientRuntime;
import com.gtnewhorizons.horizonqa.internal.InteractiveTestSession;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.visual.GameTestOverlayRenderer;
import com.gtnewhorizons.horizonqa.visual.SelectionOutlineClientRenderer;
import com.gtnewhorizons.horizonqa.visual.VisualManager;
import com.gtnewhorizons.horizonqa.visual.WandHudOverlay;
import com.gtnewhorizons.horizonqa.visual.WandLabelInput;
import com.gtnewhorizons.horizonqa.visual.WandLabelRenderer;
import com.gtnewhorizons.horizonqa.visual.editor.WandFreecamController;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

public class ClientProxy extends CommonProxy {

    private com.gtnewhorizons.horizonqa.client.ClientTestRuntime clientTests;

    @Override
    public void init(FMLInitializationEvent event) {
        super.init(event);
        if (MultiplayerFiles.client()) {
            FMLCommonHandler.instance()
                .bus()
                .register(new MultiplayerClientRuntime());
        } else if (HorizonQAProperties.clientTestsEnabled()) {
            clientTests = new com.gtnewhorizons.horizonqa.client.ClientTestRuntime(() -> startTests(null), preview);
            FMLCommonHandler.instance()
                .bus()
                .register(clientTests);
        }
        if (HorizonQAProperties.clientAutomationEnabled()) MinecraftForge.EVENT_BUS.register(this);
        if (!HorizonQAProperties.interactiveFeaturesEnabled()) return;
        WandLabelInput.registerKeyBinding();
        WandFreecamController.registerKeyBinding();
        FMLCommonHandler.instance()
            .bus()
            .register(new WandLabelInput());
        FMLCommonHandler.instance()
            .bus()
            .register(WandFreecamController.INSTANCE);
        MinecraftForge.EVENT_BUS.register(WandFreecamController.INSTANCE);
        MinecraftForge.EVENT_BUS.register(new SelectionOutlineClientRenderer());
        MinecraftForge.EVENT_BUS.register(new GameTestOverlayRenderer());
        MinecraftForge.EVENT_BUS.register(new WandHudOverlay());
        MinecraftForge.EVENT_BUS.register(new WandLabelRenderer());
        InteractiveTestSession.onClearAllCallback = VisualManager::clearAll;
    }

    @SubscribeEvent
    public void screenDrawFinished(GuiScreenEvent.DrawScreenEvent.Post event) {
        ClientSession.screenDrawFinished(event.gui);
    }

    @Override
    public void finishRun(com.gtnewhorizons.horizonqa.report.RunResult result) {
        if (clientTests != null) clientTests.finish(result);
        else super.finishRun(result);
    }
}
