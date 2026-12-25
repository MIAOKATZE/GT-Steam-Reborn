// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.File;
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
import net.minecraft.entity.SharedMonsterAttributes;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.potion.Potion;
import net.minecraft.potion.PotionEffect;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;
import net.minecraft.world.WorldSettings;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.MinecraftForge;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterData;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ForgottenLakeEncounterStructure;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.LifeDisintegrationPotion;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalCrush;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.config.Config;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.eventhandler.EventPriority;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/** A bounded queue of live takes in the host's private V4 court. No production tick is invoked by the recorder. */
public final class RoyalFilmFixture {

    public interface Hooks {

        void complete(Map<String, Object> report, Throwable failure);
    }

    private final Hooks hooks;
    private final Path save, root;
    private final File wave;
    private final Map<String, Object> report = new LinkedHashMap<>();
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
    private EntitySilentKing king;
    private EntityPlayerMP actor;
    private Minecraft mc;
    private EntityOtherPlayerMP eye;
    private FileChannel raw;
    private ByteBuffer pixels;
    private String owner;
    private final List<RoyalTake> queue = new ArrayList<>();
    private RoyalTake current;
    private Path folder;
    private int seen, shots, totalFrames, emptySlot, review;
    private int inputs;
    private volatile int stableTicks;
    private long previousTick;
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
        report.put(
            "scope",
            "V4 generated court, survival, resistance IV and health boost XI, assisted phase and movement");
        for (com.google.gson.JsonElement row : settings.getAsJsonArray("shots"))
            queue.add(RoyalTake.parse(row.getAsJsonObject()));
        require(!queue.isEmpty() && queue.size() <= 32, "Expected 1-32 shots");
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
        current = queue.get(index - 1);
        folder = current.open(root, index);
        append("frames", "take\tcast\twallMs\twaveBytes\tframe\tclientSkillTick\tview\tkeys\tplayerY");
        append("server", "take\tcast\twallMs\tskill\tclock\tx\ty\tz\thp\tweight\tground\tmeteor\tphase");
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

    private void arrive() throws Exception {
        int dim = Config.prosperityDimId;
        if (DimensionManager.getWorld(dim) == null) DimensionManager.initDimension(dim);
        court = DimensionManager.getWorld(dim);
        int[] lake = new int[2];
        require(GTSRVoronoiRiverField.nearestActiveLakeCenter(court.getSeed(), 0, 0, lake), "Lake missing");
        x = lake[0];
        z = lake[1];
        int[] bounds = ForgottenLakeEncounterStructure.encounterDimensions(court, x, z);
        owner = ForgottenLakeEncounterStructure.encounterId(court, x, z);
        deck = ForgottenLakeEncounterStructure.throne(x, z, bounds[0], bounds[1])[1];
        for (int i = -2; i <= 2; i++) for (int j = -2; j <= 2; j++) RaidServer.load(court, (x >> 4) + i, (z >> 4) + j);
        markX = x - 13.5;
        markZ = z + 3.5;
        report.put("court", new int[] { x, deck, z });
        // As in RaidServer, walk out of AngerMod's arrival protection before staging a hit.
        TestLabCommand.transfer(actor, court, markX - 10, deck + 1, markZ, -83, -14);
        TestLabCommand.transfer(actor, court, markX, deck + 1, markZ, -102, -14);
        actor.addPotionEffect(new PotionEffect(Potion.resistance.id, 36000, 3, true));
        // All five verdict hits can cost 52.8 HP through resistance IV. Survive without suppressing damage.
        actor.addPotionEffect(new PotionEffect(Potion.field_76434_w.id, 36000, 10, true));
        actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 3, true));
        System.out.println("ROYAL COURT " + owner + " deck=" + deck);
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
        if (court == null) {
            arrive();
            return;
        }
        require(actor == players.get(0) && actor.worldObj == court && actor.isEntityAlive(), "Lost the sole actor");
        if (king == null) {
            ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(court);
            if (!data.created(owner, "king")) {
                int[] bounds = ForgottenLakeEncounterStructure.encounterDimensions(court, x, z);
                ForgottenLakeEncounterStructure.initializeChunk(court, x, z, bounds[0], bounds[1], x >> 4, z >> 4);
            }
            for (Object o : court.loadedEntityList) {
                if (o instanceof EntitySilentKing k) {
                    System.out.println(
                        "ROYAL KING " + k.getEncounterId()
                            + " "
                            + k.posX
                            + ","
                            + k.posY
                            + ","
                            + k.posZ
                            + " alive="
                            + k.isEntityAlive());
                    if (owner.equals(k.getEncounterId()) && k.isEntityAlive()) king = k;
                }
            }
            if (king != null || serverTicks % 40 == 0) System.out.println(
                "ROYAL COURT layout=" + data.layoutVersion(owner)
                    + " created="
                    + data.created(owner, "king")
                    + location());
            require(serverTicks < 500, "V4 king not loaded " + location());
            if (king == null) return;
            require(data.layoutVersion(owner) == 4 && data.created(owner, "king"), "Expected generated V4 king");
            require(Math.abs(court.getCelestialAngle(0) - .235) < .001, "Expected fixed dusk");
            report.put(
                "king",
                king.getUniqueID()
                    .toString());
            report.put("layout", 4);
        }
        require(king.isEntityAlive(), "King lost");
        // Suppress normal rotation and proximity auto-cast between staged shots, leaving attack ticks untouched.
        if (king.getSkillId() == 0) TestLabReflect.set(king, "nextSkill", 10);
        if (king.getCombatPhase() == 4) TestLabReflect.set(king, "guardWaveTicks", 0);
        if (leave) {
            if (!left) {
                // Restore health only after the final filmed hit and its native health cap have expired.
                if (LifeDisintegrationPotion.instance() != null
                    && actor.isPotionActive(LifeDisintegrationPotion.instance())) return;
                actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 4, true));
                // A naturally solid treetop above the site's vertical limit, within the loaded court.
                ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(court);
                outer: for (int i = -28; i <= 8; i++) for (int j = -24; j <= 24; j++) {
                    int a = x + i, b = z + j, h = court.getHeightValue(a, b);
                    if (h <= deck + 13 || h > 253
                        || !court.isAirBlock(a, h, b)
                        || !court.isAirBlock(a, h + 1, b)
                        || data.contains(owner, a + .5, h, b + .5)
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
            if (king.getSkillId() != 0 || king.getMeteorTicks() >= 0) return;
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
            require(actor.getHeldItem() == null, "Expected empty hand");
            require(Math.abs(actor.boundingBox.minY - surface()) < .125, "Not standing on the deck " + location());
            require(
                king.getGuardCount() == 0 && king.getLockTicks() == 0 && king.canEntityBeSeen(actor),
                "King unavailable " + location());
            if (current.skill == EntitySilentKing.SKILL_CROWN) {
                TestLabReflect.invoke(king, "startMeteor", new Class<?>[] { EntityPlayer.class }, actor);
                require(king.getMeteorTicks() == 0, "Meteor did not start");
            } else {
                TestLabReflect
                    .invoke(king, "beginSkill", new Class<?>[] { int.class, EntityPlayer.class }, current.skill, actor);
                require(king.getSkillId() == current.skill, "Skill did not start");
            }
            System.out
                .println("ROYAL LIVE " + take + " skill=" + current.skill + " phase=" + current.phase + location());
        }
        boolean weight = actor.getEntityAttribute(SharedMonsterAttributes.movementSpeed)
            .getModifier(RoyalCrush.WEIGHT) != null;
        append(
            "server",
            row(
                take,
                cast,
                System.currentTimeMillis(),
                king.getSkillId(),
                king.getSkillTicks(),
                actor.posX,
                actor.posY,
                actor.posZ,
                actor.getHealth(),
                weight,
                actor.onGround,
                king.getMeteorTicks(),
                king.getCombatPhase()));
        if (++elapsed > current.end) {
            require(king.getSkillId() == 0 && king.getMeteorTicks() < 0 && !weight, "Capture ended during an attack");
            System.out.println("ROYAL END " + take);
            take = 0;
        }
    }

    private static String row(Object... values) {
        StringBuilder text = new StringBuilder();
        for (Object value : values) {
            if (text.length() != 0) text.append('\t');
            text.append(value);
        }
        return text.toString();
    }

    private void stage(int index) throws Exception {
        open(index);
        markX = x + .5 + current.x;
        markZ = z + .5 + current.z;
        double y = surface();
        require(y >= deck - 1 && y <= deck + 1, "Missing court floor " + location());
        NBTTagCompound state = new NBTTagCompound();
        king.writeEntityToNBT(state);
        state.setInteger("state", EntitySilentKing.ACTIVE);
        state.setString("CustomName", "缄王");
        state.setBoolean("initialGuards", true);
        state.setInteger("kingPhase", current.phase);
        state.setInteger("guardWaveTicks", 0);
        state.setInteger("lockTicks", 0);
        state.setFloat("HealF", EntitySilentKing.MAX_HEALTH * (5 - current.phase) * .25F);
        king.readEntityFromNBT(state);
        TestLabReflect.set(king, "nextSkill", 10);
        require(king.getCombatPhase() == current.phase, "Wrong staged phase");
        emptySlot = -1;
        for (int slot = 8; slot >= 0; slot--) if (actor.inventory.getStackInSlot(slot) == null) {
            emptySlot = slot;
            break;
        }
        require(emptySlot >= 0, "Need a free hotbar slot");
        TestLabCommand.transfer(actor, court, markX, y, markZ, current.yaw, current.pitch);
        actor.addPotionEffect(new PotionEffect(Potion.heal.id, 1, 4, true));
        System.out.println("ROYAL STAGE " + index + " floor=" + y + location());
        previousTick = 0;
        stableTicks = 0;
        elapsed = -current.before;
        cast = elapsed - 1;
        take = index;
        nextTake = 0;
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
        if (closing) {
            if (opened && !returned && mc.getIntegratedServer() != null && failure == null) return;
            finished = true;
            RoyalTake.press(mc.gameSettings, 0);
            MinecraftForge.EVENT_BUS.unregister(this);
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
            mc.gameSettings.setSoundLevel(SoundCategory.MUSIC, 0);
            mc.gameSettings.setSoundLevel(SoundCategory.MASTER, .8F);
            mc.gameSettings.hideGUI = false;
            mc.gameSettings.limitFramerate = 75;
            mc.gameSettings.enableVsync = false;
            MinecraftForge.EVENT_BUS.register(this);
            opened = true;
            TestLabProfileSupport.launchFlatWorld(mc, 61312138L, save, "Silent King V4");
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
            if (left && ++exitTicks > 90) closing = true;
            return;
        }
        if (take == 0 && (seen != 0 || rejected != 0)) {
            RoyalTake.press(mc.gameSettings, 0);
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
            if (shots < queue.size()) nextTake = shots + 1;
            else if (review == 0) leave = true;
            return;
        }
        if (take == 0 && shots > 0 && nextTake == 0) {
            Path again = root.resolve("take-" + (shots + 1) + ".json");
            if (Files.isRegularFile(again) && shots < 32) {
                queue.add(RoyalTake.parse(json(again)));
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
            if (current.eye != null) sideCamera();
        }
        if (ready != seen) {
            mc.thePlayer.inventory.currentItem = emptySlot;
            if (mc.theWorld.getEntityByID(king.getEntityId()) == null) return;
            int minimum = seen == 1 ? Math.max(340, current.warm) : current.warm;
            if (++warm < minimum || warm < minimum + 200 && stableTicks < 30) return;
            require(wave.length() > 65536, "OpenAL is not writing the isolated capture");
            report.put("viewport", new int[] { mc.displayWidth, mc.displayHeight });
            report.put("fov", mc.gameSettings.fovSetting);
            ready = seen;
        }
        inputs = current.keys(cast, Math.hypot(mc.thePlayer.posX - markX, mc.thePlayer.posZ - markZ));
        RoyalTake.press(mc.gameSettings, inputs);
    }

    private void sideCamera() {
        double[] origin = current.eye, target = current.look;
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
                    score = event.result;
                    category = event.category;
                    poll = 0;
                }
            }
            if (event.result == null || seen == 0) return;
            String key = event.result.getPositionedSoundLocation()
                .toString();
            if (!key.startsWith("gtsr:king.")) return;
            append(
                "sounds",
                seen + "\t" + cast + "\t" + System.currentTimeMillis() + "\t" + wave.length() + "\t" + key);
        } catch (Exception e) {
            cancel(e);
        }
    }

    public void render(boolean before) throws Exception {
        if (finished || mc == null || seen == 0 || mc.thePlayer == null) return;
        if (eye != null) {
            mc.renderViewEntity = before ? eye : mc.thePlayer;
            mc.gameSettings.thirdPersonView = before ? 1 : 0;
        }
        if (before || closing || seen != ready || mc.currentScreen != null || mc.theWorld == null) return;
        long stamp = System.nanoTime();
        if (stamp - lastFrame < 26500000L) return;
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
        long wall = System.currentTimeMillis(), count = wave.length();
        while (pixels.hasRemaining()) raw.write(pixels);
        int tick = -1;
        if (mc.theWorld.getEntityByID(king.getEntityId()) instanceof EntitySilentKing k)
            tick = current.skill == EntitySilentKing.SKILL_CROWN ? k.getMeteorTicks() : k.getSkillTicks();
        append("frames", row(seen, cast, wall, count, frames++, tick, eye == null ? 0 : 1, inputs, mc.thePlayer.posY));
        totalFrames++;
    }
}
