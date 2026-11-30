// SPDX-License-Identifier: AGPL-3.0-only
package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import net.minecraftforge.client.event.GuiScreenEvent;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Explicit owned-client test. Natural inventory/NEI hover; synthetic in-process input only. */
public final class SolarNativeTooltipFixture {

    public static final String SCRIPT = "gtsr-native-tooltip-table-v1";
    public static final String CHART_SCRIPT = "gtsr-native-tooltip-charts-v2";
    public static final String CENTER_SCRIPT = "gtsr-center-tooltip-v1";
    private final boolean chartScript, centerScript, centerRenderCheck;
    private boolean actionPending;
    private final Object[] targetStacks = new Object[4], originalSlots = new Object[4];
    private final List<String> targetEntries = new ArrayList<String>();
    private int targetIndex, savedSlots;

    public interface Hooks {

        void complete(Map<String, Object> receipt, Throwable failure);

        void screenshot(String name);
    }

    private final Hooks hooks;
    private final Path save, output;
    private final JsonArray cases;
    private final JsonObject expected;
    private final Map<String, Object> receipt = new LinkedHashMap<String, Object>();
    private final List<Map<String, Object>> captures = new ArrayList<Map<String, Object>>();
    private volatile Object serverActor, serverInventory, originalSlot, stack;
    private volatile boolean serverReady, serverRestored, cancel;
    private volatile Throwable failure;
    private Object mc, gui, originalItems, grid;
    private boolean opened, finished, configured, frameOwned, centerPreviewChecked;
    private int windowWidth = 2560, windowHeight = 1440;
    private int caseIndex = -1, settle, draws, oldScale, oldMouseX, oldMouseY, oldFrameCap;
    private boolean oldUnicode, oldPause, oldFontUnicode;
    private ByteBuffer originalKeys;
    private Map<String, Object> current;
    private JsonObject row;
    private int hoverX, hoverY, selectedPage, totalPages = 1;
    private boolean caseVerified, captureRequested, togglePending;
    private int solarMeta, effectStep;
    private Object ops, profile, originalOp;
    private final List<Map<String, Object>> keyChecks = new ArrayList<Map<String, Object>>();
    private long started = System.nanoTime();

    public SolarNativeTooltipFixture(Path plan, Hooks hooks) throws Exception {
        this.hooks = hooks;
        JsonObject doc = new JsonParser().parse(new String(Files.readAllBytes(plan), StandardCharsets.UTF_8))
            .getAsJsonObject();
        String script = doc.get("scriptOnly")
            .getAsString();
        centerScript = CENTER_SCRIPT.equals(script);
        centerRenderCheck = centerScript && doc.has("renderStructure")
            && doc.get("renderStructure")
                .getAsBoolean();
        chartScript = CHART_SCRIPT.equals(script);
        require(SCRIPT.equals(script) || chartScript || centerScript, "Wrong script identity");
        cases = doc.getAsJsonArray("cases");
        expected = doc.getAsJsonObject("expectedArtifacts");
        require(
            centerScript ? cases.size() == 9 : chartScript ? cases.size() >= 8 : cases.size() == 16,
            "Explicit native-tooltip case matrix required");
        if (centerScript) targetEntries.addAll(Arrays.asList("OreIntegrationCenter", "SpeedPackII", "ShellIII"));
        else if (chartScript) {
            Set<String> targets = new HashSet<String>();
            for (JsonElement entry : cases) targets.add(
                entry.getAsJsonObject()
                    .get("target")
                    .getAsString());
            require(
                targets.containsAll(Arrays.asList("CriticalSolar", "MegaSteamTurbineArray")) && new HashSet<String>(
                    Arrays.asList(
                        "CriticalSolar",
                        "MegaSteamTurbineArray",
                        "CrustMatterAggregator",
                        "SteamSingularityEntangler")).containsAll(targets),
                "Both original registered chart targets and only declared native targets required");
            for (String entry : Arrays
                .asList("CriticalSolar", "MegaSteamTurbineArray", "CrustMatterAggregator", "SteamSingularityEntangler"))
                if (targets.contains(entry)) targetEntries.add(entry);
        } else targetEntries.add("CriticalSolar");
        save = Paths.get(System.getProperty("miaotest.host.worldPath"))
            .toAbsolutePath()
            .normalize();
        output = Paths.get(System.getProperty("gtsr.uiqa.receipt"))
            .getParent();
        String run = System.getProperty("miaotest.host.runId");
        JsonObject marker = new JsonParser()
            .parse(new String(Files.readAllBytes(save.resolve(".miaotest-host-owner.json")), StandardCharsets.UTF_8))
            .getAsJsonObject();
        require(
            run.equals(
                marker.get("runId")
                    .getAsString()),
            "Owned world marker mismatch");
        receipt.put("scriptOnly", script);
        receipt.put("runId", run);
        receipt.put("captures", captures);
        receipt.put("keyChecks", keyChecks);
        receipt.put(
            "input",
            "Synthetic DrawScreen.Pre pointer plus temporary lwjgl3ify client mouse/keyboard snapshots; no OS input");
        receipt.put("cleanupPending", true);
        net.minecraftforge.common.MinecraftForge.EVENT_BUS.register(this);
    }

    public void cancel(Throwable cause) {
        while (cause instanceof InvocationTargetException && cause.getCause() != null) cause = cause.getCause();
        if (failure == null) failure = cause;
        cancel = true;
    }

    public boolean completeForExit() {
        return finished;
    }

    public void serverStopping(Object server) {
        if (!serverRestored) cancel(new IllegalStateException("Stopped before restoring actor slot"));
    }

    public void serverTick(Object server) {
        try {
            if (cancel) {
                if (serverInventory != null) {
                    for (int slot = 0; slot < savedSlots; slot++)
                        call(serverInventory, "setInventorySlotContents|func_70299_a", slot, originalSlots[slot]);
                    call(serverInventory, "markDirty|func_70296_d");
                }
                if (ops != null) {
                    if (originalOp == null) call(ops, "func_152684_c", profile);
                    else call(ops, "func_152687_a", originalOp);
                    ops = null;
                }
                serverRestored = true;
                return;
            }
            if (serverReady) return;
            List<?> actors = (List<?>) field(
                call(server, "getConfigurationManager|func_71203_ab"),
                "playerEntityList|field_72404_b");
            if (actors.isEmpty()) return;
            require(actors.size() == 1, "One owned native actor required");
            serverActor = actors.get(0);
            Object w = field(serverActor, "worldObj|field_70170_p");
            Path actual = ((java.io.File) call(
                call(w, "getSaveHandler|func_72860_G"),
                "getWorldDirectory|func_75765_b")).toPath()
                    .toAbsolutePath()
                    .normalize();
            require(save.equals(actual), "Refuse existing save");
            Map<String, Object> artifacts = new LinkedHashMap<String, Object>();
            Map<?, ?> mods = (Map<?, ?>) call(
                call(type("cpw.mods.fml.common.Loader"), "instance"),
                "getIndexedModList");
            for (String id : new String[] { "gtsr", "miaokatzecore" }) {
                Object mod = mods.get(id);
                Path jar = ((java.io.File) call(mod, "getSource")).toPath();
                String hash = sha(jar);
                require(
                    hash.equals(
                        expected.get(id)
                            .getAsString()),
                    "Loaded candidate mismatch " + id);
                Map<String, Object> a = new LinkedHashMap<String, Object>();
                a.put("path", jar.toString());
                a.put("sha256", hash);
                a.put("version", call(mod, "getVersion"));
                artifacts.put(id, a);
            }
            receipt.put("artifacts", artifacts);
            Object manager = call(server, "getConfigurationManager|func_71203_ab");
            ops = call(manager, "func_152603_m");
            profile = call(serverActor, "getGameProfile|func_146103_bH");
            originalOp = call(ops, "func_152683_b", profile);
            call(
                ops,
                "func_152687_a",
                type("net.minecraft.server.management.UserListOpsEntry")
                    .getConstructor(type("com.mojang.authlib.GameProfile"), int.class)
                    .newInstance(profile, 2));
            boolean op2 = Boolean.TRUE
                .equals(call(serverActor, "canCommandSenderUseCommand|func_70003_b", 2, "miaotest")),
                op4 = Boolean.TRUE.equals(call(serverActor, "canCommandSenderUseCommand|func_70003_b", 4, "miaotest"));
            require(op2 && !op4, "Control actor requires exact OP2");
            receipt.put("actorOp2", op2);
            receipt.put("actorOp4", op4);
            receipt.put("businessPermissionScope", "NOT_TESTED: visual read-only actor, no business operation");
            require(
                !Boolean.TRUE
                    .equals(field(field(serverActor, "capabilities|field_71075_bZ"), "isCreativeMode|field_75098_d")),
                "Survival actor");
            serverInventory = field(serverActor, "inventory|field_71071_by");
            for (int slot = 0; slot < targetEntries.size(); slot++) {
                originalSlots[slot] = call(serverInventory, "getStackInSlot|func_70301_a", slot);
                if (originalSlots[slot] != null) originalSlots[slot] = call(originalSlots[slot], "copy|func_77946_l");
                savedSlots = slot + 1;
                if (centerScript && slot > 0) {
                    Class<?> items = type("com.miaokatze.gtsr.common.items.CenterModuleItems");
                    targetStacks[slot] = slot == 1
                        ? call(
                            items,
                            "stack",
                            field(type("com.miaokatze.gtsr.common.machine.orecenter.CenterModule"), "SPEED"),
                            2)
                        : call(items, "shell", 3);
                } else {
                    targetStacks[slot] = call(
                        field(type("com.miaokatze.gtsr.common.api.enums.GTSRItemList"), targetEntries.get(slot)),
                        "get",
                        1L,
                        new Object[0]);
                    require(
                        call(type("gregtech.common.blocks.ItemMachines"), "getMetaTileEntity", targetStacks[slot])
                            != null,
                        "Registered GT machine " + targetEntries.get(slot));
                }
                call(serverInventory, "setInventorySlotContents|func_70299_a", slot, targetStacks[slot]);
            }
            stack = targetStacks[0];
            solarMeta = ((Number) call(stack, "getItemDamage|func_77960_j")).intValue();
            call(serverInventory, "markDirty|func_70296_d");
            serverReady = true;
        } catch (Throwable t) {
            cancel(t);
        }
    }

    public void clientTick(Object value) throws Exception {
        mc = value;
        if (finished) return;
        if (!opened) {
            require(field(mc, "theWorld|field_71441_e") == null, "Refuse existing world");
            Object gt = Enum.valueOf((Class) type("net.minecraft.world.WorldSettings$GameType"), "SURVIVAL");
            Object settings = type("net.minecraft.world.WorldSettings")
                .getConstructor(
                    long.class,
                    type("net.minecraft.world.WorldSettings$GameType"),
                    boolean.class,
                    boolean.class,
                    type("net.minecraft.world.WorldType"))
                .newInstance(
                    20261114L,
                    gt,
                    false,
                    false,
                    field(type("net.minecraft.world.WorldType"), "FLAT|field_77138_c"));
            call(
                mc,
                "launchIntegratedServer|func_71371_a",
                save.getFileName()
                    .toString(),
                "Owned native Tooltip",
                settings);
            opened = true;
            return;
        }
        if (cancel) {
            restoreFrame();
            if (!serverRestored) return;
            if (configured) {
                Object settings = field(mc, "gameSettings|field_71474_y");
                set(settings, "guiScale|field_74335_Z", oldScale);
                set(settings, "forceUnicodeFont|field_151455_aw", oldUnicode);
                set(settings, "pauseOnLostFocus|field_82881_y", oldPause);
                set(settings, "limitFramerate|field_74350_i", oldFrameCap);
                call(field(mc, "fontRenderer|field_71466_p"), "setUnicodeFlag|func_78264_a", oldFontUnicode);
                if (originalItems != null) call(type("codechicken.nei.ItemPanel"), "updateItemList", originalItems);
            }
            receipt.put("slotRestored", serverRestored);
            receipt.put("clientSettingsRestored", true);
            receipt.put("cleanupPending", false);
            if (failure != null) {
                receipt.put("failure", failure.toString());
                List<String> trace = new ArrayList<String>();
                for (StackTraceElement at : failure.getStackTrace()) trace.add(at.toString());
                receipt.put("stack", trace);
            }
            receipt.put(
                "status",
                failure == null && caseIndex == cases.size() && captures.size() >= cases.size() ? "PASS" : "FAIL");
            finished = true;
            Files.write(
                output.resolve("native-tooltip-table.json"),
                new GsonBuilder().setPrettyPrinting()
                    .create()
                    .toJson(receipt)
                    .getBytes(StandardCharsets.UTF_8));
            net.minecraftforge.common.MinecraftForge.EVENT_BUS.unregister(this);
            hooks.complete(receipt, failure);
            return;
        }
        if (System.nanoTime() - started > 800_000_000_000L) {
            cancel(new IllegalStateException("Bounded Tooltip deadline"));
            return;
        }
        if (!serverReady || field(mc, "thePlayer|field_71439_g") == null) return;
        Object player = field(mc, "thePlayer|field_71439_g");
        Object clientStack = call(
            field(player, "inventory|field_71071_by"),
            "getStackInSlot|func_70301_a",
            targetIndex);
        if (clientStack == null || ((Number) call(clientStack, "getItemDamage|func_77960_j")).intValue() != solarMeta)
            return;
        if (((Number) field(player, "ticksExisted|field_70173_aa")).intValue() < 80) return;
        if (centerScript && caseIndex == cases.size() && !centerPreviewChecked) {
            if (!verifyCenterPreview()) {
                if (++settle > 500) cancel(new IllegalStateException("NEI center structure scan did not complete"));
                return;
            }
            centerPreviewChecked = true;
            cancel = true;
            return;
        }
        if (!configured) {
            Object settings = field(mc, "gameSettings|field_71474_y"), font = field(mc, "fontRenderer|field_71466_p");
            oldScale = ((Number) field(settings, "guiScale|field_74335_Z")).intValue();
            oldUnicode = (Boolean) field(settings, "forceUnicodeFont|field_151455_aw");
            oldPause = (Boolean) field(settings, "pauseOnLostFocus|field_82881_y");
            oldFrameCap = ((Number) field(settings, "limitFramerate|field_74350_i")).intValue();
            oldFontUnicode = (Boolean) call(font, "getUnicodeFlag|func_82883_a");
            set(settings, "pauseOnLostFocus|field_82881_y", false);
            set(settings, "limitFramerate|field_74350_i", 30);
            Class<?> display = type("org.lwjglx.opengl.Display");
            require(!Boolean.TRUE.equals(call(display, "isFullscreen")), "Windowed private desktop");
            setWindowMode(2560, 1440);
            configured = true;
        }
        if (caseIndex < 0) {
            caseIndex = 0;
            prepare(player);
            return;
        }
        if (draws < 6) {
            if (++settle > 1000) cancel(new IllegalStateException("Natural hover timeout: " + row));
            return;
        }
        if (current != null && !captureRequested) {
            verifyCapture();
            captures.add(current);
            hooks.screenshot(
                row.get("id")
                    .getAsString() + "-p"
                    + selectedPage);
            captureRequested = true;
            return;
        }
        captureRequested = false;
        if (selectedPage + 1 < totalPages) {
            selectedPage++;
            draws = 0;
            current = new LinkedHashMap<String, Object>();
            current.put("case", row);
            call(type("com.slprime.chromatictooltips.TooltipHandler"), "nextTooltipPage");
            return;
        }
        if (!chartScript && !centerScript && caseIndex == 0 && effectStep < 2) {
            effectStep++;
            prepare(player);
            row.addProperty("id", effectStep == 1 ? "effects-off" : "effects-restored");
            togglePending = true;
            return;
        }
        require(caseVerified, "Case did not produce native table/structure proof");
        if (++caseIndex == cases.size()) {
            if (!centerScript) cancel = true;
            return;
        }
        prepare(player);
    }

    private boolean verifyCenterPreview() throws Exception {
        final String channel = "ore_center_sectors";
        Object meta = call(type("gregtech.common.blocks.ItemMachines"), "getMetaTileEntity", targetStacks[0]);
        Object data = call(type("blockrenderer6343.client.utils.ConstructableData"), "getTierData", meta);
        if (!Boolean.TRUE.equals(call(data, "hasTierData"))) return false;
        require(((Number) call(data, "getMaxTotalTier")).intValue() == 6, "NEI main slider must have six tiers");
        Object definition = ((Map<?, ?>) call(data, "getChannelDefinitions")).get(channel);
        require(
            definition != null && ((Number) call(definition, "getMinimumValue")).intValue() == 1
                && ((Number) call(definition, "getMaximumValue")).intValue() == 6,
            "NEI named sector bounds");
        Object handler = openStructurePreview(meta, targetStacks[0], data);
        Object renderer = field(handler, "renderer");
        Object world = field(renderer, "world");
        Map<?, ?> blocks = (Map<?, ?>) field(world, "blockMap");
        Map<?, ?> metadata = (Map<?, ?>) field(world, "blockMetaMap");
        int one = blocks.size();
        require(one > 10000, "NEI one-sector structure is populated");
        if (centerRenderCheck) receipt.put("neiOneSectorRendering", comparePreviewRendering(renderer, world));
        Object controller = field(handler, "MB_PLACE_POS");
        int towerX = ((Number) field(controller, "x")).intValue();
        int towerY = ((Number) field(controller, "y")).intValue() + 1;
        int towerZ = ((Number) field(controller, "z")).intValue();
        Class<?> gregTech = type("gregtech.api.GregTechAPI");
        Object casing1 = field(gregTech, "sBlockCasings1"), casing2 = field(gregTech, "sBlockCasings2"),
            casing4 = field(gregTech, "sBlockCasings4");
        Object[] casings = { casing1, casing2, casing2, casing4, casing4, casing4 };
        int[] casingMetas = { 10, 0, 1, 1, 2, 0 };
        for (int index = 0; index < casings.length; index++) {
            call(handler, "setTier", index + 1);
            require(call(world, "getBlock|func_147439_a", towerX, towerY, towerZ) == casings[index]
                && ((Number) call(world, "getBlockMetadata|func_72805_g", towerX, towerY, towerZ))
                    .intValue() == casingMetas[index],
                "NEI construction tier must place the exact material above the controller: " + (index + 1));
        }
        Map<?, ?> tungstenSteel = new LinkedHashMap<Object, Object>(blocks);
        Map<?, ?> tungstenSteelMetadata = new LinkedHashMap<Object, Object>(metadata);
        call(handler, "setTier", 9);
        require(tungstenSteel.equals(blocks) && tungstenSteelMetadata.equals(metadata),
            "NEI values above 6 must preserve the tungsten steel tower");
        call(handler, "setChannelTier", channel, 6, true);
        int six = blocks.size();
        require(
            six > 2 * one && ((Map<?, ?>) field(world, "tileMap")).size() >= 8,
            "NEI six-sector preview and controller/hatch tiles are populated");
        if (centerRenderCheck) {
            receipt.put("neiSixSectorRendering", comparePreviewRendering(renderer, world));
            call(handler, "setActiveLayer", 3);
            Object cache = field(renderer, "gtsr$previewCache");
            require(((Number) field(cache, "retainedInts")).intValue() == 0, "Layer selection must discard old slices");
            receipt.put("neiLayerRendering", comparePreviewRendering(renderer, world));
            Set<Object> frames = new HashSet<Object>();
            for (String key : Arrays.asList("neiOneSectorRendering", "neiSixSectorRendering", "neiLayerRendering"))
                frames.add(((Map<?, ?>) receipt.get(key)).get("frameCRC32"));
            require(frames.size() == 3, "Preview configurations must yield distinct images");
            Object solar = call(
                field(type("com.miaokatze.gtsr.common.api.enums.GTSRItemList"), "CriticalSolar"),
                "get",
                1L,
                new Object[0]);
            Object solarMeta = call(type("gregtech.common.blocks.ItemMachines"), "getMetaTileEntity", solar);
            Object solarData = call(type("blockrenderer6343.client.utils.ConstructableData"), "getTierData", solarMeta);
            Object solarRenderer = field(openStructurePreview(solarMeta, solar, solarData), "renderer");
            receipt.put("neiCriticalRendering", comparePreviewRendering(solarRenderer, field(solarRenderer, "world")));
        }
        receipt.put(
            "neiPreview",
            Arrays.asList("main:6", "sector:1..6", "clamped:9→6", "oneBlocks:" + one, "sixBlocks:" + six));
        return true;
    }

    private static Object openStructurePreview(Object meta, Object stack, Object data) throws Exception {
        Object handler = type("blockrenderer6343.integration.gregtech.GTGuiMultiblockHandler").getConstructor()
            .newInstance();
        java.util.function.Consumer<Object> ignoreSlots = ignored -> {};
        call(handler, "setOnCandidateChanged", ignoreSlots);
        call(handler, "setOnIngredientChanged", ignoreSlots);
        call(handler, "loadMultiblock", meta, stack, data);
        return handler;
    }

    private static Map<String, Object> comparePreviewRendering(Object renderer, Object world) throws Exception {
        final String marker = "gtsr$structurePreview";
        require(Boolean.TRUE.equals(field(world, marker)), "Machine must mark the shared preview world");
        long[] nativeNanos = new long[5], cachedNanos = new long[5];
        long nativeFrame, cachedFrame;
        set(world, marker, false);
        try {
            renderPreview(renderer);
            for (int i = 0; i < nativeNanos.length; i++) nativeNanos[i] = renderPreview(renderer);
            nativeFrame = previewPixels(renderer);
        } finally {
            set(world, marker, true);
        }
        long cold = renderPreview(renderer);
        renderPreview(renderer);
        for (int i = 0; i < cachedNanos.length; i++) cachedNanos[i] = renderPreview(renderer);
        cachedFrame = previewPixels(renderer);
        Object cache = field(renderer, "gtsr$previewCache");
        int retained = ((Number) field(cache, "retainedInts")).intValue();
        require(retained > 0 && retained <= 16_777_216, "Renderer must retain bounded geometry slices");
        require(
            nativeFrame == cachedFrame,
            "Native and cached preview framebuffer mismatch: " + nativeFrame + " vs " + cachedFrame);
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("nativeNanos", nativeNanos);
        result.put("cachedNanos", cachedNanos);
        result.put("firstCachedFrameNanos", cold);
        result.put("retainedVertexInts", retained);
        result.put("frameCRC32", nativeFrame);
        return result;
    }

    private static long renderPreview(Object renderer) throws Exception {
        long begin = System.nanoTime();
        call(renderer, "render", 0, 0, 640, 480, -1, -1);
        return System.nanoTime() - begin;
    }

    private static long previewPixels(Object renderer) throws Exception {
        Object rect = field(renderer, "rect");
        int x = ((Number) field(rect, "x")).intValue(), y = ((Number) field(rect, "y")).intValue();
        int width = ((Number) field(rect, "z")).intValue(), height = ((Number) field(rect, "w")).intValue();
        ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 4);
        org.lwjgl.opengl.GL11.glReadPixels(
            x,
            y,
            width,
            height,
            org.lwjgl.opengl.GL11.GL_RGBA,
            org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE,
            pixels);
        require(org.lwjgl.opengl.GL11.glGetError() == 0, "Preview framebuffer GL error");
        int first = pixels.getInt(0);
        int i = Integer.BYTES;
        while (i < pixels.limit() && pixels.getInt(i) == first) i += Integer.BYTES;
        require(i < pixels.limit(), "Preview viewport must contain rendered detail");
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        crc.update(pixels);
        return crc.getValue();
    }

    private void prepare(Object player) throws Exception {
        row = new JsonParser().parse(
            cases.get(caseIndex)
                .toString())
            .getAsJsonObject();
        if (chartScript || centerScript) {
            targetIndex = targetEntries.indexOf(
                row.get("target")
                    .getAsString());
            require(targetIndex >= 0, "Declared native target");
            stack = targetStacks[targetIndex];
            solarMeta = ((Number) call(stack, "getItemDamage|func_77960_j")).intValue();
            actionPending = row.has("action");
        }
        draws = settle = 0;
        selectedPage = 0;
        captureRequested = false;
        totalPages = 1;
        caseVerified = false;
        current = new LinkedHashMap<String, Object>();
        current.put("case", row);
        Object settings = field(mc, "gameSettings|field_71474_y");
        set(
            settings,
            "guiScale|field_74335_Z",
            row.get("scale")
                .getAsInt());
        set(
            settings,
            "forceUnicodeFont|field_151455_aw",
            row.get("unicode")
                .getAsBoolean());
        call(
            field(mc, "fontRenderer|field_71466_p"),
            "setUnicodeFlag|func_78264_a",
            row.get("unicode")
                .getAsBoolean());
        int width = row.has("windowWidth") ? row.get("windowWidth").getAsInt() : 2560;
        int height = row.has("windowHeight") ? row.get("windowHeight").getAsInt() : 1440;
        if (width != windowWidth || height != windowHeight) setWindowMode(width, height);
        call(mc, "resize|func_71370_a", windowWidth, windowHeight);
        gui = type("net.minecraft.client.gui.inventory.GuiInventory")
            .getConstructor(type("net.minecraft.entity.player.EntityPlayer"))
            .newInstance(player);
        call(mc, "displayGuiScreen|func_147108_a", gui);
        Object panel = field(type("codechicken.nei.ItemPanels"), "itemPanel");
        grid = call(panel, "getGrid");
        if (originalItems == null) originalItems = new ArrayList<Object>((List<?>) call(panel, "getItems"));
        ArrayList<Object> one = new ArrayList<Object>();
        one.add(stack);
        call(type("codechicken.nei.ItemPanel"), "updateItemList", one);
        current.put("actualFontUnicode", call(field(mc, "fontRenderer|field_71466_p"), "getUnicodeFlag|func_82883_a"));
        current.put(
            "fontSampleWidth",
            call(field(mc, "fontRenderer|field_71466_p"), "getStringWidth|func_78256_a", "ABC 123 中"));
        current.put("preparedWindowWidth", call(type("org.lwjglx.opengl.Display"), "getWidth"));
        current.put("preparedWindowHeight", call(type("org.lwjglx.opengl.Display"), "getHeight"));
    }

    private void setWindowMode(int width, int height) throws Exception {
        call(
            type("org.lwjglx.opengl.Display"),
            "setDisplayMode",
            type("org.lwjglx.opengl.DisplayMode").getConstructor(int.class, int.class)
                .newInstance(width, height));
        windowWidth = width;
        windowHeight = height;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void before(GuiScreenEvent.DrawScreenEvent.Pre event) {
        if (cancel || gui == null || event.gui != gui || current == null) return;
        try {
            restoreFrame();
            int w = ((Number) field(gui, "width|field_146294_l")).intValue(),
                h = ((Number) field(gui, "height|field_146295_m")).intValue();
            if (row.get("context")
                .getAsString()
                .equals("nei")) {
                Object rect = call(grid, "getItemRect", 0);
                if (rect == null) return;
                hoverX = ((Number) field(rect, "x")).intValue() + 8;
                hoverY = ((Number) field(rect, "y")).intValue() + 8;
            } else {
                int left = ((Number) field(gui, "guiLeft|field_147003_i")).intValue(),
                    top = ((Number) field(gui, "guiTop|field_147009_r")).intValue();
                hoverX = left + 16 + targetIndex * 18;
                hoverY = top + 150;
            }
            set(event, "mouseX", hoverX);
            set(event, "mouseY", hoverY);
            Class<?> mouse = type("org.lwjglx.input.Mouse");
            oldMouseX = ((Number) field(mouse, "x")).intValue();
            oldMouseY = ((Number) field(mouse, "y")).intValue();
            set(mouse, "x", hoverX * windowWidth / w);
            set(mouse, "y", (h - hoverY - 1) * windowHeight / h);
            frameOwned = true;
            Class<?> kb = type("org.lwjglx.input.Keyboard");
            originalKeys = (ByteBuffer) field(kb, "sdlKeyPressedArray");
            ByteBuffer local = ByteBuffer.allocateDirect(originalKeys.capacity());
            for (int i = 0; i < originalKeys.capacity(); i++) local.put(i, originalKeys.get(i));
            int scan = ((Number) call(type("org.lwjglx.input.KeyCodes"), "lwjglToSdlScancode", 42)).intValue();
            local.put(
                scan,
                (byte) (row.get("shift")
                    .getAsBoolean() ? 1 : 0));
            set(kb, "sdlKeyPressedArray", local);
            Object hit = call(type("codechicken.nei.guihook.GuiContainerManager"), "getStackMouseOver", gui);
            if (hit != null) {
                require(
                    ((Number) call(hit, "getItemDamage|func_77960_j")).intValue() == solarMeta,
                    "Natural hit must match selected registered machine");
                current.put("hitItemMeta", solarMeta);
                current.put(
                    "hitContext",
                    row.get("context")
                        .getAsString());
            }
            current.put("guiWidth", w);
            current.put("guiHeight", h);
        } catch (Throwable t) {
            cancel(t);
        }
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void after(GuiScreenEvent.DrawScreenEvent.Post event) {
        if (event.gui == gui) try {
            if (actionPending && draws >= 2) {
                chartAction();
                actionPending = false;
                draws = 0;
            }
            if (togglePending && draws >= 2) {
                toggleEffect();
                togglePending = false;
                draws = 0;
            }
            restoreFrame();
        } catch (Throwable t) {
            cancel(t);
        }
    }

    @SubscribeEvent
    public void painted(cpw.mods.fml.common.eventhandler.Event event) {
        if (current == null || cancel
            || !event.getClass()
                .getName()
                .equals("com.slprime.chromatictooltips.event.RenderTooltipEvent"))
            return;
        try {
            Object context = field(event, "context"), item = call(context, "getItem");
            if (item == null) return;
            if (((Number) call(item, "getItemDamage|func_77960_j")).intValue() != solarMeta) return;
            Map<String, Object> box = new LinkedHashMap<String, Object>();
            box.put("x", field(event, "x"));
            box.put("y", field(event, "y"));
            box.put("width", field(event, "width"));
            box.put("height", field(event, "height"));
            box.put("scale", call(context, "getScaleFactor"));
            current.put("actualRenderEvent", box);
            int actual = ((Number) field(context, "currentPage")).intValue();
            if (actual != selectedPage) {
                for (int i = 0; i < 40 && actual != selectedPage; i++) {
                    call(
                        type("com.slprime.chromatictooltips.TooltipHandler"),
                        actual > selectedPage ? "previousTooltipPage" : "nextTooltipPage");
                    actual = ((Number) field(context, "currentPage")).intValue();
                }
                draws = 0;
                return;
            }
            Object active = call(context, "getActivePageComponent");
            List<String> texts = new ArrayList<String>();
            texts(active, texts);
            current.put("activeTexts", texts);
            List<String> allTexts = new ArrayList<String>();
            for (Object p : (List<?>) field(context, "pagedComponents")) texts(p, allTexts);
            current.put("allTexts", allTexts);
            List<String> classes = new ArrayList<String>();
            collect(active, classes);
            current.put("componentClasses", classes);
            List<?> pages = (List<?>) field(context, "pagedComponents");
            List<Object> layouts = new ArrayList<Object>();
            for (Object page : pages) tables(page, layouts);
            current.put("allTableLayouts", layouts);
            if (chartScript || centerScript) {
                List<Object> charts = new ArrayList<Object>(), guides = new ArrayList<Object>();
                for (Object page : pages) chartComponents(page, charts, guides);
                current.put("nativeCharts", charts);
                current.put("nativeGuides", guides);
                List<Object> displayOrder = new ArrayList<Object>();
                for (int page = 0; page < pages.size(); page++) displayOrder(pages.get(page), page, displayOrder);
                current.put("actualDisplayOrder", displayOrder);
                Object pageState = call(pageApi(), "forItem", item);
                current.put("tier", String.valueOf(call(pageState, "tier")));
                Object itemKey = call(type("com.miaokatze.miaokatzecore.api.tooltip.TooltipPages"), "identity", item);
                current.put("selectedChart", call(pageApi(), "selected", itemKey));
                if (row.has("chartId")) current.put(
                    "storedVariant",
                    call(
                        pageState,
                        "variant",
                        row.get("chartId")
                            .getAsString(),
                        row.get("variants")
                            .getAsInt()));
            }
            totalPages = pages.size();
            current.put("pages", ((List<?>) field(context, "pagedComponents")).size());
            current.put("actualPage", field(context, "currentPage"));
            current.put(
                "animationEnabled",
                call(
                    type("com.miaokatze.miaokatzecore.api.tooltip.TooltipPages"),
                    "animationEnabled",
                    call(type("com.miaokatze.miaokatzecore.api.tooltip.TooltipPages"), "identity", item)));
            Object shader = field(type("com.miaokatze.miaokatzecore.client.tooltip.art.SealShader"), "INSTANCE");
            current.put("sealShaderProgram", field(shader, "program"));
            current.put("sealShaderFailed", field(shader, "failed"));
            try {
                current.put("openGL30", field(call(type("org.lwjgl.opengl.GL"), "getCapabilities"), "OpenGL30"));
            } catch (ReflectiveOperationException unavailable) {
                current.put("openGL30", "DIAGNOSTIC_UNAVAILABLE: " + unavailable);
            }
            draws++;
        } catch (Throwable t) {
            cancel(t);
        }
    }

    private void tables(Object component, List<Object> layouts) throws Exception {
        if (component.getClass()
            .getName()
            .equals("com.miaokatze.miaokatzecore.client.tooltip.NativeTableComponent"))
            layouts.add(call(component, "layoutSnapshot"));
        try {
            Object children = call(component, "getComponents");
            if (children instanceof Iterable) for (Object child : (Iterable<?>) children) tables(child, layouts);
        } catch (NoSuchMethodException ignored) {}
    }

    private void verifyCapture() throws Exception {
        int ww = ((Number) call(type("org.lwjglx.opengl.Display"), "getWidth")).intValue(),
            wh = ((Number) call(type("org.lwjglx.opengl.Display"), "getHeight")).intValue();
        require(ww == windowWidth && wh == windowHeight, "Actual private native window size must match the case");
        current.put("physicalWindowWidth", ww);
        current.put("physicalWindowHeight", wh);
        require(current.containsKey("hitItemMeta"), "Natural item hit was never observed");
        require(
            ((Number) ((Map<?, ?>) current.get("actualRenderEvent")).get("scale")).intValue() == row.get("scale")
                .getAsInt(),
            "Actual scale");
        boolean shift = row.get("shift")
            .getAsBoolean();
        List<?> layouts = (List<?>) current.get("allTableLayouts");
        if (centerScript) {
            String text = String.valueOf(current.get("allTexts"));
            String target = row.get("target")
                .getAsString();
            String tier = row.get("tier")
                .getAsString();
            require(!actionPending && tier.equals(current.get("tier")), "Actual center tooltip tier");
            if (shift) {
                require(
                    text.contains("主信道") && text.contains("ore_center_sectors")
                        && text.contains("输入总线") && layouts.isEmpty(),
                    "Actual native GT structure page");
            } else if (target.equals("OreIntegrationCenter")) {
                verifyCenterDescription(text, tier, layouts);
            } else if (target.equals("SpeedPackII")) {
                require(
                    text.contains("速度增幅") && text.contains("液量不足") && layouts.size() == 1,
                    "Actual speed module tooltip");
            } else require(
                text.contains("用于制造") && text.contains("升级还需") && layouts.isEmpty(),
                "Actual crate shell tooltip");
            caseVerified = true;
        } else if (shift) {
            String text = String.valueOf(current.get("allTexts"));
            require(
                (text.contains("控制器") || text.contains("Controller"))
                    && (text.contains("结构") || text.contains("Structure")),
                "Actual GT structure markers");
            require(layouts.isEmpty(), "Native tables must not replace structure page");
            if (chartScript) {
                require(((List<?>) current.get("nativeCharts")).isEmpty(), "Charts must not replace GT structure");
                require(
                    row.get("tier")
                        .getAsString()
                        .equals(current.get("tier")),
                    "Left Shift must preserve stored tier");
                if (row.has("active")) require(
                    ((Number) current.get("storedVariant")).intValue() == row.get("active")
                        .getAsInt(),
                    "Left Shift must preserve chart variant");
            }
            caseVerified = true;
        } else if (chartScript) {
            verifyCharts();
            caseVerified = true;
        } else {
            require(layouts.size() >= 2, "Both coolant and activator tables must be present across native pages");
            List<Object> allRows = new ArrayList<Object>();
            for (Object table : layouts) allRows.addAll((List<?>) ((Map<?, ?>) table).get("rows"));
            require(allRows.size() == 9, "Three coolant and six activator rows, complete across pages");
            for (String group : new String[] { "COOLANTS", "EXCITERS" }) for (Object entry : (List<?>) field(
                type("com.miaokatze.gtsr.common.critical.CriticalSolarPolicy"),
                group)) {
                    String id = String.valueOf(field(entry, "id")),
                        prefix = group.equals("COOLANTS") ? "coolant" : "exciter";
                    String label = String.valueOf(
                        call(
                            type("net.minecraft.util.StatCollector"),
                            "translateToLocal|func_74838_a",
                            "gtsr.critical.solar." + prefix + "." + id));
                    String flow = String.valueOf(
                        call(type("com.miaokatze.gtsr.common.critical.CriticalTooltips"), "solarMediumFlow", entry));
                    String multiplier = String.valueOf(
                        call(
                            type("com.miaokatze.gtsr.common.critical.CriticalTooltips"),
                            "solarMediumMultiplier",
                            entry));
                    boolean found = false;
                    for (Object cells : allRows) {
                        String r = String.valueOf(cells)
                            .replaceAll("§.", "");
                        if (r.contains(label) && r.contains(flow + " L/s") && r.contains("×" + multiplier))
                            found = true;
                    }
                    require(found, "Native table row differs from authoritative policy: " + id);
                }
            caseVerified = true;
        }
        require(((Number) current.get("actualPage")).intValue() == selectedPage, "Actual selected native page");
        require(org.lwjgl.opengl.GL11.glGetError() == 0, "Client GL error");
        current.put("glError", 0);
        current.put("nativeHoverVerified", true);
    }

    private void verifyCenterDescription(String text, String tier, List<?> layouts) {
        require(text.contains("机器终端") && !text.contains("ore_center_sectors") && !text.contains("主信道"),
            "Center descriptions show the terminal route and leave build channels to Shift");
        int tooltipWidth = ((Number) ((Map<?, ?>) current.get("actualRenderEvent")).get("width")).intValue();
        int maximum = row.get("maxTooltipWidth").getAsInt();
        require(tooltipWidth <= maximum, "Center tooltip width " + tooltipWidth + " exceeds " + maximum);
        if (tier.equals("QUICK")) {
            require(text.contains("队列模式") && text.contains("当前并行数") && layouts.isEmpty(),
                "Quick contains the queue threshold and no tables");
            return;
        }
        int totalRows = 0;
        Set<Object> headers = new HashSet<>();
        for (Object layout : layouts) {
            Map<?, ?> table = (Map<?, ?>) layout;
            totalRows += ((List<?>) table.get("rows")).size();
            headers.add(table.get("headers"));
        }
        int expectedTables = tier.equals("COMMON") ? 1 : 2;
        require(totalRows == 6 * expectedTables && headers.size() == expectedTables,
            "Each center table presents all six material rows");
        if (tier.equals("COMMON")) require(text.contains("模块包") && text.contains("图谱分流"),
            "Common shows module installation and routing");
        else require(text.contains("优先级") && text.contains("481 件") && text.contains("等效耗汽减 20%"),
            "Detail explains routing, an actual dose calculation and steam demand");
    }

    private static Class<?> pageApi() throws Exception {
        return type("com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage");
    }

    private void chartComponents(Object component, List<Object> charts, List<Object> guides) throws Exception {
        String name = component.getClass()
            .getSimpleName();
        if (name.equals("NativeChartComponent")) {
            Object chart = call(component, "chart");
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            for (String property : new String[] { "kind", "title", "chartId", "variants", "active", "compact",
                "maximum", "xAxis", "yAxis", "xMax", "yMax", "markX", "markY", "legends", "rowFluids", "columnFluids",
                "rowFactors", "columnFactors", "rowRates", "columnRates" }) {
                Object value = field(chart, property);
                if (value instanceof Double && !Double.isFinite((Double) value)) value = null;
                data.put(property, value instanceof Enum ? value.toString() : value);
            }
            for (String property : new String[] { "xTicks", "yTicks", "probeIndex", "readouts", "colors", "barColumn" })
                try {
                    data.put(property, field(chart, property));
                } catch (NoSuchFieldException absentInHistoricalBaseline) {}
            Object table = field(chart, "table");
            if (table != null) {
                int rows = ((List<?>) call(table, "rows")).size();
                List<?> headers = (List<?>) call(table, "headers");
                data.put("rows", rows);
                data.put("headers", headers);
                String kind = String.valueOf(field(chart, "kind"));
                int valueRows = kind.equals("BARS") ? 1 : rows;
                int valueColumns = kind.equals("BARS") ? rows : headers.size() - 1;
                List<Object> values = new ArrayList<Object>();
                for (int r = 0; r < valueRows; r++) {
                    List<Double> cells = new ArrayList<Double>();
                    for (int c = 0; c < valueColumns; c++) {
                        double value = ((Number) call(chart, "value", r, c)).doubleValue();
                        require(
                            Double.isFinite(value) && value >= 0,
                            "Actual chart value must be finite and nonnegative");
                        cells.add(value);
                    }
                    values.add(cells);
                }
                data.put("values", values);
            } else if ("LINES".equals(String.valueOf(field(chart, "kind")))) {
                int points = ((Number) call(chart, "points")).intValue();
                List<?> legends = (List<?>) field(chart, "legends");
                List<Double> axis = new ArrayList<Double>();
                List<Object> values = new ArrayList<Object>();
                for (int p = 0; p < points; p++) axis.add(((Number) call(chart, "x", p)).doubleValue());
                for (int series = 0; series < legends.size(); series++) {
                    List<Object> cells = new ArrayList<Object>();
                    for (int p = 0; p < points; p++) {
                        double v = ((Number) call(chart, "value", series, p)).doubleValue();
                        cells.add(Double.isFinite(v) ? v : null);
                    }
                    values.add(cells);
                }
                data.put("axis", axis);
                data.put("values", values);
                data.put("rows", legends.size());
            }
            charts.add(data);
        } else if (name.equals("NativeGuideComponent")) {
            Object guide = call(component, "guide");
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("kind", String.valueOf(field(guide, "kind")));
            data.put("text", field(guide, "text"));
            guides.add(data);
        }
        try {
            Object children = call(component, "getComponents");
            if (children instanceof Iterable)
                for (Object child : (Iterable<?>) children) chartComponents(child, charts, guides);
        } catch (NoSuchMethodException ignored) {}
    }

    private void verifyCharts() throws Exception {
        require(!actionPending, "Real keyboard action must complete before capture");
        verifyTitleGuideOrder();
        require(
            row.get("tier")
                .getAsString()
                .equals(String.valueOf(current.get("tier"))),
            "Actual selected tier");
        if (row.has("selectedChart")) require(
            row.get("selectedChart")
                .getAsString()
                .equals(current.get("selectedChart")),
            "Actual selected chart after Tab");
        List<?> charts = (List<?>) current.get("nativeCharts");
        if ("QUICK".equals(current.get("tier"))) {
            require(charts.isEmpty(), "Quick tier has no charts");
            require(((List<?>) current.get("allTableLayouts")).isEmpty(), "Quick tier has no tables");
            return;
        }
        require(!charts.isEmpty(), "Actual native chart components must render");
        String expectedId = row.has("chartId") ? row.get("chartId")
            .getAsString() : "";
        boolean found = false;
        for (Object entry : charts) {
            Map<?, ?> chart = (Map<?, ?>) entry;
            if (expectedId.equals(chart.get("chartId")) && (!row.has("chartKind") || row.get("chartKind")
                .getAsString()
                .equals(chart.get("kind")))
                && (!row.has("chartTitleContains") || String.valueOf(chart.get("title"))
                    .contains(
                        row.get("chartTitleContains")
                            .getAsString()))) {
                if (row.has("variants")) require(
                    ((List<?>) chart.get("variants")).size() == row.get("variants")
                        .getAsInt(),
                    "Actual chart variant count");
                if (row.has("active")) require(
                    ((Number) chart.get("active")).intValue() == row.get("active")
                        .getAsInt(),
                    "Actual rendered variant after keyboard event");
                if (row.has("chartKind")) require(
                    row.get("chartKind")
                        .getAsString()
                        .equals(chart.get("kind")),
                    "Actual chart kind");
                if (row.has("chartRows")) require(
                    ((Number) chart.get("rows")).intValue() == row.get("chartRows")
                        .getAsInt(),
                    "Actual chart row count");
                if (row.has("valueColumns")) require(
                    ((List<?>) ((List<?>) chart.get("values")).get(0)).size() == row.get("valueColumns")
                        .getAsInt(),
                    "Actual chart data column count");
                if (row.has("expectedValues")) {
                    JsonArray expectedRows = row.getAsJsonArray("expectedValues");
                    List<?> values = (List<?>) chart.get("values");
                    require(values.size() == expectedRows.size(), "Native expected value rows");
                    for (int r = 0; r < expectedRows.size(); r++) {
                        JsonArray cells = expectedRows.get(r)
                            .getAsJsonArray();
                        List<?> actual = (List<?>) values.get(r);
                        require(actual.size() == cells.size(), "Native expected value columns");
                        for (int c = 0; c < cells.size(); c++) require(
                            Math.abs(
                                ((Number) actual.get(c)).doubleValue() - cells.get(c)
                                    .getAsDouble())
                                < 1e-8,
                            "Native chart differs from authoritative policy");
                    }
                }
                if (row.has("probeX")) {
                    List<?> axis = (List<?>) chart.get("axis");
                    int point = -1;
                    for (int p = 0; p < axis.size(); p++) if (Math.abs(
                        ((Number) axis.get(p)).doubleValue() - row.get("probeX")
                            .getAsDouble())
                        < 1e-8) point = p;
                    require(point >= 0, "Authoritative curve probe exists in rendered data");
                    JsonArray expectedValues = row.getAsJsonArray("probeValues");
                    List<?> values = (List<?>) chart.get("values");
                    require(values.size() == expectedValues.size(), "Native curve series count");
                    for (int series = 0; series < values.size(); series++) require(
                        Math.abs(
                            ((Number) ((List<?>) values.get(series)).get(point)).doubleValue()
                                - expectedValues.get(series)
                                    .getAsDouble())
                            < 1e-8,
                        "Native curve probe differs from authoritative policy");
                }
                found = true;
            }
        }
        require(found, "Expected native chart identity: " + expectedId);
        require(!((List<?>) current.get("nativeGuides")).isEmpty(), "Native guide components must render");
    }

    private void displayOrder(Object component, int page, List<Object> order) throws Exception {
        Map<String, Object> node = new LinkedHashMap<String, Object>();
        String name = component.getClass()
            .getName();
        node.put("class", name);
        node.put("page", page);
        if (name.equals("com.miaokatze.miaokatzecore.client.tooltip.NativeGuideComponent")) {
            Object guide = call(component, "guide");
            node.put("guideKind", String.valueOf(field(guide, "kind")));
            node.put("text", field(guide, "text"));
        } else if (name.equals("com.slprime.chromatictooltips.component.KeyboardModifierComponent")) {
            node.put("supportedModifiers", String.valueOf(field(component, "supportedModifiers")));
            node.put("text", field(component, "text"));
        } else if (name.equals("com.slprime.chromatictooltips.component.SectionComponent")) {
            node.put("sectionId", call(component, "getSectionId"));
        }
        order.add(node);
        try {
            Object children = call(component, "getComponents");
            if (children instanceof Iterable)
                for (Object child : (Iterable<?>) children) displayOrder(child, page, order);
        } catch (NoSuchMethodException ignored) {}
    }

    private void verifyTitleGuideOrder() {
        List<?> order = (List<?>) current.get("actualDisplayOrder");
        int title = -1, tier = -1, shift = -1;
        for (int i = 0; i < order.size(); i++) {
            Map<?, ?> node = (Map<?, ?>) order.get(i);
            String name = String.valueOf(node.get("class"));
            if (title < 0 && name.endsWith("TitleEnricher$StackTitleTooltipComponent")) title = i;
            if (tier < 0 && "TIER".equals(node.get("guideKind"))) tier = i;
            if (shift < 0 && name.equals("com.slprime.chromatictooltips.component.KeyboardModifierComponent")
                && String.valueOf(node.get("supportedModifiers"))
                    .contains("SHIFT"))
                shift = i;
        }
        require(
            title >= 0 && tier > title && shift > tier,
            "Actual paginated display order must be title -> Core tier guide -> native Shift (indices " + title
                + ","
                + tier
                + ","
                + shift
                + ")");
        current.put("titleGuideShiftOrderVerified", true);
    }

    private void chartAction() throws Exception {
        String action = row.get("action")
            .getAsString();
        Class<?> kb = type("org.lwjglx.input.Keyboard");
        Object queue = field(kb, "eventQueue");
        ByteBuffer keys = (ByteBuffer) field(kb, "sdlKeyPressedArray");
        ByteBuffer local = ByteBuffer.allocateDirect(keys.capacity());
        for (int i = 0; i < keys.capacity(); i++) local.put(i, keys.get(i));
        for (int key : new int[] { 42, 54, 56, 184 }) {
            int scan = ((Number) call(type("org.lwjglx.input.KeyCodes"), "lwjglToSdlScancode", key)).intValue();
            local.put(scan, (byte) (action.equals("tier") && key == 56 ? 1 : 0));
        }
        int key = action.equals("select") ? 15 : 47;
        java.util.concurrent.ArrayBlockingQueue<Object> events = new java.util.concurrent.ArrayBlockingQueue<Object>(2);
        Object press = Enum.valueOf((Class) type("org.lwjglx.input.Keyboard$KeyState"), "PRESS");
        events.add(
            type("org.lwjglx.input.Keyboard$KeyEvent")
                .getConstructor(int.class, int.class, int.class, type("org.lwjglx.input.Keyboard$KeyState"), long.class)
                .newInstance(key, key, action.equals("select") ? 9 : 118, press, System.nanoTime()));
        String before = String.valueOf(call(call(pageApi(), "forItem", stack), "tier"));
        Object itemKey = call(type("com.miaokatze.miaokatzecore.api.tooltip.TooltipPages"), "identity", stack);
        Object selectedBefore = call(pageApi(), "selected", itemKey);
        String actionChart = row.has("chartId") ? row.get("chartId")
            .getAsString() : "";
        int actionVariants = row.has("variants") ? row.get("variants")
            .getAsInt() : 1;
        int variantBefore = ((Number) call(call(pageApi(), "forItem", stack), "variant", actionChart, actionVariants))
            .intValue();
        try {
            set(kb, "sdlKeyPressedArray", local);
            set(kb, "eventQueue", events);
            Object event = type("com.cleanroommc.modularui.api.event.KeyboardInputEvent$Pre")
                .getConstructor(type("net.minecraft.client.gui.GuiScreen"))
                .newInstance(gui);
            call(net.minecraftforge.common.MinecraftForge.EVENT_BUS, "post", event);
            require(Boolean.TRUE.equals(call(event, "isCanceled")), "Actual Core key event must consume " + action);
            Map<String, Object> check = new LinkedHashMap<String, Object>();
            check.put("action", action);
            check.put("tierBefore", before);
            check.put("selectedBefore", selectedBefore);
            check.put("selectedAfter", call(pageApi(), "selected", itemKey));
            int variantAfter = ((Number) call(
                call(pageApi(), "forItem", stack),
                "variant",
                actionChart,
                actionVariants)).intValue();
            check.put("variantBefore", variantBefore);
            check.put("variantAfter", variantAfter);
            if (action.equals("variant")) require(
                variantAfter == (variantBefore + 1) % row.get("variants")
                    .getAsInt(),
                "Real V must advance selected chart variant exactly once");
            if (action.equals("select")) require(
                !Objects.equals(selectedBefore, call(pageApi(), "selected", itemKey)),
                "Real Tab must change selected chart");
            if (action.equals("tier")) require(
                !before.equals(String.valueOf(call(call(pageApi(), "forItem", stack), "tier"))),
                "Real Alt+V must change tier");
            check.put("tierAfter", String.valueOf(call(call(pageApi(), "forItem", stack), "tier")));
            check.put("input", "Synthetic KeyboardInputEvent.Pre under real native item hover; no OS input");
            keyChecks.add(check);
        } finally {
            set(kb, "sdlKeyPressedArray", keys);
            set(kb, "eventQueue", queue);
        }
    }

    private void toggleEffect() throws Exception {
        Class<?> kb = type("org.lwjglx.input.Keyboard");
        Object queue = field(kb, "eventQueue");
        ByteBuffer keys = (ByteBuffer) field(kb, "sdlKeyPressedArray");
        ByteBuffer local = ByteBuffer.allocateDirect(keys.capacity());
        for (int i = 0; i < keys.capacity(); i++) local.put(i, keys.get(i));
        int alt = ((Number) call(type("org.lwjglx.input.KeyCodes"), "lwjglToSdlScancode", 56)).intValue();
        local.put(alt, (byte) 1);
        java.util.concurrent.ArrayBlockingQueue<Object> events = new java.util.concurrent.ArrayBlockingQueue<Object>(2);
        Object press = Enum.valueOf((Class) type("org.lwjglx.input.Keyboard$KeyState"), "PRESS");
        events.add(
            type("org.lwjglx.input.Keyboard$KeyEvent")
                .getConstructor(int.class, int.class, int.class, type("org.lwjglx.input.Keyboard$KeyState"), long.class)
                .newInstance(47, 47, 118, press, System.nanoTime()));
        Object api = type("com.miaokatze.miaokatzecore.api.tooltip.TooltipPages"), key = call(api, "identity", stack);
        boolean before = (Boolean) call(api, "animationEnabled", key);
        try {
            set(kb, "sdlKeyPressedArray", local);
            set(kb, "eventQueue", events);
            Object event = type("com.cleanroommc.modularui.api.event.KeyboardInputEvent$Pre")
                .getConstructor(type("net.minecraft.client.gui.GuiScreen"))
                .newInstance(gui);
            call(net.minecraftforge.common.MinecraftForge.EVENT_BUS, "post", event);
            boolean after = (Boolean) call(api, "animationEnabled", key);
            require(
                before != after && Boolean.TRUE.equals(call(event, "isCanceled")),
                "Actual Core Alt+V event must consume and toggle animation");
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("before", before);
            result.put("after", after);
            result.put("canceled", true);
            result.put("input", "synthetic KeyboardInputEvent.Pre under current natural hovered item");
            keyChecks.add(result);
        } finally {
            set(kb, "sdlKeyPressedArray", keys);
            set(kb, "eventQueue", queue);
        }
    }

    private void texts(Object c, List<String> out) throws Exception {
        if (c.getClass()
            .getName()
            .equals("com.slprime.chromatictooltips.component.TextComponent"))
            out.addAll((List<String>) call(c, "getLines"));
        if (centerScript && c.getClass()
            .getSimpleName()
            .equals("NativeInputComponent")) out.add(String.valueOf(call(field(c, "line"), "plain")));
        try {
            Object children = call(c, "getComponents");
            if (children instanceof Iterable) for (Object child : (Iterable<?>) children) texts(child, out);
        } catch (NoSuchMethodException ignored) {}
    }

    private void collect(Object component, List<String> types) throws Exception {
        types.add(
            component.getClass()
                .getName());
        try {
            Object children = call(component, "getComponents");
            if (children instanceof Iterable) for (Object child : (Iterable<?>) children) collect(child, types);
        } catch (NoSuchMethodException ignored) {}
    }

    public void render(boolean start) {}

    private void restoreFrame() throws Exception {
        if (originalKeys != null) {
            set(type("org.lwjglx.input.Keyboard"), "sdlKeyPressedArray", originalKeys);
            originalKeys = null;
        }
        if (frameOwned) {
            set(type("org.lwjglx.input.Mouse"), "x", oldMouseX);
            set(type("org.lwjglx.input.Mouse"), "y", oldMouseY);
            frameOwned = false;
        }
    }

    private static String sha(Path p) throws Exception {
        StringBuilder b = new StringBuilder();
        for (byte v : MessageDigest.getInstance("SHA-256")
            .digest(Files.readAllBytes(p))) b.append(String.format("%02x", v & 255));
        return b.toString();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new IllegalStateException(message);
    }

    private static Throwable unwrap(Throwable t) {
        while (t instanceof InvocationTargetException && t.getCause() != null) t = t.getCause();
        return t;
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
            for (Class<?> c = target instanceof Class ? (Class<?>) target : target.getClass(); c
                != null; c = c.getSuperclass()) try {
                    Field f = c.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(target instanceof Class ? null : target, value);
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
