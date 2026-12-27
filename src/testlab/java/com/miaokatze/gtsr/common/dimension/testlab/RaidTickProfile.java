// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.locks.LockSupport;

import net.minecraft.world.WorldServer;

/** Diagnostic runs only. Sample the dedicated tick thread, never the client or a normal acceptance run. */
final class RaidTickProfile implements Runnable {

    private final Thread server = Thread.currentThread();
    private final Map<String, Integer> top = new HashMap<>(), inside = new HashMap<>();
    private volatile boolean done;
    volatile boolean ticking;
    private int samples;

    RaidTickProfile(Map<String, Object> out, WorldServer world) {
        census(out, "start", world);
        Thread t = new Thread(this, "GTSR TestLab tick samples");
        t.setDaemon(true);
        t.start();
    }

    private static void census(Map<String, Object> out, String prefix, WorldServer world) {
        Map<String, Integer> living = new HashMap<>(), tiles = new HashMap<>();
        for (Object e : world.loadedEntityList) living.merge(
            e.getClass()
                .getName(),
            1,
            Integer::sum);
        for (Object e : world.loadedTileEntityList) tiles.merge(
            e.getClass()
                .getName(),
            1,
            Integer::sum);
        out.put(prefix + "Entities", living);
        out.put(prefix + "Tiles", tiles);
        // Read only the current queue on the server thread. Never ask the world to load a missing chunk.
        java.util.Collection<?> updates = cpw.mods.fml.relauncher.ReflectionHelper
            .getPrivateValue(WorldServer.class, world, "pendingTickListEntriesTreeSet", "field_73065_O");
        Map<String, Integer> byBlock = new HashMap<>(), levels = new HashMap<>(), heights = new HashMap<>();
        Map<String, Integer> byChunk = new HashMap<>();
        long now = world.getTotalWorldTime();
        int scanned = 0, stride = Math.max(1, updates.size() / 640);
        for (Object q : updates) {
            if (!(q instanceof net.minecraft.world.NextTickListEntry item)) continue;
            net.minecraft.block.Block type = item.func_151351_a();
            String name = net.minecraft.block.Block.blockRegistry.getNameForObject(type);
            byBlock.merge(String.valueOf(name), 1, Integer::sum);
            if (!(type instanceof net.minecraftforge.fluids.BlockFluidClassic liquid)) continue;
            int x = item.xCoord, y = item.yCoord, z = item.zCoord;
            byChunk.merge((x >> 4) + "," + (z >> 4), 1, Integer::sum);
            heights.merge(Integer.toString(y), 1, Integer::sum);
            if (++scanned % stride != 0) continue;
            if (!world.blockExists(x, y, z)) {
                levels.merge("unloaded", 1, Integer::sum);
                continue;
            }
            String ring = world.checkChunksExist(x - 6, y, z - 6, x + 6, y, z + 6) ? "full" : "edge";
            if (!world.checkChunksExist(x - 1, y - 1, z - 1, x + 1, y, z + 1)) ring = "border";
            if (world.getBlock(x, y, z) != type) {
                levels.merge("gone", 1, Integer::sum);
                continue;
            }
            int openings = 0, solid = 0, same = 0;
            for (int j = 0; j < 5; ++j) {
                int a = x + (j == 1 ? 1 : j == 2 ? -1 : 0), b = y - (j == 0 ? 1 : 0),
                    c = z + (j == 3 ? 1 : j == 4 ? -1 : 0);
                if (!world.blockExists(a, b, c)) continue;
                if (world.getBlock(a, b, c) == type) ++same;
                else if (liquid.canDisplace(world, a, b, c)) ++openings;
                else solid++;
            }
            levels.merge(
                ring + ":"
                    + (item.scheduledTime < now ? "late" : "due")
                    + ":"
                    + world.getBlockMetadata(x, y, z)
                    + ":"
                    + openings
                    + ":"
                    + same
                    + ":"
                    + solid,
                1,
                Integer::sum);
        }
        out.put(prefix + "Pending", updates.size());
        out.put(prefix + "Blocks", summary(byBlock));
        out.put(prefix + "Heights", summary(heights));
        out.put(prefix + "ByChunk", summary(byChunk));
        out.put(prefix + "Levels", summary(levels));
    }

    public void run() {
        // Cap the lifetime even if this particular test aborts. No world state crosses the thread boundary.
        for (int i = 0; i < 12000 && !done && server.isAlive(); i++) {
            LockSupport.parkNanos(4800000L);
            if (ticking) record(server.getStackTrace());
        }
    }

    private synchronized void record(StackTraceElement[] stack) {
        if (done || !ticking || stack.length == 0) return;
        ++samples;
        String last = "";
        boolean local = false;
        for (int i = 0; i < stack.length; i++) {
            String owner = stack[i].getClassName();
            String key = owner + "." + stack[i].getMethodName();
            if (i == 0) top.merge(key + ":" + stack[i].getLineNumber(), 1, Integer::sum);
            if (!local && owner.startsWith("com.miaokatze.gtsr.")) {
                inside.merge("GTSR " + key, 1, Integer::sum);
                local = true;
            }
            if (i < 16 && !key.equals(last)) inside.merge(key, 1, Integer::sum);
            last = key;
        }
        if (local) inside.merge("GTSR", 1, Integer::sum);
    }

    private static Map<String, Integer> summary(Map<String, Integer> counts) {
        Map<String, Integer> table = new LinkedHashMap<>();
        counts.entrySet()
            .stream()
            .sorted(
                Map.Entry.<String, Integer>comparingByValue()
                    .reversed())
            .limit(36)
            .forEach(e -> table.put(e.getKey(), e.getValue()));
        return table;
    }

    synchronized void finish(Map<String, Object> out, WorldServer world) {
        done = true;
        out.put("tickSamples", samples);
        out.put("samplesLocal", inside.getOrDefault("GTSR", 0));
        out.put("top", summary(top));
        out.put("inside", summary(inside));
        census(out, "end", world);
    }
}
