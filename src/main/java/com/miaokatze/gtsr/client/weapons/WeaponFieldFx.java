// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.weapons;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.MovingSound;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;

import com.miaokatze.gtsr.client.encounter.GlScope;
import com.miaokatze.gtsr.common.weapons.Effect;
import com.miaokatze.gtsr.common.weapons.EntityContainmentField;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

/** One emitter per actual entity. Reusing a network ID never transfers a beam or a playing loop. */
final class WeaponFieldFx {

    private final Map<Integer, ContainmentBeam> beams = new HashMap<>();
    private final Map<Entity, Loop> loops = new IdentityHashMap<>();
    private final List<Collapse> collapses = new ArrayList<>();

    void clear() {
        for (Loop loop : loops.values()) loop.stop();
        loops.clear();
        beams.clear();
        collapses.clear();
        ContainmentFieldRenderer.clear();
    }

    void track(Entity source) {
        if (source.isDead || loops.containsKey(source) || loops.size() >= 32) return;
        if (source instanceof EntityContainmentField) {
            EntityContainmentField field = (EntityContainmentField) source;
            ContainmentFieldRenderer.watch(field);
            if (field.age() < 3) play(source, "containment_bloom", 2, 1);
            loops.put(source, new Loop(source, "containment_loop", 48, 1));
        } else if (source instanceof EntityWeaponSingularity) {
            EntityWeaponSingularity core = (EntityWeaponSingularity) source;
            float pitch = core.critical() ? .82F : 1;
            if (core.life() < 3) play(source, "singularity_open", 1.5F, pitch);
            loops.put(source, new Loop(source, "singularity_loop", 32, pitch));
        }
    }

    private static void play(Entity source, String key, float volume, float pitch) {
        source.worldObj.playSound(source.posX, source.posY, source.posZ, "gtsr:weapons." + key, volume, pitch, false);
    }

    void collapse(Effect effect) {
        World world = Minecraft.getMinecraft().theWorld;
        Entity entity = world.getEntityByID(effect.entityId);
        if (entity instanceof EntityWeaponSingularity && entity.getDistanceSq(effect.x, effect.y, effect.z) < .0625)
            entity.setDead();
        if (collapses.size() >= 24) collapses.remove(0);
        collapses.add(new Collapse(effect));
        world.playSound(
            effect.x,
            effect.y,
            effect.z,
            "gtsr:weapons.singularity_close",
            2,
            effect.shotSerial == 1 ? .83F : 1,
            false);
    }

    void shoot(EntityPlayer player, Effect effect) {
        if (player != null && !player.isEntityAlive()) return;
        boolean continuous = effect.mode == WeaponMode.ALTERNATE;
        ContainmentBeam beam = beams.get(effect.entityId);
        // A receipt already in flight must not transfer an existing beam to a second gun of the same type.
        if (beam != null && beam.player == player && !beam.attached()) {
            beams.remove(effect.entityId);
            return;
        }
        if (beam != null && beam.player == player && beam.continuous && continuous) {
            if (beam.released && player != null) loops.computeIfAbsent(player, p -> new Loop(p, "beam_loop", 32, 1));
            beam.refresh(effect);
            return;
        }
        if (beam == null && beams.size() >= 24) return;
        beams.put(effect.entityId, new ContainmentBeam(player, effect));
        // A target near the end of a 100-block beam can be outside the shooter's tracking range.
        if (player == null) return;
        play(player, continuous ? "containment_arc" : "containment_pulse", 1.3F, 1);
        if (continuous) loops.computeIfAbsent(player, p -> new Loop(p, "beam_loop", 32, 1));
    }

    void trigger(EntityPlayer player, boolean held) {
        ContainmentBeam beam = beams.get(player.getEntityId());
        if (beam == null || beam.player != player || !beam.continuous) return;
        if (!held) {
            beam.release();
            return;
        }
        Snapshot state = PortableWeaponClient.snapshot(player);
        if (state != null && state.mode == WeaponMode.ALTERNATE) beam.sustain(state.beamTicks);
        else if (state != null) beam.release();
    }

    void tick(World world) {
        collapses.removeIf(c -> ++c.age >= Collapse.LIFE);
        beams.values()
            .removeIf(b -> {
                b.age++;
                return b.strength(0) <= 0 || !b.attached() || b.player != null && !present(world, b.player);
            });
        loops.values()
            .removeIf(loop -> {
                Entity entity = loop.source;
                double strength = 0;
                if (present(world, entity)) {
                    if (entity instanceof EntityPlayer) {
                        ContainmentBeam beam = beams.get(entity.getEntityId());
                        if (beam != null && beam.player == entity && beam.continuous && !beam.released)
                            strength = beam.strength(0);
                    } else if (entity instanceof EntityContainmentField) {
                        EntityContainmentField field = (EntityContainmentField) entity;
                        strength = FieldMesh.clamp((field.duration() - field.age()) / 14.0);
                    } else {
                        EntityWeaponSingularity core = (EntityWeaponSingularity) entity;
                        strength = FieldMesh.clamp((core.duration() - core.life()) / 7.0);
                    }
                }
                if (strength > 0) {
                    loop.track(strength);
                    return false;
                }
                loop.stop();
                if (entity instanceof EntityContainmentField) {
                    EntityContainmentField field = (EntityContainmentField) entity;
                    ContainmentFieldRenderer.forget(field);
                    // Server destroy packets sometimes arrive a tick before local expiry.
                    if (entity.worldObj == world && (field.expired() || field.age() + 2 >= field.duration()))
                        play(field, "containment_quench", 2, 1);
                }
                return true;
            });
    }

    private static boolean present(World world, Entity source) {
        return source.worldObj == world && !source.isDead && world.getEntityByID(source.getEntityId()) == source;
    }

    void render(float partial) {
        for (ContainmentBeam beam : beams.values()) beam.render(partial);
        for (Collapse c : collapses) {
            try (GlScope scope = new GlScope()) {
                Effect e = c.event;
                FieldMesh mesh = new FieldMesh(
                    e.x - RenderManager.renderPosX,
                    e.y - RenderManager.renderPosY,
                    e.z - RenderManager.renderPosZ);
                boolean critical = e.shotSerial == 1;
                double radius = (critical ? 6 : 3) * (e.mode == WeaponMode.ALTERNATE ? 2 : 1);
                PortableSingularityRenderer.collapse(
                    mesh,
                    FieldMesh.clamp((c.age + partial) / Collapse.LIFE),
                    radius,
                    critical,
                    e.mode == WeaponMode.ALTERNATE);
            }
        }
    }

    private static final class Collapse {

        static final int LIFE = 13;
        final Effect event;
        int age = -1;

        Collapse(Effect event) {
            this.event = event;
        }
    }

    /** Vanilla's linear falloff would silence a healthy field before the listener reached its boundary. */
    private static final class Loop extends MovingSound {

        final Entity source;
        private final int range;
        private int retry;
        private boolean playing;

        Loop(Entity source, String key, int range, float pitch) {
            super(new ResourceLocation("gtsr", "weapons." + key));
            this.source = source;
            this.range = range;
            field_147663_c = pitch;
            field_147666_i = ISound.AttenuationType.NONE;
            repeat = true;
            volume = 0;
        }

        void track(double strength) {
            Minecraft mc = Minecraft.getMinecraft();
            Entity listener = mc.renderViewEntity == null ? mc.thePlayer : mc.renderViewEntity;
            double distance = listener == null ? range : Math.sqrt(listener.getDistanceSqToEntity(source));
            if (distance >= range) {
                if (playing) stop();
                return;
            }
            xPosF = (float) source.posX;
            yPosF = (float) source.posY;
            zPosF = (float) source.posZ;
            volume = (float) Math.min(volume + .12, strength * .65 * (1 - distance / range));
            if (--retry > 0) return;
            // Vanilla retains a stopped sound's identity for at least 20 ticks after the last play.
            retry = 21;
            if (!mc.getSoundHandler()
                .isSoundPlaying(this)) {
                donePlaying = false;
                mc.getSoundHandler()
                    .playSound(this);
                playing = true;
            }
        }

        @Override
        public void update() {
            if (source.isDead || source.worldObj != Minecraft.getMinecraft().theWorld) donePlaying = true;
        }

        void stop() {
            donePlaying = true;
            if (playing) Minecraft.getMinecraft()
                .getSoundHandler()
                .stopSound(this);
            playing = false;
            volume = 0;
        }
    }
}
