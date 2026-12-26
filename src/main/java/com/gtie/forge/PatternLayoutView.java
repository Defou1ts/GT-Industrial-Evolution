package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.PatternView.*;
import static com.gtie.forge.Scada.*;

import java.util.Locale;

import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.forge.PatternLayout.Line;
import com.gtie.forge.PatternLayout.Status;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** A bounded snapshot. Changing pages is local and can never submit a pattern. */
@SideOnly(Side.CLIENT)
final class PatternLayoutView {

    private static final int ROWS = 3;
    private final PatternUI.Sync sync;
    private boolean open;
    private int first;

    PatternLayoutView(PatternUI.Sync sync) {
        this.sync = sync;
    }

    boolean open() {
        return open;
    }

    boolean request() {
        return open = sync.requestLayout();
    }

    private boolean more(int index) {
        return open && sync.layout() != null && index >= 0 && index < sync.layout().lines.size();
    }

    void populate(ModularPanel panel) {
        for (int i = 0; i < ROWS; i++) {
            int row = i;
            panel.child(
                new Widget<>().pos(8, 53 + i * 38)
                    .size(292, 35)
                    .tooltipDynamic(t -> {
                        if (!more(first + row)) return;
                        Line line = sync.layout().lines.get(first + row);
                        if (line.input != null) {
                            t.addLine(IKey.str(name(line.input)));
                            t.addLine(IKey.str("→ " + name(line.output)));
                        }
                    })
                    .tooltipAutoUpdate(true)
                    .setEnabledIf(w -> more(first + row)));
        }
        for (int delta : new int[] { -ROWS, ROWS }) {
            panel.child(button(() -> delta < 0 ? "←" : "→", () -> more(first + delta), () -> false, () -> {
                first += delta;
                return true;
            }).pos(delta < 0 ? 42 : 128, 198)
                .size(34, 21)
                .setEnabledIf(w -> more(ROWS)));
        }
        panel.child(button(() -> fit(tr("layout_close"), 120), this::open, () -> true, () -> {
            panel.closeIfOpen();
            return true;
        }).pos(172, 198)
            .size(128, 21)
            .setEnabledIf(w -> open));
    }

    private void address(String id, Pos pos, int selector, int y) {
        text(id + "  #" + selector, 10, y, ACTION);
        text(fit(pos.x + " " + pos.y + " " + pos.z, 152), 54, y, TEXT);
    }

    void draw(PatternPage pair) {
        text(fit(tr("layout_title"), 260), 8, 7, TEXT);
        drawRect(8, 21, 292, 1, RULE);
        address("A", pair.pos, pair.selector, 26);
        address("B", pair.second, pair.secondSelector, 39);
        PatternLayout plan = sync.layout();
        if (plan == null) {
            text(fit(tr(sync.answered() ? "layout_retry" : "checking_pair"), 288), 10, 65, WARN);
            return;
        }
        alignRight(fit(tr("layout_free", plan.free), 88), 298, 26, MUTED);
        alignRight(fit(tr("layout_count", plan.planned()), 88), 298, 39, INCOMING);
        if (plan.lines.isEmpty()) text(fit(tr("layout_empty"), 288), 10, 65, MUTED);
        for (int i = 0; i < ROWS && more(first + i); i++) {
            Line line = plan.lines.get(first + i);
            int y = 53 + 38 * i, color = line.status == Status.FIT ? GOOD : WARN;
            drawRect(8, y, 292, 35, SURFACE);
            drawRect(8, y, 2, 35, color);
            if (line.input != null) {
                text(fit(name(line.input), 197), 14, y + 3, TEXT);
                text(fit("→ " + name(line.output), 197), 14, y + 14, TEXT);
            }
            String status = tr(
                "layout_" + line.status.name()
                    .toLowerCase(Locale.ROOT));
            text(fit(status, 279), 14, y + 25, color);
            drawRect(216, y + 3, 1, 18, RULE);
            alignRight("A" + (line.from + 1) + " → " + (line.to < 0 ? "—" : "B" + (line.to + 1)), 294, y + 8, color);
        }
        text(fit(tr("layout_zero"), 290), 9, 170, TEXT);
        text(fit(tr("layout_lock"), 290), 9, 183, WARN);
        if (more(ROWS)) alignRight((1 + first / ROWS) + "/" + ((plan.lines.size() + ROWS - 1) / ROWS), 122, 205, TEXT);
    }
}
