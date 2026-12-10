package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.util.IChatComponent;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Exposes the disconnect reason even when login fails before the client enters a world. */
@Mixin(GuiDisconnected.class)
public interface GuiDisconnectedAccessor {

    @Accessor("field_146304_f")
    IChatComponent horizonqa$getDisconnectReason();
}
