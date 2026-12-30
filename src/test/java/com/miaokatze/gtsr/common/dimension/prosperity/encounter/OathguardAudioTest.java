// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.UUID;

import net.minecraft.entity.Entity;

import org.junit.jupiter.api.Test;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.ContractSupport;

class OathguardAudioTest {

    private static final class Capture extends BaseSparseWorld {

        int calls;
        String key;
        float level, pitch;
        long now;

        @Override
        public long getTotalWorldTime() {
            return now;
        }

        @Override
        public void playSoundAtEntity(Entity source, String name, float volume, float pitch) {
            calls++;
            key = name;
            level = volume;
            this.pitch = pitch;
        }
    }

    @Test
    void fiftySoldiersShareTwoWoundsAndThreeDeathsWithoutSharingAcrossKings() throws Exception {
        Capture world = ContractSupport.allocate(Capture.class);
        for (int owner = 0; owner < 2; owner++) {
            EntitySilentKing king = ContractSupport.allocate(EntitySilentKing.class);
            king.worldObj = world;
            ContractSupport.set(king, "court", new RoyalRetinue());
            int start = world.calls;
            EntityResidualOathguard guard = null;
            for (int i = 0; i < RoyalTechniques.SEATS; i++) {
                guard = ContractSupport.allocate(EntityResidualOathguard.class);
                guard.worldObj = world;
                guard.ticksExisted = 100;
                ContractSupport.set(guard, "kingOwner", new UUID(1, owner));
                ContractSupport.set(guard, "king", king);
                guard.playSound(guard.getHurtSound(), 1, 1);
                guard.playSound(guard.getHurtSound(), 1, 1);
                if (i < 2) assertEquals(.48F * (i == 0 ? 1 : .72F), world.level, .0001F);
                guard.playSound(guard.getDeathSound(), 1, 1);
                if (i < 3) assertEquals(.60F * (i == 0 ? 1 : i == 1 ? .72F : .50F), world.level, .0001F);
            }
            assertEquals(start + 5, world.calls);
            guard.playSound("minecraft:random.explode", 4, .7F);
            assertEquals(start + 6, world.calls);
            assertEquals(4F, world.level);
            king.isDead = true;
            guard.playSound(guard.getDeathSound(), 1, 1);
            assertEquals(start + 7, world.calls);
        }
    }

    @Test
    void onlyRoyalWoundsAndDeathsAreTrimmedBeforeNativeDispatch() throws Exception {
        for (boolean royal : new boolean[] { false, true }) {
            Capture world = ContractSupport.allocate(Capture.class);
            EntityResidualOathguard guard = ContractSupport.allocate(EntityResidualOathguard.class);
            guard.worldObj = world;
            guard.ticksExisted = 100;
            if (royal) ContractSupport.set(guard, "kingOwner", new UUID(1, 2));
            guard.playSound(guard.getHurtSound(), 1, .94F);
            assertEquals("gtsr:oathguard.hurt", world.key);
            assertEquals(royal ? .48F : .64F, world.level, .0001F);
            assertEquals(.94F, world.pitch);
            guard.playSound(guard.getHurtSound(), 1, .86F);
            assertEquals(1, world.calls);
            guard.playSound(guard.getDeathSound(), .8F, 1.06F);
            assertEquals("gtsr:oathguard.death", world.key);
            assertEquals(royal ? .48F : .8F, world.level, .0001F);
            assertEquals(1.06F, world.pitch);
            guard.playSound("gtsr:oathguard.thrust", .65F, 1);
            assertEquals(.65F, world.level);
            guard.ticksExisted += 50;
            guard.playSound("gtsr:oathguard.idle", 1, 1);
            assertEquals(.58F, world.level);
            world.isRemote = true;
            guard.playSound(guard.getDeathSound(), 1, 1);
            guard.playSound(guard.getHurtSound(), 1, 1);
            assertEquals(4, world.calls);
        }
    }
}
