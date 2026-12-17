package com.gtie.forge;

import static com.gtie.forge.SurvivalClientSmoke.check;

import java.util.UUID;

import net.minecraft.client.resources.I18n;

import org.lwjgl.input.Keyboard;

import com.cleanroommc.modularui.api.widget.Interactable;
import com.cleanroommc.modularui.screen.GuiContainerWrapper;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.gtie.domain.IndustrialNetwork;
import com.gtie.domain.IndustrialNetwork.Kind;
import com.gtie.domain.IndustrialNetwork.Node;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalProtocol;
import com.gtie.domain.TerminalQuery;
import com.gtie.forge.TerminalUI.PageSync;

/** One temporary offline declaration while the player searches an otherwise empty terminal. */
final class SurvivalSlotsSmoke {

    private volatile boolean change;
    private Node reserved;
    private TextFieldWidget search;
    private Interactable header;

    boolean changeRequested() {
        return change;
    }

    void update(UUID owner, TerminalTile terminal) {
        IndustrialNetwork network = terminal.network();
        if (reserved == null) {
            reserved = new Node(
                UUID.randomUUID(),
                Kind.SENSOR,
                new Pos(0, terminal.xCoord - 1, terminal.yCoord + 10, terminal.zCoord),
                IndustrialNetwork.Face.DOWN.mask());
            network.bind(owner, reserved);
        } else {
            check(
                network.sensor(reserved.id) == reserved && !network.isLoaded(reserved.id),
                "query preserved reservation");
            network.unbind(owner, reserved.id);
        }
        change = false;
    }

    boolean started() {
        return search != null;
    }

    void start(GuiContainerWrapper window, PageSync sync) {
        search = SurvivalFilterSmoke.typeCoordinates(window, sync, "99999");
        check(search.onKeyPressed('\r', Keyboard.KEY_RETURN) == Interactable.Result.SUCCESS, "submit missing X");
        change = true;
    }

    boolean observe(GuiContainerWrapper window, PageSync sync, TerminalProtocol message, int x, int y, int z) {
        check(
            message.slots != null && message.slots.cables == 255 && message.slots.terminals == 3,
            "search must not change cable or terminal counts");
        if (message.sequence == 2) {
            check(
                sync.feed.query()
                    .equals(TerminalQuery.of("", State.UNLOADED))
                    && search.getText()
                        .isEmpty()
                    && message.page.total == 1
                    && message.page.rows.get(0).state == State.UNLOADED
                    && message.page.rows.get(0)
                        .coordinates()
                        .equals(x + " " + y + " " + z)
                    && message.page.rows.get(0).stored == -1,
                "reservation address without an EU reading");
            SurvivalPagesSmoke.checkController(window, message, message, true);
            check(header.onMousePressed(1) == Interactable.Result.IGNORE, "keep original return point");
            SurvivalPagesSmoke.back(window, sync);
            return false;
        }
        check(message.page.total == 0 && "99999".equals(search.getText()), "filtered search with no matches");
        SurvivalFilterSmoke.blank(window, "no_matches");
        if (message.sequence == 1) {
            if (message.slots.unloadedSensors == 0) return false;
            check(message.slots.sensors == 31 && message.slots.unloadedSensors == 1, "one offline reservation");
            header = (Interactable) SurvivalPagesSmoke.checkController(window, message, message);
            check(
                header.onMousePressed(1) == Interactable.Result.SUCCESS && sync.display() == null,
                "open unloaded sensors from header");
            SurvivalFilterSmoke.blank(window, "updating");
        } else {
            check(message.sequence == 3 && !sync.feed.canReturn(PageSync.now()), "previous search restored");
            if (message.slots.unloadedSensors != 0) {
                if (header != null) {
                    SurvivalPagesSmoke.checkController(window, message, message);
                    change = true;
                    header = null;
                }
                return false;
            }
            check(header == null && message.slots.sensors == 32, "slot returned during search");
            Interactable cleared = (Interactable) SurvivalPagesSmoke.checkController(window, message, message);
            check(cleared.onMousePressed(1) == Interactable.Result.IGNORE, "released reservation shortcut");
            System.out.println(
                "GTIE PASS: MK I 32 -> 31 -> 32, unloaded list and return, "
                    + I18n.format("gtie.terminal.free_slots", 255, 32, 3)
                    + " / "
                    + I18n.format("gtie.terminal.show_unloaded", 1));
            return true;
        }
        return false;
    }
}
