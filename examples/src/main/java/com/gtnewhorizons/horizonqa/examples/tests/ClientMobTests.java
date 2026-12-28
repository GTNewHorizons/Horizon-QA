package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.entity.passive.EntityChicken;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;

@GameTestHolder(value = "horizonqaexamples", clientOnly = true)
public final class ClientMobTests {

    @GameTest(timeoutTicks = 200)
    public static void explicitSpawns(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .server("only HQA spawns are admitted", () -> {
                var world = helper.getWorld();
                helper.assertFalse(
                    world.getGameRules()
                        .getGameRuleBooleanValue("doMobSpawning"));
                EntityChicken chicken = helper.spawnEntity(new EntityChicken(world), 1, 1, 1);
                helper.assertFalse(chicken.isDead);
                EntityChicken other = new EntityChicken(world);
                other.setPosition(chicken.posX, chicken.posY, chicken.posZ);
                helper.assertFalse(world.spawnEntityInWorld(other));
            })
            .mobs(true)
            .succeed();
    }
}
