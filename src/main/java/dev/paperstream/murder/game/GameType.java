package dev.paperstream.murder.game;

import java.util.Locale;

public enum GameType {

    CLASSIC,
    DOUBLE_UP,
    INFECTION,
    ASSASSINS;

    public String key() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public String messageKey() {
        return "mode-" + key();
    }

    public boolean classic() {
        return this == CLASSIC || this == DOUBLE_UP;
    }

    public static GameType parse(String raw) {
        if (raw == null) {
            return null;
        }
        return switch (raw.trim().toUpperCase(Locale.ROOT).replace('-', '_')) {
            case "CLASSIC" -> CLASSIC;
            case "DOUBLE_UP", "DOUBLEUP", "DOUBLE" -> DOUBLE_UP;
            case "INFECTION", "INFECTED" -> INFECTION;
            case "ASSASSINS", "ASSASSIN" -> ASSASSINS;
            default -> null;
        };
    }

    public static String names() {
        return "classic, double-up, infection, assassins";
    }
}
