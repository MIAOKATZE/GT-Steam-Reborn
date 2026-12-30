// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package io.github.miaokatze.recipeaudit;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;

import com.miaokatze.gtsr.ContractSupport;

import gregtech.api.util.GTRecipe;
import gregtech.api.util.GTRecipe.GTRecipe_WithAlt;

/** Run with the ordinary test runtime classpath plus fastutil. No world or mod startup. */
public final class NativeRecipeAuditRegression {

    public static void main(String[] args) throws Exception {
        if (!ContractSupport.enterNativeBootstrap(NativeRecipeAuditRegression.class, args)) return;
        GTRecipe_WithAlt registered = recipe();
        ItemStack page = registered.mInputs[0];
        ItemStack printed = page.copy();
        printed.setTagCompound(new NBTTagCompound());
        printed.getTagCompound()
            .setString("title", "Test");
        GTRecipe_WithAlt copy = recipe();
        copy.mCanBeBuffered = false;
        copy.mOutputs[0].setTagCompound(printed.getTagCompound());
        List<GTRecipe> recipes = Collections.singletonList(registered);
        assertSame(registered, NativeRecipeAudit.uniqueOrigin(recipes, copy, printed));
        assertNull(registered.mOutputs[0].getTagCompound());
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, page));
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, null));
        assertThrows(
            IllegalStateException.class,
            () -> NativeRecipeAudit.uniqueOrigin(Arrays.asList(registered, recipe()), copy, printed));
        copy.mCanBeBuffered = true;
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, printed));
        copy.mCanBeBuffered = false;
        copy.mDuration++;
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, printed));
        copy.mDuration--;
        copy.mOreDictIds[1]++;
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, printed));
        copy.mOreDictIds[1]--;
        copy.mOreDictAlt[1][0].stackSize++;
        assertThrows(IllegalStateException.class, () -> NativeRecipeAudit.uniqueOrigin(recipes, copy, printed));
        System.out.println("Printed book origin and rejection checks passed");
    }

    private static GTRecipe_WithAlt recipe() throws Exception {
        ItemStack page = new ItemStack(Items.paper);
        ItemStack leather = new ItemStack(Items.leather);
        GTRecipe_WithAlt registered = ContractSupport.allocate(GTRecipe_WithAlt.class);
        registered.mEnabled = true;
        registered.mCanBeBuffered = true;
        registered.mInputs = new ItemStack[] { page, leather };
        registered.mOutputs = new ItemStack[] { new ItemStack(Items.written_book) };
        registered.mOreDictAlt = new ItemStack[][] { { page }, { leather } };
        registered.mFluidInputs = registered.mFluidOutputs = new net.minecraftforge.fluids.FluidStack[0];
        ContractSupport.set(GTRecipe.class, registered, "metadataStorage",
            gregtech.api.recipe.metadata.EmptyRecipeMetadataStorage.INSTANCE);
        registered.mOreDictIds = new int[] { -1, 7 };
        return registered;
    }
}
