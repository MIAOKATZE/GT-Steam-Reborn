// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.echo;

import net.minecraft.entity.Entity;

import com.miaokatze.gtsr.common.dimension.prosperity.echo.CombatEffects;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Optional visuals for an accepted signal. All callbacks run on the game client. */
@SideOnly(Side.CLIENT)
@FunctionalInterface
public interface BattlefieldLayer {

    default void receive(Entity source, CombatEffects.Signal signal) {}

    default void reset() {}

    /** Once per live signal, with RenderManager's world offset still to be subtracted. */
    void render(Entity source, CombatEffects.Signal signal, double ox, double oy, double oz, float partial);
}
