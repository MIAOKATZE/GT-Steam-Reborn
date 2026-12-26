// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.Arrays;
import java.util.Map;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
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
    private EntityOldEcho selected;
    private int brood;
    volatile int target = -1;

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
        if (arena.archive()) {
            if (echo.isEntityAlive() && skill() == 0) TestLabReflect.set(combat, "delay", 10);
            return;
        }
        require(boss.isEntityAlive(), "Lost the arena boss");
        if (king != null) {
            if (skill() == 0) TestLabReflect.set(king, "nextSkill", 10);
            if (phase() == 4) TestLabReflect.set(king, "guardWaveTicks", 0);
        } else if (skill() == 0) {
            // Stay in the idle selector rather than approach(). No fake exposed-core flag or position corrections.
            TestLabReflect.set(combat, "cooldown", 0);
            Arrays.fill((int[]) TestLabReflect.field(combat, "skillCooldown"), 2);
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
        target = -1;
        selected = null;
        brood = 0;
        if (king != null) {
            NBTTagCompound state = new NBTTagCompound();
            king.writeEntityToNBT(state);
            state.setInteger("state", EntitySilentKing.ACTIVE);
            state.setString("CustomName", "缄王");
            state.setBoolean("initialGuards", true);
            state.setInteger("kingPhase", shot.phase);
            // One independent target per camera. Within a take, every refresh is a real shot.
            if (shot.gun != null) state.setInteger("singularityWindow", 0);
            state.setInteger("guardWaveTicks", 0);
            state.setInteger("lockTicks", 0);
            state.setFloat("HealF", EntitySilentKing.MAX_HEALTH * (5 - shot.phase) * .25F);
            king.readEntityFromNBT(state);
        } else if (arena.archive()) {
            require(echo.isEntityAlive(), "Missing archive boss");
            // Reset only the current action. A player's marks persist for this life.
            TestLabReflect.invoke(combat, "cancel", new Class<?>[0]);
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
            require(
                Boolean.TRUE.equals(
                    TestLabReflect.invoke(
                        combat,
                        "unlocked",
                        new Class<?>[] { boolean.class, int.class, int.class },
                        hive(),
                        shot.phase,
                        shot.skill)),
                "Locked skill");
            TestLabReflect.invoke(combat, "cancel", new Class<?>[0]);
            TestLabReflect.invoke(combat, "enteredPhase", new Class<?>[0]);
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
        return (CombatGeometry[]) TestLabReflect
            .field(combat, tribunal() ? "zones" : observer() ? "marks" : "warnings");
    }

    void cast(RoyalTake shot, EntityPlayer actor) throws Exception {
        require(boss.canEntityBeSeen(actor) && phase() == shot.phase, "Unready boss or obstructed mark");
        if (king != null) {
            require(king.getGuardCount() == 0 && king.getLockTicks() == 0, "King unavailable");
            if (shot.skill == EntitySilentKing.SKILL_CROWN) {
                TestLabReflect.invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, actor);
                require(meteor() == 0, "Meteor did not start");
                return;
            }
            TestLabReflect
                .invoke(king, "beginSkill", new Class<?>[] { int.class, EntityPlayer.class }, shot.skill, actor);
        } else if (arena.archive()) {
            int[] rotation = ((int[][]) TestLabReflect.field(combat, tribunal() ? "ORDER" : "ROTATIONS"))[shot.phase
                - 1];
            int index = 0;
            while (index < rotation.length && rotation[index] != shot.skill) index++;
            boolean stasis = tribunal() && shot.skill == CourtClock.STASIS && shot.phase == 4;
            require(stasis || index < rotation.length, "Skill not in this phase");
            TestLabReflect.set(combat, "lastPhase", shot.phase);
            TestLabReflect.set(combat, "cursor", stasis ? 0 : index);
            if (tribunal()) {
                TestLabReflect
                    .invoke(combat, "begin", new Class<?>[] { EntityPlayer.class, boolean.class }, actor, stasis);
            } else {
                TestLabReflect.set(combat, "focus", actor);
                TestLabReflect.invoke(combat, "begin", new Class<?>[0]);
            }
        } else {
            if (hive() && (shot.skill == 5 || shot.skill == 10)) {
                // Start at the last wave of the call. Real placement and ownership rules apply, including spawn caps.
                TestLabReflect.invoke(combat, "wave", new Class<?>[] { CombatGeometry.class, int.class }, null, 7);
                for (int i = 0; i < 7; i++) {
                    TestLabReflect.invoke(combat, "summonNext", new Class<?>[] { CombatGeometry.class }, (Object) null);
                }
                brood = ((java.util.List<?>) TestLabReflect.invoke(combat, "liveBrood", new Class<?>[0])).size();
                require(brood >= 6, "Insufficient indexed brood for a control and reserve");
            }
            require(echo.getPhaseLockTicks() == 0 && echo.getAttackTarget() == actor, "No active boss target");
            require(
                Boolean.TRUE.equals(
                    TestLabReflect.invoke(
                        combat,
                        "reaches",
                        new Class<?>[] { int.class, EntityPlayer.class, double.class },
                        shot.skill,
                        actor,
                        Math.hypot(actor.posX - echo.posX, actor.posZ - echo.posZ))),
                "Target out of cast range");
            TestLabReflect
                .invoke(combat, "prepare", new Class<?>[] { int.class, EntityPlayer.class }, shot.skill, actor);
        }
        require(skill() == shot.skill, "Skill did not start");
        if (shot.breakVoice > 0) {
            Object choir = TestLabReflect.field(combat, "choir");
            selected = (EntityOldEcho) TestLabReflect
                .invoke(choir, "voice", new Class<?>[] { int.class }, shot.breakVoice);
            require(selected != null, "Requested voice missing");
            target = selected.getEntityId();
        }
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

    int initialBrood() {
        return brood;
    }

    int warning() {
        return selected == null ? 0 : selected.hiveVoice();
    }

    float targetHealth() {
        return selected == null ? -1 : selected.getHealth();
    }

    String judgment(int tick, EntityPlayer actor) throws Exception {
        int count = (int) TestLabReflect.field(combat, "count");
        CombatGeometry[] zones = (CombatGeometry[]) TestLabReflect.field(combat, "zones");
        StringBuilder planes = new StringBuilder();
        for (int i = 0; i < count; i++) {
            CombatGeometry g = zones[i];
            if (i > 0) planes.append(';');
            planes.append(g.x)
                .append(',')
                .append(g.z)
                .append(',')
                .append(g.tx)
                .append(',')
                .append(g.tz);
        }
        return tick + "\t"
            + echo.getVisualClip()
            + "\tfalse\tfalse\t" // Keep the historical column positions.
            + echo.courtSentences(actor)
            + "\t"
            + count
            + "\t"
            + planes;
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
        int locked = (int) TestLabReflect.field(combat, "locked");
        StringBuilder samples = new StringBuilder();
        for (int i = 0; i < locked; i++) {
            var mark = ((com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry[]) TestLabReflect
                .field(combat, "marks"))[i];
            if (i != 0) samples.append(';');
            samples.append(mark.x)
                .append(',')
                .append(mark.z);
        }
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
        if (body instanceof EntitySilentKing k)
            return skill == EntitySilentKing.SKILL_CROWN ? k.getMeteorTicks() : k.getSkillTicks();
        return body instanceof EntityOldEcho e ? e.getSkillTicks() : -1;
    }
}
