package pt.ulisboa.bairrosolar.anomaly_detector.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import pt.ulisboa.bairrosolar.anomaly_detector.config.AnomalyDetectorConfig;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * Publicador RabbitMQ com Publisher Confirms e mensagens persistentes,
 * cumprindo os requisitos de fiabilidade da seção 4 de ARCHITECTURE.md.
 */
public class RabbitMqEventPublisher implements EventPublisher, AutoCloseable {

    private final AnomalyDetectorConfig config;
    private Connection connection;
    private Channel channel;

    public RabbitMqEventPublisher(AnomalyDetectorConfig config) {
        this.config = config;
    }

    private synchronized void ensureConnected() throws IOException, TimeoutException {
        if (connection != null && connection.isOpen() && channel != null && channel.isOpen()) {
            return;
        }
        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(config.getRabbitHost());
        factory.setPort(config.getRabbitPort());
        factory.setUsername(config.getRabbitUsername());
        factory.setPassword(config.getRabbitPassword());
        factory.setAutomaticRecoveryEnabled(true);

        this.connection = factory.newConnection("ProductionAnomalyDectector-Publisher");
        this.channel = connection.createChannel();
        // Habilita Publisher Confirms
        this.channel.confirmSelect();
        // Garante que o exchange topic existe
        this.channel.exchangeDeclare(config.getRabbitExchange(), "topic", true);
    }

    @Override
    public synchronized boolean publicarProducaoAnomala(ProducaoAnomalaEvent event) {
        try {
            ensureConnected();
            String routingKey = "producao.anomala";
            byte[] messageBody = event.toJson().getBytes(StandardCharsets.UTF_8);

            AMQP.BasicProperties props = new AMQP.BasicProperties.Builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .deliveryMode(2) // 2 = Persistente
                    .build();

            channel.basicPublish(config.getRabbitExchange(), routingKey, props, messageBody);
            // Aguarda confirmação do broker com timeout de 5s
            channel.waitForConfirms(5000);
            return true;
        } catch (Exception e) {
            System.err.println("[ProductionAnomalyDectector] Erro ao publicar producao.anomala: " + e.getMessage());
            return false;
        }
    }

    @Override
    public synchronized void close() {
        try {
            if (channel != null && channel.isOpen()) channel.close();
            if (connection != null && connection.isOpen()) connection.close();
        } catch (Exception ignored) {}
    }
}
