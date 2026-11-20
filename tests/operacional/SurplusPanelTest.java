package operacional;

import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.infrastructure.database.DatabaseManager;
import servico_operacional.panel_excedent.business.SurplusPanelService;
import servico_operacional.panel_excedent.persistence.SurplusPanelRepository;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

public class SurplusPanelTest {

    private File tempDb;
    private SurplusPanelRepository repository;
    private SurplusPanelService service;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_panel_", ".db");
        DatabaseManager dbManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new SurplusPanelRepository(dbManager);
        service = new SurplusPanelService(repository);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testTransicoesDeEstadoNoPainel() throws Exception {
        // Estado inicial
        SurplusPanelRepository.PanelState inicial = service.getCurrentState();
        assertFalse(inicial.excedenteAtivo());

        // Início de excedente
        ExcedenteIniciadoEvent evtInicio = new ExcedenteIniciadoEvent("p_01", 15.5, "2026-11-20T10:15:00Z");
        boolean p1 = service.onExcedenteIniciado(evtInicio, "evt_ini_1");
        assertTrue(p1);

        SurplusPanelRepository.PanelState estado1 = service.getCurrentState();
        assertTrue(estado1.excedenteAtivo());
        assertEquals("p_01", estado1.ultimoPeriodoId());

        // Fim de excedente
        ExcedenteTerminadoEvent evtFim = new ExcedenteTerminadoEvent("p_02", "2026-11-20T10:30:00Z");
        boolean p2 = service.onExcedenteTerminado(evtFim, "evt_fim_1");
        assertTrue(p2);

        SurplusPanelRepository.PanelState estado2 = service.getCurrentState();
        assertFalse(estado2.excedenteAtivo());
        assertEquals("p_02", estado2.ultimoPeriodoId());
    }

    @Test
    void testIdempotenciaNoPainel() throws Exception {
        ExcedenteIniciadoEvent evt = new ExcedenteIniciadoEvent("p_01", 20.0, "2026-11-20T10:15:00Z");

        boolean first = service.onExcedenteIniciado(evt, "evt_dup_p1");
        boolean second = service.onExcedenteIniciado(evt, "evt_dup_p1");

        assertTrue(first);
        assertFalse(second, "Segundo envio deve ser ignorado pela idempotência");
    }

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println(" A EXECUTAR TESTES DO PANEL EXCEDENT ");
        System.out.println("==================================================");

        SurplusPanelTest test = new SurplusPanelTest();
        int passados = 0;
        int total = 2;

        try {
            test.setUp();
            test.testTransicoesDeEstadoNoPainel();
            test.tearDown();
            System.out.println("  [OK] testTransicoesDeEstadoNoPainel passou!");
            passados++;

            test.setUp();
            test.testIdempotenciaNoPainel();
            test.tearDown();
            System.out.println("  [OK] testIdempotenciaNoPainel passou!");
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
