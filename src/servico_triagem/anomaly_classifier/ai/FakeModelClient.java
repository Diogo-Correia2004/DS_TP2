package servico_triagem.anomaly_classifier.ai;

import java.util.LinkedList;
import java.util.Queue;
import java.util.concurrent.TimeoutException;

/**
 * Modelo Falso (Mock) para testes automatizados rápidos, determinísticos e evals offline.
 * Permite simular respostas válidas, erros de rede, timeouts, respostas JSON inválidas
 * e inspecionar os prompts recebidos para validação de segurança contra Prompt Injection.
 */
public class FakeModelClient implements ModelInterface {

    private final String modelName;
    private final Queue<String> programmedResponses = new LinkedList<>();
    private Exception programmedException = null;

    private String lastReceivedSystemPrompt;
    private String lastReceivedUserContext;
    private int callCount = 0;

    public FakeModelClient(String modelName) {
        this.modelName = modelName != null ? modelName : "fake-llm-local";
    }

    public FakeModelClient() {
        this("fake-llm-local");
    }

    @Override
    public String generate(String systemPrompt, String userContext) throws Exception {
        this.callCount++;
        this.lastReceivedSystemPrompt = systemPrompt;
        this.lastReceivedUserContext = userContext;

        if (programmedException != null) {
            Exception toThrow = programmedException;
            this.programmedException = null; // Dispara uma vez
            throw toThrow;
        }

        if (!programmedResponses.isEmpty()) {
            return programmedResponses.poll();
        }

        // Resposta padrão caso nenhuma tenha sido programada
        return "{\"causa\": \"avaria\", \"justificacao\": \"Diagnóstico simulado por FakeModelClient.\"}";
    }

    @Override
    public String getModelName() {
        return modelName;
    }

    // Métodos utilitários de suporte a testes e evals:

    public FakeModelClient withProgrammedResponse(String jsonResponse) {
        this.programmedResponses.add(jsonResponse);
        return this;
    }

    public FakeModelClient withSimulatedTimeout() {
        this.programmedException = new TimeoutException("Timeout simulado na chamada ao modelo de IA");
        return this;
    }

    public FakeModelClient withSimulatedNetworkError() {
        this.programmedException = new java.io.IOException("Erro simulado de ligação de rede ao Ollama");
        return this;
    }

    public String getLastReceivedSystemPrompt() {
        return lastReceivedSystemPrompt;
    }

    public String getLastReceivedUserContext() {
        return lastReceivedUserContext;
    }

    public int getCallCount() {
        return callCount;
    }

    public void reset() {
        this.programmedResponses.clear();
        this.programmedException = null;
        this.lastReceivedSystemPrompt = null;
        this.lastReceivedUserContext = null;
        this.callCount = 0;
    }
}
