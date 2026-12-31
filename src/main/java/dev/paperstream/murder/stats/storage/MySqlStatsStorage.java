package dev.paperstream.murder.stats.storage;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;

public final class MySqlStatsStorage implements StatsStorage {

    private static final List<String> NUMBERS = List.of(
            "games", "wins", "losses", "kills", "murderer-wins", "detective-wins", "innocent-wins",
            "gold-collected", "bows-earned", "heroes", "playtime-seconds", "coins", "xp", "level");

    private final String url;
    private final Properties login = new Properties();
    private final String table;
    private Connection connection;

    public MySqlStatsStorage(ConfigurationSection config) throws ClassNotFoundException {
        Class.forName("com.mysql.cj.jdbc.Driver");
        boolean ssl = config.getBoolean("use-ssl", false);
        this.url = "jdbc:mysql://" + config.getString("host", "localhost") + ":" + config.getInt("port", 3306)
                + "/" + config.getString("database", "murder")
                + "?connectTimeout=5000&socketTimeout=15000&characterEncoding=UTF-8"
                + (ssl ? "&sslMode=REQUIRED" : "&sslMode=DISABLED&allowPublicKeyRetrieval=true");
        login.setProperty("user", config.getString("user", "root"));
        login.setProperty("password", String.valueOf(config.get("password", "")));
        this.table = "`" + config.getString("table-prefix", "mm_").replaceAll("[^A-Za-z0-9_]", "") + "stats`";
    }

    @Override
    public String name() {
        return "MYSQL";
    }

    @Override
    public boolean shared() {
        return true;
    }

    private Connection connection() throws SQLException {
        if (connection != null && connection.isValid(3)) {
            return connection;
        }
        close();
        connection = DriverManager.getConnection(url, login);
        StringBuilder sql = new StringBuilder("CREATE TABLE IF NOT EXISTS " + table
                + " (uuid CHAR(36) NOT NULL PRIMARY KEY, name VARCHAR(32) NOT NULL");
        for (String key : NUMBERS) {
            sql.append(", ").append(column(key)).append(" BIGINT NOT NULL DEFAULT 0");
        }
        sql.append(", scoreboard_hidden TINYINT NOT NULL DEFAULT 0, owned TEXT, equipped TEXT)");
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate(sql.toString());
        }
        return connection;
    }

    private static String column(String key) {
        return "`" + key.replace('-', '_') + "`";
    }

    @Override
    public synchronized Map<UUID, ConfigurationSection> loadAll() throws SQLException {
        Map<UUID, ConfigurationSection> out = new HashMap<>();
        try (Statement statement = connection().createStatement();
             ResultSet result = statement.executeQuery("SELECT * FROM " + table)) {
            while (result.next()) {
                out.put(UUID.fromString(result.getString("uuid")), read(result));
            }
        }
        return out;
    }

    @Override
    public synchronized ConfigurationSection load(UUID uuid) throws SQLException {
        try (PreparedStatement statement = connection().prepareStatement(
                "SELECT * FROM " + table + " WHERE uuid = ?")) {
            statement.setString(1, uuid.toString());
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? read(result) : null;
            }
        }
    }

    private static ConfigurationSection read(ResultSet result) throws SQLException {
        MemoryConfiguration section = new MemoryConfiguration();
        section.set("name", result.getString("name"));
        for (String key : NUMBERS) {
            section.set(key, result.getLong(key.replace('-', '_')));
        }
        section.set("scoreboard-hidden", result.getInt("scoreboard_hidden") != 0);
        section.set("cosmetics.owned", split(result.getString("owned")));
        for (String pair : split(result.getString("equipped"))) {
            String[] parts = pair.split("=", 2);
            if (parts.length == 2) {
                section.set("cosmetics.equipped." + parts[0], parts[1]);
            }
        }
        return section;
    }

    private static List<String> split(String raw) {
        return raw == null || raw.isEmpty() ? List.of() : Arrays.asList(raw.split(","));
    }

    @Override
    public synchronized void save(Map<UUID, ConfigurationSection> players) throws SQLException {
        List<String> columns = new ArrayList<>(List.of("`name`"));
        NUMBERS.forEach(key -> columns.add(column(key)));
        columns.addAll(List.of("`scoreboard_hidden`", "`owned`", "`equipped`"));
        StringBuilder sql = new StringBuilder("INSERT INTO " + table + " (`uuid`, " + String.join(", ", columns)
                + ") VALUES (?" + ", ?".repeat(columns.size()) + ") ON DUPLICATE KEY UPDATE ");
        for (int i = 0; i < columns.size(); i++) {
            sql.append(i == 0 ? "" : ", ").append(columns.get(i)).append(" = VALUES(").append(columns.get(i)).append(")");
        }
        try (PreparedStatement statement = connection().prepareStatement(sql.toString())) {
            for (Map.Entry<UUID, ConfigurationSection> entry : players.entrySet()) {
                ConfigurationSection section = entry.getValue();
                int index = 1;
                statement.setString(index++, entry.getKey().toString());
                statement.setString(index++, section.getString("name", "?"));
                for (String key : NUMBERS) {
                    statement.setLong(index++, section.getLong(key));
                }
                statement.setInt(index++, section.getBoolean("scoreboard-hidden") ? 1 : 0);
                statement.setString(index++, String.join(",", section.getStringList("cosmetics.owned")));
                List<String> equipped = new ArrayList<>();
                ConfigurationSection worn = section.getConfigurationSection("cosmetics.equipped");
                if (worn != null) {
                    worn.getKeys(false).forEach(key -> equipped.add(key + "=" + worn.getString(key)));
                }
                statement.setString(index, String.join(",", equipped));
                statement.addBatch();
            }
            statement.executeBatch();
        }
    }

    @Override
    public synchronized void close() {
        if (connection != null) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // Verbindung war schon weg
            }
            connection = null;
        }
    }
}
