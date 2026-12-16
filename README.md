<p align="center"><img alt="GTSR" src="README/GTSR.png"></p>

<h1 align="center">GT-Steam-Reborn</h1>

<p align="center"><strong><em>GTNH 蒸汽时代扩展模组</em></strong><br><strong><em>GTNH Steam Age Expansion Mod</em></strong></p>

<p align="center">
  <a href="LICENSE"><img alt="Code license AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg"></a>
  <img alt="Minecraft 1.7.10" src="https://img.shields.io/badge/Minecraft-1.7.10-blue.svg">
  <img alt="Forge 10.13.4.1614" src="https://img.shields.io/badge/Forge-10.13.4.1614-blue.svg">
  <a href="https://github.com/GTNewHorizons/GT-New-Horizons-Modpack"><img alt="GTNH 2.9.0–2.9.3" src="https://img.shields.io/badge/GTNH-2.9.0--2.9.3-orange.svg"></a>
  <img alt="GTSR latest release" src="https://img.shields.io/github/v/release/MIAOKATZE/GT-Steam-Reborn?label=GTSR&amp;color=green">
</p>

| 前置 / Requirement | 版本 / Version |
| --- | --- |
| GTNH | 2.9.0–2.9.3（主测 2.9.3 / primary tested on 2.9.3） |
| [MIAOKATZE Core](https://github.com/MIAOKATZE/MIAOKATZE-Core) | 最低 `1.0.5`，随附推荐 `1.0.7`；客户端与服务端均需手动安装普通运行包 / Min `1.0.5`, bundled recommended `1.0.7`; install the runtime JAR manually on both client and server |
| 下载 / Download | [最新发布版 / Latest Release](https://github.com/MIAOKATZE/GT-Steam-Reborn/releases/latest) — 仅下载 `gtsr-v*.jar` 与 `miaokatzecore-v*.jar`（**不要**下载 `-dev.jar` 或 `-sources.jar`） / Download only `gtsr-v*.jar` and `miaokatzecore-v*.jar` (do **not** use `-dev.jar` or `-sources.jar`) |

GTSR 为 GTNH 扩展完整的蒸汽工业、跨维度枢纽物流、多工序联合链路与奇点科技：从青铜加工基地与重型蒸汽轮机起步，逐步推进过热、致密与超临界蒸汽设备，前往繁荣维度探索遗址并带回六条流体工业线，最终借助拟态织机分阶段建成临界机器。

GTSR expands GTNH with steam-age industry, cross-dimensional hub logistics, integrated multi-stage processing, and singularity tech. Start with bronze steam machines and the Heavy Steam Turbine, scale into superheated, dense, and supercritical steam, explore the Prosperity dimension for six resource fluid lines, and construct Critical Machines in stages through the Mimetic Loom.

**第一步 / First Steps**：安装 GTSR 与 Core 普通运行包并进入游戏后，可在 BetterQuesting 中跟随内置的 **101 题「GT Steam Reborn」任务线**起步（未装 BQ 时静默停用），或先建造大型焦炉、蒸汽流体钻井、大型蒸汽熔炉与青铜级重型蒸汽轮机。悬停受支持的控制器时，按当前绑定键（默认 **V**）收纳/展开长说明，按 **Alt+V** 切换物品提示动画（文字始终保留）；GregTech 的 Shift 结构页照常可用。

After installing the runtime JARs for GTSR and Core, follow the built-in **101-quest "GT Steam Reborn" questline** in BetterQuesting (silently disabled if BQ is absent), or begin with the Large Coke Oven, Steam Fluid Drill, Large Steam Furnace, and Bronze Heavy Steam Turbine. Hover a supported controller and press **V** (default) to collapse/expand long tooltips, or **Alt+V** to toggle tooltip animations; GregTech's Shift structure page remains available.

## 从基地到远征 / From Base to Expedition

| 你想做什么 / Goal | 可以从哪里开始 / Where to Start |
|---|---|
| 扩建青铜基地 / Expand bronze base | 大型焦炉与加固砖高炉建立材料基础，大型蒸汽熔炉承接批量熔炼；空气压缩机、大气离心机补足气体供应。 / Start with Large Coke Oven, Reinforced Brick Blast Furnace, Large Steam Furnace, Air Compressor, and Atmospheric Centrifuge. |
| 让加工持续运转 / Keep steam running | 蒸汽流体钻井解决水源，地热锅炉和太阳能阵列提供蒸汽；自驱式机械蒸汽压缩机将普通蒸汽转为过热蒸汽。先留足水和输出空间，再提高负荷。 / Pair Steam Fluid Drill with Geothermal Boiler or Solar Array, and use Gear Steam Compressor for superheated steam. |
| 用普通蒸汽起步发电 / Early steam power | 重型蒸汽轮机（青铜起，100% 效率为 256 EU/t）以普通蒸汽起步发电；先接好蒸馏水回收与动力输出，再逐步提高供汽与材质档位。 / Start power generation with a Bronze Heavy Steam Turbine (256 EU/t at 100% efficiency) with distilled water recovery and dynamo output ready. |
| 把远方工坊接回主基地 / Link remote sites | 建设蒸汽枢纽阵列与蓄水枢纽阵列，携带节点到矿场、加工间或其他维度；用机器终端检查方向、容量与传输速率。 / Build Steam and Water Hub Arrays with cache nodes and manage direction, capacity, and rates via the Machine Terminal. |
| 整合多工序与矿物加工 / Integrate ore & process lines | 奇点钻井枢纽收集远方资源，「矿物处理 石化 冶金 化工」联合链路集成中心编排多工序加工链并安装加工、增幅与物流模块。 / Gather remote resources with Singularity Drilling Hub and chain ore/chemical stages in the Integrated Process Center. |
| 把蒸汽推进到更高阶段 / Scale into advanced steam | 热化学致密蒸汽发生系统拓展燃料供应，致密态蒸汽操控装置与双奇点纠缠设备支撑储运、发电和高级加工。 / Scale steam with TCDS, Dense State Steam Manipulator, and both Singularity Entanglement machines. |
| 前往繁荣探索 / Explore Prosperity | 标记时空锚定信标并备好武器和弹药；在主世界找到时空奇点祭坛，阅读剧情板并持杖激活，或用时空奇点校准工程建立稳定通道。 / Mark a Spacetime Anchor Beacon, prepare weapons/ammo, and enter Prosperity via a Spacetime Singularity Altar or Spacetime Singularity Calibration Engineering. |

这些路线可以并行建设。锅炉、枢纽和加工机的总吞吐需要一起规划：只扩建机器并行而不补足供汽、冷却或输出空间，产线仍会受最弱的一环限制。熟悉当前机器的界面状态，再逐项提高负荷，比一次把所有档位拉满更容易找到瓶颈。

> [!NOTE]
> This is an unofficial mod. Please avoid discussing this mod in official GTNH forums.
> 这是一个非官方模组，讨论此模组时请注意场合。

> 📖 **完整文档请查阅 [Wiki](https://miaokatze.com/guide/gtsr) / For full documentation, see the [Wiki](https://miaokatze.com/guide/gtsr)**

## 下载与版本需求 / Downloads & Requirements

| GTNH | GTSR 版本范围 / Version range | 前置 Core / Required Core | 下载 / Download |
| --- | --- | --- | :--: |
| 2.9.0–2.9.3 正式版 / final（主测 2.9.3） | 以对应发行说明为准（本页核查基线 `v2.2.42`） / See release notes (audited at `v2.2.42`) | 最低 `1.0.5`，随附推荐 `1.0.7` / Min `1.0.5`, bundled `1.0.7` | [最新发布版 / Latest release](https://github.com/MIAOKATZE/GT-Steam-Reborn/releases/latest) |
| 2.9.0 RC-1 / RC-2 | 2.0.0 ~ 2.0.46 | 见该版发行说明 / See release notes | [v2.0.46](https://github.com/MIAOKATZE/GT-Steam-Reborn/releases/tag/v2.0.46) |

**安装与选包 / Installation & Asset Selection**：客户端与服务端均放入普通运行包 `gtsr-v*.jar` 和前置 `miaokatzecore-v*.jar`（Release 页面已随附推荐版本），并删除旧版本 JAR。`-dev.jar`（反混淆开发包）与 `-sources.jar`（源码包）仅供模组开发使用，请勿放进游戏 `mods` 目录。

Install the runtime JARs `gtsr-v*.jar` and `miaokatzecore-v*.jar` (bundled on the Release page) into `mods` on both client and server, removing older versions. Do **not** install `-dev.jar` or `-sources.jar`.

<details>
<summary>从源码构建 / Building from Source</summary>

从源码构建时，使用 `dependencies.gradle` 中声明版本的 Core dev 包（默认 `1.0.5`）；若本地同级 `../MIAOKATZE-Core/build/libs` 不存在且远端未发布对应坐标，可用 `-PmiaokatzeCoreRepository=<本地依赖目录>` 指向含该 dev 包与 POM 的 Maven 布局目录。

When building from source, supply the matching Core dev JAR (`1.0.5` by default in `dependencies.gradle`), or pass `-PmiaokatzeCoreRepository=<local Maven dir>` containing the dev JAR and POM.

</details>

## GTNL / SNL 可选兼容 / Optional compatibility

GTNL 联动为**可选功能**；未安装 GTNL 或保持默认关闭时，GTSR 完全按自身普通/高级蒸汽规则独立运行。两项兼容默认关闭，在 `config/gtsr/gtsr.cfg` 的 `general` 类别中按需启用，修改后需重启游戏或服务器。

| 配置 / Configuration | 作用 / Effect |
| --- | --- |
| `B:gtnlEnhancement=false` | 为 GTNL 蒸汽机启用 GTSR 过热加速与冷却仓；在 GTNL 原有处理倍率上再叠加 4 倍速度、4 倍每 tick 耗汽。 / Enables GTSR superheated boost (4x speed and 4x steam/t on top of GTNL's native modifiers) and cooling hatches for GTNL steam machines. |
| `B:gtnlPipelessSteam=false` | 允许支持的 GTSR 机器选装 GTNL 无管蒸汽输入仓（`WirelessSteamEnergyHatch` 两档）与无管喷流排气口，保留各机原有汽种与耗汽规则；并让 GTNL 无管蒸汽入库仓的过滤与计费统一识别 GT `steam` 与 IC2 `ic2steam` 两种普通蒸汽。 / Lets supported GTSR machines use GTNL pipeless steam hatches (tiers 0–1) while keeping each machine's native steam and cost rules, and lets GTNL pipeless steam inlets recognize both GT `steam` and IC2 `ic2steam`. |

增强只由真实、足额的过热汽支付触发；普通汽和残留过热汽混供不会凭样本获得加速。冷却按实扣体积结算：过热汽 1 L 回收普通汽 1 L，普通汽每 160 L 回收蒸馏水 1 L；未输出余量保留。无管仓沿用自身网络补汽机制，机器只从其本地罐扣汽，且保留原有储罐内容与上游倍率；旧机的喷流排气口使用原有 GT 流体输出位。

Both options are disabled by default and require a restart; without GTNL (or with both flags off), GTSR runs standalone on its native steam rules. Enhancement triggers only on full real superheated-steam payment and refunds cooling by actual volume paid (1 L superheated → 1 L steam; 160 L steam → 1 L distilled water). Pipeless support draws only from the hatch's local tank, preserves native fuel/cost rules and upstream multipliers, and recognizes both `steam` and `ic2steam` on GTNL pipeless inlets.

***

## 临界机器 / Critical Machines

**临界机器需要通过 [拟态织机] 分阶段完成建设。** 下图为结构渲染图。

**Critical machines are built in stages through a [Mimetic Loom].** The images below are structure renders.

<table>
<tr><td align="center"><img width="360" src="README/renders/critical-solar.png" alt="维度辐照耦合锅炉 / Dimensional Irradiance Coupling Boiler"><br>维度辐照耦合锅炉 / Dimensional Irradiance Coupling Boiler</td><td align="center"><img width="360" src="README/renders/critical-turbine.png" alt="超临界蒸汽脉冲动力核心 / Supercritical Steam Pulse Power Core"><br>超临界蒸汽脉冲动力核心 / Supercritical Steam Pulse Power Core</td></tr>
<tr><td align="center"><img width="360" src="README/renders/critical-battery.png" alt="多相热化学反应核心 / Multiphase Thermochemical Reaction Core"><br>多相热化学反应核心 / Multiphase Thermochemical Reaction Core</td><td align="center"><img width="360" src="README/renders/critical-sun.png" alt="人工恒星约束核心 / Artificial Stellar Confinement Core"><br>人工恒星约束核心 / Artificial Stellar Confinement Core</td></tr>
<tr><td colspan="2" align="center"><img width="360" src="README/renders/critical-loom.png" alt="拟态织机 / Mimetic Loom"><br>拟态织机 / Mimetic Loom</td></tr>
</table>

<details>
<summary>浇筑与施工终端 / Pouring and Construction Terminal</summary>

浇筑与主体施工界面。 / Pouring and construction interfaces.

<p align="center"><img width="700" src=".github/release-images/v2.0.29/ui-construction-pouring.png" alt="地基浇筑进度与单格计时 / Foundation pouring and cell timer"></p>
<p align="center"><img width="700" src=".github/release-images/v2.0.29/ui-construction-body.png" alt="主体分段施工 / Staged body construction"></p>

</details>

## Multiblock Machines / 多方块机器

**旧主控转换与现行配方 / Legacy Controller Conversion & Current Recipes**：24 台多方块机器已完成新版结构升级。现行工作台与组装机配方直接产出新主控；老存档中标有 `[OLD]` 的旧主控可直接放进工作台**无序一对一转换为新主控（保留 NBT）**，并按当前结构投影改建。现行多方块仓室可在对应同档机壳位自由替换，不再受固定仓位限制。

Twenty-four multiblocks have moved to the current structure revisions. Current crafting and assembly recipes produce the active controllers directly; `[OLD]` legacy controllers from earlier saves convert 1:1 in a shapeless crafting grid (preserving NBT) and must be rebuilt to the current structure projection. Hatches can be placed on any matching casing position without fixed port restrictions.

### 「矿物处理 石化 冶金 化工」联合链路集成中心 / Integrated Process Center

<p align="center"><img width="760" src="README/renders/mineral-integration-center.png" alt="「矿物处理 石化 冶金 化工」联合链路集成中心六扇区结构 / Six-sector Integrated Process Center"></p>

手持**机器终端**右击主控打开产线链路界面，编排跨工序线性加工链并支持多图谱分流、跨图谱物品/流体交接与预设导入。支持 6 档主塔材质与 17 种模块（12 种加工模块、4 种增幅模块与 1 种物流模块，分 I–III 级）：将模块包放入输入总线，在装配页选定机位安装，已安装模块的建筑外观会在结构中实时显示。支持可编程仓室、GT 原生 ME 仓室与队列模式；LV 纯蒸汽工序免电，高阶工序需匹配能源仓电压。原「矿物处理集群 / Mineral Logistics Cluster」已于 v2.2.29 退役移除，由本中心替代。

| 主塔材质 / Tower Material | 模块上限 / Max Module Grade | 可用蒸汽 / Supported Steam |
| --- | :---: | --- |
| 青铜 / Bronze | I | 普通蒸汽 / Steam |
| 钢 / Steel | I | 过热蒸汽 / Superheated Steam |
| 铝 / Aluminium | I | 过热蒸汽 / Superheated Steam |
| 不锈钢 / Stainless Steel | I | 过热蒸汽（含致密） / Superheated (+ Dense) |
| 钛 / Titanium | II | 过热 / 超临界蒸汽（含致密） / Superheated & Supercritical (+ Dense) |
| 钨钢 / Tungstensteel | III | 超临界蒸汽（含致密） / Supercritical (+ Dense) |

过热蒸汽提速 20%，超临界蒸汽提速 50%，对应致密蒸汽等效耗汽减 20%。

Right-click the controller with a **Machine Terminal** to configure multi-stage processing graphs, cross-graph item/fluid handoff, and presets. Supports 6 tower tiers (Bronze to Tungstensteel), 17 module types (12 processing, 4 booster, 1 logistics across grades I–III installed from the input bus on the Assembly page), programmable hatches, native GT ME hatches, and queue mode. Superheated steam adds +20% speed, supercritical adds +50%, and dense equivalents cut steam cost by 20%. LV pure-steam stages require no EU; higher-tier stages require matching energy voltage. Replaces the retired Mineral Logistics Cluster (removed in v2.2.29).

### Storage Hub Machines / 存储枢纽机器

> [!NOTE]
> 🎨 部分结构图使用了 [Modernity-GTNH](https://github.com/ModernityGTNH/Modernity-GTNH) 材质包，特别感谢其作者带来的出色视觉体验！下载地址见仓库 [Releases](https://github.com/ModernityGTNH/Modernity-GTNH/releases)。
> 🎨 Some structure renders use the [Modernity-GTNH](https://github.com/ModernityGTNH/Modernity-GTNH) resource pack. Many thanks to its authors for the beautiful visuals! Download: see the repository's [Releases](https://github.com/ModernityGTNH/Modernity-GTNH/releases).

<p align="center"><img src="README/renders/MTESteamHubArray-T1.png" width="240" alt="蒸汽枢纽阵列 / Steam Hub Array"> <img src="README/renders/MTESteamHubArray-T2.png" width="240" alt="蒸汽枢纽阵列 / Steam Hub Array"> <img src="README/renders/MTESteamHubArray-T3.png" width="240" alt="蒸汽枢纽阵列 / Steam Hub Array"><br><em>蒸汽枢纽阵列 / Steam Hub Array（示意：青铜/钢/钨钢；现支持 6 级材质）</em></p>

**蒸汽枢纽阵列 / Steam Hub Array (SHA)**

6 级（青铜 / 钢 / 铝 / 不锈钢 / 钛 / 钨钢）蒸汽存储枢纽，单单元容量 320M 至 20,480M L（同时仅存一种蒸汽）。常规接收普通与过热蒸汽；钨钢级装入强化奇点枢纽升级芯片后可储存全部 6 种蒸汽。接受蒸汽缓存节点，实现双向、跨维度流体调度。

Six-tier (Bronze to Tungstensteel) steam storage hub holding 320M–20,480M L per unit (one steam type at a time). Accepts regular and superheated steam by default; Tungstensteel hubs with a Reinforced Hub Singularity Upgrade Chip store all six steam types.

<p align="center"><img src="README/renders/MTEWaterHubArray-T1.png" width="240" alt="蓄水枢纽阵列 / Water Hub Array"> <img src="README/renders/MTEWaterHubArray-T2.png" width="240" alt="蓄水枢纽阵列 / Water Hub Array"><img src="README/renders/MTEWaterHubArray-T3.png" width="240" alt="蓄水枢纽阵列 / Water Hub Array"><br><em>蓄水枢纽阵列 / Water Hub Array（示意：青铜/钢/钨钢；现支持 6 级材质）</em></p>

**蓄水枢纽阵列 / Water Hub Array (WHA)**

6 级（青铜 / 钢 / 铝 / 不锈钢 / 钛 / 钨钢）通用流体存储枢纽，单单元容量 1.28M 至 20.48M L，不限流体种类（同一枢纽同时仅存一种流体）。接受通用流体缓存节点与奇点输入/输出仓，支持跨维度双向传输。

Six-tier (Bronze to Tungstensteel) universal fluid storage hub (1.28M–20.48M L per unit, one fluid type at a time) supporting universal fluid cache nodes and Singularity Fluid Input/Output Compartments.

***

枢纽奇点升级芯片解锁节点绑定并 ×5 扩容；钨钢级可用强化奇点枢纽升级芯片 ×20 扩容并支持超压节点与高级蒸汽。蓄水枢纽仍一次储存一种流体；**取下扩容芯片会直接损失超出缩减后容量的流体**。

The Hub Singularity Upgrade Chip unlocks node binding and 5x storage; the Reinforced Hub Singularity Upgrade Chip provides 20x storage, overpressure nodes, and advanced steam on Tungstensteel hubs. **Removing a capacity chip discards any fluid above the reduced capacity.**

### Singularity Drilling Hub / 奇点钻井枢纽

<p align="center"><img src="README/renders/MTESingularityDrillingHub.png" width="400" alt="奇点钻井枢纽 / Singularity Drilling Hub"><br><em>奇点钻井枢纽 / Singularity Drilling Hub</em></p>

**奇点钻井枢纽 / Singularity Drilling Hub (SDH)**

仅钢级，必须使用过热蒸汽（无加速效果），驱动钻井与采矿节点；蒸汽消耗随活跃节点数增长。蒸汽时代的奇迹造物：基于蒸汽纠缠奇点，遍及世界每一个角落，攫取一切所需的资源。

Steel-only hub powered by superheated steam (no speed bonus) that drives remote mining and drilling nodes, with steam cost scaling by active nodes.

***

### Hub-Node Binding System / 枢纽-节点绑定系统

枢纽-节点系统是 GTSR 的核心创新，实现跨区块甚至跨维度的流体传输和远程作业。

#### Binding Mechanism / 绑定机制

节点绑定枢纽后可在输入与输出方向间切换；奇点仓方向固定。节点类型决定绑定所需材料，已绑定节点被破坏后掉落物保留绑定，原位重建枢纽也可恢复连接。

#### Transfer Mechanism / 传输机制

- **蒸汽枢纽阵列/蓄水枢纽阵列**：在枢纽与绑定节点间传输流体，支持溢流输出。缓存节点和奇点仓可调传输速率，接收类节点还可设置容量上限。
- **钻井枢纽**：消耗蒸汽驱动活跃节点。采矿节点产出→枢纽输出总线。钻井节点产出→枢纽输出仓。

#### Machine Terminal / 机器终端

**机器终端 / Machine Terminal** 是手持远程管理设备，右击对应控制器打开专属界面（支持缓存/钻井枢纽、纠缠装置、地壳物质聚合器、联合链路集成中心、热化学致密蒸汽发生系统及临界机器），对空右键可打开最近 32 台机器的历史列表进行跨维度远程操作（仅限已加载区块）。

**Cache Hub Status Terminal (Steam & Water hubs) / 缓存枢纽状态终端（蒸汽与蓄水枢纽阵列通用）**:

<p align="center"><img src="README/HubTerminalCacheStatus.png" width="400" alt="缓存枢纽状态终端 / Cache Hub Status Terminal"><br><em>缓存枢纽状态终端 / Cache Hub Status Terminal</em></p>

- 每节点显示名字、坐标与维度、流体和储量。可调整速率、容量、方向、自动输出，重命名节点并传送到安全落点；奇点仓方向固定。操作细节见 [枢纽指南](README/FEATURES.md#枢纽与节点)。

**Drilling Hub Status Terminal / 钻井枢纽状态终端**:

<p align="center"><img src="README/HubTerminalDrillingStatus.png" width="400" alt="钻井枢纽状态终端 / Drilling Hub Status Terminal"><br><em>钻井枢纽状态终端 / Drilling Hub Status Terminal</em></p>

- 查看节点等级、状态与坐标，远程启停、升级、重命名；停止或待机后可快捷回收并返还钻管。
- **阶段传送 / Phase teleport**：支持跨维度前往绑定节点，找到安全落点后才消耗蒸汽纠缠奇点。

***

绑定、传输、终端与节点详情见 [枢纽指南](https://miaokatze.com/entry/gtsr-doc-27e828ed0af0)。

### Steam Processing Machines / 蒸汽加工机器

下述基础蒸汽加工机均已支持 **6 级统一材质（青铜 / 钢 / 铝 / 不锈钢 / 钛 / 钨钢）**；钢起可用过热蒸汽（4× 速），不锈钢起可用致密蒸汽（同速等效耗汽减半），钛起可用超临界蒸汽（16× 速）。

The core steam processing machines below scale across **6 unified material tiers (Bronze / Steel / Aluminium / Stainless Steel / Titanium / Tungstensteel)**: superheated steam from Steel (4x speed), dense steam from Stainless Steel (half equivalent steam cost), and supercritical steam from Titanium (16x speed).

<p align="center"><img src="README/renders/MTELargeSteamFurnace-T1.png" width="260" alt="大型蒸汽熔炉 / Large Steam Furnace"> <img src="README/renders/MTELargeSteamFurnace-T2.png" width="260" alt="大型蒸汽熔炉 / Large Steam Furnace"><br><em>大型蒸汽熔炉 / Large Steam Furnace（示意：青铜/钢；现支持 6 级材质）</em></p>

<p align="center"><img src="README/renders/MTEAirCompressor-T1.png" width="320" alt="空气压缩机 / Air Compressor"> <img src="README/renders/MTEAirCompressor-T2.png" width="320" alt="空气压缩机 / Air Compressor"><br><em>空气压缩机 / Air Compressor（示意：青铜/钢；现支持 6 级材质）</em></p>

**大型蒸汽熔炉 / Large Steam Furnace (LSF)**

蒸汽驱动的工业化熔炼设备，6 级材质提供 24 至 224 并行与更高速度，支持批处理。

**空气压缩机 / Air Compressor (AC)**

产出空气（下界维度产出下界空气，繁荣维度按群系产出对应原气，其中枯竭河床产出**枯竭气息**），支持批处理。

<p align="center"><img src="README/renders/MTEAtmosphericCentrifuge-T1.png" width="410" alt="大气离心机 / Atmospheric Centrifuge"> <img src="README/renders/MTEAtmosphericCentrifuge-T2.png" width="410" alt="大气离心机 / Atmospheric Centrifuge"><br><em>大气离心机 / Atmospheric Centrifuge（示意：青铜/钢；现支持 6 级材质）</em></p>

**大气离心机 / Atmospheric Centrifuge (ATC)**

分离空气与下界空气中的气体；钢及以上可安装稀有气体分离芯片解锁多输出配方，青铜级不能安装芯片。

<p align="center"><img src="README/renders/MTESteamFluidDrill-T1.png" width="260" alt="蒸汽流体钻井 / Steam Fluid Drill"> <img src="README/renders/MTESteamFluidDrill-T2.png" width="260" alt="蒸汽流体钻井 / Steam Fluid Drill"><br><em>蒸汽流体钻井 / Steam Fluid Drill（示意：青铜/钢；现支持 6 级材质）</em></p>

<p align="center"><img src="README/renders/MTECrustSteamBorer.png" width="340" alt="地壳蒸汽掘进机 / Crust Steam Borer"><br><em>地壳蒸汽掘进机 / Crust Steam Borer</em></p>

**蒸汽流体钻井 / Steam Fluid Drill (SFD)**

青铜级抽水；钢及以上可用螺丝刀切换水、蒸馏水、盐水或岩浆模式（过热/致密过热为 5 tick/轮，其余 20 tick/轮）。

**地壳蒸汽掘进机 / Crust Steam Borer (CSB)**

虚空采矿——按维度掉落表产出矿石。

<p align="center"><img src="README/renders/MTECrustMatterAggregator.png" width="500" alt="地壳物质聚合器 / Crust Matter Aggregator"><br><em>地壳物质聚合器 / Crust Matter Aggregator</em></p>
<p align="center"><img src="README/MTECrustMatterAggregatorUI.png" width="500" alt="地壳物质聚合器终端配置界面 / Crust Matter Aggregator Terminal UI"><br><em>地壳物质聚合器终端配置界面 / Crust Matter Aggregator Terminal UI</em></p>

**地壳物质聚合器 / Crust Matter Aggregator (CMA)**

跨维度虚空采矿设备，手持**机器终端**右击主控打开选矿配置界面（支持筛选与定向采集，以及原矿、粗矿、粉碎矿模式）。

- **5 档同材质定级**：外壳、管道、齿轮箱与框架须使用同一种材质——**钢 / 铝 / 不锈钢 / 钛 / 钨钢**依次将抽矿次数与蒸汽/定向 UU 消耗乘 **×1 / ×2 / ×4 / ×8 / ×16**。
- **维度模块与递增消耗**：至少安装 1 个维度模块（重复维度也计数，更换后下一批生效）；安装 **1 / 2 / 3 / 4 个模块**，抽矿次数为 **×1 / ×2 / ×3 / ×4**，耗汽与定向 UU 消耗按递增公式结算为 **×1 / ×2 / ×4 / ×7**。
- **周期与奇点**：普通蒸汽周期 20 秒（钢制单模块基准 24,000 L/s），致密蒸汽周期 5 秒（钢制单模块基准 240 L/s）；奇点放入输入总线，每颗工作 200 秒。螺丝刀右击或终端切换模式会**停机并清空当前奇点模式**（筛选/定向两份矿单均保留）。

Five-tier cross-dimensional void miner (Steel / Aluminium / Stainless Steel / Titanium / Tungstensteel; all shell, pipe, gearbox, and frame parts must match) scaling both draws and costs by **1x / 2x / 4x / 8x / 16x**. Requires at least one dimension module (1–4 modules give **1x / 2x / 3x / 4x** draws and **1x / 2x / 4x / 7x** steam and targeted UU-Matter consumption). Base steel single-module rate is 24,000 L/s (20 s cycle) for regular steam or 240 L/s (5 s cycle) for dense steam; each singularity in the input bus lasts 200 s. Switching modes via screwdriver or Machine Terminal stops the machine and clears the active singularity mode while keeping both ore lists.

<p align="center"><img src="README/renders/MTEVeinSteamPyrolyzer-T1.png" width="260" alt="地脉蒸汽热解机 / Vein Steam Pyrolyzer"> <img src="README/renders/MTEVeinSteamPyrolyzer-T2.png" width="260" alt="地脉蒸汽热解机 / Vein Steam Pyrolyzer"><br><em>地脉蒸汽热解机 / Vein Steam Pyrolyzer（示意：青铜/钢；现支持 6 级材质）</em></p>

**地脉蒸汽热解机 / Vein Steam Pyrolyzer (VSP)**

以蒸汽为能源逆向注入地下，补充工作范围内已有同种流体的地下储量（基础 1×1 区块，芯片可扩展至 2×2 / 4×4 / 8×8），解决长期存档中流体枯竭问题。

***

结构与参数见 [蒸汽基础机器](https://miaokatze.com/entry/gtsr-doc-77d555dc9dfb)。

### Enhanced Processing Machines / 强化加工机器

<p align="center"><img src="README/renders/MTELargeCokeOven-T1.png" width="240" alt="大型焦炉 / Large Coke Oven"> <img src="README/renders/MTELargeCokeOven-T2.png" width="240" alt="大型焦炉 / Large Coke Oven"><br><em>大型焦炉 / Large Coke Oven（示意：青铜/钢；现支持 6 级材质）</em></p>

<p align="center"><img src="README/renders/MTESiemensMartinFurnace.png" width="400" alt="平炉 / Siemens-Martin Furnace"><br><em>平炉 / Siemens-Martin Furnace</em></p>

**大型焦炉 / Large Coke Oven (LCO)**

无需供能的自发焦炉，支持 6 级材质（青铜至钨钢，并行 24 至 320），使用 GT5U 原版焦炉配方（煤炭/煤块/原木/甘蔗/仙人掌等），炉温越高用时越短。

**平炉 / Siemens-Martin Furnace (SMF)**

仅钢级，过热蒸汽驱动；过热机制提升炉温，支持炉温带来的加工增益。

<p align="center"><img src="README/renders/MTELargeGeothermalSteamBoiler-T1.png" width="260" alt="大型地热蒸汽锅炉 / Large Geothermal Steam Boiler"> <img src="README/renders/MTELargeGeothermalSteamBoiler-T2.png" width="260" alt="大型地热蒸汽锅炉 / Large Geothermal Steam Boiler"><br><em>大型地热蒸汽锅炉 / Large Geothermal Steam Boiler（示意：青铜/钢；现支持 6 级材质）</em></p>

**大型地热蒸汽锅炉 / Large Geothermal Steam Boiler (LGB)**

消耗岩浆产蒸汽，支持 6 级材质（产汽 60,000 至 960,000 L/s）；钢及以上装地热过热芯片可产过热蒸汽。结垢与超压机制并存，缺水停机。

<p align="center"><img src="README/renders/MTEMegaSteamTurbineArray.png" width="700" alt="巨型蒸汽轮机机组新结构 / Rebuilt Mega Steam Turbine Array"><br><em>巨型蒸汽轮机机组 / Mega Steam Turbine Array</em></p>

**巨型蒸汽轮机机组 / Mega Steam Turbine Array (MSTA)**

双列轴向蒸汽发电机组，支持 **5 档统一结构材质**、**LV–UHV（1–9 级）标准机械壳**与 **0～4 组额外环组**：

- **功率公式与扩建**：1 个基础环组（计 2 个功率组）可沿轴加装 0～4 组额外环组（每组加长 12 格，功率组 +1，效率上限 +10 百分点，节汽 +2 百分点）；结构投影使用 `length` 子信道（值 1～5 对应 0～4 额外环；旧名 `lenght` 仍兼容）。
- **机械壳与玻璃**：标准机械壳范围 **LV–UHV（1–9 级）**，决定机组电压等级（每升 1 级效率上限 +5 百分点）；玻璃须全部同级且不低于机械壳；动力仓无需与机壳同级，但**动力仓输出功率不足时轮机会爆炸**。
- **5 档结构材质**：钢 / 铝 / 不锈钢 / 钛 / 钨钢分别提供效率上限 **+0 / +3 / +7 / +12 / +24** 百分点与节汽 **+0 / +1 / +2 / +3 / +6** 百分点。
- **全品位供汽与增幅**：**各档机壳与材料均可使用全部 6 种蒸汽**（普通、过热、超临界及其致密态），发电时每 tick 至少消耗 1 L。蒸汽纠缠奇点提供功率 ×2（效率上限 +50、节汽 +5），临界蒸汽纠缠奇点提供功率 ×5（效率上限 +100、节汽 +10），两者互斥；加满 4 环后装入蒸汽轮机循环超限芯片可提高过热族（×1.5）/超临界族（×2.5）蒸汽倍率并使所有汽种直接冷凝为蒸馏水。支持 ME / 原生流体型合成缓存供汽，以及普通、多安和激光动力仓。

Dual-column axial steam turbine supporting **5 unified body materials** (Steel / Aluminium / Stainless Steel / Titanium / Tungstensteel: +0/+3/+7/+12/+24 efficiency cap pp, +0/+1/+2/+3/+6% steam savings), **LV–UHV (tiers 1–9)** machine casings (+5 efficiency cap pp per tier; glass must match or exceed casing tier), and **0–4 extra rings** (`length` subchannel 1–5; legacy `lenght` still accepted; each ring adds 12 blocks, +1 power group, +10 efficiency cap pp, +2% savings). **All casing and material tiers accept all six steam types** (regular, superheated, supercritical, and dense variants). Entangled / Critical Singularity modes grant 2x / 5x power (mutually exclusive); with 4 extra rings, the Cycle Overlimit Chip raises superheated/supercritical multipliers to 1.5x/2.5x and condenses all exhaust to distilled water. **Warning: insufficient dynamo output capacity explodes the turbine.**

<p align="center"><img src="README/renders/MTEHeavySteamTurbine-T1.png" width="320" alt="重型蒸汽轮机：青铜级 / Heavy Steam Turbine: Bronze tier"> <img src="README/renders/MTEHeavySteamTurbine-T2.png" width="320" alt="重型蒸汽轮机：钢级 / Heavy Steam Turbine: Steel tier"><br><em>重型蒸汽轮机 / Heavy Steam Turbine（示意：青铜/钢；现支持 6 级材质）</em></p>

**重型蒸汽轮机 / Heavy Steam Turbine (HST)**

紧凑、不可叠加的独立蒸汽发电机组，现支持 **6 级统一材质**：

| 材质 / Material | 100% 基准发电 (EU/t) | 普通汽额定 (L/t) / 效率上限 | 高温汽额定 (L/t) / 效率上限（过热 / 超临界） |
| --- | :---: | :---: | :---: |
| 青铜 / Bronze | 256 | 512 / 125% | — |
| 钢 / Steel | 1,024 | 2,048 / 150% | 1,024 / 200%（过热） |
| 铝 / Aluminium | 4,096 | 8,192 / 165% | 4,096 / 220%（过热） |
| 不锈钢 / Stainless Steel | 8,192 | 16,384 / 180% | 8,192 / 235%（过热） |
| 钛 / Titanium | 16,384 | 32,768 / 195% | 16,384 / 250% / 300% |
| 钨钢 / Tungstensteel | 32,768 | 65,536 / 210% | 32,768 / 275% / 325% |

钢起用过热蒸汽，不锈钢起用致密蒸汽（流量为同温普通汽的 1/1,000），钛起用超临界蒸汽。少量供汽仍按实际吞吐发电并升温至 100%，超过 100% 需连续额定供汽与足够输出空间；每 tick 发电舍去不足 1 EU 的部分。支持 ME、原生流体型合成缓存及普通、多安和激光动力仓。

Compact, non-stacking 6-tier steam generator (Bronze to Tungstensteel, 256–32,768 EU/t at 100% efficiency). Superheated steam unlocks at Steel, dense steam at Stainless Steel (1/1,000 flow), and supercritical steam at Titanium. Partial steam warms up to 100% efficiency; exceeding 100% requires sustained rated flow and output headroom.

<p align="center"><img src="README/renders/MTELargeSolarOverpressureArray-T1.png" width="240" alt="大型太阳能超压阵列 / Large Solar Overpressure Array"> <img src="README/renders/MTELargeSolarOverpressureArray-T2.png" width="240" alt="大型太阳能超压阵列 / Large Solar Overpressure Array"> <img src="README/renders/MTELargeSolarOverpressureArray-T3.png" width="240" alt="大型太阳能超压阵列 / Large Solar Overpressure Array"><br><em>大型太阳能超压阵列 / Large Solar Overpressure Array（金/青铜、镍/钢、银/钢）</em></p>

**大型太阳能超压阵列 / Large Solar Overpressure Array (LSOA)**

3 级（金/青铜、镍/钢、银/钢）太阳能产蒸汽阵列，控制器槽可放入最多 64 个太阳能锅炉增幅；银/钢级产出过热蒸汽。

<p align="center"><img src="README/renders/MTEKineticProcessingArray.png" width="500" alt="动力加工阵列新结构 / Rebuilt Kinetic Processing Array"><br><em>动力加工阵列 / Kinetic Processing Array</em></p>

**动力加工阵列 / Kinetic Processing Array (KPA)**

在控制器 GUI 放入同型号 GT 单方块机器，以电力和蒸汽集中加工（不超频）。标准机械壳与内置机器共同限制配方电压，玻璃等级不得低于机械壳；支持 **5 档统一材质**：**钢 / 铝 / 不锈钢 / 钛 / 钨钢**分别提供 **×2 / ×2.2 / ×2.35 / ×2.65 / ×3.2** 速度、**×0.60 / ×0.53 / ×0.47 / ×0.39 / ×0.29** 配方耗电与 **4 / 3 / 3 / 2 / 1 L/EU** 基础耗汽（钢用过热蒸汽，不锈钢起可用致密过热，钛起可用超临界及致密超临界）。

手持蒸汽纠缠奇点右击控制器消耗 1 颗可将内置机器配方电压上限提高 1 级，持续 1,200 秒（仍受机械壳限制）。可由耐压/高压蒸汽仓、普通/ME 流体输入仓或原生流体型合成缓存供汽，支持普通、多安和激光能源仓；GUI 显示当前配方进度及物品、流体产物。

Runs GT singleblock recipes inside a 5-tier multiblock (Steel / Aluminium / Stainless Steel / Titanium / Tungstensteel: 2x–3.2x speed, 0.60x–0.29x EU/t, 4–1 L/EU steam; no overclocking). Uses superheated steam from Steel, dense superheated from Stainless Steel, and supercritical/dense supercritical from Titanium. Right-clicking with a Steam Entangled Singularity raises the internal machine voltage cap by 1 tier for 1,200 s (still bounded by machine casings).

<p align="center"><img src="README/renders/MTEGearSteamCompressor-T1.png" width="260" alt="自驱式机械蒸汽压缩机 / Gear Steam Compressor"> <img src="README/renders/MTEGearSteamCompressor-T2.png" width="260" alt="自驱式机械蒸汽压缩机 / Gear Steam Compressor"><br><em>自驱式机械蒸汽压缩机 / Gear Steam Compressor（青铜/钢）</em></p>

**自驱式机械蒸汽压缩机 / Gear Steam Compressor (GSC)**

普通蒸汽转化为过热蒸汽与蒸馏水，是无需电力锅炉即可取得过热蒸汽的关键机器。

<p align="center"><img src="README/renders/MTEAmmoniaPlant.png" width="400" alt="制氨工厂 / Ammonia Plant"><br><em>制氨工厂 / Ammonia Plant</em></p>

**制氨工厂 / Ammonia Plant (AP)**

仅钢级，热量系统 + 7级催化剂（更高级催化剂=更多并行+更快反应），过热蒸汽为副产物。

<p align="center"><img src="README/renders/MTEReinforcedBrickBlastFurnace.png" width="260" alt="加固砖高炉 / Reinforced Brick Blast Furnace"><br><em>加固砖高炉 / Reinforced Brick Blast Furnace</em></p>

**加固砖高炉 / Reinforced Brick Blast Furnace (RBBF)**

单级、无需蒸汽，执行 GT5U 原始高炉配方；炉温越高并行越多、配方越快。

<p align="center"><img src="README/renders/MTEThermochemicalDenseSteamGenerator.png" width="500" alt="热化学致密蒸汽发生系统"><br><em>热化学致密蒸汽发生系统 / Thermochemical Dense Steam Generator</em></p>

**热化学致密蒸汽发生系统 / Thermochemical Dense Steam Generator (TCDS)**

吞下一切可燃流体的蒸汽巨兽：燃气与燃油皆可为食，终端可调**设定流量**驱动燃烧——产出与最大热量随流量伸缩，部分供给自动降流量不停机。

燃气与燃油可同时供给，致密蒸汽芯片启用致密输出；空气、水与燃料供给共同影响运行。详情见 [热化学致密蒸汽发生系统](https://miaokatze.com/entry/gtsr-16b6ae270c1f)。

***

地热与太阳能设备使用普通水会结垢，蒸馏水可避免结垢；缺水会停机。地热过热芯片启用过热蒸汽与稀有副产物。动力加工阵列兼容洁净室与 ME 合成总线，管道和齿轮箱可升级加工能力。详细机制见 [强化加工机器](https://miaokatze.com/entry/gtsr-doc-15ad910563c7)。

### Singularity Machines / 奇点机器

**蒸汽奇点纠缠装置 / Steam Singularity Entangler (SSE)**

接受**普通、过热、超临界蒸汽及其致密态共 6 种蒸汽**；1 L 致密汽获得同品位 1,000 L 非致密汽的 **5%** 热量。无维度撕裂机制（终端显示固定“维度固化”状态）。

<p align="center"><img src="README/renders/MTESteamSingularityEntangler.png" width="450" alt="蒸汽奇点纠缠装置 / Steam Singularity Entangler"><br><em>蒸汽奇点纠缠装置 / Steam Singularity Entangler</em></p>

<p align="center"><img src="README/SSE-Terminal.png" width="900" alt="蒸汽奇点纠缠装置机器终端 / Steam Singularity Entangler Terminal"><br><em>蒸汽奇点纠缠装置机器终端 / Steam Singularity Entangler Terminal</em></p>

**临界纠缠奇点稳定装置 / Critical Entangled Singularity Stabilizer (CSC)**

仅接受**超临界蒸汽与致密超临界蒸汽**；1 L 致密汽获得同品位 1,000 L 非致密汽的 **50%** 热量。运行禁用蒸汽冷却返流，结构核心显示纠缠奇点动画。

<p align="center"><img src="README/renders/MTECriticalSingularityCompressor.png" width="450" alt="临界纠缠奇点稳定装置 / Critical Entangled Singularity Stabilizer"><br><em>临界纠缠奇点稳定装置 / Critical Entangled Singularity Stabilizer</em></p>

<p align="center"><img src="README/CSC-Terminal.png" width="900" alt="临界纠缠奇点稳定装置机器终端 / Critical Entangled Singularity Stabilizer Terminal"><br><em>临界纠缠奇点稳定装置机器终端 / Critical Entangled Singularity Stabilizer Terminal</em></p>

**入口、切汽与安全风险 / Entry, Steam Switching & Safety**：

- **入口与限额**：手持**机器终端**右击任一台控制器，查看实时热量公式、运行状态并设置各输入仓每秒处理上限。仅列出当前存有对应流体的仓室；留空消耗全部，填 `0` 暂停，修改后点击“应用处理量”保存。
- **切汽与产出切换**：两机均**先取致密、同类优先高品位**，并按实际消耗蒸汽密度切换产出——非致密蒸汽产**蒸汽纠缠奇点**，致密蒸汽产**临界蒸汽纠缠奇点**；热量满 100% 产一颗，**切换致密与非致密蒸汽会清空当前累计热量**。
- **辅助流体与爆炸风险**：结构完整且开启时，两机每秒消耗辅助流体（烈焰之炽焱提超限放大增热、极寒之凛冰降失稳，CSC 另消耗 UU 物质降撕裂），**空转也会消耗**；过量降温或固化会强制停机（软锤右击恢复）。超限或失稳/撕裂超阈值（SSE 超限 >500% 或失稳 >100%；CSC 超限 ≥1,000%、失稳 >100% 或撕裂 >100%）会**摧毁装置并生成失控黑奇点**。

Right-click either controller with a **Machine Terminal** to inspect live heat formulas, statuses, and per-hatch input limits (blank = consume all, `0` = pause; click Apply Limits to save). **Steam switching:** SSE accepts all 6 steam types (regular/superheated/supercritical and dense variants; dense gives 5% heat per equivalent litre), while CSC accepts only supercritical and dense supercritical steam (dense gives 50% heat per equivalent litre). Both machines prioritize dense steam first, then highest grade: non-dense steam outputs a **Steam Entangled Singularity**, dense steam outputs a **Critical Steam Entangled Singularity**, and **switching density resets accumulated heat to 0**. **Safety:** While formed and enabled (even when idle), auxiliary fluids (Blazing Pyrotheum, Gelid Cryotheum, and UU-Matter on CSC) are consumed every second; overcooling or excess UU forces shutdown (re-enable with a Soft Mallet), and exceeding explosion limits (SSE overlimit >500% or instability >100%; CSC overlimit >=1,000%, instability >100%, or tear >100%) destroys the machine and spawns a runaway singularity.

**致密态蒸汽操控装置 / Dense State Steam Manipulator (DSM)**

支持蒸汽压缩和蒸汽解压，以普通或临界奇点为燃料，实现常规蒸汽与致密态蒸汽转换；临界奇点可避免普通奇点的输出损失。

Compresses and decompresses steam between regular and dense states using Steam or Critical Entangled Singularities (critical singularities avoid output loss).

<p align="center"><img src="README/renders/MTEDenseStateManipulator.png" width="450" alt="致密态蒸汽操控装置 / Dense State Steam Manipulator"><br><em>致密态蒸汽操控装置 / Dense State Steam Manipulator</em></p>

***

压缩、解压与纠缠设备的结构和运行条件见 [奇点体系](https://miaokatze.com/entry/gtsr-doc-e69a5a563138)。

## 繁荣时代：探索与资源 / Prosperity

<p align="center"><img src="README/Prosperity-Landscape.png" width="440" alt="繁荣维度地貌 / Prosperity landscape"> <img src="README/Prosperity-Ruins.png" width="440" alt="繁荣维度遗址 / Prosperity ruins"><br><em>繁荣时代的荒野与遗址 / Landscapes and ruins of Prosperity</em></p>

这里曾有一套把城市与工坊连在一起的蒸汽文明。如今从草原、森林、荒漠、沼泽到**枯竭河床 / Withered Riverbed**，散落着历史书页、史料信物、机械遗址和各自独立的遭遇。探索不只是开箱：阅读现场线索，操作机关，完成遭遇后再领取奖励；历史书会随着你的经历补充纪年，测绘罗盘帮助寻找入口。

**枯竭河床 / Withered Riverbed**：繁荣维度的干河床群系，空气压缩机在此采集**枯竭气息 / Withered Breath**。v2.2.42 已自动避让 GT++（ID 199）与 GalaxySpace 的群系编号冲突，并对旧存档中落在干河床上的冲突区块按地形自动修复、按干河床地形定位传送。

Explore ruins, puzzles, and encounters across Prosperity's biomes—including the **Withered Riverbed**, where Air Compressors harvest **Withered Breath** (v2.2.42 automatically avoids GT++ ID 199 and GalaxySpace biome ID conflicts and repairs conflicted dry-riverbed columns in existing saves).

**时空奇点祭坛 / Spacetime Singularity Altar**

<p align="center"><img src="README/renders/Spacetime-Singularity-Altar.png" width="600" alt="时空奇点祭坛，14×14×15 实际结构 / Spacetime Singularity Altar"><br><em>时空奇点祭坛：通往繁荣时代维度遗迹的大门 / Spacetime Singularity Altar</em></p>

在主世界寻找祭坛，右击剧情板阅读线索并解锁本座祭坛的奖励箱。手持神秘法杖，点击剧情界面的“持杖激活奇点”：六种原始 vis 必须各有至少 50，成功后各扣除 50；任一种不足时全部不扣。激活约 10 秒后，奇点开始吸引附近玩家并将其送入繁荣。

出发前，使用时空锚定信标在主世界 **Alt + 右击** 标记返程点，并通过 HV 充电备好至少 **320,000 EU** 的返程电量。

Find a Spacetime Singularity Altar in the Overworld, right-click the lore slab, and activate it with a Thaumcraft wand holding at least 50 of each primal vis (all 6 are deducted only if all meet 50). Before departing, mark your Overworld return point with a **Spacetime Anchor Beacon** (**Alt + Right-Click**) charged via HV with at least **320,000 EU**.

**时空奇点校准工程 / Spacetime Singularity Calibration Engineering**

<p align="center"><img src="README/renders/MTESpacetimeSingularityCalibration.png" width="500" alt="时空奇点校准工程 / Spacetime Singularity Calibration Engineering"><br><em>时空奇点校准工程 / Spacetime Singularity Calibration Engineering</em></p>

建立通向繁荣的稳定通道，需要 LuV 阶段能源与完整结构、维护及持续供电。核心牵引实体而不破坏方块，校准完成后可进入繁荣。时空锚定信标保存回程点并提供跨维度返程。

入口与返程条件见 [时空校准指南](https://miaokatze.com/entry/gtsr-1f1210425ec6)；遗址、故事与遭遇见 [繁荣维度](https://miaokatze.com/entry/gtsr-doc-43406eed2bf0)。

**六条流体工业线 / Six Resource Fluids**

把探索所得原液送回基地，按照 NEI 中的配方分离、回收与深加工。它们不是同一种资源换皮：每条路线都有自己的中间液、粉体与副产物，需要蒸馏、化学反应、离心、筛分等设备衔接。

| 原液 / Fluid | 产线定位 / Role |
|---|---|
| 荒原叹息 / Waste Sigh | 酸气冷凝与酸类、伴生矿物回收。 / Acid gas condensation and associated mineral recovery. |
| 浓稠油污 / Thick Grease | 油污热处理与有机化工，衔接燃料和化工馏分。 / Thermal oil processing, fuels, and organic fractions. |
| 金属风沙 / Metal Grit | 湿捕金属与矿物，继续回收难熔金属、铂族、稀土及微量元素。 / Wet metal capture for refractory, PGM, and rare-earth recovery. |
| 枯竭气息 / Withered Breath | 采自枯竭河床，气体处理与微量金属回收，保留各中间物流继续加工。 / Harvested in Withered Riverbed; gas processing and trace metal recovery. |
| 三途余汽 / Sanzu Residual Steam | 凝液蒸馏、含矿水相与真菌有机化工，产出含氟气体、氢氟酸、萤石、矿物及有机酸等。 / Distillation and fungal organics for fluorine, HF, fluorite, and organic acids. |
| 至暗泥泞 / Umbral Mire | 泥泞均质、植物净液分离与有机物回收，衔接肥料、纤维和生物质相关产物。 / Homogenization and organic separation for fertilizers, fibers, and biomass lines. |

植物净液是至暗泥泞加工所得中间液；含氟主线从三途余汽的凝液蒸馏开始。各支线的流体体积与粉体用途以当前配方为准；请在 [详细指南](README/FEATURES.md#六流体产线) 中查看选线与接续要点。

各原液的接续加工见 [六流体工业线](https://miaokatze.com/entry/gtsr-doc-79dc978365a7)。

## 便携武器 / Portable Weapons

<p align="center"><img src="README/Weapon-LM12.png" width="230" alt="LM12"> <img src="README/Weapon-T20.png" width="230" alt="T20"><br><img src="README/Weapon-QLZ04.png" width="230" alt="QLZ04"> <img src="README/Weapon-107.png" width="230" alt="107工程-奇点控制器 / Project 107 - Singularity Controller"><br><em>从 LV 火力到 EV 奇点控制 / LV to EV portable firepower</em></p>

LM12 提供转管持续火力，标准与压制模式有不同的过热管理；T20 支持空爆；QLZ04 提供普通、霰榴弹和轮毂弹夹模式；**107工程-奇点控制器 / Project 107 - Singularity Controller** 可装填普通或临界奇点，普通模式牵引后爆发，失稳模式蓄力后直接引爆，均支持手动遥爆。制造阶段依次为 LV、MV、HV 与 EV。

普通弹药包耗尽会销毁；拟态弹药包停火后缓慢补弹，耗尽仍保留。四种武器支持附魔，107 使用纠缠奇点物品装填。模式、弹药与附魔详情见 [便携武器指南](https://miaokatze.com/entry/gtsr-doc-fc3dc22d2461)。

Four enchantable portable weapons span LV to EV (LM12, T20, QLZ04, and Project 107 - Singularity Controller). Standard ammo packs are consumed when empty; mimic ammo packs recharge after ceasing fire and are kept when depleted.

## Single-Block Nodes / 单方块节点

### Cache Nodes & Singularity Compartments / 缓存节点与奇点仓室

<table>
<tr><td align="center"><img src="README/renders/SteamCacheNodes.png" width="180" alt="蒸汽缓存节点 / Steam Cache Nodes"><br>蒸汽缓存节点 / Steam Cache Nodes</td><td align="center"><img src="README/renders/WaterCacheNodes.png" width="180" alt="通用流体缓存节点 / Universal Fluid Cache Nodes"><br>通用流体缓存节点 / Fluid Cache Nodes</td></tr>
<tr><td align="center"><img src="README/renders/SingularitySteamHatches.png" width="180" alt="奇点蒸汽仓 / Singularity Steam Compartments"><br>奇点蒸汽仓 / Singularity Steam</td><td align="center"><img src="README/renders/SingularityFluidHatches.png" width="180" alt="奇点流体仓 / Singularity Fluid Compartments"><br>奇点流体仓 / Singularity Fluid</td></tr>
</table>

基于数字储罐的节点，绑定枢纽实现跨区块/维度流体传输。支持流体锁定、自动输出、溢出虚空、机器终端调整交互速率（六缓存节点+四奇点仓）与容量上限档（见下）。

**容量上限档 / Capacity Limit Tier**

缓存节点与接收类奇点仓支持保存容量上限设置，可在本地或状态终端远程调整。降低上限后，超出部分保留在罐内并拒绝新输入，不会直接销毁；发送类仓只出不进，不设容量档。

**节点外观 / Node Appearance**

流体窗显示当前流体，红橙边框表示从枢纽接收，紫蓝表示向枢纽输送，灰色表示未绑定；当前储量以界面为准。

蒸汽节点接入蒸汽枢纽：基础型接受普通蒸汽，加固型兼容过热蒸汽，超压型接受全部蒸汽类型。通用、耐压通用与超压通用流体节点接入蓄水枢纽，接受任意流体；超压型号需要钨钢枢纽与强化奇点枢纽升级芯片。

**奇点仓四件套 / Singularity Compartments (4)**

奇点仓可装入对应多方块，直接对接枢纽网络。奇点通用蒸汽仓与奇点通用蒸汽输出仓绑定蒸汽枢纽，奇点输入仓与奇点输出仓绑定蓄水枢纽。接收仓从枢纽取流体，发送仓回送流体，方向固定；再次操作只会解绑。管道不能向奇点仓注入流体。

流体窗保留上次储存的流体外观，空罐时仍能识别用途；当前储量以界面为准。

### Remote Worker Nodes / 远程工作节点

<p align="center"><img src="README/renders/RemoteWorkerNodes.png" width="320" alt="远程工作节点 / Remote Worker Nodes"><br><em>远程工作节点 / Remote Worker Nodes</em></p>

由奇点钻井枢纽驱动执行远程作业的节点。消耗钻管向下钻探，下降过程中逐层扫描并开采。

**奇点采矿节点 / Singularity Miner Node**

5级升级体系（矿石钻机多方块控制器 + 奇点），提升采矿范围、时运与速度，支持粉碎矿模式；绑定枢纽后启用区块加载。

**奇点钻井节点 / Singularity Drilling Node**

4级升级体系（石油钻机多方块控制器 + 奇点），等级越高抽取系数与作业范围越大，各区块独立抽取和枯竭，绑定后支持远程区块加载。

***

## Hatches / 仓室

<table>
<tr><td align="center"><img src="README/renders/SteamHatches.png" width="180" alt="输入/输出仓(蒸汽) / Steam Input/Output Hatches"><br>输入/输出仓(蒸汽)</td><td align="center"><img src="README/renders/PressureSteamHatches.png" width="180" alt="耐压蒸汽输入/输出仓 / Pressure Steam Hatches"><br>耐压蒸汽输入/输出仓</td><td align="center"><img src="README/renders/CoolingHatches.png" width="180" alt="蒸汽冷却仓 / Steam Cooling Hatch"><br>蒸汽冷却仓</td></tr>
<tr><td align="center"><img src="README/renders/SteamHubHatches.png" width="180" alt="蒸汽枢纽输入/输出仓 / Steam Hub Hatches"><br>蒸汽枢纽输入/输出仓</td><td align="center"><img src="README/renders/WaterHubHatches.png" width="180" alt="蓄水枢纽输入/输出仓 / Water Hub Hatches"><br>蓄水枢纽输入/输出仓</td><td align="center"><img src="README/renders/OverpressureTurbineHatch.png" width="180" alt="巨型超压蒸汽输入仓 / Mega Overpressure Steam Input Hatch"><br>巨型超压蒸汽输入仓</td></tr>
<tr><td align="center"><img src="README/renders/MegaAirHatch.png" width="180" alt="巨型空气输入仓 / Mega Air Input Hatch"><br>巨型空气输入仓</td><td align="center"><img src="README/renders/DistilledWaterHatch.png" width="180" alt="蒸馏水仓 / Distilled Water Hatch"><br>蒸馏水仓</td><td align="center"><img src="README/renders/RedstoneHatch.png" width="180" alt="红石仓 / Redstone Hatch"><br>红石仓</td></tr>
</table>

GTSR 机器专用仓室，具有不同容量和流体过滤：

**输入/输出仓(蒸汽) / Input/Output Hatch (Steam)**：GTSR 机器基础蒸汽输入/输出仓（另配专用**蒸汽输出仓 / Steam Output Hatch**）。

**耐压蒸汽仓 / 耐压蒸汽输出仓 / 耐压蒸汽冷却仓（Pressure Steam Hatches）**：接受普通与过热蒸汽的耐压供汽与冷却仓室。

**高压蒸汽仓 / 高压流体冷却仓（High-Pressure Steam / Fluid Cooling Hatches）**：面向高档蒸汽设备的高压供汽与冷却返流仓室。

**蒸汽冷却仓 / Steam Cooling Hatch**：接收蒸汽冷却过程产生的水。

**蒸汽枢纽输入/输出仓 / Steam Hub Input/Output Hatches**：容量由枢纽控制器决定，填充/抽取委托给蒸汽枢纽阵列。

**蓄水枢纽输入/输出仓 / Water Hub Input/Output Hatches**：容量由枢纽控制器决定，填充/抽取委托给蓄水枢纽阵列（不限流体种类，同一枢纽同时仅存一种）。

**巨型超压蒸汽输入仓 / Mega Overpressure Steam Input Hatch**：用于巨型蒸汽轮机机组、蒸汽奇点纠缠装置、临界纠缠奇点稳定装置与致密态蒸汽操控装置，接受全部 6 种蒸汽。

**巨型空气输入仓 / Mega Air Input Hatch**：接受空气、下界空气、三途余汽与枯竭气息，供平炉与大气离心机等使用。

**蒸馏水仓 / Distilled Water Hatch**：借助蒸汽纠缠奇点从虚空凝结蒸馏水，放置后自动补充。蒸馏水不会造成结垢，适合太阳能阵列与地热锅炉。

**红石仓 / Redstone Hatch**：可安装在多方块机器上，根据效率、输出、消耗或工作状态等词条输出红石信号，可设置阈值、反向与更新频率。

> 奇点仓四件套已并入「缓存节点与奇点仓室」一节（见单方块节点章节）/ The Singularity Compartments (4) block has moved to "Cache Nodes & Singularity Compartments" (see Single-Block Nodes).

**枢纽存储单元（6 种）/ Hub Storage Units (6)**：用于枢纽阵列层叠的存储单元，按青铜 / 钢 / 铝 / 不锈钢 / 钛 / 钨钢分为 6 级。

***

### Critical ME Hatches / 临界 ME 仓室

<p align="center"><img src="README/renders/CriticalMEHatches.png" width="260" alt="临界存储输入仓、输入总线、输出仓与输出总线（ME） / UHV Critical ME Hatches"><br><em>UHV 级临界 ME 仓室 / UHV Critical ME Hatches</em></p>

四种接口兼容普通机器的原生 ME 输入输出。临界输入端支持逐槽长整型供料上限，输出端带长整型缓存，ME 离线时暂存、恢复联网后推送。它们由太空电梯组装模块（等级 1）制造，配方耗时 60 秒，使用 UHV 电压；具体材料与接入位置见 NEI 和机器说明。

The four interfaces retain native ME compatibility. Critical inputs use per-slot long stocking limits, while outputs buffer products offline and export after the network reconnects. Manufacture them in a tier-1 Space Elevator assembly module at UHV, with a 60-second recipe.

## Items / 物品

- **机器终端 / Machine Terminal**：手持远程管理设备，打开枢纽、纠缠装置、地壳物质聚合器、联合链路集成中心、TCDS 与临界机器专属界面，并记录最近 32 台机器供跨维度远程访问。Handheld UI and remote-access tool for hubs, entanglement machines, aggregator, Integrated Process Center, TCDS, and critical machines (remembers 32 recent machines).
- **蒸汽纠缠奇点 / Steam Entangled Singularity**：核心绑定与增幅材料，由纠缠装置消耗非致密蒸汽累积热量产出；节点绑定、配方与动力加工阵列/轮机增幅均会消耗。Core binding and boost material produced from non-dense steam in entanglement machines.
- **临界蒸汽纠缠奇点 / Critical Steam Entangled Singularity**：由纠缠装置消耗致密蒸汽产出，用于高级合成与增幅。**掉落物会爆炸，请勿丢弃**（爆炸会生成普通奇点）。Produced from dense steam for advanced crafting and boosts; **dropped items explode — do not drop**.
- **枢纽奇点升级芯片 / Hub Singularity Upgrade Chip**：解锁蒸汽、蓄水枢纽节点绑定并 ×5 扩充储存；**取下时会损失超出缩减后容量的流体**。Unlocks hub node binding and 5x storage; removing it discards excess fluid.
- **强化奇点枢纽升级芯片 / Reinforced Hub Singularity Upgrade Chip**：供钨钢蒸汽、蓄水枢纽使用；×20 扩容，蒸汽枢纽解锁全部 6 种蒸汽，双枢纽解锁超压节点绑定。20x storage, all 6 steam types, and overpressure nodes on Tungstensteel hubs.
- **蒸汽轮机循环超限芯片 / Steam Turbine Cycle Overlimit Chip**：供加满 4 环的巨型蒸汽轮机机组使用，提高过热/超临界蒸汽倍率并将所有冷却返流转为蒸馏水。For 4-extra-ring Mega Steam Turbine Arrays; boosts superheated/supercritical multipliers and condenses all exhaust to distilled water.
- **地热过热芯片 / Geothermal Overheat Chip**：用于大型地热蒸汽锅炉（钢及以上）——启用过热蒸汽输出与稀有副产物。For Large Geothermal Steam Boiler (Steel+) — enables superheated steam output and rare byproducts.
- **稀有气体分离芯片 / Rare Gas Separation Chip**：供大气离心机（钢及以上）使用，解锁多输出稀有气体分离配方。Unlocks additional gas-separation outputs on Steel+ Atmospheric Centrifuges.
- **地脉热解机芯片T1 / T2 / T3（Vein Pyrolyzer Chip T1 / T2 / T3）**：用于地脉蒸汽热解机，将工作范围从 1×1 扩大至 2×2 / 4×4 / 8×8 区块。Expands Vein Steam Pyrolyzer working area to 2x2 / 4x4 / 8x8 chunks.
- **制氨催化剂（7种变体）/ Ammonia Catalyst (7 variants)**：用于制氨工厂，决定并行数与反应时间，镍基至量子基共 7 级进阶。For Ammonia Plant — 7 tiers from Nickel-Based to Quantum-Based Catalyst.

***

## 配方与进阶 / Recipes & Progression

用 NEI 查询当前整合包中的配方与材料需求，按机器说明选择蒸汽、仓室与芯片。工作台负责部分基础设备与旧主控转换，组装机承接高级控制器、奇点组件、催化剂与武器。需要操作细节时，请阅读 [玩家详细指南](README/FEATURES.md) 或 [Wiki](https://miaokatze.com/guide/gtsr)。

Use NEI for live modpack recipes and materials. Basic machines and 1:1 `[OLD]` controller conversions use the crafting table, while advanced controllers, singularity parts, catalysts, and weapons use assemblers. See the [Wiki](https://miaokatze.com/guide/gtsr) for detailed guides.

***

## BetterQuesting Questline Integration / BetterQuesting 任务线整合

<p align="center"><img src="README/BQ.png" width="1000" alt="任务线「GT 蒸汽重生」旧版布局示意 / Earlier GT Steam Reborn quest layout"><br><em>旧版 84 题布局示意，连线为任务依赖 / Earlier 84-quest layout; lines are quest dependencies</em></p>

- **内置引导任务线**：101 个任务覆盖青铜基地建设、供汽与发电、枢纽物流、联合链路集成中心、奇点、繁荣维度及临界机器；任务标题与描述随游戏语言自动切换（中/英）。/ **Built-in guided questline**: 101 quests cover bronze-base construction, steam supply and generation, hub logistics, Integrated Process Center, singularities, Prosperity, and critical machines; titles and descriptions follow the game language (CN/EN).
- **自动更新**：进入世界自动加载引导任务，模组升级会刷新任务内容并保留完成与领取进度。/ **Automatic updates**: quest definitions refresh on world entry while keeping completion and claim progress.
- **可选依赖**：BetterQuesting 未安装时本整合静默停用，其余功能不受影响。/ **Optional dependency**: with BetterQuesting absent, this integration silently disables and nothing else is affected.

***

## License / 许可证

**Code:** [AGPLv3](LICENSE) with [reasonable additional terms](AGPL-ADDITIONAL-TERMS.md). **Designated independent assets:** [CC BY-NC-ND 4.0](ASSET-LICENSE.md). See [NOTICE](NOTICE.md) for project identity, exact scope, third-party exceptions, and independent legal-compliance duties.

**代码：** AGPLv3及合理附加条款；**指定独立素材：** CC BY-NC-ND 4.0。具体范围、第三方例外和独立法律合规义务见NOTICE；既有有效授权不追溯撤回。

This arrangement applies from **v2.1.37**. The two licenses cover different material; they are not alternative choices for the same material.

文档更新：2026-12-16 · 核查基线版本：v2.2.42 / Docs updated: 2026-12-16 · Audited against: v2.2.42
