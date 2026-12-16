package com.gtie.domain;

import java.util.Objects;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.State;

/** Partial coordinate search or an exact X Y Z address, with an optional state. Never stored in a save. */
public final class TerminalQuery {

    public static final int MAX_LENGTH = 32;
    public static final TerminalQuery ALL = new TerminalQuery("", null);

    public final String coordinates;
    public final State state;
    private final boolean exact;

    private TerminalQuery(String coordinates, State state) {
        this.coordinates = coordinates;
        this.state = state;
        exact = coordinates.matches("-?[0-9]+ -?[0-9]+ -?[0-9]+");
    }

    public static TerminalQuery of(String text, State state) {
        if (text == null || text.length() > MAX_LENGTH) return null;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '-' && (c < '0' || c > '9')) return null;
        }
        String coordinates = text.trim()
            .replaceAll(" +", " ");
        return coordinates.isEmpty() && state == null ? ALL : new TerminalQuery(coordinates, state);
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
        return q.state == state && coordinates.equals(q.coordinates);
    }

    @Override
    public int hashCode() {
        return Objects.hash(coordinates, state);
    }
}
