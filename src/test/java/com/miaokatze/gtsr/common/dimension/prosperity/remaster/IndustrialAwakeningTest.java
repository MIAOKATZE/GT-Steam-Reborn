// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.nbt.NBTTagCompound;

import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;

class IndustrialAwakeningTest {

    private static RemasterSite site(String id, boolean saved) {
        RemasterSite site = new RemasterSite(id, 0, 42, -200, 80, -300);
        if (!saved) return site;
        NBTTagCompound record = site.save();
        record.removeTag("planRevision");
        record.removeTag("distributedSpawners");
        return RemasterSite.read(record);
    }

    @Test
    void onlyTheNextFoundryStationAdvancesEvenAfterReload() {
        String[] order = { "west-pressure", "east-flow", "north-shift" };
        for (boolean saved : new boolean[] { false, true }) {
            RemasterSite site = site("fallen_foundry", saved);
            NBTTagCompound state = new NBTTagCompound();
            for (JsonObject node : RemasterRuntime.nodes(site)) {
                if ("spawner".equals(RemasterRuntime.string(node, "role", "")))
                    state.setBoolean("destroyed:" + RemasterRuntime.string(node, "id", ""), true);
            }
            assertEquals(3, IndustrialAwakening.remaining(site, state));
            for (int i = 0; i < order.length; i++) {
                assertEquals(3, IndustrialAwakening.target(site, i).length);
                for (String id : order)
                    if (!id.equals(order[i])) assertFalse(IndustrialAwakening.advance(site, state, id));
                assertTrue(IndustrialAwakening.advance(site, state, order[i]));
                state = (NBTTagCompound) state.copy();
                assertFalse(IndustrialAwakening.advance(site, state, order[i]));
                assertEquals(2 - i, IndustrialAwakening.remaining(site, state));
            }
            assertArrayEquals(new int[] { -139, 81, -239 }, IndustrialAwakening.target(site, 3));
        }
    }

    @Test
    void contactIsContinuousAndPersonalWhileTheSampleIsShared() {
        for (boolean saved : new boolean[] { false, true }) {
            RemasterSite site = site("subsided_factory", saved);
            int[] at = IndustrialAwakening.target(site, 1);
            assertArrayEquals(new int[] { -167, saved ? 73 : 41, -282 }, IndustrialAwakening.target(site, 0));
            assertArrayEquals(new int[] { -111, saved ? 62 : 30, -232 }, at);
            assertTrue(IndustrialAwakening.inReach(at, at[0] + 16.5, at[1], at[2] + .5));
            assertFalse(IndustrialAwakening.inReach(at, at[0] + 16.51, at[1], at[2] + .5));
            assertFalse(IndustrialAwakening.inReach(at, at[0], at[1] + 10, at[2]));
            NBTTagCompound state = new NBTTagCompound();
            IndustrialAwakening first = new IndustrialAwakening(site), second = new IndustrialAwakening(site);
            assertEquals(0, first.contactTick(state, true));
            assertFalse(IndustrialAwakening.advance(site, state, "core-log"));
            assertTrue(IndustrialAwakening.advance(site, state, "weaving-log"));
            assertFalse(IndustrialAwakening.advance(site, state, "weaving-log"));
            for (int i = 1; i < 100; i++) {
                assertEquals(i, first.contactTick(state, true));
                assertEquals(i, second.contactTick(state, true));
            }
            assertEquals(0, first.contactTick(state, false));
            assertEquals(1, first.contactTick(state, true));
            assertEquals(1, IndustrialAwakening.remaining(site, state));
            assertEquals(100, second.contactTick(state, true));
            assertEquals(0, IndustrialAwakening.remaining(site, state));
            assertEquals(0, first.contactTick(state, true));
        }
    }

    @Test
    void existingRevivalBattleVictoryAndMissionRemainReady() {
        for (String id : new String[] { "fallen_foundry", "subsided_factory" }) {
            RemasterSite site = site(id, true);
            NBTTagCompound state = new NBTTagCompound();
            for (int stage = 1; stage <= 3; stage++) {
                state.setInteger("industrialBossStage", stage);
                assertEquals(0, IndustrialAwakening.remaining(site, state));
            }
            for (String flag : new String[] { "boss-dead", "mission-boss-ready" }) {
                state = new NBTTagCompound();
                state.setBoolean(flag, true);
                assertEquals(0, IndustrialAwakening.remaining(site, state));
            }
        }
    }
}
