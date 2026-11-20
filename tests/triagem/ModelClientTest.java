package triagem;

import org.junit.jupiter.api.Test;
import servico_triagem.anomaly_classifier.ai.FakeModelClient;

import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.*;

public class ModelClientTest {

    @Test
    void testFakeModelRetornaRespostasProgramadas() throws Exception {
        FakeModelClient client = new FakeModelClient();
        client.withProgrammedResponse("{\"causa\": \"sujidade\", \"justificacao\": \"Poeira acumulada\"}")
              .withProgrammedResponse("{\"causa\": \"sombra\", \"justificacao\": \"Andaime na vizinhança\"}");

        String resp1 = client.generate("system prompt", "context 1");
        assertTrue(resp1.contains("sujidade"));
        assertEquals("context 1", client.getLastReceivedUserContext());

        String resp2 = client.generate("system prompt", "context 2");
        assertTrue(resp2.contains("sombra"));
        assertEquals(2, client.getCallCount());
    }

    @Test
    void testFakeModelSimulaTimeout() {
        FakeModelClient client = new FakeModelClient();
        client.withSimulatedTimeout();

        assertThrows(TimeoutException.class, () -> {
            client.generate("system", "context");
        });
    }

    public static void main(String[] args) {
        System.out.println("==================================================");
        System.out.println(" A EXECUTAR TESTES DO MODEL CLIENT (AI) ");
        System.out.println("==================================================");

        ModelClientTest test = new ModelClientTest();
        int passados = 0;
        int total = 2;

        try {
            test.testFakeModelRetornaRespostasProgramadas();
            System.out.println("  [OK] testFakeModelRetornaRespostasProgramadas passou!");
            passados++;

            test.testFakeModelSimulaTimeout();
            System.out.println("  [OK] testFakeModelSimulaTimeout passou!");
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
