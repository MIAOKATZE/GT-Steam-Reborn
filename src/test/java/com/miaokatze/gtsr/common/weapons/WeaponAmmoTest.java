// SPDX-License-Identifier: AGPL-3.0-only
// Additional terms: see AGPL-ADDITIONAL-TERMS.md in the project root.

package com.miaokatze.gtsr.common.weapons;

import static com.miaokatze.gtsr.ContractSupport.allocate;
import static com.miaokatze.gtsr.ContractSupport.get;
import static com.miaokatze.gtsr.ContractSupport.invoke;
import static com.miaokatze.gtsr.ContractSupport.set;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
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

import cpw.mods.fml.common.registry.FMLControlledNamespacedRegistry;

class WeaponAmmoTest {

    private static final Item[] MIMIC = new Item[WeaponKind.values().length];
    private static Item[] oldAmmo;
    private static Object oldCatalog;

    @BeforeAll
    static void catalog() throws Exception {
        oldAmmo = PortableWeapons.ammo.clone();
        oldCatalog = get(PortableWeapons.class, "catalog");
        Item[] guns = new Item[oldAmmo.length];
        for (WeaponKind kind : WeaponKind.values()) {
            guns[kind.id] = new Item();
            if (kind == WeaponKind.SINGULARITY) continue;
            PortableWeapons.ammo[kind.id] = ammo(kind, false);
            if (kind != WeaponKind.CONTAINMENT) MIMIC[kind.id] = ammo(kind, true);
        }
        set(
            PortableWeapons.class,
            "catalog",
            PortableWeapons.buildCatalog(guns, PortableWeapons.ammo, MIMIC, new Item(), new Item()));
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

    private static boolean refund(ItemStack gun, ItemStack... packs) throws Exception {
        EntityPlayerMP player = allocate(EntityPlayerMP.class);
        player.inventory = new InventoryPlayer(player);
        System.arraycopy(packs, 0, player.inventory.mainInventory, 0, packs.length);
        Class<?> session = Class.forName(WeaponController.class.getName() + "$Session");
        Object state = allocate(session);
        set(state, "gun", gun);
        set(state, "player", player);
        return (boolean) invoke(
            new WeaponController(),
            "refundMagazine",
            new Class<?>[] { session, WeaponKind.class, int.class },
            state,
            WeaponKind.QLZ04,
            0);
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
        assertTrue(WeaponController.loadMagazine(state, WeaponKind.SINGULARITY, round, 0, new Random(1)));
        assertFalse(WeaponController.loadMagazine(state, WeaponKind.SINGULARITY, round, 0, new Random(2)));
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
