// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** DC-08. The mother owns the current telegraphs. The independent family roster survives phase changes. */
final class HiveCombat extends EchoIndustrialCombat {

    private static final int[] PHASE = { 0, 1, 1, 1, 3, 2, 2, 3, 2, 3, 4, 4, 4, 2, 3 };
    private static final int[] ROTATION = { 1, 3, 2, 8, 6, 5, 13, 7, 4, 9, 14, 11, 12 };
    private static final int[] DELAY = { 0, 228, 76, 158, 172, 250, 186, 274, 234, 208, HiveClock.CHORUS_DELAY, 310,
        340, 194, 174 };

    private final EntityOldEcho owner;
    final HiveChoir choir;
    int cooldown = 50;
    private int serial, lastSkill, interruptions, sealed, warningCount, visible;
    private final int[] skillCooldown = new int[PHASE.length];
    private final CombatGeometry[] warnings = new CombatGeometry[HiveClock.MAX_MARKS];
    private final int[] strikes = new int[warnings.length], beats = new int[warnings.length];
    private CombatGeometry[] sites;
    // Each bit belongs to one volley. Two mortar fields can persist at the same time.
    private Map<UUID, Integer> groupContacts;
    private HiveSilk web;
    private double fx, fz, x, y, z;
    private float bearing;

    HiveCombat(EntityOldEcho owner) {
        this.owner = owner;
        choir = new HiveChoir(owner);
    }

    static boolean unlocked(int phase, int slot) {
        return phase >= 1 && phase <= 4 && slot >= 1 && slot < PHASE.length && phase >= PHASE[slot];
    }

    static int amount(int slot, int beat, int phase) {
        if (HiveClock.contact(slot, beat) < 0) return 0;
        return switch (slot) {
            case 2 -> beat == 0 ? 30 : 20;
            case 3, 14 -> 34;
            case 4 -> 32;
            case 6 -> 28;
            case 13 -> 26;
            default -> 0;
        };
    }

    @Override
    CombatGeometry[] footprints() {
        return Arrays.copyOf(warnings, warningCount);
    }

    @Override
    HiveCombat nextRound() {
        remove();
        HiveCombat next = new HiveCombat(owner);
        next.serial = serial;
        return next;
    }

    @Override
    boolean invulnerable() {
        return choir.protectedHive();
    }

    @Override
    boolean hasHiveActivity() {
        return exposed > 0 || warningCount > 0 || choir.count() != 0;
    }

    @Override
    void tickTimers() {
        choir.tick();
        if (cooldown > 0) cooldown--;
        for (int i = 1; i < skillCooldown.length; i++) if (skillCooldown[i] > 0) skillCooldown[i]--;
        advanceExposure(owner);
    }

    @Override
    void enteredPhase() {
        lastSkill = 0;
        cooldown = 60;
        Arrays.fill(skillCooldown, 0);
    }

    @Override
    boolean canInterruptBrood() {
        int id = owner.getSkillId();
        return (id == 1 || id == 5 || id == 8) && owner.getSkillTicks() < HiveClock.contact(id, 0);
    }

    @Override
    void damaged(DamageSource source, boolean ranged) {
        if (invulnerable() || !owner.industrialMelee(source, ranged)) return;
        if (exposed > 0) {
            exposed = 0;
            owner.setBroodState(0);
        } else if (canInterruptBrood() && ++interruptions == 2) {
            cancel();
            expose();
        }
    }

    private void expose() {
        startExposure(owner, HiveClock.EXPOSED);
        cooldown = Math.max(cooldown, exposed);
    }

    private void finish() {
        if (web != null) web.release(null, 0);
        web = null;
        Arrays.fill(warnings, 0, warningCount, null);
        sites = null;
        groupContacts = null;
        warningCount = visible = interruptions = sealed = 0;
        owner.skill(0, 0);
    }

    @Override
    void cancel() {
        for (int i = 0; i < warningCount; i++) {
            if ((visible & 1 << i) != 0 && owner.getSkillTicks() < strikes[i] + span(i, 1)) signal(i, 2);
        }
        if (exposed > 0) owner.setBroodState(0);
        exposed = 0;
        finish();
        if (!owner.isEntityAlive()) choir.clear();
    }

    void remove() {
        cancel();
        choir.clear();
    }

    private boolean valid(EntityPlayer p) {
        return p != null && owner.inBattlefield(p)
            && (owner.hasBattlefield() || owner.getDistanceSqToEntity(p) <= 48 * 48);
    }

    private boolean allowed(int skill) {
        if (!invulnerable()) return true;
        return switch (skill) {
            case 2, 3, 4, 6, 9, 13, 14 -> true;
            default -> false;
        };
    }

    int choose(EntityPlayer target) {
        int phase = owner.getCombatPhase();
        if (phase == 4 && !invulnerable() && skillCooldown[HiveClock.CHORUS] == 0) {
            if (choir.alive() >= HiveClock.THRESHOLD) return HiveClock.CHORUS;
            if (skillCooldown[12] == 0) return 12;
        }
        // Introduce the newly unlocked brood on each phase edge, then resume the shared rotation.
        int start = 0;
        for (int i = 0; i < ROTATION.length; i++) {
            if (lastSkill == 0 ? PHASE[ROTATION[i]] == phase : ROTATION[i] == lastSkill) {
                start = lastSkill == 0 ? i : i + 1;
                break;
            }
        }
        double distance = Math.hypot(target.posX - owner.posX, target.posZ - owner.posZ);
        for (int i = 0; i < ROTATION.length; i++) {
            int id = ROTATION[(start + i) % ROTATION.length];
            if (!unlocked(phase, id) || skillCooldown[id] > 0 || !allowed(id)) continue;
            if (id == 5 && choir.alive() == 0 || id == 3 && distance > HiveClock.PULSE_RADIUS + 2
                || id == 6 && distance > HiveClock.WING_REACH + 3) continue;
            if ((id == 1 || id == 11 || id == 12) && !choir.available(HiveFormation.kind(id))) continue;
            return id;
        }
        return 0;
    }

    private void aim(EntityPlayer player) {
        x = owner.posX;
        y = owner.posY;
        z = owner.posZ;
        double dx = player.posX - x, dz = player.posZ - z, len = Math.hypot(dx, dz);
        fx = len < .01 ? 1 : dx / len;
        fz = len < .01 ? 0 : dz / len;
        bearing = (float) Math.toDegrees(Math.atan2(-fx, fz));
    }

    private CombatGeometry mark(int shape, double across, double along, double tx, double tz, double width) {
        return new CombatGeometry(
            shape,
            x + across * fz + along * fx,
            y,
            z - across * fx + along * fz,
            x + tx * fz + tz * fx,
            z - tx * fx + tz * fz,
            width,
            shape == CombatGeometry.CONE ? 3 : 0);
    }

    private CombatGeometry pattern(int id, int beat, int j, int i) {
        int side = j == 0 ? -1 : 1;
        return switch (id) {
            case 1, 7, 8, 11 -> sites[i];
            case 2 -> HiveClock.spore(i, x, y, z, fx, fz);
            case 3 -> mark(CombatGeometry.CIRCLE, 0, 0, 0, 1, HiveClock.PULSE_RADIUS);
            case 4 -> mark(
                CombatGeometry.POINT,
                4.5 * (beat - 3),
                beat == 3 ? 17 : (beat & 1) == 0 ? 13 : 19,
                .51 * (beat - 3),
                -1.7,
                6.5);
            case 5, 10 -> choir.center();
            case 6 -> mark(CombatGeometry.CONE, 0, 0, 0, 1, HiveClock.WING_REACH);
            case 9 -> mark(CombatGeometry.LINE, 10 * side, 2, 10 * side, 29, 7.25);
            case 12 -> mark(CombatGeometry.POINT, 0, 0, 0, 1, 3.5);
            case 13 -> {
                double end = HiveClock.needleOffset(i);
                yield mark(CombatGeometry.LINE, end * .45, 5, end, HiveClock.NEEDLE_END, 1.6);
            }
            default -> null; // H14 locks each individual footprint when its own warning starts.
        };
    }

    @Override
    void begin(int slot, EntityPlayer target) {
        if (!valid(target) || !allowed(slot) || slot < 1 || slot >= PHASE.length) return;
        if (slot == HiveClock.CHORUS) {
            if (skillCooldown[slot] > 0) return;
            if (choir.alive() < HiveClock.THRESHOLD) {
                if (skillCooldown[12] > 0) return;
                slot = 12;
            }
        }
        if (owner.getSkillId() != 0) cancel();
        aim(target);
        lastSkill = slot;
        cooldown = HiveClock.recovery(slot);
        skillCooldown[slot] = DELAY[slot];
        owner.skill(slot, 0);
        owner.announceSkill(slot);
        serial = (serial + 1) % 1000000;
        owner.getNavigator()
            .clearPathEntity();
        owner.motionX = owner.motionZ = 0;
        if (slot == 9) web = new HiveSilk();
        if (slot == 1 || slot == 7 || slot == 8 || slot == 11 || slot == 12) {
            sites = new HiveFormation(owner, slot, fx, fz, slot == 12 ? 0 : owner.worldObj.rand.nextInt()).sites;
        }
        for (int beat = 0; HiveClock.contact(slot, beat) >= 0; beat++) {
            for (int j = 0; j < HiveClock.marks(slot, beat); j++) {
                int i = warningCount++;
                strikes[i] = HiveClock.contact(slot, beat);
                beats[i] = beat;
                warnings[i] = pattern(slot, beat, j, i);
                if (slot != 14 && warnings[i] == null) strikes[i] = -1;
                if (strikes[i] == span(i, 0)) signal(i, 0);
            }
        }
    }

    private int span(int i, int stage) {
        return HiveClock.span(owner.getSkillId(), beats[i], stage);
    }

    private void signal(int i, int stage) {
        if (stage == 2) visible &= ~(1 << i);
        else visible |= 1 << i;
        CombatEffects.send(owner, serial * 32 + i, stage, span(i, stage), 3, warnings[i], owner.getSkillId(), beats[i]);
    }

    @Override
    void onStartTracking(EntityPlayerMP viewer) {
        int age = owner.getSkillTicks();
        for (int i = 0; i < warningCount; i++) {
            int left = remaining(i, age);
            if (left == 0) continue;
            int stage = age < strikes[i] ? 0 : 1;
            CombatEffects
                .sendTo(viewer, owner, serial * 32 + i, stage, left, 3, warnings[i], owner.getSkillId(), beats[i]);
        }
    }

    /** A joining viewer sees only the unspent portion of this mark, including overlapping waves. */
    int remaining(int i, int tick) {
        if ((visible & 1 << i) == 0) return 0;
        int age = tick - strikes[i];
        return age < 0 ? -age : Math.max(0, span(i, 1) - age);
    }

    private void drop(int i) {
        if ((visible & 1 << i) != 0) signal(i, 2);
        strikes[i] = -1;
    }

    private void reveal(int id, int i, EntityPlayer target) {
        if (id == 14) {
            if (!valid(target)) {
                drop(i);
                return;
            }
            double side = beats[i] % 2 == 0 ? -1.05 : 1.05;
            double ground = CombatGeometry.groundY(owner.worldObj, target.posX, target.posY, target.posZ);
            if (!owner.battlefieldContains(target.posX, ground, target.posZ)) {
                drop(i);
                return;
            }
            warnings[i] = new CombatGeometry(
                CombatGeometry.POINT,
                target.posX,
                ground,
                target.posZ,
                x + side * fz - 1.8 * fx,
                z - side * fx - 1.8 * fz,
                6.5,
                0);
        }
        signal(i, 0);
    }

    private boolean pinned(CombatGeometry g) {
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (valid(p) && Math.abs(p.posY - g.y) < .9 && g.contains(p.posX, p.posY, p.posZ)) return true;
        }
        return false;
    }

    private boolean support(int slot, int i, EntityPlayer target) {
        if (slot == 5 || slot == HiveClock.CHORUS) return choir.grant(slot == HiveClock.CHORUS, serial * 32 + i);
        if (slot == 8 && pinned(warnings[i])) {
            if (++sealed == 2) expose();
            return false;
        }
        if (slot == 12) {
            int from = beats[i] * 12;
            boolean spawned = false;
            for (int j = from; j < from + 12 && choir.available(EchoKind.DR18); j++) {
                spawned |= HiveBrood.spawn(owner, target, slot, sites[j], j, false);
            }
            return spawned;
        }
        return HiveBrood.spawn(owner, target, slot, sites[i], i, false);
    }

    private void affect(int id, int i, int age) {
        int beat = beats[i];
        CombatGeometry g = warnings[i];
        int mask = 1 << beat;
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (!valid(p) || Math.abs(p.posY - g.y) > 5) continue;
            int previous = groupContacts == null ? 0 : groupContacts.getOrDefault(p.getUniqueID(), 0);
            if ((previous & mask) != 0) continue;
            boolean hit = switch (id) {
                case 6 -> HiveClock.wingHit(g, beat, age, p.posX, p.posZ);
                case 13 -> HiveClock.needleHit(g, age, p.posX, p.posZ);
                default -> g.contains(p.posX, p.posY, p.posZ);
            };
            if (!hit || !g.sharesFloor(owner.worldObj, p.posX, p.posY, p.posZ)) continue;
            if (id == 9) {
                web.touch(p, owner.getSkillTicks());
                continue;
            }
            if ((id == 2 || id == 4 || id == 14) && !HiveSpores.reaches(owner, g, p)) continue;
            if ((id == 6 || id == 3) && !owner.canEntityBeSeen(p)) continue;
            if (groupContacts == null) groupContacts = new HashMap<>();
            groupContacts.put(p.getUniqueID(), previous | mask);
            strike(p, id, beat);
            if (owner.getSkillId() != id || !owner.isEntityAlive()) return;
        }
    }

    private void strike(EntityPlayer player, int id, int beat) {
        int total = amount(id, beat, owner.getCombatPhase());
        DamageSource source = BossCombatEffects.physical(owner);
        if (id != 6) source.setMagicDamage();
        if (id == 2 || id == 3) {
            int blast = id == 2 && beat != 0 ? 6 : 10;
            DamageSource explosion = BossCombatEffects.physical(owner)
                .setExplosion();
            BossCombatEffects.hitFinal(owner, player, source, total - blast, explosion, blast, id == 3 ? 5 : 0);
        } else BossCombatEffects.hitFinal(owner, player, source, total);
    }

    private void update(int skill, int i, int tick, EntityPlayer target) {
        if (strikes[i] < 0) return;
        int age = tick - strikes[i];
        if (age == -span(i, 0)) reveal(skill, i, target);
        if ((visible & 1 << i) == 0 || age >= span(i, 1)) return;
        if ((skill == 13 && age >= -HiveClock.lead(13) || (skill == 2 || skill == 4 || skill == 14) && age <= 0)
            && !HiveSpores.clear(owner, warnings[i], skill, beats[i], i, age)) {
            drop(i);
            if (skill == 2 && i == 0) for (int child = 1; child < warningCount; child++) drop(child);
            return;
        }
        if (age < 0) return;
        boolean offense = skill == 9 || amount(skill, beats[i], owner.getCombatPhase()) != 0;
        if (age == 0) {
            if (!offense && !support(skill, i, target)) {
                drop(i);
                return;
            }
            signal(i, 1);
        }
        if (offense) affect(skill, i, age);
    }

    @Override
    void tick(EntityPlayer target) {
        int id = owner.getSkillId();
        if (id == 0) {
            if (cooldown > 0 || !valid(target)) return;
            int next = choose(target);
            if (next > 0) begin(next, target);
            return;
        }
        float turn = MathHelper.wrapAngleTo180_float(bearing - owner.rotationYaw);
        owner.rotationYaw += Math.max(-18F, Math.min(18F, turn));
        owner.rotationYawHead = owner.renderYawOffset = owner.rotationYaw;
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(id, ticks);
        for (int i = 0; i < warningCount; i++) {
            update(id, i, ticks, target);
            if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        }
        if (web != null) web.release(owner, ticks);
        if (ticks >= HiveClock.recovery(id)) finish();
    }

    @Override
    void write(NBTTagCompound n) {
        n.setInteger("industrialCombatCooldown", cooldown);
        n.setInteger("industrialLastSkill", lastSkill);
        n.setInteger("industrialCombatSerial", serial);
        for (int i = 1; i < skillCooldown.length; i++) n.setInteger("industrialSkillCooldown" + i, skillCooldown[i]);
        choir.write(n);
    }

    @Override
    void read(NBTTagCompound n) {
        finish();
        exposed = 0;
        cooldown = Math.max(35, Math.min(HiveClock.end(5), n.getInteger("industrialCombatCooldown")));
        lastSkill = Math.max(0, Math.min(skillCooldown.length - 1, n.getInteger("industrialLastSkill")));
        serial = Math.max(0, Math.min(999999, n.getInteger("industrialCombatSerial")));
        for (int i = 1; i < skillCooldown.length; i++) skillCooldown[i] = Math
            .max(0, Math.min(TechniqueSlots.MAX_TICKS, n.getInteger("industrialSkillCooldown" + i)));
        choir.read(n);
    }
}
