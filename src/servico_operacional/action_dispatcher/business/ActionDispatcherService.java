package servico_operacional.action_dispatcher.business;

import eventos.AnomaliaClassificadaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.action_dispatcher.persistence.ActionRepository;

import java.sql.SQLException;
import java.util.Optional;

/**
 * Serviço responsável por validar anomalias classificadas e despoletar a ação operacional adequada.
 */
public class ActionDispatcherService {

    private static final Logger logger = LoggerFactory.getLogger(ActionDispatcherService.class);

    private final ActionRepository repository;
    private final ActionRulePolicy policy;

    public ActionDispatcherService(ActionRepository repository, ActionRulePolicy policy) {
        this.repository = repository;
        this.policy = policy;
    }

    public ActionDispatcherService(ActionRepository repository) {
        this(repository, new ActionRulePolicy());
    }

    public synchronized boolean processAnomaly(AnomaliaClassificadaEvent event, String eventId) throws SQLException {
        if (event == null) return false;

        String idControlo = (eventId != null && !eventId.isBlank())
                ? eventId
                : "acao_anomalia_" + event.telhadoId() + "_" + event.periodoId();

        // 1. Idempotência
        if (repository.isEventProcessed(idControlo)) {
            logger.debug("Anomalia classificada já processada para {}/{}. A ignorar duplicado.", 
                    event.telhadoId(), event.periodoId());
            return false;
        }

        // 2. Determinar a ação via regras determinísticas
        ActionRulePolicy.ActionType actionType = policy.evaluate(event.causa());
        Optional<ActionRepository.MembroInfo> membroOpt = repository.findMembroByTelhado(event.telhadoId());
        String casaId = membroOpt.map(ActionRepository.MembroInfo::casaId).orElse(null);

        switch (actionType) {
            case IGNORAR -> {
                logger.info("[AÇÃO: SOMBRA] Anomalia no telhado {} (período {}) decorre de sombreamento. Nenhuma ação operacional necessária. Justificação: '{}'",
                        event.telhadoId(), event.periodoId(), event.justificacao());
            }
            case NOTIFICACAO_LIMPEZA_MEMBRO -> {
                String destinatario = membroOpt.map(ActionRepository.MembroInfo::nomeMembro).orElse("Membro Responsável");
                int pedidoId = repository.savePedidoIntervencao(
                        event.telhadoId(),
                        casaId,
                        event.periodoId(),
                        event.causa(),
                        "NOTIFICACAO_LIMPEZA_MEMBRO",
                        event.justificacao()
                );

                logger.warn("[AÇÃO: SUJIDADE | Pedido #{}] Notificação enviada a '{}' para o telhado {}: " +
                            "Foi detetada redução de produção por sujidade/poeira. Por favor proceda à limpeza dos painéis. (Período: {})",
                        pedidoId, destinatario, event.telhadoId(), event.periodoId());
            }
            case INTERVENCAO_GESTOR -> {
                int pedidoId = repository.savePedidoIntervencao(
                        event.telhadoId(),
                        casaId,
                        event.periodoId(),
                        event.causa(),
                        "INTERVENCAO_GESTOR",
                        event.justificacao()
                );

                logger.error("[AÇÃO: AVARIA URGENTE | Pedido #{}] Aberto pedido de intervenção técnica para o telhado {}. " +
                             "Encaminhado para os gestores da cooperativa. Justificação: '{}' (Período: {})",
                        pedidoId, event.telhadoId(), event.justificacao(), event.periodoId());
            }
        }

        // 3. Registar evento processado
        repository.markEventProcessed(idControlo, AnomaliaClassificadaEvent.ROUTING_KEY);
        return true;
    }
}
