// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;

import java.util.Arrays;
import java.util.Map;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.PlayerEvent;

/** Ten minutes on the ordinary court clock. No synthetic hit, mark, cooldown or respawn. */
public final class RaidVerdict {

    static final int FIRST = 140, RETURN = FIRST + CourtClock.LIMIT, EXIT = RETURN + 1, MISS = 5;
    static final int REJOIN = FIRST + 1, TRACK = FIRST + 2;
    private static final int OVERLAP = 7;

    @Desugar
    private record Seat(double x, double y, double z) {

        Seat(EntityPlayerMP p) {
            this(p.posX, p.posY, p.posZ);
        }

        void enter(EntityPlayerMP p, WorldServer world) {
            transfer(p, world, x, y, z, p.rotationYaw, p.rotationPitch);
        }
    }

    private FilmStage scene;
    private EntityOldEcho court;
    private Object combat;
    private WorldServer world;
    private EntityPlayerMP original, observer, replacement;
    private String deathSource;
    private int round, held, exit, index;
    private long phaseAt, readyAt, start, fold, nextReady;
    private boolean queued, hit;
    private Seat firstSeat, secondSeat;
    private float[] before;

    static int next(int step) {
        if (step == 1) {
            for (int i = 0; i < TechniqueTakes.size(); i++) if ("C11".equals(
                TechniqueTakes.row(i)
                    .get("key")
                    .getAsString()))
                return RaidTechniques.PREPARE + i;
            throw new IllegalStateException("Missing C11 arena setup");
        }
        if (RaidTechniques.preparing(step)) return FIRST;
        return step == EXIT ? RaidSync.FINISH : step + 1;
    }

    void stage(FilmStage stage, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report)
        throws Exception {
        scene = stage;
        court = (EntityOldEcho) stage.boss;
        world = (WorldServer) court.worldObj;
        combat = TestLabReflect.field(court, "court");
        original = pilot;
        observer = watch;
        firstSeat = new Seat(pilot);
        secondSeat = new Seat(watch);
        round = court.battleRound();
        phaseAt = world.getTotalWorldTime();
        report.put("phaseAt", phaseAt);
        require(
            stage.tribunal() && stage.phase() == 4
                && court.courtSentences(pilot) == 0
                && court.courtSentences(watch) == 0,
            "Expected fresh fourth phase");
        MinecraftForge.EVENT_BUS.register(this);
        FMLCommonHandler.instance()
            .bus()
            .register(this);
    }

    void close() {
        MinecraftForge.EVENT_BUS.unregister(this);
        FMLCommonHandler.instance()
            .bus()
            .unregister(this);
    }

    @SubscribeEvent
    public void died(LivingDeathEvent event) {
        if (event.entityLiving == original && event.source.getEntity() == court)
            deathSource = event.source.getDamageType();
    }

    @SubscribeEvent
    public void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.player instanceof EntityPlayerMP p && original.getUniqueID()
            .equals(p.getUniqueID())) replacement = p;
    }

    private int[] marks(EntityPlayerMP pilot) {
        return new int[] { court.courtSentences(pilot), court.courtSentences(observer) };
    }

    private float[] health(EntityPlayerMP pilot) {
        return new float[] { pilot.getHealth(), observer.getHealth() };
    }

    private void out(EntityPlayerMP p) {
        transfer(p, world, p.posX, court.battlefieldY() + 10, p.posZ, p.rotationYaw, p.rotationPitch);
        require(!court.inBattlefield(p), "Exit still in the combat volume");
    }

    void begin(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) throws Exception {
        report.put("entity", court.getEntityId());
        report.put(
            "uuid",
            court.getUniqueID()
                .toString());
        report.put("round", round);
        if (step == EXIT) {
            report.put("roundBefore", court.battleRound());
            out(pilot);
            return;
        }
        if (step == RETURN) return;
        require(pilot == original && watch == observer && scene.skill() == 0, "Unexpected life or active cast");
        index = step - FIRST + 1;
        report.put("index", index);
        // Ordinary hits push a stationary player several blocks. Restore their marks between turns.
        if (index > 1) {
            firstSeat.enter(pilot, world);
            secondSeat.enter(watch, world);
        }
        require(court.inBattlefield(pilot) && court.inBattlefield(watch), "Test marks outside battlefield");
        readyAt = (long) TestLabReflect.field(combat, "stasisReady");
        report.put("readyAt", readyAt);
        if (index == 1) require(Math.abs(readyAt - phaseAt - CourtClock.COOLDOWN) <= 1, "Wrong initial cooldown");
        else require(readyAt == nextReady, "Deadline changed after announcement");
        start = fold = -1;
        queued = hit = false;
        held = 0;
    }

    private void heal() {
        for (EntityPlayerMP p : Arrays.asList(original, observer))
            p.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
    }

    /** Only select the next ordinary slot. The AI starts both actions and owns the intervening deadline. */
    private void queueFold() throws Exception {
        int[] order = ((int[][]) TestLabReflect.field(combat, "ORDER"))[scene.phase() - 1];
        int slot = 0;
        while (slot < order.length && order[slot] != CourtClock.FOLD) slot++;
        require(slot < order.length, "No fold in this phase");
        TestLabReflect.set(combat, "cursor", slot);
        queued = true;
    }

    private void waiting(long now, Map<String, Object> report) throws Exception {
        require(now <= readyAt + 200, "Natural stasis missed its idle turn");
        if (now == readyAt - 100) heal();
        if (index == OVERLAP && now == readyAt - 70) queueFold();
        if (!queued) scene.idle();
        if (scene.skill() == CourtClock.FOLD) {
            require(queued, "Unscheduled fold");
            if (fold < 0) {
                fold = now;
                report.put("foldStart", now);
                report.put("foldSerial", court.getSkillAnnouncementSerial());
            }
            require(scene.clock() == now - fold, "Discontinuous fold");
            if (now == readyAt) report.put("foldAtReady", scene.clock());
            return;
        }
        if (scene.skill() == 0) {
            require(fold < 0, "Idle gap after queued fold");
            return;
        }
        require(scene.skill() == CourtClock.STASIS && scene.clock() == 0 && now >= readyAt, "Wrong announcement");
        if (index == OVERLAP) {
            require(
                fold < readyAt && report.containsKey("foldAtReady") && now == fold + CourtClock.end(CourtClock.FOLD),
                "Fold did not hand off to stasis");
            report.put("foldEnd", now);
        }
        // The AI observes the world's clock inside the entity update. END may already see the next tick.
        nextReady = (long) TestLabReflect.field(combat, "stasisReady");
        long announced = nextReady - CourtClock.COOLDOWN;
        require(announced >= readyAt && now >= announced && now - announced <= 1, "Wrong AI cooldown");
        report.put("announced", announced);
        report.put("nextReady", nextReady);
        start = now;
        report.put("start", now);
        report.put("phase", scene.phase());
        report.put("skill", scene.skill());
        report.put("serial", court.getSkillAnnouncementSerial());
        report.put("marksBefore", marks(original));
    }

    boolean tick(int step, EntityPlayerMP pilot, EntityPlayerMP watch, Map<String, Object> report) throws Exception {
        if (step == REJOIN && watch != observer) {
            require(
                observer.getUniqueID()
                    .equals(watch.getUniqueID()) && court.courtSentences(watch) == 1
                    && !CourtStasis.held(watch)
                    && court.inBattlefield(pilot),
                "Reconnect changed the survivor's life");
            observer = watch;
            secondSeat.enter(watch, world);
            report.put("rejoined", true);
            report.put("rejoinedMarks", marks(pilot));
        }
        require(
            court.isEntityAlive() && world.getEntityByID(court.getEntityId()) == court
                && watch == observer
                && watch.isEntityAlive(),
            "Lost the court or the surviving observer");
        if (step == EXIT) return exit(pilot, report);
        require(court.battleRound() == round && scene.phase() == 4, "Premature reset");
        if (step == RETURN) {
            scene.idle();
            if (pilot != replacement || !court.inBattlefield(pilot) || !pilot.onGround) return false;
            require(
                pilot != original && court.inBattlefield(watch)
                    && court.courtSentences(pilot) == 0
                    && court.courtSentences(watch) == 9,
                "Wrong marks after native respawn");
            report.put("newPlayer", pilot != original);
            report.put("marks", marks(pilot));
            return true;
        }
        long now = world.getTotalWorldTime();
        if (start < 0) waiting(now, report);
        if (start < 0 || now - start < CourtClock.RESUME) {
            require(
                pilot == original && court.courtSentences(pilot) == index - 1
                    && court.courtSentences(watch) == index - 1 - (index > MISS ? 1 : 0),
                "Marks changed before impact");
        }
        if (start < 0) return false;
        int age = (int) (now - start);
        if (scene.skill() == 0) {
            scene.idle();
            require(hit && age >= CourtClock.end(CourtClock.STASIS), "Truncated stasis");
            return index < CourtClock.LIMIT || replacement != null && pilot == replacement && pilot.isEntityAlive();
        }
        require(scene.skill() == CourtClock.STASIS && scene.clock() == age, "Stasis clock " + age);
        if (step == TRACK && age == 60) {
            // Use the native destroy queue, spawn packet, watcher and Forge StartTracking event.
            var tracker = world.getEntityTracker();
            require(
                tracker.getTrackingPlayers(court)
                    .contains(watch),
                "Not tracking court");
            tracker.removePlayerFromTrackers(watch);
            require(
                !tracker.getTrackingPlayers(court)
                    .contains(watch),
                "Tracking did not stop");
            report.put("untracked", age);
        }
        if (step == TRACK && age == 72) {
            var tracker = world.getEntityTracker();
            tracker.func_85172_a(
                watch,
                world.getChunkFromBlockCoords((int) Math.floor(court.posX), (int) Math.floor(court.posZ)));
            tracker.func_85172_a(
                watch,
                world.getChunkFromBlockCoords((int) Math.floor(pilot.posX), (int) Math.floor(pilot.posZ)));
            require(
                tracker.getTrackingPlayers(court)
                    .contains(watch),
                "Court not tracked after chunk resend");
            report.put("tracked", age);
        }
        // Even the last possible fold hit has lost its 60-tick health cap by this point.
        if (queued && age == 30) heal();
        if (index == MISS && age == CourtClock.STOP - 1) {
            require(court.inBattlefield(watch), "Actor left early");
            out(watch);
            report.put("leftAt", now);
            report.put("marksOutside", marks(pilot));
        }
        if (age == CourtClock.STOP) {
            report.put("stop", now);
            report.put("inside", new boolean[] { court.inBattlefield(pilot), court.inBattlefield(watch) });
            require(court.inBattlefield(pilot) && court.inBattlefield(watch) == (index != MISS), "Wrong cohort");
        }
        if (index == MISS && age == CourtClock.STOP + 3) {
            secondSeat.enter(watch, world);
            require(court.inBattlefield(watch), "Observer did not return");
            report.put("returnedAt", now);
            report.put("marksReturned", marks(pilot));
        }
        boolean frozen = CourtClock.stopped(age);
        require(
            CourtStasis.held(pilot) == frozen && CourtStasis.held(watch) == (frozen && index != MISS),
            "Wrong individual hold at " + age);
        if (frozen) held++;
        if (age == CourtClock.RESUME - 1) before = health(pilot);
        if (age == CourtClock.RESUME) {
            int[] after = marks(pilot);
            float[] hp = health(pilot);
            boolean last = index == CourtClock.LIMIT;
            report.put("hit", now);
            report.put("hpBefore", before);
            report.put("hpOnHit", hp);
            report.put("marksOnHit", after);
            report.put("heldTicks", held);
            report.put("pilotDead", !pilot.isEntityAlive());
            require(
                before[0] > CourtClock.STASIS_DAMAGE && before[1] > CourtClock.STASIS_DAMAGE
                    && hp[0] == (last ? 0 : before[0] - CourtClock.STASIS_DAMAGE)
                    && hp[1] == before[1] - (index == MISS ? 0 : CourtClock.STASIS_DAMAGE),
                "Incorrect damage");
            require(
                after[0] == (last ? 0 : index) && after[1] == index - (index >= MISS ? 1 : 0)
                    && pilot.isEntityAlive() != last
                    && held == CourtClock.RESUME - CourtClock.STOP,
                "Incorrect verdict");
            if (last) {
                report.put("deathSource", deathSource);
                require("gtsr.verdict".equals(deathSource), "Missing actual execution event");
            }
            hit = true;
        }
        return false;
    }

    private boolean exit(EntityPlayerMP pilot, Map<String, Object> report) throws Exception {
        scene.idle();
        if (exit++ == 0) {
            require(
                !court.inBattlefield(pilot) && court.inBattlefield(observer)
                    && court.battleRound() == round
                    && court.courtSentences(observer) == 9,
                "Single departure cleared the fight");
            report.put("oneLeft", marks(pilot));
            out(observer);
            return false;
        }
        require(
            court.battleRound() == round + 1 && scene.phase() == 1
                && scene.skill() == 0
                && court.getHealth() == court.getMaxHealth()
                && court.courtSentences(pilot) == 0
                && court.courtSentences(observer) == 0,
            "Empty court did not reset");
        report.put("roundAfter", court.battleRound());
        report.put("phase", scene.phase());
        report.put("fullHealth", court.getHealth());
        report.put("marks", marks(pilot));
        return true;
    }
}
