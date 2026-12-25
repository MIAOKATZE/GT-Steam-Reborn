// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;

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
    private boolean untouched;
    private Set<UUID> chargeContacts;
    private double forwardX, forwardZ;
    private float bearing;
    private final CombatGeometry[] warnings = new CombatGeometry[10];
    private final int[] strikes = new int[warnings.length];
    private final int[] beats = new int[warnings.length];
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

    private void foundrySound(String event, double sx, double sy, double sz, float pitch) {
        owner.worldObj.playSoundEffect(sx, sy, sz, "gtsr:colossus." + event, 3F, pitch);
    }

    private void foundryContact(CombatGeometry zone, int id, int beat) {
        // Paired jaws and rails make one mechanical stroke. Centre its sound between the two dies.
        boolean line = zone.shape == CombatGeometry.LINE;
        double sx = line ? (zone.x + zone.tx) * .5 : zone.x;
        double sz = line ? (zone.z + zone.tz) * .5 : zone.z;
        if (id == 6 && beat < 2) {
            sx = ox + forwardX * 10;
            sz = oz + forwardZ * 10;
        } else if (id == 8 && (beat == 0 || beat == 2)) {
            sx = x;
            sz = z;
        } else if (zone.shape == CombatGeometry.CONE) {
            sx += (zone.tx - zone.x) * 6;
            sz += (zone.tz - zone.z) * 6;
        }
        String event = switch (id) {
            case 1 -> beat == 0 ? "slam" : beat == 2 ? "stomp" : "strike";
            case 3 -> "stomp";
            case 4 -> beat == 2 ? "shear" : "press";
            case 5 -> line ? "shear" : beat == 0 ? "jet" : "slam";
            case 6 -> beat < 2 ? "press" : beat == 2 ? "strike" : "shear";
            case 7 -> beat == 3 ? "slam" : beat == 1 ? "shear" : "jet";
            case 8 -> beat == 4 ? "slam" : (beat & 1) == 0 ? "shear" : "strike";
            case 9 -> beat == 3 ? "slam" : beat == 2 ? "press" : "jet";
            default -> switch (beat) {
                    case 0, 4 -> "shear";
                    case 1 -> "press";
                    case 2 -> "jet";
                    default -> "slam";
                };
        };
        float pitch = switch (beat) {
            case 0 -> 1.04F;
            case 1 -> .96F;
            case 2 -> 1F;
            case 3 -> id == 3 ? .96F : .91F;
            default -> beat == 4 ? 1.09F : .89F;
        };
        foundrySound(event, sx, zone.y + .55, sz, pitch);
    }

    private void sound(String event) {
        if (!hive()) {
            foundrySound(event, owner.posX, owner.posY + owner.height * .31, owner.posZ, 1F);
            return;
        }
        // A sweep can touch several zones a few ticks apart. The first contact carries the full rubble tail.
        int now = owner.ticksExisted;
        boolean contact = "slam".equals(event) || "stomp".equals(event) || "impact".equals(event);
        boolean rapid = contact && now - lastImpact < 9;
        if (rapid && now - lastImpact < 5) return;
        if (contact) lastImpact = now;
        if ("summon".equals(event)) {
            if (now - lastSummon < 35) return;
            lastSummon = now;
        }
        owner.worldObj.playSoundEffect(
            owner.posX,
            owner.posY + owner.height * .31,
            owner.posZ,
            "gtsr:hive." + event,
            rapid ? .82F : contact ? 1.68F : 1.86F,
            rapid ? 1.08F : 1F);
    }

    void tickTimers() {
        if (cooldown > 0) cooldown--;
        for (int i = 1; i < skillCooldown.length; i++) if (skillCooldown[i] > 0) skillCooldown[i]--;
        if (bonesCooldown > 0) bonesCooldown--;
        if (bonesTicks > 0 && --bonesTicks == 0) owner.getDataWatcher()
            .updateObject(16, 0);
        if (exposed > 0) {
            exposed--;
            if (exposed == 0 || !hive()) owner.getDataWatcher()
                .updateObject(16, -exposed);
        }
    }

    private void openCore() {
        bonesTicks = 0;
        exposed = hive() ? 55 : FoundryClock.EXPOSED;
        cooldown = Math.max(cooldown, exposed);
        owner.getDataWatcher()
            .updateObject(16, hive() ? -1 : -exposed);
        if (hive()) sound("impact");
        else foundrySound("vent", owner.posX, owner.posY + owner.height * .48, owner.posZ, 1F);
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
        chargeContacts = null;
    }

    private void cancelCast() {
        int age = owner.getSkillTicks();
        int tail = hive() ? 0 : owner.getSkillId() == 2 ? FoundryClock.CHARGE_STEPS : 10;
        for (int i = 0; i < warningCount; i++) {
            if (strikes[i] + tail > age) signal(i, 2, 0);
        }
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
        double step = FoundryClock.CHARGE_STEP;
        if (distance > FoundryClock.SHOULDER + FoundryClock.CHARGE_STEPS * step || distance < .01) return false;
        double steps = Math.max(1, Math.ceil((distance - FoundryClock.SHOULDER) / step));
        double ratio = Math.min(steps, FoundryClock.CHARGE_STEPS) * step / distance;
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

    private void forge(int beat, CombatGeometry geometry) {
        beats[warningCount] = beat;
        warn(FoundryClock.contact(owner.getSkillId(), beat), geometry);
    }

    private void signal(int index, int stage, int duration) {
        CombatEffects.send(
            owner,
            serial * 32 + index,
            stage,
            duration,
            palette(),
            warnings[index],
            owner.getSkillId(),
            hive() ? 0 : beats[index]);
    }

    private boolean valid(EntityPlayer player) {
        return player.worldObj == owner.worldObj && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage
            && owner.withinArena(player.posX, player.posZ, 48);
    }

    private int windup(int id) {
        if (!hive()) return FoundryClock.contact(id, 0);
        if (id == 6 || id == 10) return 36;
        if (id == 7) return 50;
        return id >= 8 ? 30 : 40;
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
        if (!hive()) {
            forwardX = ax;
            forwardZ = az;
            bearing = (float) Math.toDegrees(Math.atan2(-ax, az));
        }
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
                forge(0, radial(0, 10));
                if (length > (phase >= 2 ? 16 : 10) || Math.abs(target.posY - owner.posY) > 5) {
                    owner.markFoundryAftershock();
                    forge(1, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 5, 0));
                }
                if (phase >= 2) forge(2, radial(10, 16));
                if (phase >= 3) forge(3, point(4.5));
                break;
            case 2:
                chargeContacts = new HashSet<>();
                // Lock both the destination and the width. Damage only sweeps through ground actually traversed.
                forge(0, sweep(0, FoundryClock.CHARGE_STEPS * FoundryClock.CHARGE_STEP + FoundryClock.SHOULDER));
                break;
            case 3:
                forge(0, radial(0, 8));
                forge(1, radial(8, 12));
                forge(2, radial(12, 19));
                if (phase >= 3) forge(3, radial(0, 9));
                break;
            case 4:
                forge(0, new CombatGeometry(CombatGeometry.CONE, ox, owner.posY, oz, ox + ax, oz + az, 17, 0));
                forge(1, new CombatGeometry(CombatGeometry.CONE, ox, oy, oz, ox - ax, oz - az, 20, 0));
                forge(2, MimeticCombat.axis(ox, oy, oz, -az, ax, 4));
                break;
            default:
                forge(0, radial(9, 20));
                forge(1, radial(0, 9));
                forge(
                    2,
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
        sound(id == 2 ? "charge" : "attack");
    }

    private int endTick(int id) {
        if (!hive()) return FoundryClock.end(id);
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
            for (int side : new int[] { -1, 1 }) forge(0, press(ax, az, side * 10));
            for (int side : new int[] { -1, 1 }) forge(1, press(ax, az, side * 5));
            forge(2, press(ax, az, 0));
            if (owner.getCombatPhase() >= 3) forge(3, MimeticCombat.axis(x, y, z, -az, ax, 3.5));
            sound("vice");
        } else if (id == 7) {
            // The cross at the old target stays fixed while the third pulse travels back to the furnace.
            forge(0, new CombatGeometry(CombatGeometry.LINE, ox, owner.posY, oz, ox + ax * 42, oz + az * 42, 3.4, 0));
            forge(
                1,
                new CombatGeometry(CombatGeometry.LINE, x - az * 19, y, z + ax * 19, x + az * 19, z - ax * 19, 3, 0));
            forge(2, new CombatGeometry(CombatGeometry.LINE, ox + ax * 42, owner.posY, oz + az * 42, ox, oz, 5, 0));
            if (owner.getCombatPhase() == 4) forge(3, point(6));
            sound("overload");
        } else if (id == 8) {
            // The gap between the rails is crushed next. Cross one cooled rail before the transverse cut.
            corridor(0, ax, az, 0, 1.7);
            forge(1, MimeticCombat.axis(x, y, z, ax, az, 3.3));
            corridor(2, -az, ax, 0, 1.7);
            forge(3, MimeticCombat.axis(x, y, z, -az, ax, 3.3));
            if (owner.getCombatPhase() == 4) forge(4, point(5.5));
            sound("rail");
        } else if (id == 9) {
            // Pressure drops towards the captured target. A player near the seam can escape back over it.
            for (int i = 0; i < 3; i++) {
                int inner = 16 - 5 * i;
                forge(i, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, i == 0 ? 40 : inner + 6, inner));
            }
            forge(3, point(7));
            if (owner.getCombatPhase() == 4) forge(4, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 24, 8));
            sound("pressure");
        } else {
            // Two diagonal shears, then a reversing pair of shock fronts. The final cut follows the old axis.
            forge(0, MimeticCombat.axis(x, y, z, ax - az, az + ax, 4.5));
            forge(1, MimeticCombat.axis(x, y, z, ax + az, az - ax, 4.5));
            forge(2, new CombatGeometry(CombatGeometry.RING, x, y, z, 0, 0, 40, 7));
            forge(3, point(8));
            forge(4, MimeticCombat.axis(x, y, z, ax, az, 5));
            forge(5, MimeticCombat.axis(x, y, z, -az, ax, 5));
            sound("upheaval");
        }
    }

    private void corridor(int beatOrTick, double ax, double az, double offset, double halfGap) {
        for (int side = -1; side <= 1; side += 2) {
            double shift = offset + side * (13 + halfGap);
            CombatGeometry zone = MimeticCombat.axis(x - az * shift, y, z + ax * shift, ax, az, 13);
            if (hive()) warn(beatOrTick, zone);
            else forge(beatOrTick, zone);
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

    private CombatGeometry sweep(double back, double front) {
        return new CombatGeometry(
            CombatGeometry.LINE,
            ox + back * forwardX,
            oy,
            oz + back * forwardZ,
            ox + front * forwardX,
            oz + front * forwardZ,
            FoundryClock.SHOULDER,
            0);
    }

    private double travelled() {
        return (owner.posX - ox) * forwardX + (owner.posZ - oz) * forwardZ;
    }

    private void charge(int elapsed) {
        double before = travelled();
        double step = FoundryClock.CHARGE_STEP;
        boolean clear = owner.arenaStep(forwardX * step, forwardZ * step, 23);
        double after = travelled();
        if (after > before + 1E-6) {
            double front = Math.min(after, FoundryClock.CHARGE_STEPS * step) + FoundryClock.SHOULDER;
            hit(sweep(Math.max(0, before), front), damage(2), 0);
        }
        if (owner.getSkillId() != 2 || !owner.isEntityAlive()) return;
        boolean blocked = !clear || after - before < step - 1E-6;
        if (!blocked && elapsed + 1 < FoundryClock.CHARGE_STEPS) return;
        if (blocked) {
            signal(0, 2, 0);
            foundrySound(
                "brake",
                owner.posX + forwardX * FoundryClock.SHOULDER,
                owner.posY + 1,
                owner.posZ + forwardZ * FoundryClock.SHOULDER,
                1F);
        } else if (chargeContacts.isEmpty()) openCore();
        owner.skill(2, windup(2) + FoundryClock.CHARGE_STEPS);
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
        signal(index, 1, charge ? FoundryClock.CHARGE_STEPS : 10);
        if (charge) return;
        if (hive()) {
            if (id == 1) wave(null, 3 + owner.getCombatPhase());
            if (index == 0 && id == 5) command();
            if (id == 7 || id == 8) hatch(zone);
        }
        boolean landed = hit(zone, damage(id), index);
        if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        untouched &= !landed;
        boolean avoided = untouched && (hive() ? id == 6 || id >= 9 : id >= 3);
        if (index + 1 == warningCount && (avoided || sealedEggs >= 2)) openCore();
        if (index == 0 || strikes[index - 1] != strikes[index]) {
            if (hive()) sound("impact");
            else foundryContact(zone, id, beats[index]);
        }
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
        if (!hive()) {
            // Body yaw and head look travel in separate vanilla tracker packets. Both follow the same fixed axis.
            float turn = MathHelper.wrapAngleTo180_float(bearing - owner.rotationYaw);
            owner.rotationYaw += Math.max(-18F, Math.min(18F, turn));
            owner.rotationYawHead = owner.renderYawOffset = owner.rotationYaw;
        }
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(id, ticks);
        if (!hive() && ticks == windup(id) - FoundryClock.LOCK)
            foundrySound("lock", owner.posX, owner.posY + owner.height * .39, owner.posZ, .9F + .053F * (id % 5));
        for (int i = 0; i < warningCount; i++) {
            if (strikes[i] > windup(id) && ticks == strikes[i] - FOLLOW_WARNING && !muted(i))
                signal(i, 0, FOLLOW_WARNING);
            if (ticks != strikes[i]) continue;
            impact(id, i);
            if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        }
        int elapsed = ticks - windup(id);
        if (elapsed < 0) return;
        if (!hive() && id == 2 && elapsed < FoundryClock.CHARGE_STEPS) charge(elapsed);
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

    private boolean hit(CombatGeometry geometry, float damage, int index) {
        int id = owner.getSkillId();
        boolean landed = false;
        for (Object object : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) object;
            if (!valid(p) || !geometry.contains(p.posX, p.posY, p.posZ) || !owner.canEntityBeSeen(p)) continue;
            if (!hive() && id == 2) {
                // One shoulder pass per player, including an absorbed contact. A pillar is never a clean miss.
                if (!chargeContacts.add(p.getUniqueID())) continue;
                if (chargeContacts.size() == 1) foundrySound("strike", p.posX, p.posY + .8, p.posZ, 1F);
            }
            boolean accepted = BossCombatEffects.hit(owner, p, DamageSource.causeMobDamage(owner), damage);
            if (owner.getSkillId() == 0 || !owner.isEntityAlive()) return accepted || landed;
            if (accepted) {
                if (hive()) {
                    if (id == 9) p.addPotionEffect(new PotionEffect(Potion.moveSlowdown.id, 20, 0));
                    push(p, id == 6 ? .9 : .55, .25);
                } else if (p.isEntityAlive() && p.worldObj == owner.worldObj) {
                    // Simultaneous dies are registered in negative then positive offset order.
                    int inward = index > 0 && strikes[index - 1] == strikes[index] ? -1
                        : index + 1 < warningCount && strikes[index + 1] == strikes[index] ? 1 : 0;
                    FoundryImpact.apply(p, geometry, id, beats[index], inward, forwardX, forwardZ);
                }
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
