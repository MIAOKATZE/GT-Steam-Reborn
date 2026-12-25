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
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;

import cpw.mods.fml.client.registry.ClientRegistry;
import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;

/** Local HUD/music owner. Never sets vanilla BossStatus or cancels another mod's overlay. */
public final class EncounterClient extends Gui implements IResourceManagerReloadListener {

    private EntitySilentKing target;
    private final BattleScore music = new BattleScore();
    private final EchoBossOverlay echoOverlay = new EchoBossOverlay();

    public static void register() {
        Minecraft mc = Minecraft.getMinecraft();
        RigRepository repository = new RigRepository("gtsr");
        EncounterClient owner = new EncounterClient();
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
        if (event.category == SoundCategory.MUSIC && event.result == event.sound
            && Minecraft.getMinecraft()
                .func_152345_ab()
            && !music.allowMusic(event.sound)) event.result = null;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        EncounterSignals.tick();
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
                if (!king.isDead && state != 0 && state != 4 && d < distance) {
                    target = king;
                    distance = d;
                }
            }
        }
        music.tick(mc, EncounterSignals.scene());
    }

    @SubscribeEvent
    public void overlay(RenderGameOverlayEvent.Post event) {
        if (event.type != RenderGameOverlayEvent.ElementType.ALL) return;
        com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal scene = EncounterSignals.scene();
        if (scene != null) {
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
        music.reset(Minecraft.getMinecraft());
        target = null;
        BossSkillVisuals.clear();
    }
}
