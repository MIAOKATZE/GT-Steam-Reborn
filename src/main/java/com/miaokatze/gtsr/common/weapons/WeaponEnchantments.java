// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import net.minecraft.enchantment.Enchantment;
import net.minecraft.enchantment.EnumEnchantmentType;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraftforge.common.config.Configuration;

import com.gtnewhorizons.postea.api.ItemStackReplacementManager;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.firearm.FirearmEnchantments;

import cpw.mods.fml.common.Loader;
import gregtech.api.enums.ConfigCategories;
import gregtech.api.util.GTConfig;

/** Native Enchantment registration using GT's official ID configuration; no free-slot allocator. */
public final class WeaponEnchantments extends Enchantment {

    public static WeaponEnchantments destruction, diffusion, duration, tearing, quenching;
    private final int category;
    private static final String[] NAMES = { "piercing", "incendiary", "hollowPoint", "economy", "destruction",
        "diffusion", "duration", "tearing", "quenching" };
    // The first four entries remain in the historical Postea map but are owned by Core.
    private static final int FIRST_SPECIAL = 4;

    private WeaponEnchantments(int id, int category, String name) {
        super(id, 5, EnumEnchantmentType.weapon);
        this.category = category;
        setName("gtsr." + name);
    }

    public static void init() {
        if (destruction != null) return;
        if (GTConfig.sConfigFileIDs == null) throw new IllegalStateException(
            "Register GTSR enchantments from GregTechAPI.sAfterGTPreload after GT IDs initialize");
        int[] ids = configuredIds();
        FirearmEnchantments.requireAvailable(NAMES, ids);
        FirearmEnchantments.init();
        destruction = new WeaponEnchantments(ids[4], 4, "destruction");
        diffusion = new WeaponEnchantments(ids[5], 5, "diffusion");
        duration = new WeaponEnchantments(ids[6], 6, "duration");
        tearing = new WeaponEnchantments(ids[7], 7, "tearing");
        quenching = new WeaponEnchantments(ids[8], 8, "quenching");
        for (WeaponEnchantments e : new WeaponEnchantments[] { destruction, diffusion, duration, tearing, quenching })
            FirearmEnchantments.registerBook(e);
        if (Loader.isModLoaded("postea")) {
            try {
                registerLegacyTransformations(
                    new File(
                        Loader.instance()
                            .getConfigDir(),
                        "gtsr-portable-enchantments.cfg").toPath());
            } catch (IOException | RuntimeException | LinkageError invalid) {
                GTSteamReborn.LOG.warn(
                    "[GTSR] Historical weapon enchantments unchanged; optional source cfg could not be used: "
                        + invalid.getMessage());
            }
        }
    }

    static int[] configuredIds() {
        int[] ids = Arrays.copyOf(FirearmEnchantments.configuredIds(), NAMES.length);
        for (int i = FIRST_SPECIAL; i < ids.length; i++)
            ids[i] = GTConfig.addIDConfig(ConfigCategories.IDs.enchantments, "GTSR." + NAMES[i], 240 + i);
        return ids;
    }

    /** Old cfg is migration input only. Forge's parser runs on a disposable copy: it may rename malformed files. */
    static int[] legacyIds(Path source) throws IOException {
        if (Files.isSymbolicLink(source) || !Files.isRegularFile(source) || Files.size(source) > 1024 * 1024)
            throw new IOException("Unsafe or oversized historical weapon enchantment cfg");
        byte[] original = Files.readAllBytes(source);
        Path scratch = Files.createTempDirectory("gtsr-enchantment-read-");
        try {
            Path copy = scratch.resolve("legacy.cfg");
            Files.write(copy, original);
            Configuration cfg = new Configuration(copy.toFile());
            int[] ids = new int[NAMES.length];
            Set<Integer> used = new HashSet<>();
            for (int i = 0; i < ids.length; i++) {
                if (!cfg.hasKey("ids", NAMES[i]))
                    throw new IOException("Incomplete historical enchantment cfg: " + NAMES[i]);
                String value = cfg.getCategory("ids")
                    .get(NAMES[i])
                    .getString();
                if (!value.matches("[0-9]+")) throw new IOException("Invalid historical enchantment ID: " + NAMES[i]);
                ids[i] = Integer.parseInt(value);
                if (ids[i] > Short.MAX_VALUE || !used.add(ids[i]))
                    throw new IOException("Invalid/duplicate historical enchantment ID: " + NAMES[i]);
            }
            if (!java.util.Arrays.equals(original, Files.readAllBytes(source)))
                throw new IOException("Historical enchantment source changed while reading");
            return ids;
        } finally {
            try (java.nio.file.DirectoryStream<Path> copies = Files.newDirectoryStream(scratch)) {
                for (Path copy : copies) Files.delete(copy);
            }
            Files.delete(scratch);
        }
    }

    static void registerLegacyTransformations(Path source) throws IOException {
        if (!Files.exists(source)) return;
        int[] old = legacyIds(source);
        Enchantment[] current = { FirearmEnchantments.piercing, FirearmEnchantments.incendiary,
            FirearmEnchantments.hollowPoint, FirearmEnchantments.economy, destruction, diffusion, duration, tearing,
            quenching };
        Map<Integer, Enchantment> known = new HashMap<>();
        Set<Integer> currentIds = new HashSet<>();
        for (Enchantment enchantment : current) currentIds.add(enchantment.effectId);
        for (int i = 0; i < old.length; i++) {
            if (old[i] == current[i].effectId || currentIds.contains(old[i])) continue;
            // A permanent item-load rule cannot distinguish a historical GTSR enchantment from a
            // currently registered enchantment sharing that number, even on our own weapons.
            if (hasCurrentOwner(old[i])) continue;
            known.put(old[i], current[i]);
        }
        if (known.isEmpty()) return;
        for (WeaponKind kind : WeaponKind.values()) {
            if (kind == WeaponKind.CONTAINMENT) continue; // No previous item with these numeric enchantments.
            String name = registryName(kind);
            ItemStackReplacementManager
                .addTransformationHandler(name, (original, stack) -> transformLegacy(original, stack, kind, known));
        }
    }

    private static boolean hasCurrentOwner(int id) {
        return id >= 0 && id < Enchantment.enchantmentsList.length && Enchantment.enchantmentsList[id] != null;
    }

    private static String registryName(WeaponKind kind) {
        switch (kind) {
            case LM12:
                return "gtsr:PortableLM12";
            case T20:
                return "gtsr:PortableT20";
            case QLZ04:
                return "gtsr:PortableQLZ04";
            case SINGULARITY:
                return "gtsr:PortableSingularity";
            case CONTAINMENT:
                return "gtsr:PortableContainment";
            default:
                throw new IllegalArgumentException("Unknown portable weapon");
        }
    }

    /** Official Postea item-load callback; only proved old IDs on our exact weapon registry names. */
    static boolean transformLegacy(String original, NBTTagCompound stack, WeaponKind kind,
        Map<Integer, Enchantment> known) {
        if (!registryName(kind).equals(original) || !stack.hasKey("tag", 10)) return false;
        NBTTagCompound tag = stack.getCompoundTag("tag");
        if (!tag.hasKey("ench", 9)) return false;
        NBTTagList ench = tag.getTagList("ench", 10);
        boolean changed = false;
        for (int i = 0; i < ench.tagCount(); i++) {
            NBTTagCompound entry = ench.getCompoundTagAt(i);
            if (!entry.hasKey("id", 2) || !entry.hasKey("lvl", 2)) continue;
            int old = entry.getShort("id");
            // Providers may register after our GT preload callback. Recheck the one exact slot on
            // every Postea invocation; never turn a later Tofu/other-mod enchantment into our old one.
            if (hasCurrentOwner(old)) continue;
            Enchantment target = known.get(old);
            if (target == null || !(target == FirearmEnchantments.economy
                || (target instanceof WeaponEnchantments ? kind == WeaponKind.SINGULARITY
                    : kind != WeaponKind.SINGULARITY)))
                continue;
            entry.setShort("id", (short) target.effectId);
            changed = true;
        }
        return changed;
    }

    @Override
    public int getMaxLevel() {
        return 5;
    }

    @Override
    public int getMinEnchantability(int level) {
        return 8 + level * 8;
    }

    @Override
    public int getMaxEnchantability(int level) {
        return getMinEnchantability(level) + 20;
    }

    @Override
    public boolean canApply(ItemStack s) {
        WeaponKind kind = PortableWeapons.kind(s);
        if (kind == WeaponKind.CONTAINMENT) return category >= 5 && category <= 7;
        return kind == WeaponKind.SINGULARITY;
    }

    @Override
    public boolean canApplyAtEnchantingTable(ItemStack s) {
        return canApply(s);
    }

    public static int level(ItemStack s, WeaponEnchantments e) {
        return FirearmEnchantments.level(s, e);
    }

    public static float damage(WeaponKind k, ItemStack s) {
        return damage(k, WeaponMode.STANDARD, s);
    }

    public static float damage(WeaponKind k, int mode, ItemStack s) {
        return FirearmEnchantments.damage(s, WeaponMode.damage(k, mode));
    }

    public static float penetration(WeaponKind k, ItemStack s) {
        return FirearmEnchantments.penetration(s, k.armorPenetration);
    }
}
