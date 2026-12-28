package com.gtnewhorizons.horizonqa.examples;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.passive.EntityChicken;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraft.world.WorldType;

import com.gtnewhorizons.horizonqa.api.ManualSession;
import com.gtnewhorizons.horizonqa.client.ClientTestRuntime;
import com.gtnewhorizons.horizonqa.internal.GameTestRunner;
import com.gtnewhorizons.horizonqa.internal.ScratchWorldMobs;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** End-to-end checks for the example lab in a disposable client directory. */
public final class LabLifecycle {

    private enum Stage {
        LAB,
        CLOSED,
        EXIT,
        NORMAL,
        PAUSE,
        DONE
    }

    private volatile Stage stage = Stage.LAB;
    private volatile boolean restored;

    @SubscribeEvent
    public void server(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        MinecraftServer server = MinecraftServer.getServer();
        if (server.getConfigurationManager().playerEntityList.isEmpty()) return;
        EntityPlayerMP player = (EntityPlayerMP) server.getConfigurationManager().playerEntityList.get(0);
        WorldServer world = (WorldServer) player.worldObj;
        if (stage == Stage.LAB && GameTestRunner.isManualActive()) {
            check(
                !GameTestRunner.manualStructures()
                    .isEmpty(),
                "missing fixture");
            server.getCommandManager()
                .executeCommand(player, "qa close");
            check(!GameTestRunner.isManualActive() && ScratchWorldMobs.INSTANCE.owns(world), "close left the lab open");
            check(!GameTestRunner.closeActiveManual(), "second close");
            List<Integer> order = new ArrayList<>();
            try {
                ManualSession.open(world, player, session -> {
                    session.onClose(() -> order.add(1));
                    session.onClose(() -> {
                        order.add(2);
                        throw new IllegalStateException("cleanup");
                    });
                    throw new IllegalArgumentException("setup");
                });
                throw new AssertionError("setup succeeded");
            } catch (IllegalArgumentException expected) {
                check(
                    "setup".equals(expected.getMessage()) && expected.getSuppressed().length == 1
                        && order.equals(Arrays.asList(2, 1)),
                    "incomplete cleanup");
            }
            ManualSession.open(world, player, s -> s.onClose(() -> restored = true));
            stage = Stage.CLOSED;
        } else if (stage == Stage.NORMAL) {
            check(restored, "shutdown skipped cleanup");
            check(!ScratchWorldMobs.INSTANCE.owns(world), "ordinary save owned by lab");
            boolean spawn = world.getGameRules()
                .getGameRuleBooleanValue("doMobSpawning");
            EntityChicken chicken = new EntityChicken(world);
            chicken.setPosition(player.posX, player.posY, player.posZ);
            check(world.spawnEntityInWorld(chicken), "spawn refused");
            try (ManualSession ignored = ManualSession.open(world, player, s -> {})) {
                throw new AssertionError("opened on ordinary save");
            } catch (IllegalArgumentException expected) {
                check(
                    !chicken.isDead && spawn
                        && world.getGameRules()
                            .getGameRuleBooleanValue("doMobSpawning"),
                    "ordinary save mutated");
            } finally {
                chicken.setDead();
            }
            stage = Stage.PAUSE;
        }
    }

    @SubscribeEvent
    public void client(TickEvent.ClientTickEvent event) throws Exception {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (stage == Stage.CLOSED) {
            check(mc.theWorld != null && ClientTestRuntime.isRunning(), "scratch world lost on close");
            check(mc.gameSettings.getSoundLevel(SoundCategory.MUSIC) == 0.0F, "lab music");
            mc.gameSettings.saveOptions();
            check(
                Files.readAllLines(new File(mc.mcDataDir, "options.txt").toPath(), StandardCharsets.UTF_8)
                    .contains("soundCategory_music:0.25"),
                "saved lab override");
            stage = Stage.EXIT;
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            mc.displayGuiScreen(new GuiMainMenu());
        } else if (stage == Stage.EXIT && !ClientTestRuntime.isRunning() && restored) {
            check(mc.gameSettings.getSoundLevel(SoundCategory.MUSIC) == 0.25F, "music not restored");
            String name = "normal-" + UUID.randomUUID();
            stage = Stage.NORMAL;
            mc.launchIntegratedServer(
                name,
                name,
                new WorldSettings(0L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT));
        } else if (stage == Stage.PAUSE && mc.thePlayer != null && mc.theWorld != null) {
            if (!(mc.currentScreen instanceof GuiIngameMenu)) mc.displayGuiScreen(new GuiIngameMenu());
            if (!mc.isGamePaused()) return;
            stage = Stage.DONE;
            mc.theWorld.sendQuittingDisconnectingPacket();
            mc.loadWorld(null);
            ExamplesMod.LOG.info("LAB_LIFECYCLE_PASSED");
            mc.shutdown();
        }
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
