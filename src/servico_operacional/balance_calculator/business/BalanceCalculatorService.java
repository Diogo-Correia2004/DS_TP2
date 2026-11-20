package servico_operacional.balance_calculator.business;

import eventos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.balance_calculator.messaging.BalancePublisher;
import servico_operacional.balance_calculator.persistence.BalanceRepository;

import java.io.IOException;
import java.sql.SQLException;
import java.time.Instant;

/**
 * Serviço central que coordena a receção de medições, encerramento de período e cálculo de saldo.
 */
public class BalanceCalculatorService {

    private static final Logger logger = LoggerFactory.getLogger(BalanceCalculatorService.class);

    private final BalanceRepository repository;
    private final LateMeasurementHandler lateMeasurementHandler;
    private final SurplusStateEvaluator surplusEvaluator;
    private final BalancePublisher publisher;

    public BalanceCalculatorService(BalanceRepository repository,
                                  LateMeasurementHandler lateMeasurementHandler,
                                  SurplusStateEvaluator surplusEvaluator,
                                  BalancePublisher publisher) {
        this.repository = repository;
        this.lateMeasurementHandler = lateMeasurementHandler;
        this.surplusEvaluator = surplusEvaluator;
        this.publisher = publisher;
    }

    public void processConsumo(ConsumoMedidoEvent event, String eventId) throws SQLException {
        String id = (eventId != null && !eventId.isBlank()) ? eventId : "consumo_" + event.casaId() + "_" + event.periodoId();
        if (repository.isEventProcessed(id)) {
            logger.debug("Evento consumo {} já processado previamente. A ignorar.", id);
            return;
        }

        lateMeasurementHandler.handleConsumo(id, event.casaId(), event.periodoId(), event.valorKw());
        repository.markEventProcessed(id, ConsumoMedidoEvent.ROUTING_KEY);
    }

    public void processProducao(ProducaoMedidaEvent event, String eventId) throws SQLException {
        String id = (eventId != null && !eventId.isBlank()) ? eventId : "producao_" + event.telhadoId() + "_" + event.periodoId();
        if (repository.isEventProcessed(id)) {
            logger.debug("Evento producao {} já processado previamente. A ignorar.", id);
            return;
        }

        lateMeasurementHandler.handleProducao(id, event.telhadoId(), event.ruaId(), event.periodoId(), event.valorKw());
        repository.markEventProcessed(id, ProducaoMedidaEvent.ROUTING_KEY);
    }

    public void processPeriodoEncerrado(PeriodoEncerradoEvent event, String eventId) throws SQLException, IOException {
        String id = (eventId != null && !eventId.isBlank()) ? eventId : "periodo_" + event.periodoId();
        if (repository.isEventProcessed(id)) {
            logger.info("Fecho do período {} já foi processado anteriormente. Idempotência garantida.", event.periodoId());
            return;
        }

        // 1. Fechar o período na base de dados
        String ts = event.timestamp() != null ? event.timestamp() : Instant.now().toString();
        repository.closePeriod(event.periodoId(), ts);

        // 2. Calcular agregados estritamente com medições válidas (atrasada = 0)
        double producaoTotal = repository.getProducaoValidaTotal(event.periodoId());
        double consumoTotal = repository.getConsumoValidoTotal(event.periodoId());
        double saldo = producaoTotal - consumoTotal;
        boolean temExcedente = SurplusStateEvaluator.hasSurplus(saldo);

        // 3. Avaliar transição de excedente face ao período anterior
        Boolean anteriorTeveExcedente = repository.getPreviousPeriodSurplusState(event.periodoId());
        SurplusStateEvaluator.SurplusTransition transition = surplusEvaluator.evaluateTransition(anteriorTeveExcedente, temExcedente);

        // 4. Persistir o saldo na base de dados
        repository.saveSaldo(event.periodoId(), producaoTotal, consumoTotal, saldo, temExcedente);

        // 5. Publicar o evento de saldo calculado
        SaldoCalculadoEvent saldoEvent = new SaldoCalculadoEvent(event.periodoId(), producaoTotal, consumoTotal, saldo);
        if (publisher != null) {
            publisher.publishSaldoCalculado(saldoEvent);

            // 6. Publicar transições de excedente se aplicável
            if (transition == SurplusStateEvaluator.SurplusTransition.INICIADO) {
                publisher.publishExcedenteIniciado(new ExcedenteIniciadoEvent(event.periodoId(), saldo, ts));
            } else if (transition == SurplusStateEvaluator.SurplusTransition.TERMINADO) {
                publisher.publishExcedenteTerminado(new ExcedenteTerminadoEvent(event.periodoId(), ts));
            }
        }

        repository.markEventProcessed(id, PeriodoEncerradoEvent.ROUTING_KEY);
        logger.info("Período {} encerrado com sucesso: Saldo = {} kW (Produção = {}, Consumo = {}). Transição = {}",
                event.periodoId(), saldo, producaoTotal, consumoTotal, transition);
    }
}
