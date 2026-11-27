package servico_triagem.infrastructure.database;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Gestor da base de dados SQLite do Serviço de Triagem.
 * Inicializa a ligação e executa o schema_triagem.sql automaticamente.
 */
public class DatabaseManager {

    private final String dbPath;

    public DatabaseManager(String dbPath) {
        this.dbPath = dbPath;
        initDatabase();
    }

    public Connection getConnection() throws SQLException {
        return DriverManager.getConnection("jdbc:sqlite:" + dbPath);
    }

    private void initDatabase() {
        try {
            Path path = Paths.get(dbPath);
            if (path.getParent() != null && !Files.exists(path.getParent())) {
                Files.createDirectories(path.getParent());
            }

            try (Connection conn = getConnection(); Statement stmt = conn.createStatement()) {
                stmt.execute("PRAGMA foreign_keys = ON;");
                stmt.execute("PRAGMA journal_mode = DELETE;");

                String schemaSql = loadSchemaSql();
                for (String sqlStatement : schemaSql.split(";")) {
                    String trimmed = sqlStatement.trim();
                    if (!trimmed.isEmpty()) {
                        stmt.execute(trimmed);
                    }
                }
            }
        } catch (Exception e) {
            throw new RuntimeException("Falha ao inicializar a base de dados de triagem em " + dbPath + ": " + e.getMessage(), e);
        }
    }

    private String loadSchemaSql() throws IOException {
        Path directPath = Paths.get("src/servico_triagem/data/schema_triagem.sql");
        if (Files.exists(directPath)) {
            return Files.readString(directPath, StandardCharsets.UTF_8);
        }

        try (InputStream is = getClass().getResourceAsStream("/servico_triagem/data/schema_triagem.sql")) {
            if (is != null) {
                return new String(is.readAllBytes(), StandardCharsets.UTF_8);
            }
        }

        throw new IOException("Ficheiro schema_triagem.sql não encontrado.");
    }
}
