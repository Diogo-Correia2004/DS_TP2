package servico_triagem.anomaly_classifier.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.config.TriageConfig;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/**
 * Implementação concreta de ModelInterface que invoca localmente o Ollama via REST API.
 * Configurado com temperatura 0 para garantir previsibilidade e determinismo nas respostas.
 */
public class OllamaModelClient implements ModelInterface {

    private static final Logger logger = LoggerFactory.getLogger(OllamaModelClient.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    private final String baseUrl;
    private final String modelName;
    private final Duration timeout;
    private final HttpClient httpClient;

    public OllamaModelClient(String baseUrl, String modelName, int timeoutMs) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.modelName = modelName;
        this.timeout = Duration.ofMillis(timeoutMs);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(30))
                .build();
    }

    public OllamaModelClient(TriageConfig config) {
        this(config.ollamaUrl(), config.ollamaModel(), config.ollamaTimeoutMs());
    }

    @Override
    public String generate(String systemPrompt, String userContext) throws Exception {
        String endpoint = baseUrl + "/api/generate";

        // Montar payload para a API do Ollama
        Map<String, Object> payload = new HashMap<>();
        payload.put("model", modelName);
        payload.put("system", systemPrompt);
        payload.put("prompt", userContext);
        payload.put("stream", false);

        // Temperatura 0 conforme exigido no ARCHITECTURE.md
        Map<String, Object> options = new HashMap<>();
        options.put("temperature", 0.0);
        payload.put("options", options);

        String requestJson = mapper.writeValueAsString(payload);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(timeout)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestJson))
                .build();

        logger.debug("A enviar pedido ao Ollama em {} (modelo: {}) com timeout de {}ms", 
                endpoint, modelName, timeout.toMillis());

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("Ollama devolveu código HTTP " + response.statusCode() + ": " + response.body());
        }

        JsonNode root = mapper.readTree(response.body());
        if (root.has("response")) {
            return root.get("response").asText();
        }

        throw new RuntimeException("Resposta do Ollama não contém o campo 'response': " + response.body());
    }

    @Override
    public String getModelName() {
        return "ollama:" + modelName;
    }
}
