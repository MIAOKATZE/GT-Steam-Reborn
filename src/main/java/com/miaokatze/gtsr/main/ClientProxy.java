// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.main;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.client.HubBindClientHandler;
import com.miaokatze.gtsr.client.gui.terminal.GuiAggregatorConfigScreen;
import com.miaokatze.gtsr.client.travel.SpacetimeClient;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.fx.GTSRFXEngine;
import com.miaokatze.gtsr.common.gui.terminal.ContainerAggregatorConfig;
import com.miaokatze.gtsr.common.machine.MTECrustMatterAggregator;
import com.miaokatze.gtsr.common.tick.SingularityClientFXHandler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;

/**
 * 客户端代理类
 * 继承自 CommonProxy，用于处理仅在客户端（Client Side）执行的逻辑。
 * 例如：渲染注册、按键绑定、GUI 打开等。
 */
public class ClientProxy extends CommonProxy {

    @Override
    public net.minecraft.entity.Entity getRenderCamera(World world) {
        net.minecraft.entity.Entity camera = net.minecraft.client.Minecraft.getMinecraft().renderViewEntity;
        return camera != null && camera.worldObj == world ? camera : null;
    }

    @Override
    public void emitReviewedExhaust(gregtech.api.interfaces.metatileentity.IMetaTileEntity owner,
        com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing facing, long tick, boolean working) {
        com.miaokatze.gtsr.client.workeffects.ReviewedExhaust.tick(owner, facing, tick, -1, working, 0);
    }

    @Override
    public void renderMachineVisual(com.miaokatze.gtsr.common.machinevisual.MachineVisualHost host, double x, double y,
        double z, float partialTick) {
        boolean projection = host instanceof com.miaokatze.gtsr.common.machine.MTEIsotopeSource
            || host instanceof com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;
        if (!projection)
            com.miaokatze.gtsr.client.machinevisual.MachineVisualRenderer.render(host, x, y, z, partialTick);
        if (projection || host instanceof com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor)
            com.miaokatze.gtsr.client.singularity.IsotopeSites.render(host, x, y, z, partialTick);
    }

    @Override
    public void observeMachineVisual(com.miaokatze.gtsr.common.machinevisual.MachineVisualHost host, long tick) {
        com.miaokatze.gtsr.client.machinevisual.MachineVisualClient.observe(host, tick);
    }

    @Override
    public void receiveMachineVisual(com.miaokatze.gtsr.common.machinevisual.MachineVisualSnapshot snapshot) {
        com.miaokatze.gtsr.client.machinevisual.MachineVisualClient.receive(snapshot);
    }

    @Override
    public void receiveVirtualStructure(com.miaokatze.gtsr.common.machinevisual.VirtualStructureFrame frame,
        Object connection) {
        com.miaokatze.gtsr.client.machinevisual.VirtualStructureClient.receive(frame, connection);
    }

    @Override
    public void receiveFireboxes(com.miaokatze.gtsr.common.machinevisual.FireboxFrame frame, Object connection) {
        com.miaokatze.gtsr.client.machinevisual.VirtualStructureClient.receiveFireboxes(frame, connection);
    }

    @Override
    public void receiveCriticalDamageHighlights(com.miaokatze.gtsr.common.critical.CriticalDamageHighlights.Frame frame,
        Object connection) {
        com.miaokatze.gtsr.client.critical.CriticalDamageHighlightClient.receive(frame, connection);
    }

    @Override
    public int[] getScaledViewport(int defaultWidth, int defaultHeight) {
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        return new int[] { viewport.getScaledWidth(), viewport.getScaledHeight() };
    }

    @Override
    public void mountCriticalTerminalUi(com.cleanroommc.modularui.screen.ModularPanel panel,
        com.cleanroommc.modularui.value.sync.PanelSyncManager manager, boolean loom,
        java.util.function.IntFunction<com.cleanroommc.modularui.widgets.layout.Flow> mainColumnFactory,
        java.util.function.Supplier<String> armedAction) {
        var skin = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial();
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        int loomHeight = loom
            ? com.miaokatze.gtsr.common.gui.CriticalLoomTerminalLayout.contentHeight(viewport.getScaledWidth())
            : com.miaokatze.gtsr.common.gui.CriticalLoomTerminalLayout.NARROW_CONTENT_HEIGHT;
        panel.child(mainColumnFactory.apply(loomHeight));
        if (loom) com.miaokatze.gtsr.common.gui.CriticalLoomTerminalLayout
            .mount(panel, skin, true, viewport.getScaledWidth(), viewport.getScaledHeight());
        else com.miaokatze.gtsr.common.gui.CriticalTerminalTelemetry
            .mount(panel, manager, skin, viewport.getScaledWidth(), viewport.getScaledHeight(), armedAction);
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.skin(panel, skin);
    }

    @Override
    public void mountCriticalLoomMachineUi(com.cleanroommc.modularui.screen.ModularPanel panel,
        java.util.function.Supplier<String> title, String inventoryTitle) {
        var skin = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial();
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        com.miaokatze.gtsr.common.gui.CriticalLoomMachineLayout
            .mount(panel, skin, viewport.getScaledWidth(), viewport.getScaledHeight(), title, inventoryTitle);
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.skin(panel, skin);
    }

    @Override
    public void skinCenterPresetDialog(com.cleanroommc.modularui.screen.ModularPanel dialog, int maxWidth,
        int maxHeight) {
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        dialog.size(
            Math.min(maxWidth, viewport.getScaledWidth() - 12),
            Math.min(maxHeight, viewport.getScaledHeight() - 12));
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi
            .skin(dialog, com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial());
    }

    @Override
    public void mountCenterTerminalUi(com.cleanroommc.modularui.screen.ModularPanel panel) {
        var skin = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial();
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        com.miaokatze.gtsr.common.gui.CenterTerminalLayout
            .mount(panel, skin, viewport.getScaledWidth(), viewport.getScaledHeight());
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.skin(panel, skin);
    }

    @Override
    public void mountAggregatorTerminalUi(com.cleanroommc.modularui.screen.ModularPanel window,
        com.cleanroommc.modularui.widget.ParentWidget<?> panel, java.util.function.BooleanSupplier hasConfiguration,
        java.util.function.BooleanSupplier hasOrePool, java.util.function.Supplier<String> receiptKey,
        java.util.function.Supplier<String> steamDetail) {
        var skin = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial();
        var viewport = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport();
        var surfaces = skin.skin()
            .surfaces();
        com.miaokatze.gtsr.common.gui.mui2.inventory.AggregatorTerminalLayout.mount(
            window,
            panel,
            skin,
            viewport.getScaledWidth(),
            viewport.getScaledHeight(),
            surfaces.card(),
            surfaces.scrollbarThumb(),
            skin.skin()
                .palette()
                .textTitle(),
            surfaces.tabActive(),
            hasConfiguration,
            hasOrePool,
            receiptKey,
            steamDetail);
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.skin(window, skin);
    }

    @Override
    public void mountWorkerTerminalUi(com.cleanroommc.modularui.screen.ModularPanel panel,
        java.util.function.BooleanSupplier miner,
        java.util.function.Supplier<com.miaokatze.gtsr.common.gui.mui2.worker.WorkerUiSnapshot> snapshots,
        java.util.function.Supplier<String> receiptKey) {
        var skin = com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.industrial();
        com.miaokatze.gtsr.common.gui.mui2.worker.WorkerTerminalLayout.mount(
            panel,
            skin,
            com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.viewport()
                .getScaledWidth(),
            miner,
            snapshots,
            receiptKey);
        com.miaokatze.gtsr.common.gui.mui2.V9MachineUi.skin(panel, skin);
    }

    @Override
    public gregtech.api.interfaces.ITexture getFluidWindowTexture(net.minecraftforge.fluids.Fluid fluid) {
        return com.miaokatze.gtsr.common.util.GTSRFluidWindowTexture.getOrCreate(fluid);
    }

    @Override
    public boolean isCriticalNightSampling(World world) {
        return com.miaokatze.gtsr.client.critical.CriticalNightClient.isSampling(world);
    }

    @Override
    public boolean isCriticalNightSamplingMidnight(World world) {
        return com.miaokatze.gtsr.client.critical.CriticalNightClient.isSamplingMidnight(world);
    }

    @Override
    public long getCriticalNightSampledTime(World world) {
        return com.miaokatze.gtsr.client.critical.CriticalNightClient.sampledTime(world);
    }

    @Override
    public void clearCriticalNightClient(World world) {
        com.miaokatze.gtsr.client.critical.CriticalNightClient.clear(world);
    }

    @Override
    public void mountIsotopeTerminalUi(Object model, com.cleanroommc.modularui.screen.ModularPanel panel) {
        com.miaokatze.gtsr.common.gui.IsotopeTerminal.mountClientLayout(model, panel);
    }

    @Override
    public com.cleanroommc.modularui.screen.ModularPanel createHubTerminalClientPanel(
        com.miaokatze.gtsr.common.terminal.TerminalUiType type,
        com.miaokatze.gtsr.common.gui.mui2.hub.HubTerminalSession session,
        gregtech.api.interfaces.metatileentity.IMetaTileEntity machine) {
        if (type == com.miaokatze.gtsr.common.terminal.TerminalUiType.CACHE_NODE) {
            return com.miaokatze.gtsr.common.gui.mui2.hub.CacheNodeTerminalPanel.createEditorPanel(session, machine);
        }
        return new com.miaokatze.gtsr.common.gui.mui2.hub.HubWorkspacePanel(type, session);
    }

    @Override
    public EntityPlayer getClientPlayer() {
        return com.miaokatze.gtsr.client.gui.CenterTerminalClient.player();
    }

    @Override
    public java.util.List<net.minecraft.item.ItemStack> getCenterItemCatalog() {
        return com.miaokatze.gtsr.client.gui.CenterTerminalClient.catalog();
    }

    @Override
    public java.util.List<String> wrapAirCompressorSourceInfo(String source, int width) {
        return com.miaokatze.gtsr.client.nei.AirCompressorSourceInfo.wrap(source, width);
    }

    @Override
    protected void registerCreatureRenderers() {
        com.miaokatze.gtsr.common.dimension.prosperity.entity.GTSRCreatureRenderers.registerAll();
    }

    /**
     * 初始化阶段 (Init)
     * 在此阶段注册客户端特定的事件处理器，如 HUD 渲染器。
     */
    @Override
    public void init(FMLInitializationEvent event) {
        // 调用父类的 init 方法，确保通用逻辑正常执行
        super.init(event);
        com.miaokatze.gtsr.client.machinevisual.MachineVisualClient.register();
        com.miaokatze.gtsr.client.machinevisual.VirtualStructureClient.register();
        com.miaokatze.gtsr.client.critical.CriticalDamageHighlightClient.register();
        com.miaokatze.gtsr.client.workeffects.WorkEffectRenderer.listen();
        FMLCommonHandler.instance()
            .bus()
            .register(new com.miaokatze.gtsr.client.workeffects.CloudParticleQueue());
        com.miaokatze.gtsr.client.tooltip.GTSRTooltipHandler.register();
        com.miaokatze.gtsr.client.critical.CriticalControllerRenderer.register();
        com.miaokatze.gtsr.client.critical.CriticalMaterialRenderer.register();
        com.miaokatze.gtsr.client.nei.CriticalNEIShowcase.registerReloadListener();
        SpacetimeClient.register();
        com.miaokatze.gtsr.client.travel.SpacetimeBeaconRenderer.register();
        com.miaokatze.gtsr.client.critical.IrradiatedDustRenderer.register();
        com.miaokatze.gtsr.client.lore.CausalFragmentRenderer.register();
        com.miaokatze.gtsr.client.weapons.PortableWeaponClient.register();
        com.miaokatze.gtsr.client.weapons.PortableWeaponRenderer.register();
        com.miaokatze.gtsr.client.architecture.RuinsArchitectureRenderer.registerRenderer();
        com.miaokatze.gtsr.client.architecture.RemasterBlockRenderer.registerRenderer();
        com.miaokatze.gtsr.client.architecture.RemasterSpawnerRenderer.registerRenderer();
        com.miaokatze.gtsr.client.lore.FictionSky fictionSky = new com.miaokatze.gtsr.client.lore.FictionSky();
        MinecraftForge.EVENT_BUS.register(fictionSky);
        FMLCommonHandler.instance()
            .bus()
            .register(fictionSky);
        com.miaokatze.gtsr.client.encounter.EncounterClient.register();
        com.miaokatze.gtsr.client.encounter.LifeDisintegrationHud.register();
        com.miaokatze.gtsr.client.echo.CombatEffectsClient.register();
        com.miaokatze.gtsr.client.echo.TechniqueAudio.register();
        com.miaokatze.gtsr.client.encounter.CausalBlade.register();
        com.miaokatze.gtsr.client.echo.CourtHeat.register();
        com.miaokatze.gtsr.client.encounter.CourtStasisView.register();
        com.miaokatze.gtsr.client.singularity.SingularityRenderer.register();

        FMLCommonHandler.instance()
            .bus()
            .register(new SingularityClientFXHandler());

        MinecraftForge.EVENT_BUS.register(GTSRFXEngine.instance());
        MinecraftForge.EVENT_BUS.register(new HubBindClientHandler());
        FMLCommonHandler.instance()
            .bus()
            .register(GTSRFXEngine.instance());

        GTSteamReborn.LOG.info("[2/3] 客户端初始化完成");
    }

    /** 后初始化阶段 (PostInit)。 */
    @Override
    public void postInit(FMLPostInitializationEvent event) {
        super.postInit(event);
        com.miaokatze.gtsr.client.weapons.WeaponKeys.register();
        com.miaokatze.gtsr.client.tooltip.GTSRTooltipCatalog.initialize();
        com.miaokatze.gtsr.client.tooltip.GTSRReviewedPages.initialize();

        codechicken.nei.api.API
            .hideItem(new net.minecraft.item.ItemStack(com.miaokatze.gtsr.common.critical.CriticalRenderAnchors.BLOCK));

        hideCriticalMaterialItems();
        for (net.minecraft.block.Block block : com.miaokatze.gtsr.common.dimension.prosperity.architecture.RuinsArchitecture
            .legacyVisualBlocks()) {
            codechicken.nei.api.API.hideItem(new net.minecraft.item.ItemStack(block));
        }
        for (net.minecraft.block.Block block : com.miaokatze.gtsr.common.dimension.prosperity.architecture.RoyalArchitecture
            .legacyVisualBlocks()) {
            codechicken.nei.api.API.hideItem(new net.minecraft.item.ItemStack(block));
        }

        com.miaokatze.gtsr.register.GTSRItemOrderCatalog.retiredDisplays(codechicken.nei.api.API::hideItem);
        // Keep all legacy MTE IDs registered, while hiding the five frozen controllers from NEI.
        for (GTSRItemList frozen : new GTSRItemList[] { GTSRItemList.CriticalProcessing, GTSRItemList.CriticalEntangler,
            GTSRItemList.CriticalDimension, GTSRItemList.CriticalAssembly, GTSRItemList.CriticalAccelerator }) {
            codechicken.nei.api.API.hideItem(frozen.get(1));
        }

        GTSteamReborn.LOG.info("[3/3] 客户端后初始化完成。");
    }

    private static void hideCriticalMaterialItems() {
        for (String id : com.miaokatze.gtsr.common.critical.CriticalMaterialDefinitions.catalog()
            .definitions()
            .keySet()) {
            if (!com.miaokatze.gtsr.common.critical.CriticalMaterialCatalog.current()
                .visibleInNei(id))
                codechicken.nei.api.API.hideItem(
                    new net.minecraft.item.ItemStack(
                        com.miaokatze.gtsr.common.critical.CriticalMaterials.block(id, false)));
        }
    }

    /**
     * 聚合器终端配置界面的客户端构造（terminal-native-ui N35/N14，FML IGuiHandler 委托）。
     * <p>
     * 仅由 {@code AggregatorGuiHandler#getClientGuiElement} 在客户端调用（FML openGui 双端
     * 配对的客户端半边）：解析锚点 TE（基 TE + 机器类双校验，与服务端 getServerGuiElement
     * 同口径）→ 构造 {@link ContainerAggregatorConfig} + {@link GuiAggregatorConfigScreen}。
     * 本类只在客户端加载（@SidedProxy），client 包 GUI 实例仅在此构造（PLAN §4.7-4）；
     * TE 不符返回 null（FML 静默不开界面，与服务端守卫一致）。
     */
    public static Object createAggregatorConfigClientGui(EntityPlayer player, World world, int x, int y, int z) {
        TileEntity te = world.getTileEntity(x, y, z);
        if (!(te instanceof IGregTechTileEntity base)) {
            return null;
        }
        if (!(base.getMetaTileEntity() instanceof MTECrustMatterAggregator aggregator)) {
            return null;
        }
        return new GuiAggregatorConfigScreen(new ContainerAggregatorConfig(player, aggregator));
    }

}
