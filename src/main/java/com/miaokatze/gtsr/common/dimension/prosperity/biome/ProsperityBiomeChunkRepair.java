// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.biome;

import java.util.List;

import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;
import net.minecraft.world.chunk.Chunk;
import net.minecraftforge.event.world.ChunkEvent;

import com.miaokatze.gtsr.common.dimension.framework.BiomePlaneAccess;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.common.dimension.prosperity.river.GTSRVoronoiRiverField;
import com.miaokatze.gtsr.compat.GalaxySpaceBiomeSlots;
import com.miaokatze.gtsr.main.GTSteamReborn;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;

/**
 * Self-healing chunk biome repair for Prosperity Ruins (dim78) on {@link ChunkEvent.Load} (Issue #196).
 * <p>
 * Existing saves created before {@link ProsperityBiomes#init} was deferred to {@code postInit} may
 * contain dry-riverbed columns persisted with a foreign biome ID (such as slot 199, occupied by
 * GT++ Toxic Everglades). On server-side chunk load in dim78:
 * <ol>
 * <li><b>Zero-alloc fast path</b>: scans the 256-entry chunk biome plane via {@link BiomePlaneAccess}.
 * If every entry is already an allocated Prosperity biome ID, returns immediately.</li>
 * <li><b>Repair path</b>: only when a foreign ID is present, overwrites columns satisfying
 * {@code !isSanzuColumn && isDryRiverColumn} with {@code WITHERED_RIVERBED} via
 * {@link BiomePlaneAccess#writeColumn} and marks {@code chunk.isModified = true}.</li>
 * </ol>
 */
public final class ProsperityBiomeChunkRepair {

    private final int prosperityDimId;
    private final boolean[] validLookup;
    private final boolean[] repairableLookup;
    private final BiomeGenBase witheredBiome;
    private final int witheredId;

    public ProsperityBiomeChunkRepair(int prosperityDimId) {
        this.prosperityDimId = prosperityDimId;
        final GTSRBiomeAuthority authority = GTSRBiomeAuthority.forDimKey(GTSRBiomeAuthority.DIM_KEY_PROSPERITY);
        final List<BiomeId> keys = authority.rosterKeys();
        final int[] allocatedIds = new int[keys.size()];
        int count = 0;
        for (int i = 0; i < keys.size(); i++) {
            final int id = authority.actualIdOf(keys.get(i));
            if (id >= 0) {
                allocatedIds[count++] = id;
            }
        }
        final int[] trimmed = new int[count];
        System.arraycopy(allocatedIds, 0, trimmed, 0, count);
        this.validLookup = ProsperityBiomeRepairPolicy.buildValidLookup(trimmed);
        this.witheredBiome = authority.biomeOf(BiomeId.WITHERED_RIVERBED);
        this.witheredId = authority.actualIdOf(BiomeId.WITHERED_RIVERBED);
        this.repairableLookup = ProsperityBiomeRepairPolicy.buildRepairableLookup(
            this.validLookup,
            this.witheredId,
            authority.preferredIdOf(BiomeId.WITHERED_RIVERBED),
            GalaxySpaceBiomeSlots.SPACE);
    }

    @SubscribeEvent
    public void onChunkLoad(ChunkEvent.Load event) {
        if (event == null || this.witheredBiome == null
            || this.witheredId < 0
            || this.validLookup.length == 0
            || this.repairableLookup.length == 0) {
            return;
        }
        final World world = event.world;
        if (!WorldProviderProsperityRuins.owns(world) || world.isRemote
            || world.provider.dimensionId != this.prosperityDimId) {
            return;
        }
        final Chunk chunk = event.getChunk();
        if (chunk == null) {
            return;
        }
        final boolean shortPlane = BiomePlaneAccess.useShortPlane(chunk);
        final short[] shorts = shortPlane ? BiomePlaneAccess.readShortPlane(chunk) : null;
        final byte[] bytes = shortPlane ? null : BiomePlaneAccess.readBytePlane(chunk);
        if (shortPlane) {
            if (!ProsperityBiomeRepairPolicy.hasRepairableConflictBiome(shorts, this.repairableLookup)) {
                return;
            }
        } else {
            if (!ProsperityBiomeRepairPolicy.hasRepairableConflictBiome(bytes, this.repairableLookup)) {
                return;
            }
        }
        final long seed = world.getSeed();
        final int baseX = chunk.xPosition << 4;
        final int baseZ = chunk.zPosition << 4;
        int repaired = 0;
        for (int lz = 0; lz < 16; lz++) {
            final int row = lz << 4;
            final int wz = baseZ + lz;
            for (int lx = 0; lx < 16; lx++) {
                final int index = row | lx;
                final int storedId = shortPlane ? (shorts[index] & 0xFFFF) : (bytes[index] & 0xFF);
                if (storedId == this.witheredId
                    || ProsperityBiomeRepairPolicy.isValidProsperityId(storedId, this.validLookup)
                    || !ProsperityBiomeRepairPolicy.isRepairableConflictId(storedId, this.repairableLookup)) {
                    continue;
                }
                final int wx = baseX + lx;
                if (!GTSRVoronoiRiverField.isSanzuColumn(seed, wx, wz)
                    && GTSRVoronoiRiverField.isDryRiverColumn(seed, wx, wz)) {
                    if (BiomePlaneAccess.writeColumn(chunk, lx, lz, this.witheredBiome)) {
                        repaired++;
                    }
                }
            }
        }
        if (repaired > 0) {
            chunk.isModified = true;
            GTSteamReborn.LOG.debug(
                "[GTSR] repaired {} foreign dry-river biome columns in Prosperity chunk ({}, {}) -> WITHERED_RIVERBED({})",
                repaired,
                chunk.xPosition,
                chunk.zPosition,
                this.witheredId);
        }
    }
}
