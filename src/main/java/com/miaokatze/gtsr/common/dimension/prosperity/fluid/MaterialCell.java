// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.dimension.prosperity.fluid;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.util.StatCollector;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidContainerRegistry;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.register.CreativeTabManager;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.enums.FluidState;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.enums.TextureSet;
import gregtech.api.interfaces.IIconContainer;

/** A fixed full cell. The line number is its saved damage value, independent of GT and Forge allocation order. */
public final class MaterialCell extends Item {

    public static final String REGISTRY_NAME = "material_cell";
    private static final String SLOTS = "/assets/gtsr/industrial/material-cells.txt";
    private static final int MOLTEN_VOLUME = 144;
    private final Map<String, Integer> slots = new HashMap<>();
    private final FluidStack[] contents;

    public MaterialCell() {
        setUnlocalizedName("gtsr." + REGISTRY_NAME);
        setCreativeTab(CreativeTabManager.CREATIVE_TAB);
        setHasSubtypes(true);
        setMaxStackSize(OrePrefixes.cell.getDefaultStackSize());
        try (var stream = MaterialCell.class.getResourceAsStream(SLOTS)) {
            if (stream == null) throw new IllegalStateException("Missing cell slots " + SLOTS);
            var reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            for (String line; (line = reader.readLine()) != null;) {
                int damage = slots.size() + 1;
                // Retain retired names and their numbers. Never issue a stack for these slots.
                boolean retired = line.startsWith("!");
                String name = retired ? line.substring(1) : line;
                if (name.isEmpty() || damage >= Short.MAX_VALUE || slots.put(name, retired ? -damage : damage) != null)
                    throw new IllegalStateException("Invalid cell slot " + damage + " for " + line);
            }
        } catch (IOException error) {
            throw new IllegalStateException(SLOTS, error);
        }
        contents = new FluidStack[slots.size() + 1];
    }

    /** Bind after the native fluid has been registered. Only explicitly retired names may return null. */
    public ItemStack bind(Fluid fluid, FluidState state) {
        Integer damage = slots.get(fluid.getName());
        if (damage == null) throw new IllegalStateException("No cell slot for " + fluid.getName());
        if (damage < 0) return null;
        if (contents[damage] != null) throw new IllegalStateException("Duplicate cell for " + fluid.getName());
        if (state != FluidState.LIQUID && state != FluidState.GAS && state != FluidState.MOLTEN)
            throw new IllegalArgumentException("Unsupported cell state " + state);
        int amount = state == FluidState.MOLTEN ? MOLTEN_VOLUME : FluidContainerRegistry.BUCKET_VOLUME;
        contents[damage] = new FluidStack(fluid, amount);
        return new ItemStack(this, 1, damage);
    }

    public ItemStack stack(Fluid fluid, int count) {
        if (count <= 0) throw new IllegalArgumentException("Cell count must be positive");
        Integer damage = fluid == null ? null : slots.get(fluid.getName());
        return damage != null && damage > 0 && contents[damage] != null && contents[damage].getFluid() == fluid
            ? new ItemStack(this, count, damage)
            : null;
    }

    private FluidStack at(int damage) {
        return damage > 0 && damage < contents.length ? contents[damage] : null;
    }

    private FluidStack bound(ItemStack stack) {
        return stack != null && stack.getItem() == this ? at(stack.getItemDamage()) : null;
    }

    public FluidStack contents(ItemStack stack) {
        FluidStack fluid = bound(stack);
        return fluid == null ? null : fluid.copy();
    }

    @Override
    public String getItemStackDisplayName(ItemStack stack) {
        FluidStack fluid = bound(stack);
        Materials material = fluid == null ? null : Materials.FLUID_MAP.get(fluid.getFluid());
        // Molten fluids already include their phase in the material name.
        return material == null ? StatCollector.translateToLocal("item.gtsr.material_cell.invalid.name")
            : OrePrefixes.cell.getLocalizedNameForItem(material);
    }

    // The Forge container pair is the single source of the returned shell, including its exact metadata.
    @Override
    public boolean hasContainerItem(ItemStack stack) {
        return bound(stack) != null && FluidContainerRegistry.isFilledContainer(stack);
    }

    @Override
    public ItemStack getContainerItem(ItemStack stack) {
        return bound(stack) == null ? null : FluidContainerRegistry.drainFluidContainer(stack);
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void getSubItems(Item item, CreativeTabs tab, List<ItemStack> list) {
        for (int i = 1; i < contents.length; i++) if (contents[i] != null) list.add(new ItemStack(this, 1, i));
    }

    @Override
    @SideOnly(Side.CLIENT)
    public void registerIcons(IIconRegister register) {
        // GT already owns both atlas layers.
    }

    @SideOnly(Side.CLIENT)
    private IIconContainer icon(int damage) {
        FluidStack fluid = at(damage);
        return fluid != null && fluid.amount == MOLTEN_VOLUME
            ? TextureSet.SET_NONE.mTextures[OrePrefixes.cellMolten.getTextureIndex()]
            : TextureSet.SET_FLUID.mTextures[OrePrefixes.cell.getTextureIndex()];
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIconFromDamage(int damage) {
        return icon(damage).getIcon();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public boolean requiresMultipleRenderPasses() {
        return true;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getRenderPasses(int damage) {
        return icon(damage).getOverlayIcon() == null ? 1 : 2;
    }

    @Override
    @SideOnly(Side.CLIENT)
    public IIcon getIconFromDamageForRenderPass(int damage, int pass) {
        IIconContainer icon = icon(damage);
        return pass == 0 ? icon.getIcon() : icon.getOverlayIcon();
    }

    @Override
    @SideOnly(Side.CLIENT)
    public int getColorFromItemStack(ItemStack stack, int pass) {
        FluidStack fluid = bound(stack);
        return pass == 0 && fluid != null ? fluid.getFluid()
            .getColor() & 0xffffff : 0xffffff;
    }
}
