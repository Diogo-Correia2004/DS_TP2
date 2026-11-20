package servico_operacional.infrastructure.config;

/**
 * Centraliza as configurações do Serviço Operacional.
 * Lê de variáveis de ambiente com fallbacks para execução local.
 */
public record OperationalConfig(
        String rabbitmqHost,
        int rabbitmqPort,
        String rabbitmqUser,
        String rabbitmqPassword,
        String exchangeName,
        String dbPath
) {
    public static final String DEFAULT_EXCHANGE = "bairro.solar.events";

    public static OperationalConfig loadFromEnv() {
        String host = System.getenv().getOrDefault("RABBITMQ_HOST", "localhost");
        int port = Integer.parseInt(System.getenv().getOrDefault("RABBITMQ_PORT", "5672"));
        String user = System.getenv().getOrDefault("RABBITMQ_USER", "guest");
        String pass = System.getenv().getOrDefault("RABBITMQ_PASS", "guest");
        String exchange = System.getenv().getOrDefault("RABBITMQ_EXCHANGE", DEFAULT_EXCHANGE);
        String db = System.getenv().getOrDefault("OPERACIONAL_DB_PATH", "src/servico_operacional/data/operacional.db");

        return new OperationalConfig(host, port, user, pass, exchange, db);
    }
}
