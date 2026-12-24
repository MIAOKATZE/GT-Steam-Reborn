// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.lang.ref.WeakReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.util.ChatComponentTranslation;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;

/** A server-selected local input lock also covers armour that grants flight on both logical sides. */
public final class ArenaFlight {

    private static WeakReference<EntityPlayer> local = new WeakReference<>(null);

    private ArenaFlight() {}

    public static void receive(EntityPlayer player, boolean locked) {
        local = new WeakReference<>(locked ? player : null);
        if (locked) ground(player.capabilities);
    }

    static void clientTick(EntityPlayer player) {
        if (player == local.get() && player.worldObj.provider instanceof WorldProviderProsperityRuins)
            ground(player.capabilities);
    }

    static void change(EntityPlayerMP player, boolean locked) {
        EncounterNetwork.flight(player, locked);
        if (locked) {
            if (player.capabilities.allowFlying || player.capabilities.isFlying)
                player.addChatMessage(new ChatComponentTranslation("echo.wake.grounded"));
            ground(player.capabilities);
        }
        // Never reinstate a stale grant. The item may have been removed or discharged while inside.
        player.sendPlayerAbilities();
    }

    static void ground(PlayerCapabilities capabilities) {
        if (capabilities.isCreativeMode) return;
        capabilities.allowFlying = false;
        capabilities.isFlying = false;
    }
}
