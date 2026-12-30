// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.List;

import net.jqwik.api.ForAll;
import net.jqwik.api.Property;
import net.jqwik.api.constraints.IntRange;
import net.jqwik.api.constraints.Size;

/** Guards historical commit b42346c7 (bounded per-connection & global network request queue FIFO invariants). */
class BoundedRequestQueuePropertyTest {

    @Property(tries = 200)
    void queueEnforcesGlobalAndPerConnectionBoundsWithStrictFifo(
        @ForAll @Size(min = 1, max = 80) List<@IntRange(min = -2, max = 19) Integer> ops) {
        BoundedRequestQueue<Integer> queue = new BoundedRequestQueue<>();
        Object[] connections = new Object[20];
        for (int i = 0; i < connections.length; i++) connections[i] = new Object();
        int[] perConn = new int[connections.length];
        ArrayDeque<Integer> model = new ArrayDeque<>();
        ArrayDeque<Integer> modelConn = new ArrayDeque<>();
        int seq = 0;

        assertFalse(queue.offer(null, 1));
        assertFalse(queue.offer(connections[0], null));

        for (int op : ops) {
            if (op == -2) {
                queue.clear();
                model.clear();
                modelConn.clear();
                java.util.Arrays.fill(perConn, 0);
                assertEquals(0, queue.size());
                assertNull(queue.poll());
            } else if (op == -1) {
                Integer actual = queue.poll();
                if (model.isEmpty()) {
                    assertNull(actual);
                } else {
                    assertEquals(model.removeFirst(), actual);
                    int c = modelConn.removeFirst();
                    perConn[c]--;
                }
            } else {
                int id = ++seq;
                boolean expectedAccept = model.size() < BoundedRequestQueue.MAX_PENDING
                    && perConn[op] < BoundedRequestQueue.MAX_PER_CONNECTION;
                boolean actualAccept = queue.offer(connections[op], id);
                assertEquals(expectedAccept, actualAccept);
                if (expectedAccept) {
                    model.addLast(id);
                    modelConn.addLast(op);
                    perConn[op]++;
                }
            }
            assertEquals(model.size(), queue.size());
            assertTrue(queue.size() <= BoundedRequestQueue.MAX_PENDING);
        }

        while (!model.isEmpty()) {
            assertEquals(model.removeFirst(), queue.poll());
        }
        assertNull(queue.poll());
        assertEquals(0, queue.size());
    }

    @Property(tries = 200)
    void singleConnectionCappedAtMaxPerConnection(@ForAll @IntRange(min = 1, max = 64) int attempts) {
        BoundedRequestQueue<Integer> queue = new BoundedRequestQueue<>();
        Object conn = new Object();
        int accepted = 0;
        for (int i = 0; i < attempts; i++) {
            if (queue.offer(conn, i)) accepted++;
        }
        assertEquals(Math.min(attempts, BoundedRequestQueue.MAX_PER_CONNECTION), accepted);
        assertEquals(accepted, queue.size());
    }
}
