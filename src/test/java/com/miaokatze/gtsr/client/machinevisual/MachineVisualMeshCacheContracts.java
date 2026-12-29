// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.
package com.miaokatze.gtsr.client.machinevisual;

import static com.miaokatze.gtsr.ContractSupport.check;
import static com.miaokatze.gtsr.ContractSupport.checks;

import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.world.IBlockAccess;

/** Exercises VBO ownership and resampling policy without creating a GL context. */
public final class MachineVisualMeshCacheContracts {

    private static final class Driver implements MachineVisualMeshCache.Driver {

        int compiles, draws, deletes;
        boolean unavailable, failDelete, empty;
        int budget = Integer.MAX_VALUE;

        public boolean tryBuild() {
            if (budget == 0) return false;
            budget--;
            return true;
        }

        final Set<Integer> live = new HashSet<>();

        public Object compile(Runnable commands) {
            if (unavailable) throw new IllegalStateException("no native allocation");
            commands.run();
            if (empty) return null;
            int id = ++compiles;
            live.add(id);
            return id;
        }

        public void draw(Object list) {
            check(live.contains(list), "only live published lists replay");
            draws++;
        }

        public void delete(Object list) {
            check(live.remove(list), "each list released once");
            deletes++;
            if (failDelete) throw new IllegalStateException("driver cleanup failure");
        }
    }

    private static boolean draw(MachineVisualMeshCache cache, int group, long rev, Runnable commands) {
        MachineVisualMeshCache.Result result = cache.prepare(group, rev, null, ignored -> commands.run());
        check(cache.replay(group, rev), "successful capture must also submit");
        return result == MachineVisualMeshCache.Result.HIT;
    }

    private static void coldQueue() {
        Driver driver = new Driver();
        MachineVisualMeshCache cache = new MachineVisualMeshCache(driver);
        Consumer<MachineVisualRenderAccess> sample = ignored -> {};
        cache.begin(0, 1);
        for (int quota : new int[] { 0, 1, 4 }) {
            driver.budget = quota;
            for (int group = 0; group < 5; group++) {
                MachineVisualMeshCache.Result result = cache.prepare(group, 1, null, sample);
                boolean available = group < driver.compiles;
                check(available == (result != MachineVisualMeshCache.Result.DEFERRED), "deferral is not a build");
                check(cache.ready(0, group, 1) == available && !cache.ready(1, group, 1), "layer ownership");
            }
            check(driver.budget == 0 && driver.draws == 0, "preparation never draws or spends twice");
        }
        check(driver.compiles == 5 && cache.replay(2, 1), "all five become available");
        check(cache.prepare(2, 2, null, sample) == MachineVisualMeshCache.Result.DEFERRED, "stale cold miss");
        check(!cache.replay(2, 1) && !cache.replay(2, 2), "no stale replay or fake draw");
        driver.empty = true;
        driver.budget = 1;
        check(cache.prepare(2, 2, null, sample) == MachineVisualMeshCache.Result.EMPTY, "empty layer");
        check(!cache.ready(0, 2, 2) && driver.draws == 1, "empty cannot mask terrain");
        cache.clear();
    }

    private static void localLight() {
        int[] level = { 0 }, calls = { 0 };
        IBlockAccess world = (IBlockAccess) Proxy.newProxyInstance(
            IBlockAccess.class.getClassLoader(),
            new Class<?>[] { IBlockAccess.class },
            (proxy, method, point) -> {
                calls[0]++;
                check((int) point[0] == -17 && (int) point[1] == 63 && (int) point[2] == -9, "signed light point");
                return level[0];
            });
        Driver driver = new Driver();
        MachineVisualMeshCache cache = new MachineVisualMeshCache(driver);
        Consumer<MachineVisualRenderAccess> sample = light -> light.getLightBrightnessForSkyBlocks(-17, 63, -9, 0);
        for (int pass = 0; pass < 2; pass++) {
            cache.begin(pass, 1);
            cache.prepare(1, 0, world, sample);
        }
        cache.begin(0, 1);
        cache.lightChanged(1);
        for (int frame = 0; frame < 400; frame++) check(!cache.needsCapture(1, 0), "no unrelated refresh");
        check(calls[0] == 2, "steady motion never samples the world");
        cache.lightChanged(2);
        cache.lightChanged(2);
        check(cache.prepare(1, 0, world, sample) == MachineVisualMeshCache.Result.HIT, "unchanged section upload");
        check(calls[0] == 3 && !cache.needsCapture(1, 0), "coalesced light check");
        level[0] = 112;
        cache.lightChanged(2);
        driver.budget = 0;
        check(cache.prepare(1, 0, world, sample) == MachineVisualMeshCache.Result.DEFERRED, "refresh respects budget");
        check(cache.replay(1, 0) && cache.needsCapture(1, 0), "old geometry remains until replacement");
        driver.budget = 2;
        for (int pass = 0; pass < 2; pass++) {
            cache.begin(pass, 1);
            check(cache.prepare(1, 0, world, sample) == MachineVisualMeshCache.Result.BUILT, "relight both layers");
            check(!cache.needsCapture(1, 0), "refresh ends after one replacement");
        }
        check(driver.live.size() == 2 && driver.deletes == 2, "one live mesh per layer");
        cache.clear();
    }

    public static void main(String[] args) {
        Driver driver = new Driver();
        MachineVisualMeshCache cache = new MachineVisualMeshCache(driver);
        coldQueue();
        localLight();
        int[] samples = { 0 };
        Runnable sample = () -> samples[0]++;
        cache.begin(0, 1);
        check(!draw(cache, 0, 0, sample), "first admission samples native GT geometry");
        for (int frame = 0; frame < 400; frame++) {
            cache.begin(0, 1);
            check(draw(cache, 0, 0, sample), "steady motion replays across frames and ticks");
        }
        check(samples[0] == 1 && driver.compiles == 1, "steady animation never periodically rebakes");
        check(!draw(cache, 1, 0, sample) && samples[0] == 2, "rigid groups retain distinct meshes");
        check(!draw(cache, 0, 1, sample), "native visibility revision replaces changed group");
        check(draw(cache, 1, 0, sample), "another group's upload never recompiles unchanged geometry");
        check(cache.complete(0, 1, 1, 1) && !cache.complete(0, 1, 3, 1), "no partial takeover");
        cache.begin(1, 1);
        check(!draw(cache, 0, 1, sample), "second render pass has an independent native capture");
        check(cache.complete(0, 1, 3, 1) && !cache.complete(0, 1, 3, 0), "both layers and matching AO");
        int compiled = driver.compiles;
        cache.begin(0, 1);
        check(
            draw(cache, 0, 1, sample) && driver.compiles == compiled,
            "alternating shader passes retain both captures");
        cache.invalidate(0);
        check(driver.live.size() == 1 && draw(cache, 1, 0, sample), "restoration invalidates this group in all passes");
        cache.begin(0, 0);
        check(driver.live.isEmpty(), "AO changes invalidate native lighting");
        draw(cache, 0, 2, sample);
        cache.clear();
        cache.clear();
        check(driver.live.isEmpty(), "reload/retirement/world exit cleanup is idempotent");

        Driver unavailable = new Driver();
        unavailable.unavailable = true;
        MachineVisualMeshCache fallback = new MachineVisualMeshCache(unavailable);
        int before = samples[0];
        try {
            draw(fallback, 0, 0, sample);
            throw new AssertionError("failed upload was hidden");
        } catch (IllegalStateException expected) {
            check(
                samples[0] == before && unavailable.draws == 0,
                "unavailable upload never falls back to per-frame voxel rendering");
        }
        unavailable.unavailable = false;
        draw(fallback, 0, 0, sample);
        check(draw(fallback, 0, 0, sample), "successful retry publishes exactly one immutable mesh");
        fallback.clear();

        Driver failed = new Driver();
        MachineVisualMeshCache broken = new MachineVisualMeshCache(failed);
        try {
            draw(broken, 0, 0, () -> { throw new IllegalArgumentException("native draw failure"); });
            throw new AssertionError("native failure swallowed");
        } catch (IllegalArgumentException expected) {
            check(failed.live.isEmpty(), "failed native batch is never published or replayed");
        }
        draw(broken, 0, 0, sample);
        draw(broken, 1, 0, sample);
        failed.failDelete = true;
        try {
            broken.clear();
            throw new AssertionError("cleanup failure swallowed");
        } catch (IllegalStateException expected) {
            check(expected.getSuppressed().length == 1 && failed.live.isEmpty(), "cleanup attempts all owned lists");
        }
        broken.clear();
        System.out.println("PASS MachineVisualMeshCache contracts: " + checks());
        MachineVisualEntranceContracts.main(args);
    }
}
