package pt.ulisboa.bairrosolar.anomaly_detector.persistence;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

import java.util.List;
import java.util.Map;

/**
 * Interface do repositório de persistência do componente ProductionAnomalyDectector.
 * Segue o isolamento da base de dados local do Serviço Operacional descrito em ARCHITECTURE.md.
 */
public interface AnomalyDetectorRepository {

    /**
     * Inicializa o esquema de base de dados (tabelas se não existirem).
     */
    void initSchema();

    /**
     * Verifica se um evento com o dado eventoId já foi processado (Controlo de Idempotência).
     */
    boolean isEventoProcessado(String eventoId);

    /**
     * Regista que um evento foi processado com sucesso.
     */
    void marcarEventoProcessado(String eventoId, String tipoEvento);

    /**
     * Verifica se o período indicado já se encontra encerrado (FECHADO).
     */
    boolean isPeriodoFechado(String periodoId);

    /**
     * Regista o encerramento de um período (estado FECHADO).
     */
    void fecharPeriodo(String periodoId, String timestamp);

    /**
     * Grava uma medição de produção recebida.
     * Deve garantir que duplicados para o mesmo (telhado_id, periodo_id, atrasada)
     * não geram duplicados no cálculo nem exceções.
     *
     * @return true se a medição foi guardada com sucesso; false se foi identificada como duplicada
     */
    boolean salvarMedicao(MedicaoProducao medicao);

    /**
     * Obtém todas as medições válidas (não atrasadas) para um determinado período,
     * agrupadas por rua_id.
     */
    Map<String, List<MedicaoProducao>> getMedicoesValidasPorRua(String periodoId);

    /**
     * Regista uma anomalia detetada para fins de rastreabilidade e auditoria.
     */
    void salvarAnomalia(ProducaoAnomalaEvent anomalia);

    /**
     * Obtém as anomalias registadas para um dado período.
     */
    List<ProducaoAnomalaEvent> getAnomaliasPorPeriodo(String periodoId);
}
