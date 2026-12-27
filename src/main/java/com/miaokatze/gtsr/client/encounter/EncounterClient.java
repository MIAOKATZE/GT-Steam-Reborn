// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.encounter;

import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.IResourceManagerReloadListener;
import net.minecraftforge.client.event.FOVUpdateEvent;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.MinecraftForge;

import org.apache.commons.lang3.ArrayUtils;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Local HUD/music owner. Never sets vanilla BossStatus or cancels another mod's overlay. */
public final class EncounterClient extends Gui implements IResourceManagerReloadListener {

    private EntitySilentKing target;
    private final BattleScore music = new BattleScore();
    private final EchoBossOverlay echoOverlay = new EchoBossOverlay();

    // Darkerer checks this list when the local player changes dimensions. Preserve pack and GTMD exclusions.
    private static void preserveDusk() {
        if (!Loader.isModLoaded("darkerer")) return;
        try {
            var list = Class.forName("glowredman.darkerer.DarkererConfig")
                .getField("dimBlocklist");
            int[] ids = (int[]) list.get(null);
            if (!ArrayUtils.contains(ids, Config.prosperityDimId))
                list.set(null, ArrayUtils.add(ids, Config.prosperityDimId));
        } catch (ReflectiveOperationException | ClassCastException | LinkageError failure) {
            GTSteamReborn.LOG.warn("Could not exclude Prosperity from Darkerer", failure);
        }
    }

    public static void register() {
        preserveDusk();
        Minecraft mc = Minecraft.getMinecraft();
        RigRepository repository = new RigRepository("gtsr");
        EncounterClient owner = new EncounterClient();
        CombatEffects.gravityReceiver = GravityView::receive;
        IReloadableResourceManager resources = (IReloadableResourceManager) mc.getResourceManager();
        resources.registerReloadListener(repository);
        resources.registerReloadListener(owner);
        RenderingRegistry
            .registerEntityRenderingHandler(EntitySilentKing.class, new EncounterEntityRenderer(repository, "dc-10"));
        RenderingRegistry.registerEntityRenderingHandler(
            EntityResidualOathguard.class,
            new EncounterEntityRenderer(repository, "dr-09"));
        RenderingRegistry.registerEntityRenderingHandler(
            com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho.class,
            new EchoEntityRenderer(repository));
        RenderingRegistry.registerEntityRenderingHandler(
            com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoCombatProjectile.class,
            new EchoProjectileRenderer());
        SealedChestRenderer sealedChest = new SealedChestRenderer();
        UnsealedChestRenderer unsealedChest = new UnsealedChestRenderer();
        ClientRegistry.bindTileEntitySpecialRenderer(TileEntitySealedChest.class, sealedChest);
        ClientRegistry.bindTileEntitySpecialRenderer(TileEntityUnsealedChest.class, unsealedChest);
        com.miaokatze.gtsr.client.architecture.BlockModelItemRenderer.register(
            com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry.sealedChest,
            sealedChest::renderItemModel);
        com.miaokatze.gtsr.client.architecture.BlockModelItemRenderer.register(
            com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterRegistry.unsealedChest,
            () -> unsealedChest.renderModel(0));
        CubeRuneParticle cubes = new CubeRuneParticle();
        MinecraftForge.EVENT_BUS.register(cubes);
        FMLCommonHandler.instance()
            .bus()
            .register(cubes);
        MinecraftForge.EVENT_BUS.register(owner);
        FMLCommonHandler.instance()
            .bus()
            .register(owner);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onMusic(PlaySoundEvent17 event) {
        RoyalCue.listen(event);
        if (event.category == SoundCategory.MUSIC && event.result != null
            && Minecraft.getMinecraft()
                .func_152345_ab()
            && !music.allowMusic(event.result)) event.result = null;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public void pressureFov(FOVUpdateEvent event) {
        if (event.entity.worldObj != null && event.entity.worldObj.provider instanceof WorldProviderProsperityRuins)
            CrushFeedback.correct(event);
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        EncounterSignals.tick();
        GravityView.tick(mc);
        GripInterpolation.tick(mc);
        BossSkillVisuals.tick();
        target = null;
        if (mc.theWorld != null && mc.thePlayer != null
            && mc.theWorld.provider instanceof WorldProviderProsperityRuins) {
            double distance = 55 * 55;
            List<?> entities = mc.theWorld.loadedEntityList;
            for (Object object : entities) {
                if (!(object instanceof EntitySilentKing)) continue;
                EntitySilentKing king = (EntitySilentKing) object;
                int state = king.getEncounterState();
                double d = mc.thePlayer.getDistanceSqToEntity(king);
                if (!king.isDead && !king.awaitingChallenge() && state != EntitySilentKing.DEFEATED && d < distance) {
                    target = king;
                    distance = d;
                }
            }
        }
        CrushFeedback.tick(mc, target);
        RoyalCue.tick(mc, target);
        var scene = EncounterSignals.scene();
        BattleCamera.tick(mc, scene);
        music.tick(mc, scene);
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal scene = EncounterSignals.scene();
        if (scene != null) {
            BattleCamera.edges(event);
            echoOverlay.drawScene(event, scene);
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null
            || !(mc.theWorld.provider instanceof WorldProviderProsperityRuins)) return;
        if (target != null && !target.isDead && target.worldObj == mc.theWorld) {
            echoOverlay.drawKing(event, target);
            return;
        }
        com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho legacy = EchoBossOverlay.nearest(mc);
        if (legacy != null) echoOverlay.draw(event, legacy);
    }

    @Override
    public void onResourceManagerReload(IResourceManager manager) {
        BattleCamera.clear();
        RoyalCue.clear();
        // Active grips are connection-bound simulation state. Reloading the texture atlas must not free the player.
        music.reset(Minecraft.getMinecraft());
        target = null;
        BossSkillVisuals.clear();
    }
}
