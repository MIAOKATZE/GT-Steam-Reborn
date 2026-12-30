// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterDamage;

/** DC-02. The trigger locks one bearing. The body, both hands and every live surface use that bearing. */
final class FoundryCombat extends EchoIndustrialCombat {

    private static final int[] DAMAGE = { 0, 39, 48, 0, 46, 46, 0, 20, 54, 38, 64, 82 };
    private static final double HAMMER_REACH = 9 + FoundryClock.HAMMER;
    // Sealing the core disables both pours. Put the channel after the armour-compatible tools so it gets
    // first refusal when the seal expires, even if the wider jet now also reaches the same player.
    private static final int[][] ROUTES = { { 1, 2, 1, 1, 2 }, { 2, 3, 4, 1, 2 }, { 5, 6, 3, 4, 1, 2, 7, 6 },
        { 8, 9, 5, 6, 11, 8, 9, 1, 2, 10, 7, 6 } };
    private static final CombatGeometry[] EMPTY = {};

    private final EntityOldEcho owner;
    int cooldown = 50;
    private int serial, cursor, lastSkill, bonesCooldown, bonesTicks, stopped;
    private int armorTicks, armorCooldown;
    private boolean hot;
    private double forwardX, forwardZ, chargeTravel;
    private float bearing;
    private CombatGeometry mark, wave;
    private Set<UUID> groupContacts, ignited;
    private List<Ember> embers;

    FoundryCombat(EntityOldEcho owner) {
        this.owner = owner;
    }

    @Override
    FoundryCombat nextRound() {
        FoundryCombat next = new FoundryCombat(owner);
        next.serial = serial;
        owner.foundryFlags(0);
        return next;
    }

    static boolean unlocked(int phase, int slot) {
        if (phase < 1 || phase > 4) return false;
        return switch (slot) {
            case 1, 2 -> true;
            case 3, 4 -> phase == 2 || phase == 3;
            case 5, 6, 7 -> phase >= 3;
            case 8, 9, 10, 11 -> phase == 4;
            default -> false;
        };
    }

    static int amount(int slot, int beat, int phase) {
        if (slot == FoundryClock.VENT) return FoundryClock.pressure(beat);
        if (slot == FoundryClock.SLAG && beat >= 0 && beat < 3) return DAMAGE[slot];
        if (beat == 1) return switch (slot) {
            case 1 -> 20;
            case FoundryClock.TOW -> 48;
            case FoundryClock.FALL -> 26;
            case FoundryClock.SUNDER -> 32;
            default -> 0;
        };
        return beat == 0 && slot > 0 && slot < DAMAGE.length ? DAMAGE[slot] : 0;
    }

    @Override
    boolean brace() {
        return armorTicks > 0;
    }

    int armorTicks() {
        return armorTicks;
    }

    private boolean available(int slot) {
        if (slot == FoundryClock.BRACE) return !hot && !brace() && armorCooldown == 0 && exposed == 0;
        if (slot == 5 || slot == 7) return !hot && !brace();
        return slot != 6 || !brace();
    }

    boolean hot() {
        return hot;
    }

    private void sync() {
        if (brace()) return;
        owner.foundryFlags((hot ? FoundryClock.HOT : 0) | stopped << 1);
    }

    private void seal(int ticks) {
        armorTicks = ticks;
        owner.foundryFlags(stamp(owner.worldObj.getTotalWorldTime() - (FoundryClock.ARMOR_TICKS - ticks)));
    }

    private void releaseArmor() {
        armorTicks = 0;
        sync();
    }

    @Override
    void tickTimers() {
        if (cooldown > 0) cooldown--;
        if (armorCooldown > 0) armorCooldown--;
        if (armorTicks > 0 && --armorTicks == 0) sync();
        if (bonesCooldown > 0) bonesCooldown--;
        if (bonesTicks > 0 && --bonesTicks == 0) owner.getDataWatcher()
            .updateObject(16, 0);
        advanceExposure(owner);
        if (embers != null) tickEmbers();
    }

    private static final class Ember {

        final EntityPlayer player;
        int age;

        Ember(EntityPlayer player) {
            this.player = player;
        }
    }

    private void ignite(EntityPlayer p) {
        if (embers == null) embers = new ArrayList<>();
        for (Ember ember : embers) if (ember.player == p) return;
        embers.add(new Ember(p));
    }

    /** Different players may first cross the same stream 73 ticks apart. Time belongs to the victim. */
    private void tickEmbers() {
        for (int i = embers.size() - 1; i >= 0; i--) {
            Ember ember = embers.get(i);
            EntityPlayer p = ember.player;
            if (!valid(p) || !owner.worldObj.playerEntities.contains(p)) {
                embers.remove(i);
                continue;
            }
            if (++ember.age % FoundryClock.EMBER_INTERVAL != 0) continue;
            BossCombatEffects.pulse(
                owner,
                p,
                BossCombatEffects.physical(owner)
                    .setFireDamage(),
                FoundryClock.EMBER_DAMAGE);
            if (embers == null) return; // Reflected damage can cancel the whole encounter.
            if (p instanceof EntityPlayerMP mp && mp.playerNetServerHandler != null
                && owner.worldObj instanceof WorldServer server)
                server.func_147487_a("flame", p.posX, p.posY + .6, p.posZ, 7, .27, .35, .27, .015);
            if (ember.age == FoundryClock.EMBER_TICKS * FoundryClock.EMBER_INTERVAL) embers.remove(i);
        }
        if (embers.isEmpty()) embers = null;
    }

    private void openCore() {
        if (brace()) releaseArmor();
        bonesTicks = 0;
        startExposure(owner, FoundryClock.EXPOSED);
        cooldown = Math.max(cooldown, exposed);
    }

    @Override
    void damaged(DamageSource source, boolean ranged) {
        if (exposed > 0) {
            if (owner.industrialMelee(source, ranged)) {
                exposed = 0;
                owner.getDataWatcher()
                    .updateObject(16, 0);
            }
        } else if (ranged && bonesCooldown == 0
            && !EncounterDamage.explosion(source)
            && !EncounterDamage.infinity(source)
            && !EncounterDamage.radiation(source)) {
                bonesTicks = 160;
                bonesCooldown = 600;
                owner.getDataWatcher()
                    .updateObject(16, bonesTicks);
            }
    }

    @Override
    void enteredPhase() {
        armorCooldown = 0;
        releaseArmor();
        lastSkill = cursor = 0;
        cooldown = 60;
        bonesTicks = 0;
        owner.getDataWatcher()
            .updateObject(16, 0);
    }

    @Override
    void cancel() {
        if (mark != null) signal(2, 0);
        if (wave != null && owner.getSkillTicks() >= FoundryClock.contact(owner.getSkillId(), 0)) waveSignal(2, 0);
        if (exposed > 0) owner.getDataWatcher()
            .updateObject(16, 0);
        exposed = 0;
        embers = null;
        finish();
    }

    private void finish() {
        owner.skill(0, 0);
        mark = wave = null;
        groupContacts = ignited = null;
        stopped = 0;
        sync();
    }

    private boolean valid(EntityPlayer player) {
        return owner.inBattlefield(player)
            && (owner.hasBattlefield() || owner.withinArena(player.posX, player.posZ, 48));
    }

    private boolean canSee(EntityPlayer target) {
        return (owner.hasBattlefield()
            || EchoCombatProjectile.loaded(owner.worldObj, owner.posX, owner.posZ, target.posX, target.posZ))
            && owner.canEntityBeSeen(target);
    }

    private boolean canCharge(EntityPlayer target, double distance) {
        double step = FoundryClock.CHARGE_STEP;
        if (distance < FoundryClock.BACK || distance > FoundryClock.FRONT + FoundryClock.TRAVEL) return false;
        double count = Math.min(FoundryClock.CHARGE_STEPS, Math.ceil((distance - FoundryClock.FRONT) / step));
        double ratio = Math.max(0, count) * step / distance;
        return owner.withinArena(
            owner.posX + (target.posX - owner.posX) * ratio,
            owner.posZ + (target.posZ - owner.posZ) * ratio,
            23);
    }

    private boolean reaches(int slot, EntityPlayer target, double d) {
        if (Math.abs(target.posY - owner.posY) > 5) return false;
        return switch (slot) {
            case 1 -> d >= 9 - FoundryClock.HAMMER && d <= HAMMER_REACH;
            // A knockback can leave both endpoints in charge range forever. Step back into melee instead.
            case 2 -> (!brace() || lastSkill != 2 || d > HAMMER_REACH) && canCharge(target, d);
            case 3 -> lastSkill != 3 && d <= HAMMER_REACH;
            case 4 -> d >= FoundryClock.JAW_MIN && d <= FoundryClock.JAW_MAX;
            case 5 -> !hot && d >= FoundryClock.inner(5) && d <= FoundryClock.outer(5);
            case 6 -> hot;
            case 7 -> !hot && d >= FoundryClock.SLAG_MIN && d <= FoundryClock.SLAG_MAX;
            case 8 -> d >= FoundryClock.inner(8) && d <= FoundryClock.outer(8);
            case 9 -> lastSkill == 8 || lastSkill != 9 && d > 16 && d <= 32;
            case 10 -> d <= FoundryClock.FALL_MAX;
            case 11 -> d <= 35;
            default -> false;
        };
    }

    private int choose(EntityPlayer target) {
        int phase = owner.getCombatPhase();
        int[] route = ROUTES[phase - 1];
        double d = Math.hypot(target.posX - owner.posX, target.posZ - owner.posZ);
        if (hot && phase >= 3 && lastSkill != 8) return 6;
        if (lastSkill == 0) {
            if (phase == 1 && d > 10) cursor = 1;
            if (phase == 2 && d > 0
                && owner.arenaTravel(target.posX - owner.posX, target.posZ - owner.posZ, FoundryClock.TRAVEL)
                    < FoundryClock.TRAVEL - 1E-6)
                cursor = 1;
            if (phase == 3 && d < 9) cursor = 6;
        }
        for (int i = 0; i < route.length; i++) {
            int index = (cursor + i) % route.length;
            int slot = route[index];
            if (!available(slot) || !reaches(slot, target, d)) continue;
            cursor = (index + 1) % route.length;
            return slot;
        }
        return 0;
    }

    private void approach(EntityPlayer target) {
        if (exposed > 0) return;
        double dx = target.posX - owner.posX, dz = target.posZ - owner.posZ;
        double length = Math.max(.1, Math.hypot(dx, dz));
        double advance = Math.max(-.6, Math.min(1, (length - 7) * .35));
        double side = (serial % 2 == 0 ? -1 : 1) * (1 - Math.abs(advance) * .85);
        double speed = .26 + .035 * owner.getCombatPhase();
        if (!owner
            .arenaStep((dx * advance - dz * side) * speed / length, (dz * advance + dx * side) * speed / length, 22))
            owner.towardsCenter(speed);
    }

    @Override
    void begin(int slot, EntityPlayer target) {
        if (!unlocked(owner.getCombatPhase(), slot) || !available(slot)) return;
        if (mark != null || exposed > 0) cancel();
        lastSkill = slot;
        cooldown = FoundryClock.recovery(slot);
        owner.skill(slot, 0);
        owner.announceSkill(slot);
        serial = (serial + 1) % 1000000;
        double x = owner.posX, y = owner.posY, z = owner.posZ;
        owner.getNavigator()
            .clearPathEntity();
        owner.motionX = owner.motionZ = 0;
        double dx = target.posX - x, dz = target.posZ - z, distance = Math.hypot(dx, dz);
        forwardX = distance < .01 ? -Math.sin(Math.toRadians(owner.rotationYaw)) : dx / distance;
        forwardZ = distance < .01 ? Math.cos(Math.toRadians(owner.rotationYaw)) : dz / distance;
        bearing = (float) Math.toDegrees(Math.atan2(-forwardX, forwardZ));
        groupContacts = new HashSet<>();
        ignited = slot == FoundryClock.SLAG ? new HashSet<>() : null;
        wave = switch (slot) {
            case 1 -> FoundryClock.hammerWave(x, y, z, forwardX, forwardZ);
            case FoundryClock.SUNDER -> FoundryClock.sunderWave(x, y, z, forwardX, forwardZ);
            default -> null;
        };
        mark = switch (slot) {
            case 1 -> FoundryClock.hammer(x, y, z, forwardX, forwardZ);
            case 2 -> {
                chargeTravel = owner.arenaTravel(forwardX, forwardZ, FoundryClock.TRAVEL);
                yield FoundryClock.shoulder(x, y, z, forwardX, forwardZ, chargeTravel);
            }
            case FoundryClock.TOW -> landing(distance);
            case 11 -> FoundryClock.sunder(x, y, z, forwardX, forwardZ);
            // A frozen oriented origin for the moving tooling. This line never deals damage.
            default -> new CombatGeometry(CombatGeometry.LINE, x, y, z, x + forwardX, z + forwardZ, 0, 0);
        };
        signal(0, FoundryClock.contact(slot, 0));
    }

    /** Freeze the player's bearing and the last supported point before advertising either contact. */
    private CombatGeometry landing(double distance) {
        double limit = Math.min(distance, 64), radius = owner.battlefieldRadius();
        double travel = 0;
        while (travel < limit) {
            double step = Math.min(FoundryClock.CHARGE_STEP, limit - travel);
            if (!owner.clearStep(forwardX * travel, forwardZ * travel, forwardX * step, forwardZ * step, radius)) {
                // Resolve the partial final stride to the same precision as the cable. On the rim the last
                // half-block can decide whether the original target is inside the announced landing.
                double safe = 0;
                while (step - safe > 1D / 256) {
                    double mid = (step + safe) * .5;
                    if (owner.clearStep(forwardX * travel, forwardZ * travel, forwardX * mid, forwardZ * mid, radius))
                        safe = mid;
                    else step = mid;
                }
                travel += safe;
                break;
            }
            travel += step;
        }
        owner.foundryFlags((hot ? FoundryClock.HOT : 0) | FoundryClock.towFlags(travel));
        double x = owner.posX + forwardX * travel, z = owner.posZ + forwardZ * travel;
        return new CombatGeometry(CombatGeometry.LINE, x, owner.posY, z, x + forwardX, z + forwardZ, travel, 0);
    }

    private void signal(int stage, int duration) {
        CombatEffects.send(owner, serial * 32, stage, duration, 0, mark, owner.getSkillId(), 0);
    }

    private void waveSignal(int stage, int duration) {
        CombatEffects.send(owner, serial * 32 + 1, stage, duration, 0, wave, owner.getSkillId(), 1);
    }

    private static int impactSpan(int slot) {
        return switch (slot) {
            case 1, 11 -> 10;
            case 2 -> FoundryClock.CHARGE_STEPS + 1;
            default -> FoundryClock.end(slot) - FoundryClock.contact(slot, 0);
        };
    }

    @Override
    void onStartTracking(EntityPlayerMP viewer) {
        if (mark == null) return;
        int slot = owner.getSkillId();
        int elapsed = owner.getSkillTicks() - FoundryClock.contact(slot, 0);
        int left = elapsed < 0 ? -elapsed : impactSpan(slot) - elapsed;
        if (left > 0 || slot == FoundryClock.SUNDER && elapsed < 55)
            CombatEffects.sendTo(viewer, owner, serial * 32, elapsed < 0 ? 0 : 1, Math.max(0, left), 0, mark, slot, 0);
        if (wave == null || elapsed < 0) return;
        int age = owner.getSkillTicks() - FoundryClock.contact(slot, 1);
        int remaining = age < 0 ? -age : impactSpan(slot) - age;
        if (remaining > 0)
            CombatEffects.sendTo(viewer, owner, serial * 32 + 1, age < 0 ? 0 : 1, remaining, 0, wave, slot, 1);
    }

    @Override
    void tick(EntityPlayer target) {
        int slot = owner.getSkillId();
        if (slot == 0) {
            if (!canSee(target)) {
                target = owner.acquire();
                if (target == null) return;
                owner.setAttackTarget(target);
            }
            if (cooldown > 0) approach(target);
            else {
                int next = choose(target);
                if (next == 0) cooldown = 10;
                else begin(next, target);
            }
            return;
        }
        int tick = owner.getSkillTicks() + 1;
        owner.skill(slot, tick);
        // Body and head travel in separate vanilla tracker packets. Preserve the original axis through contact.
        float turn = MathHelper.wrapAngleTo180_float(bearing - owner.rotationYaw);
        owner.rotationYaw += Math.max(-18F, Math.min(18F, turn));
        owner.rotationYawHead = owner.renderYawOffset = owner.rotationYaw;

        if (slot == FoundryClock.TOW && tick > FoundryClock.PULL && tick <= FoundryClock.LAND && stopped == 0)
            tow(tick);
        int elapsed = tick - FoundryClock.contact(slot, 0);
        if (elapsed == 0 && stopped == 0) {
            signal(1, impactSpan(slot));
            if (wave != null) waveSignal(0, FoundryClock.contact(slot, 1) - tick);
            if (slot == FoundryClock.BRACE) {
                seal(FoundryClock.ARMOR_TICKS);
                armorCooldown = FoundryClock.ARMOR_COOLDOWN;
            } else if (slot == 5 || slot == 7) {
                hot = true;
                sync();
            } else if (slot == 6) {
                hot = false;
                sync();
                openCore();
            }
        }
        if (elapsed >= 0 && tick <= FoundryClock.through(slot) && stopped == 0) {
            switch (slot) {
                case 2 -> charge(elapsed);
                case 8 -> {
                    if (FoundrySweep.blocked(owner.worldObj, mark, forwardX, forwardZ, tick)) {
                        stopped = tick;
                        cursor = 6; // Follow the shortened arc with a tow, then the right-hand route.
                        sync();
                    } else hit(mark, slot, tick, 0);
                }
                case 1, 4, 5, FoundryClock.VENT, FoundryClock.SLAG, FoundryClock.TOW, FoundryClock.FALL, FoundryClock.SUNDER -> {
                    int beat = FoundryClock.liveBeat(slot, tick);
                    if (beat < 0) break;
                    if (beat > 0 && tick == FoundryClock.contact(slot, beat)) {
                        groupContacts.clear();
                        if (wave != null) waveSignal(1, impactSpan(slot));
                    }
                    hit(beat > 0 && wave != null ? wave : mark, slot, tick, beat);
                }
            }
        }
        if (tick >= FoundryClock.recovery(slot)) finish();
    }

    private void tow(int tick) {
        // Correct any small movement drift against the published point, never against a moving player.
        double remaining = mark.radius * (1 - FoundryClock.pull(tick));
        double dx = mark.x - forwardX * remaining - owner.posX, dz = mark.z - forwardZ * remaining - owner.posZ;
        if (!owner.arenaStep(dx, dz, owner.battlefieldRadius())) {
            stopped = tick;
            signal(2, 0);
            mark = null;
            sync();
        } else if (tick == FoundryClock.LAND) sync();
    }

    private void charge(int elapsed) {
        double step = FoundryClock.CHARGE_STEP;
        boolean blocked = elapsed * step > chargeTravel + 1E-6;
        if (elapsed > 0 && !blocked) blocked = !owner.arenaStep(forwardX * step, forwardZ * step, 23);
        if (blocked) {
            signal(2, 0);
            mark = null;
            owner.skill(2, FoundryClock.through(2));
            return;
        }
        CombatGeometry front = FoundryClock.shoulder(owner.posX, mark.y, owner.posZ, forwardX, forwardZ, 0);
        hit(front, 2, elapsed + FoundryClock.contact(2, 0), 0);
        if (owner.getSkillId() != 2 || !owner.isEntityAlive()) return;
        if (elapsed == FoundryClock.CHARGE_STEPS && groupContacts.isEmpty()) openCore();
    }

    private boolean inside(EntityPlayer p, CombatGeometry zone, int slot, int tick) {
        if (slot == 1 || slot == 2 || slot == FoundryClock.SUNDER) return zone.contains(p.posX, p.posY, p.posZ);
        double x = p.posX - zone.x, z = p.posZ - zone.z;
        return Math.abs(p.posY - zone.y) <= 5
            && FoundryClock.covers(slot, tick, x * forwardZ - z * forwardX, x * forwardX + z * forwardZ);
    }

    private boolean strike(EntityPlayer player, int slot, int beat) {
        int total = amount(slot, beat, owner.getCombatPhase());
        if (slot == FoundryClock.VENT) return blast(player, total, 3 + beat);
        if (beat == 1) {
            if (slot == 1) return blast(player, total, 3);
            if (slot == FoundryClock.FALL) return blast(player, total, 4);
            if (slot == FoundryClock.SUNDER) return blast(player, total, 5);
        }
        DamageSource source = BossCombatEffects.physical(owner);
        if (slot == 5) {
            DamageSource magic = BossCombatEffects.physical(owner)
                .setMagicDamage();
            return BossCombatEffects.hitFinal(owner, player, source, total - 14, magic, 14, 0);
        }
        return BossCombatEffects.hitFinal(owner, player, source, total);
    }

    private boolean blast(EntityPlayer player, int total, int fire) {
        DamageSource explosion = BossCombatEffects.physical(owner)
            .setExplosion();
        return BossCombatEffects.hitFinal(owner, player, explosion, total, fire);
    }

    private void hit(CombatGeometry zone, int slot, int tick, int beat) {
        for (Object raw : owner.worldObj.playerEntities) {
            EntityPlayer p = (EntityPlayer) raw;
            if (!valid(p) || groupContacts.contains(p.getUniqueID())
                || !inside(p, zone, slot, tick)
                || !canSee(p)
                || !zone.sharesFloor(owner.worldObj, p.posX, p.posY, p.posZ)) continue;
            groupContacts.add(p.getUniqueID());
            boolean accepted = strike(p, slot, beat);
            if (owner.getSkillId() != slot || !owner.isEntityAlive()) return;
            if (!accepted || !p.isEntityAlive() || p.worldObj != owner.worldObj) continue;
            // Slag has three independent contacts, but only the first successful one can leave embers.
            if (ignited != null ? ignited.add(p.getUniqueID()) : beat == 0 && (slot == 1 || slot == 5 || slot == 10))
                ignite(p);
            FoundryImpact.apply(p, zone, slot, beat, forwardX, forwardZ);
        }
    }

    /** Centre lines for observers. The annular heads use covers() above rather than an enclosing rectangle. */
    @Override
    CombatGeometry[] footprints() {
        if (mark == null || stopped != 0) return EMPTY;
        int slot = owner.getSkillId(), tick = owner.getSkillTicks();
        return switch (slot) {
            case 1, 2, 11 -> new CombatGeometry[] {
                wave != null && tick > FoundryClock.contact(slot, 0) ? wave : mark };
            case 4 -> new CombatGeometry[] {
                line(-FoundryClock.jaw(tick), FoundryClock.JAW_MIN, FoundryClock.JAW_MAX, FoundryClock.JAW),
                line(FoundryClock.jaw(tick), FoundryClock.JAW_MIN, FoundryClock.JAW_MAX, FoundryClock.JAW) };
            case FoundryClock.VENT -> {
                int beat = Math.max(
                    0,
                    (tick - FoundryClock.contact(slot, 0) + FoundryClock.VENT_STEP - 1) / FoundryClock.VENT_STEP);
                if (beat > 2) yield EMPTY;
                yield new CombatGeometry[] { new CombatGeometry(
                    beat == 0 ? CombatGeometry.CIRCLE : CombatGeometry.RING,
                    mark.x,
                    mark.y,
                    mark.z,
                    0,
                    0,
                    FoundryClock.ventOuter(beat),
                    FoundryClock.ventInner(beat)) };
            }
            case 5, 8, FoundryClock.TOW -> {
                if (slot == FoundryClock.TOW && tick <= FoundryClock.LAND)
                    yield new CombatGeometry[] { new CombatGeometry(
                        CombatGeometry.CIRCLE,
                        mark.x,
                        mark.y,
                        mark.z,
                        0,
                        0,
                        FoundryClock.LAND_RADIUS,
                        0) };
                double a = Math.toRadians(FoundryClock.angle(slot, tick));
                double dx = forwardX * Math.cos(a) + forwardZ * Math.sin(a);
                double dz = forwardZ * Math.cos(a) - forwardX * Math.sin(a);
                double inner = FoundryClock.inner(slot), outer = FoundryClock.outer(slot);
                double half = .5 * (inner + outer) * Math.sin(Math.toRadians(FoundryClock.halfArc(slot)));
                yield new CombatGeometry[] { new CombatGeometry(
                    CombatGeometry.LINE,
                    mark.x + dx * inner,
                    mark.y,
                    mark.z + dz * inner,
                    mark.x + dx * outer,
                    mark.z + dz * outer,
                    half,
                    0) };
            }
            case 7 -> new CombatGeometry[] {
                line(0, FoundryClock.SLAG_MIN, FoundryClock.SLAG_MAX, FoundryClock.SLAG_HALF) };
            case 10 -> new CombatGeometry[] {
                tick <= FoundryClock.contact(slot, 0) ? line(0, 0, FoundryClock.FALL_MAX, FoundryClock.FALL_HALF)
                    : line(0, 0, FoundryClock.SHOCK_MAX, FoundryClock.SHOCK_HALF) };
            default -> EMPTY;
        };
    }

    private CombatGeometry line(double across, double start, double end, double half) {
        double x = mark.x + forwardZ * across, z = mark.z - forwardX * across;
        return new CombatGeometry(
            CombatGeometry.LINE,
            x + forwardX * start,
            mark.y,
            z + forwardZ * start,
            x + forwardX * end,
            z + forwardZ * end,
            half,
            0);
    }

    @Override
    void write(NBTTagCompound n) {
        n.setInteger("industrialCombatCooldown", cooldown);
        n.setInteger("industrialLastSkill", lastSkill);
        n.setInteger("industrialCombatSerial", serial);
        n.setInteger("industrialBonesCooldown", bonesCooldown);
        n.setInteger("industrialBonesTicks", bonesTicks);
        n.setInteger("foundryRoute", cursor);
        n.setBoolean("foundryHot", hot);
        n.setInteger("foundryArmor", armorTicks);
        n.setInteger("foundryArmorCooldown", armorCooldown);
    }

    @Override
    void read(NBTTagCompound n) {
        cooldown = Math
            .max(35, Math.min(FoundryClock.end(FoundryClock.SUNDER), n.getInteger("industrialCombatCooldown")));
        lastSkill = Math.max(0, Math.min(DAMAGE.length - 1, n.getInteger("industrialLastSkill")));
        serial = Math.max(0, Math.min(999999, n.getInteger("industrialCombatSerial")));
        bonesCooldown = Math.max(0, Math.min(600, n.getInteger("industrialBonesCooldown")));
        bonesTicks = Math.max(0, Math.min(160, n.getInteger("industrialBonesTicks")));
        cursor = Math.max(0, Math.min(ROUTES[owner.getCombatPhase() - 1].length - 1, n.getInteger("foundryRoute")));
        hot = n.getBoolean("foundryHot") && owner.getCombatPhase() >= 3;
        int saved = Math.max(0, Math.min(FoundryClock.ARMOR_TICKS, n.getInteger("foundryArmor")));
        armorTicks = armorCooldown = 0;
        if (unlocked(owner.getCombatPhase(), FoundryClock.BRACE)) {
            if (!hot && saved > 0) seal(saved);
            armorCooldown = Math
                .max(armorTicks, Math.min(FoundryClock.ARMOR_COOLDOWN, n.getInteger("foundryArmorCooldown")));
        }
        exposed = 0;
        embers = null;
        owner.getDataWatcher()
            .updateObject(16, bonesTicks);
        finish();
    }
}
