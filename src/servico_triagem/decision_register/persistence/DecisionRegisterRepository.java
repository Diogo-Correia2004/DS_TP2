package servico_triagem.decision_register.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.database.DatabaseManager;

import java.sql.*;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Repositório responsável por persistir e consultar o histórico de auditoria
 * das decisões de triagem na tabela 'auditoria_triagem' da SQLite (triagem.db).
 *
 * Cumpre o requisito de rastreabilidade (Regra 3 da Triagem e seção 2.3 de ARCHITECTURE.md).
 */
public class DecisionRegisterRepository {

    private static final Logger logger = LoggerFactory.getLogger(DecisionRegisterRepository.class);
    private final DatabaseManager databaseManager;

    public DecisionRegisterRepository(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
    }

    /**
     * Persiste uma decisão de triagem na base de dados de auditoria.
     *
     * @param record Registo com todos os detalhes da decisão tomada
     * @return O id gerado na base de dados
     */
    public long salvarDecisao(DecisionRecord record) {
        String sql = "INSERT INTO auditoria_triagem " +
                     "(telhado_id, rua_id, periodo_id, contexto_enviado_json, resposta_bruta_llm, " +
                     "origem_decisao, motivo_fallback, causa_final, justificacao_final, registado_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

        String registadoEm = (record.registadoEm() != null && !record.registadoEm().isBlank()) 
                ? record.registadoEm() 
                : Instant.now().toString();

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            ps.setString(1, record.telhadoId());
            ps.setString(2, record.ruaId());
            ps.setString(3, record.periodoId());
            ps.setString(4, record.contextoEnviadoJson());
            ps.setString(5, record.respostaBrutaLlm());
            ps.setString(6, record.origemDecisao());
            ps.setString(7, record.motivoFallback());
            ps.setString(8, record.causaFinal());
            ps.setString(9, record.justificacaoFinal());
            ps.setString(10, registadoEm);

            ps.executeUpdate();

            try (ResultSet rs = ps.getGeneratedKeys()) {
                if (rs.next()) {
                    long id = rs.getLong(1);
                    logger.debug("Decisão de triagem registada com id {} para telhado {}", id, record.telhadoId());
                    return id;
                }
            }
            return -1L;
        } catch (SQLException e) {
            logger.error("Erro ao registar decisão de auditoria para telhado {}: {}", record.telhadoId(), e.getMessage());
            throw new RuntimeException("Erro ao persistir decisão de triagem", e);
        }
    }

    /**
     * Consulta todas as decisões de auditoria associadas a um telhado (mais recentes primeiro).
     */
    public List<DecisionRecord> listarDecisoesPorTelhado(String telhadoId) {
        List<DecisionRecord> list = new ArrayList<>();
        String sql = "SELECT id, telhado_id, rua_id, periodo_id, contexto_enviado_json, resposta_bruta_llm, " +
                     "origem_decisao, motivo_fallback, causa_final, justificacao_final, registado_em " +
                     "FROM auditoria_triagem WHERE telhado_id = ? ORDER BY id DESC";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao consultar decisões do telhado {}: {}", telhadoId, e.getMessage());
            throw new RuntimeException("Erro ao listar decisões por telhado", e);
        }
        return list;
    }

    /**
     * Consulta a decisão mais recente registada para um telhado.
     */
    public Optional<DecisionRecord> obterUltimaDecisao(String telhadoId) {
        String sql = "SELECT id, telhado_id, rua_id, periodo_id, contexto_enviado_json, resposta_bruta_llm, " +
                     "origem_decisao, motivo_fallback, causa_final, justificacao_final, registado_em " +
                     "FROM auditoria_triagem WHERE telhado_id = ? ORDER BY id DESC LIMIT 1";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(mapRow(rs));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao obter última decisão do telhado {}: {}", telhadoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar última decisão", e);
        }
        return Optional.empty();
    }

    /**
     * Conta o número de decisões registadas por tipo de origem (IA, FALLBACK_KEYWORDS, FALLBACK_OMISSAO).
     */
    public int contarDecisoesPorOrigem(String origemDecisao) {
        String sql = "SELECT COUNT(*) FROM auditoria_triagem WHERE origem_decisao = ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, origemDecisao);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getInt(1);
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao contar decisões por origem {}: {}", origemDecisao, e.getMessage());
            throw new RuntimeException("Erro ao contar decisões por origem", e);
        }
        return 0;
    }

    private DecisionRecord mapRow(ResultSet rs) throws SQLException {
        return new DecisionRecord(
                rs.getLong("id"),
                rs.getString("telhado_id"),
                rs.getString("rua_id"),
                rs.getString("periodo_id"),
                rs.getString("contexto_enviado_json"),
                rs.getString("resposta_bruta_llm"),
                rs.getString("origem_decisao"),
                rs.getString("motivo_fallback"),
                rs.getString("causa_final"),
                rs.getString("justificacao_final"),
                rs.getString("registado_em")
        );
    }
}
