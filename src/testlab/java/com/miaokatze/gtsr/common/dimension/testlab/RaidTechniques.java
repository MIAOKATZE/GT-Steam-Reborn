// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.LifeDisintegrationPotion;
import com.miaokatze.gtsr.config.Config;

/** A separate rendezvous before each take keeps world generation and client loading out of the live cast. */
final class RaidTechniques {

    // The sync discriminator is unsigned. Keep both 63-step lists disjoint and below FINISH (255).
    static final int FILM = 100, PREPARE = 170, TAIL = 6;

    private final RaidVerdict verdict = RaidSync.VERDICT ? new RaidVerdict() : null;
    private WorldServer world;
    private FilmStage scene;
    private RoyalTake shot;
    private int index, warm, held, cueTick;
    private boolean arrived, placed, observed;
    private int exitStage, previousRound, exitTick;
    private float beforeExit;
    private float pilotHealth, watchHealth;
    private List<Map<String, Object>> damage;
    private double[] pilotLock, watchLock;
    private int pilotMarks, watchMarks;
    private long tickStart;
    private RaidTickProfile profile;
    private RaidPhases journey;
    private long nextStasis;
    private List<Long> tickMicros;
    private List<int[]> chunkChanges;
    private int previousChunks;
    private CombatGeometry[] live, lastZone;
    private List<double[]> zones;
    private List<int[]> positions;

    void startTick() {
        if (profile != null) profile.ticking = true;
        tickStart = System.nanoTime();
    }

    void awaitReconnect() throws Exception {
        scene.idle();
    }

    static boolean preparing(int step) {
        return step >= PREPARE && step < PREPARE + TechniqueTakes.size();
    }

    static int next(int step) {
        if (RaidSync.VERDICT) return RaidVerdict.next(step);
        if (step == 1) return PREPARE;
        if (preparing(step)) return FILM + step - PREPARE;
        return step + 1 == FILM + TechniqueTakes.size() ? RaidSync.FINISH : PREPARE + step - FILM + 1;
    }

    void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) throws Exception {
        if (step == RaidSync.FINISH) {
            if (verdict != null) verdict.close();
            leave(pilot, watch);
            return;
        }
        if (verdict != null && !preparing(step)) {
            verdict.begin(step, pilot, watch, report);
            return;
        }
        if (preparing(step)) {
            index = step - PREPARE;
            shot = TechniqueTakes.take(index);
            warm = 0;
            placed = false;
            String code = TechniqueTakes.code(index);
            if (scene == null || !scene.arena.code.equals(code)) {
                if (scene != null) leave(pilot, watch);
                int dim = Config.prosperityDimId;
                if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
                world = DimensionManager.getWorld(dim);
                require(world != null && world.provider instanceof WorldProviderProsperityRuins, "Missing ruins");
                world.getGameRules()
                    .setOrCreateGameRule("keepInventory", "true");
                scene = new FilmStage(code);
                scene.site.locate(world, scene.arena);
                arrived = false;
            }
        } else {
            require(step == FILM + index && placed && RaidSync.both(), "Unconfirmed take");
            identify(report);
            damage = new ArrayList<>();
            report.put("damage", damage);
            if (Boolean.getBoolean(RaidSync.KEY + "sampleTicks")) profile = new RaidTickProfile(report, world);
            tickMicros = new ArrayList<>(shot.before + shot.end + TAIL);
            report.put("tickMicros", tickMicros);
            chunkChanges = new ArrayList<>();
            previousChunks = -1;
            report.put("chunkChanges", chunkChanges);
            cueTick = shot.before;
            held = 0;
            exitStage = 0;
            observed = false;
        }
        report.put(
            "key",
            TechniqueTakes.row(index)
                .get("key")
                .getAsString());
        report.put("code", scene.arena.code);
    }

    private void identify(Map<String, Object> report) {
        report.put("entity", scene.boss.getEntityId());
        report.put(
            "uuid",
            scene.boss.getUniqueID()
                .toString());
        report.put("site", scene.boss.getEncounterId());
        report.put("phase", scene.phase());
    }

    private void leave(EntityPlayerMP pilot, EntityPlayerMP watch) throws Exception {
        // A genuine victory already ended the archive battle. Never run the fixture's abort path on a win.
        if (journey == null) scene.retire();
        journey = null;
        int[] anchor = scene.site.anchor();
        int x = anchor[0] - 64, z = anchor[2];
        RaidServer.pad(world, x, 250, z);
        transfer(pilot, world, x - .5, 251, z + .5, -90, 30);
        transfer(watch, world, x + 1.5, 251, z + .5, -90, 30);
    }

    private void enter(EntityPlayerMP player, boolean side) {
        int[] anchor = scene.site.anchor();
        boolean king = scene.arena == RaidArena.Arena.KING;
        double x = anchor[0] + (king ? -13.5 : scene.arena.archive() ? .5 : -1.5);
        double z = anchor[2] + (king ? 3.5 : scene.arena.archive() ? 12.5 : scene.hive() ? 22.5 : -19.5);
        if (side) {
            if (king) z += 4;
            else x += 4;
        }
        // Leave the dimension-entry shield before waiting for the actual encounter.
        if (player.worldObj != world)
            transfer(player, world, x + (king ? -10 : scene.hive() ? 7 : 10), anchor[1] + 1, z, -83, -14);
        transfer(player, world, x, anchor[1] + 1, z, king ? -102 : scene.hive() ? -175 : -6, -14);
        // The three cuts of C8, C10 and C14 can land on one player. Preserve each real hit in the same life.
        int boost = verdict == null && (scene.tribunal() || scene.hive()) ? 119 : 59;
        player.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, boost, true));
        player.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
    }

    private static boolean waiting(EntityPlayerMP player) {
        return player.capabilities.disableDamage || player.isBurning()
            || player.isPotionActive(Potion.moveSlowdown)
            || player.isPotionActive(Potion.weakness)
            || LifeDisintegrationPotion.instance() != null
                && player.isPotionActive(LifeDisintegrationPotion.instance());
    }

    private double surface(EntityPlayerMP player, double x, int deck, double z) {
        double y = -1;
        for (Object box : world.getCollidingBoundingBoxes(
            player,
            AxisAlignedBB.getBoundingBox(x - .29, deck - 1.1, z - .29, x + .29, deck + 1, z + .29)))
            y = Math.max(y, ((AxisAlignedBB) box).maxY);
        if (y < deck - 1 || y > deck + 1
            || !world
                .getCollidingBoundingBoxes(
                    player,
                    AxisAlignedBB.getBoundingBox(x - .30, y, z - .30, x + .30, y + 1.8, z + .30))
                .isEmpty())
            return -1;
        return y;
    }

    private void place(EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) throws Exception {
        int[] anchor = scene.site.anchor();
        double x = anchor[0] + .5, z = anchor[2] + .5;
        double px = x + shot.x, pz = z + shot.z;
        scene.reset(shot);
        if (scene.arena == RaidArena.Arena.FOUNDRY || scene.hive()) {
            report.put("roamersCleared", scene.clearRoamers(x, anchor[1], z));
            scene.boss.setAttackTarget(pilot);
        }
        double y = surface(pilot, px, anchor[1], pz);
        require(y >= 0, "Missing pilot mark at " + px + "," + anchor[1] + "," + pz);
        transfer(pilot, world, px, y, pz, shot.yaw, shot.pitch);
        boolean king = scene.arena == RaidArena.Arena.KING;
        boolean stasis = scene.tribunal() && shot.skill == CourtClock.STASIS;
        // The observer's body occupies a child sac, while its camera still sees the entire split.
        double baseX = stasis ? 6 : king ? -16 : scene.hive() ? 5 : 14;
        double baseZ = stasis ? 26 : king ? -11 : scene.hive() ? 15 : scene.arena == RaidArena.Arena.FOUNDRY ? -12 : 12;
        if (scene.tribunal()) {
            switch (shot.skill) {
                case 3 -> {
                    baseX = 8;
                    baseZ = 14;
                }
                case 6 -> {
                    baseX = 0;
                    baseZ = 14;
                }
                case 9 -> {
                    baseX = 0;
                    baseZ = 20;
                }
                case 10 -> {
                    baseX = 0;
                    baseZ = 4;
                }
                case 14 -> {
                    baseX = -6;
                    baseZ = 14;
                }
                case 15 -> {
                    baseX = 6;
                    baseZ = 14;
                }
            }
        }
        for (int i = 0; i < 25; i++) {
            double dx = baseX + ((i % 5 + 2) % 5 - 2), dz = baseZ + ((i / 5 + 2) % 5 - 2);
            double wy = surface(watch, x + dx, anchor[1], z + dz);
            if (wy < 0) continue;
            float yaw = (float) Math.toDegrees(Math.atan2(dx, -dz)) - (stasis ? 16 : 0);
            transfer(watch, world, x + dx, wy, z + dz, yaw, stasis ? -27 : -14);
            for (EntityPlayerMP player : Arrays.asList(pilot, watch))
                player.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
            report.put("anchor", anchor);
            report.put("floors", new double[] { y, wy });
            placed = true;
            if (verdict != null) verdict.stage(scene, pilot, watch, report);
            return;
        }
        throw new IllegalStateException("No clear survival side mark");
    }

    private boolean prepare(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report)
        throws Exception {
        if (!arrived) {
            if (!scene.site.prepare(report)) return false;
            enter(pilot, false);
            enter(watch, true);
            arrived = true;
            return false;
        }
        if (scene.boss == null && !scene.bind(world, pilot, report)) return false;
        scene.idle();
        if (!placed) {
            if (scene.skill() != 0 || scene.meteor() >= 0 || waiting(pilot) || waiting(watch)) return false;
            place(pilot, watch, report);
            return false;
        }
        if (RaidSync.active == step) {
            if (!TechniqueTakes.reprise(index)) return true;
            // The scheduler is left idle between casts. Do not touch the cooldown or either player's marks.
            long remaining = nextStasis - world.getTotalWorldTime();
            require(
                remaining >= shot.before && scene.skill() == 0,
                "Stasis began early or missed the two-client barrier");
            EntityOldEcho court = (EntityOldEcho) scene.boss;
            require(
                court.courtSentences(pilot) == 1 && court.courtSentences(watch) == 1,
                "Marks decayed between casts");
            return remaining == shot.before;
        }
        if (!pilot.onGround || !watch.onGround || waiting(pilot) || waiting(watch)) return false;
        // The full tree streams far more chunks than the other three sites. Match the solo camera warmup.
        boolean entering = index == 0 || !TechniqueTakes.code(index - 1)
            .equals(TechniqueTakes.code(index));
        int minimum = scene.arena == RaidArena.Arena.KING && entering ? 340 : shot.warm;
        if (++warm < minimum) return false;
        require(scene.skill() == 0 && scene.phase() == shot.phase, "An unexpected cast began during setup");
        identify(report);
        RaidSync.begin(step, pilot, watch);
        return false;
    }

    private float sample(String role, EntityPlayerMP player, float previous, int age) {
        float health = player.getHealth();
        if (health < previous) {
            Map<String, Object> event = new LinkedHashMap<>();
            event.put("actor", role);
            event.put("age", age);
            event.put("tick", world.getTotalWorldTime());
            event.put("cast", scene.clock());
            event.put("before", previous);
            event.put("after", health);
            event.put("amount", previous - health);
            damage.add(event);
        }
        return health;
    }

    private static double[] pose(EntityPlayerMP p) {
        return new double[] { p.posX, p.posY, p.posZ, p.rotationYaw, p.rotationPitch };
    }

    private void stasis(EntityPlayerMP pilot, EntityPlayerMP watch, int age, Map<String, Object> report) {
        boolean stopped = age >= CourtClock.STOP && age < CourtClock.RESUME;
        require(
            CourtStasis.held(pilot) == stopped && CourtStasis.held(watch) == stopped,
            "Stasis disagreement at " + age + " cast=" + scene.clock());
        if (stopped) {
            if (held == 0) {
                pilotLock = pose(pilot);
                watchLock = pose(watch);
                report.put("stop", age);
                report.put("pilotLock", pilotLock);
                report.put("watchLock", watchLock);
            }
            require(
                Arrays.equals(pilotLock, pose(pilot)) && Arrays.equals(watchLock, pose(watch)),
                "A real actor escaped stasis at " + age);
            report.put("heldTicks", ++held);
        } else if (age == CourtClock.RESUME) {
            require(held == CourtClock.RESUME - CourtClock.STOP, "Incomplete stasis interval");
            report.put("resume", age);
        }
    }

    boolean ready(int step, int ticks, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report)
        throws Exception {
        if (verdict != null && !preparing(step)) return verdict.tick(step, pilot, watch, report);
        require(pilot.isEntityAlive() && watch.isEntityAlive(), "Lost a survival actor");
        if (preparing(step)) return prepare(step, pilot, watch, report);
        if (observed) return afterTake(pilot, watch, report, ticks);
        if (profile != null) profile.ticking = false;
        // Both views share the server tick. Exclude inter-tick sleep and this fixture's reporting work.
        tickMicros.add((System.nanoTime() - tickStart) / 1000);
        // A hit can push a player across a streaming boundary. Keep the original spike and its context.
        int loaded = world.getChunkProvider()
            .getLoadedChunkCount();
        if (loaded != previousChunks) {
            chunkChanges.add(new int[] { tickMicros.size() - 1, loaded });
            previousChunks = loaded;
        }
        scene.idle();
        int age = ticks - cueTick;
        if (age < 0) {
            require(scene.skill() == 0, "Attack before eligibility");
            return false;
        }
        if (age == 0) {
            // This observation runs at server END. The AI may evaluate eligibility on the following world tick.
            // Anchor the recording to the actual announcement, never inject the second cast to meet a wall clock.
            if (TechniqueTakes.reprise(index) && scene.skill() == 0) {
                require(world.getTotalWorldTime() == nextStasis, "Skipped an eligible idle turn");
                cueTick++;
                return false;
            }
            report.put("firstSampleAge", 1 - cueTick);
            require(!waiting(pilot) && !waiting(watch), "Actor not ready at cue");
            require(pilot.getHeldItem() == null && watch.getHeldItem() == null, "Unexpected equipment");
            pilotHealth = pilot.getHealth();
            watchHealth = watch.getHealth();
            report.put("start", world.getTotalWorldTime());
            report.put("difficulty", world.difficultySetting.name());
            report.put("startMs", System.currentTimeMillis());
            report.put("hp", new float[] { pilotHealth, watchHealth });
            report.put("pilotMark", pose(pilot));
            report.put("watchMark", pose(watch));
            if (TechniqueTakes.reprise(index)) {
                report.put("readyAt", nextStasis);
                require(
                    world.getTotalWorldTime() >= nextStasis && scene.skill() == CourtClock.STASIS && scene.clock() == 0,
                    "Ready stasis did not win the idle selector");
                report.put("naturalSelection", true);
            } else {
                scene.cast(shot, pilot);
                if (scene.tribunal() && shot.skill == CourtClock.STASIS)
                    nextStasis = world.getTotalWorldTime() + CourtClock.COOLDOWN;
            }
            report.put("skill", scene.skill());
            report.put(
                "serial",
                scene.boss instanceof EntitySilentKing king ? king.getSkillAnnouncementSerial()
                    : ((EntityOldEcho) scene.boss).getSkillAnnouncementSerial());
            require(scene.skill() == shot.skill && scene.phase() == shot.phase, "Wrong live cast");
            live = scene.footprints();
            lastZone = new CombatGeometry[live.length];
            report.put("zones", zones = new ArrayList<>());
            report.put("centiblocks", positions = new ArrayList<>(shot.end + 1));
        }
        scene.sample(shot, pilot, age, report);
        if (scene.hive() || scene.arena == RaidArena.Arena.FOUNDRY) {
            live = scene.footprints();
            if (live.length > lastZone.length) lastZone = Arrays.copyOf(lastZone, live.length);
        }
        trace(age, pilot, watch);
        pilotHealth = sample("pilot", pilot, pilotHealth, age);
        watchHealth = sample("watch", watch, watchHealth, age);
        if (scene.tribunal() && shot.skill == CourtClock.STASIS) {
            stasis(pilot, watch, age, report);
            EntityOldEcho court = (EntityOldEcho) scene.boss;
            int a = court.courtSentences(pilot), b = court.courtSentences(watch);
            if (age == 0) {
                pilotMarks = a;
                watchMarks = b;
                report.put("marksBefore", new int[] { a, b });
            }
            int delta = age >= CourtClock.RESUME ? 1 : 0;
            require(a == pilotMarks + delta && b == watchMarks + delta, "Incorrect individual marks at " + age);
            if (age == CourtClock.RESUME) report.put("marksOnHit", new int[] { a, b });
            if (age == shot.end + TAIL) report.put("marksAtEnd", new int[] { a, b });
        }
        if (age < shot.end + TAIL || scene.skill() != 0) return false;
        require(!CourtStasis.held(pilot) && !CourtStasis.held(watch), "Actor still held");
        report.put("end", age);
        report.put("endMs", System.currentTimeMillis());
        report.put("pilotEnd", pose(pilot));
        report.put("watchEnd", pose(watch));
        if (profile != null) {
            profile.finish(report, world);
            profile = null;
        }
        observed = true;
        return afterTake(pilot, watch, report, ticks);
    }

    private static int cm(double blocks) {
        return (int) Math.round(100 * blocks);
    }

    /** World-space X, feet Y, Z for the boss and both players. Identity changes delimit immutable footprints. */
    private void trace(int age, EntityPlayerMP pilot, EntityPlayerMP watch) {
        var boss = scene.boss;
        positions.add(
            new int[] { cm(boss.posX), cm(boss.posY), cm(boss.posZ), cm(pilot.posX), cm(pilot.boundingBox.minY),
                cm(pilot.posZ), cm(watch.posX), cm(watch.boundingBox.minY), cm(watch.posZ) });
        for (int i = 0; i < live.length; i++) {
            CombatGeometry g = live[i];
            if (g == lastZone[i]) continue;
            lastZone[i] = g;
            if (g != null) zones.add(new double[] { age, i, g.shape, g.x, g.y, g.z, g.tx, g.tz, g.radius, g.inner });
        }
    }

    private void liftOut(EntityPlayerMP player) {
        transfer(
            player,
            world,
            player.posX,
            scene.boss.battlefieldY() + 10,
            player.posZ,
            player.rotationYaw,
            player.rotationPitch);
        require(!scene.boss.inBattlefield(player), "Exit mark still eligible");
    }

    /** Leave through the upper boundary. No fixture cleanup or terrain edit until the actual round has reset. */
    private boolean afterTake(EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report, int ticks)
        throws Exception {
        if (journey != null) return journey.tick();
        if (exitStage == 0) {
            scene.idle();
            if (!RaidSync.both()) return false;
            if (index + 1 < TechniqueTakes.size() && TechniqueTakes.code(index + 1)
                .equals(TechniqueTakes.code(index))) return true;
            var boss = scene.boss;
            require(
                boss.hasBattlefield() && boss.inBattlefield(pilot) && boss.inBattlefield(watch),
                "Expected two eligible survivors before leaving " + scene.arena.code);
            if (boss.getHealth() == boss.getMaxHealth())
                TestLabReflect.invoke(boss, "restoreHealth", new Class<?>[] { float.class }, boss.getMaxHealth() * .9F);
            beforeExit = boss.getHealth();
            require(beforeExit > 0 && beforeExit < boss.getMaxHealth(), "Expected a wounded boss");
            previousRound = boss.battleRound();
            report.put("beforeExit", beforeExit);
            report.put("roundBefore", previousRound);
            liftOut(watch);
            exitStage = 1;
            return false;
        }
        var boss = scene.boss;
        if (exitStage == 1) {
            require(
                boss.inBattlefield(pilot) && !boss.inBattlefield(watch)
                    && boss.battleRound() == previousRound
                    && boss.getHealth() == beforeExit,
                "One survivor lost the encounter " + scene.arena.code);
            report.put("oneSurvivor", boss.getHealth());
            liftOut(pilot);
            exitTick = ticks;
            exitStage = 2;
            return false;
        }
        double x = (double) TestLabReflect.field(boss, "anchorX"), y = (double) TestLabReflect.field(boss, "anchorY"),
            z = (double) TestLabReflect.field(boss, "anchorZ");
        require(
            world.getEntityByID(boss.getEntityId()) == boss && boss.isEntityAlive()
                && boss.battleRound() == previousRound + 1
                && boss.getHealth() == boss.getMaxHealth()
                && scene.phase() == 1
                && scene.skill() == 0
                && boss.getDistanceSq(x, y, z) < .0001
                && !CourtStasis.held(pilot)
                && !CourtStasis.held(watch),
            "Reset " + scene.arena.code
                + " round="
                + boss.battleRound()
                + " hp="
                + boss.getHealth()
                + " phase="
                + scene.phase()
                + " skill="
                + scene.skill()
                + " distance="
                + boss.getDistanceSq(x, y, z));
        if (scene.tribunal()) {
            EntityOldEcho court = (EntityOldEcho) boss;
            require(court.courtSentences(pilot) == 0 && court.courtSentences(watch) == 0, "Marks survived reset");
            report.put("marksAfterReset", new int[] { 0, 0 });
        }
        report.putIfAbsent("resetAfter", ticks - exitTick);
        report.put("roundAfter", boss.battleRound());
        report.put("fullHealth", boss.getHealth());
        report.put("home", new double[] { x, y, z });
        report.put("emptyTicks", ticks - exitTick);
        if (ticks - exitTick < 4) return false;
        if (!RaidSync.JOURNEY) return true;
        // Return to the measured floor marks on the same body. Do not stage a phase or a cast on this pass.
        returnToMark(pilot, (double[]) report.get("pilotMark"));
        returnToMark(watch, (double[]) report.get("watchMark"));
        journey = new RaidPhases(scene, pilot, watch, report);
        return false;
    }

    private void returnToMark(EntityPlayerMP player, double[] mark) {
        transfer(player, world, mark[0], mark[1], mark[2], (float) mark[3], (float) mark[4]);
        player.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, 119, true));
        player.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
    }
}
