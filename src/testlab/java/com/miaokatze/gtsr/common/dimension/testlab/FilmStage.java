// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtTrial;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoTrial;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveBrood;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveTrial;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverTrial;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.KingTrial;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** Select the next cast on an authored, naturally ticking boss. Never drive AI, damage or animation ticks. */
final class FilmStage {

    final RaidArena site = new RaidArena();
    final RaidArena.Arena arena;
    EntityEncounterBase boss;
    private EntitySilentKing king;
    private EntityOldEcho echo;
    private Object combat;
    private boolean mission;
    boolean convulsed;
    private boolean staging;
    private double bossX;

    private double originX, originY, originZ;

    FilmStage(String code) {
        arena = switch (code) {
            case "do-01" -> RaidArena.Arena.TRIBUNAL;
            case "do-02" -> RaidArena.Arena.CAUSAL_OBSERVER;
            case "dc-02" -> RaidArena.Arena.FOUNDRY;
            case "dc-08" -> RaidArena.Arena.HIVE;
            case "dc-10" -> RaidArena.Arena.KING;
            default -> throw new IllegalArgumentException("Unsupported film arena " + code);
        };
    }

    boolean bind(WorldServer world, EntityPlayerMP actor, Map<String, Object> report) throws Exception {
        String owner = site.owner();
        if (arena == RaidArena.Arena.KING) {
            int[] anchor = site.anchor();
            int x = anchor[0], z = anchor[2];
            ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(world);
            if (!data.created(owner, "king")) {
                int[] bounds = ForgottenLakeEncounterStructure.encounterDimensions(world, x, z);
                ForgottenLakeEncounterStructure.initializeChunk(world, x, z, bounds[0], bounds[1], x >> 4, z >> 4);
            }
            for (Object o : world.loadedEntityList) {
                if (o instanceof EntitySilentKing k && owner.equals(k.getEncounterId()) && k.isEntityAlive()) {
                    king = k;
                    break;
                }
            }
            if (king == null) return false;
            require(data.layoutVersion(owner) == 4 && data.created(owner, "king"), "Expected generated V4 king");
            report.put("layout", 4);
            boss = king;
        } else if (arena.archive()) {
            if (actor.capabilities.disableDamage) return false;
            if (!mission) {
                require(FictionCinematic.begin(actor, site.project(), tribunal()), "Native archive challenge rejected");
                mission = true;
            }
            String encounter = (tribunal() ? ObserverCombat.COURT_PREFIX : ObserverCombat.PREFIX) + owner;
            for (Object raw : world.loadedEntityList) {
                if (!(raw instanceof EntityOldEcho body) || !encounter.equals(body.getEncounterId())) continue;
                echo = body;
                combat = TestLabReflect.field(echo, tribunal() ? "court" : "observer");
                if (combat == null) return false;
                TestLabReflect.set(combat, "delay", 10);
                if (body.awakening()) return false;
                boss = body;
                originX = echo.posX;
                originY = echo.posY;
                originZ = echo.posZ;
                break;
            }
            if (boss == null) return false;
        } else {
            if (!site.inside(actor)) return false;
            if (!mission) {
                report.put("mission", RemasterRuntime.completeBossMission(actor));
                mission = true;
            }
            RemasterRuntime.BossStatus status = RemasterRuntime.bossStatus(world, owner);
            if (status == null || !(world.getEntityByID(status.entityId) instanceof EntityOldEcho body)) return false;
            require(arena.code.equals(status.bossCode) && owner.equals(body.getEncounterId()), "Wrong site owner");
            report.put("revival", body.getRevivalTicks());
            if (body.getIndustrialBossStage() != 2) return false;
            require(body.getHealth() == arena.max, "Incomplete revival");
            echo = body;
            combat = TestLabReflect.field(echo, "industrialCombat");
            originX = echo.posX;
            originY = echo.posY;
            originZ = echo.posZ;
            boss = body;
        }
        require(Math.abs(world.getCelestialAngle(0) - .235) < .001, "Expected fixed dusk");
        report.put(
            king != null ? "king" : "echo",
            boss.getUniqueID()
                .toString());
        return true;
    }

    void idle() throws Exception {
        if (king != null) {
            require(boss.isEntityAlive(), "Lost the arena boss");
            KingTrial.idle(king);
        } else if (echo.isEntityAlive() && skill() == 0) {
            TestLabReflect.set(combat, arena.archive() ? "delay" : "cooldown", 10);
            // During the two-client barrier the free selector would walk the foundry off its starting mark.
            // Condition only the starting pose. No positioning or suppression while any technique is active.
            if (staging && !arena.archive() && !hive()) echo.setPosition(originX + bossX, originY, originZ);
        }
    }

    boolean tribunal() {
        return arena == RaidArena.Arena.TRIBUNAL;
    }

    boolean observer() {
        return arena == RaidArena.Arena.CAUSAL_OBSERVER;
    }

    boolean hive() {
        return arena == RaidArena.Arena.HIVE;
    }

    /** Remove unrelated roaming mobs on the test marks only. Keep the owner, guards and summoned brood. */
    int clearRoamers(double x, double y, double z) {
        AxisAlignedBB area = AxisAlignedBB.getBoundingBox(x - 36, y - 4, z - 36, x + 36, y + 7, z + 36);
        int cleared = 0;
        for (Object raw : boss.worldObj.getEntitiesWithinAABB(EntityOldEcho.class, area)) {
            if (raw instanceof EntityOldEcho mob && mob.getKind()
                .isMinor() && !mob.isSummonedEcho()) {
                mob.setDead();
                cleared++;
            }
        }
        return cleared;
    }

    void reset(RoyalTake shot) throws Exception {
        convulsed = false;
        bossX = shot.bossX;
        staging = true;
        if (king != null) {
            KingTrial.reset(king, shot.phase);
            KingTrial.prepare(king, shot.skill, null);
        } else if (arena.archive()) {
            require(echo.isEntityAlive(), "Missing archive boss");
            if (observer()) ObserverTrial.reset(echo);
            else if ("C11-side".equals(shot.key) || "verdict".equals(System.getProperty("gtsr.testlab.raid.lane")))
                TestLabReflect.invoke(combat, "cancel", new Class<?>[0]);
            else CourtTrial.reset(echo);
            echo.setPositionAndUpdate(originX, originY, originZ);
            if (!tribunal()) {
                TestLabReflect.set(echo, "resistanceClock", 0);
            }
            TestLabReflect.invoke(
                echo,
                "restoreHealth",
                new Class<?>[] { float.class },
                echo.getMaxHealth() * (shot.reactorAt >= 0 ? .08F : (5 - shot.phase) * .25F));
        } else {
            if (hive()) HiveTrial.reset(echo);
            else {
                TestLabReflect.invoke(combat, "cancel", new Class<?>[0]);
                TestLabReflect.invoke(combat, "enteredPhase", new Class<?>[0]);
            }
            require(
                echo.worldObj
                    .getCollidingBoundingBoxes(
                        echo,
                        echo.boundingBox.getOffsetBoundingBox(
                            originX + shot.bossX - echo.posX,
                            originY - echo.posY,
                            originZ - echo.posZ))
                    .isEmpty(),
                "Blocked boss mark");
            echo.setPositionAndUpdate(originX + shot.bossX, originY, originZ);
            TestLabReflect.invoke(
                echo,
                "restoreHealth",
                new Class<?>[] { float.class },
                echo.getMaxHealth() * (5 - shot.phase) * .25F);
        }
        idle();
        require(phase() == shot.phase, "Wrong staged phase");
    }

    /** Live encounter footprints, read only by the server recorder. No transmission to the observers. */
    CombatGeometry[] footprints() throws Exception {
        if (king != null) return (CombatGeometry[]) TestLabReflect
            .field(king, skill() == EntitySilentKing.SKILL_VERDICT ? "verdictFields" : "fields");
        if (!arena.archive()) return EchoTrial.footprints(echo);
        // CourtClock projects all areas from one immutable anchor. The old per-plane array no longer exists.
        if (tribunal()) return new CombatGeometry[] { courtAnchor() };
        return (CombatGeometry[]) TestLabReflect.field(combat, "marks");
    }

    void cast(RoyalTake shot, EntityPlayer actor) throws Exception {
        require(boss.canEntityBeSeen(actor) && phase() == shot.phase, "Unready boss or obstructed mark");
        staging = false;
        if (king != null) KingTrial.cast(king, shot.skill, actor);
        else {
            if (!arena.archive()) {
                require(echo.getPhaseLockTicks() == 0, "Industrial phase locked");
                echo.setAttackTarget(actor);
            }
            EchoTrial.cast(echo, shot.skill, actor);
        }
        require(skill() == shot.skill, "Skill did not start");
    }

    void sample(RoyalTake shot, EntityPlayer actor, int age, Map<String, Object> out) {
        if ("H12-clear".equals(shot.key) && (age == 200 || age == 312)) HiveTrial.sweep(echo, actor, age, out);
        if (king != null) KingTrial.sample(king, actor, shot.skill, age, out);
        else EchoTrial.sample(echo, actor, shot.skill, age, out);
    }

    /** Only for moving between TestLab sets. Never fabricate a kill or loot to leave the project plaza. */
    void retire() throws Exception {
        if (boss == null) return;
        if (king != null) {
            TestLabReflect.invoke(king, "cancelAttacks", new Class<?>[0]);
        } else {
            TestLabReflect.invoke(echo, "stopEffects", new Class<?>[0]);
            if (arena.archive()) {
                FictionTimeline timeline = FictionTimeline.get(echo.worldObj);
                require(timeline.fighting(), "Lost the live archive fight");
                TestLabReflect.set(timeline, "battle", null);
                timeline.markDirty();
                echo.setDead();
            }
        }
    }

    /** Sample the live server state, not the starter's advertised lifetime. */
    boolean reinforced(String key) {
        if ("K9".equals(key)) return king.getGuardCount() > 0 && king.isEntityInvulnerable();
        if ("F2".equals(key)) return echo.foundryArmored();
        if ("H5".equals(key)) {
            for (Object entity : echo.worldObj.loadedEntityList) {
                if (entity instanceof EntityOldEcho child && child.isEntityAlive()
                    && HiveBrood.blessed(child)
                    && child.battleOwner() == echo) return true;
            }
            return false;
        }
        int mask = switch (key) {
            case "M2" -> ObserverCombat.SKIPPING;
            case "M3" -> ObserverCombat.WHITE;
            case "M9" -> ObserverCombat.REVERSED;
            default -> 0;
        };
        return (echo.getDataWatcher()
            .getWatchableObjectInt(16) & mask) != 0;
    }

    int skill() {
        return RaidArena.skill(boss);
    }

    int phase() {
        return king != null ? king.getCombatPhase() : echo.getCombatPhase();
    }

    int clock() {
        return king != null ? king.getSkillTicks() : echo.getSkillTicks();
    }

    int meteor() {
        return king != null ? king.getMeteorTicks() : -1;
    }

    int pending() {
        return hive() ? echo.hiveVoiceMask() : 0;
    }

    private CombatGeometry courtAnchor() throws ReflectiveOperationException {
        return (CombatGeometry) TestLabReflect.field(combat, "basis");
    }

    String judgment(int tick, EntityPlayer actor) throws ReflectiveOperationException {
        CombatGeometry g = courtAnchor();
        // Record the same origin and axis as the server. Use the live clock for moving areas and personal marks.
        return tick + "\t"
            + echo.getVisualClip()
            + "\t"
            + echo.courtSentences(actor)
            + "\t"
            + skill()
            + "\t"
            + clock()
            + "\t"
            + (g == null ? "" : g.x + "," + g.y + "," + g.z + "," + g.tx + "," + g.tz);
    }

    String archive(int tick, RoyalTake take) throws Exception {
        if (tick == take.reactorAt && tick >= 0) {
            double z = Math.floor(echo.posZ) + 18.5;
            Object blast = TestLabRuinsReactor.blast(echo.worldObj, echo.posX, Math.floor(echo.posY) + 1.5, z, 25F);
            TestLabReflect.call(blast, "doExplosion");
            for (long[] row : (long[][]) TestLabReflect.field(blast, "destroyedBlockPositions"))
                require(row == null, "IC2 attempted to damage arena");
            require(echo.hasReactorScar() && "death_b".equals(echo.getVisualClip()), "No reactor finish");
        }
        if (take.fieldAt >= 0) {
            require(!echo.hasReactorScar(), "1225 must not leave a reactor scar");
            convulsed |= echo.isConvulsing();
        }
        CombatGeometry mark = footprints()[0];
        int locked = mark == null ? 0 : 1;
        String samples = mark == null ? "" : mark.x + "," + mark.z;
        return tick + "\t"
            + echo.getVisualClip()
            + "\t"
            + echo.getHealth()
            + "\t"
            + echo.isConvulsing()
            + "\t"
            + echo.resistsConvulsion()
            + "\t"
            + echo.hasReactorScar()
            + "\t"
            + locked
            + "\t"
            + samples;
    }

    int exposure() {
        if (arena.archive()) return 0;
        if (hive()) return echo.hiveExposureTicks();
        return echo == null ? 0 : echo.foundryExposureTicks();
    }

    static int clientClock(Entity body, int skill) {
        if (body instanceof EntitySilentKing k) return k.getSkillTicks();
        return body instanceof EntityOldEcho e ? e.getSkillTicks() : -1;
    }
}
