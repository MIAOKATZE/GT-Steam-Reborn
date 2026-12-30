// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.travel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import net.minecraft.client.resources.IResource;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.SimpleResource;
import net.minecraft.util.ResourceLocation;

import org.junit.jupiter.api.Test;

class SurveySpriteTest {

    @Test
    void everySurveyFrameKeepsItsRimAndPointsAlongTheBeaconNeedle() {
        String name = "gtsr:lore/future_city_address_witness";
        SpacetimeBeaconSprite compass = SpacetimeBeaconSprite.surveyCompass(name);
        SpacetimeBeaconSprite beacon = new SpacetimeBeaconSprite("gtsr:spacetime_anchor_beacon");
        for (SpacetimeBeaconSprite sprite : new SpacetimeBeaconSprite[] { compass, beacon }) {
            assertFalse(sprite.load(RESOURCES, new ResourceLocation(sprite.getIconName())));
        }
        int count = compass.getFrameCount();
        assertEquals(128, count);
        assertEquals(count, beacon.getFrameCount());
        int[] original = compass.getFrameTextureData(0)[0];
        for (int frame = 0; frame < count; frame++) {
            float angle = frame * 360F / count;
            int[] dial = compass.getFrameTextureData(compass.frame(angle))[0];
            for (int pixel = 0; pixel < dial.length; pixel++) {
                if (Math.hypot(pixel % 16 - 7.5, pixel / 16 - 7.5) > 5) assertEquals(original[pixel], dial[pixel]);
            }
            double bearing = redBearing(beacon.getFrameTextureData(beacon.frame(angle))[0]);
            assertTrue(Math.sin(bearing - Math.toRadians(angle)) < -.95, "beacon frame " + frame);
            assertTrue(Math.cos(redBearing(dial) - bearing) > .95, "frame " + frame);
        }
    }

    private static double redBearing(int[] pixels) {
        double x = 0, y = 0;
        for (int i = 0; i < pixels.length; i++) {
            int red = pixels[i] >> 16 & 255, green = pixels[i] >> 8 & 255, blue = pixels[i] & 255;
            if (red > green + 70 && red > blue + 60) {
                x += i % 16 - 7.5;
                y += i / 16 - 7.5;
            }
        }
        assertTrue(Math.hypot(x, y) > 0);
        return Math.atan2(y, x);
    }

    private static final IResourceManager RESOURCES = new IResourceManager() {

        @Override
        public IResource getResource(ResourceLocation location) {
            String path = "/assets/" + location.getResourceDomain() + "/" + location.getResourcePath();
            return new SimpleResource(location, SurveySpriteTest.class.getResourceAsStream(path), null, null);
        }

        @Override
        public Set<String> getResourceDomains() {
            throw new UnsupportedOperationException();
        }

        @Override
        public List<IResource> getAllResources(ResourceLocation location) {
            throw new UnsupportedOperationException();
        }
    };
}
