package servico_operacional.panel_excedent.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DefaultConsumer;
import com.rabbitmq.client.Envelope;
import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;
import servico_operacional.panel_excedent.business.SurplusPanelService;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ para o PanelExcedent.
 * Subscreve a fila durável própria e independente 'fila.operacional.panel_excedent'
 * para os eventos 'excedente.iniciado' e 'excedente.terminado' com ack manual.
 */
public class SurplusPanelConsumer extends DefaultConsumer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(SurplusPanelConsumer.class);

    private final SurplusPanelService service;

    public SurplusPanelConsumer(Channel channel, SurplusPanelService service) {
        super(channel);
        this.service = service;
    }

    public void startConsuming() throws IOException {
        // Confirmação manual obrigatória (autoAck = false)
        getChannel().basicConsume(RabbitMQConfiguration.QUEUE_PANEL_EXCEDENT, false, this);
        logger.info("SurplusPanelConsumer iniciado na fila independente {}", RabbitMQConfiguration.QUEUE_PANEL_EXCEDENT);
    }

    @Override
    public void handleDelivery(String consumerTag, Envelope envelope, AMQP.BasicProperties properties, byte[] body) throws IOException {
        String routingKey = envelope.getRoutingKey();
        String json = new String(body, StandardCharsets.UTF_8);
        String messageId = properties != null ? properties.getMessageId() : null;
        long deliveryTag = envelope.getDeliveryTag();

        try {
            switch (routingKey) {
                case ExcedenteIniciadoEvent.ROUTING_KEY -> {
                    ExcedenteIniciadoEvent event = ExcedenteIniciadoEvent.fromJson(json);
                    service.onExcedenteIniciado(event, messageId);
                }
                case ExcedenteTerminadoEvent.ROUTING_KEY -> {
                    ExcedenteTerminadoEvent event = ExcedenteTerminadoEvent.fromJson(json);
                    service.onExcedenteTerminado(event, messageId);
                }
                default -> logger.warn("Evento com routing key desconhecida no SurplusPanelConsumer: {}", routingKey);
            }

            // Confirmação manual
            getChannel().basicAck(deliveryTag, false);
        } catch (Exception e) {
            logger.error("Erro no SurplusPanelConsumer ao processar evento [deliveryTag={}]: {}", deliveryTag, e.getMessage(), e);
            getChannel().basicNack(deliveryTag, false, true);
        }
    }

    @Override
    public void close() {
        try {
            if (getChannel() != null && getChannel().isOpen()) {
                getChannel().close();
            }
        } catch (Exception e) {
            logger.warn("Erro ao fechar canal do SurplusPanelConsumer: {}", e.getMessage());
        }
    }
}
