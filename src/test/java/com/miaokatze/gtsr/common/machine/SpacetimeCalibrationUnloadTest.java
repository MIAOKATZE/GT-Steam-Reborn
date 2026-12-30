// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Regression test for WorldEvent.Unload ConcurrentModificationException:
 * GTProxy.onWorldUnload iterates World.loadedTileEntityList directly with processingLoadedTiles == false.
 * MTESpacetimeCalibration.onUnload() must shut down its singularity without calling setBlockToAir/removeTileEntity,
 * while onRemoval() must still retire and remove the singularity block.
 */
class SpacetimeCalibrationUnloadTest {

    private static final String TARGET = "com/miaokatze/gtsr/common/machine/MTESpacetimeCalibration";

    @Test
    void onUnloadDoesNotMutateWorldBlocksOrLoadedTileEntities() throws IOException {
        Map<String, Set<String>> calls = readMethodCalls(TARGET);
        Set<String> onUnloadCalls = calls.get("onUnload()V");
        assertNotNull(onUnloadCalls, "MTESpacetimeCalibration.onUnload()V must exist");
        assertTrue(
            onUnloadCalls.contains(TARGET + "#deactivate(Z)V"),
            "onUnload() should delegate to deactivate(boolean)");
        assertFalse(
            onUnloadCalls.contains(TARGET + "#deactivate()V"),
            "onUnload() must not call deactivate() which removes the core block");

        Set<String> shutdownCalls = reachableInternalCalls(calls, "shutdownCoreForUnload()V");
        assertTrue(
            shutdownCalls.contains("com/miaokatze/gtsr/common/blocks/TileSpacetimeSingularity#shutdown()V"),
            "shutdownCoreForUnload() must still shut down the owned singularity");
        for (String call : shutdownCalls) {
            assertFalse(
                call.contains("setBlockToAir") || call.contains("func_147468_f")
                    || call.contains("removeTileEntity")
                    || call.contains("func_147475_p")
                    || call.contains("#setBlock(")
                    || call.contains("#func_147465_d("),
                "shutdownCoreForUnload() must not mutate world blocks or loadedTileEntityList: " + call);
        }
    }

    @Test
    void onRemovalStillRetiresCoreBlock() throws IOException {
        Map<String, Set<String>> calls = readMethodCalls(TARGET);
        Set<String> removalCalls = reachableInternalCalls(calls, "onRemoval()V");
        assertTrue(removalCalls.contains(TARGET + "#retireCore()V"), "onRemoval() must still reach retireCore()");
        boolean removesBlock = removalCalls.stream()
            .anyMatch(c -> c.contains("setBlockToAir") || c.contains("func_147468_f"));
        assertTrue(removesBlock, "onRemoval() -> retireCore() must still remove the singularity block");
    }

    private static Set<String> reachableInternalCalls(Map<String, Set<String>> calls, String entry) {
        Set<String> visited = new HashSet<>();
        Set<String> allTargets = new HashSet<>();
        Queue<String> queue = new ArrayDeque<>();
        queue.add(entry);
        visited.add(entry);
        while (!queue.isEmpty()) {
            String cur = queue.poll();
            Set<String> outgoing = calls.get(cur);
            if (outgoing == null) continue;
            for (String target : outgoing) {
                allTargets.add(target);
                if (target.startsWith(TARGET + "#")) {
                    String methodKey = target.substring(TARGET.length() + 1);
                    if (visited.add(methodKey)) {
                        queue.add(methodKey);
                    }
                }
            }
        }
        return allTargets;
    }

    private static Map<String, Set<String>> readMethodCalls(String internalName) throws IOException {
        Map<String, Set<String>> calls = new HashMap<>();
        try (InputStream in = SpacetimeCalibrationUnloadTest.class.getClassLoader()
            .getResourceAsStream(internalName + ".class")) {
            assertNotNull(in, "Missing compiled class: " + internalName);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    Set<String> targets = calls.computeIfAbsent(name + desc, k -> new HashSet<>());
                    return new MethodVisitor(Opcodes.ASM5) {

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf) {
                            targets.add(owner + "#" + mName + mDesc);
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        return calls;
    }
}
