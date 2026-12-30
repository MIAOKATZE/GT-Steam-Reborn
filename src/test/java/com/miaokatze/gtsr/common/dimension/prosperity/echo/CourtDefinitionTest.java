// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock.Area;

/** The catalogue defines local boundaries. Probe edges before and after the server's world transform. */
public class CourtDefinitionTest {

    private static final double E = .0001;
    private static final CombatGeometry BASE = new CombatGeometry(CombatGeometry.LINE, -63.5, 82, 147.5, 0, 0, 36, 0);

    private static double n(JsonObject json, String key) {
        return json.has(key) ? json.get(key)
            .getAsDouble() : 0;
    }

    @Test
    public void matchEveryShapeAndEveryTickOfBothMovingAttacks() throws IOException {
        JsonObject fixture;
        try (InputStreamReader input = new InputStreamReader(
            CourtDefinitionTest.class.getResourceAsStream("/encounter/techniques.json"),
            StandardCharsets.UTF_8)) {
            fixture = new JsonParser().parse(input)
                .getAsJsonObject();
        }
        for (int skill = 1; skill <= CourtClock.TIDE; skill++) {
            JsonArray events = fixture.getAsJsonObject("C" + skill)
                .getAsJsonArray("events");
            assertEquals(events.size(), CourtClock.count(skill));
            int zone = 0;
            for (int beat = 0; beat < events.size(); ++beat) {
                JsonObject event = events.get(beat)
                    .getAsJsonObject();
                assertEquals(zone, CourtClock.firstZone(skill, beat));
                if (skill == CourtClock.RIFT && beat > 0) {
                    assertEquals(CourtClock.RIFT_INTERVAL, n(event, "interval"));
                    assertEquals(CourtClock.damage(skill, beat), n(event, "tickDamage"));
                    assertEquals(0, (n(event, "b") - n(event, "t")) % CourtClock.RIFT_INTERVAL);
                }
                for (JsonElement e : event.getAsJsonArray("area")) {
                    JsonObject g = e.getAsJsonObject();
                    Area shape = CourtClock.area(skill, zone);
                    assertEquals(beat, CourtClock.beat(skill, zone));
                    assertEquals(n(g, "x"), shape.x);
                    assertEquals(n(g, "z"), shape.z);
                    assertEquals(n(g, "w"), shape.width);
                    assertEquals(n(g, "h"), shape.depth);
                    assertEquals(n(g, "a"), shape.angle);
                    assertEquals(n(g, "r"), shape.radius);
                    assertEquals(n(g, "i"), shape.inner);
                    double end = g.has("to") ? n(g.getAsJsonObject("to"), "z") : shape.z;
                    int first = (int) n(event, "t"), last = (int) n(event, "b");
                    for (int t = first; t <= last; t++) {
                        double progress = CourtClock.progress(skill, beat, t);
                        assertEquals(
                            shape.z + (end - shape.z) * (t - first) / Math.max(1, last - first),
                            shape.at(progress),
                            1e-9);
                        edges(shape, progress);
                    }
                    zone++;
                }
            }
            assertEquals(zone, CourtClock.zones(skill));
        }
    }

    @Test
    public void twoRainWavesKeepFourWalkableGapsEvenAtTheOuterEdges() {
        int skill = CourtClock.RAIN;
        assertEquals(2, CourtClock.count(skill));
        assertEquals(10, CourtClock.zones(skill));
        assertEquals(10, CourtClock.contact(skill, 1) - CourtClock.through(skill, 0) - 1);
        for (int beat = 0; beat < 2; beat++) {
            int first = CourtClock.firstZone(skill, beat);
            assertEquals(5 * beat, first);
            assertEquals(11, CourtClock.through(skill, beat) - CourtClock.contact(skill, beat));
            for (int lane = 0; lane < 5; lane++) {
                Area a = CourtClock.area(skill, first + lane);
                assertEquals(8 * (lane - 2), a.x);
                assertEquals(5.5, a.width);
                assertEquals(30, a.depth);
                if (lane == 0) continue;
                Area prev = CourtClock.area(skill, first + lane - 1);
                assertEquals(2.5, a.x - prev.x - (prev.width + a.width) * .5);
                for (double z : new double[] { -1, 14, 29 }) {
                    assertFalse(a.contains(a.x - 4, z, 0));
                    assertFalse(prev.contains(a.x - 4, z, 0));
                }
            }
        }
    }

    private static void edges(Area a, double progress) {
        double u = a.x, v = a.at(progress);
        if (a.radius > 0) {
            assertTrue(a.contains(u + a.radius, v, progress));
            assertFalse(a.contains(u + a.radius + E, v, progress));
            assertTrue(a.contains(u + a.inner, v, progress));
            if (a.inner > 0) assertFalse(a.contains(u + a.inner - E, v, progress));
            projected(a, progress, u + a.radius - E, v, true);
            projected(a, progress, u + a.radius + E, v, false);
            return;
        }
        for (int sx = -1; sx <= 1; sx += 2) for (int sz = -1; sz <= 1; sz += 2) {
            for (int i = -1; i <= 1; i++) {
                double x = (a.width * .5 + i * E) * sx;
                double z = (a.depth * .5 + i * E) * sz;
                double dx = u + a.cos * x + a.sin * z, dz = v - a.sin * x + a.cos * z;
                assertEquals(i <= 0, a.contains(dx, dz, progress));
                if (i != 0) projected(a, progress, dx, dz, i < 0);
            }
        }
    }

    private static void projected(Area a, double progress, double u, double v, boolean inside) {
        for (int i = 0; i < 16; ++i) {
            double theta = Math.PI * i / 8, fx = Math.sin(theta), fz = Math.cos(theta);
            double x = BASE.x + fz * u + fx * v, z = BASE.z - fx * u + fz * v;
            assertEquals(inside, a.containsOffset(x - BASE.x, z - BASE.z, fx, fz, progress));
        }
    }
}
