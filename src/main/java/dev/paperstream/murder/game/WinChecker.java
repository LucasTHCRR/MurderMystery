package dev.paperstream.murder.game;

public final class WinChecker {

    public enum Result {

        NONE,
        INNOCENTS,
        MURDERERS,

        ASSASSIN,

        DRAW,

        ABORTED
    }

    private WinChecker() {
    }

    public static Result check(Arena arena) {
        if (arena.state() != GameState.RUNNING) {
            return Result.NONE;
        }
        int aliveKillers = 0;
        int aliveOthers = 0;
        int infected = 0;
        int participants = 0;
        for (GamePlayer participant : arena.participants()) {
            if (participant.spectator()) {
                continue;
            }
            participants++;
            if (participant.role() == Role.INFECTED) {
                infected++;
            }
            if (!participant.alive()) {
                continue;
            }
            if (participant.role() != null && participant.role().isKiller()) {
                aliveKillers++;
            } else {
                aliveOthers++;
            }
        }
        if (participants == 0) {
            return Result.ABORTED;
        }
        return switch (arena.type()) {
            case INFECTION -> aliveOthers == 0 ? Result.MURDERERS
                    : infected == 0 ? Result.INNOCENTS : Result.NONE;
            case ASSASSINS -> aliveKillers == 0 ? Result.DRAW
                    : aliveKillers == 1 ? Result.ASSASSIN : Result.NONE;
            default -> classic(aliveKillers, aliveOthers);
        };
    }

    private static Result classic(int aliveMurderers, int aliveInnocents) {
        if (aliveMurderers == 0 && aliveInnocents == 0) {
            return Result.DRAW;
        }
        if (aliveMurderers == 0) {
            return Result.INNOCENTS;
        }
        return aliveInnocents == 0 ? Result.MURDERERS : Result.NONE;
    }

    public static Result onTimeOver(Arena arena) {
        return arena.type() == GameType.ASSASSINS ? Result.DRAW : Result.INNOCENTS;
    }

    public static boolean won(Arena arena, GamePlayer participant, Result result) {
        Role role = participant.role();
        if (role == null) {
            return false;
        }
        return switch (result) {
            case INNOCENTS -> role.isInnocentSide();
            // Wer erst angesteckt wurde, hat nicht mit den Infizierten gewonnen
            case MURDERERS -> arena.type() == GameType.INFECTION
                    ? participant.startRole() == Role.INFECTED : role == Role.MURDERER;
            case ASSASSIN -> role == Role.ASSASSIN && participant.alive();
            default -> false;
        };
    }
}
