// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.compatibility;

import net.minecraft.entity.EntityList;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoSpecies;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;

import thaumcraft.api.ThaumcraftApi;
import thaumcraft.api.aspects.Aspect;
import thaumcraft.api.aspects.AspectList;

/** Thaumcraft uses these same scan tags to roll primal orbs on a recently hit creature's death. */
public final class EchoAspects {

    private EchoAspects() {}

    public static void register() {
        // Summons, apparitions and the final encounters retain the untagged OldEcho identity.
        tag(EchoKind.DR01, Aspect.VOID, Aspect.TRAVEL, Aspect.AIR);
        tag(EchoKind.DR03, Aspect.EARTH, Aspect.FIRE, Aspect.ENTROPY);
        tag(EchoKind.DR04, Aspect.HUNGER, Aspect.SLIME, Aspect.EARTH);
        tag(EchoKind.DR09, Aspect.UNDEAD, Aspect.WEAPON, Aspect.ORDER);
        tag(EchoKind.DR11, Aspect.METAL, Aspect.SOUL, Aspect.HEAL);
        tag(EchoKind.DR12, Aspect.FIRE, Aspect.DEATH, Aspect.MAGIC);
        tag(EchoKind.DR14, Aspect.WATER, Aspect.COLD, Aspect.LIGHT);
        tag(EchoKind.DR15, Aspect.SENSES, Aspect.CRYSTAL, Aspect.LIGHT);
        tag(EchoKind.DR17, Aspect.PLANT, Aspect.TRAP, Aspect.EARTH);
        tag(EchoKind.DR18, Aspect.FLIGHT, Aspect.BEAST, Aspect.POISON);
        tag(EchoKind.DR20, Aspect.AIR, Aspect.MIND, Aspect.TRAP);

        tag(EchoKind.DI01, Aspect.VOID, Aspect.ELDRITCH, Aspect.MOTION);
        tag(EchoKind.DI02, Aspect.MOTION, Aspect.ENERGY, Aspect.MECHANISM);
        tag(EchoKind.DI04, Aspect.TRAVEL, Aspect.BEAST, Aspect.DARKNESS);
        tag(EchoKind.DI05, Aspect.TRAP, Aspect.BEAST, Aspect.CLOTH);
        tag(EchoKind.DI07, Aspect.BEAST, Aspect.EARTH, Aspect.MINE);
        tag(EchoKind.DI08, Aspect.SENSES, Aspect.LIGHT, Aspect.WEAPON);
        tag(EchoKind.DI10, Aspect.METAL, Aspect.CRYSTAL, Aspect.ARMOR);
        tag(EchoKind.DI11, Aspect.PLANT, Aspect.ENERGY, Aspect.TREE);
        tag(EchoKind.DI12, Aspect.WATER, Aspect.HUNGER, Aspect.DEATH);
        tag(EchoKind.DI13, Aspect.ORDER, Aspect.ENERGY, Aspect.MIND);

        tag(EchoKind.DC02, Aspect.METAL, Aspect.FIRE, Aspect.MECHANISM);
        tag(EchoKind.DC08, Aspect.BEAST, Aspect.MIND, Aspect.HUNGER);
        String king = EntityList.classToStringMapping.get(EntitySilentKing.class);
        if (king != null) ThaumcraftApi.registerEntityTag(king, aspects(8, Aspect.ORDER, Aspect.SOUL, Aspect.ARMOR));
    }

    private static void tag(EchoKind kind, Aspect primary, Aspect secondary, Aspect accent) {
        int amount = kind.isHeavy() ? 8 : kind.hasBossBar() ? 4 : 2;
        ThaumcraftApi.registerEntityTag(EchoSpecies.entityName(kind), aspects(amount, primary, secondary, accent));
    }

    private static AspectList aspects(int amount, Aspect primary, Aspect secondary, Aspect accent) {
        return new AspectList().add(primary, amount)
            .add(secondary, amount / 2)
            .add(accent, Math.max(1, amount / 4));
    }
}
