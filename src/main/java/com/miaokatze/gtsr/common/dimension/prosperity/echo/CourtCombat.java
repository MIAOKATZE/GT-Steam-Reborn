// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** A cast changes which parts of the floor are adjacent. The announced geometry is also the hit test. */
final class CourtCombat {

    static final String PREFIX = "court:";
    static final float WIDTH = 14, HEIGHT = 18;
    static final int SENTENCE = 15;
    private static final String[] CLIPS = { "idle", "boundary_erasure", "gravity_fold", "edict_projection",
        "rift_storm", "mirror_plane", "tidal_lock", "orbital_shear", "court_verdict" };
    private static final int[] LENGTH = { 0, 84, 92, 96, 96, 100, 100, 110, 120 };
    private static final int[][] ORDER = { { 1, 2, 3 }, { 4, 2, 5, 1, 3 }, { 6, 4, 7, 5, 3, 1 },
        { 8, 7, 2, 5, 4, 6, 1, 3 } };

    private final EntityOldEcho owner;
    private final Map<UUID, Integer> sentences = new HashMap<>();
    private final CombatGeometry[] zones = new CombatGeometry[8];
    private final int[] times = new int[zones.length];
    private int count, cursor, serial, delay = 12, lastPhase;
    private boolean provoked, tracking;
    private EntityPlayer focus;
    private double lastX, lastZ;
    private int lastImpact;

    CourtCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    static String clip(int skill) {
        return skill > 0 && skill < CLIPS.length ? CLIPS[skill] : CLIPS[0];
    }

    void provoke() {
        if (provoked) return;
        provoked = true;
        owner.courtState(true, tracking);
    }

    int count(EntityPlayer player) {
        return sentences.getOrDefault(player.getUniqueID(), 0);
    }

    static boolean targetable(EntityOldEcho owner, EntityPlayer player) {
        return player != null && player.worldObj == owner.worldObj
            && player.isEntityAlive()
            && !(player instanceof FakePlayer)
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage
            && owner.getDistanceSqToEntity(player) <= 112 * 112;
    }

    private EntityPlayer choose() {
        int size = 0;
        EntityPlayer selection = null;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!targetable(owner, player)) continue;
            if (owner.getRNG()
                .nextInt(++size) == 0) selection = player;
        }
        return selection;
    }

    private void zone(int tick, CombatGeometry area) {
        zones[count] = area;
        times[count] = tick;
        count++;
    }

    private void ring(int at, double x, double y, double z, double inner, double radius) {
        zone(
            at,
            new CombatGeometry(inner == 0 ? CombatGeometry.POINT : CombatGeometry.RING, x, y, z, 0, 0, radius, inner));
    }

    private void send(int i, int stage, int duration) {
        CombatEffects.send(owner, serial * 32 + i, stage, duration, 4, zones[i], owner.getSkillId(), tracking ? 1 : 0);
    }

    /** Normal casts stay fixed. A provoked cast folds around the tracked player until its final six ticks. */
    private void project(int age) {
        double x = focus.posX, z = focus.posZ;
        if (age > 0 && Math.abs(x - lastX) + Math.abs(z - lastZ) < .12) return;
        lastX = x;
        lastZ = z;
        double y = CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double ox = owner.posX, oz = owner.posZ;
        double angle = Math.atan2(z - oz, x - ox);
        double dx = Math.cos(angle), dz = Math.sin(angle);
        CombatGeometry[] frozen = age == 0 ? null : zones.clone();
        count = 0;
        switch (owner.getSkillId()) {
            case 1:
                zone(64, MimeticCombat.axis(x, y, z, dx, dz, 6));
                break;
            case 2:
                ring(50, x, y, z, 0, 9);
                ring(72, x, y, z, 13, 32);
                break;
            case 3:
                for (int i = -1; i <= 1; i++) ring(60 + i * 16, x + i * dz * 14, y, z - i * dx * 14, 0, 7);
                break;
            case 4:
                for (int i = -2; i <= 2; i++) {
                    zone(52 + (i + 2) * 6, MimeticCombat.axis(x + i * dz * 11, y, z - i * dx * 11, dx, dz, 3.4));
                }
                break;
            case 5:
                zone(52, MimeticCombat.axis(x, y, z, dx, dz, 4.5));
                zone(80, MimeticCombat.axis(2 * ox - x, y, 2 * oz - z, -dz, dx, 5.5));
                break;
            case 6:
                ring(56, x, y, z, 9, 34);
                ring(80, x, y, z, 0, 6);
                break;
            case 7:
                for (int i = 0; i < 4; i++) {
                    double a = angle + i * Math.PI * .25;
                    zone(48 + 14 * i, MimeticCombat.axis(x, y, z, Math.cos(a), Math.sin(a), 3.5));
                }
                break;
            default:
                ring(60, x, y, z, 0, 10);
                ring(80, x, y, z, 15, 46);
                zone(100, MimeticCombat.axis(x, y, z, -dz, dx, 5));
                zone(100, MimeticCombat.axis(x, y, z, dx, dz, 5));
        }
        for (int i = 0; i < count; i++) {
            if (frozen != null && times[i] - age <= 6) zones[i] = frozen[i];
            else send(i, 0, times[i] - age);
        }
    }

    private void begin() {
        int phase = owner.getCombatPhase();
        if (phase != lastPhase) {
            lastPhase = phase;
            cursor = 0;
        }
        int[] order = ORDER[phase - 1];
        int skill = order[cursor % order.length];
        cursor = (cursor + 1) % order.length;
        tracking = provoked;
        provoked = false;
        owner.courtState(false, tracking);
        owner.skill(skill, 0);
        owner.announceSkill(skill);
        serial = (serial + 1) % 1000000;
        lastImpact = 0;
        owner.faceEntity(focus, 180, 45);
        owner.playSound("gtsr:entity.do-01." + clip(skill), 1.6F, tracking ? .8F : 1F);
        project(0);
    }

    private void impact(int age) {
        lastImpact = age;
        int skill = owner.getSkillId();
        for (int i = 0; i < count; i++) if (times[i] == age) {
            owner.boundarySound(zones[i]);
            send(i, 1, 14);
        }
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!targetable(owner, player)) continue;
            boolean hit = false;
            for (int i = 0; i < count; i++) {
                if (times[i] == age && zones[i].contains(player.posX, player.posY, player.posZ)) {
                    hit = true;
                    break;
                }
            }
            if (!hit) continue;
            UUID id = player.getUniqueID();
            int hits = count(player) + 1;
            if (hits >= SENTENCE) {
                sentences.remove(id);
                DamageSource sentence = new EntityDamageSource("gtsr.verdict", owner).setDamageBypassesArmor()
                    .setDamageIsAbsolute();
                player.setHealth(0);
                player.onDeath(sentence);
            } else {
                sentences.put(id, hits);
                player.addChatMessage(new ChatComponentTranslation("gtsr.court.count", hits, SENTENCE));
                BossCombatEffects.hit(
                    owner,
                    player,
                    DamageSource.causeIndirectMagicDamage(owner, owner),
                    48 + 12 * owner.getCombatPhase());
                if (!player.isEntityAlive()) sentences.remove(id);
            }
            if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
        }
    }

    void tick() {
        int skill = owner.getSkillId();
        if (skill == 0) {
            if (delay-- > 0) {
                double a = owner.ticksExisted * .047;
                if (!owner.arenaStep(Math.cos(a) * .24, Math.sin(a) * .24, 7)) owner.towardsCenter(.25);
                return;
            }
            focus = choose();
            if (focus == null) delay = 19;
            else begin();
            return;
        }
        if (!targetable(owner, focus)) {
            cancel();
            return;
        }
        int age = owner.getSkillTicks() + 1;
        owner.skill(skill, age);
        owner.faceEntity(focus, 14, 12);
        if (tracking && age % 3 == 0 && age < LENGTH[skill] - 26) project(age);
        for (int i = 0; i < count; i++) if (times[i] == age) {
            impact(age);
            break;
        }
        if (owner.getSkillId() == skill && age >= LENGTH[skill]) cancel();
    }

    void cancel() {
        for (int i = 0; i < count; i++) if (times[i] > owner.getSkillTicks()) send(i, 2, 0);
        if (tracking && lastImpact == 0) provoked = true;
        tracking = false;
        count = 0;
        focus = null;
        delay = 32 - owner.getCombatPhase() * 4;
        owner.courtState(provoked, false);
        owner.skill(0, 0);
    }

    void write(NBTTagCompound tag) {
        tag.setBoolean("courtProvoked", provoked || tracking && lastImpact == 0);
        tag.setInteger("courtCursor", cursor);
        tag.setInteger("courtPhase", lastPhase);
        NBTTagList records = new NBTTagList();
        for (Map.Entry<UUID, Integer> entry : sentences.entrySet()) {
            NBTTagCompound record = new NBTTagCompound();
            record.setLong(
                "most",
                entry.getKey()
                    .getMostSignificantBits());
            record.setLong(
                "least",
                entry.getKey()
                    .getLeastSignificantBits());
            record.setInteger("hits", entry.getValue());
            records.appendTag(record);
        }
        tag.setTag("courtSentences", records);
    }

    void read(NBTTagCompound tag) {
        provoked = tag.getBoolean("courtProvoked");
        lastPhase = tag.getInteger("courtPhase");
        cursor = Math.max(0, tag.getInteger("courtCursor"));
        owner.courtState(provoked, false);
        NBTTagList records = tag.getTagList("courtSentences", 10);
        for (int i = 0; i < records.tagCount(); i++) {
            NBTTagCompound record = records.getCompoundTagAt(i);
            int hits = record.getInteger("hits");
            if (hits > 0 && hits < SENTENCE)
                sentences.put(new UUID(record.getLong("most"), record.getLong("least")), hits);
        }
    }
}
