// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.lore;

import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterData;

/** Permanent archival evidence and the one live encounter in this dimension are independent. */
public final class FictionTimeline extends WorldSavedData {

    private static final String KEY = "gtsr.fictionDemonstration";
    private boolean worldCompleted;
    FictionBattle battle;
    boolean legacyPending;

    public com.miaokatze.gtsr.common.dimension.prosperity.encounter.SceneBossSignal finalScene(
        net.minecraft.entity.player.EntityPlayerMP player) {
        return battle == null ? null : battle.snapshot(player);
    }

    public boolean fighting() {
        return battle != null;
    }

    /** An override for this provider only. Never change vanilla's shared overworld WorldInfo. */
    public static net.minecraft.util.ChunkCoordinates arenaSpawn(World world) {
        if (world == null || world.isRemote
            || world.perWorldStorage == null
            || !(world.provider instanceof com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins))
            return null;
        FictionBattle active = get(world).battle;
        return active == null ? null : active.spawnPoint();
    }

    public static boolean confined(World world) {
        return world != null && !world.isRemote
            && world.perWorldStorage != null
            && world.provider instanceof com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins
            && get(world).fighting();
    }

    public static void recordStrike(com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho echo) {
        if (confined(echo.worldObj)) get(echo.worldObj).battle.recordStrike(echo);
    }

    void finish() {
        battle = null;
        worldCompleted = true;
        markDirty();
    }

    public final Map<String, NBTTagCompound> sites = new LinkedHashMap<>();

    public FictionTimeline() {
        super(KEY);
    }

    public FictionTimeline(String key) {
        super(key);
    }

    public static FictionTimeline get(World world) {
        FictionTimeline data = (FictionTimeline) world.perWorldStorage.loadData(FictionTimeline.class, KEY);
        if (data == null) {
            data = new FictionTimeline();
            world.perWorldStorage.setData(KEY, data);
        }
        return data;
    }

    public boolean blue() {
        return worldCompleted();
    }

    /** A site can remember a finished presentation from before the battle or pedestal flags existed. */
    public boolean completedAt(RemasterData data, String site) {
        NBTTagCompound record = sites.get(site);
        return (record != null && record.getBoolean("complete")) || data.flag(site, "pedestalsReleased");
    }

    /** Live stability for the sky and air intakes. Starting any battle suspends it, never the archive. */
    public boolean worldCompleted() {
        return !fighting() && worldCompleted;
    }

    @Override
    public void readFromNBT(NBTTagCompound tag) {
        worldCompleted = tag.getBoolean("worldCompleted");
        legacyPending = false;
        battle = tag.hasKey("battle", 10) ? FictionBattle.load(tag.getCompoundTag("battle")) : null;
        sites.clear();
        NBTTagList list = tag.getTagList("sites", 10);
        for (int i = 0; i < list.tagCount(); i++) {
            NBTTagCompound site = list.getCompoundTagAt(i);
            String id = site.getString("id");
            if (!id.isEmpty()) {
                int elapsed = Math.max(0, Math.min(440, site.getInteger("elapsed")));
                site.setInteger("elapsed", elapsed);
                if (elapsed >= 440 && !site.getBoolean("combat")) site.setBoolean("complete", true);
                if (site.getBoolean("complete")) worldCompleted = true;
                else if (!site.getBoolean("combat")) legacyPending = true;
                sites.put(id, site);
            }
        }
        legacyPending &= !worldCompleted && battle == null;
    }

    @Override
    public void writeToNBT(NBTTagCompound tag) {
        if (battle != null) tag.setTag("battle", battle.save());
        else tag.removeTag("battle");
        tag.setBoolean("worldCompleted", worldCompleted);
        NBTTagList list = new NBTTagList();
        for (NBTTagCompound site : sites.values()) list.appendTag(site.copy());
        tag.setTag("sites", list);
    }
}
