package servico_operacional.anomaly_detector;

import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoAnomalaEvent;
import eventos.ProducaoMedidaEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.anomaly_detector.business.AnomalyDetectionService;
import servico_operacional.anomaly_detector.domain.AnomalyThresholdPolicy;
import servico_operacional.anomaly_detector.persistence.AnomalyRepository;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AnomalyDetectionServiceTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private AnomalyRepository repository;
    private List<ProducaoAnomalaEvent> eventosEmitidos;
    private AnomalyDetectionService service;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_anomaly_service_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new AnomalyRepository(databaseManager);
        eventosEmitidos = new ArrayList<>();
        service = new AnomalyDetectionService(
                repository,
                new AnomalyThresholdPolicy(),
                eventosEmitidos::add
        );
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testDeteccaoEEmissaoDeAnomaliaAoFecharPeriodo() {
        String periodo = "p_100";
        String rua = "rua_do_sol";

        // Telhado anómalo (2.0 kW) e 3 vizinhos (10.0 kW cada)
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t1", rua, periodo, 2.0), "ev_m1");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t2", rua, periodo, 10.0), "ev_m2");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t3", rua, periodo, 10.0), "ev_m3");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t4", rua, periodo, 10.0), "ev_m4");

        List<ProducaoAnomalaEvent> anomalias = service.processarPeriodoEncerrado(
                new PeriodoEncerradoEvent(periodo, "2026-11-20T10:15:00Z"),
                "ev_fecho_100"
        );

        assertEquals(1, anomalias.size());
        ProducaoAnomalaEvent anomalia = anomalias.get(0);
        assertEquals("t1", anomalia.telhadoId());
        assertEquals(rua, anomalia.ruaId());
        assertEquals(periodo, anomalia.periodoId());
        assertEquals(2.0, anomalia.producaoTelhadoKw(), 1e-4);
        assertEquals(10.0, anomalia.mediaVizinhosKw(), 1e-4);

        // Validar que o publisher emitiu exatamente o mesmo evento
        assertEquals(1, eventosEmitidos.size());
        assertEquals(anomalia, eventosEmitidos.get(0));
    }

    @Test
    void testIdempotenciaNoEncerramentoDoPeriodo() {
        String periodo = "p_101";
        String rua = "rua_alegria";

        service.processarMedicaoProducao(new ProducaoMedidaEvent("t1", rua, periodo, 2.0), "ev_1");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t2", rua, periodo, 10.0), "ev_2");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t3", rua, periodo, 10.0), "ev_3");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t4", rua, periodo, 10.0), "ev_4");

        PeriodoEncerradoEvent fecho = new PeriodoEncerradoEvent(periodo, "2026-11-20T10:30:00Z");

        // Primeira chamada
        List<ProducaoAnomalaEvent> res1 = service.processarPeriodoEncerrado(fecho, "ev_fecho_101");
        assertEquals(1, res1.size());
        assertEquals(1, eventosEmitidos.size());

        // Segunda chamada (idêntica): idempotente, não re-emite eventos
        List<ProducaoAnomalaEvent> res2 = service.processarPeriodoEncerrado(fecho, "ev_fecho_101");
        assertEquals(0, res2.size());
        assertEquals(1, eventosEmitidos.size(), "Não deve emitir duplicados no broker");
    }

    @Test
    void testMedicaoAtrasadaNaoGeraAnomaliaAposFecho() {
        String periodo = "p_102";
        String rua = "rua_calma";

        // Apenas telhados normais
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t1", rua, periodo, 10.0), "ev_1");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t2", rua, periodo, 10.0), "ev_2");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t3", rua, periodo, 10.0), "ev_3");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t4", rua, periodo, 10.0), "ev_4");

        // Fechar período: zero anomalias
        List<ProducaoAnomalaEvent> anomaliasIniciais = service.processarPeriodoEncerrado(
                new PeriodoEncerradoEvent(periodo, "2026-11-20T10:45:00Z"),
                "ev_fecho_102"
        );
        assertEquals(0, anomaliasIniciais.size());

        // Chega uma medição atrasada com 0.5 kW para t5
        boolean salva = service.processarMedicaoProducao(new ProducaoMedidaEvent("t5", rua, periodo, 0.5), "ev_atrasada_t5");
        assertTrue(salva, "Medição atrasada deve ser guardada para auditoria");

        // As medições válidas da rua mantêm-se 4 (t5 não entra)
        assertEquals(4, repository.getMedicoesValidasPorRua(periodo).get(rua).size());
    }

    @Test
    void testRuaSemMinimoDeTresVizinhosNaoGeraAnomalia() {
        String periodo = "p_103";
        String rua = "rua_curta";

        // Apenas 3 telhados no total (cada um tem apenas 2 vizinhos)
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t1", rua, periodo, 1.0), "ev_1");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t2", rua, periodo, 10.0), "ev_2");
        service.processarMedicaoProducao(new ProducaoMedidaEvent("t3", rua, periodo, 10.0), "ev_3");

        List<ProducaoAnomalaEvent> anomalias = service.processarPeriodoEncerrado(
                new PeriodoEncerradoEvent(periodo, "2026-11-20T11:00:00Z"),
                "ev_fecho_103"
        );

        assertEquals(0, anomalias.size(), "Não deve haver anomalias por falta do quórum mínimo de 3 vizinhos");
        assertEquals(0, eventosEmitidos.size());
    }
}
