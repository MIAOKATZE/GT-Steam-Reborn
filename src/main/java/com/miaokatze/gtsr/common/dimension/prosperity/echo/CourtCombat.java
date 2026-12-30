// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.MathHelper;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

/** DO-01. One immutable floor axis per cast, one set of eligible victims per simultaneous strike. */
final class CourtCombat {

    static final String PREFIX = "court:";
    static final float WIDTH = 14, HEIGHT = 18;
    static final int SENTENCE = CourtClock.LIMIT;
    // Stasis is exclusively scheduled by its own deadline, never as a normal rotation slot.
    private static final int[][] ORDER = { { 2, 13, 12, 1 }, { 4, 14, 15, 3, 12, 1, 2, 13 },
        { 5, 7, 6, 4, 3, 2, 14, 13, 15, 1, 12 }, { 8, 9, 7, 10, 6, 14, 5, 4, 3, 13, 12, 2, 15, 1 } };

    private final EntityOldEcho owner;
    private final CourtJudgement judgment = new CourtJudgement();
    private final CourtStatus status = new CourtStatus();
    private final Set<UUID> swept = new HashSet<>();
    private CombatGeometry basis;
    private double fx, fz;
    private int cursor, serial, delay = 12, lastPhase;
    private int queuedPhase;
    private long stasisReady = -1;
    private CourtStasis stasis;
    private float yaw, pitch;
    private boolean oriented;

    CourtCombat(EntityOldEcho owner) {
        this.owner = owner;
        serial = owner.getSkillAnnouncementSerial() % 1000000;
    }

    static String clip(int skill) {
        return CourtClock.clip(skill);
    }

    static boolean unlocked(int phase, int skill) {
        int first = CourtClock.phase(skill);
        return first > 0 && phase >= first && phase <= 4;
    }

    int count(EntityPlayer player) {
        return judgment.count(player);
    }

    int remaining(EntityPlayer player, int skill) {
        return status.remaining(player, skill);
    }

    void tickStatus() {
        status.advance(owner);
    }

    /** One shared reaction per queued cast, including its entire recovery. */
    void gunHit() {
        if (queuedPhase != 0 || owner.quickCourtCast() || owner.getSkillId() == CourtClock.STASIS) return;
        int phase = owner.getCombatPhase();
        if (phase == 4) {
            long now = owner.worldObj.getTotalWorldTime();
            if (stasisReady >= 0 && stasisReady <= now) return;
            stasisReady = now;
        } else queuedPhase = phase;
        String key = phase == 4 ? "gtsr.court.gun_stasis" : "gtsr.court.gun_quick";
        for (Object member : owner.worldObj.playerEntities)
            if (member instanceof EntityPlayerMP p && targetable(owner, p))
                p.addChatMessage(new ChatComponentTranslation(key));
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

    /** A single basis and a clock are enough to reconstruct every moving area locally. */
    private void send(EntityPlayerMP viewer, int stage, int beat) {
        int skill = owner.getSkillId();
        int duration = stage == 2 ? 0 : CourtClock.end(skill) - owner.getSkillTicks();
        int sequence = serial * 32 + CourtClock.firstZone(skill, beat);
        int direction = skill == CourtClock.BOIL && stage == 1 && remaining(viewer, skill) > 0 ? 3 : beat;
        CombatEffects.sendTo(viewer, owner, sequence, stage, duration, 4, basis, skill, direction);
    }

    private void cue(int stage, int beat) {
        for (Object member : owner.worldObj.playerEntities)
            if (member instanceof EntityPlayerMP p) send(p, stage, beat);
    }

    void onStartTracking(EntityPlayerMP viewer) {
        if (viewer.worldObj != owner.worldObj) return;
        if (targetable(owner, viewer)) FictionNetwork.marks(viewer, count(viewer));
        if (stasis != null) stasis.replay(viewer);
        if (basis == null) return;
        int age = owner.getSkillTicks(), skill = owner.getSkillId(), beat = -1;
        while (beat + 1 < CourtClock.count(skill) && age >= CourtClock.contact(skill, beat + 1)) beat++;
        send(viewer, beat < 0 ? 0 : 1, Math.max(0, beat));
    }

    private CombatGeometry lock(int skill, EntityPlayer focus) {
        double x = owner.battlefieldX(), z = owner.battlefieldZ();
        double y = owner.hasBattlefield() ? owner.battlefieldY()
            : CombatGeometry.groundY(owner.worldObj, x, focus.posY, z);
        double dx = focus.posX - x, dz = focus.posZ - z;
        double distance = Math.hypot(dx, dz);
        // The book hinges on the plaza, not on the chosen victim (who would always stand on its safe spine).
        boolean fixed = distance < .01 || skill == CourtClock.BOOK;
        fx = fixed ? 0 : dx / distance;
        fz = fixed ? 1 : dz / distance;
        switch (skill) {
            case CourtClock.STASIS -> {
                // Sound clock only. C11 takes its snapshot at STOP, not at announcement.
                return new CombatGeometry(CombatGeometry.POINT, owner.posX, owner.posY, owner.posZ, 0, 0, 0, 0);
            }
            case CourtClock.FOLD -> {
                return new CombatGeometry(CombatGeometry.LINE, x, y, z, x + 30 * fx, z + 30 * fz, 7, 4);
            }
            case CourtClock.GATE, CourtClock.SPIKES, CourtClock.BOLT, CourtClock.FALL, CourtClock.CROSS, CourtClock.RAIN, CourtClock.BOUNCE -> {
                // In the book the selected foot position is (0,14). Resolve it once, even on another radius.
                x = focus.posX - 14 * fx;
                z = focus.posZ - 14 * fz;
            }
        }
        return new CombatGeometry(CombatGeometry.LINE, x, y, z, x + 30 * fx, z + 30 * fz, owner.battlefieldRadius(), 0);
    }

    private void begin(EntityPlayer focus, boolean ready) {
        int phase = owner.getCombatPhase();
        if (phase != lastPhase) {
            lastPhase = phase;
            cursor = 0;
        }
        int[] order = ORDER[phase - 1];
        int slot = ready ? CourtClock.STASIS : order[cursor % order.length];
        if (!ready) cursor = (cursor + 1) % order.length;
        begin(slot, focus);
    }

    void begin(int slot, EntityPlayer focus) {
        if (!unlocked(owner.getCombatPhase(), slot) || owner.getSkillId() != 0 || !targetable(owner, focus)) return;
        if (slot == CourtClock.STASIS) stasisReady = owner.worldObj.getTotalWorldTime() + CourtClock.COOLDOWN;
        owner.beginCourtSkill(slot, queuedPhase == owner.getCombatPhase() && slot != CourtClock.STASIS);
        queuedPhase = 0;
        owner.announceSkill(slot);
        serial = (serial + 1) % 1000000;
        basis = lock(slot, focus);
        cue(0, 0);
        yaw = owner.rotationYawHead;
        yaw += MathHelper.wrapAngleTo180_float((float) Math.toDegrees(Math.atan2(-fx, fz)) - yaw);
        double distance = Math.hypot(focus.posX - owner.posX, focus.posZ - owner.posZ);
        pitch = (float) Math.toDegrees(Math.atan2(owner.posY + owner.height * .5 - focus.posY, distance));
        oriented = true;
        hold();
    }

    private void hold() {
        owner.rotationYaw = owner.rotationYawHead = yaw;
        owner.rotationPitch = pitch;
    }

    private void pulse(int age, int skill) {
        for (int beat = 0; beat < CourtClock.count(skill); beat++) {
            int at = CourtClock.contact(skill, beat);
            if (age < at || age > CourtClock.through(skill, beat)) continue;
            boolean statusOnly = skill == CourtClock.BOIL || skill == CourtClock.WEIGHT;
            if (age == at) {
                swept.clear();
                if (statusOnly) status.start(owner, skill);
                cue(1, beat);
            }
            if (statusOnly) return;
            // Re-test the live feet on each pulse. Crossings are one union and leaving carries no debuff.
            if (skill == CourtClock.RIFT && age != at) {
                if ((age - at) % CourtClock.RIFT_INTERVAL != 0) return;
                swept.clear();
            }
            int start = CourtClock.firstZone(skill, beat), end = CourtClock.firstZone(skill, beat + 1);
            double progress = CourtClock.progress(skill, beat, age);
            for (Object raw : owner.worldObj.playerEntities) {
                EntityPlayer player = (EntityPlayer) raw;
                if (!targetable(owner, player) || swept.contains(player.getUniqueID())
                    || Math.abs(player.posY - basis.y) > 5) continue;
                double dx = player.posX - basis.x, dz = player.posZ - basis.z;
                for (int zone = start; zone < end; zone++) {
                    if (!CourtClock.area(skill, zone)
                        .containsOffset(dx, dz, fx, fz, progress)) continue;
                    if (!basis.sharesFloor(owner.worldObj, player.posX, player.posY, player.posZ)) break;
                    swept.add(player.getUniqueID());
                    BossCombatEffects.hitFinal(
                        owner,
                        player,
                        BossCombatEffects.indirectMagic(owner),
                        CourtClock.damage(skill, beat),
                        skill == CourtClock.BOLT && beat == 2 ? 10 : 0);
                    if (owner.getSkillId() != skill || !owner.isEntityAlive()) return;
                    break;
                }
            }
            return;
        }
    }

    private void stasis(int age) {
        if (age == CourtClock.STOP) stasis = CourtStasis.stop(owner);
        if (age == CourtClock.RESUME) cue(1, 0);
        if (stasis == null) return;
        if (age < CourtClock.RESUME) stasis.maintain();
        else {
            CourtStasis cast = stasis;
            stasis = null;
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
        int age = owner.advanceCourtSkill();
        hold();
        if (skill == CourtClock.STASIS) stasis(age);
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
        if (basis != null) {
            cue(2, 0);
            for (int beat = 1; beat < CourtClock.count(skill); ++beat)
                if (owner.getSkillTicks() >= CourtClock.contact(skill, beat)) cue(2, beat);
        }
        if (stasis != null) {
            stasis.release(null);
            stasis = null;
        }
        swept.clear();
        basis = null;
        if (retiring || queuedPhase != owner.getCombatPhase()) queuedPhase = 0;
        if (retiring) {
            status.clear();
            judgment.clear(owner);
            stasisReady = -1;
        }
        delay = 0;
        owner.skill(0, 0);
    }

    void write(NBTTagCompound tag) {
        tag.setInteger("courtCursor", cursor);
        tag.setInteger("courtPhase", lastPhase);
        tag.setLong("courtStasisReady", stasisReady);
        tag.setInteger("courtQueuedPhase", queuedPhase);
        judgment.write(tag);
    }

    void read(NBTTagCompound tag) {
        lastPhase = tag.getInteger("courtPhase");
        cursor = Math.max(0, tag.getInteger("courtCursor"));
        stasisReady = tag.hasKey("courtStasisReady", 4) ? tag.getLong("courtStasisReady") : -1;
        int queued = tag.getInteger("courtQueuedPhase");
        queuedPhase = queued > 0 && queued < 4 && queued == owner.getCombatPhase() ? queued : 0;
        judgment.read(tag);
    }
}
