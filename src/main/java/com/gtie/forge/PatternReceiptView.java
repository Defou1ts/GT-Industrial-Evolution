package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.PatternView.*;
import static com.gtie.forge.Scada.*;

import java.util.Locale;
import java.util.function.BooleanSupplier;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternReceipt.Line;
import com.gtie.forge.PatternReceipt.Slot;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** Separate, read-only view. Both the receipt and the slot observations come from the opening packet. */
@SideOnly(Side.CLIENT)
final class PatternReceiptView {

    private final PatternReceipt receipt;
    private boolean open;

    PatternReceiptView(PatternReceipt receipt) {
        this.receipt = receipt;
        open = receipt != null && receipt.paid < receipt.lines.length;
    }

    boolean open() {
        return open;
    }

    void populate(ModularPanel panel, BooleanSupplier home, PatternPage pair, BooleanSupplier review) {
        if (receipt == null) return;
        panel.child(
            button(() -> fit(tr("receipt"), 46), home, () -> false, () -> open = true).pos(8, 177)
                .size(54, 18)
                .setEnabledIf(w -> home.getAsBoolean()));
        boolean possible = receipt.canReview(pair);
        panel.child(button(() -> fit(tr("return_review"), 94), this::open, () -> !possible, () -> {
            open = false;
            return true;
        }).pos(42, 177)
            .size(102, 18)
            .setEnabledIf(w -> open));
        if (possible) panel.child(button(() -> fit(tr("remainder"), 142), this::open, () -> true, () -> {
            open = false;
            return review.getAsBoolean();
        }).pos(150, 177)
            .size(150, 18)
            .setEnabledIf(w -> open));
        for (int i = 0; i < receipt.lines.length; i++) {
            Line line = receipt.lines[i];
            panel.child(
                new Widget<>().pos(8, 58 + 39 * i)
                    .size(292, 36)
                    .tooltipDynamic(t -> {
                        t.addLine(IKey.str(name(line.input)));
                        t.addLine(IKey.str("→ " + name(line.output)));
                    })
                    .setEnabledIf(w -> open));
        }
    }

    private void address(Pos pos, boolean b, int y) {
        int count = 0;
        for (int i = 0; i < receipt.paid; i++) if (receipt.lines[i].second() == b) count++;
        boolean check = receipt.uncertain && receipt.lines[receipt.paid].second() == b;
        text(b ? "B" : "A", 10, y, ACTION);
        text(pos.x + " " + pos.y + " " + pos.z, 24, y, TEXT);
        String amount = check ? count == 0 ? "?" : count + " + ?" : Integer.toString(count);
        alignRight(fit(tr("debits", amount), 134), 298, y, check ? BLOCKED : TEXT);
    }

    void draw() {
        text(fit(tr("last_install"), 199), 8, 7, TEXT);
        alignRight(receipt.paid + " / " + receipt.lines.length, 271, 7, receipt.uncertain ? WARN : ACTION);
        drawRect(8, 21, 292, 1, RULE);
        address(receipt.first, false, 26);
        if (receipt.second != null) address(receipt.second, true, 41);
        boolean inspect = receipt.uncertain;
        for (int i = 0; i < receipt.lines.length; i++) {
            Line line = receipt.lines[i];
            boolean paid = i < receipt.paid, check = i == receipt.paid && receipt.uncertain;
            boolean expected = !check && line.now == (paid ? Slot.MATCH : Slot.EMPTY);
            if (!expected) inspect = true;
            int y = 58 + 39 * i;
            drawRect(8, y, 292, 36, SURFACE);
            drawRect(8, y, 2, 36, !expected ? BLOCKED : paid ? GOOD : WARN);
            text(fit(name(line.input), 179), 15, y + 3, TEXT);
            text(fit("→ " + name(line.output), 179), 15, y + 14, TEXT);
            text(
                fit(
                    tr(
                        "slot_" + line.now.name()
                            .toLowerCase(Locale.ROOT)),
                    179),
                15,
                y + 25,
                expected ? INCOMING : WARN);
            drawRect(199, y + 4, 1, 28, RULE);
            alignRight(
                fit((line.second() ? "B  " : "A  ") + tr("ready", line.location % 36 + 1), 89),
                294,
                y + 6,
                ACTION);
            alignRight(
                fit(tr(check ? "check_debit" : paid ? "paid" : "unpaid"), 89),
                294,
                y + 21,
                check ? BLOCKED : paid ? GOOD : WARN);
        }
        text(
            fit(tr(inspect ? "inspect" : receipt.paid < receipt.lines.length ? "replan" : "all_paid"), 256),
            42,
            204,
            inspect ? WARN : MUTED);
    }
}
