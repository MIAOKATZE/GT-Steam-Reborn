// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

/** Holds the chosen axis from announcement to impact. */
final class CourtCombat {

    static final String PREFIX = "court:";
    static final float WIDTH = 14, HEIGHT = 18;
    static final int SENTENCE = CourtClock.LIMIT;
    private static final String[] CLIPS = { "idle", "boundary_erasure", "gravity_fold", "edict_projection",
        "rift_storm", "mirror_plane", "tidal_lock", "orbital_shear", "court_verdict" };
    private static final int[][] ORDER = { { 1, 2, 3 }, { 4, 2, 5, 1, 3 }, { 6, 4, 7, 5, 3, 1 },
        { 8, 7, 2, 5, 4, 6, 1, 3 } };

    private final EntityOldEcho owner;
    private final CourtJudgement judgment = new CourtJudgement();
    private final Set<UUID> swept = new HashSet<>();
    private final CombatGeometry[] zones = new CombatGeometry[4];
    private final int[] times = new int[zones.length];
    private int count, cursor, serial, delay = 12, lastPhase;
    private long stasisReady = -1;
    private CourtStasis stasis;
    private float yaw, pitch;
    private boolean oriented;

    CourtCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    static String clip(int skill) {
        if (skill == CourtClock.STASIS) return "boundary_erasure";
        return skill > 0 && skill < CLIPS.length ? CLIPS[skill] : CLIPS[0];
    }

    int count(EntityPlayer player) {
        return judgment.count(player);
    }

    static boolean targetable(EntityOldEcho owner, EntityPlayer player) {
        return player != null && owner.inBattlefield(player)
            && (owner.hasBattlefield() || owner.getDistanceSqToEntity(player) <= 112 * 112);
    }

    private EntityPlayer choose() {
        int size = 0;
        EntityPlayer selection = null;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (targetable(owner, player) && owner.getRNG()
                .nextInt(++size) == 0) selection = player;
        }
        return selection;
    }

    private void send(int i, int stage, int duration) {
        CombatEffects.send(owner, serial * 32 + i, stage, duration, 4, zones[i], owner.getSkillId(), 0);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        if (viewer.worldObj != owner.worldObj) return;
        if (targetable(owner, viewer)) FictionNetwork.marks(viewer, count(viewer));
        int skill = owner.getSkillId();
        if (stasis != null) stasis.replay(viewer);
        if (count == 0 || skill != CourtClock.FOLD && skill != CourtClock.STASIS) return;
        int age = owner.getSkillTicks();
        CombatEffects.sendTo(
            viewer,
            owner,
            serial * 32,
            age < times[0] ? 0 : 1,
            CourtClock.end(skill) - age,
            4,
            zones[0],
            skill,
            0);
    }

    private CombatGeometry project(int skill, int i, EntityPlayer focus) {
        double x = focus.posX, z = focus.posZ;
        double angle = Math.atan2(z - owner.posZ, x - owner.posX);
        if (skill == 3) {
            x += (i - 1) * 14 * Math.sin(angle);
            z -= (i - 1) * 14 * Math.cos(angle);
        } else if (skill == 5 && i == 1) {
            x = 2 * owner.posX - x;
            z = 2 * owner.posZ - z;
        }
        double y = CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        if (skill == 2) return i == 0 ? ring(x, y, z, 0, 9) : ring(x, y, z, 13, 32);
        if (skill == 3) return ring(x, y, z, 0, 7);
        if (skill == 6) return i == 0 ? ring(x, y, z, 9, 34) : ring(x, y, z, 0, 6);
        if (skill == 8 && i < 2) return i == 0 ? ring(x, y, z, 0, 10) : ring(x, y, z, 15, 46);
        if (skill == 5 && i == 1 || skill == 8 && i == 2) angle += Math.PI * .5;
        if (skill == 7) angle += i * Math.PI * .25;
        double width = skill == 1 ? 6 : skill == 5 ? (i == 0 ? 4.5 : 5.5) : skill == 7 ? 3.5 : 5;
        return ObserverCombat.axis(x, y, z, Math.cos(angle), Math.sin(angle), width);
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

    private CombatGeometry fold(EntityPlayer focus) {
        double x = owner.battlefieldX(), z = owner.battlefieldZ();
        double y = owner.hasBattlefield() ? owner.battlefieldY()
            : CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double dx = focus.posX - x, dz = focus.posZ - z;
        double length = Math.hypot(dx, dz);
        if (length < .01) return new CombatGeometry(CombatGeometry.LINE, x, y, z, x, z + 30, 7, 4);
        return new CombatGeometry(CombatGeometry.LINE, x, y, z, x + 30 * dx / length, z + 30 * dz / length, 7, 4);
    }

    private void begin(EntityPlayer focus, boolean ready) {
        int phase = owner.getCombatPhase();
        if (phase != lastPhase) {
            lastPhase = phase;
            cursor = 0;
        }
        int[] order = ORDER[phase - 1];
        int skill = ready ? CourtClock.STASIS : order[cursor % order.length];
        if (ready) stasisReady = owner.worldObj.getTotalWorldTime() + CourtClock.COOLDOWN;
        else cursor = (cursor + 1) % order.length;
        owner.skill(skill, CourtClock.WARNING);
        owner.announceSkill(skill);
        serial = (serial + 1) % 1000000;
        count = CourtClock.zones(skill);
        boolean modern = skill == CourtClock.FOLD || skill == CourtClock.STASIS;
        if (!modern) owner.playSound("gtsr:entity.do-01." + clip(skill), 8, 1);
        for (int i = 0; i < count; i++) {
            times[i] = CourtClock.zoneContact(skill, i);
            // The radius-zero C11 signal only clocks the score. Victims are sampled at STOP.
            zones[i] = skill == CourtClock.STASIS ? ring(owner.posX, owner.posY, owner.posZ, 0, 0)
                : skill == CourtClock.FOLD ? fold(focus) : project(skill, i, focus);
            send(i, 0, modern ? CourtClock.end(skill) : times[i]);
        }
        double dx = focus.posX - owner.posX, dz = focus.posZ - owner.posZ;
        if (skill == CourtClock.FOLD) {
            dx = zones[0].tx - zones[0].x;
            dz = zones[0].tz - zones[0].z;
        }
        yaw = owner.rotationYawHead;
        double distance = Math.hypot(dx, dz);
        if (distance > .01) yaw += MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(-dx, dz)) - yaw);
        pitch = (float) Math.toDegrees(Math.atan2(owner.posY + owner.height * .5 - focus.posY, distance));
        oriented = true;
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

    private void pulse(int age, int skill) {
        for (int i = 0; i < count; i++) {
            if (times[i] - CourtClock.FREEZE == age && (i == 0 || times[i - 1] != times[i]))
                sound(i, "lock", 4.5F, 1 + .036F * i);
            if (times[i] != age) continue;
            send(i, 1, CourtClock.AFTER);
            if (i > 0 && times[i - 1] == age) continue;
            if (times[count - 1] == age) sound(i, "sentence", 5, 1);
            else sound(i, "impact", 4.5F, 1.09F - .052F * i);
            for (Object raw : owner.worldObj.playerEntities) {
                EntityPlayer player = (EntityPlayer) raw;
                if (!targetable(owner, player)) continue;
                for (int j = i; j < count && times[j] == age; j++) {
                    CombatGeometry g = zones[j];
                    if (!g.contains(player.posX, player.posY, player.posZ)
                        || !g.sharesFloor(owner.worldObj, player.posX, player.posY, player.posZ)) continue;
                    BossCombatEffects.hit(
                        owner,
                        player,
                        DamageSource.causeIndirectMagicDamage(owner, owner),
                        48 + 12 * owner.getCombatPhase());
                    break;
                }
                if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
            }
        }
    }

    private void sweep(int age) {
        if (age < CourtClock.FOLD_START || age > CourtClock.FOLD_LAST) return;
        if (age == CourtClock.FOLD_START) send(0, 1, CourtClock.end(CourtClock.FOLD) - age);
        CombatGeometry g = zones[0];
        double x = (g.tx - g.x) / 30, z = (g.tz - g.z) / 30;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer player = (EntityPlayer) raw;
            if (!targetable(owner, player) || swept.contains(player.getUniqueID())) continue;
            double dx = player.posX - g.x, dz = player.posZ - g.z;
            if (Math.abs(player.posY - g.y) > 5 || !CourtClock.folded(age, dx * x + dz * z, dx * z - dz * x)
                || !g.sharesFloor(owner.worldObj, player.posX, player.posY, player.posZ)) continue;
            swept.add(player.getUniqueID());
            BossCombatEffects.hitFinal(owner, player, BossCombatEffects.indirectMagic(owner), CourtClock.FOLD_DAMAGE);
            if (owner.getSkillId() != CourtClock.FOLD || !owner.isEntityAlive()) return;
        }
    }

    private void stasis(int age) {
        if (age == CourtClock.STOP) stasis = CourtStasis.stop(owner);
        if (stasis == null) return;
        if (age < CourtClock.RESUME) stasis.maintain();
        else {
            CourtStasis cast = stasis;
            stasis = null;
            send(0, 1, CourtClock.end(CourtClock.STASIS) - age);
            cast.release(judgment);
        }
    }

    void tick() {
        final long now = owner.worldObj.getTotalWorldTime();
        if (owner.getCombatPhase() == 4 && stasisReady < 0) stasisReady = now + CourtClock.COOLDOWN;
        boolean ready = owner.getCombatPhase() == 4 && now >= stasisReady;
        int skill = owner.getSkillId();
        if (skill == 0) {
            if (oriented) hold();
            if (!ready && delay-- > 0) {
                double a = owner.ticksExisted * .047;
                if (!owner.arenaStep(Math.cos(a) * .24, Math.sin(a) * .24, 7)) owner.towardsCenter(.25);
                return;
            }
            EntityPlayer target = choose();
            if (target == null) delay = 19;
            else begin(target, ready);
            return;
        }
        int age = owner.getSkillTicks() + 1;
        owner.skill(skill, age);
        hold();
        if (skill == CourtClock.STASIS) stasis(age);
        else if (skill == CourtClock.FOLD) sweep(age);
        else pulse(age, skill);
        if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
        if (age >= CourtClock.end(skill)) {
            cancel();
            // Readiness never truncates a cast; the first free tick is also the next announcement.
            if (ready) {
                EntityPlayer target = choose();
                if (target != null) begin(target, true);
            }
        }
    }

    void cancel() {
        cancel(!owner.isEntityAlive());
    }

    void cancel(boolean retiring) {
        int skill = owner.getSkillId();
        boolean modern = skill == CourtClock.FOLD || skill == CourtClock.STASIS;
        for (int i = 0; i < count; i++) {
            if (modern || times[i] + CourtClock.AFTER > owner.getSkillTicks()) send(i, 2, 0);
        }
        if (stasis != null) {
            stasis.release(null);
            stasis = null;
        }
        swept.clear();
        Arrays.fill(zones, null);
        if (retiring) {
            judgment.clear(owner);
            stasisReady = -1;
        }
        count = 0;
        delay = modern ? 0 : 32 - owner.getCombatPhase() * 4;
        owner.skill(0, 0);
    }

    void write(NBTTagCompound tag) {
        tag.setInteger("courtCursor", cursor);
        tag.setInteger("courtPhase", lastPhase);
        tag.setLong("courtStasisReady", stasisReady);
        judgment.write(tag);
    }

    void read(NBTTagCompound tag) {
        lastPhase = tag.getInteger("courtPhase");
        cursor = Math.max(0, tag.getInteger("courtCursor"));
        stasisReady = tag.hasKey("courtStasisReady", 4) ? tag.getLong("courtStasisReady") : -1;
        judgment.read(tag);
    }
}
