// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.RoyalFilmFixture.row;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabCommand.transfer;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.util.DamageSource;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.common.DimensionManager;

import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityResidualOathguard;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionCinematic;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterWorldgen;
import com.miaokatze.gtsr.config.Config;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Only shorten the next readiness deadline after observing one complete natural cooldown and hit. */
@SideOnly(Side.CLIENT)
final class PassageRoute {

    enum Step {
        LOAD,
        SENTRY,
        ADMIT,
        AWAKE,
        STRIKE,
        LOCK,
        SENTENCES,
        RESPAWN,
        RETALIATE,
        REWARD,
        OUTSIDE,
        DONE
    }

    private final Path save;
    private final String[] queue;
    private final boolean sentences;
    private final BufferedWriter log, rewards;
    private final Map<String, Object> report;
    private final Map<String, Object> visit = new LinkedHashMap<>();
    private WorldServer world;
    private EntityPlayerMP actor;
    private UUID listener;
    private FilmStage scene;
    volatile FieldWalk sentry;
    private EntityEncounterBase boss;
    private int[] anchor;
    private int index, age, castAge, recovery, priorHits;
    private int stasisCasts, trialRound;
    private long shifted, victory, stasisStart, stasisReady, firstFree;
    private String contract, death = "-", archiveOutcome = "-";
    private boolean scar, returned, recalled;
    private int phase, vaults = -1;
    volatile Step step = Step.LOAD;
    volatile String code, cue = "-";
    volatile int serial;

    PassageRoute(Path root, Path save, Map<String, Object> report, String[] queue, boolean sentences) throws Exception {
        this.save = save;
        this.report = report;
        this.queue = queue;
        this.sentences = sentences;
        code = queue[0];
        rewards = Files.newBufferedWriter(root.resolve("passage-vaults.tsv"), StandardOpenOption.CREATE_NEW);
        rewards.write(row("tick", "site", "id", "x", "y", "z", "tier", "ready", "claimed") + System.lineSeparator());
        log = Files.newBufferedWriter(root.resolve("passage-server.tsv"), StandardOpenOption.CREATE_NEW);
        log.write(
            "wallMs\ttick\tcode\tstep\tage\tevent\towner\tbody\tphase\thp\tmax\tlayers\tlock\tskill\tcast"
                + "\tguards\tscar\tvaults\tsentences\tplayer\tdimension\tx\ty\tz\thealth\tallowFly\tflying"
                + "\tinside\tconfined\tbound\tarenaSpawn\tprotected\tarchiveOutcome\n");
    }

    void close() throws Exception {
        try {
            log.close();
        } finally {
            rewards.close();
        }
    }

    private boolean bound() {
        return !binding().isEmpty();
    }

    private String binding() {
        return actor.getEntityData()
            .getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getString("gtsr.fictionBattle");
    }

    private int lock() {
        return boss instanceof EntitySilentKing king ? king.getLockTicks()
            : boss instanceof EntityOldEcho echo ? echo.getPhaseLockTicks() : 0;
    }

    private int hits() {
        return boss instanceof EntityOldEcho echo && echo.isCourtBattle() ? echo.courtSentences(actor) : 0;
    }

    private int actual() {
        return boss instanceof EntitySilentKing king ? king.getCombatPhase()
            : boss instanceof EntityOldEcho echo ? echo.getCombatPhase() : 0;
    }

    private boolean confined() {
        return FictionTimeline.confined(world);
    }

    private void record(String event) throws Exception {
        float health = boss == null ? 0 : boss.getHealth();
        boolean inside = actor.worldObj == world && scene.site.inside(actor);
        log.write(
            row(
                System.currentTimeMillis(),
                world.getTotalWorldTime(),
                code,
                step,
                age,
                event,
                scene.site.owner(),
                boss == null ? -1 : boss.getEntityId(),
                actual(),
                health,
                boss == null ? 0 : boss.getMaxHealth(),
                BossVitality.layers(health, BossVitality.LAYER),
                lock(),
                boss == null ? 0 : RaidArena.skill(boss),
                boss instanceof EntitySilentKing k ? k.getSkillTicks()
                    : boss instanceof EntityOldEcho e ? e.getSkillTicks() : 0,
                boss instanceof EntitySilentKing king ? king.getGuardCount() : 0,
                scar,
                vaults,
                hits(),
                actor.getEntityId(),
                actor.dimension,
                actor.posX,
                actor.posY,
                actor.posZ,
                actor.getHealth(),
                actor.capabilities.allowFlying,
                actor.capabilities.isFlying,
                inside,
                confined(),
                bound(),
                FictionTimeline.arenaSpawn(world) != null,
                actor.capabilities.disableDamage,
                archiveOutcome) + "\n");
        if (!"-".equals(event) || age % 100 == 0) log.flush();
    }

    private void mark(String event) throws Exception {
        record(event);
        cue = code + "-" + event;
        serial++;
        System.out.println("PASSAGE " + cue);
    }

    private void next(Step to) {
        step = to;
        age = 0;
    }

    private void sustain() {
        if (!actor.isPotionActive(Potion.resistance))
            actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 36000, 4, true));
        if (!actor.isPotionActive(Potion.field_76434_w))
            actor.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, 63, true));
        if (actor.getHealth() < actor.getMaxHealth()) actor.heal(actor.getMaxHealth());
    }

    void died(EntityPlayerMP player, DamageSource source) {
        if (actor == player) death = source.getDamageType();
    }

    void tick(EntityPlayerMP current) throws Exception {
        if (step == Step.DONE) return;
        if (listener == null) {
            listener = current.getUniqueID();
            actor = current;
        }
        require(
            listener.equals(current.getUniqueID()) && !current.capabilities.isCreativeMode
                && current.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL,
            "Lost survival owner");
        if (current != actor) {
            require(
                step == Step.RESPAWN && !actor.isEntityAlive() && current.isEntityAlive(),
                "Unexpected body change");
            actor = current;
            returned = true;
            mark("new-player");
        }
        if (step == Step.LOAD) {
            load();
            return;
        }
        age++;
        record("-");
        require(
            age < (step == Step.ADMIT || step == Step.AWAKE || step == Step.STRIKE ? 1600 : 3400),
            "Passage timeout " + code + " " + step);
        if (step == Step.RESPAWN) {
            respawn();
            return;
        }
        if (!actor.isEntityAlive()) {
            require(
                step == Step.SENTENCES && priorHits == CourtClock.LIMIT - 1
                    && stasisCasts == CourtClock.LIMIT
                    && world.getTotalWorldTime() == stasisStart + CourtClock.RESUME
                    && "gtsr.verdict".equals(death)
                    && !CourtStasis.held(actor)
                    && hits() == 0,
                "Unexpected death " + code + " " + death + " hits=" + priorHits);
            record(death);
            mark("verdict");
            next(Step.RESPAWN);
            return;
        }
        require(actor.worldObj == world, "Unexpected dimension");
        sustain();
        if (step == Step.SENTRY) {
            if (actor.capabilities.disableDamage || age < 60) return;
            if (!sentry.record(age, actor)) mark("sentry");
            try {
                if (!sentry.step(actor, world)) return;
                record("sentry-strike");
            } catch (IllegalStateException rejected) {
                record("sentry-failed");
                report.put("sentryFailure", rejected.getMessage());
            }
            sentry = null;
            enterArena();
            return;
        }
        if (step == Step.ADMIT) {
            admit();
            return;
        }
        if (step == Step.OUTSIDE) {
            if (age < 78) return;
            require(!scene.site.inside(actor) && !confined() && !bound(), "Listener still confined");
            mark("exit");
            scene = null;
            boss = null;
            if (++index == queue.length) next(Step.DONE);
            else {
                code = queue[index];
                next(Step.LOAD);
            }
            return;
        }
        if (step == Step.REWARD) {
            settle();
            return;
        }
        require(!actor.capabilities.allowFlying && !actor.capabilities.isFlying, "Flight grant in arena");
        if (scene.arena.archive()) {
            require(
                confined() && bound() && contract.equals(binding()) && FictionTimeline.arenaSpawn(world) != null,
                "Lost archive confinement");
        }
        switch (step) {
            case AWAKE -> awaken();
            case STRIKE -> strike();
            case LOCK -> lockout();
            case RETALIATE -> retaliation();
            case SENTENCES -> sentences();
            default -> throw new IllegalStateException(step.name());
        }
    }

    private void load() throws Exception {
        if (scene == null) {
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            world = DimensionManager.getWorld(dim);
            require(
                world != null && world.getSaveHandler()
                    .getWorldDirectory()
                    .toPath()
                    .toRealPath()
                    .equals(save),
                "Passage outside owned world");
            scene = new FilmStage(code);
            scene.site.locate(world, scene.arena);
            visit.clear();
            vaults = -1;
        }
        if (!scene.site.prepare(visit)) return;
        report.put(code, new LinkedHashMap<>(visit));
        anchor = scene.site.anchor();
        sustain();
        if (scene.arena == RaidArena.Arena.KING && queue.length == 1) {
            if (sentry == null) sentry = FieldWalk.sentry(scene.site);
            if (!sentry.locate(world, visit)) return;
            try {
                sentry.transfer(actor, world);
                next(Step.SENTRY);
            } catch (IllegalStateException rejected) {
                record("sentry-failed");
                report.put("sentryFailure", rejected.getMessage());
                sentry = null;
                enterArena();
            }
            return;
        }
        enterArena();
    }

    private void enterArena() throws Exception {
        position();
        next(Step.ADMIT);
        mark("entry");
    }

    private void position() {
        boolean king = scene.arena == RaidArena.Arena.KING;
        double x = anchor[0] + (king ? -16.5 : .5);
        double z = anchor[2] + (king ? .5 : scene.hive() ? 22.5 : scene.arena.archive() ? 12.5 : -19.5);
        float yaw = king ? -90 : scene.arena == RaidArena.Arena.FOUNDRY ? 0 : 180;
        float pitch = scene.arena.archive() ? -25 : -14;
        if (actor.worldObj != world || actor.capabilities.disableDamage)
            transfer(actor, world, x + 10, anchor[1] + 1, z, yaw, pitch);
        transfer(actor, world, x, anchor[1] + 1, z, yaw, pitch);
    }

    private void admit() throws Exception {
        if (actor.capabilities.disableDamage || !scene.site.inside(actor)) {
            if (age % 70 == 0) position();
            return;
        }
        if (scene.arena.archive()) {
            vaults = vaults(false);
            require(
                FictionCinematic.begin(actor, scene.site.project(), false) && confined(),
                "Missing native challenge");
            contract = binding();
            require(!contract.isEmpty(), "No participant binding");
            mark("bound");
        } else {
            if (!scene.bind(world, actor, visit)) return;
            boss = scene.boss;
            if (boss instanceof EntitySilentKing) {
                ForgottenLakeEncounterData.get(world)
                    .completeKingMission(scene.site.owner());
            }
        }
        next(Step.AWAKE);
    }

    private EntityOldEcho archiveBody() {
        EntityOldEcho found = null;
        for (Object raw : world.loadedEntityList) {
            if (!(raw instanceof EntityOldEcho echo) || !echo.isFinalBattle() || !echo.isEntityAlive()) continue;
            require(found == null, "Duplicate archive boss");
            found = echo;
        }
        return found;
    }

    private void awaken() throws Exception {
        if (boss == null) boss = archiveBody();
        if (boss == null) return;
        if (boss instanceof EntitySilentKing k && k.getEncounterState() != 2
            || boss instanceof EntityOldEcho e && e.awakening()) return;
        int max = "do-01".equals(code) ? BossVitality.COURT : scene.arena.max;
        require(actual() == 1 && boss.getHealth() == max && boss.getMaxHealth() == max, "Invalid natural awakening");
        phase = 1;
        castAge = -1;
        if (scene.arena.archive()) position();
        mark("awake");
        next(Step.STRIKE);
    }

    private void guards(EntitySilentKing king) throws Exception {
        if (age % 6 != 0) return;
        for (Object raw : new ArrayList<>(world.loadedEntityList)) {
            if (raw instanceof EntityResidualOathguard guard && guard.isKingSummon(king.getUniqueID())
                && guard.isEntityAlive()
                && !guard.isKingSummonDormant()
                && guard.attackEntityFrom(DamageSource.causePlayerDamage(actor), 100000F)) {
                record("guard");
                return;
            }
        }
    }

    private void phaseEvent(String event, boolean film) throws Exception {
        if (recovery > 0 && "do-01".equals(code)) record("retry-" + event);
        else if (film) mark(event);
        else record(event);
    }

    private void strike() throws Exception {
        require(boss.isEntityAlive() && lock() == 0 && actual() == phase, "Lost the active phase");
        if (boss instanceof EntitySilentKing king && king.getGuardCount() > 0) {
            guards(king);
            return;
        }
        if (actor.capabilities.disableDamage || !scene.site.inside(actor)
            || ("do-01".equals(code) ? !boss.inBattlefield(actor) : boss.getDistanceSqToEntity(actor) > 30 * 30)
            || !boss.canEntityBeSeen(actor)) {
            if (age % 25 == 0) position();
            return;
        }
        if (castAge < 0) {
            if (RaidArena.skill(boss) <= 0) return;
            castAge = age;
            phaseEvent("cast-" + phase, true);
        }
        if (age - castAge < 22 || boss.hurtResistantTime > 0) return;
        if ("do-02".equals(code) && !scar) {
            pulse((EntityOldEcho) boss);
            return;
        }
        if (scar && "do-02".equals(code) && age - castAge < 56) return;
        if (sentences && "do-01".equals(code) && phase == 4 && recovery == 0) {
            priorHits = hits();
            trialRound = boss.battleRound();
            stasisReady = (long) TestLabReflect.field(TestLabReflect.field(boss, "court"), "stasisReady");
            long firstTick = shifted + BossVitality.SHIFT_TICKS + 1L;
            require(priorHits == 0 && stasisReady == firstTick + CourtClock.COOLDOWN, "Initial stasis deadline");
            mark("sentence-start");
            next(Step.SENTENCES);
            return;
        }
        float before = boss.getHealth();
        if (!boss.attackEntityFrom(DamageSource.causePlayerDamage(actor), 8E7F)) return;
        require(
            before > 0 && boss.getHealth() == BossVitality.floor(phase, boss.getMaxHealth()),
            "Did not stop at the next floor");
        if (phase < 4) {
            require(actual() == phase + 1 && lock() == BossVitality.SHIFT_TICKS && boss.isEntityAlive(), "No shift");
            shifted = world.getTotalWorldTime();
            phaseEvent("shift-" + phase, true);
            next(Step.LOCK);
        } else finish();
    }

    private void lockout() throws Exception {
        long elapsed = world.getTotalWorldTime() - shifted;
        require(
            boss.isEntityAlive() && actual() == phase + 1
                && boss.getHealth() == BossVitality.floor(phase, boss.getMaxHealth()),
            "Health changed in transition");
        if (elapsed == 32 || elapsed == 54) {
            require(boss.hurtResistantTime <= 0 && lock() > 0, "Expected only phase protection");
            float before = boss.getHealth();
            require(
                !boss.attackEntityFrom(DamageSource.causePlayerDamage(actor), 8E7F) && boss.getHealth() == before,
                "Damage leaked through phase lock");
            phaseEvent("immune-" + phase, false);
        }
        if (lock() > 0) return;
        require(elapsed == BossVitality.SHIFT_TICKS, "Unexpected lock duration " + elapsed);
        phase++;
        castAge = -1;
        phaseEvent("ready-" + phase, true);
        next(Step.STRIKE);
    }

    private int vaults(boolean ready) throws Exception {
        RemasterSite site = scene.site.project();
        RemasterData data = RemasterData.get(world);
        require(data.flag(site.id(), RemasterData.OBSERVER_VICTORY) == ready, "Missing archive award");
        java.util.Set<String> ids = new java.util.HashSet<>();
        for (JsonObject node : RemasterRuntime.nodes(site)) {
            String id = RemasterRuntime.string(node, "id", "");
            if (!id.startsWith("antimeme-vault-")) continue;
            int[] p = RemasterRuntime.nodePosition(world, site, node);
            RaidServer.load(world, p[0] >> 4, p[2] >> 4);
            if (!ready) RemasterWorldgen.placeChunk(world, site, p[0] >> 4, p[2] >> 4);
            if (!(world.getTileEntity(p[0], p[1], p[2]) instanceof TileEntitySealedChest seal))
                throw new IllegalStateException("Missing vault " + id);
            boolean active = RemasterRuntime.chestReady(seal);
            boolean claimed = data.flag(site.id(), "claimed:" + id);
            rewards.write(
                row(world.getTotalWorldTime(), site.id(), id, p[0], p[1], p[2], seal.getTier(), active, claimed)
                    + System.lineSeparator());
            require(
                seal.getTier() == 5 && seal.isRemasterNode(site.id(), id) && !claimed && active == ready,
                "Unexpected vault state " + id);
            require(ids.add(id), "Duplicate vault " + id);
        }
        rewards.flush();
        require(ids.size() == 10, "Incomplete vault ring");
        return ready ? ids.size() : 0;
    }

    private void pulse(EntityOldEcho echo) throws Exception {
        require(phase == 1 && echo.isObserverBattle() && !echo.hasReactorScar(), "Invalid reactor target");
        float before = echo.getHealth();
        int x = (int) Math.floor(echo.posX), y = (int) Math.floor(echo.posY) + 1, z = (int) Math.floor(echo.posZ);
        int sign = actor.posZ >= echo.posZ ? -1 : 1;
        int at = z + sign * 18;
        if (!world.isAirBlock(x, y, at)) at = z - sign * 18;
        require(world.isAirBlock(x, y, at), "Obstructed reactor pulse");
        Object burst = TestLabRuinsReactor.blast(world, x + .5, y + .5, at + .5, 25F);
        TestLabReflect.call(burst, "doExplosion");
        for (long[] row : (long[][]) TestLabReflect.field(burst, "destroyedBlockPositions"))
            require(row == null, "Blast scheduled block damage");
        require(
            echo.hasReactorScar() && echo.isEntityAlive()
                && actual() == 1
                && before - echo.getHealth() == echo.getMaxHealth() * .1F,
            "No nonlethal IC2 strike");
        scar = true;
        mark("reactor");
    }

    private void checkArchiveVictory() {
        String site = scene.site.owner();
        FictionTimeline story = FictionTimeline.get(world);
        NBTTagCompound record = story.sites.get(site);
        RemasterData data = RemasterData.get(world);
        boolean released = "do-01".equals(code);
        require(
            record != null && !record.getBoolean("normalVictory") && !data.flag(site, "courtInvitation"),
            "Nuclear route incorrectly granted an invitation");
        require(
            story.worldCompleted() == released && record.getBoolean("complete") == released
                && data.flag(site, "pedestalsReleased") == released,
            "Archive progression and pedestal flags disagree");
        archiveOutcome = released ? "released" : "retaliation";
    }

    private void finish() throws Exception {
        require(!boss.isEntityAlive(), "Boss survived final hit");
        victory = world.getTotalWorldTime();
        if (scene.arena.archive()) checkArchiveVictory();
        if ("do-02".equals(code)) {
            require(scar && confined() && bound(), "Reactor victory released arena");
            vaults = vaults(true);
            mark("kill");
            next(Step.RETALIATE);
        } else {
            if (scene.arena.archive()) {
                require(!confined() && !bound() && FictionTimeline.arenaSpawn(world) == null, "No release");
                vaults = vaults(true);
            } else if (boss instanceof EntitySilentKing) {
                require(
                    ForgottenLakeEncounterData.get(world)
                        .kingDead(scene.site.owner()),
                    "Missing king victory");
            } else require(
                RemasterData.get(world)
                    .flag(scene.site.owner(), "boss-dead:" + code),
                "Missing site victory");
            mark("kill");
            next(Step.REWARD);
        }
    }

    private void retaliation() throws Exception {
        long delta = world.getTotalWorldTime() - victory;
        EntityOldEcho nextBoss = archiveBody();
        if (delta < 240) {
            require(nextBoss == null, "Premature retaliation");
            if (delta == 40) {
                transfer(actor, world, anchor[0] + .5, 251, anchor[2] + .5, 180, 30);
                mark("outside-lock");
            } else if (delta > 40 && !recalled && scene.site.inside(actor)) {
                recalled = true;
                mark("recalled");
            }
            return;
        }
        require(delta <= 260 && recalled, "Late retaliation or failed recall");
        if (nextBoss == null) return;
        require(nextBoss.isCourtBattle() && nextBoss.getEntityId() != boss.getEntityId(), "Wrong retaliation body");
        vaults = vaults(true);
        boss = nextBoss;
        code = "do-01";
        scar = false;
        mark("retaliate");
        next(Step.AWAKE);
    }

    private void sentences() throws Exception {
        require(boss.isEntityAlive() && actual() == 4 && boss.battleRound() == trialRound, "Missing final judge");
        EntityOldEcho echo = (EntityOldEcho) boss;
        long now = world.getTotalWorldTime();
        if (now == stasisReady - 1) {
            int remaining = CourtClock.end(echo.getSkillId()) - echo.getSkillTicks();
            firstFree = now + Math.max(1, remaining);
        }
        if (now == stasisReady) record("stasis-due");
        if (echo.getSkillId() != CourtClock.STASIS) {
            require(stasisCasts == 0 && hits() == 0 && !CourtStasis.held(actor), "Judgment outside stasis");
            return;
        }
        int cast = echo.getSkillTicks();
        if (cast == 0) {
            require(
                stasisCasts == priorHits
                    && (stasisCasts == 0 ? now == firstFree : now == stasisStart + CourtClock.end(CourtClock.STASIS)),
                "Stasis did not take the first free cast");
            stasisStart = now;
            stasisCasts++;
            long deadline = (long) TestLabReflect.field(TestLabReflect.field(boss, "court"), "stasisReady");
            require(deadline == now + CourtClock.COOLDOWN, "Cooldown not tied to the actual cast");
            record("stasis-cast");
        }
        require(cast == now - stasisStart && CourtStasis.held(actor) == CourtClock.stopped(cast), "Stasis clock");
        if (cast == CourtClock.STOP) record("stasis-lock");
        if (cast != CourtClock.RESUME) {
            require(hits() == priorHits, "Judgment outside release");
            return;
        }
        require(stasisCasts < CourtClock.LIMIT && hits() == priorHits + 1, "Missing individual judgment");
        priorHits++;
        if (priorHits >= CourtClock.LIMIT - 2) mark("sentence-" + priorHits);
        else record("sentence");
        // Only arm the next cast. Its recovery, priority, target selection and hit all run on the live boss.
        TestLabReflect.set(TestLabReflect.field(boss, "court"), "stasisReady", now);
        record("stasis-ready");
    }

    private void respawn() throws Exception {
        require(confined() && boss.isEntityAlive(), "Court lost during death");
        if (!returned || actor.worldObj != world || !actor.isEntityAlive()) return;
        require(
            boss.battleRound() != trialRound && actual() == 1 && boss.getHealth() == boss.getMaxHealth() && hits() == 0,
            "Solo wipe did not reset the encounter");
        sustain();
        if (!scene.site.inside(actor) || !contract.equals(binding()) || actor.ticksExisted < 5) return;
        if (recovery == 0) {
            mark("respawn");
            recovery++;
            position();
        }
        if (actor.capabilities.disableDamage) {
            if (age % 60 == 0) position();
            return;
        }
        require(!actor.capabilities.isFlying && !actor.capabilities.allowFlying, "Airborne after respawn");
        if (++recovery < 30) return;
        phase = 1;
        castAge = -1;
        mark("resumed");
        next(Step.STRIKE);
    }

    private void settle() throws Exception {
        if (age == 50) mark("settled");
        if (age < (boss instanceof EntitySilentKing ? 260 : 116)) return;
        require(!confined() && !bound(), "Battle did not release");
        // Outside every authored upper bound, same dimension. No reload can conceal a stale lock.
        int x = anchor[0] - (scene.arena == RaidArena.Arena.KING ? 64 : 0);
        RaidServer.pad(world, x, 250, anchor[2]);
        transfer(actor, world, x + .5, 251, anchor[2] + .5, -90, 30);
        next(Step.OUTSIDE);
    }
}
