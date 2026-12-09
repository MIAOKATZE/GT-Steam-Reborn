# GT-Steam-Reborn (GTSR) 约定与能力活地图

## 核心边界
1. 版本与依赖以 `gradle.properties`、`dependencies.gradle` 与 `GTSteamReborn.java` 的 `@Mod` 为准，不硬编码旧版本号。
2. `com.miaokatze.gtsr.api.*` 为纯共享扩展面，严禁导入 `net.minecraft.client.*` 或 `org.lwjgl.*`。
3. 可选跨模组依赖（`Thaumcraft`、`Botania`、`Angelica`、`waila`、`BetterQuesting`、`Postea`）保持 `compileOnly`，禁止升格污染发布 POM。
4. 复用 `MIAOKATZE-Core`，不在 GTSR 另造轮子：`AnimationV1`/`Sampler`、`Quest*Preflight`/`QuestProgressRecovery`、`AtomicFilePublisher`、`ItemOrderCatalog`、`RecipeRegistration`、`TooltipArt`/`NativeTooltip*`/`TooltipChart`/`TooltipTable`、`GlScope`/`AtlasGlintRenderer`/`ScrollEdges`。
5. 门禁：`python -B -X utf8 tools/verify_gtsr_boundaries.py`（单仓独立检出；CodeGT 全仓加 `--with-mod-lint`）、`python -B -X utf8 -m unittest tools/tests/test_verify_gtsr_boundaries.py`；实机见 `plan/测试维度指南.md`。

## 内部主入口
- 入口与注册：`com.miaokatze.gtsr.main.GTSteamReborn`、`register/*`、`loader/*`、`api/*`
- 业务与渲染：`common/*`、`client/*`、`compat/*`、`crossmod/*`、`mixin/*`
