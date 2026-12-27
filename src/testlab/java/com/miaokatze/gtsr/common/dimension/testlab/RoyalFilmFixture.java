// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.entity.EntityOtherPlayerMP;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.client.echo.CombatEffectsClient;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.client.weapons.PortableWeaponClient;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatGeometry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverPattern;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.LifeDisintegrationPotion;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.common.weapons.Snapshot;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponNetwork;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.miaokatzecore.client.animation.render.BlockMotionSample;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A bounded queue of live takes in the host's generated arena. No production tick is invoked by the recorder. */
@SideOnly(Side.CLIENT)
public final class RoyalFilmFixture {

    static void press(net.minecraft.client.settings.GameSettings s, int mask) {
        net.minecraft.client.settings.KeyBinding[] keys = { s.keyBindForward, s.keyBindBack, s.keyBindLeft,
            s.keyBindRight, s.keyBindJump, s.keyBindSneak };
        for (int i = 0; i < keys.length; i++)
            net.minecraft.client.settings.KeyBinding.setKeyBindState(keys[i].getKeyCode(), (mask & (1 << i)) != 0);
    }

    public interface Hooks {

        void complete(Map<String, Object> report, Throwable failure);

        default void screenshot(String name) {
            throw new UnsupportedOperationException("Frame capture required");
        }
    }

    private final CalibrationRun terminal;
    private final Hooks hooks;
    private final Path save, root;
    private final File wave;
    private final Map<String, Object> report = new LinkedHashMap<>();
    private Map<String, Object> observations;
    private volatile Throwable failure;
    private volatile int take, cast = -1, nextTake = 1, ready;
    private volatile int rejected;
    private final List<Integer> failed = new ArrayList<>();
    private volatile boolean closing, returned, opened;
    private boolean finished;
    private int serverTicks, elapsed, x, z, deck, frames, warm;
    private double markX, markZ;
    private long lastFrame, intervalStart;
    private WorldServer court;
    private volatile FilmStage scene;
    private final boolean auditions;
    private boolean techniques;
    private final List<RosterTake> roster = new ArrayList<>();
    private volatile boolean rosterActive;
    private int rosterOffset;
    private RosterStage platform;
    private volatile String rosterProblem;
    private final List<FieldWalk> walks = new ArrayList<>();
    private volatile FieldWalk activeWalk;
    private volatile boolean walking;
    private int encounterStart;
    private int waitForEntry;
    private boolean arrived;
    private EntityPlayerMP actor;
    private Minecraft mc;
    private EntityOtherPlayerMP eye;
    private FileChannel raw;
    private ByteBuffer pixels;
    private Field tileSample;
    private Method tileScale;
    private final List<RoyalTake> queue = new ArrayList<>();
    private RoyalTake current;
    private boolean followed;
    private Path folder;
    private int seen, shots, totalFrames, emptySlot, review;
    private volatile int inputs;
    private final int healthBoost;
    private int serial;
    private float observerStart, shooterStart;
    private boolean focus, scripted;
    private CourtFirearms firearms;
    private int kit = -1, stock, alternate;
    private volatile int stableTicks;
    private long previousTick;
    private final ScoreCircuit circuit;
    private final PassageFilm passage;
    private ISound score;
    private SoundCategory category;
    private int poll, exitTicks;
    private volatile boolean leave, left;

    public RoyalFilmFixture(Path plan, Hooks hooks) throws Exception {
        this.hooks = hooks;
        JsonObject settings = json(plan);
        require(
            "gtsr-royal-film-v1".equals(
                settings.get("scriptOnly")
                    .getAsString()),
            "Unexpected film");
        String run = UUID.fromString(System.getProperty("miaotest.host.runId"))
            .toString();
        save = Paths.get(System.getProperty("miaotest.host.worldPath"))
            .toRealPath();
        JsonObject marker = json(save.resolve(".miaotest-host-owner.json"));
        require(
            save.getFileName()
                .toString()
                .equals("MiaoHost-" + run)
                && run.equals(
                    marker.get("runId")
                        .getAsString())
                && save.getParent()
                    .equals(
                        Paths.get(
                            marker.get("parent")
                                .getAsString())
                            .toRealPath()),
            "Run marker");
        require("wave".equals(System.getenv("ALSOFT_DRIVERS")), "Private OpenAL wave driver required");
        root = Paths.get(System.getenv("ALSOFT_CONF"))
            .toRealPath()
            .getParent();
        require(
            root.equals(
                plan.toRealPath()
                    .getParent())
                && run.equals(
                    settings.get("runId")
                        .getAsString()),
            "Capture root");
        wave = root.resolve("game.wav")
            .toFile();
        report.put("runId", run);
        if (settings.has("boss") && "terminal".equals(
            settings.get("boss")
                .getAsString())) {
            circuit = null;
            passage = null;
            auditions = false;
            terminal = new CalibrationRun(root, hooks, report);
            scene = null;
            healthBoost = 0;
            return;
        }
        terminal = null;
        boolean survey = settings.has("boss") && "walk".equals(
            settings.get("boss")
                .getAsString());
        boolean ensemble = settings.has("boss") && "roster".equals(
            settings.get("boss")
                .getAsString());
        circuit = settings.has("boss") && "score".equals(
            settings.get("boss")
                .getAsString()) ? new ScoreCircuit(root, wave, save, report, settings.getAsJsonArray("shots")) : null;
        passage = settings.has("boss") && "passage".equals(
            settings.get("boss")
                .getAsString()) ? new PassageFilm(root, save, wave, report, settings) : null;
        auditions = settings.has("boss") && "auditions".equals(
            settings.get("boss")
                .getAsString());
        techniques = settings.has("boss") && "techniques".equals(
            settings.get("boss")
                .getAsString());
        if (techniques) {
            for (var row : settings.getAsJsonArray("shots")) queue.add(TechniqueTakes.take(row.getAsJsonObject()));
            require(!queue.isEmpty() && queue.size() <= 32, "Expected 1-32 techniques");
        }
        walking = survey || auditions;
        scene = circuit != null || passage != null || ensemble ? null
            : techniques ? new FilmStage(queue.get(0).arenaCode)
                : auditions ? new FilmStage("dc-08")
                    : survey ? new FilmStage("do-02")
                        : new FilmStage(
                            settings.has("boss") ? settings.get("boss")
                                .getAsString() : "dc-10");
        healthBoost = settings.has("healthBoost") ? settings.get("healthBoost")
            .getAsInt() : scene != null && !survey && scene.arena == RaidArena.Arena.KING ? 11 : 32;
        require(healthBoost > 0 && healthBoost <= 200, "Invalid survival health boost");
        report.put("healthBoost", healthBoost);
        if (passage != null) {
            report.put("boss", "passage");
            report.put(
                "scope",
                "Survival, Resistance V, Health Boost 64, assisted admission and player hits, native casts");
        } else if (circuit != null) {
            report.put("boss", "score");
            report.remove("healthBoost");
            report
                .put("scope", "Survival, Resistance V, assisted awakening and normal damage, temporary stairs in air");
        } else if (ensemble) {
            rosterActive = true;
            report.put("boss", "roster");
            report.put(
                "scope",
                "Mature guards on an isolated temporary deck, survival health boost, native AI and controls");
            report.put(
                "rosterColumns",
                "kind partner began recovered joined shots hurt mirror broken interrupted healed brood");
            for (com.google.gson.JsonElement row : settings.getAsJsonArray("shots"))
                roster.add(RosterTake.parse(row.getAsJsonObject()));
            require(!roster.isEmpty() && roster.size() <= 32, "Expected 1-32 roster takes");
        } else if (auditions) {
            report.put("boss", "auditions");
            report.put(
                "scope",
                "Survival, assisted foundry awakening and phase hit, live guard, staged hive, throne, range and minor echoes");
            for (com.google.gson.JsonElement entry : settings.getAsJsonArray("shots")) {
                JsonObject row = entry.getAsJsonObject();
                if (row.has("kind")) {
                    roster.add(RosterTake.parse(row));
                    continue;
                }
                require(roster.isEmpty(), "Minor echoes must follow the range");
                if (row.has("site")) {
                    require(queue.isEmpty(), "Ambient takes must precede staged attacks");
                    walks.add(FieldWalk.listen(row));
                } else {
                    boolean hive = queue.size() < 2;
                    RoyalTake shot = RoyalTake.parse(row, hive ? RaidArena.Arena.HIVE : RaidArena.Arena.KING);
                    require(
                        hive ? shot.skill == (queue.isEmpty() ? 6 : 9)
                            : queue.size() < 4 ? shot.skill == 8 : shot.gun != null,
                        "Unexpected audition");
                    queue.add(shot);
                }
            }
            require(
                walks.size() == 2 && queue.size() > 4 && queue.size() + roster.size() <= 30,
                "Invalid audition queue");
        } else if (techniques) {
            report.put("boss", "techniques");
            report.put(
                "scope",
                "Generated arenas, assisted phase and skill choice, survival with Resistance IV and Health Boost");
        } else if (survey) {
            report.put("scope", "survival entry transfer, resistance IV, native player movement and collisions");
            for (com.google.gson.JsonElement route : settings.getAsJsonArray("shots")) {
                require(queue.isEmpty(), "The optional gaze follows the last walk");
                JsonObject station = route.getAsJsonObject();
                FieldWalk walk = station.has("listen") && station.get("listen")
                    .getAsBoolean() ? FieldWalk.listen(station) : FieldWalk.parse(station);
                walks.add(walk);
                if (station.has("gaze")) {
                    require(walk.number == 54, "Expected the archive at the last stop");
                    RoyalTake followUp = RoyalTake.parse(station.getAsJsonObject("gaze"), scene.arena);
                    require(followUp.skill == ObserverClock.GAZE && followUp.turn, "Expected the gaze control");
                    queue.add(followUp);
                }
            }
            require(!walks.isEmpty() && walks.size() <= 76, "Expected 1-76 sites");
        } else {
            report.put("boss", scene.arena.code);
            report.put(
                "scope",
                scene.arena.prefab + ", survival, resistance IV and health boost "
                    + healthBoost
                    + ", assisted phase and movement");
            for (com.google.gson.JsonElement row : settings.getAsJsonArray("shots"))
                queue.add(RoyalTake.parse(row.getAsJsonObject(), scene.arena));
            require(!queue.isEmpty() && queue.size() <= 32, "Expected 1-32 shots");
        }
        review = settings.has("review") ? settings.get("review")
            .getAsInt() : 0;
        require(review >= 0 && review <= 180, "Invalid review window");
        Files.write(
            root.resolve("music.tsv"),
            ("wallMs\twaveBytes\ttake\tcast\tdimension\ttype\tsound\tcategory\tresult\tmaster\tmusic\tvolume\tplaying\n")
                .getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE_NEW);
    }

    private void open(int index) throws Exception {
        current = queue.get(index - 1 - walks.size());
        folder = current.open(root, index);
        append(
            "frames",
            "take\tcast\twallMs\twaveBytes\tframe\tclientSkillTick\tview\tkeys\tplayerY"
                + "\tsurfaces\ttiles\tlifted\tmaxLift\tblockVertices"
                + (techniques ? "\tsceneDraws\tvertices\tculled\tsceneTiles\tstoneGL\tglassGL\tsteelGL" : ""));
        append(
            "server",
            "take\tcast\twallMs\tskill\tclock\tx\ty\tz\thp\tweight\tground\tmeteor\tphase"
                + "\tbossX\tbossY\tbossZ\texposure\tshots\tbroodShield\tbossHP\tunstableTicks");
        if (scene.tribunal()) append("judgment", "cast\tclip\tsentences\tskill\tage\tbasis");
        if (scene.observer()) append("archive", "cast\tclip\thp\tconvulsion\tresistant\tscar\tlocked\tmarks");
        if (current.gun != null) append(
            "weapon",
            "take\tcast\twallMs\tinput\tkind\tmode\tammo\tloaded\treserve\tserial\treload\tfocus\theat\tspin\tcharge\tbeam\thit\tremote\tflight\tfocusing\tdraw\tduration\tswap\tspent");
        if (current.turn) append("gaze", "cast\tyaw\tpitch\tinside\tsameFloor\taxisDegrees\thp");
        append("sounds", "take\tcast\twallMs\twaveBytes\tsound");
    }

    private static JsonObject json(Path path) throws Exception {
        return new JsonParser().parse(new String(Files.readAllBytes(path), StandardCharsets.UTF_8))
            .getAsJsonObject();
    }

    private void append(String key, String value) throws Exception {
        Files.write(
            folder.resolve(key + ".tsv"),
            (value + "\n").getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND);
    }

    private void rosterTick() throws Exception {
        if (platform == null) {
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            court = DimensionManager.getWorld(dim);
            require(
                court != null && save.equals(
                    court.getSaveHandler()
                        .getWorldDirectory()
                        .toPath()
                        .toRealPath()),
                "Roster dimension outside the owned save");
            if (auditions) {
                // Return to the standalone roster conditions after leaving the court naturally.
                actor.removePotionEffect(Potion.resistance.id);
                actor.removePotionEffect(Potion.field_76434_w.id);
            }
            platform = new RosterStage(actor, court, report);
            x = RosterStage.X;
            deck = RosterStage.Y;
            z = RosterStage.Z;
            return;
        }
        int index = take == 0 ? nextTake : take;
        if (index == 0) return;
        RosterTake shot = roster.get(index - rosterOffset - 1);
        try {
            if (take == 0) {
                folder = shot.open(root, index);
                append("server", RosterStage.HEADER);
                append(
                    "frames",
                    "take\tcast\twallMs\twaveBytes\tframe\tclientSkillTick\tview\tkeys\tplayerY"
                        + "\tsurfaces\ttiles\tlifted\tmaxLift\tblockVertices");
                append("rig", "frame\twallMs\tclock\tbaseClip\tstaggerAge\tmirrorAge\tallyClip\tallyClock");
                append("sounds", "take\tcast\twallMs\twaveBytes\tsound");
                append("hurt", "worldTick\twallMs\ttarget\towner\tdirect\ttype\thpBefore\teventAmount");
                rosterProblem = null;
                markX = x + .5;
                markZ = z + .5;
                platform.prepare(shot, auditions ? 18 : healthBoost);
                emptySlot = platform.slot();
                waitForEntry = 0;
                elapsed = -shot.before;
                cast = elapsed - 1;
                nextTake = 0;
                take = index;
                return;
            }
            require(actor.worldObj == court && actor.isEntityAlive(), "Lost roster player");
            if (rosterProblem != null) throw new IllegalStateException("Roster controls " + rosterProblem);
            if (elapsed == -shot.before) {
                if (ready != index || !platform.ready(shot)) {
                    if (++waitForEntry > 500) throw new IllegalStateException("Roster not ready " + ready + location());
                    return;
                }
                platform.enter(shot, index);
                System.out.println("ROSTER LIVE " + index + " " + shot.kind + " " + shot.partner);
            }
            cast = elapsed++;
            append("server", platform.record(shot, index, cast, inputs));
            if (cast < shot.end) return;
            platform.finish(shot, index, report);
            System.out.println("ROSTER END " + index + " " + shot.kind);
        } catch (IllegalStateException | IllegalArgumentException problem) {
            failed.add(index);
            Files.write(folder.resolve("failure.txt"), (shot.kind + " " + problem).getBytes(StandardCharsets.UTF_8));
            System.out.println("ROSTER FAILED " + index + " " + shot.kind + " " + problem);
            nextTake = 0;
            rejected = index;
        }
        platform.clear();
        take = 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void rosterHurt(LivingHurtEvent event) {
        if (!rosterActive || take == 0 || event.entityLiving.worldObj.isRemote || event.entityLiving.worldObj != court)
            return;
        if (event.entityLiving != actor && event.source.getEntity() != actor) return;
        try {
            // LOWEST observes the Forge amount before remaining reductions. Server HP deltas are the receipt.
            append(
                "hurt",
                row(
                    court.getTotalWorldTime(),
                    System.currentTimeMillis(),
                    RosterStage.id(event.entityLiving),
                    RosterStage.id(event.source.getEntity()),
                    RosterStage.id(event.source.getSourceOfDamage()),
                    event.source.getDamageType(),
                    event.entityLiving.getHealth(),
                    event.ammount));
        } catch (Exception e) {
            cancel(e);
        }
    }

    private void rosterClient() throws Exception {
        int index = take;
        if (index == 0) {
            if (seen == 0 && rejected == 0) return;
            RoyalFilmFixture.press(mc.gameSettings, 0);
            if (raw != null) raw.close();
            raw = null;
            if (rejected == 0 && frames < 2) {
                failed.add(seen);
                Files.write(folder.resolve("failure.txt"), "No recorded frames".getBytes(StandardCharsets.UTF_8));
            }
            eye = null;
            frames = warm = inputs = 0;
            shots = rejected != 0 ? rejected : seen;
            seen = ready = rejected = 0;
            if (shots < rosterOffset + roster.size()) nextTake = shots + 1;
            else closing = true;
            return;
        }
        if (mc.theWorld == null || mc.thePlayer == null
            || mc.thePlayer.dimension != Config.prosperityDimId
            || mc.currentScreen != null
            || rosterProblem != null) return;
        RosterTake shot = roster.get(index - rosterOffset - 1);
        try {
            if (seen != index) {
                seen = index;
                if (shot.fireAt >= 0) firearms = new CourtFirearms(mc, false);
                if (shot.eye != null) sideCamera(shot.eye, shot.look);
            }
            if (ready != index || cast < -shot.before) {
                mc.thePlayer.inventory.currentItem = emptySlot;
                if (Math.abs(mc.thePlayer.posX - x - .5) > .3 || Math.abs(mc.thePlayer.posZ - z - .5) > .3) return;
                if (firearms != null && PortableWeapons.kind(mc.thePlayer.getHeldItem()) != WeaponKind.T20) return;
                warm++;
                if (firearms != null) firearms.input(warm % 75 == 10 ? RoyalTake.LOAD : 0);
                int minimum = index == 1 ? 140 : firearms != null ? 76 : 30;
                if (ready != index && warm >= minimum) {
                    require(wave.length() > 65536, "Missing isolated OpenAL stream");
                    if (index == 1) {
                        report.put("viewport", new int[] { mc.displayWidth, mc.displayHeight });
                        report.put("fov", mc.gameSettings.fovSetting);
                        report.put("particleSetting", mc.gameSettings.particleSetting);
                    }
                    ready = index;
                }
                return;
            }
            EntityOldEcho lead = shot.observed(mc);
            if (lead != null && (shot.cutAt >= 0 || shot.fireAt >= 0)) aim(lead);
            inputs = shot.input(mc, lead, cast);
            RoyalFilmFixture.press(mc.gameSettings, inputs);
            if (firearms != null) firearms.input(inputs);
        } catch (Exception problem) {
            rosterProblem = problem.toString();
        }
    }

    private void walkTick() throws Exception {
        if (take == 0 && nextTake == 0) return;
        if (court == null) {
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            court = DimensionManager.getWorld(dim);
        }
        int index = take == 0 ? nextTake : take;
        FieldWalk walk = walks.get(index - 1);
        if (take == 0 && activeWalk != walk) {
            activeWalk = walk;
            folder = Files.createDirectory(
                root.resolve(String.format(java.util.Locale.ROOT, "take-%02d-s%02d", index, walk.number)));
            append("server", "cast\twallMs\tx\ty\tz\thp\tground\tinput\tgoal\tserverSneak");
            append(
                "frames",
                "take\tcast\twallMs\twaveBytes\tframe\tclientSkillTick\tview\tkeys\tplayerY\tsurfaces\ttiles\tlifted\tmaxLift\tblockVertices");
            append("sounds", "take\tcast\twallMs\twaveBytes\tsound");
        }
        try {
            if (take == 0) {
                if (!walk.locate(court, report)) return;
                walk.transfer(actor, court);
                actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 36000, 3, true));
                actor.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, healthBoost - 1, true));
                actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
                elapsed = waitForEntry = 0;
                cast = -1;
                nextTake = 0;
                take = index;
                return;
            }
            require(actor.worldObj == court && actor.isEntityAlive(), "Lost the walker");
            if (ready != index || walk.awaitingShield(actor)) {
                require(++waitForEntry <= 400, "Client not at entry or arrival protection still active");
                return;
            }
            cast = elapsed++;
            boolean done = walk.step(actor, court);
            append(
                "server",
                row(
                    cast,
                    System.currentTimeMillis(),
                    actor.posX,
                    actor.boundingBox.minY,
                    actor.posZ,
                    actor.getHealth(),
                    actor.onGround,
                    inputs,
                    walk.goal(),
                    actor.isSneaking()));
            if (!done) return;
            JsonObject shot = new com.google.gson.Gson().toJsonTree(walk)
                .getAsJsonObject();
            shot.addProperty("before", 0);
            shot.addProperty("end", cast);
            Files.write(
                folder.resolve("shot.json"),
                shot.toString()
                    .getBytes(StandardCharsets.UTF_8));
            System.out.println("WALK END " + walk.site + " ticks=" + elapsed);
        } catch (IllegalStateException | IllegalArgumentException problem) {
            failed.add(index);
            Files.write(folder.resolve("failure.txt"), (walk.site + " " + problem).getBytes(StandardCharsets.UTF_8));
            System.out.println("WALK FAILED " + walk.site + " " + problem);
            nextTake = 0;
            rejected = index;
        }
        take = 0;
    }

    private void walkClient() throws Exception {
        int index = take;
        if (index == 0) {
            RoyalFilmFixture.press(mc.gameSettings, 0);
            if (seen == 0 && rejected == 0) return;
            if (raw != null) raw.close();
            raw = null;
            frames = warm = inputs = 0;
            shots = rejected != 0 ? rejected : seen;
            seen = ready = rejected = 0;
            if (shots < walks.size()) nextTake = shots + 1;
            else if (queue.isEmpty()) closing = true;
            else {
                // The scene must locate its own site. Keep the host, world and sole survival player.
                activeWalk = null;
                walking = false;
            }
            return;
        }
        if (mc.theWorld == null || mc.thePlayer == null
            || mc.thePlayer.dimension != Config.prosperityDimId
            || mc.currentScreen != null) return;
        seen = index;
        if (ready != index) {
            // After the dimension switch the player can arrive before the surrounding chunks.
            // Keep the movement clock stopped until the approach is loaded and the client can draw it.
            if (!activeWalk.atEntry(mc.thePlayer)) {
                warm = 0;
                return;
            }
            if (index == 1 && !auditions) {
                int cx = net.minecraft.util.MathHelper.floor_double(mc.thePlayer.posX) >> 4;
                int cz = net.minecraft.util.MathHelper.floor_double(mc.thePlayer.posZ) >> 4;
                for (int x = cx - 1; x <= cx + 1; x++) for (int z = cz - 1; z <= cz + 1; z++) {
                    if (mc.theWorld.getChunkFromChunkCoords(x, z)
                        .isEmpty()) return;
                }
            }
            if (++warm >= (index == 1 && !auditions ? 80 : 20)) ready = index;
            return;
        }
        inputs = activeWalk.keys(mc);
        RoyalFilmFixture.press(mc.gameSettings, inputs);
    }

    private void arrive() throws Exception {
        if (court == null) {
            int dim = Config.prosperityDimId;
            if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
            court = DimensionManager.getWorld(dim);
            scene.site.locate(court, scene.arena);
        }
        if (!scene.site.prepare(report)) return;
        int[] anchor = scene.site.anchor();
        x = anchor[0];
        deck = anchor[1];
        z = anchor[2];
        boolean king = scene.arena == RaidArena.Arena.KING;
        markX = x + (king ? -13.5 : scene.arena.archive() ? .5 : -1.5);
        markZ = z + (king ? 3.5 : scene.arena.archive() ? 12.5 : scene.hive() ? 22.5 : -19.5);
        if (king) report.put("court", anchor);
        // As in RaidServer, walk out of AngerMod's arrival protection before staging a hit.
        TestLabCommand.transfer(actor, court, markX + (king ? -10 : scene.hive() ? 7 : 10), deck + 1, markZ, -83, -14);
        TestLabCommand.transfer(actor, court, markX, deck + 1, markZ, king ? -102 : scene.hive() ? -175 : -6, -14);
        arrived = true;
        actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 36000, 3, true));
        // The last upheaval alone can do four 18 HP hits through resistance IV.
        actor.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, healthBoost - 1, true));
        actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
        System.out.println("ROYAL COURT " + scene.site.owner() + " deck=" + deck);
    }

    private String location() {
        int u = (int) Math.floor(actor.posX), v = (int) Math.floor(actor.posZ);
        return " at " + actor.posX
            + ","
            + actor.posY
            + ","
            + actor.posZ
            + " feet="
            + actor.boundingBox.minY
            + " ground="
            + actor.onGround
            + " protected="
            + actor.capabilities.disableDamage
            + " support="
            + court.getBlock(u, deck - 1, v)
                .getUnlocalizedName();
    }

    private double surface() {
        double y = -1;
        for (Object box : court.getCollidingBoundingBoxes(
            actor,
            AxisAlignedBB.getBoundingBox(markX - .29, deck - 1.1, markZ - .29, markX + .29, deck + 1, markZ + .29))) {
            y = Math.max(y, ((AxisAlignedBB) box).maxY);
        }
        return y;
    }

    public void serverTick(Object value) throws Exception {
        if (!opened || returned) return;
        MinecraftServer server = (MinecraftServer) value;
        if (closing) {
            returned = true;
            return;
        }
        require(!server.isDedicatedServer() && ++serverTicks < 36000, "Owned integrated server deadline");
        List<?> players = server.getConfigurationManager().playerEntityList;
        if (players.isEmpty()) return;
        require(players.size() == 1, "Only one player permitted");
        if (actor == null) {
            actor = (EntityPlayerMP) players.get(0);
            require(
                !actor.capabilities.isCreativeMode
                    && actor.theItemInWorldManager.getGameType() == WorldSettings.GameType.SURVIVAL,
                "Survival required");
            require(
                Boolean.TRUE.equals(
                    TestLabReflect.call(
                        TestLabReflect.type("com.miaokatze.miaokatzecore.testlab.LabWorldPolicy"),
                        "owns",
                        actor.worldObj)),
                "The host must own this world");
        }
        if (actor.ticksExisted < 50) return;
        if (passage != null) {
            passage.route.tick((EntityPlayerMP) players.get(0));
            return;
        }
        if (circuit != null) {
            require(actor == players.get(0), "Listener changed");
            circuit.route.tick(actor);
            return;
        }
        if (rosterActive) {
            require(actor == players.get(0), "Roster player changed");
            rosterTick();
            return;
        }
        if (terminal != null) {
            require(actor == players.get(0) && actor.isEntityAlive(), "Lost the terminal operator");
            if (terminal.tick(actor)) closing = true;
            return;
        }
        if (walking) {
            require(actor == players.get(0), "Walker changed");
            walkTick();
            return;
        }
        if (auditions && arrived && take == 0 && nextTake == walks.size() + 3 && scene.hive()) {
            scene = new FilmStage("dc-10");
            court = null;
            arrived = false;
            encounterStart = serverTicks;
        }
        if (techniques && arrived && take == 0 && nextTake > 0) {
            String code = queue.get(nextTake - 1).arenaCode;
            if (!code.equals(scene.arena.code)) {
                scene.retire();
                scene = new FilmStage(code);
                court = null;
                arrived = false;
                encounterStart = serverTicks;
            }
        }
        if (!arrived) {
            if (encounterStart == 0) {
                encounterStart = serverTicks;
                court = null;
                nextTake = walks.size() + 1;
            }
            arrive();
            return;
        }
        require(actor == players.get(0) && actor.worldObj == court && actor.isEntityAlive(), "Lost the sole actor");
        if (scene.boss == null) {
            require(serverTicks - encounterStart < 1800, "Boss failed to awaken " + report + location());
            if (!scene.bind(court, actor, report)) {
                if (serverTicks % 80 == 0) System.out.println("ROYAL WAIT " + report + location());
                return;
            }
            if (techniques) report.put(
                scene.arena.code + "Origin",
                new double[] { x, deck, z, scene.boss.posX, scene.boss.posY, scene.boss.posZ });
        }
        // Only the starter is directed. Observe the next attack before restoring the idle gate.
        if (take == 0 || current == null
            || !current.followUp
            || elapsed <= 0
            || followed && elapsed >= current.freeUntil) scene.idle();
        else if (scene.skill() != 0 && scene.skill() != current.skill && (!followed || scene.clock() == 0)) {
            boolean active = scene.reinforced(current.key);
            append("chains", row(take, current.key, elapsed, scene.skill(), scene.clock(), active));
            require(followed || active, "Reinforcement already gone before attack after " + current.key);
            followed = true;
        }
        if (leave) {
            if (!left) {
                releaseKit();
                // Restore health only after the final filmed hit and its native health cap have expired.
                if (LifeDisintegrationPotion.instance() != null
                    && actor.isPotionActive(LifeDisintegrationPotion.instance())) return;
                actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
                if (scene.arena != RaidArena.Arena.KING) {
                    RaidServer.pad(court, x, 250, z);
                    TestLabCommand.transfer(actor, court, x + .5, 251, z + .5, 0, 0);
                    left = true;
                    return;
                }
                // A naturally solid treetop above the site's vertical limit, within the loaded court.
                ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(court);
                outer: for (int i = -28; i <= 8; i++) for (int j = -24; j <= 24; j++) {
                    int a = x + i, b = z + j, h = court.getHeightValue(a, b);
                    if (h <= deck + 13 || h > 253
                        || !court.isAirBlock(a, h, b)
                        || !court.isAirBlock(a, h + 1, b)
                        || data.contains(scene.site.owner(), a + .5, h, b + .5)
                        || !court.getBlock(a, h - 1, b)
                            .isNormalCube())
                        continue;
                    TestLabCommand.transfer(actor, court, a + .5, h, b + .5, 0, 0);
                    System.out.println("ROYAL EXIT " + a + " " + h + " " + b);
                    break outer;
                }
                left = true;
            }
            return;
        }
        if (rejected != 0) return;
        int active = take == 0 ? nextTake : take;
        if (active == 0) return;
        try {
            sample(active);
        } catch (IllegalStateException | ReflectiveOperationException failure) {
            // Save shot failures independently. Unsafe ownership, actor and I/O failures remain fatal.
            failed.add(active);
            String problem = "ROYAL FAILED " + active + " " + TestLabReflect.unwrap(failure) + location();
            System.err.println(problem);
            Files.write(folder.resolve("failure.txt"), problem.getBytes(StandardCharsets.UTF_8));
            nextTake = 0;
            rejected = active;
            take = 0;
        }
    }

    private void sample(int active) throws Exception {
        if (take == 0) {
            if (scene.skill() != 0 || scene.meteor() >= 0) return;
            if (actor.capabilities.disableDamage) {
                return;
            }
            if (LifeDisintegrationPotion.instance() != null && actor.isPotionActive(LifeDisintegrationPotion.instance())
                || actor.isPotionActive(Potion.moveSlowdown)
                || actor.isPotionActive(Potion.weakness)) return;
            stage(active);
            return;
        }
        long now = System.nanoTime();
        stableTicks = now - previousTick >= 25000000L && now - previousTick <= 85000000L ? stableTicks + 1 : 0;
        previousTick = now;
        if (ready != take) return;
        cast = elapsed;
        if (elapsed == 0) {
            require(!actor.capabilities.disableDamage && !actor.capabilities.isCreativeMode, "Protected actor");
            require(
                current.weapon() == null ? actor.getHeldItem() == null
                    : PortableWeapons.kind(actor.getHeldItem()) == current.weapon(),
                "Wrong held item");
            require(Math.abs(actor.boundingBox.minY - surface()) < .125, "Not standing on the deck " + location());
            if (current.fieldAt >= 0) {
                observerStart = scene.boss.getHealth();
                shooterStart = actor.getHealth();
            }
            if (current.gun == null) scene.cast(current, actor);
            System.out
                .println("ROYAL LIVE " + take + " skill=" + current.skill + " phase=" + current.phase + location());
        }
        if (current.armed && cast >= 0 && cast <= 124) {
            require(RaidRange.serial(actor) == serial, "Shot escaped the stasis input gate");
            if (cast == 0 || cast == 119) {
                ItemStack held = actor.getHeldItem();
                require(
                    held != null && held.hasTagCompound()
                        && !held.getTagCompound()
                            .getCompoundTag("gtsr.weapon")
                            .getString("loadedPack")
                            .isEmpty(),
                    "The weapon probe needs a loaded T20");
            }
        }
        if (current.gun == null && cast >= 0) scene.sample(current, actor, cast, observations);
        if (scene.tribunal()) append("judgment", scene.judgment(cast, actor));
        if (scene.observer()) append("archive", scene.archive(cast, current));
        if (techniques && "F2".equals(current.key) && cast >= 0 && (current.eye == null || eye != null)) {
            TechniqueTakes.trackFoundry(current.eye == null ? mc.thePlayer : eye, scene.boss);
        } else if (techniques && current.eye == null && cast >= 0) TechniqueTakes.follow(current, cast, mc.thePlayer);
        else if (techniques && current.eye != null && eye != null) {
            eye.prevRotationPitch = eye.rotationPitch;
            eye.rotationPitch = TechniqueTakes.spectatorPitch(current, cast);
        }
        if (current.turn && cast >= ObserverClock.contact(ObserverClock.GAZE, 0)
            && cast <= ObserverClock.last(ObserverClock.GAZE)) {
            CombatGeometry mark = scene.footprints()[0];
            require(mark != null, "Missing gaze basis");
            append(
                "gaze",
                row(
                    cast,
                    actor.rotationYaw,
                    actor.rotationPitch,
                    ObserverPattern.covers(mark, ObserverClock.GAZE, cast, actor.posX, actor.posY, actor.posZ),
                    mark.sharesFloor(court, actor.posX, actor.posY, actor.posZ),
                    ObserverPattern.sweep(cast),
                    actor.getHealth()));
        }
        append(
            "server",
            row(
                take,
                cast,
                System.currentTimeMillis(),
                scene.skill(),
                scene.clock(),
                actor.posX,
                actor.posY,
                actor.posZ,
                actor.getHealth(),
                actor.isPotionActive(Potion.moveSlowdown),
                actor.onGround,
                scene.meteor(),
                scene.phase(),
                scene.boss.posX,
                scene.boss.posY,
                scene.boss.posZ,
                scene.exposure(),
                RaidRange.serial(actor) - serial,
                scene.pending(),
                scene.boss.getHealth(),
                current.gun != null ? TestLabReflect.field(scene.boss, "singularityWindow") : 0));
        if (++elapsed > current.end) {
            require(!current.followUp || followed, "Natural follow-up missing for " + current.key);
            require(scene.skill() == 0 && scene.meteor() < 0, "Capture ended during an attack");
            if (current.armed && !stasisTake()) require(RaidRange.serial(actor) == serial, "Unexpected shot");
            else if (current.weapon() != null) require(RaidRange.serial(actor) > serial, "Weapon did not fire");
            if (current.fieldAt >= 0) {
                require(scene.boss.getHealth() < observerStart, "1225 did not hit the observer");
                require(scene.convulsed == (current.phase == 3), "Unexpected 1225 convulsion");
                if (techniques && current.skill == ObserverClock.BLADE)
                    require((actor.getHealth() < shooterStart) == (current.phase == 4), "Unexpected blade damage");
            }
            System.out.println("ROYAL END " + take);
            take = 0;
        }
    }

    static String row(Object... values) {
        StringBuilder text = new StringBuilder();
        for (Object value : values) {
            if (text.length() != 0) text.append('\t');
            text.append(value);
        }
        return text.toString();
    }

    private void releaseKit() {
        if (kit < 0) return;
        actor.inventory.setInventorySlotContents(kit, null);
        actor.inventory.setInventorySlotContents(stock, null);
        if (alternate >= 0) actor.inventory.setInventorySlotContents(alternate, null);
        if (current.third) actor.setCurrentItemOrArmor(3, null);
        actor.inventoryContainer.detectAndSendChanges();
        kit = -1;
    }

    private boolean stasisTake() {
        return scene.tribunal()
            && current.skill == com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock.STASIS;
    }

    private void stage(int index) throws Exception {
        releaseKit();
        open(index);
        if (current.gun == null) report.put("observations" + index, observations = new LinkedHashMap<>());
        markX = x + .5 + current.x;
        markZ = z + .5 + current.z;
        double y = surface();
        require(y >= deck - 1 && y <= deck + 1, "Missing court floor " + location());
        scene.reset(current);
        if (scene.arena == RaidArena.Arena.FOUNDRY || scene.hive()) {
            report.put("roamersCleared" + index, scene.clearRoamers(markX, y, markZ));
        }
        emptySlot = -1;
        for (int slot = 8; slot >= 0; slot--) if (actor.inventory.getStackInSlot(slot) == null) {
            emptySlot = slot;
            break;
        }
        require(emptySlot >= 0, "Need a free hotbar slot");
        serial = RaidRange.serial(actor);
        if (current.gun != null) {
            stock = alternate = -1;
            for (int slot = 9; slot < 36; slot++) {
                if (actor.inventory.getStackInSlot(slot) != null) continue;
                if (stock < 0) stock = slot;
                else {
                    alternate = slot;
                    break;
                }
            }
            require(alternate >= 0, "Need two free ammo slots");
            if (current.third) {
                require(actor.getEquipmentInSlot(3) == null, "Occupied chest slot");
                actor.setCurrentItemOrArmor(3, new ItemStack(net.minecraft.init.Items.iron_chestplate));
            }
            kit = emptySlot;
            CourtFirearms.equip(actor, current, kit, stock, alternate);
        } else if (current.weapon() != null) {
            int ammo = 9;
            while (ammo < 36 && actor.inventory.getStackInSlot(ammo) != null) ammo++;
            require(ammo < 36, "Need an empty ammunition slot");
            int id = current.weapon().id;
            if (current.armed) {
                kit = emptySlot;
                stock = ammo;
                alternate = -1;
            }
            actor.inventory.setInventorySlotContents(ammo, new ItemStack(PortableWeapons.ammo[id]));
            actor.inventory.setInventorySlotContents(emptySlot, new ItemStack(PortableWeapons.weapons[id]));
            actor.inventoryContainer.detectAndSendChanges();
        }
        TestLabCommand.transfer(actor, court, markX, y, markZ, current.yaw, current.pitch);
        actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 8, true));
        System.out.println("ROYAL STAGE " + index + " floor=" + y + location());
        previousTick = 0;
        stableTicks = 0;
        followed = false;
        elapsed = -current.before;
        cast = elapsed - 1;
        take = index;
        nextTake = 0;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void passageDeath(LivingDeathEvent event) {
        if (passage != null && event.entityLiving instanceof EntityPlayerMP player)
            passage.route.died(player, event.source);
    }

    public void serverStopping(Object server) {
        closing = true;
    }

    public void cancel(Throwable cause) {
        if (failure == null) failure = cause == null ? new IllegalStateException("Cancelled") : cause;
        closing = true;
    }

    public boolean completeForExit() {
        return finished;
    }

    public void clientTick(Object client) throws Exception {
        if (finished) return;
        mc = (Minecraft) client;
        if (firearms != null && (closing || take == 0)) {
            firearms.close();
            firearms = null;
        }
        if (closing) {
            if (opened && !returned && mc.getIntegratedServer() != null && failure == null) return;
            finished = true;
            if (circuit != null || passage != null) {
                totalFrames = circuit != null ? circuit.count : passage.count;
                try {
                    if (passage != null) passage.close(mc.gameSettings);
                    else circuit.close(mc.gameSettings);
                    report.put("localMixRestored", true);
                } catch (Exception e) {
                    if (failure == null) failure = e;
                }
            }
            RoyalFilmFixture.press(mc.gameSettings, 0);
            if (terminal == null) MinecraftForge.EVENT_BUS.unregister(this);
            if (raw != null) raw.close();
            report.put("takes", shots);
            report.put("frameCount", totalFrames);
            report.put("failedTakes", failed);
            hooks.complete(
                report,
                failure == null && !failed.isEmpty() ? new IllegalStateException("Failed takes " + failed) : failure);
            return;
        }
        if (!opened) {
            if (!(mc.currentScreen instanceof GuiMainMenu) && (mc.currentScreen == null || !mc.currentScreen.getClass()
                .getName()
                .equals("lumien.custommainmenu.gui.GuiCustom"))) return;
            require(mc.theWorld == null && mc.getIntegratedServer() == null, "Refusing to replace a world");
            if (terminal != null) {
                opened = true;
                TestLabProfileSupport.launchFlatWorld(mc, 61312138L, save, "Calibration");
                return;
            }
            if (passage != null) passage.begin(mc.gameSettings);
            else if (circuit != null) circuit.begin(mc.gameSettings);
            else {
                mc.gameSettings.setSoundLevel(SoundCategory.MUSIC, 0);
                mc.gameSettings.setSoundLevel(SoundCategory.MASTER, techniques ? .63F : .8F);
                mc.gameSettings.hideGUI = false;
                mc.gameSettings.limitFramerate = 75;
                mc.gameSettings.enableVsync = false;
            }
            MinecraftForge.EVENT_BUS.register(this);
            opened = true;
            TestLabProfileSupport.launchFlatWorld(
                mc,
                61312138L,
                save,
                passage != null ? "passage"
                    : circuit != null ? "score"
                        : rosterActive ? "roster" : walks.isEmpty() ? scene.arena.prefab : "walk");
            return;
        }
        if (passage != null) {
            if (passage.tick(mc)) closing = true;
            return;
        }
        if (circuit != null) {
            if (circuit.tick(mc)) closing = true;
            return;
        }
        if (rosterActive) {
            rosterClient();
            return;
        }
        if (terminal != null) {
            terminal.client(mc);
            return;
        }
        if (walking) {
            walkClient();
            return;
        }
        if (score != null && (++poll % 20 == 0 || leave && exitTicks == 90)) {
            logMusic(
                leave ? "exit" : "poll",
                score,
                category,
                "tracked",
                mc.getSoundHandler()
                    .isSoundPlaying(score));
        }
        if (leave) {
            if (left && ++exitTicks > 90) {
                if (roster.isEmpty()) closing = true;
                else {
                    current = null;
                    rosterOffset = shots;
                    nextTake = shots + 1;
                    rosterActive = true;
                }
            }
            return;
        }
        if (take == 0 && (seen != 0 || rejected != 0)) {
            if (scripted) {
                mc.inGameHasFocus = focus;
                scripted = false;
            }
            RoyalFilmFixture.press(mc.gameSettings, 0);
            inputs = 0;
            require(rejected != 0 || raw != null && frames > 0, "No completed frames");
            if (raw != null) raw.close();
            raw = null;
            frames = 0;
            shots = rejected != 0 ? rejected : seen;
            rejected = 0;
            seen = ready = 0;
            eye = null;
            intervalStart = System.nanoTime();
            if (shots < queue.size() + walks.size()) nextTake = shots + 1;
            else if (review == 0) leave = true;
            return;
        }
        if (take == 0 && shots > walks.size() && nextTake == 0) {
            Path again = root.resolve("take-" + (shots + 1) + ".json");
            if (Files.isRegularFile(again) && shots < 32) {
                queue.add(RoyalTake.parse(json(again), scene.arena));
                nextTake = shots + 1;
            } else if (Files.isRegularFile(root.resolve("done"))
                || System.nanoTime() - intervalStart > review * 1000000000L) {
                    leave = true;
                }
            return;
        }
        if (take == 0 || mc.thePlayer == null
            || mc.theWorld == null
            || mc.thePlayer.dimension != Config.prosperityDimId
            || mc.currentScreen != null) return;
        if (seen != take) {
            seen = take;
            warm = 0;
            if (current.gun != null) {
                firearms = new CourtFirearms(mc, current.third);
            } else if (current.weapon() != null) {
                focus = mc.inGameHasFocus;
                scripted = true;
            }
            if (current.eye != null) sideCamera();
        }
        if (scripted) {
            // As at the firing range, let the game handle reload, firing, recoil, networking and sound.
            mc.inGameHasFocus = false;
            boolean equipped = PortableWeapons.kind(mc.thePlayer.getHeldItem()) == current.weapon();
            if (equipped) {
                Snapshot snapshot = PortableWeaponClient.snapshot(mc.thePlayer);
                boolean reload = ready != seen && warm % 30 == 8 && (snapshot == null || snapshot.magazine == 0);
                WeaponNetwork.sendControls(
                    emptySlot,
                    current.armed ? stasisTake() && (cast >= 66 && cast < 90 || cast >= 128 && cast < 132)
                        : current.fieldAt >= 0 ? fieldAim() : cast >= current.qlzAt && cast < current.qlzAt + 3,
                    false,
                    reload,
                    false,
                    mc.thePlayer.rotationYaw,
                    mc.thePlayer.rotationPitch);
            }
        }
        if (ready != seen) {
            mc.thePlayer.inventory.currentItem = emptySlot;
            if (mc.theWorld.getEntityByID(scene.boss.getEntityId()) == null) return;
            // Travelling to a different site can leave the integrated server catching up on chunk generation.
            // Warm the first shot of every new arena, even when several sites share this one world.
            boolean arriving = seen == walks.size() + 1
                || techniques && !scene.arena.code.equals(queue.get(seen - 2).arenaCode);
            int minimum = arriving
                ? Math.max(scene.arena == RaidArena.Arena.KING ? 340 : techniques ? 200 : 140, current.warm)
                : current.warm;
            if (scripted) minimum = Math.max(120, minimum);
            if (firearms != null && PortableWeapons.kind(mc.thePlayer.getHeldItem()) != current.gun) return;
            if (++warm < minimum || warm < minimum + 200 && stableTicks < 30) return;
            require(wave.length() > 65536, "OpenAL is not writing the isolated capture");
            report.put("viewport", new int[] { mc.displayWidth, mc.displayHeight });
            report.put("fov", mc.gameSettings.fovSetting);
            if (seen == 1) report.put("particleSetting", mc.gameSettings.particleSetting);
            ready = seen;
        }
        if (current.turn) {
            // Opposite views at the same position must take the same hit.
            int elapsedTurn = cast - ObserverClock.contact(ObserverClock.GAZE, 0) - 4;
            mc.thePlayer.rotationYaw = current.yaw + 15F * Math.min(12, Math.max(0, elapsedTurn));
        }
        inputs = current.keys(cast, Math.hypot(mc.thePlayer.posX - markX, mc.thePlayer.posZ - markZ));
        RoyalFilmFixture.press(mc.gameSettings, inputs);
        if (firearms != null) {
            firearms.input(inputs);
            Snapshot s = PortableWeaponClient.snapshot(mc.thePlayer);
            if (s != null && current.gun == WeaponKind.SINGULARITY
                && cast >= 0
                && !report.containsKey("chargeShaderLinked" + seen)) {
                Object shader = TestLabReflect
                    .field(Class.forName("com.miaokatze.gtsr.client.weapons.SingularityWeaponFx"), "CHARGE");
                Object program = TestLabReflect.field(shader, "program");
                report.put(
                    "chargeShaderLinked" + seen,
                    program != null && (int) TestLabReflect.call(program, "getProgram") > 0);
            }
            if (s != null) append(
                "weapon",
                row(
                    seen,
                    cast,
                    System.currentTimeMillis(),
                    inputs,
                    s.kind,
                    s.mode,
                    s.ammoType,
                    s.magazine,
                    s.reserve,
                    s.shotSerial,
                    s.reloadTicks,
                    PortableWeaponClient.focusProgress(),
                    s.heat,
                    s.spin,
                    s.chargeTicks,
                    s.beamTicks,
                    s.hit,
                    s.remoteTicks,
                    s.inFlight,
                    s.focusing,
                    s.drawTicks,
                    s.reloadDuration,
                    s.swappingFeed,
                    s.spentCell));
        }
    }

    private boolean fieldAim() {
        if (cast < current.fieldAt - 8 || cast >= current.fieldAt + 45) return false;
        if (!(mc.theWorld.getEntityByID(scene.boss.getEntityId()) instanceof EntityOldEcho body)) return false;
        aim(body);
        if (current.phase == 4) return cast >= current.fieldAt && cast < current.fieldAt + 18;
        return cast >= current.fieldAt && !body.resistsConvulsion() && !body.isConvulsing();
    }

    private void aim(EntityOldEcho child) {
        double dx = child.posX - mc.thePlayer.posX;
        double dz = child.posZ - mc.thePlayer.posZ;
        double dy = child.boundingBox.minY + .5 * child.height - mc.thePlayer.posY - mc.thePlayer.getEyeHeight();
        mc.thePlayer.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        mc.thePlayer.rotationPitch = (float) -Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
    }

    private void sideCamera() {
        sideCamera(current.eye, current.look);
        if (techniques) eye.prevRotationPitch = eye.rotationPitch = TechniqueTakes.spectatorPitch(current, 0);
    }

    private void sideCamera(double[] origin, double[] target) {
        double dx = target[0] - origin[0], dz = target[2] - origin[2];
        eye = new EntityOtherPlayerMP(mc.theWorld, new GameProfile(UUID.randomUUID(), "RoyalView"));
        eye.setPosition(x + .5 + origin[0], deck + origin[1] + eye.yOffset - 1.62, z + .5 + origin[2]);
        eye.lastTickPosX = eye.prevPosX = eye.posX;
        eye.lastTickPosY = eye.prevPosY = eye.posY;
        eye.lastTickPosZ = eye.prevPosZ = eye.posZ;
        eye.prevRotationYaw = eye.rotationYaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90);
        eye.prevRotationPitch = eye.rotationPitch = (float) Math
            .toDegrees(Math.atan2(origin[1] - target[1], Math.hypot(dx, dz)));
    }

    private void logMusic(String type, ISound track, SoundCategory group, String result, boolean playing)
        throws Exception {
        String line = row(
            System.currentTimeMillis(),
            wave.length(),
            seen,
            cast,
            mc.thePlayer == null ? "menu" : mc.thePlayer.dimension,
            type,
            track.getPositionedSoundLocation(),
            group,
            result,
            mc.gameSettings.getSoundLevel(SoundCategory.MASTER),
            mc.gameSettings.getSoundLevel(SoundCategory.MUSIC),
            track.getVolume(),
            playing);
        Files.write(
            root.resolve("music.tsv"),
            (line + "\n").getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.APPEND);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
    public void sound(PlaySoundEvent17 event) {
        try {
            if (event.sound == null) return;
            String original = event.sound.getPositionedSoundLocation()
                .toString();
            boolean battle = original.startsWith("gtsr:") && original.endsWith(".battle");
            if (battle || event.category == SoundCategory.MUSIC) {
                boolean blocked = event.result == null || event.isCanceled();
                logMusic(
                    "event",
                    event.sound,
                    event.category,
                    blocked ? "blocked" : event.result == event.sound ? "allowed" : "replaced",
                    false);
                if (battle && !blocked) {
                    if (circuit != null) circuit.accepted(event.result);
                    score = event.result;
                    category = event.category;
                    poll = 0;
                }
            }
            if (passage != null && event.result != null && !event.isCanceled()) passage.sound(event.result);
            if (event.result == null || seen == 0
                || rosterActive && (take != seen || cast < -roster.get(seen - rosterOffset - 1).before)) return;
            String key = event.result.getPositionedSoundLocation()
                .toString();
            if (!rosterActive && !walking
                && !key.startsWith("gtsr:king.")
                && !key.startsWith("gtsr:colossus.")
                && !key.startsWith("gtsr:hive.")
                && !key.startsWith("gtsr:entity.do-01.")
                && !key.startsWith("gtsr:entity.do-02.")
                && !(scene.observer() && "minecraft:random.explode".equals(key))
                && !((scripted || firearms != null) && key.startsWith("gtsr:"))) return;
            append(
                "sounds",
                seen + "\t" + cast + "\t" + System.currentTimeMillis() + "\t" + wave.length() + "\t" + key);
        } catch (Exception e) {
            cancel(e);
        }
    }

    // Read after RenderWorldLast. Only submitted vertices prove a draw. Some styles do not emit shadows.
    private String blockMotion() throws ReflectiveOperationException {
        Map<?, ?> active = (Map<?, ?>) TestLabReflect.field(CombatEffects.receiver, "active");
        int vertices = active.isEmpty() ? 0
            : (int) TestLabReflect.field(TestLabReflect.field(CombatEffects.receiver, "blocks"), "used");
        int surfaces = 0, tiles = 0, lifted = 0;
        double peak = 0;
        for (Object effect : active.values()) {
            Object surface = TestLabReflect.field(effect, "surface");
            if (surface == null) continue;
            surfaces++;
            Object[] samples = (Object[]) TestLabReflect.field(surface, "tiles");
            int size = (int) TestLabReflect.field(surface, "size");
            tiles += size;
            if (vertices == 0) continue;
            double age = (double) TestLabReflect.field(surface, "emittedAge");
            if (!Double.isFinite(age)) continue;
            for (int i = 0; i < size; i++) {
                if (tileSample == null) {
                    tileSample = TestLabReflect.findField(samples[i], "sample");
                    tileScale = TestLabReflect.method(samples[i], "scale", double.class);
                }
                if ((double) tileScale.invoke(samples[i], age) <= 0) continue;
                double height = ((BlockMotionSample) tileSample.get(samples[i])).motion.lift();
                if (height > 0) lifted++;
                peak = Math.max(peak, height);
            }
        }
        String stats = row(surfaces, tiles, lifted, peak, surfaces == 0 ? 0 : vertices);
        if (!techniques) return stats;
        return stats + "\t"
            + row(
                CombatEffectsClient.sceneDraws(),
                CombatEffectsClient.sceneVertices(),
                CombatEffectsClient.sceneDropped(),
                CombatEffectsClient.sceneTiles(),
                CombatEffectsClient.shadedDraws(),
                TechniqueMaterial.GLASS.uses(),
                TechniqueMaterial.STEEL.uses());
    }

    private void readPixels(int w, int h) {
        pixels.clear();
        GL11.glPushClientAttrib(GL11.GL_CLIENT_PIXEL_STORE_BIT);
        try {
            GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
            GL11.glPixelStorei(GL11.GL_PACK_ROW_LENGTH, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
            GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
            GL11.glReadPixels(0, 0, w, h, GL12.GL_BGRA, GL11.GL_UNSIGNED_BYTE, pixels);
        } finally {
            GL11.glPopClientAttrib();
        }
    }

    public void render(boolean before) throws Exception {
        if (circuit != null || passage != null) {
            if (!before && !finished
                && !closing
                && mc != null
                && mc.thePlayer != null
                && mc.theWorld != null
                && (passage != null ? passage.frame(mc) : circuit.frame() && mc.currentScreen == null)) {
                int w = mc.displayWidth, h = mc.displayHeight;
                require(w >= 960 && h >= 540 && (long) w * h <= 1920 * 1080, "Unexpected viewport");
                if (pixels == null) pixels = ByteBuffer.allocateDirect(w * h * 4);
                require(pixels.capacity() == w * h * 4, "Unexpected score frame size");
                readPixels(w, h);
                if (passage != null) passage.capture(mc, pixels);
                else circuit.capture(pixels, w, h);
            }
            return;
        }
        if (finished || mc == null || seen == 0 || mc.thePlayer == null) return;
        if (eye != null) {
            mc.renderViewEntity = before ? eye : mc.thePlayer;
            mc.gameSettings.thirdPersonView = before || current != null && current.third ? 1 : 0;
        }
        if (before || closing || seen != ready || mc.currentScreen != null || mc.theWorld == null) return;
        RosterTake member = !rosterActive ? null : roster.get(seen - rosterOffset - 1);
        if (member != null && (take != seen || cast < -member.before || rosterProblem != null)) return;
        long stamp = System.nanoTime();
        if (stamp - lastFrame < 26500000L) return;
        boolean record = activeWalk == null || activeWalk.record(cast, mc.thePlayer);
        int landmark = activeWalk == null ? 0 : activeWalk.landmark();
        if (!record && landmark == 0) return;
        lastFrame = stamp;
        int w = mc.displayWidth, h = mc.displayHeight;
        if (raw == null) {
            require(w >= 960 && h >= 540 && (long) w * h <= 1920 * 1080, "Unexpected viewport");
            if (pixels == null) pixels = ByteBuffer.allocateDirect(w * h * 4);
            raw = FileChannel
                .open(folder.resolve("frames.bgra"), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            Files.write(folder.resolve("viewport.txt"), (w + " " + h).getBytes(StandardCharsets.US_ASCII));
        }
        require(pixels.capacity() == w * h * 4 && frames < 2000, "Unexpected capture bounds");
        readPixels(w, h);
        long wall = System.currentTimeMillis(), count = wave.length();
        if (landmark > 0) {
            try (FileChannel still = FileChannel.open(
                folder.resolve("stop-" + landmark + "-t" + cast + ".bgra"),
                StandardOpenOption.CREATE_NEW,
                StandardOpenOption.WRITE)) {
                ByteBuffer copy = pixels.duplicate();
                while (copy.hasRemaining()) still.write(copy);
            }
            if (!record) return;
        }
        while (pixels.hasRemaining()) raw.write(pixels);
        int tick = -1;
        if (member != null) {
            EntityOldEcho unit = member.observed(mc);
            if (unit != null && unit.getSkillId() > 0) tick = unit.getSkillTicks();
            EntityOldEcho ally = mc.theWorld.getEntityByID(member.allyId) instanceof EntityOldEcho e ? e : null;
            append(
                "rig",
                row(
                    frames,
                    wall,
                    tick,
                    unit == null ? "-" : unit.getVisualClip(),
                    unit == null ? -1 : unit.staggerAge(),
                    unit == null ? -1 : unit.mirrorAge(),
                    ally == null ? "-" : ally.getVisualClip(),
                    ally == null ? -1 : ally.getSkillTicks()));
        } else if (activeWalk == null) {
            tick = FilmStage.clientClock(mc.theWorld.getEntityByID(scene.boss.getEntityId()), current.skill);
        }
        append(
            "frames",
            row(
                seen,
                cast,
                wall,
                count,
                frames++,
                tick,
                eye == null ? mc.gameSettings.thirdPersonView : 1,
                inputs,
                mc.thePlayer.posY,
                blockMotion()));
        totalFrames++;
    }
}
