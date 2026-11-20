package servico_triagem.read_model;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ReadModelRepositoryTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private ReadModelRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_triagem_read_model_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new ReadModelRepository(databaseManager);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testSalvarEConsultarHistoricoProducaoUltimosQuatroPeriodos() {
        String telhado = "telhado_01";
        String rua = "rua_alegria";

        // Inserir 5 períodos
        repository.salvarProducao("ev_p1", telhado, rua, "p_01", 10.0);
        repository.salvarProducao("ev_p2", telhado, rua, "p_02", 9.5);
        repository.salvarProducao("ev_p3", telhado, rua, "p_03", 9.0);
        repository.salvarProducao("ev_p4", telhado, rua, "p_04", 8.5);
        repository.salvarProducao("ev_p5", telhado, rua, "p_05", 2.0); // quebra recente

        // Consulta com limite de 4 períodos (última hora)
        List<Double> ultimosQuatro = repository.getHistoricoProducaoTelhado(telhado, 4);

        assertEquals(4, ultimosQuatro.size(), "Deve conter os 4 períodos mais recentes");
        // Ordenados do mais antigo para o mais recente entre os 4
        assertEquals(9.5, ultimosQuatro.get(0), 1e-4);
        assertEquals(9.0, ultimosQuatro.get(1), 1e-4);
        assertEquals(8.5, ultimosQuatro.get(2), 1e-4);
        assertEquals(2.0, ultimosQuatro.get(3), 1e-4);
    }

    @Test
    void testMediaVizinhosRecente() {
        String rua = "rua_sol";
        String periodo = "p_05";

        repository.salvarProducao("e1", "t1", rua, periodo, 2.0);
        repository.salvarProducao("e2", "t2", rua, periodo, 10.0);
        repository.salvarProducao("e3", "t3", rua, periodo, 11.0);
        repository.salvarProducao("e4", "t4", rua, periodo, 9.0);

        // Média dos vizinhos de t1: (10 + 11 + 9) / 3 = 10.0 kW
        double mediaVizinhos = repository.getMediaVizinhosRecente(rua, periodo, "t1");
        assertEquals(10.0, mediaVizinhos, 1e-4);
    }

    @Test
    void testSalvarEConsultarRelatos() {
        String telhado = "telhado_07";

        repository.salvarRelato("r1", telhado, "c7", "Primeiro relato: painel limpo", "2026-11-20T10:00:00Z");
        repository.salvarRelato("r2", telhado, "c7", "Segundo relato: montaram um andaime ao lado", "2026-11-20T10:30:00Z");

        List<String> relatos = repository.getRelatosPorTelhado(telhado);
        assertEquals(2, relatos.size());
        assertEquals("Segundo relato: montaram um andaime ao lado", repository.getUltimoRelatoPorTelhado(telhado));
    }

    @Test
    void testIdempotenciaNaGravacao() {
        boolean r1 = repository.salvarProducao("ev_dup", "t1", "rua1", "p1", 5.0);
        boolean r2 = repository.salvarProducao("ev_dup", "t1", "rua1", "p1", 5.0);

        assertTrue(r1, "Primeira gravação deve ter sucesso");
        assertFalse(r2, "Reenvio de evento com mesmo evento_id deve ser ignorado");
    }
}
