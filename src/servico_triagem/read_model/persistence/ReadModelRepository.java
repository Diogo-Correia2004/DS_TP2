package servico_triagem.read_model.persistence;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Repositório responsável pela persistência e consulta da Vista de Leitura (CQRS)
 * na base de dados SQLite do Serviço de Triagem (triagem.db).
 *
 * Em conformidade com o documento ARCHITECTURE.md (seção 2.1 e schema_triagem.sql).
 */
public class ReadModelRepository {

    private static final Logger logger = LoggerFactory.getLogger(ReadModelRepository.class);
    private final DatabaseManager databaseManager;

    public ReadModelRepository(DatabaseManager databaseManager) {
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
            throw new RuntimeException("Erro ao verificar idempotência no ReadModel", e);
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
            throw new RuntimeException("Erro ao registar evento processado no ReadModel", e);
        }
    }

    /**
     * Armazena uma medição de produção na vista de leitura de telhados.
     *
     * @return true se foi gravado; false se for duplicado (ignorado)
     */
    public boolean salvarProducao(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw) {
        String sql = "INSERT OR IGNORE INTO vista_producao_telhados " +
                     "(evento_id, telhado_id, rua_id, periodo_id, valor_kw, registado_em) " +
                     "VALUES (?, ?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, telhadoId);
            ps.setString(3, ruaId);
            ps.setString(4, periodoId);
            ps.setDouble(5, valorKw);
            ps.setString(6, Instant.now().toString());

            int affected = ps.executeUpdate();
            return affected > 0;
        } catch (SQLException e) {
            logger.error("Erro ao guardar produção na vista CQRS ({}, {}): {}", telhadoId, periodoId, e.getMessage());
            throw new RuntimeException("Erro ao salvar produção no ReadModel", e);
        }
    }

    /**
     * Armazena um relato de morador na vista de leitura de relatos.
     *
     * @return true se foi gravado; false se for duplicado (ignorado)
     */
    public boolean salvarRelato(String eventoId, String telhadoId, String casaId, String textoRelato, String timestampRelato) {
        String sql = "INSERT OR IGNORE INTO vista_relatos_membros " +
                     "(evento_id, telhado_id, casa_id, texto_relato, timestamp_relato) " +
                     "VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, eventoId);
            ps.setString(2, telhadoId);
            ps.setString(3, casaId);
            ps.setString(4, textoRelato);
            ps.setString(5, timestampRelato != null ? timestampRelato : Instant.now().toString());

            int affected = ps.executeUpdate();
            return affected > 0;
        } catch (SQLException e) {
            logger.error("Erro ao guardar relato na vista CQRS para telhado {}: {}", telhadoId, e.getMessage());
            throw new RuntimeException("Erro ao salvar relato no ReadModel", e);
        }
    }

    /**
     * Consulta o histórico de produção mais recente de um telhado (ex.: últimos 4 períodos da última hora),
     * ordenado cronologicamente (do mais antigo para o mais recente).
     *
     * @param telhadoId Identificador do telhado
     * @param limite Quantidade máxima de períodos a recuperar
     * @return Lista dos valores de produção em kW
     */
    public List<Double> getHistoricoProducaoTelhado(String telhadoId, int limite) {
        List<Double> historico = new ArrayList<>();
        String sql = "SELECT valor_kw FROM vista_producao_telhados " +
                     "WHERE telhado_id = ? ORDER BY id DESC LIMIT ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            ps.setInt(2, limite);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    historico.add(rs.getDouble("valor_kw"));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao consultar histórico do telhado {}: {}", telhadoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar histórico de produção", e);
        }
        // Inverte para ficar ordenado cronologicamente (do mais antigo para o mais recente)
        Collections.reverse(historico);
        return historico;
    }

    /**
     * Calcula a média de produção recente dos telhados vizinhos da mesma rua para um dado período,
     * excluindo o telhado sob análise.
     *
     * @param ruaId Identificador da rua
     * @param periodoId Identificador do período
     * @param telhadoIdExcluir Telhado a excluir do cálculo da média dos vizinhos
     * @return Média simples em kW (ou 0.0 se não existirem dados)
     */
    public double getMediaVizinhosRecente(String ruaId, String periodoId, String telhadoIdExcluir) {
        String sql = "SELECT AVG(valor_kw) as media, COUNT(*) as total FROM vista_producao_telhados " +
                     "WHERE rua_id = ? AND periodo_id = ? AND telhado_id <> ?";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, ruaId);
            ps.setString(2, periodoId);
            ps.setString(3, telhadoIdExcluir);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    int total = rs.getInt("total");
                    if (total > 0) {
                        return rs.getDouble("media");
                    }
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao calcular média dos vizinhos da rua {} para período {}: {}", ruaId, periodoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar média dos vizinhos", e);
        }
        return 0.0;
    }

    /**
     * Consulta os relatos mais recentes associados a um telhado (mais recente primeiro).
     *
     * @param telhadoId Identificador do telhado
     * @return Lista com os textos dos relatos submetidos
     */
    public List<String> getRelatosPorTelhado(String telhadoId) {
        List<String> relatos = new ArrayList<>();
        String sql = "SELECT texto_relato FROM vista_relatos_membros " +
                     "WHERE telhado_id = ? ORDER BY id DESC";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, telhadoId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    relatos.add(rs.getString("texto_relato"));
                }
            }
        } catch (SQLException e) {
            logger.error("Erro ao consultar relatos do telhado {}: {}", telhadoId, e.getMessage());
            throw new RuntimeException("Erro ao consultar relatos", e);
        }
        return relatos;
    }

    /**
     * Retorna o texto do relato mais recente associado a um telhado, ou string vazia se inexistente.
     */
    public String getUltimoRelatoPorTelhado(String telhadoId) {
        List<String> relatos = getRelatosPorTelhado(telhadoId);
        return relatos.isEmpty() ? "" : relatos.get(0);
    }
}
