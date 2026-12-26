// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.construct;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.nested;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.ai.attributes.AttributeModifier;
import net.minecraft.entity.ai.attributes.IAttributeInstance;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S1BPacketEntityAttach;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.util.DamageSource;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ArenaFlight;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.mojang.authlib.GameProfile;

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
        for (int direction = 2; direction <= 5; direction++) new SilentKingSkillContracts(1).slideEdge(direction);
        new SilentKingSkillContracts(1).slideUp(false);
        new SilentKingSkillContracts(1).slideUp(true);
        new SilentKingSkillContracts(1).slideDeparture(false);
        new SilentKingSkillContracts(1).slideDeparture(true);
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
        new SilentKingSkillContracts(2).thronePlatforms();
        new SilentKingSkillContracts(4).landingGrace();
        new SilentKingSkillContracts(4).throneAudience();
        new SilentKingSkillContracts(3).throneInterrupts();
        new SilentKingSkillContracts(2).staleGrip(false);
        new SilentKingSkillContracts(2).staleGrip(true);
        new SilentKingSkillContracts(2).closedSession();
        new SilentKingSkillContracts(2).gravityWire();
        new SilentKingSkillContracts(4).gravityForecasts();
        new SilentKingSkillContracts(3).edictWalls();
        new SilentKingSkillContracts(4).verdictMarks();
        new SilentKingSkillContracts(4).verdictCeiling();
        new SilentKingSkillContracts(4).verdictAudience();
        new SilentKingSkillContracts(4).interruptVerdict();
        for (int id : new int[] { 8, 10 }) {
            new SilentKingSkillContracts(4).rider(id);
            new SilentKingSkillContracts(4).rescue(id);
            new SilentKingSkillContracts(4).deckBlink(id);
            new SilentKingSkillContracts(4).deckRescue(id);
            new SilentKingSkillContracts(4).reloadBeforeImpact(id);
        }
        new SilentKingSkillContracts(4).escapeVerdict();
        new SilentKingSkillContracts(3).edict(false);
        new SilentKingSkillContracts(3).edict(true);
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
            for (int i = 0; i < RoyalGravity.VERDICT_END + 120 && before == king.getSkillAnnouncementSerial(); i++) {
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

    private void slideEdge(int direction) throws Exception {
        deck(40);
        int dx = direction == 2 ? -1 : direction == 3 ? 1 : 0;
        int dz = direction == 4 ? -1 : direction == 5 ? 1 : 0;
        player.setPosition(dx < 0 ? 5.5 : dx > 0 ? 40.5 : 20.5, 40, dz == 0 ? .5 : dz * 30.5);
        cast(5);
        set(king, "pullDirection", direction);
        for (int t = 1; t <= 20; t++) {
            tick();
            BattleRounds.finish(world);
            check(king.inBattlefield(player) && king.battleRound() == 0, "forced step stays inside " + direction);
        }
        check(
            damage() == 20 && !king.battlefieldContains(player.posX + dx * .01, 40, player.posZ + dz * .01),
            "an open edge stops the slide without wall damage " + direction);
        player.setPosition(player.posX + dx * .25, 40, player.posZ + dz * .25);
        BattleRounds.finish(world);
        check(king.battleRound() == 1 && king.awaitingChallenge(), "walking out still ends the battle");
    }

    private void slideUp(boolean ceiling) throws Exception {
        set(world, "pit", ceiling);
        set(world, "eastBlocked", ceiling);
        int floor = ceiling ? 37 : 40;
        deck(floor);
        player.setPosition(5.5, floor, .5);
        cast(5);
        set(king, "pullDirection", 1);
        double velocity = 0;
        for (int t = 1; t <= 38; t++) {
            if (t > 20) {
                velocity = (velocity - .08) * .98;
                player.setPosition(player.posX, Math.max(floor, player.posY + velocity), player.posZ);
            }
            tick();
            BattleRounds.finish(world);
            check(king.inBattlefield(player) && king.battleRound() == 0, "the last victim stays in play " + t);
            if (t == 20) check(
                Math.abs(player.posY - (ceiling ? 44.2 : 50)) < .001 && damage() == (ceiling ? 62 : 20),
                "keep the full lift or hit the real ceiling once");
        }
        check(player.posY == floor, "ordinary gravity finishes the sweep");
        player.setPosition(player.posX, floor + 6, player.posZ);
        check(!king.inBattlefield(player), "returning to deck height retires the lift");
    }

    private void slideDeparture(boolean leave) throws Exception {
        deck(40);
        player.setPosition(20.5, 40, .5);
        cast(5);
        set(king, "pullDirection", 1);
        for (int t = 1; t <= 18; t++) {
            tick();
            BattleRounds.finish(world);
        }
        check(player.posY > 47 && king.pullBySingularity(), "interrupt while above the ordinary deck");
        BattleRounds.finish(world);
        check(king.battleRound() == 0, "interrupting a lift must allow the natural descent");
        if (leave) {
            player.setPosition(1.5, player.posY, player.posZ);
            BattleRounds.finish(world);
        } else for (int t = 0; t < 25 && king.battleRound() == 0; t++) {
            tick();
            BattleRounds.finish(world);
        }
        check(king.battleRound() == 1, leave ? "leaving in midair is immediate" : "hovering cannot extend a lift");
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
        cast(8);
        CombatGeometry disk = field(0);
        check(
            disk.shape == CombatGeometry.POINT && disk.x == 10
                && disk.z == 0
                && disk.radius == 4.25
                && field(1) == null,
            "one fixed throne disk");
        for (int t = 1; t <= 156; t++) {
            int age = t - 40;
            if (dodge) {
                // Sprint clear, then walk back inside before the press.
                double goal = age <= 0 ? 15 : 12.5;
                player.setPosition(player.posX + Math.max(-.25, Math.min(.25, goal - player.posX)), 40, 0);
            } else if (t == 53) {
                player.setPosition(11, 40, 1);
                player.motionY = .2;
                player.capabilities.allowFlying = player.capabilities.isFlying = true;
            }
            if (t == 41 || t == 89) set(world, "wall", t == 41);
            if (t == 88) check(!king.canEntityBeSeen(player), "press behind solid cover");
            if (!dodge && t == 82) player.setPosition(31, player.posY, 0);
            if (!dodge && t == 88)
                check(!disk.contains(player.posX, player.posY, player.posZ), "in-court blink beyond the disk");
            double before = player.posY;
            tick();
            if (t == 40 || t == 88) {
                int beat = t == 40 ? 0 : 1;
                check(RoyalGravity.contact(beat) == t && EntitySilentKing.royalImpact(8, beat) == t, "gravity clock");
                check(RoyalSkillVisual.poseTime(8, t) == (beat == 0 ? 24 : 48), "gravity contact pose");
                if (dodge) check(disk.contains(player.posX, 40, 0) == (beat == 1), "evade lift, re-enter for press");
            }
            check(damage() == (dodge || t < 40 ? 0 : t < 88 ? 24 : 44), "one hit per gravity contact " + t);
            check(grips() == (!dodge && t >= 40 && t < 88 ? 1 : 0), "grip lifetime at " + t);
            check(
                (boolean) invoke(king, "protectedLanding", new Class<?>[] { EntityPlayer.class }, player)
                    == (!dodge && t >= 88 && t < 124),
                "landing protection " + t);
            if (t < 156) check(king.getSkillId() == 8 && king.getSkillTicks() == t, "full gravity recovery");
            if (age >= 0 && age <= 48) {
                double height = dodge ? 0 : RoyalGravity.lift(age);
                check(Math.abs(player.posY - 40 - height) < .001 && player.fallDistance == 0, "safe lift at " + t);
                if (dodge) continue;
                if (age > 0 && age <= 10) check(player.posY > before, "continuous lift");
                if (age >= 10 && age <= 40) check(height == 7.5, "sustained gravity apex");
                if (age > 40) check(player.posY < before, "continuous descent");
                check(
                    player.posX == (t < 82 ? 10 : 31) && player.posZ == 0 && player.motionY == 0,
                    "hold at the captured column until an in-court blink");
                check(!player.capabilities.isFlying && !player.capabilities.allowFlying, "no flight during capture");
            }
        }
        check(king.getSkillId() == 0 && field(0) == null && king.isExposed() == dodge, "throne ends at 156");
    }

    private void deck(int y) {
        ForgottenLakeEncounterData.get(world)
            .registerLayout("court", 4);
        king.initialize("court", -1, 34.5, y, .5);
        king.setHomeYaw(90);
        world.spawnEntityInWorld(king);
        check(
            king.hasBattlefield() && king.battlefieldRadius() == 0
                && king.battlefieldContains(2.5, y, .5)
                && !king.battlefieldContains(1.5, y, .5),
            "V4 court uses the real west edge, not the legacy sphere");
    }

    private void thronePlatforms() throws Exception {
        set(world, "pit", true); // x >= 3 opens three blocks below the adjacent walkway.
        deck(37);
        player.setPosition(3.5, 37, .5);
        EntityPlayer above = join(), flying = join();
        above.setPosition(2.5, 40, .5);
        flying.setPosition(4.5, 40, .5);
        flying.capabilities.allowFlying = flying.capabilities.isFlying = true;
        cast(8);
        check(
            king.inBattlefield(above) && king.canEntityBeSeen(above) && field(0).contains(2.5, 40, .5),
            "the raised walkway is visible inside the warning disk");
        for (int t = 1; t <= 88; t++) {
            tick();
            if (t == 40) check(
                grips() == 2 && !flying.capabilities.isFlying && !flying.capabilities.allowFlying,
                "catch the airborne player in the open column");
            check((float) get(above, "damage") == 0 && above.posY == 40, "no catch through a solid walkway");
        }
        check(
            damage() == 44 && (float) get(flying, "damage") == 44 && flying.posY == 37,
            "both open-column victims land on the real floor");
    }

    private void deckBlink(int id) throws Exception {
        deck(40);
        player.setPosition(20.5, 40, .5);
        cast(id);
        int apex = id == 8 ? 50 : 166, release = id == 8 ? 88 : 220;
        for (int t = 1; t <= release; t++) {
            tick();
            if (t == apex) {
                check(!king.battlefieldContains(player.posX, player.posY, player.posZ), "above the ordinary deck");
                player.setPosition(9.5, player.posY, .5);
                check(king.inBattlefield(player), "a horizontal blink still occupies the court before the next tick");
            }
            BattleRounds.finish(world);
            check(king.battleRound() == 0 && !king.awaitingChallenge(), "do not reset the last suspended player");
            if (t >= apex) check(player.posX == 9.5 && grips() == (t < release ? 1 : 0), "re-anchor only once");
        }
        check(player.posY == 40 && damage() == (id == 8 ? 44 : 86), "keep the original press outside its disk");
    }

    private void deckRescue(int id) throws Exception {
        deck(40);
        EntityPlayer edge = join(), lower = join(), transfer = join(), centre = join();
        for (EntityPlayer p : new EntityPlayer[] { player, edge, lower, transfer, centre }) p.setPosition(2.5, 40, .5);
        cast(id);
        int apex = id == 8 ? 50 : 166;
        for (int t = 1; t <= apex; t++) tick();
        check(grips() == 5, "all five targets start in the same legal column");
        double height = player.posY;
        set(world, "pit", true);
        lower.setPosition(3.5, 37, .5);
        lower.capabilities.allowFlying = lower.capabilities.isFlying = true;
        edge.setPosition(1.5, height, .5);
        transfer.dimension++;
        player.setPosition(2.5, 40, 11.5);
        centre.setPosition(2.5, 40, .5);
        check(
            !king.inBattlefield(edge) && !king.inBattlefield(lower) && !king.inBattlefield(transfer),
            "a nearby stair, a lower floor and another dimension cannot inherit the height exception");
        for (int t = apex + 1; t <= (id == 8 ? 88 : 220); t++) {
            tick();
            BattleRounds.finish(world);
            check(king.battleRound() == 0 && king.getSkillId() == id && grips() == 0, "rescued survivors stay in play");
            check(
                player.posZ == 11.5 && player.posY == 40
                    && centre.posY == 40
                    && transfer.posY == height
                    && lower.posY == 37
                    && edge.posX == 1.5
                    && edge.posY == height,
                "never recall a released player");
        }
        for (EntityPlayer p : new EntityPlayer[] { player, edge, lower, transfer })
            check((float) get(p, "damage") == 24, "no delayed captive damage");
        check((float) get(centre, "damage") == (id == 8 ? 24 : 86), "a rescue does not cancel the separate area hit");
    }

    private void reloadBeforeImpact(int id) throws Exception {
        deck(40);
        player.setPosition(20.5, 40, .5);
        cast(id);
        for (int t = 1; t < (id == 8 ? 88 : 216); t++) tick();
        check(grips() == 1 && player.posY > 40 && damage() == 24, "reload on the last tick before impact");
        player.fallDistance = 9;
        king.readEntityFromNBT(save());
        for (int t = 0; t <= 6; t++) {
            check(
                king.getSkillId() == 0 && field(0) == null && grips() == 0 && king.battleRound() == 0,
                "reload drops the cast without abandoning the court");
            check(player.posY == 40 && player.fallDistance == 0 && damage() == 24, "no replay through release");
            tick();
            BattleRounds.finish(world);
        }
    }

    private void throneCeiling() throws Exception {
        set(world, "eastBlocked", true);
        player.setPosition(5.5, 40, .5);
        cast(8);
        for (int t = 1; t <= 102; t++) {
            tick();
            check(player.boundingBox.maxY <= 46.0001 && player.posY >= 39.9999, "no floor or ceiling penetration");
            if (t == 80) check(Math.abs(player.boundingBox.maxY - 46) < .001, "lift clips at stone ceiling");
        }
        check(damage() == 44 && player.fallDistance == 0 && player.posY == 40, "no secondary fall damage");
    }

    @SuppressWarnings("unchecked")
    private void landingGrace() throws Exception {
        world.spawnEntityInWorld(king);
        cast(8);
        for (int t = 1; t <= 88; t++) tick();
        EntityPlayer teammate = join();
        EntityResidualOathguard guard = new EntityResidualOathguard(world);
        guard.initialize("court", 0, 9, 40, 0);
        guard.configureKingSummon(king.getUniqueID(), false, false);
        ((Set<UUID>) get(king, "pendingGuards")).add(guard.getUniqueID());
        set(guard, "swing", new CombatGeometry(CombatGeometry.LINE, 9, 40, 0, 11, 0, 1, 0));
        for (int t = 89; t <= 123; t++) tick();
        invoke(guard, "strike", NO_ARGS);
        check(damage() == 44 && (float) get(teammate, "damage") == 9, "only the captive rejects a guard strike");
        tick();
        invoke(guard, "strike", NO_ARGS);
        check(damage() == 53, "guard strike resumes exactly 36 ticks after contact");
    }

    private void throneAudience() throws Exception {
        EntityPlayer leaving = join();
        leaving.setPosition(8, 40, 0);
        cast(8);
        EntityPlayer late = join();
        late.setPosition(12, 40, 0);
        EntityPlayer reconnect = null;
        for (int t = 1; t <= 102; t++) {
            if (t == 51) {
                check(grips() == 2, "two simultaneous captures");
                player.setPosition(200, 40, 0);
                world.playerEntities.removeIf(p -> p == leaving);
                world.loadedEntityList.removeIf(p -> p == leaving);
                reconnect = join();
                set(Entity.class, reconnect, "entityUniqueID", leaving.getUniqueID());
            }
            tick();
            if (t >= 51) check(player.posX == 200 && damage() == 24, "departed player stays released");
            if (t == 51) check(grips() == 0, "drop both departed grips even if another player remains");
            check((float) get(late, "damage") == 0, "late arrival is never caught by a hidden warning");
            if (reconnect != null) check((float) get(reconnect, "damage") == 0, "same UUID must not inherit a grip");
        }
        check((float) get(leaving, "damage") == 24 && grips() == 0, "disconnected player never pressed");
    }

    private void throneInterrupts() throws Exception {
        for (int i = 0; i < 4; i++) {
            cast(8);
            for (int t = 1; t <= 50; t++) tick();
            check(Math.abs(player.posY - 47.5) < .001, "caught before interruption");
            player.fallDistance = 4;
            if (i == 0) check(king.pullBySingularity(), "interrupt gravity with singularity");
            else if (i == 1) king.readEntityFromNBT(save());
            else if (i == 2) king.setHealth(0);
            else king.setDead();
            check(king.getSkillId() == 0 && field(0) == null && grips() == 0, "no stale gravity grip or warning");
            check(player.posY == 40 && player.fallDistance == 0 && damage() == 24 * (i + 1), "safe release " + i);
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
            for (int sequence : new int[] { 0, 12, 31999968, 31999980 }) {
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
                check(read.valid == (low == 0 || low == 12), "only lift slots can bind " + low);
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

    private void gravityForecasts() throws Exception {
        ByteBuf bytes = Unpooled.buffer();
        CombatEffects.Signal read = new CombatEffects.Signal();
        try {
            for (int skill : new int[] { 8, 10 }) {
                CombatGeometry zone = RoyalGravity.mark(skill, 0, 10, 40, 0, 0);
                for (int base : new int[] { -32, 0, 31999968, 32000000 }) {
                    for (int low = 0; low < 32; low++) for (int stage = 0; stage <= 2; stage++) {
                        int sequence = base + low;
                        new CombatEffects.Signal(
                            (EntityPlayerMP) player,
                            king,
                            sequence,
                            stage,
                            stage == 2 ? 0 : 12,
                            2,
                            zone,
                            skill,
                            0).toBytes(bytes.clear());
                        check(bytes.readableBytes() == 107, "fixed area signal budget");
                        read.fromBytes(bytes);
                        boolean slot = low == 0 || low == 4 || skill == 10 && (low == 8 || low == 12 || low == 16);
                        check(
                            read.valid == (base >= 0 && base < 32000000 && slot),
                            "valid gravity clock only " + skill + "/" + sequence);
                        if (read.valid) check(EntitySilentKing.impactTick(skill, low / 4) > 0, "readable contact");
                    }
                }
            }
        } finally {
            bytes.release();
        }
    }

    private void verdictMarks() throws Exception {
        EntityPlayer left = join(), right = join(), edge = join(), outer = join(), safe = join();
        left.setPosition(10, 40, 8);
        right.setPosition(10, 40, -8);
        edge.setPosition(10, 40, -7);
        outer.setPosition(19, 40, 0);
        safe.setPosition(19.01, 40, 0);
        cast(10);
        int[] contacts = { 52, 78, 104, 126, 216 }, poses = { 42, 58, 74, 90, 74 };
        CombatGeometry[] zones = (CombatGeometry[]) get(king, "verdictFields");
        for (int i = 0; i < contacts.length; i++) {
            int t = contacts[i];
            check(
                EntitySilentKing.royalImpact(10, i) == t && RoyalSkillVisual.poseTime(10, t) == poses[i],
                "verdict clock " + i);
            CombatGeometry area = zones[i];
            if (i < 3) {
                double z = i == 0 ? 8 : i == 1 ? -8 : 0;
                check(
                    area.shape == CombatGeometry.LINE && area.contains(4, 40, z + 3)
                        && area.contains(16, 40, z - 3)
                        && !area.contains(16.01, 40, z)
                        && !area.contains(10, 40, z + 3.01),
                    "six by twelve column " + i);
            } else {
                check(
                    area.shape == CombatGeometry.POINT && area.radius == (i == 3 ? 7 : 9),
                    "distinct gathering and landing radii");
            }
        }
        for (int t = 1; t <= 296; t++) {
            tick();
            check(
                king.getGravityX() == 10 && king.getGravityZ() == 0 && king.getGravityY() == 40,
                "fixed verdict centre " + t);
            check(damage() == (t < 104 ? 0 : 24) + (t < 216 ? 0 : 62), "centre takes one fall and one slam " + t);
            check((float) get(left, "damage") == (t < 52 ? 0 : 24) + (t < 216 ? 0 : 62), "left column " + t);
            check((float) get(right, "damage") == (t < 78 ? 0 : 24) + (t < 216 ? 0 : 62), "right column " + t);
            check((float) get(edge, "damage") == (float) get(right, "damage"), "no double hit on captive " + t);
            check(
                (float) get(outer, "damage") == (t < 216 ? 0 : 62) && (float) get(safe, "damage") == 0,
                "independent landing perimeter " + t);
            check(grips() == (t >= 126 && t < 220 ? 2 : 0), "gather all and only the captives " + t);
            check(king.getSkillId() == (t < 296 ? 10 : 0), "verdict recovery " + t);
            if (t == 166 || t == 196 || t == 216) {
                double y = t == 216 ? 45.66 : 52;
                check(
                    Math.abs(player.posY + player.height * .5 - y) < .001
                        && Math.abs(edge.posY + edge.height * .5 - y) < .001
                        && Math.abs(edge.posZ + 1.12) < .001
                        && right.posY == 40,
                    "captives converge and fall " + t);
            }
            if (t >= 220) check(
                player.posY == 40 && edge.posY == 40 && player.fallDistance == 0 && edge.fallDistance == 0,
                "safe release " + t);
        }
        check(field(0) == null && zones[0] == null && zones[4] == null && !king.isExposed(), "verdict cleaned up");
    }

    private void verdictCeiling() throws Exception {
        set(world, "eastBlocked", true);
        player.setPosition(5.5, 40, .5);
        cast(10);
        for (int t = 1; t <= 220; t++) {
            tick();
            check(player.boundingBox.maxY <= 46.0001 && player.posY >= 39.9999, "shell respects solid ceilings");
            if (t == 196) check(Math.abs(player.boundingBox.maxY - 46) < .001, "capped at the ceiling");
            if (t == 216) check(damage() == 86, "captive in the landing disk still takes just one final hit");
        }
        check(grips() == 0 && player.posY == 40 && player.fallDistance == 0, "no lingering pressure after release");
    }

    private void verdictAudience() throws Exception {
        EntityPlayer leaving = join(), outside = join();
        leaving.setPosition(10, 40, 2);
        outside.setPosition(10, 40, -4);
        cast(10);
        for (int t = 1; t <= 166; t++) tick();
        check(grips() == 3 && leaving.posY > 51 && outside.posY > 51, "three captives at the apex");
        outside.setPosition(200, 40, 0);
        world.playerEntities.removeIf(p -> p == leaving);
        world.loadedEntityList.removeIf(p -> p == leaving);
        EntityPlayer reconnect = join();
        set(Entity.class, reconnect, "entityUniqueID", leaving.getUniqueID());
        for (int t = 167; t <= 220; t++) {
            tick();
            check(grips() == (t < 220 ? 1 : 0), "keep only the original live connection " + t);
            check(outside.posX == 200 && outside.posY == 40, "do not recall a rescued player");
        }
        check(
            damage() == 86 && (float) get(leaving, "damage") == 24
                && (float) get(outside, "damage") == 0
                && (float) get(reconnect, "damage") == 0,
            "a reconnect inherits neither the capture nor its landing warning");
    }

    private void rescue(int id) throws Exception {
        world.spawnEntityInWorld(king);
        EntityPlayer second = join(), shooter = join();
        second.setPosition(10, 40, 2);
        shooter.setPosition(23, 40, 0);
        cast(id);
        for (int t = 1; t <= (id == 8 ? 79 : 196); t++) tick();
        check(grips() == 2 && player.posY > 47 && second.posY > 47, "two players suspended before rescue");
        player.fallDistance = second.fallDistance = 12;
        pullWithSingularity(shooter);
        check(king.isEnraged() && king.getSkillId() == 0 && grips() == 0, "1017 releases the entire party");
        check(
            player.posY == 40 && second.posY == 40 && player.fallDistance == 0 && second.fallDistance == 0,
            "release onto solid ground without stored fall distance");
        check(damage() == 24 && (float) get(second, "damage") == 24, "rescue does not apply a late impact");
    }

    private void staleGrip(boolean replaced) throws Exception {
        cast(8);
        for (int t = 1; t <= 60; t++) tick();
        EntityPlayerMP old = (EntityPlayerMP) player;
        MotionWire wire = allocate(MotionWire.class);
        MotionLink link = allocate(MotionLink.class);
        link.closed = !replaced;
        // Keep this cast running so a dropped grip is tested independently of a full empty-court reset.
        EntityPlayerMP survivor = (EntityPlayerMP) join();
        wire.playerEntity = replaced ? survivor : old;
        set(wire, "netManager", link);
        old.playerNetServerHandler = wire;
        try {
            check(!king.inBattlefield(old), "a stale connection cannot keep a grip or the court occupied");
            tick();
            check(
                grips() == 0 && wire.locations == 0 && wire.held == 0,
                "closed or reassigned connection still in the world list");
        } finally {
            old.playerNetServerHandler = null;
        }
        for (int t = 62; t <= 88; t++) tick();
        check(damage() == 24 && player.posY == 47.5, "no late slam or teleport through a stale session");
    }

    private void closedSession() throws Exception {
        world.spawnEntityInWorld(king);
        EntityPlayerMP last = (EntityPlayerMP) player;
        check(last.playerNetServerHandler == null && king.inBattlefield(last), "isolated player without a transport");
        check((boolean) invoke(king, "prepareRound", NO_ARGS), "register the last player");
        MotionWire wire = allocate(MotionWire.class);
        MotionLink link = allocate(MotionLink.class);
        wire.playerEntity = last;
        set(wire, "netManager", link);
        last.playerNetServerHandler = wire;
        try {
            BattleRounds.finish(world);
            check(king.battleRound() == 0 && king.inBattlefield(last), "open connection keeps the fight");
            link.closed = true;
            BattleRounds.finish(world);
            check(
                king.battleRound() == 1 && king.awaitingChallenge(),
                "reset before the disconnected object is removed");
        } finally {
            last.playerNetServerHandler = null;
        }
    }

    /** Exercise vanilla dismount, player location and attach packets without a real transport or a mixed-in server. */
    private void rider(int id) throws Exception {
        world.spawnEntityInWorld(king);
        cast(id);
        int capture = id == 8 ? 40 : 126, apex = id == 8 ? 50 : 166, impact = id == 8 ? 88 : 216;
        for (int t = 1; t <= capture; t++) tick();
        EntityPlayerMP rider = (EntityPlayerMP) player;
        MotionWire wire = allocate(MotionWire.class);
        wire.playerEntity = rider;
        set(wire, "netManager", allocate(MotionLink.class));
        rider.playerNetServerHandler = wire;
        EntityBoat boat = new EntityBoat(world);
        boat.setPosition(10, 40, 0);
        try {
            ArenaFlight.suspended(rider);
            check(wire.held == 0, "a grounded player never qualifies as suspended");
            rider.mountEntity(boat);
            int stationary = 0;
            for (int t = capture + 1; t < impact; t++) {
                tick();
                check(rider.ridingEntity == null && boat.riddenByEntity == null, "dismount both ends once");
                check(boat.posY == 40 && wire.attachments == 2, "never transport a vehicle or repeat the detach");
                if (t == apex) stationary = wire.locations;
                if (t > apex && t <= apex + 30) check(wire.locations == stationary, "no static pose teleports");
            }
            check(
                wire.held > (id == 8 ? 30 : 80) && !rider.capabilities.allowFlying,
                "the server controls a long airborne pose without granting flight");
        } finally {
            rider.playerNetServerHandler = null;
        }
        for (int t = impact; t <= (id == 8 ? 88 : 220); t++) tick();
        check(damage() == (id == 8 ? 44 : 86) && grips() == 0, "mounting cannot duplicate or evade the strike");
        rider.setPosition(10, 47, 0);
        rider.playerNetServerHandler = wire;
        try {
            int calls = wire.held;
            ArenaFlight.suspended(rider);
            check(wire.held == calls, "ordinary airborne movement receives no benefit after release");
        } finally {
            rider.playerNetServerHandler = null;
        }
    }

    private static final class MotionLink extends NetworkManager {

        private boolean closed;

        private MotionLink() {
            super(false);
        }

        @Override
        public boolean isChannelOpen() {
            return !closed;
        }
    }

    private static final class MotionWire extends NetHandlerPlayServer implements ArenaFlight.ServerMotion {

        private int attachments, locations, held;

        private MotionWire() {
            super(null, null, null);
        }

        @Override
        public void sendPacket(Packet packet) {
            if (packet instanceof S1BPacketEntityAttach) attachments++;
            if (packet instanceof S08PacketPlayerPosLook) locations++;
        }

        @Override
        public void gtsr$heldAboveGround() {
            held++;
        }
    }

    private void escapeVerdict() throws Exception {
        cast(10);
        for (int t = 1; t <= 296; t++) {
            double goal = t <= 216 ? 20 : 10;
            player.setPosition(player.posX + Math.max(-.25, Math.min(.25, goal - player.posX)), 40, 0);
            tick();
            check(grips() == 0 && damage() == 0, "clear all warnings at sprint speed " + t);
        }
        check(king.isExposed() && king.getSkillId() == 0 && field(0) == null, "missed verdict recovery");
    }

    private void interruptVerdict() throws Exception {
        EntityPlayer second = join();
        second.setPosition(10, 40, 2);
        cast(10);
        for (int t = 1; t <= 170; t++) tick();
        check(grips() == 2 && player.posY > 51 && damage() == 24, "caught after one centre column");
        king.readEntityFromNBT(save());
        check(
            grips() == 0 && field(0) == null && player.posY == 40 && second.posY == 40,
            "reloading the king releases every captive");
        cast(10);
        for (int t = 1; t < 216; t++) tick();
        set(player, "reflect", true);
        tick();
        check(
            king.isDead && grips() == 0 && field(0) == null && player.posY == 40 && second.posY == 40,
            "reflection interrupts the entire cast before processing the next victim");
        check(damage() == 110 && (float) get(second, "damage") == 48, "no post-interrupt impact");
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
    private void edict(boolean dodge) throws Exception {
        int id = 9;
        cast(id);
        int[] ticks = { 19, 33, 47, 61 };
        int slots = 2;
        float total = 0;
        int time = 0;
        for (int beat = 0; beat < ticks.length; beat++) {
            boolean even = (beat & 1) == 0;
            CombatGeometry locked = field(0);
            double x = 10, z = 0;
            if (dodge) z = even ? -1.65 : 1.65;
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
                if (!dodge && step == steps) total += 26;
                tick();
                check(damage() == total, "one strike per warned beat " + id + "/" + time);
            }
            int pose = even ? 32 : 52;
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
                    int count = id == 8 ? 1 : id == 9 ? 2 : 5;
                    for (int j = 0; j < count; j++) {
                        CombatGeometry area = id == 10 ? ((CombatGeometry[]) get(king, "verdictFields"))[j] : field(j);
                        int sequence = id == 10 ? j * 4 : j;
                        CombatEffects.Signal signal = new CombatEffects.Signal(
                            (EntityPlayerMP) player,
                            king,
                            sequence,
                            0,
                            EntitySilentKing.royalImpact(id, 0),
                            2,
                            area,
                            id,
                            0);
                        signal.toBytes(bytes.clear());
                        CombatEffects.Signal read = new CombatEffects.Signal();
                        read.fromBytes(bytes);
                        check(read.valid && read.skill == id && read.sequence == sequence, "royal field survives wire");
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
        player.setPosition(10, 40, 8);
        late.setPosition(10, 40, 8);
        for (int i = 0; i < 52; i++) tick();
        check(damage() == 24 && (float) get(late, "damage") == 0, "joining after the lock skips the hidden beat");
        player.setPosition(10, 40, -8);
        late.setPosition(10, 40, -8);
        for (int i = 52; i < 78; i++) tick();
        check(damage() == 48 && (float) get(late, "damage") == 24, "next warning covers both players");
        king.readEntityFromNBT(save());
        check(king.getSkillId() == 0 && field(0) == null && king.getSkillCastSerial(10) == 1, "reload drops verdict");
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
                check((field(0) != null) == immune, "immune cast remains intact");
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
        world.playerEntities.remove(player);
        tick();
        check(king.getSkillId() == 0 && field(0) == null && field(1) == null, "no unannounced attack after returning");
        world.loadedEntityList.add(player);
        world.playerEntities.add(player);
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
        n.setInteger("extraRoyalAnnouncements", 0x3FFFFFFF);
        n.setInteger("skillAnnouncements", 0x3FFFFFFF);
        king.readEntityFromNBT(n);
        cast(6);
        check(king.getSkillCastSerial(6) == 0 && king.getSkillCastSerial(7) == 63, "seal rolls over independently");
        king.readEntityFromNBT(save());
        cast(7);
        check(king.getSkillCastSerial(7) == 0 && king.getSkillCastSerial(6) == 0, "orbit rolls over independently");
        for (int id = 8; id <= EntitySilentKing.CAST_SLOTS; id++) {
            king.readEntityFromNBT(save());
            check(king.getSkillCastSerial(id) == 63, "persist royal serial " + id);
            if (id <= 10) cast(id);
            else invoke(king, "announceSkill", new Class<?>[] { int.class }, id);
            for (int i = 1; i <= EntitySilentKing.CAST_SLOTS; i++)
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
        EntityPlayerMP shooter = (EntityPlayerMP) join();
        DedicatedServer server = allocate(DedicatedServer.class);
        server.setAllowPvp(true);
        set(EntityPlayerMP.class, shooter, "mcServer", server);
        Scoreboard teams = new Scoreboard();
        set(World.class, world, "worldScoreboard", teams);
        set(EntityPlayer.class, shooter, "field_146106_i", new GameProfile(shooter.getUniqueID(), "source"));
        set(EntityPlayer.class, player, "field_146106_i", new GameProfile(player.getUniqueID(), "target"));
        EntityWeaponSingularity node = pullWithSingularity(shooter);
        check(king.isEnraged() && king.getSkillId() == 0, "1017 interrupts the stationary king");
        check(king.motionX == 0 && king.motionY == 0 && king.motionZ == 0, "1017 leaves the throne anchored");
        check(guard.motionX == .25 && guard.motionY == 0 && guard.motionZ == 0, "1017 preserves guard movement");
        check(player.motionX < 0, "1017 still pulls a nearby opponent");
        player.motionX = player.motionY = player.motionZ = 0;
        player.velocityChanged = false;
        WeaponDamageSource pulse = new WeaponDamageSource("gtsr.singularity", node, shooter, 0);
        server.setAllowPvp(false);
        node.onUpdate();
        check(
            !player.velocityChanged && player.motionX == 0
                && player.motionY == 0
                && player.motionZ == 0
                && !pulse.hit(player, 4),
            "PvP off blocks motion and damage from a live node");
        server.setAllowPvp(true);
        teams.createTeam("allies")
            .setAllowFriendlyFire(false);
        check(teams.func_151392_a("source", "allies") && teams.func_151392_a("target", "allies"), "same team");
        node.onUpdate();
        check(
            !player.velocityChanged && player.motionX == 0
                && player.motionY == 0
                && player.motionZ == 0
                && !pulse.hit(player, 4),
            "same-team protection also stops an existing pull");
        teams.getTeam("allies")
            .setAllowFriendlyFire(true);
        node.onUpdate();
        check(player.velocityChanged && player.motionX < 0, "allowed friendly fire restores the pull");
    }

    private EntityWeaponSingularity pullWithSingularity(EntityPlayer shooter) throws Exception {
        EntityWeaponSingularity node = new EntityWeaponSingularity(world, 0, 41, 0, shooter.getUniqueID(), true);
        Object launch = construct(
            nested(WeaponDamageSource.class, "Launch"),
            new Class<?>[] { EntityLivingBase.class, WeaponKind.class },
            shooter,
            WeaponKind.SINGULARITY);
        set(node, "launch", launch);
        node.onUpdate();
        return node;
    }
}
