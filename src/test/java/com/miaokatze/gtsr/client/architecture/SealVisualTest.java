// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.architecture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.client.architecture.RemasterSpawnerRenderer.Dial;
import com.miaokatze.gtsr.client.encounter.ChestOrbit;
import com.miaokatze.gtsr.client.encounter.SealGlyphs;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSpawnerContract;

class SealVisualTest {

    @Test
    void missingLinksLeaveAVisibleGapAndTheReleasedOrbitReversesWithoutJumping() {
        assertEquals(0, ChestOrbit.gap(0, 0));
        assertEquals(0, ChestOrbit.gap(11, 8));
        int last = 0;
        for (int left = 7; left >= 0; left--) {
            int gap = ChestOrbit.gap(left, 8);
            assertTrue(gap > last && gap <= 24);
            last = gap;
        }
        double speed = .011;
        for (int start : new int[] { 0, 143, 24000, 270100 }) {
            double a = ChestOrbit.turn(start, speed, 0);
            assertTrue(ChestOrbit.turn(start - 1, speed, 0) > a);
            for (int tick = 1; tick <= 24; tick++) {
                double b = ChestOrbit.turn(start + tick, speed, tick / 24D);
                assertTrue(Math.abs(Math.IEEEremainder(b - a, 2 * Math.PI)) < .25);
                a = b;
            }
            assertTrue(ChestOrbit.turn(start + 25, speed, 1) > a);
        }
        assertEquals(8, new Dial("{\"tier\":3,\"slot\":8}").slot);
    }

    @Test
    void eachAdmittedMobCanOnlyRemoveRunesAndSpentCagesNeverRegainThemFromTimeAlone() {
        for (int tier = 1; tier <= 3; tier++) {
            int previous = 4 * tier + 4;
            for (int count = 0; count <= RemasterSpawnerContract.quota(tier); count++) {
                Dial dial = new Dial("{\"tier\":" + tier + ",\"count\":" + count + "}");
                assertEquals(RemasterSpawnerContract.runes(tier, count), dial.runes);
                assertTrue(dial.runes <= previous);
                previous = dial.runes;
            }
            assertEquals(0, previous);
        }
        Dial spent = new Dial("{\"tier\":2,\"spent\":true,\"unlockAt\":400,\"rechargeAt\":12400}");
        assertEquals(0, spent.runes);
        assertEquals(0, spent.release(398));
        assertEquals(.5, spent.release(420));
        assertEquals(1, spent.release(440));
        assertEquals(1, spent.release(12401));
    }

    @Test
    void invalidOrUninitializedDisplaysStayDark() {
        for (String view : new String[] { "{}", "null", "[", "{\"tier\":3,\"count\":{}}" }) {
            assertEquals(0, new Dial(view).tier);
        }
        assertEquals(1, SealGlyphs.fade(0));
        assertTrue(SealGlyphs.fade(24 * 24) < SealGlyphs.fade(20 * 20));
        assertEquals(0, SealGlyphs.fade(32 * 32));
        assertEquals(0, SealGlyphs.fade(64 * 64));
    }

    @Test
    void tallyMarksSurviveOpeningAndTheClaspChanges() throws IOException {
        BufferedImage closed = atlas("entity/royal_chest_sealed");
        BufferedImage open = atlas("entity/royal_chest_unsealed");
        assertNotEquals(closed.getRGB(49, 50), open.getRGB(49, 50));
        for (int tier = 1; tier <= 5; tier++) {
            int tile = 3 * (tier - 1);
            int x = tile % 4 * 16 + 9 - tier, y = tile / 4 * 16 + 11;
            for (int i = 0; i < tier; i++, x += 2) {
                assertEquals(closed.getRGB(x, y), open.getRGB(x, y));
                assertNotEquals(closed.getRGB(x, y), closed.getRGB(x, y - 1));
            }
        }
        BufferedImage glyphs = atlas("fx/seal_works");
        assertEquals(0xFFFFFFFF, glyphs.getRGB(55, 39));
    }

    @Test
    void theTwelveSignsIgniteInOrderThenConvergeAndDisperse() throws IOException {
        try (InputStream stream = getClass().getResourceAsStream("/assets/gtsr/textures/fx/rune_glyphs.png")) {
            assertNotNull(stream);
            BufferedImage atlas = ImageIO.read(stream);
            assertEquals(8 * atlas.getHeight(), atlas.getWidth());
        }
        assertEquals(12, ChestOrbit.SIGNS);
        for (int i = 0; i < ChestOrbit.SIGNS; i++) {
            assertEquals(0, ChestOrbit.charge(i, 0));
            assertEquals(1, ChestOrbit.charge(i, 1));
            if (i > 0) {
                double wake = (i + 1) / 14D;
                assertTrue(ChestOrbit.charge(i - 1, wake) > ChestOrbit.charge(i, wake));
            }
        }
        for (int tick = 1; tick <= 60; tick++) {
            double change = ChestOrbit.radius(tick / 60D) - ChestOrbit.radius((tick - 1) / 60D);
            assertTrue(tick <= 42 ? change < 0 : change > 0);
        }
        assertTrue(ChestOrbit.radius(.70) < .30);
        assertTrue(ChestOrbit.radius(1) > 1);
        assertEquals(0, ChestOrbit.opacity(1, 0));
        assertEquals(0, ChestOrbit.opacity(0, 24 * 24));
        assertEquals(3, ChestOrbit.rails(0));
        assertEquals(1, ChestOrbit.rails(15 * 15));
        assertEquals(0, ChestOrbit.rails(18 * 18));
    }

    private BufferedImage atlas(String name) throws IOException {
        try (InputStream stream = getClass().getResourceAsStream("/assets/gtsr/textures/" + name + ".png")) {
            assertNotNull(stream);
            BufferedImage image = ImageIO.read(stream);
            assertEquals(64, image.getWidth());
            assertEquals(64, image.getHeight());
            return image;
        }
    }
}
