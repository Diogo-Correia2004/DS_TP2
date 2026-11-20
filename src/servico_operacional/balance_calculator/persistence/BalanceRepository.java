package servico_operacional.balance_calculator.persistence;

import servico_operacional.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

/**
 * Repositório responsável pela persistência do BalanceCalculator na SQLite operacional.
 * Gere idempotência de eventos, desduplicação de medições, fecho de períodos e saldos.
 */
public class BalanceRepository {

    private final DatabaseManager databaseManager;

    public BalanceRepository(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    public boolean isEventProcessed(String eventoId) throws SQLException {
        String sql = "SELECT 1 FROM eventos_processados WHERE evento_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    public void markEventProcessed(String eventoId, String tipoEvento) throws SQLException {
        String sql = "INSERT OR IGNORE INTO eventos_processados (evento_id, tipo_evento, processado_em) VALUES (?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, tipoEvento);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    public boolean isPeriodClosed(String periodoId) throws SQLException {
        String sql = "SELECT estado FROM periodos WHERE periodo_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return "FECHADO".equalsIgnoreCase(rs.getString("estado"));
                }
                return false;
            }
        }
    }

    public void closePeriod(String periodoId, String timestamp) throws SQLException {
        String sql = "INSERT INTO periodos (periodo_id, estado, fechado_em) VALUES (?, 'FECHADO', ?) " +
                     "ON CONFLICT(periodo_id) DO UPDATE SET estado = 'FECHADO', fechado_em = excluded.fechado_em";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            ps.setString(2, timestamp != null ? timestamp : Instant.now().toString());
            ps.executeUpdate();
        }
    }

    /**
     * Guarda medição de consumo. Se a medição for repetida (mesma casa, periodo e status atrasada), é ignorada.
     */
    public boolean saveMedicaoConsumo(String eventoId, String casaId, String periodoId, double valorKw, boolean atrasada) throws SQLException {
        String sql = "INSERT OR IGNORE INTO medicoes_consumo (evento_id, casa_id, periodo_id, valor_kw, atrasada, recebida_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, casaId);
            ps.setString(3, periodoId);
            ps.setDouble(4, valorKw);
            ps.setInt(5, atrasada ? 1 : 0);
            ps.setString(6, Instant.now().toString());
            int rows = ps.executeUpdate();
            return rows > 0;
        }
    }

    /**
     * Guarda medição de produção. Se for repetida (mesmo telhado, periodo e status atrasada), é ignorada.
     */
    public boolean saveMedicaoProducao(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw, boolean atrasada) throws SQLException {
        String sql = "INSERT OR IGNORE INTO medicoes_producao (evento_id, telhado_id, rua_id, periodo_id, valor_kw, atrasada, recebida_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, telhadoId);
            ps.setString(3, ruaId);
            ps.setString(4, periodoId);
            ps.setDouble(5, valorKw);
            ps.setInt(6, atrasada ? 1 : 0);
            ps.setString(7, Instant.now().toString());
            int rows = ps.executeUpdate();
            return rows > 0;
        }
    }

    public double getProducaoValidaTotal(String periodoId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(valor_kw), 0.0) FROM medicoes_producao WHERE periodo_id = ? AND atrasada = 0";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getDouble(1);
                }
                return 0.0;
            }
        }
    }

    public double getConsumoValidoTotal(String periodoId) throws SQLException {
        String sql = "SELECT COALESCE(SUM(valor_kw), 0.0) FROM medicoes_consumo WHERE periodo_id = ? AND atrasada = 0";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getDouble(1);
                }
                return 0.0;
            }
        }
    }

    public void saveSaldo(String periodoId, double producaoTotal, double consumoTotal, double saldo, boolean temExcedente) throws SQLException {
        String sql = "INSERT INTO saldos_periodo (periodo_id, producao_total_kw, consumo_total_kw, saldo_kw, tem_excedente, calculado_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?) " +
                     "ON CONFLICT(periodo_id) DO UPDATE SET producao_total_kw = excluded.producao_total_kw, " +
                     "consumo_total_kw = excluded.consumo_total_kw, saldo_kw = excluded.saldo_kw, " +
                     "tem_excedente = excluded.tem_excedente, calculado_em = excluded.calculado_em";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            ps.setDouble(2, producaoTotal);
            ps.setDouble(3, consumoTotal);
            ps.setDouble(4, saldo);
            ps.setInt(5, temExcedente ? 1 : 0);
            ps.setString(6, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    public Boolean getPreviousPeriodSurplusState(String currentPeriodoId) throws SQLException {
        String sql = "SELECT tem_excedente FROM saldos_periodo WHERE periodo_id != ? ORDER BY rowid DESC LIMIT 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, currentPeriodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt("tem_excedente") == 1;
                }
                return null;
            }
        }
    }
}
