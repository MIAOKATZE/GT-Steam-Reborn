// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.main;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import com.miaokatze.gtsr.Tags;

import cpw.mods.fml.common.Mod;
import cpw.mods.fml.common.SidedProxy;
import cpw.mods.fml.common.event.FMLInitializationEvent;
import cpw.mods.fml.common.event.FMLLoadCompleteEvent;
import cpw.mods.fml.common.event.FMLMissingMappingsEvent;
import cpw.mods.fml.common.event.FMLPostInitializationEvent;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;
import cpw.mods.fml.common.event.FMLServerStartedEvent;
import cpw.mods.fml.common.event.FMLServerStartingEvent;
import cpw.mods.fml.common.event.FMLServerStoppedEvent;

/**
 * 模组主类
 * 负责模组的入口管理、生命周期事件分发以及代理类的初始化。
 */
@Mod(
    modid = GTSteamReborn.MODID,
    version = Tags.VERSION,
    name = "GTSteamReborn",
    acceptedMinecraftVersions = "[1.7.10]",
    dependencies = "required-after:miaokatzecore@[1.0.22,);required-before:gregtech;after:betterquesting;")
public class GTSteamReborn {

    // 模组唯一标识符 (Mod ID)
    public static final String MODID = "gtsr";

    // 日志记录器，用于输出模组运行信息
    public static final Logger LOG = LogManager.getLogger(MODID);

    // 代理类实例，用于处理客户端和服务端的差异化逻辑
    @SidedProxy(clientSide = "com.miaokatze.gtsr.main.ClientProxy", serverSide = "com.miaokatze.gtsr.main.CommonProxy")
    public static CommonProxy proxy;

    /**
     * 预初始化阶段 (PreInit)
     * 模组加载的最早阶段，通常用于读取配置、注册方块和物品。
     */
    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        // Early Core 1.0.22 builds lack the shared gun runtime despite carrying the same version.
        try {
            Class.forName(
                "com.miaokatze.miaokatzecore.api.firearm.Trigger",
                false,
                GTSteamReborn.class.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(
                "GTSR requires MIAOKATZE-Core with the firearm API. "
                    + "Use the matching Core JAR distributed with this release on both client and server.",
                missing);
        }
        proxy.preInit(event);
    }

    /**
     * 初始化阶段 (Init)
     * 在此阶段进行模组的详细设置，如注册配方、初始化数据结构等。
     */
    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        proxy.init(event);
    }

    /**
     * 后初始化阶段 (PostInit)
     * 处理与其他模组的交互，确保所有模组都已加载完毕后再进行最终配置。
     */
    @Mod.EventHandler
    public void postInit(FMLPostInitializationEvent event) {
        proxy.postInit(event);
        if (cpw.mods.fml.common.Loader.isModLoaded("postea")) {
            try {
                com.miaokatze.gtsr.common.dimension.prosperity.compatibility.ProsperityPosteaMigration.register(
                    cpw.mods.fml.common.Loader.instance()
                        .getConfigDir()
                        .toPath()
                        .resolve("gtsr/industrial-material-ids.cfg"));
            } catch (LinkageError incompatiblePostea) {
                LOG.warn("Optional legacy item migration requires a compatible Postea API", incompatiblePostea);
            }
        }
    }

    /**
     * 服务器启动阶段
     * 用于注册服务器端命令或处理服务器特有的初始化逻辑。
     */
    @Mod.EventHandler
    public void serverStarting(FMLServerStartingEvent event) {
        proxy.serverStarting(event);
    }

    /**
     * 服务器启动完成阶段
     * 整个 ServerStarting 波次（含 BQ default load 与第三方整库重载）结束后、
     * tick 循环与玩家登录前触发；BQ 任务注入迁移至此（BQ 任务整合规范 §6 条款 1）。
     */
    @Mod.EventHandler
    public void serverStarted(FMLServerStartedEvent event) {
        proxy.serverStarted(event);
    }

    /** Release terminal state after the final server tick, including integrated-server restarts. */
    @Mod.EventHandler
    public void serverStopped(FMLServerStoppedEvent event) {
        com.miaokatze.gtsr.common.gui.mui2.Mui2ServerActions.clear();
        com.miaokatze.gtsr.common.terminal.TerminalNet.clearServerState();
        com.miaokatze.gtsr.common.network.WandNet.clearServerState();
        com.miaokatze.gtsr.common.network.GTSRFXNet.clearServerState();
        com.miaokatze.gtsr.common.critical.CriticalDamageHighlights.onServerStopped();
        com.miaokatze.gtsr.common.dimension.prosperity.travel.SpacetimeTravel.resetServerState();
    }

    @Mod.EventHandler
    public void onMissingMappings(FMLMissingMappingsEvent event) {
        com.miaokatze.gtsr.common.isotope.IsotopeMaterials.handleMissingMappings(event);
    }

    /**
     * 模组加载完成阶段
     * 在所有模组都加载完成后调用，适合执行最终的兼容性检查或补救措施。
     */
    @Mod.EventHandler
    public void loadComplete(FMLLoadCompleteEvent event) {
        if (proxy != null) {
            try {
                proxy.loadComplete(event);
            } catch (Throwable t) {
                LOG.error("在 loadComplete 阶段调用代理类时发生错误", t);
            }
        }
    }
}
