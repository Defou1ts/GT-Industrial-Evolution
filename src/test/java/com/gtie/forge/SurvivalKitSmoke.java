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
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.util.Vec3;

import betterquesting.api.questing.IQuest;
import betterquesting.questing.QuestDatabase;
import bq_standard.handlers.EventHandler;

/** Run the two GT assembly stages around real, non-consuming BQ inventory scans. */
final class SurvivalKitSmoke {

    private enum Stage {
        PARTS,
        LV_PICKUP,
        MV_PICKUP,
        RETRIEVAL,
        EQUIPMENT,
        DELIVERED
    }

    private Stage stage = Stage.PARTS;
    private RecipeSmoke recipes;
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
        if (ticks % 20 == 1) EventHandler.schedulePlayerInventoryCheck(player);
        for (Map.Entry<UUID, IQuest> entry : db.entrySet()) {
            if (stage != Stage.PARTS && entry.getKey()
                .equals(TRANSCEIVER)) continue;
            if ((stage == Stage.MV_PICKUP || stage == Stage.RETRIEVAL || stage == Stage.EQUIPMENT) && entry.getKey()
                .equals(PROCESSOR)) continue;
            IQuest quest = entry.getValue();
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
                    assembler = new SurvivalAssemblerSmoke(player, recipes.transceiverAssembler(), null);
                    stage = Stage.LV_PICKUP;
                    break;
                }
                recipes.collectParts();
                player.inventoryContainer.detectAndSendChanges();
                stage = Stage.RETRIEVAL;
                break;
            case LV_PICKUP:
                check(ticks <= 540, "waiting for LV Assembler pickup");
                if (!assembler.collected(player, db.get(TRANSCEIVER))) return false;
                firstCredits = QuestClientSmoke.credits(db, owner, 1);
                if (SurvivalClientSmoke.BOTH_WINDOWS) {
                    assembler = new SurvivalAssemblerSmoke(player, recipes.processorAssembler(), assembler);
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
                IQuest lv = db.get(TRANSCEIVER);
                NBTTagCompound credit = lv.getCompletionInfo(owner);
                check(
                    credit != null && !credit.getBoolean("claimed")
                        && lv.isComplete(owner)
                        && lv.getTasks()
                            .getValue(0)
                            .isComplete(owner)
                        && firstCredits.get(TRANSCEIVER)
                            .equals(credit.getLong("timestamp")),
                    "changed LV credit during MV pickup");
                if (!assembler.collected(player, db.get(PROCESSOR))) return false;
                check(hasParts(player), "both Assembler outputs after pickup");
                returnToSite(player);
                stage = Stage.RETRIEVAL;
                break;
            case RETRIEVAL:
                check(ticks <= 540 && hasParts(player), "missing or consumed intermediates");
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
                System.out.println("GTIE Survival kit: two retrievals before routing, all eleven items retained");
                stage = Stage.EQUIPMENT;
                break;
            case EQUIPMENT:
                boolean finished = recipes.craftEquipment(ticks);
                // All five jobs take their inputs on the same tick.
                check(ticks < RecipeSmoke.INPUT_TICK ? hasParts(player) : spareOnly(player), "intermediate balance");
                if (!finished) return false;
                SurvivalClientSmoke.equip(player, recipes.collectEquipment());
                balances = recipes.balances();
                stage = Stage.DELIVERED;
                break;
            default:
                throw new AssertionError(stage);
        }
        ticks = 0;
        return stage == Stage.DELIVERED;
    }

    private void returnToSite(EntityPlayerMP player) {
        player.playerNetServerHandler.setPlayerLocation(site.xCoord, site.yCoord, site.zCoord, 0, 0);
        assembler.verifyDistant(player);
        assembler = null;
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
