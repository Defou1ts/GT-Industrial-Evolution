package com.gtie.forge;

import java.io.IOException;
import java.util.UUID;

import net.minecraft.item.ItemStack;
import net.minecraft.world.WorldServer;
import net.minecraftforge.common.DimensionManager;

import org.apache.logging.log4j.LogManager;

import com.gtie.forge.StockLedger.Entry;
import com.gtie.forge.StockLedger.Outcome;

import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.storage.data.IAEStack;
import appeng.api.util.CraftCancelListener;
import appeng.api.util.CraftCompleteListener;
import appeng.me.cluster.implementations.CraftingCPUCluster;
import cpw.mods.fml.common.FMLCommonHandler;

/**
 * AE2 persists both listeners with its CPU. Keep the class name and serial form stable.
 * Never capture a window, world, file path or player. A notification can only annotate a matching live receipt.
 */
final class MeOrderListener implements CraftCompleteListener, CraftCancelListener {

    private static final long serialVersionUID = 1L;
    private final UUID owner, operation;
    private final long storage, units;
    private final String job;

    private MeOrderListener(UUID owner, Entry entry, long units) {
        this.owner = owner;
        operation = entry.operation;
        storage = entry.storage;
        job = entry.job;
        this.units = units;
    }

    static void watch(UUID owner, StockLedger ledger, Entry entry, ICraftingCPU cpu, long units) throws IOException {
        if (entry == null || entry.outcome != Outcome.UNOBSERVED
            || entry.job.isEmpty()
            || !(cpu instanceof CraftingCPUCluster)
            || !cpu.isBusy()
            || !cpu.isCraftingLinkStandalone()) return;
        CraftingCPUCluster cluster = (CraftingCPUCluster) cpu;
        ICraftingLink link = cluster.getLastCraftingLink();
        IAEStack<?> remaining = cpu.getFinalMultiOutput();
        if (link == null || !entry.job.equals(link.getCraftingID())
            || !(remaining instanceof IAEItemStack)
            || !StockTargets.matches(entry.sample, MeStock.item((IAEItemStack) remaining))) return;

        // A v1 job already running at upgrade has no recorded original lot size.
        MeOrderListener listener = new MeOrderListener(owner, entry, units);
        cluster.addOnCompleteListener(listener);
        cluster.addOnCancelListener(listener);
        cluster.markDirty();
        ledger.watching(entry, units);
    }

    @Override
    public void apply(IAEStack<?> output, long count, long elapsed) {
        if (output instanceof IAEItemStack && (units == 0 || units == count))
            record((IAEItemStack) output, count, false);
    }

    @Override
    public void run() {
        record(null, 0, true);
    }

    private void record(IAEItemStack output, long count, boolean cancelled) {
        try {
            if (owner == null || FMLCommonHandler.instance()
                .getEffectiveSide()
                .isClient()) return;
            WorldServer world = DimensionManager.getWorld(0);
            if (world == null) return;
            ItemStack item = cancelled ? null : MeStock.item(output);
            StockLedger.open(world, owner)
                .finish(operation, storage, job, item, count, cancelled);
        } catch (IOException | RuntimeException failure) {
            // Never interrupt AE2 completion or cancellation. No proof means the receipt stays locked.
            LogManager.getLogger(GtieMod.ID)
                .warn("Cannot record ME order outcome", failure);
        }
    }
}
