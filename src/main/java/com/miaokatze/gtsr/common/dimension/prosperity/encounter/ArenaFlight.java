// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.lang.ref.WeakReference;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.PlayerCapabilities;
import net.minecraft.network.NetHandlerPlayServer;
import net.minecraft.util.ChatComponentTranslation;

import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtStasis;

/** A server-selected local input lock also covers armour that grants flight on both logical sides. */
public final class ArenaFlight {

    private static WeakReference<EntityPlayer> local = new WeakReference<>(null);

    private ArenaFlight() {}

    /** Implemented by the existing server-side encounter mixin. Never grants a flying capability. */
    public interface ServerMotion {

        void gtsr$heldAboveGround();
    }

    /** A disconnected actor can briefly remain in a world's player list after respawn or logout. */
    public static boolean connected(EntityPlayerMP player) {
        NetHandlerPlayServer link = player.playerNetServerHandler;
        return link != null && link.playerEntity == player
            && link.netManager != null
            && link.netManager.isChannelOpen();
    }

    /** A 94-tick royal hold outlasts vanilla's 80-packet floating limit, even at ordinary ping. */
    public static void suspended(EntityPlayer player) {
        if (!(player instanceof EntityPlayerMP mp) || mp.worldObj == null
            || mp.worldObj.isRemote
            || mp.isDead
            || !mp.isEntityAlive()
            || mp.ridingEntity != null
            || mp.capabilities.isCreativeMode
            || mp.capabilities.allowFlying
            || mp.capabilities.disableDamage) return;
        if (!(mp.playerNetServerHandler instanceof ServerMotion motion) || !connected(mp)) return;
        if (!CourtStasis.held(player) && EntitySilentKing.captor(player) == null) return;
        // Match processPlayer's support probe, including the half-block below the feet.
        if (!mp.worldObj.checkBlockCollision(
            mp.boundingBox.expand(.0625, .0625, .0625)
                .addCoord(0, -.55, 0)))
            motion.gtsr$heldAboveGround();
    }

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
