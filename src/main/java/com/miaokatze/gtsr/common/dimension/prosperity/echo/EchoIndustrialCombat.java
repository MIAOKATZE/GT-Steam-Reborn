// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;

/** Server-owned industrial skill timelines; cooldowns persist independently of canceled casts. */
final class EchoIndustrialCombat {

    private final EntityOldEcho owner;
    private int cooldown = 80, serial, lastSkill;
    private int exposed, interruptions, warningCount;
    private boolean chargeMissed, untouched;
    private int seenSkills, sealedEggs;
    private final CombatGeometry[] warnings = new CombatGeometry[6];
    private final int[] strikes = new int[6];
    private final int[] skillCooldown = new int[8];
    private int bonesCooldown, bonesTicks;
    private static final int[] FOUNDRY_DELAY = { 0, 96, 164, 224, 270, 375, 260, 300 };
    private double x, y, z, ox, oz;
    private int broodCount, broodIndex;

    EchoIndustrialCombat(EntityOldEcho owner) {
        this.owner = owner;
    }

    private boolean hive() {
        return owner.getKind() == EchoKind.DC08;
    }

    private int palette() {
        return hive() ? 3 : 0;
    }

    private void sound(String event) {
        owner.worldObj.playSoundEffect(
            owner.posX,
            owner.posY,
            owner.posZ,
            "gtsr:" + (hive() ? "hive." : "colossus.") + event,
            1,
            .85F);
    }

    boolean rangedImmune() {
        return !hive() && bonesTicks > 0;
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
        return (id == 1 || id == 5) && owner.getSkillTicks() < windup(id);
    }

    void damaged(DamageSource source, boolean ranged) {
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
                cancel();
                openCore();
            }
        } else if (ranged && bonesCooldown == 0) {
            bonesTicks = 160;
            bonesCooldown = 600;
            owner.getDataWatcher()
                .updateObject(16, bonesTicks);
            owner.announceSkill(8);
        }
    }

    void enteredPhase() {
        lastSkill = 0;
        cooldown = 60;
        java.util.Arrays.fill(skillCooldown, 0);
        seenSkills = bonesTicks = 0;
        owner.getDataWatcher()
            .updateObject(16, 0);
    }

    void cancel() {
        boolean charging = !hive() && owner.getSkillId() == 2 && owner.getSkillTicks() < windup(2) + 24;
        for (int i = 0; i < warningCount; i++) if (charging || strikes[i] > owner.getSkillTicks())
            CombatEffects.send(owner, serial * 32 + i, 2, 0, palette(), warnings[i]);
        if (exposed > 0) owner.getDataWatcher()
            .updateObject(16, 0);
        exposed = warningCount = interruptions = 0;
        owner.skill(0, 0);
        broodCount = broodIndex = 0;
    }

    static boolean unlocked(boolean hive, int phase, int skill) {
        if (skill < 1 || skill > 7 || phase < 1 || phase > 4) return false;
        if (skill > 5) return phase >= skill - 4;
        return skill <= phase + 1 || hive && skill == 5 && phase >= 2;
    }

    private int skillDelay(int id) {
        if (!hive()) return FOUNDRY_DELAY[id];
        return id == 1 ? 490 - 60 * owner.getCombatPhase() : id == 2 ? 100 : id == 5 ? 320 : id >= 6 ? 260 : 205;
    }

    private int liveBrood(boolean bless) {
        int count = 0;
        for (Object raw : owner.worldObj
            .getEntitiesWithinAABB(EntityOldEcho.class, owner.boundingBox.expand(40, 24, 40))) {
            EntityOldEcho child = (EntityOldEcho) raw;
            if (!child.isEntityAlive() || !child.isSummonedBy(owner)) continue;
            count++;
            if (bless) {
                child.addPotionEffect(new PotionEffect(Potion.resistance.id, 160, 1));
                child.addPotionEffect(new PotionEffect(Potion.regeneration.id, 160, 1));
                child.addPotionEffect(new PotionEffect(Potion.damageBoost.id, 160, 0));
            }
        }
        return count;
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
        if (hive() || id == 1 || id == 7) return true;
        if (Math.abs(target.posY - owner.posY) > 5) return false;
        if (id == 2) return canCharge(target, distance);
        return distance <= (id == 6 ? 25 : id == 5 ? 20 : id == 4 ? 17 : 16);
    }

    private int choose(EntityPlayer target) {
        int phase = owner.getCombatPhase();
        // Teach each new pattern once. Later casts avoid immediate repeats when possible.
        int opener = phase == 2 ? 6 : phase == 3 ? 7 : phase == 4 && !hive() ? 5 : 1;
        double distance = Math.hypot(target.posX - owner.posX, target.posZ - owner.posZ);
        boolean charge = !hive() && skillCooldown[2] == 0 && reaches(2, target, distance);
        if (lastSkill == 0 && phase == 1 && distance > 10 && charge) return 2;
        if (lastSkill == 0 && skillCooldown[opener] == 0 && reaches(opener, target, distance)) return opener;
        int available = 0, choice = 0, repeat = 0, newCount = 0, fresh = 0;
        for (int id = 1; id < skillCooldown.length; id++) {
            if (skillCooldown[id] > 0 || !unlocked(hive(), phase, id) || !reaches(id, target, distance)) continue;
            if (hive() && id == 5 && liveBrood(false) == 0) continue;
            if (id == lastSkill) {
                repeat = id;
                continue;
            }
            if ((seenSkills & 1 << id) == 0 && owner.getRNG()
                .nextInt(++newCount) == 0) fresh = id;
            if (owner.getRNG()
                .nextInt(++available) == 0) choice = id;
        }
        if (fresh != 0) return fresh;
        if (charge && lastSkill != 2 && distance > 12) return 2;
        return choice == 0 ? repeat : choice;
    }

    private void warn(int at, CombatGeometry geometry) {
        strikes[warningCount] = at;
        warnings[warningCount] = geometry;
        CombatEffects.send(owner, serial * 32 + warningCount, 0, at, palette(), geometry, owner.getSkillId(), 0);
        warningCount++;
    }

    private boolean valid(EntityPlayer player) {
        return player.worldObj == owner.worldObj && player.isEntityAlive()
            && !player.capabilities.isCreativeMode
            && !player.capabilities.disableDamage;
    }

    private int windup(int id) {
        return id == 6 ? 36 : id == 7 ? 50 : !hive() && id == 2 ? 30 : 40;
    }

    private CombatGeometry radial(double inner, double outer) {
        return new CombatGeometry(
            inner == 0 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
            ox,
            owner.posY,
            oz,
            0,
            0,
            outer,
            inner);
    }

    private void prepare(int id, EntityPlayer target) {
        int phase = owner.getCombatPhase();
        lastSkill = id;
        seenSkills |= 1 << id;
        interruptions = warningCount = sealedEggs = 0;
        untouched = true;
        cooldown = Math.max(endTick(id) + 10, (hive() ? 146 : 136) - phase * 12);
        skillCooldown[id] = skillDelay(id);
        owner.skill(id, 0);
        owner.announceSkill(id);
        serial = (serial + 1) % 1000000;
        x = target.posX;
        z = target.posZ;
        y = CombatGeometry.groundY(owner.worldObj, x, target.posY, z);
        if (!hive() && Math.abs(target.posY - y) > 5) y = target.posY;
        ox = owner.posX;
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
        if (id == 6 || id == 7) {
            if (hive()) broodPattern(id, ax, az);
            else forgePattern(id, ax, az);
            return;
        }
        if (hive()) {
            if (id == 2) warn(delay, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 4, 0));
            else if (id == 3) warn(delay, radial(7, 15));
            else if (id == 4) warn(
                delay,
                new CombatGeometry(CombatGeometry.LINE, ox, owner.posY, oz, ox + ax * 22, oz + az * 22, 3, 0));
            else warn(delay, radial(0, 6));
            if (phase == 4 && id != 2) warn(delay + 26, new CombatGeometry(CombatGeometry.POINT, x, y, z, 0, 0, 4, 0));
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
                warn(delay + 32, radial(12, 16));
                break;
            case 4:
                warn(delay, new CombatGeometry(CombatGeometry.CONE, ox, owner.posY, oz, ox + ax, oz + az, 17, 0));
                warn(delay + 24, new CombatGeometry(CombatGeometry.CONE, ox, owner.posY, oz, ox - ax, oz - az, 17, 0));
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
        return id == 6 ? 96 : id == 7 ? 112 : windup(id) + 44;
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
            sound("vice");
        } else {
            // The cross at the old target stays fixed while the third pulse travels back to the furnace.
            warn(50, new CombatGeometry(CombatGeometry.LINE, ox, owner.posY, oz, ox + ax * 42, oz + az * 42, 3.4, 0));
            warn(
                70,
                new CombatGeometry(CombatGeometry.LINE, x - az * 19, y, z + ax * 19, x + az * 19, z - ax * 19, 3, 0));
            warn(90, new CombatGeometry(CombatGeometry.LINE, ox + ax * 42, owner.posY, oz + az * 42, ox, oz, 5, 0));
            sound("overload");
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
            sound("wings");
        } else {
            // Holding the unshaded heart of a pod at rupture stops that egg from hatching.
            for (int i = 0; i < 3; i++) {
                double side = i == 1 ? 5 : i == 2 ? -5 : 0;
                double px = x - az * side, pz = z + ax * side;
                warn(
                    50 + i * 20,
                    new CombatGeometry(
                        CombatGeometry.POINT,
                        px,
                        CombatGeometry.groundY(owner.worldObj, px, y + 2, pz),
                        pz,
                        0,
                        0,
                        5.25,
                        2));
            }
            sound("hatch");
        }
    }

    private void hatch(CombatGeometry pod) {
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            double dx = p.posX - pod.x, dz = p.posZ - pod.z;
            if (valid(p) && Math.abs(p.posY - pod.y) <= 2
                && dx * dx + dz * dz < pod.inner * pod.inner
                && owner.canEntityBeSeen(p)) {
                if (++sealedEggs == 2) openCore();
                return;
            }
        }
        if (liveBrood(false) < 12) {
            broodCount = 1;
            broodIndex = 0;
            summonNext(pod);
        }
    }

    // A short tangent step keeps the joints cycling between attacks. Full-size body checks bound the arena.
    private void approach(EntityPlayer target) {
        if (exposed > 0 || !owner.canEntityBeSeen(target)) return;
        double dx = target.posX - owner.posX, dz = target.posZ - owner.posZ;
        double length = Math.max(.1, Math.sqrt(dx * dx + dz * dz));
        double reach = hive() ? 13 : 7;
        double advance = Math.max(-.6, Math.min(1, (length - reach) * .35));
        double side = (serial % 2 == 0 ? -1 : 1) * (1 - Math.abs(advance) * .85);
        double speed = (hive() ? .115 : .19) + .024 * owner.getCombatPhase();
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
                10,
                1.1);
        }
        if (owner.getSkillId() != 2 || !owner.isEntityAlive()) return;
        if (elapsed == 23 || moved <= .02) {
            if (elapsed < 23) CombatEffects.send(owner, serial * 32, 2, 0, palette(), warnings[0], 2, 0);
            if (chargeMissed) openCore();
            owner.skill(2, windup(2) + 24);
        }
    }

    private void impact(int id, int index) {
        CombatGeometry zone = warnings[index];
        CombatEffects.send(owner, serial * 32 + index, 1, !hive() && id == 2 ? 24 : 12, palette(), zone, id, 0);
        if (hive()) {
            if (index == 0 && id == 1)
                broodCount = Math.min(4 + owner.getCombatPhase(), Math.max(0, 12 - liveBrood(false)));
            if (index == 0 && id == 5) liveBrood(true);
            if (id == 7) hatch(zone);
            untouched &= !hit(zone, id == 1 || id == 5 ? 6 : id >= 6 ? 10 : 8, id == 6 ? .9 : .55);
            if (id == 6 && index + 1 == warningCount && untouched) openCore();
            sound("impact");
        } else if (id != 2) {
            untouched &= !hit(zone, id == 5 ? 16 : id == 7 ? 15 : id >= 4 ? 13 : 11, id == 4 ? 1.3 : .6);
            if (index + 1 == warningCount && untouched && id >= 3) openCore();
            sound(id == 3 ? "stomp" : "slam");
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
        int ticks = owner.getSkillTicks() + 1;
        owner.skill(id, ticks);
        for (int i = 0; i < warningCount; i++) if (ticks == strikes[i]) impact(id, i);
        if (id != owner.getSkillId() || !owner.isEntityAlive()) return;
        int elapsed = ticks - windup(id);
        if (elapsed < 0) return;
        if (!hive() && id == 2 && elapsed < 24) charge(elapsed);
        if (hive()) {
            if (id == 1 && elapsed % 3 == 0 && broodIndex < broodCount) summonNext(null);
            if (elapsed % 12 == 0 && owner.canEntityBeSeen(target)) {
                int step = elapsed / 12;
                if (id == 2 && step < (owner.getCombatPhase() >= 3 ? 3 : 2)) square(step);
                if (id == 3 && step < 3) ring(step);
                if (id == 4 && step < 4) mortar(step);
            }
        }
        if (ticks >= endTick(id)) {
            owner.skill(0, 0);
            warningCount = broodCount = broodIndex = 0;
        }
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

    private void spore(double px, double py, double pz, int key) {
        if (!loaded(px, pz)) return;
        CombatEffects.send(
            owner,
            serial * 32 + 4 + key,
            0,
            12,
            3,
            new CombatGeometry(CombatGeometry.CIRCLE, px, py, pz, 0, 0, 2, 0),
            owner.getSkillId(),
            0);
        EchoCombatProjectile.fire(
            owner,
            owner.posX,
            owner.posY + Math.min(5, owner.height * .4),
            owner.posZ,
            px,
            py + .2,
            pz,
            .8,
            7,
            2,
            0,
            3);
    }

    private void square(int step) {
        for (int corner = 0; corner < 4; corner++)
            spore(x + (corner % 2 == 0 ? -1.5 : 1.5), y, z + (corner < 2 ? -1.5 : 1.5), step * 4 + corner);
        sound("launch");
    }

    private void ring(int step) {
        int count = 6 + step * 2;
        double radius = 4 + step * 4;
        for (int i = 0; i < count; i++) {
            double a = (i + .5 * step) * Math.PI * 2 / count;
            spore(
                owner.posX + Math.cos(a) * radius,
                owner.posY,
                owner.posZ + Math.sin(a) * radius,
                step * (5 + step) + i);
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
                owner.posZ + Math.sin(a) * r + Math.cos(a) * offset,
                step * 4 + side);
        }
        sound("launch");
    }

    private void summonNext(CombatGeometry egg) {
        int index = broodIndex++;
        for (int attempt = 0; attempt < 8; attempt++) {
            double a = 2 * Math.PI * index / broodCount + attempt * .21;
            double radius = egg == null ? 8 + attempt : attempt * .5;
            double sx = (egg == null ? owner.posX : egg.x) + Math.cos(a) * radius;
            double sz = (egg == null ? owner.posZ : egg.z) + Math.sin(a) * radius;
            if (!owner.worldObj.getChunkProvider()
                .chunkExists(((int) Math.floor(sx)) >> 4, ((int) Math.floor(sz)) >> 4)) continue;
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
            EchoKind kind = owner.getCombatPhase() >= 3 && index == 0 ? EchoKind.DR11
                : index % 3 == 0 ? EchoKind.DR18 : index % 3 == 1 ? EchoKind.DR14 : EchoKind.DR04;
            child.initializeEcho(kind, "", sx, sy, sz, false);
            child.markSummoned(owner, 1200);
            if (owner.getCombatPhase() == 4) child.addPotionEffect(new PotionEffect(Potion.moveSpeed.id, 200, 0));
            if (!owner.worldObj.getCollidingBoundingBoxes(child, child.boundingBox)
                .isEmpty() || !owner.worldObj.checkNoEntityCollision(child.boundingBox)
                || owner.worldObj.isAnyLiquid(child.boundingBox)) continue;
            if (owner.worldObj.spawnEntityInWorld(child)) {
                CombatEffects.send(
                    owner,
                    serial * 32 + 8 + index,
                    1,
                    16,
                    palette(),
                    new CombatGeometry(CombatGeometry.CIRCLE, sx, sy, sz, 0, 0, 1.5, 0),
                    owner.getSkillId(),
                    0);
                sound("summon");
                return;
            }
        }
    }

    void write(NBTTagCompound n) {
        n.setInteger("industrialCombatCooldown", cooldown);
        n.setInteger("industrialLastSkill", lastSkill);
        n.setInteger("industrialSeen", seenSkills);
        n.setInteger("industrialCombatSerial", serial);
        for (int i = 1; i < skillCooldown.length; i++) n.setInteger("industrialSkillCooldown" + i, skillCooldown[i]);
        n.setInteger("industrialBonesCooldown", bonesCooldown);
        n.setInteger("industrialBonesTicks", bonesTicks);
    }

    void read(NBTTagCompound n) {
        cooldown = Math.max(35, Math.min(180, n.getInteger("industrialCombatCooldown")));
        seenSkills = n.getInteger("industrialSeen") & 254;
        lastSkill = Math.max(0, Math.min(7, n.getInteger("industrialLastSkill")));
        serial = Math.max(0, Math.min(999999, n.getInteger("industrialCombatSerial")));
        for (int i = 1; i < skillCooldown.length; i++)
            skillCooldown[i] = Math.max(0, Math.min(640, n.getInteger("industrialSkillCooldown" + i)));
        bonesCooldown = Math.max(0, Math.min(600, n.getInteger("industrialBonesCooldown")));
        bonesTicks = Math.max(0, Math.min(160, n.getInteger("industrialBonesTicks")));
        exposed = warningCount = interruptions = 0;
        owner.getDataWatcher()
            .updateObject(16, bonesTicks);
        owner.skill(0, 0);
        broodCount = broodIndex = 0;
    }
}
