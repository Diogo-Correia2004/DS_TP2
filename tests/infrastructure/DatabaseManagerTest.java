package infrastructure;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.io.File;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.*;

public class DatabaseManagerTest {

    private File tempOpDb;
    private File tempTriagemDb;

    @BeforeEach
    void setUp() throws Exception {
        tempOpDb = File.createTempFile("test_operacional_", ".db");
        tempTriagemDb = File.createTempFile("test_triagem_", ".db");
    }

    @AfterEach
    void tearDown() {
        if (tempOpDb != null && tempOpDb.exists()) tempOpDb.delete();
        if (tempTriagemDb != null && tempTriagemDb.exists()) tempTriagemDb.delete();
    }

    @Test
    void testOperacionalDatabaseInitialization() throws Exception {
        DatabaseManager dbManager = new DatabaseManager(tempOpDb.getAbsolutePath());

        try (Connection conn = dbManager.getConnection(); Statement stmt = conn.createStatement()) {
            ResultSet rs = stmt.executeQuery("SELECT name FROM sqlite_master WHERE type='table'");
            StringBuilder tables = new StringBuilder();
            while (rs.next()) {
                tables.append(rs.getString("name")).append(" ");
            }

            assertTrue(tables.toString().contains("eventos_processados"));
            assertTrue(tables.toString().contains("membros"));
            assertTrue(tables.toString().contains("periodos"));
            assertTrue(tables.toString().contains("medicoes_consumo"));
            assertTrue(tables.toString().contains("medicoes_producao"));
            assertTrue(tables.toString().contains("saldos_periodo"));
            assertTrue(tables.toString().contains("estado_painel"));
            assertTrue(tables.toString().contains("pedidos_intervencao"));
        }
    }

    @Test
    void testTriagemDatabaseInitialization() throws Exception {
        servico_triagem.infrastructure.database.DatabaseManager dbManager = 
                new servico_triagem.infrastructure.database.DatabaseManager(tempTriagemDb.getAbsolutePath());

        try (Connection conn = dbManager.getConnection(); Statement stmt = conn.createStatement()) {
            ResultSet rs = stmt.executeQuery("SELECT name FROM sqlite_master WHERE type='table'");
            StringBuilder tables = new StringBuilder();
            while (rs.next()) {
                tables.append(rs.getString("name")).append(" ");
            }

            assertTrue(tables.toString().contains("eventos_processados"));
            assertTrue(tables.toString().contains("vista_producao_telhados"));
            assertTrue(tables.toString().contains("vista_relatos_membros"));
            assertTrue(tables.toString().contains("auditoria_triagem"));
        }
    }
}
