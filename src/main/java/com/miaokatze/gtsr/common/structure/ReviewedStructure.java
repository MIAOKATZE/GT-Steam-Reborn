// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.structure;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.step;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

import com.github.bsideup.jabel.Desugar;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.AutoPlaceEnvironment;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElement.BlocksToPlace;
import com.gtnewhorizon.structurelib.structure.IStructureElementChain;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.gtnewhorizon.structurelib.util.ItemStackPredicate.NBTMode;
import com.miaokatze.gtsr.common.blocks.TileRunawaySingularity;
import com.miaokatze.gtsr.common.blocks.TileSpacetimeSingularity;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.BlockState;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Glass;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Piece;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Rule;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Selection;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Witness;

import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GlassTier;

/** Binds reviewed positions to the same StructureLib elements that implement each machine's native roles. */
public final class ReviewedStructure<T> implements IStructureDefinition<T> {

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

    private static final Map<String, List<IChannelDefinition>> EXPLICIT_CHANNELS_BY_DESIGN = new ConcurrentHashMap<>();

    private final ReviewedGeometry geometry;
    private final List<IChannelDefinition> channels;
    private final List<IChannelDefinition> explicitChannels;
    private final List<IStructureElement<T>> rules = new ArrayList<>();
    private final Set<IStructureElement<?>> ports = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Map<String, IStructureElement<T>[]> programs = new ConcurrentHashMap<>();
    private final Map<String, List<Offsets>> surfaces = new ConcurrentHashMap<>();
    private final Map<MaterialMask, String[][]> materialMasks = new ConcurrentHashMap<>();

    public static <T> ReviewedStructure<T> create(String design, IStructureDefinition<T> legacy) {
        return create(design, legacy, Collections.emptyMap());
    }

    public static <T> ReviewedStructure<T> create(String design, IStructureDefinition<T> legacy,
        Map<String, IStructureElement<T>> overrides) {
        return create(design, legacy, overrides, null);
    }

    public static <T> ReviewedStructure<T> create(String design, IStructureDefinition<T> legacy,
        Map<String, IStructureElement<T>> overrides, ToIntFunction<T> observedGrade) {
        return create(design, legacy, overrides, observedGrade, null);
    }

    public static <T> ReviewedStructure<T> create(String design, IStructureDefinition<T> legacy,
        Map<String, IStructureElement<T>> overrides, ToIntFunction<T> observedGrade, Consumer<T> onGlassPass) {
        return create(design, legacy, overrides, observedGrade, onGlassPass, null);
    }

    public static <T> ReviewedStructure<T> create(String design, IStructureDefinition<T> legacy,
        Map<String, IStructureElement<T>> overrides, ToIntFunction<T> observedGrade, Consumer<T> onGlassPass,
        Consumer<T> onDecoratedPortPass) {
        if (!(legacy instanceof StructureDefinition<?>)) {
            throw new IllegalArgumentException("A native StructureDefinition is required for " + design);
        }
        return new ReviewedStructure<>(
            ReviewedGeometry.forDesign(design),
            (StructureDefinition<T>) legacy,
            overrides,
            observedGrade,
            onGlassPass,
            onDecoratedPortPass);
    }

    private ReviewedStructure(ReviewedGeometry geometry, StructureDefinition<T> original,
        Map<String, IStructureElement<T>> overrides, ToIntFunction<T> observedGrade, Consumer<T> onGlassPass,
        Consumer<T> onDecoratedPortPass) {
        this.geometry = geometry;
        channels = channelDefinitions(geometry, original.getChannelDefinitions());
        explicitChannels = channelDefinitions(geometry, original.getExplicitChannelDefinitions());
        EXPLICIT_CHANNELS_BY_DESIGN.put(geometry.id, explicitChannels);
        Map<Character, IStructureElement<T>> nativeElements = original.getElements();
        for (Rule rule : geometry.rules) {
            IStructureElement<T> bound = bind(
                rule,
                nativeElements,
                overrides,
                observedGrade,
                onGlassPass,
                onDecoratedPortPass);
            if (rule.role.startsWith("port:")) ports.add(bound);
            rules.add(bound);
        }
    }

    public static Collection<IChannelDefinition> explicitChannels(String design) {
        List<IChannelDefinition> cached = EXPLICIT_CHANNELS_BY_DESIGN.get(design);
        if (cached != null) return cached;
        return channelDefinitions(ReviewedGeometry.forDesign(design), Collections.emptyList());
    }

    static String normalizeChannel(String channel) {
        if (channel == null || channel.isEmpty()) return "";
        if ("master".equals(channel)) return GTSRStructureChannels.CASING.get();
        if ("lenght".equals(channel)) return GTSRStructureChannels.LENGTH.get();
        return channel;
    }

    static int resolveChannelValue(Integer namedValue, Integer legacyAliasValue, int stackSize, int maxTier) {
        if (maxTier <= 1) return 1;
        int raw = namedValue != null ? namedValue : legacyAliasValue != null ? legacyAliasValue : stackSize;
        return Math.max(1, Math.min(maxTier, raw));
    }

    private static List<IChannelDefinition> channelDefinitions(ReviewedGeometry geometry,
        Collection<IChannelDefinition> original) {
        Map<String, IChannelDefinition> definitions = new LinkedHashMap<>();
        for (IChannelDefinition channel : original) {
            String normalized = normalizeChannel(channel.getChannel());
            if (normalized.isEmpty()) continue;
            IChannelDefinition def = normalized.equals(channel.getChannel()) ? channel
                : channel.getMaximumValue() == Integer.MAX_VALUE ? IChannelDefinition.unbounded(normalized)
                    : IChannelDefinition.bounded(normalized, channel.getMinimumValue(), channel.getMaximumValue());
            definitions.put(normalized, def);
        }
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

    private IStructureElement<T> bind(Rule rule, Map<Character, IStructureElement<T>> nativeElements,
        Map<String, IStructureElement<T>> overrides, ToIntFunction<T> observedGrade, Consumer<T> onGlassPass,
        Consumer<T> onDecoratedPortPass) {
        String role = rule.role;
        if (role.equals("controller")) return null; // The native walker skips the controller marker.
        if (role.equals("air")) return isAir();
        IStructureElement<T> override = overrides.get(role);
        if (role.equals("singularity")) return override == null ? new SingularitySeat<>(rule.block) : override;
        if (role.equals("glass")) {
            if (override != null) return override;
            IStructureElement<T> glass = new ReviewGlass<>(geometry.glass, observedGrade);
            return onGlassPass == null ? glass : StructureUtility.onElementPass(onGlassPass, glass);
        }
        if (role.equals("material") && rule.selection != null) {
            // A construction channel can own its own native setter (e.g. KPA voltage is independent of metal).
            IStructureElement<T> channel = overrides.get("material:" + normalizeChannel(rule.selection.channel));
            if (channel != null) return channel;
        }
        if (role.equals("decoration") || role.equals("material")) {
            return override == null ? literal(rule, observedGrade) : override;
        }
        char symbol = role.charAt(role.length() - 1);
        IStructureElement<T> nativeElement = override;
        if (nativeElement == null && role.startsWith("port:")) nativeElement = overrides.get("native:" + symbol);
        if (nativeElement == null) nativeElement = nativeElements.get(symbol);
        if (nativeElement == null) throw new IllegalStateException(geometry.id + " is missing native element " + role);
        if (role.startsWith("fixed:") && override == null) {
            IStructureElement<T>[] branches = branches(nativeElement);
            return branches[branches.length - 1];
        }
        if (role.startsWith("port:")) {
            if (!rule.decorated) return ofChain(nativeElement);
            IStructureElement<T>[] branches = branches(nativeElement);
            IStructureElement<T>[] decorated = Arrays.copyOf(branches, branches.length);
            // The last branch is the ordinary casing. Occupied port examples must still use the real hatch adders.
            IStructureElement<T> replacement = literal(rule, observedGrade);
            decorated[branches.length - 1] = onDecoratedPortPass == null ? replacement
                : StructureUtility.onElementPass(onDecoratedPortPass, replacement);
            return ofChain(decorated);
        }
        return nativeElement;
    }

    @SuppressWarnings("unchecked")
    private IStructureElement<T>[] branches(IStructureElement<T> element) {
        if (element instanceof IStructureElementChain<?>chain && chain.fallbacks().length >= 2) {
            return (IStructureElement<T>[]) chain.fallbacks();
        }
        throw new IllegalStateException(geometry.id + " requires separate native hatch and casing branches");
    }

    private IStructureElement<T> literal(Rule rule, ToIntFunction<T> observedGrade) {
        Selection selection = rule.selection;
        if (selection == null) return rule.block.element();
        Objects.requireNonNull(observedGrade, geometry.id + " requires its formed material grade");
        List<IStructureElement<T>> choices = new ArrayList<>();
        for (BlockState block : selection.choices) choices.add(block.element());
        // StructureLib's single BiFunction forwards getBlocksToPlace too. Only check() passes no trigger.
        return StructureUtility.defer((machine, trigger) -> {
            int grade = trigger == null ? observedGrade.applyAsInt(machine)
                : triggerGrade(trigger, selection.channel, choices.size());
            return grade >= 1 && grade <= choices.size() ? choices.get(grade - 1) : StructureUtility.error();
        });
    }

    public static Summary summary(String design) {
        return summary(ReviewedGeometry.forDesign(design));
    }

    public Summary summary() {
        return summary(geometry);
    }

    private static Summary summary(ReviewedGeometry geometry) {
        return new Summary(
            geometry.pieces[0].summary,
            geometry.pieces[geometry.pieces.length - 1].summary,
            geometry.dynamicChannel,
            geometry.minLength,
            geometry.maxLength);
    }

    public PieceSummary describe(String piece) {
        return geometry.piece(piece).summary;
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

    /** The same C/B/A order and offsets consumed by GTStructureUtility.fillStructureWithWater. */
    public String[][] materialShape(String name, String role, char marker) {
        return materialMasks.computeIfAbsent(new MaterialMask(name, role, marker), this::compileMaterialShape);
    }

    private String[][] compileMaterialShape(MaterialMask maskInfo) {
        Piece piece = geometry.piece(maskInfo.piece());
        char[][][] mask = new char[piece.size[2]][piece.size[1]][piece.size[0]];
        for (char[][] slice : mask) for (char[] row : slice) Arrays.fill(row, ' ');
        for (int[] run : piece.runs) {
            if (!maskInfo.role()
                .equals(geometry.rules[run[2]].role)) continue;
            for (int index = run[0]; index < run[0] + run[1]; index++) {
                mask[piece.c(index)][piece.b(index)][piece.a(index)] = maskInfo.marker();
            }
        }
        String[][] shape = new String[piece.size[2]][piece.size[1]];
        for (int c = 0; c < shape.length; c++) for (int b = 0; b < shape[c].length; b++) {
            shape[c][b] = new String(mask[c][b]);
        }
        return shape;
    }

    @Desugar
    private record MaterialMask(String piece, String role, char marker) {}

    public boolean isPort(IStructureElement<?> element) {
        return ports.contains(element);
    }

    public Detection detectLength(IGregTechTileEntity tile, ExtendedFacing facing) {
        if (geometry.dynamicChannel.isEmpty()) return new Detection(1, false);
        World world = tile.getWorld();
        Map<Offsets, ProbeResult> sampled = new HashMap<>();
        int[] xyz = new int[3];
        boolean possibleUnloaded = false;
        for (int i = geometry.pieces.length - 1; i >= 0; i--) {
            boolean matched = true;
            boolean unloaded = false;
            for (Witness witness : geometry.pieces[i].witnesses) {
                int[] abc = witness.abc;
                Offsets key = new Offsets(abc[0], abc[1], abc[2]);
                ProbeResult probe = sampled.computeIfAbsent(key, unused -> {
                    facing.getWorldOffset(abc, xyz);
                    int x = tile.getXCoord() + xyz[0];
                    int y = tile.getYCoord() + xyz[1];
                    int z = tile.getZCoord() + xyz[2];
                    if (y < 0 || y >= world.getHeight()) return new ProbeResult(null, 0, 0, false);
                    if (!world.blockExists(x, y, z)) return new ProbeResult(null, 0, 0, true);
                    Block block = world.getBlock(x, y, z);
                    return new ProbeResult(
                        block,
                        world.getBlockMetadata(x, y, z),
                        block.getDamageValue(world, x, y, z),
                        false);
                });
                if (probe.unloaded()) unloaded = true;
                else if (probe.block() == null || probe.block() != witness.block.block()
                    || (witness.block.extended ? probe.damage() : probe.meta()) != witness.block.meta) {
                        matched = false;
                        break;
                    }
            }
            if (matched && !unloaded) return new Detection(i + 1, false);
            if (matched) possibleUnloaded = true;
        }
        return new Detection(0, possibleUnloaded);
    }

    @Desugar
    private record ProbeResult(Block block, int meta, int damage, boolean unloaded) {}

    @Override
    public Collection<IChannelDefinition> getChannelDefinitions() {
        return channels;
    }

    @Override
    public Collection<IChannelDefinition> getExplicitChannelDefinitions() {
        return explicitChannels;
    }

    @Override
    public IStructureElement<T>[] getStructureFor(String name) {
        return programs.computeIfAbsent(name, key -> compile(geometry.piece(key)));
    }

    @Override
    public boolean isContainedInStructure(String name, int a, int b, int c) {
        return geometry.piece(name)
            .at(a, b, c) >= 0;
    }

    @SuppressWarnings("unchecked")
    private IStructureElement<T>[] compile(Piece piece) {
        List<IStructureElement<T>> program = new ArrayList<>();
        append(program, piece, false);
        // Native tier setters run before tier-dependent decoration and generic observation glass.
        if (geometry.glass != null || Arrays.stream(geometry.rules)
            .anyMatch(Rule::afterTierResolution)) {
            program.add(new ResetNavigation<>());
            append(program, piece, true);
        }
        return program.toArray(new IStructureElement[0]);
    }

    private void append(List<IStructureElement<T>> program, Piece piece, boolean afterTierResolution) {
        int previousA = 0, previousB = 0, previousC = 0;
        for (int[] run : piece.runs) {
            IStructureElement<T> element = rules.get(run[2]);
            if (element == null || geometry.rules[run[2]].afterTierResolution() != afterTierResolution) continue;
            for (int index = run[0]; index < run[0] + run[1]; index++) {
                int a = piece.a(index), b = piece.b(index), c = piece.c(index);
                if (c != previousC) program.add(step(a, b, c - previousC));
                else if (b != previousB) program.add(step(a, b - previousB, 0));
                else if (a != previousA) program.add(step(a - previousA, 0, 0));
                program.add(element);
                previousA = a + 1;
                previousB = b;
                previousC = c;
            }
        }
    }

    /** The native walker resets these axes to the supplied piece origin before visiting the next element. */
    private static final class ResetNavigation<T> implements IStructureElementCheckOnly<T> {

        @Override
        public boolean check(T machine, World world, int x, int y, int z) {
            return true;
        }

        @Override
        public int getStepA() {
            return 0;
        }

        @Override
        public boolean resetA() {
            return true;
        }

        @Override
        public boolean resetB() {
            return true;
        }

        @Override
        public boolean resetC() {
            return true;
        }

        @Override
        public boolean isNavigating() {
            return true;
        }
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

    static int triggerGrade(ItemStack trigger, String channel, int grades) {
        if (grades <= 1 || trigger == null) return 1;
        String effective = normalizeChannel(channel);
        Integer named = !effective.isEmpty() && ChannelDataAccessor.hasSubChannel(trigger, effective)
            ? ChannelDataAccessor.getChannelData(trigger, effective)
            : null;
        Integer legacyAlias = named == null && GTSRStructureChannels.LENGTH.get()
            .equals(effective) && ChannelDataAccessor.hasSubChannel(trigger, "lenght")
                ? ChannelDataAccessor.getChannelData(trigger, "lenght")
                : null;
        return resolveChannelValue(named, legacyAlias, trigger.stackSize, grades);
    }

    private static final class ReviewGlass<T> implements IStructureElement<T> {

        private final Glass spec;
        private final ToIntFunction<T> observedGrade;
        private final List<IStructureElement<T>> defaults = new ArrayList<>();
        private final Map<Integer, BlocksToPlace> options = new ConcurrentHashMap<>();

        ReviewGlass(Glass spec, ToIntFunction<T> observedGrade) {
            this.spec = Objects.requireNonNull(spec, "Missing generic glass policy");
            this.observedGrade = spec.grades.length == 1 ? ignored -> 1
                : Objects.requireNonNull(observedGrade, "A tiered structure requires its formed material grade");
            for (ReviewedGeometry.GlassGrade grade : spec.grades) defaults.add(grade.block.element());
        }

        private boolean matches(World world, int x, int y, int z, int grade) {
            return grade >= 1 && grade <= spec.grades.length
                && Objects.equals(
                    spec.grades[grade - 1].tier,
                    GlassTier.getGlassBlockTier(world.getBlock(x, y, z), world.getBlockMetadata(x, y, z)));
        }

        @Override
        public boolean check(T machine, World world, int x, int y, int z) {
            return matches(world, x, y, z, observedGrade.applyAsInt(machine));
        }

        @Override
        public boolean couldBeValid(T machine, World world, int x, int y, int z, ItemStack trigger) {
            return matches(world, x, y, z, triggerGrade(trigger, spec.channel, spec.grades.length));
        }

        @Override
        public boolean spawnHint(T machine, World world, int x, int y, int z, ItemStack trigger) {
            int grade = triggerGrade(trigger, spec.channel, spec.grades.length);
            return defaults.get(grade - 1)
                .spawnHint(machine, world, x, y, z, trigger);
        }

        @Override
        public boolean placeBlock(T machine, World world, int x, int y, int z, ItemStack trigger) {
            int grade = triggerGrade(trigger, spec.channel, spec.grades.length);
            return matches(world, x, y, z, grade) || defaults.get(grade - 1)
                .placeBlock(machine, world, x, y, z, trigger);
        }

        @Override
        public BlocksToPlace getBlocksToPlace(T machine, World world, int x, int y, int z, ItemStack trigger,
            AutoPlaceEnvironment env) {
            int grade = triggerGrade(trigger, spec.channel, spec.grades.length);
            return options.computeIfAbsent(grade, ignored -> {
                List<ItemStack> items = new ArrayList<>();
                BlocksToPlace preferred = defaults.get(grade - 1)
                    .getBlocksToPlace(machine, world, x, y, z, trigger, env);
                preferred.getStacks()
                    .forEach(items::add);
                int tier = spec.grades[grade - 1].tier;
                for (var candidate : GlassTier.getGlassList()) {
                    Block block = candidate.getLeft();
                    int meta = candidate.getRight();
                    if (Objects.equals(tier, GlassTier.getGlassBlockTier(block, meta))) {
                        BlocksToPlace.create(block, meta)
                            .getStacks()
                            .forEach(items::add);
                    }
                }
                return BlocksToPlace.create(items);
            });
        }

        @Override
        public PlaceResult survivalPlaceBlock(T machine, World world, int x, int y, int z, ItemStack trigger,
            AutoPlaceEnvironment env) {
            if (couldBeValid(machine, world, x, y, z, trigger)) return PlaceResult.SKIP;
            for (ItemStack candidate : getBlocksToPlace(machine, world, x, y, z, trigger, env).getStacks()) {
                if (env.getSource()
                    .takeOne(candidate, true)) {
                    return StructureUtility.survivalPlaceBlock(
                        candidate,
                        NBTMode.EXACT,
                        candidate.stackTagCompound,
                        false,
                        world,
                        x,
                        y,
                        z,
                        env.getSource(),
                        env.getActor(),
                        env.getChatter());
                }
            }
            int grade = triggerGrade(trigger, spec.channel, spec.grades.length);
            return defaults.get(grade - 1)
                .survivalPlaceBlock(machine, world, x, y, z, trigger, env);
        }
    }
}
