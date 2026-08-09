package ru.statbot.model;

import java.time.LocalDate;

public record Session(State state, String network, LocalDate dateFrom) {
    public enum State { IDLE, WAITING_FROM, WAITING_TO }

    public static Session idle() {
        return new Session(State.IDLE, null, null);
    }
}
