// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.miaokatzecore.api.testlab.LabCase;
import com.miaokatze.miaokatzecore.api.testlab.LabModule;
import com.miaokatze.miaokatzecore.api.testlab.LabRegistry;
import com.miaokatze.miaokatzecore.testlab.MiaoTestCommand;
import com.miaokatze.miaokatzecore.testlab.base.DimensionSnapshot;
import com.miaokatze.miaokatzecore.testlab.base.PlayerAccessPolicy;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLServerStartingEvent;

/** Complete testlab variant only. The normal mod loads this solely after an explicit opt in. */
public final class TestLabSupport implements LabModule {

    private static final TestLabSupport MODULE = new TestLabSupport();

    public static void preInit() {
        try {
            Class
                .forName("com.miaokatze.miaokatzecore.testlab.LabDriver", false, TestLabSupport.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException("GTSR testlab requires the complete Core -testlab variant", missing);
        }
        TestLabDimension.register();
        if (TestLabDimension.enabled()) {
            TestLabRuntime.register();
            LabRegistry.register(MODULE);
            MiaoTestCommand.registerOpisHoldHook(MODULE.id(), new MiaoTestCommand.OpisHoldHook() {

                @Override
                public void acquireHold(String reason) {
                    TestLabRuntime.INSTANCE.acquireOpisHold(reason);
                }

                @Override
                public void releaseHold(String reason) {
                    TestLabRuntime.INSTANCE.releaseOpisHold(reason);
                }
            });
            if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED && CenterGraphTcpFixture.requested()
                && FMLCommonHandler.instance()
                    .getSide()
                    .isClient()) {
                CenterGraphTcpClient.register();
            }
        }
    }

    public static void serverStarting(FMLServerStartingEvent event) {
        if (!TestLabDimension.enabled()) return;
        TestLabResearchStartup.capture();
        TestLabRuntime.INSTANCE.serverStarting();
        event.registerServerCommand(new TestLabCommand());
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            CenterGraphTcpFixture.registerServer(MinecraftServer.getServer());
        }
    }

    public String id() {
        return "gtsr";
    }

    public boolean enabled() {
        return TestLabDimension.enabled();
    }

    public List<LabCase> cases() {
        List<LabCase> result = new ArrayList<>();
        for (TestLabTask task : TestLabCatalog.tasks()) result.add(TestLabMetadata.describe(task));
        for (TestLabTask task : TestLabCatalog.tasks()) if (TestLabExistingLayoutTask.supports(task)) result.add(
            new LabCase(
                "existing-layout." + task.id(),
                "Saved layout recovery: " + task.displayName(),
                "server",
                new java.util.LinkedHashSet<>(
                    java.util.Arrays.asList(
                        "group:existing-layout",
                        "recovery",
                        "world:isolated-persistent-lab",
                        "mutation:fixture-resupply")),
                false,
                false));
        for (TestLabTask task : TestLabUiProbes.tasks()) result.add(TestLabMetadata.describe(task));
        result.add(TestLabMetadata.describe(new TestLabNativeTerminalOpen()));
        for (TestLabTask task : TestLabStructureContractTask.select("all")) result.add(TestLabMetadata.describe(task));
        result.add(
            new LabCase(
                "perf.quick",
                "Bounded server performance representatives",
                "server",
                java.util.Collections.singleton("stress"),
                false,
                false));
        result.add(
            new LabCase(
                "perf.all",
                "Bounded server performance representatives and UI models",
                "server",
                java.util.Collections.singleton("stress"),
                false,
                false));
        result.add(
            new LabCase(
                "client.display-list",
                "Real GL display-list ownership and rollback",
                "client",
                java.util.Collections.singleton("client"),
                false,
                false));
        if (MTEMineralIntegrationCenter.REGISTRATION_ENABLED) {
            result.add(
                new LabCase(
                    CenterGraphTcpFixture.CASE_ID,
                    "Ore center native MUI2 graph editing on a dedicated server",
                    "client-server",
                    java.util.Collections.singleton("gui:mui2"),
                    false,
                    true));
        }
        return result;
    }

    @Override
    public void execute(ICommandSender sender, String[] args, String requestId) {
        TestLabRuntime.INSTANCE.withRequest(requestId, () -> execute(sender, args));
    }

    public void execute(ICommandSender sender, String[] args) {
        if (!sender.canCommandSenderUseCommand(2, "miaotest"))
            throw new IllegalArgumentException("OP level 2 required");
        if (args.length == 2 && "run".equals(args[0])) {
            String id = args[1];
            if (id.startsWith("existing-layout.")) {
                TestLabRuntime.INSTANCE.runExisting(id.substring("existing-layout.".length()), sender);
                return;
            }
            if (id.startsWith("ui.")) {
                TestLabRuntime.INSTANCE.runUi(id, sender);
                return;
            }
            if (id.startsWith("structure.")) {
                TestLabRuntime.INSTANCE.runStructure(id, sender);
                return;
            }
            if ("perf.quick".equals(id) || "perf.all".equals(id)) {
                TestLabRuntime.INSTANCE.runPerformance(id.substring(5), null, sender);
                return;
            }
            if ("client.display-list".equals(id)) throw new IllegalArgumentException(
                "UNSUPPORTED on server: requires isolated client GL QA, no desktop input; invoke TestLabDisplayListProbe from client QA");
            if (CenterGraphTcpFixture.CASE_ID.equals(id)) throw new IllegalArgumentException(
                MTEMineralIntegrationCenter.REGISTRATION_ENABLED
                    ? "Requires the native client and dedicated server adapter tools/ore-center/client_server.py"
                    : "Ore integration center registration is disabled");
        }
        if (args.length == 2 && "run".equals(args[0])) {
            TestLabRuntime.INSTANCE.run(args[1], sender);
            return;
        }
        if (args.length == 1 && "stop".equals(args[0])) {
            TestLabRuntime.INSTANCE.stop("Operator stop through /miaotest");
            return;
        }
        if (args.length == 1 && "reset".equals(args[0])) {
            TestLabRuntime.INSTANCE.reset(null, sender);
            return;
        }
        if (args.length == 1 && ("status".equals(args[0]) || "report".equals(args[0]))) {
            sender.addChatMessage(new net.minecraft.util.ChatComponentText(TestLabRuntime.INSTANCE.status()));
            return;
        }
        throw new IllegalArgumentException(
            "Usage: /miaotest gtsr run <all|caseId>|status|report|stop|reset; extended legacy operations use /gtsrtest");
    }

    public java.util.Map<String, Object> snapshot() {
        return TestLabRuntime.INSTANCE.snapshot();
    }

    public String status() {
        return TestLabRuntime.INSTANCE.status();
    }

    @Override
    public java.util.Map<String, Object> dimensionInfo() {
        boolean registered = TestLabDimension.enabled();
        int dimId = TestLabDimension.id();
        return DimensionSnapshot.builder()
            .dimensionId(dimId)
            .providerId(TestLabDimension.providerId())
            .saveFolder(registered ? "DIM" + dimId : null)
            .registered(registered)
            .loaded(registered && DimensionManager.getWorld(dimId) != null)
            .accessPolicy(PlayerAccessPolicy.DENY_ALL_REAL)
            .spawnPos(0, 65, 0)
            .activeTickets(TestLabRuntime.INSTANCE.activeTickets())
            .cleanupPending(TestLabRuntime.INSTANCE.cleanupPending())
            .build()
            .toMap();
    }

    public boolean ownsWorld(World world) {
        return TestLabDimension.ownsWorld(world);
    }
}
