// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.ruins;

import java.util.function.Consumer;

/** Small remains in local coordinates. Positive v faces downhill. The open bay at the origin fits one cache. */
final class RelicShapes {

    enum Kind {

        WINCH(RelicShapes::winch),
        MINE_PORTAL(RelicShapes::minePortal),
        ORE_CHUTE(RelicShapes::oreChute),
        PUMP_FRAME(RelicShapes::pumpFrame),
        WAYSTATION(RelicShapes::waystation),
        LOG_SHED(RelicShapes::logShed),
        BROKEN_WALL(RelicShapes::brokenWall),
        WIND_TOWER(RelicShapes::windTower),
        KILN(RelicShapes::kiln),
        CISTERN(RelicShapes::cistern),
        LANDING(RelicShapes::landing),
        FLOODGATE(RelicShapes::floodgate),
        TERRACE_BUTTRESS(RelicShapes::terraceButtress),
        WEIGHBRIDGE(RelicShapes::weighbridge),
        WIND_VANE(RelicShapes::windVane),
        STOCK_PEN(RelicShapes::stockPen),
        LOG_SLIDE(RelicShapes::logSlide),
        SAWBENCH(RelicShapes::sawbench),
        RESIN_TAP(RelicShapes::resinTap),
        CANOPY_LOOKOUT(RelicShapes::canopyLookout),
        SAND_BAFFLES(RelicShapes::sandBaffles),
        SUN_DIAL(RelicShapes::sunDial),
        CONDENSER_FINS(RelicShapes::condenserFins),
        SOLAR_STILL(RelicShapes::solarStill),
        PADDLE_WHEEL(RelicShapes::paddleWheel),
        PEAT_RACK(RelicShapes::peatRack),
        VENT_STACKS(RelicShapes::ventStacks),
        GROUNDED_SKIFF(RelicShapes::groundedSkiff),
        LAKE_BEACON(RelicShapes::lakeBeacon),
        SLIPWAY(RelicShapes::slipway),
        BRIDGE_STUB(RelicShapes::bridgeStub),
        SAND_SCREEN(RelicShapes::sandScreen);

        private final Consumer<RelicShapes> shape;

        Kind(Consumer<RelicShapes> shape) {
            this.shape = shape;
        }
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

    private static final String VALVE = "gtsr:ruins_steam_valve";
    private static final String GRATE = "gtsr:ruins_rust_floor_grate";
    private static final String WINDOW = "gtsr:ruins_patina_window";
    private static final String SIGN = "gtsr:ruins_foundry_nameplate";
    private static final String ARCHIVE = "gtsr:ruins_rootwood_archive";

    private final boolean alternate;
    private long footings;
    private final Part out;
    private final int hand, wear;
    private final String signal;

    private RelicShapes(long hash, Part out) {
        this.out = out;
        alternate = (hash & (1L << 36)) != 0;
        hand = (hash & 0x4000) == 0 ? -1 : 1;
        wear = (int) (hash >>> 20 & 1);
        signal = (hash >>> 28 & 3) == 0 ? LAMP : PLATE;
    }

    static void build(Kind kind, long hash, Part out) {
        kind.shape.accept(new RelicShapes(hash, out));
    }

    private void put(int u, int y, int v, String block) {
        if (y == 0) footings |= footing(u, v);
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

    // One bit per pad in the surveyed 7 x 7. Dress the entrance around existing feet, never through them.
    private static long footing(int u, int v) {
        return 1L << (24 + u + 7 * v);
    }

    private void pave(int u, int v, String block) {
        if ((footings & footing(u, v)) == 0) put(u, 0, v, block);
    }

    private void sleepers(String rail) {
        for (int v = 0; v <= 3; v++) {
            boolean tie = (v & 1) == wear;
            put(0, 0, v, tie ? WOOD : MOSS);
            if (tie || v < 2) pave(-1, v, rail);
            if (tie || v == 1) pave(1, v, rail);
        }
    }

    private void boards(String trim) {
        for (int v = 0; v <= 3; v++) {
            put(0, 0, v, v == 2 - wear ? trim : WOOD);
            if (v < 3 - wear) pave(-1, v, WOOD);
            if (v <= 1 + wear) pave(1, v, v == 0 ? trim : WOOD);
        }
    }

    private void rubble(String stone) {
        for (int v = 0; v <= 3; v++) {
            put(0, 0, v, v == 3 - wear ? MOSS : stone);
            int side = v < 2 ? -1 : 1;
            if (v != 2 + wear) pave(side, v, v == wear ? STONE : stone);
        }
        pave(1, 0, MOSS);
        pave(-2, wear, stone);
    }

    private void tiles(String border) {
        for (int v = 0; v <= 3; v++) {
            put(0, 0, v, v == 1 || v == 3 ? BRICK : border);
            if (v <= 2) pave(-1, v, v == 1 ? border : BRICK);
            if (v <= 2 - wear) pave(1, v, v == 1 ? border : BRICK);
        }
    }

    private void winch() {
        // A short cable drum and two cheeks, with either a rising jib or a twin fall.
        for (int v = -2; v <= 0; v += 2) {
            post(-2, v, 3, WOOD);
            put(-2, 4, v, PLATE);
        }
        post(-2, -1, 2, IRON);
        put(-2, 3, -1, BRICK);
        put(-2, 3, 1, SIGN);
        post(-3, -1, 2 - wear, STONE);
        if (alternate) {
            for (int u = -2; u <= 2; u += 4) {
                if (u > 0) {
                    post(u, -1, 3, WOOD);
                    post(u, 0, 1 + wear, ROOT);
                }
                for (int y = 4; y < 6; y++) put(u, y, -1, IRON);
                put(u, 7, -1, CAP);
                drop(u / 2, -1, 6, u < 0 ? 2 : 3 + wear);
            }
            beam(-3, 3, 6, -1, WOOD);
            put(0, 5, -1, signal);
            beam(-1, 1, 7, -1, PLATE);
        } else {
            for (int y = 4; y <= 5; y++) put(-2, y, -1, IRON);
            for (int i = 0; i < 3; i++) {
                int u = i * 2 - 2;
                beam(u, u + 1, 6 + i, -1, WOOD);
                put(u + 1, 5 + i, -1, PLATE);
                if (i > 0) put(u, 5 + i, -1, IRON);
            }
            put(-3, 6, -1, STONE);
            drop(3, -1, 7, 3 + wear);
            put(3, 3 - wear, -1, signal);
            post(2, 0, 1 - wear, MOSS);
        }
        sleepers(PLATE);
    }

    private void minePortal() {
        // The face is sealed. Spilled scree runs out onto the approach.
        for (int u = -3; u <= 3; u++) {
            int edge = Math.abs(u);
            post(u, -3, alternate ? 4 - (u + 3) / 2 : 5 - edge, STONE);
            if (edge <= 1) post(u, -2, u == 0 ? 1 : 2 + wear, ROOT);
            else if (edge == 2) post(u, -2, alternate && u > 0 ? 2 : 4, WOOD);
            else post(u, -2, u < 0 ? 3 : 2 - wear, MOSS);
        }
        post(-1, -1, 2, STONE);
        post(0, -1, 1, MOSS);
        post(-1, 0, 1 - wear, ROOT);
        if (alternate) {
            beam(-3, 0, 5, -2, WOOD);
            put(-1, 5, -1, signal);
            post(-2, -1, 4, IRON);
            put(-2, 4, 0, WOOD);
            put(-2, 3, 0, WOOD);
            for (int v = -1; v <= 2; v++) {
                post(2, v, v < 1 ? 2 : 1, STONE);
                put(2, v < 1 ? 3 : 2, v, WOOD);
            }
            beam(0, 2, 4, -1, IRON);
            post(1, 1, 1, ROOT);
        } else {
            for (int u = -2; u <= 2; u++) {
                int y = 6 - Math.abs(u);
                if (y > 4) put(u, y, -2, u == 0 ? SIGN : BRICK);
                put(u, y + 1, -2, STONE);
                if (u != 0) post(Integer.signum(u) * 3, 1 - Math.abs(u), Math.abs(u), MOSS);
            }
            beam(-1, 1, 4, -2, IRON);
            drop(0, -2, 4, 1);
            put(0, 2, -2, signal);
        }
        rubble(STONE);
    }

    private void oreChute() {
        if (alternate) {
            // Open bin with a stepped throat above a receiving cart.
            for (int v = -3; v <= 1; v++) {
                if (v == -3 || v == 1) {
                    post(-2, v, 5, IRON);
                    post(2, v, 5, WOOD);
                    beam(-1, 1, 5, v, PLATE);
                } else {
                    for (int u = -2; u <= 2; u += 4) {
                        put(u, 5, v, PLATE);
                        put(u / 2, 4, v, IRON);
                        if (v == -1) put(u, 4, v, BRICK);
                    }
                }
                if (v < 1 - wear) put(-2, 6, v, CAP);
                if (v == 1) beam(-1, 1, 6, v, FENCE);
            }
            for (int v = -3; v <= 1; v++) if (v != -1) put(0, 4, v, PLATE);
            put(0, 3, -2, IRON);
            put(0, 3, -1, signal);
            for (int u = -1; u <= 1; u++) post(u, -1, 1, WOOD);
            post(3, 1, 1 + wear, STONE);
        } else {
            // A free span with the feed end braced into the bank.
            for (int u = -3; u <= 2; u++) {
                int y = 4 - u;
                put(u, y, -1, PLATE);
                put(u, y - 1, -1, WOOD);
                put(u, y, -2, u % 2 == 0 ? IRON : WOOD);
                if (u < 1 - wear) put(u, y + 1, -2, FENCE);
            }
            post(-2, -1, 4, IRON);
            post(-2, 0, 2 + wear, ROOT);
            post(0, -1, 2, WOOD);
            put(2, 0, -1, MOSS);
            post(3, -1, 2, STONE);
            post(2, 0, 1, BRICK);
            put(2, 2, 0, signal);
        }
        sleepers(IRON);
    }

    private void pumpFrame() {
        post(-2, -1, 1, STONE);
        put(-2, 2, -1, VALVE);
        post(-2, 0, 1, MOSS);
        if (alternate) {
            // Two iron hoops around upright staves, with a sight glass beside the riser.
            for (int u = -1; u <= 3; u++) {
                for (int v = -3; v <= 1; v++) {
                    int dx = Math.abs(u - 1), dz = Math.abs(v + 1);
                    if (dx + dz == 4) continue;
                    if (dx == 2 && dz == 1) post(u, v, 3, IRON);
                    if (dx == 2 || dz == 2) {
                        put(u, 4, v, PLATE);
                        for (int y = 5; y <= 6; y++) put(u, y, v, v == 1 && dx == 0 ? WINDOW : WOOD);
                        if (u != 3 || v < -wear) put(u, 7, v, CAP);
                    } else put(u, 4, v, WOOD);
                }
            }
            put(-1, 3, -1, signal);
            put(-2, 3, -1, IRON);
            post(-1, -1, 2, STONE);
        } else {
            post(0, -1, 4, IRON);
            post(0, -2, 3, WOOD);
            for (int u = -1; u <= 1; u += 2) {
                post(u, -1, 2, WOOD);
                put(u, 4, -1, PLATE);
            }
            beam(-2, 1, 5, -1, WOOD);
            beam(1, 3, 6, -1, WOOD);
            put(0, 6, -1, signal);
            put(-2, 4, -1, PLATE);
            drop(-2, -1, 4, 1);
            post(3, -1, 1 + wear, ROOT);
            for (int y = 4; y <= 5; y++) put(3, y, -1, BRICK);
            put(2, 5, -1, IRON);
            put(2, 7, -1, CAP);
            post(3, -2, 1, MOSS);
        }
        rubble(PLATE);
    }

    private void waystation() {
        // The gable runs along the road. The ticket booth turns its canopy across it.
        for (int u = -2; u <= 2; u++) {
            post(u, -2, 1, u == -1 ? ARCHIVE : ROOT);
            put(u, 2, -2, Math.abs(u) == 2 ? WOOD : WINDOW);
            put(u, 3, -2, u == 0 ? SIGN : WOOD);
        }
        if (alternate) {
            post(-2, 1, 3, IRON);
            post(2, 1, 3, IRON);
            for (int v = -1; v <= 1; v++) {
                post(-1, v, 1, v == 1 ? ARCHIVE : WOOD);
                beam(-2, 2 - wear, 5, v - 1, PLATE);
            }
            for (int v = -2; v <= 1; v += 3) {
                beam(-3, 3 - wear, 4, v, IRON);
                beam(-3, 3 - wear, 4, v < 0 ? -3 : 2, CAP);
            }
            put(-2, 3, 0, signal);
        } else {
            for (int u = -2; u <= 2; u += 4) {
                post(u, 0, 3, WOOD);
                for (int v = -2; v <= 1; v++) {
                    put(u, 4, v, WOOD);
                    put(u + u / 2, 4, v, TILE);
                    put(u, 5, v, TILE);
                }
            }
            for (int v = -2; v <= 1; v++) {
                beam(-1, 1, 5, v, BRICK);
                put(0, 6, v, v == 1 ? SIGN : WOOD);
                if (v <= 1 - wear) put(0, 7, v, TILE);
            }
            beam(-1, 1, 4, -2, WOOD);
            put(-1, 4, 0, signal);
            beam(0, 1, 4, 0, WOOD);
            post(2, -1, 1, ROOT);
        }
        boards(MOSS);
    }

    private void logShed() {
        // Stacked timber follows the open long side of a lean-to or the spine of a split rack.
        if (alternate) {
            for (int v = -3; v <= 1; v++) {
                post(-2, v, v == 1 ? 2 - wear : 2, WOOD);
                post(-1, v, 1, WOOD);
                if (v < 0) post(0, v, 1, WOOD);
                if (v % 2 == 0) continue;
                for (int side = -1; side <= 1; side += 2) {
                    post(-1 + 2 * side, v, 2, ROOT);
                    put(-1 + 2 * side, 3, v, WOOD);
                    put(-1 + side, 3, v, WOOD);
                    put(-1 + side, 4, v, IRON);
                }
                put(-1, 4, v, WOOD);
            }
            for (int v = -3; v <= 1; v++) put(-1, 5, v, v == 1 ? signal : WOOD);
        } else {
            // The second tier rests on two crossbars. Leave daylight between the logs.
            for (int v = -2; v <= 1; v++) {
                if (v == -2 || v == 1) {
                    post(-3, v, 3, WOOD);
                    post(1, v, 4, WOOD);
                }
                post(-2, v, 1, WOOD);
                post(-1, v, 1, v == 1 ? ARCHIVE : WOOD);
                if (v == -1 || v == 1) beam(-2, -1, 2, v, IRON);
                put(-2, 3, v, WOOD);
                if (v < 1 - wear) put(-1, 3, v, WOOD);
                beam(-3, -2, 4, v, IRON);
                beam(-2, 0, 5, v, v == -2 || v == 1 ? WOOD : PLATE);
                beam(1, v == 1 ? 2 - wear : 2, 5, v, CAP);
            }
            post(-2, 2, 1, WOOD);
            put(-2, 3, 2, ARCHIVE);
            put(1, 4, 0, signal);
        }
        sleepers(ROOT);
    }

    private void brokenWall() {
        if (alternate) {
            // Two surviving panes in a stepped gable. The other side has fallen into the grass.
            for (int u = -3; u <= 2; u++) {
                int h = 3 - u;
                post(u, -2, h, u < 0 ? ROOT : MOSS);
                put(u, h + 1, -2, TILE);
            }
            post(-3, -1, 4, MOSS);
            for (int v = 0; v <= 1; v++) {
                post(-3, v, 1, ROOT);
                put(-3, 2, v, WINDOW);
                put(-3, 3, v, WOOD);
            }
            post(-3, 2, 3 - wear, ROOT);
            post(-2, 2, 1, MOSS);
            post(1, 0, 1 - wear, ROOT);
        } else {
            for (int side = -1; side <= 1; side += 2) {
                post(side * 2, -2, 4, ROOT);
                post(side * 3, -2, side < 0 ? 4 : 2, MOSS);
                post(side * 2, -1, 2 - wear, MOSS);
                put(side, 4, -2, STONE);
                put(side * 2, 5, -2, TILE);
            }
            beam(-1, 1, 5, -2, STONE);
            put(0, 6, -2, SIGN);
            put(-1, 6, -2, TILE);
            post(-3, -1, 2, ROOT);
            post(-3, 0, 1, ROOT);
            post(-2, 1, 1 - wear, MOSS);
        }
        rubble(ROOT);
    }

    private void windTower() {
        post(0, -2, 7, IRON);
        post(-1, -2, 3, BRICK);
        post(1, -2, 2 + wear, BRICK);
        post(0, -3, 2, STONE);
        post(-1, -1, 1, STONE);
        put(-1, 2, -1, SIGN);
        if (alternate) {
            // Opposing curved scoops rotate about a vertical shaft.
            for (int side = -1; side <= 1; side += 2) {
                for (int y = 4; y <= 7; y++) {
                    if (y == 4 || y == 7) put(side, y, -2, WOOD);
                    put(side * 2, y, -2, PLATE);
                    if (side < 0 || y > 4 + wear) put(side * 2, y, -2 + side, BRICK);
                }
                put(side, 8, -2, CAP);
            }
            put(0, 8, -2, signal);
            put(0, 9, -2, CAP);
        } else {
            // Three torn sails. The maintenance gallery wraps behind the rotor.
            put(0, 6, -1, IRON);
            put(0, 6, 0, SIGN);
            for (int y = 7; y <= 9; y++) put(0, y, 0, WOOD);
            put(-1, 8, 0, PLATE);
            if (wear == 0) put(-1, 9, 0, PLATE);
            for (int side = -1; side <= 1; side += 2) {
                put(side, 6, 0, WOOD);
                put(side, 5, 0, WOOD);
                put(2 * side, 5, 0, WOOD);
                put(2 * side, 4, 0, PLATE);
                put(3 * side, side < 0 ? 5 : 4, 0, PLATE);
            }
            beam(-3, -1, 4, -2, WOOD);
            beam(-3, 0, 4, -3, WOOD);
            beam(-3, -1, 5, -3, FENCE);
            post(-3, -3, 3, BRICK);
            put(-2, 3, -2, signal);
        }
        tiles(STONE);
    }

    private void kiln() {
        if (alternate) {
            // Recessed ash beds behind two projecting arch rims.
            for (int u = -3; u <= 3; u++) {
                boolean mouth = Math.abs(u) == 2;
                post(u, -2, 2, STONE);
                post(u, -1, mouth ? 0 : 2, BRICK);
                put(u, 3, -1, BRICK);
                if (u == 0) continue;
                if (mouth) {
                    put(u, 1, -1, GRATE);
                    put(u, 4, -1, TILE);
                } else post(u, 0, 2, STONE);
                put(u, 3, 0, mouth ? SIGN : BRICK);
            }
            beam(-2, 2, 3, -2, BRICK);
            beam(-1, 1, 4, -2, BRICK);
            for (int y = 5; y <= 8 - wear; y++) put(-1, y, -2, y == 6 ? PLATE : STONE);
            put(-1, 9 - wear, -2, CAP);
            post(-3, 1, 1 - wear, STONE);
            post(1, 1, 1, BRICK);
            put(1, 2, 1, TILE);
        } else {
            for (int u = -1; u <= 1; u++) {
                post(u, -3, 2, BRICK);
                if (u != 0) post(u, -1, 2, BRICK);
                for (int v = -3; v <= -1; v++) put(u, 3, v, BRICK);
            }
            for (int side = -1; side <= 1; side += 2) {
                post(2 * side, -2, 2, BRICK);
                put(2 * side, 3, -2, TILE);
                put(side, 4, -2, TILE);
            }
            post(0, -2, 1, STONE);
            put(0, 2, -2, LAMP);
            post(0, -1, 0, STONE);
            put(0, 1, -1, GRATE);
            put(0, 4, -2, PLATE);
            put(0, 5, -2, BRICK);
            put(0, 6, -2, CAP);
            post(-2, -1, 1 - wear, STONE);
            post(-3, -2, 1, BRICK);
            put(-3, 2, -2, TILE);
        }
        tiles(PLATE);
    }

    private void cistern() {
        if (alternate) {
            // Broad settling tank with sight glasses and a stepped overflow to one side.
            for (int u = -3; u <= 1; u++) {
                boolean rim = u == -3 || u == 1;
                post(u, -3, 2, BRICK);
                post(u, -2, rim ? 2 : 0, PLATE);
                post(u, -1, 1, PLATE);
                put(u, 2, -1, rim ? IRON : WINDOW);
                if (u != 0 || wear == 0) put(u, 3, -1, CAP);
            }
            for (int v = -3; v <= 1; v++) {
                post(2, v, (1 - v) / 2, STONE);
                put(2, 1 + (1 - v) / 2, v, TILE);
                if (v < 1) post(3, v, 1 + (1 - v) / 2, BRICK);
            }
            post(-3, 0, 1, STONE);
            put(-3, 2, 0, VALVE);
        } else {
            for (int u = -2; u <= 2; u++) {
                post(u, -3, 2, STONE);
                put(u, 3, -3, TILE);
            }
            for (int side = -1; side <= 1; side += 2) {
                for (int v = -2; v <= 0; v++) {
                    post(side * 3, v, 1, MOSS);
                    put(side * 3, 2, v, TILE);
                }
                post(side * 2, 1, 1, STONE);
                post(side, 2, side < 0 ? 1 : wear, MOSS);
            }
            post(-2, -2, 3, BRICK);
            put(-2, 4, -2, signal);
            put(-2, 3, -1, IRON);
            put(-2, 2, -1, VALVE);
            beam(-1, 1, 0, -2, MOSS);
        }
        rubble(BRICK);
    }

    private void landing() {
        // The broad end follows the bank. A narrow finger leads back to shore.
        for (int v = -3; v <= 1; v++) {
            if (v < 0) put(0, 0, v, WOOD);
            put(-1, 0, v, WOOD);
            if ((v > -3 || !alternate) && v < 1 - wear) put(1, 0, v, WOOD);
        }
        post(2, -3, 2, WOOD);
        post(2, -2, 1, FENCE);
        post(2, -1, 1, WOOD);
        post(-2, 1, 1, WOOD);
        post(-2, 0, 1, FENCE);
        if (alternate) {
            post(-2, -3, 4, WOOD);
            post(-2, -1, 3, WOOD);
            post(-2, -2, 2, ARCHIVE);
            post(1, -3, 4, WOOD);
            beam(-3, 2, 5, -3, PLATE);
            beam(-3, 2 - wear, 5, -2, CAP);
            beam(-3, 1, 4, -2, WOOD);
            beam(-3, 2 - wear, 4, -1, CAP);
            put(-1, 4, -3, signal);
        } else {
            for (int v = -3; v < 0; v++) {
                put(-2, 0, v, WOOD);
                post(-3, v, v == -2 ? 1 : 2 - wear, v == -2 ? FENCE : WOOD);
            }
            post(3, -3, 1, ARCHIVE);
            post(3, -2, 1, ROOT);
            put(2, 3, -3, signal);
            put(-1, 1, -3, ARCHIVE);
            put(-2, 1, -3, CAP);
        }
        boards(PLATE);
    }

    private void floodgate() {
        // Two splayed retaining walls flank either a hoisted gate or a pair of mitre leaves.
        for (int s = -1; s <= 1; s += 2) {
            post(3 * s, -2, 3, ROOT);
            post(3 * s, -1, 2, MOSS);
            post(3 * s, 0, s < 0 ? 1 : 1 - wear, STONE);
            post(2 * s, -3, 3, MOSS);
            post(2 * s, -2, alternate ? 4 : 5, IRON);
            if (alternate) {
                post(2 * s, -1, 3, WOOD);
                post(s, -1, 3, WOOD);
                post(s, 0, s < 0 ? 3 : 2 - wear, PLATE);
                put(2 * s, 4, -1, CAP);
                put(s, 4, -1, FENCE);
                put(2 * s, 5, -2, s < 0 ? signal : VALVE);
            } else {
                put(s, 5, -2, ROOT);
                drop(s, -2, 5, 2);
                post(s, -2, 2, WOOD);
                put(2 * s, 5, -1, PLATE);
            }
        }
        if (!alternate) {
            post(0, -2, 2, PLATE);
            beam(-3, 3, 6, -2, STONE);
            beam(-1, 1 - wear, 7, -2, CAP);
            put(0, 5, -2, signal);
            put(0, 4, -2, VALVE);
        }
        sleepers(PLATE);
    }

    private void terraceButtress() {
        // One cut retains a switchback over a drain, the other a straight flight under a stone arch.
        for (int i = 1; i <= 3; i++) post(0, -i, i, MOSS);
        if (alternate) {
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= 3; i++) post(side, -i, i, STONE);
                post(2 * side, -1, 5, ROOT);
                put(2 * side, 6, -1, TILE);
                put(side, 5, -1, MOSS);
                post(2 * side, -2, 3, STONE);
                post(3 * side, -1, 2 + side * wear, MOSS);
                put(side, 6, -1, STONE);
                put(side, 7, -1, TILE);
            }
            put(0, 6, -1, SIGN);
            put(0, 7, -1, BRICK);
            put(-2, 5, 0, signal);
            post(-2, 0, 2, MOSS);
        } else {
            for (int i = 1; i <= 3; i++) {
                post(-i, -3, 3, ROOT);
                post(-i, -2, Math.min(4, i + 2), STONE);
                post(-i, -1, i, ROOT);
            }
            beam(-3, -2, 5, -2, FENCE);
            post(1, -3, 3, ROOT);
            post(2, -3, 2, STONE);
            for (int u = 1; u <= 3; u += 2) post(u, -2, 2, STONE);
            post(2, -2, 1, FENCE);
            put(2, 2, -2, signal);
            beam(1, 3 - wear, 3, -2, MOSS);
            post(2, -1, 0, STONE);
            put(2, 1, -1, GRATE);
        }
        rubble(MOSS);
    }

    private void weighbridge() {
        if (alternate) {
            // A brick weigh house looks out onto the long iron bed.
            for (int v = -3; v <= 1; v++) {
                post(1, v, 1, PLATE);
                post(2, v, 1, IRON);
                if (v < 1 - wear) post(3, v, 1, FENCE);
            }
            for (int v = -2; v <= 0; v++) {
                for (int u = -3; u <= -1; u++) {
                    if (v == -1 && u == -2) continue;
                    post(u, v, 1, BRICK);
                    put(u, 2, v, u == -2 || v == -1 ? WINDOW : IRON);
                    put(u, 3, v, u == -2 && v == 0 ? SIGN : BRICK);
                }
                beam(-3, -1, 4, v, PLATE);
            }
            beam(-3, -1, 4, 1, CAP);
            put(-1, 3, 1, signal);
        } else {
            for (int u = -3; u <= 3; u++) {
                post(u, -2, 1, PLATE);
                post(u, -1, 1, WOOD);
                if (u < 2 - wear) post(u, -3, 1, FENCE);
            }
            for (int y = 2; y <= 5; y++) put(0, y, -2, IRON);
            beam(-3, 3, 6, -2, WOOD);
            put(0, 6, -1, signal);
            beam(-3, -1, 3, -2, PLATE);
            beam(1, 3, 4, -2, PLATE);
            for (int u = -3; u <= 3; u += 2) drop(u, -2, 6, u < 0 ? 2 : 1);
            put(-2, 4, -2, STONE);
        }
        sleepers(PLATE);
    }

    private void windVane() {
        post(0, -2, 6, alternate ? BRICK : IRON);
        for (int side = -1; side <= 1; side += 2) {
            post(side, -2, 2, ROOT);
            post(2 * side, -2, 1, MOSS);
            post(0, -2 + side, 1, STONE);
        }
        put(0, 6, -1, signal);
        if (alternate) {
            for (int side = -1; side <= 1; side += 2) {
                put(side, 3, -2, BRICK);
                put(side, 4, -2, TILE);
            }
            // Bent paddles all turn in the same direction. One has shed its tip.
            for (int side = -1; side <= 1; side += 2) {
                for (int i = 1; i <= 3; i++) {
                    put(side * i, 6, -1, i == 1 ? IRON : WOOD);
                    put(0, 6 + side * i, -1, i == 1 ? IRON : WOOD);
                    if (i > 1) {
                        put(-side, 6 + side * i, -1, PLATE);
                        if (side < 0 || i < 3 || wear == 0) put(side * i, 6 + side, -1, PLATE);
                    }
                }
            }
        } else {
            beam(-3, -1, 6, -1, WOOD);
            beam(1, 3, 6, -1, WOOD);
            for (int side = -1; side <= 1; side += 2) {
                put(-2, 6 + side, -1, PLATE);
                put(-1, 6 + side, -1, SIGN);
                put(-1, 6 + 2 * side, -1, PLATE);
                put(2, 6 + side, -1, WINDOW);
                put(3, 6 + side, -1, PLATE);
            }
            put(3, 8, -1, CAP);
            drop(3, -1, 5, 1 + wear);
        }
        rubble(STONE);
    }

    private void stockPen() {
        for (int u = -3; u <= 3; u++) post(u, -2, 1, u % 3 == 0 ? WOOD : FENCE);
        for (int v = -1; v <= 2; v++) {
            if (v != wear) post(3, v, 1, v == 2 ? WOOD : FENCE);
            post(-3, v, 1, v == 2 ? WOOD : FENCE);
        }
        if (alternate) {
            for (int u = -2; u <= 2; u++) {
                if (u != 0) post(u, 2, Math.abs(u) == 1 ? 2 : 1, Math.abs(u) == 1 ? WOOD : FENCE);
            }
            beam(-1, 1, 3, 2, WOOD);
            put(0, 4, 2, SIGN);
            for (int v = 0; v <= 1; v++) post(1, v, 1, FENCE);
            post(1, -1, 2, WOOD);
            for (int u = -2; u <= -1; u++) post(u, 0, 1, FENCE);
            post(-1, 1, 2, WOOD);
        } else {
            for (int v = -2; v <= 2; v++) {
                if (v == -2 || v == 2) put(-3, 2, v, WOOD);
                if (v == -1 || v == 2) post(-1, v, 3, WOOD);
                beam(-3, -2, 3, v, ROOT);
                beam(-2, -1, 4, v, TILE);
            }
            post(-2, 2, 1, FENCE);
            post(2, 2, 1, FENCE);
            post(1, 2, 2, WOOD);
        }
        put(1, 2, 1, signal);
        rubble(ROOT);
    }

    private void logSlide() {
        if (alternate) {
            // Short sleepers across the slope shed logs sideways.
            for (int u = -3; u <= 3; u++) {
                int h = 1 + (3 - u) / 2;
                for (int v = -3; v <= -1; v += 2) {
                    if (u % 2 != 0 || h == 1) post(u, v, h - 1, ROOT);
                    put(u, h, v, WOOD);
                }
                if (u == -2 || u == -1) put(u, h, -2, WOOD);
            }
            for (int v = -3; v <= 1 - wear; v++) put(-1, 4, v, v == -2 ? PLATE : WOOD);
            post(3, -2, 1, IRON);
            put(3, 2, -2, signal);
        } else {
            for (int v = -3; v <= 2; v++) {
                int h = 2 - Math.floorDiv(v, 2);
                for (int u = -3; u <= -1; u += 2) {
                    if (v % 2 != 0 || h == 1) post(u, v, h - 1, ROOT);
                    put(u, h, v, WOOD);
                }
                if (v % 2 != 0) put(-2, h, v, IRON);
            }
            for (int u = -3; u <= 1 - wear; u++) put(u, 4, -1, u == -2 ? PLATE : WOOD);
            put(-3, 5, -1, IRON);
            put(-1, 5, -1, IRON);
            post(-2, 2, 1, PLATE);
            put(-2, 2, 2, signal);
        }
        sleepers(WOOD);
    }

    private void sawbench() {
        for (int u = -3; u <= 3; u++) {
            post(u, -2, 1, PLATE);
            post(u, -1, 1, u % 2 == 0 ? IRON : WOOD);
            if (u < 1 - wear) put(u, 2, -1, u == -3 ? ARCHIVE : WOOD);
            if (u == 1 || u == 2) put(u, 2, -1, GRATE);
        }
        put(3, 2, -1, signal);
        if (alternate) {
            // Tension rods hang the blade above the cut. The guide uprights are braced at the back.
            for (int u = -2; u <= 2; u += 4) {
                post(u, -3, 2, ROOT);
                for (int y = 2; y <= 5; y++) put(u, y, -2, WOOD);
                put(u, 4, -3, IRON);
                drop(u / 2, -2, 6, 2);
            }
            beam(-2, 2, 6, -2, IRON);
            beam(-1, 1, 3, -2, IRON);
            put(0, 2, -2, WOOD);
            post(0, -3, 2, WOOD);
        } else {
            beam(-3, 3, 2, -2, IRON);
            beam(-2, 2, 3, -2, PLATE);
            beam(-1, 1, 4, -2, IRON);
            for (int i = 1; i <= 3; i++) {
                put(-i, 6 - i, -2, CAP);
                put(i, 6 - i, -2, CAP);
            }
            put(0, 5, -2, PLATE);
            put(0, 3, -1, SIGN);
            post(-2, 0, 1, IRON);
            post(-2, 1, 1, WOOD);
        }
        boards(ROOT);
    }

    private void resinTap() {
        if (alternate) {
            // The trunk is cut short. Each side has its own draw valve above a windowed receiver.
            for (int u = -1; u <= 1; u++) {
                post(u, -2, u < 0 ? 3 + wear : 3, WOOD);
                post(u, -3, 2, ROOT);
                put(u, 3, -1, u == 0 ? SIGN : WOOD);
            }
            for (int side = -1; side <= 1; side += 2) {
                post(side, -1, 1, PLATE);
                put(side, 2, -1, VALVE);
                post(2 * side, -1, 1, WOOD);
                put(2 * side, 2, -1, WINDOW);
                put(2 * side, 3, -1, CAP);
                post(2 * side, -2, 1, ROOT);
            }
            put(0, 2, -1, signal);
            post(-3, -2, 1, ROOT);
        } else {
            post(-1, -2, 7, WOOD);
            post(-2, -2, 4, WOOD);
            post(-1, -3, 3, ROOT);
            post(-3, -2, 1, ROOT);
            post(0, -2, 2, ROOT);
            beam(-3, -2, 5, -2, WOOD);
            put(-3, 6, -2, WOOD);
            beam(0, 1, 6, -2, WOOD);
            put(1, 7, -2, WOOD);
            put(1, 7, -1, WOOD);
            put(1, 8, -1, WOOD);
            post(-1, -1, 1, IRON);
            put(-1, 2, -1, VALVE);
            put(-1, 3, -1, signal);
            post(-2, -1, 2, ROOT);
            post(-2, 0, 1 + wear, ROOT);
            post(-1, 0, 1, PLATE);
            put(-1, 2, 0, GRATE);
        }
        rubble(ROOT);
    }

    private void canopyLookout() {
        if (alternate) {
            // Timber stilts carry a glazed watch room. A narrow balcony wraps round to the front.
            for (int v = -3; v <= -1; v++) {
                for (int u = -2; u <= 0; u++) {
                    boolean corner = u != -1 && v != -2;
                    if (corner) post(u, v, 4, WOOD);
                    if (v == -2 && u != -2) continue;
                    put(u, 6, v, corner ? WOOD : WINDOW);
                    put(u, 7, v, corner ? WOOD : WINDOW);
                }
                beam(-2, 1, 5, v, WOOD);
                beam(-2, 0, 8, v, ROOT);
                put(1, 6, v, FENCE);
            }
            beam(-3, 1, 8, 0, CAP);
            beam(-2, 1, 5, 0, WOOD);
            beam(-2 + wear, 1, 6, 0, FENCE);
            put(-2, 7, 0, signal);
            drop(1, 0, 5, 2);
        } else {
            post(-1, -2, 8, WOOD);
            post(-2, -2, 4, ROOT);
            post(-1, -1, 3, WOOD);
            post(2, 0, 2, WOOD);
            for (int v = -1; v <= 1; v++) {
                beam(-3, 0, 5, v, WOOD);
                beam(1, 3, 3, v, WOOD);
                put(-3, 6, v, FENCE);
                put(3, 4, v, FENCE);
            }
            beam(-2, -1 + wear, 6, 1, FENCE);
            put(1, 4, 0, WOOD);
            beam(-2, -1, 4, -1, WOOD);
            put(1, 3, 2, WOOD);
            post(2, 2, 2, ROOT);
            post(2, 3, 1, ROOT);
            put(-1, 7, -1, signal);
            beam(-3, -2, 7, -2, WOOD);
        }
        boards(ROOT);
    }

    private void sandBaffles() {
        if (alternate) {
            // Chevron in plan, with staggered trailing edges and a broken second line.
            for (int u = -3; u <= 3; u++) {
                int d = Math.abs(u);
                int h = 5 - d - (u > 1 ? wear : 0);
                post(u, -3 + d, h, BRICK);
                put(u, h + 1, -3 + d, TILE);
                if (d != 0) post(u, -4 + d, h, STONE);
            }
            for (int u = -3; u <= -1; u++) post(u, -u, -u, BRICK);
            post(2, 1, 1 - wear, BRICK);
        } else {
            for (int u = -3; u <= 3; u++) {
                post(u, -3, u > 1 ? 1 : 2, BRICK);
                if (u % 3 != 0) continue;
                int h = u == 0 ? 6 : u < 0 ? 4 : 4 - wear;
                post(u, -2, h, STONE);
                put(u, h + 1, -2, TILE);
                post(u, -1, h - 2, BRICK);
                put(u, h - 1, -1, TILE);
                if (u != 0) {
                    post(u, 0, 2, STONE);
                    post(u, 1, 1, BRICK);
                    put(u, 2, 1, TILE);
                }
            }
            post(-3, 2, 1 - wear, STONE);
        }
        rubble(BRICK);
    }

    private void sunDial() {
        for (int u = -3; u <= 3; u++) {
            int v = Math.max(-3, Math.abs(u) - 4);
            post(u, v, 0, STONE);
            put(u, 1, v, u == 0 ? signal : u % 2 == 0 ? TILE : CAP);
        }
        if (alternate) {
            // The vertical ring is split at its summit.
            for (int u = -2; u <= 2; u++) {
                post(u, -1, 1, BRICK);
                if (u == 0) continue;
                int h = Math.abs(u);
                put(u, h + 1, -1, PLATE);
                put(u, 7 - h, -1, PLATE);
                if (h == 1) {
                    put(u, 3, -1, IRON);
                    put(u, 5, -1, IRON);
                } else put(u, 4, -1, IRON);
            }
            put(0, 2, -1, SIGN);
            put(0, 3, -1, VALVE);
            put(-2, 2, -1, STONE);
            if (wear == 0) put(-1, 7, -1, CAP);
        } else {
            for (int u = -1; u <= 1; u++) post(u, -1, 1, BRICK);
            for (int i = 0; i <= 2; i++) {
                put(-i, 2 + i, -1, IRON);
                put(-i, 3 + i, -1, PLATE);
            }
            put(-2, 6, -1, CAP);
            for (int side = -1; side <= 1; side += 2) {
                post(3 * side, 0, 0, BRICK);
                put(3 * side, 1, 0, TILE);
                post(2 * side, 1, 0, STONE);
                if (side > 0 || wear == 0) put(2 * side, 1, 1, CAP);
            }
        }
        tiles(STONE);
    }

    private void condenserFins() {
        if (alternate) {
            // Thin upright fins stand broadside to the wind, with open channels between.
            for (int u = -3; u <= 3; u++) {
                post(u, -2, 1, STONE);
                if (u % 2 == 0) continue;
                int h = 4 - (u + 1) / 2;
                for (int y = 2; y <= h; y++) put(u, y, -2, PLATE);
                post(u, -1, h, IRON);
                put(u, h + 1, -1, CAP);
                put(u, h + 1, -2, CAP);
                if (u != 3 || wear == 0) post(u, -3, h - 1, PLATE);
            }
            post(-3, 0, 1, BRICK);
            put(-3, 2, 0, VALVE);
            put(-3, 3, 0, signal);
        } else {
            for (int side = -1; side <= 1; side += 2) {
                int x = 2 * side;
                int h = side < 0 ? 6 : 4;
                post(x, -2, h, IRON);
                post(x, -1, 1, BRICK);
                for (int y = 2; y <= h; y++) {
                    if (y % 2 != 0) put(x, y, -1, IRON);
                    else {
                        beam(x - 1, x + 1, y, -1, PLATE);
                        beam(x - 1, x + (y == 6 ? 1 - wear : 1), y, 0, GRATE);
                    }
                }
                put(x, h + 1, -2, CAP);
            }
            post(0, -2, 1, STONE);
            put(0, 2, -2, signal);
            put(0, 3, -2, VALVE);
        }
        tiles(PLATE);
    }

    private void solarStill() {
        // Two panes meet over a central trough, or one long pane drains over the edge.
        for (int u = -2; u <= 2; u++) {
            int h = alternate ? 2 + Math.abs(u) : 4 - u;
            if (Math.abs(u) == 2) {
                post(u, -3, h - 1, IRON);
                post(u, -1, h - 1, WOOD);
            } else {
                put(u, h - 1, -3, BRICK);
                if (h == 2) put(u, 0, -3, STONE);
            }
            put(u, h, -3, PLATE);
            put(u, h, -2, WINDOW);
            if (u != -2 || wear == 0) put(u, h, -1, WINDOW);
            if (alternate ? u != 0 : u < 2) put(u, h - 1, -2, WINDOW);
        }
        if (alternate) {
            post(0, -1, 1, STONE);
            beam(-2, 2, 0, -2, STONE);
            beam(-2, 2, 1, -2, BRICK);
            post(1, 0, 1, STONE);
            put(1, 2, 0, VALVE);
        } else {
            for (int v = -2; v <= 1; v++) post(3, v, 1, BRICK);
            post(2, 1, 1, STONE);
            put(2, 2, 1, VALVE);
        }
        tiles(MOSS);
    }

    private void paddleWheel() {
        // The same seven-block rim can drive a free bearing or the side of the pump house.
        for (int i = -3; i <= 3; i++) {
            int u = alternate ? -2 : i, v = alternate ? i : -2;
            int radius = Math.abs(i) < 2 ? 3 : Math.abs(i) == 2 ? 2 : 1;
            int low = 4 - radius, high = 4 + radius;
            if (low == 1) put(u, 0, v, MOSS);
            put(u, low, v, WOOD);
            put(u, high, v, WOOD);
            put(u, 4, v, i == 0 ? IRON : radius == 1 ? WOOD : FENCE);
            if (i == 0) {
                for (int y = 2; y <= 6; y++) if (y != 4) put(u, y, v, IRON);
                put(-1, 4, -1, signal);
            } else if (radius > 1) {
                put(u, low + 1, v, WOOD);
                put(u, high - 1, v, WOOD);
            } else if (i < 0 || wear == 0) {
                put(u + (alternate ? 1 : 0), 4, v + (alternate ? 0 : 1), PLATE);
            }
        }
        if (alternate) {
            beam(-1, 1, 4, 0, IRON);
            for (int v = -2; v <= 0; v++) {
                post(1, v, 3, ROOT);
                post(2, v, 2, MOSS);
                put(2, 3, v, v == -1 ? WINDOW : WOOD);
                if (v < 0) put(1, 4, v, PLATE);
                put(2, 4, v, PLATE);
                beam(0, 3 - wear, 5, v, CAP);
            }
        } else {
            post(0, -1, 3, ROOT);
            put(0, 4, -1, IRON);
            post(0, -3, 4, WOOD);
            put(0, 7, -1, PLATE);
            for (int s = -1; s <= 1; s += 2) post(2 * s, -1, s < 0 ? 2 : 1, MOSS);
        }
        boards(PLATE);
    }

    private void peatRack() {
        if (alternate) {
            // Open-sided gantry with bundles on a suspended slat table.
            for (int v = -3; v <= -1; v += 2) {
                for (int side = -1; side <= 1; side += 2) {
                    post(3 * side, v, 3, WOOD);
                    put(3 * side, 4, v, IRON);
                    put(3 * side, 5, v, CAP);
                    put(2 * side, 4, v, PLATE);
                    drop(2 * side, v, 4, 1);
                    put(2 * side, 2, v, IRON);
                }
                beam(-1, 1, 2, v, WOOD);
                beam(-1, 1 - wear, 3, v, ROOT);
            }
            beam(-2, 2, 2, -2, PLATE);
            for (int s = -1; s <= 1; s += 2) {
                put(s * 3, 4, -2, WOOD);
                put(s * 2, 4, -2, WOOD);
            }
            put(-3, 5, -2, signal);
            post(2, 0, 1, ROOT);
        } else {
            for (int v = -3; v <= 0; v++) {
                int h = 1 - v;
                for (int u = -3; u <= -1; u += 2) {
                    post(u, v, h - 1, FENCE);
                    put(u, h, v, WOOD);
                }
                put(-2, h, v, ROOT);
                if (h == 1) put(-2, 0, v, MOSS);
                put(-2, h + 1, v, GRATE);
                if (h > 1) {
                    post(2, v, h - 2, FENCE);
                    put(2, h - 1, v, WOOD);
                    if (h == 2) put(1, 0, v, MOSS);
                    put(1, h - 1, v, ROOT);
                    put(1, h, v, GRATE);
                }
            }
            post(3, -3, 2 - wear, ROOT);
            post(3, -2, 1, MOSS);
            put(-3, 5, -3, signal);
            post(-2, 1, 1, ROOT);
        }
        boards(ROOT);
    }

    private void ventStacks() {
        if (alternate) {
            // Stout copper-jacketed separator and a pair of risers.
            for (int v = -3; v <= -1; v++) {
                for (int u = -2; u <= 0; u++) {
                    post(u, v, 1, STONE);
                    put(u, 2, v, PLATE);
                    put(u, 3, v, v == -1 && u == -1 ? WINDOW : BRICK);
                    put(u, 4, v, PLATE);
                    if (v != -2 || u != -1) put(u, 5, v, CAP);
                }
            }
            for (int y = 5; y <= 7; y++) put(-1, y, -2, y == 7 ? PLATE : IRON);
            post(2, -2, 4 - wear, IRON);
            post(2, -1, 2, ROOT);
            put(2, 3, -1, signal);
            put(1, 2, -2, PLATE);
        } else {
            for (int u = -2; u <= 2; u += 2) {
                int height = u == 0 ? 8 : u < 0 ? 6 : 4 - wear;
                post(u, -2, 1, ROOT);
                for (int y = 2; y <= height; y++) put(u, y, -2, y == height || y == 3 ? PLATE : IRON);
                put(u, height, -3, CAP);
                put(u, height, -1, CAP);
                post(u, -1, 1, MOSS);
            }
            beam(-2, 2, 2, -1, IRON);
            put(-2, 3, -1, signal);
        }
        post(-2, 0, 1, STONE);
        put(-2, 2, 0, VALVE);
        post(-2, 1, 1, MOSS);
        put(-2, 2, 1, GRATE);
        rubble(PLATE);
    }

    private void groundedSkiff() {
        // Curled prow, shallow keel and a broken gunwale.
        for (int u = -2; u <= 2; u++) {
            post(u, -2, Math.abs(u) == 2 ? 2 : 1, WOOD);
            if (Math.abs(u) == 2) {
                put(u, 2, -3, WOOD);
                put(u, 2, -1, WOOD);
                put(u, 3, -2, WOOD);
            } else {
                post(u, -3, 2, WOOD);
                post(u, -1, 1, WOOD);
            }
        }
        put(-3, 3, -2, WOOD);
        put(-3, 4, -2, signal);
        put(3, 3, -2, PLATE);
        put(3, 4, -2, CAP);
        put(-1, 2, -1, CAP);
        if (wear == 0) put(1, 2, -1, alternate ? WOOD : CAP);
        if (alternate) {
            beam(0, 1, 2, -2, ARCHIVE);
            for (int v = -3; v <= -1; v++) {
                put(0, 3, v, WOOD);
                put(1, 3, v, WINDOW);
                beam(0, 2, 4, v, PLATE);
            }
            put(2, 5, -2, IRON);
            put(2, 6, -2, BRICK);
            put(2, 7, -2, CAP);
            put(0, 2, -1, WOOD);
        } else {
            for (int y = 2; y <= 8; y++) put(-1, y, -2, WOOD);
            beam(-2, 2, 7, -1, PLATE);
            for (int y = 4; y <= 6; y++) beam(-1, y - 5, y, -1, WINDOW);
            drop(2, -1, 7, 3 - wear);
            put(1, 2, -2, ARCHIVE);
        }
        rubble(MOSS);
    }

    private void lakeBeacon() {
        if (alternate) {
            // Stepped cantilever with a caged pendant light.
            post(-2, -2, 5, BRICK);
            post(-3, -2, 3, STONE);
            post(-2, -1, 2, ROOT);
            beam(-3, -1, 6, -2, PLATE);
            beam(-1, 0, 7, -2, IRON);
            beam(0, 2, 8, -2, PLATE);
            drop(1, -2, 8, 2);
            beam(0, 2, 5, -2, WOOD);
            put(1, 4, -2, LAMP);
            put(0, 4, -2, FENCE);
            put(2, 4, -2, FENCE);
            put(1, 3, -2, PLATE);
            post(-1, -2, 1, STONE);
            put(-1, 2, -2, signal);
        } else {
            for (int v = -3; v <= -1; v++) {
                for (int u = -1; u <= 1; u++) {
                    boolean corner = v != -2 && u != 0;
                    post(u, v, corner ? 1 : 2, MOSS);
                    if (!corner) {
                        put(u, 3, v, BRICK);
                        put(u, 4, v, STONE);
                        put(u, 5, v, BRICK);
                    }
                    put(u, 6, v, IRON);
                    put(u, 7, v, corner ? FENCE : u == 0 && v == -2 ? LAMP : WINDOW);
                    put(u, 8, v, corner ? TILE : BRICK);
                }
            }
            put(0, 9, -2, PLATE);
            post(-2, -2, 1, ROOT);
            put(-2, 2, -2, signal);
        }
        for (int v = -1; v <= 1 - wear; v++) post(2, v, 1, FENCE);
        post(2, 2 - wear, 2, WOOD);
        rubble(BRICK);
    }

    private void slipway() {
        for (int v = -3; v < 0; v++) put(0, 0, v, WOOD);
        for (int s = -1; s <= 1; s += 2) {
            for (int v = -3; v <= 1; v++) {
                int step = v < -1 ? 0 : 1;
                post(s, v, step, WOOD);
                if (v > -3 || s < 0 || wear == 0) put(s, step + 1, v, CAP);
            }
            if (alternate) {
                // Exposed hull ribs cradling a missing keel.
                for (int v = -3; v <= 1; v += 2) {
                    int h = v == -3 ? 1 : 2;
                    post(2 * s, v, h, WOOD);
                    put(3 * s, h, v, WOOD);
                    if (h == 1) put(3 * s, 0, v, MOSS);
                    put(3 * s, h + 1, v, WOOD);
                    if (v != -3 || s < 0) put(3 * s, h + 2, v, PLATE);
                }
                put(3 * s, 2, -2, WOOD);
                put(3 * s, 3, 0, WOOD);
            } else {
                post(-2, 2 * s, 3, IRON);
                post(-3, 2 * s, 2, MOSS);
                put(-2, 4, 2 * s, CAP);
                post(2, 2 * s, 1, WOOD);
                put(2, 2, 2 * s, s < 0 ? FENCE : signal);
            }
        }
        if (alternate) put(-3, 4, 0, signal);
        else {
            for (int v = -1; v <= 1; v++) {
                put(-2, 3, v, v == 0 ? SIGN : WOOD);
                put(-2, 4, v, v == 0 ? VALVE : CAP);
            }
            post(2, 1, 1, FENCE);
            post(2, 0, 1, FENCE);
        }
        sleepers(IRON);
    }

    private void bridgeStub() {
        if (alternate) {
            // One chain still holds a plank on the broken span.
            for (int side = -1; side <= 1; side += 2) {
                post(2 * side, -1, side < 0 ? 6 : 3, WOOD);
                post(2 * side, 0, 1, STONE);
                put(2 * side, 2, 0, FENCE);
                post(2 * side, -2, 1, ROOT);
                post(side, -1, 1, WOOD);
                post(side, -2, 1, WOOD);
            }
            post(0, -1, 1, WOOD);
            post(0, -2, 1, WOOD);
            beam(-2, -wear, 2, -3, WOOD);
            put(-2, 2, -2, IRON);
            put(-2, 6, -2, IRON);
            put(-2, 6, -3, WOOD);
            drop(-2, -3, 6, 3);
            put(-2, 7, -1, signal);
            put(2, 4, -1, CAP);
        } else {
            // The approach climbs the side of a lost deck, leaving one arch standing.
            for (int v = -3; v <= 1; v++) {
                if (v == 1 || v == -3) post(-2, v, 3, STONE);
                if (v == 0 || v == -2) put(-2, 3, v, BRICK);
                put(-2, 4, v, BRICK);
                if (v < 1 - wear) put(-2, 5, v, FENCE);
            }
            for (int i = 1; i <= 3; i++) post(1, 3 - i, i, BRICK);
            post(1, -1, 3, STONE);
            post(1, -3, 1 - wear, STONE);
            beam(-1, 1, 4, -1, BRICK);
            beam(-1, 0, 4, -2, WOOD);
            put(1, 5, -1, SIGN);
            put(-2, 5, 1, TILE);
        }
        boards(MOSS);
    }

    private void sandScreen() {
        if (alternate) {
            // Octagonal drum between two bearing blocks.
            for (int side = -1; side <= 1; side += 2) {
                post(3 * side, -2, 2, WOOD);
                put(3 * side, 3, -2, side < 0 ? signal : SIGN);
                post(3 * side, -1, 1 + wear, STONE);
            }
            for (int u = -2; u <= 2; u++) {
                boolean collar = Math.abs(u) == 2;
                post(u, -2, 1, BRICK);
                put(u, 2, -2, PLATE);
                put(u, 3, -2, IRON);
                put(u, 4, -2, collar ? PLATE : GRATE);
                put(u, 3, -1, collar ? IRON : FENCE);
                put(u, 3, -3, collar ? IRON : FENCE);
            }
            post(-2, -1, 1, ROOT);
            post(2, -1, 1, ROOT);
        } else {
            for (int v = -3; v <= -1; v++) {
                int h = 1 - v;
                for (int side = -1; side <= 1; side += 2) post(2 * side, v, h, WOOD);
                beam(-1, 1, h, v, GRATE);
            }
            beam(-2, 2 - wear, 5, -3, BRICK);
            put(-2, 5, -2, WOOD);
            put(-2, 6, -3, TILE);
            put(1, 6, -3, TILE);
            for (int u = -1; u <= 1; u++) post(u, -1, 1, BRICK);
            post(-2, 0, 1, BRICK);
            post(2, 0, 1, BRICK);
            put(-2, 2, 0, signal);
            put(2, 2, 0, TILE);
            post(-3, -3, 2, STONE);
            post(-3, -2, 1, STONE);
        }
        tiles(STONE);
    }
}
