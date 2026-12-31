package com.gtnewhorizons.horizonqa;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;

import com.gtnewhorizons.horizonqa.HorizonQAProperties.ParsedProperties;
import com.gtnewhorizons.horizonqa.HorizonQAProperties.PropertyIssue;
import com.gtnewhorizons.horizonqa.api.ManualSession;
import com.gtnewhorizons.horizonqa.command.HorizonQACommand;
import com.gtnewhorizons.horizonqa.internal.GameTestCatalog;
import com.gtnewhorizons.horizonqa.internal.GameTestRegistry;
import com.gtnewhorizons.horizonqa.internal.GameTestRunner;
import com.gtnewhorizons.horizonqa.internal.GameTestSelection;
import com.gtnewhorizons.horizonqa.internal.GameTestSelection.SelectionIssue;
import com.gtnewhorizons.horizonqa.internal.InteractiveTestSession;
import com.gtnewhorizons.horizonqa.internal.MultiplayerFiles;
import com.gtnewhorizons.horizonqa.internal.MultiplayerRun;
import com.gtnewhorizons.horizonqa.internal.ReportedRun;
import com.gtnewhorizons.horizonqa.internal.ScratchWorldMobs;
import com.gtnewhorizons.horizonqa.item.ItemHorizonWand;
import com.gtnewhorizons.horizonqa.network.HorizonQANetwork;
import com.gtnewhorizons.horizonqa.report.IssueResult;
import com.gtnewhorizons.horizonqa.report.RunResult;
import com.gtnewhorizons.horizonqa.report.SelectionPreviewReporter;
import com.gtnewhorizons.horizonqa.visual.SelectionBoxRenderer;
import com.gtnewhorizons.horizonqa.world.GameTestWorldType;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.discovery.ASMDataTable;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppingEvent;
import cpw.mods.fml.common.registry.GameRegistry;

public class CommonProxy {

    private final ParsedProperties options;
    final SelectionPreviewReporter preview;
    private ASMDataTable asmData;

    public CommonProxy() {
        this(HorizonQAProperties.parsed());
    }

    CommonProxy(ParsedProperties options) {
        this.options = options;
        File workingDirectory = new File(System.getProperty("user.dir", "."));
        preview = options.preview()
            ? new SelectionPreviewReporter(
                options.selectionMode(),
                options.clientTests(),
                options.previewReportFile(),
                HorizonQAProperties.junitReportFile(options, workingDirectory),
                HorizonQAProperties.statusReportFile(options, workingDirectory))
            : null;
    }

    public void preInit(FMLPreInitializationEvent event) {
        Config.synchronizeConfiguration(event.getSuggestedConfigurationFile());

        HorizonQAMod.LOG.info(Config.greeting);
        HorizonQAMod.LOG.info("I am " + HorizonQAMod.NAME + " at version " + Tags.VERSION);
        HorizonQAMod.LOG.info("Mode (-D{}): {}", HorizonQAProperties.MODE_PROPERTY, HorizonQAProperties.modeName());
        HorizonQAMod.LOG.info(
            "Resolved Horizon-QA behavior: world={}, autoRun={}, stopServer={}, turbo={}, gridOrigin={}, "
                + "interactiveFeatures={}",
            HorizonQAProperties.worldPolicyName(),
            HorizonQAProperties.autoRunTests(),
            HorizonQAProperties.stopServerAfterRun(),
            HorizonQAProperties.turboMultiplier(),
            HorizonQAProperties.gridOriginName(),
            HorizonQAProperties.interactiveFeaturesEnabled());
        if (HorizonQAProperties.hasModeError()) {
            HorizonQAMod.LOG.error(HorizonQAProperties.modeError());
        } else if (!options.autoRunTests()) {
            if (preview != null && !options.clientTests()) {
                HorizonQAMod.LOG.warn(
                    "Selection preview requires automatic startup. Use -Dhorizonqa.mode=ci or -Dhorizonqa.autoRun=true in interactive mode.");
            }
            logNonFatalPropertyIssues();
        }
        if (HorizonQAProperties.allowLegacyNumericItemIds()) {
            if (HorizonQAProperties.isInteractive()) {
                HorizonQAMod.LOG.warn(
                    "-D{}=true trusts this environment's numeric item registry only for interactive /horizonqa load "
                        + "migration. Test execution remains strict; remove the flag after re-exporting as format 2.",
                    HorizonQAProperties.ALLOW_LEGACY_NUMERIC_ITEM_IDS_PROPERTY);
            } else {
                HorizonQAMod.LOG.warn(
                    "-D{}=true is ignored outside interactive mode; legacy numeric ItemStack IDs remain rejected.",
                    HorizonQAProperties.ALLOW_LEGACY_NUMERIC_ITEM_IDS_PROPERTY);
            }
        }
        if (HorizonQAProperties.usesVoidWorld()) {
            HorizonQAMod.LOG.info(
                "Void world policy registered as '{}' (Forge id {}).",
                GameTestWorldType.INSTANCE.getWorldTypeName(),
                GameTestWorldType.INSTANCE.getWorldTypeID());
        }

        ForgeChunkManager.setForcedChunkLoadingCallback(HorizonQAMod.instance, HorizonQAMod.CHUNK_LOADER);
        asmData = event.getAsmData();

        ItemHorizonWand.INSTANCE = new ItemHorizonWand();
        GameRegistry.registerItem(ItemHorizonWand.INSTANCE, "wand");

        if (HorizonQAProperties.isActive()) {
            MinecraftForge.EVENT_BUS.register(new SelectionBoxRenderer());
        }
    }

    public void init(FMLInitializationEvent event) {
        HorizonQANetwork.init();
    }

    public void postInit(FMLPostInitializationEvent event) {}

    public void serverStarting(FMLServerStartingEvent event) {
        if (MultiplayerFiles.server()) {
            FMLCommonHandler.instance()
                .bus()
                .register(new MultiplayerRun(() -> startTests(null)));
            return;
        }
        String laboratory = HorizonQAProperties.manualSessionId();
        if (!laboratory.isEmpty() && FMLCommonHandler.instance()
            .getSide()
            .isClient()) {
            if (ScratchWorldMobs.INSTANCE.isRegistered()) {
                event.registerServerCommand(new HorizonQACommand(GameTestCatalog.empty()));
            }
            return;
        }
        if (options.clientTests() || !laboratory.isEmpty()) {
            if (FMLCommonHandler.instance()
                .getSide()
                .isServer()) {
                String property = laboratory.isEmpty() ? "horizonqa.client" : "horizonqa.manualSession";
                startupFailure(
                    Collections.singletonList(
                        new IssueResult(
                            "client:dedicatedServer",
                            "CLIENT_UNAVAILABLE",
                            property,
                            "startup",
                            property + " requires an integrated client",
                            property + "=" + (laboratory.isEmpty() ? "true" : laboratory),
                            true)));
            }
            return;
        }
        startTests(event);
    }

    private void startupFailure(List<IssueResult> issues) {
        if (preview == null) {
            ReportedRun.configurationFailure(() -> issues)
                .start();
            return;
        }
        publishPreview(issues);
    }

    private void publishPreview(List<IssueResult> issues) {
        RunResult result = preview.write(RunResult.preRun("preview", issues, ""));
        if (options.stopServerAfterRun() || options.modeIssue() != null) finishRun(result);
    }

    protected void startTests(FMLServerStartingEvent event) {
        String laboratory = HorizonQAProperties.manualSessionId();
        if (!laboratory.isEmpty()) {
            Method setup = GameTestRegistry.findManualSetup(asmData, laboratory);
            EntityPlayerMP player = (EntityPlayerMP) MinecraftServer.getServer()
                .getConfigurationManager().playerEntityList.get(0);
            ManualSession.open((WorldServer) player.worldObj, player, session -> {
                try {
                    setup.invoke(null, session);
                } catch (InvocationTargetException failure) {
                    Throwable cause = failure.getCause();
                    if (cause instanceof RuntimeException) throw (RuntimeException) cause;
                    if (cause instanceof Error) throw (Error) cause;
                    throw new IllegalStateException("Manual laboratory setup failed", cause);
                } catch (IllegalAccessException failure) {
                    throw new IllegalStateException("Manual laboratory setup is inaccessible", failure);
                }
            });
            HorizonQAMod.LOG.info("MANUAL_SESSION_READY {}", laboratory);
            return;
        }
        ReportedRun.clearLastResult();
        if (options.modeIssue() != null) {
            startupFailure(ciConfigurationIssues());
            return;
        }
        if (options.mode() == HorizonQAProperties.Mode.OFF) return;

        InteractiveTestSession.reset();

        HorizonQAMod.LOG.info("Discovering tests...");
        GameTestCatalog catalog = GameTestRegistry.discoverTests(asmData);
        if (event != null) event.registerServerCommand(new HorizonQACommand(catalog));

        if (options.autoRunTests()) startAutomaticTests(catalog);
    }

    void startAutomaticTests(GameTestCatalog catalog) {
        List<IssueResult> issues = ciConfigurationIssues();
        GameTestSelection selection = issues.isEmpty()
            ? catalog.select(options.selectsAllTests(), options.testSelectors())
            : GameTestSelection.empty();
        List<SelectionIssue> infrastructureIssues = new ArrayList<>(selection.infrastructureIssues());
        if (selection.selectedTests()
            .isEmpty() && infrastructureIssues.isEmpty()
            && issues.isEmpty()
            && (options.clientTests() || !options.allowNoTests())) {
            infrastructureIssues.add(GameTestSelection.noSelectedTests(options.selectsAllTests(), options.rawTests()));
        }
        if (preview == null) logSelectionIssues(infrastructureIssues);
        for (SelectionIssue issue : infrastructureIssues) issues.add(IssueResult.selection(issue));

        if (preview != null) {
            preview.describe(catalog, selection);
            publishPreview(issues);
            return;
        }

        if (HorizonQAProperties.LAUNCH_ID != null && options.reportDir() != null && issues.isEmpty()) {
            File workingDirectory = new File(System.getProperty("user.dir", "."));
            SelectionPreviewReporter.saveCatalog(
                catalog,
                options.clientTests(),
                new File(options.reportDir()),
                HorizonQAProperties.junitReportFile(options, workingDirectory),
                HorizonQAProperties.statusReportFile(options, workingDirectory));
        }

        if (selection.selectedTests()
            .isEmpty()) {
            if (issues.isEmpty()) {
                HorizonQAMod.LOG.warn("No tests found. Nothing to run.");
            } else {
                HorizonQAMod.LOG.error("No selected valid tests. Nothing to run.");
            }
        }
        ReportedRun.StartStatus status = new ReportedRun(catalog, selection.selectedTests(), issues).start();
        if (status == ReportedRun.StartStatus.ALREADY_ACTIVE) {
            HorizonQAMod.LOG.error("Could not start automatic reported run because execution is already active.");
        } else if (status == ReportedRun.StartStatus.STARTED) {
            HorizonQAMod.LOG.info(
                "Starting {} selected test(s) in auto-run mode.",
                selection.selectedTests()
                    .size());
        }
    }

    public void serverStopping(FMLServerStoppingEvent event) {
        boolean reportedRunReleasedChunks = ReportedRun.shutdown();
        if (reportedRunReleasedChunks && HorizonQAProperties.clientTestsEnabled()) {
            finishRun(ReportedRun.lastResult());
        }
        InteractiveTestSession.reset();
        GameTestRunner.shutdown();
        if (!reportedRunReleasedChunks) HorizonQAMod.CHUNK_LOADER.releaseAll();
        ReportedRun.clearLastResult();
    }

    private List<IssueResult> ciConfigurationIssues() {
        List<PropertyIssue> issues = options.automaticIssues();
        if (preview == null) logInfrastructureIssues(issues);
        return toPropertyIssueResults(issues);
    }

    /** Completes a reported run using the shutdown policy for this physical side */
    public void finishRun(RunResult result) {
        if (MultiplayerFiles.server()) MultiplayerFiles.requestStop();
        FMLCommonHandler.instance()
            .exitJava(result.exitCode(), false);
    }

    private static void logInfrastructureIssues(List<PropertyIssue> issues) {
        for (PropertyIssue issue : issues) {
            HorizonQAMod.LOG.error(
                "Infrastructure issue [{}] {} in {}: {}",
                issue.id(),
                issue.kind(),
                issue.property(),
                issue.message());
        }
    }

    private static void logSelectionIssues(List<SelectionIssue> issues) {
        for (SelectionIssue issue : issues) {
            HorizonQAMod.LOG.error(
                "Infrastructure issue [{}] {} in {}: {}",
                issue.id(),
                issue.kind(),
                HorizonQAProperties.TESTS_PROPERTY,
                issue.message());
        }
    }

    private static List<IssueResult> toPropertyIssueResults(List<PropertyIssue> issues) {
        List<IssueResult> results = new ArrayList<>();
        for (PropertyIssue issue : issues) {
            results.add(IssueResult.property(issue));
        }
        return results;
    }

    private static void logNonFatalPropertyIssues() {
        for (PropertyIssue issue : HorizonQAProperties.propertyIssues()) {
            HorizonQAMod.LOG.warn(
                "Deferring non-autorun property issue [{}] {} in {}: {}",
                issue.id(),
                issue.kind(),
                issue.property(),
                issue.message());
        }
    }
}
