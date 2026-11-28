package servico_triagem.infrastructure.config;

/**
 * Centraliza as configurações do Serviço de Triagem (Com IA).
 * Inclui parâmetros do broker RabbitMQ, da SQLite local e da ligação ao Ollama.
 */
public record TriageConfig(
        String rabbitmqHost,
        int rabbitmqPort,
        String rabbitmqUser,
        String rabbitmqPassword,
        String exchangeName,
        String dbPath,
        String ollamaUrl,
        String ollamaModel,
        int ollamaTimeoutMs
) {
    public static final String DEFAULT_EXCHANGE = "bairro.solar.events";

    public static TriageConfig loadFromEnv() {
        String host = System.getenv().getOrDefault("RABBITMQ_HOST", "localhost");
        int port = Integer.parseInt(System.getenv().getOrDefault("RABBITMQ_PORT", "5672"));
        String user = System.getenv().getOrDefault("RABBITMQ_USER", "guest");
        String pass = System.getenv().getOrDefault("RABBITMQ_PASS", "guest");
        String exchange = System.getenv().getOrDefault("RABBITMQ_EXCHANGE", DEFAULT_EXCHANGE);
        String db = System.getenv().getOrDefault("TRIAGEM_DB_PATH", "src/servico_triagem/data/triagem.db");

        String ollamaUrl = System.getenv().getOrDefault("OLLAMA_URL", "http://localhost:11434");
        String ollamaModel = System.getenv().getOrDefault("OLLAMA_MODEL", "llama3.2:3b");
        int ollamaTimeout = Integer.parseInt(System.getenv().getOrDefault("OLLAMA_TIMEOUT_MS", "120000"));

        return new TriageConfig(host, port, user, pass, exchange, db, ollamaUrl, ollamaModel, ollamaTimeout);
    }
}
