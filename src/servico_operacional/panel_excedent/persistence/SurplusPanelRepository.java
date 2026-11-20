package servico_operacional.panel_excedent.persistence;

import servico_operacional.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;

/**
 * Repositório responsável pela persistência do estado do painel da comunidade na SQLite.
 * Garante idempotência e mantém a linha única da tabela 'estado_painel'.
 */
public class SurplusPanelRepository {

    private final DatabaseManager databaseManager;

    public record PanelState(boolean excedenteAtivo, String ultimoPeriodoId, String atualizadoEm) {}

    public SurplusPanelRepository(DatabaseManager databaseManager) {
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

    public void updatePanelState(boolean excedenteAtivo, String periodoId) throws SQLException {
        String sql = "INSERT INTO estado_painel (id, excedente_ativo, ultimo_periodo_id, atualizado_em) " +
                     "VALUES (1, ?, ?, ?) " +
                     "ON CONFLICT(id) DO UPDATE SET excedente_ativo = excluded.excedente_ativo, " +
                     "ultimo_periodo_id = excluded.ultimo_periodo_id, atualizado_em = excluded.atualizado_em";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, excedenteAtivo ? 1 : 0);
            ps.setString(2, periodoId);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        }
    }

    public PanelState getPanelState() throws SQLException {
        String sql = "SELECT excedente_ativo, ultimo_periodo_id, atualizado_em FROM estado_painel WHERE id = 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return new PanelState(
                            rs.getInt("excedente_ativo") == 1,
                            rs.getString("ultimo_periodo_id"),
                            rs.getString("atualizado_em")
                    );
                }
                return new PanelState(false, null, Instant.now().toString());
            }
        }
    }
}
