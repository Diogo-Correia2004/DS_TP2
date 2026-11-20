package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.CapturingEventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.SqliteAnomalyDetectorRepository;

import java.io.File;
import java.util.List;

/**
 * Teste de integração real com a base de dados SQLite.
 */
public class SqliteRepositoryIntegrationTest {

    public static void main(String[] args) {
        System.out.println("--- A iniciar SqliteRepositoryIntegrationTest ---");
        SqliteRepositoryIntegrationTest test = new SqliteRepositoryIntegrationTest();
        test.executarTesteIntegracaoSqlite();
        System.out.println("--- SqliteRepositoryIntegrationTest OK (100%) ---");
    }

    private void assertTrue(boolean c, String m) {
        if (!c) throw new AssertionError(m);
    }

    private void assertEquals(Object expected, Object actual, String message) {
        if (expected == null && actual == null) return;
        if (expected != null && expected.equals(actual)) return;
        throw new AssertionError("FALHA NO TESTE: " + message + " [Esperado: " + expected + ", Obtido: " + actual + "]");
    }

    public void executarTesteIntegracaoSqlite() {
        String dbPath = "test_bairro_operacional.db";
        File dbFile = new File(dbPath);
        if (dbFile.exists()) {
            dbFile.delete();
        }

        try {
            SqliteAnomalyDetectorRepository repo = new SqliteAnomalyDetectorRepository(dbPath);
            repo.initSchema();
            assertTrue(dbFile.exists(), "Ficheiro SQLite deveria ter sido criado");

            CapturingEventPublisher publisher = new CapturingEventPublisher();
            ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                    repo,
                    publisher,
                    new AnomalyThresholdPolicy()
            );

            String periodo = "p_test_sqlite_1";
            String rua = "rua_do_sol";

            // Inserir medições para 4 telhados (telhado_1 com anomalia)
            detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_1", "telhado_1", rua, periodo, 2.0));
            detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_2", "telhado_2", rua, periodo, 10.0));
            detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_3", "telhado_3", rua, periodo, 10.0));
            detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_4", "telhado_4", rua, periodo, 10.0));

            // Teste de duplicado: reenvio de ev_1 não deve duplicar
            boolean dupResult = detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_1", "telhado_1", rua, periodo, 2.0));
            assertTrue(!dupResult, "Reenvio de evento com mesmo evento_id deve ser rejeitado");

            // Encerramento do período
            List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(
                    new PeriodoEncerradoEvent("ev_close_1", periodo, "2026-11-20T12:15:00Z")
            );

            assertEquals(1, anomalias.size(), "Deveria ter detetado 1 anomalia no SQLite");
            assertEquals("telhado_1", anomalias.get(0).telhadoId(), "Telhado incorreto");

            // Verificar se a anomalia foi persistida no SQLite
            List<ProducaoAnomalaEvent> anomaliasPersistidas = repo.getAnomaliasPorPeriodo(periodo);
            assertEquals(1, anomaliasPersistidas.size(), "Anomalia deveria estar persistida no SQLite");

            // Testar medição atrasada após o período estar FECHADO
            boolean lateResult = detector.processarProducaoMedida(new ProducaoMedidaEvent("ev_late_1", "telhado_5", rua, periodo, 1.0));
            assertTrue(lateResult, "Medição atrasada deve ser guardada para auditoria");

            // Garantir que a medição atrasada não entrou nas medições válidas
            List<MedicaoProducao> validas = repo.getMedicoesValidasPorRua(periodo).get(rua);
            assertEquals(4, validas.size(), "Devem existir apenas 4 medições válidas (não atrasadas)");

            System.out.println("[OK] Integração com SQLite validada com sucesso!");
        } finally {
            if (dbFile.exists()) {
                dbFile.delete();
            }
        }
    }
}
