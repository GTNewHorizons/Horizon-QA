package com.gtnewhorizons.horizonqa.examples.tests;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.passive.EntityChicken;

import com.gtnewhorizons.horizonqa.api.GameTestHelper;
import com.gtnewhorizons.horizonqa.api.annotation.GameTest;
import com.gtnewhorizons.horizonqa.api.annotation.GameTestHolder;
import com.gtnewhorizons.horizonqa.api.client.ClientTest;

/** Checks which entities can spawn in a client scratch world and which survive test cleanup. */
@GameTestHolder(value = "horizonqaexamples", clientOnly = true)
public final class ClientMobTests {

    /**
     * Compares helper spawns with ordinary world spawns before and after enabling mobs.
     *
     * @param helper test context for the integrated server's scratch world
     */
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

    /**
     * Checks that the template spawns a chicken even when the test opens no client scenario.
     *
     * @param helper chicken fixture that can also exercise cleanup on intentional failure
     */
    @GameTest(template = "chicken")
    public static void fixtureWithoutSession(GameTestHelper helper) {
        helper.assertEntityCount(EntityChicken.class, 1, "chicken");
        if (Boolean.getBoolean("horizonqaexamples.failFixture")) helper.fail("Intentional fixture failure");
        helper.succeed();
    }

    /**
     * Checks for leftover mobs in a later batch. When both holders run, {@link HelperApiTests#testChicken}
     * is the last fixture in the default batch.
     *
     * @param helper test context for the integrated server's scratch world
     */
    @GameTest(batch = "afterOrdinaryFixture", timeoutTicks = 200)
    public static void noMobsAfterOrdinaryFixture(GameTestHelper helper) {
        noMobsAfterCleanup(helper);
    }

    /**
     * Checks that spawning is disabled and no live mobs remain in the loaded world.
     *
     * @param helper test context for the integrated server's scratch world
     */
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
