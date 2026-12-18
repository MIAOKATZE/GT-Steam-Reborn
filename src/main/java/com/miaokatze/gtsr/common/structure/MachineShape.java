// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlocksTiered;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.withChannel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ObjIntConsumer;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.Pair;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.BlockState;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Glass;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Piece;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Rule;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Selection;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Witness;
import com.miaokatze.gtsr.common.workeffects.FireboxEffects;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GlassTier;

/** Data exported from the structure workbench. StructureLib owns all traversal and placement. */
public final class MachineShape {

    public static final String MAIN = "main";

    /** For a piece, the controller's index within its shape. For individual cells, signed ABC from the controller. */
    @Desugar
    public record Offsets(int a, int b, int c) {}

    @Desugar
    public record PieceSummary(int width, int height, int depth, Offsets offsets, Map<String, Integer> counts) {}

    @Desugar
    public record Summary(PieceSummary minimum, PieceSummary maximum, String dynamicChannel, int minLength,
        int maxLength) {}

    @Desugar
    public record Detection(int length, boolean unloaded) {}

    private final ReviewedGeometry geometry;
    private final Map<String, List<Offsets>> surfaces = new ConcurrentHashMap<>();
    private static final Map<String, MachineShape> SHAPES = new ConcurrentHashMap<>();

    private MachineShape(String id) {
        geometry = ReviewedGeometry.forDesign(id);
    }

    public static MachineShape of(ControllerRevision revision) {
        return of(revision.designId());
    }

    static MachineShape of(String id) {
        return SHAPES.computeIfAbsent(id, MachineShape::new);
    }

    public <T> void addTo(StructureDefinition.Builder<T> builder) {
        addTo(builder, null, null, null);
    }

    public <T> void addTo(StructureDefinition.Builder<T> builder, ToIntFunction<T> grade, ObjIntConsumer<T> setGrade) {
        addTo(builder, grade, setGrade, null);
    }

    /** Uppercase symbols are bound by the machine itself, alongside its hatch and casing rules. */
    public <T> void addTo(StructureDefinition.Builder<T> builder, ToIntFunction<T> grade, ObjIntConsumer<T> setGrade,
        IStructureElement<T> gradedGlass) {
        for (IChannelDefinition channel : channels()) builder.addChannel(channel);
        for (int i = 0; i < geometry.rules.length; i++) {
            Rule rule = geometry.rules[i];
            char symbol = symbol(i);
            if (symbol < 256) continue;
            IStructureElement<T> element = switch (rule.role) {
                case "glass" -> geometry.glass.grades.length == 1
                    ? glass(t -> geometry.glass.grades[0].tier, (t, ignored) -> {})
                    : Objects.requireNonNull(gradedGlass, geometry.id);
                case "singularity" -> new SingularitySeat<>(rule.block);
                case "decoration", "material" -> {
                    IStructureElement<T> base = rule.selection == null ? rule.block.element()
                        : tiered(rule.selection, grade, setGrade);
                    yield isFireboxRule(rule) ? FireboxEffects.wrap(base) : base;
                }
                default -> throw new IllegalArgumentException(geometry.id + ": " + rule.role);
            };
            builder.addElement(symbol, element);
        }
        for (Piece piece : geometry.pieces) builder.addShape(piece.name, layers(piece.name));
    }

    private static boolean isFireboxRule(Rule rule) {
        if (rule.selection != null) {
            for (BlockState state : rule.selection.choices) {
                if (FireboxEffects.isFireboxRegistry(state.registry, state.meta)) return true;
            }
            return false;
        }
        return rule.block != null && FireboxEffects.isFireboxRegistry(rule.block.registry, rule.block.meta);
    }

    private char symbol(int index) {
        String role = geometry.rules[index].role;
        if (role.startsWith("native:") || role.startsWith("port:")) return role.charAt(role.length() - 1);
        return switch (role) {
            case "air" -> '-';
            case "controller" -> '~';
            default -> (char) (256 + index);
        };
    }

    public String[][] layers(String name) {
        Piece piece = geometry.piece(name);
        String[][] layers = new String[piece.size[2]][piece.size[1]];
        char[] row = new char[piece.size[0]];
        int cursor = 0, index = 0;
        for (String[] slice : layers) for (int b = 0; b < slice.length; b++) {
            Arrays.fill(row, ' ');
            int end = index + row.length;
            while (cursor < piece.runs.length && piece.runs[cursor][0] < end) {
                int[] run = piece.runs[cursor];
                int stop = run[0] + run[1];
                Arrays.fill(row, Math.max(0, run[0] - index), Math.min(row.length, stop - index), symbol(run[2]));
                if (stop > end) break;
                cursor++;
            }
            slice[b] = new String(row);
            index = end;
        }
        return layers;
    }

    /** The first matching part establishes the grade even when a frame comes before the first casing. */
    private static <T> IStructureElement<T> tiered(Selection selection, ToIntFunction<T> grade,
        ObjIntConsumer<T> setGrade) {
        List<Pair<Block, Integer>> choices = new ArrayList<>();
        for (BlockState state : selection.choices) choices.add(Pair.of(state.block(), state.meta));
        return withChannel(
            normalizeChannel(selection.channel),
            ofBlocksTiered(
                (block, meta) -> OrdinarySteamMaterials.rank(choices, block, meta),
                choices,
                -1,
                setGrade::accept,
                grade::applyAsInt));
    }

    /** StructureLib collects the actual GT glass tier independently of the order of frames and windows. */
    public <T> IStructureElement<T> glass(ToIntFunction<T> tier, ObjIntConsumer<T> setTier) {
        Glass spec = geometry.glass;
        List<Pair<Block, Integer>> choices = new ArrayList<>();
        for (ReviewedGeometry.GlassGrade g : spec.grades) choices.add(Pair.of(g.block.block(), g.block.meta));
        IStructureElement<T> element = ofBlocksTiered(
            GlassTier::getGlassBlockTier,
            choices,
            -1,
            setTier::accept,
            tier::applyAsInt);
        return spec.grades.length == 1 ? element : withChannel(normalizeChannel(spec.channel), element);
    }

    /** Multiple material grades can share a glass tier. Only compare them after checkPiece succeeds. */
    public boolean matchesGlass(int materialGrade, int glassTier) {
        ReviewedGeometry.GlassGrade[] grades = geometry.glass.grades;
        return materialGrade > 0 && materialGrade <= grades.length && grades[materialGrade - 1].tier == glassTier;
    }

    static String normalizeChannel(String channel) {
        if (channel == null || channel.isEmpty()) return "";
        if ("master".equals(channel)) return GTSRStructureChannels.CASING.get();
        if ("lenght".equals(channel)) return GTSRStructureChannels.LENGTH.get();
        return channel;
    }

    List<IChannelDefinition> channels() {
        Map<String, IChannelDefinition> definitions = new LinkedHashMap<>();
        if (!geometry.dynamicChannel.isEmpty()) {
            String dynamic = normalizeChannel(geometry.dynamicChannel);
            definitions.put(dynamic, IChannelDefinition.bounded(dynamic, geometry.minLength, geometry.maxLength));
        }
        if (geometry.glass != null && geometry.glass.grades.length > 1) {
            registerChannel(definitions, geometry.glass.channel, geometry.glass.grades.length);
        }
        for (Rule rule : geometry.rules) {
            if (rule.selection != null && rule.selection.choices.length > 1) {
                registerChannel(definitions, rule.selection.channel, rule.selection.choices.length);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(definitions.values()));
    }

    private static void registerChannel(Map<String, IChannelDefinition> definitions, String rawChannel, int count) {
        if (count <= 1) return;
        String channel = normalizeChannel(rawChannel);
        if (channel.isEmpty()) return;
        IChannelDefinition existing = definitions.get(channel);
        if (existing == null || existing.getMaximumValue() == Integer.MAX_VALUE) {
            definitions.put(channel, IChannelDefinition.bounded(channel, 1, count));
        } else if (existing.getMaximumValue() < count) {
            definitions.put(channel, IChannelDefinition.bounded(channel, existing.getMinimumValue(), count));
        }
    }

    public Summary summary() {
        return new Summary(
            geometry.pieces[0].summary,
            geometry.pieces[geometry.pieces.length - 1].summary,
            geometry.dynamicChannel,
            geometry.minLength,
            geometry.maxLength);
    }

    public String piece(int length) {
        return geometry.pieceName(length);
    }

    public Offsets offsets(String piece) {
        return geometry.piece(piece).summary.offsets();
    }

    public int count(String piece, String role) {
        return geometry.piece(piece).summary.counts()
            .getOrDefault(role, 0);
    }

    public List<Offsets> coordinates(String name, String role) {
        Piece piece = geometry.piece(name);
        List<Offsets> positions = new ArrayList<>();
        for (int[] run : piece.runs) {
            String actual = geometry.rules[run[2]].role;
            if (!role.equals(actual) && !(role.equals("port") && actual.startsWith("port:"))) continue;
            for (int index = run[0]; index < run[0] + run[1]; index++) positions.add(piece.relative(index));
        }
        return Collections.unmodifiableList(positions);
    }

    public List<Offsets> topSurface(String name) {
        return surfaces.computeIfAbsent(name, ignored -> {
            Piece piece = geometry.piece(name);
            Offsets[] columns = new Offsets[piece.size[0] * piece.size[2]];
            for (int[] run : piece.runs) {
                String role = geometry.rules[run[2]].role;
                if (role.equals("air") || role.equals("singularity") || role.equals("controller")) continue;
                for (int index = run[0]; index < run[0] + run[1]; index++) {
                    int column = piece.c(index) * piece.size[0] + piece.a(index);
                    if (columns[column] == null) columns[column] = piece.relative(index);
                }
            }
            return Collections.unmodifiableList(
                Arrays.stream(columns)
                    .filter(Objects::nonNull)
                    .collect(Collectors.toList()));
        });
    }

    public Detection detectLength(IGregTechTileEntity tile, ExtendedFacing facing) {
        if (geometry.dynamicChannel.isEmpty()) return new Detection(1, false);
        World world = tile.getWorld();

        int[] xyz = new int[3];
        boolean possibleUnloaded = false;
        for (int i = geometry.pieces.length - 1; i >= 0; i--) {
            boolean matched = true;
            boolean unloaded = false;
            for (Witness witness : geometry.pieces[i].witnesses) {
                int[] abc = witness.abc;
                facing.getWorldOffset(abc, xyz);
                int x = tile.getXCoord() + xyz[0];
                int y = tile.getYCoord() + xyz[1];
                int z = tile.getZCoord() + xyz[2];
                if (y < 0 || y >= world.getHeight()) {
                    matched = false;
                    break;
                }
                if (!world.blockExists(x, y, z)) {
                    unloaded = true;
                } else if (!witness.block.element()
                    .check(null, world, x, y, z)) {
                        matched = false;
                        break;
                    }
            }
            if (matched && !unloaded) return new Detection(i + 1, false);
            if (matched) possibleUnloaded = true;
        }
        return new Detection(0, possibleUnloaded);
    }

    private static final class SingularitySeat<T> implements IStructureElementCheckOnly<T> {

        private final BlockState seat;

        SingularitySeat(BlockState seat) {
            this.seat = seat;
        }

        @Override
        public boolean check(T machine, World world, int x, int y, int z) {
            if (world.isAirBlock(x, y, z)) return true;
            if (world.getBlock(x, y, z) != seat.block() || !(machine instanceof IMetaTileEntity mte)) return false;
            IGregTechTileEntity owner = mte.getBaseMetaTileEntity();
            if (owner == null) return false;
            TileEntity node = world.getTileEntity(x, y, z);
            if (node instanceof TileRunawaySingularity runaway) return runaway.isManagedBy(owner);
            return node instanceof TileSpacetimeSingularity spacetime && spacetime.ownedBy(owner);
        }

        @Override
        public boolean couldBeValid(T machine, World world, int x, int y, int z, ItemStack trigger) {
            return check(machine, world, x, y, z);
        }

        @Override
        public PlaceResult survivalPlaceBlock(T machine, World world, int x, int y, int z, ItemStack trigger,
            AutoPlaceEnvironment env) {
            return check(machine, world, x, y, z) ? PlaceResult.SKIP : PlaceResult.REJECT;
        }
    }
}
