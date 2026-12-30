// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.lore;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

import com.miaokatze.gtsr.client.network.ClientRecipientIdentity;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.CourtClock;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionNetwork;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** World-instance binding and a short heartbeat lease prevent a stale purple sky after disconnect. */
@SideOnly(Side.CLIENT)
public final class FictionSky {

    private static WorldClient bound;
    private static int phase, hits;
    private static long serial = -1, expires;
    private static boolean tinted;

    private static EntityPlayer bearer;
    private static long markedAt = -1, flashUntil;
    private static boolean heartbeat;

    public FictionSky() {
        FictionNetwork.skyReceiver = (packet, connection) -> {
            var audience = ClientRecipientIdentity.capture(connection, packet.dimension, packet.player);
            if (audience != null) receive(packet, audience);
        };
    }

    private static void reset() {
        bound = null;
        phase = hits = 0;
        bearer = null;
        markedAt = -1;
        flashUntil = 0;
        heartbeat = false;
        serial = -1;
        expires = 0;
    }

    public static int courtHits(World world) {
        if (world != bound || bearer == null || bearer != Minecraft.getMinecraft().thePlayer) return 0;
        if (System.currentTimeMillis() < flashUntil) return CourtClock.LIMIT;
        return bearer.isEntityAlive() && (!heartbeat || phase == 3 && purple(world)) ? hits : 0;
    }

    public static boolean restored(World world) {
        return world == bound && phase == 4;
    }

    public static boolean purple(World world) {
        return world == bound && phase > 0 && phase < 4 && System.currentTimeMillis() <= expires;
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void grass(net.minecraftforge.event.terraingen.BiomeEvent.GetGrassColor event) {
        if (purple(Minecraft.getMinecraft().theWorld)) event.newColor = 0x8962B0;
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void foliage(net.minecraftforge.event.terraingen.BiomeEvent.GetFoliageColor event) {
        if (purple(Minecraft.getMinecraft().theWorld)) event.newColor = 0x79549D;
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void water(net.minecraftforge.event.terraingen.BiomeEvent.GetWaterColor event) {
        if (purple(Minecraft.getMinecraft().theWorld)) event.newColor = 0x8452AF;
    }

    private static void receive(final FictionNetwork.Sky message, ClientRecipientIdentity.Audience audience) {
        final Minecraft mc = Minecraft.getMinecraft();
        final WorldClient receiving = mc.theWorld;
        mc.func_152344_a(new Runnable() {

            @Override
            public void run() {
                if (receiving == null || receiving != mc.theWorld
                    || mc.thePlayer == null
                    || message.dimension != mc.thePlayer.dimension
                    || !audience.current()) return;
                if (bound != receiving) {
                    reset();
                    bound = receiving;
                }
                if (bearer != mc.thePlayer) {
                    flashUntil = 0;
                    markedAt = -1;
                    hits = 0;
                }
                if (message.phase == FictionNetwork.MARKS) {
                    if (message.serial < markedAt) return;
                    bearer = mc.thePlayer;
                    markedAt = message.serial;
                    hits = message.hits < CourtClock.LIMIT ? message.hits : 0;
                    if (message.hits == CourtClock.LIMIT) flashUntil = System.currentTimeMillis() + 310;
                    return;
                }
                if (message.serial < serial) return;
                boolean wasPurple = purple(receiving), wasRestored = restored(receiving);
                phase = message.phase;
                if (message.serial >= markedAt) {
                    bearer = mc.thePlayer;
                    heartbeat = true;
                    hits = phase == 3 ? message.hits : 0;
                    markedAt = message.serial;
                    if (phase != 3) flashUntil = 0;
                }
                serial = message.serial;
                expires = System.currentTimeMillis() + 3000;
                boolean nowPurple = purple(receiving);
                if ((wasPurple != nowPurple || tinted != nowPurple || !wasRestored && phase == 4)
                    && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
                tinted = nowPurple;
            }
        });
    }

    @cpw.mods.fml.common.eventhandler.SubscribeEvent
    public void tick(cpw.mods.fml.common.gameevent.TickEvent.ClientTickEvent event) {
        if (event.phase != cpw.mods.fml.common.gameevent.TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (bound != mc.theWorld) reset();
        if (bearer != mc.thePlayer || bearer != null && !bearer.isEntityAlive()) {
            hits = 0;
            if (bearer != mc.thePlayer) {
                bearer = null;
                flashUntil = 0;
            }
        }
        boolean current = purple(mc.theWorld);
        if (tinted != current) {
            tinted = current;
            if (mc.theWorld != null && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
        }
    }

    public static Vec3 color(World world) {
        return purple(world) ? Vec3.createVectorHelper(.48, .18, .68) : null;
    }
}
