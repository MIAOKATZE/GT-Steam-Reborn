// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.Minecraft;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.world.chunk.EmptyChunk;

import org.lwjgl.opengl.GL11;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnewhorizon.gtnhlib.client.renderer.vao.IVertexArrayObject;
import com.google.common.collect.ImmutableMap;
import com.miaokatze.gtsr.client.machinevisual.MachineVisualClient;
import com.miaokatze.gtsr.client.machinevisual.MachineVisualVisibility;
import com.miaokatze.gtsr.client.workeffects.WorkEffectRenderer;
import com.miaokatze.gtsr.common.machine.orecenter.CenterModule;
import com.miaokatze.gtsr.common.machine.orecenter.CenterStructure;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.common.machinevisual.VirtualStructureFrame;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Timed views use real RenderTick events. Screenshot readback is outside the sample windows. */
@SideOnly(Side.CLIENT)
final class CenterFrameProfile {

    private final Minecraft mc;
    private final Path receipts;
    private final Map<String, Object> report = new LinkedHashMap<>();
    private final long[] intervals = new long[8192], cpu = new long[8192];
    private int phase, samples, rendered, activeFrames;
    private long phaseAt, previousStart, frameStart, meshBuilds, meshReplays, submissions, bytes, requestedWork;
    private long dirtyRanges;
    private long fireboxFacesAtStart, idleFireboxFaces = -1;
    private String name, capture, deferredCrownFailure, deferredFireboxFailure;
    private MTEMineralIntegrationCenter center;
    private long cameraSequence;
    private final List<String> lifecycleFrames = new ArrayList<>();
    private List<IVertexArrayObject> beforeReload = Collections.emptyList(), beforeAway = Collections.emptyList();
    private int installedModules;
    private static final int TARGET_SLOT = 19;

    CenterFrameProfile(Minecraft mc, Path receipts) {
        this.mc = mc;
        this.receipts = receipts;
    }

    Map<String, Object> report() {
        return report;
    }

    boolean tick() {
        if (capture != null) return false;
        long now = System.nanoTime();
        if (phase == 0) {
            if (!Files.isRegularFile(receipts.resolve("frame-profile-ready.json"))
                || mc.thePlayer.posY < CenterGraphTcpFixture.Y + 86) return false;
            mc.gameSettings.enableVsync = false;
            mc.gameSettings.limitFramerate = 260;
            report.put("viewport", Arrays.asList(mc.displayWidth, mc.displayHeight));
            report.put("renderDistanceChunks", mc.gameSettings.renderDistanceChunks);
            report.put("renderer", GL11.glGetString(GL11.GL_RENDERER));
            report.put("limitFramerate", mc.gameSettings.limitFramerate);
            report.put("enableVsync", mc.gameSettings.enableVsync);
            Map<String, Object> backend = new LinkedHashMap<>();
            backend.put("vendor", GL11.glGetString(GL11.GL_VENDOR));
            backend.put("version", GL11.glGetString(GL11.GL_VERSION));
            backend.put("renderer", GL11.glGetString(GL11.GL_RENDERER));
            backend.put(
                "worldRendererClass",
                mc.renderGlobal.getClass()
                    .getName());
            backend.put("angelicaLoaded", cpw.mods.fml.common.Loader.isModLoaded("angelica"));
            report.put("backendInfo", backend);
            report.put(
                "timingBoundary",
                "observed frame interval and whole RenderTick event duration; includes other client work; not isolated GPU module time or an uncapped-FPS claim");
            report.put(
                "moduleMotion",
                "fixed transforms only; no animated module groups. Crown animation metrics are separate.");
            report.put(
                "moduleProbeBoundary",
                "read-only scene, held leases and nonempty live VBO facts plus original frames; no per-module draw-call counter");
            JsonObject layout = readJson("frame-profile-layout.json");
            requireRun(layout);
            installedModules = layout.get("installedModuleCount")
                .getAsInt();
            report.put("moduleLayout", new Gson().fromJson(layout, Map.class));
            phaseAt = now;
            phase = 1;
        } else if (phase == 1 && seconds(now, phaseAt, 3)) {
            begin("lookAway");
            phase = 2;
        } else if (phase == 2 && end(now, 4)) {
            begin("firstOverview");
            mc.thePlayer.rotationYaw = mc.thePlayer.prevRotationYaw = 0;
            phase = 3;
        } else if (phase == 3 && end(now, 3)) {
            begin("overviewIdle");
            phase = 4;
        } else if (phase == 4 && end(now, 4)) {
            capture = "overview";
            phase = 5;
        } else if (phase == 5) {
            signal("preset-camera-crown.json");
            phase = 6;
        } else if (phase == 6 && mc.thePlayer.posY < CenterGraphTcpFixture.Y + 70) {
            TileEntity tile = mc.theWorld
                .getTileEntity(CenterGraphTcpFixture.X, CenterGraphTcpFixture.Y, CenterGraphTcpFixture.Z);
            if (!(tile instanceof IGregTechTileEntity gt)
                || !(gt.getMetaTileEntity() instanceof MTEMineralIntegrationCenter machine)) return false;
            center = machine;
            phaseAt = now;
            phase = 7;
        } else if (phase == 7 && seconds(now, phaseAt, 3)) {
            begin("crownIdle");
            phase = 8;
        } else if (phase == 8 && end(now, 4)) {
            capture = "idle";
            phase = 9;
        } else if (phase == 9) {
            requestedWork = now;
            begin("firstAnimation");
            signal("frame-profile-start.json");
            phase = 10;
        } else if (phase == 10 && activeFrames != 0 && end(now, 4)) {
            begin("crownActive");
            phase = 11;
        } else if (phase == 11 && end(now, 8)) {
            capture = "active";
            phase = 12;
        } else if (phase == 12) {
            camera("modules");
            phase = 13;
        } else if (phase == 13) {
            Probe probe = probe();
            if (!await(atCamera("modules") && probe.ready(installedModules), now, "module close view", probe))
                return false;
            report.put("modulesBeforeReload", probe.facts);
            report.put("targetModulePaletteIcons", paletteIcons());
            begin("moduleNearView");
            phase = 14;
        } else if (phase == 14 && end(now, 4)) {
            capture = "modules";
            phase = 15;
        } else if (phase == 15) {
            beforeReload = probe().buffers;
            mc.refreshResources();
            report.put("resourceReloadReleasedOldVbos", released(beforeReload));
            CenterGraphTcpFixture.require(released(beforeReload), "Resource reload retained a module VBO");
            phaseAt = System.nanoTime();
            phase = 16;
        } else if (phase == 16) {
            Probe probe = probe();
            if (!await(probe.ready(installedModules), now, "module resources after atlas reload", probe)) return false;
            report.put("modulesAfterResourceReload", probe.facts);
            report.put("targetModulePaletteIconsAfterResourceReload", paletteIcons());
            begin("moduleAfterResourceReload");
            phase = 17;
        } else if (phase == 17 && end(now, 4)) {
            capture = "module-resource-reload";
            phase = 18;
        } else if (phase == 18) {
            camera("remote");
            phase = 19;
        } else if (phase == 19) {
            Probe probe = probe();
            if (!await(
                atCamera("remote") && !providerMember(CenterGraphTcpFixture.X >> 4, CenterGraphTcpFixture.Z >> 4)
                    && targetProviderMember()
                    && probe.ready(installedModules),
                now,
                "remote modules without client owner chunk",
                probe)) return false;
            report.put("remoteModulesWithoutOwnerChunk", probe.facts);
            center = null;
            begin("moduleRemoteWithoutOwner");
            phase = 20;
        } else if (phase == 20 && end(now, 4)) {
            capture = "module-remote";
            phase = 21;
        } else if (phase == 21) {
            beforeAway = probe().buffers;
            camera("away");
            phase = 22;
        } else if (phase == 22) {
            Probe probe = probe();
            boolean unloaded = !providerMember(CenterGraphTcpFixture.X >> 4, CenterGraphTcpFixture.Z >> 4)
                && !targetProviderMember();
            if (!await(
                atCamera("away") && unloaded && probe.scenes == 0 && probe.cacheEntries == 0 && released(beforeAway),
                now,
                "client provider unload, descriptor unsubscription and VBO release",
                probe)) return false;
            report.put("farUnsubscribed", probe.facts);
            report.put("farReleasedOldVbos", released(beforeAway));
            begin("farViewUnsubscribed");
            phase = 23;
        } else if (phase == 23 && end(now, 3)) {
            capture = "module-away";
            phase = 24;
        } else if (phase == 24) {
            camera("modules");
            phase = 25;
        } else if (phase == 25) {
            Probe probe = probe();
            if (!await(
                atCamera("modules") && targetProviderMember() && probe.ready(installedModules),
                now,
                "descriptors and GPU meshes after returning",
                probe)) return false;
            report.put("modulesAfterReturn", probe.facts);
            TileEntity restoredTile = mc.theWorld
                .getTileEntity(CenterGraphTcpFixture.X, CenterGraphTcpFixture.Y, CenterGraphTcpFixture.Z);
            if (restoredTile instanceof IGregTechTileEntity gt
                && gt.getMetaTileEntity() instanceof MTEMineralIntegrationCenter restored) center = restored;
            begin("moduleAfterReturn");
            phase = 26;
        } else if (phase == 26 && end(now, 4)) {
            capture = "module-return";
            phase = 27;
        } else if (phase == 27) {
            report.put("lifecycleFrames", lifecycleFrames);
            report.put("moduleLifecycleComplete", true);
            report.put(
                "reconnection",
                "not exercised by this profile; separate business restart checks do not prove client reconnect rendering");
            signal("frame-profile-finish.json");
            phase = 28;
        }
        if (phase == 28 && Files.isRegularFile(receipts.resolve("server-checks.json"))) {
            // Preserve the original crown gate, but allow every independent module stage and the
            // server workload to finish before the client writes its final FAIL receipt.
            CenterGraphTcpFixture.require(deferredCrownFailure == null, deferredCrownFailure);
            CenterGraphTcpFixture.require(deferredFireboxFailure == null, deferredFireboxFailure);
            return true;
        }
        return false;
    }

    private void signal(String file) {
        CenterGraphTcpFixture.write(receipts, file, Collections.emptyMap());
    }

    void renderStart() {
        if (name == null) return;
        frameStart = System.nanoTime();
        if (previousStart != 0 && samples < intervals.length) intervals[samples++] = frameStart - previousStart;
        previousStart = frameStart;
    }

    void renderEnd() throws Exception {
        if (name != null && rendered < cpu.length && frameStart != 0) {
            long now = System.nanoTime();
            cpu[rendered++] = now - frameStart;
            frameStart = 0;
            if (center != null && MachineVisualClient.isAnimating(center)
                && (MachineVisualClient.safeGroupMask(center) & MachineVisualClient.uploadedGroupMask(center)) != 0) {
                activeFrames++;
                if (phase == 10 && !report.containsKey("firstAnimatedFrameMs")
                    && MachineVisualClient.motionMeshReplays > meshReplays) {
                    report.put("firstAnimatedFrameMs", (now - requestedWork) / 1_000_000.0);
                }
            }
        }
        if (capture == null) return;
        String file = "native-frame-" + capture + ".png";
        ScreenShotHelper
            .saveScreenshot(receipts.toFile(), file, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        Files.move(
            receipts.resolve("screenshots")
                .resolve(file),
            receipts.resolve(file));
        lifecycleFrames.add(file);
        capture = null;
    }

    private void begin(String window) {
        name = window;
        samples = rendered = activeFrames = 0;
        previousStart = frameStart = 0;
        phaseAt = System.nanoTime();
        meshBuilds = MachineVisualClient.motionMeshCompiles;
        meshReplays = MachineVisualClient.motionMeshReplays;
        submissions = MachineVisualClient.motionSubmissions;
        bytes = MachineVisualClient.motionSubmittedBytes;
        dirtyRanges = MachineVisualVisibility.motionDirtyRanges;
        if ("crownIdle".equals(window) || "crownActive".equals(window)) fireboxFacesAtStart = fireboxFaces();
    }

    private boolean end(long now, int duration) {
        if (!seconds(now, phaseAt, duration)) return false;
        CenterGraphTcpFixture.require(samples >= 20, "Too few native frame intervals for " + name);
        boolean active = "crownActive".equals(name);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("frames", rendered);
        data.put("activeFrames", activeFrames);
        data.put(
            "fps",
            samples * 1.0e9
                / Arrays.stream(intervals, 0, samples)
                    .sum());
        data.put("intervalMs", distribution(intervals, samples));
        data.put("renderEventMs", distribution(cpu, rendered));
        data.put("meshCompiles", MachineVisualClient.motionMeshCompiles - meshBuilds);
        data.put("meshReplays", MachineVisualClient.motionMeshReplays - meshReplays);
        data.put("meshSubmissions", MachineVisualClient.motionSubmissions - submissions);
        data.put("meshSubmittedBytes", MachineVisualClient.motionSubmittedBytes - bytes);
        data.put("renderInvalidations", MachineVisualVisibility.motionDirtyRanges - dirtyRanges);
        Map<String, Object> crown = new LinkedHashMap<>();
        crown.put("activeFrames", activeFrames);
        crown.put("meshCompiles", MachineVisualClient.motionMeshCompiles - meshBuilds);
        crown.put("meshReplays", MachineVisualClient.motionMeshReplays - meshReplays);
        crown.put("meshSubmissions", MachineVisualClient.motionSubmissions - submissions);
        crown.put("meshSubmittedBytes", MachineVisualClient.motionSubmittedBytes - bytes);
        data.put("crownOnly", crown);
        data.put("motionMetricScope", "flat legacy motion counters above and crownOnly concern the top crown only");
        data.put("virtualModulesAtWindowEnd", probe().facts);
        if ("crownIdle".equals(name)) {
            idleFireboxFaces = fireboxFaces() - fireboxFacesAtStart;
            data.put("fireboxFaces", idleFireboxFaces);
        } else if (active) {
            long activeFireboxFaces = fireboxFaces() - fireboxFacesAtStart;
            data.put("fireboxFaces", activeFireboxFaces);
            boolean gate = Boolean.getBoolean(CenterGraphTcpFixture.PREFIX + "requireFireboxRender");
            boolean passed = idleFireboxFaces == 0 && activeFireboxFaces > 0;
            report.put(
                "fireboxRenderCheck",
                ImmutableMap.of(
                    "status", passed ? "PASS" : "FAIL",
                    "required", gate,
                    "idleFaces", idleFireboxFaces,
                    "activeFaces", activeFireboxFaces));
            if (gate && !passed) deferredFireboxFailure = "Core tower firebox faces: expected idle=0, active>0, got "
                + idleFireboxFaces + " and " + activeFireboxFaces;
        }
        report.put(name, data);
        name = null;
        if (active) {
            boolean activePass = activeFrames >= rendered * .80;
            long replayDelta = MachineVisualClient.motionMeshReplays - meshReplays;
            boolean replayPass = replayDelta > 0;
            Map<String, Object> check = new LinkedHashMap<>();
            check.put("status", activePass && replayPass ? "PASS" : "FAIL");
            check.put("activeFrameThreshold", .80);
            check.put("activeFrames", activeFrames);
            check.put("renderedFrames", rendered);
            check.put("activeFrameRatio", rendered == 0 ? 0 : (double) activeFrames / rendered);
            check.put("activeFrameCondition", activePass);
            check.put("requiredMeshReplaysGreaterThanZero", true);
            check.put("meshReplays", replayDelta);
            check.put("meshReplayCondition", replayPass);
            check.put("failureDeferredUntilModuleLifecycleComplete", !(activePass && replayPass));
            report.put("crownActiveCheck", check);
            if (!(activePass && replayPass))
                deferredCrownFailure = "Active sample did not mostly render the native cached crown: " + activeFrames
                    + "/"
                    + rendered
                    + "; threshold=0.80; meshReplays="
                    + replayDelta
                    + "; independent module lifecycle evidence completed before final failure";
        }
        return true;
    }

    private static long fireboxFaces() {
        return ((Number) field(WorkEffectRenderer.class, "renderedFaces")).longValue();
    }

    private JsonObject readJson(String file) {
        try {
            return new JsonParser()
                .parse(new String(Files.readAllBytes(receipts.resolve(file)), StandardCharsets.UTF_8))
                .getAsJsonObject();
        } catch (java.io.IOException failure) {
            throw new IllegalStateException("Missing profile receipt " + file, failure);
        }
    }

    private void requireRun(JsonObject value) {
        CenterGraphTcpFixture.require(
            System.getProperty(CenterGraphTcpFixture.PREFIX + "run")
                .equals(
                    value.get("runId")
                        .getAsString()),
            "Profile receipt belongs to another run");
    }

    private void camera(String view) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("runId", System.getProperty(CenterGraphTcpFixture.PREFIX + "run"));
        request.put("sequence", ++cameraSequence);
        request.put("view", view);
        CenterGraphTcpFixture.write(receipts, "frame-profile-camera.json", request);
        phaseAt = System.nanoTime();
    }

    private boolean atCamera(String view) {
        if (!Files.isRegularFile(receipts.resolve("frame-profile-camera-ack.json"))) return false;
        JsonObject receipt = readJson("frame-profile-camera-ack.json");
        requireRun(receipt);
        if (receipt.get("sequence")
            .getAsLong() != cameraSequence
            || !view.equals(
                receipt.get("view")
                    .getAsString()))
            return false;
        double[] position = TestLabCenterPresetLoad.profileCamera(view);
        double dx = mc.thePlayer.posX - position[0], dy = mc.thePlayer.posY - position[1],
            dz = mc.thePlayer.posZ - position[2];
        return dx * dx + dy * dy + dz * dz < 4;
    }

    private boolean await(boolean condition, long now, String expected, Probe probe) {
        if (condition) return true;
        CenterGraphTcpFixture
            .require(!seconds(now, phaseAt, 45), "Timed out waiting for " + expected + ": " + probe.facts);
        return false;
    }

    private boolean providerMember(int x, int z) {
        // On old clients chunkExists can return true for the blank fallback. provideChunk performs no client IO.
        return !(mc.theWorld.getChunkProvider()
            .provideChunk(x, z) instanceof EmptyChunk);
    }

    private boolean targetProviderMember() {
        return providerMember((CenterGraphTcpFixture.X + 46) >> 4, (CenterGraphTcpFixture.Z - 30) >> 4);
    }

    private static Object field(Object target, String name) {
        Class<?> type = target instanceof Class<?>cls ? cls : target.getClass();
        for (Class<?> at = type; at != null; at = at.getSuperclass()) try {
            Field field = at.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(target instanceof Class<?> ? null : target);
        } catch (NoSuchFieldException missing) {
            // Walk the native lease/wrapper hierarchy only, never world tiles or structure voxels.
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Cannot inspect module GPU ownership", failure);
        }
        throw new IllegalStateException("Missing profile field " + type.getName() + "." + name);
    }

    private static IVertexArrayObject buffer(Object lease) {
        for (int depth = 0; lease != null && depth < 8; depth++) {
            Object shared = field(lease, "shared");
            if (shared == null) return null;
            Object mesh = field(shared, "mesh");
            IVertexArrayObject uploaded = (IVertexArrayObject) field(mesh, "mesh");
            if (uploaded != null) return uploaded;
            lease = field(mesh, "captureLease");
        }
        return null;
    }

    private Probe probe() {
        try {
            Class<?> client = Class.forName("com.miaokatze.gtsr.client.machinevisual.VirtualStructureClient");
            Class<?> renderer = Class.forName("com.miaokatze.gtsr.client.machinevisual.CenterModuleRenderer");
            Object instance = field(client, "INSTANCE");
            Map<?, ?> entries = (Map<?, ?>) field(instance, "entries");
            Map<?, ?> cache = (Map<?, ?>) field(field(renderer, "CACHE"), "meshes");
            Probe result = new Probe();
            result.cacheEntries = cache.size();
            Set<IVertexArrayObject> unique = Collections.newSetFromMap(new IdentityHashMap<>());
            List<Integer> gpuSlots = new ArrayList<>();
            long vertices = 0;
            int installedParts = 0, leases = 0;
            for (Object entry : entries.values()) {
                VirtualStructureFrame frame = (VirtualStructureFrame) field(entry, "frame");
                if (frame.x != CenterGraphTcpFixture.X || frame.y != CenterGraphTcpFixture.Y
                    || frame.z != CenterGraphTcpFixture.Z) continue;
                result.scenes++;
                Object centerRenderer = field(entry, "center");
                if (centerRenderer == null) continue;
                Object[] parts = (Object[]) field(centerRenderer, "parts");
                for (int slot = 0; slot < parts.length; slot++) {
                    if (parts[slot] == null) continue;
                    installedParts++;
                    boolean nonempty = false;
                    Object[] layers = (Object[]) field(parts[slot], "meshes");
                    for (Object lease : layers) if (lease != null) {
                        leases++;
                        if (slot == TARGET_SLOT) result.targetLayers++;
                        IVertexArrayObject vao = buffer(lease);
                        if (vao == null || vao.getVBO()
                            .getId() <= 0
                            || vao.getVBO()
                                .getVertexCount() <= 0)
                            continue;
                        nonempty = true;
                        if (unique.add(vao)) {
                            result.buffers.add(vao);
                            vertices += vao.getVBO()
                                .getVertexCount();
                        }
                    }
                    if (nonempty) gpuSlots.add(slot);
                }
            }
            result.parts = installedParts;
            result.targetNonempty = gpuSlots.contains(TARGET_SLOT);
            result.facts.put("sceneCountForOwner", result.scenes);
            result.facts.put("installedParts", installedParts);
            result.facts.put("heldLayerLeases", leases);
            result.facts.put("nonemptyGpuModuleSlotsZeroBased", gpuSlots);
            result.facts.put("uniqueLiveVbos", unique.size());
            result.facts.put("uniqueHeldVertexCount", vertices);
            result.facts.put("moduleCacheEntries", result.cacheEntries);
            result.facts.put("targetSlotZeroBased", TARGET_SLOT);
            result.facts.put("targetHeldLayers", result.targetLayers);
            result.facts.put(
                "ownerClientProviderMember",
                providerMember(CenterGraphTcpFixture.X >> 4, CenterGraphTcpFixture.Z >> 4));
            result.facts.put("targetModuleClientProviderMember", targetProviderMember());
            result.facts.put(
                "clientControllerTilePresent",
                mc.theWorld.getTileEntity(CenterGraphTcpFixture.X, CenterGraphTcpFixture.Y, CenterGraphTcpFixture.Z)
                    != null);
            result.facts.put("playerPosition", Arrays.asList(mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ));
            return result;
        } catch (ClassNotFoundException failure) {
            throw new IllegalStateException("Virtual module renderer is missing from the client", failure);
        }
    }

    private static boolean released(List<IVertexArrayObject> buffers) {
        return !buffers.isEmpty() && buffers.stream()
            .allMatch(
                buffer -> buffer.getVBO()
                    .getId() < 0);
    }

    private static final class Probe {

        final Map<String, Object> facts = new LinkedHashMap<>();
        final List<IVertexArrayObject> buffers = new ArrayList<>();
        int scenes, parts, targetLayers, cacheEntries;
        boolean targetNonempty;

        boolean ready(int expected) {
            return scenes == 1 && parts == expected && targetLayers == 4 && targetNonempty;
        }
    }

    private static List<Map<String, Object>> paletteIcons() {
        CenterStructure.ModuleTemplate template = CenterStructure
            .moduleTemplate(TARGET_SLOT, CenterModule.THERMAL_CENTRIFUGE.ordinal(), 3);
        Map<String, Map<String, Object>> palette = new LinkedHashMap<>();
        for (int i = 0; i < template.count(); i++) {
            net.minecraft.block.Block block = template.block(i);
            int meta = template.meta(i);
            String key = net.minecraft.block.Block.blockRegistry.getNameForObject(block) + ":" + meta;
            if (palette.containsKey(key)) continue;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("blockMeta", key);
            item.put("renderType", block.getRenderType());
            List<String> icons = new ArrayList<>();
            List<Integer> missingFaces = new ArrayList<>();
            for (int side = 0; side < 6; side++) {
                net.minecraft.util.IIcon icon = block.getIcon(side, meta);
                icons.add(icon == null ? "null" : icon.getIconName());
                if (icon == null || icon.getIconName()
                    .contains("missingno")) missingFaces.add(side);
            }
            item.put("nativeBlockIcons", icons);
            item.put("missingIconFaces", missingFaces);
            palette.put(key, item);
        }
        return new ArrayList<>(palette.values());
    }

    private static boolean seconds(long now, long start, int seconds) {
        return now - start >= TimeUnit.SECONDS.toNanos(seconds);
    }

    private static Map<String, Double> distribution(long[] data, int size) {
        Arrays.sort(data, 0, size);
        Map<String, Double> result = new LinkedHashMap<>();
        result.put("p50", data[(size - 1) / 2] / 1_000_000.0);
        result.put("p95", data[(int) Math.ceil(size * .95) - 1] / 1_000_000.0);
        result.put("p99", data[(int) Math.ceil(size * .99) - 1] / 1_000_000.0);
        result.put("max", data[size - 1] / 1_000_000.0);
        return result;
    }
}
