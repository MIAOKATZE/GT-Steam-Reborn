// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;

/** Offline production profiles, selection boundaries, site ownership and the actual server hit predicates. */
public final class EchoSquadContracts {

    private EchoSquadContracts() {}

    public static void verify() throws Exception {
        profiles();
        crowd();
        EchoSquadArena.verify();
        System.out.println("ECHO SQUADS PASS 22 moves across clear, sidestep, cover and creative targets");
    }

    private static void profiles() throws Exception {
        int species = 0, moves = 0;
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired() || kind.isRitual() || kind.isHeavy() || kind == EchoKind.DO02) continue;
            JsonObject profile = AuthoredEchoAbilities.profile(kind);
            if (profile.has("stats")) check(
                profile.getAsJsonObject("stats")
                    .get("health")
                    .getAsFloat() == kind.maxHealth,
                "configured vitality " + kind);
            check(
                profile.get("code")
                    .getAsString()
                    .equals(kind.code),
                "profile " + kind);
            int index = 0;
            for (JsonElement skill : profile.getAsJsonArray("skills")) {
                checkSkill(kind, ++index, skill.getAsJsonObject());
                moves++;
            }
            species++;
        }
        check(species == 21 && moves == 22, "11 ordinary, 10 elite and the two ranges of DI11");
        check(EchoSquadCombat.select(EchoKind.DI11, 3.6) == 1, "close lash");
        check(EchoSquadCombat.select(EchoKind.DI11, 3.61) == 2, "ranged discharge");
        check(!EchoSquadCombat.canStrike(EchoKind.DI07, 9, 18, 0), "spent carrier closes to pulse range");
        check(EchoSquadCombat.canStrike(EchoKind.DI07, 4, 18, 0), "carrier remains dangerous without summons");
        check(EchoSquadCombat.canStrike(EchoKind.DI07, 15, 18, 1), "last brood");
        check(!EchoSquadCombat.canStrike(EchoKind.DR20, 2, 6, 8), "bell must reposition");
        check(!EchoSquadCombat.canStrike(EchoKind.DI01, 2, 6, 8), "singularity must reposition");
        String root = "echo:r7:42:site:1:0";
        String[] allies = { root, root + ":spawn:left", root + ":spawn:right" };
        for (String first : allies) {
            for (String second : allies) check(EchoSquadCombat.sameSite(first, second), "same site");
            for (String other : new String[] { "", root + "0", root + "0:spawn:left", root + ":2:spawn:left" }) {
                check(!EchoSquadCombat.sameSite(first, other), "unrelated site");
                check(!EchoSquadCombat.sameSite(other, first), "symmetric isolation");
            }
        }
        NBTTagCompound saved = new NBTTagCompound();
        saved.setInteger("echoMends", Integer.MAX_VALUE);
        saved.setInteger("echoMendLock", 200);
        EchoSquadCombat restored = new EchoSquadCombat(null, null);
        restored.read(saved);
        NBTTagCompound out = new NBTTagCompound();
        restored.write(out);
        check(out.getInteger("echoMends") == 3 && out.getInteger("echoMendLock") == 120, "bounded heal history");
        guard();
    }

    private static void checkSkill(EchoKind kind, int index, JsonObject skill) {
        double range = skill.get("range")
            .getAsDouble();
        int duration = skill.get("duration")
            .getAsInt();
        check(
            duration > 0 && duration <= 240
                && skill.get("cooldown")
                    .getAsInt() > 0,
            "cadence " + kind);
        check(EchoSquadCombat.select(kind, range) == index, "selection " + kind);
        check(EchoSquadCombat.canStrike(kind, range, range, 8), "inclusive reach " + kind);
        check(!EchoSquadCombat.canStrike(kind, range + .01, range, 8), "out of reach " + kind);
        if (index == 1) check(
            skill.get("clip")
                .getAsString()
                .equals(kind.skillClip),
            "animation " + kind);
        int strikes = 0, last = 0, previousImpact = -10;
        for (JsonElement element : skill.getAsJsonArray("events")) {
            JsonObject event = element.getAsJsonObject();
            String type = event.get("type")
                .getAsString();
            int at = event.get("at")
                .getAsInt();
            check(at >= last && at < duration, "ordered timeline " + kind);
            last = at;
            if (type.equals("vfx")) continue;
            int warnAt = (int) AuthoredEchoAbilities.number(event, "warn_at", 0);
            check(warnAt >= 0 && at - warnAt >= 10, "windup " + kind);
            if (type.equals("summon")) {
                check(
                    kind == EchoKind.DI07 && event.get("count")
                        .getAsInt() <= 3,
                    "brood cap");
                continue;
            }
            if (type.equals("pull")) {
                check(
                    event.get("duration")
                        .getAsInt() <= 6,
                    "bounded pull");
                continue;
            }
            check(type.equals("damage") || type.equals("projectile"), "known strike " + kind);
            check(at - previousImpact >= 10, "separate vanilla hurt windows " + kind);
            previousImpact = at;
            check(
                event.get("amount")
                    .getAsDouble() > 0,
                "positive damage " + kind);
            for (int angle = 0; angle < 360; angle += 15) {
                double x = -31.75, z = 48.25;
                double dx = Math.cos(Math.toRadians(angle)), dz = Math.sin(Math.toRadians(angle));
                double tx = x + dx * range * .95, tz = z + dz * range * .95;
                CombatGeometry g = AuthoredEchoAbilities.geometry(event, x, z, tx, 56, tz);
                check(g.radius > 0 && g.radius > g.inner, "nonempty attack " + kind);
                check(!g.contains(tx, 64, tz), "different floor " + kind);
                check(!g.contains(tx + dz * 12, 56, tz - dx * 12), "escape route " + kind);
                if (g.shape == CombatGeometry.RING) {
                    check(!g.contains(g.x, 56, g.z), "safe center " + kind);
                    check(g.contains(g.x + (g.radius + g.inner) / 2, 56, g.z), "ring body " + kind);
                }
                if (g.shape == CombatGeometry.LINE) {
                    check(g.contains((g.x + g.tx) / 2, 56, (g.z + g.tz) / 2), "continuous line " + kind);
                }
                if (g.shape == CombatGeometry.CONE) {
                    check(!g.contains(g.x * 2 - g.tx, 56, g.z * 2 - g.tz), "open rear " + kind);
                }
            }
            strikes++;
        }
        check(strikes >= 1 && strikes <= 3, "bounded offensive sequence " + kind);
    }

    /** Real collision dispatch. Only the tracker urgency of a routine shove may differ from vanilla. */
    private static void crowd() throws Exception {
        EchoSquadArena world = EchoSquadArena.create();
        EntityPlayer player = (EntityPlayer) world.playerEntities.get(0);
        EntityResidualOathguard a = new EntityResidualOathguard(world), b = new EntityResidualOathguard(world);
        a.onGround = b.onGround = true;
        push(a, b, true, "platform guards");
        a.configureKingSummon(a.getUniqueID(), false, false);
        b.configureKingSummon(b.getUniqueID(), false, false);
        push(a, b, true, "different kings");
        b.configureKingSummon(a.getUniqueID(), false, false);
        push(a, b, false, "same king");
        push(a, player, true, "player");
        a.onGround = false;
        push(a, b, true, "airborne");
        a.onGround = true;
        b.setJumping(true);
        push(a, b, true, "jump");
        b.setJumping(false);
        a.ridingEntity = player;
        push(a, b, true, "mounted");
        a.ridingEntity = null;
        b.hurtTime = 2;
        push(a, b, true, "hurt");
        b.hurtTime = 0;
        a.velocityChanged = true;
        push(a, b, true, "knockback");
        check(a.velocityChanged, "knockback still pending");
        a.velocityChanged = false;
        set(b, "swing", new CombatGeometry(CombatGeometry.LINE, 0, 40, 0, 1, 0, 1, 0));
        push(a, b, true, "strike");

        // Client time can be reconstructed from sparse stamps. The server still sees every exact age.
        a.initialize("court", 0, -.5, 40, 0);
        a.activateKingSummon(player);
        Class<?>[] signature = { EntityPlayer.class };
        int stamp = 0;
        for (int age = 0; age <= EntityResidualOathguard.RECOVERED; age++) {
            world.getWorldInfo()
                .incrementTotalWorldTime(300 + age);
            invoke(a, "engage", signature, player);
            int next = a.getDataWatcher()
                .getWatchableObjectInt(22);
            check(a.getVisualPhaseTicks() == age, "summoned guard age " + age);
            check(
                (next != stamp) == (age % 20 == 0 || age == EntityResidualOathguard.RECOVERED),
                "guard metadata " + age);
            stamp = next;
        }
        check(stamp == EntityResidualOathguard.RECOVERED, "guard returns to a constant clock");

        EntityOldEcho queen = new EntityOldEcho(world);
        queen.initializeEcho(EchoKind.DC08, "hive", 0, 40, 0, false);
        CombatGeometry[] sites = new HiveFormation(queen, 12, 1, 0, 0).sites;
        for (int i = 0; i < 3; i++)
            check(HiveBrood.spawn(queen, player, i == 2 ? 11 : 12, sites[i], i, true), "spawn " + i);
        EntityOldEcho x = (EntityOldEcho) world.loadedEntityList.get(0);
        EntityOldEcho y = (EntityOldEcho) world.loadedEntityList.get(1);
        push(x, y, false, "cruising workers");
        int mark = 0;
        for (int age = 0; age <= 63; age++) {
            world.getWorldInfo()
                .incrementTotalWorldTime(400 + age);
            x.skill(1, age);
            int next = x.getDataWatcher()
                .getWatchableObjectInt(27);
            check(x.getSkillTicks() == age && (next != mark) == (age % 20 == 0), "brood metadata " + age);
            mark = next;
        }
        x.skill(0, 0);
        check(
            x.getSkillTicks() == 0 && x.getDataWatcher()
                .getWatchableObjectInt(27) == 0,
            "brood release");
        push(x, (Entity) world.loadedEntityList.get(2), true, "other brood");
        y.skill(1, 10);
        push(x, y, true, "dive");
        y.skill(0, 0);
        set(y, "broodRound", 1);
        push(x, y, true, "next round");
        set(y, "broodRound", 0);
        set(y, "summoner", a.getUniqueID());
        push(x, y, true, "different queens");
    }

    private static void push(Entity a, Entity b, boolean urgent, String label) {
        a.setPosition(0, 40, 0);
        b.setPosition(1, 40, 0);
        for (int flags = 0; flags < 4; flags++) {
            boolean first = (flags & 1) != 0, second = (flags & 2) != 0;
            a.isAirBorne = first;
            b.isAirBorne = second;
            a.motionX = b.motionX = 0;
            a.motionY = .2;
            b.motionY = -.3;
            a.applyEntityCollision(b);
            check(a.isAirBorne == (first || urgent) && b.isAirBorne == (second || urgent), label + " flags " + flags);
            check(a.motionX == -.05F && b.motionX == .05F && a.motionY == .2 && b.motionY == -.3, label + " impulses");
        }
    }

    private static void guard() throws Exception {
        Class<?>[] signature = { boolean.class, double.class, double.class, double.class, double.class, double.class };
        for (boolean thrust : new boolean[] { true, false }) {
            CombatGeometry area = (CombatGeometry) invoke(
                EntityResidualOathguard.class,
                null,
                "swingArea",
                signature,
                thrust,
                0D,
                48D,
                0D,
                0D,
                3D);
            check(area.contains(0, 48, 3), "guard front");
            check(!area.contains(0, 48, -1), "guard rear");
            check(area.contains(1.5, 48, 2) != thrust, "sidestep thrust vs sweep");
            check(area.contains(0, 48, 4) == thrust, "thrust has longer reach");
            reflectedSwing(thrust);
        }
    }

    private static void reflectedSwing(boolean thrust) throws Exception {
        EchoSquadArena world = EchoSquadArena.create();
        EntityPlayer first = (EntityPlayer) world.playerEntities.get(0);
        EntityPlayer second = allocate(first.getClass());
        invoke(second, "init", new Class<?>[] { EchoSquadArena.class }, world);
        set(first, "reflect", true);
        EntityResidualOathguard guard = new EntityResidualOathguard(world);
        guard.initialize("lake", 1, -.5, 40, 0);
        guard.activateKingSummon(first);
        set(guard, "swingSerial", thrust ? 1 : 0);
        Class<?>[] signature = { EntityPlayer.class };
        for (int tick = 0; tick <= EntityResidualOathguard.WINDUP; tick++) invoke(guard, "engage", signature, first);
        check(guard.isDead && (float) get(first, "damage") == (thrust ? 9 : 7), "lethal reflection on contact");
        check(!first.velocityChanged && (float) get(second, "damage") == 0, "no push or second hit after death");
    }
}
