package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Reset an interrupted press without dispatching events to a closed screen. */
@Mixin(GuiScreen.class)
public interface GuiScreenAccessor {

    @Accessor("eventButton")
    void horizonqa$setEventButton(int button);

    @Accessor("field_146298_h")
    void horizonqa$setTouchValue(int touches);

    @Accessor("selectedButton")
    void horizonqa$setSelectedButton(GuiButton button);
}
