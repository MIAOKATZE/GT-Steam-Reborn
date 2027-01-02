[English](./README.md) · 简体中文　|　[AGPL-3.0](LICENSE) · [CC BY-NC-ND 4.0](LICENSE-CC-BY-NC-ND.txt)

<p align="center">
  <a href="README/GTSR.png"><img src="README/GTSR.png" width="640" alt="GT-Steam-Reborn GTSR"></a>
</p>

<h1 align="center">GT-Steam-Reborn</h1>
<p align="center"><strong><em>GTNH 蒸汽时代全周期扩展模组 · 蒸汽工业、跨维度枢纽、联合链路、同位素奇点与繁荣维度</em></strong></p>

<p align="center">
  <a href="LICENSE"><img alt="代码许可 AGPL-3.0" src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg"></a>
  <img alt="Minecraft 1.7.10" src="https://img.shields.io/badge/Minecraft-1.7.10-blue.svg">
  <img alt="Forge 10.13.4.1614" src="https://img.shields.io/badge/Forge-10.13.4.1614-blue.svg">
  <a href="https://github.com/GTNewHorizons/GT-New-Horizons-Modpack"><img alt="GTNH 2.9.0–2.9.3" src="https://img.shields.io/badge/GTNH-2.9.0--2.9.3-orange.svg"></a>
  <img alt="GTSR 最新版本" src="https://img.shields.io/github/v/release/MIAOKATZE/GT-Steam-Reborn?label=GTSR&amp;color=green">
</p>

<p align="center">
  <a href="https://github.com/MIAOKATZE/GT-Steam-Reborn/releases/latest">下载最新版</a> ·
  <a href="https://miaokatze.com/guide/gtsr">中文 Wiki</a> ·
  <a href="README/FEATURES.md">资料手册</a> ·
  <a href="#power">蒸汽发电</a> ·
  <a href="#network">枢纽物流</a> ·
  <a href="#process">联合链路</a> ·
  <a href="#singularity">奇点与同位素</a> ·
  <a href="#prosperity">繁荣维度</a> ·
  <a href="#five">五王</a> ·
  <a href="#critical">临界工程</a>
</p>

<p align="center">
  <a href="#critical"><img src="README/renders/critical-solar.webp" width="21%" alt="维度辐照耦合锅炉"></a>
  <a href="#critical"><img src="README/renders/critical-turbine.webp" width="21%" alt="超临界蒸汽脉冲动力核心"></a>
  <a href="#critical"><img src="README/renders/critical-battery.webp" width="21%" alt="多相热化学反应核心"></a>
  <a href="#critical"><img src="README/renders/critical-sun.webp" width="21%" alt="人工恒星约束核心"></a>
</p>

<p align="center">
  <a href="#prosperity"><img src="README/prosperity/Observatory.webp" width="49%" alt="繁荣遗迹 · 观测环"></a>
  <a href="#five"><img src="README/prosperity/Observer.webp" width="49%" alt="因果观测者 · 观测终止"></a>
</p>

<p align="center">
  <a href="#aggregator"><img src="README/ui/aggregator-zh.png" width="49%" alt="地壳物质聚合器 · 矿池"></a>
  <a href="#critical"><img src="README/ui/blend-zh.png" width="49%" alt="多相热化学 · 燃料配比"></a>
</p>

## 基本信息

> [!IMPORTANT]
> **从 v2.3.3 或更早版本升级前，请先[备份存档并检查旧控制器](README/FEATURES.md#升级前准备)。** 首次加载繁荣维度时会清空其中的建筑、箱内物品和进度。已在 v2.3.4 或之后版本完成重置、沿用原维度编号并保留重置标记的存档不会再次重置。

| 项目 | 说明 |
| --- | --- |
| **源码版本** | [`v2.3.15`](https://github.com/MIAOKATZE/GT-Steam-Reborn/tree/v2.3.15) |
| **目标整包** | GTNH **2.9.0–2.9.3**（主测 **2.9.3**） |
| **游戏与加载器** | Minecraft **1.7.10** · Forge **10.13.4.1614** |
| **运行环境** | 客户端与服务端 |
| **必需前置** | **[MIAOKATZE Core 1.0.60+](https://github.com/MIAOKATZE/MIAOKATZE-Core)** 客户端和服务端请安装随本版 GTSR 提供的 Core 包。 |
| **可选联动** | **BetterQuesting**（4 章共 471 项双语任务）、**GTNL**（过热蒸汽强化与无管供汽兼容） |

---

## 蒸汽基础与强化加工机器

<p align="center">
  <a href="README/renders/MTELargeCokeOven-T1.webp"><img src="README/renders/MTELargeCokeOven-T1.webp" width="15%" alt="青铜级大型焦炉"></a>
  <a href="README/renders/MTELargeCokeOven-T2.png"><img src="README/renders/MTELargeCokeOven-T2.png" width="15%" alt="钢级大型焦炉"></a>
  <a href="README/renders/MTELargeCokeOven-T3.png"><img src="README/renders/MTELargeCokeOven-T3.png" width="15%" alt="铝级大型焦炉"></a>
  <a href="README/renders/MTELargeCokeOven-T4.png"><img src="README/renders/MTELargeCokeOven-T4.png" width="15%" alt="不锈钢级大型焦炉"></a>
  <a href="README/renders/MTELargeCokeOven-T5.png"><img src="README/renders/MTELargeCokeOven-T5.png" width="15%" alt="钛级大型焦炉"></a>
  <a href="README/renders/MTELargeCokeOven-T6.png"><img src="README/renders/MTELargeCokeOven-T6.png" width="15%" alt="钨钢级大型焦炉"></a><br>
  <em>大型焦炉 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

<p align="center">
  <a href="README/renders/MTELargeSteamFurnace-T1.webp"><img src="README/renders/MTELargeSteamFurnace-T1.webp" width="15%" alt="青铜级大型蒸汽熔炉"></a>
  <a href="README/renders/MTELargeSteamFurnace-T2.png"><img src="README/renders/MTELargeSteamFurnace-T2.png" width="15%" alt="钢级大型蒸汽熔炉"></a>
  <a href="README/renders/MTELargeSteamFurnace-T3.png"><img src="README/renders/MTELargeSteamFurnace-T3.png" width="15%" alt="铝级大型蒸汽熔炉"></a>
  <a href="README/renders/MTELargeSteamFurnace-T4.png"><img src="README/renders/MTELargeSteamFurnace-T4.png" width="15%" alt="不锈钢级大型蒸汽熔炉"></a>
  <a href="README/renders/MTELargeSteamFurnace-T5.png"><img src="README/renders/MTELargeSteamFurnace-T5.png" width="15%" alt="钛级大型蒸汽熔炉"></a>
  <a href="README/renders/MTELargeSteamFurnace-T6.png"><img src="README/renders/MTELargeSteamFurnace-T6.png" width="15%" alt="钨钢级大型蒸汽熔炉"></a><br>
  <em>大型蒸汽熔炉 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

**大型焦炉（T1–T6）** 与**大型蒸汽熔炉（T1–T6）** 提供青铜至钨钢六档并行焦化与冶炼，蒸汽熔炉支持过热蒸汽四倍加速。

<p align="center">
  <a href="README/renders/MTEReinforcedBrickBlastFurnace.webp"><img src="README/renders/MTEReinforcedBrickBlastFurnace.webp" height="240" alt="加固砖高炉"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTESiemensMartinFurnace.webp"><img src="README/renders/MTESiemensMartinFurnace.webp" height="240" alt="平炉"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTEAmmoniaPlant.webp"><img src="README/renders/MTEAmmoniaPlant.webp" height="240" alt="制氨工厂"></a><br>
  <em>加固砖高炉 · 平炉 · 制氨工厂</em>
</p>

**加固砖高炉**不靠蒸汽即可炼铁且炉温越高并行越高；**平炉**以过热蒸汽高效炼钢；**制氨工厂**支持 7 档催化剂并将反应余热回收为过热蒸汽。

<p align="center">
  <a href="README/renders/MTEKineticProcessingArray.webp"><img src="README/renders/MTEKineticProcessingArray.webp" width="18%" alt="钢级动力加工阵列"></a>
  <a href="README/renders/MTEKineticProcessingArray-T2.png"><img src="README/renders/MTEKineticProcessingArray-T2.png" width="18%" alt="铝级动力加工阵列"></a>
  <a href="README/renders/MTEKineticProcessingArray-T3.png"><img src="README/renders/MTEKineticProcessingArray-T3.png" width="18%" alt="不锈钢级动力加工阵列"></a>
  <a href="README/renders/MTEKineticProcessingArray-T4.png"><img src="README/renders/MTEKineticProcessingArray-T4.png" width="18%" alt="钛级动力加工阵列"></a>
  <a href="README/renders/MTEKineticProcessingArray-T5.png"><img src="README/renders/MTEKineticProcessingArray-T5.png" width="18%" alt="钨钢级动力加工阵列"></a><br>
  <em>动力加工阵列 · 钢、铝、不锈钢、钛、钨钢</em>
</p>

**动力加工阵列（T1–T5）** 覆盖钢至钨钢五档，集成了多类基础蒸汽加工能力并带有动态机械构件。

<p align="center">
  <a href="README/renders/MTEAirCompressor-T1.webp"><img src="README/renders/MTEAirCompressor-T1.webp" width="15%" alt="青铜级空气压缩机"></a>
  <a href="README/renders/MTEAirCompressor-T2.png"><img src="README/renders/MTEAirCompressor-T2.png" width="15%" alt="钢级空气压缩机"></a>
  <a href="README/renders/MTEAirCompressor-T3.png"><img src="README/renders/MTEAirCompressor-T3.png" width="15%" alt="铝级空气压缩机"></a>
  <a href="README/renders/MTEAirCompressor-T4.png"><img src="README/renders/MTEAirCompressor-T4.png" width="15%" alt="不锈钢级空气压缩机"></a>
  <a href="README/renders/MTEAirCompressor-T5.png"><img src="README/renders/MTEAirCompressor-T5.png" width="15%" alt="钛级空气压缩机"></a>
  <a href="README/renders/MTEAirCompressor-T6.png"><img src="README/renders/MTEAirCompressor-T6.png" width="15%" alt="钨钢级空气压缩机"></a><br>
  <em>空气压缩机 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

<p align="center">
  <a href="README/renders/MTEAtmosphericCentrifuge-T1.webp"><img src="README/renders/MTEAtmosphericCentrifuge-T1.webp" width="15%" alt="青铜级大气离心机"></a>
  <a href="README/renders/MTEAtmosphericCentrifuge-T2.png"><img src="README/renders/MTEAtmosphericCentrifuge-T2.png" width="15%" alt="钢级大气离心机"></a>
  <a href="README/renders/MTEAtmosphericCentrifuge-T3.png"><img src="README/renders/MTEAtmosphericCentrifuge-T3.png" width="15%" alt="铝级大气离心机"></a>
  <a href="README/renders/MTEAtmosphericCentrifuge-T4.png"><img src="README/renders/MTEAtmosphericCentrifuge-T4.png" width="15%" alt="不锈钢级大气离心机"></a>
  <a href="README/renders/MTEAtmosphericCentrifuge-T5.png"><img src="README/renders/MTEAtmosphericCentrifuge-T5.png" width="15%" alt="钛级大气离心机"></a>
  <a href="README/renders/MTEAtmosphericCentrifuge-T6.png"><img src="README/renders/MTEAtmosphericCentrifuge-T6.png" width="15%" alt="钨钢级大气离心机"></a><br>
  <em>大气离心机 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

**空气压缩机（T1–T6）** 按所在维度抽取主世界空气、下界空气或繁荣维度枯竭气息；**大气离心机（T1–T6）** 负责分馏提取常规气体与稀有组分。

---

## 供水、产汽与蒸汽压缩

<p align="center">
  <a href="README/renders/MTESteamFluidDrill-T1.webp"><img src="README/renders/MTESteamFluidDrill-T1.webp" width="15%" alt="青铜级蒸汽流体钻井"></a>
  <a href="README/renders/MTESteamFluidDrill-T2.png"><img src="README/renders/MTESteamFluidDrill-T2.png" width="15%" alt="钢级蒸汽流体钻井"></a>
  <a href="README/renders/MTESteamFluidDrill-T3.png"><img src="README/renders/MTESteamFluidDrill-T3.png" width="15%" alt="铝级蒸汽流体钻井"></a>
  <a href="README/renders/MTESteamFluidDrill-T4.png"><img src="README/renders/MTESteamFluidDrill-T4.png" width="15%" alt="不锈钢级蒸汽流体钻井"></a>
  <a href="README/renders/MTESteamFluidDrill-T5.png"><img src="README/renders/MTESteamFluidDrill-T5.png" width="15%" alt="钛级蒸汽流体钻井"></a>
  <a href="README/renders/MTESteamFluidDrill-T6.png"><img src="README/renders/MTESteamFluidDrill-T6.png" width="15%" alt="钨钢级蒸汽流体钻井"></a><br>
  <em>蒸汽流体钻井 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

<p align="center">
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T1.webp"><img src="README/renders/MTELargeGeothermalSteamBoiler-T1.webp" width="15%" alt="青铜级大型地热蒸汽锅炉"></a>
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T2.png"><img src="README/renders/MTELargeGeothermalSteamBoiler-T2.png" width="15%" alt="钢级大型地热蒸汽锅炉"></a>
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T3.png"><img src="README/renders/MTELargeGeothermalSteamBoiler-T3.png" width="15%" alt="铝级大型地热蒸汽锅炉"></a>
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T4.png"><img src="README/renders/MTELargeGeothermalSteamBoiler-T4.png" width="15%" alt="不锈钢级大型地热蒸汽锅炉"></a>
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T5.png"><img src="README/renders/MTELargeGeothermalSteamBoiler-T5.png" width="15%" alt="钛级大型地热蒸汽锅炉"></a>
  <a href="README/renders/MTELargeGeothermalSteamBoiler-T6.png"><img src="README/renders/MTELargeGeothermalSteamBoiler-T6.png" width="15%" alt="钨钢级大型地热蒸汽锅炉"></a><br>
  <em>大型地热蒸汽锅炉 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

**蒸汽流体钻井（T1–T6）** 无电抽取地下水、岩浆与油气；**大型地热蒸汽锅炉（T1–T6）** 以岩浆产汽，安装地热过热芯片后可直接输出过热蒸汽。

<p align="center">
  <a href="README/renders/MTELargeSolarOverpressureArray-T1.webp"><img src="README/renders/MTELargeSolarOverpressureArray-T1.webp" width="30%" alt="金与青铜大型太阳能超压阵列"></a>
  <a href="README/renders/MTELargeSolarOverpressureArray-T2.png"><img src="README/renders/MTELargeSolarOverpressureArray-T2.png" width="30%" alt="镍与钢大型太阳能超压阵列"></a>
  <a href="README/renders/MTELargeSolarOverpressureArray-T3.png"><img src="README/renders/MTELargeSolarOverpressureArray-T3.png" width="30%" alt="银与钢大型太阳能超压阵列"></a><br>
  <em>大型太阳能超压阵列 · 金与青铜、镍与钢、银与钢</em>
</p>

<p align="center">
  <a href="README/renders/MTEGearSteamCompressor-T1.webp"><img src="README/renders/MTEGearSteamCompressor-T1.webp" height="240" alt="青铜级自驱式机械蒸汽压缩机"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTEGearSteamCompressor-T2.png"><img src="README/renders/MTEGearSteamCompressor-T2.png" height="240" alt="钢级自驱式机械蒸汽压缩机"></a><br>
  <em>自驱式机械蒸汽压缩机 · 青铜、钢</em>
</p>

**大型太阳能超压阵列（T1–T3）** 利用屋顶阳光集热产汽（银与钢档位支持过热蒸汽）；**自驱式机械蒸汽压缩机（T1–T2）** 无需供电即可将普通蒸汽压缩升级为过热蒸汽并副产蒸馏水。

---

<a id="power"></a>

## 蒸汽发电体系

### 重型蒸汽轮机

<p align="center">
  <a href="README/renders/MTEHeavySteamTurbine-T1.webp"><img src="README/renders/MTEHeavySteamTurbine-T1.webp" width="15%" alt="青铜级重型蒸汽轮机"></a>
  <a href="README/renders/MTEHeavySteamTurbine-T2.png"><img src="README/renders/MTEHeavySteamTurbine-T2.png" width="15%" alt="钢级重型蒸汽轮机"></a>
  <a href="README/renders/MTEHeavySteamTurbine-T3.png"><img src="README/renders/MTEHeavySteamTurbine-T3.png" width="15%" alt="铝级重型蒸汽轮机"></a>
  <a href="README/renders/MTEHeavySteamTurbine-T4.png"><img src="README/renders/MTEHeavySteamTurbine-T4.png" width="15%" alt="不锈钢级重型蒸汽轮机"></a>
  <a href="README/renders/MTEHeavySteamTurbine-T5.png"><img src="README/renders/MTEHeavySteamTurbine-T5.png" width="15%" alt="钛级重型蒸汽轮机"></a>
  <a href="README/renders/MTEHeavySteamTurbine-T6.webp"><img src="README/renders/MTEHeavySteamTurbine-T6.webp" width="15%" alt="钨钢级重型蒸汽轮机"></a><br>
  <em>重型蒸汽轮机 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

青铜至钨钢六档材质，支持多安动力仓输出与可视化动态转子窗口；100% 效率下基准发电量由 **256 EU/t** 一路跃升至 **32,768 EU/t**。

### 巨型蒸汽轮机机组

<p align="center">
  <a href="README/renders/high-pressure-steam.webp"><img src="README/renders/high-pressure-steam.webp" width="22%" alt="高压蒸汽仓"></a>
  <a href="README/renders/high-pressure-cooling.webp"><img src="README/renders/high-pressure-cooling.webp" width="22%" alt="高压流体冷却仓"></a><br>
  <em>高压蒸汽仓 · 高压流体冷却仓</em>
</p>

<p align="center">
  <a href="README/renders/MTEMegaSteamTurbineArray-UHV.webp"><img src="README/renders/MTEMegaSteamTurbineArray-UHV.webp" width="720" alt="钨钢级巨型蒸汽轮机机组五组环段"></a><br>
  <em>钨钢级巨型蒸汽轮机机组 · 五组环段，UHV 机械壳</em>
</p>

<p align="center">
  <a href="README/renders/MTEMegaSteamTurbineArray-compare.png"><img src="README/renders/MTEMegaSteamTurbineArray-compare.png" width="720" alt="钢制单环与钨钢五环同尺度对照"></a><br>
  <em>同尺度对照 · 钢制单环与钨钢五环机组长度相差 48 格</em>
</p>

双列轴向可扩展巨型蒸汽电厂：支持钢、铝、不锈钢、钛、钨钢五档材质与 **1–5 组环段**自由加长（每多一组加长 12 格），兼容普通、过热、超临界蒸汽及三者的致密态。

<p align="center">
  <a href="README/renders/MTEMegaSteamTurbineArray-rotor.png"><img src="README/renders/MTEMegaSteamTurbineArray-rotor.png" width="640" alt="钨钢五环机组双转子特写"></a><br>
  <em>双列动态转子正面特写</em>
</p>

<p align="center">
  <a href="README/ui/turbine-meter-zh.png"><img src="README/ui/turbine-meter-zh.png" width="460" alt="巨型蒸汽轮机实时仪表界面"></a><br>
  <em>实时运行仪表 · 耗汽量、发电功率与综合效率一目了然</em>
</p>

配备双列可视化转子、实时耗汽/发电/效率仪表以及蒸汽轮机循环超限芯片。

---

<a id="network"></a>

## 跨维度存储枢纽与远程作业

### 蒸汽枢纽阵列 & 蓄水枢纽阵列

<p align="center">
  <a href="README/renders/MTESteamHubArray-T1.webp"><img src="README/renders/MTESteamHubArray-T1.webp" width="15%" alt="青铜蒸汽枢纽阵列"></a>
  <a href="README/renders/MTESteamHubArray-T2.png"><img src="README/renders/MTESteamHubArray-T2.png" width="15%" alt="钢蒸汽枢纽阵列"></a>
  <a href="README/renders/MTESteamHubArray-T3.png"><img src="README/renders/MTESteamHubArray-T3.png" width="15%" alt="铝蒸汽枢纽阵列"></a>
  <a href="README/renders/MTESteamHubArray-T4.png"><img src="README/renders/MTESteamHubArray-T4.png" width="15%" alt="不锈钢蒸汽枢纽阵列"></a>
  <a href="README/renders/MTESteamHubArray-T5.png"><img src="README/renders/MTESteamHubArray-T5.png" width="15%" alt="钛蒸汽枢纽阵列"></a>
  <a href="README/renders/MTESteamHubArray-T6.png"><img src="README/renders/MTESteamHubArray-T6.png" width="15%" alt="钨钢蒸汽枢纽阵列"></a><br>
  <em>蒸汽枢纽阵列 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

<p align="center">
  <a href="README/renders/MTEWaterHubArray-T1.webp"><img src="README/renders/MTEWaterHubArray-T1.webp" width="15%" alt="青铜蓄水枢纽阵列"></a>
  <a href="README/renders/MTEWaterHubArray-T2.png"><img src="README/renders/MTEWaterHubArray-T2.png" width="15%" alt="钢蓄水枢纽阵列"></a>
  <a href="README/renders/MTEWaterHubArray-T3.png"><img src="README/renders/MTEWaterHubArray-T3.png" width="15%" alt="铝蓄水枢纽阵列"></a>
  <a href="README/renders/MTEWaterHubArray-T4.png"><img src="README/renders/MTEWaterHubArray-T4.png" width="15%" alt="不锈钢蓄水枢纽阵列"></a>
  <a href="README/renders/MTEWaterHubArray-T5.png"><img src="README/renders/MTEWaterHubArray-T5.png" width="15%" alt="钛蓄水枢纽阵列"></a>
  <a href="README/renders/MTEWaterHubArray-T6.png"><img src="README/renders/MTEWaterHubArray-T6.png" width="15%" alt="钨钢蓄水枢纽阵列"></a><br>
  <em>蓄水枢纽阵列 · 青铜、钢、铝、不锈钢、钛、钨钢（支持任意流体）</em>
</p>

<p align="center">
  <a href="README/ui/hub-zh.png"><img src="README/ui/hub-zh.png" width="680" alt="存储枢纽节点监控界面"></a><br>
  <em>枢纽终端面板 · 实时查看各绑定节点储量、限速、方向与坐标</em>
</p>

各提供青铜至钨钢六档。**蒸汽枢纽阵列**负责全局蒸汽存储与调度，**蓄水枢纽阵列**可存储任意单一流体。安装枢纽奇点芯片或强化奇点芯片后，可跨越区块与维度向绑定的缓存节点、奇点仓室双向高速传输，并支持终端远程限速、调容与安全传送。

<p align="center">
  <a href="README/renders/hub-bronze.webp"><img src="README/renders/hub-bronze.webp" width="15%" alt="青铜"></a>
  <a href="README/renders/hub-steel.webp"><img src="README/renders/hub-steel.webp" width="15%" alt="钢"></a>
  <a href="README/renders/hub-aluminium.webp"><img src="README/renders/hub-aluminium.webp" width="15%" alt="铝"></a>
  <a href="README/renders/hub-stainlesssteel.webp"><img src="README/renders/hub-stainlesssteel.webp" width="15%" alt="不锈钢"></a>
  <a href="README/renders/hub-titanium.webp"><img src="README/renders/hub-titanium.webp" width="15%" alt="钛"></a>
  <a href="README/renders/hub-tungstensteel.webp"><img src="README/renders/hub-tungstensteel.webp" width="15%" alt="钨钢"></a><br>
  <em>枢纽存储单元 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

蒸汽枢纽与蓄水枢纽共用青铜至钨钢六档存储单元，单元材质决定两类阵列的存储容量。

### 奇点钻井枢纽与远程采掘节点

<p align="center">
  <a href="README/renders/MTESingularityDrillingHub.webp"><img src="README/renders/MTESingularityDrillingHub.webp" height="290" alt="奇点钻井枢纽"></a><br>
  <em>奇点钻井枢纽</em>
</p>

<p align="center">
  <a href="README/renders/RemoteWorkerNodes.png"><img src="README/renders/RemoteWorkerNodes.png" height="150" alt="奇点采矿节点与奇点钻井节点"></a><br>
  <em>奇点采矿节点 · 奇点钻井节点</em>
</p>

<p align="center">
  <a href="README/ui/drilling-zh.png"><img src="README/ui/drilling-zh.png" width="680" alt="奇点钻井枢纽终端界面"></a><br>
  <em>远程作业监控 · 一键启停、调档、回传钻管与状态追踪</em>
</p>

<p align="center">
  <a href="README/ui/miner-zh.png"><img src="README/ui/miner-zh.png" width="49%" alt="采矿节点"></a>
  <a href="README/ui/driller-zh.png"><img src="README/ui/driller-zh.png" width="49%" alt="钻井节点"></a><br>
  <em>采矿节点 · 钻井节点</em>
</p>

以过热蒸汽驱动的跨维度远程采矿/钻井中枢：通过**奇点采矿节点（5 级升级）** 与**奇点钻井节点（4 级升级）** 自带远程区块加载，将散落各维度的矿石与地下流体直接回传主基地枢纽输出口。

---

<a id="process"></a>

## 地壳采掘与联合链路集成中心

### 地壳蒸汽掘进机 · 地壳物质聚合器 · 地脉蒸汽热解机

<p align="center">
  <a href="README/renders/MTECrustSteamBorer.webp"><img src="README/renders/MTECrustSteamBorer.webp" width="15%" alt="青铜级地壳蒸汽掘进机"></a>
  <a href="README/renders/MTECrustSteamBorer-T2.png"><img src="README/renders/MTECrustSteamBorer-T2.png" width="15%" alt="钢级地壳蒸汽掘进机"></a>
  <a href="README/renders/MTECrustSteamBorer-T3.png"><img src="README/renders/MTECrustSteamBorer-T3.png" width="15%" alt="铝级地壳蒸汽掘进机"></a>
  <a href="README/renders/MTECrustSteamBorer-T4.png"><img src="README/renders/MTECrustSteamBorer-T4.png" width="15%" alt="不锈钢级地壳蒸汽掘进机"></a>
  <a href="README/renders/MTECrustSteamBorer-T5.png"><img src="README/renders/MTECrustSteamBorer-T5.png" width="15%" alt="钛级地壳蒸汽掘进机"></a>
  <a href="README/renders/MTECrustSteamBorer-T6.png"><img src="README/renders/MTECrustSteamBorer-T6.png" width="15%" alt="钨钢级地壳蒸汽掘进机"></a><br>
  <em>地壳蒸汽掘进机 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>
<a id="aggregator"></a>

<p align="center">
  <a href="README/renders/MTECrustMatterAggregator.webp"><img src="README/renders/MTECrustMatterAggregator.webp" width="18%" alt="钢级地壳物质聚合器"></a>
  <a href="README/renders/MTECrustMatterAggregator-T2.png"><img src="README/renders/MTECrustMatterAggregator-T2.png" width="18%" alt="铝级地壳物质聚合器"></a>
  <a href="README/renders/MTECrustMatterAggregator-T3.png"><img src="README/renders/MTECrustMatterAggregator-T3.png" width="18%" alt="不锈钢级地壳物质聚合器"></a>
  <a href="README/renders/MTECrustMatterAggregator-T4.png"><img src="README/renders/MTECrustMatterAggregator-T4.png" width="18%" alt="钛级地壳物质聚合器"></a>
  <a href="README/renders/MTECrustMatterAggregator-T5.png"><img src="README/renders/MTECrustMatterAggregator-T5.png" width="18%" alt="钨钢级地壳物质聚合器"></a><br>
  <em>地壳物质聚合器 · 钢、铝、不锈钢、钛、钨钢</em>
</p>

<p align="center">
  <a href="README/ui/aggregator-zh.png"><img src="README/ui/aggregator-zh.png" width="49%" alt="聚合器矿池"></a>
  <a href="README/ui/aggregator-costs-zh.png"><img src="README/ui/aggregator-costs-zh.png" width="49%" alt="原矿成本"></a><br>
  <em>聚合器矿池 · 原矿成本</em>
</p>

<p align="center">
  <a href="README/renders/MTEVeinSteamPyrolyzer-T1.webp"><img src="README/renders/MTEVeinSteamPyrolyzer-T1.webp" width="15%" alt="青铜级地脉蒸汽热解机"></a>
  <a href="README/renders/MTEVeinSteamPyrolyzer-T2.png"><img src="README/renders/MTEVeinSteamPyrolyzer-T2.png" width="15%" alt="钢级地脉蒸汽热解机"></a>
  <a href="README/renders/MTEVeinSteamPyrolyzer-T3.png"><img src="README/renders/MTEVeinSteamPyrolyzer-T3.png" width="15%" alt="铝级地脉蒸汽热解机"></a>
  <a href="README/renders/MTEVeinSteamPyrolyzer-T4.png"><img src="README/renders/MTEVeinSteamPyrolyzer-T4.png" width="15%" alt="不锈钢级地脉蒸汽热解机"></a>
  <a href="README/renders/MTEVeinSteamPyrolyzer-T5.png"><img src="README/renders/MTEVeinSteamPyrolyzer-T5.png" width="15%" alt="钛级地脉蒸汽热解机"></a>
  <a href="README/renders/MTEVeinSteamPyrolyzer-T6.png"><img src="README/renders/MTEVeinSteamPyrolyzer-T6.png" width="15%" alt="钨钢级地脉蒸汽热解机"></a><br>
  <em>地脉蒸汽热解机 · 青铜、钢、铝、不锈钢、钛、钨钢</em>
</p>

**地壳蒸汽掘进机（T1–T6）** 按所在维度产出对应矿脉矿石；**地壳物质聚合器（T1–T5）** 支持跨维度定向聚合采矿；**地脉蒸汽热解机（T1–T6）** 可将流体反向回注地下，补充已有矿脉流体储量并支持三档热解芯片升级。

### 联合链路集成中心

<p align="center">
  <a href="README/renders/mineral-integration-center.webp"><img src="README/renders/mineral-integration-center.webp" width="580" alt="联合链路集成中心青铜主塔与第一扇区"></a><br>
  <em>青铜主塔与第一扇区</em>
</p>

<p align="center">
  <a href="README/renders/mineral-integration-center-T6.webp"><img src="README/renders/mineral-integration-center-T6.webp" width="720" alt="联合链路集成中心钨钢六扇区全景"></a><br>
  <em>钨钢主塔与六个完整合拢扇区</em>
</p>

<p align="center">
  <a href="README/items/orecenter-crusher-3.webp"><img src="README/items/orecenter-crusher-3.webp" height="64" alt="粉碎机拓展模块包 III 级"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/orecenter-washer-3.webp"><img src="README/items/orecenter-washer-3.webp" height="64" alt="洗矿机拓展模块包 III 级"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/orecenter-centrifuge-3.webp"><img src="README/items/orecenter-centrifuge-3.webp" height="64" alt="离心机拓展模块包 III 级"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/orecenter-dryer-3.webp"><img src="README/items/orecenter-dryer-3.webp" height="64" alt="蒸馏与脱水模块包 III 级"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/orecenter-electrolyzer-3.webp"><img src="README/items/orecenter-electrolyzer-3.webp" height="64" alt="电解与搅拌模块包 III 级"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/orecenter-extractor-3.webp"><img src="README/items/orecenter-extractor-3.webp" height="64" alt="流体提取与浸洗模块包 III 级"></a><br>
  <em>粉碎、洗矿、离心、蒸馏与脱水、电解与搅拌、流体提取与浸洗 · III 级拓展模块包</em>
</p>

<p align="center">
  <a href="README/ui/process-graphs-zh.png"><img src="README/ui/process-graphs-zh.png" width="720" alt="联合链路集成中心图谱编排界面"></a><br>
  <em>可视化加工图谱 · 多工序串联、实时性能与投入产出统计</em>
</p>

主塔从青铜到钨钢共**六档**，环形厂区最多扩建至六个扇区。用**12 种加工模块、4 种增幅模块（并行、速度、主产物、副产物）和 1 种物流模块**，在图谱中编排矿物处理、石化、冶金和化工产线。

---

<a id="singularity"></a>

## 致密蒸汽、奇点科技与同位素工业

### 热化学致密蒸汽发生系统 & 致密态蒸汽操控装置

<p align="center">
  <a href="README/renders/MTEThermochemicalDenseSteamGenerator.webp"><img src="README/renders/MTEThermochemicalDenseSteamGenerator.webp" height="280" alt="热化学致密蒸汽发生系统"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTEDenseStateManipulator.webp"><img src="README/renders/MTEDenseStateManipulator.webp" height="280" alt="致密态蒸汽操控装置"></a><br>
  <em>热化学致密蒸汽发生系统 · 致密态蒸汽操控装置</em>
</p>

<p align="center">
  <a href="README/ui/tcds-efficiency-zh.png"><img src="README/ui/tcds-efficiency-zh.png" width="680" alt="TCDS 流量效率试算终端"></a><br>
  <em>流量终端 · 实时试算燃料流量与燃烧效率曲线</em>
</p>

**热化学致密蒸汽发生系统（TCDS）** 可同时燃烧燃气与燃油，内置流量效率曲线终端并支持 1000:1 致密蒸汽直出；**致密态蒸汽操控装置**以蒸汽纠缠奇点或临界奇点驱动普通/过热/超临界蒸汽与其 1000:1 致密形态之间的双向压缩与解压。

### 蒸汽奇点纠缠装置 & 临界纠缠奇点稳定装置

<p align="center">
  <a href="README/renders/MTESteamSingularityEntangler.webp"><img src="README/renders/MTESteamSingularityEntangler.webp" height="280" alt="蒸汽奇点纠缠装置"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTECriticalSingularityCompressor.webp"><img src="README/renders/MTECriticalSingularityCompressor.webp" height="280" alt="临界纠缠奇点稳定装置"></a><br>
  <em>蒸汽奇点纠缠装置 · 临界纠缠奇点稳定装置</em>
</p>

<p align="center">
  <a href="README/ui/entangler-zh.png"><img src="README/ui/entangler-zh.png" width="680" alt="蒸汽奇点纠缠装置状态界面"></a><br>
  <em>蒸汽奇点纠缠装置 · 热量、超限与失稳实时读数</em>
</p>

<p align="center">
  <a href="README/ui/stabilizer-zh.png"><img src="README/ui/stabilizer-zh.png" width="680" alt="临界纠缠奇点稳定装置状态界面"></a><br>
  <em>临界纠缠奇点稳定装置 · 热量、超限、失稳与维度撕裂四项监控</em>
</p>

**蒸汽奇点纠缠装置**接收六种蒸汽，**临界纠缠奇点稳定装置**接收超临界蒸汽和致密超临界蒸汽。两台机器用致密蒸汽都能产出**临界蒸汽纠缠奇点**。超限运行时留意失稳值，临界装置还要留意维度撕裂。

### 同位素核工业

<p align="center">
  <img src="README/renders/isotope-materials.png" width="84%" alt="六类同位素粉末、悬液与受限燃料">
</p>

中子源与质子源提供两种辐照方式，覆盖**钍、铀、钚、硅岩、超能硅岩、泰伯利亚**六大燃料家族。
流态燃料反应堆利用核燃料产汽，乏燃料可回收同位素，衰变仓库则处理放射性物品与流体。使用高压液态氢或过冷极寒之凛冰时，请按[冷却循环](README/FEATURES.md#反应堆冷却循环)接回流管。

<p align="center">
  <a href="README/renders/MTEIsotopeSource.webp"><img src="README/renders/MTEIsotopeSource.webp" width="35%" alt="奇点约束中子源"></a>
  <a href="README/renders/MTEProtonSource.webp"><img src="README/renders/MTEProtonSource.webp" width="35%" alt="奇点约束质子源"></a><br>
  <em>奇点约束中子源 · 奇点约束质子源</em>
</p>

<p align="center">
  <a href="README/ui/neutron-zh.png"><img src="README/ui/neutron-zh.png" width="49%" alt="中子源束流"></a>
  <a href="README/ui/proton-zh.png"><img src="README/ui/proton-zh.png" width="49%" alt="质子源束流"></a><br>
  <em>中子源束流 · 质子源束流</em>
</p>

<p align="center">
  <a href="README/renders/MTEFluidFuelReactor.webp"><img src="README/renders/MTEFluidFuelReactor.webp" width="35%" alt="奇点约束流态燃料反应堆"></a>
  <a href="README/renders/MTEDecayWarehouse.webp"><img src="README/renders/MTEDecayWarehouse.webp" width="35%" alt="奇点异化放射性物质衰变仓库"></a><br>
  <em>奇点约束流态燃料反应堆 · 奇点异化放射性物质衰变仓库</em>
</p>

<p align="center">
  <a href="README/ui/reactor-zh.png"><img src="README/ui/reactor-zh.png" width="49%" alt="流态燃料反应堆"></a>
  <a href="README/ui/decay-stock-zh.png"><img src="README/ui/decay-stock-zh.png" width="49%" alt="衰变仓库库存"></a><br>
  <em>流态燃料反应堆 · 衰变仓库库存</em>
</p>

<p align="center">
  <a href="README/renders/reactor-shielding.webp"><img src="README/renders/reactor-shielding.webp" width="18%" alt="重型辐射屏蔽壳体"></a>
  <a href="README/renders/reactor-confinement.webp"><img src="README/renders/reactor-confinement.webp" width="18%" alt="奇点约束器"></a>
  <a href="README/renders/reactor-bearing.webp"><img src="README/renders/reactor-bearing.webp" width="18%" alt="钛合金轴承座"></a><br>
  <em>重型辐射屏蔽壳体 · 奇点约束器 · 钛合金轴承座</em>
</p>

---

<a id="prosperity"></a>

## 蒸汽繁荣时代遗迹

从主世界的**时空奇点祭坛**打开通道，或从基地的**时空奇点校准工程**直达繁荣维度。

<p align="center">
  <a href="README/prosperity/Forest.webp"><img src="README/prosperity/Forest.webp" width="49%" alt="齿轮森林"></a>
  <a href="README/prosperity/Arch.webp"><img src="README/prosperity/Arch.webp" width="49%" alt="黄铜荒漠"></a><br>
  <em>齿轮森林的山脊 · 黄铜荒漠的风蚀拱</em>
</p>

旧铁路横跨深谷，管线穿过密林。测绘罗盘指向大型遗迹。六大群系里还散落着 **32 种小遗迹**，从谷底的绞盘到林间的锯台，都得自己找。

<p align="center">
  <a href="README/prosperity/Woodland.webp"><img src="README/prosperity/Woodland.webp" width="49%" alt="林间管线"></a>
  <a href="README/prosperity/Foundry.webp"><img src="README/prosperity/Foundry.webp" width="49%" alt="崩垣铸造战场"></a><br>
  <em>林间管线 · 崩垣铸造战场</em>
</p>

<a id="five"></a>

### 五王 · 62 式

<p align="center">
  <a href="README/prosperity/Rampart.webp"><img src="README/prosperity/Rampart.webp" width="49%" alt="崩垣"></a>
  <a href="README/prosperity/Hive.webp"><img src="README/prosperity/Hive.webp" width="49%" alt="巢识"></a><br>
  <em>崩垣 · 铸造战场 ｜ 巢识 · 沉降工厂</em>
</p>

**崩垣**抡起绞索扫过炉前，**巢识**一连发出六枚追踪孢子。遗忘之湖上，绕树而上的枝室通向**缄王**的王座。

<p align="center">
  <a href="README/prosperity/Verdict.webp"><img src="README/prosperity/Verdict.webp" width="860" alt="缄王将铺石聚拢成球，压向王座前的玩家"></a><br>
  <a href="https://miaokatze.com/entry/gtsr-ea076d2560b4"><em>缄王 · 王权终裁</em></a>
</p>

集齐 **15 件见证信物**，启动**虚构扩大工程**。诅咒封锁繁荣维度，所有身在其中的玩家都会被召回观测环。

<p align="center">
  <a href="README/prosperity/Observer.webp"><img src="README/prosperity/Observer.webp" width="860" alt="观测者翻平俯视，八刃合拢，环台地面随之翻起"></a><br>
  <a href="https://miaokatze.com/entry/gtsr-d94761fd236a"><em>因果观测者 · 观测终止</em></a>
</p>

若核爆伤过**因果观测者**，它倒下时，**天外神庭**随即降临。解封后也可用因果碎片再战神庭。

<p align="center">
  <a href="README/prosperity/Stillness.webp"><img src="README/prosperity/Stillness.webp" width="860" alt="天外神庭降剑裁决"></a><br>
  <a href="https://miaokatze.com/entry/gtsr-celestial-court"><em>天外神庭 · 万籁俱寂</em></a>
</p>

### 虚影掉落与自动化

**24 种虚影**的掉落可在 NEI 中查询。**11 种普通虚影**可用灵魂瓶捕捉，配合电动刷怪笼与工业屠宰场自动收集掉落物和液态经验。

<p align="center">
  <a href="README/renders/Spacetime-Singularity-Altar.png"><img src="README/renders/Spacetime-Singularity-Altar.png" height="280" alt="时空奇点祭坛"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MTESpacetimeSingularityCalibration.webp"><img src="README/renders/MTESpacetimeSingularityCalibration.webp" height="280" alt="时空奇点校准工程"></a><br>
  <em>时空奇点祭坛 · 时空奇点校准工程</em>
</p>

**时空奇点校准工程**也可切换到群系产液，同时供应最多六种原液，每种起步 **50,000 L/s**。

<p align="center">
  <a href="README/ui/calibration-zh.png"><img src="README/ui/calibration-zh.png" width="680" alt="时空奇点校准工程 · 群系产液"></a><br>
  <em>时空奇点校准工程 · 群系产液</em>
</p>

### 六条流体工业线

- **荒原叹息**：冷凝、蒸馏与矿物母液，主产工业酸类与酸气伴生矿物。
- **浓稠油污**：热化、脱硫、重整与分馏，产出燃料与有机化工原料。
- **金属风沙**：湿捕集、滤饼与稀资源支线，回收钽铁矿、铂族金属、稀土与镓钼铟。
- **枯竭气息**：净化、分馏与残渣处理，提取气体与微量金属。
- **三途余汽**：凝液蒸馏产出氟与氢氟酸、含矿支线回收萤石，有机支线结合真菌悬液产出邻苯二甲酸、丁醇、乙酸、乙醇与黄腐酸。
- **至暗泥泞**：均质与植物净液支线，主产肥料、纤维与生物质。

### 便携武器

<p align="center">
  <a href="README/prosperity/lm12.webp"><img src="README/prosperity/lm12.webp" width="32%" alt="LM12"></a>
  <a href="README/prosperity/t20.webp"><img src="README/prosperity/t20.webp" width="32%" alt="T20"></a>
  <a href="README/prosperity/qlz04.webp"><img src="README/prosperity/qlz04.webp" width="32%" alt="QLZ04"></a><br>
  <em>LM12 转膛机枪 · T20 便携机炮 · QLZ04 便携榴弹发射器</em>
</p>

<p align="center">
  <a href="README/prosperity/singularity.webp"><img src="README/prosperity/singularity.webp" width="49%" alt="1017 工程"></a>
  <a href="README/prosperity/containment.webp"><img src="README/prosperity/containment.webp" width="49%" alt="1225 工程"></a><br>
  <em>1017 工程 · 奇点控制器 ｜ 1225 工程 · 核约束装置</em>
</p>

五把武器都能附加**抢夺**。常规枪械可选弹药节约和弹头附魔，两把工程武器另有专属附魔。详见[操作、供弹与附魔](README/FEATURES.md#便携武器操作)。

---

<a id="critical"></a>

## 临界工程与拟态织机

<p align="center">
  <a href="README/renders/critical-solar.webp"><img src="README/renders/critical-solar.webp" height="380" alt="维度辐照耦合锅炉"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/critical-turbine.webp"><img src="README/renders/critical-turbine.webp" height="380" alt="超临界蒸汽脉冲动力核心"></a><br>
  <em>维度辐照耦合锅炉 · 超临界蒸汽脉冲动力核心</em>
</p>

<p align="center">
  <a href="README/renders/critical-battery.webp"><img src="README/renders/critical-battery.webp" height="380" alt="多相热化学反应核心"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/critical-sun.webp"><img src="README/renders/critical-sun.webp" height="380" alt="人工恒星约束核心"></a><br>
  <em>多相热化学反应核心 · 人工恒星约束核心</em>
</p>

**维度辐照耦合锅炉**可同时辐照物品和流体。**超临界蒸汽脉冲动力核心**混用六种蒸汽，直接向团队无线电网供电。

**多相热化学反应核心**可保存三组燃料预设，每组混合 2～7 种燃料。**人工恒星约束核心**可同时运行多条聚变配方，共用 65,536 并行。

<p align="center">
  <a href="README/ui/solar-active-zh.png"><img src="README/ui/solar-active-zh.png" width="49%" alt="辐照锅炉产汽"></a>
  <a href="README/ui/turbine-trend-zh.png"><img src="README/ui/turbine-trend-zh.png" width="49%" alt="脉冲动力核心输出"></a><br>
  <em>辐照锅炉产汽 · 脉冲动力核心输出</em>
</p>

<p align="center">
  <a href="README/ui/fusion-zh.png"><img src="README/ui/fusion-zh.png" width="49%" alt="聚变配方"></a>
  <a href="README/ui/blend-zh.png"><img src="README/ui/blend-zh.png" width="49%" alt="燃料调配"></a><br>
  <em>机器终端 · 聚变并行与燃料配比</em>
</p>

### 拟态织机

<p align="center">
  <a href="README/renders/critical-loom.webp"><img src="README/renders/critical-loom.webp" width="640" alt="拟态织机全景"></a><br>
  <em>拟态织机 · 临界巨构专属建造、修复与拆除工程母机</em>
</p>

<p align="center">
  <a href="README/ui/loom-pouring-zh.png"><img src="README/ui/loom-pouring-zh.png" width="660" alt="拟态织机地基灌注进度"></a><br>
  <em>地基灌注监视 · 1,024 细格实时计时与供料进度</em>
</p>

<p align="center">
  <a href="README/ui/loom-body-zh.png"><img src="README/ui/loom-body-zh.png" width="660" alt="拟态织机主体施工进度"></a><br>
  <em>分层施工监视 · 底座、主体与设备阶段进度一目了然</em>
</p>

临界巨构由**拟态织机**负责全自动地基灌注、逐层搭建、结构修复与安全拆除。从 ME 样板终端打开 NEI 施工配方，点击「单步」或「总计」旁的 `+` 即可[导入用料](README/FEATURES.md#临界机器与-me-接口)。导入会替换当前样板输入并清空输出。

---

## 单方块节点、专用仓室与临界 ME 接口

<p align="center">
  <a href="README/renders/SteamCacheNodes.png"><img src="README/renders/SteamCacheNodes.png" height="130" alt="三档蒸汽缓存节点"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/WaterCacheNodes.png"><img src="README/renders/WaterCacheNodes.png" height="130" alt="三档通用流体缓存节点"></a><br>
  <em>蒸汽缓存节点 · 通用流体缓存节点</em>
</p>

<p align="center">
  <a href="README/ui/cache-zh.png"><img src="README/ui/cache-zh.png" width="680" alt="缓存节点 · 库存与容量"></a><br>
  <em>缓存节点 · 库存与容量</em>
</p>

<p align="center">
  <a href="README/renders/SingularitySteamHatches.png"><img src="README/renders/SingularitySteamHatches.png" height="145" alt="奇点蒸汽仓室"></a>&nbsp;&nbsp;&nbsp;&nbsp;
  <a href="README/renders/SingularityFluidHatches.png"><img src="README/renders/SingularityFluidHatches.png" height="145" alt="奇点流体仓室"></a><br>
  <em>奇点蒸汽仓室 · 奇点流体仓室（橙色输入，紫色输出）</em>
</p>

提供普通/强化/超压三档蒸汽与通用流体缓存节点，以及橙色输入/紫色输出的奇点蒸汽与奇点流体仓室。

<p align="center">
  <a href="README/renders/SteamHatches.png"><img src="README/renders/SteamHatches.png" height="125" alt="蒸汽与枢纽仓室"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/PressureSteamHatches.png"><img src="README/renders/PressureSteamHatches.png" height="125" alt="耐压蒸汽仓室"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/CoolingHatches.png"><img src="README/renders/CoolingHatches.png" height="125" alt="蒸汽冷却仓室"></a><br>
  <em>蒸汽/枢纽仓室 · 耐压蒸汽仓室 · 冷却仓室</em>
</p>

<p align="center">
  <a href="README/renders/OverpressureTurbineHatch.png"><img src="README/renders/OverpressureTurbineHatch.png" height="135" alt="巨型超压蒸汽输入仓"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/MegaAirHatch.png"><img src="README/renders/MegaAirHatch.png" height="135" alt="巨型空气输入仓"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/DistilledWaterHatch.png"><img src="README/renders/DistilledWaterHatch.png" height="135" alt="蒸馏水仓"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/RedstoneHatch.png"><img src="README/renders/RedstoneHatch.png" height="135" alt="红石仓"></a><br>
  <em>巨型超压蒸汽输入仓 · 巨型空气输入仓 · 蒸馏水仓 · 红石仓</em>
</p>

覆盖蒸汽/枢纽进出仓、耐压蒸汽仓、冷却与耐压冷却仓、巨型超压蒸汽输入仓、巨型空气输入仓、蒸馏水仓，以及可按效率/输出/消耗/运行状态输出信号的**红石仓**。

<p align="center">
  <a href="README/renders/CriticalMEInputHatch.png"><img src="README/renders/CriticalMEInputHatch.png" height="135" alt="临界存储输入仓（ME）"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/CriticalMEInputBus.png"><img src="README/renders/CriticalMEInputBus.png" height="135" alt="临界存储输入总线（ME）"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/CriticalMEOutputHatch.png"><img src="README/renders/CriticalMEOutputHatch.png" height="135" alt="临界存储输出仓（ME）"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/renders/CriticalMEOutputBus.png"><img src="README/renders/CriticalMEOutputBus.png" height="135" alt="临界存储输出总线（ME）"></a><br>
  <em>UHV 临界 ME 仓室 · 存储输入仓 · 存储输入总线 · 存储输出仓 · 存储输出总线</em>
</p>

**UHV 临界 ME 仓室**支持逐槽长整型上限与离线产物缓存，并向下兼容普通多方块机器。

---

## 终端、芯片与催化剂

<p align="center">
  <a href="README/items/HubTerminal.webp"><img src="README/items/HubTerminal.webp" height="64" alt="机器终端"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/SteamEntangledSingularity.webp"><img src="README/items/SteamEntangledSingularity.webp" height="64" alt="蒸汽纠缠奇点"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/HubSingularityChip.webp"><img src="README/items/HubSingularityChip.webp" height="64" alt="枢纽奇点升级芯片"></a>&nbsp;&nbsp;&nbsp;
  <a href="README/items/ReinforcedHubSingularityChip.webp"><img src="README/items/ReinforcedHubSingularityChip.webp" height="64" alt="强化奇点枢纽升级芯片"></a><br>
  <em>机器终端 · 蒸汽纠缠奇点 · 两种枢纽奇点升级芯片</em>
</p>

**机器终端**记忆最近访问的 **32 台机器**，支持跨维度远程查看与调控枢纽、节点及各类专用终端；**枢纽奇点芯片**与**强化奇点芯片**解锁枢纽跨维度节点绑定与容量倍率。

<p align="center">
  <a href="README/ui/history-zh.png"><img src="README/ui/history-zh.png" width="680" alt="机器终端 · 最近访问"></a><br>
  <em>机器终端 · 最近访问</em>
</p>

<p align="center">
  <a href="README/items/SteamTurbineCycleOverlimitChip.webp"><img src="README/items/SteamTurbineCycleOverlimitChip.webp" height="60" alt="蒸汽轮机循环超限芯片"></a>&nbsp;&nbsp;
  <a href="README/items/GeothermalOverheatChip.webp"><img src="README/items/GeothermalOverheatChip.webp" height="60" alt="地热过热芯片"></a>&nbsp;&nbsp;
  <a href="README/items/RareGasSeparationChip.webp"><img src="README/items/RareGasSeparationChip.webp" height="60" alt="稀有气体分离芯片"></a>&nbsp;&nbsp;
  <a href="README/items/TcdsBoostChip.webp"><img src="README/items/TcdsBoostChip.webp" height="60" alt="致密蒸汽芯片"></a>&nbsp;&nbsp;
  <a href="README/items/VeinPyrolyzerChip_T1.webp"><img src="README/items/VeinPyrolyzerChip_T1.webp" height="60" alt="地脉热解机芯片 T1"></a>&nbsp;&nbsp;
  <a href="README/items/VeinPyrolyzerChip_T2.webp"><img src="README/items/VeinPyrolyzerChip_T2.webp" height="60" alt="地脉热解机芯片 T2"></a>&nbsp;&nbsp;
  <a href="README/items/VeinPyrolyzerChip_T3.webp"><img src="README/items/VeinPyrolyzerChip_T3.webp" height="60" alt="地脉热解机芯片 T3"></a><br>
  <em>轮机超限、地热过热、稀有气体、致密蒸汽与地脉热解芯片（T1–T3）</em>
</p>

配套轮机循环超限、地热过热、稀有气体分离、致密蒸汽直出与三档地脉热解升级芯片。

<p align="center">
  <a href="README/items/AmmoniaCatalystNickel.webp"><img src="README/items/AmmoniaCatalystNickel.webp" height="60" alt="镍基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystPlatinum.webp"><img src="README/items/AmmoniaCatalystPlatinum.webp" height="60" alt="铂基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystUranium.webp"><img src="README/items/AmmoniaCatalystUranium.webp" height="60" alt="铀基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystOsmium.webp"><img src="README/items/AmmoniaCatalystOsmium.webp" height="60" alt="锇基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystFeCo.webp"><img src="README/items/AmmoniaCatalystFeCo.webp" height="60" alt="铁钴基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystRuthenium.webp"><img src="README/items/AmmoniaCatalystRuthenium.webp" height="60" alt="钌基催化剂"></a>&nbsp;&nbsp;
  <a href="README/items/AmmoniaCatalystQuantum.webp"><img src="README/items/AmmoniaCatalystQuantum.webp" height="60" alt="量子基催化剂"></a><br>
  <em>7 档制氨催化剂 · 镍、铂、铀、锇、铁钴、钌、量子</em>
</p>

制氨工厂配备从镍基到量子基共 7 档催化剂。

---

## BetterQuesting 任务线

**四章共 471 项中英双语任务**

蒸汽重生、繁荣遗迹、繁荣流体和核素工程依次排在任务书最前面。14 个流体任务只清点装满 1,000 L 的专用单元或 IC2 通用流体单元，检测后物品仍留在背包里。桶和储罐不计数。旧进度每满 1,000 L 折算为 1 个单元，余量舍去。已完成的任务和领奖记录都会保留。

<p align="center">
  <a href="README/quests/main-zh.webp"><img src="README/quests/main-zh.webp" width="900" alt="蒸汽重生 · 110 项任务"></a><br>
  <em>蒸汽重生 · 110 项任务</em>
</p>

<p align="center">
  <a href="README/quests/ruins-zh.webp"><img src="README/quests/ruins-zh.webp" width="900" alt="繁荣遗迹 · 40 项任务"></a><br>
  <em>繁荣遗迹 · 40 项任务</em>
</p>

<p align="center">
  <a href="README/quests/fluids-zh.webp"><img src="README/quests/fluids-zh.webp" width="900" alt="繁荣流体 · 96 项任务"></a><br>
  <em>繁荣流体 · 96 项任务</em>
</p>

<p align="center">
  <a href="README/quests/isotopes-zh.webp"><img src="README/quests/isotopes-zh.webp" width="900" alt="核素工程 · 225 项任务"></a><br>
  <em>核素工程 · 225 项任务</em>
</p>

---

## 开发测试

维护者按 `MiaoTestLab/README.md` 使用独立私有套件和普通 Jar。Linux 会话中测试脚本支持热重载，重新提交无需重启客户端或服务器。按需取帧，独立复验从干净初态开始。

## 许可与致谢

代码采用 [AGPL-3.0](LICENSE) 及[附加条款](AGPL-ADDITIONAL-TERMS.zh-CN.md)，指定独立素材采用 [CC BY-NC-ND 4.0](LICENSE-CC-BY-NC-ND.txt)。详见[素材范围](legal/asset-scope.json)、[素材许可说明](legal/asset-notice.zh-CN.md)和[署名与例外](NOTICE.zh-CN.md)。

繁荣遗迹实景使用 Complementary Reimagined r5.4 光影拍摄。

部分结构图使用了 [Modernity-GTNH](https://github.com/ModernityGTNH/Modernity-GTNH) 材质包，特别感谢其作者带来的出色视觉体验！[材质包下载](https://github.com/ModernityGTNH/Modernity-GTNH/releases)

感谢 GTNH 团队、MyCTMLib 的作者和所有参与测试的玩家。
