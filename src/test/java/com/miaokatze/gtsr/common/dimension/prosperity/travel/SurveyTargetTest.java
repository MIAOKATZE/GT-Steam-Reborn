// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.travel;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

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
