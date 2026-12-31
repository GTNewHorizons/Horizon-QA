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

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** End-to-end checks for the example lab in a disposable client directory. */
public final class LabLifecycle {

    private enum Stage {
        LAB,
        CLOSED,
        MENU,
        REOPEN,
        REOPENED,
        EXIT,
        NORMAL,
        PAUSE,
        DONE
    }

    private volatile Stage stage = Stage.LAB;
    private volatile boolean restored;
    private Thread serverThread;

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
            EntityChicken fixture = null;
            for (Object entity : world.loadedEntityList) {
                if (entity instanceof EntityChicken chicken && !chicken.isDead) fixture = chicken;
            }
            check(fixture != null, "template chicken missing");
            try {
                ManualSession.open(world, player, session -> { throw new AssertionError("second setup ran"); });
                throw new AssertionError("second lab opened");
            } catch (IllegalStateException expected) {
                check(GameTestRunner.isManualActive(), "original session lost");
            }
            server.getCommandManager()
                .executeCommand(player, "qa close");
            check(!GameTestRunner.isManualActive() && ScratchWorldMobs.INSTANCE.owns(world), "close left the lab open");
            check(fixture.isDead, "template chicken survived close");
            check(!GameTestRunner.closeActiveManual(), "second close");
            stage = Stage.CLOSED;
        } else if (stage == Stage.REOPEN) {
            WorldServer other = server.worldServerForDimension(1);
            check(other != null && other != world, "missing second dimension");
            try {
                ManualSession.open(other, player, session -> { throw new AssertionError("wrong world setup ran"); });
                throw new AssertionError("player from a different dimension admitted");
            } catch (IllegalArgumentException expected) {
                check(!GameTestRunner.isManualActive(), "world mismatch acquired the runner");
            }
            // Directly placed GT controllers may have no owner when the grid is cleared.
            try (ManualSession session = ManualSession.open(world, player, s -> {})) {
                var pos = session.placeStructure("horizonqaexamples:ebf")
                    .absolute("controller");
                var controller = (IGregTechTileEntity) world.getTileEntity(pos.x(), pos.y(), pos.z());
                controller.setOwnerUuid(null);
            }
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
            ManualSession.open(world, player, session -> {
                session.onClose(() -> restored = true);
                session.onClose(() -> { throw new IllegalStateException("suppressed lab cleanup failure"); });
                session.onClose(() -> { throw new IllegalArgumentException("primary lab cleanup failure"); });
            });
            serverThread = Thread.currentThread();
            stage = Stage.REOPENED;
        } else if (stage == Stage.NORMAL) {
            check(restored, "shutdown skipped cleanup");
            check(!GameTestRunner.isManualActive(), "shutdown retained the manual runner");
            check(!ScratchWorldMobs.INSTANCE.owns(world), "ordinary save owned by lab");
            WorldServer other = server.worldServerForDimension(1);
            EntityChicken witness = new EntityChicken(other);
            // The empty second dimension has no player keeping the witness chunk loaded
            witness.forceSpawn = true;
            witness.setPosition(0.5, 65, 0.5);
            check(other.spawnEntityInWorld(witness), "second dimension spawn refused");
            boolean otherSpawn = other.getGameRules()
                .getGameRuleBooleanValue("doMobSpawning");
            boolean spawn = world.getGameRules()
                .getGameRuleBooleanValue("doMobSpawning");
            EntityChicken chicken = new EntityChicken(world);
            chicken.setPosition(player.posX, player.posY, player.posZ);
            check(world.spawnEntityInWorld(chicken), "spawn refused");
            try (ManualSession ignored = ManualSession.open(world, player, s -> {})) {
                throw new AssertionError("opened on ordinary save");
            } catch (IllegalArgumentException expected) {
                check(
                    !witness.isDead && otherSpawn == other.getGameRules()
                        .getGameRuleBooleanValue("doMobSpawning"),
                    "second dimension mutated");
                check(
                    !chicken.isDead && spawn
                        && world.getGameRules()
                            .getGameRuleBooleanValue("doMobSpawning"),
                    "ordinary save mutated");
            } finally {
                chicken.setDead();
                witness.setDead();
            }
            serverThread = Thread.currentThread();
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
            check(!GameTestRunner.isManualActive(), "lab reopened before close was observed");
            check(mc.gameSettings.pauseOnLostFocus, "focus loss disabled");
            check(mc.gameSettings.getSoundLevel(SoundCategory.MASTER) == 0.5F, "lab master volume");
            mc.gameSettings.saveOptions();
            check(
                Files.readAllLines(new File(mc.mcDataDir, "options.txt").toPath(), StandardCharsets.UTF_8)
                    .containsAll(Arrays.asList("soundCategory_music:0.25", "soundCategory_master:0.25")),
                "saved lab override");
            mc.displayGuiScreen(new GuiIngameMenu());
            stage = Stage.MENU;
        } else if (stage == Stage.MENU) {
            check(mc.currentScreen instanceof GuiIngameMenu && !mc.isGamePaused(), "paused in lab");
            mc.displayGuiScreen(null);
            stage = Stage.REOPEN;
        } else if (stage == Stage.REOPENED) {
            stage = Stage.EXIT;
            leaveWorld(mc);
        } else if (stage == Stage.EXIT && !serverThread.isAlive() && !ClientTestRuntime.isRunning() && restored) {
            check(mc.gameSettings.getSoundLevel(SoundCategory.MUSIC) == 0.25F, "music not restored");
            check(mc.gameSettings.getSoundLevel(SoundCategory.MASTER) == 0.25F, "master volume not restored");
            String name = "normal-" + UUID.randomUUID();
            stage = Stage.NORMAL;
            mc.launchIntegratedServer(
                name,
                name,
                new WorldSettings(0L, WorldSettings.GameType.CREATIVE, false, false, WorldType.FLAT));
        } else if (stage == Stage.PAUSE && mc.thePlayer != null && mc.theWorld != null) {
            check(mc.gameSettings.pauseOnLostFocus, "lost focus setting");
            if (!(mc.currentScreen instanceof GuiIngameMenu)) mc.displayGuiScreen(new GuiIngameMenu());
            if (!mc.isGamePaused()) return;
            stage = Stage.DONE;
            leaveWorld(mc);
        } else if (stage == Stage.DONE && !serverThread.isAlive()) {
            ExamplesMod.LOG.info("LAB_LIFECYCLE_PASSED");
            mc.shutdown();
            FMLCommonHandler.instance()
                .exitJava(0, false);
        }
    }

    private static void leaveWorld(Minecraft mc) {
        mc.theWorld.sendQuittingDisconnectingPacket();
        // loadWorld can return while the old server thread is still clearing global state
        mc.loadWorld(null);
        mc.displayGuiScreen(new GuiMainMenu());
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
}
