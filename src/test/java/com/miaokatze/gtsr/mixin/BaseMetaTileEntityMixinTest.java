// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.mixin;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.injection.Inject;

/**
 * Guards against regression of remap=false vanilla TileEntity hooks missing SRG names in obfuscated runtime.
 */
class BaseMetaTileEntityMixinTest {

    @Test
    void vanillaTileEntityHooksDeclareSrgAliases() throws Exception {
        assertHookTargets("gtsr$saveTerminalIdentity", 1, "writeToNBT", "func_145841_b");
        assertHookTargets("gtsr$loadTerminalIdentity", 1, "readFromNBT", "func_145839_a");
        assertHookTargets("gtsr$structureValidated", 1, "validate", "func_145829_t");
        assertHookTargets("gtsr$structureUnavailable", 2, "invalidate", "func_145843_s", "onUnload");
    }

    private static void assertHookTargets(String methodName, int minRequire, String... expectedTargets) {
        Method target = Arrays.stream(BaseMetaTileEntityMixin.class.getDeclaredMethods())
            .filter(
                m -> m.getName()
                    .equals(methodName))
            .findFirst()
            .orElseThrow(() -> new AssertionError("Missing mixin method: " + methodName));
        Inject inject = target.getAnnotation(Inject.class);
        assertTrue(inject != null, methodName + " must have @Inject");
        List<String> declared = Arrays.asList(inject.method());
        for (String expected : expectedTargets) {
            assertTrue(declared.contains(expected), methodName + " missing target " + expected + ": " + declared);
        }
        assertTrue(inject.require() >= minRequire, methodName + " require must be >= " + minRequire);
    }
}
