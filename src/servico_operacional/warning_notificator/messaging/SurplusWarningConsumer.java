package servico_operacional.warning_notificator.messaging;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DeliverCallback;
import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;
import servico_operacional.infrastructure.messaging.RabbitMQConnection;
import servico_operacional.warning_notificator.business.WarningNotificationService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ do componente WarningNotificator.
 *
 * Responsabilidade:
 * - Subscrever a fila durável própria e independente 'fila.operacional.warning_notificator'
 *   para os eventos 'excedente.iniciado' e 'excedente.terminado';
 * - Confirmar manualmente o processamento (ack manual) de cada notificação;
 * - Encaminhar os eventos para o WarningNotificationService para apresentação na consola.
 */
public class SurplusWarningConsumer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(SurplusWarningConsumer.class);

    private final RabbitMQConnection rabbitMQConnection;
    @SuppressWarnings("unused")
    private final OperationalConfig config;
    private final WarningNotificationService notificationService;

    private Channel consumerChannel;
    private volatile boolean running = false;

    public SurplusWarningConsumer(
            RabbitMQConnection rabbitMQConnection,
            OperationalConfig config,
            WarningNotificationService notificationService
    ) {
        this.rabbitMQConnection = rabbitMQConnection;
        this.config = config;
        this.notificationService = notificationService != null ? notificationService : new WarningNotificationService();
    }

    public SurplusWarningConsumer(
            RabbitMQConnection rabbitMQConnection,
            OperationalConfig config
    ) {
        this(rabbitMQConnection, config, new WarningNotificationService());
    }

    /**
     * Inicia a escuta da fila exclusiva no RabbitMQ com confirmação manual.
     */
    public synchronized void startConsuming() throws IOException {
        if (running) return;

        consumerChannel = rabbitMQConnection.createChannel();
        consumerChannel.basicQos(10);

        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            String routingKey = delivery.getEnvelope().getRoutingKey();
            String messageJson = new String(delivery.getBody(), StandardCharsets.UTF_8);

            try {
                handleDelivery(routingKey, messageJson);
                // Ack manual após emissão bem-sucedida do aviso
                consumerChannel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
            } catch (Exception e) {
                logger.error("Erro ao processar aviso de excedente [{}] (tag {}): {}",
                        routingKey, delivery.getEnvelope().getDeliveryTag(), e.getMessage(), e);
                // Reenvia para fila perante erro não recuperável
                consumerChannel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, true);
            }
        };

        consumerChannel.basicConsume(
                RabbitMQConfiguration.QUEUE_WARNING_NOTIFICATOR,
                false, // ack manual
                deliverCallback,
                consumerTag -> logger.warn("Consumo cancelado para tag {}", consumerTag)
        );

        this.running = true;
        logger.info("SurplusWarningConsumer iniciado na fila independente '{}'.",
                RabbitMQConfiguration.QUEUE_WARNING_NOTIFICATOR);
    }

    /**
     * Processa o payload JSON de acordo com a routing key.
     */
    public void handleDelivery(String routingKey, String messageJson) {
        if (ExcedenteIniciadoEvent.ROUTING_KEY.equals(routingKey)) {
            ExcedenteIniciadoEvent event = ExcedenteIniciadoEvent.fromJson(messageJson);
            notificationService.processarExcedenteIniciado(event);
        } else if (ExcedenteTerminadoEvent.ROUTING_KEY.equals(routingKey)) {
            ExcedenteTerminadoEvent event = ExcedenteTerminadoEvent.fromJson(messageJson);
            notificationService.processarExcedenteTerminado(event);
        } else {
            logger.debug("Routing key não tratada pelo WarningNotificator: {}", routingKey);
        }
    }

    public WarningNotificationService getNotificationService() {
        return notificationService;
    }

    public boolean isRunning() {
        return running;
    }

    @Override
    public synchronized void close() {
        running = false;
        try {
            if (consumerChannel != null && consumerChannel.isOpen()) {
                consumerChannel.close();
            }
            logger.info("SurplusWarningConsumer encerrado com sucesso.");
        } catch (Exception e) {
            logger.warn("Aviso ao encerrar canal do SurplusWarningConsumer: {}", e.getMessage());
        }
    }
}
