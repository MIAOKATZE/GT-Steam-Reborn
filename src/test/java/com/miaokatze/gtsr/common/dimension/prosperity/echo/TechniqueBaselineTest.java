// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalGravity;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.RoyalTechniques;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

/** The fixture is test-only. Timings are inclusive on both ends and box dimensions are full lengths. */
class TechniqueBaselineTest {

    private static final double EDGE = .01;

    private static JsonObject book() throws IOException {
        try (InputStream in = TechniqueBaselineTest.class.getResourceAsStream("/encounter/techniques.json")) {
            if (in == null) throw new IOException("Missing formula book fixture");
            return new JsonParser().parse(new InputStreamReader(in, StandardCharsets.UTF_8))
                .getAsJsonObject();
        }
    }

    private static int n(JsonObject row, String key) {
        return row.get(key)
            .getAsInt();
    }

    private static String label(JsonObject row, String key) {
        return row.get(key)
            .getAsString();
    }

    @Test
    void allBookNumbersRoundTripWithoutGivingTheUnusedSlotAnAlias() throws IOException {
        int[] kinds = { SceneBossSignal.FOUNDRY, SceneBossSignal.HIVE, SceneBossSignal.KING,
            SceneBossSignal.CAUSAL_OBSERVER, SceneBossSignal.COURT };
        int[] palettes = { 0, 3, 2, 3, 4 };
        CombatEffects.Signal edge = new CombatEffects.Signal();
        edge.player = new UUID(0, 1);
        edge.source = new UUID(0, 2);
        edge.geometry = new CombatGeometry(CombatGeometry.POINT, 0, 64, 0, 0, 0, 3, 0);
        ByteBuf buffer = Unpooled.buffer();
        try {
            for (var entry : book().entrySet()) {
                String key = entry.getKey();
                int boss = "FHKMC".indexOf(key.charAt(0));
                JsonObject row = entry.getValue()
                    .getAsJsonObject();
                edge.palette = palettes[boss];
                int number = Integer.parseInt(key.substring(1));
                edge.skill = n(row, "slot");
                assertEquals(number, TechniqueSlots.book(kinds[boss], edge.skill), key);
                assertEquals(edge.skill, TechniqueSlots.slot(kinds[boss], number), key);
                assertTrue(TechniqueSlots.playable(kinds[boss], edge.skill), key);
                for (int duration : new int[] { n(row, "len"), 2400, 2401 }) {
                    edge.duration = duration;
                    edge.toBytes(buffer.clear());
                    CombatEffects.Signal read = new CombatEffects.Signal();
                    read.fromBytes(buffer);
                    assertEquals(duration <= 2400, read.valid, key);
                    assertEquals(edge.skill, read.skill, key);
                    assertEquals(duration, read.duration, key);
                }
                // Hive and Observer share the short palette. Only slot 4 needs a seventh volley.
                edge.duration = 40;
                for (int direction : new int[] { 6, 7 }) {
                    edge.direction = direction;
                    edge.toBytes(buffer.clear());
                    CombatEffects.Signal read = new CombatEffects.Signal();
                    read.fromBytes(buffer);
                    assertEquals((key.equals("H4") || key.equals("M4")) && direction == 6, read.valid, key);
                }
                edge.direction = 0;
            }
        } finally {
            buffer.release();
        }
        assertFalse(TechniqueSlots.playable(SceneBossSignal.KING, 11));
        assertEquals(0, TechniqueSlots.slot(SceneBossSignal.KING, 10));
        for (int kind : kinds) {
            assertFalse(TechniqueSlots.playable(kind, 0));
            assertFalse(TechniqueSlots.playable(kind, TechniqueSlots.capacity(kind) + 1));
        }
    }

    @Test
    void everyEventKeepsItsClockDamageGroupAndIndependentTail() throws IOException {
        JsonObject book = book();
        int events = 0, areas = 0, frames = 0;
        Set<String> keys = new HashSet<>();
        for (Map.Entry<String, JsonElement> entry : book.entrySet()) {
            String key = entry.getKey();
            JsonObject m = entry.getValue()
                .getAsJsonObject();
            int cast = n(m, "castLen"), timeline = n(m, "len");
            assertTrue(keys.add(key) && key.matches("[FHKMC][1-9][0-9]?"), key);
            assertTrue(n(m, "p") >= 1 && n(m, "p") <= 4 && cast <= timeline && !label(m, "clip").isEmpty(), key);
            for (JsonElement frame : m.getAsJsonArray("frames")) {
                assertTrue(frame.getAsInt() >= 0 && frame.getAsInt() < timeline, key);
            }
            Map<String, Integer> groups = new HashMap<>();
            int extra = 0, last = 0;
            for (JsonElement value : m.getAsJsonArray("events")) {
                events++;
                JsonObject e = value.getAsJsonObject();
                int warn = n(e, "a"), at = n(e, "t"), end = n(e, "b");
                last = Math.max(last, m.has("status") ? at : end);
                assertTrue(warn >= 0 && warn <= at && at < cast && at <= end && end < timeline, key);
                assertTrue(!label(e, "lock").isEmpty() && !label(e, "kind").isEmpty(), key);
                if (e.has("support")) assertEquals(0, n(e, "dmg"), key);
                int bonus = e.has("fireBonus") ? n(e, "fireBonus") : 0;
                groups.merge(label(e, "group"), n(e, "dmg") + (e.has("fireEvery") ? 0 : bonus), Math::max);
                if (e.has("hatch")) assertTrue(n(e, "hatch") >= at && n(e, "hatch") < timeline, key);
                if (e.has("tickDamage")) {
                    int interval = n(e, "interval");
                    assertTrue(interval > 0, key);
                    if ("C5".equals(key)) {
                        assertEquals(at + interval, n(m, "firstTick"));
                        assertEquals(end + 1, n(m, "lastTick"));
                        int ticks = (end - at + 1) / interval;
                        extra += ticks * n(e, "tickDamage") + ticks / n(e, "fireEvery") * bonus;
                    } else {
                        assertEquals("C10", key);
                        assertEquals(0, (end - at) % interval);
                        assertEquals(n(e, "dmg"), n(e, "tickDamage"));
                        extra += (end - at) / interval * n(e, "tickDamage");
                    }
                }
                for (JsonElement area : e.getAsJsonArray("area")) {
                    areas++;
                    JsonObject g = area.getAsJsonObject();
                    assertTrue(label(g, "q").matches("[dboa]"), key);
                    if (g.has("to")) {
                        for (Map.Entry<String, JsonElement> v : g.getAsJsonObject("to")
                            .entrySet())
                            assertTrue(
                                g.has(v.getKey()) && Double.isFinite(
                                    v.getValue()
                                        .getAsDouble()),
                                key);
                    }
                }
            }
            if (m.has("fire")) {
                JsonObject fire = m.getAsJsonObject("fire");
                extra += n(fire, "damage") * n(fire, "hits");
            }
            assertEquals(last + 1 + n(m, "rest"), cast, key);
            assertEquals(
                groups.values()
                    .stream()
                    .mapToInt(Integer::intValue)
                    .sum() + extra,
                n(m, "amount"),
                key);
            frames += timeline;
        }
        assertEquals(62, keys.size());
        assertEquals(131, events);
        assertEquals(327, areas);
        assertEquals(11821, frames);
    }

    @Test
    void compareAllSlotsAgainstTheirServerClocksAndContactPredicates() throws IOException {
        JsonObject book = book();
        Set<String> slots = new HashSet<>();
        int beats = 0, samples = 0;
        for (Map.Entry<String, JsonElement> entry : book.entrySet()) {
            JsonObject m = entry.getValue()
                .getAsJsonObject();
            String key = entry.getKey();
            int id = n(m, "slot");
            assertTrue(slots.add(key.substring(0, 1) + id), key);
            if (m.has("releaseAt")) {
                int release = switch (key.charAt(0)) {
                    case 'F' -> FoundryClock.recovery(id);
                    case 'H' -> HiveClock.recovery(id);
                    case 'K' -> RoyalTechniques.recovery(id);
                    default -> throw new AssertionError(key);
                };
                assertEquals(n(m, "releaseAt"), release, key);
            }
            int beat = 0;
            for (JsonElement value : m.getAsJsonArray("events")) {
                JsonObject event = value.getAsJsonObject();
                checkClock(key, m, event, id, beat);
                samples += checkZones(key, event, id, beat++);
                beats++;
            }
        }
        assertEquals(62, slots.size());
        assertEquals(131, beats);
        assertEquals(220 * 72 * 16, samples);
    }

    private static void checkClock(String key, JsonObject m, JsonObject e, int id, int beat) {
        int tick, end, amount, through, warning = 0, phase = n(m, "p");
        String clip;
        String kind;
        switch (key.charAt(0)) {
            case 'F' -> {
                clip = FoundryClock.clip(id);
                assertTrue(FoundryCombat.unlocked(phase, id), key);
                assertFalse(FoundryCombat.unlocked(phase - 1, id), key);
                through = FoundryClock.through(id, beat);
                warning = FoundryClock.warning(id, beat);
                tick = FoundryClock.contact(id, beat);
                end = FoundryClock.end(id);
                if (m.has("fire")) {
                    JsonObject fire = m.getAsJsonObject("fire");
                    assertEquals(n(fire, "damage"), FoundryClock.EMBER_DAMAGE);
                    assertEquals(n(fire, "interval"), FoundryClock.EMBER_INTERVAL);
                    assertEquals(n(fire, "hits"), FoundryClock.EMBER_TICKS);
                } else if (id == 2) assertEquals(n(m, "missExposure"), FoundryClock.EXPOSED);
                amount = EchoIndustrialCombat.amount(false, id, beat, n(m, "p"));
                kind = switch (id) {
                    case 1, FoundryClock.FALL, FoundryClock.SUNDER -> beat == 0 ? "物理" : "爆炸";
                    case 5 -> "物理+魔法";
                    case FoundryClock.VENT -> "爆炸";
                    default -> "物理";
                };
            }
            case 'H' -> {
                clip = HiveClock.clip(id);
                assertTrue(HiveCombat.unlocked(phase, id), key);
                assertFalse(HiveCombat.unlocked(phase - 1, id), key);
                tick = HiveClock.contact(id, beat);
                through = switch (id) {
                    case 2, 3, 4, 5, 6, 9, 11, 13, 14 -> tick + HiveClock.span(id, beat, 1) - 1;
                    // The reference illustrates a 160-tick chorus. Killing the last ally releases the shield.
                    case 10 -> tick + 159;
                    default -> tick;
                };
                end = HiveClock.end(id);
                warning = tick - HiveClock.span(id, beat, 0);
                amount = EchoIndustrialCombat.amount(true, id, beat, n(m, "p"));
                kind = switch (id) {
                    case HiveClock.SPORE, 3 -> "魔法+爆炸";
                    case 4, 13, 14 -> "魔法";
                    default -> "物理";
                };
            }
            case 'K' -> {
                clip = RoyalTechniques.clip(id);
                assertEquals(phase, RoyalTechniques.phase(id), key);
                tick = RoyalTechniques.impact(id, beat);
                through = RoyalTechniques.end(id, beat);
                warning = RoyalTechniques.warning(id, beat);
                end = RoyalTechniques.length(id);
                amount = RoyalTechniques.amount(id, beat);
                kind = RoyalTechniques.physical(id, beat) ? "物理" : "魔法";
                if (key.equals("K3")) {
                    if (beat == 1) {
                        warning = RoyalGravity.FIRST;
                        assertEquals("captive", label(e, "lock"));
                    }
                    int first = RoyalGravity.FIRST;
                    assertEquals(n(m, "turn"), first + RoyalGravity.APEX);
                    assertEquals(n(m, "inverted"), first + RoyalGravity.INVERTED);
                    assertEquals(n(m, "fall"), first + RoyalGravity.FALL);
                    assertEquals(n(m, "righting"), first + RoyalGravity.RIGHTING);
                    assertEquals(n(m, "upright"), first + RoyalGravity.UPRIGHT);
                    assertEquals(n(m, "protection"), RoyalGravity.PROTECTION);
                    assertEquals(
                        m.get("height")
                            .getAsDouble(),
                        RoyalGravity.HEIGHT);
                } else if (key.equals("K11")) {
                    if (beat == 4) assertEquals("captiveOrArea", label(e, "lock"));
                    assertEquals(n(m, "high"), RoyalGravity.HIGH);
                    assertEquals(n(m, "sealed"), RoyalGravity.SEALED);
                    assertEquals(n(m, "height"), RoyalGravity.verdictHeight(RoyalGravity.HIGH, 0));
                }
            }
            case 'M' -> {
                clip = ObserverClock.clip(id);
                assertEquals(phase, ObserverClock.phase(id), key);
                tick = ObserverClock.contact(id, beat);
                end = ObserverClock.end(id);
                through = ObserverClock.through(id, beat);
                warning = ObserverClock.lock(id, beat);
                amount = ObserverClock.amount(id, beat);
                kind = id == ObserverClock.IMPLOSION ? "间接魔法+爆炸" : "间接魔法";
                if (ObserverClock.causal(id)) {
                    assertEquals("actor", label(e, "lock"));
                    assertEquals(n(m, "visual"), tick + ObserverClock.AFTER, key);
                }
            }
            case 'C' -> {
                clip = CourtClock.clip(id);
                assertEquals(phase, CourtClock.phase(id), key);
                through = CourtClock.through(id, beat);
                tick = CourtClock.contact(id, beat);
                end = CourtClock.end(id);
                warning = beat > 0 ? CourtClock.contact(id, beat - 1) : CourtClock.WARNING;
                kind = "间接魔法";
                amount = CourtClock.damage(id, beat);
                if (id == CourtClock.STASIS) {
                    assertEquals("lifeAtStop", label(e, "lock"));
                    assertEquals(n(m, "cooldown"), CourtClock.COOLDOWN);
                    for (int t = 0; t < end; t++)
                        assertEquals(t >= n(m, "stop") && t < n(e, "t"), CourtClock.stopped(t), "stasis " + t);
                }
            }
            default -> throw new AssertionError("Unexpected implementation slot " + key);
        }
        assertEquals(label(m, "clip"), clip, key);
        assertEquals(n(e, "a"), warning, key);
        assertEquals(n(e, "t"), tick, key);
        assertEquals(n(e, "b"), through, key);
        assertEquals(n(m, "castLen"), end, key);
        assertEquals(n(e, "dmg"), amount, key);
        assertEquals(label(e, "kind"), kind, key);
    }

    /** Guide disks for locked people are never treated as damage zones. Check the union's real disk only. */
    private static int checkZones(String key, JsonObject event, int id, int beat) {
        // These chambers have a body-independent analytic surface. Moving and bound attacks run in the MC fixtures.
        switch (key) {
            case "F1", "F3", "F11", "H2", "K3", "K11", "C4" -> {}
            default -> {
                return 0;
            }
        }
        String lock = label(event, "lock");
        if (!lock.equals("area") && !lock.equals("captiveOrArea")) return 0;
        int samples = 0;
        int first = n(event, "t"), last = n(event, "b");
        if (key.equals("C4")) {
            assertFalse(CourtClock.folded(first - 1, 2, 0));
            assertFalse(CourtClock.folded(last + 1, 26, 0));
        }
        for (int t = first; t <= last; t++) {
            double progress = (double) (t - first) / Math.max(1, last - first);
            int zone = 0;
            for (JsonElement value : event.getAsJsonArray("area")) {
                JsonObject g = value.getAsJsonObject();
                double x = interpolate(g, "x", progress), z = interpolate(g, "z", progress);
                boolean lane = label(g, "q").equals("b");
                if (lane) assertEquals(0, n(g, "a"));
                else assertEquals(key.equals("F1") && beat == 1 ? "o" : "d", label(g, "q"));
                double halfWidth = lane ? n(g, "w") / 2D
                    : g.get("r")
                        .getAsDouble();
                double halfLength = lane ? n(g, "h") / 2D : halfWidth;
                for (int degrees = 0; degrees < 360; degrees += 5) {
                    double dx = Math.sin(Math.toRadians(degrees)), dz = Math.cos(Math.toRadians(degrees));
                    CombatGeometry server = footprint(key, id, beat, zone, t, dx, dz);
                    for (int k = 0; k < 8; k++) {
                        double right = Math.sin(k * Math.PI / 4), ahead = Math.cos(k * Math.PI / 4);
                        for (int side = -1; side <= 1; side += 2) {
                            double across = x + right * (halfWidth + side * EDGE);
                            double along = z + ahead * (halfLength + side * EDGE);
                            // Four side midpoints and four corners for a rectangle. Eight radial probes for a disk.
                            if (lane && (k & 1) != 0) {
                                across = x + Math.signum(right) * (halfWidth + side * EDGE);
                                along = z + Math.signum(ahead) * (halfLength + side * EDGE);
                            }
                            double px = 17 + dx * along + dz * across, pz = -23 + dz * along - dx * across;
                            boolean hit = server == null
                                ? CourtClock.folded(t, (px - 17) * dx + (pz + 23) * dz, (px - 17) * dz - (pz + 23) * dx)
                                : server.contains(px, 80, pz);
                            if (hit != (side < 0)) throw new AssertionError(
                                key + "/"
                                    + beat
                                    + "/"
                                    + zone
                                    + " t="
                                    + t
                                    + " yaw="
                                    + degrees
                                    + " x="
                                    + across
                                    + " z="
                                    + along
                                    + " hit="
                                    + hit);
                            if ("o".equals(label(g, "q"))) {
                                double inner = g.get("i")
                                    .getAsDouble() + side * EDGE;
                                double r = x + right * inner, h = z + ahead * inner;
                                assertEquals(
                                    side > 0,
                                    server.contains(17 + dx * h + dz * r, 80, -23 + dz * h - dx * r),
                                    key);
                            }
                            samples++;
                        }
                    }
                }
                zone++;
            }
        }
        return samples;
    }

    private static double interpolate(JsonObject g, String coordinate, double progress) {
        double start = g.get(coordinate)
            .getAsDouble();
        if (!g.has("to") || !g.getAsJsonObject("to")
            .has(coordinate)) return start;
        return start + progress * (g.getAsJsonObject("to")
            .get(coordinate)
            .getAsDouble() - start);
    }

    private static CombatGeometry footprint(String key, int id, int beat, int zone, int tick, double dx, double dz) {
        return switch (key) {
            case "F1" -> beat == 1 ? FoundryClock.hammerWave(17, 80, -23, dx, dz)
                : FoundryClock.hammer(17, 80, -23, dx, dz);
            case "F3" -> {
                double travel = FoundryClock.CHARGE_STEP * (tick - FoundryClock.contact(id, 0));
                yield FoundryClock.shoulder(17 + dx * travel, 80, -23 + dz * travel, dx, dz, 0);
            }
            case "F11" -> beat == 1 ? FoundryClock.sunderWave(17, 80, -23, dx, dz)
                : FoundryClock.sunder(17, 80, -23, dx, dz);
            case "H2" -> HiveClock.spore(beat == 0 ? 0 : zone + 1, 17, 80, -23, dx, dz);
            case "K3", "K11" -> RoyalGravity.mark(id, beat, 17 + 14 * dx, 80, -23 + 14 * dz, Math.atan2(dz, dx));
            case "C4" -> null; // CourtClock.folded evaluates the two local coordinates directly.
            default -> throw new AssertionError("Unexpected ground zone " + key);
        };
    }
}
