package com.miaokatze.gtsr.common.critical;

import net.minecraft.nbt.NBTTagCompound;

/** Real NBT and synthetic confirmed receipts, no claim of real hatch or cross-save atomicity. */
public final class CriticalStellarContract {
    private static int checks;
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
        checks++;
    }
    private static final class Port implements CriticalStellarRuntime.PowerPort {
        long available = Long.MAX_VALUE, spent, fuel = Long.MAX_VALUE, burned, plasma, refunded;
        long refundCapacity = Long.MAX_VALUE, outputCapacity = Long.MAX_VALUE;
        boolean uncertain, fuelUncertain, outputThrows, wrongDebit, wrongOutput;
        int changes;
        String identity = "0:1:2:3";
        public long available() { return available; }
        public CriticalEnergyDebit debit(long requested) {
            long actual = Math.min(available, requested);
            spent += actual;
            return new CriticalEnergyDebit(wrongDebit ? requested + 1 : requested, actual, uncertain);
        }
        public long refund(long requested) {
            long actual = Math.min(refundCapacity, requested);
            refunded += actual;
            refundCapacity -= actual;
            return actual;
        }
        public boolean burnHelium3(long requested, java.util.function.LongConsumer confirmed) {
            long actual = Math.min(fuel, requested);
            burned += actual;
            fuel -= actual;
            confirmed.accept(actual);
            return !fuelUncertain;
        }
        public long emitHeliumPlasma(long requested) {
            if (outputThrows) throw new IllegalStateException("uncertain output");
            if (wrongOutput) return requested + 1;
            long actual = Math.min(outputCapacity, requested);
            plasma += actual;
            outputCapacity -= actual;
            return actual;
        }
        public String identity() { return identity; }
        public void changed() { changes++; }
    }
    private static void tick(NBTTagCompound n, Port p, long tick) {
        CriticalStellarRuntime.tick(n, p, "machine", tick, true, true, true, true, false);
    }
    private static void ignite(NBTTagCompound n, Port p, long start) {
        for (int i = 0; i < 400; i++) tick(n, p, start + i);
    }
    private static void stoppedReceipts() {
        NBTTagCompound n = new NBTTagCompound();
        Port p = new Port();
        p.available = 0;
        tick(n, p, 1);
        p.changes = 0;
        tick(n, p, 2);
        check(p.changes == 0, "No dirty write while waiting for any EU");
        p.available = 40;
        tick(n, p, 3);
        check(p.changes > 0 && n.getLong("ignitionPaid") == 40, "A stalled EU debit must reach the save");
        p.available = Long.MAX_VALUE;
        p.fuel = 0;
        p.changes = 0;
        tick(n, p, 4);
        check(p.changes > 0 && n.getInteger("ignitionProgress") == 0, "A complete EU payment survives missing fuel");
        p.changes = 0;
        p.fuel = 3;
        tick(n, p, 5);
        check(p.changes > 0 && n.getLong("ignitionHelium3Paid") == 3, "Partial fuel has its own checkpoint");
        p.changes = 0;
        tick(n, p, 6);
        check(p.changes > 0 && p.plasma == 1 && n.getLong("pendingPlasmaL") == 0, "Delivery clears saved plasma");
        n = (NBTTagCompound)n.copy();
        tick(n, p, 7);
        check(p.plasma == 1, "Reload during shortage cannot re-emit paid plasma");
        CriticalStellarRuntime.shutdown(n,p);
        p.changes = 0;
        CriticalStellarRuntime.tick(n,p,"machine",8,true,true,false,true,false);
        check(p.changes == 0, "Idle disabled star does not repeatedly dirty the chunk");
        n = new NBTTagCompound();
        p = new Port();
        ignite(n, p, 1);
        tick(n,p,401);
        p.changes = 0;
        p.available = 6;
        check(!CriticalStellarRuntime.payProcessing(n,p,"batch",16) && p.changes > 0,
            "Partial processing payment survives a shortage");
        n = (NBTTagCompound)n.copy();
        p.available = Long.MAX_VALUE;
        tick(n,p,402);
        long old = p.spent;
        check(CriticalStellarRuntime.payProcessing(n,p,"batch",16) && p.spent == old + 10,
            "Restored batch pays only the missing EU");
    }
    private static void malformedReceipts() {
        NBTTagCompound n = new NBTTagCompound();
        Port p = new Port();
        p.wrongDebit = true;
        tick(n, p, 1);
        long spent = p.spent;
        tick(n, p, 2);
        check(n.getBoolean("uncertain") && spent > 0 && p.spent == spent && p.burned == 0,
            "A receipt for another amount cannot authorize fuel or a duplicate debit");
        n = new NBTTagCompound();
        p = new Port();
        tick(n, p, 1);
        long pending = n.getLong("pendingPlasmaL");
        p.wrongOutput = true;
        p.changes = 0;
        tick(n, p, 2);
        check(n.getBoolean("uncertain") && p.changes > 0 && pending > 0 && n.getLong("pendingPlasmaL") == pending,
            "Impossible plasma delivery must retain the original receipt and persist its lock");
    }
    private static void pooledBilling() {
        check(CriticalStellarPolicy.MAX_PARALLEL == 65536 && CriticalStellarPolicy.BATCH_VERSION == 5,
            "Only the new batch billing format changes");
        double previous = -1;
        for (int n = 0; n <= CriticalStellarPolicy.MAX_PARALLEL; n++) {
            int nitrogen = n - n / 2, iron = n / 2;
            long raw = (nitrogen == 0 ? 0 : CriticalStellarPolicy.runEuPerTick(15360, 16, nitrogen))
                + (iron == 0 ? 0 : CriticalStellarPolicy.runEuPerTick(7680, 32, iron));
            double expected = .5 * Math.log1p(48.0 * n / 65536) / Math.log(49);
            double saving = CriticalStellarPolicy.saving(n);
            check(saving >= 0 && saving <= .5 && saving > previous && Math.abs(expected - saving) < 1e-14,
                "Saving follows actual funded parallel");
            long charge = CriticalStellarPolicy.discountedEuPerTick(raw, n);
            check(charge == raw - (long) Math.floor(raw * expected), "Round only the combined extra discount");
            if (n == 6144) check(charge + CriticalStellarPolicy.SUSTAIN_EUT == 1147406, "Separate sustain charge");
            if (n == 8192) check(charge == 188745, "Two individual rounded discounts would overcharge 1 EU/t");
            previous = saving;
        }
    }

    private static void sharedLimits() {
        java.util.Random random = new java.util.Random(213);
        for (int i = 0; i < 2000; i++) {
            int cap = i % 2 == 0 ? 256 : random.nextInt(65536) + 1;
            int[] stock = {random.nextInt(cap + 1), random.nextInt(cap + 1), random.nextInt(cap + 1)};
            int[] paid = new int[3], calls = new int[1];
            java.util.List<java.util.function.IntUnaryOperator> offers = new java.util.ArrayList<>();
            for (int j = 0; j < stock.length; j++) {
                final int index = j;
                offers.add(request -> {
                    calls[0]++;
                    int take = Math.min(request, stock[index] - paid[index]);
                    paid[index] += take;
                    return take;
                });
            }
            CriticalEnergyMath.allocate(cap, offers);
            check(java.util.Arrays.stream(paid).sum() == Math.min(cap, java.util.Arrays.stream(stock).sum()),
                "Unused slots go to reactions that can still run");
            for (int j = 0; j < stock.length; j++) {
                check(paid[j] <= stock[j] && (stock[j] == 0 || cap < stock.length || paid[j] > 0),
                    "A plentiful first input does not starve another reaction");
            }
            check(calls[0] <= 12, "Bulk allocation never loops once per parallel");
        }
    }
    public static void main(String[] args) throws Exception {
        if (args.length > 0) for (Class<?> type : new Class<?>[] { CriticalStellarRuntime.class,
            CriticalStellarPolicy.class, CriticalEnergyDebit.class }) {
            java.nio.file.Path actual = java.nio.file.Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (!actual.toRealPath().equals(java.nio.file.Path.of(args[0]).toRealPath()))
                throw new AssertionError("Product overlay: " + type.getName());
        }
        pooledBilling();
        sharedLimits();
        stoppedReceipts();
        malformedReceipts();
        check(CriticalStellarPolicy.runEuPerTick(Long.MAX_VALUE, 800, 10) == Long.MAX_VALUE,
            "Intermediate product may overflow when final cost fits");
        for (int parallel : new int[] { 20, CriticalStellarPolicy.MAX_PARALLEL }) {
            boolean overflow = false;
            try {
                CriticalStellarPolicy.runEuPerTick(Long.MAX_VALUE / 2 + 1, 800, parallel);
            } catch (ArithmeticException expected) {
                overflow = true;
            }
            check(overflow, "A charge above Long.MAX_VALUE cannot wrap or saturate");
        }
        check(CriticalStellarPolicy.runEuPerTick(101, 400, 3) == 16, "One rounding after actual parallel multiplication");
        check(CriticalStellarPolicy.runEuPerTick(100000, 1, 1) == 100, "99.9 percent discount clamp");
        check(CriticalStellarPolicy.runEuPerTick(100000, 8, 1) == 100, "Lower clamp boundary");
        check(CriticalStellarPolicy.runEuPerTick(100000, 200, 1) == 2500, "Shorter native recipe has stronger discount");
        check(CriticalStellarPolicy.runEuPerTick(100000, 400, 1) == 5000, "Twenty second anchor discounts 95 percent");
        check(CriticalStellarPolicy.runEuPerTick(100000, 800, 1) == 10000, "90 percent upper boundary");
        check(CriticalStellarPolicy.runEuPerTick(100000, Integer.MAX_VALUE, 1) == 10000, "90 percent discount clamp");
        check(CriticalStellarPolicy.runEuPerTick(2_147_483_647L, 400, 8196) == 880038798541L, "Long precision");
        check(CriticalStellarPolicy.runEuPerTick(0, 400, 1) == 0, "Zero native energy");
        check(CriticalStellarPolicy.powerLimitedParallel(15, 101, 400, 8196) == 2, "Real remaining power limit");
        check(CriticalStellarPolicy.powerLimitedParallel(15, 101, 8, 8196) == 148, "Discount participates in real parallel limit");
        check(CriticalStellarPolicy.processingPowerBudget(9, 100, true) == 9, "Sustain not added back");
        check(CriticalStellarPolicy.processingPowerBudget(9, 100, false) == 0, "Unpaid sustain blocks fusion");
        for (int duration : new int[]{1, 17, 400, 6400, Integer.MAX_VALUE})
            check(CriticalStellarPolicy.duration(duration) == 400, "All production durations fixed at 400");
        check(CriticalStellarPolicy.nativeCapability(20_480_000_000L, 8_388_608L, 8_388_608L), "MkV admitted");
        check(!CriticalStellarPolicy.nativeCapability(20_480_000_001L, 1, 8_388_608L), "Over MkV rejected");
        check(CriticalStellarPolicy.IGNITION_EU / 400 == 25_000_000_000L
            && CriticalStellarPolicy.IGNITION_EU / 400 <= 34_359_738_240L, "New 20 second ignition fits unchanged shared cap");
        check(CriticalStellarPolicy.VERSION == 4 && CriticalStellarRuntime.SCHEMA == 3
            && CriticalStellarPolicy.IGNITION_HELIUM3_L == 50_000_000L
            && CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK * 20 == 2000,
            "Fuel policy changes without rewriting the thermal schema or energy prices");
        NBTTagCompound n = new NBTTagCompound(); Port p = new Port();
        p.available = 100; tick(n,p,1);
        check(n.getLong("ignitionPaid") == 100 && p.burned == 0 && n.getInteger("ignitionProgress") == 0,
            "Partial EU cannot advance or burn ignition fuel");
        CriticalStellarRuntime.tick(n,p,"machine",2,true,false,true,true,false);
        check(p.spent == 100, "Unloaded billing frozen");
        p.available = Long.MAX_VALUE; p.fuel = 3; tick(n,p,3);
        check(!n.getBoolean("hot") && n.getLong("ignitionHelium3Paid") == 3 && n.getInteger("ignitionProgress") == 0,
            "Partial stage fuel cannot advance");
        check(n.getLong("pendingPlasmaL") == 1 && n.getInteger("plasmaHalfRemainder") == 1,
            "Only actual extraction produces exact plasma halves");
        n = (NBTTagCompound)n.copy(); p.fuel = Long.MAX_VALUE;
        for (int i = 0; i < 399; i++) tick(n,p,4+i);
        check(!n.getBoolean("hot") && n.getInteger("ignitionProgress") == 399, "Ignition not complete before 400 paid ticks");
        tick(n,p,403);
        check(n.getBoolean("hot") && !CriticalStellarRuntime.ready(n), "400th ignition tick grants no free production");
        check(p.spent == CriticalStellarPolicy.IGNITION_EU && p.burned == CriticalStellarPolicy.IGNITION_HELIUM3_L,
            "Reload neither duplicates nor drops ignition payment");
        check(p.plasma + n.getLong("pendingPlasmaL") == 25_000_000L && !n.hasKey("ignitionHe3Required"),
            "New ignition yields 25 million litres plasma and clears its completed fuel target");
        check(n.getLong("ignitionEuConsumed") == 0, "Ignition consumed marker cleared");
        CriticalStellarRuntime.tick(n,p,"machine",404,true,true,false,true,false);
        check(CriticalStellarRuntime.ready(n) && n.getInteger("sustainProgress") == 1,
            "Paused production still pays continuous sustain");
        check(p.spent == CriticalStellarPolicy.IGNITION_EU + CriticalStellarPolicy.SUSTAIN_EUT,
            "Real sustain EU remains a baseline");
        check(CriticalStellarRuntime.payProcessing(n,p,"batch",16), "Processing additionally funded");
        check(!CriticalStellarRuntime.payProcessing(n,p,"batch",16), "No duplicate tick progress");
        CriticalStellarRuntime.finishBatch(n,p);
        for (int i=405;i<804;i++) tick(n,p,i);
        check(n.getInteger("sustainProgress") == 0 && p.burned == CriticalStellarPolicy.IGNITION_HELIUM3_L
            + 400 * CriticalStellarPolicy.SUSTAIN_HELIUM3_L_PER_TICK,
            "400 paid maintain ticks complete exactly one persistent phase");
        long before = p.spent;
        CriticalStellarRuntime.tick(n,p,"machine",804,false,true,true,true,false);
        check(p.spent == before && !CriticalStellarRuntime.ready(n), "Untrusted owner freezes billing");
        NBTTagCompound copy = (NBTTagCompound)n.copy(); CriticalStellarRuntime.markItemCopy(copy); tick(copy,p,805);
        check(p.spent == before && copy.getBoolean("itemCopy"), "Item copy cannot resume assets");
        p.outputCapacity = 0; p.fuel = 0; tick(n,p,805);
        check(!n.getBoolean("hot") && !CriticalStellarRuntime.ready(n), "Fuel interruption extinguishes immediately");
        p.outputCapacity = Long.MAX_VALUE; CriticalStellarRuntime.settleRefund(n,p);
        check(!CriticalStellarRuntime.hasAssets(n), "Extinct assets settle completely");
        n = new NBTTagCompound(); p = new Port(); p.fuel = CriticalStellarPolicy.IGNITION_HELIUM3_L / 800; tick(n,p,1);
        n = (NBTTagCompound)n.copy(); CriticalStellarRuntime.shutdown(n,p);
        check(p.plasma == CriticalStellarPolicy.IGNITION_HELIUM3_L / 1600
            && p.refunded == CriticalStellarPolicy.IGNITION_EU / 800
            && p.spent-p.refunded == CriticalStellarPolicy.IGNITION_EU/800,
            "Half-stage cancellation pays only actually burned fraction and yields only actual plasma");
        n = new NBTTagCompound(); p = new Port();
        for(int i=1;i<=200;i++)tick(n,p,i);
        CriticalStellarRuntime.shutdown(n,p);
        check(p.spent == CriticalStellarPolicy.IGNITION_EU/2 && p.refunded == 0
            && p.plasma == CriticalStellarPolicy.IGNITION_HELIUM3_L/4,
            "Cancelling completed half ignition neither refunds spent EU nor removes produced plasma");
        n = new NBTTagCompound();p = new Port();p.fuelUncertain=true;tick(n,p,1);
        check(n.getBoolean("uncertain")&&!n.getBoolean("hot")
            &&n.getLong("pendingPlasmaL")==CriticalStellarPolicy.IGNITION_HELIUM3_L/800,
            "Uncertain extraction retains receipts and stops");
        before=p.burned;tick(n,p,2);check(p.burned==before,"Uncertain extraction cannot replay");
        n = new NBTTagCompound();p = new Port();tick(n,p,1);p.outputThrows=true;tick(n,p,2);
        check(n.getBoolean("uncertain")
            &&n.getLong("pendingPlasmaL")==CriticalStellarPolicy.IGNITION_HELIUM3_L/800,"Uncertain output retains evidence");
        n = new NBTTagCompound();p = new Port();ignite(n,p,1);
        CriticalStellarRuntime.tick(n,p,"machine",401,true,true,true,false,false);
        check(!n.getBoolean("hot"),"Structure loss extinguishes");
        n = new NBTTagCompound();p = new Port();tick(n,p,1);p.identity="other";before=p.spent;tick(n,p,2);
        check(n.getBoolean("identityMismatch")&&p.spent==before,"Different host cannot spend");
        n.setInteger("schema",999);check(CriticalStellarRuntime.hasAssets(n)&&!CriticalStellarRuntime.ready(n),"Unknown schema retained");
        System.out.println("PASS " + checks + " stellar lifecycle checks");
    }
}
