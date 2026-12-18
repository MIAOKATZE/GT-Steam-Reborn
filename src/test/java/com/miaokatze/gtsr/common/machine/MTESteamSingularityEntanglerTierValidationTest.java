// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

import com.miaokatze.gtsr.common.machine.MTESteamSingularityEntangler.TierValidation;

/**
 * Regression tests for {@link MTESteamSingularityEntangler.TierValidation} in new vs legacy revisions.
 */
class MTESteamSingularityEntanglerTierValidationTest {

    @Test
    void newRevisionDoesNotDependOnCasingTierBOrC() {
        assertTrue(TierValidation.isValid(true, 1, 1, -1, -1, 1));
        assertTrue(TierValidation.isValid(true, 1, 1, 0, 2, 1));
        assertFalse(TierValidation.isValid(true, 1, -1, -1, -1, 1));
        assertFalse(TierValidation.isValid(true, 1, 1, -1, -1, -1));
        assertFalse(TierValidation.isValid(true, 1, 2, 2, 2, 2));
    }

    @Test
    void legacyRevisionStillRequiresAllFourCasingTiersToMatch() {
        assertTrue(TierValidation.isValid(false, 1, 1, 1, 1, 1));
        assertFalse(TierValidation.isValid(false, 1, 1, -1, 1, 1));
        assertFalse(TierValidation.isValid(false, 1, 1, 1, -1, 1));
        assertFalse(TierValidation.isValid(false, 1, 1, 1, 1, -1));
        assertFalse(TierValidation.isValid(false, 1, 2, 2, 2, 2));
    }

    @Test
    void checkMachineDelegatesToTierValidation() throws Exception {
        String target = "com/miaokatze/gtsr/common/machine/MTESteamSingularityEntangler.class";
        AtomicBoolean callsTierValidation = new AtomicBoolean(false);
        try (InputStream in = getClass().getClassLoader()
            .getResourceAsStream(target)) {
            assertNotNull(in, "Missing compiled class: " + target);
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM5) {

                @Override
                public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!"checkMachine".equals(name)) return null;
                    return new MethodVisitor(Opcodes.ASM5) {

                        @Override
                        public void visitMethodInsn(int opcode, String owner, String mName, String mDesc, boolean itf) {
                            if ("com/miaokatze/gtsr/common/machine/MTESteamSingularityEntangler$TierValidation"
                                .equals(owner) && "isValid".equals(mName)) {
                                callsTierValidation.set(true);
                            }
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        assertTrue(callsTierValidation.get(), "checkMachine must delegate tier checks to TierValidation.isValid");
    }
}
