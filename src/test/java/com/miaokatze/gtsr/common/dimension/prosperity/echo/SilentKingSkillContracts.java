// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** Exercise the server clock on a real king and observe the damage handed to the player. */
final class SilentKingSkillContracts {

    private static final Class<?>[] NO_ARGS = {};
    private static final Class<?>[] CAST = { int.class, EntityPlayer.class };
    private final EchoSquadArena world;
    private final EntityPlayer player;
    private final EntitySilentKing king;

    private SilentKingSkillContracts(int phase) throws Exception {
        world = EchoSquadArena.create();
        set(World.class, world, "perWorldStorage", new MapStorage(null));
        world.getGameRules()
            .setOrCreateGameRule("doMobLoot", "false");
        player = (EntityPlayer) world.playerEntities.get(0);
        set(Entity.class, player, "entityUniqueID", UUID.randomUUID());
        player.setPosition(10, 40, 0);
        world.loadedEntityList.add(player);
        king = new EntitySilentKing(world);
        king.initialize("court", -1, -4, 40, 0);
        king.setHomeYaw(-90);
        NBTTagCompound n = save();
        n.setBoolean("initialGuards", true);
        n.setInteger("state", EntitySilentKing.ACTIVE);
        n.setInteger("kingPhase", phase);
        n.setFloat("HealF", EntitySilentKing.MAX_HEALTH * .25F * (5 - phase));
        king.readEntityFromNBT(n);
    }

    static void verify() throws Exception {
        for (int phase = 1; phase <= 4; phase++) new SilentKingSkillContracts(phase).rotation(phase);
        for (int phase = 2; phase <= 4; phase++) {
            new SilentKingSkillContracts(phase).seal(false);
            new SilentKingSkillContracts(phase).seal(true);
        }
        for (int phase = 3; phase <= 4; phase++) {
            new SilentKingSkillContracts(phase).orbit(phase, false);
            new SilentKingSkillContracts(phase).orbit(phase, true);
            new SilentKingSkillContracts(phase).meteor();
        }
        for (int phase : new int[] { 2, 4 })
            for (int id : new int[] { 1, 2, 4, 5 }) new SilentKingSkillContracts(phase).traditional(phase, id);
        new SilentKingSkillContracts(3).cancel();
        new SilentKingSkillContracts(4).death();
        new SilentKingSkillContracts(4).movement();
        new SilentKingSkillContracts(4).overlap();
        new SilentKingSkillContracts(3).reflection();
        new SilentKingSkillContracts(2).reactive();
        new SilentKingSkillContracts(3).missedMeteor();
        new SilentKingSkillContracts(4).counters();
        for (int id = 8; id <= 10; id++) {
            new SilentKingSkillContracts(id - 6).royal(id, false);
            new SilentKingSkillContracts(id - 6).royal(id, true);
        }
        new SilentKingSkillContracts(4).singularity();
        new SilentKingSkillContracts(4).audience();
        new SilentKingSkillContracts(4).interruptCombo();
        new SilentKingSkillContracts(4).afterMeteor();
        new SilentKingSkillContracts(4).rotatedFields();
        System.out.println("SILENT KING PASS 10 skills across 4 phases");
    }

    private void tick() throws Exception {
        invoke(king, "updateEncounter", NO_ARGS);
    }

    private void cast(int id) throws Exception {
        invoke(king, "beginSkill", CAST, id, player);
        check(king.getSkillId() == id && king.getSkillTicks() == 0, "telegraph starts");
    }

    private NBTTagCompound save() {
        NBTTagCompound n = new NBTTagCompound();
        king.writeEntityToNBT(n);
        return n;
    }

    private float damage() throws Exception {
        return (float) get(player, "damage");
    }

    private CombatGeometry field(int index) throws Exception {
        return ((CombatGeometry[]) get(king, "fields"))[index];
    }

    private void rotation(int phase) throws Exception {
        int[][] rotations = { { 1, 5, 2 }, { 8, 6, 2, 5, 1 }, { 9, 3, 6, 7, 8, 1, 2, 5 },
            { 10, 5, 9, 2, 3, 6, 8, 7, 1 } };
        int[] order = rotations[phase - 1];
        int[] seen = new int[11];
        set(king, "nextSkill", 1);
        for (int step = 0; step < order.length * 2; step++) {
            int id = order[step % order.length];
            int before = king.getSkillAnnouncementSerial();
            // Remain visible but move clear as soon as either warning is locked.
            for (int i = 0; i < 260 && before == king.getSkillAnnouncementSerial(); i++) {
                player.setPosition(king.getSkillId() == 0 ? 24 : 36, 40, 0);
                tick();
            }
            seen[id]++;
            for (int skill = 1; skill <= 10; skill++) check(
                king.getSkillCastSerial(skill) == seen[skill],
                "phase " + phase + " slot " + step + " id " + skill);
            if (phase == 1) check(king.posX == -4 && king.posZ == 0, "early phases hold the throne");
        }
    }

    private void seal(boolean dodge) throws Exception {
        cast(6);
        CombatGeometry first = field(0);
        check(first.shape == CombatGeometry.LINE && first.contains(10, 40, 0), "locked first cut");
        for (int tick = 1; tick <= 72; tick++) {
            if (dodge) player.setPosition(10, 40, 6);
            tick();
            if (tick == 32) {
                CombatGeometry second = field(0);
                double dot = (first.tx - first.x) * (second.tx - second.x)
                    + (first.tz - first.z) * (second.tz - second.z);
                check(
                    second.shape == CombatGeometry.LINE && Math.abs(dot) < .001 && second.contains(10, 40, 0),
                    "perpendicular cuts share original center");
            }
            check(damage() == (dodge || tick < 32 ? 0 : tick < 52 ? 33 : 78), "seal impact tick " + tick);
            check(king.getSkillId() == (tick == 72 ? 0 : 6), "seal follow-through");
        }
        check(king.isExposed() == dodge, "full dodge exposes seal");
        if (dodge) {
            for (int t = 1; t <= 70; t++) {
                tick();
                check(king.isExposed() == (t < 70), "70 tick riposte window");
            }
        }
    }

    private void orbit(int phase, boolean dodge) throws Exception {
        cast(7);
        // The simulated player has no chat socket for the first rear trespass warning.
        @SuppressWarnings("unchecked")
        java.util.Map<UUID, Integer> trespass = (java.util.Map<UUID, Integer>) get(king, "behindTicks");
        trespass.put(player.getUniqueID(), 1);
        float total = 0;
        for (int tick = 1; tick <= 104; tick++) {
            CombatGeometry ring = field(0), point = field(1);
            if (tick >= 42 && tick <= 90 && (tick - 42) % 16 == 0) {
                int beat = (tick - 42) / 16;
                check(
                    ring.shape == CombatGeometry.RING && ring.inner == (beat % 2 == 0 ? 13 : 5.5),
                    "alternating annuli");
                check(
                    point.shape == CombatGeometry.POINT && Math.abs(Math.hypot(point.x + 4, point.z) - 14) < .001,
                    "locked satellite radius");
                if (beat == 1) check(phase == 4 ? point.z < -13 : point.z > 13, "final phase reverses");
                if (dodge) player.setPosition(0, 40, 0);
                else if (beat % 2 == 0) {
                    player.setPosition(point.x, 40, point.z);
                    total += 32;
                } else {
                    player.setPosition(7, 40, 0);
                    total += 24;
                }
            }
            tick();
            check(damage() == total, "orbit impact tick " + tick);
            check(king.getSkillId() == (tick == 104 ? 0 : 7), "orbit follow-through");
        }
        check(king.isExposed() == dodge, "full dodge exposes orbit");
    }

    private void meteor() throws Exception {
        invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, player);
        for (int t = 1; t <= 84; t++) {
            if (t == 28) player.setPosition(20, 40, 0);
            if (t == 29) player.setPosition(10, 40, 0);
            if (t == 84) player.setPosition(20, 40, 0);
            tick();
            check(king.getMeteorTicks() == (t == 84 ? -1 : t), "meteor clock");
            check(damage() == (t == 84 ? 102 : 0), "meteor at last tracked point");
        }
    }

    private void traditional(int phase, int id) throws Exception {
        if (id == 4) player.setPosition(1, 40, 0);
        cast(id);
        int first = id == 4 ? 24 : id == 2 ? 36 : 14;
        for (int t = 1; t <= first + 24; t++) {
            if (t == first + 1) {
                check(damage() > 0, "first hit " + id);
                player.setPosition(id == 2 ? 2 : id == 4 ? 6 : 15, 40, 0);
            }
            float old = damage();
            tick();
            boolean hit = t == first || (phase == 4 || id != 4) && t == first + 24;
            check((damage() > old) == hit, "gravity phase " + phase + " skill " + id + " tick " + t);
            check(king.getSkillId() == (t == first + 24 ? 0 : id), "gravity recovery");
        }
    }

    /** A legal sprint between successive pockets must suffice without teleporting or jumping. */
    private void royal(int id, boolean dodge) throws Exception {
        cast(id);
        int[] ticks = id == 8 ? new int[] { 22, 37, 52, 67 }
            : id == 9 ? new int[] { 19, 33, 47, 61 } : new int[] { 28, 44, 60, 76, 92 };
        int slots = id == 8 ? 1 : id == 9 ? 2 : 4;
        float total = 0;
        int time = 0;
        for (int beat = 0; beat < ticks.length; beat++) {
            boolean even = (beat & 1) == 0;
            CombatGeometry locked = field(0);
            double x = 10, z = 0;
            if (id == 8) {
                if (dodge) x += even ? 4.9 : 1.95;
                else if (!even) x += 5;
            } else if (id == 9) {
                if (dodge) z = even ? -1.65 : 1.65;
            } else if (dodge) {
                double angle = Math.PI / 4 + beat * Math.PI / 6;
                x += (even ? 5.85 : 4.15) * Math.cos(angle);
                z += (even ? 5.85 : 4.15) * Math.sin(angle);
            }
            boolean threat = false;
            for (int i = 0; i < 4; i++) {
                check((field(i) != null) == (i < slots), "warning count");
                if (i < slots) threat |= field(i).contains(x, 40, z);
            }
            check(threat != dodge, "the displayed pocket decides the hit");
            int steps = ticks[beat] - time;
            double dx = (x - player.posX) / steps, dz = (z - player.posZ) / steps;
            if (dodge) check(Math.hypot(dx, dz) < .26, "reachable next pocket");
            for (int step = 1; step <= steps; step++) {
                time++;
                player.setPosition(player.posX + dx, 40, player.posZ + dz);
                check(field(0) == locked, "no retarget after warning");
                if (!dodge && step == steps) total += id == 8 ? even ? 28 : 22 : id == 9 ? 26 : beat == 4 ? 72 : 48;
                tick();
                check(damage() == total, "one strike per warned beat " + id + "/" + time);
            }
            int pose = id == 8 ? even ? 24 : 48 : id == 9 ? even ? 32 : 52 : 42 + Math.min(beat, 6 - beat) * 16;
            check(RoyalSkillVisual.poseTime(id, time) == pose, "articulated impact pose");
        }
        for (int i = 0; i < 12; i++) tick();
        check(king.isExposed() == dodge && king.getSkillId() == 0 && field(0) == null, "combo recovery");
    }

    /** Round trip the full warning on oblique axes as well as the nominal east-facing fixture. */
    private void rotatedFields() throws Exception {
        ByteBuf bytes = Unpooled.buffer();
        try {
            for (int i = 0; i < 13; i++) {
                double a = i * Math.PI * 2 / 13;
                player.setPosition(king.posX + Math.cos(a) * 18, 40, king.posZ + Math.sin(a) * 18);
                for (int id = 8; id <= 10; id++) {
                    cast(id);
                    int count = id == 8 ? 1 : id == 9 ? 2 : 4;
                    for (int j = 0; j < count; j++) {
                        CombatGeometry area = field(j);
                        CombatEffects.Signal signal = new CombatEffects.Signal(
                            (EntityPlayerMP) player,
                            king,
                            j,
                            0,
                            EntitySilentKing.royalImpact(id, 0),
                            2,
                            area,
                            id,
                            0);
                        signal.toBytes(bytes.clear());
                        CombatEffects.Signal read = new CombatEffects.Signal();
                        read.fromBytes(bytes);
                        check(read.valid && read.skill == id && read.sequence == j, "royal field survives wire");
                        for (int n = -32; n <= 32; n++) {
                            double x = player.posX - Math.sin(a) * n * .25;
                            double z = player.posZ + Math.cos(a) * n * .25;
                            check(read.geometry.contains(x, 40, z) == area.contains(x, 40, z), "same world footprint");
                        }
                    }
                    invoke(king, "cancelAttacks", NO_ARGS);
                }
            }
        } finally {
            bytes.release();
        }
    }

    private void afterMeteor() throws Exception {
        invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, player);
        for (int i = 1; i <= 100; i++) {
            if (i == 29) player.setPosition(16, 40, 0);
            tick();
            check(damage() == (i >= 84 ? 102 : 0), "miss both cuts but take meteor");
        }
        check(!king.isExposed() && king.getSkillId() == 0, "meteor participates in combined riposte");
    }

    private void audience() throws Exception {
        cast(10);
        EntityPlayer late = allocate(player.getClass());
        invoke(late, "init", new Class<?>[] { EchoSquadArena.class }, world);
        set(Entity.class, late, "entityUniqueID", UUID.randomUUID());
        late.setPosition(10, 40, 0);
        world.loadedEntityList.add(late);
        for (int i = 0; i < 28; i++) tick();
        check(damage() == 48 && (float) get(late, "damage") == 0, "joining after the lock skips the hidden beat");
        for (int i = 28; i < 44; i++) tick();
        check(damage() == 96 && (float) get(late, "damage") == 48, "next warning covers both players");
        king.readEntityFromNBT(save());
        check(king.getSkillId() == 0 && field(3) == null && king.getSkillCastSerial(10) == 1, "reload drops verdict");
    }

    private void interruptCombo() throws Exception {
        invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, player);
        for (int i = 0; i < 28; i++) tick();
        check(king.getSkillId() == 6 && king.getSkillTicks() == 0 && king.getMeteorTicks() == 28, "double lock");
        check(king.pullBySingularity() && king.isEnraged(), "interrupt both tracks");
        check(king.getSkillId() == 0 && king.getMeteorTicks() < 0 && field(0) == null, "combo clears");
        set(world, "wall", true);
        for (int i = 0; i < 100; i++) tick();
        check(damage() == 0, "cancelled combo cannot resume");
    }

    private float meleeLoss() {
        float before = king.getHealth();
        king.hurtResistantTime = 0;
        check(
            king.attackEntityFrom(
                DamageSource.causePlayerDamage(player)
                    .setDamageBypassesArmor(),
                10),
            "melee");
        return before - king.getHealth();
    }

    private void singularity() throws Exception {
        player.inventory = new net.minecraft.entity.player.InventoryPlayer(player);
        check(!king.pullBySingularity() && !king.isEnraged(), "no interrupt while idle");
        check(meleeLoss() == 10, "base damage");
        king.chargedSingularityHit();
        for (int tick = 0; tick <= 1200; tick++) {
            if (tick == 599 || tick == 600 || tick == 1199) king.readEntityFromNBT(save());
            boolean immune = tick >= 600 && tick < 1200;
            check(king.isPullImmune() == immune && king.isSingularityExposed() == (tick < 1200), "HUD " + tick);
            if (tick == 0 || tick == 1199 || tick == 1200) check(meleeLoss() == (tick < 1200 ? 50 : 10), "x5 window");
            if (tick == 0 || tick == 19 || tick == 599 || tick == 600 || tick == 1199 || tick == 1200) {
                if (king.getSkillId() == 0) cast(10);
                check(king.pullBySingularity() != immune && king.isEnraged(), "interrupt cycle " + tick);
                check((field(3) != null) == immune, "immune cast remains intact");
            }
            invoke(king, "tickSingularity", NO_ARGS);
        }
    }

    private void cancel() throws Exception {
        cast(6);
        set(world, "wall", true);
        for (int i = 0; i < 72; i++) tick();
        check(damage() == 0 && king.isExposed(), "wall blocks both cuts");
        set(world, "wall", false);
        for (int i = 0; i < 70; i++) tick();
        cast(7);
        for (int i = 0; i < 44; i++) tick();
        NBTTagCompound n = save();
        king.readEntityFromNBT(n);
        check(
            king.getSkillCastSerial(6) == 1 && king.getSkillCastSerial(7) == 1 && king.getSkillCastSerial(1) == 0,
            "independent announcement counters survive save");
        check(king.getSkillId() == 0 && field(0) == null && field(1) == null, "reload cancels orbit");
        cast(7);
        world.loadedEntityList.remove(player);
        tick();
        check(king.getSkillId() == 0 && field(0) == null && field(1) == null, "no unannounced attack after returning");
        world.loadedEntityList.add(player);
        cast(10);
        king.setHealth(0);
        check(
            king.getCombatPhase() == 4 && king.getLockTicks() == 60
                && king.getSkillId() == 0
                && field(0) == null
                && field(3) == null,
            "phase cancels verdict");
    }

    private void death() throws Exception {
        cast(10);
        king.setHealth(0);
        king.onDeath(DamageSource.generic);
        check(
            !king.isEntityAlive() && field(3) == null && field(0) == null && king.getSkillId() == 0,
            "death clears verdict");
    }

    private void overlap() throws Exception {
        player.setPosition(14, 40, 0);
        cast(7);
        check(field(0).contains(14, 40, 0) && field(1).contains(14, 40, 0), "both shapes locked to the same point");
        for (int i = 0; i < 42; i++) tick();
        check(damage() == 32, "ring and point share one damage opportunity");
    }

    private void reflection() throws Exception {
        set(player, "reflect", true);
        cast(6);
        for (int i = 0; i < 52; i++) tick();
        check(
            king.isDead && king.getSkillId() == 0 && field(0) == null && damage() == 33,
            "reflected removal cancels the second cut");
    }

    private void reactive() throws Exception {
        player.setPosition(1, 40, 0);
        tick();
        check(king.getSkillId() == 4, "body perimeter triggers proximity shock");
        player.setPosition(10, 40, 0);
        for (int i = 0; i < 48; i++) tick();
        check(king.isExposed() && damage() == 0, "evaded proximity shock");
    }

    private void missedMeteor() throws Exception {
        invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, player);
        for (int i = 0; i < 28; i++) tick();
        player.setPosition(20, 40, 0);
        for (int i = 28; i < 100; i++) tick();
        check(king.isExposed() && damage() == 0, "a missed meteor permits a riposte");
    }

    private void counters() throws Exception {
        NBTTagCompound n = save();
        n.setInteger("royalAnnouncements", 0x3FFFFFFF);
        n.setInteger("skillAnnouncements", 0x3FFFFFFF);
        king.readEntityFromNBT(n);
        cast(6);
        check(king.getSkillCastSerial(6) == 0 && king.getSkillCastSerial(7) == 63, "seal rolls over independently");
        king.readEntityFromNBT(save());
        cast(7);
        check(king.getSkillCastSerial(7) == 0 && king.getSkillCastSerial(6) == 0, "orbit rolls over independently");
        for (int id = 8; id <= 10; id++) {
            king.readEntityFromNBT(save());
            check(king.getSkillCastSerial(id) == 63, "persist royal serial " + id);
            cast(id);
            for (int i = 1; i <= 10; i++)
                check(king.getSkillCastSerial(i) == (i < 6 || i > id ? 63 : 0), "independent 6-bit serial " + i);
        }
    }

    private void movement() throws Exception {
        world.spawnEntityInWorld(king);
        set(king, "nextSkill", 16);
        set(world, "wall", true);
        tick();
        check(king.posX == -4 && king.posZ == 0, "no pursuit through cover");
        set(world, "wall", false);
        set(world, "loaded", false);
        tick();
        check(king.posX == -4 && king.posZ == 0, "no pursuit into absent chunks");
        set(world, "loaded", true);
        EntityOldEcho blocker = new EntityOldEcho(world);
        blocker.setPosition(king.boundingBox.maxX + .1 + blocker.width / 2, 40, 0);
        world.spawnEntityInWorld(blocker);
        tick();
        check(king.posX == -4 && king.posZ == 0, "a living body blocks the leading edge of the stride");
        world.loadedEntityList.remove(blocker);
        for (int i = 0; i < 13; i++) {
            tick();
            check(Math.hypot(king.posX + 4, king.posZ) <= 3.25001, "stride remains on flat deck");
        }
        check(king.posX > -2 && king.getSkillId() == 10, "pursuit into final verdict");
        double x = king.posX;
        for (int i = 0; i < 104; i++) {
            tick();
            check(king.posX == x, "caster holds still after warning");
        }
        set(king, "nextSkill", 16);
        for (int i = 0; i < 16; i++) tick();
        check(Math.abs(king.posZ) > 1 && Math.hypot(king.posX + 4, king.posZ) <= 3.25001, "lateral follow-up");
    }
}
