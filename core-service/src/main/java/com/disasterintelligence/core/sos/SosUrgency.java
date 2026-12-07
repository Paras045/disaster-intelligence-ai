package com.disasterintelligence.core.sos;

public enum SosUrgency {
    LOW(1),
    HIGH(2),
    CRITICAL(3);

    private final int rank;

    SosUrgency(int rank) {
        this.rank = rank;
    }

    public boolean outranks(SosUrgency other) {
        return rank > other.rank;
    }
}
