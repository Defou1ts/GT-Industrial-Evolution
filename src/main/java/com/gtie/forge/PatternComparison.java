package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.PatternView.*;
import static com.gtie.forge.Scada.*;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.item.ItemStack;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.forge.PatternPage.Row;
import com.gtie.forge.PatternVariants.Recipe;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A local drill-down into the reviewed snapshot. There is no recipe selection or server action here. */
@SideOnly(Side.CLIENT)
final class PatternComparison {

    private static final int ROWS = 3;
    private final List<Line> lines = new ArrayList<>();
    private Row proposal;
    private int start;

    private static final class Line {

        final Recipe recipe;
        final int number, slot;

        Line(Recipe recipe, int number, int slot) {
            this.recipe = recipe;
            this.number = number;
            this.slot = slot;
        }

        String location() {
            return slot < 0 ? tr("on_grid") : tr("location", slot < 36 ? "A" : "B", slot % 36 + 1);
        }
    }

    boolean open() {
        return proposal != null;
    }

    boolean show(Row row) {
        proposal = row;
        lines.clear();
        start = 0;
        // Multiple physical copies share the same recipe number. Every known slot stays reachable.
        for (int i = 0; i < row.variants.size(); i++) {
            Recipe recipe = row.variants.get(i);
            if (recipe.slots.isEmpty()) lines.add(new Line(recipe, i + 1, -1));
            for (int j = recipe.slots.nextSetBit(0); j >= 0; j = recipe.slots.nextSetBit(j + 1))
                lines.add(new Line(recipe, i + 1, j));
        }
        return true;
    }

    void populate(ModularPanel panel) {
        panel.child(button(() -> fit(tr("return_review"), 120), this::open, () -> true, () -> {
            proposal = null;
            return true;
        }).pos(42, 198)
            .size(128, 21)
            .setEnabledIf(w -> open()));
        for (int delta : new int[] { -ROWS, ROWS }) {
            panel.child(
                button(
                    () -> delta < 0 ? "←" : "→",
                    () -> open() && start + delta >= 0 && start + delta < lines.size(),
                    () -> false,
                    () -> {
                        start += delta;
                        return true;
                    }).pos(delta < 0 ? 176 : 266, 198)
                        .size(34, 21)
                        .setEnabledIf(w -> open() && lines.size() > ROWS));
        }
        for (int i = -1; i < ROWS; i++) {
            int index = i;
            panel.child(
                new Widget<>().pos(8, 61 + i * 37)
                    .size(292, 35)
                    .tooltipDynamic(t -> {
                        if (!open() || start + index >= lines.size()) return;
                        Recipe recipe = index < 0 ? null : lines.get(start + index).recipe;
                        ItemStack output = proposal.output.copy();
                        if (recipe != null) output.stackSize = recipe.amount;
                        t.addLine(IKey.str(name(recipe == null ? proposal.input : recipe.input)));
                        t.addLine(IKey.str("→ " + name(output)));
                        t.addLine(
                            IKey.str(
                                recipe == null ? cost(proposal)
                                    : lines.get(start + index)
                                        .location()));
                    })
                    .tooltipAutoUpdate(true)
                    .setEnabledIf(w -> open() && start + index < lines.size()));
        }
    }

    void draw() {
        text(fit(tr("variants") + "  ·  " + proposal.variants.size(), 264), 8, 7, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        text(fit(name(proposal.input), 184), 12, 26, TEXT);
        text(fit("→ " + name(proposal.output), 184), 12, 37, TEXT);
        text(fit(cost(proposal), 284), 12, 48, MUTED);
        alignRight(fit(tr("proposed"), 97), 296, 32, ACTION);
        for (int i = 0; i < ROWS && start + i < lines.size(); i++) {
            Line line = lines.get(start + i);
            Recipe recipe = line.recipe;
            int y = 61 + i * 37;
            boolean exact = recipe.matches(proposal);
            int tone = exact ? GOOD : WARN;
            drawRect(8, y, 292, 35, SURFACE);
            drawRect(8, y, 2, 35, tone);
            text(fit(name(recipe.input), 181), 14, y + 3, TEXT);
            ItemStack output = proposal.output.copy();
            output.stackSize = recipe.amount;
            text(fit("→ " + name(output), 181), 14, y + 14, TEXT);
            text("#" + line.number + "   " + fit(line.location(), 144), 14, y + 25, INCOMING);
            drawRect(199, y + 4, 1, 27, RULE);
            alignRight(fit(tr(exact ? "conflict" : "alternative"), 89), 294, y + 7, tone);
            alignRight(fit(tr("me_yield", recipe.amount), 89), 294, y + 20, INCOMING);
        }
        text(fit(tr("unknown_machine"), 292), 8, 180, MUTED);
        if (lines.size() > ROWS)
            alignRight((1 + start / ROWS) + " / " + ((lines.size() + ROWS - 1) / ROWS), 259, 205, TEXT);
    }
}
