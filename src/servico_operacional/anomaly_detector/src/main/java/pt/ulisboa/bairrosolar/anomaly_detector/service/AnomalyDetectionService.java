package pt.ulisboa.bairrosolar.anomaly_detector.service;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyEvaluationResult;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.EventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.AnomalyDetectorRepository;

import java.util.*;

/**
 * Serviço que implementa a lógica central de negócio da deteção estatística de anomalias sem IA.
 */
public class AnomalyDetectionService {

    private final AnomalyDetectorRepository repository;
    private final EventPublisher publisher;
    private final AnomalyThresholdPolicy policy;

    public AnomalyDetectionService(
            AnomalyDetectorRepository repository,
            EventPublisher publisher,
            AnomalyThresholdPolicy policy
    ) {
        this.repository = Objects.requireNonNull(repository, "repository não pode ser nulo");
        this.publisher = Objects.requireNonNull(publisher, "publisher não pode ser nulo");
        this.policy = Objects.requireNonNull(policy, "policy não pode ser nulo");
    }

    /**
     * Processa a chegada de uma medição de produção (producao.medida).
     * Trata idempotência, desduplicação e marcação de medições atrasadas.
     */
    public synchronized boolean processarProducaoMedida(ProducaoMedidaEvent event) {
        if (event == null) return false;

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(event.eventoId())) {
            return false;
        }

        // 2. Verificação de fecho do período (atrasada vs válida)
        boolean periodoFechado = repository.isPeriodoFechado(event.periodoId());
        MedicaoProducao medicao;
        if (periodoFechado) {
            // Guardada para efeitos de auditoria, sem afetar cálculos concluídos
            medicao = MedicaoProducao.atrasada(
                    event.eventoId(),
                    event.telhadoId(),
                    event.ruaId(),
                    event.periodoId(),
                    event.valorKw()
            );
        } else {
            // Medição válida para o período corrente
            medicao = MedicaoProducao.valida(
                    event.eventoId(),
                    event.telhadoId(),
                    event.ruaId(),
                    event.periodoId(),
                    event.valorKw()
            );
        }

        // 3. Persistência e desduplicação (UNIQUE no banco)
        boolean gravada = repository.salvarMedicao(medicao);

        // 4. Marca evento como processado
        repository.marcarEventoProcessado(event.eventoId(), "producao.medida");

        return gravada;
    }

    /**
     * Processa o encerramento do período (periodo.encerrado).
     * Fecha o período, avalia todos os telhados por rua, deteta anomalias e publica producao.anomala.
     */
    public synchronized List<ProducaoAnomalaEvent> processarPeriodoEncerrado(PeriodoEncerradoEvent event) {
        if (event == null) return Collections.emptyList();

        // 1. Controlo de Idempotência
        if (repository.isEventoProcessado(event.eventoId())) {
            return repository.getAnomaliasPorPeriodo(event.periodoId());
        }

        // 2. Fechar o período
        repository.fecharPeriodo(event.periodoId(), event.timestamp());

        // 3. Obter todas as medições válidas agrupadas por rua
        Map<String, List<MedicaoProducao>> medicoesPorRua = repository.getMedicoesValidasPorRua(event.periodoId());

        List<ProducaoAnomalaEvent> anomaliasDetetadas = new ArrayList<>();

        // 4. Para cada rua, avaliar telhado a telhado perante os seus vizinhos
        for (Map.Entry<String, List<MedicaoProducao>> entry : medicoesPorRua.entrySet()) {
            String ruaId = entry.getKey();
            List<MedicaoProducao> medicoesRua = entry.getValue();

            for (MedicaoProducao telhadoAtual : medicoesRua) {
                // Filtrar os vizinhos: restantes telhados da mesma rua
                List<MedicaoProducao> vizinhos = new ArrayList<>();
                for (MedicaoProducao m : medicoesRua) {
                    if (!m.telhadoId().equals(telhadoAtual.telhadoId())) {
                        vizinhos.add(m);
                    }
                }

                // Avaliar aplicando a política estrita de limiares (mínimo 3 vizinhos, 40% abaixo, sem quebra geral da rua)
                AnomalyEvaluationResult resultado = policy.avaliar(
                        telhadoAtual.telhadoId(),
                        ruaId,
                        event.periodoId(),
                        telhadoAtual.valorKw(),
                        vizinhos
                );

                if (resultado.anomaliaDetetada()) {
                    ProducaoAnomalaEvent anomalia = new ProducaoAnomalaEvent(
                            telhadoAtual.telhadoId(),
                            ruaId,
                            event.periodoId(),
                            telhadoAtual.valorKw(),
                            resultado.mediaVizinhosKw()
                    );

                    // Persistir a anomalia na base de dados
                    repository.salvarAnomalia(anomalia);

                    // Publicar o evento producao.anomala
                    publisher.publicarProducaoAnomala(anomalia);

                    anomaliasDetetadas.add(anomalia);
                }
            }
        }

        // 5. Marcar evento como processado
        repository.marcarEventoProcessado(event.eventoId(), "periodo.encerrado");

        return anomaliasDetetadas;
    }

    public AnomalyDetectorRepository getRepository() {
        return repository;
    }

    public EventPublisher getPublisher() {
        return publisher;
    }

    public AnomalyThresholdPolicy getPolicy() {
        return policy;
    }
}
