// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.construct;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.nested;
import static com.miaokatze.gtsr.ContractSupport.set;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.item.EntityBoat;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S08PacketPlayerPosLook;
import net.minecraft.network.play.server.S1BPacketEntityAttach;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.server.dedicated.DedicatedServer;
import net.minecraft.util.DamageSource;
import net.minecraft.util.EntityDamageSourceIndirect;
import net.minecraft.world.World;
import net.minecraft.world.storage.MapStorage;

import com.miaokatze.gtsr.client.encounter.RoyalSkillVisual;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects.GravitySignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ArenaFlight;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BattleRounds;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterProgress;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTraction;
import com.miaokatze.gtsr.common.weapons.EntityWeaponSingularity;
import com.miaokatze.gtsr.common.weapons.WeaponDamageSource;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.gameevent.PlayerEvent;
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
        if (phase == 4) {
            n.setInteger("royalDecree", 2);
            n.setLong("royalDeadSeats", (1L << RoyalTechniques.SEATS) - 1);
        }
        n.setInteger("state", EntitySilentKing.ACTIVE);
        n.setInteger("kingPhase", phase);
        n.setFloat("HealF", EntitySilentKing.MAX_HEALTH * .25F * (5 - phase));
        king.readEntityFromNBT(n);
    }

    static void verify() throws Exception {
        for (int phase = 1; phase <= 4; phase++) new SilentKingSkillContracts(phase).rotation(phase);
        for (int slot : new int[] { 1, 2, 3, 4, 5, 6, 7, 12 }) {
            for (int mode = 0; mode < 3; mode++) new SilentKingSkillContracts(3).royal(slot, mode);
            new SilentKingSkillContracts(3).interrupt(slot);
        }
        for (int i = 0; i < 16; ++i) new SilentKingSkillContracts(3).oriented(i * Math.PI / 8);
        for (int slot : new int[] { 2, 4, 12 }) new SilentKingSkillContracts(2).driftWire(slot, false);
        new SilentKingSkillContracts(1).driftWire(2, true);
        new SilentKingSkillContracts(1).sidewaysBoundary();
        new SilentKingSkillContracts(1).reverseSlide();
        new SilentKingSkillContracts(1).oneRepel();
        new SilentKingSkillContracts(2).lowCeiling();
        new SilentKingSkillContracts(3).movingWheel();
        new SilentKingSkillContracts(3).gatheredStairs();
        new SilentKingSkillContracts(3).sevenNails();
        new SilentKingSkillContracts(3).oath();
        new SilentKingSkillContracts(3).blockedAisles();
        new SilentKingSkillContracts(3).blockedReserve();
        new SilentKingSkillContracts(3).march();
        new SilentKingSkillContracts(3).removedCourt();
        new SilentKingSkillContracts(3).decreeReload();
        new SilentKingSkillContracts(3).vanishedSeat();
        new SilentKingSkillContracts(3).transferredSeat();
        new SilentKingSkillContracts(4).fixedThrone();
        new SilentKingSkillContracts(4).death();
        new SilentKingSkillContracts(4).reflection();
        new SilentKingSkillContracts(4).counters();
        new SilentKingSkillContracts(2).throne(false);
        new SilentKingSkillContracts(2).throne(true);
        new SilentKingSkillContracts(3).throneCeiling();
        new SilentKingSkillContracts(2).thronePlatforms();
        new SilentKingSkillContracts(4).landingGrace();
        new SilentKingSkillContracts(4).throneAudience();
        new SilentKingSkillContracts(2).throneInterrupts();
        new SilentKingSkillContracts(2).staleGrip(false);
        new SilentKingSkillContracts(2).staleGrip(true);
        new SilentKingSkillContracts(2).closedSession();
        new SilentKingSkillContracts(3).abandonedCourt();
        new SilentKingSkillContracts(2).gravityWire();
        new SilentKingSkillContracts(4).gravityForecasts();
        new SilentKingSkillContracts(4).verdictMarks();
        new SilentKingSkillContracts(4).verdictCeiling();
        new SilentKingSkillContracts(4).verdictAudience();
        new SilentKingSkillContracts(4).interruptVerdict();
        for (int id : new int[] { 8, 10 }) {
            new SilentKingSkillContracts(4).logout(id);
            new SilentKingSkillContracts(4).rider(id);
            new SilentKingSkillContracts(4).rescue(id);
            new SilentKingSkillContracts(4).deckBlink(id);
            new SilentKingSkillContracts(4).deckRescue(id);
            new SilentKingSkillContracts(4).reloadBeforeImpact(id);
        }
        new SilentKingSkillContracts(4).escapeVerdict();
        new SilentKingSkillContracts(4).singularity();
        System.out.println("SILENT KING PASS 11 techniques, 50 seats across 4 phases");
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
        int[][] order = { { 1, 2 }, { 12, 8, 1, 5, 2 }, { 7, 2, 6, 1, 3, 8, 5, 12 }, { 7, 8, 12, 1, 10, 6, 2, 3, 5 } };
        set(king, "nextSkill", 1);
        for (int id : order[phase - 1]) {
            player.setPosition(10, 40, 0);
            tick();
            check(king.getSkillId() == id && king.getSkillTicks() == 0, "royal opener phase " + phase + ": " + id);
            check(RoyalTechniques.phase(id) <= phase, "no early unlock");
            for (int t = 1; t < RoyalTechniques.length(id); ++t) {
                tick();
                check((king.getSkillId() == id) == (t < RoyalTechniques.length(id) - 1), "full recovery " + id);
            }
        }
    }

    private void royal(int slot, int mode) throws Exception {
        if (slot == 4) player.setPosition(1.5, 40, 0);
        cast(slot);
        EntityPlayer late = join();
        if (mode == 1) {
            if (slot == 6) player.setPosition(10, 40, 6);
            else player.setPosition(30, 40, 19);
        }
        int touch = switch (slot) {
            case 1 -> 40;
            case 2 -> 42;
            case 3 -> 124;
            case 4 -> 32;
            case 5 -> 80;
            case 6 -> 60;
            case 7 -> 71;
            default -> 54;
        };
        int damage = switch (slot) {
            case 1 -> 26;
            case 3 -> 54 + 8;
            case 5 -> 28;
            case 6 -> 22;
            case 7 -> 34;
            default -> 0;
        };
        double startX = player.posX, startZ = player.posZ;
        for (int t = 1; t < RoyalTechniques.length(slot); ++t) {
            if (mode == 2 && t == touch - 1) {
                if (slot == 6) player.setPosition(10, 40, 6);
                else player.setPosition(30, 40, 19);
            }
            tick();
            // Moving before any warning moves all seven. Stepping away after two locks dodges exactly those two.
            int nails = Math.min(7, Math.max(0, (t - 50) / 10));
            int expected = slot == 6 ? Math.max(0, nails - (mode == 2 ? 2 : 0)) * damage
                : t >= touch && mode == 0 ? damage : 0;
            check(damage() == expected, "unscaled impact and bonus fire " + slot + "/" + t);
            check((int) get(player, "effects") == 0, "retired silence, slowness and marks must stay retired");
            check(king.isExposed() == (slot == 3 && mode != 0 && t >= 124 && t < 194), "only a star miss opens armour");
            if (mode == 0 && t < touch)
                check(player.posX == startX && player.posZ == startZ, "force before contact " + slot);
            if (slot != 6) check((float) get(late, "damage") == 0, "a later connection did not see the warning");
        }
        int fire = slot == 3 && mode == 0 ? 8 : 0;
        check((float) get(player, "fireDamage") == fire, "only a landed meteor burns");
        check((float) get(player, "magicDamage") == (slot == 7 ? 0 : damage() - fire), "royal magic " + slot);
        check(
            (float) get(player, "bypassDamage") == (slot == 6 || slot == 7 ? 0 : damage() - fire),
            "nails and the wheel respect armour");
        if (mode == 0 && slot == 2) check(Math.abs(player.posZ - 4) < 1e-6, "wrist moves left exactly four blocks");
        if (mode == 0 && slot == 4) check(Math.abs(player.posX - 5.5) < 1e-6, "sleeve impulse ends beyond its disk");
        if (mode == 0 && slot == 12)
            check(player.posZ > 2 && player.posY == 40 && player.motionY == 0, "moving centre pulls sideways only");
        if (slot == 6) check(
            (float) get(late, "damage") == 22 * (mode == 0 ? 7 : mode == 1 ? 0 : 2),
            "a teammate standing in the old lock receives only the warned nails");
        check(king.getSkillId() == 0 && field(0) == null && field(6) == null, "all warnings released");
    }

    private void interrupt(int slot) throws Exception {
        if (slot == 4) player.setPosition(1.5, 40, 0);
        cast(slot);
        int cut = RoyalTechniques.impact(slot, 0) + (slot == 2 || slot == 4 || slot == 12 ? 5 : -1);
        for (int t = 0; t < cut; t++) tick();
        double x = player.posX, z = player.posZ;
        check(king.pullBySingularity() && king.getSkillId() == 0 && field(0) == null, "clean interrupt " + slot);
        for (int t = 0; t < 10; t++) tick();
        check(damage() == 0 && x == player.posX && z == player.posZ && !king.isExposed(), "no late force " + slot);
    }

    private void oriented(double angle) {
        double dx = Math.cos(angle), dz = Math.sin(angle);
        for (int i = 0; i < 3; i++) {
            CombatGeometry step = RoyalTechniques.mark(5, i, 5, 44, 8, angle, 0);
            double x = 5 + dx * 6 * (i - 1), z = 8 + dz * 6 * (i - 1);
            check(step.contains(x + 13.999 * dz + 2.99 * dx, 44, z - 13.999 * dx + 2.99 * dz), "full stair");
            check(!step.contains(x + 14.001 * dz, 44, z - 14.001 * dx), "stair outside");
        }
        for (int i = 0; i < 7; ++i) {
            CombatGeometry nail = RoyalTechniques.mark(6, i, 5, 44, 8, angle, 0);
            check(nail.x == 5 && nail.z == 8 && nail.radius == 3.5, "each nail centres on the actual lock");
            check(
                nail.contains(5 + 3.499 * dx, 44, 8 + 3.499 * dz) && !nail.contains(5 + 3.501 * dx, 44, 8 + 3.501 * dz),
                "circular landing footprint");
        }
    }

    private void sidewaysBoundary() throws Exception {
        deck(40);
        player.setPosition(34.5, 40, -13.5);
        cast(2);
        player.setPosition(42.6, 40, -13.5);
        for (int t = 1; t < 85; ++t) {
            tick();
            BattleRounds.finish(world);
            check(king.inBattlefield(player) && king.battleRound() == 0, "wrist never ejects a solo player");
        }
        check(damage() == 0 && player.posX > 42.9 && player.posX < 43, "sideways direction relative to target");
        player.setPosition(44, 40, -13.5);
        BattleRounds.finish(world);
        check(king.battleRound() == 1, "walking off the deck still resets it");
    }

    private void reverseSlide() throws Exception {
        player.setPosition(1.6, 40, 14);
        king.initialize("court", -1, 1.6, 40, 0);
        cast(2);
        set(world, "parapet", true);
        for (int i = 0; i < 66; ++i) tick();
        check(Math.abs(player.posX - 1.3) < 1e-6 && damage() == 0, "wall clips a harmless slide");
    }

    private void oneRepel() throws Exception {
        set(king, "nextSkill", 1);
        player.setPosition(1.5, 40, 0);
        tick();
        check(king.getSkillId() == 4, "sleeve reacts to the approach");
        for (int t = 1; t <= 94; ++t) {
            player.setPosition(1.5, 40, 0);
            tick();
        }
        check(king.getSkillId() == 1 && king.getSkillCastSerial(4) == 1, "continuous proximity does not retrigger");
    }

    private void lowCeiling() throws Exception {
        player.setPosition(5.5, 40, .5);
        set(world, "eastBlocked", true);
        set(king, "rotation", 1);
        set(king, "nextSkill", 1);
        tick();
        check(king.getSkillId() == 5 && king.getSkillCastSerial(8) == 0, "stairs replace an obstructed lift");
    }

    private void movingWheel() throws Exception {
        EntityPlayer left = join(), right = join();
        left.setPosition(10, 40, 15);
        right.setPosition(10, 40, -15);
        cast(7);
        for (int t = 1; t < 159; t++) {
            tick();
            check((float) get(left, "damage") == (t < 58 ? 0 : 34), "left first");
            check((float) get(right, "damage") == (t < 90 ? 0 : 34), "right last");
            if (t >= 58 && t <= 96) left.setPosition(10, 40, -RoyalTechniques.wheelX(t));
        }
        check(damage() == 34, "wheel never strikes on return");
    }

    private void gatheredStairs() throws Exception {
        cast(5);
        for (int t = 1; t < 163; t++) {
            player.setPosition(t <= 64 ? 4 : t <= 80 ? 10 : 16, 40, 0);
            tick();
            check(
                damage() == 28 * ((t >= 64 ? 1 : 0) + (t >= 80 ? 1 : 0) + (t >= 96 ? 1 : 0)),
                "three separate landings");
        }
    }

    private void sevenNails() throws Exception {
        cast(6);
        EntityPlayer late = null;
        for (int t = 1; t < 193; ++t) {
            int i = Math.min(6, Math.max(0, (t - 44) / 10));
            // Cross each lock with a moving target. The previous lock remains under the observing teammate.
            player.setPosition(10 + .125 * i, 40, (i - 3) * 2);
            if (t == 45) late = join();
            int landing = Math.min(6, Math.max(0, (t - 51) / 10));
            if (late != null) late.setPosition(10 + .125 * landing, 40, (landing - 3) * 2);
            tick();
            if (t < 192) for (int j = 0; j < 7; j++) {
                CombatGeometry nail = field(j);
                if (t < 44 + j * 10) check(nail == null, "never assign a future nail early");
                else check(
                    nail != null && nail.x == 10 + .125 * j && nail.z == (j - 3) * 2,
                    "locks retain their separate fractional positions at tick " + t);
            }
            check(damage() == Math.min(7, Math.max(0, (t - 50) / 10)) * 22, "one hit per tooth");
        }
        check((float) get(late, "damage") == 6 * 22, "only forewarned nails can hit");
    }

    private EntityResidualOathguard[] row() {
        EntityResidualOathguard[] row = new EntityResidualOathguard[50];
        for (Object e : world.loadedEntityList) {
            if (!(e instanceof EntityResidualOathguard g) || !g.isEntityAlive() || !g.isKingSummon(king.getUniqueID()))
                continue;
            int seat = g.royalSeat();
            check(
                seat >= 0 && seat < 50 && row[seat] == null && king.ownsSummonedGuard(g.getUniqueID()),
                "no duplicate or unowned royal body");
            row[seat] = g;
        }
        return row;
    }

    private EntityResidualOathguard[] fourth() throws Exception {
        deck(40);
        player.setPosition(20.5, 40, .5);
        tick();
        EntityResidualOathguard[] row = row();
        Set<UUID> identities = new HashSet<>();
        for (EntityResidualOathguard g : row) {
            check(
                g != null && identities.add(g.getUniqueID())
                    && g.isKingSummonDormant()
                    && g.isEntityInvulnerable()
                    && !g.canBeCollidedWith()
                    && !g.canBePushed(),
                "fifty distinct silent soldiers");
            check(!g.attackEntityFrom(DamageSource.generic, 10000), "dormant guard ignores damage");
            g.setHealth(0);
            check(g.isEntityAlive(), "premature execution cannot break a seat");
        }
        check(king.getGuardCount() == 0 && !king.isEntityInvulnerable(), "dormant ranks grant no shield");
        king.setHealth(0);
        for (int t = 1; t <= 60; ++t) {
            tick();
            check(king.isEntityInvulnerable() && !king.pullBySingularity(), "no vulnerable frame on IV transition");
            if (t < 60) check(king.getSkillId() == 0, "phase lock first");
        }
        check(
            king.getSkillId() == 9 && king.getSkillTicks() == 0 && king.getGuardCount() == 50,
            "first IV order is mandatory");
        return row;
    }

    private void oath() throws Exception {
        EntityResidualOathguard[] row = fourth();
        for (int t = 1; t <= 240; ++t) {
            tick();
            check(!king.pullBySingularity() && king.getGuardCount() == 50, "command and shield cannot be interrupted");
            if (t == 40) check(king.getSkillId() == 0, "wake releases the order immediately");
            if (t == 41) {
                int id = king.getSkillId();
                check(id == 1 || id == 2 || id == 4, "attack while all fifty guards are alive");
            }
            if (t == 39 || t == 40) {
                EntityResidualOathguard[] now = row();
                for (int i = 0; i < now.length; i++)
                    check(now[i] == row[i] && now[i].isKingSummonDormant() == (t < 40), "wake the same body at 40");
            }
        }
        for (int t = 0; t < 1000; ++t) {
            tick();
            int id = king.getSkillId();
            check(id == 0 || id == 1 || id == 2 || id == 4, "guarded IV uses only first-phase attacks");
            check(king.isEntityInvulnerable() && !king.pullBySingularity(), "no legacy timeout or interrupt");
        }
        float hp = king.getHealth();
        king.setHealth(0);
        check(king.getHealth() == hp, "shield blocks a direct health write");
        king.summonedGuardDied(UUID.randomUUID());
        check(king.getGuardCount() == 50, "unrelated deaths are ignored");
        for (int i = 0; i < row.length; ++i) {
            if (i == 49) {
                king.readEntityFromNBT(save());
                check(king.getGuardCount() == 1 && king.isEntityInvulnerable(), "one surviving seat persists");
            }
            EntityResidualOathguard g = row[(i * 23) % 50];
            check(g.attackEntityFrom(DamageSource.generic, 10000) && !g.isEntityAlive(), "real death " + i);
            king.summonedGuardDied(g.getUniqueID());
            check(
                king.getGuardCount() == 49 - i && king.isEntityInvulnerable() == (i != 49),
                "unlock on the last actual death, never double-count a body");
        }
        king.readEntityFromNBT(save());
        set(king, "nextSkill", 1);
        tick();
        check(
            king.getSkillId() == 7 && !king.isEntityInvulnerable() && king.getSkillCastSerial(9) == 1,
            "return to phase IV only once");
        for (EntityResidualOathguard g : row()) check(g == null, "no replacement wave");
        player.setPosition(50, 40, 0);
        BattleRounds.finish(world);
        check(
            king.battleRound() == 1 && king.getGuardCount() == 0 && king.getCombatPhase() == 1,
            "full departure clears the retinue");
    }

    private void removedCourt() throws Exception {
        EntityResidualOathguard[] original = fourth();
        king.setDead();
        for (EntityResidualOathguard g : original)
            check(g.isDead && !king.ownsSummonedGuard(g.getUniqueID()), "dismiss kneeling guards on forced removal");
    }

    private void blockedAisles() throws Exception {
        world.factory = (x, y, z) -> y < 0 || Math.abs(z) >= 12 && y <= 8;
        deck(40);
        player.setPosition(20.5, 40, .5);
        tick();
        EntityResidualOathguard[] bodies = row();
        for (int i = 0; i < bodies.length; ++i) {
            EntityResidualOathguard g = bodies[i];
            check(g != null, "missing obstructed aisle seat " + i);
            check(g.posY == 40 && Math.abs(g.posZ) < 12, "unsafe fallback " + i + " at " + g.posY + "/" + g.posZ);
            check(g.isKingSummonDormant(), "a fallback seat cannot wake early");
        }
    }

    private void blockedReserve() throws Exception {
        EntityResidualOathguard lost = fourth()[3];
        for (int t = 1; t <= 40; ++t) tick();
        float remaining = lost.getHealth() * .375F;
        lost.setHealth(remaining);
        world.loadedEntityList.remove(lost);
        world.factory = (x, y, z) -> y <= 8;
        for (int t = 0; t < 160; ++t) tick();
        check(
            row()[3] == null && king.getGuardCount() == 50 && king.ownsSummonedGuard(lost.getUniqueID()),
            "a sealed court cannot spend a vacant seat");
        Object court = get(king, "court");
        int cursor = (int) get(court, "reserveCursor");
        check(cursor != 0 && (int) get(court, "probes") == 0, "bounded reserve search");
        // All eight fixed candidates stay blocked. Only a narrow strip at the west edge reopens.
        world.factory = (x, y, z) -> y < 0 || x >= 8 && y <= 8;
        int next = 40 - (int) get(king, "combatTicks") % 40;
        for (int t = 1; t < next; ++t) tick();
        check((int) get(court, "reserveCursor") == cursor, "no per-tick retries");
        tick();
        EntityResidualOathguard restored = row()[3];
        check(
            restored != null && restored != lost
                && restored.posX < 8
                && restored.posY == 40
                && !restored.isKingSummonDormant()
                && restored.getHealth() == remaining
                && !king.ownsSummonedGuard(lost.getUniqueID()),
            "new safe floor, same awake seat and remaining health");
        check(king.getGuardCount() == 50 && king.isEntityInvulnerable(), "no phantom death on repair");
    }

    private void march() {
        class Marcher extends EntityResidualOathguard {

            int steps;

            Marcher(World world) {
                super(world);
            }

            @Override
            public void playSound(String sound, float volume, float pitch) {
                check(sound.equals(Blocks.planks.stepSound.getStepResourcePath()), "native wood sound");
                steps++;
            }

            void step(int signedSeat) {
                getDataWatcher().updateObject(25, signedSeat);
                func_145780_a(0, 39, 0, Blocks.planks);
            }
        }
        Marcher g = new Marcher(world);
        for (int i = 1; i <= 50; ++i) g.step(-i);
        check(g.steps == 0, "kneeling soldiers are silent");
        for (int i = 1; i <= 50; ++i) g.step(i);
        check(g.steps == 7, "one footfall per file of eight");
        g.step(0);
        check(g.steps == 8, "ordinary platform guard still uses native footsteps");
    }

    private void decreeReload() throws Exception {
        EntityResidualOathguard[] before = fourth();
        for (int t = 0; t < 30; t++) tick();
        king.readEntityFromNBT(save());
        for (int t = 0; t < 41; ++t) tick();
        EntityResidualOathguard[] after = row();
        for (int i = 0; i < 50; ++i) check(
            before[i] == after[i] && !after[i].isKingSummonDormant(),
            "reconcile a mid-decree save without waking a second wave");
        check(king.getGuardCount() == 50 && king.getSkillCastSerial(9) == 1, "do not replay the decree");
    }

    private void vanishedSeat() throws Exception {
        EntityResidualOathguard[] before = fourth();
        for (int i = 0; i < 40; ++i) tick();
        EntityResidualOathguard seat = before[3];
        world.loadedEntityList.remove(seat);
        for (int i = 0; i < 60; i++) tick();
        check(king.getGuardCount() == 50 && king.ownsSummonedGuard(seat.getUniqueID()), "unload is not a death");
        world.loadedEntityList.add(seat);
        for (int i = 0; i < 80; i++) tick();
        check(row()[3] == seat, "late guard chunk keeps its actor");
    }

    private void transferredSeat() throws Exception {
        EntityResidualOathguard g = fourth()[3];
        for (int i = 0; i < 40; ++i) tick();
        g.setHealth(91);
        double x = g.posX, z = g.posZ;
        g.setLocationAndAngles(-2048, 40, 0, 0, 0);
        check(g.posX == x && g.posZ == z, "guard rejects an out-of-court teleport");
        g.setPosition(-2048, 40, 0);
        for (int i = 0; i < 40; ++i) tick();
        check(g.posX == x && g.posZ == z && g.getHealth() == 91, "court retrieves the actual guard");

        NBTTagCompound copy = new NBTTagCompound();
        g.writeEntityToNBT(copy);
        EntityResidualOathguard twin = new EntityResidualOathguard(world);
        twin.readEntityFromNBT(copy);
        set(Entity.class, twin, "entityUniqueID", g.getUniqueID());
        world.spawnEntityInWorld(twin);
        check(twin.battleOwner() == null && !twin.attackEntityFrom(DamageSource.generic, 10000), "duplicate seat");
        world.loadedEntityList.remove(twin);
        EchoSquadArena other = EchoSquadArena.create();
        other.provider.dimensionId = world.provider.dimensionId + 1;
        EntityResidualOathguard foreign = new EntityResidualOathguard(other);
        foreign.readEntityFromNBT(copy);
        check(foreign.isDead && king.getGuardCount() == 50, "no foreign combatant or death credit");

        g.setPosition(-8, 40, 0); // Chunk -1 is unavailable. The ledger must retain a local seat.
        g.isDead = true;
        world.loadedEntityList.remove(g);
        set(world, "missingNeighbor", true); // The foreign destination is never loaded by the court.
        for (int i = 0; i < 160; ++i) tick();
        EntityResidualOathguard replacement = row()[3];
        check(
            replacement != null && replacement.getHealth() == 91
                && !king.ownsSummonedGuard(g.getUniqueID())
                && king.getGuardCount() == 50,
            "replace the lost body at its previous health");
        check(
            replacement.attackEntityFrom(DamageSource.generic, 10000) && king.getGuardCount() == 49,
            "only the replacement can spend this seat");
    }

    private static void initSpeed(EntityPlayer p) {
        p.getAttributeMap()
            .registerAttribute(SharedMonsterAttributes.movementSpeed)
            .setBaseValue(.1);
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
            if (t == 88) check(
                (float) get(player, "magicDamage") == (dodge ? 0 : 24)
                    && (float) get(player, "bypassDamage") == (dodge ? 0 : 24),
                "only the initial catch bypasses armour as magic");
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
        ((Map<UUID, Integer>) get(get(king, "court"), "roster")).put(guard.getUniqueID(), 0);
        check(world.spawnEntityInWorld(guard) && guard.battleOwner() == king, "a live guard owns the strike");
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
                check(king.getCombatPhase() == 3, "phase change interrupts gravity");
                for (int t = 0; t < 59; t++) tick();
                check(king.getLockTicks() == 1, "one remaining transition beat");
                set(king, "nextSkill", 10);
                tick();
            }
        }
    }

    private void driftWire(int slot, boolean atBoundary) throws Exception {
        deck(40);
        king.setEntityId(73);
        player.setEntityId(82);
        player.setPosition(slot == 4 ? 30.5 : atBoundary ? 34.5 : 20.5, 40, atBoundary ? -13.5 : .5);
        cast(slot);
        if (atBoundary) player.setPosition(42.6, 40, -13.5);
        int first = RoyalTechniques.impact(slot, 0), last = RoyalTechniques.end(slot, 0);
        CombatEffects.GravitySignal signal = new CombatEffects.GravitySignal();
        ByteBuf wire = Unpooled.buffer();
        try {
            new CombatEffects.GravitySignal((EntityPlayerMP) player, king, slot, first, true).toBytes(wire);
            check(wire.readableBytes() == 50, "compact local drift frame");
            for (int i = 0; i < 50; ++i) {
                signal.fromBytes(wire.slice(0, i));
                check(!signal.valid, "incomplete drift permit");
            }
            for (int i = 0; i < 256; ++i) {
                signal.fromBytes(
                    wire.setByte(49, i)
                        .duplicate());
                check(signal.valid == (i >= first && i <= last), "reject out-of-window force " + slot);
            }
            wire.setByte(49, first);
            for (int i = 0; i < 128; ++i) {
                signal.fromBytes(
                    wire.setByte(48, i)
                        .duplicate());
                boolean window = i == 2 && first >= 42 && first <= 66 || i == 4 && first >= 32 && first <= 49
                    || i == 12 && first >= 54 && first <= 137;
                check(signal.valid == window, "only documented drift slots may authorize a slide");
            }
            signal.fromBytes(
                wire.setByte(48, slot | 128)
                    .duplicate());
            check(
                signal.valid && signal.edge == 0
                    && signal.drift == slot
                    && signal.start == first
                    && signal.deck
                    && signal.recipient.equals(player.getUniqueID())
                    && signal.victim.equals(signal.recipient)
                    && signal.entity == 73
                    && signal.target == 82,
                "only the subject can inherit this slide");
        } finally {
            wire.release();
        }
        // A local client feeds the drift into normal movement once, regardless of duplicate inputs or clock rewinds.
        set(World.class, world, "isRemote", true);
        king.getDataWatcher()
            .updateObject(26, first);
        RoyalTraction local = RoyalTraction.local(player, king, signal);
        double originX = player.posX, originZ = player.posZ;
        player.rotationYaw = 35;
        player.rotationPitch = -18;
        player.motionX = .17;
        for (int t = first; t <= last; t++) {
            king.getDataWatcher()
                .updateObject(26, t);
            local.predict(player);
            double x = player.posX, z = player.posZ;
            local.predict(player);
            check(
                x == player.posX && z == player.posZ
                    && player.motionX == .17
                    && player.rotationYaw == 35
                    && player.rotationPitch == -18
                    && player.posY == 40,
                "no duplicate travel, aim snap or stolen input");
            check(king.battlefieldContains(player.posX, 40, player.posZ), "native edge clips local force too");
        }
        double distance = Math.hypot(player.posX - originX, player.posZ - originZ);
        if (atBoundary) check(distance > .3 && distance < .4, "local drift ends at the same west boundary");
        else if (slot == 12) check(distance > 1, "moving well applies its own curve");
        else check(Math.abs(distance - 4) < 1e-6, "one four-block slide per cast");
        if (!atBoundary) {
            king.getDataWatcher()
                .updateObject(26, first);
            player.setPosition(originX, 40, originZ);
            RoyalTraction resumed = RoyalTraction.local(player, king, signal);
            resumed.predict(player);
            double x = player.posX, z = player.posZ;
            king.getDataWatcher()
                .updateObject(26, first + 1);
            player.ridingEntity = new EntityBoat(world);
            check(resumed.current(player), "a short ride does not revoke the cast");
            resumed.predict(player);
            player.ridingEntity = null;
            resumed.predict(player);
            check(player.posX == x && player.posZ == z, "a mounted tick cannot move the vehicle or be replayed");
            king.getDataWatcher()
                .updateObject(26, first + 5);
            resumed.predict(player);
            double step = Math.hypot(player.posX - x, player.posZ - z);
            check(step > 0 && step <= .223, "resume one step without catching up skipped ticks");
            if (slot == 4) {
                world.factory = (bx, by, bz) -> by < 0 || bx == 28;
                for (int t = first + 6; t <= last; ++t) {
                    king.getDataWatcher()
                        .updateObject(26, t);
                    resumed.predict(player);
                }
                check(
                    Math.abs(player.boundingBox.minX - 29) < 1e-5 && originX - player.posX <= 4,
                    "a clock jump cannot carry an outward impulse through a real wall");
            }
        }
        king.getDataWatcher()
            .updateObject(26, last + 1);
        check(!local.current(player), "drift expires at the very end of contact");
        king.getDataWatcher()
            .updateObject(26, first);
        king.getDataWatcher()
            .updateObject(18, signal.sequence + 1);
        check(!local.current(player) && RoyalTraction.local(player, king, signal) == null, "stale cast cannot move");
    }

    private void gravityWire() throws Exception {
        EntityPlayerMP observer = (EntityPlayerMP) join();
        player.setEntityId(king.getEntityId() + 1);
        CombatEffects.GravitySignal read = new CombatEffects.GravitySignal();
        ByteBuf bytes = Unpooled.buffer();
        try {
            for (int sequence : new int[] { 0, 12, 31999968, 31999980 }) {
                for (int edge : new int[] { GravitySignal.CAUGHT, GravitySignal.CANCEL, GravitySignal.LANDED }) {
                    new GravitySignal(observer, king, player, sequence, edge).toBytes(bytes.clear());
                    check(bytes.readableBytes() == 65, "fixed gravity frame");
                    read.fromBytes(bytes.duplicate());
                    check(
                        read.valid && read.edge == edge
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
            for (int sequence : new int[] { 32, 44 }) for (int edge = 3; edge < 256; ++edge) {
                new GravitySignal(observer, king, player, sequence, edge).toBytes(bytes.clear());
                read.fromBytes(bytes);
                check(
                    read.valid == (sequence == 32 && edge >= 128 && edge < 145),
                    "only K3 t88..104 can send a recovery pose " + edge);
            }
            for (int low = 0; low < 32; low++) {
                new GravitySignal(observer, king, player, 32 + low, GravitySignal.CAUGHT).toBytes(bytes.clear());
                read.fromBytes(bytes);
                check(read.valid == (low == 0 || low == 12), "only lift slots can bind " + low);
            }
            for (int sequence : new int[] { -32, 32000000 }) {
                new GravitySignal(observer, king, player, sequence, GravitySignal.CAUGHT).toBytes(bytes.clear());
                read.fromBytes(bytes);
                check(!read.valid, "reject non-capture sequence " + sequence);
            }
            player.setEntityId(king.getEntityId());
            new GravitySignal(observer, king, player, 32, GravitySignal.CAUGHT).toBytes(bytes.clear());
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
            if (t == 216) check(
                (float) get(player, "magicDamage") == 62 && (float) get(player, "bypassDamage") == 0,
                "verdict columns are physical and the final spell respects armour");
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

    private void logout(int id) throws Exception {
        king.setEntityId(501);
        deck(40);
        EntityPlayer shifted = join(), rescue = join(), transfer = join(), voidBelow = join(), other = join();
        for (EntityPlayer p : new EntityPlayer[] { player, shifted, rescue, transfer, voidBelow, other })
            p.setPosition(20.5, 40, .5);
        cast(id);
        for (int t = 1; t <= (id == 8 ? 74 : 196); ++t) tick();
        check(grips() == 6 && player.posY > 47, "logout at the apex");
        double height = player.posY;
        shifted.setPosition(21.25, height, .5);
        rescue.setPosition(20.5, 41, .5);
        transfer.dimension++;
        EncounterProgress progress = new EncounterProgress();
        for (EntityPlayer p : new EntityPlayer[] { shifted, rescue, transfer })
            progress.logout(new PlayerEvent.PlayerLoggedOutEvent(p));
        check(
            shifted.posY == height && rescue.posY == 41 && transfer.posY == height,
            "never undo a rescue, horizontal teleport or dimension change");
        world.factory = (x, y, z) -> false;
        progress.logout(new PlayerEvent.PlayerLoggedOutEvent(voidBelow));
        check(voidBelow.posY == height, "do not lower into a void");
        world.factory = (x, y, z) -> y < 0 || y == 1;
        EntityPlayerMP old = (EntityPlayerMP) player;
        MotionWire wire = allocate(MotionWire.class);
        MotionLink link = allocate(MotionLink.class);
        link.closed = true;
        set(wire, "netManager", link);
        wire.playerEntity = old;
        old.playerNetServerHandler = wire;
        old.motionY = -.4;
        old.fallDistance = 9;
        try {
            progress.logout(new PlayerEvent.PlayerLoggedOutEvent(old));
            check(
                old.posY == 42 && old.boundingBox.minY == 42
                    && old.motionY == 0
                    && old.fallDistance == 0
                    && old.onGround
                    && wire.locations == 0
                    && wire.held == 0,
                "save on the new solid floor without S08");
            check(grips() == 1 && other.posY == height && damage() == 24, "leave the other player captured");
            old.setPosition(30, 45, 2);
            progress.logout(new PlayerEvent.PlayerLoggedOutEvent(old));
            check(old.posY == 45, "logout is consumed exactly once");
        } finally {
            old.playerNetServerHandler = null;
        }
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
        check(
            damage() == 24 && player.posY == (replaced ? 47.5 : 40),
            "lower a closed connection locally but never change a replaced body");
    }

    private void abandonedCourt() throws Exception {
        world.spawnEntityInWorld(king);
        EntityResidualOathguard summon = new EntityResidualOathguard(world);
        summon.initialize("court", 0, 1, 40, 0);
        world.spawnEntityInWorld(summon);
        EntityPlayer other = join();
        cast(EntitySilentKing.SKILL_SEAL);
        tick();
        float health = king.getHealth();
        king.setTarget(player);
        king.setAttackTarget(player);
        king.setRevengeTarget(player);
        king.setTarget(summon);
        king.setAttackTarget(summon);
        king.setRevengeTarget(summon);
        check(
            king.getEntityToAttack() == player && king.getAttackTarget() == player && king.getAITarget() == player,
            "a forced creature target cannot replace a challenger");
        check(
            !king.attackEntityFrom(DamageSource.causeMobDamage(summon), 10)
                && !king.attackEntityFrom(new EntityDamageSourceIndirect("summon", summon, player), 10),
            "a creature cannot substitute for its owner");
        player.setPosition(200, 40, 0);
        BattleRounds.finish(world);
        check(king.canBeCollidedWith() && king.getHealth() == health && king.getSkillId() == 6, "teammate remains");
        other.setPosition(200, 40, 0);
        king.setHealth(0);
        check(
            king.getHealth() == health && !king.canBeCollidedWith() && king.isEntityInvulnerable(),
            "already protected between departure and world end");
        BattleRounds.finish(world);
        check(
            king.awaitingChallenge() && !king.canBeCollidedWith()
                && king.isEntityInvulnerable()
                && king.getHealth() == EntitySilentKing.MAX_HEALTH
                && king.getSkillId() == EntitySilentKing.SKILL_NONE
                && king.getEntityToAttack() == null
                && king.getAttackTarget() == null
                && king.getAITarget() == null
                && king.battleRound() == 1,
            "a creature left behind cannot keep the wounded king in combat");
        player.setPosition(10, 40, 0);
        check(!king.attackEntityFrom(DamageSource.causePlayerDamage(player), 10), "no hit before reawakening");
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

    private EntityPlayer join() throws Exception {
        EntityPlayer late = allocate(player.getClass());
        invoke(late, "init", new Class<?>[] { EchoSquadArena.class }, world);
        initSpeed(late);
        set(Entity.class, late, "entityUniqueID", UUID.randomUUID());
        late.setPosition(10, 40, 0);
        world.loadedEntityList.add(late);
        return late;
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

    private void death() throws Exception {
        cast(10);
        king.setHealth(0);
        king.onDeath(DamageSource.generic);
        check(
            !king.isEntityAlive() && field(3) == null && field(0) == null && king.getSkillId() == 0,
            "death clears verdict");
    }

    private void reflection() throws Exception {
        set(player, "reflect", true);
        cast(6);
        for (int i = 0; i < 96; i++) tick();
        check(
            king.isDead && king.getSkillId() == 0 && field(0) == null && damage() == 22,
            "reflected removal cancels the following teeth");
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
            if (id == 8 || id == 10 || id == 12) cast(id);
            else invoke(king, "announceSkill", new Class<?>[] { int.class }, id);
            for (int i = 1; i <= EntitySilentKing.CAST_SLOTS; i++)
                check(king.getSkillCastSerial(i) == (i < 6 || i > id ? 63 : 0), "independent 6-bit serial " + i);
        }
    }

    private void fixedThrone() throws Exception {
        world.spawnEntityInWorld(king);
        king.setPosition(-2, 40, 1);
        set(king, "nextSkill", 16);
        set(king, "rotation", 4);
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
