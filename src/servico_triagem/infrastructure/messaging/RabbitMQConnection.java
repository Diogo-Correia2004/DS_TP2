package servico_triagem.infrastructure.messaging;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.config.TriageConfig;

import java.io.IOException;
import java.util.concurrent.TimeoutException;

/**
 * Gere a ligação ao broker RabbitMQ utilizada pelo Serviço de Triagem.
 * Inclui ciclo de retry resiliente no arranque.
 */
public class RabbitMQConnection implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(RabbitMQConnection.class);
    private static final int MAX_RETRIES = 12;
    private static final long RETRY_INTERVAL_MS = 2500;

    private final TriageConfig config;
    private Connection connection;

    public RabbitMQConnection(TriageConfig config) {
        this.config = config;
        connectWithRetry();
    }

    private void connectWithRetry() {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(config.rabbitmqHost());
        factory.setPort(config.rabbitmqPort());
        factory.setUsername(config.rabbitmqUser());
        factory.setPassword(config.rabbitmqPassword());
        factory.setAutomaticRecoveryEnabled(true);

        int attempt = 0;
        while (attempt < MAX_RETRIES) {
            attempt++;
            try {
                logger.info("A tentar ligar ao RabbitMQ ({}:{}) - Tentativa {}/{}", 
                        config.rabbitmqHost(), config.rabbitmqPort(), attempt, MAX_RETRIES);
                this.connection = factory.newConnection("servico-triagem");
                logger.info("Ligação ao RabbitMQ (Serviço Triagem) estabelecida com sucesso!");
                return;
            } catch (IOException | TimeoutException e) {
                logger.warn("Broker ainda indisponível (tentativa {}/{}): {}", attempt, MAX_RETRIES, e.getMessage());
                if (attempt >= MAX_RETRIES) {
                    throw new RuntimeException("Não foi possível ligar ao RabbitMQ após " + MAX_RETRIES + " tentativas.", e);
                }
                try {
                    Thread.sleep(RETRY_INTERVAL_MS);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw new RuntimeException("Interrupção durante retry de ligação ao RabbitMQ", ie);
                }
            }
        }
    }

    public Channel createChannel() throws IOException {
        if (connection == null || !connection.isOpen()) {
            throw new IllegalStateException("Ligação ao RabbitMQ não está aberta.");
        }
        return connection.createChannel();
    }

    public Connection getConnection() {
        return connection;
    }

    @Override
    public void close() {
        if (connection != null && connection.isOpen()) {
            try {
                connection.close();
                logger.info("Ligação ao RabbitMQ encerrada.");
            } catch (IOException e) {
                logger.error("Erro ao encerrar ligação ao RabbitMQ: {}", e.getMessage());
            }
        }
    }
}
