// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.singularity;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraftforge.client.MinecraftForgeClient;
import net.minecraftforge.common.util.ForgeDirection;

import com.github.bsideup.jabel.Desugar;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.machine.MTEDecayWarehouse;
import com.miaokatze.gtsr.common.machine.MTEIsotopeSource;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualHost;
import com.miaokatze.gtsr.common.machinevisual.MachineVisualSpace;

/** Display-only projections. Never insert a singularity tile into the world. */
public final class IsotopeSites {

    private IsotopeSites() {}

    @Desugar
    private record Pending(int siteIndex, World world, ForgeDirection facing, double x, double y, double z,
        float partialTick) {}

    private static final List<Pending> QUEUED = new ArrayList<>();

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

    // Ordinary and critical variants of each source and warehouse, then the reactor projections.
    private static final int NEUTRON = 0, PROTON = 2, WAREHOUSE = 4, REACTOR = 6;
    private static final Site[] SITES = load();

    private static Site[] load() {
        try (InputStream in = IsotopeSites.class.getResourceAsStream("/assets/gtsr/isotope/sites.nbt")) {
            var list = CompressedStreamTools.readCompressed(in)
                .getTagList("sites", 10);
            if (list.tagCount() != REACTOR + 5) throw new IllegalStateException("Missing isotope sites");
            Site[] sites = new Site[list.tagCount()];
            for (int i = 0; i < sites.length; i++) sites[i] = new Site(list.getCompoundTagAt(i));
            return sites;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    public static void render(MachineVisualHost host, double x, double y, double z, float partialTick) {
        if (SingularityShaderCompat.isRenderingShadowPass()) return;
        if (MinecraftForgeClient.getRenderPass() == 1) return;
        var tile = host.getBaseMetaTileEntity();
        if (tile == null || tile.getWorld() == null) return;
        int first = REACTOR, end = SITES.length;
        if (host instanceof MTEIsotopeSource source) {
            int state = source.getUpdateData();
            if (state < 1 || state > 2) return;
            first = (source.isProton() ? PROTON : NEUTRON) + state - 1;
            end = first + 1;
        } else if (host instanceof MTEDecayWarehouse warehouse) {
            int state = warehouse.getUpdateData();
            if (state < 1 || state > 2) return;
            first = WAREHOUSE + state - 1;
            end = first + 1;
        } else if (!tile.isActive()) return;
        ForgeDirection facing = host.visualFacing()
            .getDirection();
        for (int i = first; i < end; i++) {
            Site site = SITES[i];
            double[] offset = MachineVisualSpace.transform(host.visualFacing(), site.a, site.b, site.c);
            // Defer translucent singularity drawing out of Pass 0 so Iris/Angelica shader packs
            // and vanilla scene capture render projections after opaque/translucent world geometry.
            QUEUED
                .add(new Pending(i, tile.getWorld(), facing, x + offset[0], y + offset[1], z + offset[2], partialTick));
        }
    }

    static void flushQueued() {
        if (QUEUED.isEmpty()) return;
        World activeWorld = Minecraft.getMinecraft().theWorld;
        try {
            if (activeWorld == null || SingularityShaderCompat.isRenderingShadowPass()) return;
            for (int i = 0; i < QUEUED.size(); i++) {
                Pending pending = QUEUED.get(i);
                if (pending.world != activeWorld) continue;
                Site site = SITES[pending.siteIndex];
                var renderer = TileEntityRendererDispatcher.instance.getSpecialRenderer(site);
                if (renderer == null) continue;
                site.facing = pending.facing;
                site.setWorldObj(pending.world);
                try {
                    renderer.renderTileEntityAt(site, pending.x, pending.y, pending.z, pending.partialTick);
                } finally {
                    site.setWorldObj(null);
                }
            }
        } finally {
            QUEUED.clear();
        }
    }

    static void clearQueued() {
        QUEUED.clear();
    }
}
