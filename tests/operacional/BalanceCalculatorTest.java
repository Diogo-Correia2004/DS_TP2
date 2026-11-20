package operacional;

import eventos.ConsumoMedidoEvent;
import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoMedidaEvent;
import eventos.SaldoCalculadoEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.balance_calculator.business.BalanceCalculatorService;
import servico_operacional.balance_calculator.business.LateMeasurementHandler;
import servico_operacional.balance_calculator.business.SurplusStateEvaluator;
import servico_operacional.balance_calculator.messaging.BalancePublisher;
import servico_operacional.balance_calculator.persistence.BalanceRepository;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BalanceCalculatorTest {

    private File tempDb;
    private BalanceRepository repository;
    private BalanceCalculatorService service;
    private TestBalancePublisher testPublisher;

    static class TestBalancePublisher extends BalancePublisher {
        final List<SaldoCalculadoEvent> saldos = new ArrayList<>();
        final List<ExcedenteIniciadoEvent> excedentesIniciados = new ArrayList<>();
        final List<ExcedenteTerminadoEvent> excedentesTerminados = new ArrayList<>();

        public TestBalancePublisher() {
            super(null, "bairro.solar.events");
        }

        @Override
        public void publishSaldoCalculado(SaldoCalculadoEvent event) throws IOException {
            saldos.add(event);
        }

        @Override
        public void publishExcedenteIniciado(ExcedenteIniciadoEvent event) throws IOException {
            excedentesIniciados.add(event);
        }

        @Override
        public void publishExcedenteTerminado(ExcedenteTerminadoEvent event) throws IOException {
            excedentesTerminados.add(event);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_balance_", ".db");
        DatabaseManager dbManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new BalanceRepository(dbManager);
        LateMeasurementHandler lateHandler = new LateMeasurementHandler(repository);
        SurplusStateEvaluator surplusEvaluator = new SurplusStateEvaluator();
        testPublisher = new TestBalancePublisher();

        service = new BalanceCalculatorService(repository, lateHandler, surplusEvaluator, testPublisher);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testCalculoSaldoComIdempotenciaEDesduplicacao() throws Exception {
        // Envio de medições válidas para o período p_01
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_01", 3.0), "evt_c1_1");
        service.processConsumo(new ConsumoMedidoEvent("casa_2", "p_01", 5.0), "evt_c2_1");
        // DUPLICADO da casa_1: deve ser desduplicado
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_01", 3.0), "evt_c1_dup");

        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_01", 6.0), "evt_p1_1");
        service.processProducao(new ProducaoMedidaEvent("telhado_2", "rua_a", "p_01", 4.0), "evt_p2_1");
        // DUPLICADO do telhado_1
        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_01", 6.0), "evt_p1_dup");

        // Encerramento do período p_01
        service.processPeriodoEncerrado(new PeriodoEncerradoEvent("p_01", "2026-11-20T10:15:00Z"), "evt_fecho_p01");

        // Verificações
        assertEquals(1, testPublisher.saldos.size());
        SaldoCalculadoEvent saldo = testPublisher.saldos.get(0);
        assertEquals("p_01", saldo.periodoId());
        assertEquals(10.0, saldo.producaoTotalKw(), 0.001, "Produção total deve ser 10.0 (sem duplicados)");
        assertEquals(8.0, saldo.consumoTotalKw(), 0.001, "Consumo total deve ser 8.0 (sem duplicados)");
        assertEquals(2.0, saldo.saldoKw(), 0.001, "Saldo deve ser 10.0 - 8.0 = 2.0");

        // Houve transição para excedente (saldo > 0)
        assertEquals(1, testPublisher.excedentesIniciados.size());
        assertEquals(0, testPublisher.excedentesTerminados.size());
        assertEquals(2.0, testPublisher.excedentesIniciados.get(0).saldoKw(), 0.001);
    }

    @Test
    void testTransicoesDeExcedente() throws Exception {
        // Período 1: Saldo positivo -> Dispara excedente.iniciado
        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_01", 10.0), "evt_p1");
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_01", 6.0), "evt_c1");
        service.processPeriodoEncerrado(new PeriodoEncerradoEvent("p_01", "2026-11-20T10:15:00Z"), "evt_enc_1");

        assertEquals(1, testPublisher.excedentesIniciados.size());
        assertEquals(0, testPublisher.excedentesTerminados.size());

        // Período 2: Saldo negativo -> Dispara excedente.terminado
        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_02", 5.0), "evt_p2");
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_02", 10.0), "evt_c2");
        service.processPeriodoEncerrado(new PeriodoEncerradoEvent("p_02", "2026-11-20T10:30:00Z"), "evt_enc_2");

        assertEquals(1, testPublisher.excedentesIniciados.size());
        assertEquals(1, testPublisher.excedentesTerminados.size());

        // Período 3: Saldo continua negativo -> Não dispara nada
        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_03", 2.0), "evt_p3");
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_03", 8.0), "evt_c3");
        service.processPeriodoEncerrado(new PeriodoEncerradoEvent("p_03", "2026-11-20T10:45:00Z"), "evt_enc_3");

        assertEquals(1, testPublisher.excedentesIniciados.size());
        assertEquals(1, testPublisher.excedentesTerminados.size());
    }

    @Test
    void testMedicaoAtrasadaNaoAlteraSaldoDePeriodoFechado() throws Exception {
        // 1. Fechar período com 5 kW produção e 2 kW consumo (saldo = 3 kW)
        service.processProducao(new ProducaoMedidaEvent("telhado_1", "rua_a", "p_01", 5.0), "p1");
        service.processConsumo(new ConsumoMedidoEvent("casa_1", "p_01", 2.0), "c1");
        service.processPeriodoEncerrado(new PeriodoEncerradoEvent("p_01", "2026-11-20T10:15:00Z"), "fecho_p1");

        assertEquals(3.0, testPublisher.saldos.get(0).saldoKw(), 0.001);

        // 2. Gateway entrega medição com atraso para o p_01 JÁ FECHADO
        service.processProducao(new ProducaoMedidaEvent("telhado_2", "rua_a", "p_01", 20.0), "p1_atrasada");

        // 3. Verificar que a medição foi guardada como atrasada
        double producaoValida = repository.getProducaoValidaTotal("p_01");
        assertEquals(5.0, producaoValida, 0.001, "Produção válida não deve incluir medição atrasada de 20 kW");
    }

    /**
     * Método main para execução direta e imediata sem depender do runner JUnit do IDE.
     */
    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println(" A EXECUTAR TESTES DO BALANCE CALCULATOR ");
        System.out.println("==================================================");

        BalanceCalculatorTest runner = new BalanceCalculatorTest();
        int passados = 0;
        int total = 3;

        try {
            // Teste 1
            runner.setUp();
            runner.testCalculoSaldoComIdempotenciaEDesduplicacao();
            runner.tearDown();
            System.out.println("  [OK] testCalculoSaldoComIdempotenciaEDesduplicacao passou com sucesso!");
            passados++;

            // Teste 2
            runner.setUp();
            runner.testTransicoesDeExcedente();
            runner.tearDown();
            System.out.println("  [OK] testTransicoesDeExcedente passou com sucesso!");
            passados++;

            // Teste 3
            runner.setUp();
            runner.testMedicaoAtrasadaNaoAlteraSaldoDePeriodoFechado();
            runner.tearDown();
            System.out.println("  [OK] testMedicaoAtrasadaNaoAlteraSaldoDePeriodoFechado passou com sucesso!");
            passados++;

            System.out.println("==================================================");
            System.out.println(" RESULTADO: " + passados + "/" + total + " TESTES PASSARAM COM SUCESSO!");
            System.out.println("==================================================");
        } catch (Throwable t) {
            System.err.println("  [FALHA] Erro durante a execução dos testes:");
            t.printStackTrace();
        }
    }
}
