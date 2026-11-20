package servico_triagem.read_model;

import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.read_model.business.ReadModelService;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ReadModelServiceTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private ReadModelRepository repository;
    private ReadModelService service;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_triagem_service_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new ReadModelRepository(databaseManager);
        service = new ReadModelService(repository);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testProcessarProducaoMedidaEObterHistorico() {
        String telhado = "t1";
        String rua = "rua_norte";

        service.processarProducaoMedida(new ProducaoMedidaEvent(telhado, rua, "p1", 8.0), "e1");
        service.processarProducaoMedida(new ProducaoMedidaEvent(telhado, rua, "p2", 8.5), "e2");
        service.processarProducaoMedida(new ProducaoMedidaEvent(telhado, rua, "p3", 8.2), "e3");
        service.processarProducaoMedida(new ProducaoMedidaEvent(telhado, rua, "p4", 2.0), "e4");

        List<Double> historico = service.obterHistoricoUltimaHora(telhado);
        assertEquals(4, historico.size());
        assertEquals(8.0, historico.get(0), 1e-4);
        assertEquals(2.0, historico.get(3), 1e-4);
    }

    @Test
    void testProcessarRelatoRecebidoEObterUltimoRelato() {
        String telhado = "t2";
        RelatoRecebidoEvent evento = new RelatoRecebidoEvent(telhado, "c2", "Muitas folhas secas a cobrir o painel", "2026-11-20T11:00:00Z");

        boolean ok = service.processarRelatoRecebido(evento, "ev_relato_1");
        assertTrue(ok);

        String relato = service.obterUltimoRelato(telhado);
        assertEquals("Muitas folhas secas a cobrir o painel", relato);
    }

    @Test
    void testIdempotenciaService() {
        ProducaoMedidaEvent evento = new ProducaoMedidaEvent("t3", "rua1", "p1", 5.0);

        boolean primeiraVez = service.processarProducaoMedida(evento, "ev_dup_srv");
        boolean segundaVez = service.processarProducaoMedida(evento, "ev_dup_srv");

        assertTrue(primeiraVez);
        assertFalse(segundaVez, "Reenvio de evento deve ser desduplicado");
    }
}
