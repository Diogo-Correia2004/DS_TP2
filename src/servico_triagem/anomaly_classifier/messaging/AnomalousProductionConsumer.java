package servico_triagem.anomaly_classifier.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DefaultConsumer;
import com.rabbitmq.client.Envelope;
import eventos.ProducaoAnomalaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.anomaly_classifier.business.AnomalyClassifierService;
import servico_triagem.infrastructure.messaging.RabbitMQConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ do Classificador de Anomalias.
 * Subscreve a fila fila.triagem.anomaly_classifier (producao.anomala).
 *
 * Requisito estrito do ARCHITECTURE.md (linha 559 e 813):
 * - Controlo de Concorrência: basicQos(1) para processar uma anomalia de cada vez
 *   (evita sobrecarregar o modelo de linguagem / limites de taxa de LLMs);
 * - Confirmação manual (autoAck = false) após persistência da auditoria.
 */
public class AnomalousProductionConsumer extends DefaultConsumer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(AnomalousProductionConsumer.class);

    private final AnomalyClassifierService service;

    public AnomalousProductionConsumer(Channel channel, AnomalyClassifierService service) {
        super(channel);
        this.service = service;
    }

    public void startConsuming() throws IOException {
        // basicQos(1): 1 mensagem de cada vez por consumidor
        getChannel().basicQos(1);
        // Confirmação manual obrigatória (autoAck = false)
        getChannel().basicConsume(RabbitMQConfiguration.QUEUE_ANOMALY_CLASSIFIER, false, this);

        logger.info("AnomalousProductionConsumer iniciado na fila {} com prefetch=1 (sequencial)",
                RabbitMQConfiguration.QUEUE_ANOMALY_CLASSIFIER);
    }

    @Override
    public void handleDelivery(String consumerTag, Envelope envelope, AMQP.BasicProperties properties, byte[] body) throws IOException {
        String json = new String(body, StandardCharsets.UTF_8);
        String messageId = properties != null ? properties.getMessageId() : null;
        long deliveryTag = envelope.getDeliveryTag();

        try {
            ProducaoAnomalaEvent event = ProducaoAnomalaEvent.fromJson(json);
            service.processAnomaly(event, messageId);

            getChannel().basicAck(deliveryTag, false);
        } catch (Exception e) {
            logger.error("Erro ao processar anomalia de produção [deliveryTag={}]: {}", deliveryTag, e.getMessage(), e);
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
            logger.warn("Erro ao fechar canal do AnomalousProductionConsumer: {}", e.getMessage());
        }
    }
}
