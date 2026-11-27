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
import java.sql.ResultSet;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class BairroSolarCliTest {

    private File tempDb;
    private DatabaseManager dbManager;
    private ActionRepository actionRepo;
    private ActionDispatcherService actionDispatcher;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_cli_", ".db");
        dbManager = new DatabaseManager(tempDb.getAbsolutePath());
        actionRepo = new ActionRepository(dbManager);
        actionDispatcher = new ActionDispatcherService(actionRepo, new ActionRulePolicy());
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testRegraApenasUmUtilizadorPorCasa() throws Exception {
        // Inserir primeiro membro na casa_101
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO membros (casa_id, telhado_id, rua_id, nome_membro, contacto) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, "casa_101");
            ps.setString(2, "telhado_1");
            ps.setString(3, "rua_do_sol");
            ps.setString(4, "Maria Santos");
            ps.setString(5, "911222333");
            ps.executeUpdate();
        }

        // Tentar registar segundo membro na mesma casa_101 deve falhar por violação de unicidade da chave primária
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO membros (casa_id, telhado_id, rua_id, nome_membro, contacto) VALUES (?, ?, ?, ?, ?)")) {
            ps.setString(1, "casa_101");
            ps.setString(2, "telhado_1");
            ps.setString(3, "rua_do_sol");
            ps.setString(4, "Carlos Ferreira");
            ps.setString(5, "933444555");

            assertThrows(Exception.class, ps::executeUpdate, "Não pode permitir 2 utilizadores na mesma casa");
        }
    }

    @Test
    void testNotificacaoDeLimpezaParaTodosOsUtilizadoresDoMesmoTelhado() throws Exception {
        // Registar DOIS membros diferentes que partilham o MESMO telhado (telhado_1)
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "INSERT INTO membros (casa_id, telhado_id, rua_id, nome_membro, contacto) VALUES (?, ?, ?, ?, ?)")) {
            
            // Membro 1 na casa_101
            ps.setString(1, "casa_101");
            ps.setString(2, "telhado_1");
            ps.setString(3, "rua_do_sol");
            ps.setString(4, "Ana Martins");
            ps.setString(5, "910000001");
            ps.executeUpdate();

            // Membro 2 na casa_102 (mesmo telhado_1)
            ps.setString(1, "casa_102");
            ps.setString(2, "telhado_1");
            ps.setString(3, "rua_do_sol");
            ps.setString(4, "Bernardo Costa");
            ps.setString(5, "910000002");
            ps.executeUpdate();
        }

        // Verificar que existem 2 membros no telhado_1
        List<ActionRepository.MembroInfo> membrosDoTelhado = actionRepo.findMembrosByTelhado("telhado_1");
        assertEquals(2, membrosDoTelhado.size());

        // Despoletar anomalia de sujidade no telhado_1
        AnomaliaClassificadaEvent eventoSujidade = new AnomaliaClassificadaEvent(
                "telhado_1",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
                "Acumulação excessiva de pó e folhas secas"
        );

        boolean processado = actionDispatcher.processAnomaly(eventoSujidade, "evt_suj_telhado1");
        assertTrue(processado);

        // Deve criar UMA notificação/pedido para CADA membro do telhado (total de 2 pedidos)
        assertEquals(2, actionRepo.countPedidosIntervencao("telhado_1", "p_01"));

        // Validar que foram criados pedidos para a casa_101 e para a casa_102
        try (Connection conn = dbManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(
                     "SELECT casa_id, tipo_acao FROM pedidos_intervencao WHERE telhado_id = ?")) {
            ps.setString(1, "telhado_1");
            try (ResultSet rs = ps.executeQuery()) {
                List<String> casasNotificadas = new java.util.ArrayList<>();
                while (rs.next()) {
                    assertEquals("NOTIFICACAO_LIMPEZA_MEMBRO", rs.getString("tipo_acao"));
                    casasNotificadas.add(rs.getString("casa_id"));
                }
                assertTrue(casasNotificadas.contains("casa_101"));
                assertTrue(casasNotificadas.contains("casa_102"));
            }
        }
    }

    @Test
    void testNotificacaoDeLimpezaSemUtilizadoresRegistadosNaoLancaExcecao() {
        // Disparar sujidade para telhado_999 que NÃO tem membros registados
        AnomaliaClassificadaEvent eventoSemMembros = new AnomaliaClassificadaEvent(
                "telhado_999",
                "p_01",
                AnomaliaClassificadaEvent.CAUSA_SUJIDADE,
                "Sujidade detetada em telhado desocupado"
        );

        // Não pode lançar exceções não tratadas
        assertDoesNotThrow(() -> {
            boolean processado = actionDispatcher.processAnomaly(eventoSemMembros, "evt_suj_sem_membros");
            assertTrue(processado);
            assertEquals(1, actionRepo.countPedidosIntervencao("telhado_999", "p_01"));
        });
    }

    @Test
    void testSubmissaoDeRelatoOperacionalUS3() {
        java.util.concurrent.atomic.AtomicReference<eventos.RelatoRecebidoEvent> publicado = new java.util.concurrent.atomic.AtomicReference<>();
        app.BairroSolarCli.RelatoPublisher mockPublisher = publicado::set;

        app.BairroSolarCli cli = new app.BairroSolarCli(dbManager, mockPublisher);
        cli.setSessaoAtualParaTestes(new app.BairroSolarCli.MembroSessao(
                "casa_103",
                "telhado_2",
                "rua_do_sol",
                "João Silva",
                "912345678"
        ));

        boolean sucesso = cli.submeterRelato("Notei que os painéis do telhado 2 estão cobertos de folhas secas");
        assertTrue(sucesso);
        assertNotNull(publicado.get());
        assertEquals("telhado_2", publicado.get().telhadoId());
        assertEquals("casa_103", publicado.get().casaId());
        assertTrue(publicado.get().textoRelato().contains("folhas secas"));
    }

    @Test
    void testSubmissaoRelatoVazioRejeitada() {
        java.util.concurrent.atomic.AtomicBoolean chamado = new java.util.concurrent.atomic.AtomicBoolean(false);
        app.BairroSolarCli.RelatoPublisher mockPublisher = event -> chamado.set(true);

        app.BairroSolarCli cli = new app.BairroSolarCli(dbManager, mockPublisher);
        cli.setSessaoAtualParaTestes(new app.BairroSolarCli.MembroSessao(
                "casa_103",
                "telhado_2",
                "rua_do_sol",
                "João Silva",
                "912345678"
        ));

        assertFalse(cli.submeterRelato(""));
        assertFalse(cli.submeterRelato("   "));
        assertFalse(cli.submeterRelato(null));
        assertFalse(chamado.get(), "Não deve publicar mensagens quando o texto é inválido");
    }

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println("     A EXECUTAR TESTES DA CLI E MEMBROS           ");
        System.out.println("==================================================");

        BairroSolarCliTest test = new BairroSolarCliTest();
        int passados = 0;
        int total = 3;

        try {
            test.setUp();
            test.testRegraApenasUmUtilizadorPorCasa();
            test.tearDown();
            System.out.println("  [OK] testRegraApenasUmUtilizadorPorCasa passou!");
            passados++;

            test.setUp();
            test.testNotificacaoDeLimpezaParaTodosOsUtilizadoresDoMesmoTelhado();
            test.tearDown();
            System.out.println("  [OK] testNotificacaoDeLimpezaParaTodosOsUtilizadoresDoMesmoTelhado passou!");
            passados++;

            test.setUp();
            test.testNotificacaoDeLimpezaSemUtilizadoresRegistadosNaoLancaExcecao();
            test.tearDown();
            System.out.println("  [OK] testNotificacaoDeLimpezaSemUtilizadoresRegistadosNaoLancaExcecao passou!");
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
