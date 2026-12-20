package dev.lifeboat.scoreboard;

/** One dot's colour on the scoreboard; the small integer code travels on the live stream. */
public enum PassengerState {
    AT_HOME(0, "At home"),
    ON_THE_WAY(1, "On the way"),
    AIRPORT_FOR_NOTHING(2, "At the airport for nothing"),
    REBOOKED(3, "Rebooked");

    private final int code;
    private final String label;

    PassengerState(int code, String label) {
        this.code = code;
        this.label = label;
    }

    public int code() {
        return code;
    }

    public String label() {
        return label;
    }
}
