package servico_triagem.read_model;

import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_triagem.infrastructure.config.TriageConfig;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.read_model.business.ReadModelService;
import servico_triagem.read_model.messaging.ReadModelConsumer;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ReadModelConsumerTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private ReadModelRepository repository;
    private ReadModelService service;
    private ReadModelConsumer consumer;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_triagem_consumer_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new ReadModelRepository(databaseManager);
        service = new ReadModelService(repository);
        TriageConfig config = new TriageConfig("localhost", 5672, "guest", "guest", "test.exchange", tempDb.getAbsolutePath(), "http://localhost:11434", "llama3.2", 5000);
        consumer = new ReadModelConsumer(null, config, service);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testHandleDeliveryProducaoMedida() {
        ProducaoMedidaEvent evento = new ProducaoMedidaEvent("t_consumer_1", "rua_alegria", "p_10", 7.2);
        consumer.handleDelivery(ProducaoMedidaEvent.ROUTING_KEY, evento.toJson(), "msg_id_1");

        List<Double> historico = service.obterHistoricoUltimaHora("t_consumer_1");
        assertEquals(1, historico.size());
        assertEquals(7.2, historico.get(0), 1e-4);
    }

    @Test
    void testHandleDeliveryRelatoRecebido() {
        RelatoRecebidoEvent evento = new RelatoRecebidoEvent("t_consumer_2", "casa_9", "Montaram um toldo", "2026-11-20T12:00:00Z");
        consumer.handleDelivery(RelatoRecebidoEvent.ROUTING_KEY, evento.toJson(), "msg_id_2");

        String relato = service.obterUltimoRelato("t_consumer_2");
        assertEquals("Montaram um toldo", relato);
    }

    @Test
    void testHandleDeliveryRoutingKeyDesconhecidaIgnorada() {
        consumer.handleDelivery("outra.routing.key", "{}", "msg_id_3");
        assertTrue(service.obterHistoricoUltimaHora("t_inexistente").isEmpty());
    }
}
