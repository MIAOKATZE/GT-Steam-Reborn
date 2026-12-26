// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverClock;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.TechniqueSlots;
import com.miaokatze.gtsr.common.weapons.WeaponKind;
import com.miaokatze.gtsr.common.weapons.WeaponMode;

/** One arena-local shot. Offsets are from the authored boss anchor, angles use vanilla degrees. */
final class RoyalTake {

    transient String arenaCode;

    int skill, phase = 2, before = 20, end, warm = 55;
    int qlzAt = -1, fieldAt = -1, reactorAt = -1;
    int breakVoice;
    boolean turn;
    boolean chase;
    String weapon;
    int mode;
    boolean third;
    transient WeaponKind gun;
    transient boolean armed;
    double bossX;

    WeaponKind weapon() {
        if (armed) return WeaponKind.T20;
        if (gun != null) return gun;
        if (fieldAt >= 0) return WeaponKind.CONTAINMENT;
        return breakVoice != 0 ? WeaponKind.T20 : qlzAt >= 0 ? WeaponKind.QLZ04 : null;
    }

    double x = -14, z = 3;
    float yaw = -102, pitch = -14;
    double[] eye, look = { -6, 4, 0 };
    Input[] inputs = {};

    private static final class Input {

        String key;
        int from, until;
        double distance;
    }

    static final int FIRE = 64, AIM = 128, LOAD = 256, CYCLE = 512, AMMO = 1024;
    private static final String[] NAMES = { "forward", "back", "left", "right", "jump", "sneak", "fire", "aim", "load",
        "mode", "ammo" };
    private static final Gson CODEC = new Gson();
    private transient int[] bindings;

    static RoyalTake parse(JsonObject json, RaidArena.Arena arena) {
        RoyalTake t = CODEC.fromJson(json, RoyalTake.class);
        t.arenaCode = arena.code;
        if (arena == RaidArena.Arena.FOUNDRY) {
            if (!json.has("x")) t.x = -2;
            if (!json.has("z")) t.z = -12;
            if (!json.has("yaw")) t.yaw = -9;
            if (!json.has("look")) t.look = new double[] { 0, 3, -5 };
        }
        if (arena == RaidArena.Arena.HIVE) {
            if (!json.has("x")) t.x = -2;
            if (!json.has("z")) t.z = 14;
            if (!json.has("yaw")) t.yaw = -172;
            if (!json.has("look")) t.look = new double[] { 0, 4, 6 };
        }
        require(
            t.breakVoice == 0
                || arena == RaidArena.Arena.HIVE && t.skill == 10 && t.breakVoice >= 1 && t.breakVoice <= 5,
            "Invalid hive voice");
        require(!t.turn || arena == RaidArena.Arena.CAUSAL_OBSERVER && t.skill == 6, "Invalid gaze turn");
        boolean plaza = arena == RaidArena.Arena.CAUSAL_OBSERVER;
        require(t.skill == 0 || TechniqueSlots.playable(arena.kind, t.skill), "Invalid encounter slot");
        require(
            arena != RaidArena.Arena.TRIBUNAL || t.skill != CourtClock.STASIS || t.phase == 4,
            "Stasis before phase four");
        require(!t.chase, "Weapon noise no longer retargets the court");
        require(
            t.fieldAt == -1 || plaza && (t.phase == 3 || t.phase == 4 && t.skill == ObserverClock.BLADE)
                && t.reactorAt == -1
                && t.fieldAt >= 0
                && t.fieldAt < t.end - 5,
            "Invalid containment timing");
        require(
            t.reactorAt == -1 || plaza && t.phase == 4 && t.reactorAt >= 0 && t.reactorAt <= t.end - 240,
            "Invalid reactor timing");
        if (t.weapon != null) {
            for (WeaponKind kind : WeaponKind.values()) if (kind.modelKey.equals(t.weapon)) t.gun = kind;
            require(
                arena == RaidArena.Arena.KING && t.gun != null
                    && t.skill == 0
                    && t.mode == WeaponMode.mode(t.gun, t.mode)
                    && (t.third || t.eye == null),
                "Invalid range setup");
        }
        require(t.skill >= (t.gun == null ? 1 : 0) && t.phase >= 1 && t.phase <= 4, "Invalid royal skill/phase");
        require(
            t.bossX == 0 || arena == RaidArena.Arena.FOUNDRY && t.skill == 2 && Math.abs(t.bossX) <= 10,
            "Invalid charge origin");
        require(
            t.qlzAt == -1 || (arena == RaidArena.Arena.FOUNDRY || arena == RaidArena.Arena.TRIBUNAL) && t.qlzAt >= 0
                && t.qlzAt < t.end - 5,
            "Invalid QLZ shot");
        require(
            t.end >= 12 && t.end <= TechniqueSlots.MAX_TICKS
                && t.before >= 8
                && t.before <= 60
                && t.warm >= 20
                && t.warm <= 600,
            "Invalid film clocks");
        require(Math.hypot(t.x, t.z) <= 32 && Math.abs(t.yaw) <= 360 && Math.abs(t.pitch) <= 85, "Invalid court start");
        if (t.eye != null) {
            checkVector(t.eye);
            checkVector(t.look);
            require(Math.hypot(t.eye[0] - t.look[0], t.eye[2] - t.look[2]) > 1, "Camera direction");
        }
        require(t.inputs != null && t.inputs.length <= 32, "Input budget exceeded");
        boolean approach = plaza || arena == RaidArena.Arena.KING && t.skill == 8;
        t.bindings = new int[t.inputs.length];
        for (int i = 0; i < t.inputs.length; i++) {
            Input item = t.inputs[i];
            int j = 0;
            while (j < NAMES.length && !NAMES[j].equals(item.key)) j++;
            require(
                j < (t.gun == null ? 6 : NAMES.length) && item.from >= (approach ? -t.before : 0)
                    && item.until > item.from
                    && item.until <= t.end + 1
                    && item.distance >= 0
                    && item.distance <= 32,
                "Invalid movement input");
            t.bindings[i] = 1 << j;
        }
        return t;
    }

    private static void checkVector(double[] p) {
        require(
            p != null && p.length == 3 && Math.hypot(p[0], p[2]) <= 38 && p[1] >= 0 && p[1] <= 24,
            "Invalid camera");
    }

    int keys(int tick, double distance) {
        int mask = 0;
        for (int i = 0; i < inputs.length; i++) {
            Input item = inputs[i];
            if (tick >= item.from && tick < item.until && (item.distance == 0 || distance < item.distance))
                mask |= bindings[i];
        }
        return mask;
    }

    Path open(Path root, int take) throws Exception {
        String name = String.format(Locale.ROOT, "take-%02d-s%02d", take, skill);
        Path directory = Files.createDirectory(root.resolve(name));
        Files.write(
            directory.resolve("shot.json"),
            CODEC.toJson(this)
                .getBytes(StandardCharsets.UTF_8));
        return directory;
    }
}
