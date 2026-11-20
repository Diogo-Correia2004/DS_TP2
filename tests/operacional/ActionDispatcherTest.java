package operacional;

import eventos.AnomaliaClassificadaEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.action_dispatcher.business.ActionDispatcherService;
import servico_operacional.action_dispatcher.business.ActionRulePolicy;
import servico_operacional.action_dispatcher.persistence.ActionRepository;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.io.File;
import java.sql.Connection;
import java.sql.PreparedStatement;

import static org.junit.jupiter.api.Assertions.*;

public class ActionDispatcherTest {

    private File tempDb;
    private ActionRepository repository;
    private ActionDispatcherService service;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_action_dispatcher_", ".db");
        DatabaseManager dbManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new ActionRepository(dbManager);
        service = new ActionDispatcherService(repository, new ActionRulePolicy());

        // Inserir um membro de teste associado a telhado_1
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO membros (casa_id, telhado_id, rua_id, nome_membro, contacto) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, "casa_101");
            ps.setString(2, "telhado_1");
            ps.setString(3, "rua_flores");
            ps.setString(4, "João Silva");
            ps.setString(5, "912345678");
            ps.executeUpdate();
        }
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testAcaoSujidadeGeraNotificacaoAoMembro() throws Exception {
        AnomaliaClassificadaEvent event = new AnomaliaClassificadaEvent(
                "telhado_1",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
                "Detetada poeira e detritos no painel"
        );

        boolean processed = service.processAnomaly(event, "evt_suj_01");
        assertTrue(processed);

        // Deve existir 1 pedido de intervenção do tipo NOTIFICACAO_LIMPEZA_MEMBRO
        assertEquals(1, repository.countPedidosIntervencao("telhado_1", "p_01"));
    }

    @Test
    void testAcaoAvariaGeraIntervencaoParaGestores() throws Exception {
        AnomaliaClassificadaEvent event = new AnomaliaClassificadaEvent(
                "telhado_2",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_AVARIA,
                "Quebra de 70% sem sombreamento nem sujidade"
        );

        boolean processed = service.processAnomaly(event, "evt_avaria_01");
        assertTrue(processed);

        assertEquals(1, repository.countPedidosIntervencao("telhado_2", "p_01"));
    }

    @Test
    void testAcaoSombraNaoCriaPedidoDeIntervencao() throws Exception {
        AnomaliaClassificadaEvent event = new AnomaliaClassificadaEvent(
                "telhado_3",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_SOMBRA,
                "Sombra projetada por grua vizinha"
        );

        boolean processed = service.processAnomaly(event, "evt_sombra_01");
        assertTrue(processed);

        // Para sombra, NENHUM pedido de intervenção deve ser criado na base de dados
        assertEquals(0, repository.countPedidosIntervencao("telhado_3", "p_01"));
    }

    @Test
    void testIdempotenciaEvitaDuplicados() throws Exception {
        AnomaliaClassificadaEvent event = new AnomaliaClassificadaEvent(
                "telhado_1",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
                "Poeira excessiva"
        );

        boolean first = service.processAnomaly(event, "evt_dup_01");
        boolean second = service.processAnomaly(event, "evt_dup_01");

        assertTrue(first);
        assertFalse(second, "Segundo envio com mesmo ID deve ser ignorado pela idempotência");
        assertEquals(1, repository.countPedidosIntervencao("telhado_1", "p_01"));
    }

    /**
     * Execução direta via main para validação rápida no IDE
     */
    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println(" A EXECUTAR TESTES DO ACTION DISPATCHER ");
        System.out.println("==================================================");

        ActionDispatcherTest test = new ActionDispatcherTest();
        int passados = 0;
        int total = 4;

        try {
            test.setUp();
            test.testAcaoSujidadeGeraNotificacaoAoMembro();
            test.tearDown();
            System.out.println("  [OK] testAcaoSujidadeGeraNotificacaoAoMembro passou!");
            passados++;

            test.setUp();
            test.testAcaoAvariaGeraIntervencaoParaGestores();
            test.tearDown();
            System.out.println("  [OK] testAcaoAvariaGeraIntervencaoParaGestores passou!");
            passados++;

            test.setUp();
            test.testAcaoSombraNaoCriaPedidoDeIntervencao();
            test.tearDown();
            System.out.println("  [OK] testAcaoSombraNaoCriaPedidoDeIntervencao passou!");
            passados++;

            test.setUp();
            test.testIdempotenciaEvitaDuplicados();
            test.tearDown();
            System.out.println("  [OK] testIdempotenciaEvitaDuplicados passou!");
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
