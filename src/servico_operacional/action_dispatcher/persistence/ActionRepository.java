package servico_operacional.action_dispatcher.persistence;

import servico_operacional.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Repositório responsável pela persistência do ActionDispatcher na SQLite operacional.
 * Gere controlo de idempotência, consulta de membros e registo de pedidos de intervenção.
 */
public class ActionRepository {

    private final DatabaseManager databaseManager;

    public record MembroInfo(String casaId, String telhadoId, String ruaId, String nomeMembro, String contacto) {}

    public record PedidoIntervencao(
            int id,
            String telhadoId,
            String casaId,
            String periodoId,
            String causa,
            String tipoAcao,
            String justificacao,
            String estado,
            String criadoEm
    ) {}

    public ActionRepository(DatabaseManager databaseManager) {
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

    public Optional<MembroInfo> findMembroByTelhado(String telhadoId) throws SQLException {
        List<MembroInfo> membros = findMembrosByTelhado(telhadoId);
        return membros.isEmpty() ? Optional.empty() : Optional.of(membros.get(0));
    }

    public List<MembroInfo> findMembrosByTelhado(String telhadoId) throws SQLException {
        String sql = "SELECT casa_id, telhado_id, rua_id, nome_membro, contacto FROM membros WHERE telhado_id = ?";
        List<MembroInfo> list = new java.util.ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new MembroInfo(
                            rs.getString("casa_id"),
                            rs.getString("telhado_id"),
                            rs.getString("rua_id"),
                            rs.getString("nome_membro"),
                            rs.getString("contacto")
                    ));
                }
            }
        }
        return list;
    }

    public int savePedidoIntervencao(String telhadoId, String casaId, String periodoId, String causa, String tipoAcao, String justificacao) throws SQLException {
        String sql = "INSERT INTO pedidos_intervencao (telhado_id, casa_id, periodo_id, causa, tipo_acao, justificacao, estado, criado_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?, 'ABERTO', ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, PreparedStatement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, telhadoId);
            ps.setString(2, casaId);
            ps.setString(3, periodoId);
            ps.setString(4, causa);
            ps.setString(5, tipoAcao);
            ps.setString(6, justificacao);
            ps.setString(7, Instant.now().toString());
            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
            return -1;
        }
    }

    public int countPedidosIntervencao(String telhadoId, String periodoId) throws SQLException {
        String sql = "SELECT COUNT(*) FROM pedidos_intervencao WHERE telhado_id = ? AND periodo_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            ps.setString(2, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
                return 0;
            }
        }
    }
}
