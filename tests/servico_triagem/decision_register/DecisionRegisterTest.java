package servico_triagem.decision_register;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_triagem.decision_register.business.DecisionRegisterService;
import servico_triagem.decision_register.persistence.DecisionRecord;
import servico_triagem.decision_register.persistence.DecisionRegisterRepository;
import servico_triagem.infrastructure.database.DatabaseManager;

import java.io.File;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

public class DecisionRegisterTest {

    private File tempDb;
    private DatabaseManager databaseManager;
    private DecisionRegisterRepository repository;
    private DecisionRegisterService service;

    @BeforeEach
    void setUp() throws Exception {
        tempDb = File.createTempFile("test_triagem_decision_", ".db");
        databaseManager = new DatabaseManager(tempDb.getAbsolutePath());
        repository = new DecisionRegisterRepository(databaseManager);
        service = new DecisionRegisterService(repository);
    }

    @AfterEach
    void tearDown() {
        if (tempDb != null && tempDb.exists()) {
            tempDb.delete();
        }
    }

    @Test
    void testRegistarDecisaoIA() {
        String contexto = "{\"historico\": [10.0, 9.5, 9.0, 2.0], \"media_vizinhos\": 9.8, \"relato\": \"toldo na rua\"}";
        String respostaLlm = "{\"causa\": \"sombra\", \"justificacao\": \"Toldo instalado projeta sombra direta\"}";

        DecisionRecord record = service.registarDecisaoIA(
                "t1", "rua_sol", "p_10", contexto, respostaLlm, DecisionRecord.CAUSA_SOMBRA, "Toldo instalado projeta sombra direta"
        );

        assertNotNull(record.id());
        assertTrue(record.id() > 0);
        assertEquals(DecisionRecord.ORIGEM_IA, record.origemDecisao());
        assertEquals("sombra", record.causaFinal());
        assertNull(record.motivoFallback());

        Optional<DecisionRecord> ultima = service.obterUltimaDecisao("t1");
        assertTrue(ultima.isPresent());
        assertEquals("sombra", ultima.get().causaFinal());
        assertEquals(respostaLlm, ultima.get().respostaBrutaLlm());
    }

    @Test
    void testRegistarDecisaoFallbackKeywords() {
        String contexto = "{\"historico\": [8.0, 8.0, 8.0, 2.0], \"media_vizinhos\": 8.0, \"relato\": \"Muitas folhas caídas\"}";

        DecisionRecord record = service.registarDecisaoFallbackKeywords(
                "t2", "rua_alegria", "p_10", contexto, null,
                "LLM Timeout (> 5000ms)",
                DecisionRecord.CAUSA_SUJIDADE,
                "Palavra-chave 'folhas' identificada no relato do membro"
        );

        assertNotNull(record.id());
        assertEquals(DecisionRecord.ORIGEM_FALLBACK_KEYWORDS, record.origemDecisao());
        assertEquals("sujidade", record.causaFinal());
        assertEquals("LLM Timeout (> 5000ms)", record.motivoFallback());
    }

    @Test
    void testRegistarDecisaoFallbackOmissaoAvaria() {
        String contexto = "{\"historico\": [10.0, 10.0, 10.0, 0.0], \"media_vizinhos\": 10.0, \"relato\": \"\"}";

        DecisionRecord record = service.registarDecisaoFallbackOmissao(
                "t3", "rua_norte", "p_10", contexto, "Invalid JSON from LLM",
                "Resposta LLM fora do formato esperado",
                "Na dúvida e ausência de relato específico, assume-se avaria preventiva"
        );

        assertNotNull(record.id());
        assertEquals(DecisionRecord.ORIGEM_FALLBACK_OMISSAO, record.origemDecisao());
        assertEquals(DecisionRecord.CAUSA_AVARIA, record.causaFinal());
    }

    @Test
    void testListagemEContagemPorOrigem() {
        String ctx = "{}";
        service.registarDecisaoIA("t4", "rua1", "p1", ctx, "{}", "sombra", "ok");
        service.registarDecisaoIA("t4", "rua1", "p2", ctx, "{}", "sujidade", "ok");
        service.registarDecisaoFallbackOmissao("t4", "rua1", "p3", ctx, null, "timeout", "avaria");

        List<DecisionRecord> todasT4 = service.listarDecisoesPorTelhado("t4");
        assertEquals(3, todasT4.size());

        assertEquals(2, service.contarDecisoesPorOrigem(DecisionRecord.ORIGEM_IA));
        assertEquals(1, service.contarDecisoesPorOrigem(DecisionRecord.ORIGEM_FALLBACK_OMISSAO));
        assertEquals(0, service.contarDecisoesPorOrigem(DecisionRecord.ORIGEM_FALLBACK_KEYWORDS));
    }
}
