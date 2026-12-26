// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.client.tooltip;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.IReloadableResourceManager;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ResourceLocation;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.miaokatze.gtsr.client.weapons.WeaponKeys;
import com.miaokatze.gtsr.client.weapons.WeaponTooltip;
import com.miaokatze.gtsr.common.api.enums.ControllerRevision;
import com.miaokatze.gtsr.common.api.enums.GTSRItemList;
import com.miaokatze.gtsr.common.items.SpacetimeAnchorBeacon;
import com.miaokatze.gtsr.common.weapons.PortableWeapons;
import com.miaokatze.gtsr.main.GTSteamReborn;
import com.miaokatze.miaokatzecore.api.tooltip.MachineTooltipPages;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipCatalog;

import cpw.mods.fml.common.registry.GameRegistry;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;

/** Resolve Core pages by registered item and metadata. Resource reload publishes a complete new index. */
public final class GTSRReviewedPages {

    private static final int DAMAGE_IS_STATE = -1;
    private static final Pattern MACHINE_ICON = Pattern.compile("\\[item:gregtech:gt\\.blockmachines@(\\d+)\\|");
    private static volatile Map<Item, Map<Integer, Entry>> owners = Collections.emptyMap();
    private static volatile String locale;
    private static boolean watching;

    private GTSRReviewedPages() {}

    public static void initialize() {
        if (watching) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!watching && mc.getResourceManager() instanceof IReloadableResourceManager manager) {
            watching = true;
            manager.registerReloadListener(ignored -> { locale = null; });
        }
        watching = true;
        reload(mc);
        owners.forEach(
            (item, forms) -> forms.forEach(
                (damage, entry) -> {
                    if (entry.machine) MachineTooltipPages.register(item, damage, GTSRReviewedPages::machinePage);
                }));
    }

    private static Entry lookup(ItemStack stack, boolean machine) {
        if (stack == null || !watching) return null;
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.gameSettings.language.equals(locale)) reload(mc);
        Map<Integer, Entry> forms = owners.get(stack.getItem());
        if (forms == null) return null;
        Entry entry = forms.get(stack.getItemDamage());
        if (entry == null) entry = forms.get(DAMAGE_IS_STATE);
        return entry != null && entry.machine == machine ? entry : null;
    }

    static NativeTooltipPage machinePage(ItemStack stack, IMetaTileEntity meta) {
        Entry entry = lookup(stack, true);
        if (entry == null) throw new IllegalStateException("Missing registered page " + stack.getItemDamage());
        return entry.page(stack, meta);
    }

    static boolean appendItem(ItemStack stack, List<String> lines) {
        Entry entry = lookup(stack, false);
        return entry != null && entry.page(stack, null)
            .appendTo(stack, lines);
    }

    private static synchronized void reload(Minecraft mc) {
        String language = mc.gameSettings.language;
        if (language.equals(locale)) return;
        // Only the packaged index can claim a registry identity. Packs may localize a page by ID.
        Map<Item, Map<Integer, Entry>> index = new IdentityHashMap<>();
        Map<String, JsonObject> localized = new HashMap<>();
        String path = "tooltip/" + language + ".json";
        if (!"zh_CN".equalsIgnoreCase(language)) {
            try (java.io.InputStream in = GTSRReviewedPages.class
                .getResourceAsStream("/assets/gtsr/tooltip/en_US.json")) {
                if (in != null) readTranslations(new InputStreamReader(in, StandardCharsets.UTF_8), localized);
            } catch (IOException e) {
                throw new IllegalStateException("Cannot read English components", e);
            }
        }
        try (Reader reader = new InputStreamReader(
            mc.getResourceManager()
                .getResource(new ResourceLocation("gtsr", path))
                .getInputStream(),
            StandardCharsets.UTF_8)) {
            readTranslations(reader, localized);
        } catch (IOException | RuntimeException invalidPack) {
            if (!(invalidPack instanceof FileNotFoundException))
                GTSteamReborn.LOG.warn("Invalid tooltip resource " + path, invalidPack);
        }
        try (java.io.InputStream in = GTSRReviewedPages.class.getResourceAsStream("/assets/gtsr/tooltip/zh_CN.json")) {
            load(new InputStreamReader(java.util.Objects.requireNonNull(in), StandardCharsets.UTF_8), index, localized);
        } catch (IOException e) {
            throw new IllegalStateException("Missing GTSR component catalog", e);
        }
        owners = index;
        locale = language;
    }

    private static void readTranslations(Reader reader, Map<String, JsonObject> localized) {
        for (JsonElement raw : new JsonParser().parse(reader)
            .getAsJsonObject()
            .getAsJsonArray("items")) {
            JsonObject item = raw.getAsJsonObject();
            JsonObject tiers = item.getAsJsonObject("tiers");
            if (tiers != null && tiers.has("common")
                && tiers.getAsJsonArray("common")
                    .size() > 0)
                localized.put(
                    item.get("id")
                        .getAsString(),
                    tiers);
        }
    }

    private static void load(Reader reader, Map<Item, Map<Integer, Entry>> index,
        Map<String, JsonObject> localizedPages) {
        JsonObject doc = new JsonParser().parse(reader)
            .getAsJsonObject();
        JsonObject icons = doc.getAsJsonObject("machineIcons");
        for (JsonElement item : doc.getAsJsonArray("items")) {
            try {
                JsonObject o = item.getAsJsonObject(), owner = o.getAsJsonObject("owner");
                boolean machine = owner.has("machine");
                Item target;
                int damage;
                if (machine) {
                    GTSRItemList registration = GTSRItemList.valueOf(
                        owner.get("machine")
                            .getAsString());
                    if (!registration.hasBeenSet()) continue;
                    target = registration.getItem();
                    damage = registration.getMeta();
                } else {
                    String name = owner.get("item")
                        .getAsString();
                    if (!name.startsWith("gtsr:")) throw new IllegalArgumentException("Foreign page: " + name);
                    target = GameRegistry.findItem("gtsr", name.substring(5));
                    if (target == null) continue; // Optional registry content may be disabled.
                    damage = owner.has("meta") ? owner.get("meta")
                        .getAsInt() : DAMAGE_IS_STATE;
                    if (damage < 0
                        && !(target instanceof PortableWeapons.AmmoItem || target instanceof SpacetimeAnchorBeacon))
                        throw new IllegalArgumentException("Unexpected wildcard: " + name);
                }
                if (target == null) continue;
                String id = o.get("id")
                    .getAsString();
                JsonObject tiers = localizedPages.getOrDefault(id, o.getAsJsonObject("tiers"));
                // Default catalog coordinates describe the example instance; icon stacks use this installation's IDs.
                String json = tiers.toString();
                Matcher matcher = MACHINE_ICON.matcher(json);
                StringBuffer resolved = new StringBuffer();
                while (matcher.find()) {
                    if (icons == null) continue;
                    JsonElement alias = icons.get(matcher.group(1));
                    if (alias == null) continue;
                    GTSRItemList registration = GTSRItemList.valueOf(alias.getAsString());
                    if (!registration.hasBeenSet()) continue;
                    matcher
                        .appendReplacement(resolved, "[item:gregtech:gt.blockmachines@" + registration.getMeta() + "|");
                }
                matcher.appendTail(resolved);
                JsonObject localized = new JsonParser().parse(resolved.toString())
                    .getAsJsonObject();
                Map<Integer, Entry> entries = index.computeIfAbsent(target, ignored -> new HashMap<>());
                if (entries.putIfAbsent(damage, new Entry(machine, id, localized)) != null)
                    throw new IllegalArgumentException("Duplicate reviewed item " + o.get("id"));
                ControllerRevision revision = machine ? ControllerRevision.byMeta(damage) : null;
                if (revision != null && revision.newId() == damage
                    && entries.putIfAbsent(revision.oldId(), new Entry(true, id, localized)) != null) {
                    throw new IllegalArgumentException("Duplicate legacy reviewed item " + o.get("id"));
                }
            } catch (RuntimeException malformed) {
                throw new IllegalStateException(
                    "Invalid GTSR component " + item.getAsJsonObject()
                        .get("id"),
                    malformed);
            }
        }
    }

    private static final class Entry {

        final String id;
        final boolean machine;
        final JsonObject tiers;
        final List<String> labels = new java.util.ArrayList<>();
        final Map<NativeTooltipPage.Tier, Integer> selected = new EnumMap<>(NativeTooltipPage.Tier.class);
        final Map<NativeTooltipPage.Tier, NativeTooltipPage> fixed = new EnumMap<>(NativeTooltipPage.Tier.class);

        Entry(boolean machine, String id, JsonObject tiers) {
            this.id = id;
            this.machine = machine;
            this.tiers = tiers;
            for (JsonElement element : tiers.getAsJsonArray("common")) {
                JsonObject block = element.getAsJsonObject();
                if (block.has("variant")) labels.add(
                    block.get("title")
                        .getAsString());
            }
        }

        synchronized NativeTooltipPage page(ItemStack stack, IMetaTileEntity meta) {
            NativeTooltipPage page = TooltipCatalog.begin(stack, tiers);
            if ("machine.CriticalSolar".equals(id)) return GTSRSolarBoilerTooltip.page(page, tiers);
            NativeTooltipPage.Tier tier = page.tier();
            int variant = labels.isEmpty() ? 0 : page.variant(id, labels.size());
            if (fixed.containsKey(tier) && selected.getOrDefault(tier, 0) == variant) return fixed.get(tier);
            GTSRTooltipHandler.addTransitionWarning(page, meta);
            final boolean[] cache = { !(stack.getItem() instanceof PortableWeapons.AmmoItem
                || stack.getItem() instanceof SpacetimeAnchorBeacon) };
            TooltipCatalog.render(page, tiers, (block, out) -> {
                switch (block.get("type")
                    .getAsString()) {
                    case "curve" -> {
                        if (!block.has("variant")) out.block(GTSRReviewedCurve.chart(block));
                        else if (block.get("variant")
                            .getAsInt() == variant) out.chart(id, labels, GTSRReviewedCurve.chart(block));
                    }
                    case "line" -> {
                        out.input(
                            WeaponKeys.tooltip(
                                block.get("text")
                                    .getAsString()));
                        cache[0] = false;
                    }
                    case "dynamic" -> {
                        String binding = block.get("binding")
                            .getAsString();
                        if ("credit".equals(binding))
                            out.line(com.miaokatze.gtsr.common.util.GTSRUtils.getAddedByLine());
                        else if (binding.startsWith("weapon.")) WeaponTooltip.append(out, block, stack);
                        else GTSRMegaTurbineTooltip.bind(binding, out);
                        cache[0] = false;
                    }
                    case "binding", "ammo", "damage", "charge", "anchor", "profiles" -> {
                        GTSRReviewedState.append(out, block, stack, meta);
                        cache[0] = false;
                    }
                    default -> throw new IllegalArgumentException("Unknown binding for " + id + ": " + block);
                }
            });
            if (cache[0]) {
                fixed.put(tier, page);
                if (!labels.isEmpty()) selected.put(tier, variant);
            }
            return page;
        }
    }
}
