// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.client.encounter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.nio.FloatBuffer;
import java.util.Random;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class WorldRadianceTest {

    @Test
    void localEmittersFollowThePoseAndKeepTheirStyleOutOfTheTransform() {
        Random rng = new Random(3784);
        FloatBuffer stream = FloatBuffer.allocate(4 * WorldRadiance.LIMIT);
        for (int i = 0; i < WorldRadiance.LIMIT; ++i) {
            Matrix4f m = new Matrix4f().translation(rng.nextFloat() * 40, i, -12)
                .rotateXYZ(rng.nextFloat() * 6, rng.nextFloat() * 6, rng.nextFloat() * 6)
                .scale(1.3F, .84F, 1F);
            float x = rng.nextFloat() * 20, y = rng.nextFloat() * 5, z = rng.nextFloat() * -21;
            WorldRadiance.position(stream, m, x, y, z, i);
            Vector3f expected = m.transformPosition(new Vector3f(x, y, z));
            assertEquals(expected.x, stream.get(i * 4), 1e-5);
            assertEquals(expected.y, stream.get(i * 4 + 1), 1e-5);
            assertEquals(expected.z, stream.get(i * 4 + 2), 1e-5);
            assertEquals(i, stream.get(i * 4 + 3), 0);
        }
        assertFalse(stream.hasRemaining());
    }

    @Test
    void outsideTheWorldPassNoDriverOrWorldIsRequired() {
        assertFalse(WorldRadiance.ready());
    }
}
