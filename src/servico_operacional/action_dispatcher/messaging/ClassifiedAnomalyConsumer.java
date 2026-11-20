package servico_operacional.action_dispatcher.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DefaultConsumer;
import com.rabbitmq.client.Envelope;
import eventos.AnomaliaClassificadaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.action_dispatcher.business.ActionDispatcherService;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ para o ActionDispatcher.
 * Subscreve a fila fila.operacional.action_dispatcher para tratar anomalia.classificada.
 */
public class ClassifiedAnomalyConsumer extends DefaultConsumer {

    private static final Logger logger = LoggerFactory.getLogger(ClassifiedAnomalyConsumer.class);

    private final ActionDispatcherService service;

    public ClassifiedAnomalyConsumer(Channel channel, ActionDispatcherService service) {
        super(channel);
        this.service = service;
    }

    public void startConsuming() throws IOException {
        // autoAck = false (confirmação manual)
        getChannel().basicConsume(RabbitMQConfiguration.QUEUE_ACTION_DISPATCHER, false, this);
        logger.info("ClassifiedAnomalyConsumer iniciado na fila {}", RabbitMQConfiguration.QUEUE_ACTION_DISPATCHER);
    }

    @Override
    public void handleDelivery(String consumerTag, Envelope envelope, AMQP.BasicProperties properties, byte[] body) throws IOException {
        String json = new String(body, StandardCharsets.UTF_8);
        String messageId = properties != null ? properties.getMessageId() : null;
        long deliveryTag = envelope.getDeliveryTag();

        try {
            AnomaliaClassificadaEvent event = AnomaliaClassificadaEvent.fromJson(json);
            service.processAnomaly(event, messageId);

            getChannel().basicAck(deliveryTag, false);
        } catch (Exception e) {
            logger.error("Erro ao processar anomalia classificada [deliveryTag={}]: {}", deliveryTag, e.getMessage(), e);
            getChannel().basicNack(deliveryTag, false, true);
        }
    }
}
