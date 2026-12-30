package com.gtie.forge;

import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.function.BooleanSupplier;

import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.StockUI.Line;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.definitions.IDefinitions;
import appeng.api.definitions.ITileDefinition;
import appeng.api.networking.crafting.ICraftingJob;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.tile.misc.TileInterface;
import appeng.util.Platform;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.util.GTOreDictUnificator;
import io.netty.buffer.Unpooled;

/** Isolated real AE grid. The processing patterns have no machine, so acceptance cannot look like delivery. */
final class MeOrderSmoke implements BooleanSupplier {

    private final ToolSmoke.Tester player;
    private final Pos pos;
    private final TileEntity drive;
    private final ItemStack[] bar;
    private final Line[] lines = new Line[3];
    private final long[] held = new long[3], incoming = new long[3];
    private StockUI.Opening window;
    private int phase, production;
    private ItemStack circuit;
    private StockInput missing;
    private StockInput[] shortages;
    private StockCapacity capacity;
    private final long[] debits = new long[3];

    MeOrderSmoke(WorldServer world, int x, int y, int z) {
        MeStockSmoke.place(world, x, y, z);
        drive = world.getTileEntity(x, y, z);
        player = new ToolSmoke.Tester(world, "MeOrder");
        player.setPosition(x + .5, y, z + 1.5);
        pos = new Pos(player.dimension, x, y, z);
        bar = player.inventory.mainInventory;
        bar[1] = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Steel, 1);
        bar[2] = GTOreDictUnificator.get(OrePrefixes.wireGt01, Materials.Copper, 1);
        bar[3] = GTOreDictUnificator.get(OrePrefixes.circuit, Materials.LV, 1);
        bar[4] = GTOreDictUnificator.get(OrePrefixes.stick, Materials.Steel, 1);
        IDefinitions defs = AEApi.instance()
            .definitions();
        place(
            world,
            x,
            y,
            z - 1,
            defs.blocks()
                .iface());
        place(
            world,
            x,
            y,
            z - 2,
            defs.blocks()
                .craftingStorage1k());
        place(
            world,
            x + 1,
            y,
            z,
            defs.blocks()
                .craftingStorage1k());
        TileInterface iface = (TileInterface) world.getTileEntity(x, y, z - 1);
        pattern(iface, 0, Materials.Steel, bar[1], 6);
        pattern(iface, 1, Materials.Copper, bar[2], 1);
        pattern(iface, 2, Materials.Steel, bar[4], 1);
        // Processing fixture only. No recipe is installed in any machine or crafting registry.
        bar[6] = new ItemStack(Items.clock);
        bar[7] = new ItemStack(Items.feather);
        bar[8] = new ItemStack(Items.paper).setStackDisplayName("exact");
        pattern(iface, 4, bar[6], 1, bar[8]);
        pattern(iface, 5, bar[7], 1, bar[8]);
        pattern(iface, 6, bar[8], 1, new ItemStack(Items.reeds));
        pattern(iface, 7, new ItemStack(Items.brick), 2, ingot(Materials.Copper, 2));
        pattern(iface, 8, new ItemStack(Items.brick), 4, ingot(Materials.Copper, 4));
        bar[5] = new ItemStack(Items.compass);
        pattern(iface, 3, bar[5], 1, ingot(Materials.Copper, 2), ingot(Materials.Tin, 1), ingot(Materials.Zinc, 3));
    }

    private static void place(WorldServer world, int x, int y, int z, ITileDefinition tile) {
        require(
            world.isAirBlock(x, y, z) && world.setBlock(
                x,
                y,
                z,
                tile.maybeBlock()
                    .get(),
                tile.maybeStack(1)
                    .get()
                    .getItemDamage(),
                3),
            "setup");
    }

    private static void pattern(TileInterface iface, int slot, Materials material, ItemStack sample, int batch) {
        pattern(iface, slot, sample, batch, ingot(material, batch));
    }

    private static ItemStack ingot(Materials material, int count) {
        return GTOreDictUnificator.get(OrePrefixes.ingot, material, count);
    }

    private static void pattern(TileInterface iface, int slot, ItemStack sample, int batch, ItemStack... inputs) {
        ItemStack stack = AEApi.instance()
            .definitions()
            .items()
            .encodedPattern()
            .maybeStack(1)
            .get();
        NBTTagCompound data = new NBTTagCompound();
        NBTTagList in = new NBTTagList(), out = new NBTTagList();
        ItemStack output = sample.copy();
        output.stackSize = batch;
        for (ItemStack input : inputs) in.appendTag(Platform.writeItemStackToNBT(input, new NBTTagCompound()));
        out.appendTag(Platform.writeItemStackToNBT(output, new NBTTagCompound()));
        data.setBoolean("crafting", false);
        data.setBoolean("substitute", false);
        data.setBoolean("beSubstitute", false);
        data.setTag("in", in);
        data.setTag("out", out);
        stack.setTagCompound(data);
        iface.getInventoryByName("patterns")
            .setInventorySlotContents(slot, stack);
    }

    private void read(int receipts) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            window.write(packet);
            int suffix = receipts == 0 ? 0 : 1 + receipts * StockDelivery.BYTES;
            require(
                packet.readableBytes() == 142 + suffix || phase == -23 && packet.readableBytes() == 146
                    || (phase == -18 || phase == -19 || phase == -16) && packet.readableBytes() == 167
                    || phase == -15 && packet.readableBytes() == 167 + StockInput.BYTES
                    || (phase == -1 || phase == -3 || phase == -6 || phase == -7 || phase == -15 || phase == -17)
                        && packet.readableBytes() == 142 + StockInput.BYTES
                    || phase == -9 && packet.readableBytes() == 143 + 3 * StockInput.BYTES
                    || phase == -10 && packet.readableBytes() == 144 + 3 * StockInput.BYTES
                    || phase == -2 && packet.readableBytes() == 142 + StockCapacity.BYTES,
                "snapshot");
            missing = null;
            shortages = null;
            capacity = null;
            production = 0;
            packet.skipBytes(22);
            for (int i = 0; i < 3; i++) {
                packet.skipBytes(13);
                held[i] = packet.readLong();
                incoming[i] = packet.readLong();
                long batch = packet.readLong();
                lines[i] = Line.values()[packet.readUnsignedByte()];
                packet.skipBytes(2);
                if (batch == StockPlan.VARIABLE && lines[i] == Line.READY) {
                    require(i == 2 && phase == -23, "only brick has competing yields");
                    production = packet.readInt();
                }
                if (lines[i] == Line.CPU_SMALL) {
                    require(i == 0 && phase == -2, "only steel exceeds capacity");
                    capacity = StockCapacity.read(packet);
                    require(capacity != null, "capacity payload");
                }
                if (lines[i].multiple()) {
                    require(i == 1 && phase == -9, "multiple input row");
                    shortages = StockInput.readAll(packet, true);
                    require(shortages != null && shortages.length == 3, "three reported materials");
                } else if (lines[i].hasInput()) {
                    require(
                        i == 0 && (phase == -1 || phase == -6)
                            || i == 1 && (phase == -3 || phase == -7 || phase == -15 || phase == -17)
                            || phase == -10 && i < 2,
                        "unexpected ingredient row");
                    missing = StockInput.read(packet);
                    require(missing != null, "input payload");
                    if (phase == -10) require(missing.missing == (i == 0 ? 1 : 13), "individual steel");
                }
            }
            Arrays.fill(debits, 0L);
            if (packet.isReadable() && packet.getUnsignedByte(packet.readerIndex()) == StockReview.DEBITS) {
                packet.skipBytes(1);
                for (int i = 0; i < 3; i++) debits[i] = packet.readLong();
            }
            if (phase == -10 && lines[0] == Line.MISSING_INPUT) {
                require(packet.readUnsignedByte() == 0, "refill marker");
                StockInput[] refill = StockInput.readList(packet, 1);
                require(
                    refill != null && refill.length == 1
                        && refill[0].missing == 61
                        && StockTargets.matches(refill[0].sample, ingot(Materials.Steel, 1)),
                    "combined steel");
            }
            if (receipts > 0) {
                require(packet.readUnsignedByte() == receipts, "active receipt count");
                for (int i = 0; i < receipts; i++) {
                    StockDelivery row = StockDelivery.read(packet);
                    require(row != null && row.state == Line.TRACKED && row.reported == 0, "active lot");
                }
            }
            require(!packet.isReadable(), "unexpected snapshot data");
        } finally {
            packet.release();
        }
    }

    // A different ME network shares this owner's journal, but its receipts must not appear on this drive.
    static ItemStack receiptSample(int i) {
        return new ItemStack(
            i < 16 ? net.minecraft.init.Blocks.wool : net.minecraft.init.Blocks.stained_glass,
            1,
            i % 16);
    }

    static void cancelled(StockLedger ledger, long storage, int i) throws IOException {
        StockLedger.Entry entry = ledger.reserve(receiptSample(i), storage, 1);
        ledger.accepted(entry, "cancelled-" + i);
        ledger.watching(entry, 1);
        require(ledger.finish(entry.operation, storage, entry.job, null, 0, true), "cancelled test receipt");
    }

    private void withdrawPaper() {
        IAEItemStack removed = MeStockSmoke.monitor(drive)
            .extractItems(
                AEApi.instance()
                    .storage()
                    .createItemStack(bar[8].copy()),
                Actionable.MODULATE,
                new PlayerSource(player, (IActionHost) drive));
        require(
            removed != null && removed.getStackSize() == 1 && StockTargets.matches(bar[8], removed.getItemStack()),
            "withdraw only the exact variant");
    }

    private void withdraw(Materials material, int count) {
        IAEItemStack removed = MeStockSmoke.monitor(drive)
            .extractItems(
                AEApi.instance()
                    .storage()
                    .createItemStack(ingot(material, count)),
                Actionable.MODULATE,
                new PlayerSource(player, (IActionHost) drive));
        require(removed != null && removed.getStackSize() == count, "withdraw " + material);
    }

    private void replaceTail(int second, int secondGoal, int third, int thirdGoal) {
        require(
            window.edit(window.revision, 2, 0) && window.edit(window.revision, 1, 0)
                && window.edit(window.revision, second, secondGoal)
                && window.edit(window.revision, third, thirdGoal),
            "replace two targets");
    }

    // Test-only change of CPU compatibility after GTIE's final check. AE2 itself returns null before extraction.
    static void refuseAtCpu(StockUI.Opening opening, int index) {
        try {
            Object source = field(opening, "source").get(opening);
            Object orders = field(source, "orders").get(source);
            Object task = ((Object[]) field(orders, "tasks").get(orders))[index];
            Field job = field(task, "job");
            ICraftingJob<?> original = (ICraftingJob<?>) job.get(task);
            int[] checks = { 0 };
            job.set(
                task,
                Proxy.newProxyInstance(
                    ICraftingJob.class.getClassLoader(),
                    new Class<?>[] { ICraftingJob.class },
                    (proxy, method, args) -> {
                        if (method.getName()
                            .equals("supportsCPUCluster") && ++checks[0] > 1) return false;
                        return method.invoke(original, args);
                    }));
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private static Field field(Object target, String name) throws NoSuchFieldException {
        Field result = target.getClass()
            .getDeclaredField(name);
        result.setAccessible(true);
        return result;
    }

    private void plan() throws IOException {
        read(0);
        require(
            StockLedger.open(player)
                .find(bar[1]) == null && incoming[0] == 0
                && incoming[1] == 0,
            "no implicit order");
        require(window.action(window.revision, StockUI.Request.PLAN), "preview " + Arrays.toString(lines));
    }

    @Override
    public boolean getAsBoolean() {
        try {
            return advance();
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private boolean advance() throws IOException {
        if (phase == 0) {
            window = new StockUI.Opening(player, pos, drive, 1);
            int[] amounts = { 80, 24, 12 }, goals = { 128, 64, 16 };
            for (int i = 0; i < 3; i++) {
                require(window.edit(window.revision, i + 1, goals[i]), "save");
                MeStockSmoke.put(player, drive, bar[i + 1], amounts[i]);
            }
            MeStockSmoke.put(player, drive, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1), 47);
            MeStockSmoke.put(player, drive, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Copper, 1), 40);
            MeStockSmoke.put(player, drive, ingot(Materials.Tin, 1), 1);
            MeStockSmoke.put(player, drive, bar[8], 3);
            MeStockSmoke.put(player, drive, new ItemStack(Items.reeds), 1);
            MeStockSmoke.put(player, drive, new ItemStack(Items.paper).setStackDisplayName("other"), 1);
            MeStockSmoke.put(player, drive, new ItemStack(Items.paper), 1);
            circuit = bar[3];
            bar[3] = new ItemStack(Items.brick);
            window = new StockUI.Opening(player, pos, drive, 1);
            require(
                window.edit(window.revision, 2, 0) && window.edit(window.revision, 1, 80)
                    && window.edit(window.revision, 2, 24)
                    && window.edit(window.revision, 3, 5),
                "five from lots of two or four");
            phase = -23;
            plan();
            return false;
        }
        read(0);
        if (Arrays.asList(lines)
            .contains(Line.CALCULATING)) return false;
        if (phase == -23) {
            require(
                lines[0] == Line.NONE && lines[1] == Line.NONE
                    && lines[2] == Line.READY
                    && (production == 6 || production == 8),
                "whole AE output " + production + " " + Arrays.toString(lines));
            withdraw(Materials.Copper, 35);
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .remaining() == StockLedger.LIMIT,
                "five inputs cannot pay for the displayed lot");
            MeStockSmoke.put(player, drive, ingot(Materials.Copper, 1), 35);
            System.out.println("GTIE PASS: S3s need five, AE quoted " + production + ", five inputs denied");
            bar[3] = circuit;
            window = new StockUI.Opening(player, pos, drive, 1);
            require(
                window.edit(window.revision, 0, 0) && window.edit(window.revision, 0, 0)
                    && window.edit(window.revision, 0, 0)
                    && window.edit(window.revision, 8, 4)
                    && window.edit(window.revision, 6, 1)
                    && window.edit(window.revision, 7, 1),
                "short ingredient first");
            phase = -20;
            plan();
            return false;
        }
        if (phase == -20) {
            require(
                held[0] == 3 && lines[0] == Line.READY && lines[1] == Line.DEPENDENT && lines[2] == Line.DEPENDENT,
                "protect the paper delivery count " + Arrays.toString(lines));
            require(
                window.edit(window.revision, 0, 0) && window.edit(window.revision, 1, 0)
                    && window.edit(window.revision, 8, 4)
                    && window.edit(window.revision, 7, 1),
                "consumer first");
            phase = -21;
            plan();
            return false;
        }
        if (phase == -21) {
            require(
                held[1] == 3 && lines[0] == Line.READY && lines[1] == Line.DEPENDENT && lines[2] == Line.READY,
                "second consumer can still use the spare CPU " + Arrays.toString(lines));
            require(window.action(window.revision, StockUI.Request.SINGLE, 1), "choose the paper order first");
            phase = -22;
            return false;
        }
        if (phase == -22) {
            require(
                lines[0] == Line.DEFERRED && lines[1] == Line.READY
                    && lines[2] == Line.DEFERRED
                    && held[1] == 3
                    && StockLedger.open(player)
                        .remaining() == StockLedger.LIMIT,
                "single goal without submission");
            System.out.println("GTIE PASS: S3r separate dependent orders both ways, reuse CPU and switch first job");
            require(
                window.edit(window.revision, 0, 0) && window.edit(window.revision, 1, 0)
                    && window.edit(window.revision, 8, 2)
                    && window.edit(window.revision, 6, 1)
                    && window.edit(window.revision, 7, 1),
                "covered ingredient first");
            phase = -18;
            plan();
            return false;
        }
        if (phase == -18 || phase == -19) {
            require(
                held[0] == 3 && lines[1] == Line.READY
                    && lines[2] == Line.READY
                    && Arrays.equals(debits, new long[] { 2, 0, 0 }),
                "two ready rows spend two exact samples");
            if (phase == -18) {
                require(window.edit(window.revision, 8, 1), "one spare covers goal");
                phase = -19;
                plan();
                return false;
            }
            // Both jobs still fit. Only the effect on the covered goal has changed.
            withdrawPaper();
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .remaining() == StockLedger.LIMIT,
                "changed reserve revokes approval");
            withdrawPaper();
            require(
                window.edit(window.revision, 0, 0) && window.edit(window.revision, 8, 1),
                "covered ingredient last");
            phase = -15;
            plan();
            return false;
        }
        if (phase == -15) {
            require(held[2] == 1 && Arrays.equals(debits, new long[] { 0, 0, 1 }), "blocked row spends nothing");
            require(
                lines[0] == Line.READY && lines[1] == Line.SHARED_INPUT
                    && missing != null
                    && missing.missing == 1
                    && missing.tagged()
                    && missing.sample.getItem() == Items.paper
                    && !missing.sample.hasTagCompound()
                    && missing.hotbarSlot() == 9,
                "one matching input, two variants excluded " + Arrays.toString(lines));
            require(window.action(window.revision, StockUI.Request.SINGLE, 1), "choose second tagged recipe");
            phase = -16;
            return false;
        }
        if (phase == -16) {
            require(lines[0] == Line.DEFERRED && lines[1] == Line.READY, "second job fits alone");
            require(Arrays.equals(debits, new long[] { 0, 0, 1 }), "single review only");
            System.out.println(
                "GTIE PASS: S3q covered ingredient first and last, two ready, surplus, withdrawal and one selected");
            withdrawPaper();
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .remaining() == StockLedger.LIMIT,
                "tagged withdrawal invalidates approval");
            System.out.println(
                "GTIE PASS: S3o one tagged input, exact hotbar slot, private tag, withdrawal blocks confirmation");
            require(
                window.edit(window.revision, 0, 0) && window.edit(window.revision, 0, 0)
                    && window.edit(window.revision, 0, 0)
                    && window.edit(window.revision, 2, 64)
                    && window.edit(window.revision, 5, 4)
                    && window.edit(window.revision, 3, 16),
                "mixed targets");
            MeStockSmoke.put(player, drive, ingot(Materials.Copper, 1), 8);
            MeStockSmoke.put(player, drive, ingot(Materials.Zinc, 1), 12);
            phase = -17;
            plan();
            return false;
        }
        if (phase == -17) {
            require(
                lines[0] == Line.READY && lines[1] == Line.MISSING_INPUT
                    && missing != null
                    && missing.missing == 3
                    && StockTargets.matches(missing.sample, ingot(Materials.Tin, 1)),
                "only tin missing before withdrawal " + Arrays.toString(lines));
            withdraw(Materials.Copper, 8);
            withdraw(Materials.Zinc, 12);
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .remaining() == StockLedger.LIMIT,
                "new shortages revoke stale subset");
            phase = -9;
            plan();
            return false;
        }
        if (phase == -9) {
            require(
                lines[0] == Line.READY && lines[1] == Line.SHARED_INPUTS && shortages != null,
                "wire plus blocked pattern " + Arrays.toString(lines));
            checkGap(Materials.Tin, 3);
            checkGap(Materials.Zinc, 12);
            checkGap(Materials.Copper, 8);
            System.out.println("GTIE PASS: S3p tin gap unchanged, new copper and zinc gaps require fresh approval");
            StockReview review = new StockReview(2, true);
            require(
                review.add(0, new StockReview.Row(new StockPlan(24, 0, 1), 64, lines[0]))
                    && review.add(1, new StockReview.Row(new StockPlan(0, 0, 1), 4, lines[1], shortages, null))
                    && review.total() == 40
                    && review.enabled(true),
                "only wire eligible");
            checkMultiplePacket();
            StockInput changed = shortages[StockTargets.matches(shortages[2].sample, ingot(Materials.Copper, 1)) ? 1
                : 2];
            MeStockSmoke.put(player, drive, changed.sample, 1);
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .find(bar[2]) == null,
                "later ingredient changed before confirmation");
            require(
                window.edit(window.revision, 2, 0) && window.edit(window.revision, 1, 0)
                    && window.edit(window.revision, 0, 0)
                    && window.edit(window.revision, 1, 128)
                    && window.edit(window.revision, 2, 64)
                    && window.edit(window.revision, 3, 16),
                "restore original targets");
            System.out.println("GTIE PASS: S3j 3 tin, 12 zinc and 8 shared copper short, stale approval blocked");
            replaceTail(4, 60, 2, 64);
            phase = -10;
            plan();
            return false;
        }
        if (phase == -10) {
            require(
                lines[0] == Line.MISSING_INPUT && lines[1] == Line.MISSING_INPUT && lines[2] == Line.READY,
                "two steel jobs and wire " + Arrays.toString(lines));
            MeStockSmoke.put(player, drive, ingot(Materials.Steel, 1), 1);
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM) && StockLedger.open(player)
                    .find(bar[2]) == null,
                "steel changed before wire approval");
            withdraw(Materials.Steel, 1);
            System.out
                .println("GTIE PASS: S3k 47 steel, 48 plates and 60 rods need 61 more, stale wire approval denied");
            replaceTail(2, 64, 3, 16);
            phase = -1;
            plan();
            return false;
        }
        // The plate job is one ingot short while the wire job is ready. Neither may start on preview.
        if (phase == -1) {
            ItemStack ingot = GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1);
            require(
                lines[0] == Line.MISSING_INPUT && lines[1] == Line.READY
                    && missing != null
                    && missing.missing == 1
                    && StockTargets.matches(missing.sample, ingot)
                    && held[0] == 80
                    && incoming[0] == 0,
                "one missing ingot " + Arrays.toString(lines));
            checkInputPacket(ingot);
            StockReview review = new StockReview(2, true);
            require(
                review.add(0, new StockReview.Row(new StockPlan(80, 0, 6), 128, lines[0], missing))
                    && review.enabled(false)
                    && !review.enabled(true)
                    && review.rows[0].units(false) == 0,
                "recalculate only");
            require(
                review.add(1, new StockReview.Row(new StockPlan(24, 0, 1), 64, lines[1])) && !review.enabled(false)
                    && review.enabled(true)
                    && review.total() == 40,
                "only wire ready");
            StockLedger ledger = StockLedger.open(player);
            require(
                ledger.find(bar[1]) == null && ledger.find(bar[2]) == null && incoming[1] == 0,
                "simulation submitted");
            System.out.println("GTIE PASS: S3e one missing steel ingot, wire ready, no implicit order");
            MeStockSmoke.put(player, drive, ingot, 1);
            require(
                !window.action(window.revision, StockUI.Request.CONFIRM),
                "top-up before refresh must block wire-only consent");
            phase = -5;
            plan();
            return false;
        }
        if (phase == -5) {
            require(
                lines[0] == Line.READY && lines[1] == Line.READY && incoming[0] == 0 && incoming[1] == 0,
                "mixed quote renewed");
            StockLedger ledger = StockLedger.open(player);
            require(ledger.find(bar[1]) == null && ledger.find(bar[2]) == null, "renewal did not submit");
            System.out.println("GTIE PASS: S3h mixed top-up blocks stale consent, 48 plates and 40 wire ready");
            withdraw(Materials.Steel, 1);
            replaceTail(4, 12, 3, 16);
            phase = -6;
            plan();
            return false;
        }
        if (phase == -6 || phase == -7) {
            int plate = phase == -6 ? 0 : 1;
            ItemStack steel = GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1);
            require(
                lines[plate] == Line.SHARED_INPUT && lines[1 - plate] == Line.READY
                    && held[plate] == 80
                    && missing != null
                    && missing.missing == 13
                    && StockTargets.matches(missing.sample, steel),
                "47 steel, 12 rods and 48 plates " + Arrays.toString(lines));
            StockReview review = new StockReview(2, true);
            for (int i = 0; i < 2; i++) {
                require(
                    review.add(
                        i,
                        i == plate ? new StockReview.Row(new StockPlan(80, 0, 6), 128, lines[i], missing)
                            : new StockReview.Row(new StockPlan(0, 0, 1), 12, lines[i])),
                    "shared review");
            }
            require(review.total() == 12 && review.enabled(true) && !review.enabled(false), "only rods ready");
            if (phase == -6) {
                StockReview invalid = new StockReview(1, true);
                require(!invalid.add(0, review.rows[0]), "shared shortage without ready row");
                require(window.edit(window.revision, 0, 0), "put rods first");
                require(window.edit(window.revision, 1, 0), "remove circuit");
                require(window.edit(window.revision, 1, 128) && window.edit(window.revision, 3, 16), "restore goals");
                phase = -7;
            } else {
                MeStockSmoke.put(player, drive, steel, 13);
                require(!window.action(window.revision, StockUI.Request.CONFIRM), "reject stale rods-only consent");
                phase = -8;
            }
            plan();
            return false;
        }
        if (phase == -8) {
            StockLedger ledger = StockLedger.open(player);
            require(
                lines[0] == Line.READY && lines[1] == Line.READY
                    && incoming[0] == 0
                    && incoming[1] == 0
                    && ledger.find(bar[1]) == null
                    && ledger.find(bar[4]) == null,
                "both fit without submitting");
            System.out.println("GTIE PASS: S3i 47 steel, 12 rods and 48 plates, 13 missing both orders, one refill");
            require(window.edit(window.revision, 0, 0) && window.edit(window.revision, 1, 680), "resize plates");
            require(
                window.edit(window.revision, 1, 0) && window.edit(window.revision, 2, 64)
                    && window.edit(window.revision, 3, 16),
                "restore wire and circuit");
            MeStockSmoke.put(player, drive, GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1), 540);
            phase = -2;
            plan();
            return false;
        }
        if (phase == -2) {
            // 600 inputs and 600 outputs fit the sum of both 1k CPUs but no individual CPU.
            require(
                lines[0] == Line.CPU_SMALL && lines[1] == Line.READY
                    && capacity != null
                    && capacity.required > 1024
                    && capacity.required <= 2048
                    && capacity.available == 1024
                    && held[0] == 80
                    && incoming[0] == 0
                    && incoming[1] == 0,
                "one CPU only " + Arrays.toString(lines)
                    + " "
                    + (capacity == null ? "-" : capacity.required + "/" + capacity.available));
            require(!window.action(window.revision - 1, StockUI.Request.CONFIRM), "no stale approval");
            IAEItemStack steel = AEApi.instance()
                .storage()
                .createItemStack(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1));
            require(
                MeStockSmoke.monitor(drive)
                    .getStorageList()
                    .findPrecise(steel)
                    .getStackSize() == 600,
                "no debit");
            IAEItemStack removed = MeStockSmoke.monitor(drive)
                .extractItems(
                    steel.setStackSize(552),
                    Actionable.MODULATE,
                    new PlayerSource(player, (IActionHost) drive));
            require(removed != null && removed.getStackSize() == 552, "restore 48 ingots");
            require(window.edit(window.revision, 1, 128), "resize without submitting");
            System.out.println(
                "GTIE PASS: S3f " + capacity.required
                    + " bytes over two separate 1024 CPUs, wire ready, stale approval denied");
            // Plate and rod jobs both fit individually. A blocked rod must leave CPU two for wire.
            replaceTail(4, 12, 2, 64);
            phase = -3;
            plan();
            return false;
        }
        if (phase == -3) {
            ItemStack steel = GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1);
            require(
                lines[0] == Line.READY && lines[1] == Line.SHARED_INPUT
                    && lines[2] == Line.READY
                    && missing != null
                    && missing.missing == 12
                    && StockTargets.matches(steel, missing.sample),
                "48 steel for plates, 12 short for rods, wire eligible " + Arrays.toString(lines));
            MeStockSmoke.put(player, drive, steel, 12);
            require(!window.action(window.revision, StockUI.Request.CONFIRM), "top-up invalidates partial review");
            phase = -4;
            plan();
            return false;
        }
        if (phase == -4) {
            require(
                lines[0] == Line.READY && lines[1] == Line.READY && lines[2] == Line.CPU_ASSIGNED,
                "wire lacks its own CPU");
            checkSelectionPacket();
            long prior = window.revision;
            require(
                !window.action(prior, StockUI.Request.SINGLE, 3) && !window.action(prior, StockUI.Request.SINGLE, -1)
                    && !window.action(prior - 1, StockUI.Request.SINGLE, 2)
                    && window.action(prior, StockUI.Request.SINGLE, 2)
                    && !window.action(prior, StockUI.Request.CONFIRM),
                "replace quote, no stale submission");
            phase = -13;
            return false;
        }
        if (phase == -13) {
            require(
                lines[0] == Line.DEFERRED && lines[1] == Line.DEFERRED
                    && lines[2] == Line.READY
                    && StockLedger.open(player)
                        .remaining() == StockLedger.LIMIT
                    && window.targets.same(StockTargets.read(player)),
                "only wire, no debit or edit");
            long single = window.revision;
            require(
                window.action(single, StockUI.Request.PLAN) && !window.action(single, StockUI.Request.CONFIRM),
                "replace single with all");
            phase = -14;
            return false;
        }
        if (phase == -14) {
            System.out
                .println("GTIE PASS: S3n choose wire over steel pair, stale, bounds, retained targets and back to all");
            require(
                lines[0] == Line.READY && lines[1] == Line.READY && lines[2] == Line.CPU_ASSIGNED,
                "both steel rows fit exactly " + Arrays.toString(lines));
            IAEItemStack steel = AEApi.instance()
                .storage()
                .createItemStack(GTOreDictUnificator.get(OrePrefixes.ingot, Materials.Steel, 1));
            IAEItemStack withdrawn = MeStockSmoke.monitor(drive)
                .extractItems(
                    steel.setStackSize(12),
                    Actionable.MODULATE,
                    new PlayerSource(player, (IActionHost) drive));
            require(
                withdrawn != null && withdrawn.getStackSize() == 12
                    && !window.action(window.revision, StockUI.Request.CONFIRM)
                    && MeStockSmoke.monitor(drive)
                        .getStorageList()
                        .findPrecise(steel)
                        .getStackSize() == 48,
                "shared stock changed before confirm");
            StockLedger ledger = StockLedger.open(player);
            require(
                ledger.find(bar[1]) == null && ledger.find(bar[2]) == null && ledger.find(bar[4]) == null,
                "no shared submission");
            replaceTail(2, 64, 3, 16);
            phase = -11;
            plan();
            System.out
                .println("GTIE PASS: S3g 48 steel, 12 short, wire ready, top-up and withdrawal invalidate approval");
            return false;
        }
        if (phase == -11 || phase == -12) {
            StockLedger ledger = StockLedger.open(player);
            boolean first = phase == -11;
            require(
                lines[0] == Line.READY && lines[1] == (first ? Line.READY : Line.RECEIPT_LIMIT)
                    && lines[2] == Line.NONE,
                "receipt budget " + Arrays.toString(lines));
            long other = ((MeStock) MeStock.bind(drive, player)).inspect(window.targets).storage ^ 1L;
            int start = first ? 0 : StockLedger.LIMIT - 1;
            int end = first ? StockLedger.LIMIT - 1 : StockLedger.LIMIT;
            require(ledger.remaining() == StockLedger.LIMIT - start, "free slots before change");
            for (int i = start; i < end; i++) cancelled(ledger, other, i);
            require(!window.action(window.revision, StockUI.Request.CONFIRM), "journal changed before consent");
            ledger = StockLedger.open(player);
            require(
                ledger.remaining() == StockLedger.LIMIT - end && ledger.find(bar[1]) == null
                    && ledger.find(bar[2]) == null,
                "no partial submission on stale receipt capacity");
            if (first) {
                phase = -12;
            } else {
                read(0);
                require(
                    lines[0] == Line.RECEIPT_LIMIT && lines[1] == Line.RECEIPT_LIMIT
                        && !window.action(window.revision, StockUI.Request.PLAN),
                    "full journal disables planning");
                for (int i = 0; i < end; i++) {
                    StockLedger.Entry entry = ledger.find(receiptSample(i));
                    require(
                        entry.storage == other && entry.outcome == StockLedger.Outcome.CANCELLED
                            && entry.job.equals("cancelled-" + i),
                        "only staged cancellations");
                    ledger.retire(entry);
                }
                window = new StockUI.Opening(player, pos, drive, 1);
                System.out.println(
                    "GTIE PASS: S3l 31 and 32 receipts on another grid, no partial debit, full journal and recovery");
                phase = 1;
            }
            plan();
            return false;
        }
        require(
            lines[0] == Line.READY && lines[1] == Line.READY && lines[2] == Line.NONE,
            "two eligible " + phase + " " + Arrays.toString(lines));
        if (phase == 1) {
            player.capabilities.allowEdit = false;
            require(!window.action(window.revision, StockUI.Request.CONFIRM), "permission revoked");
            StockUI.Opening denied = new StockUI.Opening(player, pos, drive, 1);
            require(!denied.action(denied.revision, StockUI.Request.SINGLE, 1), "selection without edit access");
            player.capabilities.allowEdit = true;
            window = new StockUI.Opening(player, pos, drive, 1);
            plan();
        } else if (phase == 2) {
            MeStockSmoke.put(player, drive, bar[1], 6);
            require(!window.action(window.revision, StockUI.Request.CONFIRM), "changed stock");
            plan();
        } else if (phase == 3) {
            require(!window.action(window.revision, StockUI.Request.REFUSED), "cannot invent a refusal");
            refuseAtCpu(window, 0);
            refuseAtCpu(window, 1);
            long original = window.revision;
            require(
                window.action(original, StockUI.Request.CONFIRM) && !window.action(original, StockUI.Request.CONFIRM),
                "one submission attempt");
            read(0);
            require(
                lines[0] == Line.REJECTED && lines[1] == Line.REJECTED
                    && lines[2] == Line.NONE
                    && StockLedger.open(player)
                        .remaining() == StockLedger.LIMIT,
                "explicit CPU refusals, no intents");
            long revision = window.revision;
            require(
                window.action(revision, StockUI.Request.REFUSED) && !window.action(revision, StockUI.Request.CONFIRM),
                "recalculate only, no replay");
        } else {
            long consent = window.revision;
            require(
                window.action(consent, StockUI.Request.CONFIRM) && !window.action(consent, StockUI.Request.CONFIRM),
                "confirm exactly once");
            StockLedger ledger = StockLedger.open(player);
            StockLedger.Entry a = ledger.find(bar[1]), b = ledger.find(bar[2]);
            require(
                a != null && b != null
                    && a.outcome == StockLedger.Outcome.WATCHING
                    && b.outcome == StockLedger.Outcome.WATCHING
                    && !a.job.isEmpty()
                    && !b.job.isEmpty()
                    && !a.job.equals(b.job)
                    && a.expected == 128
                    && b.expected == 64
                    && ledger.find(bar[3]) == null,
                "distinct receipts");
            checkProgress(a, b);
            System.out.println("GTIE PASS: S3m two CPU refusals, fresh approval, exact progress and no replay");
            // Simulate a stop between durable intent and AE reply. Neither a reopen nor an old packet can retry it.
            ledger.reserve(bar[3], a.storage, 16);
            window = new StockUI.Opening(player, pos, drive, 1);
            read(2);
            require(
                !window.action(consent, StockUI.Request.CONFIRM)
                    && !window.action(window.revision, StockUI.Request.PLAN)
                    && !window.action(window.revision, StockUI.Request.SINGLE, 0)
                    && !window.action(window.revision, StockUI.Request.SINGLE, 2)
                    && lines[0] == Line.TRACKED
                    && lines[1] == Line.TRACKED
                    && lines[2] == Line.CHECK
                    && Arrays.equals(held, new long[] { 86, 24, 12 })
                    && Arrays.equals(incoming, new long[] { 42, 40, 0 }),
                "reopen " + Arrays.toString(lines) + " " + Arrays.toString(incoming));
            checkUnlisted(a, b);
            System.out
                .println("GTIE PASS: ME orders 42/40, two IDs, stale plan, denial, replay and unresolved receipt");
            return true;
        }
        phase++;
        return false;
    }

    private void checkSelectionPacket() {
        StockUI.Sync sync = new StockUI.Sync(window, true);
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            packet.writeLong(window.revision);
            sync.readOnServer(7, packet);
            require(packet.readableBytes() == 8, "missing row");
            packet.writeByte(2);
            packet.writeByte(0);
            sync.readOnServer(7, packet);
            require(packet.readableBytes() == 10, "extra row");
            packet.writerIndex(9);
            new StockUI.Sync(window, false).readOnServer(7, packet);
            require(packet.readableBytes() == 9, "no local orders");
            sync.readOnServer(7, packet);
            require(!packet.isReadable(), "one ME row");
            packet.readerIndex(0);
            sync.readOnServer(7, packet);
            require(packet.readableBytes() == 9, "pending command kept");
        } finally {
            packet.release();
        }
    }

    private static void checkProgress(StockLedger.Entry a, StockLedger.Entry b) {
        StockPlan initial = new StockPlan(86, 42, 6);
        StockPlan progress = new StockPlan(92, 36, 6);
        StockDelivery start = new StockDelivery(a, initial, true, true, 0);
        StockDelivery next = new StockDelivery(a, progress, true, true, 6);
        require(start.advanced(next, initial, progress), "matched CPU and stock");
        require(
            !next.advanced(start, progress, initial)
                && !start.advanced(new StockDelivery(b, progress, true, true, 6), initial, progress)
                && !start.advanced(new StockDelivery(a, progress, true, true, 5), initial, progress)
                && !start.advanced(new StockDelivery(a, progress, true, true, -1), initial, progress)
                && !start.advanced(next, initial, new StockPlan(92, 36, 1))
                && !start.advanced(next, initial, new StockPlan(93, 36, 6))
                && !start.advanced(next, initial, new StockPlan(91, 36, 6)),
            "unsafe delivery drift");
    }

    private StockDelivery[] deliveries(int count) {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            window.write(packet);
            require(packet.readLong() == window.revision, "receipt revision");
            packet.skipBytes(12);
            int goals = packet.readUnsignedByte();
            require(goals == window.targets.rows.size(), "independent target count");
            packet.skipBytes(1 + 40 * goals);
            require(
                packet.readUnsignedByte() == count && packet.readableBytes() == count * StockDelivery.BYTES,
                "bounded receipts");
            StockDelivery[] deliveries = new StockDelivery[count];
            for (int i = 0; i < count; i++) {
                deliveries[i] = StockDelivery.read(packet);
                require(deliveries[i] != null, "receipt payload");
            }
            return deliveries;
        } finally {
            packet.release();
        }
    }

    private void checkUnlisted(StockLedger.Entry plate, StockLedger.Entry wire) throws IOException {
        MeStockSmoke.put(player, drive, bar[3], 4);
        read(2);
        require(held[2] == 16 && lines[2] == Line.CHECK, "stock cannot identify an interrupted submission");
        StockDelivery[] active = deliveries(2);
        require(
            active[0].ordered == 42 && active[0].reported == 0
                && active[1].ordered == 40
                && active[1].reported == 0
                && active[0].held == 86
                && active[1].held == 24,
            "own lots, not grid totals");
        require(window.edit(window.revision, 0, 0), "forget without cancelling");
        StockDelivery first = deliveries(2)[0];
        require(
            first.state == Line.TRACKED && first.ordered == 42
                && first.reported == 0
                && StockTargets.matches(first.sample, bar[1])
                && first.held == 86
                && first.incoming == 42
                && first.expected == 128,
            "plate outside targets");
        require(!window.acknowledge(window.revision, 0), "active job protected");
        require(window.edit(window.revision, 0, 0) && window.edit(window.revision, 0, 0), "empty goals");
        StockLedger ledger = StockLedger.open(player);
        // Simulate a completed, unlisted receipt and a second, unrelated storage.
        ItemStack iron = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Iron, 1);
        ItemStack gold = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Gold, 1);
        ledger.accepted(ledger.reserve(iron, plate.storage, 1), "returned");
        ledger.accepted(ledger.reserve(gold, plate.storage + 1, 3), "other");
        MeStockSmoke.put(player, drive, iron, 1);
        window = new StockUI.Opening(player, pos, drive, 1);
        require(
            deliveries(4)[3].state == Line.CHECK && !window.acknowledge(window.revision, 3),
            "unattributed top-up cannot complete a job");
        StockLedger.Entry receipt = ledger.find(iron);
        ledger.watching(receipt, 0);
        require(
            !ledger.finish(plate.operation, receipt.storage, receipt.job, iron, 1, false)
                && !ledger.finish(receipt.operation, receipt.storage + 1, receipt.job, iron, 1, false)
                && !ledger.finish(receipt.operation, receipt.storage, plate.job, iron, 1, false)
                && !ledger.finish(receipt.operation, receipt.storage, receipt.job, gold, 1, false)
                && !ledger.finish(receipt.operation, receipt.storage, receipt.job, iron, 2, false),
            "foreign or incorrect evidence");
        require(
            ledger.finish(receipt.operation, receipt.storage, receipt.job, iron, 1, false)
                && !ledger.finish(receipt.operation, receipt.storage, receipt.job, iron, 1, false),
            "one event for exact order");
        StockDelivery[] rows = deliveries(4);
        require(
            rows[1].state == Line.TRACKED && rows[1].incoming == 40
                && rows[2].state == Line.CHECK
                && rows[3].state == Line.FILLED
                && rows[3].held == 1
                && StockTargets.matches(rows[3].sample, iron),
            "only this drive, two jobs, ambiguous intent, sufficient stock");
        require(!window.acknowledge(window.revision, 4), "bad index");
        deliveries(4);
        require(!window.acknowledge(window.revision, 2), "unknown receipt");
        deliveries(4);
        MeStockSmoke.put(player, drive, iron, 1);
        require(!window.acknowledge(window.revision, 3), "changed after display");
        require(deliveries(4)[3].held == 2, "changed count visible");
        player.capabilities.allowEdit = false;
        require(!window.acknowledge(window.revision, 3), "access revoked before acknowledgement");
        player.capabilities.allowEdit = true;
        window = new StockUI.Opening(player, pos, drive, 1);
        deliveries(4);
        long revision = window.revision;
        require(window.acknowledge(revision, 3) && !window.acknowledge(revision, 3), "clear exactly once");
        deliveries(3);
        ledger = StockLedger.open(player);
        require(
            ledger.find(iron) == null && ledger.find(gold) != null
                && ledger.find(bar[3]).job.isEmpty()
                && ledger.find(bar[1]).job.equals(plate.job)
                && ledger.find(bar[2]).job.equals(wire.job)
                && StockTargets.read(player).rows.isEmpty(),
            "other receipts untouched");
        require(
            !ledger.finish(receipt.operation, receipt.storage, receipt.job, null, 0, true),
            "late cancellation cannot restore an acknowledged receipt");
        require(
            !ledger.finish(plate.operation, plate.storage, plate.job, plate.sample, 41, false),
            "partial event cannot complete a larger lot");
        // Synthetic progress on a separate storage tests journal I/O without touching either live job.
        StockLedger.Entry other = ledger.find(gold);
        ledger.watching(other, 3);
        ledger.recordProgress(other.storage, entry -> 1);
        ledger.recordProgress(other.storage, entry -> 1);
        ledger.recordProgress(other.storage, entry -> 3);
        ledger.recordProgress(other.storage, entry -> 0);
        ledger = StockLedger.open(player);
        require(
            ledger.find(gold).observed == 1 && ledger.find(plate.sample).observed == 0,
            "checkpoint once per storage");
        require(ledger.finish(other.operation, other.storage, other.job, null, 0, true), "cancel partial");
        require(
            StockLedger.open(player)
                .find(gold).observed == 1,
            "last report survives cancellation");
        checkShortCompletion(iron, plate.storage);
        System.out.println("GTIE PASS: S3c two listed lots 0/42 and 0/40, hidden lot, partial event rejected");
        System.out.println("GTIE PASS: S3b two live observers, missing proof, wrong identity, replay and late event");
        System.out
            .println("GTIE PASS: S3a hidden jobs, wrong grid, uncertain intent, changed stock, access, receipt replay");
    }

    private void checkGap(Materials material, long missingUnits) {
        for (StockInput gap : shortages)
            if (StockTargets.matches(gap.sample, ingot(material, 1)) && gap.missing == missingUnits) return;
        throw new AssertionError("wrong shortage for " + material);
    }

    private void checkMultiplePacket() {
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            for (int count : new int[] { 0, 65, 255 }) {
                packet.writeByte(count);
                require(StockInput.readList(packet, 1) == null, "invalid refill size");
                packet.clear();
            }
            StockInput.writeList(packet, new StockInput[] { shortages[0] }, bar);
            packet.writerIndex(packet.writerIndex() - 1);
            require(StockInput.readList(packet, 1) == null, "truncated refill");
            packet.clear();
            StockInput.writeAll(packet, shortages, bar);
            packet.writerIndex(packet.writerIndex() - 1);
            require(StockInput.readAll(packet, true) == null, "truncated list");
            packet.clear();
            StockInput.writeAll(packet, new StockInput[] { shortages[0], shortages[0] }, bar);
            require(StockInput.readAll(packet, true) == null, "duplicate ingredient");
            for (int bad : new int[] { 0, 1, 65, 255 }) {
                packet.clear();
                packet.writeByte(bad);
                packet.writeZero(bad * StockInput.BYTES);
                require(StockInput.readAll(packet, true) == null, "bad count");
            }
        } finally {
            packet.release();
        }
    }

    private static void checkInputPacket(ItemStack ingot) {
        ItemStack tagged = ingot.copy();
        tagged.setStackDisplayName("private");
        ItemStack[] hotbar = { ingot, ingot.copy()
            .setStackDisplayName("other") };
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            StockInput.of(tagged, 2)
                .write(packet, hotbar);
            require(packet.readableBytes() == StockInput.BYTES, "no tag bytes");
            StockInput hidden = StockInput.read(packet);
            require(
                hidden != null && hidden.tagged()
                    && hidden.hotbarSlot() == 0
                    && !hidden.sample.hasTagCompound()
                    && hidden.missing == 2,
                "no variant match or tag disclosure");
            packet.readerIndex(0);
            packet.setShort(4, 11);
            require(StockInput.read(packet) == null, "invalid tag marker");
            packet.clear();
            StockInput.writeAll(
                packet,
                new StockInput[] { StockInput.of(ingot, 1), StockInput.of(tagged, 2), StockInput.of(hotbar[1], 3) },
                hotbar);
            StockInput[] variants = StockInput.readAll(packet, true);
            require(
                variants != null && variants.length == 3
                    && !variants[0].tagged()
                    && variants[1].tagged()
                    && variants[1].hotbarSlot() == 0
                    && variants[2].hotbarSlot() == 2
                    && !packet.isReadable(),
                "separate public and private inputs");
            packet.clear();
            StockInput.of(ingot, Long.MAX_VALUE)
                .write(packet, hotbar);
            require(
                packet.readableBytes() == StockInput.BYTES && StockInput.read(packet).missing == Long.MAX_VALUE,
                "full input count");
            packet.readerIndex(0);
            packet.setLong(8, 0);
            require(StockInput.read(packet) == null, "empty input");
            packet.readerIndex(0);
            packet.setLong(8, 1);
            packet.setInt(4, 32767);
            require(StockInput.read(packet) == null, "wildcard input");
            packet.readerIndex(0);
            packet.setInt(4, ingot.getItemDamage());
            packet.writerIndex(StockInput.BYTES - 1);
            require(StockInput.read(packet) == null, "truncated input");
        } finally {
            packet.release();
        }
    }

    private void checkShortCompletion(ItemStack iron, long storage) throws IOException {
        // Two iron plates remain from the earlier case. Simulate a separate four-plate job.
        StockLedger ledger = StockLedger.open(player);
        StockLedger.Entry entry = ledger.reserve(iron, storage, 6);
        ledger.accepted(entry, "short");
        ledger.watching(entry, 4);
        window = new StockUI.Opening(player, pos, drive, 1);
        require(deliveries(4)[3].state == Line.CHECK && !window.acknowledge(window.revision, 3), "missing event");
        require(ledger.finish(entry.operation, storage, entry.job, iron, 4, false), "exact return");
        StockDelivery row = deliveries(4)[3];
        require(row.state == Line.COMPLETE_SHORT && row.held == 2 && row.reported == 4 && row.canClear(), "short");
        PacketBuffer packet = new PacketBuffer(Unpooled.buffer());
        try {
            row.write(packet);
            packet.setLong(13, row.expected);
            require(StockDelivery.read(packet) == null, "impossible short count");
            packet.readerIndex(0);
            packet.setLong(13, row.held);
            packet.setLong(21, 1);
            require(StockDelivery.read(packet) == null, "incoming cannot be acknowledged");
        } finally {
            packet.release();
        }
        MeStockSmoke.put(player, drive, iron, 1);
        require(!window.acknowledge(window.revision, 3), "still short but count changed");
        require(deliveries(4)[3].held == 3, "updated count");
        player.capabilities.allowEdit = false;
        require(!window.acknowledge(window.revision, 3), "short with access revoked");
        player.capabilities.allowEdit = true;
        bar[4] = iron.copy();
        window = new StockUI.Opening(player, pos, drive, 1);
        require(window.edit(window.revision, 4, 6), "relist");
        require(deliveries(4)[3].state == Line.COMPLETE_SHORT, "short still visible");
        require(!window.action(window.revision, StockUI.Request.CONFIRM), "no prior review");
        deliveries(4);
        long revision = window.revision;
        require(window.acknowledge(revision, 3) && !window.acknowledge(revision, 3), "acknowledge only once");
        deliveries(3);
        ledger = StockLedger.open(player);
        require(ledger.find(iron) == null && ledger.find(bar[3]).job.isEmpty(), "only proven receipt removed");
        require(window.edit(window.revision, 0, 0), "restore goals");
        bar[4] = null;
        System.out.println("GTIE PASS: S3d below threshold, listed and removed, changed count, denial, replay");
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError("ME orders " + message);
    }
}
