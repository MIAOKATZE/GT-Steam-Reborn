// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.singularity;

import java.io.IOException;
import java.io.InputStream;

import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.common.util.ForgeDirection;

import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;

/** Display-only projections. Never insert a singularity tile into the world. */
public final class IsotopeSites {

    private IsotopeSites() {}

    private static final class Site extends TileRunawaySingularity {

        final double a, b, c;
        ForgeDirection facing;

        Site(NBTTagCompound nbt) {
            a = nbt.getDouble("a");
            b = nbt.getDouble("b");
            c = nbt.getDouble("c");
            readFromNBT(nbt);
        }

        @Override
        public ForgeDirection visualFacing() {
            return facing;
        }
    }

    private static final Site[] SITES = load();

    private static Site[] load() {
        try (InputStream in = IsotopeSites.class.getResourceAsStream("/assets/gtsr/isotope/sites.nbt")) {
            var list = CompressedStreamTools.readCompressed(in)
                .getTagList("sites", 10);
            if (list.tagCount() != 7) throw new IllegalStateException("Missing isotope sites");
            Site[] sites = new Site[list.tagCount()];
            for (int i = 0; i < sites.length; i++) sites[i] = new Site(list.getCompoundTagAt(i));
            return sites;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void render(MachineVisualHost host, double x, double y, double z, float partialTick) {
        if (MinecraftForgeClient.getRenderPass() == 1) return;
        var tile = host.getBaseMetaTileEntity();
        if (tile == null || tile.getWorld() == null) return;
        int first = 2, end = SITES.length;
        if (host instanceof MTEIsotopeSource source) {
            first = source.getUpdateData() - 1;
            if (first < 0 || first > 1) return;
            end = first + 1;
        } else if (!tile.isActive()) return;
        for (int i = first; i < end; i++) {
            Site site = SITES[i];
            var renderer = TileEntityRendererDispatcher.instance.getSpecialRenderer(site);
            if (renderer == null) continue;
            double[] offset = MachineVisualSpace.transform(host.visualFacing(), site.a, site.b, site.c);
            site.facing = host.visualFacing()
                .getDirection();
            site.setWorldObj(tile.getWorld());
            try {
                renderer.renderTileEntityAt(site, x + offset[0], y + offset[1], z + offset[2], partialTick);
            } finally {
                site.setWorldObj(null);
            }
        }
    }
}
