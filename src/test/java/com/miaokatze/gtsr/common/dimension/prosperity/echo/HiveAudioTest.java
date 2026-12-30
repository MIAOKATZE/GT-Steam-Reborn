// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.echo;

import static org.junit.jupiter.api.Assertions.assertEquals;

import net.minecraft.entity.Entity;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;

class HiveAudioTest {

    private static final class Capture extends BaseSparseWorld {

        long now;
        int calls;
        float level;

        @Override
        public long getTotalWorldTime() {
            return now;
        }

        @Override
        public void playSoundAtEntity(Entity source, String name, float volume, float pitch) {
            calls++;
            level = volume;
        }
    }

    private static final class Worker extends EntityOldEcho {

        Worker() {
            super(null);
        }

        @Override
        public EchoKind getKind() {
            return EchoKind.DR18;
        }
    }

    @Test
    void sweepingFortyEightWorkersDoesNotMuteAnotherHiveOrTheNextTick() throws Exception {
        Capture world = ContractSupport.allocate(Capture.class);
        for (int group = 0; group < 2; group++) {
            EntityOldEcho queen = ContractSupport.allocate(EntityOldEcho.class);
            queen.worldObj = world;
            ContractSupport.set(queen, "industrialCombat", new HiveCombat(queen));
            int start = world.calls;
            Worker worker = null;
            for (int i = 0; i < HiveClock.BEES; i++) {
                worker = ContractSupport.allocate(Worker.class);
                worker.worldObj = world;
                worker.ticksExisted = 50;
                ContractSupport.set(worker, "hiveSummon", true);
                ContractSupport.set(worker, "summonOwner", queen);
                worker.playSound(worker.getHurtSound(), 1, 1);
                if (i < 2) assertEquals(.64F * (i == 0 ? 1 : .72F), world.level, .0001F);
                worker.playSound(worker.getDeathSound(), 1, 1);
                if (i < 3) assertEquals(i == 0 ? 1F : i == 1 ? .72F : .50F, world.level);
            }
            assertEquals(start + 5, world.calls);
            worker.playSound("gtsr:entity.dr-18.attack", .74F, 1);
            assertEquals(.74F, world.level);
            ContractSupport.set(worker, "hiveSummon", false);
            worker.playSound(worker.getDeathSound(), 1, 1);
            assertEquals(1F, world.level);
            assertEquals(start + 7, world.calls);
            ContractSupport.set(worker, "hiveSummon", true);
            world.now++;
            worker.playSound(worker.getDeathSound(), 1, 1);
            assertEquals(1F, world.level);
            world.now--;
            worker.playSound(worker.getDeathSound(), 1, 1);
            assertEquals(1F, world.level);
            assertEquals(start + 9, world.calls);
        }
    }
}
