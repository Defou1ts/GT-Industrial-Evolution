package com.gtie.domain;

import java.util.Objects;

import com.gtie.domain.IndustrialNetwork.Pos;
import com.gtie.domain.IndustrialNetwork.State;

/** A literal substring of the displayed X Y Z triple and an optional exact state. Never stored in a save. */
public final class TerminalQuery {

    public static final int MAX_LENGTH = 32;
    public static final TerminalQuery ALL = new TerminalQuery("", null);

    public final String coordinates;
    public final State state;

    private TerminalQuery(String coordinates, State state) {
        this.coordinates = coordinates;
        this.state = state;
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
        return coordinates.isEmpty() || (pos.x + " " + pos.y + " " + pos.z).contains(coordinates);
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
