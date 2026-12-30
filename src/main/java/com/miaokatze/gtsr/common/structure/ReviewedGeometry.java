// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

import net.minecraft.block.Block;

import com.google.gson.Gson;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.common.structure.MachineShape.PieceSummary;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

/** Sparse, normalized geometry produced by tools/export_reviewed_structures.mjs. */
final class ReviewedGeometry {

    private static final Map<String, ReviewedGeometry> CACHE = new ConcurrentHashMap<>();

    private int format;
    String id;
    String dynamicChannel;
    int minLength;
    int maxLength;
    Glass glass;
    Rule[] rules;
    Piece[] pieces;

    static ReviewedGeometry forDesign(String id) {
        return CACHE.computeIfAbsent(id, ReviewedGeometry::load);
    }

    private static ReviewedGeometry load(String id) {
        if (!id.matches("[a-z0-9-]+")) throw new IllegalArgumentException(id);
        String resource = "/assets/gtsr/structures/reviewed/" + id + ".json.gz";
        try (InputStream stream = ReviewedGeometry.class.getResourceAsStream(resource)) {
            if (stream == null) throw new IOException("Resource is missing");
            try (
                InputStreamReader reader = new InputStreamReader(new GZIPInputStream(stream), StandardCharsets.UTF_8)) {
                ReviewedGeometry geometry = new Gson().fromJson(reader, ReviewedGeometry.class);
                if (geometry == null || geometry.format != 1
                    || !id.equals(geometry.id)
                    || geometry.minLength != 1
                    || geometry.pieces.length != geometry.maxLength
                    || geometry.rules.length == 0) {
                    throw new IOException("Invalid reviewed geometry header");
                }
                for (Rule rule : geometry.rules) rule.component = rule.componentKey();
                for (int i = 0; i < geometry.pieces.length; i++) {
                    Piece piece = geometry.pieces[i];
                    if (!piece.name.equals(geometry.pieceName(i + 1))) throw new IOException("Invalid piece order");
                    piece.prepare(geometry.rules);
                }
                return geometry;
            }
        } catch (IOException | RuntimeException e) {
            throw new IllegalStateException("Unable to load reviewed structure " + resource, e);
        }
    }

    String pieceName(int length) {
        if (dynamicChannel.isEmpty()) return MachineShape.MAIN;
        if (length < minLength || length > maxLength) throw new NoSuchElementException(id + " length " + length);
        return MachineShape.MAIN + '-' + length;
    }

    Piece piece(String name) {
        for (Piece piece : pieces) if (piece.name.equals(name)) return piece;
        throw new NoSuchElementException(id + ": " + name);
    }

    static final class Piece {

        String name;
        int[] size;
        int[] offset;
        int[][] runs;
        int[][] examples;
        Witness[] witnesses;
        transient PieceSummary summary;

        void prepare(Rule[] rules) throws IOException {
            if (size.length != 3 || offset.length != 3 || runs.length == 0 || witnesses == null) {
                throw new IOException("Invalid reviewed piece " + name);
            }
            for (int axis = 0; axis < size.length; axis++) {
                if (size[axis] < 1 || offset[axis] < 0 || offset[axis] >= size[axis]) {
                    throw new IOException("Invalid offset or size for " + name);
                }
            }
            Map<String, Integer> counts = new LinkedHashMap<>();
            int pieceVolume = Math.multiplyExact(Math.multiplyExact(size[0], size[1]), size[2]);
            int previousEnd = 0;
            for (int[] run : runs) {
                if (run.length != 3 || run[0] < previousEnd
                    || run[1] < 1
                    || run[0] > pieceVolume - run[1]
                    || run[2] < 0
                    || run[2] >= rules.length) {
                    throw new IOException("Invalid geometry run for " + name);
                }
                Rule rule = rules[run[2]];
                String role = rule.role;
                if (rule.component != null) counts.merge(rule.component, run[1], Integer::sum);
                counts.merge(role, run[1], Integer::sum);
                if (role.startsWith("port:")) counts.merge("port", run[1], Integer::sum);
                previousEnd = run[0] + run[1];
            }
            int controller = at(offset[0], offset[1], offset[2]);
            if (controller < 0 || !rules[controller].role.equals("controller") || counts.get("controller") != 1) {
                throw new IOException("Invalid controller for " + name);
            }
            summary = new PieceSummary(
                size[0],
                size[1],
                size[2],
                new Offsets(offset[0], offset[1], offset[2]),
                Collections.unmodifiableMap(counts));
        }

        int at(int a, int b, int c) {
            if (a < 0 || a >= size[0] || b < 0 || b >= size[1] || c < 0 || c >= size[2]) return -1;
            int index = (c * size[1] + b) * size[0] + a;
            int low = 0;
            int high = runs.length - 1;
            while (low <= high) {
                int middle = (low + high) >>> 1;
                int[] run = runs[middle];
                if (index < run[0]) high = middle - 1;
                else if (index >= run[0] + run[1]) low = middle + 1;
                else return run[2];
            }
            return -1;
        }

        int a(int index) {
            return index % size[0];
        }

        int b(int index) {
            return index / size[0] % size[1];
        }

        int c(int index) {
            return index / size[0] / size[1];
        }

        Offsets relative(int index) {
            return new Offsets(a(index) - offset[0], b(index) - offset[1], c(index) - offset[2]);
        }
    }

    static final class Rule {

        String role;
        BlockState block;
        boolean decorated;
        Selection selection;
        private transient String component;

        // Native and decorative cells can use the same part. Count the exported template once, before tier selection.
        private String componentKey() {
            if (block == null) return null;
            if (FireboxEffects.isFireboxRegistry(block.registry, block.meta)) return "firebox";
            return switch (block.registry) {
                case "gregtech:gt.blockcasings2" -> switch (block.meta) {
                        case 12, 13, 14, 15 -> "pipe";
                        case 2, 3, 4 -> "gear_box";
                        default -> null;
                    };
                case "gtsr:StainlessSteelPipeCasing" -> "pipe";
                case "gtsr:StainlessSteelGearbox" -> "gear_box";
                case "gtsr:StainlessSteelFirebox" -> "firebox";
                case "gregtech:gt.blockframes", "gregtech:bw.frames" -> "frame";
                default -> null;
            };
        }

    }

    static final class Selection {

        String channel;
        BlockState[] choices;
    }

    static final class Glass {

        String channel;
        GlassGrade[] grades;
    }

    static final class GlassGrade {

        int tier;
        BlockState block;
    }

    static final class Witness {

        int[] abc;
        BlockState block;
    }

    static final class BlockState {

        String registry;
        int meta;
        boolean extended;
        private transient volatile Block block;

        Block block() {
            Block result = block;
            if (result == null) block = result = Block.getBlockFromName(registry);
            return result;
        }

        <T> IStructureElement<T> element() {
            if (extended) {
                return StructureUtility.defer(() -> {
                    Block material = block();
                    return material == null ? StructureUtility.error() : StructureUtility.ofBlock(material, meta);
                });
            }
            int separator = registry.indexOf(':');
            return StructureUtility
                .ofBlockUnlocalizedName(registry.substring(0, separator), registry.substring(separator + 1), meta);
        }
    }
}
