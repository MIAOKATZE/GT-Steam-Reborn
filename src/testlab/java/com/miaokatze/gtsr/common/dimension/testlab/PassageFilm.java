// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.RoyalFilmFixture.row;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.BufferedWriter;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.gui.GuiGameOver;
import net.minecraft.client.settings.GameSettings;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.ArenaFlight;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossReadout;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Keep one continuous native mix. Only the changing scene windows allocate BGRA storage. */
@SideOnly(Side.CLIENT)
final class PassageFilm {

    final PassageRoute route;
    private final Path root;
    private final File wave;
    private final BufferedWriter frames, client, sounds;
    private final Field flight = TestLabReflect.findField(ArenaFlight.class, "local");
    private float master, music;
    private boolean hidden, restore;
    private int view;
    private String clip;
    private long start, last;
    private int duration, local, serial, death, w, h;
    private EntityPlayer corpse;
    private FileChannel raw;
    int count;

    PassageFilm(Path root, Path save, File wave, Map<String, Object> report, JsonObject plan) throws Exception {
        this.root = root;
        this.wave = wave;
        JsonArray shots = plan.getAsJsonArray("shots");
        String[] queue = new String[shots.size()];
        int previous = -1;
        for (int i = 0; i < queue.length; i++) {
            queue[i] = shots.get(i)
                .getAsString();
            int at = java.util.Arrays.asList("dc-02", "dc-08", "dc-10", "do-02")
                .indexOf(queue[i]);
            require(at > previous, "Expected ascending passage or subset");
            previous = at;
        }
        require(queue.length > 0, "No scenes");
        boolean sentences = plan.get("sentences")
            .getAsBoolean();
        route = new PassageRoute(root, save, report, queue, sentences);
        frames = Files.newBufferedWriter(root.resolve("passage-frames.tsv"), StandardOpenOption.CREATE_NEW);
        frames.write("clip\tindex\twallMs\twaveBytes\tserial\tui\n");
        client = Files.newBufferedWriter(root.resolve("passage-client.tsv"), StandardOpenOption.CREATE_NEW);
        client.write(
            "wallMs\twaveBytes\tcode\tstep\tserial\tdimension\tentity\tscene\tstate\thp\tmax\tlayers\tskill"
                + "\tlock\tguard\tgrounded\tallowFly\tflying\talive\tplayer\tplayerY\ttracked\thudSkill\n");
        sounds = Files.newBufferedWriter(root.resolve("passage-sounds.tsv"), StandardOpenOption.CREATE_NEW);
        sounds.write("wallMs\twaveBytes\tcue\tsound\tvolume\n");
    }

    void begin(GameSettings settings) {
        master = settings.getSoundLevel(SoundCategory.MASTER);
        music = settings.getSoundLevel(SoundCategory.MUSIC);
        hidden = settings.hideGUI;
        view = settings.thirdPersonView;
        restore = true;
        settings.setSoundLevel(SoundCategory.MUSIC, 0);
        settings.setSoundLevel(SoundCategory.MASTER, .8F);
        settings.hideGUI = false;
        settings.thirdPersonView = 0;
    }

    void sound(ISound sound) throws Exception {
        String name = sound.getPositionedSoundLocation()
            .toString();
        if (name.startsWith("gtsr:") || name.contains("explode") || name.startsWith("ic2:"))
            sounds.write(row(System.currentTimeMillis(), wave.length(), route.cue, name, sound.getVolume()) + "\n");
    }

    private void window(String label) throws Exception {
        if (raw != null) raw.close();
        raw = null;
        clip = String.format(Locale.ROOT, "%03d-%s", serial, label);
        start = System.nanoTime();
        last = 0;
        local = 0;
        duration = label.contains("-cast-") || label.contains("-shift-")
            || label.endsWith("-kill")
            || label.endsWith("-verdict")
            || label.endsWith("-reactor")
            || label.endsWith("-respawn") ? 900 : 250;
        if (label.endsWith("-sentry")) duration = 7400;
        frames.flush();
        client.flush();
        sounds.flush();
    }

    boolean tick(Minecraft mc) throws Exception {
        if (serial != route.serial) {
            serial = route.serial;
            window(route.cue);
        }
        if (route.step == PassageRoute.Step.DONE && System.nanoTime() - start > 500000000L) return true;
        EntityPlayer player = mc.thePlayer;
        if (mc.theWorld == null || player == null) return false;
        FieldWalk sentry = route.sentry;
        if (sentry != null && route.step == PassageRoute.Step.SENTRY) sentry.keys(mc);
        SceneBossSignal scene = EncounterSignals.scene();
        Entity body = scene == null ? null : BossReadout.tracked(scene, mc.theWorld.getEntityByID(scene.entity));
        int lock = body instanceof EntitySilentKing k ? k.getLockTicks()
            : body instanceof EntityOldEcho e ? e.getPhaseLockTicks() : -1;
        boolean grounded = ((WeakReference<?>) flight.get(null)).get() == player;
        client.write(
            row(
                System.currentTimeMillis(),
                wave.length(),
                route.code,
                route.step,
                serial,
                player.dimension,
                scene == null ? -1 : scene.entity,
                scene == null ? "-" : scene.code,
                scene == null ? -1 : scene.state,
                scene == null ? 0 : scene.health,
                scene == null ? 0 : scene.maxHealth,
                scene == null ? 0 : scene.layers(0),
                scene == null ? 0 : scene.skill,
                lock,
                body instanceof EntitySilentKing k ? k.getGuardCount() : 0,
                grounded,
                player.capabilities.allowFlying,
                player.capabilities.isFlying,
                player.isEntityAlive(),
                player.getEntityId(),
                player.posY,
                body != null,
                scene == null || scene.state != 2 ? 0 : body == null ? scene.skill : BossReadout.primary(body)) + "\n");
        if (!player.isEntityAlive() || mc.currentScreen instanceof GuiGameOver) {
            if (corpse != player && ++death >= 24) {
                corpse = player;
                mc.thePlayer.respawnPlayer();
                mc.displayGuiScreen(null);
                death = 0;
            }
        }
        return false;
    }

    boolean frame(Minecraft mc) {
        long now = System.nanoTime();
        return clip != null && (mc.currentScreen == null || mc.currentScreen instanceof GuiGameOver)
            && now - start <= duration * 1000000L
            && now - last > 58000000L;
    }

    void capture(Minecraft mc, ByteBuffer pixels) throws Exception {
        if (w == 0) {
            w = mc.displayWidth;
            h = mc.displayHeight;
            Files.write(root.resolve("viewport.txt"), (w + " " + h).getBytes(StandardCharsets.US_ASCII));
        }
        require(w == mc.displayWidth && h == mc.displayHeight && count < 1024, "Unexpected passage frame budget");
        if (raw == null) raw = FileChannel.open(
            Files.createDirectory(root.resolve(clip))
                .resolve("frames.bgra"),
            StandardOpenOption.CREATE_NEW,
            StandardOpenOption.WRITE);
        last = System.nanoTime();
        frames.write(
            row(
                clip,
                local++,
                System.currentTimeMillis(),
                wave.length(),
                serial,
                mc.currentScreen instanceof GuiGameOver ? "death" : "game") + "\n");
        while (pixels.hasRemaining()) raw.write(pixels);
        count++;
    }

    void close(GameSettings settings) throws Exception {
        try (BufferedWriter imageLog = frames;
            BufferedWriter ticks = client;
            BufferedWriter events = sounds;
            FileChannel bytes = raw) {
            route.close();
        } finally {
            if (restore) {
                settings.hideGUI = hidden;
                settings.thirdPersonView = view;
                try {
                    settings.setSoundLevel(SoundCategory.MASTER, master);
                } finally {
                    settings.setSoundLevel(SoundCategory.MUSIC, music);
                }
            }
        }
    }
}
