package simulador_bairro;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.MessageProperties;
import eventos.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * Publicador RabbitMQ responsável por enviar os eventos gerados pelo Simulador do Bairro.
 */
public class SimulatorPublisher implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(SimulatorPublisher.class);
    private static final String DEFAULT_EXCHANGE = "bairro.solar.events";

    private final String host;
    private final int port;
    private final String exchangeName;

    private Connection connection;
    private Channel channel;

    public SimulatorPublisher(String host, int port, String exchangeName) {
        this.host = host;
        this.port = port;
        this.exchangeName = exchangeName;
    }

    public SimulatorPublisher() {
        this(
                System.getenv().getOrDefault("RABBITMQ_HOST", "localhost"),
                Integer.parseInt(System.getenv().getOrDefault("RABBITMQ_PORT", "5672")),
                System.getenv().getOrDefault("RABBITMQ_EXCHANGE", DEFAULT_EXCHANGE)
        );
    }

    public void connect() throws IOException, TimeoutException {
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(host);
        factory.setPort(port);
        factory.setUsername(System.getenv().getOrDefault("RABBITMQ_USER", "guest"));
        factory.setPassword(System.getenv().getOrDefault("RABBITMQ_PASS", "guest"));

        this.connection = factory.newConnection("simulador-bairro");
        this.channel = connection.createChannel();
        // Assegurar que a exchange existe
        this.channel.exchangeDeclare(exchangeName, "topic", true);
        logger.info("SimulatorPublisher ligado com sucesso ao RabbitMQ ({}:{})", host, port);
    }

    public void publishConsumo(ConsumoMedidoEvent event, String messageId) throws IOException {
        publish(ConsumoMedidoEvent.ROUTING_KEY, event.toJson(), messageId);
    }

    public void publishProducao(ProducaoMedidaEvent event, String messageId) throws IOException {
        publish(ProducaoMedidaEvent.ROUTING_KEY, event.toJson(), messageId);
    }

    public void publishRelato(RelatoRecebidoEvent event, String messageId) throws IOException {
        publish(RelatoRecebidoEvent.ROUTING_KEY, event.toJson(), messageId);
    }

    public void publishPeriodoEncerrado(PeriodoEncerradoEvent event, String messageId) throws IOException {
        publish(PeriodoEncerradoEvent.ROUTING_KEY, event.toJson(), messageId);
    }

    private void publish(String routingKey, String jsonPayload, String messageId) throws IOException {
        if (channel != null && channel.isOpen()) {
            AMQP.BasicProperties props = MessageProperties.PERSISTENT_TEXT_PLAIN.builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .messageId(messageId)
                    .build();

            channel.basicPublish(exchangeName, routingKey, props, jsonPayload.getBytes(StandardCharsets.UTF_8));
        } else {
            throw new IOException("Canal RabbitMQ não está aberto.");
        }
    }

    @Override
    public void close() {
        try {
            if (channel != null && channel.isOpen()) channel.close();
            if (connection != null && connection.isOpen()) connection.close();
            logger.info("SimulatorPublisher encerrado.");
        } catch (Exception e) {
            logger.warn("Erro ao fechar ligação do SimulatorPublisher: {}", e.getMessage());
        }
    }
}
