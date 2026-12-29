package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.entity.EntityLiving;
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
            .server("allow world spawns", () -> {
                var world = helper.getWorld();
                EntityChicken other = new EntityChicken(world);
                other.setPosition(helper.getOriginX() + 0.5, helper.getOriginY() + 1.0, helper.getOriginZ() + 0.5);
                helper.assertTrue(world.spawnEntityInWorld(other));
            })
            .succeed();
    }

    @GameTest(template = "chicken")
    public static void fixtureWithoutSession(GameTestHelper helper) {
        helper.assertEntityCount(EntityChicken.class, 1, "chicken");
        if (Boolean.getBoolean("horizonqaexamples.failFixture")) helper.fail("Intentional fixture failure");
        helper.succeed();
    }

    // The default batch ends with HelperApiTests.testChicken when both holders are selected
    @GameTest(batch = "afterOrdinaryFixture", timeoutTicks = 200)
    public static void noMobsAfterOrdinaryFixture(GameTestHelper helper) {
        noMobsAfterCleanup(helper);
    }

    @GameTest(timeoutTicks = 200)
    public static void noMobsAfterCleanup(GameTestHelper helper) {
        ClientTest.scenario(helper)
            .server("mob suppression restored", () -> {
                var world = helper.getWorld();
                helper.assertFalse(
                    world.getGameRules()
                        .getGameRuleBooleanValue("doMobSpawning"));
                for (Object entity : world.loadedEntityList) {
                    if (entity instanceof EntityLiving mob) helper.assertTrue(mob.isDead);
                }
            })
            .succeed();
    }
}
