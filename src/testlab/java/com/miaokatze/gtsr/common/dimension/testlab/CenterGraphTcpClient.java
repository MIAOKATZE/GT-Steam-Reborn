// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.ScreenShotHelper;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.screen.ModularScreen;
import com.cleanroommc.modularui.screen.viewport.GuiContext;
import com.cleanroommc.modularui.screen.viewport.LocatedWidget;
import com.cleanroommc.modularui.value.sync.GenericListSyncHandler;
import com.cleanroommc.modularui.value.sync.IntSyncValue;
import com.cleanroommc.modularui.value.sync.SyncHandler;
import com.cleanroommc.modularui.widget.sizer.Area;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.gtnewhorizon.structurelib.StructureLibAPI;
import com.miaokatze.gtsr.client.machinevisual.MachineVisualClient;
import com.miaokatze.gtsr.common.machine.orecenter.CenterAdmissionFault;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.IdleReason;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/** Drives native client input handlers inside the private desktop, without OS input or direct graph mutation. */
@SideOnly(Side.CLIENT)
public final class CenterGraphTcpClient {

    private static final String CONTROL = "center_graph_";
    private static final String FRAME = "reopened-native-graph.png";
    private static final String[] PAGES = { "assembly", "routes", "stats", "calculation" };

    private final String runId = System.getProperty(CenterGraphTcpFixture.PREFIX + "run");
    private final int port = Integer.getInteger(CenterGraphTcpFixture.PREFIX + "port");
    private final Path receipts = Paths.get(System.getProperty(CenterGraphTcpFixture.PREFIX + "receipts"));
    private final Minecraft mc = Minecraft.getMinecraft();
    private long since = System.nanoTime(), expectedRevision;
    private int phase, openCooldown, layoutStep, presetNodes;
    private boolean verifiedEmptyBoard, verifiedGraphHistory;
    private boolean verifiedFaultBanner, verifiedIdleReasonParity;
    private int faultAuthStep = 1, faultAuthSentStep, liveFaultPacketCount;
    private boolean screenshot, done;
    private int projectedHints, previewStep;
    private boolean controllerOverlay, reopenedRoutes, reopenedSelected, openedRules, verifiedCopper;
    private int trialStep, trialTicks;
    private int terminalSlot = -1;
    private int verifiedAssemblyMask;
    private final boolean fullCenter = Boolean.getBoolean(CenterGraphTcpFixture.PREFIX + "fullCenter");
    private boolean gtCaptured, gtVerified;
    private String capturePage;
    private final List<String> pageFrames = new ArrayList<>();
    private String lastTrace = "";
    private final boolean interactive = Boolean.getBoolean(CenterGraphTcpFixture.PREFIX + "interactive");
    private final boolean presetLoad = Boolean.getBoolean(CenterGraphTcpFixture.PREFIX + "presetLoad");
    private final CenterFrameProfile frameProfile = Boolean.getBoolean(CenterGraphTcpFixture.PREFIX + "profileFrames")
        ? new CenterFrameProfile(mc, receipts)
        : null;
    private int presetStage;
    private long crownFirstPose = -1, crownStartReplays;
    private final CenterNativeReviewInput reviewer = interactive ? new CenterNativeReviewInput(mc, receipts) : null;

    static void register() {
        if (System.getProperty(CenterGraphTcpFixture.PREFIX + "port") != null) {
            FMLCommonHandler.instance()
                .bus()
                .register(new CenterGraphTcpClient());
        }
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done) return;
        try {
            if (Files.exists(receipts.resolve("stop.json"))) {
                if (interactive) {
                    done = true;
                    CenterGraphTcpFixture
                        .write(receipts, "review-closed.json", java.util.Collections.singletonMap("runId", runId));
                    mc.shutdown();
                } else finish("Cancelled by host");
                return;
            }
            if (phase == 0) {
                if (mc.currentScreen == null) return;
                FMLClientHandler forge = FMLClientHandler.instance();
                forge.setupServerList();
                ServerData endpoint = new ServerData("GTSR TestLab", "127.0.0.1:" + port);
                forge.connectToServer(new GuiMainMenu(), endpoint);
                CenterGraphTcpFixture
                    .require(mc.func_147104_D() == endpoint, "Forge did not select the owned endpoint");
                advance();
                return;
            }
            if (!interactive) CenterGraphTcpFixture.require(
                System.nanoTime() - since < TimeUnit.SECONDS.toNanos(presetLoad ? 390 : 120),
                "Client phase timed out: " + phase + "/" + presetStage);
            if (mc.currentScreen instanceof GuiDisconnected) {
                IChatComponent reason = (IChatComponent) readField(mc.currentScreen, "field_146304_f");
                throw new IllegalStateException("Dedicated TCP connection ended: " + reason.getUnformattedText());
            }
            if (mc.thePlayer == null) {
                trace("waiting for TCP player, screen=" + currentScreen());
                return;
            }

            if (frameProfile != null) {
                Path server = receipts.resolve("server-checks.json");
                JsonObject result = Files.isRegularFile(server) ? json(server) : null;
                if (result != null) CenterGraphTcpFixture.require(
                    "PASS".equals(
                        result.get("status")
                            .getAsString()),
                    "Server frame workload failed: " + result.get("error"));
                if (frameProfile.tick() && result != null) finish(null);
                return;
            }
            ModularScreen screen = screen();
            if (presetLoad) {
                verifyPresetLoad(screen);
                return;
            }
            if (interactive) {
                if (screen == null) open();
                return;
            }
            if (phase == 1 && (fullCenter || projectedHints != 0) && !gtVerified) {
                if (!fullCenter || Files.isRegularFile(receipts.resolve("server-full-ready.json"))) verifyGtWindow();
                return;
            }
            if (phase == 1 || phase == 8) {
                if (screen == null) {
                    trace("waiting for graph panel, screen=" + currentScreen());
                    open();
                    return;
                }
                if (phase == 1 && previewStep <= PAGES.length + 5) {
                    if (capturePage != null) return;
                    Object editor = readField(control(screen, "tabs"), "editor");
                    Object sync = readField(editor, "sync");
                    var terminal = (net.minecraft.nbt.NBTTagCompound) readField(sync, "terminal");
                    if (!terminal.getBoolean("Formed") || terminal.getIntArray("Grades")[3] == 0) return;
                    if (previewStep == 0) {
                        var costs = terminal.getTagList("BoostCosts", 10);
                        for (int i = 0; i < 4; i++) CenterGraphTcpFixture.require(
                            net.minecraftforge.fluids.FluidRegistry.getFluid(
                                costs.getCompoundTagAt(i)
                                    .getString("FluidName"))
                                != null,
                            "Missing synchronized additive fluid " + i);
                        IWidget diagram = find(screen.getMainPanel(), "center_assembly_scene");
                        if (diagram == null || (Integer) readField(diagram, "visibleMask") != 63) return;
                        int[] sx = (int[]) readField(diagram, "sx"), sy = (int[]) readField(diagram, "sy");
                        mouse(screen, diagram, sx[1], sy[1], true);
                        mouse(screen, diagram, sx[1], sy[1], false);
                        Object assembly = readField(diagram, "this$0");
                        CenterGraphTcpFixture.require(
                            (Integer) readField(assembly, "slot") == 1,
                            "Diagram did not select the installed crusher pad");
                        verifiedAssemblyMask = terminal.getInteger("Sectors");
                        CenterGraphTcpFixture
                            .require(!fullCenter || verifiedAssemblyMask == 63, "Expected all six live sectors");
                        verifyFaultBannerAndParity(terminal);
                        capturePage = PAGES[0];
                    } else if (previewStep == 1) click(screen, "page_routes");
                    else if (previewStep == 2) {
                        if (!previewCopper(screen, editor)) return;
                        capturePage = "routes";
                    } else if (previewStep == 3) {
                        click(screen, "page_stats");
                        capturePage = "stats";
                    } else if (previewStep == 4) click(screen, "page_calculation");
                    else if (previewStep == 5) {
                        if (!previewTrial(screen)) return;
                        capturePage = "calculation";
                    } else if (previewStep == 6) click(screen, "page_routes");
                    else if (previewStep == 7) click(screen, "generator_presets");
                    else if (previewStep == 8) {
                        var presetPanel = screen.getPanelManager()
                            .getOpenPanel("gtsr_center_presets");
                        if (presetPanel == null) return;
                        CenterGraphTcpFixture.require(
                            find(presetPanel, CONTROL + "preset_ore-mpmc") != null
                                && find(presetPanel, CONTROL + "preset_petrochem-crack-distill") != null,
                            "Generator lost its ore or petrochem presets");
                        capturePage = "presets";
                    } else screen.getPanelManager()
                        .closeTopPanel();
                    previewStep++;
                    return;
                }
                if (phase == 8 && !reopenedRoutes) {
                    click(screen, "page_routes");
                    reopenedRoutes = true;
                    return;
                }
                long revision = displayedRevision(screen);
                if (revision < expectedRevision) return;
                if (phase == 8 && layoutStep > 0) {
                    if (capturePage == null) verifyGraphLayout(screen);
                    return;
                }
                if (phase == 1) {
                    CenterGraphTcpFixture.require(
                        "rawOreCopper".equals(field(screen, "rules").getText()),
                        "The graph snapshot arrived but the selected copper route was not displayed: " + lastTrace);
                    if (!openedRules) {
                        click(screen, "rules_toggle");
                        openedRules = true;
                        return;
                    }
                    if (!field(screen, "rules").areAncestorsEnabled()) return;
                    replaceAndCommit(screen, "rules", CenterGraphTcpFixture.ORE_RULE);
                    expectedRevision = revision + 1;
                } else {
                    if (!reopenedSelected) {
                        CenterGraphTcpFixture.require(
                            "rawOreCopper".equals(field(screen, "rules").getText()),
                            "The reopened graph snapshot did not display the reordered fallback route: " + lastTrace);
                        tab(screen, 1, 1);
                        reopenedSelected = true;
                        return;
                    }
                    Object editor = readField(control(screen, "tabs"), "editor");
                    if (!verifyStepList(screen, editor, 5)) return;
                    CenterGraphTcpFixture
                        .require(
                            CenterGraphTcpFixture.ORE_RULE.equals(field(screen, "rules").getText())
                                && CenterGraphTcpFixture.ITEM_AUX_RULE.equals(field(screen, "item_aux_input").getText())
                                && CenterGraphTcpFixture.FLUID_AUX_RULE
                                    .equals(field(screen, "fluid_aux_input").getText()),
                            "Server's reopened graph did not display all persisted rules and aux whitelists");
                    if (fullCenter) {
                        click(screen, "add");
                        layoutStep = 1;
                        return;
                    }
                    screenshot = true;
                }
                advance();
                return;
            }
            if (phase == 9) return;
            CenterGraphTcpFixture.require(screen != null, "Production graph screen closed at phase " + phase);
            if (phase == 7 && tickLiveFaultAuth(screen)) return;
            long revision = displayedRevision(screen);
            if (revision < expectedRevision) return;
            switch (phase) {
                case 2:
                    if (!field(screen, "item_aux_input").areAncestorsEnabled()) {
                        click(screen, "rules_toggle");
                        return;
                    }
                    replaceAndCommit(screen, "item_aux_input", CenterGraphTcpFixture.ITEM_AUX_RULE);
                    break;
                case 3:
                    if (!field(screen, "fluid_aux_input").areAncestorsEnabled()) return;
                    replaceAndCommit(screen, "fluid_aux_input", CenterGraphTcpFixture.FLUID_AUX_RULE);
                    break;
                case 4:
                case 5:
                    click(screen, "enabled");
                    break;
                case 6:
                    tab(screen, 1, 0);
                    break;
                case 7:
                    if (!Files.isRegularFile(receipts.resolve("server-checks.json"))) return;
                    mc.thePlayer.closeScreen();
                    advance();
                    return;
                default:
                    throw new IllegalStateException("Invalid client phase " + phase);
            }
            expectedRevision = revision + 1;
            advance();
        } catch (Exception failure) {
            GTSteamReborn.LOG.error("Ore center native TCP client failed at phase " + phase, failure);
            finish(failure.toString());
        }
    }

    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        if (done) return;
        try {
            if (frameProfile != null) {
                if (event.phase == TickEvent.Phase.START) frameProfile.renderStart();
                else frameProfile.renderEnd();
                return;
            }
            if (event.phase != TickEvent.Phase.END) return;
            if (interactive) {
                ModularScreen current = screen();
                if (current != null && !reviewer.isReady()) {
                    Object editor = readField(control(current, "tabs"), "editor");
                    Object sync = readField(editor, "sync");
                    var terminal = (net.minecraft.nbt.NBTTagCompound) readField(sync, "terminal");
                    reviewer.initialize(terminal.getBoolean("Formed") && terminal.getIntArray("Grades")[3] != 0);
                }
                reviewer.render(current);
                return;
            }
            if (!screenshot && capturePage == null) return;
            String frame = screenshot ? presetLoad ? "native-preset-stats.png" : FRAME
                : "native-" + capturePage + ".png";
            ScreenShotHelper
                .saveScreenshot(receipts.toFile(), frame, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
            // The vanilla screenshot helper always creates its screenshots/ subdirectory.
            Path captured = receipts.resolve("screenshots")
                .resolve(frame);
            Files.move(captured, receipts.resolve(frame));
            if (screenshot) finish(null);
            else {
                pageFrames.add(frame);
                capturePage = null;
            }
        } catch (Exception failure) {
            finish(failure.toString());
        }
    }

    private void advance() {
        phase++;
        since = System.nanoTime();
    }

    private void verifyPresetLoad(ModularScreen terminal) throws Exception {
        Path resultFile = receipts.resolve("server-checks.json");
        JsonObject result = Files.isRegularFile(resultFile) ? json(resultFile) : null;
        if (result != null && !"PASS".equals(
            result.get("status")
                .getAsString()))
            throw new IllegalStateException("Server preset failed: " + result.get("error"));
        if (capturePage != null) return;
        if (presetStage == 0) {
            Path active = receipts.resolve("preset-active.json");
            if (!Files.isRegularFile(active)) return;
            if (terminalSlot < 0) {
                terminalSlot = mc.thePlayer.inventory.currentItem;
                int empty = (terminalSlot + 1) % 9;
                CenterGraphTcpFixture.require(
                    mc.thePlayer.inventory.getStackInSlot(empty) == null,
                    "Preset recipe view requires an empty selected slot");
                mc.thePlayer.closeScreen();
                mc.thePlayer.inventory.currentItem = empty;
                openCooldown = 0;
                return;
            }
            ModularScreen current = ModularScreen.getCurrent();
            if (mc.currentScreen == null || current == null) {
                open();
                return;
            }
            var manager = current.getSyncManager()
                .getMainPSM();
            var output = manager.getSyncHandlerFromMapKey("itemOutput:0");
            CenterGraphTcpFixture
                .require(output instanceof GenericListSyncHandler, "Native GT recipe item synchronization is missing");
            Map<String, Long> actual = new LinkedHashMap<>();
            for (Object value : ((GenericListSyncHandler<?>) output).getValue()) {
                if (!(value instanceof ItemStack item)) continue;
                actual.merge(TestLabCenterPresetLoad.key(item), (long) item.stackSize, Long::sum);
            }
            JsonObject batch = json(active);
            var elapsed = manager.getSyncHandlerFromMapKey("progressTime:0");
            var duration = manager.getSyncHandlerFromMapKey("maxProgressTime:0");
            CenterGraphTcpFixture.require(
                elapsed instanceof IntSyncValue && duration instanceof IntSyncValue,
                "Native GT progress synchronization is missing");
            int total = ((IntSyncValue) duration).getIntValue();
            int currentTick = ((IntSyncValue) elapsed).getIntValue();
            if (total != batch.get("duration")
                .getAsInt() || currentTick <= 0
                || currentTick >= total
                || !actual.equals(quantities(batch.getAsJsonObject("products")))) return;
            capturePage = "preset-recipe";
            presetStage = 1;
            return;
        }
        if (presetStage == 1) {
            mc.thePlayer.closeScreen();
            CenterGraphTcpFixture.write(receipts, "preset-camera-crown.json", Collections.emptyMap());
            crownStartReplays = MachineVisualClient.motionMeshReplays;
            presetStage = 4;
            return;
        }
        if (presetStage == 4) {
            if (mc.thePlayer.posY < CenterGraphTcpFixture.Y + 61) return;
            TileEntity tile = mc.theWorld
                .getTileEntity(CenterGraphTcpFixture.X, CenterGraphTcpFixture.Y, CenterGraphTcpFixture.Z);
            if (!(tile instanceof IGregTechTileEntity gt)
                || !(gt.getMetaTileEntity() instanceof MTEMineralIntegrationCenter center)) return;
            int safe = MachineVisualClient.safeGroupMask(center),
                uploaded = MachineVisualClient.uploadedGroupMask(center);
            long replays = MachineVisualClient.motionMeshReplays - crownStartReplays;
            if ((safe & uploaded) == 0 || replays <= 0 || !MachineVisualClient.isAnimating(center)) {
                CenterGraphTcpFixture.require(
                    result == null,
                    "Crown never reached active cached rendering: bound=" + safe
                        + " uploaded="
                        + uploaded
                        + " replays="
                        + replays);
                return;
            }
            long pose = MachineVisualClient.decorativeTime(center);
            if (pose < 0) return;
            if (crownFirstPose < 0) {
                crownFirstPose = pose;
                capturePage = "preset-crown-a";
            } else if (pose >= crownFirstPose + 450) {
                capturePage = "preset-crown-b";
                presetStage = 5;
            }
            return;
        }
        if (presetStage == 5) {
            CenterGraphTcpFixture.write(receipts, "preset-camera-home.json", Collections.emptyMap());
            mc.thePlayer.inventory.currentItem = terminalSlot;
            openCooldown = 0;
            presetStage = 2;
            return;
        }
        if (result == null) return;
        if (terminal == null) {
            open();
            return;
        }
        if (presetStage == 2) {
            click(terminal, "page_stats");
            presetStage = 3;
            return;
        }
        Object editor = readField(control(terminal, "tabs"), "editor");
        Object sync = readField(editor, "sync");
        NBTTagList rows = (NBTTagList) readField(sync, "ledger");
        JsonObject preset = result.getAsJsonObject("preset");
        String[] columns = { "ledgerDebits", "ledgerDelivered", "ledgerBonuses" };
        for (int column = 0; column < columns.length; column++) {
            Map<String, Long> actual = new LinkedHashMap<>();
            for (int i = 0; i < rows.tagCount(); i++) {
                NBTTagCompound row = rows.getCompoundTagAt(i);
                long total = row.getLong("C" + column);
                ItemStack item = ItemStack.loadItemStackFromNBT(row.getCompoundTag("Item"));
                if (item != null && total > 0) actual.put(TestLabCenterPresetLoad.key(item), total);
            }
            if (!actual.equals(quantities(preset.getAsJsonObject(columns[column])))) return;
        }
        screenshot = true;
    }

    private static JsonObject json(Path file) throws Exception {
        return new JsonParser().parse(new String(Files.readAllBytes(file), StandardCharsets.UTF_8))
            .getAsJsonObject();
    }

    private static Map<String, Long> quantities(JsonObject object) {
        Map<String, Long> result = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> item : object.entrySet()) result.put(
            item.getKey(),
            item.getValue()
                .getAsLong());
        return result;
    }

    private boolean verifyStepList(ModularScreen screen, Object editor, int expectedSteps)
        throws ReflectiveOperationException {
        IWidget stepList = find(screen.getMainPanel(), "center_chain_steps");
        CenterGraphTcpFixture.require(stepList != null && stepList.isValid(), "Missing live center_chain_steps widget");
        if (!stepList.areAncestorsEnabled()) return false;
        Area listArea = stepList.getArea();
        if (listArea.width <= 0 || listArea.height <= 0) return false;
        Object graph = readField(editor, "graph");
        Object rendered = readField(editor, "renderedStepsGraph");
        if (graph == null || rendered != graph) return false;
        List<IWidget> rows = stepList.getChildren();
        CenterGraphTcpFixture.require(
            rows.size() == expectedSteps,
            "center_chain_steps row count mismatch: expected=" + expectedSteps + " actual=" + rows.size());
        for (int i = 0; i < expectedSteps; i++) {
            IWidget row = find(stepList, "center_step_row_" + i);
            CenterGraphTcpFixture.require(row != null && row.isValid(), "Missing step row center_step_row_" + i);
            Area rowArea = row.getArea();
            if (rowArea.width <= 0 || rowArea.height <= 0) return false;
        }
        return true;
    }

    private boolean previewCopper(ModularScreen screen, Object editor) throws ReflectiveOperationException {
        if (!verifyStepList(screen, editor, 5)) return false;
        if (readField(editor, "selectedSample") == null) {
            IWidget results = control(screen, "matching");
            if (!results.areAncestorsEnabled()) {
                click(screen, "rules_toggle");
            } else if (!((List<?>) readField(results, "itemMatches")).isEmpty()) {
                clickBoardAtPixel(screen, results, 8, 7);
            }
            return false;
        }
        if (!verifiedCopper) {
            verifiedCopper = true;
            click(screen, "source");
            return false;
        }
        return (Boolean) readField(editor, "showSources");
    }

    private void verifyGraphLayout(ModularScreen screen) throws ReflectiveOperationException {
        Object editor = readField(control(screen, "tabs"), "editor");
        var graph = (com.miaokatze.gtsr.common.machine.orecenter.CenterGraph) readField(editor, "graph");
        if (graph == null || readField(editor, "renderedStepsGraph") != graph) return;
        IWidget stepList = find(screen.getMainPanel(), "center_chain_steps");
        CenterGraphTcpFixture.require(stepList != null && stepList.isValid(), "Missing live center_chain_steps widget");
        switch (layoutStep) {
            case 1 -> {
                if (graph.id <= 102 || !graph.nodes.isEmpty()) return;
                Area area = stepList.getArea();
                CenterGraphTcpFixture
                    .require(area.width > 0 && area.height > 0, "Empty center_chain_steps has non-positive bounds");
                capturePage = "graph-empty";
            }
            case 2 -> {
                verifiedEmptyBoard = true;
                click(screen, "enabled");
            }
            case 3 -> {
                if (graph.enabled) return;
                click(screen, "undo");
            }
            case 4 -> {
                if (!graph.enabled) return;
                click(screen, "redo");
            }
            case 5 -> {
                if (graph.enabled) return;
                verifiedGraphHistory = true;
                click(screen, "delete");
                click(screen, "delete");
            }
            case 6 -> {
                if (graph.id > 102) return;
                click(screen, "generator_presets");
            }
            case 7 -> {
                var modal = screen.getPanelManager()
                    .getOpenPanel("gtsr_center_presets");
                if (modal == null) return;
                IWidget preset = find(modal, CONTROL + "preset_ore-mpmc");
                IWidget apply = find(modal, CONTROL + "preset_apply");
                if (preset == null || apply == null) return;
                clickBoardAtPixel(screen, preset, preset.getArea().width / 2, 7);
                clickBoardAtPixel(screen, apply, apply.getArea().width / 2, 7);
            }
            case 8 -> {
                if (graph.id <= 102 || graph.nodes.isEmpty()) return;
                if (!verifyStepList(screen, editor, graph.nodes.size())) return;
                List<IWidget> rows = stepList.getChildren();
                int prevBottom = Integer.MIN_VALUE;
                for (int i = 0; i < rows.size(); i++) {
                    Area a = rows.get(i)
                        .getArea();
                    CenterGraphTcpFixture
                        .require(a.y >= prevBottom, "Preset step rows overlap vertically at index " + i);
                    prevBottom = a.y + a.height;
                }
                presetNodes = rows.size();
                capturePage = "graph-preset";
            }
            case 9 -> {
                tab(screen, 1, 1);
                screenshot = true;
                advance();
            }
            default -> throw new IllegalStateException("Unexpected layout step " + layoutStep);
        }
        layoutStep++;
    }

    private static void clickBoardAtPixel(ModularScreen screen, IWidget widget, int x, int y)
        throws ReflectiveOperationException {
        mouse(screen, widget, x, y, true);
        mouse(screen, widget, x, y, false);
    }

    private boolean previewTrial(ModularScreen screen) throws ReflectiveOperationException {
        IWidget button = control(screen, "calc_run");
        if (!button.areAncestorsEnabled()) return false;
        if (trialStep == 0) {
            click(screen, "calc_route");
            trialStep++;
            return false;
        }
        if (trialStep == 1) {
            replace(screen, "calc_batch_size", "16");
            click(screen, "calc_run");
            trialStep++;
            return false;
        }
        IWidget table = find(screen.getMainPanel(), "center_calculation_results");
        if (table == null) throw new IllegalStateException("Missing estimate table");
        Object view = readField(table, "this$0");
        String status = (String) readField(view, "trialStatus");
        if ("terminal.trial_working".equals(status)) return false;
        CenterGraphTcpFixture
            .require("terminal.trial_ready".equals(status), "Copper estimate did not complete: " + status);
        var result = (com.miaokatze.gtsr.common.machine.orecenter.CenterPlanner.Batch) readField(view, "trialBatch");
        CenterGraphTcpFixture.require(
            result.ticks > 0 && result.steam > 0
                && result.consumed.stream()
                    .mapToInt(item -> item.stackSize)
                    .sum() == 16,
            "Wrong copper estimate");
        trialTicks = result.ticks;
        return true;
    }

    private void open() throws ReflectiveOperationException {
        if (capturePage != null) return;
        if (openCooldown-- > 0 || mc.theWorld == null) return;
        int x = CenterGraphTcpFixture.X, y = CenterGraphTcpFixture.Y, z = CenterGraphTcpFixture.Z;
        if (mc.thePlayer.getDistanceSq(x + .5, y + .5, z + .5) > 16) {
            trace(
                "outside controller reach, player=" + (int) mc.thePlayer.posX
                    + ","
                    + (int) mc.thePlayer.posY
                    + ","
                    + (int) mc.thePlayer.posZ);
            return;
        }
        TileEntity tile = mc.theWorld.getTileEntity(x, y, z);
        if (!(tile instanceof IGregTechTileEntity)
            || !(((IGregTechTileEntity) tile).getMetaTileEntity() instanceof MTEMineralIntegrationCenter)) return;
        if (!presetLoad && !fullCenter && phase == 1 && projectedHints == 0) {
            IGregTechTileEntity base = (IGregTechTileEntity) tile;
            MTEMineralIntegrationCenter controller = (MTEMineralIntegrationCenter) base.getMetaTileEntity();
            ForgeDirection facing = base.getFrontFacing();
            controllerOverlay = controller.getTexture(base, facing, facing, 0, false, false).length == 2
                && controller.getTexture(base, facing, facing, 0, true, false).length == 2
                && controller.getTexture(base, facing.getOpposite(), facing, 0, false, false).length == 1;
            CenterGraphTcpFixture.require(controllerOverlay, "The controller front is missing its ore-drill overlay");
            ItemStack projector = new ItemStack(StructureLibAPI.getDefaultHologramItem());
            projector.getItem()
                .onItemUseFirst(
                    projector,
                    mc.thePlayer,
                    mc.theWorld,
                    x,
                    y,
                    z,
                    ForgeDirection.NORTH.ordinal(),
                    .5f,
                    .5f,
                    0f);
            Field groups = Class.forName("com.gtnewhorizon.structurelib.ClientProxy")
                .getDeclaredField("allGroups");
            groups.setAccessible(true);
            List<?> holograms = (List<?>) groups.get(null);
            CenterGraphTcpFixture.require(!holograms.isEmpty(), "Projector right click produced no hologram");
            Object last = holograms.get(holograms.size() - 1);
            projectedHints = ((List<?>) readField(last, "hints")).size();
            CenterGraphTcpFixture.require(projectedHints > 1024, "Center projection contains only a floor fragment");
            capturePage = "projector";
            return;
        }
        mc.playerController.onPlayerRightClick(
            mc.thePlayer,
            mc.theWorld,
            mc.thePlayer.getHeldItem(),
            x,
            y,
            z,
            ForgeDirection.NORTH.ordinal(),
            Vec3.createVectorHelper(x + .5, y + .5, z));
        openCooldown = 20;
    }

    private void verifyGtWindow() throws ReflectiveOperationException {
        if (capturePage != null) return;
        if (gtCaptured) {
            mc.thePlayer.closeScreen();
            mc.thePlayer.inventory.currentItem = terminalSlot;
            openCooldown = 0;
            gtVerified = true;
            return;
        }
        if (terminalSlot < 0) {
            terminalSlot = mc.thePlayer.inventory.currentItem;
            int empty = (terminalSlot + 1) % 9;
            CenterGraphTcpFixture.require(
                mc.thePlayer.inventory.getStackInSlot(empty) == null,
                "GT bare-hand check requires an empty hotbar slot");
            mc.thePlayer.inventory.currentItem = empty;
            openCooldown = 0;
        }
        ModularScreen current = ModularScreen.getCurrent();
        if (mc.currentScreen == null || current == null) {
            open();
            return;
        }
        IWidget row = find(current.getMainPanel(), "center_gt_operation_7");
        CenterGraphTcpFixture.require(row != null && row.isValid(), "Ordinary controller click did not open GT status");
        CenterGraphTcpFixture.require(
            find(current.getMainPanel(), "center_gt_batch_progress") != null,
            "GT terminal lacks the native batch progress texture widget");
        capturePage = "gt-operation";
        gtCaptured = true;
    }

    private ModularScreen screen() {
        if (mc.currentScreen == null) return null;
        ModularScreen screen = ModularScreen.getCurrent();
        if (screen == null) return null;
        IWidget tabs = find(screen.getMainPanel(), CONTROL + "tabs");
        return tabs != null && tabs.isValid() ? screen : null;
    }

    private static IWidget find(IWidget root, String name) {
        if (root.isName(name)) return root;
        for (IWidget child : root.getChildren()) {
            IWidget found = find(child, name);
            if (found != null) return found;
        }
        return null;
    }

    private static IWidget control(ModularScreen screen, String name) {
        IWidget widget = find(screen.getMainPanel(), CONTROL + name);
        CenterGraphTcpFixture.require(widget != null && widget.isValid(), "Missing live UI control " + name);
        return widget;
    }

    private static TextFieldWidget field(ModularScreen screen, String name) {
        return (TextFieldWidget) control(screen, name);
    }

    private long displayedRevision(ModularScreen screen) throws ReflectiveOperationException {
        Object editor = readField(control(screen, "tabs"), "editor");
        Object sync = readField(editor, "sync");
        boolean waiting = (Boolean) readField(sync, "waiting");
        Object snapshot = readField(editor, "snapshot");
        long revision = (Long) readField(snapshot, "revision");
        long received = (Long) readField(readField(sync, "snapshot"), "revision");
        trace(
            "editorRevision=" + revision
                + ", receivedRevision="
                + received
                + ", expectedRevision="
                + expectedRevision
                + ", awaitingResult="
                + waiting
                + ", status="
                + readField(sync, "status")
                + ", rules="
                + field(screen, "rules").getText()
                + ", itemAux="
                + field(screen, "item_aux_input").getText()
                + ", fluidAux="
                + field(screen, "fluid_aux_input").getText());
        return waiting ? -1 : revision;
    }

    private String currentScreen() {
        return mc.currentScreen == null ? "none"
            : mc.currentScreen.getClass()
                .getName();
    }

    private void trace(String value) {
        String detail = "phase=" + phase + ", " + value;
        if (detail.equals(lastTrace)) return;
        lastTrace = detail;
        GTSteamReborn.LOG.info("[GTSR center graph TCP] {}", detail);
    }

    private static Object readField(Object receiver, String name) throws ReflectiveOperationException {
        return TestLabReflect.field(receiver, name);
    }

    private static void click(ModularScreen screen, String name) throws ReflectiveOperationException {
        IWidget widget = control(screen, name);
        Area area = widget.getArea();
        mouse(screen, widget, area.width / 2, area.height / 2, true);
        mouse(screen, widget, area.width / 2, area.height / 2, false);
    }

    private static void tab(ModularScreen screen, int start, int end) throws ReflectiveOperationException {
        IWidget widget = control(screen, "tabs");
        int width = 64;
        mouse(screen, widget, start * width + width / 2, 7, true);
        if (start != end) aim(screen, widget, width, 7);
        mouse(screen, widget, end * width + width / 2, 7, false);
    }

    private static void aim(ModularScreen screen, IWidget widget, int x, int y) {
        var transform = LocatedWidget.of(widget)
            .getTransformationMatrix();
        screen.getContext()
            .updateState((int) transform.transformX(x, y), (int) transform.transformY(x, y), 0);
        screen.onFrameUpdate();
    }

    private static void mouse(ModularScreen screen, IWidget widget, int x, int y, boolean pressed)
        throws ReflectiveOperationException {
        aim(screen, widget, x, y);
        TestLabReflect.findField(GuiContext.class, "mouseButton")
            .setInt(screen.getContext(), 0);
        boolean handled = screen.onMouseInputPre(0, pressed)
            || (pressed ? screen.onMousePressed(0) : screen.onMouseRelease(0));
        if (pressed) CenterGraphTcpFixture.require(handled, "MUI2 rejected mouse press on " + widget.getName());
    }

    private static void replaceAndCommit(ModularScreen screen, String name, String value)
        throws ReflectiveOperationException {
        replace(screen, name, value);
        screen.onKeyPressed('\r', Keyboard.KEY_RETURN);
        CenterGraphTcpFixture
            .require(!field(screen, name).isFocused(), "AutoCommitField did not commit and unfocus on Enter: " + name);
    }

    private static void replace(ModularScreen screen, String name, String value) throws ReflectiveOperationException {
        TextFieldWidget field = field(screen, name);
        int length = field.getText()
            .length();
        click(screen, name);
        screen.onKeyPressed('\0', Keyboard.KEY_END);
        for (int i = 0; i < length; i++) screen.onKeyPressed('\b', Keyboard.KEY_BACK);
        Class<?> events = Class.forName("me.eigenraven.lwjgl3ify.api.InputEvents");
        Class<?> textEvent = Class.forName(events.getName() + "$TextEvent");
        events.getMethod("injectTextEvent", textEvent)
            .invoke(
                null,
                textEvent.getConstructor(String.class)
                    .newInstance(value));
        CenterGraphTcpFixture.require(
            value.equals(field.getText()),
            "Native text entry differs for " + name
                + " (focused="
                + field.isFocused()
                + ", enabled="
                + field.areAncestorsEnabled()
                + ", actual="
                + field.getText()
                + ")");
    }

    private boolean tickLiveFaultAuth(ModularScreen screen) throws Exception {
        if (Files.isRegularFile(receipts.resolve("server-checks.json"))) return false;
        Path stepFile = receipts.resolve("fault-step-" + faultAuthStep + ".json");
        if (!Files.isRegularFile(stepFile)) return true;
        Object editor = readField(control(screen, "tabs"), "editor");
        Object syncObj = readField(editor, "sync");
        NBTTagCompound liveTerminal = (NBTTagCompound) readField(syncObj, "terminal");
        JsonObject step = json(stepFile);
        String actionName = step.get("action")
            .getAsString();
        String faultId = step.get("faultId")
            .getAsString();
        String expectStatus = step.get("expectStatus")
            .getAsString();
        boolean expectFaultActive = step.get("expectFaultActive")
            .getAsBoolean();
        boolean verifyBanner = step.get("verifyBanner")
            .getAsBoolean();

        if (faultAuthSentStep < faultAuthStep) {
            // For newly quarantined faults (steps 1 and 5), wait for live S2C terminal NBT sync first.
            if (faultAuthStep == 1 || faultAuthStep == 5) {
                if (!liveTerminal.getBoolean("PaymentFault") || !faultId.equals(liveTerminal.getString("FaultId"))) {
                    return true;
                }
            }
            if (verifyBanner) {
                verifyLiveFaultBanner(liveTerminal);
            }
            sendLiveFaultPacket(syncObj, actionName, faultId);
            faultAuthSentStep = faultAuthStep;
            return true;
        }

        if ((Boolean) readField(syncObj, "waiting")) return true;
        String actualStatus = (String) readField(syncObj, "status");
        CenterGraphTcpFixture.require(
            expectStatus.equals(actualStatus),
            "Live C2S " + actionName
                + " step "
                + faultAuthStep
                + " returned unexpected status: expected="
                + expectStatus
                + ", actual="
                + actualStatus);
        boolean actualFaultActive = liveTerminal.getBoolean("PaymentFault");
        CenterGraphTcpFixture.require(
            expectFaultActive == actualFaultActive,
            "Live S2C terminal PaymentFault mismatch after step " + faultAuthStep
                + ": expected="
                + expectFaultActive
                + ", actual="
                + actualFaultActive);
        Map<String, Object> ack = new LinkedHashMap<>();
        ack.put("step", faultAuthStep);
        ack.put("action", actionName);
        ack.put("status", actualStatus);
        ack.put("paymentFault", actualFaultActive);
        CenterGraphTcpFixture.write(receipts, "fault-ack-" + faultAuthStep + ".json", ack);
        liveFaultPacketCount++;
        faultAuthStep++;
        since = System.nanoTime();
        return true;
    }

    @SuppressWarnings({ "unchecked", "rawtypes" })
    private static void sendLiveFaultPacket(Object syncObj, String actionName, String faultId)
        throws ReflectiveOperationException {
        Class<? extends Enum> actionType = (Class<? extends Enum>) Class
            .forName("com.miaokatze.gtsr.common.gui.CenterGraphSync$Action");
        int opcode = Enum.valueOf(actionType, actionName)
            .ordinal();
        Object snapshot = readField(syncObj, "snapshot");
        long revision = (Long) readField(snapshot, "revision");
        TestLabReflect.set(syncObj, "waiting", true);
        TestLabReflect.set(syncObj, "status", "status.saving");
        ((SyncHandler<?>) syncObj).syncToServer(3, buffer -> {
            buffer.writeByte(opcode);
            buffer.writeLong(revision);
            buffer.writeLong(0L);
            buffer.writeInt(0);
            buffer.writeInt(0);
            buffer.writeStringToBuffer(faultId);
        });
    }

    private void verifyLiveFaultBanner(NBTTagCompound liveTerminal) throws ReflectiveOperationException {
        CenterGraphTcpFixture.require(
            liveTerminal.getBoolean("PaymentFault") && !liveTerminal.getString("FaultId")
                .isEmpty(),
            "Expected live server-synced quarantined fault in terminal NBT");
        Class<?> opText = Class.forName("com.miaokatze.gtsr.common.gui.CenterOperationText");
        Method pillMethod = opText.getDeclaredMethod("statusPill", NBTTagCompound.class);
        pillMethod.setAccessible(true);
        Object pill = pillMethod.invoke(null, liveTerminal);
        String label = (String) readField(pill, "label");
        String tooltip = (String) readField(pill, "tooltip");
        String summaryCode = liveTerminal.getString("FaultSummaryCode");
        String sanitized = CenterAdmissionFault
            .sanitizeSummaryCode("java.lang.RuntimeException: raw_secret\n\tat Foo.bar(Foo.java:10)");
        CenterGraphTcpFixture.require(
            net.minecraft.util.StatCollector.canTranslate(summaryCode)
                && net.minecraft.util.StatCollector
                    .translateToLocalFormatted(
                        "gtsr.ore_center.status.pill.fault",
                        net.minecraft.util.StatCollector.translateToLocal(summaryCode))
                    .equals(label)
                && !label.contains("Exception")
                && !label.contains("java.")
                && (tooltip == null || (!tooltip.contains("\tat ") && !tooltip.contains("Exception")))
                && !summaryCode.contains("Exception")
                && !summaryCode.contains("Secret.java")
                && sanitized != null
                && !sanitized.contains("RuntimeException")
                && !sanitized.contains("Foo.java"),
            "Live quarantine banner or fault summary leaked raw stacktrace: label=" + label + ", code=" + summaryCode);
        Method diagnostic = opText.getDeclaredMethod("nativeDiagnosticLine", NBTTagCompound.class);
        diagnostic.setAccessible(true);
        String nativeLine = (String) diagnostic.invoke(null, liveTerminal);
        CenterGraphTcpFixture.require(
            nativeLine.contains(net.minecraft.util.StatCollector.translateToLocal(summaryCode))
                && !nativeLine.contains("Exception")
                && !nativeLine.contains("java."),
            "Controller and terminal must display the same translated fault");
        verifiedFaultBanner = true;
    }

    private void verifyFaultBannerAndParity(NBTTagCompound terminal) {
        String idleName = terminal.getString("IdleReason");
        String idleKey = terminal.getString("IdleReasonKey");
        IdleReason parsed = IdleReason.fromName(idleName);
        CenterGraphTcpFixture.require(
            !idleName.isEmpty() && !idleKey.isEmpty()
                && parsed.name()
                    .equals(idleName)
                && CenterGraph.HANDOFF == -3,
            "Client terminal IdleReason/HANDOFF parity mismatch: idleName=" + idleName + ", idleKey=" + idleKey);
        verifiedIdleReasonParity = true;
    }

    private void finish(String error) {
        done = true;
        Map<String, Object> report = CenterGraphTcpFixture.report(runId, error == null ? "PASS" : "FAIL");
        report.put("phase", phase);
        report.put("error", error);
        report.put("lastTrace", lastTrace);
        report.put("projectedHints", projectedHints);
        report.put("controllerOverlay", controllerOverlay);
        report.put("verifiedCopper", verifiedCopper);
        report.put("verifiedEmptyBoardPanAndZoom", verifiedEmptyBoard);
        report.put("verifiedGraphHistory", verifiedGraphHistory);
        report.put("verifiedFaultBanner", verifiedFaultBanner);
        report.put("liveFaultPacketChecks", liveFaultPacketCount);
        report.put("verifiedIdleReasonParity", verifiedIdleReasonParity);
        report.put("nonOverlappingPresetCards", presetNodes);
        report.put("trialTicks", trialTicks);
        report.put("assemblySectors", verifiedAssemblyMask);
        report.put("pageFrames", pageFrames);
        if (frameProfile != null) report.put("frameProfile", frameProfile.report());
        report.put("reopenedFrame", error == null ? presetLoad ? "native-preset-stats.png" : FRAME : null);
        CenterGraphTcpFixture.write(receipts, "client-checks.json", report);
        mc.shutdown();
    }
}
