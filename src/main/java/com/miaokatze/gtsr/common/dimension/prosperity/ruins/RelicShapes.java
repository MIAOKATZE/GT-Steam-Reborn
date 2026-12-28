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
        FLOODGATE,
        TERRACE_BUTTRESS,
        WEIGHBRIDGE,
        WIND_VANE,
        STOCK_PEN,
        LOG_SLIDE,
        SAWBENCH,
        RESIN_TAP,
        CANOPY_LOOKOUT,
        SAND_BAFFLES,
        SUN_DIAL,
        CONDENSER_FINS,
        SOLAR_STILL,
        PADDLE_WHEEL,
        PEAT_RACK,
        VENT_STACKS,
        GROUNDED_SKIFF,
        LAKE_BEACON,
        SLIPWAY,
        BRIDGE_STUB,
        SAND_SCREEN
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
            case TERRACE_BUTTRESS:
                // The retaining wings follow the uphill cut, with a narrow flight between them.
                for (int i = 1; i <= 3; i++) {
                    post(0, -i, i, STONE);
                    post(-1, -i, i, MOSS);
                    post(1, -i, i + 1 - wear, ROOT);
                    post(-2, -i, i - 1, STONE);
                }
                post(-3, -3, 2, ROOT);
                post(2, -3, 2, STONE);
                post(3, -3, 1 - wear, MOSS);
                put(-2, 3, -3, IRON);
                put(-2, 4, -3, signal);
                put(-2, 5, -3, CAP);
                put(1, 3 - wear, -1, TILE);
                break;
            case WEIGHBRIDGE:
                // Low steel deck, broken guide rail and an offset balance with a sliding weight.
                for (int u = -2; u <= 2; u++) {
                    post(u, -1, 1, PLATE);
                    post(u, -2, 1, PLATE);
                    if (u < 1 - wear) put(u, 2, -2, FENCE);
                }
                post(-2, 0, 3, IRON);
                beam(-3, 1, 4, 0, WOOD);
                put(-1 + wear, 5, 0, PLATE);
                drop(1, 0, 4, 1);
                put(1, 2, 0, signal);
                post(2, 0, 1, STONE);
                put(2, 2, 0, CAP);
                break;
            case WIND_VANE:
                post(-1, -1, 5, IRON);
                post(-2, -1, 1, STONE);
                post(-1, 0, 2, BRICK);
                put(-1, 6, -1, signal);
                beam(-3, 3, 7, -1, WOOD);
                put(-2, 6, -1, PLATE);
                put(-2, 8, -1, PLATE);
                beam(2, 3, 8, -1, PLATE);
                put(3, 9, -1, CAP);
                beam(2 + wear, 3, 6, -1, PLATE);
                break;
            case STOCK_PEN:
                for (int u = -3; u <= 3; u++) post(u, -2, 1, u % 3 == 0 ? WOOD : FENCE);
                for (int v = -1; v <= 2; v++) {
                    post(-3, v, 1, v == 2 ? WOOD : FENCE);
                    if (v != wear) post(3, v, 1, v == 2 ? WOOD : FENCE);
                }
                for (int side = -1; side <= 1; side += 2) {
                    post(2 * side, 2, 1, FENCE);
                    post(side, 2, 2, WOOD);
                }
                put(1, 3, 2, signal);
                for (int v = -1; v <= 1; v++) {
                    post(-2, v, 0, STONE);
                    put(-2, 1, v, v == 0 ? CAP : WOOD);
                }
                break;
            case LOG_SLIDE:
                // Twin downhill skids carry the last log, with a broken runout at the foot.
                for (int v = -3; v <= 2; v++) {
                    int y = 3 - Math.floorDiv(v, 2);
                    if (v == -3 || v == 0 || v == 2) post(-1, v, y - 1, ROOT);
                    put(-1, y, v, WOOD);
                    if (v > 1 - wear) continue;
                    if (v == -3 || v == 0 || v == 2) post(-3, v, y - 1, MOSS);
                    put(-3, y, v, WOOD);
                }
                put(-2, 2, 0, IRON);
                beam(-3, 1, 5, -2, WOOD);
                put(-3, 6, -2, IRON);
                put(0, 6, -2, IRON);
                post(-2, 2, 1, PLATE);
                post(2, -2, 2, WOOD);
                put(2, 3, -2, signal);
                break;
            case SAWBENCH:
                // A toothed wheel projects through the deck behind the half-cut timber.
                for (int u = -3; u <= 2; u++) {
                    post(u, -2, 1, u == 0 ? IRON : PLATE);
                    post(u, -1, 1, WOOD);
                    if (u <= 1 - wear) put(u, 2, -1, WOOD);
                }
                beam(-2, 2, 2, -2, IRON);
                beam(-1, 1, 3, -2, PLATE);
                put(0, 4, -2, IRON);
                put(0, 5, -2, CAP);
                put(-2, 3, -2, CAP);
                put(2, 3, -2, CAP);
                put(0, 3, -1, PLATE);
                put(2, 2, -1, signal);
                post(-2, 1, 1, WOOD);
                post(-2, 2, 1, WOOD);
                break;
            case RESIN_TAP:
                post(-2, -2, 5 + wear, WOOD);
                post(-1, -2, 4, WOOD);
                post(-2, -1, 3, WOOD);
                put(-1, 3, -1, signal);
                put(-1, 2, -1, "gtsr:ruins_steam_valve");
                post(-1, -1, 1, IRON);
                post(-1, 0, 1, PLATE);
                put(-1, 2, 0, CAP);
                beam(-3, -2, 4, -1, WOOD);
                put(-3, 5, -1, WOOD);
                post(-3, -2, 1 + wear, ROOT);
                post(-2, 0, 1, ROOT);
                post(0, -2, 1, ROOT);
                post(1, -2, 0, ROOT);
                break;
            case CANOPY_LOOKOUT:
                post(-2, -2, 5, WOOD);
                post(1, -2, 5, WOOD);
                post(1, 0, 5, WOOD);
                post(-2, 0, 2 - wear, WOOD);
                beam(-1, 0, 4, -2, IRON);
                for (int v = -2; v <= 0; v++) beam(-2, 1, 6, v, WOOD);
                drop(-2, 0, 6, 2 + wear);
                beam(-2, 1, 7, -2, FENCE);
                beam(-2, -1 + wear, 7, 0, FENCE);
                put(1, 7, 0, IRON);
                put(1, 8, 0, signal);
                put(1, 9, 0, CAP);
                break;
            case SAND_BAFFLES:
                // The rear wall hugs the scarp. Three stepped ribs deflect sand away from the approach.
                for (int u = -3; u <= 3; u++) {
                    post(u, -3, u > 1 ? 2 - wear : 3, BRICK);
                    if (u % 3 != 0) continue;
                    int height = u == 0 ? 5 : u < 0 ? 4 : 3 - wear;
                    post(u, -2, height, STONE);
                    put(u, height + 1, -2, TILE);
                    post(u, -1, height - 2, BRICK);
                    if (u != 0) post(u, 0, 1, STONE);
                }
                put(-3, 2, 0, signal);
                break;
            case SUN_DIAL:
                // A broken half-ring of hour marks around a stepped iron gnomon.
                for (int u = -3; u <= 3; u++) {
                    int v = Math.abs(u) < 2 ? -3 : Math.abs(u) - 4;
                    post(u, v, 0, STONE);
                    put(u, 1, v, u == 0 ? signal : u % 2 == 0 ? TILE : CAP);
                }
                for (int u = -1; u <= 1; u++) post(u, -1, 1, BRICK);
                for (int i = 0; i <= 2; i++) {
                    put(-i, 2 + i, -1, IRON);
                    put(-i, 3 + i, -1, PLATE);
                }
                put(-2, 6, -1, CAP);
                post(-3, 0, 0, BRICK);
                put(-3, 1, 0, TILE);
                post(3, 0, 0, BRICK);
                if (wear == 0) put(3, 1, 0, TILE);
                break;
            case CONDENSER_FINS:
                post(-2, -1, 1, BRICK);
                for (int y = 2; y <= 6; y++) {
                    if ((y & 1) == 1) put(-2, y, -1, IRON);
                    else beam(-3, y == 6 ? -wear : 0, y, -1, PLATE);
                }
                put(-2, 7, -1, CAP);
                post(2, -1, 2, STONE);
                put(2, 3, -1, signal);
                for (int u = -1; u <= 2; u++) put(u, 3, -2, "gtsr:ruins_pressure_pipe");
                post(-2, -2, 3, IRON);
                post(2, -2, 2, BRICK);
                post(-2, 0, 1, PLATE);
                put(-2, 2, 0, "gtsr:ruins_steam_valve");
                break;
            case SOLAR_STILL:
                // Inclined collector drains into the firebrick trough on the low side.
                for (int u = -2; u <= 2; u++) {
                    int y = 4 - u;
                    post(u, -3, y - 1, u % 2 == 0 ? IRON : BRICK);
                    put(u, y, -3, PLATE);
                    put(u, y, -2, PLATE);
                    if (u != -2 || wear == 0) put(u, y, -1, CAP);
                }
                post(-2, -1, 3, WOOD);
                put(-2, 4, -1, signal);
                put(-2, 5, -1, WOOD);
                for (int v = -2; v <= 1; v++) post(3, v, 1, BRICK);
                post(2, 1, 1, STONE);
                put(2, 2, 1, "gtsr:ruins_steam_valve");
                break;
            case PADDLE_WHEEL:
                // Saw-tooth rim and through axle, with the missing paddle on the exposed side.
                for (int u = -3; u <= 3; u++) {
                    int d = Math.abs(u);
                    if (d <= 1) {
                        post(u, -2, 1, WOOD);
                        put(u, 7, -2, WOOD);
                    }
                    if (d == 1 || d == 2) {
                        put(u, 2, -2, WOOD);
                        put(u, 6, -2, WOOD);
                    }
                    if (d >= 2) {
                        put(u, 3, -2, WOOD);
                        put(u, 5, -2, WOOD);
                    }
                    put(u, 4, -2, u == 0 ? IRON : d == 1 ? FENCE : WOOD);
                }
                for (int y = 2; y <= 6; y++) if (y != 4) put(0, y, -2, y % 2 == 0 ? WOOD : IRON);
                post(0, -1, 3, ROOT);
                put(0, 4, -1, signal);
                put(-3, 4, -1, PLATE);
                put(0, 7, -1, PLATE);
                if (wear == 0) put(3, 4, -1, PLATE);
                break;
            case PEAT_RACK:
                for (int u = -3; u <= 3; u += 3) {
                    post(u, -2, 3, WOOD);
                    post(u, -1, 1, WOOD);
                }
                beam(-3, 3, 4, -2, WOOD);
                for (int u = -2; u <= 2; u++) {
                    if (u == 0) continue;
                    post(u, -1, 1, ROOT);
                    drop(u, -2, 4, u < 0 ? 1 : 2);
                    if (u < 0) put(u, 2, -2, WOOD);
                }
                beam(-2, -1 + wear, 2, -1, MOSS);
                put(3, 5, -2, signal);
                post(2, 1, 1, ROOT);
                put(2, 2, 1, CAP);
                break;
            case VENT_STACKS:
                for (int u = -2; u <= 2; u++) {
                    post(u, -2, 1, ROOT);
                    if ((u & 1) != 0) continue;
                    int height = u == 0 ? 7 : u < 0 ? 5 : 4 - wear;
                    for (int y = 2; y < height; y++) put(u, y, -2, y == height - 1 ? PLATE : IRON);
                    put(u, height, -2, CAP);
                }
                for (int u = -2; u <= 2; u++)
                    put(u, 2, -1, u == 0 ? "gtsr:ruins_steam_valve" : "gtsr:ruins_pressure_pipe");
                post(-2, -1, 1, MOSS);
                post(2, -1, 1, MOSS);
                post(-2, 0, 1, STONE);
                put(-2, 2, 0, signal);
                break;
            case GROUNDED_SKIFF:
                for (int u = -2; u <= 2; u++) {
                    post(u, -2, 1, WOOD);
                    post(u, -3, 2, WOOD);
                    post(u, -1, u == 2 ? 2 - wear : 2, WOOD);
                }
                post(-3, -2, 3, WOOD);
                post(3, -2, 2, ROOT);
                put(-3, 4, -2, signal);
                for (int y = 2; y <= 5; y++) put(-1, y, -2, WOOD);
                beam(-2, 1, 6, -2, IRON);
                drop(1, -2, 6, 2 + wear);
                put(1, 2, -2, PLATE);
                break;
            case LAKE_BEACON:
                // A hooded lantern above a bicolour mast and the remains of a mooring fence.
                post(0, -2, 2, MOSS);
                post(-1, -2, 2, ROOT);
                post(1, -2, 1, ROOT);
                post(0, -1, 1, STONE);
                post(0, -3, 2, STONE);
                for (int y = 3; y <= 5; y++) put(0, y, -2, y == 4 ? BRICK : IRON);
                beam(-1, 1, 6, -2, PLATE);
                put(0, 7, -2, LAMP);
                for (int u = -1; u <= 1; u += 2) put(u, 7, -2, FENCE);
                beam(-1, 1 - wear, 8, -2, CAP);
                post(-2, -2, 1, WOOD);
                for (int v = -1; v <= 1 - wear; v++) post(-2, v, 1, FENCE);
                post(-2, 2 - wear, 1, WOOD);
                put(-2, 2, 2 - wear, signal);
                post(2, -1, 1 + wear, MOSS);
                break;
            case SLIPWAY:
                // Twin skids run down to the lake under a high lifting beam and two unequal tackle falls.
                for (int u = -1; u <= 1; u += 2) {
                    post(2 * u, -1, 5, WOOD);
                    post(3 * u, -1, 2, MOSS);
                    put(2 * u, 5, -2, IRON);
                    post(2 * u, -2, 1, STONE);
                    for (int v = -3; v <= 0; v++) {
                        post(u, v, v < -1 ? 0 : 1, WOOD);
                        if (v > -3 || u < 0 || wear == 0) put(u, v < -1 ? 1 : 2, v, CAP);
                    }
                    drop(u, -1, 6, u < 0 ? 2 : 1 + wear);
                }
                beam(-3, 3 - wear, 6, -1, IRON);
                beam(-1, 1, 7, -1, CAP);
                put(-2, 5, 0, signal);
                for (int v = -3; v < 0; v++) put(0, 0, v, WOOD);
                break;
            case BRIDGE_STUB:
                // A broken span with a stepped approach and a single surviving suspension post.
                for (int u = -1; u <= 1; u += 2) {
                    post(2 * u, 0, 1, STONE);
                    post(2 * u, -1, 2, BRICK);
                    post(2 * u, -2, 2, STONE);
                    put(2 * u, 3, -1, FENCE);
                    put(2 * u, 3, -2, FENCE);
                    post(u, -1, 1, PLATE);
                    post(u, -2, 1, WOOD);
                }
                post(0, -1, 1, WOOD);
                beam(-1, 1, 2, -2, WOOD);
                beam(-2, -wear, 2, -3, WOOD);
                post(-2, -3, 1, STONE);
                for (int y = 3; y <= 6 - wear; y++) put(-2, y, -3, IRON);
                put(-2, 7 - wear, -3, signal);
                put(-1, 6 - wear, -3, PLATE);
                drop(-1, -3, 6 - wear, 2);
                put(2, 2, 0, signal);
                break;
            case SAND_SCREEN:
                // Slatted sieve and brick catch bins, collapsed at one corner.
                for (int u = -2; u <= 2; u++) {
                    post(u, -3, Math.abs(u) == 2 ? 3 : 1, BRICK);
                    post(u, -1, 1, u == 0 ? STONE : BRICK);
                    if (Math.abs(u) == 2) post(u, -2, 2, WOOD);
                    else put(u, 2, -2, FENCE);
                    put(u, 3, -2, Math.abs(u) == 2 ? IRON : FENCE);
                }
                beam(-2, 2, 4, -3, WOOD);
                beam(-2, 2 - wear, 5, -3, TILE);
                for (int v = 0; v <= 1; v++) {
                    post(-2, v, 1, BRICK);
                    post(-1, v, 0, WOOD);
                }
                post(-2, 2, 1, STONE);
                put(-2, 2, 2, signal);
                post(2, 0, 1 - wear, STONE);
                break;
        }
    }
}
