// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraftforge.fluids.Fluid;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.oredict.OreDictionary;

import com.miaokatze.gtsr.ContractSupport;

import gregtech.api.enums.Materials;

/** Shared native bootstrap, reflection, and planner/inventory fixture builders for OreCenter contracts. */
final class CenterContractHelpers {

    static final FluidStack[] NO_FLUIDS = new FluidStack[0];

    private CenterContractHelpers() {}

    interface CheckedAction {

        void run() throws Exception;
    }

    static boolean enterNativeBootstrap(Class<?> owner, String[] args) throws Exception {
        Class<?> bootstrap = Class.forName("com.miaokatze.gtsr.compat.gtnl.GtnlNativeBootstrap");
        return (Boolean) ContractSupport
            .invoke(bootstrap, null, "enter", new Class<?>[] { String.class, String[].class }, owner.getName(), args);
    }

    static void bootstrapGt() throws Exception {
        ContractSupport.invoke(
            Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts"),
            null,
            "bootstrapGt",
            new Class<?>[0]);
    }

    static Method fixtureItemFactory() throws Exception {
        return ContractSupport.method(
            Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts"),
            "item",
            String.class);
    }

    static sun.misc.Unsafe unsafe() {
        return ContractSupport.unsafe();
    }

    static Field field(Class<?> c, String name) throws Exception {
        return ContractSupport.field(c, name);
    }

    static Object get(Object o, String name) throws Exception {
        return ContractSupport.get(o, name);
    }

    static void set(Object o, String name, Object value) throws Exception {
        ContractSupport.set(o, name, value);
    }

    static Class<?> nested(Class<?> owner, String name) {
        return ContractSupport.nested(owner, name);
    }

    static Object construct(Class<?> type, Class<?>[] params, Object... args) throws Exception {
        return ContractSupport.construct(type, params, args);
    }

    static Object invoke(Object target, String name, Class<?>[] params, Object... args) throws Exception {
        return ContractSupport.invoke(target, name, params, args);
    }

    static Method method(Class<?> type, String name, Class<?>... params) throws Exception {
        return ContractSupport.method(type, name, params);
    }

    static ItemStack stack(Item item, int amount) {
        return new ItemStack(item, amount);
    }

    static ItemStack[] items(ItemStack... stacks) {
        return stacks;
    }

    static FluidStack[] fluids(FluidStack... stacks) {
        return stacks;
    }

    static Item registerItem(Method factory, String registryName, String oreName) throws Exception {
        Item item = (Item) factory.invoke(null, registryName);
        if (oreName != null) OreDictionary.registerOre(oreName, stack(item, 1));
        return item;
    }

    static Fluid registerFluid(String name, String checkLabel) {
        Fluid fluid = new Fluid(name);
        if (!FluidRegistry.registerFluid(fluid)) throw new AssertionError(checkLabel);
        return fluid;
    }

    static ItemStack taggedInt(Item item, int count, String key, int value) {
        ItemStack s = stack(item, count);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger(key, value);
        s.setTagCompound(tag);
        return s;
    }

    static ItemStack taggedStr(Item item, int count, String key, String value) {
        ItemStack s = stack(item, count);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString(key, value);
        s.setTagCompound(tag);
        return s;
    }

    static FluidStack taggedFluid(Fluid fluid, int amount, String key, String value) {
        FluidStack s = new FluidStack(fluid, amount);
        s.tag = new NBTTagCompound();
        s.tag.setString(key, value);
        return s;
    }

    static CenterGraph graph(CenterGraph.Node... nodes) {
        return new CenterGraph(0, true, Collections.emptyList(), Arrays.asList(nodes));
    }

    static CenterGraph graph(long id, String name, CenterGraph.Node... nodes) {
        return new CenterGraph(id, name, 0, true, Collections.emptyList(), Arrays.asList(nodes));
    }

    static CenterGraph.Node node(CenterProcess process, int... targets) {
        return new CenterGraph.Node(process, targets.length > 0 ? targets[0] : CenterGraph.BUS);
    }

    static int[][] modules(CenterGraph graph, int grade) {
        return modules(Collections.singletonList(graph), grade);
    }

    static int[][] modules(List<CenterGraph> graphs, int grade) {
        int[][] counts = new int[CenterModule.values().length][3];
        for (CenterGraph g : graphs)
            for (CenterGraph.Node n : g.nodes) counts[n.process.module.ordinal()][grade - 1] = 1;
        return counts;
    }

    static CenterPlanner.Batch complete(CenterPlanner.Session session, int budget, int maxSlices, boolean useUntil,
        String partialError, String timeoutError) {
        int slices = 0;
        while (!(useUntil ? session.advanceUntil(budget, Long.MAX_VALUE) : session.advance(budget, Long.MAX_VALUE))) {
            if (session.batch() != null) throw new AssertionError(partialError);
            if (++slices > maxSlices) throw new AssertionError(timeoutError);
        }
        return session.batch();
    }

    static void withFluidOverride(Materials material, Fluid replacement, CheckedAction body) throws Exception {
        Fluid original = material.mFluid;
        material.mFluid = replacement;
        try {
            body.run();
        } finally {
            material.mFluid = original;
        }
    }
}
