// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.ContractSupport.require;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodNode;

import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.MetaTileEntityID;
import com.miaokatze.gtsr.common.debug.MachineDebugRegistry;
import com.miaokatze.gtsr.common.machine.orecenter.CenterGraph;
import com.miaokatze.gtsr.common.machine.orecenter.CenterPresets;
import com.miaokatze.gtsr.common.machine.orecenter.MTEMineralIntegrationCenter;

/** Executable contracts: no server, client, GL context or world is created. */
public final class TestLabContracts {

    public static void main(String[] args) throws Exception {
        com.miaokatze.gtsr.common.machine.orecenter.CenterFixtureGeometry.verifyBulkSampler();
        bootstrapWithoutImplementation();
        catalogSelection();
        worldHooks();
        persistenceRetry();
        terminalSnapshots();
        requestCorrelation();
        wandProfiles();
        centerPresets();
        centerBusPositions();
        if (args.length > 0) exportDeclaredCases(java.nio.file.Paths.get(args[0]));
        System.out.println(
            "GTSR TestLab contracts PASS: disabled linkage, explicit missing support, catalog gating, performance selection, independent report retry, request correlation, wand profiles, ore generator presets, graph bus positions");
    }

    private static void centerPresets() throws IOException {
        var groups = CenterPresets.all();
        require(groups.size() == 8, "code-defined preset bundle count changed: " + groups.size());
        for (String locale : java.util.Arrays.asList("zh_CN", "en_US")) {
            java.util.Properties labels = new java.util.Properties();
            try (var stream = TestLabContracts.class.getResourceAsStream("/assets/gtsr/lang/" + locale + ".lang")) {
                labels.load(new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8));
            }
            String prefix = "gtsr.ore_center.graph.preset.";
            for (var preset : groups) {
                require(labels.containsKey(prefix + "group." + preset.group), locale + " preset group " + preset.group);
                String key = prefix + preset.id + ".";
                require(labels.containsKey(key + "title") && labels.containsKey(key + "desc"), locale + " " + key);
                java.util.Set<String> names = new java.util.HashSet<>();
                for (int c = 0; c < preset.chainCount(); c++) {
                    String name = labels.getProperty(key + "chain." + c, "");
                    require(
                        !name.isEmpty() && name.length() <= 32
                            && names.add(name)
                            && name.chars()
                                .noneMatch(Character::isISOControl),
                        locale + " invalid chain name " + key + c);
                }
            }
        }
        int ready = 0;
        for (var group : groups) if (group.importable()) {
            var bundle = group.buildBundle(1L);
            require(bundle.size() == group.chainCount(), group.id + " chain count mismatch");
            int totalNodes = bundle.stream()
                .mapToInt(g -> g.nodes.size())
                .sum();
            require(totalNodes == group.nodeCount(), group.id + " lost processing stages");
            require(CenterGraph.validateAcyclic(bundle).valid, group.id + " handoff bundle contains a cycle");
            for (var graph : bundle) {
                require(graph.runnable(), group.id + " chain " + graph.name + " is not runnable after import");
                NBTTagCompound tag = graph.save();
                require(
                    CenterGraph.load(tag)
                        .save()
                        .equals(tag),
                    group.id + " did not round trip");
                require(
                    net.minecraft.nbt.CompressedStreamTools.compress(tag).length <= 65536,
                    group.id + " does not fit the native graph packet");
            }
            if (group.id.equals("ore-mpmc")) {
                var main = bundle.get(0);
                require(
                    main.entryRoutes()
                        .size() == 5,
                    "ore-mpmc lost stage-aware entry routes");
                var tail = main.nodes.get(main.nodes.size() - 1);
                require(
                    tail.next == CenterGraph.HANDOFF && tail.handoffGraphId == bundle.get(1).id,
                    "ore-mpmc lost cross-chain handoff");
            }
            ready++;
        }
        require(ready == 8, "all 8 preset bundles must be importable");
    }

    private static void centerBusPositions() throws ReflectiveOperationException {
        var group = CenterPresets.get("ore-mpmc");
        var base = CenterGraph.load(
            group.graph(group.name)
                .save());

        Class<?> sync = Class.forName("com.miaokatze.gtsr.common.gui.CenterGraphSync");
        Class<?> action = Class.forName(sync.getName() + "$Action");
        var replace = com.miaokatze.gtsr.ContractSupport
            .method(sync, "replace", CenterGraph.class, action, int.class, int.class, String.class);
        Function<String, Object> command = name -> Arrays.stream(action.getEnumConstants())
            .filter(
                value -> ((Enum<?>) value).name()
                    .equals(name))
            .findFirst()
            .orElseThrow(() -> new AssertionError("missing graph command " + name));
        var renamed = (CenterGraph) replace.invoke(null, base, command.apply("RENAME"), 0, 0, "review");
        require("review".equals(renamed.name), "rename edit did not apply");
        var added = (CenterGraph) replace.invoke(null, renamed, command.apply("STEP_ADD"), 1, 0, "");
        require(added.nodes.size() == renamed.nodes.size() + 1, "step add did not insert step");
        var moved = (CenterGraph) replace.invoke(null, added, command.apply("STEP_MOVE"), 1, 2, "");
        require(moved.nodes.size() == added.nodes.size(), "step move changed step count");
        var circuit = (CenterGraph) replace.invoke(null, moved, command.apply("CIRCUIT"), 0, 12, "");
        require(circuit.nodes.get(0).circuit == 12, "circuit edit did not apply");
        var handoff = (CenterGraph) replace
            .invoke(null, circuit, command.apply("HANDOFF"), circuit.nodes.size() - 1, 42, "");
        var tail = handoff.nodes.get(handoff.nodes.size() - 1);
        require(tail.next == CenterGraph.HANDOFF && tail.handoffGraphId == 42, "handoff edit did not apply");
        var saved = CenterGraph.load(handoff.save());
        require(
            saved.save()
                .equals(handoff.save()),
            "linear edits did not round-trip");
        try {
            replace.invoke(null, saved, command.apply("CIRCUIT"), 0, 99, "");
            throw new AssertionError("out-of-bounds circuit accepted");
        } catch (InvocationTargetException expected) {
            require(expected.getCause() instanceof IllegalArgumentException, "invalid circuit edit error");
        }
        try {
            replace.invoke(null, saved, command.apply("HANDOFF"), 0, 42, "");
            throw new AssertionError("non-tail handoff accepted");
        } catch (InvocationTargetException expected) {
            require(expected.getCause() instanceof IllegalArgumentException, "invalid non-tail handoff error");
        }
    }

    private static void wandProfiles() {
        ItemStack wand = new ItemStack((Item) null, 1, 0);
        var singularity = MachineDebugRegistry.findFamily("singularity");
        var machine = MachineDebugRegistry.findFamily("construction");
        require("singularity".equals(MachineDebugRegistry.activeFamily(wand)), "old wand default mode");
        require(MachineDebugRegistry.writeProfile(wand, singularity, null, new int[] { 2, 4 }), "singularity profile");
        var profiles = wand.getTagCompound()
            .getCompoundTag("gtsrDebugProfiles");
        var legacy = new NBTTagCompound();
        legacy.setInteger("requirements", 3);
        legacy.setInteger("speed", 3);
        legacy.setInteger("energy", 1);
        profiles.setTag("construction", legacy);
        require(
            Arrays.equals(MachineDebugRegistry.readProfile(wand, machine, null), new int[] { 1, 1, 1, 0 }),
            "legacy material and energy toggles migrate without arming Quick Build");
        MachineDebugRegistry.selectFamily(wand, machine);
        require(MachineDebugRegistry.writeProfile(wand, machine, null, new int[] { 0, 1, 0, 1 }), "machine profile");
        require(!MachineDebugRegistry.writeProfile(wand, machine, null, new int[] { 0, 1, 0, 2 }), "invalid toggle");
        ItemStack copy = wand.copy();
        require("construction".equals(MachineDebugRegistry.activeFamily(copy)), "machine mode survives stack copy");
        require(
            Arrays.equals(MachineDebugRegistry.readProfile(copy, machine, null), new int[] { 0, 1, 0, 1 }),
            "machine profile survives stack copy");
        MachineDebugRegistry.selectFamily(copy, singularity);
        require(
            Arrays.equals(MachineDebugRegistry.readProfile(copy, singularity, null), new int[] { 2, 4 }),
            "mode selection preserves singularity configuration");
    }

    private static void bootstrapWithoutImplementation() throws Exception {
        final String bootstrap = "com.miaokatze.gtsr.main.LabLifecycle";
        final int[] resolutions = { 0 };
        ClassLoader isolated = new ClassLoader(TestLabContracts.class.getClassLoader()) {

            @Override
            protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.startsWith("com.miaokatze.gtsr.common.dimension.testlab.")) {
                    resolutions[0]++;
                    throw new ClassNotFoundException("deliberately absent testlab implementation");
                }
                if (!name.equals(bootstrap)) return super.loadClass(name, resolve);
                Class<?> found = findLoadedClass(name);
                if (found == null) {
                    try (InputStream input = getParent().getResourceAsStream(name.replace('.', '/') + ".class")) {
                        if (input == null) throw new ClassNotFoundException(name);
                        java.io.ByteArrayOutputStream bytes = new java.io.ByteArrayOutputStream();
                        byte[] buffer = new byte[4096];
                        int count;
                        while ((count = input.read(buffer)) >= 0) bytes.write(buffer, 0, count);
                        byte[] value = bytes.toByteArray();
                        found = defineClass(name, value, 0, value.length);
                    } catch (IOException failure) {
                        throw new ClassNotFoundException(name, failure);
                    }
                }
                if (resolve) resolveClass(found);
                return found;
            }
        };
        Class<?> type = isolated.loadClass(bootstrap);
        type.getMethod("preInit", boolean.class)
            .invoke(null, false);
        require(resolutions[0] == 0, "disabled bootstrap resolved testlab");
        try {
            type.getMethod("preInit", boolean.class)
                .invoke(null, true);
            throw new AssertionError("explicit enable accepted absent support");
        } catch (InvocationTargetException expected) {
            require(expected.getCause() instanceof IllegalStateException, "missing support error type");
            require(
                expected.getCause()
                    .getMessage()
                    .contains("-testlab"),
                "missing support actionable error");
        }
        require(resolutions[0] == 1, "only explicit enable should resolve support");
    }

    private static void catalogSelection() throws IOException {
        boolean centerEnabled = MTEMineralIntegrationCenter.REGISTRATION_ENABLED;
        List<TestLabTask> tasks = TestLabCatalog.tasks();
        long recoveryCases = tasks.stream()
            .filter(
                task -> task.id()
                    .startsWith("recovery."))
            .count();
        require(recoveryCases == 21, "seven restart representatives require prepare/resume/cleanup cases");
        long preparationCases = tasks.stream()
            .filter(
                task -> task.id()
                    .equals(TestLabCenterSaturation.PREPARE_ID))
            .count();
        require(
            preparationCases == (centerEnabled ? 1 : 0),
            "exactly one explicit saturation sizing case follows registration");
        long coldCases = tasks.stream()
            .filter(task -> TestLabCenterSaturation.COLD_ID.equals(task.id()))
            .count();
        require(coldCases == (centerEnabled ? 1 : 0), "cold saturation reproduction follows registration");
        long longOutputCases = tasks.stream()
            .filter(task -> TestLabCenterLongOutput.ID.equals(task.id()))
            .count();
        require(longOutputCases == (centerEnabled ? 1 : 0), "long output case follows registration");
        long mePatternRollbackCases = tasks.stream()
            .filter(task -> TestLabCenterMePatternRollback.ID.equals(task.id()))
            .count();
        require(mePatternRollbackCases == (centerEnabled ? 1 : 0), "ME pattern rollback case follows registration");
        long nativeResearchCases = tasks.stream()
            .filter(task -> TestLabNativeResearch.ID.equals(task.id()) && !TestLabMetadata.defaultIncluded(task))
            .count();
        require(
            nativeResearchCases == (centerEnabled ? 1 : 0),
            "native research has one explicit case when the center is enabled");
        String steamComponentId = "structure.steam_components";
        long steamComponentCases = tasks.stream()
            .filter(task -> steamComponentId.equals(task.id()))
            .count();
        require(steamComponentCases == 1, "exactly one native steam component registration case");
        require(TestLabCatalog.isExplicitRegression(steamComponentId), "steam components run by explicit selection");
        List<TestLabTask> routed = TestLabStructureContractTask.select(steamComponentId);
        require(
            routed.size() == 1 && steamComponentId.equals(
                routed.get(0)
                    .id()),
            "steam components use native structure routing");
        String pressureHatchesId = "followup_pressure_hatches";
        long pressureHatchCases = tasks.stream()
            .filter(task -> pressureHatchesId.equals(task.id()))
            .count();
        require(
            pressureHatchCases == 1 && TestLabCatalog.isExplicitRegression(pressureHatchesId),
            "pressure hatches run in exactly one explicit native case");
        List<String> supercriticalFixtures = Arrays.asList(
            TestLabMachineTask.SUPERCRITICAL_AIR_COMPRESSOR,
            TestLabMachineTask.DENSE_SUPERCRITICAL_AIR_COMPRESSOR);
        for (String id : supercriticalFixtures) {
            require(
                tasks.stream()
                    .filter(task -> id.equals(task.id()) && !TestLabMetadata.defaultIncluded(task))
                    .count() == 1,
                "supercritical fuel has one explicit native compressor case: " + id);
        }
        List<String> newSteamComponents = Arrays.asList(
            "high_pressure_steam_hatch",
            "high_pressure_fluid_cooling_hatch",
            "aluminium_hub_storage_unit",
            "stainless_steel_hub_storage_unit",
            "titanium_hub_storage_unit");
        for (String id : newSteamComponents) {
            require(
                tasks.stream()
                    .filter(task -> id.equals(task.id()) && TestLabMetadata.defaultIncluded(task))
                    .count() == 1,
                "new steam component has one default native case: " + id);
        }
        long isotopeCases = tasks.stream()
            .filter(
                t -> t instanceof TestLabIsotopeIndustry && t.requiresFixtureChunks()
                    && !TestLabMetadata.defaultIncluded(t))
            .count();
        require(isotopeCases == 1, "Isotope commissioning must be an explicit physical case");
        long prosperityCases = tasks.stream()
            .filter(
                task -> TestLabProsperity.ID.equals(task.id()) && !task.requiresFixtureChunks()
                    && !TestLabMetadata.defaultIncluded(task)
                    && TestLabMetadata.describe(task)
                        .tags()
                        .contains("mutation:none"))
            .count();
        require(prosperityCases == 1, "Prosperity audit must be explicit and read-only");
        long royalCases = tasks.stream()
            .filter(
                task -> task instanceof TestLabRoyalCourt && "prosperity.royal_court".equals(task.id())
                    && !task.requiresFixtureChunks()
                    && !TestLabMetadata.defaultIncluded(task)
                    && TestLabMetadata.describe(task)
                        .tags()
                        .containsAll(Arrays.asList("world:isolated-host", "destructive")))
            .count();
        require(royalCases == 1, "Royal court must run only by explicit selection on a disposable host");
        require(
            tasks.size() - prosperityCases
                - royalCases
                - isotopeCases
                - recoveryCases
                - preparationCases
                - coldCases
                - longOutputCases
                - mePatternRollbackCases
                - steamComponentCases
                - pressureHatchCases
                - supercriticalFixtures.size()
                - newSteamComponents.size()
                - nativeResearchCases == (centerEnabled ? 101 : 91),
            "existing machine catalog coverage changed: " + tasks.size());
        for (TestLabTask task : tasks) if (task.id()
            .startsWith("recovery.")) {
                require(TestLabCatalog.isExplicitRegression(task.id()), "restart cases require explicit selection");
                require(!TestLabMetadata.defaultIncluded(task), "restart must not enter the default suite");
                require(!task.requiresFixtureChunks(), "restart owns its exact persistent fixture footprint");
            }
        TestLabTask recipeAudit = tasks.stream()
            .filter(
                task -> task.id()
                    .equals(TestLabRecipeConflicts.ID))
            .findFirst()
            .orElseThrow(() -> new AssertionError("recipe audit missing"));
        require(TestLabCatalog.isExplicitRegression(recipeAudit.id()), "recipe audit must require explicit selection");
        require(!recipeAudit.requiresFixtureChunks(), "recipe audit must not generate fixture terrain");
        require(
            TestLabMetadata.describe(recipeAudit)
                .tags()
                .contains("mutation:none"),
            "recipe audit must be read-only");
        require(
            TestLabCatalog.isExplicitRegression("rock_breaker_sites"),
            "stone maker checks require explicit selection");
        for (String id : Arrays.asList(
            TestLabIntegrationCenter.PLANNER,
            TestLabIntegrationCenter.PRESSURE,
            TestLabIntegrationCenterMachine.ID,
            TestLabCenterLongOutput.ID,
            TestLabIntegrationCenterEntityPressure.ID,
            TestLabCenterPresetLoad.ID,
            TestLabCenterSaturation.ID,
            TestLabCenterSaturation.COLD_ID,
            TestLabCenterSaturation.PREPARE_ID)) {
            require(TestLabCatalog.isExplicitRegression(id) == centerEnabled, "unexpected ore-center case: " + id);
            require(
                new TestLabSupport().cases()
                    .stream()
                    .anyMatch(
                        entry -> entry.id()
                            .equals(id))
                    == centerEnabled,
                "unexpected ore-center case in the unified catalog: " + id);
        }
        int defaults = 0, representatives = 0;
        for (TestLabTask task : tasks) {
            if (task instanceof TestLabSingularityProfile) require(
                !TestLabMetadata.defaultIncluded(task),
                "explicit singularity benchmark must not join default run all");
            if (TestLabMetadata.defaultIncluded(task)) defaults++;
            if (TestLabMetadata.performanceRepresentative(task)) {
                representatives++;
                require(
                    !TestLabMetadata.describe(task)
                        .tags()
                        .contains("followup"),
                    "performance includes followup");
                require(
                    !TestLabMetadata.describe(task)
                        .tags()
                        .contains("natural"),
                    "performance includes natural followup");
            }
            if (task instanceof TestLabAmmoniaNaturalTask) {
                require(
                    TestLabMetadata.describe(task)
                        .tags()
                        .contains("natural"),
                    "natural task metadata absent");
                require(!TestLabMetadata.defaultIncluded(task), "natural followup selected implicitly");
            }
        }
        require(defaults == 81 + newSteamComponents.size(), "default machine suite changed: " + defaults);
        require(representatives == 5, "explicit performance representatives changed: " + representatives);
        Set<String> uiIds = TestLabUiProbes.tasks()
            .stream()
            .map(TestLabTask::id)
            .collect(Collectors.toSet());
        Set<String> isotopeControls = new java.util.HashSet<>(
            Arrays.asList(
                "ui.singularity_neutron_source",
                "ui.singularity_fluid_reactor",
                "ui.singularity_proton_source",
                "ui.decay_warehouse"));
        require(uiIds.containsAll(isotopeControls), "Missing isotope controller UI probes");
        int reviewedControls = 0;
        for (MetaTileEntityID id : MetaTileEntityID.values()) {
            if (!ControllerRevision.isNewMeta(id.ID)) continue;
            String probe = "ui." + id.name()
                .toLowerCase(Locale.ROOT);
            require(uiIds.contains(probe) && !uiIds.contains(probe + ".terminal"), "New controller UI probe: " + probe);
            reviewedControls++;
        }
        require(
            reviewedControls == 24 && uiIds.size()
                == (centerEnabled ? 105 : 104) + newSteamComponents.size() + reviewedControls + isotopeControls.size(),
            "UI catalog lost or duplicated cases: " + uiIds.size());
        require(
            TestLabUiProbes.tasks()
                .stream()
                .anyMatch(
                    task -> task.id()
                        .equals("ui.ore_integration_center"))
                == centerEnabled,
            "Ore center controller UI probe must follow the registration switch");
        require(
            new TestLabSupport().cases()
                .stream()
                .anyMatch(
                    entry -> entry.id()
                        .equals(CenterGraphTcpFixture.CASE_ID)
                        && entry.lane()
                            .equals("client-server")
                        && !entry.defaultSuite()
                        && entry.requiresRealActor())
                == centerEnabled,
            "Ore-center graph TCP must follow the registration switch and require two instances");
        List<TestLabTask> performance = TestLabPerformanceTasks.select("all", null);
        require(
            performance.size()
                == (centerEnabled ? 122 : 121) + newSteamComponents.size() + reviewedControls + isotopeControls.size(),
            "performance plan changed: " + performance.size());
        for (TestLabTask task : performance) require(
            !task.id()
                .contains("followup_"),
            "implicit performance followup");
        saturationPreparationContracts(tasks, performance, centerEnabled);
    }

    private static void saturationPreparationContracts(List<TestLabTask> tasks, List<TestLabTask> performance,
        boolean centerEnabled) throws IOException {
        if (!centerEnabled) return;
        require(
            TestLabRuntime.originX(TestLabCenterSaturation.COLD_ID)
                == TestLabRuntime.originX(TestLabCenterSaturation.ID)
                && TestLabRuntime.originZ(TestLabCenterSaturation.COLD_ID)
                    == TestLabRuntime.originZ(TestLabCenterSaturation.ID),
            "cold and full-pressure reproduction must reuse the physical station and random seed");
        TestLabTask prepare = tasks.stream()
            .filter(
                task -> task.id()
                    .equals(TestLabCenterSaturation.PREPARE_ID))
            .findFirst()
            .orElseThrow(() -> new AssertionError("explicit saturation preparation missing"));
        require(!TestLabMetadata.defaultIncluded(prepare), "sizing must not enter the default machine suite");
        require(
            !TestLabMetadata.performanceRepresentative(prepare),
            "sizing must not count as a scored performance representative");
        require(
            !TestLabMetadata.describe(prepare)
                .defaultSuite(),
            "unified preparation metadata selected by default");
        require(
            performance.stream()
                .noneMatch(
                    task -> task.id()
                        .equals(prepare.id())),
            "unscored sizing must not enter the implicit performance plan");
        require(
            prepare.displayName()
                .contains("Unscored"),
            "preparation display must identify its unscored scope");

        // Inspect the compiled report classification without creating a world or performing preparation recipes.
        ClassNode type = new ClassNode();
        try (InputStream in = TestLabCenterSaturation.class.getResourceAsStream("TestLabCenterSaturation.class")) {
            require(in != null, "missing saturation class for preparation receipt contract");
            new ClassReader(in).accept(type, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        }
        MethodNode tick = type.methods.stream()
            .filter(method -> method.name.equals("tick"))
            .findFirst()
            .orElseThrow(() -> new AssertionError("missing saturation tick report"));
        require(
            hasReceiptLiteral(tick, "scope", "PREPARATION_ONLY"),
            "preparation PASS must explicitly classify only resource sizing");
        require(
            hasReceiptLiteral(tick, "performanceScored", Boolean.FALSE),
            "preparation receipt must explicitly deny a scored performance PASS");
    }

    private static boolean hasReceiptLiteral(MethodNode method, String key, Object expected) {
        for (AbstractInsnNode instruction : method.instructions.toArray()) {
            if (!(instruction instanceof LdcInsnNode constant) || !key.equals(constant.cst)) continue;
            AbstractInsnNode value = instruction.getNext();
            while (value != null && value.getOpcode() < 0) value = value.getNext();
            if (value instanceof LdcInsnNode literal && expected.equals(literal.cst)) return true;
            if (Boolean.FALSE.equals(expected) && value != null && value.getOpcode() == Opcodes.ICONST_0) return true;
        }
        return false;
    }

    private static void worldHooks() {
        TestLabWorldProvider provider = new TestLabWorldProvider();
        require(!provider.allowsOwnedGeneration(), "lab allows owned world generation");
        require(!provider.canDoRainSnowIce(null), "lab allows rain/snow/ice");
        require(!provider.canDoLightning(null), "lab allows lightning");
        provider.updateWeather(); // Deliberately no world: must not dereference shared WorldInfo.
        TestLabChunkProvider chunks = new TestLabChunkProvider(null, 1L);
        for (net.minecraft.entity.EnumCreatureType type : net.minecraft.entity.EnumCreatureType.values()) require(
            chunks.getPossibleCreatures(type, 0, 65, 0)
                .isEmpty(),
            "lab has natural creature table");
    }

    private static void persistenceRetry() throws Exception {
        Path directory = Files.createTempDirectory("gtsr-testlab-contract-");
        try {
            TestLabState state = new TestLabState(directory.toFile());
            TestLabReport report = new TestLabReport();
            report.runId = "independent-targets";
            report.state = "STOPPED";
            report.plannedTasks.add("cancelled-task");
            TestLabReport.Entry entry = new TestLabReport.Entry();
            entry.id = "cancelled-task";
            entry.status = TestLabReport.Status.BLOCKED;
            report.results.add(entry);
            Files.createDirectory(directory.resolve("latest.json"));
            Files.write(directory.resolve("latest.json/blocked"), new byte[] { 1 });
            TestLabState.PendingWrite pending = state.prepare(report);
            try {
                state.save(pending);
                throw new AssertionError("nonempty directory accepted as report file");
            } catch (IOException expected) {
                require(pending.reportSaved && !pending.latestSaved, "per-target progress lost");
                require(
                    Files.isRegularFile(directory.resolve(report.runId + ".json")),
                    "run report lost with latest failure");
            }
            byte[] committed = Files.readAllBytes(directory.resolve(report.runId + ".json"));
            Files.delete(directory.resolve("latest.json/blocked"));
            Files.delete(directory.resolve("latest.json"));
            state.save(pending);
            require(pending.reportSaved && pending.latestSaved, "retry did not complete both targets");
            require(
                java.util.Arrays.equals(committed, Files.readAllBytes(directory.resolve(report.runId + ".json"))),
                "retry rewrote committed per-run payload");
            TestLabReport read = state.readLatest();
            require(read.results.size() == 1, "retry duplicated cancelled result");
            require("STOPPED".equals(read.state), "retry lost terminal cancellation state");
        } finally {
            try (java.util.stream.Stream<Path> files = Files.walk(directory)) {
                for (Path file : (Iterable<Path>) files.sorted(java.util.Comparator.reverseOrder())::iterator)
                    Files.delete(file);
            }
        }
    }

    private static void terminalSnapshots() throws Exception {
        TestLabRuntime runtime = TestLabRuntime.INSTANCE;
        java.lang.reflect.Field reportField = TestLabRuntime.class.getDeclaredField("report");
        java.lang.reflect.Field resettingField = TestLabRuntime.class.getDeclaredField("resetting");
        java.lang.reflect.Field pendingField = TestLabRuntime.class.getDeclaredField("pendingWrite");
        reportField.setAccessible(true);
        resettingField.setAccessible(true);
        pendingField.setAccessible(true);
        Object original = reportField.get(runtime);
        try {
            TestLabReport report = new TestLabReport();
            TestLabReport.Entry skipped = new TestLabReport.Entry();
            skipped.id = "not-executed";
            skipped.status = TestLabReport.Status.SKIP;
            report.results.add(skipped);
            reportField.set(runtime, report);
            report.runId = "snapshot-contract";
            report.state = "ERROR";
            assertRawOutcome(runtime, report, "ERROR");
            require(
                "ERROR".equals(
                    runtime.snapshot()
                        .get("outcome")),
                "SKIP masked report infrastructure error");
            report.state = "STOPPED";
            assertRawOutcome(runtime, report, "CANCELLED");
            require(
                "CANCELLED".equals(
                    runtime.snapshot()
                        .get("outcome")),
                "SKIP masked cancellation");
            report.state = "COMPLETE";
            assertRawOutcome(runtime, report, "INCOMPLETE");
            skipped.status = TestLabReport.Status.FAIL;
            assertRawOutcome(runtime, report, "FAIL");
            skipped.status = TestLabReport.Status.SKIP;
            require(
                "INCOMPLETE".equals(
                    runtime.snapshot()
                        .get("outcome")),
                "COMPLETE with SKIP claimed PASS");
            resettingField.set(runtime, true);
            require(
                "IN_PROGRESS".equals(
                    runtime.snapshot()
                        .get("outcome")),
                "old terminal report masked active reset");
            resettingField.set(runtime, false);
            pendingField.set(runtime, new TestLabState.PendingWrite(null, null, ""));
            require(
                "REPORT_RETRY".equals(
                    runtime.snapshot()
                        .get("state")),
                "report retry missing from snapshot");
            require(
                Boolean.FALSE.equals(
                    runtime.snapshot()
                        .get("reportWritten")),
                "uncommitted report claimed written");
        } finally {
            pendingField.set(runtime, null);
            resettingField.set(runtime, false);
            reportField.set(runtime, original);
        }
    }

    private static void requestCorrelation() throws Exception {
        TestLabRuntime runtime = TestLabRuntime.INSTANCE;
        java.lang.reflect.Field reportField = TestLabRuntime.class.getDeclaredField("report");
        java.lang.reflect.Field resetting = TestLabRuntime.class.getDeclaredField("resetting");
        java.lang.reflect.Field rerun = TestLabRuntime.class.getDeclaredField("afterReset");
        java.lang.reflect.Field deferred = TestLabRuntime.class.getDeclaredField("afterResetRequestId");
        java.lang.reflect.Field command = TestLabRuntime.class.getDeclaredField("commandRequestId");
        java.lang.reflect.Field initialized = TestLabRuntime.class.getDeclaredField("initialized");
        java.lang.reflect.Field stateField = TestLabRuntime.class.getDeclaredField("state");
        java.lang.reflect.Method newReport = TestLabRuntime.class.getDeclaredMethod("newReport");
        java.lang.reflect.Method clear = TestLabRuntime.class.getDeclaredMethod("clearAfterReset");
        java.lang.reflect.Field[] fields = { reportField, resetting, rerun, deferred, command, initialized,
            stateField };
        Object[] originals = new Object[fields.length];
        for (int i = 0; i < fields.length; i++) {
            fields[i].setAccessible(true);
            originals[i] = fields[i].get(runtime);
        }
        newReport.setAccessible(true);
        clear.setAccessible(true);
        String oldRequest = "11111111-1111-4111-8111-111111111111";
        String request = "22222222-2222-4222-8222-222222222222";
        String pollRequest = "33333333-3333-4333-8333-333333333333";
        net.minecraft.command.ICommandSender sender = (net.minecraft.command.ICommandSender) java.lang.reflect.Proxy
            .newProxyInstance(
                TestLabContracts.class.getClassLoader(),
                new Class<?>[] { net.minecraft.command.ICommandSender.class },
                (proxy, method, args) -> {
                    if ("canCommandSenderUseCommand".equals(method.getName())) return true;
                    if ("addChatMessage".equals(method.getName())) return null;
                    throw new AssertionError("Unexpected sender operation: " + method.getName());
                });
        Path stopDirectory = Files.createTempDirectory("gtsr-stop-request-contract-");
        try {
            initialized.set(runtime, true);
            TestLabReport old = new TestLabReport();
            old.state = "COMPLETE";
            old.runId = "previous-business-run";
            old.requestId = oldRequest;
            old.reportPath = "previous-report.json";
            reportField.set(runtime, old);
            resetting.set(runtime, true);
            rerun.set(runtime, "steam_cache_node");
            deferred.set(runtime, request);
            java.util.Map<String, Object> during = runtime.snapshot();
            require(request.equals(during.get("requestId")), "reset lost the new request correlation");
            require(
                during.get("runId") == null && during.get("reportPath") == null,
                "new reset request inherited previous business identity");
            require(Boolean.FALSE.equals(during.get("reportWritten")), "reset inherited old report completion");
            new TestLabSupport().execute(sender, new String[] { "report" }, pollRequest);
            new TestLabSupport().execute(sender, new String[] { "status" }, pollRequest);
            require(request.equals(deferred.get(runtime)), "poll request overwrote deferred run request");
            require(oldRequest.equals(old.requestId), "poll rewrote previous report request identity");
            require(command.get(runtime) == null, "report/status poll leaked its command request");
            String carried = (String) deferred.get(runtime);
            clear.invoke(runtime);
            resetting.set(runtime, false);
            TestLabReport[] started = { null };
            runtime.withRequest(carried, () -> {
                try {
                    started[0] = (TestLabReport) newReport.invoke(runtime);
                } catch (ReflectiveOperationException failure) {
                    throw new AssertionError(failure);
                }
            });
            require(deferred.get(runtime) == null && rerun.get(runtime) == null, "reset correlation was not consumed");
            require(command.get(runtime) == null, "request leaked outside command scope");
            require(request.equals(started[0].requestId), "asynchronous run lost its initiating request");
            started[0].state = "COMPLETE";
            started[0].runId = "next-business-run";
            reportField.set(runtime, started[0]);
            new TestLabSupport().execute(sender, new String[] { "report" }, pollRequest);
            require(
                request.equals(
                    runtime.snapshot()
                        .get("requestId")),
                "business snapshot lost its request");
            TestLabState state = new TestLabState(
                new java.io.File(System.getProperty("java.io.tmpdir"), "gtsr-request-contract-no-write"));
            TestLabReport raw = new com.google.gson.Gson()
                .fromJson(state.prepare(started[0]).json, TestLabReport.class);
            require(request.equals(raw.requestId), "raw report lost initiating request");
            require(((TestLabReport) newReport.invoke(runtime)).requestId == null, "legacy run reused previous UUID");
            try {
                runtime.withRequest(request, () -> { throw new IllegalStateException("request-failure-fixture"); });
            } catch (IllegalStateException expected) {
                require(command.get(runtime) == null, "failed request leaked UUID");
            }
            try {
                new TestLabSupport().execute(sender, new String[] { "unknown-action" }, request);
                throw new AssertionError("unsupported command accepted");
            } catch (IllegalArgumentException expected) {
                require(command.get(runtime) == null, "canonical three-argument execute leaked failed request");
            }
            resetting.set(runtime, true);
            rerun.set(runtime, "steam_cache_node");
            deferred.set(runtime, oldRequest);
            started[0].state = "RUNNING";
            TestLabState stoppingState = new TestLabState(stopDirectory.toFile());
            stateField.set(runtime, stoppingState);
            new TestLabSupport().execute(sender, new String[] { "stop" }, pollRequest);
            TestLabReport cancelled = stoppingState.readLatest();
            require(
                "STOPPED".equals(cancelled.state) && "CANCELLED".equals(cancelled.outcome),
                "stop did not persist cancellation outcome");
            require(request.equals(cancelled.requestId), "stop report attributed to polling/stopping request");
            require(
                deferred.get(runtime) == null && rerun.get(runtime) == null,
                "stop retained a cancelled reset UUID");
            require(request.equals(started[0].requestId), "stop rewrote the original report request identity");
            require(((TestLabReport) newReport.invoke(runtime)).requestId == null, "run after stop reused UUID");
        } finally {
            for (int i = 0; i < fields.length; i++) fields[i].set(runtime, originals[i]);
            try (java.util.stream.Stream<Path> files = Files.walk(stopDirectory)) {
                for (Path file : (Iterable<Path>) files.sorted(java.util.Comparator.reverseOrder())::iterator)
                    Files.delete(file);
            }
        }
    }

    private static void assertRawOutcome(TestLabRuntime runtime, TestLabReport report, String expected) {
        TestLabState state = new TestLabState(
            new java.io.File(System.getProperty("java.io.tmpdir"), "gtsr-snapshot-contract-no-write"));
        String lifecycle = report.state;
        TestLabReport serialized = new com.google.gson.Gson().fromJson(state.prepare(report).json, TestLabReport.class);
        require(expected.equals(serialized.outcome), "raw report outcome differs: " + serialized.outcome);
        require(
            expected.equals(
                runtime.snapshot()
                    .get("outcome")),
            "snapshot/raw business outcome differs");
        require(lifecycle.equals(serialized.state), "legacy lifecycle state changed during serialization");
    }

    private static void exportDeclaredCases(Path destination) throws IOException {
        java.util.Map<String, Object> declared = new java.util.LinkedHashMap<>();
        declared.put("module", "gtsr");
        declared.put("evidenceKind", "declared");
        declared.put("runtimeValidated", false);
        declared.put("runtimeAuthority", "/miaotest gtsr list");
        declared.put(
            "limitations",
            java.util.Arrays.asList(
                "JVM declaration export only; no Minecraft server, client, actor or world was started",
                "Dynamic structure and recovery entries require actually registered GregTech prototypes; missing prototypes are not fabricated",
                "Catalog presence does not establish machine construction, production, UI GL or optional-mod support"));
        declared.put("cases", new TestLabSupport().cases());
        Files.createDirectories(
            destination.toAbsolutePath()
                .getParent());
        try (java.io.Writer writer = Files.newBufferedWriter(destination, java.nio.charset.StandardCharsets.UTF_8)) {
            new com.google.gson.GsonBuilder().setPrettyPrinting()
                .create()
                .toJson(declared, writer);
        }
    }
}
