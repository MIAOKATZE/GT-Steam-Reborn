// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;

/** Server-owned industrial skill timelines; cooldowns persist independently of canceled casts. */
final class EchoIndustrialCombat {

    // Resume after the previous skill, skipping casts out of range or on cooldown.
    private static final int[][] FOUNDRY = { { 1, 2 }, { 6, 8, 3, 2, 1 }, { 7, 9, 4, 8, 6, 2, 3, 1 },
        { 10, 5, 9, 2, 8, 4, 7, 6, 3, 1 } };
    private static final int[][] HIVE = { { 1, 2 }, { 6, 8, 5, 3, 1, 2 }, { 7, 9, 8, 5, 4, 6, 1, 3, 2 },
        { 8, 10, 9, 7, 5, 6, 1, 4, 2, 3 } };
    private static final int[] FOUNDRY_DELAY = { 0, 76, 132, 168, 190, 245, 220, 248, 208, 224, 310 };
    private static final int[] HIVE_DELAY = { 0, 228, 76, 158, 172, 215, 186, 204, 234, 208, 280 };
    private static final int[] FOUNDRY_DAMAGE = { 0, 13, 14, 14, 16, 19, 16, 18, 18, 20, 24 };
    private static final int[] HIVE_DAMAGE = { 0, 9, 11, 12, 13, 10, 14, 13, 15, 14, 18 };
    private static final int FOLLOW_WARNING = 20;

    private final EntityOldEcho owner;
    private int cooldown = 50, serial, lastSkill;
    private int exposed, interruptions, warningCount, sealedEggs;
    private boolean chargeMissed, untouched;
    private final CombatGeometry[] warnings = new CombatGeometry[10];
    private final int[] strikes = new int[warnings.length];
    private final int[] skillCooldown = new int[FOUNDRY_DELAY.length];
    private int bonesCooldown, bonesTicks;
    private double x, y, z, ox, oy, oz;
    private int broodCount, broodIndex, wave;
    private CombatGeometry nest;
    private List<EntityOldEcho> singers;

    EchoIndustrialCombat(EntityOldEcho owner) {
        this.owner = owner;
    }

    private boolean hive() {
        return owner.getKind() == EchoKind.DC08;
    }

    private int palette() {
        return hive() ? 3 : 0;
    }

    private int lastImpact = -100, lastSummon = -100;

    private void sound(String event) {
        // A sweep can touch several zones a few ticks apart. The first contact carries the full rubble tail.
        int now = owner.ticksExisted;
        boolean contact = "slam".equals(event) || "stomp".equals(event) || "impact".equals(event);
        boolean rapid = contact && now - lastImpact < (hive() ? 9 : 29);
        if (rapid && now - lastImpact < 5) return;
        if (contact) lastImpact = now;
        if ("summon".equals(event)) {
            if (now - lastSummon < 35) return;
            lastSummon = now;
        }
        String clip = rapid && !hive() ? "hurt" : event;
        owner.worldObj.playSoundEffect(
            owner.posX,
            owner.posY + owner.height * .31,
            owner.posZ,
            "gtsr:" + (hive() ? "hive." : "colossus.") + clip,
            rapid ? .82F : contact ? 1.68F : 1.86F,
            rapid ? 1.08F : hive() ? 1F : .94F);
    }

    void tickTimers() {
        if (cooldown > 0) cooldown--;
        for (int i = 1; i < skillCooldown.length; i++) if (skillCooldown[i] > 0) skillCooldown[i]--;
        if (bonesCooldown > 0) bonesCooldown--;
        if (bonesTicks > 0 && --bonesTicks == 0) owner.getDataWatcher()
            .updateObject(16, 0);
        if (exposed > 0 && --exposed == 0) owner.getDataWatcher()
            .updateObject(16, 0);
    }

    private void openCore() {
        bonesTicks = 0;
        exposed = 55;
        cooldown = Math.max(cooldown, exposed);
        owner.getDataWatcher()
            .updateObject(16, -1);
        sound(hive() ? "impact" : "stomp");
    }

    boolean canInterruptBrood() {
        int id = owner.getSkillId();
        return (id == 1 || id == 5 || id == 8) && owner.getSkillTicks() < windup(id);
    }

    void damaged(DamageSource source, boolean ranged) {
        if (EncounterDamage.explosion(source) || EncounterDamage.infinity(source) || EncounterDamage.radiation(source))
            return;
        boolean contact = (exposed > 0 || hive()) && owner.contact(source, ranged);
        if (exposed > 0) {
            if (contact) {
                exposed = 0;
                owner.getDataWatcher()
                    .updateObject(16, 0);
            }
            return;
        }
        if (hive()) {
            if (canInterruptBrood() && contact && ++interruptions >= 2) {
                cancelCast();
                openCore();
            }
        } else if (ranged && bonesCooldown == 0) {
            bonesTicks = 160;
            bonesCooldown = 600;
            owner.getDataWatcher()
                .updateObject(16, bonesTicks);
            // Plating has its own status strip. It does not replace a simultaneous skill announcement.
        }
    }

    void enteredPhase() {
        lastSkill = 0;
        cooldown = 60;
        Arrays.fill(skillCooldown, 0);
        bonesTicks = 0;
        owner.getDataWatcher()
            .updateObject(16, 0);
    }

    void cancel() {
        cancelCast();
        // A leash reset, phase boundary or removal ends the brood. A melee interrupt only ends its cast.
        if (hive()) for (EntityOldEcho child : liveBrood()) child.setDead();
    }

    private void finishCast() {
        owner.skill(0, 0);
        broodCount = broodIndex = wave = warningCount = interruptions = 0;
        nest = null;
        singers = null;
    }

    private void cancelCast() {
        boolean charging = !hive() && owner.getSkillId() == 2 && owner.getSkillTicks() < windup(2) + 24;
        for (int i = 0; i < warningCount; i++) if (charging || strikes[i] > owner.getSkillTicks()) signal(i, 2, 0);
        if (exposed > 0) owner.getDataWatcher()
            .updateObject(16, 0);
        exposed = 0;
        finishCast();
    }

    static boolean unlocked(boolean hive, int phase, int skill) {
        if (phase < 1 || phase > 4) return false;
        for (int id : (hive ? HIVE : FOUNDRY)[phase - 1]) if (id == skill) return true;
        return false;
    }

    // Count only this owner's living brood, including children lured outside the current arena.
    // Take one snapshot per wave/command, never a world scan per tick or per attempted spawn.
    private List<EntityOldEcho> liveBrood() {
        List<EntityOldEcho> children = new ArrayList<>();
        for (Object raw : owner.worldObj.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho)) continue;
            EntityOldEcho child = (EntityOldEcho) raw;
            if (child.isEntityAlive() && child.isSummonedBy(owner)) children.add(child);
        }
        return children;
    }

    private void command() {
        for (EntityOldEcho child : liveBrood()) {
            child.addPotionEffect(new PotionEffect(Potion.resistance.id, 160, 1));
            child.addPotionEffect(new PotionEffect(Potion.regeneration.id, 160, 1));
            child.addPotionEffect(new PotionEffect(Potion.damageBoost.id, 160, 0));
            child.setAttackTarget(owner.getAttackTarget());
        }
    }

    // Match the front edge of the actual 24-step sweep. A stationary target outside that
    // footprint should draw a marked aftershock, never a charge that cannot reach it.
    private boolean canCharge(EntityPlayer target, double distance) {
        if (distance > 21.1 || distance < .01) return false;
        double steps = Math.max(1, Math.min(24, Math.ceil((distance - 5.5) / .65)));
        double ratio = steps * .65 / distance;
        return owner.withinArena(
            owner.posX + (target.posX - owner.posX) * ratio,
            owner.posZ + (target.posZ - owner.posZ) * ratio,
            23);
    }

    private boolean reaches(int id, EntityPlayer target, double distance) {
        if (hive()) return id != 5 || !liveBrood().isEmpty();
        if (id == 1 || id >= 8) return true;
        if (id == 7) return distance <= 42;
        if (Math.abs(target.posY - owner.posY) > 5) return false;
        if (id == 2) return canCharge(target, distance);
        return distance <= (id == 6 ? 25 : id == 5 ? 20 : id == 4 ? 17 : 16);
    }

    private int choose(EntityPlayer target) {
        int phase = owner.getCombatPhase();
        int[] rotation = (hive() ? HIVE : FOUNDRY)[phase - 1];
        double distance = Math.hypot(target.posX - owner.posX, target.posZ - owner.posZ);
        if (!hive() && lastSkill == 0
            && phase == 1
            && distance > 10
            && skillCooldown[2] == 0
            && reaches(2, target, distance)) return 2;
        int start = 0;
        for (int i = 0; i < rotation.length; i++) if (rotation[i] == lastSkill) start = i + 1;
        for (int i = 0; i < rotation.length; i++) {
            int id = rotation[(start + i) % rotation.length];
            if (skillCooldown[id] == 0 && reaches(id, target, distance)) return id;
        }
        return 0;
    }

    private void warn(int at, CombatGeometry geometry) {
        strikes[warningCount] = at;
        warnings[warningCount] = geometry;
        // Show the opener immediately. Reveal follow-ups in order so the safe pockets stay readable.
        if (at == windup(owner.getSkillId())) signal(warningCount, 0, at);
        warningCount++;
    }

    private void signal(int index, int stage, int duration) {
        CombatEffects
            .send(owner, serial * 32 + index, stage, duration, palette(), warnings[index], owner.getSkillId(), 0);
    }

    private boolean valid(EntityPlayer player) {
        return player.worldObj == owner.worldObj && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage
            && owner.withinArena(player.posX, player.posZ, 48);
    }

    private int windup(int id) {
        if (id == 6 || id == 10) return 36;
        if (id == 7) return 50;
        return id >= 8 || !hive() && id == 2 ? 30 : 40;
    }

    private CombatGeometry radial(double inner, double outer) {
        return new CombatGeometry(
            inner == 0 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
            ox,
            oy,
            oz,
            0,
            0,
            outer,
            inner);
    }

    private void prepare(int id, EntityPlayer target) {
        int phase = owner.getCombatPhase();
        lastSkill = id;
        interruptions = warningCount = sealedEggs = 0;
        untouched = true;
        cooldown = endTick(id) + 20 - phase * 4;
        skillCooldown[id] = (hive() ? HIVE_DELAY : FOUNDRY_DELAY)[id];
        owner.skill(id, 0);
        owner.announceSkill(id);
        serial = (serial + 1) % 1000000;
        x = target.posX;
        z = target.posZ;
        y = CombatGeometry.groundY(owner.worldObj, x, target.posY, z);
        if (Math.abs(target.posY - y) > 5) y = target.posY;
        ox = owner.posX;
        oy = owner.posY;
        oz = owner.posZ;
        owner.getNavigator()
            .clearPathEntity();
        owner.motionX = owner.motionZ = 0;
        int delay = windup(id);
        double dx = x - ox, dz = z - oz, length = Math.sqrt(dx * dx + dz * dz);
        if (length < .01) {
            dx = length = 1;
            dz = 0;
        }
        double ax = dx / length, az = dz / length;
        if (id >= 6) {
            if (hive()) broodPattern(id, ax, az);
            else forgePattern(id, ax, az);
            return;
        }
        if (hive()) {
            if (id == 1) {
                warn(delay, radial(0, 8));
                warn(delay + 16, radial(8, 16));
                warn(delay + 32, point(5));
            } else if (id == 2) {
                warn(delay, point(5.5));
                warn(delay + 20, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 13, 5));
            } else if (id == 3) {
                warn(delay, radial(7, 18));
                warn(delay + 20, radial(0, 8));
            } else if (id == 4) {
                warn(delay, MimeticCombat.axis(x, y, z, ax, az, 3.5));
                warn(delay + 16, MimeticCombat.axis(x, y, z, -az, ax, 3.5));
            } else {
                warn(delay, radial(0, 9));
                warn(delay + 16, radial(9, 20));
            }
            if (phase == 4 && id >= 3) warn(delay + 36, point(5));
            sound(id == 1 || id == 5 ? "summon" : "launch");
            return;
        }
        switch (id) {
            case 1:
                warn(delay, radial(0, 10));
                if (length > (phase >= 2 ? 16 : 10) || Math.abs(target.posY - owner.posY) > 5) {
                    warn(delay + 14, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 5, 0));
                }
                if (phase >= 2) warn(delay + 22, radial(10, 16));
                if (phase >= 3) warn(delay + 36, point(4.5));
                break;
            case 2:
                chargeMissed = true;
                // Lock both the destination and the width. Damage only sweeps through ground actually traversed.
                x = ox + ax * 15.6;
                z = oz + az * 15.6;
                warn(
                    delay,
                    new CombatGeometry(CombatGeometry.LINE, ox, owner.posY, oz, x + ax * 5.5, z + az * 5.5, 5.5, 0));
                break;
            case 3:
                warn(delay, radial(0, 8));
                warn(delay + 16, radial(8, 12));
                warn(delay + 32, radial(12, 19));
                if (phase >= 3) warn(delay + 42, radial(0, 9));
                break;
            case 4:
                warn(delay, new CombatGeometry(CombatGeometry.CONE, ox, owner.posY, oz, ox + ax, oz + az, 17, 0));
                warn(delay + 16, new CombatGeometry(CombatGeometry.CONE, ox, oy, oz, ox - ax, oz - az, 20, 0));
                warn(delay + 32, MimeticCombat.axis(ox, oy, oz, -az, ax, 4));
                break;
            default:
                warn(delay, radial(9, 20));
                warn(delay + 20, radial(0, 9));
                warn(
                    delay + 40,
                    new CombatGeometry(
                        CombatGeometry.LINE,
                        ox - az * 20,
                        owner.posY,
                        oz + ax * 20,
                        ox + az * 20,
                        oz - ax * 20,
                        3,
                        0));
        }
        sound(id == 2 ? "charge" : id == 3 ? "stomp" : "attack");
    }

    private int endTick(int id) {
        if (id == 10) return 128;
        if (id >= 8) return 104;
        return id == 6 ? 96 : id == 7 ? 112 : windup(id) + 44;
    }

    private CombatGeometry point(double radius) {
        return new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, radius, 0);
    }

    private CombatGeometry press(double ax, double az, double offset) {
        double x0 = ox - az * offset, z0 = oz + ax * offset;
        return new CombatGeometry(
            CombatGeometry.LINE,
            x0 - ax * 5,
            owner.posY,
            z0 - az * 5,
            x0 + ax * 25,
            z0 + az * 25,
            2.6,
            0);
    }

    private void forgePattern(int id, double ax, double az) {
        if (id == 6) {
            for (int side : new int[] { -1, 1 }) warn(36, press(ax, az, side * 10));
            for (int side : new int[] { -1, 1 }) warn(54, press(ax, az, side * 5));
            warn(72, press(ax, az, 0));
            if (owner.getCombatPhase() >= 3) warn(86, MimeticCombat.axis(x, y, z, -az, ax, 3.5));
            sound("vice");
        } else if (id == 7) {
            // The cross at the old target stays fixed while the third pulse travels back to the furnace.
            warn(50, new CombatGeometry(CombatGeometry.LINE, ox, owner.posY, oz, ox + ax * 42, oz + az * 42, 3.4, 0));
            warn(
                70,
                new CombatGeometry(CombatGeometry.LINE, x - az * 19, y, z + ax * 19, x + az * 19, z - ax * 19, 3, 0));
            warn(90, new CombatGeometry(CombatGeometry.LINE, ox + ax * 42, owner.posY, oz + az * 42, ox, oz, 5, 0));
            if (owner.getCombatPhase() == 4) warn(104, point(6));
            sound("overload");
        } else if (id == 8) {
            // The gap between the rails is crushed next. Cross one cooled rail before the transverse cut.
            corridor(30, ax, az, 0, 1.7);
            warn(45, MimeticCombat.axis(x, y, z, ax, az, 3.3));
            corridor(60, -az, ax, 0, 1.7);
            warn(75, MimeticCombat.axis(x, y, z, -az, ax, 3.3));
            if (owner.getCombatPhase() == 4) warn(90, point(5.5));
            sound("rail");
        } else if (id == 9) {
            // Pressure drops towards the captured target. A player near the seam can escape back over it.
            for (int i = 0; i < 3; i++) {
                int inner = 16 - 5 * i;
                warn(
                    30 + i * 15,
                    new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, i == 0 ? 40 : inner + 6, inner));
            }
            warn(76, point(7));
            if (owner.getCombatPhase() == 4) warn(91, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 24, 8));
            sound("pressure");
        } else {
            // Two diagonal shears, then a reversing pair of shock fronts. The final cut follows the old axis.
            warn(36, MimeticCombat.axis(x, y, z, ax - az, az + ax, 4.5));
            warn(50, MimeticCombat.axis(x, y, z, ax + az, az - ax, 4.5));
            warn(66, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 40, 7));
            warn(82, point(8));
            warn(98, MimeticCombat.axis(x, y, z, ax, az, 5));
            warn(112, MimeticCombat.axis(x, y, z, -az, ax, 5));
            sound("upheaval");
        }
    }

    private void corridor(int at, double ax, double az, double offset, double halfGap) {
        for (int side = -1; side <= 1; side += 2) {
            double shift = offset + side * (13 + halfGap);
            warn(at, MimeticCombat.axis(x - az * shift, y, z + ax * shift, ax, az, 13));
        }
    }

    private void broodPattern(int id, double ax, double az) {
        if (id == 6) {
            for (int i = 0; i < 2; i++) {
                double side = i == 0 ? 8 : -8;
                warn(
                    36 + i * 18,
                    new CombatGeometry(CombatGeometry.RING, ox - az * side, owner.posY, oz + ax * side, 0, 0, 16, 6));
            }
            warn(72, radial(0, 10));
            if (owner.getCombatPhase() >= 3) warn(86, point(5));
            sound("wings");
        } else if (id == 7 || id == 8) {
            // Split eggs alternate sides. The tide advances one pod at a time along a hooked route.
            int count = id == 7 ? 3 : 5;
            for (int i = 0; i < count; i++) {
                double side = id == 7 ? (i == 1 ? 5 : i == 2 ? -5 : 0) : Math.min(i, 5 - i) * 4;
                double along = id == 8 && i >= 3 ? 4 : 0;
                double px = x - az * side + ax * along, pz = z + ax * side + az * along;
                double py = CombatGeometry.groundY(owner.worldObj, px, y + 2, pz);
                warn(
                    windup(id) + i * (id == 7 ? 20 : 15),
                    new CombatGeometry(CombatGeometry.POINT, px, py, pz, 0, 0, id == 7 ? 6 : 8, 2));
            }
            sound(id == 8 ? "tide" : "hatch");
        } else if (id == 9) {
            // A three-block safe strip weaves left, right, then rotates a quarter turn before closing.
            corridor(30, ax, az, 2, 1.5);
            corridor(46, ax, az, -2, 1.5);
            corridor(62, -az, ax, 2, 1.5);
            corridor(78, -az, ax, -2, 1.5);
            warn(94, point(5));
            sound("snare");
        } else {
            // Each living singer anchors one crossing ray. Removing it silences only its own beat.
            singers = liveBrood();
            warn(36, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 34, 6));
            for (int i = 0; i < Math.min(5, singers.size()); i++) {
                EntityOldEcho singer = singers.get(i);
                warn(48 + i * 12, MimeticCombat.axis(x, y, z, x - singer.posX, z - singer.posZ, 3));
            }
            warn(108, point(8));
            sound("chorus");
        }
    }

    private void wave(CombatGeometry pod, int size) {
        nest = pod;
        broodIndex = 0;
        wave++;
        int cap = 8 + owner.getCombatPhase() * 6;
        broodCount = Math.max(0, Math.min(size, cap - liveBrood().size()));
    }

    private void hatch(CombatGeometry pod) {
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            double dx = p.posX - pod.x, dz = p.posZ - pod.z;
            if (valid(p) && Math.abs(p.posY - pod.y) <= 2
                && dx * dx + dz * dz < pod.inner * pod.inner
                && owner.canEntityBeSeen(p)) {
                sealedEggs++;
                return;
            }
        }
        wave(pod, owner.getSkillId() == 7 ? 3 : 2 + owner.getCombatPhase());
    }

    // A short tangent step keeps the joints cycling between attacks. Full-size body checks bound the arena.
    private void approach(EntityPlayer target) {
        if (exposed > 0 || !owner.canEntityBeSeen(target)) return;
        double dx = target.posX - owner.posX, dz = target.posZ - owner.posZ;
        double length = Math.max(.1, Math.sqrt(dx * dx + dz * dz));
        double reach = hive() ? 13 : 7;
        double advance = Math.max(-.6, Math.min(1, (length - reach) * .35));
        double side = (serial % 2 == 0 ? -1 : 1) * (1 - Math.abs(advance) * .85);
        double speed = (hive() ? .18 : .26) + .035 * owner.getCombatPhase();
        if (!owner.arenaStep(
            (dx * advance - dz * side) * speed / length,
            (dz * advance + dx * side) * speed / length,
            hive() ? 12 : 22)) owner.towardsCenter(speed);
    }

    private void charge(int elapsed) {
        double dx = (x - ox) / 24, dz = (z - oz) / 24;
        double beforeX = owner.posX, beforeZ = owner.posZ;
        owner.arenaStep(dx, dz, 23);
        double moved = (owner.posX - beforeX) * dx + (owner.posZ - beforeZ) * dz;
        if (moved > .02) {
            // Constrain even a sliding collision to the telegraphed corridor.
            double front = Math.min(21.1, 5.5 + ((owner.posX - ox) * dx + (owner.posZ - oz) * dz) / .65);
            double back = Math.max(0, front - 6.15);
            chargeMissed &= !hit(
                new CombatGeometry(
                    CombatGeometry.LINE,
                    ox + back * dx / .65,
                    warnings[0].y,
                    oz + back * dz / .65,
                    ox + front * dx / .65,
                    oz + front * dz / .65,
                    5.5,
                    0),
                damage(2),
                1.1);
        }
        if (owner.getSkillId() != 2 || !owner.isEntityAlive()) return;
        if (elapsed == 23 || moved <= .02) {
            if (elapsed < 23) signal(0, 2, 0);
            if (chargeMissed) openCore();
            owner.skill(2, windup(2) + 24);
        }
    }

    private int damage(int id) {
        return (hive() ? HIVE_DAMAGE : FOUNDRY_DAMAGE)[id] + 2 * (owner.getCombatPhase() - 1);
    }

    private boolean muted(int index) {
        if (singers == null || index == 0 || index == warningCount - 1) return false;
        EntityOldEcho singer = singers.get(index - 1);
        return !singer.isEntityAlive() || owner.worldObj.getEntityByID(singer.getEntityId()) != singer;
    }

    private void impact(int id, int index) {
        if (muted(index)) {
            signal(index, 2, 0);
            return;
        }
        CombatGeometry zone = warnings[index];
        boolean charge = !hive() && id == 2;
        signal(index, 1, charge ? 24 : 10);
        if (charge) return;
        if (hive()) {
            if (id == 1) wave(null, 3 + owner.getCombatPhase());
            if (index == 0 && id == 5) command();
            if (id == 7 || id == 8) hatch(zone);
        }
        double knock = hive() ? (id == 6 ? .9 : .55) : (id == 4 ? 1.3 : .6);
        boolean landed = hit(zone, damage(id), knock);
        if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        untouched &= !landed;
        boolean avoided = untouched && (hive() ? id == 6 || id >= 9 : id >= 3);
        if (index + 1 == warningCount && (avoided || sealedEggs >= 2)) openCore();
        if (index == 0 || strikes[index - 1] != strikes[index]) sound(hive() ? "impact" : id == 3 ? "stomp" : "slam");
    }

    void tick(EntityPlayer target) {
        int id = owner.getSkillId();
        if (id == 0) {
            if (cooldown > 0 || !owner.canEntityBeSeen(target)) {
                approach(target);
                return;
            }
            int next = choose(target);
            if (next != 0) prepare(next, target);
            else cooldown = 10;
            return;
        }
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(id, ticks);
        for (int i = 0; i < warningCount; i++) {
            if (strikes[i] > windup(id) && ticks == strikes[i] - FOLLOW_WARNING && !muted(i))
                signal(i, 0, FOLLOW_WARNING);
            if (ticks != strikes[i]) continue;
            impact(id, i);
            if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        }
        int elapsed = ticks - windup(id);
        if (elapsed < 0) return;
        if (!hive() && id == 2 && elapsed < 24) charge(elapsed);
        // Mobile casts keep their original ground marks even while the boss circles or closes distance.
        if (id >= 8 && elapsed < 48 && owner.getSkillId() == id) approach(target);
        if (hive()) {
            if (broodIndex < broodCount && elapsed % 2 == 0) summonNext(nest);
            if (id >= 2 && id <= 4 && elapsed % 12 == 0 && owner.canEntityBeSeen(target)) {
                int step = elapsed / 12;
                if (id == 2 && step < (owner.getCombatPhase() >= 3 ? 3 : 2)) square();
                if (id == 3 && step < 3) ring(step);
                if (id == 4 && step < 4) mortar(step);
            }
        }
        if (ticks >= endTick(id)) finishCast();
    }

    private void push(EntityPlayer p, double knock, double up) {
        double dx = p.posX - owner.posX, dz = p.posZ - owner.posZ, len = Math.max(.1, Math.sqrt(dx * dx + dz * dz));
        p.addVelocity(dx / len * knock, up, dz / len * knock);
        p.velocityChanged = true;
    }

    private boolean hit(CombatGeometry geometry, float damage, double knock) {
        boolean landed = false;
        for (Object object : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!valid(p) || !geometry.contains(p.posX, p.posY, p.posZ) || !owner.canEntityBeSeen(p)) continue;
            boolean accepted = BossCombatEffects.hit(owner, p, DamageSource.causeMobDamage(owner), damage);
            if (owner.getSkillId() == 0 || !owner.isEntityAlive()) return accepted || landed;
            if (accepted) {
                if (hive() && owner.getSkillId() == 9)
                    p.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 20, 0));
                push(p, knock, .25);
                landed = true;
            }
        }
        return landed;
    }

    private boolean loaded(double px, double pz) {
        return owner.worldObj.getChunkProvider()
            .chunkExists(((int) Math.floor(px)) >> 4, ((int) Math.floor(pz)) >> 4);
    }

    private void spore(double px, double py, double pz) {
        if (!loaded(px, pz)) return;
        // These are physical, interceptable bolts. Their impact time and position depend on the swept flight.
        EchoCombatProjectile.fire(
            owner,
            owner.posX,
            owner.posY + Math.min(5, owner.height * .4),
            owner.posZ,
            px,
            py + .2,
            pz,
            1.05,
            8 + owner.getCombatPhase(),
            2,
            0,
            3);
    }

    private void square() {
        for (int corner = 0; corner < 4; corner++)
            spore(x + (corner % 2 == 0 ? -1.5 : 1.5), y, z + (corner < 2 ? -1.5 : 1.5));
        sound("launch");
    }

    private void ring(int step) {
        int count = 6 + step * 2;
        double radius = 4 + step * 4;
        for (int i = 0; i < count; i++) {
            double a = (i + .5 * step) * Math.PI * 2 / count;
            spore(owner.posX + Math.cos(a) * radius, owner.posY, owner.posZ + Math.sin(a) * radius);
        }
        sound("launch");
    }

    private void mortar(int step) {
        // Four segments across four longitudinal axes; alternating offset covers the returning sweep.
        for (int side = 0; side < 4; side++) {
            double a = Math.atan2(z - oz, x - ox) + side * Math.PI / 2;
            double r = 5 + step * 5, offset = (step % 2 == 0 ? -1.5 : 1.5);
            spore(
                owner.posX + Math.cos(a) * r - Math.sin(a) * offset,
                owner.posY,
                owner.posZ + Math.sin(a) * r + Math.cos(a) * offset);
        }
        sound("launch");
    }

    private void summonNext(CombatGeometry egg) {
        int index = broodIndex++;
        for (int attempt = 0; attempt < 8; attempt++) {
            double a = 2 * Math.PI * index / broodCount + attempt * .38 + wave * .87;
            double radius = egg == null ? 7 + wave * 2 + attempt : 2.5 + attempt;
            double sx = (egg == null ? owner.posX : egg.x) + Math.cos(a) * radius;
            double sz = (egg == null ? owner.posZ : egg.z) + Math.sin(a) * radius;
            if (!owner.withinArena(sx, sz, 42) || !loaded(sx, sz)) continue;
            double sy = CombatGeometry.groundY(owner.worldObj, sx, (egg == null ? owner.posY : egg.y) + 3, sz);
            int bx = (int) Math.floor(sx), by = (int) Math.floor(sy - .01), bz = (int) Math.floor(sz);
            if (by < 0 || by > 254
                || owner.worldObj.getBlock(bx, by, bz)
                    .getCollisionBoundingBoxFromPool(owner.worldObj, bx, by, bz) == null)
                continue;
            if (!loaded(sx - 2, sz - 2) || !loaded(sx + 2, sz + 2)
                || !loaded(sx - 2, sz + 2)
                || !loaded(sx + 2, sz - 2)) continue;
            EntityOldEcho child = new EntityOldEcho(owner.worldObj);
            EchoKind kind = owner.getCombatPhase() >= 3 && index == 0 && wave % 2 == 1 ? EchoKind.DR11
                : index % 4 == 0 ? EchoKind.DR09
                    : index % 4 == 1 ? EchoKind.DR14 : index % 4 == 2 ? EchoKind.DR18 : EchoKind.DR04;
            child.initializeEcho(kind, "", sx, sy, sz, false);
            child.markSummoned(owner, 1200);
            child.setAttackTarget(owner.getAttackTarget());
            if (owner.getCombatPhase() == 4) child.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 200, 0));
            if (!owner.worldObj.getCollidingBoundingBoxes(child, child.boundingBox)
                .isEmpty() || !owner.worldObj.checkNoEntityCollision(child.boundingBox)
                || owner.worldObj.isAnyLiquid(child.boundingBox)) continue;
            if (owner.worldObj.spawnEntityInWorld(child)) {
                if (index == 0) sound("summon");
                return;
            }
        }
    }

    void write(NBTTagCompound n) {
        if (!owner.getKind()
            .isHeavy()) return;
        n.setInteger("industrialCombatCooldown", cooldown);
        n.setInteger("industrialLastSkill", lastSkill);
        n.setInteger("industrialCombatSerial", serial);
        for (int i = 1; i < skillCooldown.length; i++) n.setInteger("industrialSkillCooldown" + i, skillCooldown[i]);
        n.setInteger("industrialBonesCooldown", bonesCooldown);
        n.setInteger("industrialBonesTicks", bonesTicks);
    }

    void read(NBTTagCompound n) {
        cooldown = Math.max(35, Math.min(180, n.getInteger("industrialCombatCooldown")));
        lastSkill = Math.max(0, Math.min(skillCooldown.length - 1, n.getInteger("industrialLastSkill")));
        serial = Math.max(0, Math.min(999999, n.getInteger("industrialCombatSerial")));
        for (int i = 1; i < skillCooldown.length; i++)
            skillCooldown[i] = Math.max(0, Math.min(640, n.getInteger("industrialSkillCooldown" + i)));
        bonesCooldown = Math.max(0, Math.min(600, n.getInteger("industrialBonesCooldown")));
        bonesTicks = Math.max(0, Math.min(160, n.getInteger("industrialBonesTicks")));
        exposed = 0;
        owner.getDataWatcher()
            .updateObject(16, bonesTicks);
        finishCast();
    }
}
