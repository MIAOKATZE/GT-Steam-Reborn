// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.command.ICommandSender;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.ForgeChunkManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.world.WorldEvent;

import com.miaokatze.gtsr.Tags;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.testlab.ArtifactIdentity;
import com.miaokatze.miaokatzecore.api.testlab.LabCase;
import com.miaokatze.miaokatzecore.api.testlab.LabEvents;
import com.miaokatze.miaokatzecore.api.testlab.LabResult;
import com.miaokatze.miaokatzecore.testkit.Deadline;
import com.miaokatze.miaokatzecore.testlab.runtime.ChunkTicketGuard;
import com.miaokatze.miaokatzecore.testlab.runtime.ReportRetryWriter;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** One task at a time, advanced only by real dedicated-server ticks. No sleeping command thread. */
public final class TestLabRuntime {

    public static final TestLabRuntime INSTANCE = new TestLabRuntime();
    public static final String PREFIX = "[GTSR-TESTLAB] ";
    private final Deque<TestLabTask> pending = new ArrayDeque<>();
    private final List<ChunkCoordIntPair> activeTaskChunks = new ArrayList<>();
    private final List<ChunkCoordIntPair> manualSupplyChunks = new ArrayList<>();
    /** Composable Core guards: one for task/anchor/OPIS holds, one for manual supply chunks. */
    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> taskGuard;
    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> manualSupplyGuard;
    private ReportRetryWriter reportWriter = new ReportRetryWriter();
    private TestLabTask active;
    private String lastTaskPhase;
    private TestLabReport report;
    private TestLabState state;
    private WorldServer world;
    private ICommandSender listener;
    private boolean initialized;
    private boolean readinessAnnounced;
    private boolean resetting;
    private String afterReset;
    private String afterResetRequestId;
    private String commandRequestId;
    private int ticks;
    private int loadIndex;
    private int targetChunks;
    private int watchdog;
    private int originX;
    private int originZ;
    private TestLabState.PendingWrite pendingWrite;
    private boolean persistenceError;
    private boolean activePrepared;
    private String terminalAnnouncement;
    private String deferredStopReason;
    private boolean stopping;
    private int performanceTicks;
    private int performanceTickLimit;
    private boolean handlingTick;
    private String performanceTerminal;

    private TestLabRuntime() {}

    private static Object modInstance() {
        return Loader.instance()
            .getIndexedModList()
            .get(GTSteamReborn.MODID)
            .getMod();
    }

    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> taskGuard() {
        if (taskGuard == null) taskGuard = ChunkTicketGuard.forForge(modInstance(), "gtsr-testlab-task");
        return taskGuard;
    }

    private ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> manualSupplyGuard() {
        if (manualSupplyGuard == null)
            manualSupplyGuard = ChunkTicketGuard.forForge(modInstance(), "gtsr-testlab-supply");
        return manualSupplyGuard;
    }

    public static void register() {
        FMLCommonHandler.instance()
            .bus()
            .register(INSTANCE);
        MinecraftForge.EVENT_BUS.register(INSTANCE);
    }

    public void serverStarting() {
        TestLabPerformance.current = null;
        handlingTick = false;
        performanceTerminal = null;
        TestLabFixtures.cancelReset();
        releaseTickets();
        releaseAnchor();
        clearManualSupply();
        if (taskGuard != null) taskGuard.releaseAll();
        taskGuard = null;
        manualSupplyGuard = null;
        reportWriter = new ReportRetryWriter();
        pending.clear();
        active = null;
        report = null;
        state = null;
        world = null;
        listener = null;
        resetting = false;
        clearAfterReset();
        initialized = false;
        readinessAnnounced = false;
        commandRequestId = null;
        pendingWrite = null;
        persistenceError = false;
        activePrepared = false;
        terminalAnnouncement = null;
        deferredStopReason = null;
        stopping = false;
    }

    private void initialize() {
        if (initialized) return;
        WorldServer overworld = DimensionManager.getWorld(0);
        if (overworld == null) throw new IllegalStateException("主世界尚未加载");
        state = new TestLabState(overworld);
        try {
            report = state.readLatest();
            if (report != null && "RUNNING".equals(report.state)) {
                for (String id : report.plannedTasks) {
                    boolean recorded = false;
                    for (TestLabReport.Entry entry : report.results) if (id.equals(entry.id)) recorded = true;
                    if (!recorded) append(
                        id,
                        id,
                        new TestLabReport.Result(TestLabReport.Status.BLOCKED, "服务器在运行期间中断；未恢复任务，必须显式重新运行"),
                        0);
                }
                report.state = "INTERRUPTED";
                report.finishedAt = System.currentTimeMillis();
                report.activeTask = null;
                persist();
            }
            initialized = true;
        } catch (Exception e) {
            GTSteamReborn.LOG.error(PREFIX + "无法读取旧报告", e);
            throw new IllegalStateException("旧报告读取失败，请检查日志", e);
        }
    }

    /** Server-thread command scope; asynchronous reset owns a separate, one-run copy. */
    void withRequest(String requestId, Runnable operation) {
        String previous = commandRequestId;
        commandRequestId = requestId;
        try {
            operation.run();
        } finally {
            commandRequestId = previous;
        }
    }

    private TestLabReport newReport() {
        TestLabReport created = new TestLabReport();
        created.requestId = commandRequestId;
        return created;
    }

    private void clearAfterReset() {
        afterReset = null;
        afterResetRequestId = null;
    }

    public void run(String requested, ICommandSender sender) {
        initialize();
        if (busy()) throw new IllegalStateException("已有任务/重生成在运行；使用 status 或 stop");
        if (requested.startsWith(TestLabRecoveryRestart.PREFIX)) {
            begin(
                java.util.Collections.singletonList(TestLabRecoveryRestart.select(requested)),
                requested,
                "RECOVERY_RESTART",
                sender);
            return;
        }
        // Physical scenarios are repeatable only after their persisted hosts/regions and blocks are retired.
        reset(requested, sender);
    }

    private void startRun(String requested, ICommandSender sender) {
        List<TestLabTask> selected = new ArrayList<>();
        for (TestLabTask task : TestLabCatalog.tasks())
            if ("all".equals(requested) && TestLabMetadata.defaultIncluded(task) || task.id()
                .equals(requested)) selected.add(task);
        if (selected.isEmpty()) throw new IllegalArgumentException("未知测试项：" + requested + "；使用 list");
        begin(selected, requested, "MACHINE", sender);
    }

    public void runUi(String requested, ICommandSender sender) {
        if (TestLabNativeTerminalOpen.ID.equals(requested)) {
            begin(java.util.Collections.singletonList(new TestLabNativeTerminalOpen()), requested, "UI", sender);
            return;
        }
        List<TestLabTask> selected = new ArrayList<>();
        for (TestLabTask task : TestLabUiProbes.tasks()) if ("all".equals(requested) || task.id()
            .equals(requested)
            || task.id()
                .equals("ui." + requested))
            selected.add(task);
        if (selected.isEmpty()) throw new IllegalArgumentException("未知 UI 探针：" + requested + "；使用 ui list");
        begin(selected, "ui:" + requested, "UI", sender);
    }

    /** Existing-layout verification deliberately bypasses run/reset and never reconstructs its station. */
    public void runExisting(String requested, ICommandSender sender) {
        List<TestLabTask> selected = new ArrayList<>();
        for (TestLabTask task : TestLabCatalog.tasks()) {
            if (("all".equals(requested) || task.id()
                .equals(requested)) && TestLabExistingLayoutTask.supports(task))
                selected.add(new TestLabExistingLayoutTask(task));
        }
        if (selected.isEmpty())
            throw new IllegalArgumentException("Unknown non-loom existing-layout task: " + requested);
        begin(selected, "existing-layout:" + requested, "EXISTING_LAYOUT", sender);
    }

    public void runStructure(String requested, ICommandSender sender) {
        begin(TestLabStructureContractTask.select(requested), "structure:" + requested, "STRUCTURE_CONTRACT", sender);
    }

    public void runPerformance(String mode, String id, ICommandSender sender) {
        // Recover any interrupted previous report before assigning this run's instrumentation.
        initialize();
        if (busy()) throw new IllegalStateException("已有任务/重生成在运行；性能场景共用同一队列");
        if ((manualSupplyGuard != null && manualSupplyGuard.forcedChunkCount() > 0)
            || world != null && TestLabSupply.feedCount(world) != 0)
            throw new IllegalStateException("存在手动/既有供液；先保存证据并 supply clear，再执行性能场景");
        List<TestLabTask> selected = TestLabPerformanceTasks.select(mode, id);
        TestLabPerformance.current = new TestLabPerformance();
        performanceTicks = 0;
        performanceTickLimit = "all".equals(mode) ? 7200 : 3600;
        TestLabPerformance.current.plan(mode, performanceTickLimit, selected);
        try {
            begin(selected, "perf:" + mode + (id == null ? "" : ":" + id), "PERFORMANCE", sender);
        } catch (RuntimeException | LinkageError failure) {
            TestLabPerformance.current = null;
            throw failure;
        }
    }

    private void begin(List<TestLabTask> selected, String requested, String category, ICommandSender sender) {
        initialize();
        if (busy()) throw new IllegalStateException("已有任务/重生成在运行；使用 status 或 stop");
        long dimensionTiming = TestLabPerformance.begin();
        try {
            world = TestLabDimension.world();
        } finally {
            TestLabPerformance.end("dimension.createOrReuse", dimensionTiming);
        }
        persistenceError = false;
        report = newReport();
        report.artifactIdentity = ArtifactIdentity.capture(GTSteamReborn.class)
            .asMap();
        report.coreArtifactIdentity = ArtifactIdentity.capture(LabEvents.class)
            .asMap();
        report.gtsrVersion = Tags.VERSION;
        report.gtVersion = Loader.instance()
            .getIndexedModList()
            .containsKey("gregtech")
                ? Loader.instance()
                    .getIndexedModList()
                    .get("gregtech")
                    .getVersion()
                : "unavailable";
        report.fmlVersion = Loader.instance()
            .getFMLVersionString();
        report.category = category;
        report.executionScope = "EXISTING_LAYOUT".equals(category)
            ? "EXISTING_SAVED_STATIONS_NO_REBUILD; PRE_MUTATION_STOCK_SNAPSHOT_THEN_ISOLATED_FIXTURE_RESUPPLY_AND_NATURAL_TICKS"
            : "STRUCTURE_CONTRACT".equals(category) ? "ISOLATED_STRUCTURE_CONTRACT_FIXTURES"
                : "PERFORMANCE".equals(category)
                    ? "BOUNDED_MODULE_REPRESENTATIVES_AND_SERVER_UI; NOT_EXHAUSTIVE_MACHINE_COVERAGE; BACKGROUND_NOT_STRICT_ATTRIBUTION"
                    : "UI".equals(category) ? "SERVER_UI_MODEL_AND_SYNC_PROBES; CLIENT_GL_AND_FONT_RENDER_NOT_EXECUTED"
                        : "REAL_SERVER_WORLD_TICKS";
        if (TestLabNativeTerminalOpen.ID.equals(requested)) {
            report.executionScope = "DEDICATED_SERVER_MUI2_CONTAINER_AND_SYNC; IN_PROCESS_TEST_PLAYER";
            report.cleanupScope = "OWNED_GT_FIXTURES_REMOVED; TEST_PLAYER_AND_SYNC_RESOURCES_RELEASED; JOURNAL_RETAINED";
        }
        report.runId = System.currentTimeMillis() + "-"
            + UUID.randomUUID()
                .toString()
                .substring(0, 8);
        report.state = "RUNNING";
        report.requested = requested;
        report.dimension = TestLabDimension.id();
        report.startedAt = System.currentTimeMillis();
        if (TestLabPerformance.current != null)
            report.performanceReceiptPath = state.performanceReceiptPath(report.runId);
        for (TestLabTask task : selected) {
            report.plannedTasks.add(task.id());
            LabCase descriptor = TestLabMetadata.describe(task);
            Map<String, Object> selection = new java.util.LinkedHashMap<>();
            selection.put("id", descriptor.id());
            selection.put("lane", descriptor.lane());
            java.util.Set<String> selectedTags = new java.util.LinkedHashSet<>(descriptor.tags());
            if ("PERFORMANCE".equals(category)) selectedTags.add("stress");
            selection.put("tags", selectedTags);
            selection.put("defaultSuite", descriptor.defaultSuite());
            selection.put("requiresRealActor", descriptor.requiresRealActor());
            report.selectedCases.add(selection);
        }
        LabEvents.clear("gtsr");
        event(null, "run.started", "START", null, null);
        listener = sender;
        ticks = 0;
        try {
            ensureAnchor();
            persist();
        } catch (RuntimeException failure) {
            event(null, "run.finished", failure.toString(), LabResult.BLOCKED, null);
            report.state = "ERROR";
            report.finishedAt = System.currentTimeMillis();
            releaseAnchor();
            persist();
            throw failure;
        }
        if (persistenceError) throw new IllegalStateException("报告基础设施失败；检查日志");
        pending.addAll(selected);
        announce("runId=" + report.runId + " state=RUNNING tasks=" + selected.size() + " report=" + report.reportPath);
    }

    private boolean isReportRetrying() {
        return pendingWrite != null || reportWriter.pendingJobCount() > 0;
    }

    public int activeTickets() {
        return (taskGuard == null ? 0 : taskGuard.activeTicketCount())
            + (manualSupplyGuard == null ? 0 : manualSupplyGuard.activeTicketCount());
    }

    public boolean cleanupPending() {
        return active != null || resetting
            || (taskGuard != null && taskGuard.hasBusinessCleanupPending());
    }

    public void acquireOpisHold(String reason) {
        if (!TestLabDimension.enabled()) return;
        WorldServer target = world != null ? world : DimensionManager.getWorld(TestLabDimension.id());
        if (target == null) return;
        taskGuard().acquireHold(target, 0, 0, reason);
    }

    public void releaseOpisHold(String reason) {
        if (taskGuard != null) taskGuard.releaseHold(reason);
    }

    public Map<String, Object> snapshot() {
        boolean retrying = isReportRetrying();
        Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("state", retrying ? "REPORT_RETRY" : resetting ? "RESETTING" : report == null ? "IDLE" : report.state);
        result.put("runId", resetting || report == null ? null : report.runId);
        result.put("requestId", resetting ? afterResetRequestId : report == null ? null : report.requestId);
        result.put("reportPath", resetting || report == null ? null : report.reportPath);
        result.put(
            "reportWritten",
            !resetting && report != null
                && report.reportPath != null
                && !retrying
                && !persistenceError
                && new java.io.File(report.reportPath).isFile());
        result.put("cleanupPending", cleanupPending());
        result.put("actor", "FORGE_FAKE_PLAYER; NO_CONNECTED_PLAYER_REQUIRED");
        result.put("transport", "SERVER_CONSOLE; NO_OS_INPUT");
        result.put("manualSupplyTicketsRetained", manualSupplyGuard == null ? 0 : manualSupplyGuard.forcedChunkCount());
        result.put("outcome", busy() ? "IN_PROGRESS" : "NOT_RUN");
        if (!busy() && report != null) result.put("outcome", report.calculateOutcome());
        return result;
    }

    public boolean busy() {
        return isReportRetrying() || resetting || active != null || !pending.isEmpty();
    }

    public static int slot(String id) {
        List<TestLabTask> tasks = TestLabCatalog.tasks();
        for (int i = 0; i < tasks.size(); i++) if (tasks.get(i)
            .id()
            .equals(id)) return i;
        throw new IllegalArgumentException("未知测试项：" + id);
    }

    public static int originX(String id) {
        if (TestLabCenterPresetLoad.ID.equals(id) || TestLabCenterSaturation.ID.equals(id)
            || TestLabCenterSaturation.PREPARE_ID.equals(id) || TestLabCenterSaturation.COLD_ID.equals(id)) return 2048;
        if (TestLabCenterLongOutput.ID.equals(id)) return 2560;
        if (id.startsWith(TestLabRecoveryRestart.PREFIX) && id.endsWith(".center_long")) return 3072;
        return 128 + slot(id) % 4 * 256;
    }

    public static int originZ(String id) {
        if (TestLabCenterSaturation.COLD_ID.equals(id)) id = TestLabCenterSaturation.ID;
        return slot(id) / 4 * 256;
    }

    public void retainSupply(WorldServer target, int x, int z) {
        world = target;
        int cx = x >> 4;
        int cz = z >> 4;
        ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> guard = manualSupplyGuard();
        if (guard.isChunkForced(cx, cz)) return;
        if (guard.forcedChunkCount() >= 64) throw new IllegalStateException("手动供给最多强载64区块；先 supply clear");
        guard.forceChunk(target, cx, cz);
        manualSupplyChunks.add(new ChunkCoordIntPair(cx, cz));
    }

    public void clearManualSupply() {
        if (world != null) TestLabSupply.clear(world);
        if (manualSupplyGuard != null) manualSupplyGuard.releaseAll();
        manualSupplyChunks.clear();
    }

    public void pruneManualSupply() {
        if (world == null || manualSupplyGuard == null) return;
        Iterator<ChunkCoordIntPair> iterator = manualSupplyChunks.iterator();
        while (iterator.hasNext()) {
            ChunkCoordIntPair chunk = iterator.next();
            if (!TestLabSupply.hasFeedAtChunk(world, chunk.chunkXPos, chunk.chunkZPos)) {
                manualSupplyGuard.suspendChunk(chunk.chunkXPos, chunk.chunkZPos);
                iterator.remove();
            }
        }
    }

    public String status() {
        initialize();
        if (isReportRetrying()) return "state=REPORT_RETRY pendingJobs=" + reportWriter.pendingJobCount()
            + " runId="
            + (report == null ? null : report.runId)
            + " report="
            + (report == null ? null : report.reportPath);
        if (resetting) return "state=RESETTING";
        if (report == null) return "state=IDLE";
        return "runId=" + report.runId
            + " state="
            + report.state
            + " completed="
            + report.results.size()
            + "/"
            + report.plannedTasks.size()
            + " active="
            + report.activeTask
            + " ticks="
            + ticks
            + " loadedChunks="
            + loadIndex
            + "/"
            + targetChunks
            + " report="
            + report.reportPath;
    }

    public void reset(String rerun, ICommandSender sender) {
        initialize();
        if (isReportRetrying()) throw new IllegalStateException("报告正在跨 tick 重试写入；使用 status 查询");
        if (rerun != null && !"all".equals(rerun)) {
            boolean found = false;
            for (TestLabTask task : TestLabCatalog.tasks()) if (task.id()
                .equals(rerun)) found = true;
            if (!found) throw new IllegalArgumentException("未知测试项：" + rerun);
        }
        stop("显式重生成场地");
        if (isReportRetrying()) throw new IllegalStateException("停止报告等待落盘；稍后重新执行重生成");
        persistenceError = false;
        clearManualSupply();
        world = TestLabDimension.world();
        ensureAnchor();
        try {
            if (rerun == null || "all".equals(rerun)) TestLabFixtures.reset(world);
            else if (TestLabCenterLongOutput.ID.equals(rerun)) TestLabFixtures
                .reset(world, originX(rerun), originZ(rerun), TestLabCenterLongOutput.FIXTURE_CHUNK_WIDTH * 16, true);
            else TestLabFixtures.reset(world, originX(rerun), originZ(rerun));
        } catch (RuntimeException failure) {
            releaseAnchor();
            throw failure;
        }
        resetting = true;
        watchdog = 0;
        afterReset = rerun;
        afterResetRequestId = rerun == null ? null : commandRequestId;
        listener = sender;
        announce("state=RESETTING rerun=" + rerun);
    }

    public void stop(String reason) {
        event(active == null ? null : active.id(), "run.cancelled", reason, LabResult.CANCELLED, null);
        if (isReportRetrying()) {
            deferredStopReason = reason;
            return;
        }
        stopping = true;
        try {
            if (active != null) complete(new TestLabReport.Result(TestLabReport.Status.BLOCKED, reason));
        } finally {
            stopping = false;
            TestLabFixtures.cancelReset();
            while (!pending.isEmpty()) {
                TestLabTask task = pending.removeFirst();
                event(task.id(), "task.finished", reason, LabResult.SKIP, "NOT_STARTED");
                append(task.id(), task.displayName(), new TestLabReport.Result(TestLabReport.Status.SKIP, reason), 0);
            }
            resetting = false;
            clearAfterReset();
            releaseTickets();
            try {
                if (report != null && "RUNNING".equals(report.state)) finish("STOPPED");
            } finally {
                if (!isReportRetrying()) releaseAnchor();
            }
        }
    }

    @SubscribeEvent
    public void worldTick(TickEvent.WorldTickEvent event) {
        TestLabPerformance performance = TestLabPerformance.current;
        if (performance == null || event.side != cpw.mods.fml.relauncher.Side.SERVER || event.world != world) return;
        if (event.phase == TickEvent.Phase.START) performance.worldStart(performancePhase());
        else {
            boolean sample = performance.sampleWorldCounts();
            performance
                .worldEnd(sample ? world.loadedTileEntityList.size() : -1, sample ? world.loadedEntityList.size() : -1);
        }
    }

    private String performancePhase() {
        return active == null ? "queue"
            : active.id() + "." + (loadIndex < targetChunks ? "chunk.loading" : active.performancePhase());
    }

    @SubscribeEvent
    public void tick(TickEvent.ServerTickEvent event) {
        TestLabPerformance performance = TestLabPerformance.current;
        if (event.phase == TickEvent.Phase.START) {
            if (performance != null) performance.serverStart();
            return;
        }
        long timing = TestLabPerformance.begin();
        String eventPhase = performance == null ? null : performancePhase();
        handlingTick = true;
        try {
            if (performance != null && ++performanceTicks > performanceTickLimit && !isReportRetrying()) {
                stop("性能场景达到总真实tick预算；未执行项SKIP，未完成项BLOCKED");
                return;
            }
            tickEnd();
        } finally {
            TestLabPerformance.end("runtime.endTick", timing);
            if (TestLabPerformance.current == performance && performance != null) performance.serverEnd(eventPhase);
            handlingTick = false;
            if (performanceTerminal != null) announcePerformanceTerminal();
        }
    }

    private void tickEnd() {
        if (DimensionManager.getWorld(0) == null) return;
        if (!initialized) {
            try {
                initialize();
            } catch (RuntimeException e) {
                return;
            }
        }
        if (isReportRetrying()) {
            retryPersistence();
            return;
        }
        if (deferredStopReason != null) {
            String reason = deferredStopReason;
            deferredStopReason = null;
            stop(reason);
            return;
        }
        if (!readinessAnnounced) {
            readinessAnnounced = true;
            GTSteamReborn.LOG.info(
                PREFIX + "state="
                    + (TestLabDimension.enabled() ? "READY" : "UNAVAILABLE")
                    + " dimension="
                    + TestLabDimension.id()
                    + " version="
                    + Tags.VERSION);
        }
        if (world == null) return;
        try {
            long supplyTiming = TestLabPerformance.begin();
            try {
                if (TestLabPerformance.current != null)
                    TestLabPerformance.current.supply(TestLabSupply.feedCount(world));
                TestLabSupply.tick(world);
            } finally {
                TestLabPerformance.end("supply.refill", supplyTiming);
            }
            pruneManualSupply();
            if (resetting) {
                if (++watchdog > 20000) throw new IllegalStateException("清场超时");
                if (TestLabFixtures.tickReset(world)) {
                    resetting = false;
                    String rerun = afterReset;
                    String requestId = afterResetRequestId;
                    clearAfterReset();
                    announce("state=RESET_COMPLETE");
                    if (rerun != null) withRequest(requestId, () -> startRun(rerun, listener));
                    else releaseAnchor();
                }
                return;
            }
            if (active == null && !pending.isEmpty()) {
                active = pending.removeFirst();
                lastTaskPhase = null;
                event(active.id(), "phase", "QUEUED", null, null);
                activePrepared = false;
                ticks = 0;
                loadIndex = 0;
                int width = active.fixtureChunkWidth();
                targetChunks = active.requiresFixtureChunks() ? width * width : 0;
                originX = active.requiresFixtureChunks() ? originX(active.id()) : 0;
                originZ = active.requiresFixtureChunks() ? originZ(active.id()) : 0;
                report.activeTask = active.id();
                report.activeTicks = 0;
                report.activeDebug = null;
                if (!persist()) return;
            }
            if (active != null && !activePrepared) {
                activePrepared = true;
                if (targetChunks == 0) {
                    startActive(0, 0);
                    announce("task=" + active.id() + " phase=RUNNING category=" + report.category + " fixtureChunks=0");
                    return;
                }
                announce("task=" + active.id() + " phase=LOADING origin=" + originX + ",65," + originZ);
            }
            if (active == null) return;
            if (loadIndex < targetChunks) {
                // Bound both work and wall time, without a fixed 169-tick tax on every small fixture.
                Deadline deadline = Deadline.afterNanos(5_000_000L);
                for (int burst = 0; loadIndex < targetChunks && burst < 16
                    && (burst == 0 || deadline.hasTimeRemaining()); burst++) {
                    int i = loadIndex++;
                    int width = active.fixtureChunkWidth();
                    ChunkCoordIntPair chunk = new ChunkCoordIntPair(
                        (originX >> 4) + i % width,
                        (originZ >> 4) + i / width);
                    long ticketTiming = TestLabPerformance.begin();
                    try {
                        taskGuard().forceChunk(world, chunk.chunkXPos, chunk.chunkZPos);
                    } catch (IllegalStateException denied) {
                        complete(
                            new TestLabReport.Result(
                                TestLabReport.Status.BLOCKED,
                                "Forge 强制区块加载票不足（" + denied.getMessage() + "）；检查 forgeChunkLoading.cfg"));
                        return;
                    } finally {
                        TestLabPerformance.end("chunk.taskTicketAcquire", ticketTiming);
                    }
                    activeTaskChunks.add(chunk);
                    long chunkTiming = TestLabPerformance.begin();
                    try {
                        TestLabFixtures.requireChunk(world, chunk.chunkXPos, chunk.chunkZPos);
                    } finally {
                        TestLabPerformance.end("chunk.require", chunkTiming);
                    }
                }
                if (loadIndex == targetChunks) {
                    startActive(originX, originZ);
                    announce("task=" + active.id() + " phase=RUNNING");
                }
                return;
            }
            String observedPhase = active.performancePhase();
            if (!observedPhase.equals(lastTaskPhase)) {
                lastTaskPhase = observedPhase;
                event(active.id(), "phase", observedPhase, null, null);
            }
            ticks++;
            report.activeTicks = ticks;
            if (ticks > Math.min(72000, Math.max(20, active.timeoutTicks()))) {
                complete(new TestLabReport.Result(TestLabReport.Status.FAIL, "任务超过有限 tick 预算；" + active.debug(world)));
            } else {
                long taskTiming = TestLabPerformance.begin();
                String phase = TestLabPerformance.current == null ? null : active.performancePhase();
                TestLabReport.Result result;
                try {
                    result = active.tick(world, ticks);
                } finally {
                    if (taskTiming != 0) TestLabPerformance.end("direct." + phase, taskTiming);
                }
                if (result != null) complete(result);
            }
            if (active != null && ticks % 200 == 0) {
                try {
                    String snapshot = active.debug(world);
                    report.activeDebug = snapshot != null && snapshot.length() > 32768
                        ? snapshot.substring(0, 32768) + "... (snapshot truncated)"
                        : snapshot;
                } catch (Exception | LinkageError diagnosticFailure) {
                    report.activeDebug = "diagnostic unavailable: " + diagnosticFailure;
                }
                persist();
                announce("task=" + active.id() + " phase=RUNNING ticks=" + ticks);
            }
        } catch (Exception | LinkageError e) {
            GTSteamReborn.LOG.error(PREFIX + "任务异常", e);
            try {
                if (active != null) {
                    String debug;
                    try {
                        debug = active.debug(world);
                    } catch (Exception | LinkageError diagnosticFailure) {
                        debug = "diagnostic unavailable: " + diagnosticFailure;
                    }
                    complete(
                        new TestLabReport.Result(
                            TestLabReport.Status.FAIL,
                            e.getClass()
                                .getName() + ": "
                                + e.getMessage()
                                + "; "
                                + debug));
                }
                if (resetting) {
                    TestLabFixtures.cancelReset();
                    resetting = false;
                    clearAfterReset();
                    announce("state=RESET_FAILED detail=" + e.getMessage());
                    releaseAnchor();
                }
            } catch (Exception | LinkageError infrastructureFailure) {
                // A disk/report failure must neither crash the server nor continue unreported work.
                GTSteamReborn.LOG.error(PREFIX + "基础设施失败，终止本轮测试", infrastructureFailure);
                if (active != null) {
                    try {
                        active.stop(world);
                    } catch (Exception | LinkageError ignored) {}
                }
                active = null;
                pending.clear();
                TestLabFixtures.cancelReset();
                resetting = false;
                clearAfterReset();
                releaseTickets();
                releaseAnchor();
                if (report != null) report.state = "ERROR";
                if (TestLabPerformance.current != null) performanceTerminal = "state=ERROR cause=INFRASTRUCTURE";
                announce("state=ERROR detail=" + infrastructureFailure.getMessage());
            }
        } finally {
            // Includes early return after ticket denial and start/tick exceptions.
            settleRun();
        }
    }

    private void startActive(int x, int z) throws Exception {
        event(active.id(), "task.started", "START", null, null);
        long timing = TestLabPerformance.begin();
        try {
            active.start(world, x, 65, z);
        } finally {
            TestLabPerformance.end(
                active.id()
                    .startsWith("ui.") ? "ui.start" : "task.fixtureStart",
                timing);
        }
    }

    private void settleRun() {
        if (!isReportRetrying() && !persistenceError
            && !resetting
            && active == null
            && pending.isEmpty()
            && report != null
            && "RUNNING".equals(report.state)) {
            try {
                finish("COMPLETE");
            } catch (RuntimeException | LinkageError failure) {
                report.state = "ERROR";
                releaseAnchor();
                if (TestLabPerformance.current != null) performanceTerminal = "state=ERROR cause=FINAL_REPORT";
                GTSteamReborn.LOG.error(PREFIX + "最终报告写入失败", failure);
            }
        }
    }

    private void ensureAnchor() {
        long timing = TestLabPerformance.begin();
        try {
            ChunkTicketGuard<WorldServer, ForgeChunkManager.Ticket> guard = taskGuard();
            if (guard.hasAnchor()) return;
            guard.ensureAnchor(world, 0, 0);
            try {
                TestLabFixtures.requireChunk(world, 0, 0);
            } catch (RuntimeException failure) {
                releaseAnchor();
                throw failure;
            }
        } finally {
            TestLabPerformance.end("chunk.anchorAcquire", timing);
        }
    }

    private void releaseAnchor() {
        long timing = TestLabPerformance.begin();
        try {
            boolean held = taskGuard != null && taskGuard.hasAnchor();
            if (taskGuard != null) taskGuard.releaseAnchor();
            if (held) cleanupRecord(null, "anchor.ticket", "PASS", "owned anchor released");
        } finally {
            TestLabPerformance.end("cleanup.anchorRelease", timing);
        }
    }

    private void complete(TestLabReport.Result result) {
        TestLabTask task = active;
        if (task == null) return;
        long cleanupTiming = TestLabPerformance.begin();
        String cleanupResult = "PASS";
        String cleanupDetail = "task.stop completed; physical fixture evidence retained";
        try {
            task.stop(world);
        } catch (Exception | LinkageError e) {
            cleanupResult = "FAIL";
            cleanupDetail = e.toString();
            result = new TestLabReport.Result(
                TestLabReport.Status.FAIL,
                result.detail + "; cleanup=" + e,
                result.details);
        } finally {
            TestLabPerformance.end("cleanup.taskStop", cleanupTiming);
        }
        cleanupRecord(task.id(), "task.stop", cleanupResult, cleanupDetail);
        event(task.id(), "check", result.detail, LabResult.valueOf(result.status.name()), null);
        event(task.id(), "task.finished", result.detail, LabResult.valueOf(result.status.name()), null);
        append(task.id(), task.displayName(), result, ticks);
        String brief = result.detail.replace('\n', ' ')
            .replace('\r', ' ');
        if (brief.length() > 280) brief = brief.substring(0, 280) + "... (完整证据见JSON)";
        announce("task=" + task.id() + " result=" + result.status + " ticks=" + ticks + " detail=" + brief);
        active = null;
        report.activeTask = null;
        report.activeDebug = null;
        releaseTickets();
        if (!stopping) persist();
    }

    private void append(String id, String name, TestLabReport.Result result, int elapsed) {
        TestLabReport.Entry entry = new TestLabReport.Entry();
        entry.id = id;
        entry.name = name;
        entry.status = result.status;
        entry.detail = result.detail;
        entry.category = "EXISTING_LAYOUT".equals(report.category) ? "EXISTING_LAYOUT"
            : "STRUCTURE_CONTRACT".equals(report.category) ? "STRUCTURE_CONTRACT"
                : id.startsWith("perf.") ? "PERFORMANCE" : id.startsWith("ui.") ? "UI" : "MACHINE";
        entry.details = new java.util.LinkedHashMap<>(result.details);
        if ("UI".equals(entry.category)) {
            entry.details.put("clientGlExecuted", false);
            entry.details.put("fontRenderingExecuted", false);
        }
        if ("EXISTING_LAYOUT".equals(entry.category)) {
            Map<String, Object> restoration = new java.util.LinkedHashMap<>();
            restoration.put("task", id);
            restoration
                .put("scope", "SAVED_LAYOUT_RESUMED_WITHOUT_REBUILD; FIXTURE_RESUPPLY_AND_OUTPUT_MUTATION_RETAINED");
            restoration.put("result", "OBSERVED_ONLY; NO_FULL_WORLD_ROLLBACK");
            restoration.put("evidenceEntryId", id);
            restoration.put("evidenceStatus", result.status.name());
            restoration.put("evidenceKeys", new ArrayList<>(entry.details.keySet()));
            report.restoration.add(restoration);
        }
        entry.elapsedTicks = elapsed;
        entry.originY = 65;
        try {
            if (!"UI".equals(entry.category)) {
                entry.originX = originX(id);
                entry.originZ = originZ(id);
            }
        } catch (IllegalArgumentException ignored) {
            // A report from an older mod version may mention a retired task ID.
        }
        report.results.add(entry);
    }

    private void finish(String terminalState) {
        LabResult terminalResult = "STOPPED".equals(terminalState) ? LabResult.CANCELLED
            : "COMPLETE".equals(terminalState) ? LabResult.PASS : LabResult.FAIL;
        if (terminalResult == LabResult.PASS) for (TestLabReport.Entry entry : report.results) {
            if (entry.status == TestLabReport.Status.FAIL) {
                terminalResult = LabResult.FAIL;
                break;
            }
            if (entry.status == TestLabReport.Status.BLOCKED) terminalResult = LabResult.BLOCKED;
            else if (terminalResult != LabResult.BLOCKED && entry.status != TestLabReport.Status.PASS)
                terminalResult = LabResult.valueOf(entry.status.name());
        }
        event(null, "run.finished", terminalState, terminalResult, null);
        report.state = terminalState;
        report.finishedAt = System.currentTimeMillis();
        report.activeTask = null;
        terminalAnnouncement = "runId=" + report.runId + " state=" + terminalState + " report=" + report.reportPath;
        if (persist()) announceTerminal();
    }

    private void releaseTickets() {
        long timing = TestLabPerformance.begin();
        try {
            int held = activeTaskChunks.size();
            if (taskGuard != null) {
                for (ChunkCoordIntPair chunk : activeTaskChunks)
                    taskGuard.suspendChunk(chunk.chunkXPos, chunk.chunkZPos);
            }
            activeTaskChunks.clear();
            if (held > 0) cleanupRecord(
                active == null ? null : active.id(),
                "task.tickets",
                "PASS",
                "releasedChunks=" + held);
        } finally {
            TestLabPerformance.end("cleanup.taskTicketRelease", timing);
        }
    }

    void suspendTaskChunk(TestLabTask task, WorldServer target, ChunkCoordIntPair chunk) {
        if (active != task || world != target) throw new IllegalStateException("Chunk is outside the active lab task");
        if (taskGuard == null || !taskGuard.suspendChunk(chunk.chunkXPos, chunk.chunkZPos))
            throw new IllegalStateException("Chunk is not forced by the active lab task: " + chunk);
    }

    void resumeTaskChunk(TestLabTask task, WorldServer target, ChunkCoordIntPair chunk) {
        if (active != task || world != target) throw new IllegalStateException("Chunk is outside the active lab task");
        taskGuard().forceChunk(target, chunk.chunkXPos, chunk.chunkZPos);
    }

    static void releaseOwnedTicket(ForgeChunkManager.Ticket ticket) {
        if (ticket != null && (INSTANCE.taskGuard == null || !INSTANCE.taskGuard.isServerShuttingDown()))
            ForgeChunkManager.releaseTicket(ticket);
    }

    private boolean persist() {
        if (isReportRetrying()) return false;
        try {
            if (TestLabPerformance.current != null) report.performance = TestLabPerformance.current.snapshot(false);
            TestLabState.PendingWrite prepared = state.prepare(report);
            int failedBefore = reportWriter.failedJobCount();
            long timing = TestLabPerformance.begin();
            boolean immediate;
            try {
                immediate = reportWriter
                    .enqueue(state.targets(prepared), prepared.reportFile.toPath(), this::buildErrorReceipt);
            } finally {
                TestLabPerformance.end("report.writeBothTargets", timing);
            }
            if (immediate) {
                event(report.activeTask, "report.written", report.reportPath, null, null);
                return true;
            }
            if (reportWriter.failedJobCount() > failedBefore) {
                failPersistence(new IOException("ReportRetryWriter fatal failure"), false);
                return false;
            }
            pendingWrite = prepared;
            GTSteamReborn.LOG.warn(PREFIX + "state=REPORT_RETRY runId=" + report.runId);
            return false;
        } catch (Exception | LinkageError e) {
            failPersistence(e, true);
            return false;
        }
    }

    private void retryPersistence() {
        int completedBefore = reportWriter.completedJobCount();
        int failedBefore = reportWriter.failedJobCount();
        if (reportWriter.tick() > 0) return;
        pendingWrite = null;
        if (reportWriter.failedJobCount() > failedBefore) {
            failPersistence(new IOException("ReportRetryWriter exhausted retries"), false);
            return;
        }
        if (reportWriter.completedJobCount() > completedBefore) {
            event(report.activeTask, "report.written", report.reportPath, null, null);
            announce("state=REPORT_RECOVERED runId=" + report.runId);
            if (terminalAnnouncement != null) announceTerminal();
        }
    }

    private byte[] buildErrorReceipt(String reason) {
        if (report == null) return null;
        report.state = "ERROR";
        report.finishedAt = System.currentTimeMillis();
        report.activeTask = null;
        return state.prepare(report).json.getBytes(StandardCharsets.UTF_8);
    }

    private void announceTerminal() {
        String message = terminalAnnouncement;
        terminalAnnouncement = null;
        boolean cleanupChanged = taskGuard != null && taskGuard.hasAnchor();
        releaseAnchor();
        // Retain the anchor through report retries, then independently persist its actual release result.
        if (cleanupChanged && !persist()) {
            if (!persistenceError) terminalAnnouncement = message;
            return;
        }
        if (TestLabPerformance.current == null) announce(message);
        else {
            performanceTerminal = message;
            if (!handlingTick) announcePerformanceTerminal();
        }
    }

    private void announcePerformanceTerminal() {
        String message = performanceTerminal;
        performanceTerminal = null;
        if (finishPerformance()) announce(message);
        else {
            report.state = "ERROR";
            // Finite best effort error correction, without recursive measurement/receipt writes.
            persist();
            announce("runId=" + report.runId + " state=ERROR cause=PERFORMANCE_RECEIPT report=" + report.reportPath);
        }
    }

    private boolean finishPerformance() {
        TestLabPerformance performance = TestLabPerformance.current;
        if (performance == null) return true;
        try {
            boolean uiPlanned = false;
            for (String id : report.plannedTasks) if (id.startsWith("ui.")) uiPlanned = true;
            Boolean uiEmpty = !uiPlanned ? null
                : world != null && world.isAirBlock(0, 65, 0) && world.getTileEntity(0, 65, 0) == null;
            performance.cleanup(
                taskGuard == null ? 0 : taskGuard.activeTicketCount(),
                manualSupplyGuard == null ? 0 : manualSupplyGuard.forcedChunkCount(),
                taskGuard != null && taskGuard.hasAnchor(),
                world == null ? 0 : TestLabSupply.feedCount(world),
                TestLabFixtures.hasResetTicket(),
                uiEmpty);
            report.performance = performance.snapshot(true);
            state.savePerformance(report, report.performance);
            announce("performanceReceipt=" + report.performanceReceiptPath);
            return true;
        } catch (Exception | LinkageError failure) {
            GTSteamReborn.LOG.error(PREFIX + "最终性能收据写入失败（主报告仍保留先前快照）", failure);
            announce("performanceReceipt=ERROR detail=" + failure.getMessage());
            if (report.performance != null) report.performance.put("receiptError", failure.toString());
            return false;
        } finally {
            TestLabPerformance.current = null;
        }
    }

    private void failPersistence(Throwable failure, boolean writeFallbackReceipt) {
        event(active == null ? null : active.id(), "report.failed", failure.toString(), LabResult.FAIL, null);
        // This is an infrastructure failure, never a synthetic machine FAIL or a second result append.
        GTSteamReborn.LOG.error(PREFIX + "报告基础设施失败，停止本轮测试", failure);
        pendingWrite = null;
        persistenceError = true;
        terminalAnnouncement = null;
        deferredStopReason = null;
        if (active != null) {
            try {
                active.stop(world);
                cleanupRecord(active.id(), "report-error.task.stop", "PASS", "owned task cleanup completed");
            } catch (Exception | LinkageError cleanupFailure) {
                cleanupRecord(active.id(), "report-error.task.stop", "FAIL", cleanupFailure.toString());
                GTSteamReborn.LOG.error(PREFIX + "报告失败后清理异常", cleanupFailure);
            }
        }
        active = null;
        pending.clear();
        TestLabFixtures.cancelReset();
        resetting = false;
        clearAfterReset();
        releaseTickets();
        releaseAnchor();
        if (report != null) {
            report.state = "ERROR";
            report.finishedAt = System.currentTimeMillis();
            report.activeTask = null;
            if (writeFallbackReceipt) {
                try {
                    state.save(state.prepare(report));
                } catch (Exception | LinkageError receiptFailure) {
                    GTSteamReborn.LOG.error(PREFIX + "基础设施 ERROR 报告仍无法落盘", receiptFailure);
                }
            }
            if (TestLabPerformance.current != null) {
                performanceTerminal = "runId=" + report.runId
                    + " state=ERROR cause=REPORT_IO report="
                    + report.reportPath;
                if (!handlingTick) announcePerformanceTerminal();
            }
            announce(
                "runId=" + report.runId
                    + " state=ERROR cause=REPORT_IO report="
                    + report.reportPath
                    + " detail="
                    + failure);
        }
    }

    private void event(String task, String phase, String check, LabResult result, String cleanup) {
        if (report == null || (!"RUNNING".equals(report.state) && !"report.failed".equals(phase)
            && !"cleanup.finished".equals(phase)
            && !"report.written".equals(phase))) return;
        LabEvents.publish("gtsr", report.runId, task, phase, check, result, cleanup);
        Map<String, Object> entry = new java.util.LinkedHashMap<>();
        entry.put("at", System.currentTimeMillis());
        entry.put("task", task);
        entry.put("phase", phase);
        entry.put("check", check);
        entry.put("result", result == null ? null : result.name());
        entry.put("cleanup", cleanup);
        report.events.add(entry);
    }

    private void cleanupRecord(String task, String scope, String result, String detail) {
        if (report == null) return;
        Map<String, Object> record = new java.util.LinkedHashMap<>();
        record.put("task", task);
        record.put("scope", scope);
        record.put("result", result);
        record.put("detail", detail);
        record.put("at", System.currentTimeMillis());
        report.cleanup.add(record);
        event(task, "cleanup.finished", scope, LabResult.valueOf(result), detail);
    }

    private void announce(String text) {
        GTSteamReborn.LOG.info(PREFIX + text);
        if (listener != null) listener.addChatMessage(new ChatComponentText(PREFIX + text));
    }

    @SubscribeEvent
    public void unload(WorldEvent.Unload event) {
        // ForgeInternalHandler runs at HIGHEST and clears *all* world tickets when the server stops.
        // Observe every server world, including when this dimension is the first world to unload.
        boolean serverRunning = MinecraftServer.getServer() != null && MinecraftServer.getServer()
            .isServerRunning();
        if (!event.world.isRemote && !serverRunning) {
            if (taskGuard != null) taskGuard.onWorldUnload(false, false);
            if (manualSupplyGuard != null) manualSupplyGuard.onWorldUnload(false, false);
        }
        if (event.world == world && world != null) {
            try {
                stop("测试维度卸载/服务器关闭");
            } finally {
                TestLabFixtures.cancelReset();
                activeTaskChunks.clear();
                manualSupplyChunks.clear();
                if (taskGuard != null) taskGuard.onWorldUnload(event.world.isRemote, serverRunning);
                if (manualSupplyGuard != null) manualSupplyGuard.onWorldUnload(event.world.isRemote, serverRunning);
                world = null;
            }
        }
    }
}
