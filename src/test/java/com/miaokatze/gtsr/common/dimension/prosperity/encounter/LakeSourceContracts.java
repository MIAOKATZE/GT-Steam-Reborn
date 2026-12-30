// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.encounter;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.world.World;
import net.minecraft.world.WorldProviderSurface;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;

import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.common.blocks.BlockAbyssalFluid;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;

/** Check every combination of water, openings and stone around a source against Forge's actual flow code. */
final class LakeSourceContracts extends BaseSparseWorld {

    private BlockAbyssalFluid water;
    private int cells, metadata, calls, writes;
    private boolean loaded;

    static void verify() throws Exception {
        Fluid f = new Fluid("gtsr_court_lake_contract");
        FluidRegistry.registerFluid(f);
        BlockAbyssalFluid fluid = new BlockAbyssalFluid(f);
        LakeSourceContracts sample = allocate(LakeSourceContracts.class);
        set(World.class, sample, "provider", allocate(WorldProviderProsperityRuins.class));
        LakeSourceContracts control = allocate(LakeSourceContracts.class);
        set(World.class, control, "provider", new WorldProviderSurface());
        sample.water = control.water = fluid;
        for (int state = 0; state < 243; state++) {
            control.run(state, 0, true);
            sample.run(state, 0, true);
            check(control.writes == sample.writes, "same Forge flow destinations " + state);
            check(control.calls == 1 && (sample.calls == 0) == (state == 0), "only the sealed lake source sleeps");
        }
        sample.run(0, 0, false);
        check(sample.calls == 1, "the incomplete edge keeps the original tick and its retry");
        sample.run(0, 2, true);
        check(sample.calls == 1, "moving water re-evaluates its level");
        sample.run(0, 0, true);
        check(sample.calls == 0, "restored column settles");
        sample.run(1, 0, true);
        check(sample.calls == 1 && sample.writes == 1, "opening below restarts the waterfall");
    }

    private void run(int code, int meta, boolean ready) {
        cells = code;
        loaded = ready;
        metadata = meta;
        calls = writes = 0;
        water.updateTick(this, 0, 64, 0, null);
    }

    @Override
    public boolean checkChunksExist(int x, int y, int z, int x1, int y1, int z1) {
        return loaded;
    }

    private int slot(int x, int y, int z) {
        if (Math.abs(x) + Math.abs(z) + Math.abs(y - 64) != 1) return -1;
        return y < 64 ? 0 : y > 64 ? -1 : x < 0 ? 1 : x > 0 ? 2 : z < 0 ? 3 : 4;
    }

    @Override
    public Block getBlock(int x, int y, int z) {
        if (x == 0 && z == 0 && (y == 64 || y == 65)) return water;
        int i = slot(x, y, z);
        if (i < 0) return Blocks.stone;
        int value = cells;
        while (i-- > 0) value /= 3;
        return value % 3 == 0 ? water : value % 3 == 1 ? Blocks.air : Blocks.stone;
    }

    @Override
    public int getBlockMetadata(int x, int y, int z) {
        return x == 0 && y == 64 && z == 0 ? metadata : 0;
    }

    @Override
    public boolean setBlock(int x, int y, int z, Block b, int meta, int flags) {
        check(b == water && slot(x, y, z) >= 0 && meta == 1, "valid source outflow");
        writes |= 1 << slot(x, y, z);
        return true;
    }

    @Override
    public boolean setBlockMetadataWithNotify(int x, int y, int z, int meta, int flags) {
        calls++;
        return meta != metadata;
    }

    @Override
    public void notifyBlocksOfNeighborChange(int x, int y, int z, Block block) {}
}
