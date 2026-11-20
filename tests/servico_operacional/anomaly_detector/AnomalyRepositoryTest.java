package servico_operacional.anomaly_detector;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.anomaly_detector.persistence.AnomalyRepository;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.io.File;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

public class AnomalyRepositoryTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private AnomalyRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_anomaly_repo_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new AnomalyRepository(databaseManager);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testIdempotenciaEventos() {
        assertFalse(repository.isEventoProcessado("ev_123"));
        repository.marcarEventoProcessado("ev_123", "producao.medida");
        assertTrue(repository.isEventoProcessado("ev_123"));
    }

    @Test
    void testControloEstadoPeriodo() {
        String periodo = "p_teste_01";
        assertFalse(repository.isPeriodoFechado(periodo));

        repository.fecharPeriodo(periodo, "2026-11-20T12:00:00Z");
        assertTrue(repository.isPeriodoFechado(periodo));
    }

    @Test
    void testSalvarMedicoesValidasEDeduplicacao() {
        String periodo = "p_teste_02";
        String rua = "rua_alegria";

        boolean inserido1 = repository.salvarMedicao("ev_m1", "t1", rua, periodo, 8.5, false);
        assertTrue(inserido1);

        // Reenvio da mesma medição para o mesmo telhado, período e atrasada = 0
        boolean inseridoDup = repository.salvarMedicao("ev_m1_dup", "t1", rua, periodo, 8.5, false);
        assertFalse(inseridoDup, "Medição duplicada deve ser ignorada");

        Map<String, Map<String, Double>> mapa = repository.getMedicoesValidasPorRua(periodo);
        assertEquals(1, mapa.get(rua).size());
        assertEquals(8.5, mapa.get(rua).get("t1"), 1e-4);
    }

    @Test
    void testMedicaoAtrasadaNaoEntraNasMedicoesValidas() {
        String periodo = "p_teste_03";
        String rua = "rua_flores";

        repository.salvarMedicao("ev_1", "t1", rua, periodo, 10.0, false);
        repository.salvarMedicao("ev_late", "t2", rua, periodo, 2.0, true); // marcada como atrasada

        Map<String, Map<String, Double>> validas = repository.getMedicoesValidasPorRua(periodo);
        assertEquals(1, validas.get(rua).size(), "Apenas a medição válida deve constar");
        assertTrue(validas.get(rua).containsKey("t1"));
        assertFalse(validas.get(rua).containsKey("t2"));
    }

    @Test
    void testGetProducoesVizinhos() {
        String periodo = "p_teste_04";
        String rua = "rua_sol";

        repository.salvarMedicao("e1", "t1", rua, periodo, 2.0, false);
        repository.salvarMedicao("e2", "t2", rua, periodo, 10.0, false);
        repository.salvarMedicao("e3", "t3", rua, periodo, 10.0, false);
        repository.salvarMedicao("e4", "t4", rua, periodo, 10.0, false);

        List<Double> vizinhosDeT1 = repository.getProducoesVizinhos(rua, periodo, "t1");
        assertEquals(3, vizinhosDeT1.size());
        for (Double val : vizinhosDeT1) {
            assertEquals(10.0, val, 1e-4);
        }
    }
}
