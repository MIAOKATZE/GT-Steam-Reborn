// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity;

import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.storage.AnvilSaveHandler;

import com.miaokatze.gtsr.common.dimension.framework.GTSRWorldProviderBase;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.FictionTimeline;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** The sun rests just above the western horizon. Machines and encounters keep normal world time. */
public class WorldProviderProsperityRuins extends GTSRWorldProviderBase {

    /** Change only for an intentional world reset. Never derive this from the mod version. */
    public static final int SAVE_GENERATION = 2;

    /** The provider binds its successful registration when Forge attaches it to this world. */
    public static boolean owns(World world) {
        if (world == null || !(world.provider instanceof WorldProviderProsperityRuins provider)) return false;
        return provider.worldObj == world && provider.def != null
            && provider.def.getProviderClass() == provider.getClass()
            && provider.def.getResolvedDimId() == provider.dimensionId
            && provider.def.isMasterSwitchEnabled();
    }

    @Override
    protected void prepareDimensionSave(AnvilSaveHandler save) {
        ProsperitySave.prepare(save, dimensionId);
    }

    private static final Float DUSK = .235F;

    @Override
    protected Float fixedCelestialAngle() {
        return DUSK;
    }

    @Override
    public int getRespawnDimension(EntityPlayerMP player) {
        return FictionTimeline.confined(worldObj) ? dimensionId : super.getRespawnDimension(player);
    }

    @Override
    public ChunkCoordinates getSpawnPoint() {
        ChunkCoordinates arena = FictionTimeline.arenaSpawn(worldObj);
        return arena != null ? arena : super.getSpawnPoint();
    }

    @Override
    public ChunkCoordinates getRandomizedSpawnPoint() {
        ChunkCoordinates arena = FictionTimeline.arenaSpawn(worldObj);
        return arena != null ? arena : super.getRandomizedSpawnPoint();
    }

    /** 微暖橙雾色（锈橙暖调；S7 艺术轮可调）。 */
    private static final double FOG_R = 0.72D, FOG_G = 0.55D, FOG_B = 0.38D;
    /** 天色（同族暖调，略亮）。 */
    private static final double SKY_R = 0.78D, SKY_G = 0.62D, SKY_B = 0.45D;

    @Override
    @SideOnly(Side.CLIENT)
    public Vec3 getFogColor(float partialTicks, float renderPass) {
        if (worldObj.isRemote) {
            Vec3 cinematic = com.miaokatze.gtsr.client.lore.FictionSky.color(worldObj);
            if (cinematic != null) return cinematic;
            if (com.miaokatze.gtsr.client.lore.FictionSky.restored(worldObj))
                return new net.minecraft.world.WorldProviderSurface().getFogColor(partialTicks, renderPass);
        }
        return Vec3.createVectorHelper(FOG_R, FOG_G, FOG_B);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public Vec3 getSkyColor(Entity cameraEntity, float partialTicks) {
        if (worldObj.isRemote) {
            Vec3 cinematic = com.miaokatze.gtsr.client.lore.FictionSky.color(worldObj);
            if (cinematic != null) return cinematic;
            if (com.miaokatze.gtsr.client.lore.FictionSky.restored(worldObj))
                return worldObj.getSkyColorBody(cameraEntity, partialTicks);
        }
        return Vec3.createVectorHelper(SKY_R, SKY_G, SKY_B);
    }
}
