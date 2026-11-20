package pt.ulisboa.bairrosolar.anomaly_detector.config;

/**
 * Configuração do componente ProductionAnomalyDectector.
 * Lê parâmetros de variáveis de ambiente com fallbacks sensatos para execução local.
 */
public class AnomalyDetectorConfig {

    private final String rabbitHost;
    private final int rabbitPort;
    private final String rabbitUsername;
    private final String rabbitPassword;
    private final String rabbitExchange;
    private final String rabbitQueue;
    private final String sqliteDbPath;
    private final int minNeighbors;
    private final double dropPercentage;

    public AnomalyDetectorConfig() {
        this.rabbitHost = getEnvOrDefault("RABBITMQ_HOST", "localhost");
        this.rabbitPort = Integer.parseInt(getEnvOrDefault("RABBITMQ_PORT", "5672"));
        this.rabbitUsername = getEnvOrDefault("RABBITMQ_USER", "guest");
        this.rabbitPassword = getEnvOrDefault("RABBITMQ_PASSWORD", "guest");
        this.rabbitExchange = getEnvOrDefault("RABBITMQ_EXCHANGE", "bairro_solar.topic");
        this.rabbitQueue = getEnvOrDefault("RABBITMQ_QUEUE", "servico_operacional.anomaly_detector");
        this.sqliteDbPath = getEnvOrDefault("SQLITE_DB_PATH", "bairro_operacional.db");
        this.minNeighbors = Integer.parseInt(getEnvOrDefault("ANOMALY_MIN_NEIGHBORS", "3"));
        this.dropPercentage = Double.parseDouble(getEnvOrDefault("ANOMALY_DROP_PERCENTAGE", "0.40"));
    }

    public AnomalyDetectorConfig(
            String rabbitHost,
            int rabbitPort,
            String rabbitUsername,
            String rabbitPassword,
            String rabbitExchange,
            String rabbitQueue,
            String sqliteDbPath,
            int minNeighbors,
            double dropPercentage
    ) {
        this.rabbitHost = rabbitHost;
        this.rabbitPort = rabbitPort;
        this.rabbitUsername = rabbitUsername;
        this.rabbitPassword = rabbitPassword;
        this.rabbitExchange = rabbitExchange;
        this.rabbitQueue = rabbitQueue;
        this.sqliteDbPath = sqliteDbPath;
        this.minNeighbors = minNeighbors;
        this.dropPercentage = dropPercentage;
    }

    private static String getEnvOrDefault(String key, String defaultValue) {
        String val = System.getenv(key);
        return (val != null && !val.isBlank()) ? val : defaultValue;
    }

    public String getRabbitHost() { return rabbitHost; }
    public int getRabbitPort() { return rabbitPort; }
    public String getRabbitUsername() { return rabbitUsername; }
    public String getRabbitPassword() { return rabbitPassword; }
    public String getRabbitExchange() { return rabbitExchange; }
    public String getRabbitQueue() { return rabbitQueue; }
    public String getSqliteDbPath() { return sqliteDbPath; }
    public int getMinNeighbors() { return minNeighbors; }
    public double getDropPercentage() { return dropPercentage; }
}
