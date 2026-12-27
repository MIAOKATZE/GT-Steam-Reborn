// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.GuiIngameMenu;
import net.minecraft.client.settings.KeyBinding;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraftforge.client.event.sound.PlaySoundEvent17;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;

import com.miaokatze.gtsr.client.echo.CombatEffectsClient;
import com.miaokatze.gtsr.client.encounter.CourtStasisView;
import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.client.encounter.TechniqueLight;
import com.miaokatze.gtsr.client.encounter.TechniqueMaterial;
import com.miaokatze.gtsr.client.encounter.WorldRadiance;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.config.Config;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/**
 * Opt-in footage from the two private TestLab clients. Render and sound callbacks share one monotonic clock per
 * encounter.
 */
@SideOnly(Side.CLIENT)
final class RaidRecorder {

    private final UUID self, partner;
    private final boolean pilot;
    static final boolean CAPTURE = !RaidSync.VERDICT && Boolean.getBoolean(RaidSync.KEY + "record");
    private static final int KING_CLIP = 61;
    private static final int MAX_PIXELS = 1920 * 1080;
    private static final Pattern EVENT = Pattern.compile("(?:minecraft:|gtsr:|gtmdair:weapons\\.)[a-z0-9_./-]{1,80}");
    private final Minecraft mc = Minecraft.getMinecraft();
    private final Path film = RaidSync.RECEIPTS.resolve("film");
    private final File wave = RaidSync.RECEIPTS.resolve("game.wav")
        .toFile();
    private static final int BUFFERS = RaidSync.TECHNIQUES ? 16 : 3;
    private final ArrayBlockingQueue<ByteBuffer> free = new ArrayBlockingQueue<>(BUFFERS);
    private ThreadPoolExecutor writer, frames;
    private final ThreadLocal<BufferedImage> scratch = new ThreadLocal<>();
    private volatile boolean failed;
    private int clip, slot, casting, firstCast;
    private long start;
    private ISound battle;
    private float fieldOfView;
    private boolean directing;
    private BufferedImage source, scaled;
    private int technique = -1, dropped;
    private long previousFrame, renderStart, renderNs;
    private EntityEncounterBase actor;
    private TechniqueTraffic traffic;
    private final StringBuilder samples = new StringBuilder();

    RaidRecorder() {
        String actor = System.getProperty(RaidSync.KEY + "actor");
        self = RaidSync.uuid(actor);
        pilot = RaidSync.PILOT.equals(actor);
        partner = RaidSync.uuid(pilot ? RaidSync.WATCH : RaidSync.PILOT);
        if (!CAPTURE && !RaidSync.TECHNIQUES) return;
        writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(256), job -> {
            Thread thread = new Thread(job, "Raid film");
            thread.setDaemon(true);
            return thread;
        });
        // Keep frame and audio indices in render order. Dark, high detail scenes need two JPEG workers.
        // Each queued job owns one readback buffer until its copy completes, so even a slow disk stays bounded.
        if (CAPTURE && RaidSync.TECHNIQUES)
            frames = new ThreadPoolExecutor(2, 2, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(BUFFERS), job -> {
                Thread t = new Thread(job, "Raid frame");
                t.setDaemon(true);
                return t;
            });
        if (CAPTURE) for (int i = 0; i < BUFFERS; i++) free.add(
            ByteBuffer.allocateDirect(MAX_PIXELS * 4)
                .order(ByteOrder.LITTLE_ENDIAN));
        submit(() -> {
            Files.createDirectory(film);
            if (CAPTURE) {
                append("frames.tsv", "clip\tstep\tms\ttick\tfile\tgain\twallMs");
                append("audio.tsv", "file\twallMs\twaveBytes");
            }
            if (RaidSync.TECHNIQUES) append(
                "diagnostics.tsv",
                "clip\tstep\tms\ttick\tboss\tskill\tcast\tframeNs\treadNs\tdropped\tx\ty\tz\tyaw\tpitch\tfov\tcamera\tview\thp"
                    + "\tdraws\tvertices\tculled\ttiles\tstoneGL\tglassGL\tsteelGL\t"
                    + TechniqueTraffic.COLUMNS
                    + "\trenderNs\tfloorGL\tcourtGL\tlightGL\tlightAtlas\tlightVertices\tvolumeDraws\tvolumeSources\tvolumeDropped\tstillCaptures\tstillPasses\tbladePasses");
            append("sounds.tsv", "clip\tstep\tms\ttick\tkey\tx\ty\tz\tgain\tpitch\tloop\tlx\tly\tlz\tyaw\tlookPitch");
        });
    }

    // Only recording clients delay their acknowledgement. Observe real attacks without changing the server clock.
    boolean ready(int step, int ticks) {
        if (writer == null || failed || (step != 12 && step != 22 && step != 52 && step != 57 && step != 62))
            return true;
        if (casting != step) {
            casting = step;
            firstCast = ticks;
        }
        return ticks - firstCast >= 174;
    }

    // Follow the body from a real player's viewpoint. Backpedal and dodge only after the first confirmed cast.
    // Normal movement input keeps server collision, gravity and confinement in effect throughout the clip.
    void follow(int step, int ticks) {
        if (writer == null) return;
        boolean boss = step == 11 || step == 12
            || step == 21
            || step == 22
            || step == 51
            || step == 52
            || step == 56
            || step == 57
            || step == 61
            || step == 62;
        if (!boss || failed || mc.currentScreen != null || mc.thePlayer == null || mc.theWorld == null) {
            release();
            return;
        }
        var signal = EncounterSignals.scene();
        Entity body = signal == null ? null : mc.theWorld.getEntityByID(signal.entity);
        if (body == null || body.isDead) {
            release();
            return;
        }
        if (!directing) {
            directing = true;
            fieldOfView = mc.gameSettings.fovSetting;
            mc.gameSettings.fovSetting = 85F;
        }
        var player = mc.thePlayer;
        double dx = body.posX - player.posX, dz = body.posZ - player.posZ;
        double distance = Math.hypot(dx, dz);
        double dy = body.posY + body.height * .36 - player.posY - player.getEyeHeight();
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        player.rotationYaw += net.minecraft.util.MathHelper.wrapAngleTo180_float(yaw - player.rotationYaw);
        player.rotationPitch = (float) Math.max(-35, Math.min(20, -Math.toDegrees(Math.atan2(dy, distance)) + 5));
        int age = casting == step ? ticks - firstCast : -1;
        boolean retreat = age >= 0 && age <= 57 && (step < 30 && distance < 23 || step == 52 && pilot && distance < 14);
        boolean dodge = pilot && age >= 10 && age <= 39 && step != 57;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), retreat);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindLeft.getKeyCode(), dodge);
    }

    void technique(int index, Entity boss) {
        if (writer == null || failed || !(boss instanceof EntityEncounterBase body)) return;
        if (technique != index) {
            if (traffic == null) traffic = new TechniqueTraffic(mc);
            previousFrame = dropped = 0;
            technique = index;
            traffic.sample(body.getEntityId(), mc.thePlayer.getEntityId());
        }
        actor = body;
    }

    private void flushSamples() {
        if (samples.length() == 0) return;
        String batch = samples.substring(0, samples.length() - 1);
        samples.setLength(0);
        submit(() -> append("diagnostics.tsv", batch));
    }

    private void diagnostic(int step, int ms, long stamp, long read) {
        int skill = RaidArena.skill(actor);
        EntityPlayer player = mc.thePlayer;
        samples.append(stamp(step, ms))
            .append(actor.getEntityId())
            .append('\t')
            .append(skill)
            .append('\t')
            .append(FilmStage.clientClock(actor, skill))
            .append('\t')
            .append(previousFrame == 0 ? 0 : stamp - previousFrame)
            .append('\t')
            .append(read)
            .append('\t')
            .append(dropped)
            .append('\t')
            .append(player.posX)
            .append('\t')
            .append(player.posY)
            .append('\t')
            .append(player.posZ)
            .append('\t')
            .append(player.rotationYaw)
            .append('\t')
            .append(player.rotationPitch)
            .append('\t')
            .append(mc.gameSettings.fovSetting)
            .append('\t')
            .append(mc.renderViewEntity == player ? "self" : "other")
            .append('\t')
            .append(mc.gameSettings.thirdPersonView)
            .append('\t')
            .append(player.getHealth())
            .append('\t')
            .append(CombatEffectsClient.sceneDraws())
            .append('\t')
            .append(CombatEffectsClient.sceneVertices())
            .append('\t')
            .append(CombatEffectsClient.sceneDropped())
            .append('\t')
            .append(CombatEffectsClient.sceneTiles())
            .append('\t')
            .append(CombatEffectsClient.shadedDraws())
            .append('\t')
            .append(TechniqueMaterial.GLASS.uses())
            .append('\t')
            .append(TechniqueMaterial.STEEL.uses());
        traffic.append(samples);
        samples.append('\t')
            .append(renderNs)
            .append('\t')
            .append(TechniqueMaterial.FLOOR.uses())
            .append('\t')
            .append(TechniqueMaterial.COURT.uses())
            .append('\t')
            .append(TechniqueMaterial.LIGHT.uses())
            .append('\t')
            .append(TechniqueLight.atlasDraws())
            .append('\t')
            .append(TechniqueLight.vertices())
            .append('\t')
            .append(WorldRadiance.batches())
            .append('\t')
            .append(WorldRadiance.sources())
            .append('\t')
            .append(WorldRadiance.dropped())
            .append('\t')
            .append(CourtStasisView.captureCount())
            .append('\t')
            .append(CourtStasisView.stillnessPasses())
            .append('\t')
            .append(CourtStasisView.bladePasses())
            .append('\n');
        previousFrame = stamp;
        if (samples.length() >= 32768) flushSamples();
    }

    void release() {
        if (technique >= 0) {
            flushSamples();
            technique = -1;
            actor = null;
            traffic.sample(-1, -1);
        }
        if (!directing) return;
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindBack.getKeyCode(), false);
        KeyBinding.setKeyBindState(mc.gameSettings.keyBindLeft.getKeyCode(), false);
        mc.gameSettings.fovSetting = fieldOfView;
        directing = false;
    }

    private int elapsed(int step, boolean audio) {
        boolean range = !RaidSync.TECHNIQUES && !RaidSync.BOSS && step >= 100 && step <= RaidRange.LAST;
        int scene = RaidSync.TECHNIQUES ? (technique >= 0 && step == 100 + technique ? step : 0)
            : range ? step : RaidSync.TREE && step >= 70 && step <= RaidSync.TREE_RETURN ? step : switch (step) {
            case 11, 12 -> 11;
            case 21, 22 -> 21;
            case 51, 52, 53 -> 51;
            case 56, 57, 58 -> 56;
            case 61, 62, 63 -> 61;
            default -> 0;
            };
        // The multiplayer input-lock probe opens Esc while the world and sound mixer keep running.
        if (scene == 0 || scene < clip
            || mc.currentScreen != null && !(audio && RaidSync.TECHNIQUES && mc.currentScreen instanceof GuiIngameMenu)
            || mc.theWorld == null
            || mc.thePlayer == null
            || mc.thePlayer.dimension != (range ? 0 : Config.prosperityDimId)
            || !self.equals(mc.thePlayer.getUniqueID())
            || mc.gameSettings.showDebugInfo
            || mc.gameSettings.keyBindPlayerList.getIsKeyPressed()) return -1;
        for (Object other : mc.theWorld.playerEntities)
            if (other != mc.thePlayer && (!(other instanceof EntityPlayer p) || !partner.equals(p.getUniqueID())))
                return -1;
        long now = System.nanoTime();
        if (clip != scene) {
            clip = scene;
            slot = -1;
            start = now;
        }
        long ms = TimeUnit.NANOSECONDS.toMillis(now - start);
        return ms < (RaidSync.TREE ? 240000 : 45000) ? (int) ms : -1;
    }

    private String stamp(int step, int ms) {
        return clip + "\t" + step + "\t" + ms + "\t" + mc.theWorld.getTotalWorldTime() + "\t";
    }

    void sound(PlaySoundEvent17 event) {
        if (writer == null || failed || event.result == null || !mc.func_152345_ab()) return;
        ISound sound = event.result;
        String key = sound.getPositionedSoundLocation()
            .toString();
        if (battleClip(key) != 0) battle = sound;
        else if (!key.equals("gtsr:scene.entry") && (event.category == null || event.category == SoundCategory.MUSIC
            || event.category == SoundCategory.RECORDS)) return;
        int step = RaidSync.active;
        int ms = elapsed(step, true);
        if (ms < 0 || !EVENT.matcher(key)
            .matches()) return;
        EntityPlayer p = mc.thePlayer;
        String line = stamp(step, ms) + key
            + "\t"
            + sound.getXPosF()
            + "\t"
            + sound.getYPosF()
            + "\t"
            + sound.getZPosF()
            + "\t"
            + sound.getVolume()
            + "\t"
            + sound.getPitch()
            + "\t"
            + sound.canRepeat()
            + "\t"
            + p.posX
            + "\t"
            + p.posY
            + "\t"
            + p.posZ
            + "\t"
            + p.rotationYaw
            + "\t"
            + p.rotationPitch;
        submit(() -> append("sounds.tsv", line));
    }

    private static int battleClip(String key) {
        return switch (key) {
            case "gtsr:antimeme.battle" -> 11;
            case "gtsr:court.battle" -> 21;
            case "gtsr:colossus.battle" -> 51;
            case "gtsr:hive.battle" -> 56;
            case "gtsr:silent_king.battle" -> KING_CLIP;
            default -> 0;
        };
    }

    void beginFrame() {
        renderStart = System.nanoTime();
    }

    void render() {
        if (writer == null || failed) return;
        int step = RaidSync.active;
        int ms = elapsed(step, false);
        int rate = RaidSync.TECHNIQUES ? 30 : RaidSync.TREE && step < 82 ? 5 : 15;
        if (ms < 0) return;
        long stamp = System.nanoTime();
        renderNs = renderStart > 0 ? stamp - renderStart : 0;
        if (!CAPTURE) {
            if (technique >= 0) diagnostic(step, ms, stamp, 0);
            return;
        }
        // At the 30 FPS cap, integer time slots otherwise discard alternating frames around each boundary.
        int sample = RaidSync.TECHNIQUES ? ms : ms * rate / 1000;
        if (RaidSync.TECHNIQUES ? slot >= 0 && sample - slot < 19 : sample == slot) {
            if (technique >= 0) diagnostic(step, ms, stamp, 0);
            return;
        }
        slot = sample;
        int w = mc.displayWidth, h = mc.displayHeight;
        if (w < 1 || h < 1 || (long) w * h > MAX_PIXELS) return;
        ByteBuffer pixels = free.poll();
        if (pixels == null) {
            dropped++;
            if (technique >= 0) diagnostic(step, ms, stamp, 0);
            return;
        }
        try {
            // RenderTick.END precedes the game's framebuffer unbind. Preserve pack state, including the PBO.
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
            // The tree lane splits a single king encounter across multiple step clips, including its fades.
            if (technique >= 0) diagnostic(step, ms, stamp, System.nanoTime() - stamp);
            float gain = battle != null && battleClip(
                battle.getPositionedSoundLocation()
                    .toString())
                == (RaidSync.TREE ? KING_CLIP : clip)
                && mc.getSoundHandler()
                    .isSoundPlaying(battle) ? battle.getVolume() : 0;
            String file = clip + "-" + ms + ".jpg";
            // Sample the private OpenAL output at readback. JPEG work can lag several frames behind.
            long wall = System.currentTimeMillis(), bytes = wave.length();
            String line = stamp(step, ms) + file + "\t" + gain + "\t" + wall;
            submit(() -> {
                if (frames == null) encode(pixels, w, h, file);
                else frames.execute(() -> {
                    try {
                        encode(pixels, w, h, file);
                    } catch (IOException | RuntimeException failure) {
                        fail(failure);
                    }
                });
                append("frames.tsv", line);
                append("audio.tsv", file + "\t" + wall + "\t" + bytes);
            });
        } catch (RuntimeException failure) {
            fail(failure);
        }
    }

    private void encode(ByteBuffer pixels, int w, int h, String file) throws IOException {
        if (RaidSync.TECHNIQUES) {
            BufferedImage scaled = scratch.get();
            if (scaled == null || scaled.getWidth() != w || scaled.getHeight() != h) {
                scaled = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
                scratch.set(scaled);
            }
            // Native BGRA is little-endian RGB. Flip the rows during the one mandatory copy.
            int[] rgb = ((DataBufferInt) scaled.getRaster()
                .getDataBuffer()).getData();
            java.nio.IntBuffer rows = pixels.asIntBuffer();
            for (int y = h - 1; y >= 0; y--) rows.get(rgb, y * w, w);
            free.add(pixels);
            ImageWriter encoder = ImageIO.getImageWritersByFormatName("jpeg")
                .next();
            // JDK JPEG emits small writes. Batch them on the capture worker, not the render thread.
            try (var output = new BufferedOutputStream(Files.newOutputStream(film.resolve(file)), 256 * 1024);
                var stream = new MemoryCacheImageOutputStream(output)) {
                ImageWriteParam params = encoder.getDefaultWriteParam();
                params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                params.setCompressionQuality(.92F);
                encoder.setOutput(stream);
                encoder.write(null, new IIOImage(scaled, null, null), params);
            } finally {
                encoder.dispose();
            }
            return;
        }
        if (source == null || source.getWidth() != w || source.getHeight() != h)
            source = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        pixels.asIntBuffer()
            .get(
                ((DataBufferInt) source.getRaster()
                    .getDataBuffer()).getData());
        free.add(pixels);
        if (scaled == null) scaled = new BufferedImage(960, 540, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = scaled.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(source, 0, scaled.getHeight(), scaled.getWidth(), -scaled.getHeight(), null);
        } finally {
            graphics.dispose();
        }
        if (!ImageIO.write(
            scaled,
            "jpg",
            film.resolve(file)
                .toFile()))
            throw new IOException("No JPEG encoder");
    }

    private interface Write {

        void run() throws IOException;
    }

    private void submit(Write job) {
        if (writer.getQueue()
            .remainingCapacity() == 0) {
            fail(new IOException("Raid film queue full"));
            return;
        }
        writer.execute(() -> {
            if (failed) return;
            try {
                job.run();
            } catch (IOException | RuntimeException failure) {
                fail(failure);
            }
        });
    }

    private void append(String name, String line) throws IOException {
        Files.write(
            film.resolve(name),
            (line + "\n").getBytes(StandardCharsets.UTF_8),
            StandardOpenOption.CREATE,
            StandardOpenOption.APPEND);
    }

    private void fail(Exception failure) {
        failed = true;
        GTSteamReborn.LOG.error("Raid recording stopped", failure);
    }

    String close() {
        release();
        if (traffic != null) {
            traffic.close();
            traffic = null;
        }
        if (writer == null) return null;
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) {
                GTSteamReborn.LOG.warn("Raid film still draining");
                return "DRAIN_TIMEOUT";
            }
            if (frames != null) {
                frames.shutdown();
                if (!frames.awaitTermination(5, TimeUnit.SECONDS)) return "FRAME_TIMEOUT";
            }
            return failed ? "WRITE_ERROR" : "DRAINED";
        } catch (InterruptedException interrupted) {
            Thread.currentThread()
                .interrupt();
            return "INTERRUPTED";
        } finally {
            if (frames != null) frames.shutdown();
            writer = null;
        }
    }
}
