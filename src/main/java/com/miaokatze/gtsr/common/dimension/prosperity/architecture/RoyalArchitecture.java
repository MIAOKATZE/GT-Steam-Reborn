// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.architecture;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import net.minecraft.block.Block;
import net.minecraft.block.BlockFence;
import net.minecraft.block.BlockPane;
import net.minecraft.block.BlockStairs;
import net.minecraft.block.BlockVine;
import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;

import com.miaokatze.gtsr.common.blocks.BlocksGTSR;
import com.miaokatze.gtsr.common.dimension.prosperity.WorldProviderProsperityRuins;
import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.common.registry.GameRegistry;

/** Sixteen visible royal choices; all nineteen saved block identities remain registered. */
public final class RoyalArchitecture {

    public static final Map<String, Block> BLOCKS = new LinkedHashMap<>();
    private static final Map<String, String> VISUAL_ALIASES = visualAliases();

    private RoyalArchitecture() {}

    public static Block get(String id) {
        return BLOCKS.get(canonicalId(id));
    }

    public static String canonicalId(String id) {
        String canonical = VISUAL_ALIASES.get(id);
        return canonical == null ? id : canonical;
    }

    public static Map<String, String> legacyVisualAliases() {
        return VISUAL_ALIASES;
    }

    /** Exact saved instances for client-only hiding; get() deliberately returns the active choice. */
    public static Collection<Block> legacyVisualBlocks() {
        Collection<Block> blocks = new ArrayList<>();
        for (String id : VISUAL_ALIASES.keySet()) {
            Block block = BLOCKS.get(id);
            if (block != null) blocks.add(block);
        }
        return Collections.unmodifiableCollection(blocks);
    }

    private static Map<String, String> visualAliases() {
        Map<String, String> aliases = new LinkedHashMap<>();
        aliases.put("oathwood_slab", "heartwood_slab");
        aliases.put("oathwood_stairs", "heartwood_stairs");
        aliases.put("crownwood_stairs", "heartwood_stairs");
        return Collections.unmodifiableMap(aliases);
    }

    private static Block cube(String id, Material material) {
        return new Cube(material).setBlockTextureName("gtsr:royal_" + id)
            .setHardness(3F);
    }

    private static void register(String id, Block block) {
        block.setBlockName("Royal_" + id);
        GameRegistry.registerBlock(block, "Royal_" + id);
        BLOCKS.put(id, block);
        if (!VISUAL_ALIASES.containsKey(id)) CreativeTabManager.addItemToTab(new ItemStack(block));
    }

    public static void registerBlocks() {
        if (!BLOCKS.isEmpty()) return;
        register("heartwood", cube("heartwood", Material.wood));
        register("oathwood", cube("oathwood", Material.wood));
        register("crownwood", cube("crownwood", Material.wood));
        register("rootstone", cube("rootstone", Material.rock));
        register("patina_mosaic", cube("patina_mosaic", Material.rock));
        register("amber_lattice", cube("amber_lattice", Material.wood).setLightLevel(1F));
        register("heartwood_slab", new Half("heartwood"));
        register("oathwood_slab", new Half("heartwood"));
        register("heartwood_stairs", new Stairs(get("heartwood")));
        register("rootstone_stairs", new Stairs(get("rootstone")));
        register("oathwood_stairs", new Stairs(get("heartwood")));
        register("crownwood_stairs", new Stairs(get("heartwood")));
        register("zenith_log_stairs", new Stairs(BlocksGTSR.prosperityZenithLog));
        register("root_fence", new BlockFence("gtsr:royal_heartwood", Material.wood));
        register("oath_fence", new OathFence());
        register("amber_pane", new Pane());
        register("hanging_vine", new BlockVine().setBlockTextureName("gtsr:royal_hanging_vine"));
        register("oath_flower", new Sprig("oath_flower"));
        register("crown_fern", new Sprig("crown_fern"));
    }

    // V4 tags closed gates, vault panels and unlit progress bars. Their replacements use metadata zero.
    private static boolean isSealed(Block block, World w, int x, int y, int z) {
        return w != null && w.provider instanceof WorldProviderProsperityRuins
            && w.blockExists(x, y, z)
            && w.getBlockMetadata(x, y, z) == 1
            && w.getBlock(x, y, z) == block
            && (block == get("oath_fence") || block == get("oathwood")
                || block == get("crownwood")
                || block == get("patina_mosaic"));
    }

    private static final class OathFence extends BlockFence {

        OathFence() {
            super("gtsr:royal_oathwood", Material.wood);
        }

        @Override
        public float getBlockHardness(World w, int x, int y, int z) {
            return isSealed(this, w, x, y, z) ? -1F : super.getBlockHardness(w, x, y, z);
        }

        @Override
        public boolean removedByPlayer(World w, EntityPlayer player, int x, int y, int z) {
            if (isSealed(this, w, x, y, z) && (player == null || !player.capabilities.isCreativeMode)) return false;
            return super.removedByPlayer(w, player, x, y, z);
        }
    }

    private static final class Cube extends Block {

        Cube(Material material) {
            super(material);
            setStepSound(material == Material.wood ? soundTypeWood : soundTypeStone);
        }

        @Override
        @cpw.mods.fml.relauncher.SideOnly(cpw.mods.fml.relauncher.Side.CLIENT)
        public void randomDisplayTick(World w, int x, int y, int z, java.util.Random rand) {
            if (this == RoyalArchitecture.get("crownwood"))
                com.miaokatze.gtsr.client.encounter.RuinAmbience.sample(w, x, y, z, rand, "crown");
        }

        @Override
        public float getBlockHardness(World w, int x, int y, int z) {
            return isSealed(this, w, x, y, z) ? -1F : super.getBlockHardness(w, x, y, z);
        }

        @Override
        public boolean removedByPlayer(World w, EntityPlayer player, int x, int y, int z) {
            if (isSealed(this, w, x, y, z) && (player == null || !player.capabilities.isCreativeMode)) return false;
            return super.removedByPlayer(w, player, x, y, z);
        }
    }

    private static final class Pane extends BlockPane {

        Pane() {
            super("gtsr:royal_amber_lattice", "gtsr:royal_amber_lattice", Material.glass, true);
        }
    }

    private static final class Stairs extends BlockStairs {

        Stairs(Block base) {
            super(base, 0);
        }
    }

    /** Independent upper/lower half block, preserving its orientation in world metadata. */
    private static final class Half extends Block {

        Half(String texture) {
            super(Material.wood);
            setBlockTextureName("gtsr:royal_" + texture);
            setHardness(2F);
            setStepSound(soundTypeWood);
            setBlockBounds(0, 0, 0, 1, .5F, 1);
        }

        @Override
        public boolean isOpaqueCube() {
            return false;
        }

        @Override
        public boolean renderAsNormalBlock() {
            return false;
        }

        @Override
        public int onBlockPlaced(World w, int x, int y, int z, int side, float hx, float hy, float hz, int meta) {
            return side == 0 || (side != 1 && hy > .5F) ? 1 : 0;
        }

        @Override
        public void setBlockBoundsBasedOnState(net.minecraft.world.IBlockAccess w, int x, int y, int z) {
            float bottom = w.getBlockMetadata(x, y, z) == 1 ? .5F : 0;
            setBlockBounds(0, bottom, 0, 1, bottom + .5F, 1);
        }

        @Override
        public AxisAlignedBB getCollisionBoundingBoxFromPool(World w, int x, int y, int z) {
            setBlockBoundsBasedOnState(w, x, y, z);
            return super.getCollisionBoundingBoxFromPool(w, x, y, z);
        }

        @Override
        public void setBlockBoundsForItemRender() {
            setBlockBounds(0, 0, 0, 1, .5F, 1);
        }

        @Override
        public int damageDropped(int meta) {
            return 0;
        }
    }

    private static final class Sprig extends Block {

        Sprig(String texture) {
            super(Material.plants);
            setBlockTextureName("gtsr:royal_" + texture);
            setStepSound(soundTypeGrass);
            setBlockBounds(.15F, 0, .15F, .85F, .9F, .85F);
        }

        @Override
        public int getRenderType() {
            return 1;
        }

        @Override
        public boolean isOpaqueCube() {
            return false;
        }

        @Override
        public boolean renderAsNormalBlock() {
            return false;
        }

        @Override
        public AxisAlignedBB getCollisionBoundingBoxFromPool(World w, int x, int y, int z) {
            return null;
        }
    }
}
