// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import static com.miaokatze.gtsr.common.dimension.testlab.TestLabProfileSupport.require;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.management.ItemInWorldManager;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.block.BlockRuinsMasonry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.ObserverCombat;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntityEncounterBase;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ProsperityAchievements;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPrefab;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.mojang.authlib.GameProfile;

import cpw.mods.fml.common.registry.GameRegistry;

/** Exercise the modpack's real attribute limits, item registry and packaged run decoder without placing a block. */
final class TestLabProsperity implements TestLabTask {

    static final String ID = "prosperity.encounters";

    private final Map<String, Object> report = new LinkedHashMap<>();
    private final Map<String, String> failures = new LinkedHashMap<>();
    private final Set<String> states = new HashSet<>();
    private int prefab, runs;
    private TestLabPortableFirearms firearms;

    public String id() {
        return ID;
    }

    public String displayName() {
        return "Prosperity encounters and registered building palettes";
    }

    public int timeoutTicks() {
        return 1200;
    }

    public boolean requiresFixtureChunks() {
        return false;
    }

    public void start(WorldServer world, int x, int y, int z) {
        require(world.provider instanceof TestLabWorldProvider, "Expected isolated TestLab world");
        report.clear();
        failures.clear();
        states.clear();
        prefab = runs = 0;
        Block masonry = RemasterRuntime.resolve("gtsr:ruins_masonry#0");
        Item brick = Item.getItemFromBlock(masonry);
        require(masonry instanceof BlockRuinsMasonry && brick != null, "Unregistered masonry");
        for (int i = 0; i < BlockRuinsMasonry.META_COUNT; i++) {
            ItemStack stack = new ItemStack(brick, 1, i);
            require(
                brick.getMetadata(i) == i && masonry.damageDropped(i) == i
                    && ("tile.Ruins_masonry." + i).equals(stack.getUnlocalizedName()),
                "Masonry metadata " + i);
        }
        Item fragment = LoreRegistry.causalFragment;
        require(
            fragment != null && Item.itemRegistry.getObject("gtsr:CausalFragment") == fragment
                && !LoreRegistry.RELICS.containsValue(fragment)
                && ProsperityAchievements.ACHIEVEMENTS.containsKey("defeat.do-02"),
            "Fragment / achievement registration");
        report.put("masonry", BlockRuinsMasonry.META_COUNT);
        report.put("fragment", Item.itemRegistry.getNameForObject(fragment));
        probe("alloys", () -> TestLabAlloyProducts.verify(world, report));
        probe("encounters", () -> encounters(world, x, y, z));
        probe("firearms", () -> firearms = new TestLabPortableFirearms(world, report));
    }

    private void encounters(WorldServer world, int x, int y, int z) {
        Map<String, EntityEncounterBase> bosses = new LinkedHashMap<>();
        int count = 0;
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired()) continue;
            EntityOldEcho unit = new EntityOldEcho(world);
            unit.initializeEcho(kind, kind == EchoKind.DO02 ? ObserverCombat.PREFIX + "test" : "test", x, y, z, false);
            require(
                unit.getMaxHealth() == kind.maxHealth && unit.getHealth() == kind.maxHealth,
                "Health clamped for " + kind.code + " to " + unit.getMaxHealth());
            if (unit.isMajorBoss()) unit.setPosition(x - 2.5, y, z + 1.5);
            NBTTagCompound tag = new NBTTagCompound();
            unit.writeToNBT(tag);
            EntityOldEcho copy = new EntityOldEcho(world);
            copy.readFromNBT(tag);
            require(
                copy.getKind() == kind && copy.getHealth() == unit.getHealth()
                    && copy.getMaxHealth() == unit.getMaxHealth()
                    && copy.getDistanceSqToEntity(unit) == 0,
                "Reload changed " + kind.code);
            if (kind == EchoKind.DO01) {
                require(!copy.isMajorBoss() && copy.noClip && copy.getHealth() == 1, "Ritual became a boss");
                report.put("do-01.ritual", copy.getHealth());
            }
            if (kind == EchoKind.DO02) {
                require(copy.isObserverBattle(), "Challenge ownership lost");
                probe("ic2", () -> TestLabRuinsReactor.verify(tag, report));
                ready(copy, tag);
            }
            if (copy.isMajorBoss()) bosses.put(kind.code, copy);
            count++;
        }
        EntityOldEcho court = new EntityOldEcho(world);
        court.initializeEcho(EchoKind.DO01, ObserverCombat.COURT_PREFIX + "test", x, y, z, false);
        NBTTagCompound saved = new NBTTagCompound();
        court.writeToNBT(saved);
        EntityOldEcho restored = new EntityOldEcho(world);
        ready(restored, saved);
        require(
            restored.isCourtBattle() && !restored.noClip
                && restored.getHealth() == BossVitality.COURT
                && restored.getMaxHealth() == BossVitality.COURT,
            "Court ownership or health lost");
        bosses.put("do-01", restored);
        EntitySilentKing king = new EntitySilentKing(world);
        king.initialize("test", -1, x, y, z);
        king.setPosition(x - 2.5, y, z + 1.5);
        NBTTagCompound tag = new NBTTagCompound();
        king.writeToNBT(tag);
        EntitySilentKing copy = new EntitySilentKing(world);
        copy.readFromNBT(tag);
        require(
            copy.getMaxHealth() == BossVitality.KING && copy.getHealth() == king.getHealth()
                && copy.getDistanceSqToEntity(king) == 0,
            "King health or position changed on reload");
        tag.setInteger("state", EntitySilentKing.ACTIVE);
        copy.readFromNBT(tag);
        bosses.put("dc-10", copy);
        bosses.forEach((code, boss) -> report.put(code, boss.getMaxHealth()));
        require(bosses.size() == 5, "Unexpected bosses " + bosses.keySet());
        report.put("bodies", count + 2);
        probe("avaritia", () -> sword(world, x, y, z, bosses));
    }

    private void sword(WorldServer world, int x, int y, int z, Map<String, EntityEncounterBase> bosses)
        throws Exception {
        // Final encounters reject Forge FakePlayer. This player never joins the server or the world.
        EntityPlayerMP attacker = new EntityPlayerMP(
            MinecraftServer.getServer(),
            world,
            new GameProfile(TestLabFixtures.OWNER, "GTSR Test Lab"),
            new ItemInWorldManager(world));
        attacker.setPosition(x + .5, y + 1, z + .5);
        Item sword = GameRegistry.findItem("Avaritia", "Infinity_Sword");
        require(sword != null, "Avaritia Infinity_Sword missing");
        ItemStack stack = new ItemStack(sword);
        require(
            Boolean.TRUE.equals(
                TestLabReflect.call(
                    TestLabReflect.type("fox.spiteful.avaritia.compat.draconicevolution.InfinityToolRuntimeHelpers"),
                    "isSwordExecutionEnabled",
                    stack)),
            "Expected execution enabled on a fresh Infinity Sword");
        report.put("avaritia.execution", true);
        attacker.inventory.setInventorySlotContents(0, stack);
        bosses.forEach((code, boss) -> probe(code + ".infinity", () -> strike(code, boss, attacker)));
    }

    private static void ready(EntityOldEcho echo, NBTTagCompound tag) {
        tag.setInteger("echoSpawnTicks", EntityOldEcho.DEMONSTRATION_BIRTH_TICKS);
        echo.readFromNBT(tag);
        require(!echo.awakening(), "Still awakening " + echo.getEncounterId());
    }

    private void strike(String code, EntityEncounterBase boss, EntityPlayerMP attacker) {
        ItemStack stack = attacker.getHeldItem();
        float before = boss.getHealth();
        boolean hit = stack.getItem()
            .hitEntity(stack, boss, attacker);
        float loss = before - boss.getHealth();
        report.put(code + ".infinity", loss);
        int expected = "do-01".equals(code) ? 200 : 500;
        require(hit && boss.isEntityAlive() && loss == expected, "Infinity Sword " + code + " damage " + loss);
    }

    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
        if (firearms != null) {
            probe("firearms", () -> { if (firearms.tick()) closeFirearms(); });
            if (failures.containsKey("firearms")) closeFirearms();
        }
        int buildings = RemasterRollout.activeIds()
            .size();
        if (prefab < buildings) decodePrefab();
        if (prefab < buildings || firearms != null) return null;
        report.put("structures", prefab);
        report.put("runs", runs);
        report.put("paletteStates", states.size());
        if (!failures.isEmpty()) {
            report.put("failures", new LinkedHashMap<>(failures));
            return new TestLabReport.Result(TestLabReport.Status.FAIL, "Failed checks " + failures, report);
        }
        return new TestLabReport.Result(
            TestLabReport.Status.PASS,
            "Checked detached encounters, firearms, sword, reactor hooks, alloy tools and all active prefabs",
            report);
    }

    private void decodePrefab() {
        // At most one authored building per tick. Check every state with Forge, including metadata zero.
        String id = RemasterRollout.activeIds()
            .get(prefab++);
        int variant = RemasterRollout.standardVariant(id);
        RemasterPrefab plan = RemasterCatalog.get(id, variant);
        for (String key : plan.palette) {
            if (!states.add(key)) continue;
            Block block = RemasterRuntime.resolve(key);
            int meta = RemasterRuntime.meta(key);
            require(
                Block.getIdFromBlock(block) >= 0 && (block != Blocks.air || key.startsWith("minecraft:air#"))
                    && meta >= 0
                    && meta < 16,
                "Unbound block state " + key + " in " + id);
        }
        int solid = 0, air = 0;
        for (int x = plan.min[0] >> 4; x <= plan.max[0] >> 4; x++)
            for (int z = plan.min[2] >> 4; z <= plan.max[2] >> 4; z++) for (RemasterPrefab.Run run : plan.slice(x, z)) {
                if (plan.palette[run.paletteIndex].startsWith("minecraft:air#")) air += run.length;
                else solid += run.length;
                runs++;
            }
        require(
            solid == RemasterCatalog.descriptor(id, variant)
                .get("solidCount")
                .getAsInt() && air
                    == RemasterCatalog.descriptor(id, variant)
                        .get("airCount")
                        .getAsInt(),
            "Decoded volume " + id);
    }

    private interface Probe {

        void run() throws Exception;
    }

    private void probe(String label, Probe check) {
        try {
            check.run();
        } catch (Exception | LinkageError failure) {
            failures.put(
                label,
                TestLabReflect.unwrap(failure)
                    .toString());
            GTSteamReborn.LOG.error("[GTSR TestLab] " + ID + " " + label, failure);
        }
    }

    public void stop(WorldServer world) {
        closeFirearms();
        states.clear();
    }

    private void closeFirearms() {
        if (firearms != null) firearms.close();
        firearms = null;
    }
}
