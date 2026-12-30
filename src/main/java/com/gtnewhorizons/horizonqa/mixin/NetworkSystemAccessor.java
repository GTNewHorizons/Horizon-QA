package com.gtnewhorizons.horizonqa.mixin;

import java.util.List;

import net.minecraft.network.NetworkSystem;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import io.netty.channel.ChannelFuture;

@Mixin(NetworkSystem.class)
public interface NetworkSystemAccessor {

    @Accessor("endpoints")
    List<ChannelFuture> horizonqa$getEndpoints();
}
