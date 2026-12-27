package com.miaokatze.gtsr.common.gui;

import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.PacketBuffer;
import net.minecraftforge.fluids.FluidStack;

import com.miaokatze.gtsr.common.critical.CriticalMachineKind;
import com.miaokatze.gtsr.common.critical.CriticalMachineState;
import com.miaokatze.gtsr.common.critical.CriticalStellarPolicy;

import io.netty.buffer.Unpooled;

/** Real packet codec contract; no world, rendering or ledger mutation is needed. */
public final class CriticalBusinessSnapshotContract {

    private static int checks;

    private static void check(boolean condition, String message) {
        checks++;
        if (!condition) throw new AssertionError(message);
    }

    public static void main(String[] args) throws Exception {
        stellarProjection();
        CriticalMaterialSnapshot wideMaterial = materialQuantities();
        Constructor<CriticalConstructionSnapshot> mapConstructor = CriticalConstructionSnapshot.class
            .getDeclaredConstructor(int[].class);
        mapConstructor.setAccessible(true);
        int[] map = new int[26];
        map[9] = 3;
        map[10] = 17;
        map[11] = 23;
        map[12] = 3;
        map[17] = 1;
        map[22] = 6;
        map[23] = -123;
        map[24] = 456;
        map[25] = 7;
        CriticalConstructionSnapshot construction = mapConstructor.newInstance((Object) map);
        int[] newCell = map.clone();
        newCell[0] = 1;
        newCell[1] = 1;
        newCell[2] = 16;
        newCell[3] = 10;
        newCell[4] = 40;
        newCell[12] = 1;
        newCell[15] = 1;
        newCell[22] = 7;
        newCell[25] = 1;
        CriticalConstructionSnapshot newCellSample = mapConstructor.newInstance((Object) newCell);
        check(
            newCellSample.displayCellTicks() == 10 && newCellSample.cellDuration() == 40,
            "Version7 displays the current real cell work without old whole-chunk subdivision");
        check(
            Math.abs(newCellSample.progress() - 1.25D / 16) < 1e-12,
            "Version7 total progress includes one completed cell and ten of forty current work");
        PacketBuffer newCellPacket = new PacketBuffer(Unpooled.buffer());
        newCellSample.write(newCellPacket);
        CriticalConstructionSnapshot newCellDecoded = CriticalConstructionSnapshot.read(newCellPacket);
        check(
            newCellDecoded.same(newCellSample) && newCellDecoded.foundationScheduleVersion() == 7
                && newCellDecoded.displayCellTicks() == 10
                && newCellPacket.readableBytes() == 0,
            "New cell clocks and completed-cell map survive one bounded S2C packet");
        String exact = "12345678901234567890123456789012345678901234567890";
        String[] text = { "blocked", "next item", "next fluid", "missing item", "missing fluid", "physical", "output",
            exact, exact, exact, "visible unpaid" };
        String[][] identities = { { "S", "S1", "exact identity", exact, "17", "3", exact, "5", "20" } };
        String[][] runtime = energyProjection(exact);
        int[] configuration = { 6, 2, 3, 1, 40, 400, 5, 1, 1, 0, 0, 0 };
        CriticalMaterialSnapshot[] materials = new CriticalMaterialSnapshot[7];
        Arrays.fill(materials, CriticalMaterialSnapshot.capture(new ItemStack[0], new FluidStack[0]));
        materials[6] = wideMaterial;
        Constructor<CriticalBusinessSnapshot> constructor = CriticalBusinessSnapshot.class.getDeclaredConstructor(
            CriticalConstructionSnapshot.class,
            String[].class,
            int.class,
            String[][].class,
            String[][].class,
            int[].class,
            CriticalMaterialSnapshot[].class);
        constructor.setAccessible(true);
        CriticalBusinessSnapshot sample = constructor
            .newInstance(construction, text, 2, identities, runtime, configuration, materials);
        Method write = CriticalBusinessSnapshot.class.getDeclaredMethod("write", PacketBuffer.class);
        Method read = CriticalBusinessSnapshot.class.getDeclaredMethod("read", PacketBuffer.class);
        write.setAccessible(true);
        read.setAccessible(true);
        CriticalBusinessSnapshot bootstrap = CriticalBusinessSnapshot.empty();
        check(
            bootstrap.identityCount() == 0 && bootstrap.runtimeCount() == 0 && bootstrap.construction.chunkCount() == 0,
            "client bootstrap must not require a target world or tile");
        PacketBuffer bootstrapPacket = new PacketBuffer(Unpooled.buffer());
        write.invoke(bootstrap, bootstrapPacket);
        CriticalBusinessSnapshot bootstrapDecoded = (CriticalBusinessSnapshot) read.invoke(null, bootstrapPacket);
        check(
            bootstrapPacket.readableBytes() == 0 && bootstrapDecoded.energy()
                .equals("0"),
            "bootstrap must use the normal bounded S2C codec");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        write.invoke(sample, packet);
        CriticalBusinessSnapshot decoded = (CriticalBusinessSnapshot) read.invoke(null, packet);
        check(packet.readableBytes() == 0, "one complete packet must decode without trailing fields");
        check(decoded.construction.same(construction), "map and dismantle cursor must survive the same sample");
        check(
            decoded.construction.foundationScheduleVersion() == 6 && decoded.construction.chunkX(0) == -123
                && decoded.construction.chunkZ(0) == 456
                && decoded.construction.chunkCells(0) == 7,
            "whole-chunk schedule and visual subcell coordinates survive together");
        check(
            decoded.identity(0, 3)
                .equals(exact),
            "large job quantities must remain exact decimal strings");
        check(
            decoded.energy()
                .equals(exact),
            "large telemetry values must not pass through floating point");
        check(
            value(decoded, "steam.water").equals(exact) && value(decoded, "steam.power").equals(exact + ".5")
                && value(decoded, "steam.active").equals("true"),
            "active state and wide power and water values survive one packet");
        check(
            decoded.inputs()
                .isEmpty()
                && decoded.networkInputs()
                    .contains("18446744073709551614"),
            "business v3 carries exact material quantities beyond a single long source");
        check(
            decoded.batchTicks() == 40 && decoded.batchDuration() == 400 && decoded.steamMode() == 5,
            "batch cursor and mode must be decoded from the same packet");
        check(
            decoded.configuration().parallel == 2 && decoded.configuration().speed == 3,
            "configuration must be from the same packet");
        check(
            decoded.configuration() == decoded.configuration(),
            "immutable display configuration is reused per sample");
        PacketBuffer versionFour = new PacketBuffer(Unpooled.buffer());
        write.invoke(sample, versionFour);
        check(versionFour.readVarIntFromBuffer() == 4, "new samples declare the repair presentation wire version");
        PacketBuffer versionThree = new PacketBuffer(Unpooled.buffer());
        versionThree.writeVarIntToBuffer(3);
        versionThree
            .writeBytes(versionFour, versionFour.readerIndex(), versionFour.readableBytes() - 5 * Integer.BYTES);
        CriticalBusinessSnapshot oldPresentation = (CriticalBusinessSnapshot) read.invoke(null, versionThree);
        check(
            versionThree.readableBytes() == 0 && oldPresentation.repairPhase() == 0
                && oldPresentation.repairScanProgress() == 0
                && oldPresentation.repairScanTotal() == 0
                && !oldPresentation.structureDamaged()
                && !oldPresentation.dismantleRequested(),
            "business v3 retains its full payload and defaults only the newly appended presentation fields");
        PacketBuffer legacy = new PacketBuffer(Unpooled.buffer());
        legacy.writeVarIntToBuffer(2);
        construction.write(legacy);
        for (String value : text) legacy.writeStringToBuffer(value);
        legacy.writeVarIntToBuffer(2);
        legacy.writeVarIntToBuffer(0);
        legacy.writeVarIntToBuffer(0);
        for (int value : configuration) legacy.writeInt(value);
        for (int i = 0; i < 7; i++) {
            legacy.writeVarIntToBuffer(i == 6 ? 1 : 0);
            legacy.writeVarIntToBuffer(0);
            if (i == 6) {
                legacy.writeBoolean(true);
                legacy.writeStringToBuffer("steam");
                legacy.writeInt(0);
                legacy.writeInt(Integer.MAX_VALUE);
                legacy.writeStringToBuffer("");
                legacy.writeBoolean(false);
            }
        }
        CriticalBusinessSnapshot legacyDecoded = (CriticalBusinessSnapshot) read.invoke(null, legacy);
        check(
            legacy.readableBytes() == 0 && legacyDecoded.networkInputs()
                .contains("2147483647"),
            "business v2 explicitly decodes the legacy int material wire without field misalignment");
        check(
            legacyDecoded.repairPhase() == 0 && !legacyDecoded.structureDamaged()
                && !legacyDecoded.dismantleRequested(),
            "business v2 does not invent repair or dismantle activity");
        repairPresentation(write, read);
        PacketBuffer wrongVersion = new PacketBuffer(Unpooled.buffer());
        wrongVersion.writeVarIntToBuffer(99);
        rejects(read, wrongVersion, "unknown packet version must fail closed");
        PacketBuffer tooManyChunks = new PacketBuffer(Unpooled.buffer());
        tooManyChunks.writeVarIntToBuffer(2);
        tooManyChunks.writeVarIntToBuffer(4097);
        rejects(read, tooManyChunks, "chunk count must be bounded before allocation");
        PacketBuffer tooManyIdentities = new PacketBuffer(Unpooled.buffer());
        tooManyIdentities.writeVarIntToBuffer(2);
        construction.write(tooManyIdentities);
        for (String value : text) tooManyIdentities.writeStringToBuffer(value);
        tooManyIdentities.writeVarIntToBuffer(2);
        tooManyIdentities.writeVarIntToBuffer(65);
        rejects(read, tooManyIdentities, "identity count must be bounded before allocation");
        System.out.println("PASS CriticalBusinessSnapshotContract checks=" + checks);
    }

    private static void repairPresentation(Method write, Method read) throws Exception {
        CriticalBusinessSnapshot scanning = repairSample(4, 0, new int[] { 1, 1024, 65000, 0, 0 });
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        write.invoke(scanning, packet);
        CriticalBusinessSnapshot decoded = (CriticalBusinessSnapshot) read.invoke(null, packet);
        check(
            packet.readableBytes() == 0 && decoded.repairPhase() == 1
                && decoded.repairScanProgress() == 1024
                && decoded.repairScanTotal() == 65000,
            "real damage scan counters survive the same bounded S2C sample");
        check(
            decoded.engineeringStatusKey()
                .equals("ui.repair.scanning")
                && decoded.engineeringRecoveryKey()
                    .equals("ui.repair.await_scan"),
            "a pending damage scan asks the player to wait rather than reporting completion");
        CriticalBusinessSnapshot repairing = repairSample(4, 0, new int[] { 2, 0, 0, 0, 0 });
        check(
            repairing.construction.stage() == 9 && repairing.engineeringStatusKey()
                .equals("status.4")
                && repairing.engineeringRecoveryKey()
                    .equals("ui.repair.continue"),
            "controller-install repair keeps its authoritative stage and asks for construction supply");
        check(
            repairSample(4, 1, new int[] { 2, 0, 0, 0, 0 }).engineeringReasonKey()
                .equals("reason.1")
                && repairSample(4, 2, new int[] { 2, 0, 0, 0, 0 }).engineeringRecoveryKey()
                    .equals("ui.recover.2"),
            "repair power and material shortages remain distinct from structure validation");
        CriticalBusinessSnapshot validating = repairSample(2, 4, new int[] { 3, 0, 0, 0, 0 });
        check(
            validating.structureChecking() && !validating.structureDamaged()
                && validating.engineeringStatusKey()
                    .equals("ui.repair.validating")
                && validating.engineeringRecoveryKey()
                    .equals("ui.repair.await_validation"),
            "completion validation is shown as a check with production still waiting");
        CriticalBusinessSnapshot damaged = repairSample(2, 4, new int[] { 0, 0, 0, 1, 0 });
        check(
            damaged.structureDamaged() && !damaged.structureChecking()
                && damaged.engineeringStatusKey()
                    .equals("ui.repair.damaged")
                && damaged.engineeringRecoveryKey()
                    .equals("ui.repair.at_loom"),
            "confirmed damage directs the player to the loom repair button");
        check(
            repairSample(2, 4, new int[] { 3, 0, 0, 1, 0 }).engineeringStatusKey()
                .equals("ui.repair.damaged"),
            "damage discovered during completion validation cannot remain labelled as checking");
        check(
            repairSample(2, 4, new int[] { 0, 0, 0, 0, 0 }).structureChecking(),
            "an unvalidated loaded structure is not assumed damaged without monitor evidence");
        check(
            repairSample(2, 0, new int[5]).engineeringRecoveryKey()
                .equals("ui.engineering.complete"),
            "a validated complete structure directs the player to production");
        for (int status : new int[] { 2, 4 }) {
            CriticalBusinessSnapshot queued = repairSample(status, 0, new int[] { 0, 0, 0, 0, 1 });
            PacketBuffer queuedPacket = new PacketBuffer(Unpooled.buffer());
            write.invoke(queued, queuedPacket);
            CriticalBusinessSnapshot queuedDecoded = (CriticalBusinessSnapshot) read.invoke(null, queuedPacket);
            check(
                queuedPacket.readableBytes() == 0 && queuedDecoded.dismantleRequested()
                    && queuedDecoded.engineeringStatusKey()
                        .equals("ui.dismantle.queued")
                    && queuedDecoded.engineeringRecoveryKey()
                        .equals("ui.dismantle.await_delivery"),
                "accepted dismantling stays visible while existing assets settle in state " + status);
        }
    }

    private static CriticalBusinessSnapshot repairSample(int status, int reason, int[] repair) throws Exception {
        int[] values = new int[23];
        values[9] = 9;
        values[12] = status;
        values[16] = reason;
        values[18] = values[20] = values[21] = 1;
        Constructor<CriticalConstructionSnapshot> mapConstructor = CriticalConstructionSnapshot.class
            .getDeclaredConstructor(int[].class);
        mapConstructor.setAccessible(true);
        String[] text = new String[11];
        Arrays.fill(text, "");
        text[0] = reason == 0 ? "status." + status : "reason." + reason;
        int[] configuration = new int[12];
        configuration[7] = 1;
        configuration[9] = 2;
        CriticalMaterialSnapshot[] materials = new CriticalMaterialSnapshot[7];
        Arrays.fill(materials, CriticalMaterialSnapshot.capture(new ItemStack[0], new FluidStack[0]));
        Constructor<CriticalBusinessSnapshot> constructor = CriticalBusinessSnapshot.class.getDeclaredConstructor(
            CriticalConstructionSnapshot.class,
            String[].class,
            int.class,
            String[][].class,
            String[][].class,
            int[].class,
            CriticalMaterialSnapshot[].class,
            int[].class);
        constructor.setAccessible(true);
        return constructor.newInstance(
            mapConstructor.newInstance((Object) values),
            text,
            9,
            new String[0][9],
            new String[0][2],
            configuration,
            materials,
            repair);
    }

    private static CriticalMaterialSnapshot materialQuantities() throws Exception {
        FluidStack fluid = new FluidStack(net.minecraftforge.fluids.FluidRegistry.getFluid("steam"), 1);
        java.math.BigInteger[] amounts = { java.math.BigInteger.valueOf((long) Integer.MAX_VALUE + 1),
            java.math.BigInteger.valueOf(100_000_000_000L), java.math.BigInteger.valueOf(500_000_000_000L),
            java.math.BigInteger.valueOf(Long.MAX_VALUE)
                .multiply(java.math.BigInteger.valueOf(2)) };
        List<com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount> fluids = new ArrayList<>();
        for (int i = 0; i < amounts.length; i++) {
            FluidStack identity = fluid.copy();
            identity.tag = new NBTTagCompound();
            identity.tag.setInteger("variant", i);
            fluids.add(new com.miaokatze.gtsr.common.critical.CriticalEnergyPorts.FluidAmount(identity, amounts[i]));
        }
        CriticalMaterialSnapshot sample = CriticalMaterialSnapshot.capture(new ItemStack[0], fluids);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        sample.write(packet);
        CriticalMaterialSnapshot decoded = CriticalMaterialSnapshot.read(packet);
        check(sample.same(decoded) && packet.readableBytes() == 0, "wide native material codec roundtrip is exact");
        for (java.math.BigInteger amount : amounts) check(
            decoded.lines()
                .contains(amount.toString() + " mB"),
            "material display retains " + amount);
        check(fluid.amount == 1, "quantity capture never expands an identity FluidStack into an overflowing amount");
        FluidStack[] outputs = new FluidStack[233];
        java.util.Arrays.setAll(outputs, i -> new FluidStack(fluid.getFluid(), Integer.MAX_VALUE));
        CriticalMaterialSnapshot ordinary = CriticalMaterialSnapshot.capture(new ItemStack[0], outputs);
        check(
            ordinary.lines()
                .contains(
                    java.math.BigInteger.valueOf(Integer.MAX_VALUE)
                        .multiply(java.math.BigInteger.valueOf(233))
                        .toString() + " mB")
                && ordinary.lines()
                    .indexOf('\n') < 0,
            "ordinary output tanks aggregate before the 64-row display bound without int overflow");
        return sample;
    }

    private static java.lang.reflect.Field field(String name) throws Exception {
        java.lang.reflect.Field field = CriticalMachineState.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static CriticalMachineState running(CriticalMachineKind kind) throws Exception {
        CriticalMachineState state = new CriticalMachineState();
        state.presetKind(kind);
        field("state").setInt(state, 2);
        field("structureValid").setBoolean(state, true);
        return state;
    }

    private static NBTTagCompound ledger(CriticalMachineState state, String name) throws Exception {
        return (NBTTagCompound) field(name).get(state);
    }

    private static String[][] runtime(CriticalMachineState state) {
        return CriticalBusinessSnapshot.runtime(state, state.getPowerReadings());
    }

    private static String[][] energyProjection(String exact) throws Exception {
        CriticalMachineState solar = running(CriticalMachineKind.SOLAR);
        NBTTagCompound data = ledger(solar, "energyRuntime");
        data.setBoolean("solarSaltMode", true);
        data.setString("solarCoolant", "cryotheum");
        data.setString("solarExciter", "helium");
        data.setDouble("solarFactor", 0.6);
        data.setString("solarStock", exact);
        data.setString("solarOutput", "54321");
        data.setLong("lastWorkTick", 0);
        data.setInteger("progress", 1);
        data.setTag("outputs", new NBTTagCompound());
        String[][] rows = runtime(solar);
        check(value(rows, "solar.product").equals("6") && value(rows, "solar.active").equals("-1")
            && value(rows, "solar.coolant").isEmpty() && value(rows, "solar.output").equals("0"),
            "idle solar cannot reuse last batch readings");
        data.setBoolean("funded", true);
        rows = runtime(solar);
        check(value(rows, "solar.active").equals("0") && value(rows, "solar.product").equals("6")
            && value(rows, "solar.running").equals("true"), "paid and selected products remain separate");
        check(value(rows, "solar.stock").equals(exact) && value(rows, "solar.coolant").equals("cryotheum")
            && value(rows, "solar.exciter").equals("helium") && value(rows, "solar.factor").equals("0.6"),
            "one sample retains exact paid amounts and modifiers");
        data.setBoolean("solarBatchSaltMode", true);
        String[][] salt = runtime(solar);
        check(!Arrays.deepEquals(rows, salt) && value(salt, "solar.active").equals("6"),
            "a product transition is visible even at unchanged stock");
        data.setBoolean("solarPlasmaMode", true);
        data.setBoolean("solarBatchPlasmaMode", true);
        data.setString("solarPlasma", "Tin");
        rows = runtime(solar);
        check(value(rows, "solar.active").equals("7") && value(rows, "solar.product").equals("7")
            && value(rows, "solar.plasma").equals("Tin"), "plasma selects the actual paid fluid");
        NBTTagCompound view = solar.getPowerReadings();
        view.setString("solarStock", "0");
        check(!view.hasKey("outputs") && data.getString("solarStock").equals(exact),
            "terminal projection excludes pending outputs and has no alias to the ledger");
        data.setBoolean("uncertain", true);
        check(value(runtime(solar), "solar.running").equals("false"),
            "uncertain payments do not light the solar console");
        CriticalConstructionSnapshot header = CriticalConstructionSnapshot.production(solar);
        check(header.chunkCount() == 0 && header.status() == 2 && header.tier() == solar.getTier().ordinal(),
            "production sends a bounded header without scanning construction chunks");

        CriticalMachineState steam = running(CriticalMachineKind.TURBINE);
        data = ledger(steam, "energyRuntime");
        data.setString("turbineWater", exact);
        data.setInteger("efficiency", 150);
        data.setString("eu", new java.math.BigInteger(exact).multiply(java.math.BigInteger.valueOf(400))
            .add(java.math.BigInteger.valueOf(200)).toString());
        data.setInteger("progress", 1);
        data.setBoolean("funded", true);
        data.setLong("lastWorkTick", -1);
        String[][] live = runtime(steam);
        check(value(live, "steam.active").equals("true") && value(live, "steam.water").equals(exact)
            && value(live, "steam.power").equals(exact + ".5"), "whole and fractional amounts have no int or long cap");
        data.setLong("lastWorkTick", -2);
        check(value(runtime(steam), "steam.active").equals("false"),
            "a stalled paid batch stops generating even while the switch remains on");
        data.setLong("lastWorkTick", 0);
        data.setInteger("progress", 400);
        check(value(runtime(steam), "steam.power").equals("0"),
            "delivery backpressure stops generation");
        data.setInteger("progress", 1);
        field("enabled").setBoolean(steam, false);
        check(value(runtime(steam), "steam.water").equals("0"),
            "main switch takes precedence over a saved paid batch");
        field("enabled").setBoolean(steam, true);
        data.setBoolean("funded", false);
        steam.setRuntimeBatch(0, 0, 0, "没有完整可执行批次");
        check(steam.getRuntimeBlockerKey().equals("runtime.turbine.no_steam")
            && value(runtime(steam), "steam.active").equals("false"),
            "lack of steam has its own supply indication");
        check(runtime(running(CriticalMachineKind.BATTERY)).length == 0,
            "recipe presets use their own versioned channel");
        return live;
    }

    private static void stellarProjection() throws Exception {
        CriticalMachineState sun = running(CriticalMachineKind.SUN);
        NBTTagCompound star = ledger(sun, "stellarRuntime");
        NBTTagCompound batch = ledger(sun, "batchRecipe");
        star.setBoolean("hot", true);
        star.setBoolean("sustainPaidThisTick", true);
        star.setLong("lastTick", 0);
        star.setString("processingBatch", "one");
        field("batchId").set(sun, "one");
        batch.setInteger("parallel", 65536);
        batch.setInteger("billingVersion", CriticalStellarPolicy.BATCH_VERSION);
        String[][] rows = runtime(sun);
        check(value(rows, "sun.sustaining").equals("true") && value(rows, "sun.processing").equals("false")
            && value(rows, "sun.parallel").equals("0"), "a pending debit only shows sustain");
        star.setLong("processedTick", 0);
        rows = runtime(sun);
        check(value(rows, "sun.processing").equals("true") && value(rows, "sun.parallel").equals("65536"),
            "confirmed fusion shows the entire parallel count");
        star.setBoolean("productionPaused", true);
        rows = runtime(sun);
        check(value(rows, "sun.sustaining").equals("true") && value(rows, "sun.processing").equals("false")
            && sun.getStellarParallel() == 65536, "pausing hides fusion power and preserves the paid batch");
        star.setBoolean("productionPaused", false);
        field("enabled").setBoolean(sun, false);
        rows = runtime(sun);
        check(value(rows, "sun.sustaining").equals("true") && value(rows, "sun.processing").equals("false"),
            "a burning star still pays maintenance with production switched off");
        star.setLong("lastTick", -3);
        check(value(runtime(sun), "sun.sustaining").equals("false"),
            "a persisted receipt from before an unload cannot light the maintenance indicator");
    }

    private static String value(String[][] rows, String suffix) {
        for (String[] row : rows) if (row[0].equals("ui.runtime." + suffix)) return row[1];
        return "";
    }

    private static String value(CriticalBusinessSnapshot sample, String suffix) {
        for (int i = 0; i < sample.runtimeCount(); i++) if (sample.runtime(i, 0)
            .equals("ui.runtime." + suffix)) return sample.runtime(i, 1);
        return "";
    }

    private static void rejects(Method read, PacketBuffer packet, String message) throws Exception {
        try {
            read.invoke(null, packet);
            throw new AssertionError(message);
        } catch (InvocationTargetException rejected) {
            check(rejected.getCause() instanceof IOException, message);
        }
    }
}
