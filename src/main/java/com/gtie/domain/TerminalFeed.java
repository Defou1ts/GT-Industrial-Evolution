package com.gtie.domain;

import com.gtie.domain.IndustrialNetwork.State;
import com.gtie.domain.TerminalPage.Row;

/** Per-window client state. Coalesce edits and never display an old result under a new filter. */
public final class TerminalFeed {

    public static final long TIMEOUT_MS = 5000;
    private static final long REQUEST_INTERVAL_MS = 200;
    private TerminalProtocol latest;
    private TerminalQuery desired = TerminalQuery.ALL, confirmed = TerminalQuery.ALL, pending;
    private long receivedAt, sentAt;
    private boolean sent;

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
        latest = next;
        receivedAt = now;
    }

    public synchronized boolean interrupted(long now) {
        return latest != null && now - receivedAt >= TIMEOUT_MS;
    }

    public synchronized TerminalProtocol visible(long now) {
        return interrupted(now) || !confirmed.equals(desired) || (pending != null && !pending.equals(desired)) ? null
            : latest;
    }

    /** The old page may still be drawn during navigation. Never act on it or an unverified host. */
    public synchronized Row copyTarget(int slot, long now) {
        TerminalProtocol view = visible(now);
        if (pending != null || view == null || slot < 0 || slot >= view.page.rows.size()) return null;
        Row row = view.page.rows.get(slot);
        return row.hasReading() || row.state == State.DISCONNECTED
            || row.state == State.NO_POWER
            || row.state == State.WAITING ? row : null;
    }

    public synchronized TerminalQuery query() {
        return desired;
    }

    public synchronized void select(TerminalQuery query) {
        if (query != null) desired = query;
    }

    /** Zero delta sends only the latest changed search. A request consumes one acknowledgement. */
    public synchronized byte[] request(int delta, long now) {
        if (latest == null || interrupted(now) || pending != null || (sent && now - sentAt < REQUEST_INTERVAL_MS))
            return null;
        byte[] message;
        if (delta == 0) {
            if (desired.equals(confirmed)) return null;
            message = latest.request(desired);
        } else {
            if (!desired.equals(confirmed) || (delta != -1 && delta != 1)) return null;
            message = latest.request(latest.page.index + delta);
        }
        if (message != null) {
            sentAt = now;
            sent = true;
            pending = desired;
        }
        return message;
    }
}
