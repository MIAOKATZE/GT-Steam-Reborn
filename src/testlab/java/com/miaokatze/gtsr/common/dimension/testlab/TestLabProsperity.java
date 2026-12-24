// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.dimension.testlab;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import net.minecraft.block.Block;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.WorldServer;

import com.miaokatze.gtsr.common.dimension.prosperity.block.BlockRuinsMasonry;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EchoKind;
import com.miaokatze.gtsr.common.dimension.prosperity.echo.EntityOldEcho;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.BossVitality;
import com.miaokatze.gtsr.common.dimension.prosperity.encounter.EntitySilentKing;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.LoreRegistry;
import com.miaokatze.gtsr.common.dimension.prosperity.lore.ProsperityAchievements;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterCatalog;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterPrefab;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRollout;
import com.miaokatze.gtsr.common.dimension.prosperity.remaster.RemasterRuntime;

/** Exercise the modpack's real attribute limits, item registry and packaged run decoder without placing a block. */
final class TestLabProsperity implements TestLabTask {

    static final String ID = "prosperity.encounters";

    private final Map<String, Object> report = new LinkedHashMap<>();
    private final Set<String> states = new HashSet<>();
    private int prefab, runs;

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
        report.clear();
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
        Item fragment = LoreRegistry.mimeticFragment;
        require(
            fragment != null && Item.itemRegistry.getObject("gtsr:MimeticFragment") == fragment
                && !LoreRegistry.RELICS.containsValue(fragment)
                && ProsperityAchievements.ACHIEVEMENTS.containsKey("defeat.do-02"),
            "Fragment / achievement registration");
        report.put("masonry", BlockRuinsMasonry.META_COUNT);
        report.put("fragment", Item.itemRegistry.getNameForObject(fragment));
        int count = 0;
        for (EchoKind kind : EchoKind.values()) {
            if (kind.isRetired()) continue;
            EntityOldEcho unit = new EntityOldEcho(world);
            unit.initializeEcho(kind, kind == EchoKind.DO02 ? "mimetic:test" : "test", x, y, z, false);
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
            if (kind == EchoKind.DO02) require(copy.isMimeticBattle(), "Challenge ownership lost");
            if (copy.isMajorBoss()) report.put(kind.code, copy.getMaxHealth());
            count++;
        }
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
        report.put("dc-10", copy.getMaxHealth());
        report.put("bodies", count + 1);
    }

    public TestLabReport.Result tick(WorldServer world, int elapsedTicks) {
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
        if (prefab < RemasterRollout.activeIds()
            .size()) return null;
        report.put("structures", prefab);
        report.put("runs", runs);
        report.put("paletteStates", states.size());
        return new TestLabReport.Result(
            TestLabReport.Status.PASS,
            "Reloaded detached encounters and decoded all active prefabs",
            report);
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new IllegalStateException(message);
    }

    public void stop(WorldServer world) {
        states.clear();
    }
}
