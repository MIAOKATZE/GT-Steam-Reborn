// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.event.RenderWorldLastEvent;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.client.encounter.GravityView;
import com.miaokatze.gtsr.client.weapons.outpost.CurvedAimTrajectoryRenderer;
import com.miaokatze.gtsr.client.weapons.outpost.EffectBudgets;
import com.miaokatze.gtsr.client.weapons.outpost.EntityMuzzleFlash;
import com.miaokatze.gtsr.client.weapons.outpost.EntityVisualCasing;
import com.miaokatze.gtsr.client.weapons.outpost.FxEntityWorldPass;
import com.miaokatze.gtsr.client.weapons.outpost.GatlingFxProfile;
import com.miaokatze.gtsr.client.weapons.outpost.MotorLoopSound;
import com.miaokatze.gtsr.client.weapons.outpost.ProjectileTrailFx;
import com.miaokatze.gtsr.client.weapons.outpost.QlzImpactFx;
import com.miaokatze.gtsr.client.weapons.outpost.RenderMuzzleFlash;
import com.miaokatze.gtsr.client.weapons.outpost.RenderVisualCasing;
import com.miaokatze.gtsr.client.weapons.outpost.SmokePuffEntity;
import com.miaokatze.gtsr.client.weapons.outpost.SoundDistancePolicy;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponProjectile;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;

import cpw.mods.fml.client.registry.RenderingRegistry;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** Portable wiring for GT-Outpost (MiaoKatze, originally AGPL-3.0-or-later) source FX. */
public final class WeaponVisuals {

    private final List<EntityVisualCasing> casings = new ArrayList<>();
    private final List<EntityMuzzleFlash> flashes = new ArrayList<>();
    private final List<Effect> heldShots = new ArrayList<>();
    private final WeaponFieldFx fields = new WeaponFieldFx();

    private static final class Motor {

        final EntityPlayer player;
        final MotorLoopSound sound = new MotorLoopSound();
        long attempt;

        Motor(EntityPlayer player) {
            this.player = player;
        }
    }

    private final Map<Integer, Motor> motors = new LinkedHashMap<>();
    private final Map<Integer, MotorLoopSound> charges = new LinkedHashMap<>();
    private boolean localChargeAllowed;
    private boolean localMotorAllowed;
    private int localSlot = -1;
    private int shotBudget;

    public void register() {
        RenderingRegistry.registerEntityRenderingHandler(EntityVisualCasing.class, new RenderVisualCasing());
        RenderingRegistry.registerEntityRenderingHandler(EntityMuzzleFlash.class, new RenderMuzzleFlash());
    }

    void clear() {
        for (Motor motor : motors.values()) stopMotor(motor);
        motors.clear();
        for (MotorLoopSound sound : charges.values()) stopCharge(sound);
        charges.clear();
        localChargeAllowed = false;
        localMotorAllowed = false;
        localSlot = -1;
        for (EntityVisualCasing c : casings) c.setDead();
        for (EntityMuzzleFlash f : flashes) f.setDead();
        casings.clear();
        flashes.clear();
        heldShots.clear();
        SmokePuffEntity.resetCounter();
        EffectBudgets.resetAll();
        ProjectileTrailFx.reset();
        PortableTrailFX.reset();
        WeaponView.reset();
        QlzImpactFx.reset();
        fields.clear();
    }

    private static void stopMotor(Motor motor) {
        motor.sound.requestStop();
        Minecraft.getMinecraft()
            .getSoundHandler()
            .stopSound(motor.sound);
    }

    void controls(EntityPlayer p, boolean active, boolean firing, WeaponKind kind) {
        boolean slotChanged = localSlot >= 0 && localSlot != p.inventory.currentItem;
        if (kind == WeaponKind.CONTAINMENT || slotChanged)
            fields.trigger(p, active && firing && kind == WeaponKind.CONTAINMENT && !slotChanged);
        localMotorAllowed = active && kind == WeaponKind.LM12;
        localChargeAllowed = active && kind == WeaponKind.SINGULARITY && !slotChanged;
        if (!localChargeAllowed) {
            MotorLoopSound charge = charges.remove(p.getEntityId());
            if (charge != null) stopCharge(charge);
        }
        if (!localMotorAllowed || slotChanged) {
            Motor old = motors.remove(p.getEntityId());
            if (old != null) stopMotor(old);
        }
        localSlot = active ? p.inventory.currentItem : -1;
    }

    private void tickMotors() {
        Minecraft mc = Minecraft.getMinecraft();
        Set<Integer> eligible = new HashSet<>();
        for (Object object : mc.theWorld.playerEntities) {
            if (!(object instanceof EntityPlayer)) continue;
            EntityPlayer player = (EntityPlayer) object;
            if (!player.isEntityAlive() || CourtStasis.held(player)
                || PortableWeapons.kind(player.getHeldItem()) != WeaponKind.LM12
                || PortableWeaponClient.snapshot(player) == null
                || player == mc.thePlayer && !localMotorAllowed) continue;
            double distance = Math.sqrt(mc.thePlayer.getDistanceSqToEntity(player));
            if (distance >= SoundDistancePolicy.range("gatling_motor")) continue;
            int id = player.getEntityId();
            eligible.add(id);
            Motor motor = motors.get(id);
            if (motor != null && motor.player != player) {
                stopMotor(motor);
                motors.remove(id);
                motor = null;
            }
            float omega = Math
                .max(0, PortableWeaponClient.spinAngle(player, 1) - PortableWeaponClient.spinAngle(player, 0));
            if (omega <= GatlingFxProfile.MOTOR_STOP_OMEGA) {
                if (motor != null) motor.sound.beginFadeOut();
                continue;
            }
            long now = mc.theWorld.getTotalWorldTime();
            if (motor != null && (motor.sound.isDonePlaying() || now - motor.attempt >= 5 && !mc.getSoundHandler()
                .isSoundPlaying(motor.sound))) {
                stopMotor(motor);
                motors.remove(id);
                motor = null;
            }
            boolean first = motor == null;
            if (first) {
                if (motors.size() >= 64) {
                    Integer oldest = motors.keySet()
                        .iterator()
                        .next();
                    stopMotor(motors.remove(oldest));
                }
                motor = new Motor(player);
                motors.put(id, motor);
            }
            float gain = SoundDistancePolicy.gain("gatling_motor", distance, GatlingFxProfile.motorVolume(omega));
            // Current GTO DistanceSound policy owns falloff; NONE avoids a second engine attenuation.
            motor.sound.tick(player, GatlingFxProfile.motorPitch(omega), gain);
            if (first) {
                motor.attempt = now;
                mc.getSoundHandler()
                    .playSound(motor.sound);
            }
        }
        Iterator<Map.Entry<Integer, Motor>> it = motors.entrySet()
            .iterator();
        while (it.hasNext()) {
            Map.Entry<Integer, Motor> entry = it.next();
            Motor motor = entry.getValue();
            if (!eligible.contains(entry.getKey()) || motor.sound.isDonePlaying()) {
                stopMotor(motor);
                it.remove();
            }
        }
    }

    private static void stopCharge(MotorLoopSound sound) {
        sound.requestStop();
        Minecraft.getMinecraft()
            .getSoundHandler()
            .stopSound(sound);
    }

    private void tickCharges() {
        Minecraft mc = Minecraft.getMinecraft();
        Set<Integer> eligible = new HashSet<>();
        for (Object object : mc.theWorld.playerEntities) {
            EntityPlayer player = (EntityPlayer) object;
            Snapshot snapshot = PortableWeaponClient.snapshot(player);
            float progress = PortableWeaponClient.chargeProgress(player, 1);
            double distance = Math.sqrt(mc.thePlayer.getDistanceSqToEntity(player));
            if (snapshot == null || CourtStasis.held(player)
                || snapshot.kind != WeaponKind.SINGULARITY.id
                || progress < .02F
                || snapshot.mode == 0 && progress >= 1
                || distance >= 32
                || player == mc.thePlayer && !localChargeAllowed) continue;
            int id = player.getEntityId();
            eligible.add(id);
            MotorLoopSound sound = charges.get(id);
            boolean start = sound == null;
            if (start) {
                sound = new MotorLoopSound("gtsr:weapons.coilgun_charge");
                charges.put(id, sound);
            }
            float volume = snapshot.mode == 0 ? .32F * (1 - progress) : .10F + .56F * progress;
            sound.tick(player, .70F + .75F * progress, volume * (float) (1 - distance / 32));
            if (start) mc.getSoundHandler()
                .playSound(sound);
        }
        Iterator<Map.Entry<Integer, MotorLoopSound>> iterator = charges.entrySet()
            .iterator();
        while (iterator.hasNext()) {
            Map.Entry<Integer, MotorLoopSound> entry = iterator.next();
            if (!eligible.contains(entry.getKey())) {
                stopCharge(entry.getValue());
                iterator.remove();
            }
        }
    }

    void state(Snapshot s, Snapshot prior) {
        boolean charged = s.kind == WeaponKind.SINGULARITY.id && s.mode == 1
            && prior != null
            && s.kind == prior.kind
            && prior.mode == s.mode
            && s.chargeDuration > 0
            && prior.chargeTicks < s.chargeDuration
            && s.chargeTicks == s.chargeDuration;
        boolean hot = s.overheated && (prior == null || prior.kind != s.kind || !prior.overheated);
        String contact = WeaponMotion.handling(prior, s);
        if (!hot && !charged && contact == null) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!(mc.theWorld.getEntityByID(s.entityId) instanceof EntityPlayer player) || !player.isEntityAlive()
            || mc.thePlayer.getDistanceSqToEntity(player) >= 16 * 16) return;
        WeaponKind kind = PortableWeapons.kind(player.getHeldItem());
        if (kind == null || kind.id != s.kind) return;
        if (charged) sound(player.posX, player.posY, player.posZ, "containment_lock", .48F, 1.24F);
        if (hot && player == mc.thePlayer) sound(player.posX, player.posY, player.posZ, "barrel_overheat", .5F, 1);
        if (contact == null) return;
        float pitch = kind == WeaponKind.T20 ? .84F
            : kind == WeaponKind.SINGULARITY ? .77F : kind == WeaponKind.LM12 ? .96F : 1.065F;
        sound(player.posX, player.posY, player.posZ, contact, player == mc.thePlayer ? .54F : .38F, pitch);
    }

    void beginTick() {
        shotBudget = 0;
        // When several ticks run before a frame, only the latest tick still has a matching weapon pose.
        if (!heldShots.isEmpty()) heldShots.clear();
    }

    void firstFrame(EntityPlayer owner) {
        if (heldShots.isEmpty()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (owner != null && owner == mc.thePlayer && owner.worldObj == mc.theWorld && GravityView.posing(owner)) {
            WeaponKind kind = PortableWeapons.kind(owner.getHeldItem());
            for (Effect e : heldShots) if (kind != null && kind.id == e.kind) muzzle(mc, owner, e, kind);
        }
        heldShots.clear();
    }

    void tick() {
        casings.removeIf(c -> c.isDead);
        flashes.removeIf(f -> f.isDead);
        Minecraft mc = Minecraft.getMinecraft();
        tickMotors();
        tickCharges();
        PortableTrailFX.tick(mc.theWorld);
        int budget = 64;
        for (Object object : mc.theWorld.loadedEntityList) {
            if (object instanceof EntityContainmentField || object instanceof EntityWeaponSingularity) {
                fields.track((Entity) object);
            } else if (budget > 0 && object instanceof EntityWeaponProjectile && !((Entity) object).isDead) {
                WeaponKind kind = ((EntityWeaponProjectile) object).kind();
                if (kind == WeaponKind.LM12 || kind == WeaponKind.T20 || kind == WeaponKind.QLZ04) {
                    PortableTrailFX.emit((Entity) object);
                    budget--;
                }
            }
        }
        fields.tick(mc.theWorld);
    }

    void effect(Effect e, WeaponKind kind) {
        Minecraft mc = Minecraft.getMinecraft();
        if (e.type == 4) return; // The snapshot-driven hand cubes show the remote crush.
        if (e.type == 5 && kind == WeaponKind.CONTAINMENT) {
            sound(e.x, e.y, e.z, "containment_lock", .72F, 1);
            return;
        }
        if (e.type == 1) {
            if (kind == WeaponKind.SINGULARITY) {
                fields.collapse(e);
                return;
            }
            if (kind != WeaponKind.LM12) {
                QlzImpactFx.impact(mc.theWorld, e.x, e.y, e.z, kind == WeaponKind.T20 ? (e.mode == 1 ? 3F : 1F) : 2);
                mc.theWorld.playSound(e.x, e.y, e.z, "random.explode", .7F, 1.2F, false);
            }
            return;
        }
        if (e.type != 0 || shotBudget++ >= 64) return;
        Entity shooter = mc.theWorld.getEntityByID(e.entityId);
        if (kind == WeaponKind.CONTAINMENT) {
            fields.shoot(shooter instanceof EntityPlayer ? (EntityPlayer) shooter : null, e);
            return;
        }
        if (shooter == mc.thePlayer && GravityView.posing(mc.thePlayer)) heldShots.add(e);
        else muzzle(mc, shooter, e, kind);
        // Fire audio remains on the shot tick even when the muzzle needs the next interpolated camera sample.
        sound(
            e.x,
            e.y,
            e.z,
            kind == WeaponKind.SINGULARITY ? "heavy_cannon_fire"
                : kind == WeaponKind.LM12 ? "gatling_fire" : kind == WeaponKind.T20 ? "autocannon_fire" : "qlz04_fire",
            kind == WeaponKind.LM12 ? .82F : kind == WeaponKind.SINGULARITY ? 1.4F : .94F,
            kind == WeaponKind.SINGULARITY ? 1F : .968F + ((e.shotSerial * 11 + e.entityId) & 15) * .004F);
    }

    private void muzzle(Minecraft mc, Entity shooter, Effect e, WeaponKind kind) {
        Vec3 muzzle = Vec3.createVectorHelper(e.x, e.y, e.z);
        Vec3 eject = Vec3.createVectorHelper(e.ejectX, e.ejectY, e.ejectZ);
        WeaponView view = null;
        if (shooter instanceof EntityPlayer player && WeaponView.displayed(player)) {
            view = WeaponView.held(player, kind, PortableWeaponClient.renderPartialTicks());
            Vec3 displayed = view.muzzle(kind);
            WeaponView.remember(kind, muzzle, displayed, WeaponView.local(player));
            muzzle = displayed;
            eject = view.point(Vec3.createVectorHelper(.19, -.03, .48));
        }
        // Follow the displayed weapon. The projectile keeps its authoritative world muzzle.
        if (flashes.size() < 128) {
            EntityMuzzleFlash flash = new EntityMuzzleFlash(
                mc.theWorld,
                muzzle.xCoord,
                muzzle.yCoord,
                muzzle.zCoord,
                -e.yaw,
                kind,
                e.ammoType == 1);
            if (mc.theWorld.spawnEntityInWorld(flash)) flashes.add(flash);
        }
        if (kind != WeaponKind.SINGULARITY && casings.size() < 48) {
            EntityVisualCasing casing = new EntityVisualCasing(
                mc.theWorld,
                eject.xCoord,
                eject.yCoord,
                eject.zCoord,
                -e.yaw,
                true);
            if (view != null) view.eject(casing, eject);
            casing.getEntityData()
                .setBoolean("gtsr.heavyCasing", kind == WeaponKind.T20);
            if (mc.theWorld.spawnEntityInWorld(casing)) casings.add(casing);
        }
    }

    private static void sound(double x, double y, double z, String key, float volume, float pitch) {
        Minecraft.getMinecraft().theWorld.playSound(x, y, z, "gtsr:weapons." + key, volume, pitch, false);
    }

    @SubscribeEvent
    public void render(RenderWorldLastEvent e) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null) return;
        FxEntityWorldPass.render(mc.theWorld, e.partialTicks);
        PortableTrailFX.render(mc.theWorld, e.partialTicks);
        QlzImpactFx.render(mc.theWorld, e.partialTicks);
        fields.render(e.partialTicks);
        SingularityWeaponFx.renderState(mc.theWorld, e.partialTicks);
        if (mc.currentScreen == null && mc.inGameHasFocus && PortableWeaponClient.focusProgress() > .1F) {
            WeaponKind kind = PortableWeapons.kind(mc.thePlayer.getHeldItem());
            if (kind == null) return;
            try (GlScope scope = new GlScope()) {
                org.lwjgl.opengl.GL11.glTranslated(
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosX,
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosY,
                    -net.minecraft.client.renderer.entity.RenderManager.renderPosZ);
                CurvedAimTrajectoryRenderer.draw(mc.thePlayer, kind, e.partialTicks);
            }
        }
    }
}
