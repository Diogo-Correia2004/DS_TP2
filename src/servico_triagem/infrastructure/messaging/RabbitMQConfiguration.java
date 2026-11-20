package servico_triagem.infrastructure.messaging;

import com.rabbitmq.client.BuiltinExchangeType;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.config.TriageConfig;

import java.io.IOException;

/**
 * Configura as exchanges, filas duráveis e bindings no RabbitMQ para o Serviço de Triagem.
 */
public class RabbitMQConfiguration {

    private static final Logger logger = LoggerFactory.getLogger(RabbitMQConfiguration.class);

    // Filas dedicadas do Serviço de Triagem
    public static final String QUEUE_READ_MODEL = "fila.triagem.read_model";
    public static final String QUEUE_ANOMALY_CLASSIFIER = "fila.triagem.anomaly_classifier";

    // Routing keys dos eventos subscritos pelo Serviço de Triagem
    public static final String RK_PRODUCAO_MEDIDA = "producao.medida";
    public static final String RK_RELATO_RECEBIDO = "relato.recebido";
    public static final String RK_PRODUCAO_ANOMALA = "producao.anomala";

    // Routing key do evento publicado pelo Classificador de Anomalias
    public static final String RK_ANOMALIA_CLASSIFICADA = "anomalia.classificada";

    private final TriageConfig config;

    public RabbitMQConfiguration(TriageConfig config) {
        this.config = config;
    }

    public void setupQueuesAndBindings(Channel channel) throws IOException {
        String exchange = config.exchangeName();

        // 1. Assegurar declaração da Exchange principal
        channel.exchangeDeclare(exchange, BuiltinExchangeType.TOPIC, true);
        logger.info("Exchange declarada para Triagem: {} (tipo topic)", exchange);

        // 2. Fila Read Model CQRS (producao.medida e relato.recebido)
        declareDurableQueue(channel, QUEUE_READ_MODEL);
        channel.queueBind(QUEUE_READ_MODEL, exchange, RK_PRODUCAO_MEDIDA);
        channel.queueBind(QUEUE_READ_MODEL, exchange, RK_RELATO_RECEBIDO);

        // 3. Fila Classificador de Anomalias (producao.anomala)
        declareDurableQueue(channel, QUEUE_ANOMALY_CLASSIFIER);
        channel.queueBind(QUEUE_ANOMALY_CLASSIFIER, exchange, RK_PRODUCAO_ANOMALA);

        // Controlo de fluxo: prefetch = 1 para processar uma anomalia de cada vez
        channel.basicQos(1);

        logger.info("Filas e bindings do Serviço de Triagem configuradas com prefetch=1.");
    }

    private void declareDurableQueue(Channel channel, String queueName) throws IOException {
        // durable = true, exclusive = false, autoDelete = false
        channel.queueDeclare(queueName, true, false, false, null);
    }
}
