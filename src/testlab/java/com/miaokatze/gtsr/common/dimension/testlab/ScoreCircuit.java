// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.RoyalFilmFixture.row;
import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.io.BufferedWriter;
import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.settings.GameSettings;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.client.encounter.EncounterSignals;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.testlab.ScoreRoute.Step;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Observe published scene packets, actual SoundHandler sources and the private stereo wave driver's cursor. */
@SideOnly(Side.CLIENT)
final class ScoreCircuit {

    private int sampleRate, frameBytes;
    private final File wave;
    private final Path root;
    private final Map<String, String> tracks = new LinkedHashMap<>();
    private final Map<String, Long> periods = new LinkedHashMap<>();
    private final Map<String, Long> starts = new LinkedHashMap<>();
    private final List<ISound> streams = new ArrayList<>();
    private final BufferedWriter ticks, frames;
    private FileChannel raw;
    private int width, height;
    private boolean restore;
    private float oldMaster, oldMusic;
    private long frameByte, nextFrameByte;
    private String window;
    private int age, stable, localFrames;
    private Step last;
    private String code;
    final ScoreRoute route;
    int count;

    ScoreCircuit(Path root, File wave, Path save, Map<String, Object> report, JsonArray list) throws Exception {
        this.wave = wave;
        this.root = root;
        require(list.size() > 0 && list.size() <= 5, "Expected the fixed score route or a subset");
        for (int i = 0; i < list.size(); i++) {
            JsonObject item = list.get(i)
                .getAsJsonObject();
            String id = item.get("code")
                .getAsString();
            long period = item.get("periodMs")
                .getAsLong();
            require(period >= 60000 && period <= 115000 && periods.put(id, period) == null, "Unexpected duration");
            tracks.put(
                id,
                item.get("track")
                    .getAsString());
            require(
                !"do-02".equals(id) || i + 2 == list.size() && "do-01".equals(
                    list.get(i + 1)
                        .getAsJsonObject()
                        .get("code")
                        .getAsString()),
                "Expected return challenge");
            require(!"do-01".equals(id) || periods.containsKey("do-02"), "Missing prior normal victory");
        }
        route = new ScoreRoute(
            root,
            save,
            report,
            periods.keySet()
                .toArray(new String[0]));
        ticks = Files.newBufferedWriter(root.resolve("score-client.tsv"), StandardOpenOption.CREATE_NEW);
        ticks.write(
            "wallMs\twaveBytes\tcode\tstep\tage\tworld\tscene\tstate\tscore\tentity\tmaster\tmusic\tinstance"
                + "\ttrack\tvolume\tplaying\tlive\tkeys\tx\ty\tz\n");
        frames = Files.newBufferedWriter(root.resolve("score-frames.tsv"), StandardOpenOption.CREATE_NEW);
        frames.write("frame\twallMs\twaveBytes\tcode\tstep\twindow\n");
    }

    // The actual wave backend may negotiate 44.1 kHz even if the private driver requested 48 kHz.
    // OpenAL finalizes RIFF and data lengths at shutdown. Read only the live format and offsets here.
    private void readClock() throws Exception {
        try (RandomAccessFile input = new RandomAccessFile(wave, "r")) {
            require(input.readInt() == 0x52494646, "Missing RIFF header");
            input.seek(8);
            require(input.readInt() == 0x57415645, "Missing WAVE header");
            while (input.getFilePointer() < 65536) {
                int tag = input.readInt();
                long size = Integer.toUnsignedLong(Integer.reverseBytes(input.readInt()));
                long start = input.getFilePointer();
                if (tag == 0x64617461) { // data
                    require(sampleRate != 0, "Missing format before WAVE payload");
                    Files.write(
                        root.resolve("score-clock.tsv"),
                        java.util.Arrays.asList(row("rate", "align", "start"), row(sampleRate, frameBytes, start)),
                        StandardCharsets.US_ASCII,
                        StandardOpenOption.CREATE_NEW);
                    return;
                }
                if (tag == 0x666D7420) { // fmt
                    require(size >= 16 && sampleRate == 0, "Invalid WAVE format chunk");
                    int encoding = Short.toUnsignedInt(Short.reverseBytes(input.readShort()));
                    int channels = Short.reverseBytes(input.readShort());
                    sampleRate = Integer.reverseBytes(input.readInt());
                    int byteRate = Integer.reverseBytes(input.readInt());
                    frameBytes = Short.reverseBytes(input.readShort());
                    int bits = Short.reverseBytes(input.readShort());
                    require(
                        (encoding == 1 || encoding == 0xFFFE) && channels == 2
                            && bits == 16
                            && frameBytes == 4
                            && (sampleRate == 44100 || sampleRate == 48000)
                            && byteRate == sampleRate * frameBytes,
                        "Unexpected native WAVE format");
                }
                input.seek(start + size + (size & 1L));
            }
            throw new IllegalStateException("Missing WAVE payload");
        }
    }

    void begin(GameSettings settings) {
        oldMaster = settings.getSoundLevel(SoundCategory.MASTER);
        oldMusic = settings.getSoundLevel(SoundCategory.MUSIC);
        restore = true;
        settings.setSoundLevel(SoundCategory.MUSIC, 0);
        settings.setSoundLevel(SoundCategory.MASTER, .8F);
    }

    void close(GameSettings settings) throws Exception {
        try {
            if (restore) {
                try {
                    settings.setSoundLevel(SoundCategory.MASTER, oldMaster);
                } finally {
                    settings.setSoundLevel(SoundCategory.MUSIC, oldMusic);
                }
                require(
                    settings.getSoundLevel(SoundCategory.MASTER) == oldMaster
                        && settings.getSoundLevel(SoundCategory.MUSIC) == oldMusic,
                    "Temporary mix not restored");
                restore = false;
            }
        } finally {
            try (BufferedWriter client = ticks; BufferedWriter snapshots = frames; FileChannel pixels = raw) {
                route.close();
            }
        }
    }

    void accepted(ISound stream) {
        require(streams.size() < 64, "Excessive score restarts");
        streams.add(stream);
        starts.putIfAbsent(
            stream.getPositionedSoundLocation()
                .toString(),
            wave.length());
    }

    boolean tick(Minecraft mc) throws Exception {
        Step action = route.step;
        if (action == Step.FINISH) return true;
        if (action != last || !route.code.equals(code)) {
            ticks.flush();
            age = stable = 0;
            code = route.code;
            last = action;
            if (action == Step.MUTE) mc.gameSettings.setSoundLevel(SoundCategory.MASTER, 0);
            if (action == Step.RESTORE) mc.gameSettings.setSoundLevel(SoundCategory.MASTER, .8F);
        }
        if (mc.thePlayer == null || mc.theWorld == null) return false;
        if (sampleRate == 0) readClock();
        age++;
        SceneBossSignal signal = EncounterSignals.scene();
        int score = signal == null ? 0 : signal.score();
        boolean inside = score > 0 && code.equals(signal.code);
        int keys = 0;
        double x = mc.thePlayer.posX;
        if (action == Step.OUT || action == Step.FADE) {
            if (x < route.startX + 6) keys = 1;
        } else if (action == Step.BACK || action == Step.REENTER) {
            if (x > route.startX + 1.75) keys = 2;
        }
        route.keys = keys;
        RoyalFilmFixture.press(mc.gameSettings, keys);
        int live = 0;
        ISound stream = streams.isEmpty() ? null : streams.get(streams.size() - 1);
        boolean playing = false;
        for (ISound sound : streams) {
            if (mc.getSoundHandler()
                .isSoundPlaying(sound)) {
                live++;
                if (sound == stream) playing = true;
            }
        }
        long now = wave.length();
        ticks.write(
            row(
                System.currentTimeMillis(),
                now,
                code,
                action,
                age,
                mc.thePlayer.dimension,
                signal == null ? "-" : signal.code,
                signal == null ? -1 : signal.state,
                score,
                signal == null ? -1 : signal.entity,
                mc.gameSettings.getSoundLevel(SoundCategory.MASTER),
                mc.gameSettings.getSoundLevel(SoundCategory.MUSIC),
                streams.size(),
                stream == null ? "-" : stream.getPositionedSoundLocation(),
                stream == null ? 0 : stream.getVolume(),
                playing,
                live,
                keys,
                x,
                mc.thePlayer.posY,
                mc.thePlayer.posZ) + "\n");
        if (age % 100 == 0) ticks.flush();
        boolean reached = switch (action) {
            case OUT, FADE, HOME, RELEASE -> score == 0 && keys == 0;
            case STAIRS, BACK, REENTER -> inside && keys == 0;
            default -> true;
        };
        stable = reached ? stable + 1 : 0;
        long start = starts.getOrDefault(tracks.get(code), -1L);
        long elapsed = start <= 0 ? -1 : (now - start) / frameBytes * 1000L / sampleRate;
        long period = periods.get(code);
        boolean done = switch (action) {
            case PLAY -> elapsed >= period * 2 + 8000 || start <= 0 && age >= 300;
            case MUTE -> age >= 56;
            case RESTORE -> age >= 120;
            case STAIRS -> stable >= 18;
            case OUT -> stable >= 10;
            case BACK -> stable >= 56;
            case FADE, REENTER, RELEASE -> stable >= 108;
            case HOME -> stable >= 76;
            default -> false;
        };
        // A failed transition must leave its own evidence without starving the remaining arenas.
        if (done || (action == Step.RELEASE || action == Step.HOME) && age >= 170) route.ready = action;
        selectFrame(action, elapsed, period, now);
        return false;
    }

    private void selectFrame(Step action, long elapsed, long period, long now) {
        if (action == Step.LOAD || count >= 260 || frameByte != 0) return;
        String focus = action.name();
        if (action == Step.PLAY || action == Step.ENTER) {
            if (elapsed >= 0 && elapsed < 3000) focus = "START";
            else if (Math.abs(elapsed - period) <= 1250) focus = "SEAM1";
            else if (Math.abs(elapsed - 2 * period) <= 1250) focus = "SEAM2";
            else return;
        }
        String name = code + "-" + focus;
        if (!name.equals(window)) {
            localFrames = 0;
            window = name;
        }
        int limit = focus.startsWith("SEAM") || focus.equals("START") ? 5 : 3;
        if (localFrames < limit && now >= nextFrameByte) frameByte = now;
    }

    boolean frame() {
        return frameByte > 0;
    }

    void capture(ByteBuffer pixels, int w, int h) throws Exception {
        if (raw == null) {
            width = w;
            height = h;
            raw = FileChannel.open(root.resolve("score.bgra"), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            Files.write(root.resolve("viewport.txt"), (w + " " + h).getBytes(StandardCharsets.US_ASCII));
        }
        require(width == w && height == h, "Viewport changed");
        long wall = System.currentTimeMillis(), cursor = wave.length();
        while (pixels.hasRemaining()) raw.write(pixels);
        frames.write(row(count++, wall, cursor, code, last, window) + "\n");
        frames.flush();
        localFrames++;
        long interval = last == Step.OUT ? 220 : 525;
        nextFrameByte = cursor + (sampleRate * interval + 999) / 1000 * frameBytes;
        frameByte = 0;
    }
}
