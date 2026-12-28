// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

/** Small remains in local coordinates. Positive v faces downhill. The open bay at the origin fits one cache. */
final class RelicShapes {

    enum Kind {
        WINCH,
        MINE_PORTAL,
        ORE_CHUTE,
        PUMP_FRAME,
        WAYSTATION,
        LOG_SHED,
        BROKEN_WALL,
        WIND_TOWER,
        KILN,
        CISTERN,
        LANDING,
        FLOODGATE
    }

    @FunctionalInterface
    interface Part {

        void put(int u, int y, int v, String block, int meta);
    }

    private static final String IRON = "gtsr:ruins_cast_iron_pillar";
    private static final String PLATE = "gtsr:ruins_rust_riveted_plate";
    private static final String CAP = "gtsr:ruins_riveted_plate_slab";
    private static final String STONE = "gtsr:ruins_slag_masonry";
    private static final String MOSS = "gtsr:ruins_mossroot_paving";
    private static final String BRICK = "gtsr:ruins_furnace_firebrick";
    private static final String TILE = "gtsr:ruins_firebrick_slab";
    private static final String ROOT = "gtsr:ruins_rootbound_brick";
    private static final String WOOD = "gtsr:royal_heartwood";
    private static final String LAMP = "gtsr:ruins_amber_lamp";
    private static final String FENCE = "gtsr:ruins_iron_catwalk_fence";
    private static final String CHAIN = "gtsr:ruins_suspended_chain";

    private final Part out;
    private final int hand, wear;
    private final String signal;

    private RelicShapes(long hash, Part out) {
        this.out = out;
        hand = (hash & 0x4000) == 0 ? -1 : 1;
        wear = (int) (hash >>> 20 & 1);
        signal = (hash >>> 28 & 3) == 0 ? LAMP : PLATE;
    }

    static void build(Kind kind, long hash, Part out) {
        new RelicShapes(hash, out).place(kind);
    }

    private void put(int u, int y, int v, String block) {
        out.put(hand * u, y, v, block, 0);
    }

    private void post(int u, int v, int top, String block) {
        put(u, 0, v, WOOD.equals(block) ? MOSS : STONE);
        for (int y = 1; y <= top; y++) put(u, y, v, block);
    }

    private void beam(int left, int right, int y, int v, String block) {
        for (int u = left; u <= right; u++) put(u, y, v, block);
    }

    private void drop(int u, int v, int beam, int length) {
        for (int i = 1; i <= length; i++) put(u, beam - i, v, CHAIN);
    }

    private void place(Kind kind) {
        for (int v = 0; v <= 3; v++) {
            String paving = v == 3 - wear ? MOSS : STONE;
            if (v < 2 && (kind == Kind.KILN || kind == Kind.WIND_TOWER)) paving = BRICK;
            if (kind == Kind.LANDING || (v < 2 && kind == Kind.WAYSTATION)) paving = WOOD;
            put(0, 0, v, paving);
        }
        switch (kind) {
            case WINCH:
                // Counterweight behind the uprights, hook on the long arm.
                post(-2, -1, 5, IRON);
                post(-1, -1, 5, WOOD);
                post(-3, -1, 2, STONE);
                put(-2, 6, -1, PLATE);
                beam(-3, 2, 7, -1, WOOD);
                beam(-1, 0, 6, -1, IRON);
                put(-3, 6, -1, STONE);
                drop(2, -1, 7, 3 + wear);
                put(2, 3 - wear, -1, signal);
                post(2, 1, 1, PLATE);
                break;
            case MINE_PORTAL:
                // A blind adit with a timber lintel over the rockfall.
                for (int u = -2; u <= 2; u++) {
                    post(u, -3, u == 0 ? 2 : 3 + wear, STONE);
                    if (Math.abs(u) == 2) {
                        post(u, -2, 3, WOOD);
                        post(u, -1, u < 0 ? 2 : 1, STONE);
                    }
                }
                beam(-3, 2, 4, -2, WOOD);
                beam(-2, 1 - wear, 5, -2, CAP);
                post(-1, -2, 2, ROOT);
                post(0, -2, 1, STONE);
                post(1, -2, 0, STONE);
                put(1, 3, -2, signal);
                break;
            case ORE_CHUTE:
                for (int v = -2; v <= 2; v++) {
                    int y = 4 - v;
                    post(-2, v, y - 1, (v & 1) == 0 ? IRON : WOOD);
                    put(-2, y, v, PLATE);
                    if (v < 1 - wear) put(-2, y + 1, v, FENCE);
                    put(-1, 0, v, STONE);
                }
                beam(-1, 2, 5, -2, IRON);
                post(2, -2, 4, WOOD);
                drop(1, -2, 5, 2 + wear);
                put(-2, 3, 2, signal);
                break;
            case PUMP_FRAME:
                post(-2, -1, 1, STONE);
                put(-2, 2, -1, "gtsr:ruins_steam_valve");
                put(-2, 3, -1, PLATE);
                post(1, -1, 4, IRON);
                post(2, -1, 2 + wear, MOSS);
                beam(-3, 3, 5, -1, WOOD);
                drop(-2, -1, 5, 1);
                drop(3, -1, 5, 1 + wear);
                put(3, 3 - wear, -1, IRON);
                put(1, 6, -1, signal);
                break;
            case WAYSTATION:
                for (int v = -2; v <= 1; v++) {
                    if (v == -2 || v == 1) {
                        post(-2, v, 3, WOOD);
                        post(2, v, v < 0 ? 3 : 1, WOOD);
                    }
                    beam(-3, v == 1 ? 1 - wear : 2, 4, v, v == -2 || v == 1 ? WOOD : MOSS);
                    if (v < 0) beam(-2, 1 - wear, 5, v, CAP);
                }
                for (int u = -1; u <= 1; u++) post(u, -2, 1, ROOT);
                put(-2, 3, 0, signal);
                break;
            case LOG_SHED:
                for (int v = -2; v <= 1; v++) {
                    post(-2, v, 2, WOOD);
                    post(-1, v, 1, WOOD);
                    put(-2, 3, v, v < 1 - wear ? WOOD : CAP);
                }
                post(-3, -2, 4, WOOD);
                post(2, -2, 4, WOOD);
                beam(-3, 3 - wear, 5, -2, IRON);
                beam(-3, 0, 5, -1, CAP);
                drop(1, -2, 5, 1);
                put(1, 3, -2, signal);
                break;
            case BROKEN_WALL:
                for (int u = -3; u <= 2; u++) {
                    int h = Math.abs(u) + (u < 0 ? 2 - wear : 0);
                    post(u, -2, h, MOSS);
                    put(u, h + 1, -2, u == -3 ? ROOT : TILE);
                }
                for (int v = -1; v <= 2; v++) post(-3, v, Math.max(0, 2 - v - wear), ROOT);
                post(2, 1, 1, MOSS);
                put(2, 2, 1, signal);
                break;
            case WIND_TOWER:
                post(0, -2, 7, IRON);
                post(-1, -2, 3, STONE);
                post(1, -2, 2 + wear, STONE);
                beam(-3 + wear, 3, 6, -1, WOOD);
                for (int y = 3 + wear; y <= 9; y++) if (y != 6) put(0, y, -1, WOOD);
                put(0, 6, 0, signal);
                put(2, 7, -1, PLATE);
                put(3, 7, -1, CAP);
                put(-2, 5, -1, PLATE);
                put(-1, 8, -1, PLATE);
                put(1, 4, -1, PLATE);
                break;
            case KILN:
                for (int u = -2; u <= 2; u++) {
                    post(u, -2, 3, u == 0 ? STONE : BRICK);
                    if (u != 0) post(u, -1, 2, BRICK);
                }
                beam(-2, 2, 3, -1, BRICK);
                post(0, -1, 0, STONE);
                put(0, 1, -1, signal);
                for (int y = 4; y <= 7 - wear; y++) put(-1, y, -2, STONE);
                put(-1, 8 - wear, -2, TILE);
                put(1, 4, -2, STONE);
                beam(0, 2, 4, -1, TILE);
                break;
            case CISTERN:
                for (int u = -1; u <= 1; u++) post(u, -3, 2, ROOT);
                for (int v = -2; v <= 1; v++) {
                    post(-2, v, v < 1 ? 2 : 1, MOSS);
                    post(2, v, v < 0 ? 2 : wear, STONE);
                }
                post(-1, 2, 1, STONE);
                post(1, 2, 0, STONE);
                post(-1, -2, 4, WOOD);
                beam(-1, 1, 5, -2, WOOD);
                drop(1, -2, 5, 1 + wear);
                put(1, 3 - wear, -2, PLATE);
                break;
            case LANDING:
                for (int v = -3; v <= 2; v++) {
                    if (v < 0) put(0, 0, v, WOOD);
                    put(-1, 0, v, WOOD);
                    if (v > -2 + wear) put(1, 0, v, WOOD);
                    if (v < 1) post(-2, v, v == -3 ? 3 : 1, v == -3 ? WOOD : FENCE);
                }
                put(-2, 4, -3, signal);
                post(2, 0, 2, WOOD);
                post(2, 2, 1, WOOD);
                put(2, 0, 1, WOOD);
                put(2, 1, 1, FENCE);
                break;
            case FLOODGATE:
                for (int u = -2; u <= 2; u++) {
                    post(u, -2, Math.abs(u) == 2 ? 4 : 1, Math.abs(u) == 2 ? ROOT : WOOD);
                    put(u, 5, -2, IRON);
                    if (Math.abs(u) < 2) put(u, 4, -2, PLATE);
                }
                for (int v = -1; v <= 1; v++) {
                    post(-2, v, 2 - v, MOSS);
                    post(2, v, Math.max(0, 1 - v - wear), STONE);
                }
                drop(-1, -2, 4, 2);
                drop(1, -2, 4, 1 - wear);
                put(0, 6, -2, signal);
                break;
        }
    }
}
