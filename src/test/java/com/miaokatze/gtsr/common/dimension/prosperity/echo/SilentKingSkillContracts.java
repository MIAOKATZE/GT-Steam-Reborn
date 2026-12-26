// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;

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
        initSpeed(player);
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
        new SilentKingSkillContracts(2).crossCut(false);
        new SilentKingSkillContracts(2).crossCut(true);
        for (int phase = 3; phase <= 4; phase++) {
            new SilentKingSkillContracts(phase).orbit(phase, false);
            new SilentKingSkillContracts(phase).orbit(phase, true);
            new SilentKingSkillContracts(phase).meteor();
        }
        for (int phase : new int[] { 2, 4 })
            for (int id : new int[] { 4, 5 }) new SilentKingSkillContracts(phase).traditional(phase, id);
        for (int phase = 1; phase <= 4; phase++) new SilentKingSkillContracts(phase).silence(phase);
        new SilentKingSkillContracts(1).escapeSilence();
        new SilentKingSkillContracts(2).interruptSilence();
        for (int direction = 1; direction <= 5; direction++) new SilentKingSkillContracts(2).slide(direction);
        new SilentKingSkillContracts(1).slideWall();
        new SilentKingSkillContracts(3).interruptSlide();
        for (int phase = 1; phase <= 4; phase++) new SilentKingSkillContracts(phase).crush(phase);
        new SilentKingSkillContracts(2).escapeCrush();
        new SilentKingSkillContracts(1).crushStride();
        new SilentKingSkillContracts(1).crushReentry();
        new SilentKingSkillContracts(2).crushAudience();
        new SilentKingSkillContracts(1).crushSupport();
        new SilentKingSkillContracts(1).crushEdge();
        new SilentKingSkillContracts(3).interruptCrush();
        new SilentKingSkillContracts(3).cancel();
        new SilentKingSkillContracts(4).death();
        new SilentKingSkillContracts(4).fixedThrone();
        new SilentKingSkillContracts(4).overlap();
        new SilentKingSkillContracts(3).reflection();
        new SilentKingSkillContracts(2).reactive();
        new SilentKingSkillContracts(3).domain();
        new SilentKingSkillContracts(3).missedMeteor();
        new SilentKingSkillContracts(3).meteorForces();
        new SilentKingSkillContracts(4).counters();
        new SilentKingSkillContracts(2).throne(false);
        new SilentKingSkillContracts(2).throne(true);
        new SilentKingSkillContracts(3).throneCeiling();
        new SilentKingSkillContracts(4).throneAudience();
        new SilentKingSkillContracts(3).throneInterrupts();
        new SilentKingSkillContracts(2).gravityWire();
        new SilentKingSkillContracts(3).edictWalls();
        new SilentKingSkillContracts(4).verdictMarks();
        new SilentKingSkillContracts(4).interruptVerdict();
        for (int id = 9; id <= 10; id++) {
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

    private int grips() throws Exception {
        return ((Map<?, ?>) get(king, "grips")).size();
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
            check(king.posX == -4 && king.posY == 40 && king.posZ == 0, "fixed throne in phase " + phase);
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

    private void crossCut(boolean covered) throws Exception {
        EntityPlayer second = join();
        cast(6);
        player.setPosition(10, 40, 1);
        second.setPosition(13, 40, -2);
        for (int t = 1; t <= 52; t++) {
            if (covered && (t == 32 || t == 33)) set(world, "wall", t == 32);
            if (t == 52) player.motionX = player.motionZ = 0;
            tick();
            if (t == 32) {
                check(!second.velocityChanged, "missing first edge gives no pull");
                check((player.motionX > 0 && player.motionZ < 0) != covered, "first cut draws along the normal");
            }
        }
        check((float) get(second, "damage") == 45 && second.motionX < 0 && second.motionZ < 0, "single return cut");
        check(damage() == (covered ? 45 : 78), "cover blocks the first mark");
        check(covered ? player.motionX == second.motionX : player.motionX > -second.motionX, "reverse on double cut");
        check(((Map<?, ?>) get(king, "seals")).isEmpty(), "both cuts release marks at contact");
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
                player.motionX = player.motionY = player.motionZ = 0;
                player.velocityChanged = false;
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
            if (dodge) check(!player.velocityChanged, "clear pocket avoids orbital drag");
            else if (tick == 42 || tick == 74)
                check(player.motionX * (player.posX - king.posX) > 0 && player.motionY > 0, "point flings outward");
            else if (tick == 58 || tick == 90) check(
                player.motionX == 0 && player.motionY == 0 && (phase == 4 ? player.motionZ < 0 : player.motionZ > 0),
                "orbit carries along the phase-specific tangent");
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
            if (t == 84) check(player.motionX > 1 && player.velocityChanged, "ground zero launches away from throne");
        }
    }

    private void meteorForces() throws Exception {
        EntityPlayer edge = join(), outside = join();
        edge.setPosition(18, 40, 0);
        outside.setPosition(18.01, 40, 0);
        invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, player);
        EntityPlayer late = join();
        late.setPosition(14, 40, 0);
        for (int t = 1; t <= 84; t++) {
            if (t == 29) player.setPosition(14, 40, 0);
            if (t == 32 || t == 33) set(world, "wall", t == 32);
            tick();
            if (t < 28) check(!edge.velocityChanged, "no drag during tracking");
            if (t == 28) check(edge.motionX < 0 && player.motionX == 0, "locked field pulls only off-centre");
            if (t == 32) check(player.motionX == 0, "cover blocks attraction");
            if (t == 36) check(player.motionX < 0, "attraction resumes at locked point");
            if (t < 84) check(damage() == 0 && player.motionX >= -.241, "bounded drag before touchdown");
            check(!late.velocityChanged && !outside.velocityChanged, "only warned targets within eight blocks");
        }
        check(damage() == 102 && (float) get(edge, "damage") == 102, "unchanged two-part meteor damage");
        check(player.motionX > edge.motionX && edge.motionX > 0, "radial kick falls off at rim");
        check((float) get(late, "damage") == 0 && (float) get(outside, "damage") == 0, "meteor avoids bystanders");
    }

    private static void initSpeed(EntityPlayer p) {
        p.getAttributeMap()
            .registerAttribute(SharedMonsterAttributes.movementSpeed)
            .setBaseValue(.1);
    }

    private static boolean weighted(EntityPlayer p) {
        return p.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getModifier(RoyalCrush.WEIGHT) != null;
    }

    private void crush(int phase) throws Exception {
        IAttributeInstance speed = player.getEntityAttribute(SharedMonsterAttributes.movementSpeed);
        speed.applyModifier(new AttributeModifier("existing equipment", .25, 2));
        cast(1);
        player.setPosition(10, 44, 0);
        int end = phase == 1 ? 44 : 72;
        for (int t = 1; t <= end; t++) {
            boolean ring = phase > 1 && t > 30;
            CombatGeometry g = field(0);
            check(g.x == 10 && g.y == 40 && g.z == 0 && field(1) == null, "crush keeps one locked centre");
            check(
                ring ? g.shape == CombatGeometry.RING && g.inner == 2.75 && g.radius == 12
                    : g.shape == CombatGeometry.POINT && g.inner == 0 && g.radius == 3.25,
                "crush footprint");
            if (t == 19) {
                player.setPosition(10, 45, 0);
                player.motionY = .42;
                player.fallDistance = 5;
            }
            if (ring && t == 31) player.setPosition(16, 40, 0);
            tick();
            boolean heavy = t >= 14 && t < 30 || ring && t >= 42 && t < 58;
            check(weighted(player) == heavy && grips() == 0, "crush weight without a grab " + t);
            check(Math.abs(speed.getAttributeValue() - .125 * (heavy ? .625 : 1)) < 1e-7, "equipment preserved");
            if (heavy) check(
                !speed.getModifier(RoyalCrush.WEIGHT)
                    .isSaved(),
                "the pressure is temporary");
            if (t >= 14 && t < 17) check(player.posY == 44, "allow movement to report the descent");
            if (t == 17) check(player.posY == 42.75, "a stalled descent triggers the server correction");
            if (t >= 19) check(player.motionY == 0 && player.fallDistance == 0, "no jump or second fall hit");
            if (t >= 29) check(player.posY == 40, "crush stops at the floor");
            check(damage() == (t < 30 ? 0 : t < 58 ? 52 : 74), "peak height paid once per beat " + t);
            check(king.getSkillId() == (t < end ? 1 : 0), "crush recovery " + t);
        }
        check(!king.isExposed() && field(0) == null, "successful crush releases the field");
    }

    private void escapeCrush() throws Exception {
        cast(1);
        for (int t = 1; t <= 72; t++) {
            if (t >= 10 && t <= 30) player.setPosition(player.posX + .165, 40, 0);
            if (t > 42 && t <= 50) player.setPosition(player.posX - .165, 40, 0);
            tick();
            if (t == 14 || t == 42) check(weighted(player), "both warnings threaten the runner");
            if (t == 29 || t == 50) check(!weighted(player), "crossing the edge releases pressure immediately");
        }
        check(damage() == 0 && king.isExposed(), "a runner can evade both contacts and counter");
    }

    private void crushStride() throws Exception {
        cast(1);
        for (int t = 1; t < 14; t++) tick();
        for (int age = 0; age <= 16; age++) {
            double x = 10 + .125 * age, y = Math.max(40, 45 - .62 * age);
            player.setPosition(x, y, 0);
            player.motionX = .125;
            player.fallDistance = .62F;
            tick();
            check(player.posX == x && player.motionX == .125 && player.posY == y, "accept normal steering and descent");
            check(!player.velocityChanged && player.fallDistance == 0, "no lateral velocity packet or fall buildup");
        }
        check(damage() == 52 && !weighted(player), "normal descent still pays its starting height once");
    }

    private void crushReentry() throws Exception {
        cast(1);
        for (int t = 1; t <= 30; t++) {
            if (t == 14) player.setPosition(10, 45, 0);
            if (t == 15 || t == 16) set(world, "wall", t == 15);
            if (t == 17) player.setPosition(14, 43, 0);
            if (t == 18) player.setPosition(10, 40, 0);
            tick();
            if (t >= 14 && t <= 18) check(weighted(player) == (t % 2 == 0), "cover and exit both shed weight");
        }
        check(damage() == 22, "re-entry starts with a fresh height");
    }

    private void crushAudience() throws Exception {
        cast(1);
        for (int i = 0; i < 14; i++) tick();
        check(weighted(player), "weight begins at the cue");
        set(world, "wall", true);
        tick();
        check(!weighted(player), "cover interrupts the load");
        set(world, "wall", false);
        tick();
        check(weighted(player), "visible re-entry resumes pressure");
        world.loadedEntityList.remove(player);
        world.playerEntities.remove(player);
        EntityPlayer replacement = join();
        set(Entity.class, replacement, "entityUniqueID", player.getUniqueID());
        for (int t = 17; t <= 30; t++) {
            tick();
            check(!weighted(player) && !weighted(replacement), "the old session cannot pass on a warning");
        }
        check(damage() == 0 && (float) get(replacement, "damage") == 0, "no hidden impact for a reconnect");
    }

    private void crushSupport() throws Exception {
        set(world, "eastBlocked", true);
        player.setPosition(5.5, 49, .5);
        cast(1);
        for (int i = 0; i < 30; i++) {
            tick();
            check(player.posY >= 47, "do not press through an elevated support");
        }
        check(player.posY == 47 && damage() == 34, "only the two blocks above the support count");
    }

    private void crushEdge() throws Exception {
        // Use a vanilla collision provider to model a slab under only the outer .05 blocks of a foot.
        EntityBoat support = new EntityBoat(world);
        support.boundingBox.setBounds(10.25, 40, -.5, 11.25, 40.5, .5);
        world.loadedEntityList.add(support);
        player.setPosition(10, 41.5, 0);
        cast(1);
        for (int t = 1; t <= 30; t++) {
            tick();
            check(player.posY >= 40.5, "a partial support must stop the whole body");
        }
        check(player.posY == 40.5 && damage() == 28, "height measured from the nearest support under either foot");
    }

    private void interruptCrush() throws Exception {
        for (int i = 0; i < 6; i++) {
            cast(1);
            for (int t = 0; t < 14; t++) tick();
            check(weighted(player), "pressure active before interruption " + i);
            if (i == 0) check(king.pullBySingularity(), "1017 interrupts the load");
            else if (i == 1) king.readEntityFromNBT(save());
            else if (i == 2 || i == 3) {
                if (i == 2) player.dimension++;
                else player.isDead = true;
                tick();
                check(!weighted(player), "death or transfer clears a live player's modifier");
                player.dimension = king.dimension;
                player.isDead = false;
                king.readEntityFromNBT(save());
            } else if (i == 4) king.setHealth(0);
            else king.setDead();
            check(!weighted(player) && king.getSkillId() == 0 && damage() == 0, "clean pressure cancellation " + i);
            if (i == 4) for (int t = 0; t < 60; t++) tick();
        }
    }

    private void silence(int phase) throws Exception {
        EntityPlayer quiet = join(), sneak = join(), swing = join(), escaping = join();
        sneak.setSneaking(true);
        cast(2);
        EntityPlayer late = join();
        int end = phase == 1 ? 50 : 74;
        for (int t = 1; t <= end; t++) {
            CombatGeometry g = field(0);
            boolean inner = phase >= 2 && t > 36;
            check(g.inner == (inner ? 0 : 9) && g.radius == (inner ? 11 : 25), "silence warning " + t);
            if (t == 23) {
                quiet.setPosition(11, 40, 0);
                quiet.isSwingInProgress = true;
            }
            if (t == 24) {
                quiet.swingProgressInt++;
                player.setPosition(10.2, 40, 0);
                late.setPosition(10.2, 40, 0);
                escaping.setPosition(10.2, 40, 0);
            }
            if (t == 35) swing.isSwingInProgress = true;
            if (t == 36) {
                escaping.setPosition(2, 40, 0);
                player.motionX = player.motionZ = .3;
            }
            if (inner && t == 37) {
                player.setPosition(2, 40, 0);
                swing.setPosition(2, 40, 0);
                swing.isSwingInProgress = false;
            }
            if (inner && t == 48) {
                player.setPosition(2, 40.42, 0);
                player.motionY = .42;
            }
            sneak.setPosition(sneak.posX + .065, 40, 0);
            tick();
            check(king.getSkillId() == (t == end ? 0 : 2), "silence recovery " + t);
            check(damage() == (t < 36 ? 0 : t < 60 ? 22 : 44), "step and jump heard on separate beats " + t);
            check((float) get(swing, "damage") == (t < 36 ? 0 : 22), "last-tick swing charged once");
            if (t == 36) check(player.motionX == 0 && player.motionZ == 0 && player.velocityChanged, "arrest drift");
            if (t == 60) check(player.motionY < 0 && player.posY == 40.42, "press by velocity only");
        }
        check((int) get(player, "effects") == (phase == 1 ? 2 : 4), "weakness and slowness per breach");
        for (EntityPlayer p : new EntityPlayer[] { quiet, sneak, escaping, late })
            check((float) get(p, "damage") == 0 && (int) get(p, "effects") == 0, "no silent or unwarned hit");
    }

    private void escapeSilence() throws Exception {
        cast(2);
        for (int t = 1; t <= 50; t++) {
            if (t == 24) player.isSwingInProgress = true;
            if (t == 36) set(world, "wall", true);
            tick();
        }
        check(damage() == 0 && king.isExposed(), "cover before closing the palm breaks the verdict");
    }

    private void interruptSilence() throws Exception {
        cast(2);
        for (int t = 1; t <= 25; t++) {
            if (t == 24) player.setPosition(10.2, 40, 0);
            tick();
        }
        check(king.pullBySingularity(), "interrupt the listening king");
        check(((Map<?, ?>) get(king, "listening")).isEmpty() && damage() == 0, "interruption drops all breaches");
    }

    private void slide(int direction) throws Exception {
        cast(5);
        set(king, "pullDirection", direction);
        double dx = direction == 2 ? -1 : direction == 3 ? 1 : 0;
        double dy = direction == 1 ? 1 : 0;
        double dz = direction == 4 ? -1 : direction == 5 ? 1 : 0;
        double previous = 0;
        for (int t = 1; t <= 21; t++) {
            if (t == 16) {
                player.setPosition(player.posX + (dx == 0 ? .2 : 0), player.posY, player.posZ + (dx == 0 ? 0 : .2));
                double projected = (player.posX - 10) * dx + (player.posY - 40) * dy + player.posZ * dz;
                check(projected == previous, "strafing must not reset the first slide step");
            }
            tick();
            double distance = (player.posX - 10) * dx + (player.posY - 40) * dy + player.posZ * dz;
            if (t <= 14) check(distance == 0, "no instant displacement");
            else if (t <= 20) check(distance > previous && distance - previous < 2.5, "one traction step");
            if (t >= 16) check(Math.abs((dx == 0 ? player.posX - 10 : player.posZ) - .2) < .001, "retain strafe");
            previous = distance;
        }
        check(Math.abs(previous - 10) < .001 && damage() == 20, "ten-block limit in direction " + direction);
    }

    private void slideWall() throws Exception {
        cast(5);
        set(king, "pullDirection", 2);
        for (int t = 1; t <= 38; t++) {
            if (t == 15) set(world, "wall", true);
            tick();
            check(damage() == (t < 14 ? 0 : t < 19 ? 20 : 62), "one clipped wall impact " + t);
        }
        check(Math.abs(player.boundingBox.minX - 1) < .001 && king.getSkillId() == 0, "stop flush with wall");
    }

    private void interruptSlide() throws Exception {
        cast(5);
        set(king, "pullDirection", 3);
        for (int t = 1; t <= 16; t++) tick();
        double x = player.posX;
        check(x > 10 && king.pullBySingularity(), "stop an active slide");
        for (int t = 0; t < 6; t++) tick();
        check(player.posX == x && damage() == 20, "no delayed collision or displacement after 1017");
    }

    private void traditional(int phase, int id) throws Exception {
        if (id == 4) player.setPosition(1, 40, 0);
        cast(id);
        int first = id == 4 ? 24 : 14;
        int end = id == 5 ? 44 : first + 24;
        for (int t = 1; t <= end; t++) {
            if (t == first + 7) {
                check(damage() > 0, "first hit " + id);
                player.setPosition(id == 4 ? 6 : 15, 40, 0);
            }
            float old = damage();
            tick();
            boolean hit = t == first || (phase == 4 || id != 4) && t == first + 24;
            check((damage() > old) == hit, "gravity phase " + phase + " skill " + id + " tick " + t);
            check(king.getSkillId() == (t == end ? 0 : id), "gravity recovery");
        }
    }

    /** Only a warned lift acquires a target. Its press consumes that grip, never another spatial query. */
    private void throne(boolean dodge) throws Exception {
        int[] contacts = { 22, 54, 70, 102 };
        cast(8);
        int beat = 0;
        float total = 0;
        for (int t = 1; t <= 114; t++) {
            boolean second = t > 54;
            int age = t - (second ? 70 : 22);
            CombatGeometry disk = field(0);
            check(
                disk.shape == CombatGeometry.POINT && disk.x == 10
                    && disk.z == 0
                    && disk.radius == (second ? 4.75 : 4.25)
                    && field(1) == null,
                "one fixed throne disk at " + t);
            if (dodge) {
                // Escape at a legal sprint and walk back inside before each press.
                double goal = age <= 0 ? 15 : 12.5;
                player.setPosition(player.posX + Math.max(-.25, Math.min(.25, goal - player.posX)), 40, 0);
            } else if (age == 13) {
                player.setPosition(11, 40, 1);
                player.motionY = .2;
                player.capabilities.allowFlying = player.capabilities.isFlying = true;
            }
            if (t == 23 || t == 55) set(world, "wall", t == 23);
            if (t == 54) check(!king.canEntityBeSeen(player), "press behind solid cover");
            if (!dodge && t == 86) player.setPosition(31, 40, 0);
            if (!dodge && t == 102)
                check(!disk.contains(player.posX, player.posY, player.posZ), "in-court blink beyond the disk");
            double before = player.posY;
            tick();
            if (beat < contacts.length && t == contacts[beat]) {
                boolean lift = (beat & 1) == 0;
                check(RoyalGravity.contact(beat) == t && EntitySilentKing.royalImpact(8, beat) == t, "gravity clock");
                check(RoyalSkillVisual.poseTime(8, t) == (lift ? 24 : 48), "gravity contact pose");
                if (dodge) check(disk.contains(player.posX, 40, 0) != lift, "evade lift, re-enter for press");
                else total += lift ? 28 : 22;
                beat++;
            }
            check(damage() == total, "one hit per gravity contact " + t);
            check(grips() == (!dodge && age >= 0 && age < 32 ? 1 : 0), "grip lifetime at " + t);
            if (t < 114) check(king.getSkillId() == 8 && king.getSkillTicks() == t, "full gravity recovery");
            if (age >= 0 && age <= 32) {
                double height = dodge ? 0 : RoyalGravity.lift(age, second);
                check(Math.abs(player.posY - 40 - height) < .001 && player.fallDistance == 0, "safe lift at " + t);
                if (dodge) continue;
                if (age > 0 && age <= 10) check(player.posY > before, "continuous lift");
                if (age >= 10 && age <= 24)
                    check(Math.abs(height - (second ? 4.8 : 3.6)) < .001, "sustained gravity apex");
                if (age > 24) check(player.posY < before, "continuous descent");
                check(
                    player.posX == (t < 86 ? 10 : 31) && player.posZ == 0 && player.motionY == 0,
                    "hold at the captured column until an in-court blink");
                check(!player.capabilities.isFlying && !player.capabilities.allowFlying, "no flight during capture");
            }
        }
        check(king.getSkillId() == 0 && field(0) == null && king.isExposed() == dodge, "throne ends at 114");
    }

    private void throneCeiling() throws Exception {
        set(world, "eastBlocked", true);
        player.setPosition(5.5, 40, .5);
        cast(8);
        for (int t = 1; t <= 102; t++) {
            tick();
            check(player.boundingBox.maxY <= 46.0001 && player.posY >= 39.9999, "no floor or ceiling penetration");
            if (t == 80) check(Math.abs(player.boundingBox.maxY - 46) < .001, "second lift clips at stone ceiling");
        }
        check(damage() == 100 && player.fallDistance == 0 && player.posY == 40, "no secondary fall damage");
    }

    private void throneAudience() throws Exception {
        EntityPlayer leaving = join();
        leaving.setPosition(8, 40, 0);
        cast(8);
        EntityPlayer late = join();
        late.setPosition(12, 40, 0);
        EntityPlayer reconnect = null;
        for (int t = 1; t <= 102; t++) {
            if (t == 33) {
                check(grips() == 2, "two simultaneous captures");
                player.setPosition(200, 40, 0);
                world.playerEntities.removeIf(p -> p == leaving);
                world.loadedEntityList.removeIf(p -> p == leaving);
                reconnect = join();
                set(Entity.class, reconnect, "entityUniqueID", leaving.getUniqueID());
            }
            tick();
            if (t >= 33) check(player.posX == 200 && damage() == 28, "departed player stays released");
            if (t == 33) check(grips() == 0, "drop both departed grips even if another player remains");
            float expected = t < 70 ? 0 : t < 102 ? 28 : 50;
            check((float) get(late, "damage") == expected, "late arrival only receives the second pair");
            if (reconnect != null)
                check((float) get(reconnect, "damage") == expected, "same UUID must not inherit a grip");
            if (t == 80) check(Math.abs(late.posY - 44.8) < .001, "late arrival caught by visible warning");
        }
        check((float) get(leaving, "damage") == 28 && grips() == 0, "disconnected player never pressed");
    }

    private void throneInterrupts() throws Exception {
        for (int i = 0; i < 4; i++) {
            cast(8);
            for (int t = 1; t <= 32; t++) tick();
            check(Math.abs(player.posY - 43.6) < .001, "caught before interruption");
            player.fallDistance = 4;
            if (i == 0) check(king.pullBySingularity(), "interrupt gravity with singularity");
            else if (i == 1) king.readEntityFromNBT(save());
            else if (i == 2) king.setHealth(0);
            else king.setDead();
            check(king.getSkillId() == 0 && field(0) == null && grips() == 0, "no stale gravity grip or warning");
            check(player.posY == 40 && player.fallDistance == 0 && damage() == 28 * (i + 1), "safe release " + i);
            if (i == 2) {
                check(king.getCombatPhase() == 4, "phase change interrupts gravity");
                for (int t = 0; t < 60; t++) tick();
            }
        }
    }

    private void gravityWire() throws Exception {
        EntityPlayerMP observer = (EntityPlayerMP) join();
        player.setEntityId(king.getEntityId() + 1);
        CombatEffects.GravitySignal read = new CombatEffects.GravitySignal();
        ByteBuf bytes = Unpooled.buffer();
        try {
            for (int sequence : new int[] { 0, 8, 31999968, 31999976 }) {
                for (boolean caught : new boolean[] { true, false }) {
                    new CombatEffects.GravitySignal(observer, king, player, sequence, caught).toBytes(bytes.clear());
                    check(bytes.readableBytes() == 65, "fixed gravity frame");
                    read.fromBytes(bytes.duplicate());
                    check(
                        read.valid && read.caught == caught
                            && read.sequence == sequence
                            && read.dimension == observer.dimension
                            && read.entity == king.getEntityId()
                            && read.target == player.getEntityId()
                            && read.recipient.equals(observer.getUniqueID())
                            && read.source.equals(king.getUniqueID())
                            && read.victim.equals(player.getUniqueID()),
                        "independent observer, caster and captive identities");
                }
            }
            for (int length = 0; length < 65; length++) {
                read.fromBytes(bytes.slice(0, length));
                check(!read.valid, "reject truncated gravity edge");
            }
            read.fromBytes(
                bytes.writeByte(0)
                    .duplicate());
            check(!read.valid, "reject oversized gravity edge");
            read.fromBytes(
                bytes.setByte(64, 2)
                    .slice(0, 65));
            check(!read.valid, "reject unknown gravity edge");
            for (int low = 0; low < 32; low++) {
                new CombatEffects.GravitySignal(observer, king, player, 32 + low, true).toBytes(bytes.clear());
                read.fromBytes(bytes);
                check(read.valid == (low == 0 || low == 8), "only lift slots can bind " + low);
            }
            for (int sequence : new int[] { -32, 32000000 }) {
                new CombatEffects.GravitySignal(observer, king, player, sequence, true).toBytes(bytes.clear());
                read.fromBytes(bytes);
                check(!read.valid, "reject non-capture sequence " + sequence);
            }
            player.setEntityId(king.getEntityId());
            new CombatEffects.GravitySignal(observer, king, player, 32, true).toBytes(bytes.clear());
            read.fromBytes(bytes);
            check(!read.valid, "caster cannot capture itself");
        } finally {
            bytes.release();
        }
    }

    private void verdictMarks() throws Exception {
        EntityPlayer[] marked = { join(), join(), join(), join(), join() };
        cast(10);
        for (int t = 1; t <= 92; t++) {
            if (t >= 28 && (t - 28) % 16 == 0) {
                int beat = (t - 28) / 16;
                double angle = Math.PI / 4 + beat * Math.PI / 6;
                double radius = (beat & 1) == 0 ? 5.85 : 4.15;
                double safeX = 10 + radius * Math.cos(angle), safeZ = radius * Math.sin(angle);
                for (int i = 0; i < marked.length; i++) {
                    if (beat < i || beat == 4) marked[i].setPosition(10, 40, 0);
                    else marked[i].setPosition(safeX, 40, safeZ);
                }
                if (beat == 4) {
                    player.setPosition(safeX, 40, safeZ);
                    player.velocityChanged = false;
                }
            }
            tick();
        }
        check(damage() == 192 && !player.velocityChanged, "last refuge clears four seals without a final blow");
        for (int i = 0; i < marked.length; i++) {
            EntityPlayer p = marked[i];
            check((float) get(p, "damage") == 48 * i + 72, "no extra damage per seal or overlapping shape");
            check(p.motionX > 0 && p.motionY < 0, "final sentence drives down and out");
            if (i > 0) check(
                p.motionX > marked[i - 1].motionX && p.motionY < marked[i - 1].motionY,
                "each of the four seals increases force");
        }
        check(((Map<?, ?>) get(king, "seals")).isEmpty(), "all seals expire on final contact");
    }

    private void interruptVerdict() throws Exception {
        cast(10);
        for (int t = 1; t <= 44; t++) tick();
        check((int) ((Map<?, ?>) get(king, "seals")).get(player) == 2, "two stamps in spite of overlapping shapes");
        check(king.pullBySingularity() && ((Map<?, ?>) get(king, "seals")).isEmpty(), "interrupt clears stamps");
    }

    private void edictWalls() throws Exception {
        EntityPlayer right = join(), centre = join();
        cast(9);
        for (int t = 1; t <= 61; t++) {
            double gap = (field(0).z + field(1).z) * .5;
            player.setPosition(10, 40, gap - 1.5);
            right.setPosition(10, 40, gap + 1.5);
            centre.setPosition(10, 40, gap);
            player.motionX = right.motionX = .12;
            tick();
            if (t == 19 || t == 33 || t == 47) {
                check(player.motionZ < 0 && right.motionZ > 0 && right.motionZ < .2, "each wall yields a short shove");
                check(player.motionY == 0 && right.motionY == 0, "keep footing between walls");
            }
        }
        check(player.motionX == .12 && right.motionX == .12, "retain motion parallel to wall");
        check(player.motionZ == 0 && right.motionZ == 0, "last wall stops normal drift");
        check(damage() == 104 && (float) get(right, "damage") == 104, "each wall resolves once");
        check((float) get(centre, "damage") == 0 && !centre.velocityChanged, "open aisle is walkable");
    }

    /** A legal sprint between successive pockets must suffice without teleporting or jumping. */
    private void royal(int id, boolean dodge) throws Exception {
        cast(id);
        int[] ticks = id == 9 ? new int[] { 19, 33, 47, 61 } : new int[] { 28, 44, 60, 76, 92 };
        int slots = id == 9 ? 2 : 4;
        float total = 0;
        int time = 0;
        for (int beat = 0; beat < ticks.length; beat++) {
            boolean even = (beat & 1) == 0;
            CombatGeometry locked = field(0);
            double x = 10, z = 0;
            if (id == 9) {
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
                if (!dodge && step == steps) total += id == 9 ? 26 : beat == 4 ? 72 : 48;
                tick();
                check(damage() == total, "one strike per warned beat " + id + "/" + time);
            }
            int pose = id == 9 ? even ? 32 : 52 : 42 + Math.min(beat, 6 - beat) * 16;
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

    private EntityPlayer join() throws Exception {
        EntityPlayer late = allocate(player.getClass());
        invoke(late, "init", new Class<?>[] { EchoSquadArena.class }, world);
        initSpeed(late);
        set(Entity.class, late, "entityUniqueID", UUID.randomUUID());
        late.setPosition(10, 40, 0);
        world.loadedEntityList.add(late);
        return late;
    }

    private void audience() throws Exception {
        cast(10);
        EntityPlayer late = join();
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

    private float meleeLoss(EntityPlayer attacker) {
        float before = king.getHealth();
        king.hurtResistantTime = 0;
        check(
            king.attackEntityFrom(
                DamageSource.causePlayerDamage(attacker)
                    .setDamageBypassesArmor(),
                10),
            "melee");
        return before - king.getHealth();
    }

    private void singularity() throws Exception {
        player.inventory = new net.minecraft.entity.player.InventoryPlayer(player);
        check(!king.pullBySingularity() && !king.isEnraged(), "no interrupt while idle");
        check(meleeLoss(player) == 10, "base damage");
        king.chargedSingularityHit();
        for (int tick = 0; tick <= 2400; tick++) {
            if (tick == 599 || tick == 600 || tick == 1199 || tick == 2399) king.readEntityFromNBT(save());
            boolean immune = tick >= 600 && tick < 1200;
            check(king.isSingularityExposed() == (tick < 2400), "singularity HUD " + tick);
            if (tick == 0 || tick == 2399 || tick == 2400)
                check(meleeLoss(player) == (tick < 2400 ? 15 : 10), "50% vulnerability window");
            if (tick <= 1200) check(king.isPullImmune() == immune, "pull HUD " + tick);
            if (tick == 0 || tick == 19 || tick == 599 || tick == 600 || tick == 1199 || tick == 1200) {
                if (king.getSkillId() == 0) cast(10);
                check(king.pullBySingularity() != immune && king.isEnraged(), "interrupt cycle " + tick);
                check((field(3) != null) == immune, "immune cast remains intact");
            }
            invoke(king, "tickSingularity", NO_ARGS);
        }
        king.chargedSingularityHit();
        invoke(king, "tickSingularity", NO_ARGS);
        king.chargedSingularityHit();
        EntityPlayer teammate = join();
        teammate.inventory = new net.minecraft.entity.player.InventoryPlayer(teammate);
        check(
            save().getInteger("singularityWindow") == 2400 && meleeLoss(player) == 15 && meleeLoss(teammate) == 15,
            "refresh party vulnerability without stacking");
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

    private void domain() throws Exception {
        EntityPlayer outside = join(), rim = join();
        player.setPosition(1, 40, 0);
        rim.setPosition(2, 40, 0);
        outside.setPosition(13.01, 40, 0);
        cast(4);
        for (int t = 1; t <= 48; t++) {
            if (t == 25) player.setPosition(6, 40, 0);
            if (t == 4 || t == 28) set(world, "wall", true);
            if (t == 5 || t == 29) set(world, "wall", false);
            player.motionX = rim.motionX = 0;
            player.velocityChanged = rim.velocityChanged = false;
            tick();
            boolean outward = t == 8 || t == 12 || t == 16 || t == 24;
            boolean inward = t == 32 || t == 36 || t == 40 || t == 48;
            check((player.motionX > 0) == outward && (player.motionX < 0) == inward, "domain force " + t);
            check(player.posX == (t < 25 ? 1 : 6) && !outside.velocityChanged, "velocity only within the field");
            if (t >= 25) check(!rim.velocityChanged, "stop at inner edge");
            if (t == 48) check(player.motionX < -.8, "closing hand pulls harder than its wind-up");
            check(damage() == (t < 24 ? 0 : t < 48 ? 24 : 48), "domain damage clock");
        }
        check((float) get(rim, "damage") == 48 && (float) get(outside, "damage") == 0, "both inclusive edges");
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

    private void fixedThrone() throws Exception {
        world.spawnEntityInWorld(king);
        king.setPosition(-2, 40, 1);
        set(king, "nextSkill", 16);
        for (int i = 0; i < 16; i++) {
            tick();
            check(king.posX == -4 && king.posY == 40 && king.posZ == 0, "restore throne and hold before verdict");
        }
        check(king.getSkillId() == EntitySilentKing.SKILL_VERDICT, "cast from the throne");

        EntityResidualOathguard guard = new EntityResidualOathguard(world);
        guard.initialize("court", 0, 1, 40, 0);
        guard.motionX = .25;
        world.spawnEntityInWorld(guard);
        player.setPosition(3, 40, 0);
        EntityWeaponSingularity node = new EntityWeaponSingularity(world, 0, 41, 0, null, true);
        node.onUpdate();
        check(king.isEnraged() && king.getSkillId() == 0, "1017 interrupts the stationary king");
        check(king.motionX == 0 && king.motionY == 0 && king.motionZ == 0, "1017 leaves the throne anchored");
        check(guard.motionX == .25 && guard.motionY == 0 && guard.motionZ == 0, "1017 preserves guard movement");
        check(player.motionX < 0, "1017 still pulls nearby players");
    }
}
