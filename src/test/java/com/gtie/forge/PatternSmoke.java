package com.gtie.forge;

import java.lang.reflect.Proxy;
import java.util.EnumSet;

import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.InventoryBasic;
import net.minecraft.item.ItemBlock;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.network.PacketBuffer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.util.ForgeDirection;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternPage.State;
import com.gtie.forge.PatternUI.Source;
import com.gtie.forge.PatternUI.WatchMode;

import appeng.api.AEApi;
import appeng.api.config.Actionable;
import appeng.api.config.SecurityPermissions;
import appeng.api.definitions.ITileDefinition;
import appeng.api.implementations.ICraftingPatternItem;
import appeng.api.networking.crafting.ICraftingGrid;
import appeng.api.networking.crafting.ICraftingPatternDetails;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.ISecurityGrid;
import appeng.api.networking.security.PlayerSource;
import appeng.api.storage.data.IAEItemStack;
import appeng.tile.misc.TileInterface;
import appeng.util.Platform;
import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.BaseMetaTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.util.GTOreDictUnificator;
import gregtech.api.util.GTUtility;
import io.netty.buffer.Unpooled;

/** Isolated AE2 grid. Exercise real GT recipes, native pattern inventories, permissions and packet bounds. */
final class PatternSmoke {

    private final Pos pos;
    private final TileInterface iface, second;
    private final BaseMetaTileEntity host;
    private final ToolSmoke.Tester player;
    private final ItemStack blank;
    private final IInventory storage, patterns;
    private final boolean mixed;
    private int ticks;

    PatternSmoke(WorldServer world, int x, int y, int z, boolean pair) {
        this(world, x, y, z, pair, false);
    }

    PatternSmoke(WorldServer world, int x, int y, int z, boolean pair, boolean mixed) {
        this.mixed = mixed;
        x = (x & ~15) + 7;
        z = (z & ~15) + 7;
        pos = new Pos(world.provider.dimensionId, x, y, z);
        MeStockSmoke.place(world, x - 1, y, z);
        player = new ToolSmoke.Tester(world, mixed ? "P1c" : pair ? "P1b" : "P1");
        player.setPosition(x + .5, y + 1, z + .5);
        ItemStack[] bar = player.inventory.mainInventory;
        bar[4] = bar[0];
        player.inventory.currentItem = 4;
        bar[0] = ingot(Materials.Steel);
        bar[1] = mixed ? wire(false) : ingot(Materials.Copper);
        bar[2] = bar[0].copy();
        iface = place(world, x, y, z);
        host = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z);
        second = pair ? place(world, x, y, z + 1) : null;
        storage = iface.getInventoryByName("storage");
        patterns = iface.getInventoryByName("patterns");
        blank = AEApi.instance()
            .definitions()
            .materials()
            .blankPattern()
            .maybeStack(1)
            .get();
    }

    private TileInterface place(WorldServer world, int x, int y, int z) {
        boolean mill = mixed && z != pos.z;
        ItemStack stack = (mill ? ItemList.Machine_MV_Wiremill : ItemList.Machine_MV_Bender).get(1);
        require(
            world.isAirBlock(x + 1, y, z)
                && ((ItemBlock) stack.getItem()).placeBlockAt(stack, player, world, x + 1, y, z, 1, .5F, .5F, .5F, 0),
            "place MV machine");
        BaseMetaTileEntity host = (BaseMetaTileEntity) world.getTileEntity(x + 1, y, z);
        MTEBasicMachine machine = (MTEBasicMachine) host.getMetaTileEntity();
        require(machine.setMainFacing(ForgeDirection.SOUTH), "main face");
        host.setFrontFacing(ForgeDirection.NORTH);
        host.setInventorySlotContents(machine.getCircuitSlot(), GTUtility.getIntegratedCircuit(1));
        ITileDefinition definition = AEApi.instance()
            .definitions()
            .blocks()
            .iface();
        require(
            world.isAirBlock(x, y, z) && world.setBlock(
                x,
                y,
                z,
                definition.maybeBlock()
                    .get(),
                definition.maybeStack(1)
                    .get()
                    .getItemDamage(),
                3),
            "interface");
        TileInterface iface = (TileInterface) world.getTileEntity(x, y, z);
        iface.setSide(ForgeDirection.WEST);
        require(
            iface.getTargets()
                .equals(EnumSet.of(ForgeDirection.EAST)),
            "direction");
        return iface;
    }

    private static ItemStack ingot(Materials material) {
        return GTOreDictUnificator.get(OrePrefixes.ingot, material, 1);
    }

    private static ItemStack wire(boolean fine) {
        return GTOreDictUnificator
            .get(fine ? OrePrefixes.wireFine : OrePrefixes.wireGt01, Materials.Copper, fine ? 4 : 1);
    }

    private PatternUI.Offer offer() {
        PatternUI.Offer offer = BendingPatterns.bind(player, pos, iface);
        require(offer != null && offer.valid(player), "live grid and owner");
        return offer;
    }

    boolean tick() {
        ++ticks;
        if (ticks == 40) {
            if (second == null) exercise();
            else exercisePair();
        }
        if (ticks < 75) return false;
        if (second == null) verify(iface);
        else if (mixed) {
            verifyMixed(iface, second);
            verifyWireStock();
            PatternUI.Offer mixedOffer = offer();
            mixedOffer.preview();
            require(mixedOffer.layout(mixedOffer.pairedPreview()) == null, "no layout on Wiremill");
            require(mixedOffer.previewPlates(Source.PAIRED_INGOTS) == null, "no ME plate pair on Wiremill");
            require(mixedOffer.previewPlates(Source.PAIRED_TARGETS) == null, "no paired goals on Wiremill");
            System.out
                .println("GTIE PASS: P1c MV Bender + Wiremill, 1 copper wire to 4 fine, ME shortage 5 rounds to 8");
            return true;
        } else verifyPair(iface, second);
        ICraftingGrid crafting = iface.getGridNode(ForgeDirection.UNKNOWN)
            .getGrid()
            .getCache(ICraftingGrid.class);
        for (int i = 0; i < 2; i++) {
            ItemStack plate = GTOreDictUnificator
                .get(OrePrefixes.plate, i == 0 ? Materials.Steel : Materials.Copper, 1);
            require(
                crafting.getCraftingMultiPatterns()
                    .containsKey(
                        AEApi.instance()
                            .storage()
                            .createItemStack(plate)),
                "grid publication " + i);
        }
        require(
            offer().preview()
                .count() == 0,
            "no duplicate after publication");
        if (second == null) {
            exerciseChoice();
            exercisePlates();
            exerciseTargets();
        } else {
            exerciseLayout();
            exerciseMatches();
            exercisePairedGoals();
        }
        System.out.println(
            second != null
                ? "GTIE PASS: P1b two interfaces, published split, stale blanks, changed circuit, revoked owner, replay"
                : "GTIE PASS: P1 two real blanks, two published Bender patterns, stale, denied, duplicate, interrupted and replay");
        return true;
    }

    // Deliberately conflicting native processing patterns. The fixture never submits them to a CPU.
    private ItemStack variant(Materials material, int quantity, int yieldSize) {
        ItemStack encoded = patterns.getStackInSlot(0)
            .copy();
        ItemStack input = ingot(material), output = plate(Materials.Tin);
        input.stackSize = quantity;
        output.stackSize = yieldSize;
        NBTTagList in = new NBTTagList(), out = new NBTTagList();
        in.appendTag(Platform.writeItemStackToNBT(input, new NBTTagCompound()));
        out.appendTag(Platform.writeItemStackToNBT(output, new NBTTagCompound()));
        encoded.getTagCompound()
            .setTag("in", in);
        encoded.getTagCompound()
            .setTag("out", out);
        return encoded;
    }

    private void exerciseLayout() {
        IInventory to = second.getInventoryByName("patterns");
        IInventory otherStock = second.getInventoryByName("storage");
        ItemStack steel = patterns.getStackInSlot(0)
            .copy(),
            copper = to.getStackInSlot(0)
                .copy();
        PatternUI.Offer session = offer();
        PatternPage single = session.preview(), pair = session.pairedPreview();
        require(session.layout(single) == null, "pair only");
        PatternLayout plan = session.layout(pair);
        require(
            plan.lines.size() == 1 && plan.planned() == 1
                && plan.free == 8
                && plan.lines.get(0).from == 0
                && plan.lines.get(0).to == 1
                && ItemStack.areItemStacksEqual(plan.lines.get(0).output, plate(Materials.Steel)),
            "A1 to B2 without blanks");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            plan.write(buf);
            PatternLayout decoded = PatternLayout.read(buf);
            require(
                decoded.planned() == 1 && decoded.lines.get(0).to == 1
                    && ItemStack.areItemStacksEqual(decoded.lines.get(0).input, ingot(Materials.Steel)),
                "layout reply");
            buf.readerIndex(0);
            buf.setByte(3, 36);
            require(PatternLayout.read(buf) == null, "out of range target");
            PatternUI.Sync sync = new PatternUI.Sync(new PatternUI.Display(player, session, single, pair, 17));
            buf.clear();
            buf.writeLong(16);
            sync.readOnServer(19, buf);
            sync.detectAndSendChanges(false);
            buf.clear();
            buf.writeLong(17)
                .writeByte(1);
            sync.readOnServer(19, buf);
            sync.detectAndSendChanges(false);
        } finally {
            buf.release();
        }
        BaseMetaTileEntity b = (BaseMetaTileEntity) player.worldObj.getTileEntity(pos.x + 1, pos.y, pos.z + 1);
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(session.layout(pair) == null, "lost B access");
        b.setOwnerUuid(player.getUniqueID());
        int circuit = ((MTEBasicMachine) b.getMetaTileEntity()).getCircuitSlot();
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        require(session.layout(pair) == null, "stale selector");
        PatternUI.Offer changed = offer();
        changed.preview();
        require(
            changed.layout(changed.pairedPreview()).lines.get(0).status == PatternLayout.Status.TARGET,
            "incompatible B recipe");
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        to.setInventorySlotContents(1, steel.copy());
        require(session.layout(pair).lines.get(0).status == PatternLayout.Status.CONFLICT, "physical duplicate");
        for (int i = 1; i < 9; i++) to.setInventorySlotContents(i, copper.copy());
        require(session.layout(pair).lines.get(0).status == PatternLayout.Status.FULL, "capacity card required");
        to.setInventorySlotContents(4, null);
        to.setInventorySlotContents(8, null);
        patterns.setInventorySlotContents(2, variant(Materials.Tin, 1, 1));
        plan = session.layout(pair);
        require(
            plan.planned() == 2 && plan.lines.get(0).to == 4 && plan.lines.get(1).to == 8,
            "distinct active gaps in source order");
        patterns.setInventorySlotContents(2, null);
        for (int i = 1; i < 9; i++) to.setInventorySlotContents(i, null);
        require(
            storage.getStackInSlot(0) == null && otherStock.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(patterns.getStackInSlot(0), steel)
                && ItemStack.areItemStacksEqual(to.getStackInSlot(0), copper),
            "read only");
        System.out
            .println("GTIE PASS: P1q A1 B2, active gaps, duplicate, stale, denied, selector, packets, zero blanks");
    }

    private void exerciseMatches() {
        IInventory other = second.getInventoryByName("patterns");
        ItemStack steel = patterns.getStackInSlot(0)
            .copy(),
            copper = other.getStackInSlot(0)
                .copy();
        ItemStack alt = variant(Materials.Iron, 2, 3);
        other.setInventorySlotContents(1, alt.copy());
        storage.setInventorySlotContents(0, blank.copy());
        player.inventory.mainInventory[1] = ingot(Materials.Tin);
        player.inventory.mainInventory[2] = ingot(Materials.Silver);
        PatternUI.Offer stale = offer();
        stale.preview();
        PatternPage page = stale.pairedPreview();
        PatternPage.Row different = page.rows[1];
        require(
            page.count() == 1 && page.rows[0].state == State.CONFLICT
                && page.rows[0].existingSlot == 0
                && different.state == State.ALTERNATIVE
                && different.existingSlot == 37
                && different.slot == -1
                && different.existingInput.isItemEqual(ingot(Materials.Iron))
                && different.existingInput.stackSize == 2
                && different.existingYield == 3
                && page.rows[2].slot == 1,
            "A exact, B other input and yield, silver only");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int bytes = buf.readableBytes();
            require(page.same(PatternPage.read(buf, player.dimension)), "compared pattern packet");
            for (int i = 0; i < bytes; i++) {
                buf.setIndex(0, i);
                require(PatternPage.read(buf, player.dimension) == null, "truncated comparison");
            }
            // 29 byte pair header, 25 byte exact row, 24 byte recipe, location, input and yield.
            for (int offset : new int[] { 53, 78, 79, 86 }) {
                buf.setIndex(0, bytes);
                int old = buf.getUnsignedByte(offset);
                buf.setByte(offset, 99);
                require(PatternPage.read(buf, player.dimension) == null, "bad comparison field " + offset);
                buf.setByte(offset, old);
            }
        } finally {
            buf.release();
        }
        other.setInventorySlotContents(1, variant(Materials.Iron, 3, 3));
        require(
            stale.confirm(page) == 0 && ItemStack.areItemStacksEqual(blank, storage.getStackInSlot(0))
                && patterns.getStackInSlot(1) == null,
            "changed alternative blocks paid sibling");
        other.setInventorySlotContents(1, alt.copy());
        ItemStack substitute = alt.copy();
        substitute.getTagCompound()
            .setBoolean("substitute", true);
        other.setInventorySlotContents(2, substitute);
        PatternPage blocked = offer().preview();
        require(
            blocked.rows[1].state == State.AMBIGUOUS && blocked.rows[1].existingInput == null
                && blocked.rows[1].slot == -1
                && blocked.count() == 1,
            "substitution remains ambiguous");
        exerciseVariants(other, alt);
        other.setInventorySlotContents(2, null);
        PatternUI.Offer paid = offer();
        paid.preview();
        PatternPage fresh = paid.pairedPreview();
        require(
            page.same(fresh) && paid.confirm(fresh) == 1
                && paid.confirm(fresh) == 0
                && storage.getStackInSlot(0) == null
                && patterns.getStackInSlot(1) != null
                && ItemStack.areItemStacksEqual(steel, patterns.getStackInSlot(0))
                && ItemStack.areItemStacksEqual(copper, other.getStackInSlot(0))
                && ItemStack.areItemStacksEqual(alt, other.getStackInSlot(1)),
            "one new pattern, prior items preserved");
        System.out.println("GTIE PASS: P1g exact, alternative, ambiguous, stale, paired slots, one debit and replay");
    }

    private ICraftingPatternDetails details(ItemStack stack) {
        return ((ICraftingPatternItem) stack.getItem()).getPatternForItem(stack, player.worldObj);
    }

    private void exerciseVariants(IInventory other, ItemStack alt) {
        ItemStack exact = variant(Materials.Tin, 1, 1);
        other.setInventorySlotContents(2, exact.copy());
        PatternUI.Offer stale = offer();
        PatternPage solo = stale.preview();
        PatternPage page = stale.pairedPreview();
        PatternPage.Row row = page.rows[1];
        PatternVariants variants = row.variants;
        require(
            solo.rows[1].variants.get(0).slots.isEmpty() && solo.rows[1].variants.get(1).slots.isEmpty()
                && variants.size() == 2
                && row.hasMatch()
                && variants.get(0).slots.get(38)
                && variants.get(1).slots.get(37)
                && variants.get(1).input.stackSize == 2
                && variants.get(1).amount == 3
                && row.slot == -1
                && page.count() == 1,
            "one match and one alternative");

        // AE2 may also publish both local patterns, in either order and from more than one provider.
        PatternMatches repeated = new PatternMatches(
            java.util.Collections.singletonMap(
                AEApi.instance()
                    .storage()
                    .createItemStack(row.output),
                java.util.Arrays.asList(details(alt), details(exact), details(alt))));
        require(
            repeated.add(details(alt), 37) && repeated.add(details(exact), 38)
                && repeated.check(row, false)
                    .same(row)
                && repeated.check(row, true).state == State.CONFLICT,
            "deduplicate published copies, keep discovery protected");
        require(repeated.add(details(exact), 1), "local twin");
        PatternVariants copies = repeated.check(row, false).variants;
        require(
            copies.size() == 2 && copies.get(0).slots.get(1) && copies.get(0).slots.get(38) && !copies.same(variants),
            "preserve both exact destinations");

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int bytes = buf.readableBytes();
            require(page.same(PatternPage.read(buf, player.dimension)), "variant packet");
            for (int i = 0; i < bytes; i++) {
                buf.setIndex(0, i);
                require(PatternPage.read(buf, player.dimension) == null, "truncated variants");
            }
            // Pair header, first exact row and second recipe precede the variant count.
            int start = 29 + 25 + 24;
            for (int offset : new int[] { 0, 1, 8, 9, 10, 20 }) {
                buf.setIndex(0, bytes);
                int old = buf.getUnsignedByte(start + offset);
                buf.setByte(start + offset, offset == 20 ? 38 : 255);
                require(PatternPage.read(buf, player.dimension) == null, "bad variant field " + offset);
                buf.setByte(start + offset, old);
            }
        } finally {
            buf.release();
        }
        other.setInventorySlotContents(1, variant(Materials.Iron, 3, 3));
        require(
            stale.confirm(page) == 0 && patterns.getStackInSlot(1) == null
                && ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank)
                && ItemStack.areItemStacksEqual(other.getStackInSlot(2), exact),
            "variant changed before debit");
        other.setInventorySlotContents(1, alt.copy());
        other.setInventorySlotContents(2, variant(Materials.Iron, 2, 4));
        PatternPage.Row yields = offer().preview().rows[1];
        require(
            yields.state == State.VARIANTS && yields.slot == -1
                && yields.variants.size() == 2
                && !yields.hasMatch()
                && yields.variants.get(0).amount == 3
                && yields.variants.get(1).amount == 4,
            "different yields are alternatives, no arbitrary selection");
        System.out.println("GTIE PASS: P1j paired variants, repeated publication, slots, wire, stale input, no debit");
    }

    private PatternUI.Offer goalPair() {
        PatternUI.Offer result = offer();
        result.preview();
        require(
            result.pairedPreview()
                .canPairPlates(),
            "two program one Benders");
        return result;
    }

    private void exercisePairedGoals() {
        IInventory stock = second.getInventoryByName("storage"), other = second.getInventoryByName("patterns");
        TileEntity drive = player.worldObj.getTileEntity(pos.x - 1, pos.y, pos.z);
        BaseMetaTileEntity b = (BaseMetaTileEntity) player.worldObj.getTileEntity(pos.x + 1, pos.y, pos.z + 1);
        int selector = ((MTEBasicMachine) b.getMetaTileEntity()).getCircuitSlot();
        StockTargets original = StockTargets.read(player), goals = new StockTargets();
        require(goals.set(plate(Materials.Nickel), 2) && goals.set(plate(Materials.Copper), 4), "saved plates");
        goals.save(player);
        MeStockSmoke.put(player, drive, ingot(Materials.Nickel), 2);
        storage.setInventorySlotContents(0, blank.copy());
        stock.setInventorySlotContents(0, blank.copy());
        for (int i = 2; i < 9; i++) patterns.setInventorySlotContents(
            i,
            patterns.getStackInSlot(0)
                .copy());
        Source pair = Source.PAIRED_TARGETS;
        PatternUI.Offer stale = goalPair();
        require(stale.previewPlates(Source.TARGETS).rows[0].state == State.FULL, "A only stays full");
        PatternPage page = stale.previewPlates(pair);
        require(
            page.count() == 1 && page.toSecond(0)
                && page.rows[0].slot == 2
                && page.rows[1].existingSlot == 36
                && page.rows[1].state == State.CONFLICT,
            "only B3 for nickel, B1 already holds copper");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            require(page.same(PatternPage.read(buf, player.dimension)), "paired goals packet");
        } finally {
            buf.release();
        }
        patterns.setInventorySlotContents(8, null);
        require(stale.confirm(page, null, pair) == 0 && patterns.getStackInSlot(8) == null, "no reroute to A");
        patterns.setInventorySlotContents(
            8,
            patterns.getStackInSlot(0)
                .copy());
        PatternUI.Offer changed = goalPair();
        require(page.same(changed.previewPlates(pair)), "restored page");
        other.setInventorySlotContents(
            2,
            other.getStackInSlot(0)
                .copy());
        require(changed.confirm(page, null, pair) == 0 && other.getStackInSlot(3) == null, "B slot taken");
        other.setInventorySlotContents(2, null);
        PatternUI.Offer denied = goalPair();
        require(page.same(denied.previewPlates(pair)), "before owner loss");
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(denied.confirm(page, null, pair) == 0, "B owner lost");
        b.setOwnerUuid(player.getUniqueID());
        PatternUI.Offer circuit = goalPair();
        require(page.same(circuit.previewPlates(pair)), "before program change");
        b.setInventorySlotContents(selector, GTUtility.getIntegratedCircuit(2));
        require(circuit.confirm(page, null, pair) == 0, "B program changed");
        b.setInventorySlotContents(selector, GTUtility.getIntegratedCircuit(1));
        PatternUI.Offer adjusted = goalPair();
        require(page.same(adjusted.previewPlates(pair)), "before target change");
        original.save(player);
        require(adjusted.confirm(page, null, pair) == 0, "goals changed");
        goals.save(player);
        PatternUI.Offer paid = goalPair();
        require(
            page.same(paid.previewPlates(pair)) && paid.confirm(page, null, pair) == 1
                && paid.confirm(page, null, pair) == 0
                && stock.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(blank, storage.getStackInSlot(0))
                && other.getStackInSlot(2) != null
                && other.getStackInSlot(3) == null
                && goalPair().previewPlates(pair).rows[0].existingSlot == 38,
            "one local B blank, A untouched, paid nickel protected");
        patterns.setInventorySlotContents(8, null);
        stock.setInventorySlotContents(0, blank.copy());
        StockTargets batch = new StockTargets();
        require(
            batch.set(plate(Materials.Lead), 3) && batch.set(plate(Materials.Nickel), 2)
                && batch.set(plate(Materials.Zinc), 1),
            "cross-site goals");
        batch.save(player);
        MeStockSmoke.put(player, drive, ingot(Materials.Lead), 1);
        MeStockSmoke.put(player, drive, ingot(Materials.Zinc), 1);
        PatternUI.Offer split = goalPair();
        page = split.previewPlates(pair);
        require(
            page.count() == 2 && !page.toSecond(0)
                && page.rows[0].slot == 8
                && page.toSecond(2)
                && page.rows[2].slot == 3
                && split.confirm(page, null, pair) == 2
                && storage.getStackInSlot(0) == null
                && stock.getStackInSlot(0) == null
                && goalPair().previewPlates(pair)
                    .count() == 0,
            "paid prefix across both interfaces");
        original.save(player);
        System.out.println("GTIE PASS: P1h full A to B, changed slot, owner, selector, goals, replay and split batch");
        exercisePlacement(drive, b, stock, other);
        exercisePlateDiscovery(drive, b, stock, other);
        exercisePairedWatch(drive, b, stock, other);
    }

    private PatternUI.Offer watching(WatchMode expected) {
        PatternUI.Offer open = goalPair();
        require(open.watchMode(open.pairedPreview()) == expected, "pair watch " + expected);
        return open;
    }

    private void exercisePairedWatch(TileEntity drive, BaseMetaTileEntity b, IInventory stock, IInventory other) {
        Source source = Source.PAIRED_WATCHED;
        NBTTagCompound tags = player.getEntityData()
            .getCompoundTag("PlayerPersisted");
        PatternUI.Offer solo = goalPair();
        require(
            solo.watchMode(solo.preview()) == WatchMode.OFF && solo.toggleWatch(solo.previewPlates(Source.INGOTS)),
            "independent solo opt-in");
        NBTTagCompound single = (NBTTagCompound) tags.getCompoundTag(PlateWatch.KEY)
            .copy();
        stock.setInventorySlotContents(0, blank.copy());
        PatternUI.Offer start = watching(WatchMode.OFF);
        // The split restored lead at A9 and installed bronze at B8. Invar is still waiting for a blank.
        PatternPage deferred = start.previewPlates(Source.PAIRED_INGOTS);
        require(
            deferred.count() == 1 && deferred.rows[1].state == State.EMPTY
                && StockTargets.matches(plate(Materials.Invar), deferred.rows[0].output),
            "deferred invar after split");
        require(start.toggleWatch(deferred) && !start.toggleWatch(deferred), "opt in to the exact pair once");
        watching(WatchMode.RECENT);
        NBTTagCompound history = tags.getCompoundTag(PlateWatch.PAIR_KEY);
        require(
            history.getIntArray("site").length == 9 && history.getIntArray("seen").length == 1,
            "one reviewed material");
        MeStockSmoke.put(player, drive, ingot(Materials.Electrum), 1);
        PatternUI.Offer denied = watching(WatchMode.NEW);
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(denied.previewPlates(source) == null, "lost B before review");
        b.setOwnerUuid(player.getUniqueID());
        int[] sites = history.getIntArray("site")
            .clone();
        int[] moved = sites.clone();
        moved[8] ^= 1;
        history.setIntArray("site", moved);
        require(watching(WatchMode.REPLACE).previewPlates(source) == null, "different B face");
        history.setIntArray("site", sites);
        history.setInteger("version", 2);
        require(
            watching(WatchMode.HIDDEN).previewPlates(source) == null && history.getInteger("version") == 2,
            "unknown pair watch preserved");
        history.setInteger("version", 1);
        PatternUI.Offer open = goalPair();
        PatternUI.Display display = new PatternUI.Display(player, open, open.preview(), open.pairedPreview(), 52);
        require(display.watch == WatchMode.NEW && display.pairWatch == WatchMode.NEW, "two independent notices");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            PatternUI.INSTANCE.writeGuiData(display, buf);
            require(
                buf.readLong() == 52 && (buf.readUnsignedByte() & 127) == WatchMode.NEW.ordinal() * 9,
                "watch flags");
            PatternUI.Sync sync = new PatternUI.Sync(display);
            buf.clear();
            buf.writeLong(51);
            sync.readOnServer(18, buf);
            sync.detectAndSendChanges(false);
            buf.clear();
            buf.writeLong(52)
                .writeByte(1);
            sync.readOnServer(18, buf);
            sync.detectAndSendChanges(false);
        } finally {
            buf.release();
        }
        require(history.equals(tags.getCompoundTag(PlateWatch.PAIR_KEY)), "no premature read");
        PatternPage proposal = open.previewPlates(source);
        require(
            proposal.count() == 1 && proposal.toSecond(0)
                && proposal.rows[0].slot == 8
                && StockTargets.matches(plate(Materials.Electrum), proposal.rows[0].output)
                && open.previewPlates(source) == null
                && ItemStack.areItemStacksEqual(blank, stock.getStackInSlot(0))
                && other.getStackInSlot(8) == null,
            "one B9 prompt, no payment");
        ItemStack held = stock.decrStackSize(0, 1);
        require(open.confirm(proposal, null, source) == 0, "blank withdrawn");
        stock.setInventorySlotContents(0, held);
        PatternUI.Offer stale = watching(WatchMode.RECENT);
        require(proposal.same(stale.previewPlates(source)), "recover latest");
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(stale.confirm(proposal, null, source) == 0, "lost B after review");
        b.setOwnerUuid(player.getUniqueID());
        PatternUI.Offer pay = watching(WatchMode.RECENT);
        require(
            proposal.same(pay.previewPlates(source)) && pay.confirm(proposal, null, source) == 1
                && pay.confirm(proposal, null, source) == 0
                && stock.getStackInSlot(0) == null
                && StockTargets.matches(
                    plate(Materials.Electrum),
                    details(other.getStackInSlot(8)).getCondensedOutputs()[0].getItemStack()),
            "one local payment, no replay");
        PatternUI.Offer stop = watching(WatchMode.RECENT);
        require(
            stop.previewPlates(source).rows[0].state == State.EMPTY
                && stop.toggleWatch(stop.previewPlates(Source.PAIRED_INGOTS))
                && !tags.hasKey(PlateWatch.PAIR_KEY)
                && single.equals(tags.getCompoundTag(PlateWatch.KEY)),
            "stop pair only");
        PatternUI.Offer stopSolo = goalPair();
        require(
            stopSolo.watchMode(stopSolo.preview())
                .active() && stopSolo.toggleWatch(stopSolo.previewPlates(Source.INGOTS)),
            "stop solo");
        System.out
            .println("GTIE PASS: P1p pair watch, independent A, B9, future data, stale, access, payment and replay");
    }

    private void exercisePlateDiscovery(TileEntity drive, BaseMetaTileEntity b, IInventory stock, IInventory other) {
        Source source = Source.PAIRED_INGOTS;
        StockTargets original = StockTargets.read(player);
        new StockTargets().save(player);
        MeStockSmoke.put(player, drive, ingot(Materials.Tin), 1);
        MeStockSmoke.put(player, drive, ingot(Materials.Iron), 1);
        stock.setInventorySlotContents(0, blank.copy());
        PatternUI.Offer stale = goalPair();
        require(stale.previewPlates(Source.INGOTS).rows[0].state == State.FULL, "no placement on full A");
        PatternPage page = stale.previewPlates(source);
        require(
            page.count() == 1 && page.toSecond(0)
                && page.rows[0].slot == 5
                && page.rows[1].state == State.EMPTY
                && page.atSite(0, false) == null
                && page.atSite(0, true).slot == 5
                && ItemStack.areItemStacksEqual(page.rows[0].output, plate(Materials.Iron)),
            "B6 only, exact and alternative outputs excluded without goals");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            require(page.same(PatternPage.read(buf, player.dimension)), "paired discovery packet");
            PatternUI.Sync sync = new PatternUI.Sync(
                new PatternUI.Display(player, stale, stale.preview(), stale.pairedPreview(), 47));
            buf.clear();
            buf.writeLong(46);
            sync.readOnServer(17, buf);
            sync.detectAndSendChanges(false);
            buf.clear();
            buf.writeLong(47)
                .writeByte(1);
            sync.readOnServer(17, buf);
            sync.detectAndSendChanges(false);
        } finally {
            buf.release();
        }
        IAEItemStack iron = AEApi.instance()
            .storage()
            .createItemStack(ingot(Materials.Iron));
        IAEItemStack taken = MeStockSmoke.monitor(drive)
            .extractItems(iron, Actionable.MODULATE, new PlayerSource(player, (IActionHost) drive));
        require(
            taken != null && taken.getStackSize() == 1 && stale.confirm(page, null, source) == 0,
            "reviewed ME ingot gone");
        MeStockSmoke.put(player, drive, taken.getItemStack(), 1);
        PatternUI.Offer denied = goalPair();
        require(page.same(denied.previewPlates(source)), "ME ingot restored");
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(denied.confirm(page, null, source) == 0, "B access lost");
        b.setOwnerUuid(player.getUniqueID());
        PatternUI.Offer changed = goalPair();
        require(page.same(changed.previewPlates(source)), "B access restored");
        int circuit = ((MTEBasicMachine) b.getMetaTileEntity()).getCircuitSlot();
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        require(changed.confirm(page, null, source) == 0, "changed B program");
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        PatternUI.Offer occupied = goalPair();
        require(page.same(occupied.previewPlates(source)), "B program restored");
        ItemStack held = patterns.decrStackSize(8, 1);
        other.setInventorySlotContents(5, held);
        require(
            occupied.confirm(page, null, source) == 0 && patterns.getStackInSlot(8) == null
                && ItemStack.areItemStacksEqual(other.getStackInSlot(5), held),
            "no reroute or overwrite");
        patterns.setInventorySlotContents(8, other.decrStackSize(5, 1));
        PatternUI.Offer paid = goalPair();
        require(
            page.same(paid.previewPlates(source)) && stock.getStackInSlot(0) != null
                && paid.confirm(page, null, source) == 1
                && paid.confirm(page, null, source) == 0
                && stock.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(blank, storage.getStackInSlot(0))
                && ItemStack.areItemStacksEqual(
                    details(other.getStackInSlot(5)).getCondensedOutputs()[0].getItemStack(),
                    plate(Materials.Iron))
                && goalPair().previewPlates(source)
                    .count() == 0,
            "one local B debit, no duplicate");
        // Open A9 and leave B8 available. After the first write, discovery must skip that paid output.
        ItemStack saved = patterns.decrStackSize(8, 1);
        require(saved != null, "full A before split");
        stock.setInventorySlotContents(0, blank.copy());
        MeStockSmoke.put(player, drive, ingot(Materials.Bronze), 1);
        MeStockSmoke.put(player, drive, ingot(Materials.Invar), 1);
        PatternUI.Offer split = goalPair();
        PatternPage both = split.previewPlates(source);
        require(
            both.count() == 2 && !both.toSecond(0)
                && both.rows[0].slot == 8
                && both.toSecond(1)
                && both.rows[1].slot == 7
                && split.confirm(both, null, source) == 2
                && stock.getStackInSlot(0) == null
                && storage.getStackInSlot(0) == null
                && goalPair().previewPlates(source)
                    .count() == 0
                && StockTargets.read(player).rows.isEmpty(),
            "two new ME materials across A9 and B8, no saved goals");
        original.save(player);
        System.out
            .println("GTIE PASS: P1o ME discovery B6, stale ingot, owner, slot, circuit, packet, replay and A9+B8");
    }

    private void exercisePlacement(TileEntity drive, BaseMetaTileEntity b, IInventory stock, IInventory other) {
        StockTargets original = StockTargets.read(player), goals = new StockTargets();
        require(goals.set(plate(Materials.Aluminium), 1) && goals.set(plate(Materials.Copper), 2), "direct goals");
        goals.save(player);
        MeStockSmoke.put(player, drive, ingot(Materials.Aluminium), 1);
        ItemStack previous = patterns.decrStackSize(7, 1);
        require(previous != null && other.getStackInSlot(4) == null, "available A8 B5");
        storage.setInventorySlotContents(0, blank.copy());
        stock.setInventorySlotContents(0, blank.copy());
        Source pair = Source.PAIRED_TARGETS;
        PatternUI.Offer stale = goalPair();
        PatternPage page = stale.previewPlates(pair);
        require(
            page.count() == 1 && !page.toSecond(0)
                && page.rows[0].slot == 7
                && page.atSite(0, false).slot == 7
                && page.atSite(0, true).slot == 4
                && page.atSite(1, true) == null,
            "A first, B available, copper protected");

        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            int length = buf.readableBytes();
            require(page.same(PatternPage.read(buf, player.dimension)), "independent placements round trip");
            for (int n = 0; n < length; n++) {
                buf.setIndex(0, n);
                require(PatternPage.read(buf, player.dimension) == null, "partial placement page");
            }
            // Header ends at 29. Pairs of signed A/B slot bytes follow.
            for (int[] edit : new int[][] { { 29, -1 }, { 30, 36 }, { 30, -2 }, { 32, 4 }, { 27, 0 } }) {
                buf.clear();
                page.write(buf);
                buf.setByte(edit[0], edit[1]);
                require(PatternPage.read(buf, player.dimension) == null, "invalid site or slot");
            }
        } finally {
            buf.release();
        }

        // Only B's unused slot changes. A's default batch is identical.
        other.setInventorySlotContents(4, previous);
        PatternPage moved = goalPair().previewPlates(pair);
        require(
            moved.rows[0].same(page.rows[0]) && moved.atSite(0, true).slot == 5
                && stale.confirm(page, null, pair, 0, true) == 0
                && other.getStackInSlot(5) == null
                && ItemStack.areItemStacksEqual(previous, other.getStackInSlot(4)),
            "no fallback or overwrite");
        previous = other.decrStackSize(4, 1);
        PatternUI.Offer denied = goalPair();
        require(page.same(denied.previewPlates(pair)), "restored pair");
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(denied.confirm(page, null, pair, 0, true) == 0, "lost access to B");
        b.setOwnerUuid(player.getUniqueID());
        for (int invalid : new int[] { -1, 1, 3 }) {
            PatternUI.Offer forged = goalPair();
            require(
                forged.confirm(forged.previewPlates(pair), null, pair, invalid, true) == 0,
                "no blocked or forged B");
        }
        require(ItemStack.areItemStacksEqual(stock.getStackInSlot(0), blank), "rejections left B untouched");
        ItemStack withdrawn = stock.decrStackSize(0, 1);
        PatternUI.Offer empty = goalPair();
        PatternPage noBlank = empty.previewPlates(pair);
        require(
            noBlank.atSite(0, true) == null && empty.confirm(noBlank, null, pair, 0, true) == 0,
            "cannot use A blank at B");
        stock.setInventorySlotContents(0, withdrawn);
        require(
            patterns.getStackInSlot(7) == null && other.getStackInSlot(4) == null
                && ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank),
            "rejections left A untouched");
        PatternUI.Offer paid = goalPair();
        require(
            page.same(paid.previewPlates(pair)) && paid.confirm(page, null, pair, 0, true) == 1
                && paid.confirm(page, null, pair, 0, true) == 0
                && stock.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank)
                && patterns.getStackInSlot(7) == null
                && other.getStackInSlot(5) == null
                && ItemStack.areItemStacksEqual(
                    details(other.getStackInSlot(4)).getCondensedOutputs()[0].getItemStack(),
                    plate(Materials.Aluminium))
                && goals.same(StockTargets.read(player)),
            "only one B debit and native B5 output");
        exerciseReceipt(b, other, previous);
        exerciseRemainder(b, stock, other, previous);
        patterns.setInventorySlotContents(7, previous);
        original.save(player);
        System.out.println("GTIE PASS: P1l choose B5 over A8, changed B slot, denied, forged, one local blank, replay");
    }

    private void exerciseRemainder(BaseMetaTileEntity b, IInventory stock, IInventory other, ItemStack previous) {
        Source source = Source.REMAINDER;
        PatternUI.Offer complete = goalPair();
        require(complete.previewRemainder(complete.receipt()) == null, "no paid retry");
        stock.setInventorySlotContents(0, blank.copy());
        // Stage a partial receipt with a paid B5 and a proven empty B7. B6 must stay free.
        PatternPage original = goalPair().pairedPreview();
        for (int i = 0; i < 2; i++) {
            Materials metal = i == 0 ? Materials.Aluminium : Materials.Gold;
            original.rows[i] = new PatternPage.Row(ingot(metal), plate(metal), 1, 1, State.READY, 4 + 2 * i);
            original.routeToSecond(i);
        }
        original.rows[2] = new PatternPage.Row(null, null, 0, 0, State.EMPTY, -1);
        NBTTagCompound record = PatternReceipt.plan(original, null, false)
            .begin(player);
        PatternReceipt.progress(record, 1, true);
        PatternUI.Offer uncertain = goalPair();
        require(uncertain.previewRemainder(uncertain.receipt()) == null, "empty but uncertain");
        PatternReceipt.progress(record, 1, false);
        PatternUI.Offer stale = goalPair();
        PatternReceipt opening = stale.receipt();
        PatternPage plan = stale.previewRemainder(opening);
        require(
            plan != null && plan.count() == 1
                && plan.toSecond(0)
                && plan.rows[0].slot == 6
                && plan.rows[0].rate > 1
                && plan.rows[0].ticks > 1
                && source.selection(plan, 0, true) == null,
            "reprice exact B7 without sample or rerouting");
        PatternUI.Sync sync = new PatternUI.Sync(new PatternUI.Display(player, stale, stale.preview(), original, 29));
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            buf.writeLong(28);
            sync.readOnServer(16, buf);
            sync.detectAndSendChanges(false);
            buf.clear();
            buf.writeLong(29)
                .writeByte(0);
            sync.readOnServer(16, buf);
            sync.detectAndSendChanges(false);
        } finally {
            buf.release();
        }
        PatternReceipt.progress(record, 1, true);
        require(stale.confirm(plan, null, source) == 0, "receipt changed before confirmation");
        PatternReceipt.progress(record, 1, false);
        PatternUI.Offer altered = goalPair();
        require(plan.same(altered.previewRemainder(opening)), "reopened old plan");
        record.getCompoundTag("output1")
            .setInteger("amount", 2);
        PatternUI.Offer forged = goalPair();
        require(forged.previewRemainder(forged.receipt()) == null, "GT rejects wrong yield");
        record.getCompoundTag("output1")
            .setInteger("amount", 1);
        other.setInventorySlotContents(6, previous);
        require(
            altered.confirm(plan, null, source) == 0 && goalPair().previewRemainder(opening) == null,
            "occupied B7 cannot redirect to B6");
        other.decrStackSize(6, 1);
        PatternUI.Offer revoked = goalPair();
        require(plan.same(revoked.previewRemainder(opening)), "slot free again");
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(revoked.confirm(plan, null, source) == 0, "revoked before reapproval");
        b.setOwnerUuid(player.getUniqueID());
        PatternUI.Offer shortage = goalPair();
        require(plan.same(shortage.previewRemainder(opening)), "same after access restored");
        ItemStack withdrawn = stock.decrStackSize(0, 1);
        require(
            shortage.confirm(plan, null, source) == 0
                && goalPair().previewRemainder(opening).rows[0].state == State.MISSING,
            "local blank required");
        stock.setInventorySlotContents(0, withdrawn);
        PatternUI.Offer approved = goalPair();
        require(
            plan.same(approved.previewRemainder(opening)) && opening.sameSnapshot(approved.receipt())
                && approved.confirm(plan, null, source) == 1
                && approved.confirm(plan, null, source) == 0
                && other.getStackInSlot(5) == null
                && other.getStackInSlot(4) != null
                && ItemStack.areItemStacksEqual(
                    details(other.getStackInSlot(6)).getCondensedOutputs()[0].getItemStack(),
                    plate(Materials.Gold))
                && storage.getStackInSlot(0) != null
                && stock.getStackInSlot(0) == null,
            "only B7 once, A untouched");
        System.out.println(
            "GTIE PASS: P1n B7 remainder, exact recipe, changed receipt, denied, uncertain, blank, occupied and replay");
    }

    private void exerciseReceipt(BaseMetaTileEntity b, IInventory other, ItemStack previous) {
        PatternUI.Offer open = goalPair();
        PatternReceipt receipt = open.receipt();
        require(
            receipt != null && receipt.paid == 1
                && !receipt.uncertain
                && receipt.lines.length == 1
                && receipt.lines[0].location == 40
                && receipt.lines[0].now == PatternReceipt.Slot.MATCH
                && ItemStack.areItemStacksEqual(receipt.lines[0].output, plate(Materials.Aluminium)),
            "last approved B5");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            receipt.write(buf);
            int length = buf.readableBytes();
            PatternReceipt copy = PatternReceipt.read(buf, pos);
            require(
                copy != null && copy.second.equals(receipt.second)
                    && copy.lines[0].location == 40
                    && copy.lines[0].now == PatternReceipt.Slot.MATCH
                    && !buf.isReadable(),
                "receipt packet");
            for (int n = 0; n < length; n++) {
                buf.setIndex(0, n);
                require(PatternReceipt.read(buf, pos) == null, "partial receipt");
            }
            for (int[] change : new int[][] { { 0, 4 }, { 1, 2 }, { 2, 1 }, { 3, 2 }, { 16, 72 }, { 17, 4 },
                { 18, 65 } }) {
                buf.clear();
                receipt.write(buf);
                buf.setByte(change[0], change[1]);
                require(PatternReceipt.read(buf, pos) == null, "invalid receipt");
            }
        } finally {
            buf.release();
        }
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(open.receipt().lines[0].now == PatternReceipt.Slot.UNKNOWN, "no reading from revoked B");
        b.setOwnerUuid(player.getUniqueID());
        player.capabilities.allowEdit = false;
        require(open.receipt() == null, "no history on unauthorized opening");
        player.capabilities.allowEdit = true;

        ItemStack encoded = other.decrStackSize(4, 1);
        require(open.receipt().lines[0].now == PatternReceipt.Slot.EMPTY, "paid but removed");
        other.setInventorySlotContents(4, previous);
        require(open.receipt().lines[0].now == PatternReceipt.Slot.DIFFERENT, "different recipe");
        other.setInventorySlotContents(4, encoded);
        NBTTagCompound tags = player.getEntityData()
            .getCompoundTag("PlayerPersisted");
        NBTTagCompound data = tags.getCompoundTag(PatternReceipt.KEY);
        NBTTagCompound future = (NBTTagCompound) data.copy();
        future.setInteger("version", 2);
        tags.setTag(PatternReceipt.KEY, future);
        require(
            open.receipt() == null && receipt.begin(player) == null
                && future.equals(tags.getCompoundTag(PatternReceipt.KEY)),
            "preserve future history");
        tags.setTag(PatternReceipt.KEY, data);
        require(
            open.receipt().paid == 1 && open.receipt().lines[0].now == PatternReceipt.Slot.MATCH,
            "no replay on inspection");
        System.out
            .println("GTIE PASS: P1m B5 receipt, lost rights, removed, changed, restored, packets and future NBT");
    }

    private void exercisePlates() {
        TileEntity drive = host.getWorldObj()
            .getTileEntity(pos.x - 1, pos.y, pos.z);
        ItemStack iron = patterns.getStackInSlot(2)
            .copy();
        MeStockSmoke.put(player, drive, ingot(Materials.Iron), 1);
        MeStockSmoke.put(player, drive, wire(false), 1);
        PatternUI.Offer empty = offer();
        require(
            empty.previewPlates(Source.INGOTS).rows[0].state == State.EMPTY,
            "no installed plates, wire or hotbar tin");
        MeStockSmoke.put(player, drive, ingot(Materials.Lead), 2);
        require(
            empty.previewPlates(Source.INGOTS).rows[0].state == State.MISSING,
            "no blanks, still show the proposal");
        ItemStack blanks = blank.copy();
        blanks.stackSize = 3;
        storage.setInventorySlotContents(0, blanks.copy());
        PatternPage old = empty.previewPlates(Source.INGOTS);
        require(old.count() == 1 && old.rows[0].slot == 3, "one new plate");
        MeStockSmoke.put(player, drive, ingot(Materials.Gold), 1);
        MeStockSmoke.put(player, drive, ingot(Materials.Tin), 1);
        require(empty.confirm(old, null, Source.INGOTS) == 0, "new ME materials need review");
        PatternUI.Offer changed = offer();
        PatternPage page = changed.previewPlates(Source.INGOTS);
        require(page.count() == 3 && page.blanks == 3 && patterns.getStackInSlot(3) == null, "discovery is free");
        int slot = ((MTEBasicMachine) host.getMetaTileEntity()).getCircuitSlot();
        host.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(2));
        require(
            changed.previewPlates(Source.INGOTS) == null && changed.confirm(page, null, Source.INGOTS) == 0,
            "wrong plate program");
        host.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(1));
        PatternUI.Offer lost = offer();
        player.capabilities.allowEdit = false;
        require(
            lost.previewPlates(Source.INGOTS) == null && lost.confirm(page, null, Source.INGOTS) == 0,
            "lost plate access");
        player.capabilities.allowEdit = true;
        PatternUI.Offer install = offer();
        PacketBuffer buffer = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buffer);
            require(page.same(PatternPage.read(buffer, player.dimension)), "plate review packet");
            PatternUI.Sync sync = new PatternUI.Sync(new PatternUI.Display(player, install, install.preview(), 23));
            buffer.clear();
            buffer.writeLong(22);
            sync.readOnServer(5, buffer);
            sync.detectAndSendChanges(false);
            buffer.clear();
            buffer.writeLong(23)
                .writeByte(1);
            sync.readOnServer(5, buffer);
            sync.detectAndSendChanges(false);
        } finally {
            buffer.release();
        }
        require(
            ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blanks) && patterns.getStackInSlot(3) == null,
            "no payment after stale or malformed request");
        require(
            install.confirm(page, null, Source.INGOTS) == 3 && install.confirm(page, null, Source.INGOTS) == 0,
            "pay only once");
        for (int i = 0; i < 3; i++) {
            ItemStack stack = patterns.getStackInSlot(3 + i);
            ICraftingPatternDetails recipe = ((ICraftingPatternItem) stack.getItem())
                .getPatternForItem(stack, player.worldObj);
            require(
                page.rows[i].slot == 3 + i
                    && ItemStack.areItemStacksEqual(page.rows[i].input, recipe.getCondensedInputs()[0].getItemStack())
                    && ItemStack
                        .areItemStacksEqual(page.rows[i].output, recipe.getCondensedOutputs()[0].getItemStack()),
                "exact stored recipe");
        }
        require(
            storage.getStackInSlot(0) == null && patterns.getStackInSlot(6) == null
                && ItemStack.areItemStacksEqual(iron, patterns.getStackInSlot(2))
                && offer().previewPlates(Source.INGOTS).rows[0].state == State.EMPTY,
            "plate deduplication");
        System.out.println(
            "GTIE PASS: P1e real ME ingots, filtered review, stale stock, selector, rights, three paid and replay");
    }

    private static ItemStack plate(Materials material) {
        return GTOreDictUnificator.get(OrePrefixes.plate, material, 1);
    }

    private void exerciseWatch(TileEntity drive, ItemStack blanks) {
        PatternUI.Offer enable = offer();
        require(enable.watchMode(enable.preview()) == WatchMode.OFF, "opt in only");
        PatternPage first = enable.previewPlates(Source.INGOTS);
        require(first.count() == 3 && enable.toggleWatch(first) && !enable.toggleWatch(first), "remember once");
        PatternUI.Offer quiet = offer();
        require(quiet.watchMode(quiet.preview()) == WatchMode.RECENT, "unchanged three");
        MeStockSmoke.put(player, drive, ingot(Materials.Silver), 1);
        PatternUI.Offer denied = offer();
        require(denied.watchMode(denied.preview()) == WatchMode.NEW, "fourth material discovered");
        player.capabilities.allowEdit = false;
        require(denied.previewPlates(Source.WATCHED) == null, "do not mark on lost rights");
        player.capabilities.allowEdit = true;
        NBTTagCompound persisted = player.getEntityData()
            .getCompoundTag(net.minecraft.entity.player.EntityPlayer.PERSISTED_NBT_TAG);
        NBTTagCompound saved = persisted.getCompoundTag(PlateWatch.KEY);
        long grid = saved.getLong("grid");
        saved.setLong("grid", grid + 1);
        PatternUI.Offer other = offer();
        require(
            other.watchMode(other.preview()) == WatchMode.REPLACE && other.previewPlates(Source.WATCHED) == null,
            "another network cannot read history");
        saved.setLong("grid", grid);
        saved.setInteger("version", 2);
        PatternUI.Offer invalid = offer();
        require(
            invalid.watchMode(invalid.preview()) == WatchMode.HIDDEN && !invalid.toggleWatch(first)
                && saved.getInteger("version") == 2,
            "preserve future watch");
        saved.setInteger("version", 1);
        PatternUI.Offer fresh = offer();
        require(fresh.watchMode(fresh.preview()) == WatchMode.NEW, "unread after denied");
        PatternPage proposal = fresh.previewPlates(Source.WATCHED);
        require(
            proposal.count() == 1 && proposal.rows[0].slot == 6
                && StockTargets.matches(plate(Materials.Silver), proposal.rows[0].output)
                && fresh.previewPlates(Source.WATCHED) == null,
            "only the fourth, once");
        PatternUI.Offer recent = offer();
        require(
            recent.watchMode(recent.preview()) == WatchMode.RECENT
                && proposal.same(recent.previewPlates(Source.WATCHED)),
            "review without another prompt");
        int circuit = ((MTEBasicMachine) host.getMetaTileEntity()).getCircuitSlot();
        host.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        require(fresh.confirm(proposal, null, Source.WATCHED) == 0, "changed program");
        host.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        PatternUI.Offer disable = offer();
        require(
            disable.watchMode(disable.preview()) == WatchMode.RECENT
                && disable.toggleWatch(disable.previewPlates(Source.INGOTS))
                && !persisted.hasKey(PlateWatch.KEY)
                && recent.confirm(proposal, null, Source.WATCHED) == 0,
            "revoke review on stop");
        require(
            ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blanks) && patterns.getStackInSlot(6) == null,
            "no auto-installation");
        System.out
            .println("GTIE PASS: P1i fourth material once, recent, access, grid, future data, program, stop, no debit");
    }

    private void exerciseTargets() {
        TileEntity drive = host.getWorldObj()
            .getTileEntity(pos.x - 1, pos.y, pos.z);
        StockTargets original = StockTargets.read(player);
        StockTargets goals = new StockTargets();
        require(
            goals.set(wire(false), 64) && goals.set(plate(Materials.Tin), 12) && goals.set(plate(Materials.Silver), 2),
            "mixed goals");
        goals.save(player);
        ItemStack blanks = blank.copy();
        blanks.stackSize = 3;
        storage.setInventorySlotContents(0, blanks.copy());
        PatternPage unavailable = offer().previewPlates(Source.TARGETS);
        require(
            unavailable.count() == 0 && unavailable.rows[0].state == State.CONFLICT
                && unavailable.rows[1].state == State.NO_INGOT
                && unavailable.rows[2].state == State.EMPTY,
            "existing, missing and non-plate targets");
        for (Materials material : new Materials[] { Materials.Aluminium, Materials.Nickel, Materials.Zinc })
            MeStockSmoke.put(player, drive, ingot(material), 1);
        exerciseWatch(drive, blanks);
        PatternPage first = offer().previewPlates(Source.INGOTS);
        require(first.count() == 3, "three unrelated plates before silver");
        for (PatternPage.Row row : first.rows)
            require(!StockTargets.matches(plate(Materials.Silver), row.output), "silver outside first page");
        PatternUI.Offer changed = offer();
        PatternPage shown = changed.previewPlates(Source.TARGETS);
        require(
            shown.count() == 1 && shown.rows[1].slot == 6
                && StockTargets.matches(plate(Materials.Silver), shown.rows[1].output),
            "silver only");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            unavailable.write(buf);
            require(unavailable.same(PatternPage.read(buf, player.dimension)), "blocked target page");
            PatternUI.Sync sync = new PatternUI.Sync(new PatternUI.Display(player, changed, changed.preview(), 37));
            buf.clear();
            buf.writeLong(37)
                .writeByte(1);
            sync.readOnServer(6, buf);
            sync.detectAndSendChanges(false);
        } finally {
            buf.release();
        }
        original.save(player);
        require(changed.confirm(shown, null, Source.TARGETS) == 0, "changed targets reject quote");
        goals.save(player);
        PatternUI.Offer denied = offer();
        shown = denied.previewPlates(Source.TARGETS);
        player.capabilities.allowEdit = false;
        require(denied.confirm(shown, null, Source.TARGETS) == 0, "target access revoked");
        player.capabilities.allowEdit = true;
        PatternUI.Offer depleted = offer();
        shown = depleted.previewPlates(Source.TARGETS);
        IAEItemStack silver = AEApi.instance()
            .storage()
            .createItemStack(ingot(Materials.Silver));
        IAEItemStack taken = MeStockSmoke.monitor(drive)
            .extractItems(silver, Actionable.MODULATE, new PlayerSource(player, (IActionHost) drive));
        require(
            taken != null && taken.getStackSize() == 1 && depleted.confirm(shown, null, Source.TARGETS) == 0,
            "lost ingot invalidates installation");
        MeStockSmoke.put(player, drive, taken.getItemStack(), 1);
        PatternUI.Offer accept = offer();
        shown = accept.previewPlates(Source.TARGETS);
        require(
            ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blanks) && patterns.getStackInSlot(6) == null,
            "target discovery and rejected requests are free");
        require(
            accept.confirm(shown, null, Source.TARGETS) == 1 && accept.confirm(shown, null, Source.TARGETS) == 0
                && storage.getStackInSlot(0).stackSize == 2
                && goals.same(StockTargets.read(player))
                && offer().previewPlates(Source.TARGETS)
                    .count() == 0,
            "one blank, goals preserved and no duplicate");
        PatternPage remaining = offer().previewPlates(Source.INGOTS);
        for (int i = 0; i < 3; i++) require(
            ItemStack.areItemStacksEqual(first.rows[i].output, remaining.rows[i].output),
            "unrelated plates remain");
        StockTargets batch = new StockTargets();
        require(
            batch.set(first.rows[1].output, 4) && batch.set(plate(Materials.Silver), 16)
                && batch.set(first.rows[0].output, 2),
            "saved order");
        batch.save(player);
        PatternUI.Offer last = offer();
        PatternPage page = last.previewPlates(Source.TARGETS);
        require(
            page.rows[0].slot == 7 && page.rows[1].state == State.CONFLICT
                && page.rows[2].slot == 8
                && ItemStack.areItemStacksEqual(page.rows[0].output, first.rows[1].output)
                && last.confirm(page, null, Source.TARGETS) == 2
                && storage.getStackInSlot(0) == null,
            "recheck exact saved order across an existing plate");
        original.save(player);
        System.out.println("GTIE PASS: P1f saved fourth plate, stale goals, access, stock, replay and mixed batch");
        exerciseSingle(drive, first.rows[2].output);
    }

    private void exerciseSingle(TileEntity drive, ItemStack unencoded) {
        StockTargets original = StockTargets.read(player), goals = new StockTargets();
        require(goals.set(plate(Materials.Bronze), 1) && goals.set(unencoded, 2), "single targets");
        goals.save(player);
        MeStockSmoke.put(player, drive, ingot(Materials.Bronze), 1);
        storage.setInventorySlotContents(0, blank.copy());
        Source source = Source.TARGETS;
        PatternUI.Offer full = offer();
        PatternPage blocked = full.previewPlates(source);
        require(blocked.only(1) == null && full.confirm(blocked, null, source, 1) == 0, "no free slot");

        // Take one old pattern out of service, leaving just its slot free for the chosen plate.
        require(player.inventory.getStackInSlot(20) == null, "spare inventory slot");
        ItemStack previous = patterns.getStackInSlot(8)
            .copy();
        player.inventory.setInventorySlotContents(20, patterns.decrStackSize(8, 1));
        require(ItemStack.areItemStacksEqual(previous, player.inventory.getStackInSlot(20)), "previous pattern safe");
        PatternUI.Offer lost = offer();
        PatternPage page = lost.previewPlates(source);
        require(
            page.count() == 1 && page.rows[0].slot == 8
                && page.rows[1].state == State.FULL
                && page.only(1).slot == 8
                && ItemStack.areItemStacksEqual(page.only(1).output, unencoded),
            "use the batch slot only after releasing the first row");
        player.capabilities.allowEdit = false;
        require(lost.confirm(page, null, source, 1) == 0, "single revoked");
        player.capabilities.allowEdit = true;
        PatternUI.Offer stale = offer();
        page = stale.previewPlates(source);
        original.save(player);
        require(stale.confirm(page, null, source, 1) == 0, "stale single selection");
        goals.save(player);
        for (int invalid : new int[] { -2, 2, 3 }) {
            PatternUI.Offer forged = offer();
            require(forged.confirm(forged.previewPlates(source), null, source, invalid) == 0, "invalid single row");
        }
        require(
            patterns.getStackInSlot(8) == null && ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank),
            "rejections did not spend");
        PatternUI.Offer paid = offer();
        page = paid.previewPlates(source);
        require(
            paid.confirm(page, null, source, 1) == 1 && paid.confirm(page, null, source, 1) == 0
                && storage.getStackInSlot(0) == null
                && goals.same(StockTargets.read(player))
                && ItemStack.areItemStacksEqual(previous, player.inventory.getStackInSlot(20))
                && ItemStack.areItemStacksEqual(
                    details(patterns.getStackInSlot(8)).getCondensedOutputs()[0].getItemStack(),
                    unencoded),
            "only selected pattern, one debit, no replay");
        original.save(player);
        System.out.println("GTIE PASS: P1k one last slot, second target, revoked, invalid, stale, one debit, replay");
    }

    private void exerciseChoice() {
        ItemStack input = ingot(Materials.Iron);
        ItemStack output = GTOreDictUnificator.get(OrePrefixes.plate, Materials.Iron, 1);
        PatternChoice choice = PatternChoice.of(false, 1, input, output);
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            choice.write(buf);
            require(buf.readableBytes() == PatternChoice.BYTES, "fixed NEI reference");
            choice = PatternChoice.read(buf);
        } finally {
            buf.release();
        }
        player.inventory.mainInventory[0] = null;
        player.inventory.mainInventory[1] = ingot(Materials.Tin);
        player.inventory.mainInventory[2] = null;
        PatternUI.Offer check = offer();
        PatternPage shown = check.preview(choice);
        require(
            shown != null && shown.count() == 1 && shown.rows[0].slot == 2 && choice.matches(shown),
            "one exact iron recipe without an iron sample");
        ItemStack doubled = output.copy();
        doubled.stackSize = 2;
        require(
            check.preview(PatternChoice.of(true, 1, input, output)) == null
                && check.preview(PatternChoice.of(false, 2, input, output)) == null
                && check.preview(PatternChoice.of(false, 1, input, doubled)) == null
                && check.preview(PatternChoice.of(false, 1, input, ingot(Materials.Gold))) == null,
            "wrong machine, circuit or forged NEI output");
        ItemStack forged = input.copy();
        forged.stackSize = 2;
        require(check.preview(PatternChoice.of(false, 1, forged, output)) == null, "forged input amount");
        int slot = ((MTEBasicMachine) host.getMetaTileEntity()).getCircuitSlot();
        host.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(2));
        require(check.confirm(shown, choice) == 0, "stale NEI circuit");
        host.setInventorySlotContents(slot, GTUtility.getIntegratedCircuit(1));
        PatternUI.Offer denied = offer();
        player.capabilities.allowEdit = false;
        require(denied.confirm(shown, choice) == 0, "lost NEI access");
        player.capabilities.allowEdit = true;
        require(
            ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank) && patterns.getStackInSlot(2) == null,
            "no debit on rejected references");
        PatternUI.Offer install = offer();
        require(install.confirm(shown, choice) == 1 && install.confirm(shown, choice) == 0, "NEI commit once");
        ItemStack encoded = patterns.getStackInSlot(2);
        ICraftingPatternDetails details = ((ICraftingPatternItem) encoded.getItem())
            .getPatternForItem(encoded, iface.getWorldObj());
        require(
            storage.getStackInSlot(0) == null && patterns.getStackInSlot(3) == null
                && details != null
                && !details.isCraftable()
                && ItemStack.areItemStacksEqual(details.getCondensedInputs()[0].getItemStack(), input)
                && ItemStack.areItemStacksEqual(details.getCondensedOutputs()[0].getItemStack(), output)
                && ItemStack.areItemStacksEqual(player.inventory.mainInventory[1], ingot(Materials.Tin))
                && offer().preview(choice).rows[0].state == State.CONFLICT,
            "paid native NEI pattern and no duplicate");
        System.out
            .println("GTIE PASS: P1d exact NEI reference, forged amounts, selector, access, single debit and replay");
    }

    private void verifyWireStock() {
        Pos site = new Pos(pos.dimension, pos.x - 1, pos.y, pos.z);
        player.inventory.mainInventory[3] = wire(true);
        StockUI.Opening view = new StockUI.Opening(
            player,
            site,
            player.worldObj.getTileEntity(site.x, site.y, site.z),
            1);
        require(view.edit(view.revision, 3, 5), "fine wire target");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            view.write(buf);
            require(buf.readableBytes() == 62 && buf.readLong() == view.revision, "ME wire quote");
            buf.skipBytes(12);
            require(buf.readUnsignedByte() == 1 && !buf.readBoolean(), "one target without CPU");
            buf.skipBytes(13);
            StockPlan plan = new StockPlan(buf.readLong(), buf.readLong(), buf.readLong());
            require(
                plan.held == 0 && plan.incoming == 0 && plan.batch == 4 && plan.rounded(5) == 8,
                "published wire yield");
        } finally {
            buf.release();
        }
        PatternUI.Offer again = offer();
        again.preview();
        require(again.pairedPreview().rows[1].state == State.CONFLICT, "duplicate after publication");
    }

    private PatternUI.Offer paired() {
        PatternUI.Offer offer = offer();
        require(
            offer.preview()
                .count() == 1,
            "single scope");
        require(offer.pairedPreview() != null, "adjacent grid");
        return offer;
    }

    private void exercisePair() {
        IInventory other = second.getInventoryByName("storage");
        for (TileInterface site : new TileInterface[] { iface, second }) {
            site.getInventoryByName("config")
                .setInventorySlotContents(0, blank.copy());
            site.getInventoryByName("storage")
                .setInventorySlotContents(0, blank.copy());
        }
        if (mixed) {
            Pos site = new Pos(pos.dimension, pos.x, pos.y, pos.z + 1);
            PatternUI.Offer solo = BendingPatterns.bind(player, site, second);
            PatternPage wire = solo.preview();
            require(wire.wiremill && wire.second == null && wire.selector == 1, "solo Wiremill");
            // A single ingot can also become wire. Isolate the desired sample for a solo review.
            ItemStack steel = player.inventory.mainInventory[0];
            player.inventory.mainInventory[0] = player.inventory.mainInventory[2] = null;
            wire = solo.preview();
            require(
                wire.count() == 1 && wire.rows[1].state == State.READY
                    && ItemStack.areItemStacksEqual(wire.rows[1].input, wire(false))
                    && ItemStack.areItemStacksEqual(wire.rows[1].output, wire(true)),
                "solo exact wire");
            checkWindow(solo, wire, second, 1);
            player.inventory.mainInventory[1] = null;
            player.inventory.mainInventory[0] = steel;
            player.inventory.mainInventory[2] = steel.copy();
            require(solo.confirm(wire) == 0, "changed samples");
            player.inventory.mainInventory[1] = wire(false);
        }
        PatternUI.Offer stale = paired();
        PatternPage page = stale.pairedPreview();
        require(
            page.count() == 2 && !page.toSecond(0)
                && page.toSecond(1)
                && page.rows[2].state == State.REPEATED
                && page.rows[0].slot == 0
                && page.rows[1].slot == 0,
            "split and local conflict");
        require(!page.wiremill && page.secondWiremill == mixed, "destination types");
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            require(page.same(PatternPage.read(buf, player.dimension)), "split round trip");
            buf.clear();
            page.write(buf);
            buf.setByte(28, 0);
            require(PatternPage.read(buf, player.dimension) == null, "overspend A");
            buf.clear();
            page.write(buf);
            buf.setByte(27, 0);
            require(PatternPage.read(buf, player.dimension) == null, "overspend B");
        } finally {
            buf.release();
        }
        other.setInventorySlotContents(0, null);
        require(stale.confirm(page) == 0, "stale B blank");
        if (mixed) {
            ItemStack two = blank.copy();
            two.stackSize = 2;
            storage.setInventorySlotContents(0, two);
            PatternUI.Offer blocked = offer();
            blocked.preview();
            PatternPage current = blocked.pairedPreview();
            require(
                current.count() == 1 && current.toSecond(1)
                    && current.rows[1].state == State.MISSING
                    && ItemStack.areItemStacksEqual(current.rows[1].output, wire(true)),
                "no silent fallback to Bender");
            storage.setInventorySlotContents(0, blank.copy());
        }
        other.setInventorySlotContents(0, blank.copy());
        BaseMetaTileEntity b = (BaseMetaTileEntity) player.worldObj.getTileEntity(pos.x + 1, pos.y, pos.z + 1);
        PatternUI.Offer revoked = paired();
        b.setOwnerUuid(java.util.UUID.randomUUID());
        require(
            revoked.confirm(page) == 0 && offer().preview()
                .count() == 1,
            "revoked B owner");
        b.setOwnerUuid(player.getUniqueID());
        PatternUI.Offer changed = paired();
        int circuit = ((MTEBasicMachine) b.getMetaTileEntity()).getCircuitSlot();
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(2));
        require(changed.confirm(page) == 0, "changed B circuit");
        b.setInventorySlotContents(circuit, GTUtility.getIntegratedCircuit(1));
        require(
            ItemStack.areItemStacksEqual(storage.getStackInSlot(0), blank)
                && ItemStack.areItemStacksEqual(other.getStackInSlot(0), blank)
                && patterns.getStackInSlot(0) == null
                && second.getInventoryByName("patterns")
                    .getStackInSlot(0) == null,
            "no partial stale writes");
        PatternUI.Offer install = paired();
        require(install.confirm(page) == 2 && install.confirm(page) == 0, "paired commit once");
        if (mixed) {
            verifyMixed(iface, second);
            require(
                ItemStack.areItemStacksEqual(player.inventory.mainInventory[1], wire(false))
                    && BendingRecipe.selector((MTEBasicMachine) b.getMetaTileEntity()) == 1
                    && b.getStoredEU() == 0,
                "sample, circuit and charge unchanged");
        } else verifyPair(iface, second);
        PatternUI.Offer again = offer();
        require(
            (mixed ? again.preview() != null : again.preview().rows[1].state == State.CONFLICT) && again.pairedPreview()
                .count() == 0,
            "both physical inventories before grid refresh");
    }

    private void exercise() {
        for (SecurityPermissions denied : new SecurityPermissions[] { SecurityPermissions.CRAFT,
            SecurityPermissions.BUILD, SecurityPermissions.INJECT, SecurityPermissions.EXTRACT }) {
            ISecurityGrid security = (ISecurityGrid) Proxy.newProxyInstance(
                ISecurityGrid.class.getClassLoader(),
                new Class<?>[] { ISecurityGrid.class },
                (p, m, args) -> args[0] == player && args[1] != denied);
            require(!BendingPatterns.authorized(security, player), "permission " + denied);
        }
        PatternUI.Offer missing = offer();
        PatternPage empty = missing.preview();
        require(
            empty != null && empty.rows[0].state == State.MISSING,
            "real shortage " + (empty == null ? "invalid" : empty.rows[0].state));
        ItemStack seed = blank.copy();
        seed.stackSize = 3;
        iface.getInventoryByName("config")
            .setInventorySlotContents(0, seed.copy());
        storage.setInventorySlotContents(0, seed.copy());
        PatternUI.Offer first = offer();
        PatternPage page = first.preview();
        require(
            page != null && page.count() == 2
                && page.rows[2].state == State.REPEATED
                && page.rows[0].ticks == 28
                && page.rows[0].rate == 96,
            "quote");
        checkWindow(first, page, iface, 3);
        player.inventory.mainInventory[1] = null;
        require(first.confirm(page) == 0, "changed sample");
        player.inventory.mainInventory[1] = ingot(Materials.Copper);
        PatternUI.Offer revoked = offer();
        player.capabilities.allowEdit = false;
        require(revoked.confirm(page) == 0, "lost edit access");
        player.capabilities.allowEdit = true;
        PatternUI.Offer stale = offer();
        storage.setInventorySlotContents(0, blank.copy());
        require(
            stale.confirm(page) == 0 && patterns.getStackInSlot(0) == null && storage.getStackInSlot(0).stackSize == 1,
            "changed blanks");
        storage.setInventorySlotContents(0, seed.copy());
        PatternUI.Offer finalOffer = offer();
        require(finalOffer.confirm(page) == 2 && finalOffer.confirm(page) == 0, "commit once");
        verify(iface);
        require(
            offer().preview()
                .count() == 0,
            "local duplicate before grid refresh");
        require(
            ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(0), ingot(Materials.Steel))
                && ItemStack.areItemStacksEqual(player.inventory.getStackInSlot(1), ingot(Materials.Copper))
                && host.getStoredEU() == 0,
            "samples and machine unchanged");
        ItemStack installed = patterns.getStackInSlot(0)
            .copy();
        require(
            PatternExchange.install(storage, patterns, 0, blank, 1, patterns.getStackInSlot(1))
                == PatternExchange.Result.REJECTED
                && ItemStack.areItemStacksEqual(patterns.getStackInSlot(0), installed)
                && storage.getStackInSlot(0).stackSize == 1,
            "occupied slot");
        interrupted(false);
        interrupted(true);
        InventoryBasic supply = new InventoryBasic("supply", false, 1);
        supply.setInventorySlotContents(0, blank.copy());
        InventoryBasic uncertain = new InventoryBasic("destination", false, 1) {

            @Override
            public void setInventorySlotContents(int slot, ItemStack stack) {
                super.setInventorySlotContents(
                    slot,
                    patterns.getStackInSlot(1)
                        .copy());
                throw new IllegalStateException("unexpected post-write change");
            }
        };
        require(
            PatternExchange.install(supply, uncertain, 0, blank, 1, installed) == PatternExchange.Result.UNCERTAIN
                && supply.getStackInSlot(0) == null
                && ItemStack.areItemStacksEqual(uncertain.getStackInSlot(0), patterns.getStackInSlot(1)),
            "no speculative refund or overwrite");
    }

    private void checkWindow(PatternUI.Offer offer, PatternPage page, TileInterface site, int blanks) {
        PacketBuffer buf = new PacketBuffer(Unpooled.buffer());
        try {
            page.write(buf);
            buf.markReaderIndex();
            require(page.same(PatternPage.read(buf, player.dimension)), "page round trip");
            buf.resetReaderIndex();
            buf.writeByte(1);
            require(PatternPage.read(buf, player.dimension) == null, "trailing data");
            buf.clear();
            page.write(buf);
            require(
                !PatternUI.INSTANCE.canInteractWith(player, PatternUI.INSTANCE.readGuiData(player, buf)),
                "forged window");
            PatternUI.Display display = new PatternUI.Display(player, offer, page, 77);
            PatternUI.Sync sync = new PatternUI.Sync(display);
            buf.clear();
            buf.writeLong(76);
            sync.readOnServer(1, buf);
            sync.detectAndSendChanges(false);
            require(
                site.getInventoryByName("storage")
                    .getStackInSlot(0).stackSize == blanks && site.getInventoryByName("patterns")
                        .getStackInSlot(0) == null,
                "stale revision");
        } finally {
            buf.release();
        }
    }

    private void interrupted(boolean after) {
        InventoryBasic source = new InventoryBasic("source", false, 1);
        source.setInventorySlotContents(0, blank.copy());
        InventoryBasic destination = new InventoryBasic("destination", false, 1) {

            @Override
            public void setInventorySlotContents(int i, ItemStack stack) {
                if (after) super.setInventorySlotContents(i, stack);
                throw new IllegalStateException("test notification failure");
            }
        };
        ItemStack encoded = patterns.getStackInSlot(0);
        PatternExchange.Result expected = after ? PatternExchange.Result.INSTALLED_BEFORE_INTERRUPT
            : PatternExchange.Result.REJECTED;
        require(
            PatternExchange.install(source, destination, 0, blank, 1, encoded) == expected
                && (source.getStackInSlot(0) == null) == after
                && (destination.getStackInSlot(0) != null) == after,
            "interruption " + after);
    }

    static void verify(TileInterface iface) {
        ItemStack remaining = iface.getInventoryByName("storage")
            .getStackInSlot(0);
        require(
            remaining != null && remaining.stackSize == 1
                && AEApi.instance()
                    .definitions()
                    .materials()
                    .blankPattern()
                    .isSameAs(remaining),
            "one blank left");
        verifyContents(iface, 0, 2);
    }

    static void verifyPair(TileInterface a, TileInterface b) {
        require(
            a.getInventoryByName("storage")
                .getStackInSlot(0) == null
                && b.getInventoryByName("storage")
                    .getStackInSlot(0) == null,
            "both blanks consumed");
        verifyContents(a, 0, 1);
        verifyContents(b, 1, 1);
    }

    static void verifyMixed(TileInterface a, TileInterface b) {
        require(
            a.getInventoryByName("storage")
                .getStackInSlot(0) == null
                && b.getInventoryByName("storage")
                    .getStackInSlot(0) == null,
            "mixed blanks");
        verifyContents(a, 0, 1);
        verifyContents(b, 1, 1, true);
    }

    private static void verifyContents(TileInterface iface, int first, int count) {
        verifyContents(iface, first, count, false);
    }

    private static void verifyContents(TileInterface iface, int first, int count, boolean mill) {
        IInventory patterns = iface.getInventoryByName("patterns");
        for (int i = 0; i < patterns.getSizeInventory(); i++) {
            ItemStack encoded = patterns.getStackInSlot(i);
            if (i >= count) {
                require(encoded == null, "surplus pattern");
                continue;
            }
            Materials metal = i + first == 0 ? Materials.Steel : Materials.Copper;
            require(
                encoded != null && encoded.stackSize == 1 && encoded.getItem() instanceof ICraftingPatternItem,
                "encoded");
            ICraftingPatternDetails details = ((ICraftingPatternItem) encoded.getItem())
                .getPatternForItem(encoded, iface.getWorldObj());
            require(
                details != null && !details.isCraftable()
                    && !details.canSubstitute()
                    && details.getCondensedAEInputs().length == 1
                    && details.getCondensedAEOutputs().length == 1
                    && ItemStack.areItemStacksEqual(
                        details.getCondensedInputs()[0].getItemStack(),
                        mill ? wire(false) : ingot(metal))
                    && ItemStack.areItemStacksEqual(
                        details.getCondensedOutputs()[0].getItemStack(),
                        mill ? wire(true) : GTOreDictUnificator.get(OrePrefixes.plate, metal, 1)),
                "exact IO " + i);
        }
    }

    private static void require(boolean ok, String msg) {
        if (!ok) throw new AssertionError("GTIE P1 " + msg);
    }
}
