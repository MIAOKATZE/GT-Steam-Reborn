// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSource;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterArenaContracts;
import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Actual DC-08 skills and children. This arena has native voxel rays and an explicit loaded-chunk boundary. */
public final class HiveCombatContracts {

    private final EchoSquadArena world = EchoSquadArena.create();
    private final EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
    private final EntityOldEcho boss = new EntityOldEcho(world);
    private final HiveCombat combat;

    private HiveCombatContracts(int phase) throws Exception {
        player.inventory = new net.minecraft.entity.player.InventoryPlayer(player);
        boss.initializeEcho(EchoKind.DC08, "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(boss);
        boss.setAttackTarget(player);
        combat = (HiveCombat) boss.industrial();
        for (int i = 1; i < phase; i++) {
            boss.setHealth(0);
            while (boss.getPhaseLockTicks() > 0) boss.tickPhaseTransition();
        }
        check(boss.getCombatPhase() == phase, "hive phase " + phase);
        player.setPosition(10, 40, 0);
    }

    public static void verify() throws Exception {
        new HiveCombatContracts(1).phaseOpeners();
        new HiveCombatContracts(4).split(false);
        new HiveCombatContracts(1).split(true);
        for (String barrier : new String[] { "wall", "missingNeighbor" })
            new HiveCombatContracts(3).splitBarrier(barrier);
        new HiveCombatContracts(2).splitCancellation();
        new HiveCombatContracts(1).splitOverlap();
        new HiveCombatContracts(1).splitCover();
        for (int slot : new int[] { 3, 4 }) new HiveCombatContracts(4).splitSequence(slot);
        for (long seed : new long[] { 0, 4709, -17291 }) {
            List<Double> first = new HiveCombatContracts(4).splitTrace(seed);
            check(first.equals(new HiveCombatContracts(4).splitTrace(seed)), "H2 replay " + seed);
        }
        for (boolean shift : new boolean[] { true, false }) {
            new HiveCombatContracts(3).reflected(2, shift);
            new HiveCombatContracts(3).reflected(3, shift);
        }
        new HiveCombatContracts(2).crossingProjectile();
        new HiveCombatContracts(2).reload(39, 0);
        new HiveCombatContracts(2).reload(60, 30);
        for (int id : new int[] { 1, 5, 8 }) new HiveCombatContracts(3).interrupt(id);
        new HiveCombatContracts(3).groups();
        new HiveCombatContracts(3).aimedLanes();
        new HiveCombatContracts(3).overlappingMortars();
        new HiveCombatContracts(3).lateEntry();
        new HiveCombatContracts(3).web();
        new HiveCombatContracts(3).seeker();
        new HiveCombatContracts(3).seekerBarrage();
        for (int id : new int[] { 2, 4, 13, 14 }) new HiveCombatContracts(3).rejoinVolley(id);
        new HiveCombatContracts(3).lots();
        for (boolean saved : new boolean[] { false, true }) new HiveCombatContracts(4).factory(saved);
        new HiveCombatContracts(3).tide();
        new HiveCombatContracts(3).eggs();
        new HiveCombatContracts(4).workers();
        for (int phase = 2; phase <= 4; phase++) new HiveCombatContracts(phase).blessing();
        new HiveCombatContracts(4).guards();
        new HiveCombatContracts(4).song();
        for (int path = 0; path < 3; path++) new HiveCombatContracts(4).detachment(path);
        new HiveCombatContracts(4).transferredSinger();
        new HiveCombatContracts(4).away();
        for (boolean expired : new boolean[] { false, true }) new HiveCombatContracts(4).lateLoss(expired);
        for (int slot : new int[] { 2, 10 }) new HiveCombatContracts(4).handoff(slot, false);
        new HiveCombatContracts(4).handoff(10, true);
        new HiveCombatContracts(1).embers();
        new HiveCombatContracts(1).sight();
        new HiveCombatContracts(1).counters();
        new HiveCombatContracts(4).rotation();
        for (int phase = 1; phase <= 4; phase++) new HiveCombatContracts(phase).naturalRotation();
        for (int slot : new int[] { 7, 8, 11, 12 }) {
            new HiveCombatContracts(4).cadence(slot, false, false);
            new HiveCombatContracts(4).cadence(slot, true, false);
            if (slot != 8) new HiveCombatContracts(4).cadence(slot, false, true);
        }
        System.out.println("HIVE PASS 14 techniques, loaded surfaces, shield roster, strike groups and persistence");
    }

    /** Walk a single undamaged roster through all four gates. A new phase must not replay the worker opener. */
    private void phaseOpeners() {
        int[] expected = { 1, 8, 7, 12 };
        for (int phase = 1; phase <= 4; phase++) {
            if (phase > 1) {
                boss.setHealth(0);
                while (boss.getPhaseLockTicks() > 0) boss.tickPhaseTransition();
            }
            int opening = combat.choose(player);
            check(opening == expected[phase - 1], "hive opener in phase " + phase + ": " + opening);
            combat.begin(opening, player);
            check(boss.getSkillId() == opening && combat.choose(player) != opening, "repeat hive opener");
        }
    }

    private void prepare(int id) {
        combat.begin(id, player);
        check(boss.getSkillId() == id, "cast " + id);
    }

    private void advance(int steps) {
        for (int i = 0; i < steps; i++) {
            combat.tickTimers();
            if (boss.getSkillId() != 0) combat.tick(player);
            tickBrood();
        }
    }

    private void tickBrood() {
        for (Object raw : world.loadedEntityList) {
            if (raw instanceof EntityOldEcho child && child.brood != null && child.isEntityAlive())
                child.brood.tick(child.battleOwner());
        }
    }

    private List<EntityOldEcho> units() {
        List<EntityOldEcho> alive = new ArrayList<>();
        for (Object raw : world.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho child) || !child.isEntityAlive() || !child.isSummonedBy(boss)) continue;
            check(child.summonsRemaining() == 0 && child.battleOwner() == boss, "owned and finite");
            alive.add(child);
        }
        return alive;
    }

    private void checkTypes(int magic, int blast, int fire) throws Exception {
        check((float) get(player, "magicDamage") == magic, "magic " + magic);
        check((float) get(player, "explosionDamage") == blast, "blast " + blast);
        check((float) get(player, "fireDamage") == fire, "fire " + fire);
    }

    private float damage() throws Exception {
        return (float) get(player, "damage");
    }

    private EntityPlayer partner() throws Exception {
        EntityPlayer other = allocate(player.getClass());
        invoke(other, "init", new Class<?>[] { EchoSquadArena.class }, world);
        // Unsafe allocation skips the vanilla entity-id counter. Entity.equals uses this id, not the UUID.
        other.setEntityId(-world.playerEntities.size());
        set(Entity.class, other, "entityUniqueID", UUID.randomUUID());
        return other;
    }

    private void interrupt(int id) throws Exception {
        prepare(id);
        DamageSource source = DamageSource.causePlayerDamage(player);
        player.setPosition(20, 40, 0);
        combat.damaged(source, false);
        player.setPosition(7.5, 40, 7.5);
        check(boss.contact(source, false) && !boss.contact(source, true), "melee at a visible corner of the hive");
        combat.damaged(source, true);
        combat.damaged(source, false);
        check(!boss.isExposed(), "first hit only");
        advance(HiveClock.contact(id, 0) - 1);
        combat.damaged(source, false);
        check(boss.isExposed() && boss.getSkillId() == 0, "channel broken");
        check((int) get(combat, "warningCount") == 0, "interrupt cancels the pending waves");
        combat.damaged(source, false);
        check(!boss.isExposed(), "single counter");
        advance(28);
        check(units().isEmpty() && damage() == 0, "broken channel cannot finish later");
    }

    private void reflected(int id, boolean transition) throws Exception {
        set(player, transition ? "reflectToPhase" : "reflect", true);
        prepare(id);
        player.setPosition(14, 40, 0);
        advance(HiveClock.contact(id, 0));
        check(transition ? boss.getPhaseLockTicks() == 60 : boss.isDead, "reflected H" + id);
        int magic = id == 2 ? 20 : 24;
        check(damage() == magic, "reflection cancels the remaining blast and fire of H" + id);
        checkTypes(magic, 0, 0);
        check(boss.getSkillId() == 0 && !boss.isExposed() && combat.footprints().length == 0, "cancel siblings");
    }

    private void crossingProjectile() throws Exception {
        EchoCombatProjectile.fire(boss, 0, 42, 0, 10, 42, 0, .5, 3, 2, 0, 3);
        EchoCombatProjectile bolt = (EchoCombatProjectile) world.loadedEntityList.get(1);
        boss.setHealth(0);
        bolt.onUpdate();
        check(bolt.isDead && !bolt.hasExploded() && damage() == 0, "projectile cannot cross a phase boundary");
    }

    private void reload(int elapsed, int expected) throws Exception {
        EntityPlayer pending = partner();
        player.setPosition(14, 40, 0);
        pending.setPosition(14, 40, 7);
        prepare(2);
        advance(elapsed);
        check(damage() == expected && (float) get(pending, "damage") == 0, "H2 before save");
        EntityOldEcho restored = reload(boss);
        HiveCombat next = (HiveCombat) restored.industrial();
        check(
            restored.getSkillId() == 0 && !restored.isExposed() && next.footprints().length == 0,
            "reload drops pending attacks");
        check(restored.getAnnouncedSkill() == 2 && (int) get(next, "lastSkill") == 2, "preserve announcement");
        check((int) get(next, "visible") == 0 && get(next, "groupContacts") == null, "no stale hit group");
        for (int tick = elapsed + 1; tick <= 73; tick++) {
            next.tickTimers();
            next.tick(player);
            check(
                restored.getSkillId() == 0 && damage() == expected && (float) get(pending, "damage") == 0,
                "no unannounced H2 on reload " + tick);
        }
        check(world.loadedEntityList.size() == 1, "no delayed projectile");
    }

    private EntityOldEcho reload(EntityOldEcho source) throws Exception {
        NBTTagCompound n = new NBTTagCompound();
        source.writeEntityToNBT(n);
        EntityOldEcho fresh = new EntityOldEcho(world);
        fresh.readEntityFromNBT(n);
        set(Entity.class, fresh, "entityUniqueID", source.getUniqueID());
        fresh.setPosition(source.posX, source.posY, source.posZ);
        world.loadedEntityList.remove(source);
        world.spawnEntityInWorld(fresh);
        return fresh;
    }

    private void split(boolean wall) throws Exception {
        EntityPlayer other = partner();
        if (wall) {
            boss.setPosition(-9, 40, 0);
            set(world, "wall", true);
        }
        prepare(2);
        CombatGeometry[] pair = (CombatGeometry[]) get(combat, "warnings");
        double x = wall ? 5 : 14;
        check(pair[0].x == x && pair[0].radius == 6.5 && HiveClock.end(2) == 116, "mother sac");
        check(pair[1].z == 9 && pair[2].z == -9, "lateral siblings");
        for (int i = 1; i <= 6; i++) {
            double r = Math.hypot(pair[i].x - x, pair[i].z);
            check(Math.abs(r - 9) < 1E-7 && pair[i].radius == 4.75, "six rebounds on a ring");
            check(!pair[i].contains(x, 40, 0), "spent center opens on the second beat");
        }
        player.setPosition(x, 40, 0);
        other.setPosition(x, 40, 7);
        advance(32);
        if (!wall) check((int) get(combat, "visible") == 127, "six landing shadows before the split");
        advance(8);
        check(damage() == (wall ? 0 : 30) && (float) get(other, "damage") == 0, "mother only");
        checkTypes(wall ? 0 : 20, wall ? 0 : 10, 0);
        player.setPosition(x, 40, -7);
        advance(31);
        check(damage() == (wall ? 0 : 30) && (float) get(other, "damage") == 0, "no damage in flight");
        advance(1);
        check(damage() == (wall ? 0 : 50) && (float) get(other, "damage") == (wall ? 0 : 20), "split contact");
        checkTypes(wall ? 0 : 34, wall ? 0 : 16, 0);
        advance(44);
        check(world.loadedEntityList.size() == 1, "no neighbor volley");
    }

    private void splitBarrier(String barrier) throws Exception {
        EntityPlayer other = partner();
        boss.setPosition(3.5, 40, 0);
        player.setPosition(3.5, 40, 10);
        prepare(2);
        player.setPosition(-3.5, 40, 14);
        other.setPosition(10.5, 40, 14);
        advance(40);
        set(world, barrier, true);
        advance(22); // The western sac has now crossed x=0. Its sibling stays entirely east.
        set(world, barrier, false);
        int[] at = (int[]) get(combat, "strikes");
        check(at[1] == -1 && at[2] == 72 && ((int) get(combat, "visible") & 6) == 4, "one child lost " + barrier);
        advance(10);
        check(damage() == 0 && (float) get(other, "damage") == 20, "surviving arc alone hits " + barrier);
    }

    private void splitCancellation() throws Exception {
        boss.setPosition(-12, 40, 0);
        prepare(2);
        player.setPosition(2, 40, 0);
        advance(31);
        check((int) get(combat, "visible") == 1, "no early child marks");
        advance(1);
        check((int) get(combat, "visible") == 127, "child marks revealed before mother lands");
        set(world, "wall", true);
        advance(8);
        check((int) get(combat, "visible") == 0 && damage() == 0, "late obstruction withdraws all seven marks");
        set(world, "wall", false);
        player.setPosition(2, 40, 7);
        advance(32);
        check(damage() == 0, "no orphan after the obstruction is cleared");
    }

    private void splitOverlap() throws Exception {
        EntityPlayer other = partner();
        prepare(2);
        player.setPosition(6, 40, 0);
        DamageSource hit = DamageSource.causePlayerDamage(player);
        check(boss.contact(hit, false), "valid hive counter distance");
        combat.damaged(hit, false);
        combat.damaged(hit, false);
        check(boss.getSkillId() == 2 && !boss.isExposed(), "melee interruption applies only to channels");
        CombatGeometry[] zones = (CombatGeometry[]) get(combat, "warnings");
        // Force complete overlap to isolate per-player deduplication.
        zones[2] = zones[1];
        player.setPosition(14, 40, 0);
        other.setPosition(14, 40, 0);
        advance(40);
        player.setPosition(14, 40, 7);
        other.setPosition(14, 40, 7);
        advance(32);
        check(damage() == 50 && (float) get(other, "damage") == 50, "one mother plus one child per player");
    }

    private void splitCover() throws Exception {
        // The one-block parapet at x=0 intersects the blast ray, never the flight or the hive's eye ray.
        EntityPlayer open = partner();
        boss.setPosition(-14.25, 40, .5);
        player.setPosition(-.25, 40, .5);
        prepare(2);
        set(world, "parapet", true);
        for (int beat = 0; beat < 2; beat++) {
            double z = .5 + 7 * beat;
            player.setPosition(1.75, 41, z);
            open.setPosition(-2.25, 41, z);
            check(boss.canEntityBeSeen(player), "cover below hive eye ray");
            advance(beat == 0 ? 40 : 32);
            check(damage() == 0 && (float) get(open, "damage") == (beat == 0 ? 30 : 50), "blast cover " + beat);
        }
    }

    private void splitSequence(int neighbor) throws Exception {
        float expected = 0;
        for (int id : new int[] { 2, neighbor, 2 }) {
            player.setPosition(14, 40, 0);
            prepare(id);
            player.setPosition(22, 40, 14);
            for (int t = 1; t <= HiveClock.end(id); t++) {
                if (id == 2 && t == 40) {
                    player.setPosition(14, 40, 0);
                    expected += 30;
                }
                // The second shell at (19, 9) now clips this route, even between two split volleys.
                if (id == 4 && t == 61) expected += 32;
                if (id == 2 && t == 72) {
                    player.setPosition(14, 40, 7);
                    expected += 20;
                }
                advance(1);
                // The flat arena retains dead entries. Tick live bolts across the handover to the next cast.
                for (Object raw : world.loadedEntityList)
                    if (raw instanceof EchoCombatProjectile bolt && !bolt.isDead) bolt.onUpdate();
                check(damage() == expected, "H2 / neighbor " + neighbor + " / H2 damage at " + id + "/" + t);
            }
            check(world.loadedEntityList.size() == 1, "no unannounced entities " + id);
            check(boss.getSkillId() == 0 && get(combat, "groupContacts") == null, "no inherited split group " + id);
        }
    }

    private List<Double> splitTrace(long seed) throws Exception {
        // H2 does not choose random targets. Reproduce varied cast axes and check that dodging cannot steer them.
        world.rand.setSeed(seed);
        double angle = world.rand.nextDouble() * 2 * Math.PI;
        double dx = Math.cos(angle), dz = Math.sin(angle);
        player.setPosition(dx * 10, 40, dz * 10);
        prepare(2);
        player.setPosition(-dx * 10, 40, -dz * 10);
        advance(39);
        List<Double> trace = new ArrayList<>();
        CombatGeometry[] zones = (CombatGeometry[]) get(combat, "warnings");
        for (int i = 0; i < 7; i++) {
            CombatGeometry g = zones[i];
            double side = switch (i) {
                case 0 -> 0;
                case 1 -> -9;
                case 2 -> 9;
                case 3, 5 -> -4.5;
                default -> 4.5;
            };
            double along = 14 + (i < 3 ? 0 : i < 5 ? -1 : 1) * Math.sqrt(81 - 4.5 * 4.5);
            check(
                Math.abs(g.x - along * dx - side * dz) < 1E-6 && Math.abs(g.z - along * dz + side * dx) < 1E-6,
                "locked H2 axis " + seed + "/" + i);
            trace.add(g.x);
            trace.add(g.z);
            trace.add(g.tx);
            trace.add(g.tz);
        }
        player.setPosition(14 * dx, 40, 14 * dz);
        advance(1);
        check(damage() == 30, "seeded mother contact " + seed);
        player.setPosition(14 * dx - 7 * dz, 40, 14 * dz + 7 * dx);
        advance(32);
        check(damage() == 50, "seeded child contact " + seed);
        return trace;
    }

    private void groups() throws Exception {
        prepare(3);
        player.setPosition(14, 40, 0);
        advance(39);
        check(damage() == 0, "no pre-pulse");
        advance(46);
        check(damage() == 39, "single pulse on edge");
        checkTypes(24, 10, 5);
        player.setPosition(0, 40, 17);
        prepare(4);
        EntityPlayer centre = partner();
        centre.setPosition(0, 40, 17);
        for (int i = 0; i < 7; i++) {
            CombatGeometry mark = combat.footprints()[i];
            check(mark.radius == 6.5, "mortar rim");
            player.setPosition(mark.x, 40, mark.z);
            advance(i == 0 ? 49 : 10);
            check(damage() == 39 + 32 * i, "fixed mortar approach");
            advance(1);
            check(damage() == 71 + 32 * i, "fixed mortar " + i);
        }
        check((float) get(centre, "damage") == 96, "standing on the centreline takes three different shells");
        player.setPosition(0, 40, 10);
        prepare(6);
        EntityPlayer middle = partner();
        middle.setPosition(0, 40, 11);
        for (int t = 1; t <= 104; t++) {
            int beat = t < 86 ? 0 : 1;
            double a = HiveClock.wing(beat, t - HiveClock.contact(6, beat));
            player.setPosition(15.4 * Math.sin(a), 40, 15.4 * Math.cos(a));
            advance(1);
            check(damage() == 263 + (t >= 40 ? 28 : 0) + (t >= 86 ? 28 : 0), "one wing contact " + t);
        }
        checkTypes(24 + 7 * 32, 10, 5); // The two wing strikes are physical.
        check((float) get(middle, "damage") == 0, "raised wing leaves center clear");
        player.setPosition(0, 40, 10);
        prepare(13);
        CombatGeometry[] rows = combat.footprints();
        for (int slot = 0; slot < rows.length; slot++) {
            CombatGeometry lane = rows[slot];
            int bank = slot % 5 - 2;
            double gate = Math.abs(bank) == 1 ? 3.74 : 4.9;
            double forward = bank == 0 ? HiveClock.MOUTH_FORWARD : gate * .5;
            double height = bank == 0 ? HiveClock.MOUTH_Y : Math.abs(bank) == 1 ? 5.44 : 8.35;
            check(
                Math.abs(HiveClock.needle(lane, slot, false, -8) - Math.signum(bank) * gate * .8660254) < 1E-8
                    && Math.abs(HiveClock.needle(lane, slot, true, -8) - forward) < 1E-8,
                "two tiers of side gates flank the center jaw");
            check(
                Math.abs(HiveClock.altitude(13, -8, slot) - height) < 1E-8 && HiveClock.altitude(13, 0, slot) == 1.35,
                "needle descends before touching the lane");
            for (int t = 0; t <= 24; t++) check(
                HiveClock
                    .needleHit(lane, t, HiveClock.needle(lane, slot, false, t), HiveClock.needle(lane, slot, true, t)),
                "the visible head stays on its swept path");
        }
        for (int t = 1; t <= 133; t++) {
            int beat = t < 63 ? 0 : t < 86 ? 1 : t < 109 ? 2 : 3;
            double u = HiveClock.travel(13, t - HiveClock.contact(13, beat));
            CombatGeometry needle = rows[beat * 5 + 2];
            player.setPosition(needle.x + (needle.tx - needle.x) * u, 40, needle.z + (needle.tz - needle.z) * u);
            advance(1);
            check(damage() == 319 + (t < 40 ? 0 : 26 * (beat + 1)), "row contact " + t);
        }
        checkTypes(24 + 7 * 32 + 4 * 26, 10, 5);
        check((float) get(middle, "damage") == 52, "offset rows leave the center open at range");
    }

    private void overlappingMortars() throws Exception {
        prepare(4);
        CombatGeometry[] marks = combat.footprints();
        player.setPosition((marks[0].x + marks[1].x) / 2, 40, (marks[0].z + marks[1].z) / 2);
        advance(49);
        check(damage() == 0, "mortar marks are safe until impact");
        advance(11);
        check(damage() == 32, "only the first cloud is live");
        advance(1);
        check(damage() == 64, "second discharge can hit during the first cloud");
        advance(21);
        check(damage() == 64, "two overlapping clouds never reset each other's contact list");
    }

    private void aimedLanes() throws Exception {
        // Sample the far edge and both safe corridors as the boss turns. Cast coordinates use Minecraft yaw.
        for (int side = 0; side < 12; side++) {
            double axis = side * Math.PI / 6, dx = Math.sin(axis), dz = Math.cos(axis);
            player.setPosition(10 * dx, 40, 10 * dz);
            prepare(6);
            CombatGeometry[] wings = combat.footprints();
            for (int beat = 0; beat < 2; beat++) {
                CombatGeometry wing = wings[beat];
                for (int tick = 0; tick < HiveClock.span(6, beat, 1); tick++) {
                    double a = axis + HiveClock.wing(beat, tick);
                    double x = Math.sin(a), z = Math.cos(a), rim = a + Math.toRadians(21);
                    check(!HiveClock.wingHit(wing, beat, tick, 2.99 * x, 2.99 * z), "inner refuge");
                    check(!HiveClock.wingHit(wing, beat, tick, 15.51 * x, 15.51 * z), "outer refuge");
                    check(HiveClock.wingHit(wing, beat, tick, 15.5 * Math.sin(rim), 15.5 * Math.cos(rim)), "blade");
                    check(!HiveClock.wingHit(wing, beat, tick, 7 * dx, 7 * dz), "center corridor");
                }
            }
            prepare(13);
            CombatGeometry[] lanes = combat.footprints();
            check(lanes.length == 20, "four full fans");
            for (int i = 0; i < lanes.length; i++) {
                CombatGeometry lane = lanes[i];
                double x = HiveClock.needle(lane, i, false, -8), z = HiveClock.needle(lane, i, true, -8);
                int bank = i % 5 - 2;
                double radius = Math.abs(bank) == 1 ? 3.74 : 4.9;
                double forward = bank == 0 ? HiveClock.MOUTH_FORWARD : radius * .5;
                check(Math.abs(x * dx + z * dz - forward) < 1E-7, "locked port distance");
                check(Math.abs(x * dz - z * dx - Math.signum(bank) * .8660254 * radius) < 1E-7, "locked bank");
                check(Math.abs(lane.tx * dx + lane.tz * dz - 29) < 1E-7, "needle reach");
                check(!HiveClock.needleHit(lane, -1, lane.x, lane.z), "no damage before the gate opens");
                check(!HiveClock.needleHit(lane, 25, lane.tx, lane.tz), "no damage after the needle leaves");
            }
        }
        check(damage() == 0, "no immediate damage on retarget");
    }

    private void lateEntry() throws Exception {
        prepare(2);
        player.setPosition(0, 40, 20);
        advance(50);
        player.setPosition(14, 40, 0);
        advance(1);
        check(damage() == 30, "late entry on the mother's final live tick");
        EntityPlayer late = partner();
        late.setPosition(14, 40, 0);
        advance(21);
        check((float) get(late, "damage") == 0, "no contact after the first cloud closes");
        player.setPosition(6, 40, 0);
        advance(1);
        player.setPosition(22, 40, 0);
        advance(19);
        check(damage() == 50, "crossing two pairs of overlapping child rings cannot hit twice");
        late.setPosition(14, 40, -8);
        advance(1);
        check((float) get(late, "damage") == 20, "child cloud remains live through tick 93");
        EntityPlayer missed = partner();
        missed.setPosition(14, 40, 8);
        advance(1);
        check((float) get(missed, "damage") == 0, "tick 94 is safe");
    }

    private void web() throws Exception {
        player.setPosition(0, 40, 12);
        IAttributeInstance speed = player.getAttributeMap()
            .registerAttribute(SharedMonsterAttributes.movementSpeed);
        speed.setBaseValue(.1);
        double before = speed.getAttributeValue();
        prepare(9);
        player.setPosition(-17.1, 40, 26.6);
        advance(44);
        check(speed.getModifier(HiveSilk.ID) == null, "nine ticks are free");
        player.setPosition(0, 40, 12);
        advance(1);
        player.setPosition(17.1, 40, 26.6);
        advance(9);
        check(speed.getModifier(HiveSilk.ID) == null, "premature exit resets the knot");
        advance(1);
        check(Math.abs(speed.getAttributeValue() - .85 * before) < 1E-6, "pure fifteen percent slow");
        player.setPosition(0, 40, 12);
        advance(7);
        check(speed.getModifier(HiveSilk.ID) != null, "seven ticks are still tangled");
        advance(1);
        check(speed.getModifier(HiveSilk.ID) == null, "eight ticks release");
        player.setPosition(-8, 40, 12);
        advance(10);
        check(speed.getModifier(HiveSilk.ID) != null, "can catch again");
        combat.cancel();
        check(speed.getModifier(HiveSilk.ID) == null && damage() == 0, "no residual silk or damage");
    }

    private void seeker() throws Exception {
        player.setPosition(0, 40, 14);
        prepare(14);
        for (int i = 0; i < 6; i++) {
            player.setPosition(7 * i - 17.5, 40, 14);
            advance(i == 0 ? 5 : 13);
            check(combat.footprints()[i] == null, "no premature tracking lock " + i);
            advance(1);
        }
        CombatGeometry[] sites = combat.footprints();
        for (int i = 0; i < 6; i++)
            check(sites[i].x == 7 * i - 17.5 && sites[i].radius == 6.5, "independent lock " + i);
        advance(39);
        check(damage() == 0, "prior marks never pursue");
        advance(16);
        check(damage() == 34, "one last dive");
        checkTypes(34, 0, 0);
    }

    private void seekerBarrage() throws Exception {
        player.setPosition(0, 40, 14);
        prepare(14);
        for (int t = 1; t <= 143; t++) {
            advance(1);
            int hits = t < 46 ? 0 : Math.min(6, 1 + (t - 46) / 14);
            check(damage() == hits * 34, "stationary target takes one hit per spore " + t);
        }
    }

    private void rejoinVolley(int id) throws Exception {
        player.setPosition(0, 40, 14);
        prepare(id);
        int serial = (int) get(combat, "serial");
        CombatGeometry[] marks = (CombatGeometry[]) get(combat, "warnings");
        ByteBuf bytes = Unpooled.buffer();
        CombatEffects.Signal read = new CombatEffects.Signal();
        try {
            for (int tick = 0; tick < HiveClock.end(id); tick++) {
                int count = 0;
                for (int beat = 0; HiveClock.contact(id, beat) >= 0; beat++) {
                    int hit = HiveClock.contact(id, beat), warning = hit - HiveClock.span(id, beat, 0);
                    int end = hit + HiveClock.span(id, beat, 1);
                    int left = tick < warning || tick >= end ? 0 : (tick < hit ? hit : end) - tick;
                    for (int j = 0; j < HiveClock.marks(id, beat); j++) {
                        int slot = HiveClock.slot(id, beat) + j;
                        check(slot == count++, "sequential hive mark");
                        check(combat.remaining(slot, tick) == left, "rejoin duration H" + id + "/" + slot + "@" + tick);
                        if (left == 0 || left != 1 && tick != warning && tick != hit) continue;
                        int stage = tick < hit ? 0 : 1;
                        new CombatEffects.Signal(
                            (EntityPlayerMP) player,
                            boss,
                            serial * 32 + slot,
                            stage,
                            left,
                            3,
                            marks[slot],
                            id,
                            beat).toBytes(bytes.clear());
                        read.fromBytes(bytes);
                        check(
                            read.valid && read.direction == beat
                                && read.stage == stage
                                && read.duration == left
                                && (read.sequence & 31) == slot
                                && read.geometry.radius == marks[slot].radius,
                            "rejoin wire H" + id + "/" + slot + "@" + tick);
                    }
                }
                check(count == (id == 13 ? 20 : id == 14 ? 6 : 7), "full barrage size");
                advance(1);
            }
        } finally {
            bytes.release();
        }
    }

    private void lots() throws Exception {
        for (int slot : new int[] { 1, 7, 8, 11, 12 }) {
            for (int seed = 0; seed < 24; seed++) {
                double a = (seed % 8) * Math.PI / 4, dx = Math.sin(a), dz = Math.cos(a);
                CombatGeometry[] sites = new HiveFormation(boss, slot, dx, dz, seed).sites;
                CombatGeometry[] repeat = new HiveFormation(boss, slot, dx, dz, seed).sites;
                for (int i = 0; i < sites.length; i++) {
                    CombatGeometry g = sites[i];
                    check(g != null && g.x == repeat[i].x && g.z == repeat[i].z, "replay " + slot + "/" + seed);
                    check(boss.battlefieldContains(g.x, g.y, g.z) && g.y == 40, "legal floor");
                    for (int j = 0; j < i; j++)
                        check(Math.hypot(g.x - sites[j].x, g.z - sites[j].z) >= 1.1, "disjoint formation");
                }
            }
        }
        set(world, "forbidMissingReads", true);
        set(world, "missingNeighbor", true);
        set(world, "pit", true);
        for (CombatGeometry g : new HiveFormation(boss, 7, 0, 1, 8).sites)
            check(g == null || g.y == 40 && (g.x >= 0 || g.x < -16) && g.x < 3, "no missing or pit slots");
    }

    private void factory(boolean saved) {
        world.factory = RemasterArenaContracts.factoryFloor(saved);
        boss.setPosition(.5, 40, .5);
        boss.setBattlefield(.5, 40, .5, false);
        for (int slot : new int[] { 1, 7, 8, 11, 12 }) {
            EchoKind kind = HiveFormation.kind(slot);
            for (int seed = 0; seed < 32; seed++) {
                double angle = seed * Math.PI / 16;
                CombatGeometry[] sites = new HiveFormation(boss, slot, Math.sin(angle), Math.cos(angle), seed).sites;
                for (int i = 0; i < sites.length; i++) {
                    CombatGeometry site = sites[i];
                    check(
                        site != null && HiveFormation.floor(boss, kind, site.x, site.z) == site.y,
                        "factory lot H" + slot + "/" + seed + "/" + i + (saved ? " saved" : " generated"));
                }
            }
        }
    }

    private void tide() throws Exception {
        prepare(8);
        CombatGeometry[] sites = combat.footprints();
        EntityPlayer second = partner();
        player.setPosition(sites[0].x, 40, sites[0].z);
        second.setPosition(sites[0].x, 40, sites[0].z);
        advance(40);
        check(!boss.isExposed() && units().size() == 1, "two players pressing one sac");
        player.setPosition(sites[2].x, 40, sites[2].z);
        advance(16);
        check(boss.hiveExposureTicks() == 55 && units().size() == 2, "two different sacs expose");
        advance(48);
        check(units().size() == 8 && damage() == 0, "no canceled pair or extra attack");
        for (EntityOldEcho unit : units()) check(unit.getKind() == EchoKind.DR14, "water only");
        advance(7);
        check(!boss.isExposed(), "exposure expiry");
    }

    private void kill(EntityOldEcho unit) throws Exception {
        // The isolated MP stub has no server statistics file. Leave the full damage and death path in place.
        set(net.minecraft.entity.EntityLivingBase.class, unit, "scoreValue", -1);
        DamageSource source = new WeaponDamageSource("gtsr.bullet", player, player, 0).setProjectile();
        check(unit.attackEntityFrom(source, unit.getMaxHealth() * 4) && !unit.isEntityAlive(), "shatter from weapon");
    }

    private void eggs() throws Exception {
        prepare(7);
        advance(48);
        check(units().size() == 5, "five first shells");
        for (EntityOldEcho unit : units()) {
            check(
                HiveBrood.egg(unit) && unit.getHealth() == 1 && unit.getMaxHealth() == 1 && unit.canBeCollidedWith(),
                "real breakable shell");
        }
        kill(units().get(0));
        advance(40);
        check(units().size() == 14 && combat.choir.count() == 14, "a broken egg never respawns");
        EntityOldEcho saved = reload(units().get(0));
        advance(53);
        check(boss.getSkillId() == 0 && HiveBrood.egg(saved), "cast ends before hatching");
        boss.setHealth(0);
        check(boss.getPhaseLockTicks() == 60 && combat.choir.count() == 14, "phase preserves live eggs");
        advance(106);
        check(combat.choir.alive() == 0, "t247 all intact");
        advance(1);
        check(
            combat.choir.alive() == 4 && !HiveBrood.egg(saved) && saved.getHealth() == EchoKind.DR04.maxHealth,
            "t248 first four hatch after reload");
        advance(20);
        check(combat.choir.alive() == 9, "t268 second five");
        advance(20);
        check(combat.choir.alive() == 14 && damage() == 0, "t288 last five");
    }

    private List<EntityOldEcho> seed(int count) {
        CombatGeometry[] points = new HiveFormation(boss, 12, 1, 0, 0).sites;
        for (int i = 0; i < count; i++) check(HiveBrood.spawn(boss, player, 12, points[i], i, true), "seed " + i);
        return units();
    }

    private void workers() throws Exception {
        prepare(1);
        advance(40);
        check(units().size() == 4, "four workers");
        for (EntityOldEcho unit : units()) {
            check(HiveBrood.source(unit) == boss && unit.posY > 47, "open hive gate");
            check(
                !unit.getVisualClip()
                    .equals("spawn"),
                "no second birth");
        }
        advance(16);
        check(units().size() == 6, "two more workers");
        advance(16);
        check(units().size() == 8, "eight workers");
        advance(55);
        seed(2);
        check(combat.choose(player) == 12, "ten guard shares need a refill");
        prepare(12);
        for (int n : new int[] { 22, 34, 46, 48 }) {
            advance(n == 22 ? 40 : 20);
            check(units().size() == n, "refill to " + n);
        }
        for (EntityOldEcho child : units()) check(child.getKind() == EchoKind.DR18, "only workers");
        advance(81);
        prepare(1);
        advance(127);
        check(units().size() == 48 && damage() == 0, "shared cap across H1 and H12");
        EntityOldEcho saved = units().get(0);
        world.loadedEntityList.remove(saved);
        prepare(12);
        advance(181);
        check(units().size() == 47 && combat.choir.count() == 48, "unload is not a vacancy");
        world.loadedEntityList.add(saved);
        combat.nextRound();
        check(units().isEmpty() && combat.choir.count() == 0, "round reset clears units");
    }

    private void blessing() throws Exception {
        List<EntityOldEcho> original = seed(8);
        prepare(5);
        advance(39);
        check(boss.getSkillId() == 5 && combat.canInterruptBrood(), "the blessing is interruptible until contact");
        kill(original.remove(0));
        advance(1);
        check(boss.getSkillId() == 0 && combat.cooldown == 0, "the gift belongs to the recipients after tick 40");
        for (EntityOldEcho unit : original) {
            check(
                unit.getActivePotionEffect(Potion.resistance)
                    .getAmplifier() == 1
                    && unit.getActivePotionEffect(Potion.regeneration)
                        .getAmplifier() == 1
                    && unit.getActivePotionEffect(Potion.damageBoost)
                        .getAmplifier() == 0
                    && unit.getActivePotionEffect(Potion.damageBoost)
                        .getDuration() == 160,
                "blessing snapshot");
        }
        seed(1);
        check(!HiveBrood.blessed(units().get(7)) && damage() == 0, "no late blessing");
        EntityOldEcho saved = original.get(0);
        world.loadedEntityList.remove(saved);
        combat.tickTimers();
        combat.tick(player);
        int follow = boss.getCombatPhase() == 4 ? 12 : 13;
        check(boss.getSkillId() == follow && HiveBrood.blessed(original.get(1)), "continue during the blessing");
        advance(78);
        EntityOldEcho returning = reload(saved);
        advance(1);
        check(
            returning.getActivePotionEffect(Potion.damageBoost)
                .getDuration() == 80,
            "no frozen blessing");
        world.loadedEntityList.remove(returning);
        advance(79);
        EntityOldEcho expired = reload(returning);
        advance(1);
        check(
            !HiveBrood.blessed(expired) && !expired.isPotionActive(Potion.regeneration)
                && !expired.isPotionActive(Potion.resistance)
                && !expired.isPotionActive(Potion.damageBoost),
            "stale vanilla potions cannot extend an eight second gift");
    }

    private void guards() throws Exception {
        prepare(11);
        advance(40);
        EntityOldEcho lead = units().get(0);
        check(units().size() == 2 && !lead.brood.blocks(player), "no shield during the march");
        advance(30);
        check(units().size() == 4 && HiveBrood.rooted(lead), "second pair");
        advance(10);
        check(!HiveBrood.rooted(lead), "left guard settles at tick 80");
        double a = Math.toRadians(lead.renderYawOffset);
        player.setPosition(lead.posX - 3 * Math.sin(a), 40, lead.posZ + 3 * Math.cos(a));
        check(lead.brood.blocks(player), "front plate");
        player.setPosition(lead.posX + 3 * Math.sin(a), 40, lead.posZ - 3 * Math.cos(a));
        check(!lead.brood.blocks(player), "open back");
        kill(lead);
        prepare(11);
        advance(110);
        check(units().size() == 4 && damage() == 0, "one vacancy");
    }

    private void detachment(int path) throws Exception {
        List<EntityOldEcho> workers = seed(11);
        prepare(10);
        advance(40);
        EntityOldEcho singer = workers.remove(0);
        List<Entity> pending = new ArrayList<>();
        set(net.minecraft.world.World.class, world, "unloadedEntityList", pending);
        world.unloadEntities(java.util.Collections.singletonList(singer));
        check(pending.size() == 1 && pending.get(0) == singer, "native chunk unload queue");
        world.loadedEntityList.removeAll(pending);
        for (EntityOldEcho unit : workers) kill(unit);
        advance(100);
        check(
            singer.isEntityAlive() && combat.invulnerable() && combat.choir.count() == 1,
            "unloading the last voice preserves its share");
        EntityOldEcho fresh = reload(singer);
        if (path == 0) {
            world.loadedEntityList.add(singer);
            fresh.brood.tick(fresh.battleOwner());
            check(
                fresh.isDead && combat.invulnerable() && combat.choir.count() == 1,
                "a duplicate cannot displace or kill the actual singer");
            fresh = reload(singer);
            advance(1);
            check(HiveBrood.enhanced(fresh) && HiveBrood.source(fresh) == boss, "restored the last voice");
            world.removeEntity(fresh);
        } else if (path == 1) fresh.setDead();
        else {
            set(net.minecraft.entity.EntityLivingBase.class, fresh, "scoreValue", -1);
            check(
                fresh.attackEntityFrom(DamageSource.fall, fresh.getMaxHealth() * 4) && !fresh.isEntityAlive(),
                "lethal environmental hit before the first actor tick");
        }
        check(!combat.invulnerable() && combat.choir.count() == 0, "last voice lost on path " + path);
        fresh.setDead();
        check(boss.hiveVoiceMask() == 0 && combat.choir.count(EchoKind.DR18) == 0, "no double vacancy");
        seed(8);
        boss.setDead();
        check(units().isEmpty() && combat.choir.count() == 0, "remove all seats without recursive mutation");
    }

    private void transferredSinger() throws Exception {
        boss.setBattlefield(0, 40, 0, false);
        List<EntityOldEcho> workers = seed(11);
        prepare(10);
        advance(40);
        EntityOldEcho last = workers.remove(0);
        for (EntityOldEcho worker : workers) kill(worker);
        double x = last.posX, z = last.posZ;
        last.setLocationAndAngles(-2048, 40, 0, 0, 0);
        check(last.posX == x && last.posZ == z, "no external relocation of a singer");
        last.setPosition(-2048, 40, 0); // Simulate displacement bypassing normal positioning and local AI.
        for (int i = 0; i < 20; i++) combat.tickTimers();
        check(last.posX == x && last.posZ == z && combat.invulnerable(), "the mother recovers a displaced singer");

        EntityOldEcho fresh = reload(last);
        last.isDead = true; // A stale object cannot spend the successor's UUID, even before its first tick.
        for (int i = 0; i < 20; i++) combat.tickTimers();
        tickBrood();
        check(HiveBrood.enhanced(fresh) && boss.hiveVoiceMask() == 1, "one live successor, still protected");

        NBTTagCompound copy = new NBTTagCompound();
        fresh.writeEntityToNBT(copy);
        EchoSquadArena other = EchoSquadArena.create();
        other.provider.dimensionId = world.provider.dimensionId + 1;
        EntityOldEcho foreign = new EntityOldEcho(other);
        foreign.readEntityFromNBT(copy);
        check(foreign.isDead && combat.invulnerable(), "an inter-world copy has no seat");
        fresh.isDead = true; // A transfer can skip both setDead() and onDeath().
        world.loadedEntityList.remove(fresh);
        advance(40);
        check(!combat.invulnerable() && combat.choir.count() == 0 && boss.hiveVoiceMask() == 0, "empty choir");
        fresh.setDead();
        check(combat.choir.count(EchoKind.DR18) == 0, "no double vacancy after late cleanup");
    }

    private void away() throws Exception {
        boss.setBattlefield(0, 40, 0, false);
        EntityOldEcho worker = seed(1).get(0);
        boss.setPosition(-8, 40, 0);
        world.loadedEntityList.remove(boss);
        set(world, "missingNeighbor", true);
        worker.brood.tick(worker.battleOwner());
        List<Entity> active = world.loadedEntityList;
        world.loadedEntityList = new ArrayList<Entity>(active) {

            @Override
            public java.util.Iterator<Entity> iterator() {
                throw new AssertionError("steady-state owner lookup scanned unloaded territory");
            }
        };
        for (int i = 0; i < 10000; i++) worker.brood.tick(worker.battleOwner());
        world.loadedEntityList = active;
        check(worker.isEntityAlive() && worker.battleOwner() == null, "actual queen chunk, not center chunk");
        EntityOldEcho queen = reload(boss);
        queen.setPosition(9, 40, 0);
        queen.industrial()
            .tickTimers();
        worker.brood.tick(worker.battleOwner());
        check(worker.battleOwner() == queen && HiveBrood.source(worker) == queen, "immediate reverse rebind");
        set(worker, "broodRound", queen.battleRound() + 1);
        worker.brood.tick(worker.battleOwner());
        check(worker.isDead, "expired round cannot keep detached children");
    }

    private void lateLoss(boolean expired) throws Exception {
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        boss.setBattlefield(0, 40, 0, false);
        boss.onLivingUpdate();
        List<EntityOldEcho> workers = seed(11);
        prepare(10);
        advance(40);
        EntityOldEcho last = workers.remove(0);
        for (EntityOldEcho worker : workers) kill(worker);
        check(boss.hiveVoiceMask() == 1 && combat.invulnerable(), "one singer before unloading the queen");
        world.loadedEntityList.remove(boss);
        last.setDead();
        if (expired) {
            player.setPosition(33, 40, 0);
            BattleRounds.finish(world);
        }
        String key = "gtsr.battleRounds";
        NBTTagCompound save = new NBTTagCompound();
        world.perWorldStorage.loadData(BattleRounds.class, key)
            .writeToNBT(save);
        check(
            save.getTagList("rounds", 10)
                .getCompoundTagAt(0)
                .getTagList("losses", 10)
                .tagCount() == (expired ? 0 : 1),
            "only active encounters remember missing deaths");
        BattleRounds loaded = new BattleRounds(key);
        loaded.readFromNBT(save);
        world.perWorldStorage.setData(key, loaded);
        EntityOldEcho queen = reload(boss);
        player.setPosition(10, 40, 0);
        queen.onLivingUpdate();
        check(
            queen.hiveVoiceMask() == 0 && !queen.industrial()
                .invulnerable() && ((HiveCombat) queen.industrial()).choir.count() == 0,
            "no immortal singer after world reload");
        check(queen.battleRound() == boss.battleRound() + (expired ? 1 : 0), "correct owner round");
    }

    private void handoff(int slot, boolean covered) throws Exception {
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        boss.setBattlefield(0, 40, 0, false);
        EntityPlayer next = partner();
        next.setPosition(0, 40, 14);
        if (covered) {
            boss.setPosition(-6, 40, 0);
            player.setPosition(-14, 40, 0);
            next.setPosition(7, 40, 0);
        }
        if (slot == 10) seed(11);
        prepare(slot);
        CombatGeometry at = ((CombatGeometry[]) get(combat, "warnings"))[0];
        for (int t = 1; t <= 40; t++) {
            if (t == 20) {
                player.setPosition(33, 40, 0);
                if (covered) {
                    set(world, "wall", true);
                    check(!boss.canEntityBeSeen(next), "only a covered player remains");
                }
            }
            boss.onLivingUpdate();
            if (t == 20) check(
                boss.getAttackTarget() == next && boss.getSkillTicks() == 20
                    && ((CombatGeometry[]) get(combat, "warnings"))[0] == at,
                "locked handoff " + slot);
        }
        if (slot == 10) check(boss.hiveVoiceMask() == 11 && combat.invulnerable(), "uninterrupted chorus beat");
        else check(
            boss.getSkillTicks() == 40 && at.x == 14 && (float) get(next, "damage") == 0,
            "the first sac did not retarget a substitute");
    }

    private EntityOldEcho furnace() throws Exception {
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        world.loadedEntityList.remove(boss);
        EntityOldEcho actor = new EntityOldEcho(world);
        actor.initializeEcho(EchoKind.DC02, "arena", 0, 40, 0, false);
        actor.setBattlefield(0, 40, 0, false);
        world.spawnEntityInWorld(actor);
        actor.setAttackTarget(player);
        return actor;
    }

    private void embers() throws Exception {
        EntityOldEcho actor = furnace();
        EntityPlayer next = partner();
        player.setPosition(9, 40, 0);
        next.setPosition(9, 40, 1);
        actor.industrial()
            .begin(1, player);
        for (int t = 1; t <= 100; t++) {
            if (t == 41) {
                player.setPosition(33, 40, 0);
                actor.setAttackTarget(null);
            }
            actor.onLivingUpdate();
            if (t == 41) check(actor.getAttackTarget() == next && actor.getSkillTicks() == 41, "hammer handoff");
            int expected = t < 40 ? 0 : 39 + 4 * ((t - 40) / 20);
            check((float) get(next, "damage") == expected, "remaining player's embers at " + t);
        }
        check(damage() == 39, "leaver forfeits their own burning ticks");
    }

    private void sight() throws Exception {
        EntityOldEcho actor = furnace();
        EntityPlayer next = partner();
        actor.setPosition(-6, 40, 0);
        player.setPosition(6, 40, 0);
        next.setPosition(-15, 40, 0);
        set(world, "wall", true);
        check(!actor.canEntityBeSeen(player) && actor.canEntityBeSeen(next), "one sight line through a pillar");
        ((FoundryCombat) actor.industrial()).cooldown = 0;
        actor.onLivingUpdate();
        check(actor.getAttackTarget() == next && actor.getSkillId() == 1, "idle furnace selects visible player");
    }

    private void counters() {
        EntityOldEcho foundry = new EntityOldEcho(world);
        foundry.initializeEcho(EchoKind.DC02, "arena", 0, 40, 0, false);
        world.spawnEntityInWorld(foundry);
        player.setPosition(4, 40, 0);
        for (EntityOldEcho unit : new EntityOldEcho[] { boss, foundry }) {
            unit.industrial()
                .startExposure(unit, 55);
            for (int repeat = 0; repeat < 2; repeat++) {
                for (DamageSource hit : new DamageSource[] { DamageSource.causePlayerDamage(player)
                    .setMagicDamage(), new EntityDamageSource("radiation", player) }) {
                    check(strike(unit, hit) == 100 && unit.isExposed(), "no false counter " + unit.getKind());
                }
            }
            float counter = strike(unit, DamageSource.causePlayerDamage(player));
            check(
                !unit.isExposed() && Math.abs(counter - 100 - .025F * unit.getMaxHealth()) < .1,
                "one direct counter " + unit.getKind());
            check(strike(unit, DamageSource.causePlayerDamage(player)) == 100, "no repeat counter " + unit.getKind());
        }
    }

    private float strike(EntityOldEcho actor, DamageSource source) {
        float before = actor.getHealth();
        actor.hurtResistantTime = 0;
        check(actor.attackEntityFrom(source.setDamageBypassesArmor(), 100), "accepted " + source.getDamageType());
        return before - actor.getHealth();
    }

    private void naturalRotation() throws Exception {
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        boss.setBattlefield(0, 40, 0, false);
        player.getAttributeMap()
            .registerAttribute(SharedMonsterAttributes.movementSpeed)
            .setBaseValue(.1);
        int phase = boss.getCombatPhase();
        int slots = TechniqueSlots.capacity(TechniqueSlots.kind(boss.getKind()));
        BitSet missing = new BitSet();
        for (int id = 1; id <= slots; id++) if (HiveCombat.unlocked(phase, id)) missing.set(id);
        for (int t = 0; t < 2 * HiveClock.CHORUS_DELAY && !missing.isEmpty(); t++) {
            // Circle in wing range. Thin out workers every two seconds and focus the singers during protection.
            player.setPosition(9 * Math.cos(t * .013), 40, 9 * Math.sin(t * .013));
            boss.onLivingUpdate();
            tickBrood();
            boolean protectedHive = combat.invulnerable();
            if (t % (protectedHive ? 5 : 40) == 0) {
                for (EntityOldEcho unit : units()) {
                    if (protectedHive ? !HiveBrood.enhanced(unit) : unit.getKind() != EchoKind.DR18) continue;
                    kill(unit);
                    break;
                }
            }
            int id = boss.getSkillId();
            if (id <= 0 || boss.getSkillTicks() != 0) continue;
            check(HiveCombat.unlocked(phase, id), "premature H" + id + " in phase " + phase);
            missing.clear(id);
        }
        check(missing.isEmpty(), "unreachable skills in phase " + phase + ": " + missing);
    }

    private void rotation() throws Exception {
        combat.cooldown = 0;
        int last = -340, fills = 0, other = 0;
        for (int t = 0; t < 1100; t++) {
            combat.tickTimers();
            combat.tick(player);
            if (boss.getSkillTicks() == 0 && boss.getSkillId() > 0) {
                int id = boss.getSkillId();
                check(id != 10, "chorus without a single living summon");
                if (id == 12) {
                    check(t >= last + 340 && (fills++ > 0 || t == 0), "no refill spam at " + t);
                    last = t;
                } else {
                    check(t < last + 340, "refill was available at " + t);
                    other++;
                }
            }
            if (combat.choir.count() > 0) for (EntityOldEcho unit : units()) unit.setDead();
        }
        check(fills >= 2 && other >= 2, "other attacks separate attempts to replenish");
        combat.cancel();
        prepare(12);
        advance(181);
        check(combat.choose(player) == 10, "a full choir takes priority during refill cooldown");
    }

    private void cadence(int slot, boolean singing, boolean wild) throws Exception {
        boss.setBattlefield(0, 40, 0, false);
        EchoKind kind = HiveFormation.kind(slot);
        EntityOldEcho actor;
        if (wild) {
            actor = new EntityOldEcho(world);
            actor.initializeEcho(kind, "ordinary", 30, 40, 0, false);
            world.spawnEntityInWorld(actor);
        } else {
            CombatGeometry site = new HiveFormation(boss, slot, 1, 0, 0).sites[0];
            check(HiveBrood.spawn(boss, player, slot, site, 0, true), "one caster " + slot);
            actor = units().get(0);
            if (slot == 7) actor.brood.hatch();
            if (singing) check(combat.choir.grant(true, 7), "active singer");
        }
        actor.setPosition(slot == 11 ? 30 : 30.5, 40, 0);
        player.setPosition(slot == 11 ? 31 : 31.25, 40, 0);
        EntityPlayer outside = partner();
        outside.setPosition(slot == 11 ? 32.5 : 32.25, 40, 0);
        check(actor.inBattlefield(player) && actor.inBattlefield(outside) == wild, "boundary fixture " + slot);
        actor.setAttackTarget(player);
        int span = switch (slot) {
            case 7 -> 47;
            case 8 -> 95;
            case 11 -> 62;
            default -> 58;
        };
        int expected = singing ? Math.round(.8F * span) : span;
        int wait = 0;
        for (int t = 0; t <= expected; t++) {
            actor.ticksExisted = t;
            wait = actor.squad.tick(player, Math.max(0, wait - 1));
            boolean start = actor.getSkillId() != 0 && actor.getSkillTicks() == 0;
            check(start == (t == 0 || t == expected), "real start-to-start " + kind + "/" + singing + " t" + t);
        }
        if (slot == 8) return;
        check(damage() > 0 && ((float) get(outside, "damage") > 0) == wild, "outside damage " + slot);
        check(
            outside.velocityChanged == wild && (wild || (int) get(outside, "effects") == 0),
            "outside impulse or debuff " + slot);
    }

    private void song() throws Exception {
        List<EntityOldEcho> workers = seed(11);
        EntityOldEcho lead = workers.get(0);
        AuthoredEchoAbilities attack = (AuthoredEchoAbilities) get(lead, "authored");
        double plain = lead.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getAttributeValue();
        int delay = attack.duration(1) + attack.cooldown(1);
        check(combat.choose(player) == 10, "eleven summons trigger chorus");
        prepare(10);
        advance(39);
        check(!combat.invulnerable(), "no early immunity");
        advance(1);
        check(combat.invulnerable() && boss.getSkillId() == 0, "independent shield starts at 40");
        check(HiveBrood.enhanced(lead) && boss.hiveVoiceMask() == 11, "everyone answers");
        double speed = lead.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getAttributeValue();
        check(
            Math.abs(speed / plain - 1.2) < 1E-6 && attack.duration(1) + attack.cooldown(1) == Math.round(.8F * delay),
            "chorus movement and attack interval");
        float hp = boss.getHealth();
        boss.setHealth(hp - 24);
        check(
            boss.getHealth() == hp && !boss.attackEntityFrom(DamageSource.causePlayerDamage(player), 30),
            "direct and melee damage blocked");
        for (int id : new int[] { 1, 5, 7, 8, 10, 11, 12 }) {
            combat.begin(id, player);
            check(boss.getSkillId() == 0, "protected mother cannot command " + id);
        }
        prepare(2);
        advance(300);
        check(combat.invulnerable(), "animation is not shield lifetime");
        EntityOldEcho latest = reload(boss);
        HiveCombat restored = (HiveCombat) latest.industrial();
        check(restored.invulnerable() && restored.choir.count() == 11, "loaded roster");
        int left = ((int[]) get(restored, "skillCooldown"))[10];
        check(left == 2060, "2400 ticks survive reload");
        for (int i = 0; i < left; i++) restored.tickTimers();
        check(
            restored.invulnerable() && ((int[]) get(restored, "skillCooldown"))[10] == 0,
            "cooldown does not end protection");
        for (EntityOldEcho worker : workers) {
            worker.brood.tick(worker.battleOwner());
            check(
                worker.battleOwner() == latest && HiveBrood.source(worker) == latest && HiveBrood.enhanced(worker),
                "rebind by UUID and replace the display id");
            check(restored.invulnerable(), "even the last worker protects");
            kill(worker);
        }
        check(!restored.invulnerable() && latest.hiveVoiceMask() == 0 && restored.choose(player) == 12, "last death");
    }
}
