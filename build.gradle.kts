
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

abstract class RuntimeArchiveExec {
    @get:javax.inject.Inject
    abstract val execOperations: org.gradle.process.ExecOperations
}

// Compatibility contracts are executable mains, run through tools/compat/gtnl/contracts.init.gradle.
tasks.withType<Test>().configureEach {
    useJUnitPlatform()
    maxParallelForks = (Runtime.getRuntime().availableProcessors() / 2).coerceAtLeast(1)
    failOnNoDiscoveredTests = false
    include("**/*Test.class")
}

// The native terminal's generic widget types exceed Checkstyle's default parser heap.
tasks.withType<org.gradle.api.plugins.quality.Checkstyle>().configureEach {
    maxHeapSize = "1g"
}

// Build tools use only the same pure Java 8 codec as runtime, without Minecraft or external executables.
val assetCompiler = sourceSets.create("assetCompiler") {
    java.setSrcDirs(listOf("src/main/java", "tools/model-compiler/java"))
    java.include("com/miaokatze/gtsr/client/encounter/RigMeshData.java")
    java.include("com/miaokatze/gtsr/tools/RigMeshCompiler.java")
    java.include("com/miaokatze/gtsr/common/critical/CriticalJsonData.java")
    java.include("com/miaokatze/gtsr/tools/CriticalJsonCompiler.java")
    java.include("com/miaokatze/gtsr/tools/RemasterJsonCompiler.java")
    java.include("com/miaokatze/gtsr/tools/CompactRuntimeJar.java")
}

tasks.named<JavaCompile>(assetCompiler.compileJavaTaskName) {
    options.release.set(8)
}

// Forge remains the OBJ parser and face renderer; the compiler needs its mapped classes, not main outputs.
// Shared by the detached native and tooltip probes. Use the same Core and GT as compileJava.
tasks.register("exportContractClasspath") {
    group = "verification"
    dependsOn("compileJava")
    val dependencies = sourceSets["main"].compileClasspath
    val target = layout.buildDirectory.file("task03-compile-classpath.txt")
    doLast { target.get().asFile.writeText(dependencies.asPath) }
}

// The Java 8 tool does not use Jabel. Its compiler-plugin service must not auto-load from the game classpath.
val mappedWeaponClasspath = sourceSets["main"].compileClasspath.filter { !it.name.startsWith("jabel-") }
val weaponAssetCompiler = sourceSets.create("weaponAssetCompiler") {
    java.setSrcDirs(listOf("src/main/java", "tools/model-compiler/java"))
    java.include("com/miaokatze/gtsr/client/weapons/WeaponModelData.java")
    java.include("com/miaokatze/gtsr/client/weapons/ForgeWeaponModel.java")
    java.include("com/miaokatze/gtsr/tools/WeaponModelCompiler.java")
    compileClasspath += mappedWeaponClasspath
    runtimeClasspath += mappedWeaponClasspath
}
tasks.named<JavaCompile>(weaponAssetCompiler.compileJavaTaskName) {
    options.release.set(8)
}

val modelSource = file(providers.gradleProperty("miaomodel.sourceDir").getOrElse("model"))
val modelPack = file(providers.gradleProperty("miaomodel.packDir").getOrElse("modelpack"))
val modelMode = providers.gradleProperty("miaomodel.mode").getOrElse("pack")
require(modelMode in setOf("pack", "dev", "rebuild")) { "Expected miaomodel.mode=pack|dev|rebuild" }
val modelCandidate = layout.buildDirectory.dir("miaomodel/candidate").get().asFile
val packOnly = modelMode == "pack" && !modelSource.isDirectory
val runtimeModels = if (modelMode == "pack") modelPack else modelCandidate
val modelGroups = listOf("encounter", "critical", "weapon")
extra["miaoNamespace"] = "gtsr"
extra["miaoGroups"] = modelGroups
extra["miaoPackDir"] = modelPack
extra["miaoMode"] = modelMode
extra["miaoCompilerVersion"] = "1"

val activeModelManifest = layout.projectDirectory.file("src/main/resources/assets/gtsr/liminal/active-models.txt")
val inactiveSoundManifest = layout.projectDirectory.file("src/main/resources/assets/gtsr/sounds/inactive-sounds.txt")
fun manifestLines(text: String): List<String> = text.lineSequence()
    .map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() }.toList()
val activeModelCodes = manifestLines(providers.fileContents(activeModelManifest).asText.get()).toSet()
val inactiveSoundPaths = manifestLines(providers.fileContents(inactiveSoundManifest).asText.get())
require(activeModelCodes.isNotEmpty() && activeModelCodes.all { it.matches(Regex("[a-z0-9_-]+")) }) {
    "Invalid active encounter model manifest"
}
val retiredModelPaths = file("src/main/resources/assets/gtsr/liminal").listFiles().orEmpty()
    .filter { it.isDirectory && it.name !in activeModelCodes }.map { "assets/gtsr/liminal/${it.name}/**" }
require(inactiveSoundPaths.all { it.startsWith("assets/gtsr/sounds/combat/") && it.endsWith(".ogg") && !it.contains("..") }) {
    "Invalid retired sound path"
}

val encounterModels = fileTree(modelSource) { include("assets/gtsr/liminal/*/models/*.obj") }
val criticalModels = fileTree(modelSource) { include("assets/gtsr/critical/models/*.geometry.json") }
val weaponSources = fileTree(modelSource) { include("assets/gtsr/models/weapons/*.obj") }
val selection = providers.gradleProperty("models").orNull?.split(",")?.map { it.trim() }?.toSet().orEmpty()
val selectedIds = selection - modelGroups.toSet()
val groupIds = if (selectedIds.isEmpty()) emptyMap() else mapOf(
    "encounter" to activeModelCodes,
    "critical" to criticalModels.files.map { it.name.removeSuffix(".geometry.json") }.toSet(),
    "weapon" to weaponSources.files.map { it.nameWithoutExtension }.toSet(),
)
val unknownIds = selectedIds - groupIds.values.flatten().toSet()
require(unknownIds.isEmpty()) { "Unknown or inactive model(s): $unknownIds" }
fun wholeGroup(group: String) = selection.isEmpty() || group in selection
fun selected(group: String) = if (wholeGroup(group)) emptySet() else groupIds[group].orEmpty().intersect(selectedIds)

fun registerCompiler(
    taskName: String, groupName: String, compiler: String, sources: FileTree, tool: SourceSet,
) = tasks.register<JavaExec>(taskName) {
    group = "build"
    dependsOn(tool.classesTaskName)
    classpath = tool.runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.tools.$compiler")
    maxHeapSize = "512m"
    val target = layout.buildDirectory.dir("miaomodel/compiled/$groupName")
    val ids = selected(groupName)
    val suffix = if (groupName == "critical") ".geometry.json" else ".obj"
    val inputsForGroup = if (ids.isEmpty()) sources else sources.matching { include(ids.map { "**/$it$suffix" }) }
    inputs.files(inputsForGroup).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(target)
    if (modelMode == "rebuild") outputs.upToDateWhen { false }
    args(modelSource.absolutePath, target.get().asFile.absolutePath)
    if (groupName == "encounter") {
        inputs.file(activeModelManifest)
        inputs.dir("src/main/resources/assets/gtsr/textures/blocks")
        inputs.dir("src/main/resources/assets/gtsr/textures/items/lore")
        inputs.files(
            "src/main/resources/assets/gtsr/textures/items/spacetime_anchor_beacon.png",
            "src/main/resources/assets/gtsr/textures/items/spacetime_anchor_beacon_needle.png",
            "src/main/resources/assets/gtsr/textures/items/AbyssalObsessionBucket.png",
        )
        args(file("src/main/resources").absolutePath)
        args(ids.sorted())
    } else {
        args(ids.sorted().map { it + suffix })
    }
}
val modelCompilers = mapOf(
    "encounter" to registerCompiler("compileRigMeshes", "encounter", "RigMeshCompiler", encounterModels, assetCompiler),
    "critical" to registerCompiler("compileCriticalModels", "critical", "CriticalJsonCompiler", criticalModels, assetCompiler),
    "weapon" to registerCompiler("compileWeaponModels", "weapon", "WeaponModelCompiler", weaponSources, weaponAssetCompiler),
)

tasks.register<Sync>("stageModelPack") {
    into(modelCandidate)
    duplicatesStrategy = DuplicatesStrategy.FAIL
    if (modelGroups.any { !wholeGroup(it) }) dependsOn("verifyBaseModelPack")
    for ((key, compiler) in modelCompilers) {
        val ids = selected(key)
        if (!wholeGroup(key)) {
            from(modelPack.resolve(key)) {
                into(key)
                exclude(ids.flatMap { listOf("**/$it.rigmesh", "**/$it.mtl", "**/$it.geometry.gcjb", "**/$it.weaponmesh") })
            }
        }
        if (wholeGroup(key) || ids.isNotEmpty()) {
            from(compiler) { into(key) }
            if (key == "encounter") {
                from(modelSource) {
                    into(key)
                    include((ids.ifEmpty { activeModelCodes }).map { "assets/gtsr/liminal/$it/models/*.mtl" })
                }
            }
        }
    }
}
apply(from = "gradle/miaomodel.gradle")

val remasterSources = fileTree("src/main/resources") {
    include("assets/gtsr/remaster/prefabs/**/*.json.gz")
}
val compiledRemasterJson = layout.buildDirectory.dir("generated/remaster-json")
val compileRemasterJson = tasks.register<JavaExec>("compileRemasterJson") {
    group = "build"
    description = "Compile all prefab headers and slices with exact decompressed-byte roundtrips."
    dependsOn(assetCompiler.classesTaskName)
    classpath = assetCompiler.runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.tools.RemasterJsonCompiler")
    maxHeapSize = "256m"
    inputs.files(remasterSources).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.dir(compiledRemasterJson)
    args(file("src/main/resources").absolutePath, compiledRemasterJson.get().asFile.absolutePath)
}

// The live construction diagram draws its sectors and pads directly; retired baked maps stay out
// of every archive, including stale ProcessResources output from an incremental build.
val retiredCenterPreviewResources = "assets/gtsr/textures/gui/orecenter/map/**"
tasks.withType<Jar>().configureEach {
    exclude(retiredCenterPreviewResources)
}

tasks.named<ProcessResources>("processResources") {
    dependsOn(compileRemasterJson, if (modelMode == "pack") "validateModelPack" else "prepareModelPack")
    // Pad 2 keeps its own layout if the generator ever gives it a different template.
    filesMatching("assets/gtsr/orecenter/module-2-*.gz") {
        val first = file.resolveSibling(name.replaceFirst("module-2-", "module-1-"))
        if (first.isFile && file.readBytes().contentEquals(first.readBytes())) exclude()
    }
    exclude("assets/gtsr/liminal/*/models/*.obj")
    exclude("assets/gtsr/critical/models/*.geometry.json")
    exclude("assets/gtsr/remaster/prefabs/**/*.json.gz")
    exclude("assets/gtsr/models/weapons/*.obj")
    exclude(retiredModelPaths)
    exclude(inactiveSoundPaths)
    exclude("assets/gtsr/sounds/inactive-sounds.txt")
    exclude(retiredCenterPreviewResources)
    modelGroups.forEach { from(runtimeModels.resolve(it)) }
    from(compiledRemasterJson)
}

// Keep the native authoring tree on the development classpath. Only the runtime JAR aggregates
// leaves, so one outer DEFLATE stream can reuse their shared vocabulary. testlabJar inherits this spec.
val questRoot = "assets/gtsr/bqquests"
val packQuestLeaves = tasks.register<Zip>("packQuestLeaves") {
    archiveFileName.set("leaves.zip")
    destinationDirectory.set(layout.buildDirectory.dir("generated/quest-pack"))
    entryCompression = ZipEntryCompression.STORED
    isPreserveFileTimestamps = false
    isReproducibleFileOrder = true
    duplicatesStrategy = DuplicatesStrategy.FAIL
    from("src/main/resources") {
        include("$questRoot/Quests/**/*.json", "$questRoot/QuestLines/**/*.json")
    }
}

tasks.jar {
    exclude("$questRoot/Quests/**", "$questRoot/QuestLines/**")
    from(packQuestLeaves) { into(questRoot) }
}

// Author resources remain original OBJ/JSON files; only runtime resources use compiled representations.
// Keep them explicitly available in sources archives even when the convention plugin uses processed resources.
tasks.matching { it.name == "sourcesJar" }.configureEach {
    (this as Jar).from(modelSource) {
        include("assets/gtsr/liminal/*/models/*.mtl")
        include("assets/gtsr/liminal/*/models/*.obj")
        include("assets/gtsr/critical/models/*.geometry.json")
        include("assets/gtsr/models/weapons/*.obj")
    }
    from("src/main/resources") {
        include("assets/gtsr/remaster/prefabs/**/*.json.gz")
        duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    }
}

val verifyRigMeshContracts = tasks.register<JavaExec>("verifyRigMeshContracts") {
    group = "verification"
    description = "Verify mesh parsing, compiled input defenses and all 40 independent legacy golden models."
    dependsOn(tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.client.encounter.RigMeshDataContracts")
    maxHeapSize = "512m"
    args(
        modelSource.resolve("assets/gtsr/liminal").absolutePath,
        file("src/test/resources/encounter/rigmesh-golden.tsv").absolutePath,
        activeModelManifest.asFile.absolutePath,
    )
    inputs.files(encounterModels).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(activeModelManifest)
    inputs.file("src/test/resources/encounter/rigmesh-golden.tsv")
}

val verifyEchoRosterContracts = tasks.register<JavaExec>("verifyEchoRosterContracts") {
    group = "verification"
    description = "Verify retired monster mappings, gameplay dependencies and the runtime sound closure."
    dependsOn(tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoRosterContracts")
    maxHeapSize = "512m"
    args(file("src/main/resources").absolutePath)
    if (!packOnly) args(modelSource.absolutePath)
}

val verifyCriticalJsonContracts = tasks.register<JavaExec>("verifyCriticalJsonContracts") {
    group = "verification"
    description = "Verify strict lossless decoding and the actual binary-only critical resource loader."
    dependsOn(tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.common.critical.CriticalJsonDataContracts")
    maxHeapSize = "256m"
    args(modelSource.absolutePath, runtimeModels.resolve("critical").absolutePath)
    inputs.files(criticalModels).withPathSensitivity(PathSensitivity.RELATIVE)
}

val verifyRemasterJsonContracts = tasks.register<JavaExec>("verifyRemasterJsonContracts") {
    group = "verification"
    description = "Verify actual prefab/entrance/slice loading, full data identity and bounded lazy caches."
    dependsOn(tasks.named("testClasses"), compileRemasterJson)
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalogContracts")
    maxHeapSize = "256m"
    args(
        file("src/main/resources").absolutePath,
        compiledRemasterJson.get().asFile.absolutePath,
        layout.buildDirectory.dir("tmp/remaster-contracts").get().asFile.absolutePath,
    )
}

val verifyWeaponModelContracts = tasks.register<JavaExec>("verifyWeaponModelContracts") {
    group = "verification"
    description = "Compare native Forge draw events, float bits and resource override behavior."
    dependsOn(tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.client.weapons.WeaponModelContracts")
    maxHeapSize = "256m"
    args(modelSource.absolutePath)
}

val verifyBossCombatContracts = tasks.register<JavaExec>("verifyBossCombatContracts") {
    group = "verification"
    description = "Verify boss damage scope, real health attributes, potion lifecycle and shared cast timing."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath
    mainClass.set("com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossCombatContracts")
    maxHeapSize = "256m"
}

// GT's public entry classes link these APIs even though this fixture never runs their mod lifecycle.
val portableRecipeContractRuntime = configurations.create("portableRecipeContractRuntime") {
    isTransitive = false
}
// The catalog inspects GT meta-items whose native superclass implements AppleCore's IEdible API.
val neiGroupingContractRuntime = configurations.create("neiGroupingContractRuntime") {
    isTransitive = false
}
val neiLegacyGroupingContractRuntime = configurations.create("neiLegacyGroupingContractRuntime") {
    isTransitive = false
}
// The isolated Java-17 fixture applies lwjgl3ify's official Forge reflection fix, without booting a client.
val weaponEnchantmentContractRuntime = configurations.create("weaponEnchantmentContractRuntime") {
    isTransitive = false
}
// Native AEApi initializes the wireless terminal, whose public type links the same Baubles API as AE's own build.
val centerNativeInventoryContractRuntime = configurations.create("centerNativeInventoryContractRuntime") {
    isTransitive = false
}
dependencies {
    add(centerNativeInventoryContractRuntime.name, "com.github.GTNewHorizons:Baubles-Expanded:2.2.30-GTNH:dev")
    add(weaponEnchantmentContractRuntime.name, "com.github.GTNewHorizons:lwjgl3ify:3.1.0")
    add(neiLegacyGroupingContractRuntime.name, "com.github.GTNewHorizons:NotEnoughItems:2.8.171-GTNH:dev")
    add(neiGroupingContractRuntime.name, "com.github.GTNewHorizons:AppleCore:3.3.13:dev")
    add(neiGroupingContractRuntime.name, "com.github.GTNewHorizons:CodeChickenCore:1.4.24:dev")
    add(portableRecipeContractRuntime.name, "com.falsepattern:chunkapi-mc1.7.10:0.8.4:dev")
    add(portableRecipeContractRuntime.name, "com.falsepattern:endlessids-mc1.7.10:1.7.4:dev")
    add(portableRecipeContractRuntime.name, "com.falsepattern:falsepatternlib-mc1.7.10:1.12.2:dev")
    // Same Java-17 multi-release shim used by tools/tests/turbine_restart/run.py.
    add(portableRecipeContractRuntime.name, "xyz.wagyourtail.jvmdowngrader:jvmdowngrader-java-api:1.3.5:downgraded-8")
}
// GT links its optional interfaces while reflecting on controller seats and its Java 8 shim during overclocking.
tasks.named<Test>("test") {
    classpath += sourceSets["main"].compileClasspath + portableRecipeContractRuntime + centerNativeInventoryContractRuntime
}
sourceSets["test"].compileClasspath += neiGroupingContractRuntime
val verifyPortableWeaponRecipeContracts = tasks.register<JavaExec>("verifyPortableWeaponRecipeContracts") {
    group = "verification"
    description = "Verify portable recipes and schematic/cache isolation with the native GT .279 backend."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath +
        sourceSets["main"].compileClasspath + portableRecipeContractRuntime
    mainClass.set("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
    maxHeapSize = "512m"
    systemProperty("java.awt.headless", "true")
    val contractDirectory = layout.buildDirectory.dir("portable-recipe-contract").get().asFile
    workingDir(contractDirectory)
    doFirst { contractDirectory.mkdirs() }
}

val verifyTurbineCasingLightContracts = tasks.register<JavaExec>("verifyTurbineCasingLightContracts") {
    group = "verification"
    description = "Verify native light reuse and world boundaries within a single turbine render."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.machinevisual.MachineVisualRenderAccessContracts")
    maxHeapSize = "256m"
}

val verifyTurbineMeshContracts = tasks.register<JavaExec>("verifyTurbineMeshContracts") {
    group = "verification"
    description = "Check native turbine mesh reuse and retirement without creating a GL context."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.machinevisual.MachineVisualMeshCacheContracts")
    maxHeapSize = "256m"
}

val verifySharedMeshContracts = tasks.register<JavaExec>("verifySharedMeshContracts") {
    group = "verification"
    description = "Check shared GTNHLib buffer ownership, failure cleanup and resource reload without OpenGL."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.render.ClientMeshContracts")
    maxHeapSize = "256m"
}

val verifyCriticalDynamicRenderContracts = tasks.register<JavaExec>("verifyCriticalDynamicRenderContracts") {
    group = "verification"
    description = "Check real critical group admission and dynamic-only mesh lifecycle without OpenGL."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.critical.CriticalDynamicRenderContracts")
    maxHeapSize = "512m"
}

val verifyVirtualStructureContracts = tasks.register<JavaExec>("verifyVirtualStructureContracts") {
    group = "verification"
    description = "Check bounded virtual installation snapshots and stale owner generation rejection."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.common.machinevisual.VirtualStructureContracts")
    maxHeapSize = "256m"
}

val verifyMachineDecorationContracts = tasks.register<JavaExec>("verifyMachineDecorationContracts") {
    group = "verification"
    description = "Verify client animation admission and geometry without querying the world for clearance."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.machinevisual.MachineDecorationContracts")
    maxHeapSize = "256m"
}

val verifyProsperityClientIdentityContracts = tasks.register<JavaExec>("verifyProsperityClientIdentityContracts") {
    group = "verification"
    description = "Verify server-login recipient identity and queued-client lifecycle without a game."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.network.ClientRecipientIdentityContracts")
    maxHeapSize = "256m"
    systemProperty("java.awt.headless", "true")
}
val verifyProsperityLoginMixinContracts = tasks.register<JavaExec>("verifyProsperityLoginMixinContracts") {
    group = "verification"
    description = "Apply the client login Mixins to actual Forge 1.7.10 classes without a game."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.network.LoginIdentityMixinContracts")
    args(layout.buildDirectory.dir("prosperity-login-mixin-contract/mcp").get().asFile.absolutePath, "mcp")
    val mappings = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.GenSrgMappingsTask>("generateForgeSrgMappings")
    systemProperty("mixin.env.remapRefMap", "true")
    systemProperty("mixin.env.refMapRemappingFile", mappings.get().srgToMcp.get().asFile.absolutePath)
    maxHeapSize = "256m"
    systemProperty("java.awt.headless", "true")
}
// Use the same official Forge-patched classes and production MCP-to-SRG toolchain, never hand-renamed fixtures.
val loginIdentityMinecraft = tasks.register<Jar>("loginIdentityMinecraft") {
    dependsOn(tasks.named("patchedMcClasses"))
    from(sourceSets["patchedMc"].output)
    include("net/minecraft/client/network/NetHandlerLoginClient.class")
    include("net/minecraft/network/login/server/S02PacketLoginSuccess.class")
    archiveFileName.set("forge-1614-login-mcp.jar")
    destinationDirectory.set(layout.buildDirectory.dir("prosperity-login-mixin-contract/input"))
}
val loginSrgMinecraft = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("reobfLoginIdentityMinecraft") {
    archiveFileName.set("forge-1614-login-srg.jar")
}
val loginRuntimeJar = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("reobfJar")
val verifyProsperityLoginSrgMixinContracts = tasks.register<JavaExec>("verifyProsperityLoginSrgMixinContracts") {
    group = "verification"
    description = "Apply the login Mixins and production refmap to official Forge 1614 classes reobfuscated to SRG."
    dependsOn(tasks.named("testClasses"), loginSrgMinecraft, loginRuntimeJar)
    classpath = files(loginSrgMinecraft.flatMap { it.archiveFile }, loginRuntimeJar.flatMap { it.archiveFile }) +
        sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.network.LoginIdentityMixinContracts")
    args(layout.buildDirectory.dir("prosperity-login-mixin-contract/srg").get().asFile.absolutePath, "srg",
        loginRuntimeJar.get().archiveFile.get().asFile.absolutePath)
    maxHeapSize = "256m"
    systemProperty("java.awt.headless", "true")
}

val verifySolarTooltipContracts = tasks.register<JavaExec>("verifySolarTooltipContracts") {
    group = "verification"
    description = "Verify boiler table rows retain the exact policy labels, fixed flow and multipliers."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.client.tooltip.SolarTooltipTableContracts")
    maxHeapSize = "256m"
}

mapOf(
    "verifyReviewedStructures" to "com.miaokatze.gtsr.common.structure.ReviewedStructureContracts",
    "verifyReviewedEffects" to "com.miaokatze.gtsr.common.machinevisual.ReviewedEffectsContract",
    "verifyMegaTurbinePolicy" to "com.miaokatze.gtsr.common.machine.turbine.MegaSteamTurbinePolicyContract",
    "verifyMegaTurbineTooltip" to "com.miaokatze.gtsr.client.tooltip.MegaTurbineTooltipContract",
    "verifyReviewedTooltipCatalog" to "com.miaokatze.gtsr.client.tooltip.ReviewedTooltipCatalogContract",
    "verifyNEIGrouping" to "com.miaokatze.gtsr.client.nei.NEIGroupingContracts",
    "verifyNEILegacyGrouping" to "com.miaokatze.gtsr.client.nei.NEIGroupingContracts",
    "verifySteamFluidDrillCycle" to "com.miaokatze.gtsr.common.machine.SteamFluidDrillCycleContract",
    "verifySteamFuelAccount" to "com.miaokatze.gtsr.common.steam.SteamFuelAccountContract",
    "verifySteamRecipeProcessingLogic" to "com.miaokatze.gtsr.common.machine.SteamRecipeProcessingLogicContract",
    "verifyHeavySteamTurbineCycle" to "com.miaokatze.gtsr.common.machine.turbine.HeavySteamTurbineCycleContract",
    "verifyKineticArrayContracts" to "com.miaokatze.gtsr.common.machine.KineticArrayContracts",
    "verifySingularityIdentityDrop" to "com.miaokatze.gtsr.common.blocks.SingularityIdentityDropContract",
    "verifySingularityScanOrder" to "com.miaokatze.gtsr.common.blocks.SingularityScanOrderContract",
    "verifySingularityClientFx" to "com.miaokatze.gtsr.common.tick.SingularityClientFxContracts",
    "verifyCenterQueueMigration" to "com.miaokatze.gtsr.common.machine.orecenter.CenterQueueMigrationContracts",
    "verifyCenterParallelBalance" to "com.miaokatze.gtsr.common.machine.orecenter.CenterParallelBalanceContracts",
    "verifyCenterRecipes" to "com.miaokatze.gtsr.loader.recipes.OreIntegrationCenterRecipeContracts",
    "verifyCenterGraphCache" to "com.miaokatze.gtsr.common.machine.orecenter.CenterGraphCacheContracts",
    "verifyNativeFluidRegistration" to "com.miaokatze.gtsr.common.dimension.prosperity.fluid.NativeFluidRegistrationContracts",
    "verifyNativeFluidConsumers" to "com.miaokatze.gtsr.loader.recipes.NativeFluidConsumerContracts",
    "verifyProsperityTrees" to "com.miaokatze.gtsr.common.dimension.prosperity.ruins.ProsperityTreeContracts",
    "verifyProsperityPosteaMigration" to "com.miaokatze.gtsr.common.dimension.prosperity.compatibility.ProsperityPosteaMigrationContracts",
    "verifyWeaponEnchantmentRegistration" to "com.miaokatze.gtsr.common.weapons.WeaponEnchantmentRegistrationContracts",
    "verifyChunkLoadingPolicy" to "com.miaokatze.gtsr.common.util.ChunkLoadingPolicyContracts",
    "verifyCenterRecovery" to "com.miaokatze.gtsr.common.machine.orecenter.CenterRecoveryContracts",
    "verifyRecoveryNativeClock" to "com.miaokatze.gtsr.common.machine.recovery.RecoveryNativeClockContracts",
    "verifyRecoveryMixins" to "com.miaokatze.gtsr.common.machine.recovery.RecoveryMixinTransformContracts",
    "verifyRecoveryRuntimeMixins" to "com.miaokatze.gtsr.common.machine.recovery.RecoveryMixinTransformContracts",
).forEach { (name, entry) ->
    val contract = tasks.register<JavaExec>(name) {
        group = "verification"
        dependsOn(tasks.named("testClasses"))
        classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath +
            sourceSets["main"].compileClasspath + portableRecipeContractRuntime
        mainClass.set(entry)
        if (name.startsWith("verifyCenter") || name == "verifyKineticArrayContracts" || name == "verifySteamRecipeProcessingLogic") {
            // Parallel native GT fixtures must not concurrently rewrite the same MachineStats.cfg.
            systemProperty("gtsr.contract.minecraftHome", layout.buildDirectory.dir("contract-home/$name").get().asFile.absolutePath)
        }
        if (name == "verifyNEIGrouping") classpath += neiGroupingContractRuntime
        if (name == "verifyWeaponEnchantmentRegistration") {
            classpath += weaponEnchantmentContractRuntime
            systemProperty("gtsr.contract.earlyTransformer",
                "com.miaokatze.gtsr.common.weapons.WeaponEnchantmentRegistrationContracts\$ForgeReflectionTransformer")
        }
        if (name.startsWith("verifyNativeFluid")) {
            systemProperty("gtsr.contract.earlyTransformer",
                "com.miaokatze.gtsr.common.dimension.prosperity.fluid.NativeFluidEventTransformer")
        }
        if (name == "verifyNEILegacyGrouping") {
            classpath = classpath.filter { !it.name.startsWith("NotEnoughItems-") } +
                neiGroupingContractRuntime + neiLegacyGroupingContractRuntime
            args("legacy")
            systemProperty("gtsr.contract.earlyTransformer",
                "com.miaokatze.gtsr.client.nei.NEIGroupingContracts\$NbtAccessTransformer")
        }
        if (name == "verifyRecoveryRuntimeMixins") args("build/recovery-runtime-contract", "runtime")
        if (name == "verifyRecoveryMixins" || name == "verifyRecoveryRuntimeMixins") {
            // Apply production SRG refmaps to the actual Forge-patched MCP classes used by these offline contracts.
            val mappings = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.GenSrgMappingsTask>("generateForgeSrgMappings")
            systemProperty("mixin.env.remapRefMap", "true")
            systemProperty("mixin.env.refMapRemappingFile", mappings.get().srgToMcp.get().asFile.absolutePath)
        }
        if (name == "verifyCenterRecovery") {
            classpath += centerNativeInventoryContractRuntime
            val layouts = layout.projectDirectory.dir("src/main/resources/assets/gtsr/orecenter")
            inputs.dir(layouts)
            systemProperty("gtsr.centerLayouts", layouts.asFile.absolutePath)
            providers.gradleProperty("gtnhContractJava").orNull?.let { setExecutable(it) }
            systemProperty("gtsr.centerFacingReport", layout.buildDirectory.file("reports/center-facing/report.json").get().asFile.absolutePath)
            if (providers.gradleProperty("centerFacingOnly").orNull == "true") {
                args("--facing-only")
            }
        }
        maxHeapSize = "256m"
        systemProperty("java.awt.headless", "true")
    }
    // Exact native IC2 implementation is an explicit fixture input, not a game dependency.
    if (!name.startsWith("verifyNativeFluid") || providers.gradleProperty("nativeFluidContractIc2Jar").isPresent) {
        tasks.named("check") { dependsOn(contract) }
    }
}

tasks.named("check") {
    dependsOn(verifySolarTooltipContracts)
    dependsOn(verifyBossCombatContracts)
    if (!packOnly) {
        dependsOn(verifyRigMeshContracts, verifyCriticalJsonContracts, verifyWeaponModelContracts)
    } else {
        logger.lifecycle("No model sources at $modelSource. Skipping source comparisons for rigs, critical models and weapons.")
    }
    dependsOn(verifyEchoRosterContracts)
    dependsOn(verifyRemasterJsonContracts)
    dependsOn(verifyPortableWeaponRecipeContracts)
    dependsOn(verifyTurbineCasingLightContracts)
    dependsOn(verifyTurbineMeshContracts)
    dependsOn(verifySharedMeshContracts, verifyCriticalDynamicRenderContracts, verifyVirtualStructureContracts)
    dependsOn(verifyMachineDecorationContracts)
    dependsOn(verifyProsperityClientIdentityContracts)
    dependsOn(verifyProsperityLoginMixinContracts)
    dependsOn(verifyProsperityLoginSrgMixinContracts)
}

// Gradle writes nonempty parent directories too. Rewrite only runtime archives through standard Java ZIP APIs.
// Keep the two directory entries used by the manifest convention and the existing texture diagnostic.
tasks.named<Jar>("jar") {
    dependsOn(assetCompiler.classesTaskName)
    val runner = objects.newInstance<RuntimeArchiveExec>()
    val toolClasspath = assetCompiler.runtimeClasspath
    val producedArchive = archiveFile
    val ownedBuild = layout.buildDirectory
    inputs.files(toolClasspath).withPathSensitivity(PathSensitivity.RELATIVE)
    doLast {
        runner.execOperations.javaexec {
            classpath = toolClasspath
            mainClass.set("com.miaokatze.gtsr.tools.CompactRuntimeJar")
            maxHeapSize = "256m"
            args(producedArchive.get().asFile.absolutePath, ownedBuild.get().asFile.absolutePath)
        }
    }
}

tasks.named("reobfJar") {
    dependsOn(assetCompiler.classesTaskName)
    val runner = objects.newInstance<RuntimeArchiveExec>()
    val toolClasspath = assetCompiler.runtimeClasspath
    val producedArchives = outputs.files
    val ownedBuild = layout.buildDirectory
    inputs.files(toolClasspath).withPathSensitivity(PathSensitivity.RELATIVE)
    doLast {
        producedArchives.files.filter { it.isFile && it.extension == "jar" }.forEach { archive ->
            runner.execOperations.javaexec {
                classpath = toolClasspath
                mainClass.set("com.miaokatze.gtsr.tools.CompactRuntimeJar")
                maxHeapSize = "256m"
                args(archive.absolutePath, ownedBuild.get().asFile.absolutePath)
            }
        }
    }
}

// A complete replacement variant, never an addon to the ordinary GTSR jar.
val testlabSourceSet = sourceSets.create("testlab") {
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath
    runtimeClasspath += output + compileClasspath + sourceSets.main.get().runtimeClasspath
}
configurations.named(testlabSourceSet.implementationConfigurationName) { extendsFrom(configurations.implementation.get()) }
configurations.named(testlabSourceSet.compileOnlyConfigurationName) { extendsFrom(configurations.compileOnly.get()) }
configurations.named(testlabSourceSet.annotationProcessorConfigurationName) { extendsFrom(configurations.annotationProcessor.get()) }

// Detached CPU contracts: no product-class overlays and no game/runtime probe registration.
val physicalConstructionContracts = sourceSets.create("physicalConstructionContracts") {
    java.setSrcDirs(listOf("tools/tests", "tools/critical"))
    java.include("CriticalConstructionEconomyContract.java", "CriticalPhysicalConstructionContract.java", "CriticalV32Fixture.java")
    compileClasspath += sourceSets.main.get().output + sourceSets.main.get().compileClasspath + sourceSets["patchedMc"].output
    runtimeClasspath += output + compileClasspath
}
configurations.named(physicalConstructionContracts.implementationConfigurationName) { extendsFrom(configurations.implementation.get()) }
configurations.named(physicalConstructionContracts.compileOnlyConfigurationName) { extendsFrom(configurations.compileOnly.get()) }
configurations.named(physicalConstructionContracts.annotationProcessorConfigurationName) { extendsFrom(configurations.annotationProcessor.get()) }
listOf(
    "verifyCriticalPhysicalConstruction" to "com.miaokatze.gtsr.common.critical.CriticalPhysicalConstructionContract",
    "verifyCriticalPhysicalEconomy" to "com.miaokatze.gtsr.common.critical.CriticalConstructionEconomyContract"
).forEach { (taskName, entry) ->
    val physicalContract = tasks.register<JavaExec>(taskName) {
        group = "verification"
        description = "Verify physical construction against the current production classes or an explicit built candidate."
        dependsOn(tasks.named(physicalConstructionContracts.classesTaskName))
        val candidate = providers.gradleProperty("criticalContractJar")
        classpath = physicalConstructionContracts.output +
            (if (candidate.isPresent) files(candidate.get()) else sourceSets.main.get().output) +
            sourceSets.main.get().compileClasspath + sourceSets["patchedMc"].output +
            portableRecipeContractRuntime.filter { it.name.startsWith("jvmdowngrader-java-api-") }
        if (candidate.isPresent) args(candidate.get())
        mainClass.set(entry)
        providers.gradleProperty("gtnhContractJava").orNull?.let { setExecutable(it) }
        maxHeapSize = "1g"
        systemProperty("java.awt.headless", "true")
        val runtime = layout.buildDirectory.dir("physical-construction-contract/runtime").get().asFile
        workingDir(runtime)
        doFirst { runtime.mkdirs() }
    }
    tasks.named("check") { dependsOn(physicalContract) }
}
sourceSets.test {
    compileClasspath += testlabSourceSet.output
    runtimeClasspath += testlabSourceSet.output
}
// TestLab Core is a complete replacement. Both source sets also inherit the ordinary API dependency.
run {
    val explicitDev = providers.gradleProperty("miaokatzeCoreDevJar").orNull?.let { file(it) }
    val ordinaryName = Regex("miaokatzecore-.*(?<!-testlab)-dev[.]jar")
    val keep = Spec<File> { it != explicitDev && !ordinaryName.matches(it.name) }
    listOf(testlabSourceSet, sourceSets.test.get()).forEach { variant ->
        variant.compileClasspath = variant.compileClasspath.filter(keep)
        variant.runtimeClasspath = variant.runtimeClasspath.filter(keep)
    }
}
val testlabJar = tasks.register<Jar>("testlabJar") {
    group = "build"
    description = "Complete opt-in testlab replacement; do not install alongside the ordinary jar."
    archiveClassifier.set("testlab-dev")
    // Reuse every production CopySpec, including convention-added injected tags and mixin source sets.
    with(tasks.jar.get())
    from(testlabSourceSet.output)
    manifest.from(tasks.jar.get().manifest)
    manifest.attributes("Miaokatze-Testlab-Variant" to "replacement")
}
// RFG 2.x creates and fully configures this task through its reobf<JarTaskName> rule.
tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("reobfTestlabJar") {
    archiveClassifier.set("testlab")
    referenceClasspath.from(testlabSourceSet.compileClasspath)
    val productionReobf = tasks.named<com.gtnewhorizons.retrofuturagradle.mcp.ReobfuscatedJar>("reobfJar")
    extraSrgFiles.from(productionReobf.map { it.extraSrgFiles })
    extraSrgEntries.addAll(productionReobf.flatMap { it.extraSrgEntries })
}
val skipTestlabJar = providers.gradleProperty("skipTestlabJar")
    .map { it.equals("true", ignoreCase = true) }.getOrElse(false)
if (!skipTestlabJar) {
    tasks.named("assemble") { dependsOn("reobfTestlabJar") }
}

val verifyTestLabContracts = tasks.register<JavaExec>("verifyTestLabContracts") {
    group = "verification"
    description = "Verify disabled implementation linkage, catalog selection, and independent report-write retry."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) + sourceSets["test"].runtimeClasspath + sourceSets.main.get().compileClasspath
    mainClass.set("com.miaokatze.gtsr.common.dimension.testlab.TestLabContracts")
    args(layout.buildDirectory.file("reports/testlab/cases.json").get().asFile.absolutePath)
    maxHeapSize = "512m"
}
tasks.named("check") { dependsOn(verifyTestLabContracts) }

// Bind reports to the checkout that produced the loaded archive, including intentional local deletions.
val testlabSourceCommit = providers.exec { commandLine("git", "rev-parse", "HEAD") }
    .standardOutput.asText.map { it.trim() }
val testlabSourceDirty = providers.exec { commandLine("git", "status", "--porcelain", "--untracked-files=no") }
    .standardOutput.asText.map { it.isNotBlank().toString() }
tasks.withType<Jar>().configureEach {
    manifest.attributes(
        "Miaokatze-Source-Commit" to testlabSourceCommit.get(),
        "Miaokatze-Source-Dirty" to testlabSourceDirty.get(),
    )
}

// Package and verify the project-specific code and independent-asset licenses.
apply(from = "gradle/licensing.gradle.kts")

apply(from = "gradle/gtnh-compatibility.gradle")

// Reuse the existing isolated ASM stack when reading the reviewed modern GT registration classes.
tasks.named<JavaExec>("verifyCenterRecipes") {
    classpath = configurations.getByName("gtnhLinkageAsm") + classpath
}

val verifyGTNHBootstrapProfiles = tasks.register<JavaExec>("verifyGTNHBootstrapProfiles") {
    group = "verification"
    dependsOn(tasks.named("testClasses"))
    classpath = sourceSets["test"].runtimeClasspath + sourceSets["main"].compileClasspath
    mainClass.set("com.miaokatze.gtsr.bootstrap.GTNHCompatibilityBootstrapContract")
    maxHeapSize = "128m"
}
tasks.named("check") { dependsOn(verifyGTNHBootstrapProfiles) }

val verifyEnderIOLiquidConduitCompat = tasks.register<JavaExec>("verifyEnderIOLiquidConduitCompat") {
    group = "verification"
    description = "Verify GTSR fluid handlers against EnderIO 2.10.56 liquid conduit connection relaxation."
    dependsOn(tasks.named("testClasses"))
    classpath = files(layout.buildDirectory.dir("classes/java/patchedMc")) +
        sourceSets["test"].runtimeClasspath +
        sourceSets["main"].compileClasspath +
        portableRecipeContractRuntime
    mainClass.set("com.miaokatze.gtsr.common.machine.base.EnderIOLiquidConduitCompatContracts")
    maxHeapSize = "512m"
}
tasks.named("check") { dependsOn(verifyEnderIOLiquidConduitCompat) }
