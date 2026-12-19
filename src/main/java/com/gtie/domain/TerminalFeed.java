package com.gtie.domain;

import java.util.ArrayDeque;
import java.util.Deque;

import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;

/** Per-window client state. Coalesce edits and never display an old result under a new filter. */
public final class TerminalFeed {

    public static final long TIMEOUT_MS = 5000;
    private static final long REQUEST_INTERVAL_MS = 200;
    private static final int HISTORY_LIMIT = 4;
    private static final TerminalQuery EMPTY_BUFFERS = TerminalQuery
        .select("", TerminalQuery.Filter.EMPTY_BUFFER, null);
    private static final TerminalQuery LOWEST_CHARGE = TerminalQuery
        .select("", TerminalQuery.Filter.LOWEST_CHARGE, null);
    private static final TerminalQuery UNPOWERED = TerminalQuery.of("", State.NO_POWER);
    private TerminalProtocol latest;
    private TerminalQuery desired = TerminalQuery.ALL, confirmed = TerminalQuery.ALL, pending;
    private long receivedAt, sentAt;
    private boolean sent;
    private int target = -1;
    private int restoring = -1;
    private final Deque<ReturnPoint> history = new ArrayDeque<>();

    // Window-local navigation only. Get fresh rows and power from the server on every return.
    private static final class ReturnPoint {

        final TerminalQuery query;
        final int page;

        ReturnPoint(TerminalQuery query, int page) {
            this.query = query;
            this.page = page;
        }
    }

    public synchronized void receive(TerminalProtocol next, long now) {
        if (next == null) return;
        if (latest != null) {
            if (latest.nonce != next.nonce || next.sequence < latest.sequence) return;
            if (next.sequence != latest.sequence) {
                if (pending == null || next.sequence != latest.sequence + 1) return;
                confirmed = pending;
                pending = null;
            }
        } else if (next.sequence != 0) return;
        if (target >= 0
            && (interrupted(now) || target == next.page.index || target >= TerminalPage.pages(next.page.total)))
            target = -1;
        if (restoring >= 0 && (interrupted(now) || (confirmed.equals(desired)
            && (next.page.index == restoring || restoring >= TerminalPage.pages(next.page.total))))) restoring = -1;
        latest = next;
        receivedAt = now;
    }

    public synchronized boolean interrupted(long now) {
        return latest != null && now - receivedAt >= TIMEOUT_MS;
    }

    public synchronized TerminalProtocol visible(long now) {
        return restoring >= 0 || interrupted(now)
            || !confirmed.equals(desired)
            || (pending != null && !pending.equals(desired)) ? null : latest;
    }

    /** A page may still be drawn during navigation. Hide its details until the next acknowledgement. */
    private TerminalProtocol details(long now) {
        return target >= 0 || pending != null ? null : visible(now);
    }

    public synchronized TerminalProtocol controllerDetails(long now) {
        TerminalProtocol view = details(now);
        return view == null || view.controller == null ? null : view;
    }

    public synchronized Row detailTarget(int slot, long now) {
        TerminalProtocol view = details(now);
        if (view == null || slot < 0 || slot >= view.page.rows.size()) return null;
        return view.page.rows.get(slot);
    }

    public synchronized Row copyTarget(int slot, long now) {
        Row row = detailTarget(slot, now);
        if (row == null) return null;
        return row.hasReading() || row.state == State.DISCONNECTED
            || row.state == State.NO_POWER
            || row.state == State.WAITING ? row : null;
    }

    public synchronized TerminalQuery query() {
        return desired;
    }

    public synchronized void select(TerminalQuery query) {
        if (query == null) return;
        history.clear();
        restoring = -1;
        target = -1;
        desired = query;
    }

    private static boolean sameStatus(Row current, Row shown) {
        return current != null && shown != null
            && current.state == shown.state
            && current.energyStall == shown.energyStall
            && current.recipeCheckEU == shown.recipeCheckEU
            && current.x == shown.x
            && current.y == shown.y
            && current.z == shown.z
            && current.face == shown.face;
    }

    private static boolean stopped(TerminalProtocol view) {
        return view != null && view.controller != null
            && (view.power.status == ControllerPower.Status.DISABLED
                || view.power.status == ControllerPower.Status.LOW_POWER);
    }

    // A new page can arrive between the tooltip and the click, even with the same NO_POWER label.
    private static boolean sameStop(TerminalProtocol current, TerminalProtocol shown) {
        return stopped(current) && stopped(shown)
            && current.nonce == shown.nonce
            && current.sequence == shown.sequence
            && current.power.status == shown.power.status
            && current.power.stored == shown.power.stored
            && current.controller.x == shown.controller.x
            && current.controller.y == shown.controller.y
            && current.controller.z == shown.controller.z;
    }

    public synchronized TerminalProtocol stoppedController(int slot, long now) {
        Row row = detailTarget(slot, now);
        return row != null && row.state == State.NO_POWER && stopped(latest) ? latest : null;
    }

    public synchronized boolean canCopyController(int slot, TerminalProtocol shown, long now) {
        TerminalProtocol current = stoppedController(slot, now);
        return sameStop(current, shown) && slot < shown.page.rows.size()
            && sameStatus(current.page.rows.get(slot), shown.page.rows.get(slot));
    }

    /** An empty filter can hide the outage. Keep the existing unloaded sensor shortcut first. */
    public synchronized TerminalProtocol powerSearchTarget(long now) {
        TerminalProtocol view = controllerDetails(now);
        return stopped(view) && view.page.total == 0
            && view.slots != null
            && view.slots.unloadedSensors == 0
            && view.slots.sensors < IndustrialNetwork.MACHINE_LIMIT
            && !desired.equals(TerminalQuery.ALL)
            && !desired.equals(UNPOWERED) ? view : null;
    }

    public synchronized boolean focusUnpowered(TerminalProtocol shown, long now) {
        return sameStop(powerSearchTarget(now), shown) && focus(UNPOWERED, now);
    }

    public synchronized TerminalQuery chargeTarget(Row row) {
        if (row == null || !row.hasReading() || row.capacity <= 0) return null;
        TerminalQuery query = row.stored == 0 ? EMPTY_BUFFERS : LOWEST_CHARGE;
        return query.equals(desired) ? null : query;
    }

    /** Never switch actions under the cursor if a machine refills or drains between hover and click. */
    public synchronized boolean focusCharge(int slot, Row shown, long now) {
        Row current = detailTarget(slot, now);
        return sameStatus(current, shown) && current.stored == shown.stored
            && current.capacity == shown.capacity
            && focus(chargeTarget(current), now);
    }

    /** Follow the status the player saw. A refresh may change EU without changing the selected state. */
    public synchronized boolean focusState(int slot, Row shown, long now) {
        Row current = detailTarget(slot, now);
        if (!sameStatus(current, shown) || current.removedCable != null
            || shown.removedCable != null
            || (current.state == State.NO_POWER && latest.power.status == ControllerPower.Status.READY)) return false;
        return focus(TerminalQuery.of("", current.state), now);
    }

    /** Follow a visible row. A manual edit or reset starts a new search instead. */
    public synchronized boolean focus(TerminalQuery query, long now) {
        if (query == null || query.equals(desired) || target >= 0 || pending != null || visible(now) == null)
            return false;
        if (history.size() == HISTORY_LIMIT) history.removeFirst();
        history.addLast(new ReturnPoint(confirmed, latest.page.index));
        desired = query;
        return true;
    }

    public synchronized boolean canReturn(long now) {
        return !history.isEmpty() && target < 0 && pending == null && visible(now) != null;
    }

    public synchronized boolean back(long now) {
        if (!canReturn(now)) return false;
        ReturnPoint previous = history.removeLast();
        desired = previous.query;
        // Queries return page zero. Wait for its fresh count before requesting a later page.
        if (previous.page > 0) restoring = previous.page;
        return true;
    }

    /** Accept one click even if the last filter reply arrived before the next send slot. */
    public synchronized boolean turn(int delta, long now) {
        if (target >= 0 || pending != null || visible(now) == null || (delta != 1 && delta != -1)) return false;
        int index = latest.page.index + delta;
        if (index < 0 || index >= TerminalPage.pages(latest.page.total) || latest.sequence == Long.MAX_VALUE)
            return false;
        target = index;
        return true;
    }

    /** Both selection edits and page turns share the per-window rate limit and acknowledgement. */
    public synchronized byte[] request(long now) {
        if (latest == null || interrupted(now) || pending != null || (sent && now - sentAt < REQUEST_INTERVAL_MS))
            return null;
        byte[] message;
        if (!desired.equals(confirmed)) message = latest.request(desired);
        else if (restoring >= 0) message = latest.request(restoring);
        else if (target >= 0) {
            message = latest.request(target);
            target = -1;
        } else return null;
        if (message != null) {
            sentAt = now;
            sent = true;
            pending = desired;
        }
        return message;
    }
}
