// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import java.util.Arrays;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.dimension.prosperity.remaster.ChestTier;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** No inventory exists while sealed: automation cannot extract a deferred roll. */
public class TileEntitySealedChest extends TileEntity {

    // Server-thread only. Only gates with a pending transition need to listen, and none retain a world.
    private static final Set<TileEntitySealedChest> WAITING = Collections.newSetFromMap(new WeakHashMap<>());
    private boolean observed, ready, currentTier;
    private String sealKind = "guards";
    private long nextResist;
    // Description only. The saved owner ledger remains the sole authority for unlocking.
    private int[] targets;

    public boolean isSealReady() {
        return ready || openingTicks >= 0;
    }

    public String getSealKind() {
        return sealKind;
    }

    public int remainingTargets() {
        return targets == null ? 0 : targets[0];
    }

    public int targetCount() {
        return targets == null ? 0 : targets[1];
    }

    public int cageMark(int index) {
        return targets != null && index >= 0 && index + 2 < targets.length ? targets[index + 2] : 0;
    }

    private int[] pendingTargets() {
        if (ready) return null;
        if (!remasterSite.isEmpty()) return RemasterRuntime.sealTargets(this);
        if (platform < 0 || encounter.startsWith("echo:")) return null;
        ForgottenLakeEncounterData data = ForgottenLakeEncounterData.get(worldObj);
        int total = data.guardCount(encounter, platform), remaining = total;
        for (int i = 0; i < total; i++) if (data.guardDead(encounter, platform, i)) remaining--;
        return new int[] { remaining, total };
    }

    private void observe() {
        if (observed || worldObj == null || worldObj.isRemote || encounter.isEmpty()) return;
        if (!currentTier) {
            int revised = remasterSite.isEmpty() ? nativeTier(tier) : RemasterRuntime.rewardTier(this);
            if (revised <= 0) return;
            tier = revised;
            currentTier = true;
            markDirty();
        }
        sealKind = !altarInstance.isEmpty() ? "altar"
            : !remasterSite.isEmpty() ? RemasterRuntime.sealKind(this)
                : clickUnlock ? (storyEvent >= 0 ? "story" : "click") : platform < 0 ? "boss" : "guards";
        ready = clickUnlock || allowed();
        targets = pendingTargets();
        observed = true;
        if (!ready) WAITING.add(this);
    }

    public static void refresh(World world, String owner) {
        if (world == null || world.isRemote || owner.isEmpty()) return;
        WAITING.removeIf(chest -> {
            if (chest.isInvalid()) return true;
            if (chest.worldObj != world || !owner.equals(chest.encounter)) return false;
            chest.ready = chest.allowed();
            int[] next = chest.pendingTargets();
            if (chest.ready || !Arrays.equals(next, chest.targets)) {
                chest.targets = next;
                world.markBlockForUpdate(chest.xCoord, chest.yCoord, chest.zCoord);
            }
            return chest.ready;
        });
    }

    @Override
    public void onChunkUnload() {
        if (worldObj != null && !worldObj.isRemote) {
            WAITING.remove(this);
            observed = false;
        }
        super.onChunkUnload();
    }

    private int tier = 1, platform = -1, openingTicks = -1;
    private String encounter = "";
    private boolean clickUnlock;
    private int storyEvent = -1;
    private String storyRelic = "";
    private String remasterSite = "", remasterNode = "";
    private String altarInstance = "";
    public NBTTagCompound remasterGeometryOrigin = new NBTTagCompound();

    public void initializeAltar(String id) {
        altarInstance = id;
        clickUnlock = false;
        initialize(1, id, -1);
        tier = 1;
    }

    public String getAltarInstance() {
        return altarInstance;
    }

    public void initializeRemaster(int t, String site, String node) {
        remasterSite = site;
        remasterNode = node;
        initialize(t, site, -1);
    }

    public boolean isRemasterNode(String site, String node) {
        return remasterSite.equals(site) && remasterNode.equals(node);
    }

    public String getRemasterSite() {
        return remasterSite;
    }

    public String getRemasterNode() {
        return remasterNode;
    }

    public int getTier() {
        return tier;
    }

    public int getPlatformId() {
        return platform;
    }

    public String getEncounterId() {
        return encounter;
    }

    public int getOpeningTicks() {
        return openingTicks;
    }

    public void initialize(int t, String id, int p) {
        encounter = id;
        platform = p;
        tier = ChestTier.clamp(t);
        if (remasterSite.isEmpty()) tier = nativeTier(tier);
        currentTier = true;
        observed = false;
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    public void initializeClickUnlock(int t, String id) {
        clickUnlock = true;
        initialize(t, id, -1);
    }

    /** The story witness is deferred together with the base tier roll until the seal has opened. */
    public void initializeStoryCache(int t, String id, int event, String relic) {
        initializeClickUnlock(t, id);
        storyEvent = event >= 8 && event <= 10 ? event : -1;
        setStoryRelic(relic);
    }

    public void setStoryRelic(String relic) {
        storyRelic = com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry.RELICS.containsKey(relic) ? relic
            : "";
        markDirty();
    }

    private boolean nativeBossReward(String id, int p) {
        return altarInstance.isEmpty() && remasterSite
            .isEmpty() && !clickUnlock && !id.isEmpty() && !id.startsWith("cache:") && p < 0;
    }

    private int nativeTier(int requested) {
        return ChestTier
            .resolveNativeTier(this, requested, nativeBossReward(encounter, platform), !clickUnlock && platform >= 0);
    }

    private boolean allowed() {
        if (!altarInstance.isEmpty())
            return com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStory.chestReady(this);
        if (!remasterSite.isEmpty())
            return com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.chestReady(this);
        if (clickUnlock) return openingTicks >= 0;
        if (encounter.isEmpty()) return false;
        if (encounter.startsWith("echo:"))
            return com.miaokatze.gtsr.common.dimension.prosperity.echo.RuinsEncounterData.get(worldObj)
                .dead(encounter, 0);
        ForgottenLakeEncounterData d = ForgottenLakeEncounterData.get(worldObj);
        return platform < 0 ? d.kingDead(encounter) : d.platformCleared(encounter, platform);
    }

    public void tryUnlockByClick() {
        if (!altarInstance.isEmpty()) return;
        if (!remasterSite.isEmpty()) return;
        if ((clickUnlock || allowed()) && openingTicks < 0) startOpening();
    }

    public void tryUnlockByClick(net.minecraft.entity.player.EntityPlayer player) {
        if (worldObj == null || worldObj.isRemote || openingTicks >= 0) return;
        observe();
        unlock(player);
        if (openingTicks < 0 && worldObj.getTotalWorldTime() >= nextResist) {
            nextResist = worldObj.getTotalWorldTime() + 16;
            worldObj.playSoundEffect(xCoord + .5, yCoord + .5, zCoord + .5, "gtsr:seal.resist", .52F, 1F);
        }
    }

    private void unlock(net.minecraft.entity.player.EntityPlayer player) {
        if (!altarInstance.isEmpty()) {
            if (com.miaokatze.gtsr.common.dimension.prosperity.altar.SpacetimeAltarStory.chestClick(player, this)
                && openingTicks < 0) startOpening();
            return;
        }
        if (remasterSite.isEmpty()) {
            tryUnlockByClick();
            if (openingTicks < 0 && !allowed()) {
                String requirement = encounter.startsWith("echo:") ? "lore.chest.requires_boss"
                    : platform < 0 ? "lore.chest.requires_king" : "lore.chest.requires_guards";
                player.addChatMessage(
                    new net.minecraft.util.ChatComponentTranslation(requirement)
                        .setChatStyle(new net.minecraft.util.ChatStyle().setBold(true)));
            }
            return;
        }
        if (com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.chestClick(player, this)
            && openingTicks < 0) startOpening();
    }

    private void startOpening() {
        openingTicks = 0;
        worldObj.playSoundEffect(xCoord + .5, yCoord + .5, zCoord + .5, "gtsr:seal.wake", .66F, 1F);
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
    }

    public void updateEntity() {
        if (!worldObj.isRemote && remasterSite.isEmpty() && remasterGeometryOrigin.hasKey("site"))
            com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.initializeNatural(this);
        if (worldObj.isRemote) {
            if (openingTicks >= 0 && openingTicks < 60) {
                openingTicks++;
                double angle = openingTicks * .65;
                worldObj.spawnParticle(
                    "enchantmenttable",
                    xCoord + .5 + Math.cos(angle) * .6,
                    yCoord + .7,
                    zCoord + .5 + Math.sin(angle) * .6,
                    0,
                    .02,
                    0);
            }
            return;
        }
        if (!observed) observe();
        // Clearing a fight unlocks the seal; opening still starts only with a player's right click.
        if (openingTicks < 0) return;
        if (++openingTicks < 60) {
            markDirty();
            if (openingTicks % 5 == 0) worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            return;
        }
        if (worldObj.getBlock(xCoord, yCoord, zCoord) != ForgottenLakeEncounterRegistry.sealedChest) return;
        if (!altarInstance.isEmpty() && !allowed()) {
            openingTicks = -1;
            markDirty();
            worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
            return;
        }
        if (!remasterSite.isEmpty()) {
            if (!allowed()) {
                openingTicks = -1;
                markDirty();
                worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
                return;
            }
            com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime.completeChest(this);
            return;
        }
        net.minecraft.item.Item relic = com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry.RELICS
            .get(storyRelic);
        ItemStack witness = relic == null ? null : new ItemStack(relic);
        if (witness != null && storyEvent >= 8 && storyEvent <= 10) {
            NBTTagCompound proof = new NBTTagCompound();
            proof.setInteger("gtsr.storyCache", storyEvent);
            proof.setString("gtsr.storyOrigin", encounter);
            witness.setTagCompound(proof);
        }
        SealedChestLoot.Prepared reward;
        try {
            reward = SealedChestLoot.prepare(this, witness);
        } catch (RuntimeException failure) {
            cancelRewardOpening(failure);
            return;
        }
        worldObj.playSoundEffect(xCoord + .5, yCoord + .5, zCoord + .5, "random.levelup", .65F, .8F);
        if (worldObj
            .setBlock(xCoord, yCoord, zCoord, ForgottenLakeEncounterRegistry.unsealedChest, getBlockMetadata(), 3)) {
            TileEntity t = worldObj.getTileEntity(xCoord, yCoord, zCoord);
            if (t instanceof TileEntityUnsealedChest) {
                TileEntityUnsealedChest chest = (TileEntityUnsealedChest) t;
                chest.setStoryOrigin(encounter, storyEvent);
                SealedChestLoot.apply(chest, reward);
                chest.markDirty();
            }
        }
    }

    /** Keep ownership and the sealed block intact; a later player click can retry after supply is restored. */
    public void cancelRewardOpening(RuntimeException failure) {
        openingTicks = -1;
        markDirty();
        worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
        com.miaokatze.gtsr.main.GTSteamReborn.LOG.warn(
            "Unable to prepare sealed chest reward at {},{},{}; seal retained: {}",
            xCoord,
            yCoord,
            zCoord,
            failure.toString());
    }

    public void readFromNBT(NBTTagCompound n) {
        super.readFromNBT(n);
        observed = false;
        currentTier = n.getBoolean("gradedSeal");
        tier = n.hasKey("tier") ? Math.max(1, Math.min(5, n.getInteger("tier"))) : 1;
        platform = n.hasKey("platform") ? n.getInteger("platform") : -1;
        encounter = n.getString("encounter");
        clickUnlock = n.getBoolean("clickUnlock");
        storyEvent = n.hasKey("storyEvent") ? n.getInteger("storyEvent") : -1;
        storyRelic = n.getString("storyRelic");
        altarInstance = n.getString("altarInstance");
        openingTicks = n.hasKey("opening") ? n.getInteger("opening") : -1;
        remasterSite = n.getString("remasterSite");
        remasterNode = n.getString("remasterNode");
        remasterGeometryOrigin = n.getCompoundTag("gtsr.remasterGeometryOrigin");
    }

    public void writeToNBT(NBTTagCompound n) {
        super.writeToNBT(n);
        n.setBoolean("gradedSeal", currentTier);
        n.setInteger("tier", tier);
        n.setInteger("platform", platform);
        n.setString("encounter", encounter);
        n.setBoolean("clickUnlock", clickUnlock);
        n.setInteger("storyEvent", storyEvent);
        n.setString("storyRelic", storyRelic);
        n.setString("altarInstance", altarInstance);
        n.setInteger("opening", openingTicks);
        n.setString("remasterSite", remasterSite);
        n.setString("remasterNode", remasterNode);
        n.setTag("gtsr.remasterGeometryOrigin", remasterGeometryOrigin);
    }

    public Packet getDescriptionPacket() {
        NBTTagCompound n = new NBTTagCompound();
        observe();
        n.setInteger("tier", tier);
        n.setInteger("opening", openingTicks);
        n.setBoolean("ready", isSealReady());
        n.setString("kind", sealKind);
        if (targets != null) n.setIntArray("targets", targets);
        return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 1, n);
    }

    public void onDataPacket(NetworkManager n, S35PacketUpdateTileEntity p) {
        NBTTagCompound tag = p.func_148857_g();
        tier = ChestTier.clamp(tag.getInteger("tier"));
        openingTicks = tag.getInteger("opening");
        ready = tag.getBoolean("ready");
        sealKind = tag.getString("kind");
        int[] next = tag.getIntArray("targets");
        targets = next.length == 2 || next.length == 6 ? next : null;
    }
}
