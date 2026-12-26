// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.util.MathHelper;
import net.minecraftforge.common.util.FakePlayer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** A cast changes which parts of the floor are adjacent. The announced geometry is also the hit test. */
final class CourtCombat {

    static final String PREFIX = "court:";
    static final float WIDTH = 14, HEIGHT = 18;
    static final int SENTENCE = 15;
    private static final String[] CLIPS = { "idle", "boundary_erasure", "gravity_fold", "edict_projection",
        "rift_storm", "mirror_plane", "tidal_lock", "orbital_shear", "court_verdict" };
    private static final int STEP = 3;
    private static final int[][] ORDER = { { 1, 2, 3 }, { 4, 2, 5, 1, 3 }, { 6, 4, 7, 5, 3, 1 },
        { 8, 7, 2, 5, 4, 6, 1, 3 } };

    private final EntityOldEcho owner;
    private final Map<UUID, Integer> sentences = new HashMap<>();
    private final CombatGeometry[] zones = new CombatGeometry[5];
    private final int[] times = new int[zones.length];
    private int count, cursor, serial, delay = 12, lastPhase;
    private boolean provoked, tracking;
    private EntityPlayer focus;
    private final double[] anchorX = new double[zones.length], anchorY = new double[zones.length],
        anchorZ = new double[zones.length];
    private float yaw, pitch;
    private boolean oriented;

    CourtCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    static String clip(int skill) {
        return skill > 0 && skill < CLIPS.length ? CLIPS[skill] : CLIPS[0];
    }

    void provoke() {
        if (provoked || tracking) return;
        provoked = true;
        owner.courtState(true, false);
        owner.playSound("gtsr:entity.do-01.provoke", 8, 1);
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

    private void send(int i, int stage, int duration) {
        CombatEffects.send(owner, serial * 32 + i, stage, duration, 4, zones[i], owner.getSkillId(), tracking ? 1 : 0);
    }

    /** Each plane has its own pursuit budget. Nothing moves from contact - 6 onwards. */
    private void project(int skill, int i, int age) {
        int freeze = CourtClock.freeze(skill, i);
        if (age >= freeze || age % STEP != 0 && age != freeze - 1) return;
        double x = focus.posX, y = focus.posY, z = focus.posZ;
        if (age > 0) {
            double vx = x - anchorX[i], vz = z - anchorZ[i];
            if (vx == 0 && vz == 0 && y == anchorY[i]) return;
            int brake = CourtClock.brake(skill, i);
            if (age >= brake) {
                int elapsed = (age - 1) % STEP + 1;
                double limit = elapsed * (.02 + .10 * (freeze - age) / (freeze - brake));
                double distance = Math.hypot(vx, vz);
                if (distance > limit) {
                    x = anchorX[i] + vx * limit / distance;
                    z = anchorZ[i] + vz * limit / distance;
                }
            }
        }
        boolean sameColumn = x == anchorX[i] && z == anchorZ[i];
        anchorX[i] = x;
        anchorY[i] = y;
        anchorZ[i] = z;
        double angle = Math.atan2(z - owner.posZ, x - owner.posX);
        if (skill == 3 || skill == 4) {
            double offset = skill == 3 ? (i - 1) * 14 : (i - 2) * 11;
            x += offset * Math.sin(angle);
            z -= offset * Math.cos(angle);
        } else if (skill == 5 && i == 1) {
            x = 2 * owner.posX - x;
            z = 2 * owner.posZ - z;
        }
        y = CombatGeometry.groundY(owner.worldObj, x, y, z);
        if (age > 0 && sameColumn && zones[i].y == y) return;
        zones[i] = geometry(skill, i, x, y, z, angle);
        send(i, 0, times[i] - age);
    }

    private static CombatGeometry ring(double x, double y, double z, double inner, double radius) {
        return new CombatGeometry(
            inner == 0 ? CombatGeometry.POINT : CombatGeometry.RING,
            x,
            y,
            z,
            0,
            0,
            radius,
            inner);
    }

    private static CombatGeometry geometry(int skill, int i, double x, double y, double z, double angle) {
        if (skill == 2) return i == 0 ? ring(x, y, z, 0, 9) : ring(x, y, z, 13, 32);
        if (skill == 3) return ring(x, y, z, 0, 7);
        if (skill == 6) return i == 0 ? ring(x, y, z, 9, 34) : ring(x, y, z, 0, 6);
        if (skill == 8 && i < 2) return i == 0 ? ring(x, y, z, 0, 10) : ring(x, y, z, 15, 46);
        if (skill == 5 && i == 1 || skill == 8 && i == 2) angle += Math.PI * .5;
        if (skill == 7) angle += i * Math.PI * .25;
        double width = skill == 1 ? 6 : skill == 4 ? 3.4 : skill == 5 ? (i == 0 ? 4.5 : 5.5) : skill == 7 ? 3.5 : 5;
        return ObserverCombat.axis(x, y, z, Math.cos(angle), Math.sin(angle), width);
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
        // A cast consumes the latch at announcement. Interruption or reload cannot repeat a published pursuit.
        tracking = provoked;
        provoked = false;
        owner.courtState(false, tracking);
        owner.skill(skill, 0);
        owner.announceSkill(skill);
        serial = (serial + 1) % 1000000;
        oriented = true;
        owner.playSound("gtsr:entity.do-01." + clip(skill), 8, tracking ? .92F : 1F);
        count = CourtClock.zones(skill);
        for (int i = 0; i < count; i++) {
            times[i] = CourtClock.zoneContact(skill, i);
            project(skill, i, 0);
        }
        aim(0);
    }

    /** Ordinary casts keep their opening axis. Pursuit holds the nearest plane through its strike. */
    private void aim(int age) {
        if (age == 0 || tracking) {
            int i = 0;
            while (i + 1 < count && age > times[i]) i++;
            double dx = anchorX[i] - owner.posX, dz = anchorZ[i] - owner.posZ;
            double distance = Math.hypot(dx, dz);
            yaw = owner.rotationYawHead;
            if (distance > .01)
                yaw += MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(-dx, dz)) - yaw);
            pitch = (float) Math.toDegrees(Math.atan2(owner.posY + owner.height * .5 - zones[i].y, distance));
        }
        hold();
    }

    private void hold() {
        owner.rotationYaw = owner.rotationYawHead = yaw;
        owner.rotationPitch = pitch;
    }

    private void sound(int i, String event, float volume, float pitch) {
        CombatGeometry g = zones[i];
        boolean line = g.shape == CombatGeometry.LINE;
        double x = line ? (g.x + g.tx) * .5 : g.x;
        double z = line ? (g.z + g.tz) * .5 : g.z;
        owner.worldObj.playSoundEffect(x, g.y + .65, z, "gtsr:entity.do-01." + event, volume, pitch);
    }

    private boolean contains(CombatGeometry g, EntityPlayer p) {
        return g.contains(p.posX, p.posY, p.posZ) && g.sharesFloor(owner.worldObj, p.posX, p.posY, p.posZ);
    }

    private void impact(int age) {
        int skill = owner.getSkillId();
        for (int i = 0; i < count; i++) if (times[i] == age) send(i, 1, CourtClock.AFTER);
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!targetable(owner, player)) continue;
            boolean hit = false;
            for (int i = 0; i < count; i++) {
                if (times[i] == age && contains(zones[i], player)) {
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
            if (oriented) hold();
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
        if (!targetable(owner, focus) || !owner.worldObj.playerEntities.contains(focus)) {
            cancel();
            return;
        }
        int age = owner.getSkillTicks() + 1;
        owner.skill(skill, age);
        if (tracking) for (int i = 0; i < count; i++) project(skill, i, age);
        aim(age);
        for (int i = 0; i < count; i++) {
            if (i > 0 && times[i] == times[i - 1]) continue;
            if (age == times[i] - CourtClock.FREEZE) {
                // On the five rapid cuts, one lock falls exactly on the preceding stroke.
                boolean overlap = i > 0 && times[i - 1] == age;
                sound(i, "lock", overlap ? .4F : 4.5F, 1 + .036F * i);
            }
            if (age == times[i]) {
                if (times[i] == times[count - 1]) sound(i, "sentence", 5, 1);
                else sound(i, "impact", 4.5F, 1.09F - .052F * i);
                impact(age);
                if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
            }
        }
        if (age >= CourtClock.end(skill)) cancel();
    }

    void cancel() {
        cancel(!owner.isEntityAlive());
    }

    void cancel(boolean retiring) {
        for (int i = 0; i < count; i++) if (times[i] + CourtClock.AFTER > owner.getSkillTicks()) send(i, 2, 0);
        Arrays.fill(zones, null);
        if (retiring) {
            provoked = false;
            sentences.clear();
        }
        tracking = false;
        count = 0;
        focus = null;
        delay = 32 - owner.getCombatPhase() * 4;
        owner.courtState(provoked, false);
        owner.skill(0, 0);
    }

    void write(NBTTagCompound tag) {
        tag.setBoolean("courtProvoked", provoked);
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
