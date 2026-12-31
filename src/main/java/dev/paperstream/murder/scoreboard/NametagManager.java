package dev.paperstream.murder.scoreboard;

import dev.paperstream.murder.MurderPlugin;
import dev.paperstream.murder.game.Arena;
import dev.paperstream.murder.game.GamePlayer;
import dev.paperstream.murder.game.GameState;
import dev.paperstream.murder.game.Role;
import dev.paperstream.murder.util.Ph;
import dev.paperstream.murder.util.Text;
import org.bukkit.entity.Player;
import org.bukkit.scoreboard.Scoreboard;
import org.bukkit.scoreboard.Team;

public final class NametagManager {

    private static final String TEAM = "mm_hidden";
    private static final String ROLE_TEAM = "mm_r_";

    private final MurderPlugin plugin;

    public NametagManager(MurderPlugin plugin) {
        this.plugin = plugin;
    }

    public void apply(Arena arena, Player player) {
        refresh(arena);
    }

    public void refresh(Arena arena) {
        boolean hideNames = plugin.settings().getBoolean(arena, "nametags.hide-above-head", true);
        boolean showRoles = plugin.settings().getBoolean(arena, "spectator.can-see-roles", true);
        boolean hideInLobby = plugin.settings().getBoolean(arena, "nametags.hide-in-lobby", false);
        boolean running = arena.state() == GameState.RUNNING || arena.state() == GameState.ENDING;
        boolean hide = running || hideInLobby;

        for (Player viewer : arena.onlinePlayers()) {
            Scoreboard board = plugin.boards().boardOf(viewer);
            for (Role role : Role.values()) {
                Team old = board.getTeam(ROLE_TEAM + role.lower());
                if (old != null) {
                    old.unregister();
                }
            }
            GamePlayer viewerParticipant = arena.participant(viewer.getUniqueId());
            boolean viewerIsSpectator = viewerParticipant != null && viewerParticipant.respawnAt() <= 0
                    && (viewerParticipant.spectator() || !viewerParticipant.alive());
            boolean roles = running && showRoles && viewerIsSpectator;
            if (!hideNames && !roles) {
                continue;
            }
            Team team = board.getTeam(TEAM);
            if (team == null) {
                team = board.registerNewTeam(TEAM);
            }
            team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                    hide && hideNames ? Team.OptionStatus.NEVER : Team.OptionStatus.ALWAYS);
            team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            team.setCanSeeFriendlyInvisibles(false);

            boolean showToSpectators = !plugin.settings()
                    .getBoolean(arena, "nametags.hide-for-spectators", false);
            if (viewerIsSpectator && showToSpectators) {
                team.setOption(Team.Option.NAME_TAG_VISIBILITY, Team.OptionStatus.ALWAYS);
            }

            for (String entry : team.getEntries()) {
                team.removeEntry(entry);
            }
            for (Player member : arena.onlinePlayers()) {
                team.addEntry(member.getName());
            }
            if (roles) {
                showRoles(arena, board, team);
            }
        }
    }

    private void showRoles(Arena arena, Scoreboard board, Team hidden) {
        for (GamePlayer participant : arena.participants()) {
            Role role = participant.role();
            if (role == null || !participant.alive() || participant.spectator()) {
                continue;
            }
            Team team = board.getTeam(ROLE_TEAM + role.lower());
            if (team == null) {
                team = board.registerNewTeam(ROLE_TEAM + role.lower());
                team.prefix(Text.of(plugin.msg().rawString(role.messageKey()) + " &8| &f"));
                team.setOption(Team.Option.NAME_TAG_VISIBILITY,
                        hidden.getOption(Team.Option.NAME_TAG_VISIBILITY));
                team.setOption(Team.Option.COLLISION_RULE, Team.OptionStatus.NEVER);
            }
            team.addEntry(participant.name());
        }
    }

    public void clear(Player player) {
        Scoreboard board = plugin.boards().boardOf(player);
        Team team = board.getTeam(TEAM);
        if (team != null) {
            team.unregister();
        }
    }

    public void remove(Arena arena, Player player) {
        for (Player viewer : arena.onlinePlayers()) {
            Team team = plugin.boards().boardOf(viewer).getTeam(TEAM);
            if (team != null && team.hasEntry(player.getName())) {
                team.removeEntry(player.getName());
            }
        }
    }

    public String alias(Arena arena, GamePlayer participant) {
        String pattern = plugin.settings().getString(arena, "nametags.chat-alias", "&7Player %number%");
        return Text.fill(pattern, Ph.of("number", participant.aliasNumber()));
    }

    public String chatName(Arena arena, GamePlayer participant, Player player) {
        if (arena != null && participant != null && participant.aliasNumber() > 0
                && plugin.settings().getBoolean(arena, "nametags.hide-in-chat", false)) {
            return alias(arena, participant);
        }
        return player.getName();
    }

    public String tablistName(Arena arena, GamePlayer participant, Player player) {
        if (arena != null && participant != null && participant.aliasNumber() > 0
                && plugin.settings().getBoolean(arena, "nametags.hide-in-tablist", false)) {
            String pattern = plugin.settings().getString(arena, "nametags.tablist-alias", "&7Player %number%");
            return Text.fill(pattern, Ph.of("number", participant.aliasNumber()));
        }
        return player.getName();
    }
}
