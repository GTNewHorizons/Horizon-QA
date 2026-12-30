package com.gtnewhorizons.horizonqa.internal;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import net.minecraft.tileentity.TileEntity;

import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEMultiBlockBase;

/** The same synthetic identity used by GameTestHelper.spawnFakePlayer during construction. */
public final class GTFixtureOwner {

    public static final String NAME = "HqaBuilder";
    private static final UUID ID = UUID.nameUUIDFromBytes(NAME.getBytes(StandardCharsets.UTF_8));

    private GTFixtureOwner() {}

    static void prepareForRemoval(TileEntity tile) {
        // Directly placed controllers can lack an owner. GT looks up its team even when removing powerfail records.
        if (tile instanceof IGregTechTileEntity gt && gt.getMetaTileEntity() instanceof MTEMultiBlockBase
            && gt.getOwnerUuid() == null) {
            gt.setOwnerName(NAME);
            gt.setOwnerUuid(ID);
        }
    }
}
