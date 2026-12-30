package com.gtie.domain;

import java.util.Objects;

import com.gtie.domain.IndustrialNetwork.Face;
import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.Reading;
import com.gtie.domain.IndustrialNetwork.State;

/**
 * Partial coordinate search or an exact X Y Z address, with optional state and cover face filters. Never stored in a
 * save.
 */
public final class TerminalQuery {

    public static final int MAX_LENGTH = 32;
    public static final TerminalQuery ALL = new TerminalQuery("", Filter.ALL, null);

    // Query selectors only. Keep the original codes 0 (all) and 1–9 (individual states) stable on the wire.
    public enum Filter {

        ALL,
        UNLOADED,
        DISCONNECTED,
        NO_POWER,
        WAITING,
        ACTIVE,
        IDLE,
        UNAVAILABLE,
        ERROR,
        STALE,
        NO_READING,
        AT_BREAK,
        EMPTY_BUFFER,
        LOWEST_CHARGE,
        NEAREST,
        MULTI_COVER;

        boolean matches(State state, Reading reading) {
            if (this == NEAREST) return state.hasReading() && reading != null;
            if (this == EMPTY_BUFFER || this == LOWEST_CHARGE) {
                return state.hasReading() && reading != null
                    && reading.capacityEU > 0
                    && (this == LOWEST_CHARGE || reading.storedEU == 0);
            }
            if (this == AT_BREAK) return state == State.DISCONNECTED;
            if (this == NO_READING) return !state.hasReading();
            return this == ALL || this == MULTI_COVER || name().equals(state.name());
        }
    }

    public final String coordinates;
    public final Filter filter;
    public final Face face;
    private final boolean exact;

    private TerminalQuery(String coordinates, Filter filter, Face face) {
        this.coordinates = coordinates;
        this.filter = filter;
        this.face = face;
        exact = coordinates.matches("-?[0-9]+ -?[0-9]+ -?[0-9]+");
    }

    public static TerminalQuery of(String text, State state) {
        return select(text, state == null ? Filter.ALL : Filter.valueOf(state.name()), null);
    }

    public static TerminalQuery select(String text, Filter filter, Face face) {
        if (filter == null || text == null || text.length() > MAX_LENGTH) return null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '-' && (c < '0' || c > '9')) return null;
        }
        String coordinates = text.trim()
            .replaceAll(" +", " ");
        return coordinates.isEmpty() && filter == Filter.ALL && face == null ? ALL
            : new TerminalQuery(coordinates, filter, face);
    }

    boolean matches(Pos pos) {
        if (coordinates.isEmpty()) return true;
        String address = pos.x + " " + pos.y + " " + pos.z;
        return exact ? address.equals(coordinates) : address.contains(coordinates);
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof TerminalQuery)) return false;
        TerminalQuery q = (TerminalQuery) other;
        return q.filter == filter && q.face == face && coordinates.equals(q.coordinates);
    }

    @Override
    public int hashCode() {
        return Objects.hash(coordinates, filter, face);
    }
}
