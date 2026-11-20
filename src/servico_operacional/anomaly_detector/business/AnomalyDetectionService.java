package servico_operacional.anomaly_detector.business;

import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoAnomalaEvent;
import eventos.ProducaoMedidaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.anomaly_detector.domain.AnomalyEvaluationResult;
import servico_operacional.anomaly_detector.domain.AnomalyThresholdPolicy;
import servico_operacional.anomaly_detector.persistence.AnomalyRepository;

import java.util.*;
import java.util.function.Consumer;

/**
 * Serviço responsável por comparar a produção de cada telhado com a média dos vizinhos
 * da mesma rua e identificar anomalias sem recorrer a inteligência artificial.
 *
 * Implementa as regras estritas da User Story US4 e da Seção 3.1 do PDF:
 * - Deteção no fecho do período (periodo.encerrado);
 * - Mínimo de 3 vizinhos com medições válidas da mesma rua;
 * - Limiar de 40% ou mais abaixo da média (<= 60% da média simples dos vizinhos);
 * - Proteção contra quebra generalizada da rua (não gera falsa anomalia se a rua inteira baixar);
 * - Idempotência e separação de medições atrasadas para auditoria.
 */
public class AnomalyDetectionService {

    private static final Logger logger = LoggerFactory.getLogger(AnomalyDetectionService.class);

    private final AnomalyRepository repository;
    private final AnomalyThresholdPolicy policy;
    private final Consumer<ProducaoAnomalaEvent> anomalyPublisher;

    public AnomalyDetectionService(
            AnomalyRepository repository,
            AnomalyThresholdPolicy policy,
            Consumer<ProducaoAnomalaEvent> anomalyPublisher
    ) {
        this.repository = Objects.requireNonNull(repository, "repository não pode ser nulo");
        this.policy = Objects.requireNonNull(policy, "policy não pode ser nulo");
        this.anomalyPublisher = anomalyPublisher != null ? anomalyPublisher : e -> {};
    }

    public AnomalyDetectionService(AnomalyRepository repository) {
        this(repository, new AnomalyThresholdPolicy(), null);
    }

    /**
     * Processa a chegada de uma medição de produção (producao.medida).
     *
     * @param event Evento com a medição
     * @param eventoId Identificador único do evento (para idempotência)
     * @return true se a medição foi registada com sucesso; false se for duplicada ou reprocessamento
     */
    public synchronized boolean processarMedicaoProducao(ProducaoMedidaEvent event, String eventoId) {
        if (event == null) return false;

        String idControlo = (eventoId != null && !eventoId.isBlank()) 
                ? eventoId 
                : "medicao_" + event.telhadoId() + "_" + event.periodoId();

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(idControlo)) {
            logger.debug("Evento de medição já processado: {}", idControlo);
            return false;
        }

        // 2. Verificar se o período já encerrou (medição atrasada)
        boolean periodoFechado = repository.isPeriodoFechado(event.periodoId());
        if (periodoFechado) {
            logger.warn("Medição atrasada recebida para período FECHADO {}: telhado={}, valor={} kW. Guardada para auditoria.",
                    event.periodoId(), event.telhadoId(), event.valorKw());
        }

        // 3. Salvar medição (com flag atrasada e desduplicação na BD)
        boolean salva = repository.salvarMedicao(
                idControlo,
                event.telhadoId(),
                event.ruaId(),
                event.periodoId(),
                event.valorKw(),
                periodoFechado
        );

        // 4. Registar evento processado
        repository.marcarEventoProcessado(idControlo, ProducaoMedidaEvent.ROUTING_KEY);

        return salva;
    }

    /**
     * Processa o encerramento do período (periodo.encerrado).
     * Fecha o período, analisa todas as ruas e telhados, e publica producao.anomala
     * para cada anomalia detetada.
     *
     * @param event Evento de período encerrado
     * @param eventoId Identificador único do evento
     * @return Lista das anomalias identificadas e publicadas
     */
    public synchronized List<ProducaoAnomalaEvent> processarPeriodoEncerrado(PeriodoEncerradoEvent event, String eventoId) {
        if (event == null) return Collections.emptyList();

        String idControlo = (eventoId != null && !eventoId.isBlank())
                ? eventoId
                : "periodo_encerrado_" + event.periodoId();

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(idControlo)) {
            logger.info("Encerramento do período {} já foi previamente processado.", event.periodoId());
            return Collections.emptyList();
        }

        // 2. Marcar período como FECHADO
        repository.fecharPeriodo(event.periodoId(), event.timestamp());

        // 3. Obter todas as medições válidas (não atrasadas) por rua
        Map<String, Map<String, Double>> medicoesPorRua = repository.getMedicoesValidasPorRua(event.periodoId());
        List<ProducaoAnomalaEvent> anomaliasDetetadas = new ArrayList<>();

        logger.info("A avaliar deteção de anomalias para o período {} em {} rua(s)...",
                event.periodoId(), medicoesPorRua.size());

        // 4. Avaliar cada rua e cada telhado
        for (Map.Entry<String, Map<String, Double>> entry : medicoesPorRua.entrySet()) {
            String ruaId = entry.getKey();
            Map<String, Double> telhadosDaRua = entry.getValue();

            for (Map.Entry<String, Double> telhadoEntry : telhadosDaRua.entrySet()) {
                String telhadoId = telhadoEntry.getKey();
                double producaoTelhado = telhadoEntry.getValue();

                // Recolher os vizinhos da mesma rua (excluindo o telhado atual)
                List<Double> producoesVizinhos = new ArrayList<>();
                for (Map.Entry<String, Double> vizinhoEntry : telhadosDaRua.entrySet()) {
                    if (!vizinhoEntry.getKey().equals(telhadoId)) {
                        producoesVizinhos.add(vizinhoEntry.getValue());
                    }
                }

                // Avaliar pela política de regras sem IA
                AnomalyEvaluationResult resultado = policy.avaliar(
                        telhadoId,
                        ruaId,
                        event.periodoId(),
                        producaoTelhado,
                        producoesVizinhos
                );

                if (resultado.anomaliaDetetada()) {
                    logger.warn("ANOMALIA DETETADA no telhado {} da rua {}: prod={} kW, média vizinhos={} kW ({} vizinhos)",
                            telhadoId, ruaId, producaoTelhado, resultado.mediaVizinhosKw(), resultado.totalVizinhosComMedicao());

                    ProducaoAnomalaEvent eventoAnomalia = new ProducaoAnomalaEvent(
                            telhadoId,
                            ruaId,
                            event.periodoId(),
                            producaoTelhado,
                            resultado.mediaVizinhosKw()
                    );

                    anomaliasDetetadas.add(eventoAnomalia);

                    // Publicar o evento producao.anomala
                    try {
                        anomalyPublisher.accept(eventoAnomalia);
                    } catch (Exception e) {
                        logger.error("Erro ao emitir evento producao.anomala para telhado {}: {}", telhadoId, e.getMessage());
                    }
                } else {
                    logger.debug("Telhado {} normal (período {}): {}", telhadoId, event.periodoId(), resultado.motivo());
                }
            }
        }

        // 5. Marcar evento como processado
        repository.marcarEventoProcessado(idControlo, PeriodoEncerradoEvent.ROUTING_KEY);
        logger.info("Período {} encerrado: {} anomalia(s) detetada(s) e comunicada(s).",
                event.periodoId(), anomaliasDetetadas.size());

        return anomaliasDetetadas;
    }

    public AnomalyRepository getRepository() {
        return repository;
    }

    public AnomalyThresholdPolicy getPolicy() {
        return policy;
    }
}
