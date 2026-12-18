// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine;

import static com.gtnewhorizon.structurelib.structure.StructureUtility.isAir;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofBlock;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.ofChain;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.onElementPass;
import static com.gtnewhorizon.structurelib.structure.StructureUtility.transpose;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.minimumCasings;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.singularityLocator;
import static com.miaokatze.gtsr.common.structure.GTSRStructureUtility.withRedstoneHatch;
import static gregtech.api.util.GTStructureUtility.buildHatchAdder;
import static gregtech.api.util.GTStructureUtility.ofFrame;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;

import com.gtnewhorizon.structurelib.alignment.constructable.ISurvivalConstructable;
import com.gtnewhorizon.structurelib.structure.IStructureDefinition;
import com.gtnewhorizon.structurelib.structure.ISurvivalBuildEnvironment;
import com.gtnewhorizon.structurelib.structure.StructureDefinition;
import com.gtnewhorizon.structurelib.util.Vec3Impl;
import com.miaokatze.gtsr.api.compat.GTVersionCompat;
import com.miaokatze.gtsr.api.recipe.GTSRRecipeMaps;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.progress.GTSRProgressEntry;
import com.miaokatze.gtsr.common.blocks.SingularityPreset;
import com.miaokatze.gtsr.common.event.GTSRSingularityOverlimitEvent;
import com.miaokatze.gtsr.common.event.GTSRSingularityStructCollapseEvent;
import com.miaokatze.gtsr.common.gui.MTESteamSingularityEntanglerGui;
import com.miaokatze.gtsr.common.machine.base.MTESingularityMachineBase;
import com.miaokatze.gtsr.common.structure.ControllerTooltips;
import com.miaokatze.gtsr.common.structure.GTSRStructureChannels;
import com.miaokatze.gtsr.common.structure.MachineShape;
import com.miaokatze.gtsr.common.structure.MachineShape.Offsets;
import com.miaokatze.gtsr.compat.gtnl.PipelessSteamSupport;

import gregtech.api.GregTechAPI;
import gregtech.api.enums.Materials;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.recipe.check.CheckRecipeResult;
import gregtech.api.structure.error.StructureError;
import gregtech.api.structure.error.StructureErrorRegistry;
import gregtech.api.util.GTUtility;
import gregtech.api.util.MultiblockTooltipBuilder;

/** Tier 1 steam entanglement machine. */
@IMetaTileEntity.SkipGenerateDescription
public class MTESteamSingularityEntangler extends MTESingularityMachineBase implements ISurvivalConstructable {

    // Only the 1340 replaceable mechanical-casing positions count toward this minimum.
    private static final int MIN_CASINGS = minimumCasings(1340);
    private int mCasingCount;

    private static final String STRUCTURE_PIECE_MAIN = "main";
    private static final int HORIZONTAL_OFF_SET = 3;
    private static final int VERTICAL_OFF_SET = 19;
    private static final int DEPTH_OFF_SET = 2;

    /** T5 超限上限（%）：>500 触发装置超限爆炸链（沿用 SSE 自身 > 语义，v1.2 拍板） */
    private static final double OVERLIMIT_CAP = 500.0d;
    /** 结构崩解失稳阈值（%）：>100 触发结构崩解爆炸链 */
    private static final double INSTABILITY_COLLAPSE_THRESHOLD = 100.0d;

    private static IStructureDefinition<MTESteamSingularityEntangler> legacyDefinition;
    private static IStructureDefinition<MTESteamSingularityEntangler> definition;
    private static final Offsets LEGACY_OFFSETS = new Offsets(HORIZONTAL_OFF_SET, VERTICAL_OFF_SET, DEPTH_OFF_SET);

    public MTESteamSingularityEntangler(int aID, String aName, String aNameRegional) {
        super(aID, aName, aNameRegional);
        registerProgressEntries();
    }

    public MTESteamSingularityEntangler(String aName) {
        super(aName);
        registerProgressEntries();
    }

    /** 注册终端数值词条（顺序 = GUI 显示顺序；热量 mHeat 口径 0-1，显示 ×100） */
    private void registerProgressEntries() {
        registerEntry("temperature", "gtsr.gui.entangler.heat", "%.2f%%", EnumChatFormatting.RED, () -> mHeat * 100.0d);
        // T5 超限/失稳词条（全部 .showZero()：0% 为安全态，GUI/红石仓监控需常显，v1.20.22 零值默认隐藏约定）
        registerEntry(
            GTSRProgressEntry
                .of("overlimit", "gtsr.gui.entangler.overlimit", "%.2f%%", EnumChatFormatting.RED, () -> mOverlimit)
                .showZero());
        registerEntry(
            GTSRProgressEntry
                .of(
                    "instability",
                    "gtsr.gui.entangler.instability",
                    "%.2f%%",
                    EnumChatFormatting.GOLD,
                    () -> mInstability)
                .showZero());
    }

    // region T5 超限模式（v1.2 §4）：超限 0-500% + 失稳 0-100%，双爆炸链首触即止；不实装撕裂

    @Override
    protected boolean hasOverlimitMechanics() {
        return true;
    }

    /** SSE 热量乘数：(1 + 超限/100)，500% 封顶 6×（不加失稳项，与 CESS 对称，v1.2 §4-35） */
    @Override
    protected double getHeatMultiplier() {
        return 1.0d + mOverlimit / 100.0d;
    }

    /** 双流体消耗：pyrotheum 提超限 + cryotheum 降温/超扣停机（与 CESS 同款，基类共享实现） */
    @Override
    protected void consumeOverlimitFluids() {
        consumePyrotheumAndCryotheum();
    }

    /**
     * 双爆炸链（顺序首触即止，v1.2 §4-34）：装置超限（>500%）→ 结构崩解（失稳>100%）。
     * 失控奇点参数 `40 80 5 4800 0 black 60`（duration 4800 tick = 4 分钟自毁，attribute 0 普通吸收）。
     */
    @Override
    protected boolean checkOverlimitExplosionChain() {
        if (mOverlimit > OVERLIMIT_CAP) {
            detonateRunawaySingularity(
                newMachineEvent(GTSRSingularityOverlimitEvent::new),
                40.0d,
                80.0d,
                5.0d,
                4800,
                0,
                "black",
                60.0d);
            return true;
        }
        if (mInstability > INSTABILITY_COLLAPSE_THRESHOLD) {
            detonateRunawaySingularity(
                newMachineEvent(GTSRSingularityStructCollapseEvent::new),
                40.0d,
                80.0d,
                5.0d,
                4800,
                0,
                "black",
                60.0d);
            return true;
        }
        return false;
    }

    // endregion

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTESteamSingularityEntangler(mName);
    }

    @Override
    protected int getRequiredTier() {
        return 1;
    }

    @Override
    protected boolean includeDenseSteam() {
        return true;
    }

    // v1.10.59 单级机器不显示等级
    @Override
    public boolean isHideTierInGui() {
        return true;
    }

    // NEI 展示用伪合成表：实际处理逻辑在 checkProcessing()，本 map 仅用于 NEI 显示。
    @Override
    public RecipeMap<?> getRecipeMap() {
        return GTSRRecipeMaps.steamSingularityEntanglerRecipes;
    }

    private static IStructureDefinition<MTESteamSingularityEntangler> createStructureDefinition(MachineShape shape) {
        int casingIndex = GTUtility.getCasingTextureIndex(GregTechAPI.sBlockCasings2, 0);
        var builder = StructureDefinition.<MTESteamSingularityEntangler>builder()
            .addChannel("casing", 1, 1);
        if (shape != null) shape.addTo(builder);
        else builder.addShape(
            STRUCTURE_PIECE_MAIN,
            transpose(
                new String[][] {
                    { "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                AAAAA         ", "               AAAAAAA        ",
                        "              AAADDDAAA       ", "              AADDDDDAA       ",
                        "              AADDDDDAA       ", "              AADDDDDAA       ",
                        "              AAADDDAAA       ", "               AAAAAAA        ",
                        "                AAAAA         ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              ",
                        "                AAAAA         ", "              AAAAAAAAA       ",
                        "             AAA-----AAA      ", "             AA-------AA      ",
                        "            AA--C---C--AA     ", "            AA---------AA     ",
                        "            AA---------AA     ", "            AA---------AA     ",
                        "            AA--C---C--AA     ", "             AA-------AA      ",
                        "             AAA-----AAA      ", "              AAAAAAAAA       ",
                        "                AAAAA         ", "                              ",
                        "                              ", "                              ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                              ", "                              ",
                        "                AAAAA         ", "              AAAAAAAAA       ",
                        "            AAAA-----AAAA     ", "            AA---------AA     ",
                        "           AA-----------AA    ", "           AA-----------AA    ",
                        "          AA----C---C----AA   ", "          AA-------------AA   ",
                        "          AA-------------AA   ", "          AA-------------AA   ",
                        "          AA----C---C----AA   ", "           AA-----------AA    ",
                        "           AA-----------AA    ", "            AA---------AA     ",
                        "            AAAA-----AAAA     ", "              AAAAAAAAA       ",
                        "                AAAAA         ", "                              ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                              ", "                BBBBB         ",
                        "              BBAAAAABB       ", "            BBAAAAAAAAABB     ",
                        "           BAAAA-----AAAAB    ", "           BAA---------AAB    ",
                        "          BAA-----------AAB   ", "          BAA-----------AAB   ",
                        "         BAA----C---C----AAB  ", "         BAA-------------AAB  ",
                        "         BAA-------------AAB  ", "         BAA-------------AAB  ",
                        "         BAA----C---C----AAB  ", "          BAA-----------AAB   ",
                        "          BAA-----------AAB   ", "           BAA---------AAB    ",
                        "           BAAAA-----AAAAB    ", "            BBAAAAAAAAABB     ",
                        "              BBAAAAABB       ", "                BBBBB         ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                              ", "                AAAAA         ",
                        "              AA-----AA       ", "            AA---------AA     ",
                        "           A-------------A    ", "           A-------------A    ",
                        "          A---------------A   ", "          A---------------A   ",
                        "         A------C---C------A  ", "         A-----------------A  ",
                        "         A-----------------A  ", "         A-----------------A  ",
                        "         A------C---C------A  ", "          A---------------A   ",
                        "          A---------------A   ", "           A-------------A    ",
                        "           A-------------A    ", "            AA---------AA     ",
                        "              AA-----AA       ", "                AAAAA         ",
                        "                              ", "                              " },
                    { "                              ", "                              ",
                        "                BBBBB         ", "              BBAAAAABB       ",
                        "            BBAA-----AABB     ", "           BAA---------AAB    ",
                        "          BA-------------AB   ", "          BA-------------AB   ",
                        "         BA---------------AB  ", "         BA---------------AB  ",
                        "        BA------C---C------AB ", "        BA-----------------AB ",
                        "        BA-----------------AB ", "        BA-----------------AB ",
                        "        BA------C---C------AB ", "         BA---------------AB  ",
                        "         BA---------------AB  ", "          BA-------------AB   ",
                        "          BA-------------AB   ", "           BAA---------AAB    ",
                        "            BBAA-----AABB     ", "              BBAAAAABB       ",
                        "                BBBBB         ", "                              " },
                    { "                              ", "                              ",
                        "                AAAAA         ", "              AA --- AA       ",
                        "            AA---------AA     ", "           A-------------A    ",
                        "          A---------------A   ", "          A---------------A   ",
                        "         A-----------------A  ", "         A-----------------A  ",
                        "        A-------C---C------ A ", "        A-------------------A ",
                        "        A-------------------A ", "        A-------------------A ",
                        "        A ------C---C------ A ", "         A-----------------A  ",
                        "         A-----------------A  ", "          A---------------A   ",
                        "          A---------------A   ", "           A-------------A    ",
                        "            AA---------AA     ", "              AA --- AA       ",
                        "                AAAAA         ", "                              " },
                    { "                              ", "                BAAAB         ",
                        "              BBAAAAABB       ", "            BBAA --- AABB     ",
                        "  DDD      BAA---------AAB    ", "  DDD     BA-------------AB   ",
                        "  DDD    BA---------------AB  ", "  DDD    BA---------------AB  ",
                        "  DDD   BA-----------------AB ", "  DDD   BA-----------------AB ",
                        "  DDD  BA-------C---C------ AB", "  DDDDDAA-------------------AA",
                        "  DDDDDAA-------------------AA", "  DDDDDAA-------------------AA",
                        "       BA ------C---C------ AB", "        BA-----------------AB ",
                        "        BA-----------------AB ", "         BA---------------AB  ",
                        "         BA---------------AB  ", "          BA-------------AB   ",
                        "           BAA---------AAB    ", "            BBAA --- AABB     ",
                        "              BBAAAAABB       ", "                BAAAB         " },
                    { "                              ", "                ADDDA         ",
                        "              AAC---CAA       ", "  DDD       AA--C---C--AA     ",
                        " DBBBD     A----C---C----A    ", " DBBBD    A-----C---C-----A   ",
                        " DBBBD   A------C---C------A  ", " DBBBD   A------C---C------A  ",
                        " DBBBD  A-------C---C-------A ", " DBBBD  A-------C---C-------A ",
                        " DBBBDDACCCCCCCCCCCCCCCCCCCCCA", " DBBBBBB--------C---C--------D",
                        " DBBBBBB--------C---C--------D", " DBBBBBB--------C---C--------D",
                        "  DDDDDACCCCCCCCCCCCCCCCCCCCCA", "        A-------C---C-------A ",
                        "        A-------C---C-------A ", "         A------C---C------A  ",
                        "         A------C---C------A  ", "          A-----C---C-----A   ",
                        "           A----C---C----A    ", "            AA--C---C--AA     ",
                        "              AAC---CAA       ", "                ADDDA         " },
                    { "                              ", "               ADDDDDA        ",
                        "  DDD         AA-----AA       ", " DBBBD      AA---------AA     ",
                        "DB---BD    A-------------A    ", "DB---BD   A---------------A   ",
                        "DB---BD  A-----------------A  ", "DB---BD  A-----------------A  ",
                        "DB---BD A-------------------A ", "DB---BDAA-------------------AA",
                        "DB---BBB--------C---C--------D", "DB---------------------------D",
                        "DB---------------------------D", "DB---------------------------D",
                        " DBBBBBB--------C---C--------D", "  DDDDDAA-------------------AA",
                        "        A-------------------A ", "         A-----------------A  ",
                        "         A-----------------A  ", "          A---------------A   ",
                        "           A-------------A    ", "            AA---------AA     ",
                        "              AA-----AA       ", "               ADDDDDA        " },
                    { "                              ", "              AADDDDDAA       ",
                        "  DDD       AAAA-----AAAA     ", " DBBBD     AAA---------AAA    ",
                        "DB---BD   AA-------------AA   ", "DB---BD  AA---------------AA  ",
                        "DB---BD AA-----------------AA ", "DB---BD BA-----------------AA ",
                        "DB---BDAA-------------------AA", "DB---BDAA-------------------AA",
                        "DB---BBB--------C---C--------D", "DB---------------------------D",
                        "DB----------------E----------D", "DB---------------------------D",
                        " DBBBBBB--------C---C--------D", "  DDDDDAA-------------------AA",
                        "       AA-------------------AA", "        AA-----------------AA ",
                        "        AA-----------------A  ", "         AA---------------A   ",
                        "          AA-------------AA   ", "           AAA---------AAA    ",
                        "            AAAA-----AAAA     ", "              AADDDDDAA       " },
                    { "                              ", "               ADDDDDA        ",
                        "  DDD         AA-----AA       ", " DBBBD      AA---------AA     ",
                        "DB---BD   CA-------------AC   ", "DB---BD   A---------------A   ",
                        "DB---BD  A-----------------A  ", "DB---BD  A-----------------A  ",
                        "DB---BD A-------------------A ", "DB---BDAA-------------------AA",
                        "DB---BBB--------C---C--------D", "DB---------------------------D",
                        "DB---------------------------D", "DB---------------------------D",
                        " DBBBBBB--------C---C--------D", "  DDDDDAA-------------------AA",
                        "        A-------------------A ", "         A-----------------A  ",
                        "         A-----------------A  ", "          A---------------A   ",
                        "          CA-------------AC   ", "            AA---------AA     ",
                        "              AA-----AA       ", "               ADDDDDA        " },
                    { "                              ", "               CADDDAC        ",
                        "  DDD         AAC---CAA       ", " DBBBD      AA--C---C--AA     ",
                        "DB---BD   CA----C---C--  AC   ", "DB---BD   A-----C---C---- A   ",
                        "DB---BD  A------C---C----- A  ", " DBBBD   A------C---C----- A  ",
                        " DBBBD  A ------C---C------ A ", " DBBBD CA ------C---C------ AC",
                        " DBBBDDACCCCCCCCCCCCCCCCCCCCCA", " DBBBBBB--------C---C--------D",
                        " DBBBBBB--------C---C--------D", " DBBBBBB--------C---C--------D",
                        " CDDDDDACCCCCCCCCCCCCCCCCCCCCA", "       CA ------C---C------ AC",
                        "        A ------C---C------ A ", "         A------C---C------A  ",
                        "         A------C---C------A  ", "          A-----C---C-----A   ",
                        "          CA----C---C----AC   ", "            AA--C---C--AA     ",
                        "              AAC---CAA       ", "               CADDDAC        " },
                    { "                              ", "               CBAAABC        ",
                        "  DDD         BBAAAAABB       ", " DBBBD      BBAA-----AABB     ",
                        "DB---BD   CBAA---------AABC   ", "DB---BD   BA-------------AB   ",
                        "DB---BD  BA---------------AB  ", " DBBBD   BA---------------AB  ",
                        "  DDD   BA-----------------AB ", "  DDD  CBA-----------------ABC",
                        " CDDDC BA-------C---C-------AB", "  DDDDDAA-------------------AA",
                        "  DDDDDAA-------------------AA", "  DDDDDAA-------------------AA",
                        " C   C BA-------C---C-------AB", "       CBA-----------------ABC",
                        "        BA-----------------AB ", "         BA---------------AB  ",
                        "         BA---------------AB  ", "          BA-------------AB   ",
                        "          CBAA---------AABC   ", "            BBAA-----AABB     ",
                        "              BBAAAAABB       ", "               CBAAABC        " },
                    { "                              ", "               C     C        ",
                        "  DDD           AAAAA         ", " DBBBD        AA-----AA       ",
                        "DB---BD   C AA---------AA C   ", "DB---BD    A-------------A    ",
                        "DB---BD   A---------------A   ", " DBBBD    A---------------A   ",
                        "  DDD    A-----------------A  ", "       C A-----------------A C",
                        " C   C  A-------C---C-------A ", "        A-------------------A ",
                        "        A-------------------A ", "        A-------------------A ",
                        " C   C  A-------C---C-------A ", "       C A-----------------A C",
                        "         A-----------------A  ", "          A---------------A   ",
                        "          A---------------A   ", "           A-------------A    ",
                        "          C AA---------AA C   ", "              AA-----AA       ",
                        "                AAAAA         ", "               C     C        " },
                    { "                              ", "               C     C        ",
                        "  DDD           BBBBB         ", " DBBBD        BBAAAAABB       ",
                        "DB---BD   C BBAA-----AABB C   ", "DB---BD    BAA---------AAB    ",
                        "DB---BD   BA-------------AB   ", " DBBBD    BA-------------AB   ",
                        "  DDD    BA---------------AB  ", "       C BA---------------AB C",
                        " C   C  BA------C---C------AB ", "        BA-----------------AB ",
                        "        BA-----------------AB ", "        BA-----------------AB ",
                        " C   C  BA------C---C------AB ", "       C BA---------------AB C",
                        "         BA---------------AB  ", "          BA-------------AB   ",
                        "          BA-------------AB   ", "           BAA---------AAB    ",
                        "          C BBAA-----AABB C   ", "              BBAAAAABB       ",
                        "                BBBBB         ", "               C     C        " },
                    { "                              ", "               C     C        ",
                        "  DDD                         ", " DBBBD          AAAAA         ",
                        "DB---BD   C   AA-----AA   C   ", "DB---BD     AA---------AA     ",
                        "DB---BD    A-------------A    ", " DBBBD     A-------------A    ",
                        "  DDD     A---------------A   ", "       C  A---------------A  C",
                        " C   C   A------C---C------A  ", "         A-----------------A  ",
                        "         A-----------------A  ", "         A-----------------A  ",
                        " C   C   A------C---C------A  ", "       C  A---------------A  C",
                        "          A---------------A   ", "           A-------------A    ",
                        "           A-------------A    ", "            AA---------AA     ",
                        "          C   AA-----AA   C   ", "                AAAAA         ",
                        "                              ", "               C     C        " },
                    { "                              ", "               C     C        ",
                        " CAAAC                        ", "DB---BD         BBBBB         ",
                        "DB---BD   C   BBAAAAABB   C   ", "DB---BD     BBAAAAAAAAABB     ",
                        "DB---BD    BAAAA-----AAAAB    ", " DBBBD     BAA---------AAB    ",
                        "  DDD     BAA-----------AAB   ", "       C  BAA-----------AAB  C",
                        " C   C   BAA----C---C----AAB  ", "         BAA-------------AAB  ",
                        "         BAA-------------AAB  ", "         BAA-------------AAB  ",
                        " C   C   BAA----C---C----AAB  ", "       C  BAA-----------AAB  C",
                        "          BAA-----------AAB   ", "           BAA---------AAB    ",
                        "           BAAAA-----AAAAB    ", "            BBAAAAAAAAABB     ",
                        "          C   BBAAAAABB   C   ", "                BBBBB         ",
                        "                              ", "               C     C        " },
                    { "                              ", "               C     C        ",
                        " CA~AC                        ", "DB---BD                       ",
                        "DB---BD   C     AAAAA     C   ", "DB---BD       AAAAAAAAA       ",
                        "DB---BD     AAAA-----AAAA     ", " DBBBD      AA---------AA     ",
                        "  DDD      AA-----------AA    ", "       C   AA-----------AA   C",
                        " C   C    AA----C---C----AA   ", "          AA-------------AA   ",
                        "          AA-------------AA   ", "          AA-------------AA   ",
                        " C   C    AA----C---C----AA   ", "       C   AA-----------AA   C",
                        "           AA-----------AA    ", "            AA---------AA     ",
                        "            AAAA-----AAAA     ", "              AAAAAAAAA       ",
                        "          C     AAAAA     C   ", "                              ",
                        "                              ", "               C     C        " },
                    { "                              ", "               C     C        ",
                        " CAAAC                        ", "DB---BD                       ",
                        "DB---BD   C               C   ", "DB---BD                       ",
                        "DB---BD     C   AAAAA   C     ", " DBBBD        AAAAAAAAA       ",
                        "  DDD        AAA-----AAA      ", "       C     AA-------AA     C",
                        " C   C      AA--C---C--AA     ", "            AA---------AA     ",
                        "            AA---------AA     ", "            AA---------AA     ",
                        " C   C      AA--C---C--AA     ", "       C     AA-------AA     C",
                        "             AAA ----AAA      ", "              AAAAAAAAA       ",
                        "            C   AAAAA   C     ", "                              ",
                        "          C               C   ", "                              ",
                        "                              ", "               C     C        " },
                    { "                              ", "  AAA          C     C        ",
                        " CAAAC                        ", " DBBBD                        ",
                        " DBBBD    C               C   ", " DBBBD                        ",
                        " DBBBD      C           C     ", "  DDD                         ",
                        "                AAAAA         ", "       C       AAAAAAA       C",
                        " C   C        AAADDDAAA       ", "              AADDDDDAA       ",
                        "              AADDDDDAA       ", "              AADDDDDAA       ",
                        " C   C        AAADDDAAA       ", "       C       AAAAAAA       C",
                        "                AAAAA         ", "                              ",
                        "            C           C     ", "                              ",
                        "          C               C   ", "                              ",
                        "                              ", "               C     C        " },
                    { " AAAAA                        ", " AAAAA         C     C        ",
                        " CAAAC                        ", "  DDD                         ",
                        "  DDD     C               C   ", "  DDD                         ",
                        "  DDD       C           C     ", "                              ",
                        "                              ", "       C                     C",
                        " C   C                        ", "                              ",
                        "                              ", "                              ",
                        " C   C                        ", "       C                     C",
                        "                              ", "                              ",
                        "            C           C     ", "                              ",
                        "          C               C   ", "                              ",
                        "                              ", "               C     C        " } }));
        return builder
            .addElement(
                'A',
                withRedstoneHatch(
                    ofChain(
                        buildHatchAdder(MTESteamSingularityEntangler.class).atLeast(SingularityHatchElement.SteamInput)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamInputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamOutputBus)
                            .casingIndex(casingIndex)
                            .hint(1)
                            .build(),
                        buildHatchAdder(MTESteamSingularityEntangler.class)
                            .atLeast(SingularityHatchElement.SteamOutputHatch)
                            .casingIndex(casingIndex)
                            .hint(2)
                            .build(),
                        onElementPass(t -> t.mCasingCount++, ofBlock(GregTechAPI.sBlockCasings2, 0)))))
            .addElement('B', ofBlock(GregTechAPI.sBlockCasings2, 13))
            .addElement('C', ofFrame(Materials.Steel))
            .addElement(
                'D',
                ofBlock(GTVersionCompat.getReinforcedGlassBlock(), GTVersionCompat.getReinforcedGlassMeta()))
            .addElement('E', singularityLocator())
            .addElement('-', isAir())
            .build();
    }

    @Override
    @SuppressWarnings("unchecked")
    public IStructureDefinition<MTESingularityMachineBase> getStructureDefinition() {
        MachineShape shape = machineShape();
        IStructureDefinition<?> selected;
        if (shape != null) {
            if (definition == null) definition = createStructureDefinition(shape);
            selected = definition;
        } else {
            if (legacyDefinition == null) legacyDefinition = createStructureDefinition(null);
            selected = legacyDefinition;
        }
        return (IStructureDefinition<MTESingularityMachineBase>) selected;
    }

    private MachineShape machineShape() {
        return ControllerRevision.isNew(mName) ? MachineShape.of(ControllerRevision.STEAM_SINGULARITY_ENTANGLER) : null;
    }

    private Offsets mainOffsets() {
        MachineShape shape = machineShape();
        return shape == null ? LEGACY_OFFSETS : shape.offsets(STRUCTURE_PIECE_MAIN);
    }

    @Override
    public void construct(ItemStack stackSize, boolean hintsOnly) {
        Offsets offsets = mainOffsets();
        buildPiece(STRUCTURE_PIECE_MAIN, stackSize, hintsOnly, offsets.a(), offsets.b(), offsets.c());
    }

    @Override
    public int survivalConstruct(ItemStack stackSize, int elementBudget, ISurvivalBuildEnvironment env) {
        if (mMachine) return -1;
        Offsets offsets = mainOffsets();
        return survivalBuildPiece(
            STRUCTURE_PIECE_MAIN,
            stackSize,
            offsets.a(),
            offsets.b(),
            offsets.c(),
            elementBudget,
            env,
            false,
            true);
    }

    @Override
    public void checkMachine(IGregTechTileEntity aBaseMetaTileEntity, ItemStack aStack, List<StructureError> errors) {
        PipelessSteamSupport.clear(this);
        mCasingCount = 0;
        mPressureSteamInputs.clear();
        mTier = getRequiredTier();

        Offsets offsets = mainOffsets();
        if (!checkPiece(STRUCTURE_PIECE_MAIN, offsets.a(), offsets.b(), offsets.c(), errors)) return;
        if (mCasingCount < minimumCasings(machineShape(), STRUCTURE_PIECE_MAIN, MIN_CASINGS)) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }

        if ((mInputHatches.isEmpty() && (mPressureSteamInputs.isEmpty() && PipelessSteamSupport.count(this) == 0))
            || mOutputBusses.isEmpty()) {
            errors.add(StructureErrorRegistry.UNKNOWN_STRUCTURE_ERROR);
            return;
        }
        updateAllHatchTextures();
    }

    @Override
    @Nullable
    protected EntanglementSpec getEntanglementSpec() {
        // D 定位块：形状偏移 (a+15, b-8, c+10)，经 ExtendedFacing 换算世界偏移（与 checkPiece 同源映射）
        SingularityPreset visual = ControllerRevision.isNew(mName) ? SingularityPreset.ENTANGLER_CORONA : null;
        Vec3Impl off = visual != null ? visual.offset(getExtendedFacing())
            : getExtendedFacing().getWorldOffset(new Vec3Impl(15, -8, 10));
        return new EntanglementSpec(
            off.get0(),
            off.get1(),
            off.get2(),
            9.0D,
            0.0D,
            0.0D,
            -1,
            -1,
            steamColor("white"),
            40.0D,
            visual);
    }

    @Override
    protected MultiblockTooltipBuilder createTooltip() {
        MultiblockTooltipBuilder tt = new MultiblockTooltipBuilder();
        String keyPrefix = getTooltipKeyPrefix();
        if (!ControllerTooltips.addReviewedStructure(tt, mName, ControllerRevision.STEAM_SINGULARITY_ENTANGLER)) {
            tt.beginStructureBlock(30, 23, 24, false)
                .addController(StatCollector.translateToLocal(keyPrefix + "ctrl"))
                .addCasingInfoMin(StatCollector.translateToLocal("gt.blockcasings2.0.name"), MIN_CASINGS, false)
                .addOtherStructurePart(
                    StatCollector.translateToLocal("gtsr.tooltip.entangler.steam_input_hatch"),
                    StatCollector.translateToLocal(keyPrefix + "steam_input"),
                    1)
                .addOutputBus(StatCollector.translateToLocal(keyPrefix + "output_bus"), 1)
                .addStructureInfo("")
                .addStructureInfo(
                    EnumChatFormatting.DARK_GRAY + StatCollector.translateToLocal("gtsr.tooltip.entangler.desc6"))
                .addStructureInfo(
                    EnumChatFormatting.DARK_GRAY + StatCollector.translateToLocal("gtsr.tooltip.entangler.desc6_2"))
                .addStructureInfo(
                    EnumChatFormatting.DARK_PURPLE + StatCollector.translateToLocal(keyPrefix + "tier1_blocks"))
                .addStructureInfo(StatCollector.translateToLocal("gtsr.tooltip.structure.special.singularity_ports"))
                .addSubChannelUsage(GTSRStructureChannels.CASING)
                .addStructureHint("gtsr.tooltip.shared.no_maintenance");
        }
        return tt.toolTipFinisher();
    }

    @Override
    public CheckRecipeResult checkProcessing() {
        return processAggregationCycle();
    }

    @Override
    public void loadNBTData(NBTTagCompound aNBT) {
        super.loadNBTData(aNBT);
        // Old mode keys are intentionally ignored; this machine is permanently tier 1 aggregation.
        mTier = 1;
    }

    @Override
    protected gregtech.common.gui.modularui.multiblock.base.MTEMultiBlockBaseGui<?> getGui() {
        return new MTESteamSingularityEntanglerGui(this);
    }
}
