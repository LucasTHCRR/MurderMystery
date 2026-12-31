package dev.paperstream.murder.game;

import java.util.Collection;
import java.util.Locale;

public enum Role {

    INNOCENT("role.innocent"),
    DETECTIVE("role.detective"),
    MURDERER("role.murderer"),
    SURVIVOR("role.survivor"),
    INFECTED("role.infected"),
    ASSASSIN("role.assassin");

    private final String messageKey;

    Role(String messageKey) {
        this.messageKey = messageKey;
    }

    public String messageKey() {
        return messageKey;
    }

    public String lower() {
        return name().toLowerCase(Locale.ROOT);
    }

    public boolean isKiller() {
        return this == MURDERER || this == INFECTED || this == ASSASSIN;
    }

    public boolean isInnocentSide() {
        return !isKiller();
    }

    // Ältere Configs kennen nur die drei klassischen Rollen
    public boolean listedIn(Collection<String> names) {
        return names.contains(name()) || names.contains(classicName());
    }

    private String classicName() {
        return switch (this) {
            case SURVIVOR -> "INNOCENT";
            case INFECTED, ASSASSIN -> "MURDERER";
            default -> name();
        };
    }

    public static Role parse(String name) {
        if (name == null) {
            return null;
        }
        try {
            return valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    public static String names() {
        return "INNOCENT, DETECTIVE, MURDERER";
    }
}
