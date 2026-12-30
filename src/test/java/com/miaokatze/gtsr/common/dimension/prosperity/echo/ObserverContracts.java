// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.set;

import net.minecraft.entity.DataWatcher;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;

/** Drive real actors through the observer's cast ticks and the native hurt / phase / regeneration boundaries. */
public final class ObserverContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho eye = new EntityOldEcho(world);
    private final ObserverCombat mirror;

    private ObserverContracts(int stage) throws Exception {
        eye.initializeEcho(EchoKind.DO02, ObserverCombat.PREFIX + "arena", 0, 46.25, 0, false);
        world.spawnEntityInWorld(eye);
        eye.getDataWatcher()
            .updateObject(28, EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        mirror = eye.observerCombat();
        for (int i = 1; i < stage; i++) {
            eye.setHealth(0);
            while (eye.getPhaseLockTicks() > 0) eye.tickPhaseTransition();
        }
        player.inventory = new InventoryPlayer(player);
        player.setPosition(0, 40, 14);
        eye.setAttackTarget(player);
        check(eye.getCombatPhase() == stage, "observer phase " + stage);
    }

    public static void verify() throws Exception {
        clocks();
        detachedParts();
        shapes();
        for (int phase = 1; phase <= 4; phase++) new ObserverContracts(phase).rotation(phase);
        new ObserverContracts(1).drift(true);
        new ObserverContracts(1).drift(false);
        for (int slot : new int[] { 4, 5, 7, 11 }) {
            int at = ObserverClock.contact(slot, 0);
            for (int phase = ObserverClock.phase(slot); phase <= 4; phase++) {
                for (int shock : new int[] { -1, 0, 1, at - 1, at, at + 11, at + 12 })
                    new ObserverContracts(phase).locked(slot, shock);
            }
            new ObserverContracts(4).disconnect(slot);
        }
        for (int slot : new int[] { 1, 6, 8, 10 }) {
            new ObserverContracts(4).field(slot, false);
            new ObserverContracts(4).field(slot, true);
        }
        new ObserverContracts(1).follow(2, ObserverCombat.SKIPPING);
        new ObserverContracts(2).follow(3, ObserverCombat.WHITE);
        new ObserverContracts(4).follow(9, ObserverCombat.REVERSED);
        new ObserverContracts(1).skip();
        new ObserverContracts(2).white(false);
        new ObserverContracts(2).white(true);
        new ObserverContracts(4).reverse();
        new ObserverContracts(4).stack();
    }

    private static void detachedParts() throws Exception {
        EchoSquadArena world = EchoSquadArena.create();
        set(World.class, world, "isRemote", true);
        EntityOldEcho body = new EntityOldEcho(world);
        DataWatcher data = body.getDataWatcher();
        data.updateObject(21, ObserverCombat.PREFIX + "arena");
        data.updateObject(25, EchoKind.DO02.ordinal());
        data.updateObject(16, ObserverCombat.WHITE);
        data.updateObject(26, ObserverClock.CINDER);
        check(body.ignoreFrustumCheck, "negative may be in view during the next attack");
        data.updateObject(16, 0);
        check(!body.ignoreFrustumCheck, "spent negative releases the extra rig");
        windows(body, new int[][] { { 3, 1, 36 }, { 4, 60, 94 }, { 6, 0, 122 }, { 10, 13, 172 } });
        data.updateObject(21, "");
        check(body.ignoreFrustumCheck, "apparition remains visible");
        data.updateObject(25, EchoKind.DC02.ordinal());
        windows(body, new int[][] { { 4, 4, 107 }, { 8, 0, 148 }, { 9, 1, 146 }, { 11, 6, 163 } });
    }

    private static void windows(EntityOldEcho body, int[][] windows) {
        DataWatcher data = body.getDataWatcher();
        for (int[] w : windows) {
            data.updateObject(27, w[2] - 1); // A late tracker may receive the clock before the action.
            data.updateObject(26, w[0]);
            check(body.ignoreFrustumCheck && !body.isInRangeToRenderDist(1e9), "detached, still range-limited");
            data.updateObject(27, w[2]);
            check(!body.ignoreFrustumCheck, "rig returned");
            if (w[1] > 0) {
                data.updateObject(27, w[1] - 1);
                check(!body.ignoreFrustumCheck, "rig still seated");
            }
            data.updateObject(27, w[1]);
            check(body.ignoreFrustumCheck, "rig launched");
            data.updateObject(26, 0);
            check(!body.ignoreFrustumCheck, "rig cancelled");
        }
    }

    private static void clocks() {
        check(AuthoredEchoAbilities.profile(EchoKind.DO02) == null, "observer never reads the retired skill table");
        int[] phases = { 1, 1, 2, 1, 2, 3, 3, 4, 4, 4, 4 };
        int[] first = { 44, 32, 36, 48, 60, 48, 52, 50, 40, 60, 80 };
        int[] end = { 89, 40, 44, 105, 117, 133, 109, 147, 48, 175, 137 };
        int[] loss = { 48, 0, 0, 64, 88, 52, 112, 88, 0, 128, 160 };
        for (int i = 0; i < first.length; i++) {
            int id = i + 1;
            for (int p = 1; p <= 4; p++) check(ObserverCombat.unlocked(p, id) == (p >= phases[i]), "unlock " + id);
            check(
                ObserverClock.contact(id, 0) == first[i] && ObserverClock.end(id) == end[i]
                    && ObserverClock.amount(id, 0) == loss[i],
                "observer clock " + id);
            int beats = id == 6 ? 4 : id == 1 || id == 10 ? 3 : id == 8 ? 2 : 1;
            check(ObserverClock.count(id, 4) == beats && ObserverClock.lock(id, 0) == 0, "beat " + id);
            check(ObserverClock.through(id, beats) == -1, "no duplicate final beat");
        }
        for (int k = 1; k <= 3; k++) check(ObserverClock.lock(6, k) == 16 + k * 18, "staggered row forecasts");
        check(ObserverClock.lock(8, 1) == 80 && ObserverClock.last(8) == 126, "announce return at far edge");
        check(!ObserverCombat.unlocked(4, 0) && !ObserverCombat.unlocked(4, 12), "no slot aliases");
    }

    private static void shapes() {
        check(hit(1, 44, 0, 10) && !hit(1, 44, 0, 10.01), "exposure disk");
        shutter(1, 1, 44, 60, 7, 16);
        shutter(1, 2, 60, 76, 12, 23);
        shutter(10, 1, 112, 134, 4, 18);
        shutter(10, 2, 134, 154, 14, 30);
        for (int tick = 50; tick <= 126; tick++) {
            if (tick > 80 && tick < 96) {
                for (int a = -180; a < 180; a++) check(!hit(8, tick, a, 9), "clear turn between sweeps");
                continue;
            }
            double mid = tick <= 80 ? -90 + 6 * (tick - 50) : 90 - 6 * (tick - 96);
            for (int sign : new int[] { -1, 1 }) {
                check(hit(8, tick, mid + sign * 16, 5) && hit(8, tick, mid + sign * 16, 35), "32 degree edge");
                check(!hit(8, tick, mid + sign * 16.01, 17), "no trail");
            }
            check(!hit(8, tick, mid, 4.99) && !hit(8, tick, mid, 35.01), "blind zones");
        }
        for (int tick = 60; tick <= 112; tick++) {
            double edge = 35 - 22 * (tick - 60) / 52D;
            for (int n = 0; n < 8; n++) {
                double a = n * 45;
                check(hit(10, tick, a - 17, edge) && hit(10, tick, a + 17, edge - 9), "eight exact leaves");
                check(!hit(10, tick, a + 17.01, edge) && !hit(10, tick, a - 22.5, edge - 2), "open seams");
                check(!hit(10, tick, a, edge + .01) && !hit(10, tick, a, edge - 9.01), "safe behind the blade");
            }
        }
        CombatGeometry g = new CombatGeometry(CombatGeometry.LINE, 4, 40, 9, 5, 9, 31, 0);
        for (int k = 0; k < 4; k++) {
            int t = 48 + k * 18;
            for (int x = -4; x <= 4; x++) {
                double at = 6 * x + (k & 1) * 3;
                check(ObserverPattern.covers(g, 6, t, 11.5, 40, 9 - at - 2.125), "rotated shard edge");
                check(!ObserverPattern.covers(g, 6, t, 11.51, 40, 9 - at), "shard length");
                check(!ObserverPattern.covers(g, 6, t, 4, 40, 9 - at - 2.13), "shard width");
                check(!ObserverPattern.covers(g, 6, t + 1, 4, 40, 9 - at), "no lingering shard");
            }
        }
    }

    private static void shutter(int skill, int beat, int lock, int impact, double inner, double outer) {
        check(ObserverClock.lock(skill, beat) == lock && ObserverClock.through(skill, beat - 1) == lock, "rim warning");
        check(ObserverClock.contact(skill, beat) == impact && ObserverClock.through(skill, beat) == impact, "closure");
        for (int t = lock + 1; t < impact; t++) {
            for (int r = 0; r <= 35; r++) check(!hit(skill, t, 0, r), "no damage between shutters");
        }
        for (int a = 0; a < 360; a += 3) {
            check(hit(skill, impact, a, inner) && hit(skill, impact, a, outer), "both annulus edges");
            check(!hit(skill, impact, a, inner - .01) && !hit(skill, impact, a, outer + .01), "two escape routes");
            check(!hit(skill, impact + 1, a, outer), "no lingering damage");
        }
    }

    private static boolean hit(int skill, int t, double a, double radius) {
        return ObserverPattern
            .contains(skill, t, radius * Math.sin(Math.toRadians(a)), radius * Math.cos(Math.toRadians(a)));
    }

    private static float loss(EntityPlayer target) throws Exception {
        return (float) get(target, "damage");
    }

    private EntityPlayer other() throws Exception {
        EntityPlayer viewer = (EntityPlayer) EchoSquadArena.create().playerEntities.get(0);
        viewer.worldObj = world;
        viewer.inventory = new InventoryPlayer(viewer);
        viewer.setPosition(0, 40, 14);
        world.playerEntities.add(viewer);
        return viewer;
    }

    private void tick() {
        if (eye.hurtResistantTime > 0) eye.hurtResistantTime--;
        eye.tickResistance();
        if (eye.getSkillId() > 0) mirror.tick();
    }

    private void advance(int n) {
        while (n-- > 0) tick();
    }

    private void start(int slot) {
        check(mirror.begin(slot, player) && eye.getSkillId() == slot && eye.getSkillTicks() == 0, "begin " + slot);
    }

    private boolean shot(EntityPlayer actor, float raw, boolean rad) {
        DamageSource source = rad ? new WeaponDamageSource("gtsr.radiation", actor, actor, 0)
            : DamageSource.causePlayerDamage(actor);
        return eye.attackEntityFrom(source.setDamageBypassesArmor(), raw);
    }

    private void rotation(int phase) {
        int unlocked = 0;
        for (int slot = 1; slot <= 11; slot++) if (ObserverCombat.unlocked(phase, slot)) unlocked |= 1 << slot;
        int seen = 0, previous = 0, end = 0;
        for (int t = 0; t < 3000 && seen != unlocked; t++) {
            eye.tickResistance();
            mirror.tick();
            int slot = eye.getSkillId();
            if (slot > 0 && eye.getSkillTicks() == 0) {
                check(ObserverCombat.unlocked(phase, slot), "no early ability in phase " + phase);
                if (previous > 0) {
                    boolean coating = ObserverClock.amount(previous, 0) == 0 || ObserverClock.amount(slot, 0) == 0;
                    int drift = coating ? 0 : 24 - phase * 4;
                    check(t == end + 1 + drift, "full recovery and drift " + previous + " -> " + slot);
                } else if (phase == 1) check(t == 15 && slot == 1, "opening drift");
                previous = slot;
                end = t + ObserverClock.end(slot);
                seen |= 1 << slot;
            }
            check(!has(ObserverCombat.WHITE) || !has(ObserverCombat.REVERSED), "one film per frame");
        }
        check(seen == unlocked, "natural rotation covers every unlocked ability in phase " + phase);
    }

    private static int woundFire(int slot) {
        return switch (slot) {
            case ObserverClock.CINDER -> 14;
            case ObserverClock.LANCE -> 12;
            default -> 0;
        };
    }

    private void locked(int slot, int shock) throws Exception {
        int at = ObserverClock.contact(slot, 0);
        EntityPlayer viewer = other();
        if (shock == 0) check(shot(player, 10, true), "pre-lock radiation");
        start(slot);
        boolean empty = shock >= 0 && shock < at && !ObserverCombat.resistant(eye.getCombatPhase(), shock);
        for (int t = 1; t <= ObserverClock.end(slot); t++) {
            player.setPosition(-5 + t * .15, 40, 14 + .05 * t);
            viewer.setPosition(player.posX, player.posY, player.posZ);
            if (shock == t - 1 && shock > 0) check(shot(player, 10, true), "in-cast radiation");
            tick();
            check(
                loss(player) == (t >= at && !empty ? ObserverClock.amount(slot, 0) + woundFire(slot) : 0),
                "one wound " + slot
                    + "/"
                    + eye.getCombatPhase()
                    + " shock "
                    + shock
                    + " at "
                    + t
                    + " got "
                    + loss(player));
            check(loss(viewer) == 0 && !eye.isExposed(), "no transfer to overlapping player or counter");
            if (t == at + 12) {
                CombatGeometry cut = ((CombatGeometry[]) get(mirror, "marks"))[0];
                check((boolean) get(mirror, "noReflection") == empty, "empty causal projection");
                if (!empty) check(cut.x == -5 + at * .15 && cut.z == 14 + at * .05, "late cause at frozen wound");
            }
        }
        int blast = slot == ObserverClock.IMPLOSION ? 40 : 0;
        check(
            (float) get(player, "magicDamage") == (empty ? 0 : ObserverClock.amount(slot, 0) - blast)
                && (float) get(player, "explosionDamage") == (empty ? 0 : blast)
                && (float) get(player, "fireDamage") == (empty ? 0 : woundFire(slot)),
            "causal damage split " + slot);
        check(eye.getSkillId() == 0, "cast retires");
    }

    private void disconnect(int slot) throws Exception {
        EntityPlayer next = other();
        start(slot);
        advance(ObserverClock.contact(slot, 0) - 1);
        world.playerEntities.remove(player);
        advance(14);
        check(loss(next) == 0 && loss(player) == 0, "no replacement on leave");
        mirror.cancel();
        check(eye.getSkillId() == 0 && ((CombatGeometry[]) get(mirror, "marks"))[0] == null, "clean interruption");
    }

    private void field(int slot, boolean safe) throws Exception {
        if (slot == 8 || slot == 10) player.setPosition(0, 40, 16);
        EntityPlayer opposite = other();
        start(slot);
        int total = 0;
        for (int t = 1; t <= ObserverClock.end(slot); t++) {
            if (slot == 1) player.setPosition(safe ? t < 60 ? 10.01 : 6.99 : t < 76 ? 10 : 14, 40, 14);
            if (slot == 6) player.setPosition(t == 66 || t == 102 ? 3 : 0, 40, safe ? 21.51 : 14);
            if (slot == 8) player.setPosition(0, 40, safe ? 4.99 : 16);
            if (slot == 10) player.setPosition(0, 40, safe ? 3.99 : 16);
            player.rotationYaw = 15 * Math.min(12, Math.max(0, t - 54));
            opposite.rotationYaw = player.rotationYaw + 180;
            opposite.setPosition(player.posX, player.posY, player.posZ);
            tick();
            if (!safe) {
                if (slot == 1) total += t == 44 ? 48 : t == 60 ? 24 : t == 76 ? 20 : 0;
                if (slot == 6) total += t == 48 || t == 102 ? 52 : t == 66 ? 56 : t == 84 ? 64 : 0;
                if (slot == 8) total += t == 63 ? 88 : t == 109 ? 48 : 0;
                if (slot == 10) total += t == 84 ? 128 : t == 134 ? 36 : t == 154 ? 32 : 0;
            }
            check(loss(player) == total, "field " + slot + " at " + t + ", expected " + total + " got " + loss(player));
            check(loss(opposite) == total, "per-player field ignores view yaw at " + t);
        }
    }

    private void roundTrip() {
        NBTTagCompound n = new NBTTagCompound();
        mirror.write(n);
        mirror.read(new NBTTagCompound());
        mirror.read(n);
        eye.updateResistance();
    }

    private boolean has(int mask) {
        return (eye.getDataWatcher()
            .getWatchableObjectInt(16) & mask) != 0;
    }

    private void awaitCast(int cast) {
        for (int t = 0; t < 600 && eye.getSkillId() != cast; t++) {
            eye.tickResistance();
            mirror.tick();
        }
        check(eye.getSkillId() == cast && eye.getSkillTicks() == 0, "rotation reaches " + cast);
    }

    private void drift(boolean cancel) {
        if (!cancel) {
            start(2);
            advance(ObserverClock.end(2));
        }
        awaitCast(4);
        advance(ObserverClock.end(4) - 1);
        check(eye.getSkillId() == 4, "blade keeps its entire recovery");
        if (cancel) mirror.cancel();
        else tick();
        // Cancellation leaves M2 queued. A cooling M2 yields to M1 only after the usual drift.
        for (int t = 0; t <= 20; t++) {
            eye.tickResistance();
            mirror.tick();
            check(eye.getSkillId() == (t < 20 ? 0 : cancel ? 2 : 1), "drift after blade " + t);
        }
    }

    private void follow(int cast, int flag) throws Exception {
        // Enter via the natural rotation, including M3 as phase two's opener.
        awaitCast(cast);
        int contact = ObserverClock.contact(cast, 0);
        advance(contact);
        check(has(flag), "coating starts on contact " + cast);
        advance(8);
        check(eye.getSkillId() == 0 && has(flag), "coating outlives gesture " + cast);
        eye.tickResistance();
        mirror.tick();
        int next = eye.getSkillId();
        check(next > 0 && ObserverClock.amount(next, 0) > 0 && has(flag), "next attack without idle gap " + cast);
        if (cast != ObserverClock.NEGATIVE) return;
        int wound = ObserverClock.contact(next, 0);
        advance(15);
        EntityPlayer ally = other();
        check(shot(ally, 18, false) && loss(ally) == 18, "second exposure returns during follow-up");
        check(!has(flag) && eye.getSkillId() == next && eye.getSkillTicks() == 15, "return keeps attack clock");
        advance(wound - 15);
        check(
            loss(player) == ObserverClock.amount(next, 0) + woundFire(next) && loss(ally) == 18,
            "wound keeps original target");
    }

    private void skip() throws Exception {
        start(2);
        advance(31);
        check(!has(ObserverCombat.SKIPPING), "no early skip");
        advance(29);
        float before = eye.getHealth();
        check(shot(player, 100, true) && before - eye.getHealth() == 180, "1225: x3 and 40% reduction");
        check(!eye.isConvulsing() && eye.resistsConvulsion(), "skip shields from shock");
        advance(9);
        check(!mirror.begin(2, player), "skip cannot refresh during cooldown");
        roundTrip();
        start(4);
        advance(20);
        check(shot(player, 100, true) && !eye.isConvulsing(), "guard persists into next cast");
        advance(85);
        check(loss(player) == 64, "guard protects the causal wound");
        advance(631 - 69 - 105);
        check(has(ObserverCombat.SKIPPING), "600th tick protected");
        tick();
        check(!has(ObserverCombat.SKIPPING) && shot(player, 10, true) && eye.isConvulsing(), "shock returns at 632");
        advance(1799);
        check(!mirror.begin(2, player), "skip cooldown exact");
        tick();
        start(2);
    }

    private void white(boolean fire) throws Exception {
        EntityPlayer ally = other();
        start(3);
        advance(35);
        check(!has(ObserverCombat.WHITE), "white film inactive at 35");
        tick();
        check(has(ObserverCombat.WHITE), "white film at 36");
        if (!fire) {
            advance(79);
            check(has(ObserverCombat.WHITE), "white film last tick");
            tick();
            check(!has(ObserverCombat.WHITE), "white film expires at 116");
            return;
        }
        float life = eye.getHealth();
        eye.setAbsorptionAmount(10);
        shot(player, 10, false);
        check(has(ObserverCombat.WHITE) && loss(player) == 0, "fully absorbed shot does not spend white film");
        advance(24);
        roundTrip();
        check(shot(ally, 18, false) && eye.getHealth() == life && loss(ally) == 18, "return only to shooter");
        check(!has(ObserverCombat.WHITE) && loss(player) == 0, "white removed immediately");
        check(shot(player, 18, false) && eye.getHealth() == life - 18 && loss(player) == 0, "second shot same tick");
        check(loss(ally) == 18, "no return recursion");
    }

    private void reverse() {
        float cap = eye.getMaxHealth() * .25F;
        eye.setHealth(cap - 1200);
        start(9);
        advance(39);
        check(!has(ObserverCombat.REVERSED), "negative inactive before 40");
        for (int i = 0; i <= 2; i++) {
            advance(i == 0 ? 21 : 60);
            check(has(ObserverCombat.REVERSED) && shot(player, 500, false), "negative accepts hit");
            int ingress = eye.getDataWatcher()
                .getWatchableObjectInt(16);
            check((ingress >>> 8 & 255) == 0 && (byte) (ingress >>> 16) < 0, "reverse remembers incoming direction");
            check(eye.getHealth() == Math.min(cap, cap - 700 + 500 * i) && eye.getCombatPhase() == 4, "phase cap");
            if (i == 1) {
                roundTrip();
                check(!mirror.begin(3, player), "no white during negative");
            }
        }
        advance(159);
        check(has(ObserverCombat.REVERSED) && shot(player, 500, false) && eye.getHealth() == cap, "absorb at cap");
        tick();
        check(!has(ObserverCombat.REVERSED), "reverse expires at 340");
        check(
            eye.getDataWatcher()
                .getWatchableObjectInt(16) >>> 8 == 0,
            "retire bearing and serial with film");
        advance(20);
        check(shot(player, 500, false) && eye.getHealth() == cap - 500, "ordinary damage restored");
        advance(879);
        check(!mirror.begin(9, player), "reverse cooldown exact");
        tick();
        start(9);
    }

    private void stack() throws Exception {
        start(2);
        advance(69);
        start(3);
        advance(40);
        mirror.cancel();
        check(!mirror.begin(9, player), "no negative while white");
        float life = eye.getHealth();
        check(shot(player, 50, false) && eye.getHealth() == life && loss(player) == 30, "reflect effective damage");
        eye.setHealth(life - 250);
        start(9);
        advance(40);
        check(shot(player, 50, false) && eye.getHealth() == life - 220, "convert effective damage");
    }
}
