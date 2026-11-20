package servico_operacional.warning_notificator;

import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.warning_notificator.business.WarningNotificationService;
import servico_operacional.warning_notificator.messaging.SurplusWarningConsumer;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SurplusWarningConsumerTest {

    private List<String> avisosEmitidos;
    private WarningNotificationService service;
    private SurplusWarningConsumer consumer;

    @BeforeEach
    void setUp() {
        avisosEmitidos = new ArrayList<>();
        service = new WarningNotificationService(avisosEmitidos::add);
        OperationalConfig config = new OperationalConfig("localhost", 5672, "guest", "guest", "test.exchange", "test.db");
        // Criamos o consumidor passando o mock de connection como null pois testamos a camada de dispatch
        consumer = new SurplusWarningConsumer(null, config, service);
    }

    @Test
    void testHandleDeliveryExcedenteIniciado() {
        ExcedenteIniciadoEvent event = new ExcedenteIniciadoEvent("p_10", 25.0, "2026-11-20T11:00:00Z");
        consumer.handleDelivery(ExcedenteIniciadoEvent.ROUTING_KEY, event.toJson());

        assertEquals(1, avisosEmitidos.size());
        assertTrue(avisosEmitidos.get(0).contains("EXCEDENTE ENERGÉTICO INICIADO"));
        assertTrue(avisosEmitidos.get(0).contains("p_10"));
    }

    @Test
    void testHandleDeliveryExcedenteTerminado() {
        ExcedenteTerminadoEvent event = new ExcedenteTerminadoEvent("p_11", "2026-11-20T11:15:00Z");
        consumer.handleDelivery(ExcedenteTerminadoEvent.ROUTING_KEY, event.toJson());

        assertEquals(1, avisosEmitidos.size());
        assertTrue(avisosEmitidos.get(0).contains("EXCEDENTE ENERGÉTICO TERMINADO"));
        assertTrue(avisosEmitidos.get(0).contains("p_11"));
    }

    @Test
    void testHandleDeliveryRoutingKeyDesconhecidaIgnorada() {
        consumer.handleDelivery("outra.routing.key", "{}");
        assertEquals(0, avisosEmitidos.size());
    }
}
