// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.structure;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraft.world.ChunkCoordIntPair;
import net.minecraft.world.World;

import org.apache.commons.lang3.tuple.Pair;

import com.gtnewhorizon.structurelib.CommonProxy;
import com.gtnewhorizon.structurelib.StructureLib;
import com.gtnewhorizon.structurelib.alignment.constructable.ChannelDataAccessor;
import com.gtnewhorizon.structurelib.alignment.enumerable.ExtendedFacing;
import com.gtnewhorizon.structurelib.structure.IChannelDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.IStructureElement;
import com.gtnewhorizon.structurelib.structure.IStructureElementCheckOnly;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.structure.StructureUtility;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.BlockState;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Piece;
import com.miaokatze.gtsr.common.structure.ReviewedGeometry.Rule;

import cpw.mods.fml.common.registry.GameData;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.util.GlassTier;
import sun.misc.Unsafe;

/** Runs the original StructureLib walker in a sparse world, without a Minecraft client or server. */
public final class ReviewedStructureContracts {

    private static final int Y = 100;
    private static final ExtendedFacing[] FACINGS = { ExtendedFacing.NORTH_NORMAL_NONE, ExtendedFacing.EAST_NORMAL_NONE,
        ExtendedFacing.SOUTH_NORMAL_NONE, ExtendedFacing.WEST_NORMAL_NONE };
    private static int blockId = 1000;
    private static Unsafe allocator;

    public static void main(String[] names) throws ReflectiveOperationException {
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        Method enter = com.miaokatze.gtsr.ContractSupport.method(bootstrap, "enter", String.class, String[].class);
        if (!(Boolean) enter.invoke(null, ReviewedStructureContracts.class.getName(), names)) return;
        Set<String> active = activeDesigns();
        if (names.length == 0) names = active.toArray(new String[0]);
        require(
            names.length == active.size() && active.equals(new HashSet<>(Arrays.asList(names))),
            "Expected each active multiblock exactly once");
        allocator = com.miaokatze.gtsr.ContractSupport.unsafe();
        Field proxy = com.miaokatze.gtsr.ContractSupport.field(StructureLib.class, "proxy");
        proxy.set(null, allocator.allocateInstance(HintRecorder.class));
        GlassTier.addCustomGlass(Blocks.stained_glass, 15, 8, 31);
        for (String name : names) register(ReviewedGeometry.forDesign(name));
        int walked = 0;
        for (String name : names) walked += verify(ReviewedGeometry.forDesign(name));
        require(walked == 344, "Expected 86 structure pieces in four facings, got " + walked);
        System.out.println("ReviewedStructureContracts passed " + walked + " native walks");
    }

    private static Set<String> activeDesigns() {
        Set<String> designs = new LinkedHashSet<>();
        Map<Integer, Integer> slots = new HashMap<>();
        for (ControllerRevision revision : ControllerRevision.values()) {
            MetaTileEntityID active = MetaTileEntityID.valueOf(revision.name() + "_NEW");
            int base = active.ID - active.relativeId();
            require(
                revision.newId() == active.ID && ControllerRevision.byMeta(active.ID) == revision
                    && ControllerRevision.isNewMeta(active.ID)
                    && ControllerRevision.configuredNewMeta(14700 + active.relativeId()) == active.ID,
                "Active ID does not resolve to the bundled controller " + revision);
            require(
                slots.put(revision.oldId() - base, active.relativeId()) == null
                    && ControllerRevision.byMeta(revision.oldId()) == null
                    && !ControllerRevision.isNewMeta(revision.oldId()),
                "Retired ID is duplicated or still selects a controller " + revision);
            require(
                designs.add(revision.designId()) && MachineShape.of(revision) == MachineShape.of(revision.designId()),
                "Missing or duplicate active shape " + revision);
        }
        require(designs.size() == 24, "Expected all reviewed multiblocks");
        for (int id = 0; id < MetaTileEntityID.MAX_ALLOWED_RELATIVE_EXCLUSIVE; id++) {
            int active = -1;
            if (id >= 50 && id <= 52) active = id + 3;
            if (id >= 100 && id <= 109) active = id + 10;
            if (id >= 150 && id <= 155) active = id + 9;
            if (id == 157) active = 165;
            if (id >= 200 && id <= 203) active = id + 14;
            require(
                slots.getOrDefault(id, -1) == active && MetaTileEntityID.isRetiredController(id) == (active != -1),
                "Unexpected controller reservation at relative ID " + id);
        }
        for (MetaTileEntityID id : MetaTileEntityID.values())
            require(!slots.containsKey(id.relativeId()), "Active machine occupies retired controller slot " + id);
        return designs;
    }

    private static void register(ReviewedGeometry geometry) throws ReflectiveOperationException {
        for (Rule rule : geometry.rules) {
            if (!rule.role.equals("controller")) register(rule.block);
            if (rule.selection != null) for (BlockState state : rule.selection.choices) register(state);
        }
        if (geometry.glass != null) for (var grade : geometry.glass.grades) {
            register(grade.block);
            GlassTier.addCustomGlass(grade.block.block(), grade.block.meta, grade.tier, 0);
        }
    }

    private static void register(BlockState state) throws ReflectiveOperationException {
        if (state == null || state.block() != null) return;
        Object registry = GameData.getBlockRegistry();
        Method add = registry.getClass()
            .getDeclaredMethod("addObjectRaw", int.class, String.class, Object.class);
        add.setAccessible(true);
        add.invoke(registry, blockId++, state.registry, new Block(Material.iron) {

            @Override
            public int getDamageValue(World world, int x, int y, int z) {
                return world.getBlockMetadata(x, y, z);
            }
        });
    }

    private static void verifyHubStorage(MachineShape shape, int portsPerRow) {
        MachineShape.Summary summary = shape.summary();
        require(summary.minLength() == 1 && summary.maxLength() == 30, "Hub height range");
        for (int height = 1; height <= 30; height++) {
            String piece = shape.piece(height);
            require(
                shape.offsets(piece)
                    .equals(new Offsets(7, height + 3, 0))
                    && shape.count(piece, "port:A") == portsPerRow * (height + 1),
                "Incorrect hub controller offset or storage ports for " + piece);
        }
    }

    private static int verify(ReviewedGeometry data) throws ReflectiveOperationException {
        Map<Character, Rule> symbols = new HashMap<>();
        Set<Character> portLetters = new HashSet<>();
        for (Rule rule : data.rules) {
            if (rule.role.startsWith("port:")) portLetters.add(rule.role.charAt(rule.role.length() - 1));
            if (rule.role.contains(":") && !rule.decorated) symbols.put(rule.role.charAt(rule.role.length() - 1), rule);
        }
        MachineShape shape = MachineShape.of(data.id);
        if (data.id.equals(ControllerRevision.WATER_HUB_ARRAY.designId())) verifyHubStorage(shape, 12);
        if (data.id.equals(ControllerRevision.STEAM_HUB_ARRAY.designId())) verifyHubStorage(shape, 6);
        if (data.id.equals("air-compressor-new")) {
            require(
                shape.count("main", "pipe") == 18 && shape.count("main", "frame") == 32,
                "Native and decorative parts");
        }
        if (data.id.equals("thermo-chemical-dense-steam-generator-dev")) {
            require(
                shape.count("main", "pipe") == 237 && shape.count("main", "gear_box") == 30
                    && shape.count("main", "firebox") == 48,
                "Stainless steel parts");
        }
        StructureDefinition.Builder<Machine> builder = StructureDefinition.builder();
        IStructureElement<Machine> glassElement = null;
        if (data.glass != null && data.glass.grades.length > 1) {
            glassElement = shape.glass(machine -> machine.glassTier, (machine, tier) -> machine.glassTier = tier);
            verifyGlassOrder(data, shape, glassElement);
        }
        shape.addTo(builder, machine -> machine.grade, (machine, tier) -> machine.grade = tier, glassElement);
        for (var entry : symbols.entrySet()) {
            char symbol = entry.getKey();
            IStructureElement<Machine> block = StructureUtility.onElementPass(machine -> {
                machine.grade = machine.target;
                machine.nativeChecks++;
            }, entry.getValue().block.element());
            IStructureElement<Machine> casing = StructureUtility
                .onlyIf(machine -> machine.grade == -1 || machine.grade == machine.target, block);
            IStructureElementCheckOnly<Machine> hatch = (machine, world, x, y, z) -> {
                if (world.getBlock(x, y, z) != Blocks.hopper) return false;
                machine.hatches++;
                return true;
            };
            builder.addElement(symbol, portLetters.contains(symbol) ? StructureUtility.ofChain(hatch, casing) : casing);
        }
        IStructureDefinition<Machine> structure = builder.build();
        require(structure instanceof StructureDefinition<?>, data.id + " must use native StructureLib");
        require(
            builder.getShapes()
                .size() == data.pieces.length,
            data.id + " unexpected piece count");
        verifyChannelContract(structure, data);
        verifyPortAndExampleContract(data);
        verifyAirContract(data);
        int walked = 0;
        for (int size = data.minLength; size <= data.maxLength; size++) {
            Piece piece = data.piece(shape.piece(size));
            require(data.dynamicChannel.isEmpty() || piece.witnesses.length > 0, data.id + " missing length witnesses");
            int nativeCells = piece.summary.counts()
                .entrySet()
                .stream()
                .filter(
                    entry -> entry.getKey()
                        .startsWith("native:")
                        || entry.getKey()
                            .startsWith("port:"))
                .mapToInt(Map.Entry::getValue)
                .sum();
            int volume = piece.size[0] * piece.size[1] * piece.size[2];
            for (int i = 0; i < volume; i++) {
                int a = piece.a(i), b = piece.b(i), c = piece.c(i);
                if (structure.isContainedInStructure(piece.name, a, b, c) != (piece.at(a, b, c) >= 0)) {
                    throw new AssertionError(data.id + " " + piece.name + " wrong occupied cell at index " + i);
                }
            }
            for (ExtendedFacing facing : FACINGS) {
                // Straddle both negative and positive chunk boundaries, including unfinished variable-length builds.
                MachineUpdates.Watch watch = new MachineUpdates.Watch(null, -17, Y, 15, facing, data.pieces, structure);
                Set<Long> chunks = new HashSet<>();
                for (long key : watch.keys) chunks.add(key);
                require(!watch.contains(-17, Y, 15) && !watch.contains(-17, Y + 512, 15), "self or outside update");
                Machine machine = new Machine();
                SparseWorld world = sparseWorld();
                Vec3Impl glass = null, optionalPort = null, solid = null, explicitAir = null;
                Vec3Impl tiered = null;
                BlockState higher = null;
                for (int[] run : piece.runs) for (int index = run[0]; index < run[0] + run[1]; index++) {
                    Rule rule = data.rules[run[2]];
                    Offsets location = piece.relative(index);
                    Vec3Impl xyz = position(facing, location);
                    if (!rule.role.equals("controller")) {
                        int wx = xyz.get0() - 17, wz = xyz.get2() + 15;
                        if (!chunks.contains(ChunkCoordIntPair.chunkXZ2Int(wx >> 4, wz >> 4))
                            || !watch.contains(wx, xyz.get1(), wz))
                            throw new AssertionError(data.id + " missed update at " + location + " facing " + facing);
                    }
                    if (tiered == null && rule.selection != null && rule.selection.choices.length > 1) {
                        tiered = xyz;
                        higher = rule.selection.choices[1];
                    }
                    if (rule.role.equals("air")) explicitAir = xyz;
                    else if (rule.role.equals("glass")) glass = xyz;
                    else if (rule.role.startsWith("port:") && optionalPort == null) optionalPort = xyz;
                    else if (rule.role.equals("decoration")) solid = xyz;
                    if (rule.role.equals("air") || rule.role.equals("singularity") || rule.role.equals("controller"))
                        continue;
                    BlockState block = rule.selection != null ? rule.selection.choices[0]
                        : rule.role.equals("glass") ? data.glass.grades[0].block : rule.block;
                    world.cells.put(xyz, Pair.of(block.block(), block.meta));
                }
                IGregTechTileEntity tile = (IGregTechTileEntity) Proxy.newProxyInstance(
                    IGregTechTileEntity.class.getClassLoader(),
                    new Class<?>[] { IGregTechTileEntity.class },
                    (proxy, method, args) -> switch (method.getName()) {
                    case "getWorld" -> world;
                    case "getXCoord", "getZCoord" -> 0;
                    case "getYCoord" -> (short) Y;
                    default -> throw new AssertionError(method);
                    });
                require(
                    shape.detectLength(tile, facing)
                        .length() == size,
                    data.id + " actual witness does not detect " + size + " facing " + facing);
                if (!data.dynamicChannel.isEmpty()) {
                    world.loaded = false;
                    MachineShape.Detection detection = shape.detectLength(tile, facing);
                    require(
                        detection.length() == 0 && detection.unloaded(),
                        data.id + " treats an unloaded shape as absent");
                    world.loaded = true;
                }
                if (!check(structure, machine, piece, world, facing)) {
                    diagnose(structure, machine, data, piece, world, facing);
                    throw new AssertionError(data.id + " rejects its reviewed geometry");
                }
                require(
                    machine.nativeChecks == nativeCells && machine.grade == machine.target,
                    data.id + " expected " + nativeCells + " native callbacks, got " + machine.nativeChecks);
                verifyConstruction(structure, machine, piece, world, facing);
                if (tiered != null) {
                    Pair<Block, Integer> original = world.cells.put(tiered, Pair.of(higher.block(), higher.meta));
                    require(
                        !check(structure, machine, piece, world, facing),
                        data.id + " accepted mixed material grades at " + tiered);
                    world.cells.put(tiered, original);
                }
                if (optionalPort != null) {
                    Pair<Block, Integer> original = world.cells.put(optionalPort, Pair.of(Blocks.hopper, 0));
                    require(
                        check(structure, machine, piece, world, facing) && machine.hatches == 1
                            && machine.nativeChecks == nativeCells - 1,
                        data.id + " native hatch branch must run exactly once");
                    world.cells.put(optionalPort, original);
                }
                if (solid != null) {
                    Pair<Block, Integer> original = world.cells.put(solid, Pair.of(Blocks.hopper, 0));
                    require(
                        !check(structure, machine, piece, world, facing),
                        data.id + " accepted hatch in decoration");
                    world.cells.put(solid, original);
                }
                if (explicitAir != null) {
                    world.cells.put(explicitAir, Pair.of(Blocks.stone, 0));
                    require(
                        !check(structure, machine, piece, world, facing),
                        data.id + " accepted blocked explicit air");
                    world.cells.remove(explicitAir);
                }
                if (glass != null) {
                    Pair<Block, Integer> original = world.cells.put(glass, Pair.of(Blocks.stained_glass, 15));
                    require(!check(structure, machine, piece, world, facing), data.id + " accepted incorrect glass");
                    world.cells.put(glass, original);
                }
                walked++;
            }
        }
        return walked;
    }

    private static void verifyGlassOrder(ReviewedGeometry data, MachineShape shape, IStructureElement<Machine> element)
        throws ReflectiveOperationException {
        SparseWorld world = sparseWorld();
        Vec3Impl pos = new Vec3Impl(0, Y, 0);
        for (var window : data.glass.grades) {
            for (int grade = 1; grade <= data.glass.grades.length; grade++) {
                for (boolean glassFirst : new boolean[] { true, false }) {
                    Machine machine = new Machine();
                    if (!glassFirst) machine.grade = grade;
                    world.cells.put(pos, Pair.of(window.block.block(), window.block.meta));
                    require(
                        element.check(machine, world, 0, Y, 0),
                        data.id + " rejected glass before final grade check");
                    require(machine.glassTier == window.tier, data.id + " did not collect actual glass tier");
                    if (glassFirst) machine.grade = grade;
                    boolean expected = window.tier == data.glass.grades[grade - 1].tier;
                    require(
                        shape.matchesGlass(machine.grade, machine.glassTier) == expected,
                        data.id + " glass tier " + window.tier + " vs grade " + grade + " glassFirst=" + glassFirst);
                    world.cells.put(pos, Pair.of(Blocks.stained_glass, 15));
                    require(!element.check(machine, world, 0, Y, 0), data.id + " accepted mixed glass tiers");
                }
            }
        }
    }

    private static boolean check(IStructureDefinition<Machine> structure, Machine machine, Piece piece,
        SparseWorld world, ExtendedFacing facing) {
        machine.grade = -1;
        machine.glassTier = -1;
        machine.hatches = 0;
        machine.nativeChecks = 0;
        Offsets offset = piece.summary.offsets();
        return structure.check(machine, piece.name, world, facing, 0, Y, 0, offset.a(), offset.b(), offset.c(), true);
    }

    private static void verifyPortAndExampleContract(ReviewedGeometry data) {
        Set<String> criticalIds = new HashSet<>(
            java.util.Arrays.asList(
                "critical-singularity-compressor-new",
                "dense-state-manipulator-dev",
                "spacetime-calibration-dev11",
                "steam-singularity-entangler-dev"));
        Set<String> portBlocks = new HashSet<>();
        for (Rule rule : data.rules) {
            require(!rule.decorated, data.id + " must not have decorated port rule " + rule.role);
            if (rule.role.startsWith("port:") && rule.block != null) {
                require(
                    !rule.block.registry.startsWith("chisel:"),
                    data.id + " port rule must not use chisel decoration block " + rule.block.registry);
                portBlocks.add(rule.block.registry + ":" + rule.block.meta);
            }
        }
        if (!criticalIds.contains(data.id)) {
            for (Rule rule : data.rules) {
                if (rule.role.startsWith("port:") || rule.block == null) continue;
                String bkey = rule.block.registry + ":" + rule.block.meta;
                require(
                    !portBlocks.contains(bkey),
                    data.id + " has non-port rule " + rule.role + " sharing port casing " + bkey);
            }
        }
        for (Piece piece : data.pieces) {
            if (piece.examples == null) continue;
            Map<Integer, String> cellRole = new HashMap<>();
            for (int[] run : piece.runs) {
                String role = data.rules[run[2]].role;
                for (int idx = run[0]; idx < run[0] + run[1]; idx++) cellRole.put(idx, role);
            }
            for (int[] example : piece.examples) {
                String role = cellRole.get(example[0]);
                require(
                    role != null && role.startsWith("port:"),
                    data.id + " (" + piece.name + ") example index " + example[0] + " points to " + role);
            }
        }
    }

    private static void verifyAirContract(ReviewedGeometry data) {
        require(!"lenght".equals(data.dynamicChannel), data.id + " uses typo dynamicChannel lenght");
        int[][] dirs = { { 1, 0, 0 }, { -1, 0, 0 }, { 0, 1, 0 }, { 0, -1, 0 }, { 0, 0, 1 }, { 0, 0, -1 } };
        for (Piece piece : data.pieces) {
            int w = piece.size[0], h = piece.size[1], d = piece.size[2];
            Set<Integer> solids = new HashSet<>();
            Set<Integer> airs = new HashSet<>();
            Set<Integer> sings = new HashSet<>();
            Set<Integer> portsAndCtrl = new HashSet<>();
            for (int[] run : piece.runs) {
                String role = data.rules[run[2]].role;
                for (int idx = run[0]; idx < run[0] + run[1]; idx++) {
                    if ("air".equals(role)) airs.add(idx);
                    else if ("singularity".equals(role)) sings.add(idx);
                    else {
                        solids.add(idx);
                        if (role.startsWith("port:") || "controller".equals(role)) portsAndCtrl.add(idx);
                    }
                }
            }
            if (airs.isEmpty()) continue;
            Set<Integer> ext = new HashSet<>();
            ArrayDeque<Integer> q = new ArrayDeque<>();
            for (int a = 0; a < w; a++) for (int b = 0; b < h; b++) for (int c : new int[] { 0, d - 1 }) {
                int idx = (c * h + b) * w + a;
                if (!solids.contains(idx) && ext.add(idx)) q.add(idx);
            }
            for (int a = 0; a < w; a++) for (int c = 0; c < d; c++) for (int b : new int[] { 0, h - 1 }) {
                int idx = (c * h + b) * w + a;
                if (!solids.contains(idx) && ext.add(idx)) q.add(idx);
            }
            for (int b = 0; b < h; b++) for (int c = 0; c < d; c++) for (int a : new int[] { 0, w - 1 }) {
                int idx = (c * h + b) * w + a;
                if (!solids.contains(idx) && ext.add(idx)) q.add(idx);
            }
            while (!q.isEmpty()) {
                int cur = q.poll();
                int a = cur % w, b = cur / w % h, c = cur / w / h;
                for (int[] dir : dirs) {
                    int na = a + dir[0], nb = b + dir[1], nc = c + dir[2];
                    if (na >= 0 && na < w && nb >= 0 && nb < h && nc >= 0 && nc < d) {
                        int nidx = (nc * h + nb) * w + na;
                        if (!solids.contains(nidx) && ext.add(nidx)) q.add(nidx);
                    }
                }
            }
            Set<Integer> singAir = new HashSet<>();
            ArrayDeque<Integer> q2 = new ArrayDeque<>(sings);
            Set<Integer> vis2 = new HashSet<>(sings);
            while (!q2.isEmpty()) {
                int cur = q2.poll();
                int a = cur % w, b = cur / w % h, c = cur / w / h;
                for (int[] dir : dirs) {
                    int na = a + dir[0], nb = b + dir[1], nc = c + dir[2];
                    if (na >= 0 && na < w && nb >= 0 && nb < h && nc >= 0 && nc < d) {
                        int nidx = (nc * h + nb) * w + na;
                        if (airs.contains(nidx) && vis2.add(nidx)) {
                            singAir.add(nidx);
                            q2.add(nidx);
                        }
                    }
                }
            }
            for (int idx : airs) {
                require(
                    !ext.contains(idx) || singAir.contains(idx),
                    data.id + " (" + piece.name + ") has exterior non-singularity air cell at index " + idx);
                if (!ext.contains(idx)) continue;
                int a = idx % w, b = idx / w % h, c = idx / w / h;
                for (int[] dir : dirs) {
                    int na = a + dir[0], nb = b + dir[1], nc = c + dir[2];
                    if (na >= 0 && na < w && nb >= 0 && nb < h && nc >= 0 && nc < d) {
                        int nidx = (nc * h + nb) * w + na;
                        require(
                            !portsAndCtrl.contains(nidx),
                            data.id + " ("
                                + piece.name
                                + ") has exterior air adjacent to port/controller at index "
                                + idx);
                    }
                }
            }
        }
    }

    private static void verifyConstruction(IStructureDefinition<Machine> structure, Machine machine, Piece piece,
        SparseWorld expected, ExtendedFacing facing) throws InstantiationException {
        Offsets offset = piece.summary.offsets();
        SparseWorld built = sparseWorld();
        ItemStack trigger = new ItemStack(Blocks.stone);
        require(
            structure.build(machine, trigger, piece.name, built, facing, 0, Y, 0, offset.a(), offset.b(), offset.c()),
            "Creative build failed");
        require(built.cells.equals(expected.cells), piece.name + " creative placement differs from the reviewed grid");

        // Survival players select the channel explicitly. The sparse actor has no network for channel warnings.
        for (IChannelDefinition channel : structure.getExplicitChannelDefinitions()) {
            ChannelDataAccessor.setChannelData(trigger, channel.getChannel(), channel.getMinimumValue());
        }
        EntityPlayerMP actor = (EntityPlayerMP) allocator.allocateInstance(EntityPlayerMP.class);
        actor.worldObj = built;
        ISurvivalBuildEnvironment environment = ISurvivalBuildEnvironment.create(
            (predicate, simulate, amount) -> {
                throw new AssertionError("A complete structure attempted to consume items");
            },
            actor);
        int placed = structure.survivalBuild(
            machine,
            trigger,
            piece.name,
            built,
            facing,
            0,
            Y,
            0,
            offset.a(),
            offset.b(),
            offset.c(),
            1,
            environment,
            false);
        require(placed == -1, piece.name + " survival walk did not recognize the completed structure");

        built.isRemote = true;
        require(
            structure.hints(machine, trigger, piece.name, built, facing, 0, Y, 0, offset.a(), offset.b(), offset.c()),
            "Hint walk failed");
        require(
            built.hints.containsAll(expected.cells.keySet())
                && built.hints.size() == expected.cells.size() + piece.summary.counts()
                    .getOrDefault("air", 0),
            piece.name + " hints differ from the reviewed solid and air grid");
    }

    private static void verifyChannelContract(IStructureDefinition<Machine> structure, ReviewedGeometry data)
        throws InstantiationException {
        int maxCasingTier = 1;
        boolean tiered = !data.dynamicChannel.isEmpty();
        if (data.glass != null && data.glass.grades.length > 1) {
            tiered = true;
            if (GTSRStructureChannels.CASING.get()
                .equals(MachineShape.normalizeChannel(data.glass.channel))) {
                maxCasingTier = Math.max(maxCasingTier, data.glass.grades.length);
            }
        }
        for (Rule rule : data.rules) {
            if (rule.selection != null && rule.selection.choices.length > 1) {
                tiered = true;
                if (GTSRStructureChannels.CASING.get()
                    .equals(MachineShape.normalizeChannel(rule.selection.channel))) {
                    maxCasingTier = Math.max(maxCasingTier, rule.selection.choices.length);
                }
            }
        }

        var explicit = structure.getExplicitChannelDefinitions();
        for (IChannelDefinition def : explicit) {
            require(!"master".equals(def.getChannel()), data.id + " leaked raw master channel");
            require(!"lenght".equals(def.getChannel()), data.id + " leaked raw lenght channel");
            require(
                def.getMinimumValue() == 1 && def.getMaximumValue() >= 1 && def.getMaximumValue() < Integer.MAX_VALUE,
                data.id + " invalid channel bounds for " + def.getChannel());
        }
        for (IChannelDefinition def : structure.getChannelDefinitions()) {
            require(!"master".equals(def.getChannel()), data.id + " leaked raw master channel");
            require(!"lenght".equals(def.getChannel()), data.id + " leaked raw lenght channel");
        }
        if (tiered) {
            require(!explicit.isEmpty(), data.id + " tiered reviewed structure must expose explicit channels");
        }
        if (maxCasingTier <= 1) return;

        Piece piece = data.pieces[0];
        ExtendedFacing facing = FACINGS[0];
        Offsets offset = piece.summary.offsets();
        Machine machine = new Machine();
        int targetTier = maxCasingTier;

        ItemStack channelTrigger = new ItemStack(Blocks.stone, 1);
        ChannelDataAccessor.setChannelData(channelTrigger, GTSRStructureChannels.CASING.get(), targetTier);
        SparseWorld channelBuilt = sparseWorld();
        require(
            structure.build(
                machine,
                channelTrigger,
                piece.name,
                channelBuilt,
                facing,
                0,
                Y,
                0,
                offset.a(),
                offset.b(),
                offset.c()),
            data.id + " channel creative build failed for casing=" + targetTier);

        ItemStack stackTrigger = new ItemStack(Blocks.stone, targetTier);
        SparseWorld stackBuilt = sparseWorld();
        require(
            structure.build(
                machine,
                stackTrigger,
                piece.name,
                stackBuilt,
                facing,
                0,
                Y,
                0,
                offset.a(),
                offset.b(),
                offset.c()),
            data.id + " stackSize fallback build failed for stackSize=" + targetTier);

        for (int[] run : piece.runs) {
            Rule rule = data.rules[run[2]];
            BlockState expectedBlock = null;
            if (rule.selection != null && rule.selection.choices.length > 1
                && GTSRStructureChannels.CASING.get()
                    .equals(MachineShape.normalizeChannel(rule.selection.channel))) {
                int idx = Math.min(targetTier, rule.selection.choices.length) - 1;
                expectedBlock = rule.selection.choices[idx];
            } else if (rule.role.equals("glass") && data.glass != null
                && data.glass.grades.length > 1
                && GTSRStructureChannels.CASING.get()
                    .equals(MachineShape.normalizeChannel(data.glass.channel))) {
                        int idx = Math.min(targetTier, data.glass.grades.length) - 1;
                        expectedBlock = data.glass.grades[idx].block;
                    }
            if (expectedBlock == null) continue;
            Pair<Block, Integer> expectedCell = Pair.of(expectedBlock.block(), expectedBlock.meta);
            for (int index = run[0]; index < run[0] + run[1]; index++) {
                Vec3Impl xyz = position(facing, piece.relative(index));
                require(
                    expectedCell.equals(channelBuilt.cells.get(xyz)),
                    data.id + " casing channel=" + targetTier + " placed wrong block at " + xyz);
                require(
                    expectedCell.equals(stackBuilt.cells.get(xyz)),
                    data.id + " stackSize fallback=" + targetTier + " placed wrong block at " + xyz);
            }
        }

        channelBuilt.isRemote = true;
        require(
            structure.hints(
                machine,
                channelTrigger,
                piece.name,
                channelBuilt,
                facing,
                0,
                Y,
                0,
                offset.a(),
                offset.b(),
                offset.c()),
            data.id + " channel hint walk failed for casing=" + targetTier);
        require(
            channelBuilt.hints.size() == channelBuilt.cells.size() + piece.summary.counts()
                .getOrDefault("air", 0),
            data.id + " channel hints count mismatch for casing=" + targetTier);
    }

    private static void diagnose(IStructureDefinition<Machine> structure, Machine machine, ReviewedGeometry data,
        Piece piece, SparseWorld world, ExtendedFacing facing) {
        machine.grade = -1;
        machine.glassTier = -1;
        Offsets offset = piece.summary.offsets();
        structure.iterate(
            piece.name,
            world,
            facing,
            0,
            Y,
            0,
            offset.a(),
            offset.b(),
            offset.c(),
            (element, w, x, y, z, a, b, c) -> {
                if (element.check(machine, w, x, y, z)) return true;
                int id = piece.at(a + offset.a(), b + offset.b(), c + offset.c());
                Rule rule = data.rules[id];
                throw new AssertionError(
                    data.id + ' '
                        + piece.name
                        + ' '
                        + facing
                        + ' '
                        + rule.role
                        + ' '
                        + rule.block.registry
                        + '@'
                        + rule.block.meta
                        + " rejects "
                        + w.getBlock(x, y, z)
                        + '@'
                        + w.getBlockMetadata(x, y, z)
                        + " at ABC "
                        + a
                        + ','
                        + b
                        + ','
                        + c);
            });
    }

    private static Vec3Impl position(ExtendedFacing facing, Offsets offsets) {
        int[] xyz = new int[3];
        facing.getWorldOffset(new int[] { offsets.a(), offsets.b(), offsets.c() }, xyz);
        return new Vec3Impl(xyz[0], Y + xyz[1], xyz[2]);
    }

    private static SparseWorld sparseWorld() throws InstantiationException {
        SparseWorld world = (SparseWorld) allocator.allocateInstance(SparseWorld.class);
        world.cells = new HashMap<>();
        world.hints = new HashSet<>();
        world.loaded = true;
        return world;
    }

    private static final class Machine {

        final int target = 1;
        int grade = -1;
        int glassTier = -1;
        int hatches;
        int nativeChecks;
    }

    private static final class HintRecorder extends CommonProxy {

        @Override
        public void hintParticle(World world, int x, int y, int z, Block block, int meta) {
            require(((SparseWorld) world).hints.add(new Vec3Impl(x, y, z)), "Duplicate structure hint");
        }
    }

    private static final class SparseWorld extends com.miaokatze.gtsr.BaseSparseWorld {

        Map<Vec3Impl, Pair<Block, Integer>> cells;
        Set<Vec3Impl> hints;
        boolean loaded;

        @Override
        public Block getBlock(int x, int y, int z) {
            Pair<Block, Integer> cell = cells.get(new Vec3Impl(x, y, z));
            return cell == null ? Blocks.air : cell.getLeft();
        }

        @Override
        public int getBlockMetadata(int x, int y, int z) {
            Pair<Block, Integer> cell = cells.get(new Vec3Impl(x, y, z));
            return cell == null ? 0 : cell.getRight();
        }

        @Override
        public boolean setBlock(int x, int y, int z, Block block, int meta, int flags) {
            Vec3Impl position = new Vec3Impl(x, y, z);
            if (block == Blocks.air) cells.remove(position);
            else cells.put(position, Pair.of(block, meta));
            return true;
        }

        @Override
        public boolean blockExists(int x, int y, int z) {
            return loaded;
        }

        @Override
        public int getHeight() {
            return 256;
        }
    }
}
