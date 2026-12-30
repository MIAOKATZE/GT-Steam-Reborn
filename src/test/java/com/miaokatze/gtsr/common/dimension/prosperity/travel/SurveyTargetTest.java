// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterSite;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

class SurveyTargetTest {

    @Test
    void onlyTheCurrentPlayersMatchingWorldCanRestoreTheLastEntrance() {
        NBTTagCompound data = new NBTTagCompound();
        NBTTagCompound other = new NBTTagCompound();
        NBTTagCompound original = new NBTTagCompound();
        original.setString("evidence", "kept");
        data.setTag(EntityPlayer.PERSISTED_NBT_TAG, original);
        assertNull(SurveyTarget.read(data, 170, 42L));
        assertFalse(SurveyTarget.clear(data));
        SurveyTarget.pin(data, 170, 42L, "fallen_foundry", -13, 17);
        assertNull(SurveyTarget.read(other, 170, 42L));
        assertNull(SurveyTarget.read(data, 0, 42L));
        assertNull(SurveyTarget.read(data, 170, 41L));
        data = (NBTTagCompound) data.copy();
        assertArrayEquals(new int[] { -13, 17 }, SurveyTarget.read(data, 170, 42L));
        SurveyTarget.pin(data, 170, 42L, "subsided_factory", 0, -79);
        assertArrayEquals(new int[] { 0, -79 }, SurveyTarget.read(data, 170, 42L));
        assertTrue(SurveyTarget.clear(data));
        assertNull(SurveyTarget.read(data, 170, 42L));
        assertEquals(
            "kept",
            data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
                .getString("evidence"));
    }

    @Test
    void rejectedPinsNeverOverwriteThePlayersPreviousSurvey() {
        NBTTagCompound data = new NBTTagCompound();
        assertTrue(SurveyTarget.inBounds(-30_000_000, 29_999_999));
        assertFalse(SurveyTarget.inBounds(30_000_000, -30_000_000));
        assertTrue(SurveyTarget.pin(data, 170, 42L, "fallen_foundry", -15, 22));
        assertFalse(SurveyTarget.pin(data, 170, 42L, "mine_portal", 0, 0));
        assertFalse(SurveyTarget.pin(data, 170, 42L, "fallen_foundry", 0, Integer.MIN_VALUE));
        assertArrayEquals(new int[] { -15, 22 }, SurveyTarget.read(data, 170, 42L));
    }

    @Test
    void automaticCompassCountsBuiltScenesOnceAndBreaksDistanceTiesById() {
        RemasterData data = new RemasterData();
        RemasterSite west = new RemasterSite("fallen_foundry", 0, 42L, -256, 65, -257);
        RemasterSite east = new RemasterSite("fallen_foundry", 0, 42L, 256, 65, -257);
        data.register(east);
        data.register(west);
        int mid = (west.entryX() + east.entryX()) / 2;
        int z = west.entryZ();
        assertNull(SurveyTarget.nearestGenerated(data, 42L, mid, z));
        String first = "geom:" + (west.minX() >> 4) + ":" + (west.minZ() >> 4);
        String last = "geom:" + (west.maxX() >> 4) + ":" + (west.maxZ() >> 4);
        data.flag(east.id(), "geom:" + (east.minX() >> 4) + ":" + (east.minZ() >> 4), true);
        data.flag(west.id(), first, true);
        data.flag(west.id(), last, true);
        assertEquals(
            3,
            data.generatedOwners()
                .size());
        assertEquals(
            2,
            data.generatedSites()
                .size());
        assertSame(data.generatedSites(), data.generatedSites());
        assertNull(SurveyTarget.nearestGenerated(data, 43L, mid, z));
        int[] left = { west.entryX(), z }, right = { east.entryX(), z };
        assertArrayEquals(left, SurveyTarget.nearestGenerated(data, 42L, mid, z));
        assertArrayEquals(right, SurveyTarget.nearestGenerated(data, 42L, mid + 1, z));
        data.flag(west.id(), first, false);
        assertArrayEquals(left, SurveyTarget.nearestGenerated(data, 42L, mid, z));
        data.flag(west.id(), last, false);
        assertArrayEquals(right, SurveyTarget.nearestGenerated(data, 42L, mid, z));
    }

    @Test
    void malformedOrRetiredTargetsNeverPointAtTheOrigin() {
        NBTTagCompound data = new NBTTagCompound();
        SurveyTarget.pin(data, 170, 42L, "removed", 0, 0);
        assertNull(SurveyTarget.read(data, 170, 42L));
        SurveyTarget.pin(data, 170, 42L, "fallen_foundry", Integer.MIN_VALUE, 0);
        assertNull(SurveyTarget.read(data, 170, 42L));
        SurveyTarget.pin(data, 170, 42L, "fallen_foundry", 0, 0);
        data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG)
            .getCompoundTag("gtsr.surveyTarget")
            .removeTag("z");
        assertNull(SurveyTarget.read(data, 170, 42L));
    }

    @Test
    void surveyUsesExistingTargetPacketWithoutWeakeningAltarChecks() {
        BeaconNavigationNetwork.Target target = new BeaconNavigationNetwork.Target(7, 170, new int[] { 33, -44 });
        target.reason = BeaconNavigationNetwork.Reason.SURVEY;
        BeaconNavigationNetwork.Target received = copy(target);
        assertTrue(received.valid);
        assertEquals(BeaconNavigationNetwork.Reason.SURVEY, received.reason);
        assertEquals(33, received.x);
        assertEquals(-44, received.z);
        target.acknowledgement = true;
        assertFalse(copy(target).valid);
        target.acknowledgement = false;
        target.found = false;
        assertFalse(copy(target).valid);
        target.found = true;
        target.dimension = 0;
        assertFalse(copy(target).valid);
        target.reason = BeaconNavigationNetwork.Reason.UNAVAILABLE;
        assertTrue(copy(target).valid);
        target.dimension = 170;
        assertFalse(copy(target).valid);
    }

    private static BeaconNavigationNetwork.Target copy(BeaconNavigationNetwork.Target target) {
        ByteBuf buffer = Unpooled.buffer();
        try {
            target.toBytes(buffer);
            assertEquals(23, buffer.readableBytes());
            BeaconNavigationNetwork.Target received = new BeaconNavigationNetwork.Target();
            received.fromBytes(buffer);
            return received;
        } finally {
            buffer.release();
        }
    }
}
