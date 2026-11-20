package servico_triagem.anomaly_classifier.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.MessageProperties;
import eventos.AnomaliaClassificadaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Publicador de eventos de anomalia classificada no broker RabbitMQ.
 * Emite anomalia.classificada para que o ActionDispatcher no Serviço Operacional tome a ação.
 */
public class ClassifiedAnomalyPublisher {

    private static final Logger logger = LoggerFactory.getLogger(ClassifiedAnomalyPublisher.class);

    private final Channel channel;
    private final String exchangeName;

    public ClassifiedAnomalyPublisher(Channel channel, String exchangeName) {
        this.channel = channel;
        this.exchangeName = exchangeName;
    }

    public void publish(AnomaliaClassificadaEvent event) throws IOException {
        if (channel != null && channel.isOpen()) {
            AMQP.BasicProperties props = MessageProperties.PERSISTENT_TEXT_PLAIN.builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .build();

            String jsonPayload = event.toJson();
            channel.basicPublish(exchangeName, AnomaliaClassificadaEvent.ROUTING_KEY, props, jsonPayload.getBytes(StandardCharsets.UTF_8));

            logger.info("[TRIAGEM -> OPERACIONAL] Evento '{}' publicado para telhado {} (Causa: '{}')",
                    AnomaliaClassificadaEvent.ROUTING_KEY, event.telhadoId(), event.causa());
        } else {
            logger.warn("Canal RabbitMQ indisponível para publicar anomalia.classificada");
        }
    }
}
