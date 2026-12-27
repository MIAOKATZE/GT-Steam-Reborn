// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.HiveClock;

/** Read the first naturally selected brood. Each sample belongs to the server, never to a camera surrogate. */
final class FieldBrood {

    private final Map<Integer, String> births = new LinkedHashMap<>();
    private transient EntityOldEcho nest;
    private transient double x, z;
    private transient int ticks;
    private int skillStart = -1;

    boolean started() {
        return skillStart != -1;
    }

    boolean inspect(WorldServer world, int[] at) {
        if (++ticks > 320) throw new IllegalStateException("Factory first wave timed out");
        AxisAlignedBB room = AxisAlignedBB
            .getBoundingBox(at[0] - 24, at[1] - 6, at[2] - 24, at[0] + 25, at[1] + 15, at[2] + 25);
        if (nest == null) {
            for (Object candidate : world.getEntitiesWithinAABB(EntityOldEcho.class, room))
                if (candidate instanceof EntityOldEcho entity && entity.isEntityAlive()
                    && entity.getKind() == EchoKind.DC08) {
                        nest = entity;
                        break;
                    }
            if (nest == null) return false;
            x = number("arenaX");
            z = number("arenaZ");
        }
        if (nest.getSkillId() == 0 && !started()) return false;
        if (nest.getSkillId() != 1) throw new IllegalStateException("First factory skill was " + nest.getSkillId());
        int age = nest.getSkillTicks(), first = HiveClock.contact(1, 0);
        if (!started()) skillStart = age;
        if (age < first - 1) return false;
        for (Object candidate : world.getEntitiesWithinAABB(EntityOldEcho.class, room)) {
            if (!(candidate instanceof EntityOldEcho unit) || unit == nest
                || !unit.isEntityAlive()
                || births.containsKey(unit.getEntityId())) continue;
            try {
                if (!Boolean.TRUE.equals(TestLabReflect.call(unit, "isSummonedBy", nest))) continue;
            } catch (Exception problem) {
                throw new IllegalStateException("Brood parent", problem);
            }
            double dx = unit.posX - x, dz = unit.posZ - z;
            String sample = "age=" + age + " delta=" + dx + "," + dz + " y=" + unit.posY;
            int batch = births.size() < 4 ? 0 : births.size() < 6 ? 1 : 2;
            if (age != HiveClock.contact(1, batch) || unit.getKind() != EchoKind.DR18
                || !nest.battlefieldContains(unit.posX, unit.posY, unit.posZ))
                throw new IllegalStateException("Unexpected first brood " + sample);
            births.put(unit.getEntityId(), sample);
        }
        if (age < HiveClock.contact(1, 2)) return false;
        if (births.size() != 8) throw new IllegalStateException("Incomplete factory brood " + births);
        return true;
    }

    private double number(String field) {
        try {
            return ((Number) TestLabReflect.call(nest, field)).doubleValue();
        } catch (Exception problem) {
            throw new IllegalStateException("Missing nest origin", problem);
        }
    }
}
