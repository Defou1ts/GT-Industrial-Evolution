package com.gtie.forge;

import static com.gtie.forge.QuestWorldSmoke.PROCESSOR;
import static com.gtie.forge.QuestWorldSmoke.TRANSCEIVER;
import static com.gtie.forge.RecipeSmoke.PROCESSORS;
import static com.gtie.forge.RecipeSmoke.TRANSCEIVERS;
import static com.gtie.forge.SurvivalClientSmoke.check;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.init.Blocks;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.MathHelper;
import net.minecraft.util.Vec3;

import com.gtie.forge.SurvivalAssemblerSmoke.Batch;

import betterquesting.api.questing.IQuest;
import betterquesting.questing.QuestDatabase;
import bq_standard.handlers.EventHandler;

/** Run the two GT assembly stages around real, non-consuming BQ inventory scans. */
final class SurvivalKitSmoke {

    private enum Stage {
        PARTS,
        STORED_PARTS,
        STORED_EQUIPMENT,
        LV_PICKUP,
        MV_PICKUP,
        RETRIEVAL,
        EQUIPMENT_INPUT,
        EQUIPMENT,
        EQUIPMENT_PICKUP,
        DELIVERED
    }

    private Stage stage = Stage.PARTS;
    private RecipeSmoke recipes;
    private TileEntityChest storage;
    private int ticks;
    private byte[] balances;
    private NBTTagList repairedInventory;
    private Map<UUID, Long> firstCredits;
    private Vec3 site;
    volatile SurvivalAssemblerSmoke assembler;
    private volatile boolean sawParts;

    // Client thread only. Do not advance production before the owner receives both actual stacks.
    void observe(EntityPlayer player) {
        if (!sawParts && hasParts(player)) {
            System.out.println("GTIE Survival kit: owner received eight transceivers and three processors");
            sawParts = true;
        }
    }

    private static boolean hasParts(EntityPlayer player) {
        return ItemStack.areItemStacksEqual(
            player.inventory.getStackInSlot(TRANSCEIVERS),
            new ItemStack(GtieMod.dataTransceiver, 8))
            && ItemStack.areItemStacksEqual(
                player.inventory.getStackInSlot(PROCESSORS),
                new ItemStack(GtieMod.controlProcessor, 3));
    }

    static boolean spareOnly(EntityPlayer player) {
        return ItemStack
            .areItemStacksEqual(player.inventory.getStackInSlot(TRANSCEIVERS), new ItemStack(GtieMod.dataTransceiver))
            && player.inventory.getStackInSlot(PROCESSORS) == null;
    }

    // Server thread only. No GTIE item is supplied by the fixture.
    boolean equipmentReady(EntityPlayerMP player, QuestDatabase db) {
        if (stage == Stage.DELIVERED) return true;
        UUID owner = player.getUniqueID();
        ticks++;
        // Keep cursor probes for the window tests. Batch collection gets no artificial inventory scans.
        if (SurvivalClientSmoke.WINDOW && ticks % 20 == 1
            && (assembler == null || !assembler.waitingForInventoryCredit()))
            EventHandler.schedulePlayerInventoryCheck(player);
        for (Map.Entry<UUID, IQuest> entry : db.entrySet()) {
            UUID id = entry.getKey();
            IQuest quest = entry.getValue();
            if (firstCredits != null && firstCredits.containsKey(id)) {
                NBTTagCompound credit = quest.getCompletionInfo(owner);
                check(
                    credit != null && !credit.getBoolean("claimed")
                        && quest.isComplete(owner)
                        && quest.getTasks()
                            .getValue(0)
                            .isComplete(owner)
                        && firstCredits.get(id)
                            .equals(credit.getLong("timestamp")),
                    "changed retrieval " + id);
                continue;
            }
            if (stage != Stage.PARTS && stage != Stage.STORED_PARTS && id.equals(TRANSCEIVER)) continue;
            if ((stage == Stage.MV_PICKUP || stage == Stage.RETRIEVAL) && id.equals(PROCESSOR)) continue;
            if (stage == Stage.EQUIPMENT_PICKUP && id.equals(assembler.batch.quest)) continue;
            check(
                !quest.isComplete(owner) && !quest.getTasks()
                    .getValue(0)
                    .isComplete(owner),
                "credit before collecting " + entry.getKey());
        }
        switch (stage) {
            case PARTS:
                if (recipes == null) recipes = new RecipeSmoke(player, RecipeSmoke.Mode.KIT);
                check(
                    player.inventory.getStackInSlot(TRANSCEIVERS) == null
                        && player.inventory.getStackInSlot(PROCESSORS) == null,
                    "empty parts slots during production");
                if (!recipes.craftParts(ticks)) return false;
                if (SurvivalClientSmoke.WINDOW) {
                    site = Vec3.createVectorHelper(player.posX, player.posY, player.posZ);
                    assembler = new SurvivalAssemblerSmoke(player, recipes.transceiverAssembler(), Batch.LV, null);
                    stage = Stage.LV_PICKUP;
                    break;
                }
                if (SurvivalClientSmoke.STORAGE) {
                    int x = MathHelper.floor_double(player.posX) + 2;
                    int y = MathHelper.floor_double(player.posY);
                    int z = MathHelper.floor_double(player.posZ);
                    check(
                        player.worldObj.isAirBlock(x, y, z) && player.worldObj.setBlock(x, y, z, Blocks.chest),
                        "empty storage site");
                    storage = (TileEntityChest) player.worldObj.getTileEntity(x, y, z);
                    recipes.collectParts(storage);
                    player.displayGUIChest(storage);
                    stage = Stage.STORED_PARTS;
                    break;
                }
                recipes.collectParts(player.inventory);
                player.inventoryContainer.detectAndSendChanges();
                stage = Stage.RETRIEVAL;
                break;
            case STORED_PARTS:
            case STORED_EQUIPMENT:
                // Leave the stacks in storage first. The checks above forbid credit for chest contents.
                if (ticks < 20) return false;
                if (stage == Stage.STORED_PARTS) {
                    withdraw(player, TRANSCEIVERS, PROCESSORS);
                    stage = Stage.RETRIEVAL;
                } else {
                    withdraw(player, SurvivalClientSmoke.COVER, SurvivalClientSmoke.TOOL);
                    stage = Stage.DELIVERED;
                }
                break;
            case LV_PICKUP:
                check(ticks <= 540, "waiting for LV Assembler pickup");
                if (!assembler.collected(player, db.get(TRANSCEIVER))) return false;
                firstCredits = QuestClientSmoke.credits(db, owner, 1);
                if (SurvivalClientSmoke.BOTH_WINDOWS) {
                    assembler = new SurvivalAssemblerSmoke(player, recipes.processorAssembler(), Batch.MV, assembler);
                    stage = Stage.MV_PICKUP;
                    break;
                }
                returnToSite(player);
                recipes.collectProcessors();
                player.inventoryContainer.detectAndSendChanges();
                stage = Stage.RETRIEVAL;
                break;
            case MV_PICKUP:
                check(ticks <= 540, "waiting for MV Assembler pickup");
                if (!assembler.collected(player, db.get(PROCESSOR))) return false;
                check(hasParts(player), "both Assembler outputs after pickup");
                returnToSite(player);
                stage = Stage.RETRIEVAL;
                break;
            case RETRIEVAL:
                check(ticks <= 540 && hasParts(player), "missing or consumed intermediates");
                if (storage != null && ticks == 12) check(
                    db.get(TRANSCEIVER)
                        .getTasks()
                        .getValue(0)
                        .isComplete(owner),
                    "uncredited transceivers with storage open");
                if (!SurvivalClientSmoke.WINDOW) checkHeldOnUnlock(db.get(PROCESSOR), owner, "processor");
                if (!sawParts || !db.get(TRANSCEIVER)
                    .isComplete(owner)
                    || !db.get(PROCESSOR)
                        .isComplete(owner))
                    return false;
                Map<UUID, Long> both = QuestClientSmoke.credits(db, owner, 2);
                if (firstCredits != null) check(
                    both.entrySet()
                        .containsAll(firstCredits.entrySet()),
                    "changed LV credit");
                firstCredits = both;
                if (storage != null) closeStorage(player, 2);
                System.out.println("GTIE Survival kit: two retrievals before routing, all eleven items retained");
                if (SurvivalClientSmoke.CABLE_INPUT) {
                    assembler = SurvivalAssemblerSmoke
                        .load(player, recipes.prepareCableInput(), Batch.CABLE, assembler);
                    stage = Stage.EQUIPMENT_INPUT;
                    break;
                }
                stage = Stage.EQUIPMENT;
                break;
            case EQUIPMENT_INPUT:
                check(ticks <= 540, "waiting for " + assembler.batch + " Assembler input");
                if (!assembler.loaded(player)) return false;
                returnToSite(player);
                if (SurvivalClientSmoke.LV_INPUT && assembler.batch == Batch.CABLE) {
                    assembler = SurvivalAssemblerSmoke
                        .load(player, recipes.prepareCoverInput(), Batch.COVER, assembler);
                } else if (assembler.batch == Batch.COVER) {
                    assembler = SurvivalAssemblerSmoke.load(player, recipes.prepareToolInput(), Batch.TOOL, assembler);
                } else if (SurvivalClientSmoke.CONTROLLER_INPUT && assembler.batch == Batch.TOOL) {
                    assembler = SurvivalAssemblerSmoke.load(
                        player,
                        recipes.prepareControllerInput(SurvivalClientSmoke.PROCESSOR_INPUT),
                        Batch.CONTROLLER,
                        assembler);
                } else if (SurvivalClientSmoke.TERMINAL_INPUT && assembler.batch == Batch.CONTROLLER) {
                    assembler = SurvivalAssemblerSmoke.load(
                        player,
                        recipes.prepareTerminalInput(SurvivalClientSmoke.PROCESSOR_INPUT),
                        Batch.TERMINAL,
                        assembler);
                } else stage = Stage.EQUIPMENT;
                break;
            case EQUIPMENT:
                if (ticks <= RecipeSmoke.INPUT_TICK) {
                    if (SurvivalClientSmoke.CABLE_INPUT) assembler.verifyRemainder(player);
                    else check(hasParts(player), "both intermediate stacks before routing");
                }
                boolean finished = recipes.craftEquipment(ticks);
                if (ticks >= RecipeSmoke.INPUT_TICK) check(spareOnly(player), "intermediate balance");
                if (!finished) return false;
                balances = recipes.balances();
                if (SurvivalClientSmoke.CABLE_WINDOW) {
                    assembler = new SurvivalAssemblerSmoke(player, recipes.cableAssembler(), Batch.CABLE, assembler);
                    stage = Stage.EQUIPMENT_PICKUP;
                    break;
                }
                deliver(player);
                break;
            case EQUIPMENT_PICKUP:
                Batch batch = assembler.batch;
                check(ticks <= 540, "waiting for " + batch + " pickup");
                if (!assembler.collected(player, db.get(batch.quest))) return false;
                Map<UUID, Long> updated = QuestClientSmoke.credits(db, owner, firstCredits.size() + 1);
                check(
                    updated.containsKey(batch.quest) && updated.entrySet()
                        .containsAll(firstCredits.entrySet()),
                    "unexpected credits after " + batch);
                firstCredits = updated;
                // Adjacent Assemblers are only two blocks apart. Leave reach between visits.
                returnToSite(player);
                if (batch == Batch.CABLE && SurvivalClientSmoke.LV_WINDOWS) {
                    assembler = new SurvivalAssemblerSmoke(player, recipes.coverAssembler(), Batch.COVER, assembler);
                } else if (batch == Batch.COVER) {
                    assembler = new SurvivalAssemblerSmoke(player, recipes.toolAssembler(), Batch.TOOL, assembler);
                } else if (batch == Batch.TOOL && SurvivalClientSmoke.ALL_WINDOWS) {
                    assembler = new SurvivalAssemblerSmoke(
                        player,
                        recipes.controllerAssembler(),
                        Batch.CONTROLLER,
                        assembler);
                } else if (batch == Batch.CONTROLLER) {
                    assembler = new SurvivalAssemblerSmoke(
                        player,
                        recipes.terminalAssembler(),
                        Batch.TERMINAL,
                        assembler);
                } else {
                    deliver(player);
                }
                break;
            default:
                throw new AssertionError(stage);
        }
        ticks = 0;
        return stage == Stage.DELIVERED;
    }

    static void checkHeldOnUnlock(IQuest quest, UUID owner, String name) {
        // At server tick end the held stack must qualify on the exact tick the last parent completes.
        boolean detected = quest.getTasks()
            .getValue(0)
            .isComplete(owner);
        check(detected == quest.isUnlocked(owner), name + " credited early or missed on unlock");
    }

    private void returnToSite(EntityPlayerMP player) {
        player.playerNetServerHandler.setPlayerLocation(site.xCoord, site.yCoord, site.zCoord, 0, 0);
        assembler.verifyDistant(player);
    }

    private void withdraw(EntityPlayerMP player, int first, int last) {
        ContainerChest menu = (ContainerChest) player.openContainer;
        check(menu.getLowerChestInventory() == storage && menu.canInteractWith(player), "accessible chest");
        for (int i = first; i <= last; i++) {
            ItemStack expected = storage.getStackInSlot(i)
                .copy();
            check(
                player.inventory.getStackInSlot(i) == null && player.inventory.getItemStack() == null,
                "empty destination");
            menu.slotClick(menu.getSlotFromInventory(storage, i).slotNumber, 0, 0, player);
            menu.slotClick(menu.getSlotFromInventory(player.inventory, i).slotNumber, 0, 0, player);
            check(
                player.inventory.getItemStack() == null && storage.getStackInSlot(i) == null
                    && ItemStack.areItemStacksEqual(expected, player.inventory.getStackInSlot(i)),
                "one transfer per stack");
        }
    }

    private void closeStorage(EntityPlayerMP player, int credits) {
        check(
            player.openContainer instanceof ContainerChest
                && ((ContainerChest) player.openContainer).getLowerChestInventory() == storage,
            "same storage open until credit");
        for (int i = 0; i < storage.getSizeInventory(); i++) check(storage.getStackInSlot(i) == null, "empty chest");
        player.closeScreen();
        System.out.println("GTIE PASS: " + credits + " personal retrievals before closing storage");
    }

    private void deliver(EntityPlayerMP player) {
        System.out.println("GTIE kit cost: " + recipes.verifyCost());
        ItemStack[] remaining = null;
        if (SurvivalClientSmoke.ALL_WINDOWS) {
            check(assembler.batch == Batch.TERMINAL && firstCredits.size() == 7, "seven window retrievals");
        } else {
            remaining = recipes.collectEquipment();
        }
        verifyAssemblers();
        if (storage != null) {
            check(remaining != null && remaining.length == 5, "five crafted outputs for storage");
            for (int i = 0; i < remaining.length; i++)
                storage.setInventorySlotContents(SurvivalClientSmoke.COVER + i, remaining[i]);
            player.displayGUIChest(storage);
            stage = Stage.STORED_EQUIPMENT;
            return;
        }
        if (remaining != null) SurvivalClientSmoke.equip(player, remaining);
        assembler = null;
        stage = Stage.DELIVERED;
    }

    // The original kit marker contains only EU. Bind a repaired kit to the cable placed by this player.
    static byte[] record(byte[] balances, UUID replacement) {
        if (replacement == null) return balances;
        return (new String(balances, StandardCharsets.UTF_8) + "\n" + replacement).getBytes(StandardCharsets.UTF_8);
    }

    byte[] record(UUID replacement) {
        check(SurvivalClientSmoke.REPAIR == (replacement != null), "replacement for repaired kit only");
        return record(balances, replacement);
    }

    void verifyRetrievals(EntityPlayerMP player, Map<UUID, Long> credits) {
        if (storage != null) closeStorage(player, 7);
        check(
            stage == Stage.DELIVERED && credits.entrySet()
                .containsAll(firstCredits.entrySet()) && spareOnly(player),
            "changed part credits or remaining items");
        verifyAssemblers();
        System.out.println("GTIE Survival kit: seven retrievals, one spare transceiver and no extra outputs");
    }

    private void verifyAssemblers() {
        recipes.verifyCollected();
        check(Arrays.equals(balances, recipes.balances()), "changed Assembler energy after collection");
    }

    // The extension comes from the fixture. Keep its items separate from the owner's crafted kit.
    void beforeExpansion(EntityPlayerMP player) {
        check(repairedInventory == null && SurvivalClientSmoke.deployedStacks(player), "repaired kit before expansion");
        verifyAssemblers();
        repairedInventory = player.inventory.writeToNBT(new NBTTagList());
    }

    void afterExpansion(EntityPlayerMP player) {
        check(
            player.inventory.writeToNBT(new NBTTagList())
                .equals(repairedInventory),
            "supplied expansion changed the owner's inventory");
        verifyAssemblers();
        System.out.println("GTIE Survival kit: supplied extension preserved repaired inventory and seven Assemblers");
    }
}
