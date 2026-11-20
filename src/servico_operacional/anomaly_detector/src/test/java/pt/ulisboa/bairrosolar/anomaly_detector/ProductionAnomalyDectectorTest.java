package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.messaging.CapturingEventPublisher;
import pt.ulisboa.bairrosolar.anomaly_detector.persistence.InMemoryAnomalyDetectorRepository;

import java.util.List;
import java.util.Map;

/**
 * Suite de testes abrangente para o componente ProductionAnomalyDectector.
 * Pode ser executada via JUnit ou diretamente via main().
 */
public class ProductionAnomalyDectectorTest {

    public static void main(String[] args) {
        System.out.println("--- A iniciar testes de ProductionAnomalyDectector ---");
        ProductionAnomalyDectectorTest test = new ProductionAnomalyDectectorTest();
        test.executarTodosOsTestes();
        System.out.println("--- Todos os testes passaram com sucesso! (100% OK) ---");
    }

    public void executarTodosOsTestes() {
        testDeteccaoAnomaliaComMaisDeTresVizinhosEQuedaSuperiorA40Porcento();
        testNaoDetetaAnomaliaQuandoHaMenosDeTresVizinhos();
        testNaoDetetaAnomaliaQuandoQuedaInferiorA40Porcento();
        testNaoDetetaAnomaliaQuandoRuaInteiraBaixa();
        testIdempotenciaMedicoesDuplicadasNaoContamDuasVezes();
        testMedicaoAtrasadaNaoAlteraCalculos();
        testMultiplasRuasSimultaneas();
    }

    private void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FALHA NO TESTE: " + message);
        }
    }

    private void assertEquals(Object expected, Object actual, String message) {
        if (expected == null && actual == null) return;
        if (expected != null && expected.equals(actual)) return;
        throw new AssertionError("FALHA NO TESTE: " + message + " [Esperado: " + expected + ", Obtido: " + actual + "]");
    }

    /**
     * Cenário 1: Telhado com 2.0 kW numa rua onde 3 vizinhos têm 10.0 kW cada.
     * Média dos vizinhos = 10.0 kW.
     * Limiar de 40% abaixo = 6.0 kW.
     * Como 2.0 <= 6.0, deve detetar anomalia e publicar producao.anomala.
     */
    public void testDeteccaoAnomaliaComMaisDeTresVizinhosEQuedaSuperiorA40Porcento() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1000";
        String rua = "rua_alegria";

        // Telhado anómalo (2.0 kW) e 3 vizinhos normais (10.0 kW cada)
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_1", rua, periodo, 2.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_2", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_3", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_4", rua, periodo, 10.0));

        // Encerramento do período
        List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(
                PeriodoEncerradoEvent.of(periodo, "2026-11-20T10:15:00Z")
        );

        assertEquals(1, anomalias.size(), "Deveria ter detetado exatamente 1 anomalia");
        ProducaoAnomalaEvent anomalia = anomalias.get(0);
        assertEquals("telhado_1", anomalia.telhadoId(), "Telhado anómalo incorreto");
        assertEquals(rua, anomalia.ruaId(), "Rua incorreta");
        assertEquals(periodo, anomalia.periodoId(), "Período incorreto");
        assertEquals(2.0, anomalia.producaoTelhadoKw(), "Produção do telhado incorreta");
        assertEquals(10.0, anomalia.mediaVizinhosKw(), "Média dos vizinhos incorreta");

        // Validar que o publisher enviou o evento
        assertEquals(1, publisher.getEventosPublicados().size(), "Publisher deveria ter 1 evento publicado");
        System.out.println("[OK] testDeteccaoAnomaliaComMaisDeTresVizinhosEQuedaSuperiorA40Porcento");
    }

    /**
     * Cenário 2: Menos de 3 vizinhos com medições válidas (apenas 2 vizinhos).
     * Não deve publicar anomalia (condição de pelo menos 3 vizinhos não satisfeita).
     */
    public void testNaoDetetaAnomaliaQuandoHaMenosDeTresVizinhos() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1015";
        String rua = "rua_pequena";

        // Apenas 3 telhados no total (o telhado_1 só tem 2 vizinhos)
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_1", rua, periodo, 1.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_2", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_3", rua, periodo, 10.0));

        List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(PeriodoEncerradoEvent.of(periodo));

        assertEquals(0, anomalias.size(), "Não deveria detetar anomalia com menos de 3 vizinhos");
        assertEquals(0, publisher.getEventosPublicados().size(), "Nenhum evento deveria ser publicado");
        System.out.println("[OK] testNaoDetetaAnomaliaQuandoHaMenosDeTresVizinhos");
    }

    /**
     * Cenário 3: Queda inferior a 40% (ex: 30% abaixo).
     * Produção = 7.0 kW, média dos 3 vizinhos = 10.0 kW.
     * 7.0 > 6.0 kW, logo está dentro da variação permitida.
     */
    public void testNaoDetetaAnomaliaQuandoQuedaInferiorA40Porcento() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1030";
        String rua = "rua_normal";

        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_1", rua, periodo, 7.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_2", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_3", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_4", rua, periodo, 10.0));

        List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(PeriodoEncerradoEvent.of(periodo));

        assertEquals(0, anomalias.size(), "Não deveria detetar anomalia com queda inferior a 40%");
        System.out.println("[OK] testNaoDetetaAnomaliaQuandoQuedaInferiorA40Porcento");
    }

    /**
     * Cenário 4: A rua inteira baixa (ex: período noturno ou quebra generalizada a 0.0 kW).
     * Não deve haver anomalia individual.
     */
    public void testNaoDetetaAnomaliaQuandoRuaInteiraBaixa() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_2300";
        String rua = "rua_noite";

        // Todos a zero
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_1", rua, periodo, 0.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_2", rua, periodo, 0.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_3", rua, periodo, 0.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("telhado_4", rua, periodo, 0.0));

        List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(PeriodoEncerradoEvent.of(periodo));

        assertEquals(0, anomalias.size(), "Não deve detetar anomalia quando a rua inteira está a zero");
        System.out.println("[OK] testNaoDetetaAnomaliaQuandoRuaInteiraBaixa");
    }

    /**
     * Cenário 5: Idempotência - a mesma medição entregue duas vezes conta apenas uma vez.
     */
    public void testIdempotenciaMedicoesDuplicadasNaoContamDuasVezes() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1100";
        String rua = "rua_idempotencia";

        ProducaoMedidaEvent eventoDuplicado = new ProducaoMedidaEvent("ev_dup_1", "telhado_1", rua, periodo, 2.0);

        boolean primeiraTentativa = detector.processarProducaoMedida(eventoDuplicado);
        boolean segundaTentativa = detector.processarProducaoMedida(eventoDuplicado);

        assertTrue(primeiraTentativa, "Primeira tentativa deveria gravar");
        assertTrue(!segundaTentativa, "Segunda tentativa deveria ser rejeitada por duplicado");

        Map<String, List<MedicaoProducao>> mapa = repo.getMedicoesValidasPorRua(periodo);
        assertEquals(1, mapa.get(rua).size(), "Deve conter apenas 1 medição para telhado_1");
        System.out.println("[OK] testIdempotenciaMedicoesDuplicadasNaoContamDuasVezes");
    }

    /**
     * Cenário 6: Medição atrasada (chega após o fecho do período).
     * Deve ser gravada com atrasada = true e não alterar cálculos de períodos fechados.
     */
    public void testMedicaoAtrasadaNaoAlteraCalculos() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1115";
        String rua = "rua_atraso";

        // Registar 4 telhados com valores normais (10 kW)
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("t1", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("t2", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("t3", rua, periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("t4", rua, periodo, 10.0));

        // Fechar período
        List<ProducaoAnomalaEvent> anomaliasIniciais = detector.processarPeriodoEncerrado(PeriodoEncerradoEvent.of(periodo));
        assertEquals(0, anomaliasIniciais.size(), "Sem anomalias inicialmente");

        // Agora chega uma medição atrasada com valor muito baixo para um 5º telhado
        ProducaoMedidaEvent medicaoAtrasada = ProducaoMedidaEvent.of("t5", rua, periodo, 1.0);
        detector.processarProducaoMedida(medicaoAtrasada);

        // O período já estava fechado, as medições válidas da rua devem continuar a ser 4
        Map<String, List<MedicaoProducao>> validas = repo.getMedicoesValidasPorRua(periodo);
        assertEquals(4, validas.get(rua).size(), "Medições válidas não devem incluir a medição atrasada");
        System.out.println("[OK] testMedicaoAtrasadaNaoAlteraCalculos");
    }

    /**
     * Cenário 7: Múltiplas ruas independentes no mesmo período.
     */
    public void testMultiplasRuasSimultaneas() {
        InMemoryAnomalyDetectorRepository repo = new InMemoryAnomalyDetectorRepository();
        CapturingEventPublisher publisher = new CapturingEventPublisher();
        ProductionAnomalyDectector detector = new ProductionAnomalyDectector(
                repo,
                publisher,
                new AnomalyThresholdPolicy()
        );

        String periodo = "p_20261120_1200";

        // Rua A tem anomalia em tA1 (2 kW vs 3 vizinhos com 10 kW)
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tA1", "rua_A", periodo, 2.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tA2", "rua_A", periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tA3", "rua_A", periodo, 10.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tA4", "rua_A", periodo, 10.0));

        // Rua B todos normais (5 kW cada)
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tB1", "rua_B", periodo, 5.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tB2", "rua_B", periodo, 5.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tB3", "rua_B", periodo, 5.0));
        detector.processarProducaoMedida(ProducaoMedidaEvent.of("tB4", "rua_B", periodo, 5.0));

        List<ProducaoAnomalaEvent> anomalias = detector.processarPeriodoEncerrado(PeriodoEncerradoEvent.of(periodo));

        assertEquals(1, anomalias.size(), "Deveria haver anomalia apenas na Rua A");
        assertEquals("tA1", anomalias.get(0).telhadoId(), "Telhado anómalo deve ser tA1");
        System.out.println("[OK] testMultiplasRuasSimultaneas");
    }
}
