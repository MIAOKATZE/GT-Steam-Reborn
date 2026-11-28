// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Explicit real-world profile; the existing client helper/host owns launch, lease and world removal. */
public final class CriticalVisualProfileFixture {

    public static final String SCRIPT = "gtsr-critical-visual-profile-v1";
    private static final String LAB = "com.miaokatze.gtsr.common.dimension.testlab.";
    private static final String COMMON = "com.miaokatze.gtsr.common.critical.";
    private static final String CLIENT = "com.miaokatze.gtsr.client.critical.";
    private static final String[] STAGES = { "look-away-idle", "idle", "working" };

    public interface Hooks {

        void complete(Map<String, Object> receipt, Throwable failure);

        void screenshot(String name);
    }

    private final Hooks hooks;
    private final Path save, output;
    private final String runId;
    private final int sampleSeconds, distance, cap;
    private final float fov;
    private final JsonObject expected;
    private final Map<String, Object> receipt = new LinkedHashMap<String, Object>();
    private final List<Map<String, Object>> segments = new ArrayList<Map<String, Object>>();
    private final List<Map<String, Object>> transitions = new ArrayList<Map<String, Object>>();
    private final List<Object> tickets = new ArrayList<Object>();
    private final List<Long> intervals = new ArrayList<Long>(), durations = new ArrayList<Long>();
    private final List<Long> serverDurations = Collections.synchronizedList(new ArrayList<Long>());
    private volatile Map<String, Object> serverState = Collections.emptyMap();
    private volatile Object world, actor, controller, machine, state, input, outlet, owner;
    private Object nativeTask, mc, renderer, clientAnchor, originalAnchor, lastRegistration;
    private boolean failureCaptured, failureScreenshotAttempted;
    private String lastDeadline = "";
    private int lastDeadlineLimit;
    private volatile Throwable failure;
    private Throwable originalReturnFailure;
    private RenderWork pendingRenderWork;
    private int renderWorkQueuedTick;

    private interface RenderWork {

        void run() throws Exception;
    }

    private volatile boolean cancelled, cleaned, ready, sampling, wantRunning;
    private boolean opened, finished, configured, returned, appliedRunning;
    private int serverPhase, serverTicks, clientTicks, stage = -1, settle, phaseTick, shotUntil;
    private volatile int moveRequest, moved;
    private double cameraX, cameraY = 65, cameraZ, oldX, oldY, oldZ;
    private float oldYaw, oldPitch, oldFov;
    private int oldDimension, oldDistance, oldCap, oldServerDistance = -1;
    private boolean oldVsync;
    private int anchorX, anchorY, anchorZ;
    private long lastStart, frameStart, sampleStart, serverStart, started = System.nanoTime(), phaseStarted;
    private long paidProgressSamples, drainedOutput, acceptedSteam;
    private Map<String, Long> countersBefore, phaseCounters;
    private Map<String, Object> serverBefore, poseBefore;
    private List<Object> beforeReloadBuffers, exitBuffers;
    private final Set<Integer> seenVboIds = new LinkedHashSet<Integer>();

    public CriticalVisualProfileFixture(Path plan, Hooks hooks) throws Exception {
        this.hooks = hooks;
        require(
            Boolean.getBoolean("gtsr.uiqa.enabled") && Boolean.getBoolean("miaotest.host.environment"),
            "Owned client QA and HostEnvironment required");
        JsonObject document = new JsonParser().parse(new String(Files.readAllBytes(plan), StandardCharsets.UTF_8))
            .getAsJsonObject();
        require(
            SCRIPT.equals(
                document.get("scriptOnly")
                    .getAsString()),
            "Unexpected scriptOnly identity");
        require(
            "critical_turbine".equals(
                document.get("nativeCase")
                    .getAsString()),
            "Only native critical_turbine is authorized");
        sampleSeconds = document.has("sampleSeconds") ? document.get("sampleSeconds")
            .getAsInt() : 10;
        require(sampleSeconds >= 5 && sampleSeconds <= 30, "Sample duration must be 5..30 seconds");
        JsonObject render = document.has("render") ? document.getAsJsonObject("render") : new JsonObject();
        distance = render.has("distance") ? render.get("distance")
            .getAsInt() : 12;
        cap = render.has("frameCap") ? render.get("frameCap")
            .getAsInt() : 260;
        fov = render.has("fov") ? render.get("fov")
            .getAsFloat() : 70;
        require(
            distance >= 8 && distance <= 16 && cap >= 60 && cap <= 360 && fov >= 60 && fov <= 90,
            "Bounded render settings required");
        require(
            !render.has("vsync") || !render.get("vsync")
                .getAsBoolean(),
            "Comparison requires vsync=false");
        expected = document.getAsJsonObject("expectedArtifacts");
        require(
            expected != null && expected.has("gtsr") && expected.has("miaokatzecore"),
            "Freeze both loaded artifact hashes");
        runId = UUID.fromString(System.getProperty("miaotest.host.runId"))
            .toString();
        save = Paths.get(System.getProperty("miaotest.host.worldPath"))
            .toRealPath();
        require(
            save.getFileName()
                .toString()
                .equals("MiaoHost-" + runId),
            "Exact run-owned world name required");
        JsonObject marker = new JsonParser()
            .parse(new String(Files.readAllBytes(save.resolve(".miaotest-host-owner.json")), StandardCharsets.UTF_8))
            .getAsJsonObject();
        require(
            runId.equals(
                marker.get("runId")
                    .getAsString())
                && save.getParent()
                    .equals(
                        Paths.get(
                            marker.get("parent")
                                .getAsString())
                            .toRealPath()),
            "Exact owned marker and parent required");
        output = Paths.get(System.getProperty("gtsr.uiqa.receipt"))
            .toAbsolutePath()
            .getParent();
        receipt.put("scriptOnly", SCRIPT);
        receipt.put("runId", runId);
        receipt.put("planSHA256", sha(plan));
        receipt.put("segments", segments);
        receipt.put("transitions", transitions);
        receipt.put("cleanupPending", true);
        receipt.put(
            "scope",
            "Real native critical_turbine construction and finite-hatch production in the exact marker-owned save; natural world TESR/VBO, no dummy world or forced visual state");
        receipt.put(
            "constructionScope",
            "Existing native task uses documented debug construction acceleration/material-energy bypass; this is physical render acceptance, not construction-price proof");
        receipt.put(
            "measurementScope",
            "Natural frame start-to-start and RenderTick START-to-END wall time plus separate server ticks; background mods included, not exclusive GPU time");
        receipt.put(
            "counterSemantics",
            "displayListDraws is the historical name for current VBO albedo/emission draws; multiple calls per frame are material passes. meshCompiles counts CPU grouping, not GPU uploads");
        receipt.put(
            "offQuality",
            "NOT_APPLICABLE: critical has no general animation OFF switch; idle and look-away are separate controls");
        receipt.put("crossJvmReload", "NOT_RUN: existing runner creates one fresh owned world");
        receipt.put("javaVersion", System.getProperty("java.version"));
        receipt.put(
            "maxHeapBytes",
            Runtime.getRuntime()
                .maxMemory());
    }

    public void tick(Object minecraft) throws Exception {
        clientTick(minecraft);
    }

    public boolean completeForExit() {
        return finished;
    }

    public void cancel(Throwable cause) {
        if (failure == null && cause != null) failure = unwrap(cause);
        cancelled = true;
        sampling = false;
    }

    public void serverTick(Object server) {
        if (cleaned) return;
        try {
            if (cancelled) {
                cleanup(server);
                return;
            }
            require(++serverTicks <= 40000, "Bounded native construction/profile deadline");
            Object runtime = field(type(LAB + "TestLabRuntime"), "INSTANCE");
            if (serverPhase == 0) {
                if (Boolean.TRUE.equals(call(runtime, "busy"))) return;
                List<?> players = (List<?>) field(
                    call(server, "getConfigurationManager|func_71203_ab"),
                    "playerEntityList|field_72404_b");
                if (players.isEmpty()) return;
                require(players.size() == 1, "Only the owned actor may be connected");
                actor = players.get(0);
                require(
                    actor.getClass()
                        .getName()
                        .equals("net.minecraft.entity.player.EntityPlayerMP"),
                    "Native connected actor required");
                require(
                    !Boolean.TRUE
                        .equals(field(field(actor, "capabilities|field_71075_bZ"), "isCreativeMode|field_75098_d")),
                    "Survival actor required");
                require(
                    !Boolean.TRUE.equals(call(actor, "canCommandSenderUseCommand|func_70003_b", 2, "gtsrtest")),
                    "Actor must be non-OP");
                Object overworld = call(server, "worldServerForDimension|func_71218_a", 0);
                Path actual = ((java.io.File) call(
                    call(overworld, "getSaveHandler|func_72860_G"),
                    "getWorldDirectory|func_75765_b")).toPath()
                        .toRealPath();
                require(actual.equals(save), "Refuse a different server save");
                world = call(type(LAB + "TestLabDimension"), "world");
                require(
                    Boolean.TRUE
                        .equals(call(type("com.miaokatze.miaokatzecore.testlab.LabWorldPolicy"), "owns", world)),
                    "HostEnvironment/Core must own this world");
                require(
                    ((Number) call(type(LAB + "TestLabSupply"), "feedCount", world)).intValue() == 0,
                    "Do not adopt existing supply");
                oldDimension = ((Number) field(actor, "dimension|field_71093_bK")).intValue();
                oldX = num(field(actor, "posX|field_70165_t"));
                oldY = num(field(actor, "posY|field_70163_u"));
                oldZ = num(field(actor, "posZ|field_70161_v"));
                oldYaw = (float) num(field(actor, "rotationYaw|field_70177_z"));
                oldPitch = (float) num(field(actor, "rotationPitch|field_70125_A"));
                verifyArtifacts();
                call(
                    call(server, "getCommandManager|func_71187_D"),
                    "executeCommand|func_71556_a",
                    server,
                    "gtsrtest run critical_turbine");
                serverPhase = 1;
                return;
            }
            if (serverPhase == 1) {
                Object active = field(runtime, "active");
                if (active != null && "critical_turbine".equals(call(active, "id"))) nativeTask = active;
                if (Boolean.TRUE.equals(call(runtime, "busy"))) return;
                Map<?, ?> snapshot = (Map<?, ?>) call(runtime, "snapshot");
                require(
                    nativeTask != null && "PASS".equals(snapshot.get("outcome"))
                        && Boolean.TRUE.equals(snapshot.get("reportWritten"))
                        && !Boolean.TRUE.equals(snapshot.get("cleanupPending")),
                    "Native critical_turbine did not finish cleanly: " + snapshot);
                Path report = Paths.get(String.valueOf(snapshot.get("reportPath")));
                Files.copy(
                    report,
                    output.resolve("native-critical-turbine-report.json"),
                    StandardCopyOption.REPLACE_EXISTING);
                receipt.put("nativeCase", snapshot);
                receipt.put("nativeReportSHA256", sha(report));
                controller = field(nativeTask, "tile");
                machine = field(nativeTask, "machine");
                state = field(nativeTask, "state");
                input = field(nativeTask, "fluidInput");
                outlet = field(nativeTask, "fluidOutput");
                owner = field(nativeTask, "player");
                require(Boolean.TRUE.equals(call(state, "isStructureValidated")), "Real completed structure required");
                anchorX = ((Number) call(type(COMMON + "CriticalRenderAnchors"), "getX", state)).intValue();
                anchorY = ((Number) call(type(COMMON + "CriticalRenderAnchors"), "getY", state)).intValue();
                anchorZ = ((Number) call(type(COMMON + "CriticalRenderAnchors"), "getZ", state)).intValue();
                cameraX = num(call(state, "getOriginX")) + num(call(state, "getRegionSize")) * .5;
                cameraZ = num(call(state, "getOriginZ")) + num(call(state, "getRegionSize")) * .5 - 96;
                retainPhysicalFootprint();
                support(cameraX, cameraZ);
                support(cameraX + 1024, cameraZ);
                Object configuration = call(server, "getConfigurationManager|func_71203_ab");
                oldServerDistance = ((Number) call(configuration, "getViewDistance|func_72395_o")).intValue();
                call(configuration, "setViewDistance|func_152611_a", distance);
                require(
                    ((Number) call(configuration, "getViewDistance|func_72395_o")).intValue() == distance,
                    "Server player-manager view distance differs");
                receipt.put("actualServerViewDistance", distance);
                require(Boolean.TRUE.equals(call(state, "setEnabled", owner, false)), "Native stop switch refused");
                call(state, "setProductionEnabled", owner, false);
                appliedRunning = false;
                serverPhase = 2;
                moveRequest = 1;
                ready = true;
                receipt.put("anchor", Arrays.asList(anchorX, anchorY, anchorZ));
                receipt.put("cameraFeet", Arrays.asList(cameraX, cameraY, cameraZ));
                receipt.put("sceneBounds", String.valueOf(call(state, "getRenderBoundingBox")));
                receipt.put("structureId", call(state, "getStructureId"));
            }
            if (moveRequest != moved) {
                call(
                    type(LAB + "TestLabCommand"),
                    "transfer",
                    actor,
                    world,
                    moveRequest == 2 ? cameraX + 1024 : cameraX,
                    cameraY + 1,
                    cameraZ,
                    0f,
                    -24f);
                moved = moveRequest;
            }
            if (appliedRunning != wantRunning) {
                require(
                    Boolean.TRUE.equals(call(state, "setEnabled", owner, wantRunning)),
                    "Native loom switch refused");
                require(
                    Boolean.TRUE.equals(call(state, "setProductionEnabled", owner, wantRunning)),
                    "Native main switch refused");
                appliedRunning = wantRunning;
            }
            if (wantRunning) {
                if (serverTicks % 20 == 0) {
                    Object steam = call(type("gregtech.api.util.GTModHandler"), "getSteam", 16000L);
                    acceptedSteam += ((Number) call(input, "fill", direction(), steam, true)).longValue();
                    call(machine, "setEUVar", call(state, "energyCapacity"));
                }
                if (Boolean.TRUE.equals(call(state, "isWorking"))
                    && ((Number) call(state, "getCycleTicks")).intValue() > 0) paidProgressSamples++;
            }
            Object drained = call(outlet, "drain", direction(), Integer.MAX_VALUE, true);
            if (drained != null) drainedOutput += ((Number) field(drained, "amount")).longValue();
            publishServer();
        } catch (Throwable cause) {
            cancel(unwrap(cause));
        }
    }

    private void verifyArtifacts() throws Exception {
        Object mods = call(call(type("cpw.mods.fml.common.Loader"), "instance"), "getIndexedModList");
        Map<String, Object> artifacts = new LinkedHashMap<String, Object>();
        for (String id : Arrays.asList("gtsr", "miaokatzecore")) {
            Object mod = call(mods, "get", id);
            require(mod != null, "Loaded artifact missing: " + id);
            Path file = ((java.io.File) call(mod, "getSource")).toPath();
            String hash = sha(file);
            require(
                hash.equals(
                    expected.get(id)
                        .getAsString()),
                "Loaded artifact SHA differs: " + id);
            Map<String, Object> value = new LinkedHashMap<String, Object>();
            value.put("source", file.toString());
            value.put("sha256", hash);
            value.put("version", call(mod, "getVersion"));
            artifacts.put(id, value);
        }
        receipt.put("artifacts", artifacts);
    }

    private Object direction() throws Exception {
        return Enum.valueOf((Class) type("net.minecraftforge.common.util.ForgeDirection"), "UNKNOWN");
    }

    private void support(double x, double z) throws Exception {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            int px = (int) Math.floor(x) + dx, pz = (int) Math.floor(z) + dz;
            call(type(LAB + "TestLabFixtures"), "requireChunk", world, px >> 4, pz >> 4);
            if (Boolean.TRUE.equals(call(world, "isAirBlock|func_147437_c", px, 64, pz))) {
                call(type(LAB + "TestLabFixtures"), "track", world, px, 64, pz);
                call(
                    world,
                    "setBlock|func_147465_d",
                    px,
                    64,
                    pz,
                    field(type("net.minecraft.init.Blocks"), "quartz_block|field_150406_ce"),
                    0,
                    3);
            }
        }
    }

    private void retainPhysicalFootprint() throws Exception {
        List<?> chunks = (List<?>) call(state, "getStructureFootprint");
        require(!chunks.isEmpty() && chunks.size() <= 256, "Bounded physical footprint required");
        Object mods = call(call(type("cpw.mods.fml.common.Loader"), "instance"), "getIndexedModList");
        Object mod = call(call(mods, "get", "gtsr"), "getMod"), ticket = null;
        int left = 0;
        for (Object chunk : chunks) {
            if (left == 0) {
                require(tickets.size() < 16, "Bounded owned retention tickets");
                ticket = call(
                    type("net.minecraftforge.common.ForgeChunkManager"),
                    "requestTicket",
                    mod,
                    world,
                    Enum.valueOf((Class) type("net.minecraftforge.common.ForgeChunkManager$Type"), "NORMAL"));
                require(ticket != null, "No owned ticket capacity");
                tickets.add(ticket);
                left = ((Number) call(ticket, "getMaxChunkListDepth")).intValue();
                require(left > 0, "Zero ticket depth");
                Object n = call(ticket, "getModData");
                call(n, "setString|func_74778_a", "OwnerType", "TestLabTransient");
                call(n, "setString|func_74778_a", "profileRunId", runId);
            }
            int x = ((Number) field(chunk, "chunkXPos|field_77276_a")).intValue(),
                z = ((Number) field(chunk, "chunkZPos|field_77275_b")).intValue();
            call(type(LAB + "TestLabFixtures"), "requireChunk", world, x, z);
            call(type("net.minecraftforge.common.ForgeChunkManager"), "forceChunk", ticket, chunk);
            left--;
        }
        receipt.put("serverRetainedPhysicalChunks", chunks.size());
        receipt.put(
            "unloadScope",
            "Real client chunk unload; explicit fixture-owned server tickets preserve the real machine. Not server unload/restart proof");
    }

    private void publishServer() throws Exception {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("ticks", serverTicks);
        value.put("runningRequested", wantRunning);
        value.put("applied", appliedRunning);
        value.put("working", call(state, "isWorking"));
        value.put("validated", call(state, "isStructureValidated"));
        value.put("cycleTicks", call(state, "getCycleTicks"));
        value.put("paidProgressSamples", paidProgressSamples);
        value.put("acceptedSteamLitres", acceptedSteam);
        value.put("actualDrainedOutputLitres", drainedOutput);
        value.put("structureId", call(state, "getStructureId"));
        value.put("status", call(state, "getStatus"));
        serverState = Collections.unmodifiableMap(value);
    }

    public void serverTiming(boolean start) {
        if (!sampling) return;
        if (start) serverStart = System.nanoTime();
        else if (serverStart != 0) {
            serverDurations.add(System.nanoTime() - serverStart);
            serverStart = 0;
        }
    }

    public void render(boolean start) {
        if (!start) runPendingRenderWork();
        if (!sampling) return;
        long now = System.nanoTime();
        if (now - sampleStart > sampleSeconds * 1000000000L) return;
        if (start) {
            frameStart = now;
            if (lastStart != 0 && intervals.size() < 30000) intervals.add(now - lastStart);
            lastStart = now;
        } else if (frameStart != 0) {
            if (durations.size() < 30000) durations.add(now - frameStart);
            frameStart = 0;
        }
    }

    private void onRenderEnd(RenderWork work) {
        pendingRenderWork = work;
        renderWorkQueuedTick = clientTicks;
    }

    /** No makeCurrent: an absent/detached context simply skips all GL work. */
    private void runPendingRenderWork() {
        if (pendingRenderWork == null) return;
        try {
            Class<?> display;
            try {
                display = type("org.lwjglx.opengl.Display");
            } catch (ClassNotFoundException legacy) {
                display = type("org.lwjgl.opengl.Display");
            }
            if (!Boolean.TRUE.equals(call(display, "isCurrent"))) {
                receipt.put("renderWorkContext", "NOT_CURRENT_AT_RENDER_TICK_END");
                return;
            }
            receipt.put("renderWorkContext", "CURRENT_AT_RENDER_TICK_END");
            RenderWork work = pendingRenderWork;
            pendingRenderWork = null;
            work.run();
        } catch (Throwable cause) {
            pendingRenderWork = null;
            Throwable actual = unwrap(cause);
            receipt.put("renderWorkError", actual.toString());
            captureFailure(actual);
            if (cancelled && cleaned) {
                configured = false;
                receipt.put("renderSettingsRestored", false);
            }
            if (originalReturnFailure != null) {
                receipt.put("rendererRebuildRestored", false);
                receipt.put("rendererRebuildError", actual.toString());
            }
            cancel(failure == null ? actual : failure);
        }
    }

    public void clientTick(Object minecraft) throws Exception {
        if (finished) return;
        mc = minecraft;
        try {
            if (!opened) {
                openWorld();
                return;
            }
            clientTicks++;
            if (pendingRenderWork != null) {
                if (clientTicks - renderWorkQueuedTick > 100) {
                    pendingRenderWork = null;
                    receipt.put(
                        "renderWorkSkipped",
                        "No verified current GL context at RenderTick END within 100 client ticks");
                    if (cancelled && cleaned) {
                        configured = false;
                        receipt.put("renderSettingsRestored", false);
                    }
                    cancel(failure == null ? new IllegalStateException("Safe RenderTick END unavailable") : failure);
                }
                return;
            }
            if (cancelled) {
                if (cleaned) {
                    Object player = field(mc, "thePlayer|field_71439_g");
                    if (returned && player != null
                        && ((Number) field(player, "dimension|field_71093_bK")).intValue() != oldDimension) return;
                    finish();
                }
                return;
            }
            require(System.nanoTime() - started < 1800000000000L, "Bounded profile wall deadline");
            if (!ready || moved != moveRequest) return;
            Object player = field(mc, "thePlayer|field_71439_g"), clientWorld = field(mc, "theWorld|field_71441_e");
            if (player == null || clientWorld == null
                || ((Number) field(player, "dimension|field_71093_bK")).intValue()
                    != ((Number) call(type(LAB + "TestLabDimension"), "id")).intValue())
                return;
            if (!configured) {
                configure();
                phaseStarted = System.nanoTime();
                phaseTick = clientTicks;
                phaseCounters = counters();
                return;
            }
            if (clientTicks < shotUntil) return;
            set(player, "rotationYaw|field_70177_z", stage == 0 ? 180f : 0f);
            set(player, "prevRotationYaw|field_70126_B", stage == 0 ? 180f : 0f);
            set(player, "rotationPitch|field_70125_A", -24f);
            set(player, "prevRotationPitch|field_70127_C", -24f);
            if (stage == -1) {
                if (!visibleReady(clientWorld)) {
                    deadline("initial physical TESR/VBO", 900);
                    return;
                }
                originalAnchor = clientAnchor;
                transition("initial-visible", phaseStarted);
                shot("critical-cold-visible");
                beginStage(0);
                return;
            }
            if (stage <= 2) {
                if (!sampling) {
                    if (Math.abs(num(field(player, "posX|field_70165_t")) - cameraX) > .05
                        || Math.abs(num(field(player, "posZ|field_70161_v")) - cameraZ) > .05) {
                        deadline("camera position", 300);
                        return;
                    }
                    boolean running = stage == 2;
                    if (!Boolean.TRUE.equals(serverState.get("validated")) || !Boolean.valueOf(running)
                        .equals(serverState.get("working"))) {
                        deadline("native work state " + serverState, 500);
                        return;
                    }
                    if (stage != 0 && !visibleReady(clientWorld)) {
                        deadline("steady nonzero visual gate", 600);
                        return;
                    }
                    if (++settle < 40) return;
                    intervals.clear();
                    durations.clear();
                    serverDurations.clear();
                    lastStart = frameStart = 0;
                    countersBefore = counters();
                    serverBefore = serverState;
                    poseBefore = poses();
                    sampleStart = System.nanoTime();
                    sampling = true;
                    return;
                }
                if (System.nanoTime() - sampleStart < sampleSeconds * 1000000000L) return;
                finishSegment();
                if (stage < 2) beginStage(stage + 1);
                else {
                    stage = 3;
                    phaseStarted = System.nanoTime();
                    phaseTick = clientTicks;
                    phaseCounters = counters();
                }
                return;
            }
            if (stage == 3) {
                if (beforeReloadBuffers == null) {
                    phaseStarted = System.nanoTime();
                    phaseTick = clientTicks;
                    phaseCounters = counters();
                    beforeReloadBuffers = buffers();
                    receipt.put("beforeResourceReloadBufferCount", beforeReloadBuffers.size());
                    onRenderEnd(new RenderWork() {

                        public void run() throws Exception {
                            call(mc, "refreshResources|func_110436_a");
                            receipt.put("resourceReloadCallMillis", (System.nanoTime() - phaseStarted) / 1e6);
                            require(allDeleted(beforeReloadBuffers), "Resource reload retained owned critical VBOs");
                            receipt.put("resourceReloadOldBuffersDeleted", true);
                        }
                    });
                    return;
                }
                if (!visibleReady(clientWorld)) {
                    deadline("resource reload draw recovery", 900);
                    return;
                }
                transition("resource-reload-recovered", phaseStarted);
                shot("critical-after-resources");
                stage = 4;
                phaseTick = clientTicks;
                phaseStarted = System.nanoTime();
                return;
            }
            if (stage == 4) {
                if (moveRequest != 2) {
                    moveRequest = 2;
                    return;
                }
                // Vanilla ChunkProviderClient.chunkExists always returns true; inspect its real loaded map.
                Object mapping = field(
                    call(clientWorld, "getChunkProvider|func_72863_F"),
                    "chunkMapping|field_73236_b");
                long key = ((long) (anchorX >> 4) & 4294967295L) | ((long) (anchorZ >> 4) & 4294967295L) << 32;
                boolean loaded = Boolean.TRUE.equals(call(mapping, "containsItem|func_76161_b", key));
                if (loaded) {
                    deadline("actual client anchor chunk unload", 600);
                    return;
                }
                transition("client-anchor-chunk-unloaded", phaseStarted);
                receipt.put("actualClientChunkUnload", true);
                stage = 5;
                phaseTick = clientTicks;
                phaseStarted = System.nanoTime();
                phaseCounters = counters();
                moveRequest = 3;
                return;
            }
            if (stage == 5) {
                if (!visibleReady(clientWorld)) {
                    deadline("client chunk return draw recovery", 900);
                    return;
                }
                require(clientAnchor != originalAnchor, "Chunk return reused the supposedly unloaded client anchor");
                transition("client-chunk-return-visible", phaseStarted);
                shot("critical-after-chunk-return");
                receipt.put("clientChunkReturnActualNewAnchor", true);
                stage = 6;
                return;
            }
            if (stage == 6) {
                exitBuffers = buffers();
                cancel(null);
            }
            if (stage == 7) {
                boolean restored = visibleReady(clientWorld);
                if (!restored && clientTicks - phaseTick <= 900) return;
                receipt.put("rendererRebuildRestored", restored);
                receipt.put("rendererRebuildElapsedMillis", (System.nanoTime() - phaseStarted) / 1000000L);
                receipt.put("rendererRebuildElapsedClientTicks", clientTicks - phaseTick);
                receipt.put("rendererRebuildCounters", counters());
                receipt.put("rendererRebuildPhaseCounterDelta", delta(phaseCounters, counters()));
                shot(
                    restored ? "critical-failed-return-after-renderer-rebuild-visible"
                        : "critical-failed-return-after-renderer-rebuild-still-hidden");
                stage = 8;
                return;
            }
            if (stage == 8) cancel(originalReturnFailure);
        } catch (Throwable cause) {
            final Throwable actual = unwrap(cause);
            captureFailure(actual);
            final boolean rebuild = stage == 5 && clientTicks - phaseTick > 900
                && String.valueOf(actual.getMessage())
                    .startsWith("client chunk return draw recovery timed out");
            if (rebuild) {
                // Preserve the automatic-recovery FAIL before a separate F3+A-equivalent
                // diagnostic. A successful manual renderer rebuild cannot turn this into PASS.
                originalReturnFailure = actual;
                receipt.put("originalReturnFailure", actual.toString());
                receipt.put("rendererRebuildDiagnosticOnly", true);
            }
            if (!rebuild && originalReturnFailure != null && !receipt.containsKey("rendererRebuildRestored")) {
                receipt.put("rendererRebuildRestored", false);
                receipt.put("rendererRebuildError", actual.toString());
                receipt.put("rendererRebuildElapsedMillis", (System.nanoTime() - phaseStarted) / 1000000L);
            }
            onRenderEnd(new RenderWork() {

                public void run() throws Exception {
                    captureFailureScreenshot();
                    if (rebuild) {
                        stage = 7;
                        phaseTick = clientTicks;
                        phaseStarted = System.nanoTime();
                        phaseCounters = counters();
                        call(field(mc, "renderGlobal|field_71438_f"), "loadRenderers|func_72712_a");
                    } else cancel(originalReturnFailure == null ? actual : originalReturnFailure);
                }
            });
        }
    }

    private void openWorld() throws Exception {
        require(field(mc, "theWorld|field_71441_e") == null, "Refuse existing client world");
        Object settings = type("net.minecraft.world.WorldSettings")
            .getConstructor(
                long.class,
                type("net.minecraft.world.WorldSettings$GameType"),
                boolean.class,
                boolean.class,
                type("net.minecraft.world.WorldType"))
            .newInstance(
                19020261128L,
                Enum.valueOf((Class) type("net.minecraft.world.WorldSettings$GameType"), "SURVIVAL"),
                false,
                false,
                field(type("net.minecraft.world.WorldType"), "FLAT|field_77138_c"));
        call(
            mc,
            "launchIntegratedServer|func_71371_a",
            save.getFileName()
                .toString(),
            "Owned critical VBO profile",
            settings);
        opened = true;
    }

    private void configure() throws Exception {
        Object settings = field(mc, "gameSettings|field_71474_y");
        oldDistance = ((Number) field(settings, "renderDistanceChunks|field_151451_c")).intValue();
        oldCap = ((Number) field(settings, "limitFramerate|field_74350_i")).intValue();
        oldFov = (float) num(field(settings, "fovSetting|field_74334_X"));
        oldVsync = Boolean.TRUE.equals(field(settings, "enableVsync|field_74352_v"));
        configured = true;
        set(settings, "renderDistanceChunks|field_151451_c", distance);
        set(settings, "limitFramerate|field_74350_i", cap);
        set(settings, "fovSetting|field_74334_X", fov);
        set(settings, "enableVsync|field_74352_v", false);
        onRenderEnd(new RenderWork() {

            public void run() throws Exception {
                call(type("com.gtnewhorizons.angelica.glsm.GLStateManager"), "setVSyncEnabled", false);
                call(field(mc, "renderGlobal|field_71438_f"), "loadRenderers|func_72712_a");
                receipt.put("GL_VENDOR", call(type("org.lwjgl.opengl.GL11"), "glGetString", 7936));
                receipt.put("GL_RENDERER", call(type("org.lwjgl.opengl.GL11"), "glGetString", 7937));
                receipt.put("GL_VERSION", call(type("org.lwjgl.opengl.GL11"), "glGetString", 7938));
            }
        });
        call(settings, "sendSettingsToServer|func_82879_c");
        receipt.put("width", field(mc, "displayWidth|field_71443_c"));
        receipt.put("height", field(mc, "displayHeight|field_71440_d"));
        receipt.put("renderDistance", distance);
        receipt.put("frameCap", cap);
        receipt.put("fov", fov);
        receipt.put("vsync", false);
    }

    private void beginStage(int next) throws Exception {
        stage = next;
        settle = 0;
        sampling = false;
        wantRunning = stage == 2;
        phaseTick = clientTicks;
        phaseStarted = System.nanoTime();
        phaseCounters = counters();
    }

    private boolean visibleReady(Object clientWorld) throws Exception {
        Object anchor = call(clientWorld, "getTileEntity|func_147438_o", anchorX, anchorY, anchorZ);
        if (anchor == null || !anchor.getClass()
            .getName()
            .equals(COMMON + "TileEntityCriticalRenderAnchor")) return false;
        Object visual = call(anchor, "getVisualState");
        if (!String.valueOf(serverState.get("structureId"))
            .equals(String.valueOf(call(visual, "getStructureId")))
            || !Boolean.TRUE.equals(call(visual, "isGeometryValidated"))) return false;
        if (stage == 2 && !Boolean.TRUE.equals(call(visual, "isWorking"))) return false;
        Object dispatcher = field(
            type("net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher"),
            "instance|field_147556_a");
        renderer = call(dispatcher, "getSpecialRenderer|func_147547_b", anchor);
        if (renderer == null || !renderer.getClass()
            .getName()
            .equals(CLIENT + "CriticalControllerRenderer")) return false;
        Object registration = ((Map<?, ?>) field(type(COMMON + "CriticalLoomProxyVisibility"), "ANCHORS")).get(anchor);
        if (registration == null) return false;
        lastRegistration = registration;
        Set<?> groups = (Set<?>) field(registration, "activeGroups");
        Set<?> expectedGroups = ((Map<?, ?>) field(registration, "groupChunks")).keySet();
        if (expectedGroups.isEmpty() || !groups.containsAll(expectedGroups)) return false;
        String mainSlug = String.valueOf(call(type(COMMON + "CriticalGeometry"), "visualMachineSlug", visual));
        String model = mainSlug + ':';
        boolean main = false;
        for (Object group : groups) if (String.valueOf(group)
            .startsWith(model)) main = true;
        if (!main || counters().get("displayListDraws") <= phaseCounters.get("displayListDraws")) return false;
        Map<String, Long> mainBuffers = mainBufferStats(mainSlug);
        if (mainBuffers.get("liveVboCount") == 0 || mainBuffers.get("vertexCount") == 0) return false;
        clientAnchor = anchor;
        List<Object> live = buffers();
        for (Object buffer : live) seenVboIds.add(((Number) call(buffer, "getId")).intValue());
        receipt.put("authorizedDynamicGroups", groups.size());
        receipt.put("expectedDynamicGroups", expectedGroups.size());
        receipt.put("mainModel", mainSlug);
        receipt.put("mainBuffers", mainBuffers);
        receipt.put(
            "mainVertexCountScope",
            "Sum of unique live nonempty main-model albedo/emission VBO vertex counts; material layers can reuse one VBO");
        return true;
    }

    private void finishSegment() throws Exception {
        sampling = false;
        require(intervals.size() >= 30 && durations.size() >= 30, "Insufficient natural frame samples");
        Map<String, Long> after = counters();
        if (stage != 0) require(
            after.get("displayListDraws") > countersBefore.get("displayListDraws"),
            "No actual VBO draw in visible segment");
        if (stage == 2) require(
            ((Number) serverState.get("paidProgressSamples")).longValue()
                > ((Number) serverBefore.get("paidProgressSamples")).longValue(),
            "No funded natural work progress during sample");
        Map<String, Object> sample = new LinkedHashMap<String, Object>();
        sample.put("name", STAGES[stage]);
        sample.put("sampleSeconds", sampleSeconds);
        sample.put("frameIntervalsNanos", new ArrayList<Long>(intervals));
        sample.put("renderDurationsNanos", new ArrayList<Long>(durations));
        sample.put("serverTickDurationsNanos", new ArrayList<Long>(serverDurations));
        sample.put("intervalSummary", summary(intervals));
        sample.put("renderSummary", summary(durations));
        sample.put("serverSummary", summary(serverDurations));
        sample.put("countersBefore", countersBefore);
        sample.put("countersAfter", after);
        sample.put("counterDelta", delta(countersBefore, after));
        sample.put("serverBefore", serverBefore);
        sample.put("serverAfter", serverState);
        sample.put("posesBefore", poseBefore);
        sample.put("posesAfter", poses());
        segments.add(sample);
        shot("critical-" + STAGES[stage]);
        write(output.resolve("critical-visual-profile-progress.json"), receipt);
    }

    private static Map<String, Object> summary(List<Long> raw) {
        List<Long> sorted = new ArrayList<Long>(raw);
        Collections.sort(sorted);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        if (sorted.isEmpty()) {
            result.put("count", 0);
            return result;
        }
        long sum = 0;
        for (long n : sorted) sum += n;
        result.put("count", sorted.size());
        result.put("meanMillis", sum / 1000000d / sorted.size());
        result.put("p50Millis", sorted.get((sorted.size() - 1) / 2) / 1e6);
        result.put("p95Millis", sorted.get((int) Math.floor((sorted.size() - 1) * .95)) / 1e6);
        result.put("p99Millis", sorted.get((int) Math.floor((sorted.size() - 1) * .99)) / 1e6);
        result.put("maxMillis", sorted.get(sorted.size() - 1) / 1e6);
        result.put("samplesPerSecondFromIntervals", 1000000000d * sorted.size() / sum);
        return result;
    }

    private void transition(String name, long begin) throws Exception {
        Map<String, Object> value = new LinkedHashMap<String, Object>();
        value.put("name", name);
        value.put("elapsedMillis", (System.nanoTime() - begin) / 1e6);
        value.put("counters", counters());
        value.put("server", serverState);
        value.put("clientTicks", clientTicks);
        transitions.add(value);
    }

    private void deadline(String label, int ticks) {
        lastDeadline = label;
        lastDeadlineLimit = ticks;
        require(clientTicks - phaseTick <= ticks, label + " timed out; server=" + serverState);
    }

    /** CPU-only evidence is durable before any optional render-thread diagnostic. */
    private void captureFailure(Throwable cause) {
        if (failureCaptured) return;
        failureCaptured = true;
        sampling = false;
        if (failure == null) failure = cause;
        receipt.put("failure", failure.toString());
        Map<String, Object> original = new LinkedHashMap<String, Object>();
        original.put("failure", failure.toString());
        original.put("stage", stage);
        original.put("clientTicks", clientTicks);
        original.put(
            "thread",
            Thread.currentThread()
                .getName());
        original.put("optionalGlDiagnosticsStarted", false);
        try {
            Path report = output.resolve("critical-original-failure.json");
            require(!Files.exists(report), "Preserve an existing original failure");
            write(report, original);
        } catch (Throwable error) {
            receipt.put("originalFailureWriteError", unwrap(error).toString());
        }
        Map<String, Object> diagnostic = new LinkedHashMap<String, Object>();
        diagnostic.put("failure", cause.toString());
        diagnostic.put(
            "thread",
            Thread.currentThread()
                .getName());
        diagnostic.put("stage", stage);
        diagnostic.put("clientTicks", clientTicks);
        diagnostic.put("deadline", lastDeadline);
        diagnostic.put("deadlineLimitTicks", lastDeadlineLimit);
        diagnostic.put("elapsedPhaseTicks", clientTicks - phaseTick);
        diagnostic.put("moveRequest", moveRequest);
        diagnostic.put("moved", moved);
        diagnostic.put("expectedCameraFeet", Arrays.asList(cameraX, cameraY, cameraZ));
        diagnostic.put("expectedAnchor", Arrays.asList(anchorX, anchorY, anchorZ));
        diagnostic.put("server", serverState);
        try {
            Object player = field(mc, "thePlayer|field_71439_g");
            Object camera = field(mc, "renderViewEntity|field_71451_h");
            diagnostic.put("player", entityPosition(player));
            diagnostic.put("camera", entityPosition(camera == null ? player : camera));
            diagnostic.put(
                "thirdPersonView",
                field(field(mc, "gameSettings|field_71474_y"), "thirdPersonView|field_74320_O"));
            Object clientWorld = field(mc, "theWorld|field_71441_e");
            diagnostic.put(
                "clientWorldClass",
                clientWorld == null ? null
                    : clientWorld.getClass()
                        .getName());
            if (clientWorld != null) {
                diagnostic.put(
                    "clientWorldDimension",
                    field(field(clientWorld, "provider|field_73011_w"), "dimensionId|field_76574_g"));
                Object provider = call(clientWorld, "getChunkProvider|func_72863_F");
                Object mapping = field(provider, "chunkMapping|field_73236_b");
                diagnostic.put(
                    "clientProviderClass",
                    provider.getClass()
                        .getName());
                boolean loaded = clientChunkLoaded(mapping, anchorX >> 4, anchorZ >> 4);
                diagnostic.put("anchorChunkLoaded", loaded);
                Object anchor = loaded ? call(clientWorld, "getTileEntity|func_147438_o", anchorX, anchorY, anchorZ)
                    : null;
                diagnostic.put(
                    "anchorClass",
                    anchor == null ? null
                        : anchor.getClass()
                            .getName());
                diagnostic.put("anchorIdentity", anchor == null ? null : System.identityHashCode(anchor));
                diagnostic.put("anchorIsLastObservedObject", anchor != null && anchor == clientAnchor);
                diagnostic.put("anchorIsOriginalObject", anchor != null && anchor == originalAnchor);
                tesrListsDiagnostic(diagnostic, anchor, clientWorld);
                Object registration = anchor == null ? null
                    : ((Map<?, ?>) field(type(COMMON + "CriticalLoomProxyVisibility"), "ANCHORS")).get(anchor);
                diagnostic.put("currentRegistrationPresent", registration != null);
                if (anchor != null) {
                    diagnostic.put("anchorInvalid", call(anchor, "isInvalid|func_145837_r"));
                    diagnostic
                        .put("anchorWorldMatchesClient", call(anchor, "getWorldObj|func_145831_w") == clientWorld);
                    diagnostic.put(
                        "anchorCoordinates",
                        Arrays.asList(
                            field(anchor, "xCoord|field_145851_c"),
                            field(anchor, "yCoord|field_145848_d"),
                            field(anchor, "zCoord|field_145849_e")));
                    if (anchor.getClass()
                        .getName()
                        .equals(COMMON + "TileEntityCriticalRenderAnchor")) {
                        Object visual = call(anchor, "getVisualState");
                        Object visualWorld = call(visual, "getWorldObj");
                        diagnostic.put("visualWorldMatchesClient", visualWorld == clientWorld);
                        diagnostic.put(
                            "visualWorldClass",
                            visualWorld == null ? null
                                : visualWorld.getClass()
                                    .getName());
                        if (visualWorld != null) diagnostic.put(
                            "visualWorldDimension",
                            field(field(visualWorld, "provider|field_73011_w"), "dimensionId|field_76574_g"));
                        for (String getter : Arrays.asList(
                            "getStructureId",
                            "getVisualHostId",
                            "getState",
                            "isGeometryValidated",
                            "isStructureValidated",
                            "isWorking",
                            "getStatus")) diagnostic.put("visual." + getter, call(visual, getter));
                        String slug = String
                            .valueOf(call(type(COMMON + "CriticalGeometry"), "visualMachineSlug", visual));
                        diagnostic.put("mainModel", slug);
                        diagnostic.put("mainBuffers", mainBufferStats(slug));
                        diagnostic.put("mainBufferModelSource", "CURRENT_ANCHOR_VISUAL");
                    }
                }
                Object coverage = registration == null ? lastRegistration : registration;
                diagnostic.put(
                    "coverageSource",
                    registration == null ? "LAST_OBSERVED_REGISTRATION_DIAGNOSTIC_ONLY"
                        : "CURRENT_ANCHOR_REGISTRATION");
                if (coverage != null) registrationDiagnostic(diagnostic, coverage, mapping, clientWorld);
                if (renderer != null && anchor != null) {
                    Object tracker = ((Map<?, ?>) field(renderer, "visibility")).get(anchor);
                    diagnostic.put("physicalTrackerPresent", tracker != null);
                    if (tracker != null) {
                        diagnostic.put("physicalTrackerVisible", sortedStrings((Set<?>) field(tracker, "visible")));
                        diagnostic.put("physicalTrackerNextGroup", field(tracker, "nextGroup"));
                        diagnostic.put("physicalTrackerNextCheck", field(tracker, "nextCheck"));
                    }
                }
            }
        } catch (Throwable error) {
            diagnostic.put("clientStateDiagnosticError", unwrap(error).toString());
        }
        if (!diagnostic.containsKey("mainBuffers") && clientAnchor != null) try {
            Object visual = call(clientAnchor, "getVisualState");
            String slug = String.valueOf(call(type(COMMON + "CriticalGeometry"), "visualMachineSlug", visual));
            diagnostic.put("mainModel", slug);
            diagnostic.put("mainBuffers", mainBufferStats(slug));
            diagnostic.put("mainBufferModelSource", "LAST_OBSERVED_ANCHOR_DIAGNOSTIC_ONLY");
        } catch (Throwable error) {
            diagnostic.put("mainBufferDiagnosticError", unwrap(error).toString());
        }
        try {
            diagnostic.put("renderCounters", counters());
            if (phaseCounters != null) diagnostic.put("phaseCounterDelta", delta(phaseCounters, counters()));
        } catch (Throwable error) {
            diagnostic.put("counterDiagnosticError", unwrap(error).toString());
        }
        receipt.put("failureDiagnostics", diagnostic);
        try {
            Path report = output.resolve("critical-failure-diagnostics.json");
            require(!Files.exists(report), "Preserve an existing failure diagnostic");
            write(report, diagnostic);
        } catch (Throwable error) {
            receipt.put("failureDiagnosticWriteError", unwrap(error).toString());
        }
    }

    /** Called exclusively by the verified-context RenderTick END dispatcher, before cleanup/rebuild. */
    private void captureFailureScreenshot() {
        if (failureScreenshotAttempted) return;
        failureScreenshotAttempted = true;
        Map<String, Object> diagnostic = new LinkedHashMap<String, Object>();
        diagnostic.put("failure", failure == null ? null : failure.toString());
        diagnostic.put("event", "RenderTick.END");
        diagnostic.put(
            "thread",
            Thread.currentThread()
                .getName());
        diagnostic.put("contextVerifiedCurrent", true);
        diagnostic.put("clientTicks", clientTicks);
        try {
            Path image = output.resolve("screenshots/critical-failure.png");
            require(!Files.exists(image), "Preserve an existing failure image");
            Class<?> gl = type("org.lwjgl.opengl.GL11");
            boolean attributes = false, pixelStore = false;
            try {
                call(gl, "glPushAttrib", 1048575);
                attributes = true;
                call(gl, "glPushClientAttrib", 1);
                pixelStore = true;
                Object message = call(
                    type("net.minecraft.util.ScreenShotHelper"),
                    "saveScreenshot|func_148259_a",
                    output.toFile(),
                    "critical-failure.png",
                    field(mc, "displayWidth|field_71443_c"),
                    field(mc, "displayHeight|field_71440_d"),
                    call(mc, "getFramebuffer|func_147110_a"));
                diagnostic.put("nativeScreenshotMessage", String.valueOf(message));
                diagnostic.put("screenshot", image.toString());
                diagnostic.put("screenshotSaved", Files.isRegularFile(image) && Files.size(image) > 0);
            } finally {
                if (pixelStore) call(gl, "glPopClientAttrib");
                if (attributes) call(gl, "glPopAttrib");
            }
        } catch (Throwable error) {
            diagnostic.put("screenshotError", unwrap(error).toString());
        }
        receipt.put("failureRenderDiagnostics", diagnostic);
        try {
            Path report = output.resolve("critical-failure-render-diagnostics.json");
            require(!Files.exists(report), "Preserve an existing render diagnostic");
            write(report, diagnostic);
        } catch (Throwable error) {
            receipt.put("failureRenderDiagnosticWriteError", unwrap(error).toString());
        }
    }

    private static Map<String, Object> entityPosition(Object entity) throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        if (entity == null) return result;
        result.put(
            "class",
            entity.getClass()
                .getName());
        result.put("dimension", field(entity, "dimension|field_71093_bK"));
        result.put(
            "position",
            Arrays.asList(
                field(entity, "posX|field_70165_t"),
                field(entity, "posY|field_70163_u"),
                field(entity, "posZ|field_70161_v")));
        result.put("yaw", field(entity, "rotationYaw|field_70177_z"));
        result.put("pitch", field(entity, "rotationPitch|field_70125_A"));
        return result;
    }

    /** Existing renderer lists only; neither invokes a renderer nor searches world tile entities. */
    private void tesrListsDiagnostic(Map<String, Object> result, Object anchor, Object clientWorld) {
        try {
            Object global = field(mc, "renderGlobal|field_71438_f");
            result.put(
                "nativeRegisteredTesrs",
                tesrListDiagnostic((Iterable<?>) field(global, "tileEntities|field_147598_a"), anchor, clientWorld));
        } catch (Throwable error) {
            result.put("nativeRegisteredTesrs", "NOT_OBSERVED: " + unwrap(error));
        }
        try {
            Object celeritas = call(
                type("com.gtnewhorizons.angelica.rendering.celeritas.CeleritasWorldRenderer"),
                "getInstanceOrNull");
            if (celeritas == null) result.put("angelicaLastFrameTesrs", "NOT_OBSERVED: no active Celeritas renderer");
            else {
                // 2.2.46 collects frameTEs in pass 0 and dispatches that exact list. This is a
                // last-frame observation, not proof of membership in every registered section.
                result.put(
                    "angelicaLastFrameTesrs",
                    tesrListDiagnostic((Iterable<?>) field(celeritas, "frameTEs"), anchor, clientWorld));
                result.put("angelicaRendererWorldMatchesClient", call(celeritas, "getWorld") == clientWorld);
            }
        } catch (Throwable error) {
            result.put("angelicaLastFrameTesrs", "NOT_OBSERVED: " + unwrap(error));
        }
        result.put(
            "angelicaGlobalSectionTesrs",
            "NOT_OBSERVED: no verified global registration-list accessor; last-frame dispatch list is reported separately");
    }

    private Map<String, Object> tesrListDiagnostic(Iterable<?> entries, Object anchor, Object clientWorld)
        throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        List<Map<String, Object>> matches = new ArrayList<Map<String, Object>>();
        int visited = 0;
        boolean actual = false;
        for (Object entry : entries) {
            if (++visited > 65536) {
                result.put("truncated", true);
                break;
            }
            if (entry == null) continue;
            int x = ((Number) field(entry, "xCoord|field_145851_c")).intValue();
            int y = ((Number) field(entry, "yCoord|field_145848_d")).intValue();
            int z = ((Number) field(entry, "zCoord|field_145849_e")).intValue();
            if (entry != anchor && entry != clientAnchor
                && entry != originalAnchor
                && (x != anchorX || y != anchorY || z != anchorZ)) continue;
            Map<String, Object> match = new LinkedHashMap<String, Object>();
            match.put(
                "class",
                entry.getClass()
                    .getName());
            match.put("identity", System.identityHashCode(entry));
            match.put("coordinates", Arrays.asList(x, y, z));
            match.put("isCurrentWorldAnchor", anchor != null && entry == anchor);
            match.put("isLastObservedAnchor", entry == clientAnchor);
            match.put("isOriginalAnchor", entry == originalAnchor);
            match.put("worldMatchesClient", call(entry, "getWorldObj|func_145831_w") == clientWorld);
            match.put("invalid", call(entry, "isInvalid|func_145837_r"));
            actual |= anchor != null && entry == anchor;
            matches.add(match);
        }
        result.put("entriesVisited", Math.min(visited, 65536));
        result.put("containsCurrentWorldAnchor", actual);
        result.put("matchingAnchors", matches);
        return result;
    }

    private static boolean clientChunkLoaded(Object mapping, int x, int z) throws Exception {
        long key = ((long) x & 4294967295L) | ((long) z & 4294967295L) << 32;
        return Boolean.TRUE.equals(call(mapping, "containsItem|func_76161_b", key));
    }

    /** Finite existing section bounds only. No voxel iteration, block matching or chunk requests. */
    private static void registrationDiagnostic(Map<String, Object> result, Object registration, Object mapping,
        Object clientWorld) throws Exception {
        Map<?, ?> coverage = (Map<?, ?>) field(registration, "groupChunks");
        Set<?> active = (Set<?>) field(registration, "activeGroups");
        List<String> missing = sortedStrings(coverage.keySet());
        missing.removeAll(sortedStrings(active));
        result.put("activeGroups", sortedStrings(active));
        result.put("expectedGroups", sortedStrings(coverage.keySet()));
        result.put("missingGroups", missing);
        result.put("activeGroupCount", active.size());
        result.put("expectedGroupCount", coverage.size());
        result.put("missingGroupCount", missing.size());
        result.put(
            "registrationWorldMatchesClient",
            ((java.lang.ref.Reference<?>) field(registration, "world")).get() == clientWorld);
        Map<String, Boolean> chunks = new LinkedHashMap<String, Boolean>();
        Map<String, Object> absentByGroup = new LinkedHashMap<String, Object>();
        int visited = 0;
        cachedSections: for (Map.Entry<?, ?> group : coverage.entrySet()) {
            Set<String> absent = new LinkedHashSet<String>();
            for (Object section : ((Map<?, ?>) group.getValue()).values()) {
                if (++visited > 16384) {
                    result.put("coverageDiagnosticTruncated", true);
                    break cachedSections;
                }
                int[] bounds = (int[]) section;
                int x = bounds[0] >> 4, z = bounds[2] >> 4;
                String key = x + "," + z;
                Boolean loaded = chunks.get(key);
                if (loaded == null) {
                    loaded = clientChunkLoaded(mapping, x, z);
                    chunks.put(key, loaded);
                }
                if (!loaded) absent.add(key);
            }
            if (!absent.isEmpty()) absentByGroup.put(String.valueOf(group.getKey()), new ArrayList<String>(absent));
        }
        result.put("cachedSectionBoundsVisited", visited);
        result.put("observedClientChunkPresence", chunks);
        result.put("missingClientChunksByGroup", absentByGroup);
    }

    private static List<String> sortedStrings(Iterable<?> values) {
        List<String> result = new ArrayList<String>();
        for (Object value : values) result.add(String.valueOf(value));
        Collections.sort(result);
        return result;
    }

    private void shot(String name) {
        hooks.screenshot(name);
        shotUntil = clientTicks + 4;
    }

    private static Map<String, Long> counters() throws Exception {
        Map<String, Long> result = new LinkedHashMap<String, Long>();
        for (String name : Arrays.asList(
            "frameStarts",
            "renderCalls",
            "meshCompiles",
            "displayListDraws",
            "nativeLightQueries",
            "particlesDrawn"))
            result.put(name, ((Number) field(type(CLIENT + "CriticalRenderMetrics"), name)).longValue());
        return result;
    }

    private static Map<String, Long> delta(Map<String, Long> before, Map<String, Long> after) {
        Map<String, Long> result = new LinkedHashMap<String, Long>();
        for (String key : before.keySet()) result.put(key, after.get(key) - before.get(key));
        return result;
    }

    private Map<String, Object> poses() throws Exception {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        if (renderer == null || clientAnchor == null) return result;
        Map<?, ?> sampled = (Map<?, ?>) field(renderer, "groupMatrices");
        Object visual = call(clientAnchor, "getVisualState");
        String[] methods = { "visualMachineSlug", "visualBaseSlug", "visualLoomSlug" };
        String[] roles = { "machine", "base", "loom" };
        int authoredGroups = 0;
        for (int modelIndex = 0; modelIndex < methods.length; modelIndex++) {
            String slug = String.valueOf(call(type(COMMON + "CriticalGeometry"), methods[modelIndex], visual));
            JsonObject animations = (JsonObject) field(
                call(type(COMMON + "CriticalGeometry"), "getModel", slug),
                "animations");
            for (Map.Entry<String, com.google.gson.JsonElement> entry : animations.entrySet()) {
                require(++authoredGroups <= 512, "Bounded authored group observation required");
                if (!Boolean.TRUE.equals(call(type(COMMON + "CriticalGeometry"), "isDynamic", slug, entry.getKey())))
                    continue;
                // Observe only an actual production cache entry. An idle identity shortcut has no
                // entry; never manufacture an identity matrix or call the animation sampler here.
                Object cached = sampled.get(
                    entry.getValue()
                        .getAsJsonObject());
                Map<String, Object> pose = new LinkedHashMap<String, Object>();
                pose.put("role", roles[modelIndex]);
                pose.put("model", slug);
                pose.put("group", entry.getKey());
                pose.put("sampled", cached != null);
                if (cached != null) {
                    pose.put("phase", field(cached, "phase"));
                    pose.put("seconds", field(cached, "seconds"));
                    pose.put("mode", field(cached, "mode"));
                    pose.put("matrix", ((double[]) field(cached, "matrix")).clone());
                }
                result.put(slug + ':' + entry.getKey(), pose);
            }
        }
        result.put("drawCountAtObservation", counters().get("displayListDraws"));
        if (clientAnchor != null) {
            Object context = ((Map<?, ?>) field(renderer, "motionClocks")).get(clientAnchor);
            if (context != null) {
                result.put("integratedFrameSnapshots", call(context, "frames"));
                result.put("integratedSeconds", call(context, "seconds"));
            }
        }
        return result;
    }

    private List<Object> buffers() throws Exception {
        List<Object> result = new ArrayList<Object>();
        if (renderer == null) return result;
        Map<?, ?> models = (Map<?, ?>) field(field(renderer, "nativeMeshes"), "models");
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        for (Object model : models.values())
            for (Object mesh : (List<?>) model) for (String layer : Arrays.asList("albedo", "emission")) {
                Object vbo = buffer(field(mesh, layer));
                if (vbo != null && visited.add(vbo)) result.add(vbo);
            }
        return result;
    }

    private Map<String, Long> mainBufferStats(String slug) throws Exception {
        Map<String, Long> result = new LinkedHashMap<String, Long>();
        Object model = ((Map<?, ?>) field(field(renderer, "nativeMeshes"), "models")).get(slug);
        Set<Object> visited = Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>());
        long layers = 0, vertices = 0;
        if (model != null) for (Object mesh : (List<?>) model) {
            if (!String.valueOf(field(mesh, "visibilityKey"))
                .startsWith(slug + ':')) continue;
            for (String layer : Arrays.asList("albedo", "emission")) {
                Object vbo = buffer(field(mesh, layer));
                if (vbo == null || ((Number) call(vbo, "getId")).intValue() <= 0) continue;
                long count = ((Number) call(vbo, "getVertexCount")).longValue();
                if (count <= 0) continue;
                layers++;
                if (visited.add(vbo)) vertices += count;
            }
        }
        result.put("liveVboCount", (long) visited.size());
        result.put("uploadedLayers", layers);
        result.put("vertexCount", vertices);
        return result;
    }

    private Object buffer(Object handle) throws Exception {
        if (handle == null) return null;
        Object lease = field(handle, "captureLease");
        if (lease != null) {
            Object shared = field(lease, "shared");
            if (shared != null) handle = field(shared, "mesh");
        }
        Object vao = field(handle, "mesh");
        return vao == null ? null : call(vao, "getVBO");
    }

    private boolean allDeleted(List<Object> buffers) throws Exception {
        require(!buffers.isEmpty(), "No uploaded VBOs before reload");
        for (Object buffer : buffers) if (((Number) call(buffer, "getId")).intValue() >= 0) return false;
        return true;
    }

    public void serverStopping(Object server) {
        if (!cleaned) cancel(new IllegalStateException("Server stopped before fixture cleanup"));
        try {
            cleanup(server);
        } catch (Throwable cause) {
            if (failure == null) failure = unwrap(cause);
        }
    }

    private void cleanup(Object server) throws Exception {
        if (cleaned) return;
        Object runtime = field(type(LAB + "TestLabRuntime"), "INSTANCE");
        if (Boolean.TRUE.equals(call(runtime, "busy"))) call(runtime, "stop", "Owned critical visual profile cleanup");
        wantRunning = false;
        if (state != null && owner != null) call(state, "setProductionEnabled", owner, false);
        if (nativeTask != null && world != null) call(nativeTask, "stop", world);
        appliedRunning = false;
        if (state != null) publishServer();
        if (actor != null && world != null) {
            call(
                type(LAB + "TestLabCommand"),
                "transfer",
                actor,
                call(server, "worldServerForDimension|func_71218_a", oldDimension),
                oldX,
                oldY,
                oldZ,
                oldYaw,
                oldPitch);
            returned = true;
        }
        for (Object ticket : tickets)
            call(type("net.minecraftforge.common.ForgeChunkManager"), "releaseTicket", ticket);
        tickets.clear();
        if (oldServerDistance >= 0) {
            call(
                call(server, "getConfigurationManager|func_71203_ab"),
                "setViewDistance|func_152611_a",
                oldServerDistance);
            oldServerDistance = -1;
        }
        cleaned = true;
    }

    private void finish() throws Exception {
        if (configured) {
            Object settings = field(mc, "gameSettings|field_71474_y");
            set(settings, "renderDistanceChunks|field_151451_c", oldDistance);
            set(settings, "limitFramerate|field_74350_i", oldCap);
            set(settings, "fovSetting|field_74334_X", oldFov);
            set(settings, "enableVsync|field_74352_v", oldVsync);
            call(settings, "sendSettingsToServer|func_82879_c");
            onRenderEnd(new RenderWork() {

                public void run() throws Exception {
                    call(type("com.gtnewhorizons.angelica.glsm.GLStateManager"), "setVSyncEnabled", oldVsync);
                    call(field(mc, "renderGlobal|field_71438_f"), "loadRenderers|func_72712_a");
                    configured = false;
                    receipt.put("renderSettingsRestored", true);
                }
            });
            return;
        }
        if (failure == null && (segments.size() != 3 || stage != 6))
            failure = new IllegalStateException("Incomplete profile/reload sequence");
        if (failure == null && exitBuffers != null) {
            require(allDeleted(exitBuffers), "Natural world exit retained critical VBO ownership");
            receipt.put("naturalWorldExitBuffersDeleted", true);
        }
        receipt.put("serverFinal", serverState);
        receipt.put("actorReturned", returned);
        receipt.put("cleanupPending", false);
        receipt.put("seenVboIds", seenVboIds);
        receipt.put("status", failure == null ? "PASS" : "FAIL");
        receipt.put("elapsedSeconds", (System.nanoTime() - started) / 1e9);
        if (failure != null) receipt.put("failure", failure.toString());
        write(output.resolve("critical-visual-profile.json"), receipt);
        finished = true;
        hooks.complete(receipt, failure);
    }

    private static void write(Path path, Object value) throws Exception {
        Files.write(
            path,
            new GsonBuilder().setPrettyPrinting()
                .create()
                .toJson(value)
                .getBytes(StandardCharsets.UTF_8));
    }

    private static String sha(Path path) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (java.io.InputStream in = Files.newInputStream(path)) {
            byte[] buffer = new byte[65536];
            for (int n; (n = in.read(buffer)) > 0;) digest.update(buffer, 0, n);
        }
        StringBuilder result = new StringBuilder();
        for (byte b : digest.digest()) result.append(String.format("%02x", b & 255));
        return result.toString();
    }

    private static double num(Object value) {
        return ((Number) value).doubleValue();
    }

    private static void require(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }

    private static Throwable unwrap(Throwable value) {
        while (value instanceof InvocationTargetException && value.getCause() != null) value = value.getCause();
        return value;
    }

    private static Class<?> type(String name) throws Exception {
        return Class.forName(name);
    }

    private static Object field(Object target, String aliases) throws Exception {
        for (String name : aliases.split("\\|"))
            for (Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass(); c
                != null; c = c.getSuperclass()) try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    return f.get(target instanceof Class ? null : target);
                } catch (NoSuchFieldException ignored) {}
        throw new NoSuchFieldException(aliases);
    }

    private static void set(Object target, String aliases, Object value) throws Exception {
        for (String name : aliases.split("\\|"))
            for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {}
        throw new NoSuchFieldException(aliases);
    }

    private static Object call(Object target, String aliases, Object... args) throws Exception {
        Class<?> root = target instanceof Class ? (Class<?>) target : target.getClass();
        for (Class<?> c = root; c != null; c = c.getSuperclass())
            for (Method m : c.getDeclaredMethods()) for (String name : aliases.split("\\|")) {
                if (!m.getName()
                    .equals(name) || m.getParameterTypes().length != args.length) continue;
                Class<?>[] ts = m.getParameterTypes();
                Object[] converted = args.clone();
                boolean fits = true;
                for (int i = 0; i < ts.length; i++) {
                    Object a = args[i];
                    if (a == null) {
                        if (ts[i].isPrimitive()) fits = false;
                    } else if (ts[i].isPrimitive() && a instanceof Number) {
                        Number n = (Number) a;
                        if (ts[i] == long.class) converted[i] = n.longValue();
                        else if (ts[i] == int.class) converted[i] = n.intValue();
                        else if (ts[i] == float.class) converted[i] = n.floatValue();
                        else if (ts[i] == double.class) converted[i] = n.doubleValue();
                        else if (ts[i] == short.class) converted[i] = n.shortValue();
                        else if (ts[i] == byte.class) converted[i] = n.byteValue();
                        else fits = false;
                    } else if (ts[i] == boolean.class && a instanceof Boolean) {} else
                        if (!ts[i].isInstance(a)) fits = false;
                }
                if (!fits) continue;
                m.setAccessible(true);
                return m.invoke(target instanceof Class ? null : target, converted);
            }
        throw new NoSuchMethodException(aliases + " on " + root);
    }
}
