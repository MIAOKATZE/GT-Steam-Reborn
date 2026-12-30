// SPDX-License-Identifier: LicenseRef-MIAOKATZE-BSD-3-Clause-Additional-Terms
// See LICENSE in the project root for all seven terms.

package com.miaokatze.gtsr.common.weapons;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.construct;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.nested;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Random;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.CompressedStreamTools;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonParser;
import com.miaokatze.gtsr.BaseSparseWorld;
import com.miaokatze.gtsr.client.weapons.WeaponTooltip;
import com.miaokatze.miaokatzecore.api.firearm.Trigger;
import com.miaokatze.miaokatzecore.api.tooltip.component.NativeTooltipPage;
import com.miaokatze.miaokatzecore.api.tooltip.component.TooltipTable;

import cpw.mods.fml.common.registry.FMLControlledNamespacedRegistry;

class WeaponAmmoTest {

    private static final Item[] GUNS = new Item[WeaponKind.values().length];
    private static final Item[] MIMIC = new Item[WeaponKind.values().length];
    private static Item[] oldAmmo;
    private static Object oldCatalog;

    @BeforeAll
    static void catalog() throws Exception {
        oldAmmo = PortableWeapons.ammo.clone();
        oldCatalog = get(PortableWeapons.class, "catalog");
        for (WeaponKind kind : WeaponKind.values()) {
            GUNS[kind.id] = new Item();
            if (kind == WeaponKind.SINGULARITY) continue;
            PortableWeapons.ammo[kind.id] = ammo(kind, false);
            if (kind != WeaponKind.CONTAINMENT) MIMIC[kind.id] = ammo(kind, true);
        }
        set(
            PortableWeapons.class,
            "catalog",
            PortableWeapons.buildCatalog(GUNS, PortableWeapons.ammo, MIMIC, new Item(), new Item()));
    }

    // Avoid loading GT's creative tab while keeping real Forge item delegates and stack copy semantics.
    private static Item ammo(WeaponKind kind, boolean mimic) throws Exception {
        PortableWeapons.AmmoItem item = allocate(PortableWeapons.AmmoItem.class);
        set(item, "kind", kind);
        set(item, "mimic", mimic);
        set(
            Item.class,
            item,
            "delegate",
            ((FMLControlledNamespacedRegistry) Item.itemRegistry).getDelegate(item, Item.class));
        return item;
    }

    @Test
    void nativeWeaponTablesFollowEveryModeWithoutMutatingTheHoveredStack() throws Exception {
        for (String locale : new String[] { "zh_CN", "en_US" }) {
            int bindings = 0;
            String path = "/assets/gtsr/tooltip/" + locale + ".json";
            try (var input = new InputStreamReader(getClass().getResourceAsStream(path), StandardCharsets.UTF_8)) {
                var items = new JsonParser().parse(input)
                    .getAsJsonObject()
                    .getAsJsonArray("items");
                for (var raw : items) {
                    var entry = raw.getAsJsonObject();
                    String id = entry.get("id")
                        .getAsString();
                    if (!id.startsWith("weapon.")) continue;
                    WeaponKind kind = WeaponKind.valueOf(
                        id.substring(7)
                            .toUpperCase(java.util.Locale.ROOT));
                    for (var tier : entry.getAsJsonObject("tiers")
                        .entrySet()) {
                        for (var block : tier.getValue()
                            .getAsJsonArray()) {
                            var b = block.getAsJsonObject();
                            String type = b.get("type")
                                .getAsString();
                            if (!type.equals("dynamic") && !type.equals("damage")) continue;
                            bindings++;
                            for (int mode = 0; mode < WeaponMode.count(kind); mode++) checkReadout(
                                kind,
                                mode,
                                tier.getKey()
                                    .equals("detail"),
                                b);
                        }
                    }
                }
            }
            assertEquals(19, bindings);
        }
    }

    private static void checkReadout(WeaponKind kind, int mode, boolean detail, com.google.gson.JsonObject block)
        throws Exception {
        ItemStack gun = new ItemStack(GUNS[kind.id]);
        if (mode > 0) WeaponController.data(gun)
            .setInteger("mode", mode);
        var before = gun.hasTagCompound() ? gun.getTagCompound()
            .copy() : null;
        if (block.has("mimic")) {
            String label = WeaponTooltip.header(block, gun);
            assertTrue(label.contains("[item:gtsr:Ammo"));
            assertFalse(label.contains("$s"));
            assertEquals(before, gun.getTagCompound());
            WeaponController.data(gun)
                .setInteger("ammoType", 1);
            assertTrue(
                WeaponTooltip.header(block, gun)
                    .contains("[item:gtsr:MimicAmmo"));
            return;
        }
        var page = NativeTooltipPage.forItem(null);
        WeaponTooltip.append(page, block, gun);
        assertEquals(before, gun.getTagCompound());
        List<?> components = (List<?>) get(page, "blocks");
        Object last = components.get(components.size() - 1);
        var rows = ((TooltipTable) last).rows();
        if (kind != WeaponKind.SINGULARITY) assertTrue(
            rows.get(mode)
                .get(0)
                .startsWith("§b"));
        switch (kind) {
            case LM12, T20, QLZ04 -> {
                String[] rates = switch (kind) {
                    case LM12 -> new String[] { "20", "10" };
                    case T20 -> new String[] { "2.5", "2.5" };
                    default -> new String[] { "5", "1.67", "1.67" };
                };
                assertEquals(rates.length, rows.size());
                for (int i = 0; i < rates.length; i++) {
                    assertEquals(
                        rates[i],
                        rows.get(i)
                            .get(2));
                    assertEquals(
                        Integer.toString((int) kind.armorPenetration),
                        rows.get(i)
                            .get(3));
                }
                if (kind == WeaponKind.QLZ04) {
                    assertEquals(
                        "4 × 30",
                        rows.get(1)
                            .get(1));
                    assertEquals(
                        "6",
                        rows.get(0)
                            .get(4));
                    assertEquals(
                        "8",
                        rows.get(1)
                            .get(4));
                    assertEquals(
                        "8",
                        rows.get(2)
                            .get(4));
                    if (detail) assertEquals(
                        "—",
                        rows.get(1)
                            .get(5));
                }
                if (kind == WeaponKind.T20 && detail) {
                    assertEquals(
                        "1",
                        rows.get(0)
                            .get(4));
                    assertEquals(
                        "3",
                        rows.get(1)
                            .get(4));
                }
            }
            case SINGULARITY -> {
                boolean unstable = mode == WeaponMode.ALTERNATE;
                String expected = detail ? (unstable ? "200 + 60" : "100 + 30") : (unstable ? "260" : "130");
                assertEquals(
                    expected,
                    rows.get(1)
                        .get(
                            rows.get(1)
                                .size() - 1));
            }
            case CONTAINMENT -> {
                assertEquals(
                    "180",
                    rows.get(0)
                        .get(1));
                assertEquals(
                    "480",
                    rows.get(1)
                        .get(1));
                if (detail) {
                    assertEquals(
                        "45",
                        rows.get(0)
                            .get(2));
                    assertEquals(
                        "96",
                        rows.get(1)
                            .get(2));
                }
            }
        }
    }

    @AfterAll
    static void restore() throws Exception {
        System.arraycopy(oldAmmo, 0, PortableWeapons.ammo, 0, oldAmmo.length);
        set(PortableWeapons.class, "catalog", oldCatalog);
    }

    @Test
    void beltFollowsPackAcrossSlotMovesAndFreshStackObjectsUntilExplicitReload() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            ItemStack a = new ItemStack(PortableWeapons.ammo[kind.id]);
            ItemStack b = new ItemStack(a.getItem());
            ItemStack mimic = new ItemStack(MIMIC[kind.id]);
            WeaponController.ReloadSource reload = new WeaponController.ReloadSource(kind, a);
            assertTrue(WeaponController.debit(a, 13));
            NBTTagCompound state = new NBTTagCompound();
            state.setString(
                "loadedPack",
                WeaponController.data(a)
                    .getString("id"));
            String id = state.getString("loadedPack");
            ItemStack[] inventory = { b, null, mimic, a.copy() };
            assertSame(inventory[3], reload.resolve(inventory, kind, 0));
            assertSame(inventory[3], WeaponController.findPack(inventory, kind, 0, id));
            assertSame(b, WeaponController.firstReserve(inventory, kind, 0, id));
            Snapshot snapshot = new Snapshot();
            WeaponController.inventoryState(snapshot, inventory, kind, (NBTTagCompound) state.copy());
            assertEquals(kind.capacity - 13, snapshot.magazine);
            assertEquals(kind.capacity, snapshot.reserve - snapshot.magazine);
            assertTrue(snapshot.alternateAmmo);
            assertFalse(b.hasTagCompound());
            assertFalse(mimic.hasTagCompound());

            WeaponController.ReloadSource next = new WeaponController.ReloadSource(kind, b);
            inventory[0] = null;
            assertNull(next.resolve(inventory, kind, 0));
            assertNull(WeaponController.firstReserve(inventory, kind, 0, id));
            inventory[1] = b.copy();
            assertSame(inventory[1], next.resolve(inventory, kind, 0));
            inventory[3] = null;
            assertNull(WeaponController.findPack(inventory, kind, 0, id));
            assertNull(reload.resolve(inventory, kind, 0));
            assertTrue(WeaponController.debit(mimic, kind.capacity));
            snapshot = new Snapshot();
            WeaponController.inventoryState(snapshot, inventory, kind, state);
            assertEquals(0, snapshot.magazine);
            assertEquals(kind.capacity, snapshot.reserve);
            assertFalse(snapshot.alternateAmmo);
        }
    }

    /** Keep the cadence closed so we can exercise the live motor without spawning projectiles. */
    @Test
    void lm12HasNoHiddenOverspeedOrUnpoweredHold() throws Exception {
        WeaponController controller = new WeaponController();
        Class<?> session = nested(WeaponController.class, "Session");
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        player.inventory = new InventoryPlayer(player);
        player.worldObj = allocate(BaseSparseWorld.class);
        set(player.worldObj, "worldInfo", new net.minecraft.world.storage.WorldInfo(new NBTTagCompound()));
        for (int mode : new int[] { WeaponMode.STANDARD, WeaponMode.ALTERNATE }) {
            Object state = construct(session, new Class<?>[] {});
            ItemStack gun = new ItemStack(GUNS[WeaponKind.LM12.id]);
            ItemStack belt = new ItemStack(PortableWeapons.ammo[WeaponKind.LM12.id]);
            player.inventory.mainInventory[0] = gun;
            player.inventory.mainInventory[1] = belt;
            set(state, "player", player);
            set(state, "gun", gun);
            Trigger trigger = (Trigger) get(state, "trigger");
            NBTTagCompound n = WeaponController.data(gun);
            n.setInteger("mode", mode);
            n.setLong("nextShot", 1000);
            n.setString("loadedPack", "linked");
            WeaponController.data(belt)
                .setString("id", "linked");
            int limit = mode == WeaponMode.ALTERNATE ? 60 : 120;
            trigger.press(0, true);
            for (int t = 1; t <= 100; t++) {
                invoke(controller, "update", new Class<?>[] { session }, state);
                assertEquals(Math.min(2 * t, limit), get(state, "spin"));
            }
            trigger.release(1000);
            invoke(controller, "update", new Class<?>[] { session }, state);
            assertEquals(limit - 8, get(state, "spin"));
            trigger.press(101, true);
            invoke(controller, "update", new Class<?>[] { session }, state);
            assertEquals(limit - 6, get(state, "spin"));
            assertEquals(0, belt.getItemDamage());
            player.inventory.mainInventory[1] = null;
            for (int t = 1; t <= 25; t++) {
                invoke(controller, "update", new Class<?>[] { session }, state);
                assertEquals(Math.max(0, limit - 6 - 8 * t), get(state, "spin"));
                assertEquals(0, get(state, "reload"));
            }
            assertTrue(trigger.held());
            player.inventory.mainInventory[5] = belt;
            invoke(controller, "update", new Class<?>[] { session }, state);
            assertEquals(2, get(state, "spin"));
            n.setBoolean("hot", true);
            invoke(controller, "update", new Class<?>[] { session }, state);
            assertEquals(mode == WeaponMode.ALTERNATE ? 4 : 0, get(state, "spin"));
            player.inventory.mainInventory[5] = null;
        }
    }

    @Test
    void copiedBeltIdCannotMakeTheDisplayAndTheDebitChooseDifferentStacks() {
        for (WeaponKind kind : new WeaponKind[] { WeaponKind.LM12, WeaponKind.T20 }) {
            ItemStack a = new ItemStack(PortableWeapons.ammo[kind.id]);
            WeaponController.ReloadSource source = new WeaponController.ReloadSource(kind, a);
            ItemStack copy = a.copy();
            assertTrue(WeaponController.debit(copy, 13));
            String id = WeaponController.data(a)
                .getString("id");
            NBTTagCompound gun = new NBTTagCompound();
            gun.setString("loadedPack", id);
            for (ItemStack[] inventory : new ItemStack[][] { { a, copy }, { copy, a } }) {
                assertNull(source.resolve(inventory, kind, 0));
                assertNull(WeaponController.findPack(inventory, kind, 0, id));
                assertNull(WeaponController.firstReserve(inventory, kind, 0, id));
                Snapshot snap = new Snapshot();
                WeaponController.inventoryState(snap, inventory, kind, gun);
                assertEquals(0, snap.magazine);
                assertEquals(2 * kind.capacity - 13, snap.reserve);
                inventory[0] = null;
                assertSame(inventory[1], source.resolve(inventory, kind, 0));
                snap = new Snapshot();
                WeaponController.inventoryState(snap, inventory, kind, gun);
                assertEquals(WeaponController.remaining(inventory[1]), snap.magazine);
            }
        }
    }

    @Test
    void drumAndBoxChargeOnlyAcceptedPaidRoundsEvenAcrossMultipleSources() {
        for (int mode = 0; mode < WeaponMode.count(WeaponKind.QLZ04); mode++) {
            for (int level = 0; level <= 5; level++) {
                WeaponKind kind = WeaponKind.QLZ04;
                int capacity = WeaponMode.capacity(kind, mode);
                for (int left = 1; left < capacity; left++) {
                    NBTTagCompound state = new NBTTagCompound();
                    state.setInteger("mode", mode);
                    ItemStack a = new ItemStack(PortableWeapons.ammo[kind.id], 1, kind.capacity - left);
                    ItemStack b = new ItemStack(a.getItem());
                    Random rolls = new Random(left), expected = new Random(left);
                    int paid = 0;
                    for (int i = 0; i < capacity; i++) if (expected.nextFloat() >= .1f * level) paid++;
                    assertTrue(WeaponController.loadMagazine(state, kind, a, level, rolls));
                    assertEquals(left, state.getInteger("magazine"));
                    state = (NBTTagCompound) state.copy();
                    assertTrue(WeaponController.loadMagazine(state, kind, b, level, rolls));
                    assertFalse(WeaponController.loadMagazine(state, kind, b, level, rolls));
                    assertEquals(capacity, state.getInteger("magazine"));
                    assertEquals(paid, state.getInteger("paidMagazine"));
                    assertEquals(
                        left + kind.capacity,
                        paid + WeaponController.remaining(a) + WeaponController.remaining(b));
                    NBTTagList receipts = state.getTagList("magazinePayments", 10);
                    int total = 0;
                    for (int i = 0; i < receipts.tagCount(); i++) total += receipts.getCompoundTagAt(i)
                        .getInteger("paid");
                    assertEquals(paid, total);
                }
            }
        }
    }

    private static Object sessionWith(ItemStack gun, ItemStack... packs) throws Exception {
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        player.inventory = new InventoryPlayer(player);
        System.arraycopy(packs, 0, player.inventory.mainInventory, 0, packs.length);
        Class<?> session = Class.forName(WeaponController.class.getName() + "$Session");
        Object state = allocate(session);
        set(state, "gun", gun);
        set(state, "player", player);
        return state;
    }

    private static boolean refund(ItemStack gun, ItemStack... packs) throws Exception {
        Object state = sessionWith(gun, packs);
        Class<?> session = state.getClass();
        return (boolean) invoke(
            new WeaponController(),
            "refundMagazine",
            new Class<?>[] { session, WeaponKind.class, int.class },
            state,
            WeaponKind.QLZ04,
            0);
    }

    @Test
    void oldFeedsReturnOnlySurplusPaidRoundsOnce() throws Exception {
        WeaponKind kind = WeaponKind.QLZ04;
        for (int mode = 0; mode < WeaponMode.count(kind); mode++) {
            int capacity = mode == 0 ? 6 : 8;
            for (int paid = 0; paid <= 12; paid++) {
                ItemStack gun = new ItemStack(GUNS[kind.id]);
                NBTTagCompound n = WeaponController.data(gun);
                n.setInteger("mode", mode);
                n.setInteger("magazine", 12);
                n.setInteger("paidMagazine", paid);
                n.setInteger("loadedType", 0);
                ItemStack a = new ItemStack(PortableWeapons.ammo[kind.id], 1, 10);
                ItemStack b = new ItemStack(a.getItem(), 1, 20);
                NBTTagList receipts = new NBTTagList();
                for (ItemStack pack : new ItemStack[] { a, b }) {
                    String id = pack == a ? "A" : "B";
                    WeaponController.data(pack)
                        .setString("id", id);
                    int amount = pack == a ? Math.min(3, paid) : paid - 3;
                    if (amount <= 0) continue;
                    NBTTagCompound payment = new NBTTagCompound();
                    payment.setString("id", id);
                    payment.setInteger("paid", amount);
                    receipts.appendTag(payment);
                }
                n.setTag("magazinePayments", receipts);
                Object state = sessionWith(gun, b, a);
                for (int i = 0; i < 2; i++) {
                    invoke(new WeaponController(), "resizeLauncher", new Class<?>[] { state.getClass() }, state);
                    assertEquals(capacity, n.getInteger("magazine"));
                    assertEquals(Math.min(capacity, paid), n.getInteger("paidMagazine"));
                    assertEquals(Math.max(0, paid - capacity), 30 - a.getItemDamage() - b.getItemDamage());
                }
                assertTrue(refund(gun, b, a));
                assertEquals(10 - Math.min(3, paid), a.getItemDamage());
                assertEquals(20 - Math.max(0, paid - 3), b.getItemDamage());
            }
        }
    }

    @Test
    void missingMimicCannotSpawnAReplacementOrAcceptMoreRounds() throws Exception {
        WeaponKind kind = WeaponKind.QLZ04;
        ItemStack gun = new ItemStack(GUNS[kind.id]);
        NBTTagCompound n = WeaponController.data(gun);
        n.setInteger("magazine", 12);
        n.setInteger("paidMagazine", 12);
        n.setInteger("loadedType", 1);
        NBTTagList receipts = new NBTTagList();
        NBTTagCompound payment = new NBTTagCompound();
        payment.setInteger("paid", 12);
        payment.setString("id", "missing");
        receipts.appendTag(payment);
        n.setTag("magazinePayments", receipts);
        ItemStack spare = new ItemStack(MIMIC[kind.id]);
        Object state = sessionWith(gun, spare);
        invoke(new WeaponController(), "resizeLauncher", new Class<?>[] { state.getClass() }, state);
        assertFalse(WeaponController.loadMagazine(n, kind, spare, 0, new Random(1)));
        Snapshot snap = new Snapshot();
        WeaponController.inventoryState(snap, new ItemStack[] { spare }, kind, n);
        assertEquals(12, snap.magazine);
        assertEquals(12, n.getInteger("paidMagazine"));
        assertEquals(0, spare.getItemDamage());
    }

    @Test
    void v210PaymentsSurviveReconnectAndOnlyPaidRoundsReturnToTheirOwnPacks() throws Exception {
        ItemStack a = new ItemStack(PortableWeapons.ammo[WeaponKind.QLZ04.id], 1, 10);
        ItemStack b = new ItemStack(a.getItem(), 1, 20);
        WeaponController.data(a)
            .setString("id", "A");
        WeaponController.data(b)
            .setString("id", "B");
        ItemStack gun = new ItemStack(new Item());
        NBTTagCompound n = WeaponController.data(gun);
        n.setInteger("magazine", 8);
        n.setInteger("paidMagazine", 5);
        n.setString("returnPack", "B");
        NBTTagList payments = new NBTTagList();
        for (String id : new String[] { "A", "B" }) {
            NBTTagCompound entry = new NBTTagCompound();
            entry.setString("id", id);
            entry.setInteger("paid", id.equals("A") ? 3 : 2);
            payments.appendTag(entry);
        }
        n.setTag("magazinePayments", payments);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        CompressedStreamTools.writeCompressed(gun.getTagCompound(), bytes);
        gun.setTagCompound(CompressedStreamTools.readCompressed(new ByteArrayInputStream(bytes.toByteArray())));
        assertTrue(refund(gun, b, a));
        assertTrue(refund(gun, a, b));
        assertEquals(7, a.getItemDamage());
        assertEquals(18, b.getItemDamage());
        assertEquals(
            0,
            WeaponController.data(gun)
                .getInteger("magazine"));
        assertFalse(
            WeaponController.data(gun)
                .hasKey("magazinePayments"));
    }

    @Test
    void aMissingReceiptIsOnlyValidForACompletelyFreeMagazine() throws Exception {
        ItemStack gun = new ItemStack(new Item());
        ItemStack pack = new ItemStack(PortableWeapons.ammo[WeaponKind.QLZ04.id], 1, 7);
        NBTTagCompound n = WeaponController.data(gun);
        n.setInteger("magazine", 7);
        n.setInteger("paidMagazine", 2);
        assertFalse(refund(gun, pack));
        assertEquals(7, n.getInteger("magazine"));
        assertFalse(n.hasKey("magazinePayments"));
        n.setInteger("paidMagazine", 0);
        assertTrue(refund(gun, pack));
        assertEquals(0, n.getInteger("magazine"));
        assertEquals(7, pack.getItemDamage());
        assertFalse(pack.hasTagCompound());
    }

    @Test
    void inconsistentSecondPaymentRejectsTheWholeRefundAndAnyTopUp() throws Exception {
        WeaponKind kind = WeaponKind.QLZ04;
        for (int amount : new int[] { -1, 0, 1, 3, Integer.MAX_VALUE }) {
            ItemStack gun = new ItemStack(new Item());
            NBTTagCompound n = WeaponController.data(gun);
            ItemStack a = new ItemStack(PortableWeapons.ammo[kind.id], 1, kind.capacity - 3);
            ItemStack b = new ItemStack(a.getItem(), 1, kind.capacity - 2);
            ItemStack spare = new ItemStack(a.getItem());
            assertTrue(WeaponController.loadMagazine(n, kind, a, 0, new Random(1)));
            assertTrue(WeaponController.loadMagazine(n, kind, b, 0, new Random(2)));
            n.getTagList("magazinePayments", 10)
                .getCompoundTagAt(1)
                .setInteger("paid", amount);
            NBTTagCompound before = (NBTTagCompound) n.copy();
            assertFalse(WeaponController.loadMagazine(n, kind, spare, 0, new Random(3)));
            assertFalse(refund(gun, b, a));
            assertEquals(before, n);
            assertEquals(kind.capacity, a.getItemDamage());
            assertEquals(kind.capacity, b.getItemDamage());
            assertEquals(0, spare.getItemDamage());
            assertFalse(spare.hasTagCompound());
        }
    }

    @Test
    void looseRoundsRemainStackableAndContainmentKeepsItsSixSecondWindow() {
        ItemStack round = new ItemStack(new Item(), 3);
        NBTTagCompound state = new NBTTagCompound();
        Random noRolls = new Random(1) {

            @Override
            public float nextFloat() {
                throw new AssertionError("Legacy economy must not roll for a 1017 core");
            }
        };
        assertTrue(WeaponController.loadMagazine(state, WeaponKind.SINGULARITY, round, 5, noRolls));
        assertFalse(WeaponController.loadMagazine(state, WeaponKind.SINGULARITY, round, 5, noRolls));
        assertEquals(2, round.stackSize);
        assertEquals(1, state.getInteger("paidMagazine"));
        assertFalse(round.hasTagCompound());

        ItemStack cell = new ItemStack(PortableWeapons.ammo[WeaponKind.CONTAINMENT.id], 3);
        assertTrue(WeaponController.debit(cell, 1));
        assertEquals(2, cell.stackSize);
        assertEquals(0, cell.getItemDamage());
        ItemStack gun = new ItemStack(new Item());
        WeaponController.data(gun)
            .setLong("beamStart", 1000);
        for (int elapsed = 0; elapsed <= 120; elapsed++) {
            assertEquals(120 - elapsed, WeaponController.beamRemaining(gun.copy(), 1000 + elapsed));
        }
    }
}
