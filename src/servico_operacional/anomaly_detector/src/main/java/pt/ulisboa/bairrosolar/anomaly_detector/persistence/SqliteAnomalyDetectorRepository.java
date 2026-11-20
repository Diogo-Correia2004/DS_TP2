package pt.ulisboa.bairrosolar.anomaly_detector.persistence;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

import java.sql.*;
import java.time.Instant;
import java.util.*;

/**
 * Implementação do repositório persistido em SQLite via JDBC.
 * Conforme o esquema SQL definido no ARCHITECTURE.md.
 */
public class SqliteAnomalyDetectorRepository implements AnomalyDetectorRepository {

    private final String dbUrl;

    static {
        try {
            Class.forName("org.sqlite.JDBC");
        } catch (ClassNotFoundException ignored) {}
    }

    public SqliteAnomalyDetectorRepository(String dbPath) {
        this.dbUrl = "jdbc:sqlite:" + dbPath;
    }

    private Connection getConnection() throws SQLException {
        return DriverManager.getConnection(dbUrl);
    }

    @Override
    public void initSchema() {
        String sql = """
            CREATE TABLE IF NOT EXISTS eventos_processados (
                evento_id TEXT PRIMARY KEY,
                tipo_evento TEXT NOT NULL,
                processado_em TEXT NOT NULL
            );

            CREATE TABLE IF NOT EXISTS periodos (
                periodo_id TEXT PRIMARY KEY,
                estado TEXT NOT NULL CHECK (estado IN ('ABERTO', 'FECHADO')),
                fechado_em TEXT
            );

            CREATE TABLE IF NOT EXISTS medicoes_producao (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                evento_id TEXT UNIQUE NOT NULL,
                telhado_id TEXT NOT NULL,
                rua_id TEXT NOT NULL,
                periodo_id TEXT NOT NULL,
                valor_kw REAL NOT NULL,
                atrasada INTEGER NOT NULL DEFAULT 0,
                recebida_em TEXT NOT NULL,
                UNIQUE (telhado_id, periodo_id, atrasada)
            );

            CREATE TABLE IF NOT EXISTS anomalias_detetadas (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                telhado_id TEXT NOT NULL,
                rua_id TEXT NOT NULL,
                periodo_id TEXT NOT NULL,
                producao_telhado_kw REAL NOT NULL,
                media_vizinhos_kw REAL NOT NULL,
                detetada_em TEXT NOT NULL,
                UNIQUE (telhado_id, periodo_id)
            );
            """;

        try (Connection conn = getConnection();
             Statement stmt = conn.createStatement()) {
            for (String statement : sql.split(";")) {
                if (!statement.trim().isEmpty()) {
                    stmt.execute(statement);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao inicializar esquema SQLite: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isEventoProcessado(String eventoId) {
        if (eventoId == null || eventoId.isBlank()) return false;
        String sql = "SELECT 1 FROM eventos_processados WHERE evento_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao verificar evento_processado: " + e.getMessage(), e);
        }
    }

    @Override
    public void marcarEventoProcessado(String eventoId, String tipoEvento) {
        if (eventoId == null || eventoId.isBlank()) return;
        String sql = "INSERT OR IGNORE INTO eventos_processados (evento_id, tipo_evento, processado_em) VALUES (?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, tipoEvento);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao marcar evento_processado: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isPeriodoFechado(String periodoId) {
        String sql = "SELECT estado FROM periodos WHERE periodo_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return "FECHADO".equalsIgnoreCase(rs.getString("estado"));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao consultar estado do período: " + e.getMessage(), e);
        }
        return false;
    }

    @Override
    public void fecharPeriodo(String periodoId, String timestamp) {
        String sql = "INSERT INTO periodos (periodo_id, estado, fechado_em) VALUES (?, 'FECHADO', ?) " +
                     "ON CONFLICT(periodo_id) DO UPDATE SET estado='FECHADO', fechado_em=?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            ps.setString(2, timestamp);
            ps.setString(3, timestamp);
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao fechar período: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean salvarMedicao(MedicaoProducao medicao) {
        String sql = "INSERT OR IGNORE INTO medicoes_producao " +
                     "(evento_id, telhado_id, rua_id, periodo_id, valor_kw, atrasada, recebida_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, medicao.eventoId());
            ps.setString(2, medicao.telhadoId());
            ps.setString(3, medicao.ruaId());
            ps.setString(4, medicao.periodoId());
            ps.setDouble(5, medicao.valorKw());
            ps.setInt(6, medicao.atrasada() ? 1 : 0);
            ps.setString(7, medicao.recebidaEm());

            int rows = ps.executeUpdate();
            return rows > 0;
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao salvar medição de produção: " + e.getMessage(), e);
        }
    }

    @Override
    public Map<String, List<MedicaoProducao>> getMedicoesValidasPorRua(String periodoId) {
        Map<String, List<MedicaoProducao>> result = new LinkedHashMap<>();
        String sql = "SELECT evento_id, telhado_id, rua_id, periodo_id, valor_kw, atrasada, recebida_em " +
                     "FROM medicoes_producao WHERE periodo_id = ? AND atrasada = 0";

        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    MedicaoProducao m = new MedicaoProducao(
                            rs.getString("evento_id"),
                            rs.getString("telhado_id"),
                            rs.getString("rua_id"),
                            rs.getString("periodo_id"),
                            rs.getDouble("valor_kw"),
                            rs.getInt("atrasada") == 1,
                            rs.getString("recebida_em")
                    );
                    result.computeIfAbsent(m.ruaId(), k -> new ArrayList<>()).add(m);
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao consultar medições válidas: " + e.getMessage(), e);
        }
        return result;
    }

    @Override
    public void salvarAnomalia(ProducaoAnomalaEvent anomalia) {
        String sql = "INSERT OR IGNORE INTO anomalias_detetadas " +
                     "(telhado_id, rua_id, periodo_id, producao_telhado_kw, media_vizinhos_kw, detetada_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, anomalia.telhadoId());
            ps.setString(2, anomalia.ruaId());
            ps.setString(3, anomalia.periodoId());
            ps.setDouble(4, anomalia.producaoTelhadoKw());
            ps.setDouble(5, anomalia.mediaVizinhosKw());
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao registrar anomalia: " + e.getMessage(), e);
        }
    }

    @Override
    public List<ProducaoAnomalaEvent> getAnomaliasPorPeriodo(String periodoId) {
        List<ProducaoAnomalaEvent> list = new ArrayList<>();
        String sql = "SELECT telhado_id, rua_id, periodo_id, producao_telhado_kw, media_vizinhos_kw " +
                     "FROM anomalias_detetadas WHERE periodo_id = ?";
        try (Connection conn = getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new ProducaoAnomalaEvent(
                            rs.getString("telhado_id"),
                            rs.getString("rua_id"),
                            rs.getString("periodo_id"),
                            rs.getDouble("producao_telhado_kw"),
                            rs.getDouble("media_vizinhos_kw")
                    ));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Erro ao consultar anomalias: " + e.getMessage(), e);
        }
        return list;
    }
}
