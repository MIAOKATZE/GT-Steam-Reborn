// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.machine.orecenter;

import java.lang.reflect.Constructor;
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
        Method enter = bootstrap.getDeclaredMethod("enter", String.class, String[].class);
        enter.setAccessible(true);
        return (Boolean) enter.invoke(null, owner.getName(), args);
    }

    static void bootstrapGt() throws Exception {
        Method setup = Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
            .getDeclaredMethod("bootstrapGt");
        setup.setAccessible(true);
        setup.invoke(null);
    }

    static Method fixtureItemFactory() throws Exception {
        Method factory = Class.forName("com.miaokatze.gtsr.loader.recipes.PortableWeaponRecipeContracts")
            .getDeclaredMethod("item", String.class);
        factory.setAccessible(true);
        return factory;
    }

    static sun.misc.Unsafe unsafe() throws Exception {
        Field u = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        u.setAccessible(true);
        return (sun.misc.Unsafe) u.get(null);
    }

    static Field field(Class<?> c, String name) throws Exception {
        for (; c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {}
        }
        throw new NoSuchFieldException(name);
    }

    static Object get(Object o, String name) throws Exception {
        return field(o.getClass(), name).get(o);
    }

    static void set(Object o, String name, Object value) throws Exception {
        field(o.getClass(), name).set(o, value);
    }

    static Class<?> nested(Class<?> owner, String name) {
        try {
            return Class.forName(owner.getName() + "$" + name);
        } catch (ClassNotFoundException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    static Object construct(Class<?> type, Class<?>[] params, Object... args) throws Exception {
        Constructor<?> constructor = type.getDeclaredConstructor(params);
        constructor.setAccessible(true);
        return constructor.newInstance(args);
    }

    static Object invoke(Object target, String name, Class<?>[] params, Object... args) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, params);
        method.setAccessible(true);
        return method.invoke(target, args);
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
        return new CenterGraph.Node(process, targets);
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
