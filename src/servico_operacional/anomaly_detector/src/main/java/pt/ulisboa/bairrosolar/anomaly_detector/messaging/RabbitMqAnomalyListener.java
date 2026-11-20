package pt.ulisboa.bairrosolar.anomaly_detector.messaging;

import com.rabbitmq.client.*;
import pt.ulisboa.bairrosolar.anomaly_detector.ProductionAnomalyDectector;
import pt.ulisboa.bairrosolar.anomaly_detector.config.AnomalyDetectorConfig;
import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * Consumidor RabbitMQ para o ProductionAnomalyDectector.
 * Escuta os tópicos:
 * - producao.medida
 * - periodo.encerrado
 *
 * Utiliza fila durável e manual acknowledgement (BasicAck após processamento e persistência).
 */
public class RabbitMqAnomalyListener implements AutoCloseable {

    private final AnomalyDetectorConfig config;
    private final ProductionAnomalyDectector detector;
    private Connection connection;
    private Channel channel;
    private volatile boolean running = false;

    public RabbitMqAnomalyListener(AnomalyDetectorConfig config, ProductionAnomalyDectector detector) {
        this.config = config;
        this.detector = detector;
    }

    public synchronized void start() throws IOException, TimeoutException {
        if (running) return;

        ConnectionFactory factory = new ConnectionFactory();
        factory.setHost(config.getRabbitHost());
        factory.setPort(config.getRabbitPort());
        factory.setUsername(config.getRabbitUsername());
        factory.setPassword(config.getRabbitPassword());
        factory.setAutomaticRecoveryEnabled(true);

        this.connection = factory.newConnection("ProductionAnomalyDectector-Consumer");
        this.channel = connection.createChannel();

        // 1. Declarar Exchange topic
        channel.exchangeDeclare(config.getRabbitExchange(), "topic", true);

        // 2. Declarar Fila durável própria do componente
        String queueName = config.getRabbitQueue();
        channel.queueDeclare(queueName, true, false, false, null);

        // 3. Fazer Bind aos tópicos subscritos
        channel.queueBind(queueName, config.getRabbitExchange(), "producao.medida");
        channel.queueBind(queueName, config.getRabbitExchange(), "periodo.encerrado");

        // 4. Prefetch de 10 mensagens por vez
        channel.basicQos(10);

        // 5. Iniciar consumo com Manual Ack
        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            String routingKey = delivery.getEnvelope().getRoutingKey();
            String message = new String(delivery.getBody(), StandardCharsets.UTF_8);

            try {
                processMessage(routingKey, message);
                // Confirma processamento com sucesso (Manual Ack)
                channel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
            } catch (Exception e) {
                System.err.println("[ProductionAnomalyDectector] Erro ao processar mensagem [" + routingKey + "]: " + e.getMessage());
                // Reenvia para fila perante erro não recuperável ou falha transitória
                channel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, true);
            }
        };

        channel.basicConsume(queueName, false, deliverCallback, consumerTag -> {});
        this.running = true;
        System.out.println("[ProductionAnomalyDectector] Conectado e à escuta na fila: " + queueName);
    }

    private void processMessage(String routingKey, String message) {
        if ("producao.medida".equals(routingKey)) {
            ProducaoMedidaEvent event = ProducaoMedidaEvent.fromJson(message);
            detector.processarProducaoMedida(event);
        } else if ("periodo.encerrado".equals(routingKey)) {
            PeriodoEncerradoEvent event = PeriodoEncerradoEvent.fromJson(message);
            detector.processarPeriodoEncerrado(event);
        }
    }

    @Override
    public synchronized void close() {
        running = false;
        try {
            if (channel != null && channel.isOpen()) channel.close();
            if (connection != null && connection.isOpen()) connection.close();
        } catch (Exception ignored) {}
    }
}
