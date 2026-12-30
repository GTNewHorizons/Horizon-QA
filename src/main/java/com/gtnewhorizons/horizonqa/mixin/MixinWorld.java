package com.gtnewhorizons.horizonqa.mixin;

import net.minecraft.block.Block;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.gtnewhorizons.horizonqa.internal.ConstructionGuard;

/** Survival builders receive the real world and can place ordinary casings as well as GT tiles. */
@Mixin(World.class)
public abstract class MixinWorld {

    @Inject(method = "setBlock(IIILnet/minecraft/block/Block;II)Z", at = @At("HEAD"), require = 1)
    private void horizonqa$checkBlock(int x, int y, int z, Block block, int meta, int flags,
        CallbackInfoReturnable<Boolean> cir) {
        ConstructionGuard.checkWrite((World) (Object) this, x, y, z);
    }

    @Inject(method = "setBlockMetadataWithNotify", at = @At("HEAD"), require = 1)
    private void horizonqa$checkMetadata(int x, int y, int z, int meta, int flags,
        CallbackInfoReturnable<Boolean> cir) {
        ConstructionGuard.checkWrite((World) (Object) this, x, y, z);
    }

    @Inject(method = "setTileEntity", at = @At("HEAD"), require = 1)
    private void horizonqa$checkTile(int x, int y, int z, TileEntity tile, CallbackInfo ci) {
        ConstructionGuard.checkWrite((World) (Object) this, x, y, z);
    }

    @Inject(method = "removeTileEntity", at = @At("HEAD"), require = 1)
    private void horizonqa$checkRemoveTile(int x, int y, int z, CallbackInfo ci) {
        ConstructionGuard.checkWrite((World) (Object) this, x, y, z);
    }
}
