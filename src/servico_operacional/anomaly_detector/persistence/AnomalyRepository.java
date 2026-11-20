package servico_operacional.anomaly_detector.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.*;

/**
 * Repositório responsável pelo acesso e persistência de dados do AnomalyDetector
 * na base de dados SQLite do Serviço Operacional (operacional.db).
 *
 * Gere idempotência, estado de períodos e medições de produção (válidas vs atrasadas).
 */
public class AnomalyRepository {

    private static final Logger logger = LoggerFactory.getLogger(AnomalyRepository.class);
    private final DatabaseManager databaseManager;

    public AnomalyRepository(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    /**
     * Verifica se um evento já foi previamente processado (controlo de idempotência).
     */
    public boolean isEventoProcessado(String eventoId) {
        if (eventoId == null || eventoId.isBlank()) return false;
        String sql = "SELECT 1 FROM eventos_processados WHERE evento_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (SQLException e) {
            logger.error("Erro ao verificar evento_processado {}: {}", eventoId, e.getMessage());
            throw new RuntimeException("Erro ao verificar idempotência de evento", e);
        }
    }

    /**
     * Marca um evento como processado na base de dados.
     */
    public void marcarEventoProcessado(String eventoId, String tipoEvento) {
        if (eventoId == null || eventoId.isBlank()) return;
        String sql = "INSERT OR IGNORE INTO eventos_processados (evento_id, tipo_evento, processado_em) VALUES (?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, tipoEvento);
            ps.setString(3, Instant.now().toString());
            ps.executeUpdate();
        } catch (SQLException e) {
            logger.error("Erro ao marcar evento_processado {}: {}", eventoId, e.getMessage());
            throw new RuntimeException("Erro ao registar evento processado", e);
        }
    }

    /**
     * Verifica se um período já se encontra no estado FECHADO.
     */
    public boolean isPeriodoFechado(String periodoId) {
        String sql = "SELECT estado FROM periodos WHERE periodo_id = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return "FECHADO".equalsIgnoreCase(rs.getString("estado"));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao verificar estado do período {}: {}", periodoId, e.getMessage());
            throw new RuntimeException("Erro ao verificar estado do período", e);
        }
        return false;
    }

    /**
     * Regista o encerramento do período na tabela periodos.
     */
    public void fecharPeriodo(String periodoId, String timestamp) {
        String sql = "INSERT INTO periodos (periodo_id, estado, fechado_em) VALUES (?, 'FECHADO', ?) " +
                     "ON CONFLICT(periodo_id) DO UPDATE SET estado='FECHADO', fechado_em=?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            ps.setString(2, timestamp);
            ps.setString(3, timestamp);
            ps.executeUpdate();
            logger.info("Período {} marcado como FECHADO em {}", periodoId, timestamp);
        } catch (SQLException e) {
            logger.error("Erro ao fechar período {}: {}", periodoId, e.getMessage());
            throw new RuntimeException("Erro ao fechar período na base de dados", e);
        }
    }

    /**
     * Grava uma medição de produção. Desduplica automaticamente graças à restrição
     * UNIQUE(telhado_id, periodo_id, atrasada).
     *
     * @return true se foi gravada; false se for duplicada (ignorada sem erro)
     */
    public boolean salvarMedicao(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw, boolean atrasada) {
        String sql = "INSERT OR IGNORE INTO medicoes_producao " +
                     "(evento_id, telhado_id, rua_id, periodo_id, valor_kw, atrasada, recebida_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId != null ? eventoId : UUID.randomUUID().toString());
            ps.setString(2, telhadoId);
            ps.setString(3, ruaId);
            ps.setString(4, periodoId);
            ps.setDouble(5, valorKw);
            ps.setInt(6, atrasada ? 1 : 0);
            ps.setString(7, Instant.now().toString());

            int affected = ps.executeUpdate();
            return affected > 0;
        } catch (SQLException e) {
            logger.error("Erro ao gravar medição de produção ({}, {}): {}", telhadoId, periodoId, e.getMessage());
            throw new RuntimeException("Erro ao gravar medição de produção", e);
        }
    }

    /**
     * Retorna todas as medições válidas (não atrasadas) para um dado período,
     * estruturadas como um mapa: rua_id -> Map(telhado_id -> valor_kw).
     */
    public Map<String, Map<String, Double>> getMedicoesValidasPorRua(String periodoId) {
        Map<String, Map<String, Double>> resultado = new LinkedHashMap<>();
        String sql = "SELECT telhado_id, rua_id, valor_kw FROM medicoes_producao " +
                     "WHERE periodo_id = ? AND atrasada = 0";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, periodoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String telhadoId = rs.getString("telhado_id");
                    String ruaId = rs.getString("rua_id");
                    double valorKw = rs.getDouble("valor_kw");

                    resultado.computeIfAbsent(ruaId, k -> new LinkedHashMap<>()).put(telhadoId, valorKw);
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao consultar medições válidas do período {}: {}", periodoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar medições válidas", e);
        }
        return resultado;
    }

    /**
     * Obtém a lista dos valores de produção dos vizinhos (restantes telhados da mesma rua)
     * com medição válida para o período indicado.
     */
    public List<Double> getProducoesVizinhos(String ruaId, String periodoId, String telhadoIdExcluir) {
        List<Double> vizinhos = new ArrayList<>();
        String sql = "SELECT valor_kw FROM medicoes_producao " +
                     "WHERE rua_id = ? AND periodo_id = ? AND atrasada = 0 AND telhado_id <> ?";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ruaId);
            ps.setString(2, periodoId);
            ps.setString(3, telhadoIdExcluir);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    vizinhos.add(rs.getDouble("valor_kw"));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao consultar vizinhos da rua {} para período {}: {}", ruaId, periodoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar vizinhos", e);
        }
        return vizinhos;
    }
}
