// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.CenterGraphTcpFixture.require;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.gui.GuiDisconnected;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.gui.GuiMainMenu;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.entity.Entity;
import net.minecraft.util.ScreenShotHelper;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;
import net.minecraftforge.common.MinecraftForge;

import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.client.lore.FictionSky;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntityUnsealedChest;
import com.miaokatze.gtsr.config.Config;

import cpw.mods.fml.client.FMLClientHandler;
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Independent client assertions on received gameplay packets and the actual sound handler, before acknowledging. */
@SideOnly(Side.CLIENT)
public final class RaidClient {

    private static final String[] TRACK = { "", "silent_king", "hive", "colossus", "antimeme", "court" };
    private static final ISound[] MUSIC = new ISound[TRACK.length];
    private static final int[] rises = new int[TRACK.length], falls = new int[TRACK.length];
    private static final float[] gain = new float[TRACK.length];
    private final Minecraft mc = Minecraft.getMinecraft();
    private final RaidRecorder recorder = new RaidRecorder();
    private final RaidRangeClient range = new RaidRangeClient();
    private final RaidArenaClient arena = new RaidArenaClient();
    private final String actor = System.getProperty(RaidSync.KEY + "actor");
    private final boolean pilot = RaidSync.PILOT.equals(actor);
    private final Map<String, Object> report = RaidSync.start(actor);
    private Map<String, Object> sample;
    private int step, ack, ticks, respawns, deathTicks, pending, frames;
    private boolean started, finished, verified;
    private Object corpse;

    static void register() {
        RaidClient client = new RaidClient();
        FMLCommonHandler.instance()
            .bus()
            .register(client);
        MinecraftForge.EVENT_BUS.register(client);
    }

    @SubscribeEvent
    public void sound(PlaySoundEvent17 event) {
        recorder.sound(event);
        if (event.sound == null) return;
        String location = event.sound.getPositionedSoundLocation()
            .toString();
        for (int id = 1; id < TRACK.length; id++) if (("gtsr:" + TRACK[id] + ".battle").equals(location)) {
            MUSIC[id] = event.sound;
            gain[id] = 0;
        }
    }

    private static void observeMusic() {
        for (int i = 1; i < MUSIC.length; i++) {
            if (MUSIC[i] == null) continue;
            float level = MUSIC[i].getVolume();
            if (level > gain[i]) rises[i]++;
            if (level < gain[i]) falls[i]++;
            gain[i] = level;
        }
    }

    static boolean playing(int kind) {
        return MUSIC[kind] != null && MUSIC[kind].canRepeat()
            && gain[kind] > .56F
            && rises[kind] >= 12
            && Minecraft.getMinecraft()
                .getSoundHandler()
                .isSoundPlaying(MUSIC[kind]);
    }

    static boolean silent() {
        for (ISound sound : MUSIC) if (sound != null && Minecraft.getMinecraft()
            .getSoundHandler()
            .isSoundPlaying(sound)) return false;
        return true;
    }

    @SubscribeEvent
    public void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        try {
            if (Files.isRegularFile(RaidSync.RECEIPTS.resolve("stop.json"))) {
                recorder.close();
                mc.shutdown();
                return;
            }
            if (finished) return;
            if (!started) {
                if (mc.currentScreen == null) return;
                // Serialize FML handshakes while both client VMs load their resources in parallel.
                if (!pilot && !Files.isRegularFile(
                    RaidSync.RECEIPTS.resolveSibling(RaidSync.PILOT)
                        .resolve("progress.json")))
                    return;
                int port = Integer.parseInt(System.getProperty(RaidSync.KEY + "port"));
                require(port > 1024 && port <= 65535, "Invalid local tunnel");
                FMLClientHandler forge = FMLClientHandler.instance();
                forge.setupServerList();
                ServerData endpoint = new ServerData("Prosperity TestLab", "127.0.0.1:" + port);
                forge.connectToServer(new GuiMainMenu(), endpoint);
                require(mc.func_147104_D() == endpoint, "Wrong selected server");
                started = true;
                return;
            }
            if (mc.currentScreen instanceof GuiDisconnected) throw new IllegalStateException(
                "Disconnected: " + TestLabReflect.field(mc.currentScreen, "field_146304_f|reason"));
            observeMusic();
            if (mc.theWorld == null || mc.thePlayer == null) return;
            require(
                !mc.isIntegratedServerRunning() && RaidSync.uuid(actor)
                    .equals(mc.thePlayer.getUniqueID()),
                "Wrong client identity");
            if (!mc.thePlayer.isEntityAlive() || mc.currentScreen instanceof GuiGameOver) {
                if (corpse != mc.thePlayer && ++deathTicks >= 22) {
                    corpse = mc.thePlayer;
                    frame("death-" + (respawns + 1));
                    mc.thePlayer.respawnPlayer();
                    mc.displayGuiScreen(null);
                    respawns++;
                    deathTicks = 0;
                }
                return;
            }
            if (!verified) {
                TestLabAlloyTools.verify(report);
                verified = true;
                RaidSync.progress(report, 0);
            }
            int next = RaidSync.active;
            if (next == ack || pending != 0) return;
            if (step != next) {
                step = next;
                ticks = 0;
                sample = new LinkedHashMap<>();
                report.put("step-" + step, sample);
                RaidSync.progress(report, step);
            }
            ticks++;
            if (step == RaidSync.FINISH) {
                report.put("respawns", respawns);
                report.put("fadeInTicks", rises);
                report.put("fadeOutTicks", falls);
                if (RaidSync.BOSS) {
                    require(respawns >= 1, "No real player respawn on " + actor);
                    for (int id = 1; id < TRACK.length; id++)
                        require(rises[id] >= 12 && falls[id] >= 12, "No in/out envelope for " + TRACK[id]);
                }
                RaidSync.acknowledge(step);
                finish(null);
                return;
            }
            if (ticks % 100 == 0) RaidSync.progress(report, step);
            if (step >= 100) {
                if (range.tick(step, pilot, sample)) complete();
                return;
            }
            if (mc.currentScreen != null) return;
            boolean pass = step >= 50 ? arena.tick(step, pilot, sample)
                : step == 1 ? ticks > 10 && range.arrived(pilot, sample) : verify();
            recorder.follow(step, ticks);
            if (pass && recorder.ready(step, ticks)) {
                pending = step;
                frames = 0;
            }
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private void complete() {
        recorder.release();
        sample.put("ticks", ticks);
        sample.put(
            "position",
            Arrays.asList(mc.thePlayer.dimension, mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ));
        sample.put("respawns", respawns);
        sample.put("gain", gain.clone());
        RaidSync.progress(report, step);
        ack = step;
        pending = 0;
        RaidSync.acknowledge(step);
    }

    private void finish(Throwable failure) {
        finished = true;
        recorder.close();
        range.restore();
        RaidSync.finish(report, failure);
    }

    private boolean verify() {
        SceneBossSignal scene = EncounterSignals.scene();
        boolean purple = FictionSky.purple(mc.theWorld);
        sample.put("purple", purple);
        sample.put("restored", FictionSky.restored(mc.theWorld));
        sample.put("world", mc.thePlayer.dimension);
        sample.put(
            "ui",
            mc.currentScreen == null ? ""
                : mc.currentScreen.getClass()
                    .getSimpleName());
        int dim = !pilot && (step == 19 || step == 29 || step == 42) ? 0 : Config.prosperityDimId;
        if (mc.thePlayer.dimension != dim || ticks < 6) return false;
        if (step == 10 || step == 20 || step == 30 || step == 19 || step == 29 || step == 42)
            return !purple && (scene == null || scene.score() == 0) && silent();
        if (step == 18 && pilot) {
            int x = (int) Math.floor(mc.thePlayer.posX), z = (int) Math.floor(mc.thePlayer.posZ);
            int floor = (int) Math.floor(mc.thePlayer.boundingBox.minY + .001);
            for (int y = floor; y >= floor - 1; y--) {
                var tile = mc.theWorld.getTileEntity(x, y, z);
                if (tile instanceof TileEntityUnsealedChest reward) sample.put("rewardTier", reward.getRewardTier());
            }
            if (!Integer.valueOf(5)
                .equals(sample.get("rewardTier"))) return false;
        }
        if (step == 18 || step == 28 || step == 41)
            return !purple && FictionSky.restored(mc.theWorld) && scene == null && silent();
        if (!purple || mc.thePlayer.capabilities.allowFlying || mc.thePlayer.capabilities.isFlying) return false;
        if (step == 36) return scene == null && silent();
        if ((step == 13 && pilot || step == 23 && !pilot) && (respawns < 1 || mc.thePlayer == corpse)) return false;
        if (scene == null) return false;
        sample.put("entity", scene.entity);
        sample.put("kind", scene.code);
        sample.put("hp", scene.health);
        sample.put("max", scene.maxHealth);
        sample.put("layers", scene.layers());
        sample.put("phase", BossVitality.phase(scene.health, scene.maxHealth));
        sample.put("skill", scene.skill);
        sample.put("condition", scene.condition.name());
        int kind = step >= 21 && step <= 27 || step >= 37 ? SceneBossSignal.COURT : SceneBossSignal.ANTIMEME;
        float maximum = kind == SceneBossSignal.COURT ? BossVitality.COURT : BossVitality.MIMETIC;
        int phase = switch (step) {
            case 15, 25, 33, 38 -> 2;
            case 16, 26, 34, 39 -> 3;
            case 17, 27, 35, 40 -> 4;
            default -> 1;
        };
        float expected = step == 32 ? maximum - 99900 : maximum * (5 - phase) * .25F;
        if (!scene.valid || !scene.sane()
            || !scene.player.equals(mc.thePlayer.getUniqueID())
            || scene.kind != kind
            || scene.score() != kind
            || scene.maxHealth != maximum
            || scene.health != expected
            || scene.layers() != BossVitality.layers(expected, BossVitality.LAYER)) return false;
        Entity entity = mc.theWorld.getEntityByID(scene.entity);
        if (!(entity instanceof EntityOldEcho echo)) return false;
        sample.put("bodyHP", echo.getHealth());
        sample.put("bodyPhase", echo.getCombatPhase());
        if (!scene.code.equals(echo.getKind().code) || !scene.site.equals(echo.getEncounterId())
            || echo.getHealth() != expected
            || echo.getCombatPhase() != phase) return false;
        double dx = entity.posX - mc.thePlayer.posX, dz = entity.posZ - mc.thePlayer.posZ;
        double dy = entity.posY + entity.height * .45 - mc.thePlayer.posY - mc.thePlayer.getEyeHeight();
        mc.thePlayer.rotationYaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        mc.thePlayer.rotationPitch = -(float) Math.toDegrees(Math.atan2(dy, Math.hypot(dx, dz)));
        if (step == 11 || step == 21 || step == 31 || step == 37) {
            if (scene.state != 2 || !playing(kind)) return false;
        }
        if (step == 12 || step == 22) {
            if (scene.skill > 0) sample.putIfAbsent("cast", scene.skill);
            return sample.containsKey("cast");
        }
        return playing(kind);
    }

    @SubscribeEvent
    public void render(TickEvent.RenderTickEvent event) {
        if (event.phase != TickEvent.Phase.END || finished) return;
        recorder.render();
        if (pending == 0 || ++frames < 3) return;
        try {
            frame("step-" + pending);
            complete();
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    static void frame(String name) throws Exception {
        require(name.matches("[A-Za-z0-9_-]+"), "Invalid frame name");
        String file = name + ".png";
        Minecraft mc = Minecraft.getMinecraft();
        Path out = RaidSync.RECEIPTS;
        ScreenShotHelper.saveScreenshot(out.toFile(), file, mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        Files.move(
            out.resolve("screenshots")
                .resolve(file),
            out.resolve(file),
            StandardCopyOption.REPLACE_EXISTING);
    }
}
