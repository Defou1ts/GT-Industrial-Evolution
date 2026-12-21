package com.gtie.forge;

import static com.cleanroommc.modularui.drawable.GuiDraw.drawRect;
import static com.gtie.forge.Scada.*;

import java.util.Locale;

import net.minecraft.client.resources.I18n;

import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.theme.WidgetThemeEntry;
import com.cleanroommc.modularui.widget.Widget;
import com.gtie.domain.ControllerPower;
import com.gtie.domain.ControllerPower.Status;
import com.gtie.domain.TerminalProtocol;
import com.gtie.forge.TerminalUI.PageSync;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

/** One authoritative sample at a time. The bar counts paid ticks, not their order in time. */
@SideOnly(Side.CLIENT)
final class TerminalPowerView extends Widget<TerminalPowerView> {

    private final PageSync sync;
    boolean open;

    TerminalPowerView(PageSync sync) {
        this.sync = sync;
        size(310, 212);
        setEnabledIf(w -> open);
    }

    private static String tr(String key) {
        return I18n.format("gtie.supply_mv." + key);
    }

    private static void bar(int y, long value, long max, int color) {
        drawRect(10, y, 176, 5, RULE);
        if (value > 0) drawRect(10, y, Math.max(1, (int) (176 * value / max)), 5, color);
    }

    private static int stateColor(ControllerPower p) {
        if (p.status == Status.DISABLED || p.status == Status.LOW_POWER) return BLOCKED;
        if (p.nextShortfall() > 0 || p.status == Status.READY) return WARN;
        return GOOD;
    }

    private static String advice(ControllerPower p) {
        if (p.status == Status.DISABLED) return tr("enable");
        if (p.nextShortfall() > 0) return tr("input");
        if (p.status == Status.READY) return tr("starting");
        if (!p.hasFlow()) return tr("wait");
        if (p.paidTicks() < ControllerPower.WINDOW) return tr("gaps");
        if (p.receivedEU < p.spentEU) return tr("draining");
        return tr("steady");
    }

    @Override
    public void draw(ModularGuiContext context, WidgetThemeEntry<?> theme) {
        drawRect(0, 0, 310, 212, CANVAS);
        text(tr("title"), 10, 9, TEXT);
        drawRect(10, 24, 290, 1, RULE);
        long now = PageSync.now();
        TerminalProtocol view = TerminalView.currentWindow(sync) ? sync.feed.controllerDetails(now) : null;
        if (view == null || view.power == ControllerPower.UNAVAILABLE) {
            text(sync.feed.interrupted(now) ? I18n.format("gtie.terminal.interrupted") : tr("unknown"), 10, 43, WARN);
            return;
        }
        ControllerPower p = view.power;
        text(view.controller.coordinates(), 10, 33, MUTED);
        alignRight(
            I18n.format(
                "gtie.terminal.mk1." + p.status.name()
                    .toLowerCase(Locale.ROOT),
                p.stored),
            278,
            9,
            stateColor(p));
        text(tr("buffer"), 10, 56, MUTED);
        alignRight(p.stored + " / " + ControllerPower.CAPACITY + " EU", 186, 56, TEXT);
        bar(69, p.stored, ControllerPower.CAPACITY, ACTION);
        text(tr("reserve"), 10, 82, MUTED);
        alignRight(Long.toString(p.reserveTicks()), 186, 82, TEXT);
        drawRect(195, 49, 105, 49, SURFACE);
        text(tr("missing"), 201, 56, MUTED);
        alignRight(p.nextShortfall() < 0 ? "–" : p.nextShortfall() + " EU", 294, 71, stateColor(p));
        alignRight(ControllerPower.COST + " EU/t", 294, 84, MUTED);
        drawRect(10, 104, 290, 1, RULE);
        text(tr("window"), 10, 112, MUTED);
        if (p.hasFlow()) {
            int paid = p.paidTicks();
            alignRight(paid + " / " + ControllerPower.WINDOW, 186, 112, TEXT);
            bar(126, paid, ControllerPower.WINDOW, paid < ControllerPower.WINDOW ? WARN : GOOD);
            text(tr("missed"), 10, 139, MUTED);
            alignRight(Integer.toString(ControllerPower.WINDOW - paid), 186, 139, TEXT);
            drawRect(195, 108, 105, 62, SURFACE);
            text(tr("in"), 201, 114, MUTED);
            alignRight(p.receivedEU + " EU", 294, 126, INCOMING);
            text(tr("out"), 201, 140, MUTED);
            alignRight(p.spentEU + " EU", 294, 152, TEXT);
            int net = p.receivedEU - p.spentEU;
            text(tr("net"), 10, 156, MUTED);
            alignRight((net > 0 ? "+" : "") + net + " EU", 186, 156, net < 0 ? WARN : TEXT);
        } else text(tr("no_flow"), 10, 136, MUTED);
        drawRect(10, 177, 290, 1, RULE);
        text(advice(p), 10, 189, TEXT);
    }
}
