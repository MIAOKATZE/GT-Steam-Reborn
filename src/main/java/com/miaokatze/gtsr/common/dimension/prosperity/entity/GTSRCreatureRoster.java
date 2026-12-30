// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EnumCreatureType;
import net.minecraft.world.biome.BiomeGenBase;

import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority;
import com.miaokatze.gtsr.common.dimension.framework.GTSRBiomeAuthority.BiomeId;
import com.miaokatze.gtsr.common.dimension.prosperity.ruins.city.CityPlanner;
import com.miaokatze.gtsr.config.Config;

/** Empty natural spawn roster retained for biome policy and diagnostics. */
public final class GTSRCreatureRoster {

    /**
     * 一"档"生物。
     * <p>
     * {@link #creatureType()} 的选择不是装饰：vanilla {@code Entity.canSpawnHere(EnumCreatureType)}
     * 用 {@code type.getCreatureClass().isAssignableFrom(getClass())} 决定是否允许落地刷出，
     * 1.7.10 的三条真值（{@code EnumCreatureType.java:3-7} 实测）是
     * {@code creature → EntityAnimal}、{@code ambient → EntityAmbientCreature}、
     * {@code monster → IMob}——所以三个实体类必须分别继承 {@code EntityAnimal} /
     * {@code EntityAmbientCreature} / {@code EntityMob}（后者 implements IMob），
     * 否则表现为"注册了、表里也有、但永不落地"（无头冒烟测不出来，只能实机目检）。
     */
    public enum Species {
        ;

        private final String registryName;
        private final Class<? extends EntityLiving> entityClass;
        private final EnumCreatureType creatureType;
        private final int minGroup;
        private final int maxGroup;

        Species(String registryName, Class<? extends EntityLiving> entityClass, EnumCreatureType creatureType,
            int minGroup, int maxGroup) {
            this.registryName = registryName;
            this.entityClass = entityClass;
            this.creatureType = creatureType;
            this.minGroup = minGroup;
            this.maxGroup = maxGroup;
        }

        public String registryName() {
            return this.registryName;
        }

        public Class<? extends EntityLiving> entityClass() {
            return this.entityClass;
        }

        public EnumCreatureType creatureType() {
            return this.creatureType;
        }

        public int minGroup() {
            return this.minGroup;
        }

        public int maxGroup() {
            return this.maxGroup;
        }

        public int baseWeight() {
            return 0;
        }
    }

    /** 城窗权重乘子（L7 分布规则第二条；生效点见 {@link #scaleForLocation}）。 */
    public static final int CITY_WINDOW_WEIGHT_MULTIPLIER = 2;

    /** 结构联动每座的封顶（plan §5 P9「结构联动 ≤2/座」；本片仅数据 + 断言）。 */
    public static final int STRUCTURE_LINK_CAP_PER_STRUCTURE = 2;

    /** dim78 名册规模（带乘子表的列数）。 */
    private static final int PROSPERITY_ROSTER_SIZE = 4;

    private static final int[][] BAND_MULTIPLIERS = {};

    private static final String[][] LINKED_FAMILIES = {};

    private GTSRCreatureRoster() {}

    /** 本档在该群系带的乘子（dim79 与越界下标一律 0 = 不出现）。 */
    public static int bandMultiplier(Species species, BiomeId biome) {
        if (species == null || biome == null || species.ordinal() >= BAND_MULTIPLIERS.length) {
            return 0;
        }
        if (!GTSRBiomeAuthority.DIM_KEY_PROSPERITY.equals(biome.dimKey())) {
            return 0;
        }
        final int column = biome.rosterIndex();
        if (column < 0 || column >= PROSPERITY_ROSTER_SIZE) {
            return 0;
        }
        return BAND_MULTIPLIERS[species.ordinal()][column];
    }

    /** 生效权 = 基权 × 带乘子（乘子 0 或基权 0 都 ⇒ 0 ⇒ 该带不出现该档）。 */
    public static int effectiveWeight(Species species, BiomeId biome) {
        return species.baseWeight() * bandMultiplier(species, biome);
    }

    /**
     * 名册<b>声明</b>的该群系刷怪表（按 {@link Species} 声明序，权重 ≤0 的缺席档不出现）。
     * <p>
     * 这是判据 2 的"另一方"：{@code GTSRBiomeBase} 在册的列表必须与它逐位一致，
     * 由 {@code tools/dim1/CreatureSpawnAuthorityCheck} 逐条比对。
     */
    public static List<BiomeGenBase.SpawnListEntry> declaredEntries(BiomeId biome) {
        final List<BiomeGenBase.SpawnListEntry> out = new ArrayList<>(Species.values().length);
        for (final Species species : Species.values()) {
            final int weight = effectiveWeight(species, biome);
            if (weight <= 0) {
                continue;
            }
            out.add(
                new BiomeGenBase.SpawnListEntry(species.entityClass(), weight, species.minGroup(), species.maxGroup()));
        }
        return out;
    }

    /**
     * 该 chunk 是否在城窗内——<b>只走 P6 的唯一真值</b> {@link CityPlanner#citiesNear}
     * （与城市渲染、城内散布抑制同一判定），不另造第二套数法。
     */
    public static boolean inCityWindow(long worldSeed, int chunkX, int chunkZ) {
        return CityPlanner.citiesNear(worldSeed, chunkX, chunkZ).length > 0;
    }

    /**
     * 把声明表按乘子调制为<b>新</b>列表（不改在册条目——它们是群系的声明真值）。
     * 乘子 1 时原样返回（同一实例，零分配）。
     */
    public static List<BiomeGenBase.SpawnListEntry> scaleForLocation(List<BiomeGenBase.SpawnListEntry> declared,
        int multiplier) {
        if (declared == null || declared.isEmpty() || multiplier == 1) {
            return declared;
        }
        final List<BiomeGenBase.SpawnListEntry> out = new ArrayList<>(declared.size());
        for (final BiomeGenBase.SpawnListEntry entry : declared) {
            out.add(
                new BiomeGenBase.SpawnListEntry(
                    entry.entityClass,
                    entry.itemWeight * multiplier,
                    entry.minGroupCount,
                    entry.maxGroupCount));
        }
        return Collections.unmodifiableList(out);
    }

    /** 该档是否与该结构族联动（数据结构申报；本片不接入放置链）。 */
    public static boolean linksStructure(Species species, String family) {
        if (species == null || species.ordinal() >= LINKED_FAMILIES.length) {
            return false;
        }
        for (final String linked : LINKED_FAMILIES[species.ordinal()]) {
            if (linked.equals(family)) {
                return true;
            }
        }
        return false;
    }

    /** 该档在该族结构上的封顶（不联动的族返回 0；联动返回 {@link #STRUCTURE_LINK_CAP_PER_STRUCTURE}）。 */
    public static int structureLinkCap(Species species, String family) {
        return linksStructure(species, family) ? STRUCTURE_LINK_CAP_PER_STRUCTURE : 0;
    }

    /** 联动族清单（只读快照，断言与日志用）。 */
    public static List<String> linkedFamilies(Species species) {
        if (species == null || species.ordinal() >= LINKED_FAMILIES.length) {
            return Collections.emptyList();
        }
        final List<String> out = new ArrayList<>();
        Collections.addAll(out, LINKED_FAMILIES[species.ordinal()]);
        return Collections.unmodifiableList(out);
    }

    /**
     * 生物档诊断摘要（<b>P12 新增，plan §2.1 L8</b>）：总开关 + 该维四群系的
     * <b>在册声明表条目数</b>（dim79 恒 0/0/0/0，与 P9「dim79 恒零」同一口径）。
     */
    public static String diagSummary(String dimKey) {
        final StringBuilder sb = new StringBuilder();
        sb.append("enabled=")
            .append(Config.prosperityCreaturesEnabled)
            .append(" weights=none");
        if (dimKey == null) {
            return sb.append(" tables=NA(no-dim-key)")
                .toString();
        }
        sb.append(" tables=[");
        boolean first = true;
        for (final BiomeId id : BiomeId.values()) {
            if (!dimKey.equals(id.dimKey())) {
                continue;
            }
            if (!first) {
                sb.append(", ");
            }
            first = false;
            sb.append(id.name())
                .append(':')
                .append(declaredEntries(id).size());
        }
        return sb.append(']')
            .toString();
    }
}
