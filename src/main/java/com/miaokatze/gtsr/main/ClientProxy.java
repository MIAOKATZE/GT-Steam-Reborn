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
        if (!(host instanceof com.miaokatze.gtsr.common.machine.MTEIsotopeSource))
            com.miaokatze.gtsr.client.machinevisual.MachineVisualRenderer.render(host, x, y, z, partialTick);
        if (host instanceof com.miaokatze.gtsr.common.machine.MTEIsotopeSource
            || host instanceof com.miaokatze.gtsr.common.machine.MTEFluidFuelReactor)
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
