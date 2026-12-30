// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.remaster;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.WorldServer;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EncounterNetwork;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.TileEntitySealedChest;

/** The site remembers completed operations. Only the player holding the sample in place owns the continuous timer. */
public final class IndustrialAwakening {

    private static final String STEP = "industrialAwakening";
    private static final String[] FOUNDRY = { "west-pressure", "east-flow", "north-shift" };
    private static final int CONTACT_TICKS = 100;

    private final RemasterSite site;
    private final String id;
    private int shown = -1, contact;
    private int[] target;

    public IndustrialAwakening(RemasterSite site) {
        this.site = site;
        id = site.id();
    }

    private static boolean hive(RemasterSite site) {
        return "subsided_factory".equals(site.prefab);
    }

    static int total(RemasterSite site) {
        return hive(site) ? 2 : FOUNDRY.length;
    }

    static int remaining(RemasterSite site, NBTTagCompound state) {
        // Saves already in revival or combat must never return to dormancy after the change of objectives.
        if (state.getBoolean("mission-boss-ready") || state.getBoolean("boss-dead")
            || state.getInteger("industrialBossStage") > 0) return 0;
        int step = state.getInteger(STEP);
        return total(site) - (step >= 0 && step <= total(site) ? step : 0);
    }

    private static String console(RemasterSite site, int step) {
        if (hive(site)) return step == 0 ? "weaving-log" : null;
        return step < FOUNDRY.length ? FOUNDRY[step] : null;
    }

    static boolean advance(RemasterSite site, NBTTagCompound state, String node) {
        int step = total(site) - remaining(site, state);
        if (!node.equals(console(site, step))) return false;
        state.setInteger(STEP, step + 1);
        return true;
    }

    static void read(EntityPlayerMP player, RemasterSite site, String node) {
        RemasterData data = RemasterData.get(player.worldObj);
        NBTTagCompound state = data.state(site.id());
        if (remaining(site, state) == 0) return;
        if (advance(site, state, node)) {
            data.markDirty();
            if (remaining(site, state) == 0) TileEntitySealedChest.refresh(player.worldObj, site.id());
            player.worldObj.playSoundEffect(player.posX, player.posY, player.posZ, "random.click", 1, .7F);
        } else {
            // Any other readable station can repeat the next instruction without resetting the sequence.
            int step = total(site) - remaining(site, state);
            hint(player, site, step, target(site, step));
        }
    }

    /** Use the saved deck and authored coordinates, including the older shallow factory. */
    static int[] target(RemasterSite site, int step) {
        String node = console(site, step);
        if (node != null) {
            for (JsonObject n : RemasterRuntime.nodes(site)) if (node.equals(RemasterRuntime.string(n, "id", "")))
                return RemasterRuntime.nodePosition(null, site, n);
        } else {
            for (JsonElement e : RemasterRuntime.array(site.plan().metadata, "spawns")) {
                JsonObject spawn = e.getAsJsonObject();
                if ("boss".equals(RemasterRuntime.string(spawn, "role", "")))
                    return RemasterRuntime.nodePosition(null, site, spawn);
            }
        }
        throw new IllegalStateException(site.id() + " missing awakening target " + step);
    }

    private static void hint(EntityPlayerMP player, RemasterSite site, int step, int[] at) {
        String key = hive(site) ? "hive" : "foundry";
        player.addChatMessage(new ChatComponentTranslation("echo.wake." + key + "." + step, at[0], at[1], at[2]));
        if (step < total(site)) EncounterNetwork.guidance(player, -1, at[0] + .5, at[1] + .5, at[2] + .5);
    }

    static boolean inReach(int[] at, double x, double y, double z) {
        double dx = x - (at[0] + .5), dz = z - (at[2] + .5);
        return Math.abs(y - at[1]) <= 2 && dx * dx + dz * dz <= 16 * 16;
    }

    int contactTick(NBTTagCompound state, boolean held) {
        if (!held || !hive(site) || remaining(site, state) != 1) return contact = 0;
        if (++contact == CONTACT_TICKS) state.setInteger(STEP, total(site));
        return contact;
    }

    /** Reuse the same saved-deck target as the station hint. A teammate may have advanced the site this tick. */
    public void objective(SceneBossSignal signal) {
        if (signal.state != 0 || shown != signal.total - signal.remaining) return;
        // Returning from an unloaded boss chunk after the last console still needs the rendezvous.
        if (target == null) target = target(site, shown);
        signal.targetX = target[0];
        signal.targetY = target[1];
        signal.targetZ = target[2];
        signal.holdPercent = signal.remaining == 1 ? 100 * contact / CONTACT_TICKS : 0;
    }

    public void tick(EntityPlayerMP player) {
        if (shown == total(site)) return;
        RemasterData data = RemasterData.get(player.worldObj);
        NBTTagCompound state = data.state(id);
        int step = total(site) - remaining(site, state);
        if (shown != step) {
            if (step < total(site) || shown >= 0 && !state.getBoolean("boss-dead")) {
                target = target(site, step);
                hint(player, site, step, target);
            }
            shown = step;
        }
        if (!hive(site) || step != 1) return;
        boolean held = player.onGround && player.isSneaking()
            && !player.isRiding()
            && inReach(target, player.posX, player.posY, player.posZ);
        if (!held && contact == 0) return;
        if (!held && contact >= 20) player.addChatMessage(new ChatComponentTranslation("echo.wake.release"));
        if (contactTick(state, held) == 0) return;
        if (contact == CONTACT_TICKS) {
            data.markDirty();
            TileEntitySealedChest.refresh(player.worldObj, id);
        }
        if (contact % 10 == 0) {
            ((WorldServer) player.worldObj)
                .func_147487_a("happyVillager", player.posX, player.posY + .2, player.posZ, 8, .6, .2, .6, .02);
            player.worldObj
                .playSoundEffect(player.posX, player.posY, player.posZ, "mob.slime.small", .7F, .6F + contact / 100F);
        }
    }
}
