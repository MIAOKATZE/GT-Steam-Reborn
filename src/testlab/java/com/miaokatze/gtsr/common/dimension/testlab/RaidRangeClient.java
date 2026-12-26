// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.monster.EntityIronGolem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.client.weapons.PortableWeaponClient;
import com.miaokatze.gtsr.client.weapons.outpost.EntityMuzzleFlash;
import com.miaokatze.gtsr.common.dimension.testlab.RaidRange.Stage;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;
import com.miaokatze.gtsr.common.weapons.WeaponNetwork;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Each client reads its own production HUD state, effects and tracked entities. */
@SideOnly(Side.CLIENT)
public final class RaidRangeClient {

    private final Minecraft mc = Minecraft.getMinecraft();
    private boolean active, focus, hidden, crosshair, customHud;
    private int view, baseline, ticks, qlzStart;
    private float yaw, pitch;
    private Stage stage;
    private boolean reloadSeen, effectSeen, captured, windowSeen, projectileSeen, nodeSeen, fieldSeen;

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void overlay(RenderGameOverlayEvent.Pre event) {
        if (event.type != RenderGameOverlayEvent.ElementType.CROSSHAIRS || mc.currentScreen != null) return;
        crosshair = true;
        if (event.isCanceled() && PortableWeaponClient.snapshot(mc.thePlayer) != null) customHud = true;
    }

    void restore() {
        if (!active) return;
        MinecraftForge.EVENT_BUS.unregister(this);
        mc.inGameHasFocus = focus;
        mc.gameSettings.hideGUI = hidden;
        mc.gameSettings.thirdPersonView = view;
        if (mc.thePlayer != null) {
            mc.thePlayer.rotationYaw = yaw;
            mc.thePlayer.rotationPitch = pitch;
        }
        active = false;
    }

    boolean arrived(boolean pilot, Map<String, Object> report) {
        String name = pilot ? RaidSync.WATCH : RaidSync.PILOT;
        EntityPlayer peer = mc.theWorld.getPlayerEntityByName(name);
        boolean tracked = peer != null && peer.isEntityAlive()
            && mc.theWorld.getEntityByID(peer.getEntityId()) == peer
            && RaidSync.uuid(name)
                .equals(peer.getUniqueID())
            && mc.thePlayer.getDistanceSqToEntity(peer) < 100;
        boolean floor = RaidRange.supported(mc.theWorld);
        report.put("trackedPeer", tracked);
        report.put("rangeFloor", floor);
        return tracked && floor;
    }

    boolean tick(int step, boolean pilot, Map<String, Object> report) throws Exception {
        if (!active) {
            focus = mc.inGameHasFocus;
            hidden = mc.gameSettings.hideGUI;
            view = mc.gameSettings.thirdPersonView;
            yaw = mc.thePlayer.rotationYaw;
            pitch = mc.thePlayer.rotationPitch;
            MinecraftForge.EVENT_BUS.register(this);
            active = true;
            // Let the physical input owner release its last trigger before the first scripted reload.
            mc.inGameHasFocus = false;
            return false;
        }
        if (stage != Stage.at(step)) {
            stage = Stage.at(step);
            if (stage == Stage.QLZ04_LOAD) qlzStart = baseline;
            ticks = 0;
            crosshair = customHud = reloadSeen = effectSeen = captured = windowSeen = false;
            projectileSeen = nodeSeen = fieldSeen = false;
            report.put("stage", stage.name());
        }
        // The production sender polls physical LWJGL buttons. Isolate it to avoid interleaved releases.
        mc.inGameHasFocus = false;
        mc.gameSettings.hideGUI = false;
        mc.gameSettings.thirdPersonView = 0;
        mc.thePlayer.rotationYaw = pilot ? 0 : 110;
        mc.thePlayer.rotationPitch = pilot ? 0 : 5;
        if (mc.currentScreen != null) return false;
        EntityPlayer shooter = mc.theWorld.getPlayerEntityByName(RaidSync.PILOT);
        report.put("shooterSeen", shooter != null);
        if (shooter == null || (shooter == mc.thePlayer) != pilot) return false;
        boolean equipped = PortableWeapons.kind(shooter.getHeldItem()) == stage.kind;
        report.put("weaponSeen", equipped);
        if (!equipped) return false;
        Snapshot s = PortableWeaponClient.snapshot(shooter);
        boolean changeFeed = stage.switching() && stage.kind == WeaponKind.QLZ04;
        boolean load = stage.equip() && stage.kind.reloadTicks > 0 || changeFeed;
        int shots = s == null || stage.equip() ? 0 : s.shotSerial - baseline;
        if (pilot) {
            WeaponNetwork.sendControls(
                shooter.inventory.currentItem,
                stage.minimumShots > 0 && shots < stage.minimumShots,
                false,
                load && !changeFeed && ticks == 0,
                false,
                stage.switching() && ticks == 0,
                shooter.rotationYaw,
                shooter.rotationPitch);
        } else if (PortableWeaponClient.snapshot(mc.thePlayer) != null)
            throw new IllegalStateException("Observer inherited gun HUD");
        ticks++;
        if (s == null || s.entityId != shooter.getEntityId() || s.kind != stage.kind.id) return false;
        report.put("entity", s.entityId);
        report.put("serial", s.shotSerial);
        report.put("shots", shots);
        report.put("magazine", s.magazine);
        report.put("reserve", s.reserve);
        report.put("mode", s.mode);
        report.put("shotAge", s.shotAge);
        report.put("beamTicks", s.beamTicks);
        report.put("weaponHud", customHud);
        if (load && s.reloadTicks > 0
            && s.reloadDuration == (stage == Stage.QLZ04_DRUM ? 88 : stage.kind.reloadTicks)
            && !reloadSeen
            && PortableWeaponClient.reloadProgress(shooter, 0) > .25F) {
            if (changeFeed) {
                if (s.mode != stage.mode() || s.magazine != 0 || s.reserve != 60 - (baseline - qlzStart)) return false;
                report.put("refunded", s.reserve);
            }
            reloadSeen = true;
            report.put("reloadTicks", s.reloadTicks);
            RaidClient.frame(stage.name() + "-reload");
        }
        if (stage.minimumShots > 0) observe(shooter, s, shots, report);
        if (ticks < 6 || !crosshair
            || customHud != pilot
            || load && !reloadSeen
            || shots < stage.minimumShots
            || s.ammoType != 0
            || s.mode != stage.mode()
            || s.reloadTicks != 0
            || s.magazine != stage.magazine(shots)
            || s.reserve != stage.reserve(shots, s.shotSerial - qlzStart)) return false;
        if (pilot) {
            int stock = RaidRange.stock(shooter, stage.kind);
            report.put("inventory", stock);
            if (s.reserve != stock) return false;
        }
        if (stage.minimumShots > 0 && (!effectSeen || s.shotAge < 10)) return false;
        if (stage == Stage.P1017_LOAD) {
            if (s.drawTicks < WeaponMode.DRAW_TICKS) return false;
            report.put("drawTicks", s.drawTicks);
        }
        if (stage == Stage.P1017_FIRE && !(projectileSeen && nodeSeen)) return false;
        if (stage == Stage.P1225_FIELD && !fieldSeen) return false;
        if (stage == Stage.P1225_SWITCH && s.shotCooldown != 0) return false;
        if (stage == Stage.P1225_BEAM && (!windowSeen || s.beamTicks <= 0 || s.chargeTicks != 0)) return false;
        if (stage == Stage.P1225_EXPIRED && (s.beamTicks != 0 || beam(shooter) != null)) return false;
        if (stage == Stage.QLZ04_DRUM_FIRE && s.shotInterval != 4) return false;
        if (stage == Stage.QLZ04_DRUM || stage == Stage.QLZ04_DRUM_FIRE) RaidClient.frame(stage.name() + "-indexed");
        baseline = s.shotSerial;
        if (step == RaidRange.LAST) restore();
        return true;
    }

    private void observe(EntityPlayer shooter, Snapshot s, int shots, Map<String, Object> report) throws Exception {
        for (Object entity : mc.theWorld.loadedEntityList) {
            if (entity instanceof EntityIronGolem) {
                EntityIronGolem target = (EntityIronGolem) entity;
                if (target.getHealth() < target.getMaxHealth()) {
                    report.put("target", target.getEntityId());
                    report.put("hpAfter", target.getHealth());
                }
            } else if (entity instanceof EntityMuzzleFlash) {
                EntityMuzzleFlash flash = (EntityMuzzleFlash) entity;
                if (flash.kind == stage.kind && !flash.critical && !flash.isDead) effectSeen = true;
            } else if (entity instanceof EntityWeaponProjectile) {
                EntityWeaponProjectile projectile = (EntityWeaponProjectile) entity;
                if (projectile.kind() == stage.kind && !projectile.critical() && projectile.mode() == stage.mode()) {
                    projectileSeen = true;
                    report.put("projectile", projectile.getEntityId());
                }
            } else if (stage == Stage.P1017_FIRE && entity instanceof EntityWeaponSingularity) {
                EntityWeaponSingularity node = (EntityWeaponSingularity) entity;
                if (!node.critical() && !node.unstable() && !node.isDead && node.life() >= 8 && !nodeSeen) {
                    nodeSeen = true;
                    report.put("gravityNode", node.getEntityId());
                    RaidClient.frame(stage.name() + "-gravity");
                }
            } else if (stage == Stage.P1225_FIELD && entity instanceof EntityContainmentField) {
                EntityContainmentField field = (EntityContainmentField) entity;
                if (!field.isDead && field.posZ > 32) {
                    fieldSeen = true;
                    report.put("field", field.getEntityId());
                }
            }
        }
        if (stage.kind == WeaponKind.CONTAINMENT) {
            Object beam = beam(shooter);
            if (beam != null && TestLabReflect.field(beam, "player") == shooter
                && (boolean) TestLabReflect.field(beam, "continuous") == (stage == Stage.P1225_BEAM)) effectSeen = true;
            if (stage == Stage.P1225_BEAM && !windowSeen
                && shots >= 10
                && shots <= 25
                && s.reserve == 2
                && s.beamTicks > 0
                && s.shotInterval == 4) {
                windowSeen = true;
                report.put("firstWindowRemaining", s.beamTicks);
                report.put("firstWindowReserve", s.reserve);
                RaidClient.frame(stage.name() + "-sustained");
            }
        }
        report.put("fx", effectSeen);
        if (!captured && effectSeen && shots > 0 && s.shotAge >= 1) {
            captured = true;
            report.put("spin", s.spin);
            report.put("heat", s.heat);
            RaidClient.frame(stage.name() + "-shot");
        }
    }

    // A beam has no world entity. Read the renderer's actual beam, without replacing the network sink.
    private static Object beam(EntityPlayer shooter) throws ReflectiveOperationException {
        Object visuals = TestLabReflect.field(PortableWeaponClient.class, "VISUALS");
        Object fields = TestLabReflect.field(visuals, "fields");
        return ((Map<?, ?>) TestLabReflect.field(fields, "beams")).get(shooter.getEntityId());
    }
}
