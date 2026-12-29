// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.client.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.lang.reflect.Proxy;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.world.IBlockAccess;

/** Exact delegate results, coordinate keys and render/world scope; no GL or game instance. */
public final class MachineVisualRenderAccessContracts {

    private static void movingSurfaces() {
        Block solid = new Block(Material.iron) {};
        Block glass = new Block(Material.glass) {

            @Override
            public boolean isOpaqueCube() {
                return false;
            }
        };
        int[] sky = { 128 << 16 }, lamp = { 96 };
        Block[] side = { glass };
        IBlockAccess world = (IBlockAccess) Proxy.newProxyInstance(
            IBlockAccess.class.getClassLoader(),
            new Class<?>[] { IBlockAccess.class },
            (proxy, method, point) -> {
                int x = (int) point[0], y = (int) point[1], z = (int) point[2];
                if (method.getName()
                    .equals("getBlock")) return x == -1 ? side[0] : solid;
                if (x == 1 && y == 0 && z == 0) return lamp[0];
                if (x == 0 && y == 1 && z == 0) return sky[0];
                return 0;
            });
        MachineVisualRenderAccess access = new MachineVisualRenderAccess();
        access.begin(world);
        access.movingBlock(0, 0, 0);
        int exposed = sky[0] | lamp[0];
        check(access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == exposed, "solid rotor palette samples its shell");
        check(access.getLightBrightnessForSkyBlocks(0, 0, -1, 0) == exposed, "uncovered compressor face");
        check(access.getLightBrightnessForSkyBlocks(1, 0, 0, 0) == lamp[0], "native lit face");
        check(access.getLightBrightnessForSkyBlocks(-1, 0, 0, 0) == 0, "dark glass stays dark");
        check(access.getLightBrightnessForSkyBlocks(0, 1, 1, 0) == 0, "AO diagonal stays native");
        access.movingBlock(0, 0, -2);
        check(access.getLightBrightnessForSkyBlocks(0, 0, -1, 0) == 0, "shared sample has no borrowed light");
        access.end();
        check(!access.changed(world), "unchanged raw samples");
        side[0] = solid;
        check(access.changed(world), "dark glass replaced by solid changes fallback with identical raw light");
        access.begin(world);
        access.movingBlock(0, 0, 0);
        check(access.getLightBrightnessForSkyBlocks(-1, 0, 0, 0) == exposed, "replacement face borrows shell light");
        access.end();
        check(!access.changed(world), "stable solid keeps the capture");
        side[0] = glass;
        check(access.changed(world), "solid replaced by dark glass invalidates the borrowed light");
        side[0] = solid;
        sky[0] = lamp[0] = 0;
        check(access.changed(world), "removing neighbouring light invalidates the capture");
        access.begin(world);
        access.movingBlock(0, 0, 0);
        check(access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == 0, "sealed dark rotor never glows");
        access.end();
    }

    public static void main(String[] args) throws Exception {
        movingSurfaces();
        int[] calls = { 0 }, light = { 0 }, metadata = { 1 };
        IBlockAccess world = (IBlockAccess) Proxy.newProxyInstance(
            IBlockAccess.class.getClassLoader(),
            new Class<?>[] { IBlockAccess.class },
            (proxy, method, values) -> {
                switch (method.getName()) {
                    case "getLightBrightnessForSkyBlocks":
                        calls[0]++;
                        return light[0];
                    case "getBlockMetadata":
                        return metadata[0];
                    case "getHeight":
                        return 256;
                    case "isAirBlock":
                        return true;
                    default:
                        return null;
                }
            });
        MachineVisualRenderAccess access = new MachineVisualRenderAccess();
        check(access.begin(world), "first invocation owns scope");
        check(access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == 0, "zero native light preserved");
        check(access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == 0 && calls[0] == 1, "zero cached");
        light[0] = 15728880;
        check(
            access.getLightBrightnessForSkyBlocks(0, 0, 0, 15) == light[0] && calls[0] == 2,
            "minimum block light participates in key");
        for (int[] point : new int[][] { { -1, 0, 0 }, { 0, -1, 0 }, { 0, 0, -1 }, { -33554432, -2048, -33554432 },
            { 33554431, 2047, 33554431 } }) {
            int before = calls[0];
            check(
                access.getLightBrightnessForSkyBlocks(point[0], point[1], point[2], 0) == light[0],
                "signed native result");
            access.getLightBrightnessForSkyBlocks(point[0], point[1], point[2], 0);
            check(calls[0] == before + 1, "signed/boundary key distinct and cached");
        }
        for (int[] point : new int[][] { { 33554432, 0, 0, 0 }, { -33554433, 0, 0, 0 }, { 0, 2048, 0, 0 },
            { 0, -2049, 0, 0 }, { 0, 0, 33554432, 0 }, { 0, 0, 0, 16 }, { 0, 0, 0, -1 } }) {
            int before = calls[0];
            access.getLightBrightnessForSkyBlocks(point[0], point[1], point[2], point[3]);
            access.getLightBrightnessForSkyBlocks(point[0], point[1], point[2], point[3]);
            check(calls[0] == before + 2, "out-of-range coordinates/light delegate without collisions");
        }
        check(!access.begin(world), "nested invocation uses caller fallback without replacing outer scope");
        check(access.getBlockMetadata(0, 0, 0) == 1, "metadata delegates");
        metadata[0] = 7;
        check(access.getBlockMetadata(0, 0, 0) == 7, "metadata remains uncached");
        check(access.isAirBlock(0, 0, 0) && access.getHeight() == 256, "other accessors delegate");
        access.end();
        check(access.begin(world), "next render starts a fresh scope");
        check(
            access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == light[0],
            "same-world light change visible next render");
        access.end();
        IBlockAccess replacement = (IBlockAccess) Proxy.newProxyInstance(
            IBlockAccess.class.getClassLoader(),
            new Class<?>[] { IBlockAccess.class },
            (proxy, method, values) -> method.getName()
                .equals("getLightBrightnessForSkyBlocks") ? 123 : null);
        access.begin(replacement);
        check(
            access.getLightBrightnessForSkyBlocks(0, 0, 0, 0) == 123,
            "world replacement never reuses previous light");
        access.end();
        java.lang.reflect.Field source = com.miaokatze.gtsr.ContractSupport
            .field(MachineVisualRenderAccess.class, "source");
        check(source.get(access) == null, "render exit releases world reference");
        System.out.println("PASS MachineVisualRenderAccess contracts: " + checks());
    }
}
