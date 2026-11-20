package servico_operacional.infrastructure.messaging;

import com.rabbitmq.client.BuiltinExchangeType;
import com.rabbitmq.client.Channel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.infrastructure.config.OperationalConfig;

import java.io.IOException;

/**
 * Configura as exchanges, filas duráveis e bindings no RabbitMQ para o Serviço Operacional.
 */
public class RabbitMQConfiguration {

    private static final Logger logger = LoggerFactory.getLogger(RabbitMQConfiguration.class);

    // Filas dedicadas do Serviço Operacional
    public static final String QUEUE_BALANCE_CALCULATOR = "fila.operacional.balance_calculator";
    public static final String QUEUE_ANOMALY_DETECTOR = "fila.operacional.anomaly_detector";
    public static final String QUEUE_ACTION_DISPATCHER = "fila.operacional.action_dispatcher";
    public static final String QUEUE_WARNING_NOTIFICATOR = "fila.operacional.warning_notificator";
    public static final String QUEUE_PANEL_EXCEDENT = "fila.operacional.panel_excedent";

    // Routing keys dos eventos subscritos pelo Serviço Operacional
    public static final String RK_CONSUMO_MEDIDO = "consumo.medido";
    public static final String RK_PRODUCAO_MEDIDA = "producao.medida";
    public static final String RK_PERIODO_ENCERRADO = "periodo.encerrado";
    public static final String RK_ANOMALIA_CLASSIFICADA = "anomalia.classificada";
    public static final String RK_EXCEDENTE_INICIADO = "excedente.iniciado";
    public static final String RK_EXCEDENTE_TERMINADO = "excedente.terminado";

    private final OperationalConfig config;

    public RabbitMQConfiguration(OperationalConfig config) {
        this.config = config;
    }

    public void setupQueuesAndBindings(Channel channel) throws IOException {
        String exchange = config.exchangeName();

        // 1. Declarar Exchange principal como Topic e Durável
        channel.exchangeDeclare(exchange, BuiltinExchangeType.TOPIC, true);
        logger.info("Exchange declarada: {} (tipo topic)", exchange);

        // 2. Fila BalanceCalculator (consumo.medido, producao.medida, periodo.encerrado)
        declareDurableQueue(channel, QUEUE_BALANCE_CALCULATOR);
        channel.queueBind(QUEUE_BALANCE_CALCULATOR, exchange, RK_CONSUMO_MEDIDO);
        channel.queueBind(QUEUE_BALANCE_CALCULATOR, exchange, RK_PRODUCAO_MEDIDA);
        channel.queueBind(QUEUE_BALANCE_CALCULATOR, exchange, RK_PERIODO_ENCERRADO);

        // 3. Fila ProductionAnomalyDetector (producao.medida, periodo.encerrado)
        declareDurableQueue(channel, QUEUE_ANOMALY_DETECTOR);
        channel.queueBind(QUEUE_ANOMALY_DETECTOR, exchange, RK_PRODUCAO_MEDIDA);
        channel.queueBind(QUEUE_ANOMALY_DETECTOR, exchange, RK_PERIODO_ENCERRADO);

        // 4. Fila ActionDispatcher (anomalia.classificada)
        declareDurableQueue(channel, QUEUE_ACTION_DISPATCHER);
        channel.queueBind(QUEUE_ACTION_DISPATCHER, exchange, RK_ANOMALIA_CLASSIFICADA);

        // 5. Fila WarningNotificator (fila independente para excedente.iniciado e excedente.terminado)
        declareDurableQueue(channel, QUEUE_WARNING_NOTIFICATOR);
        channel.queueBind(QUEUE_WARNING_NOTIFICATOR, exchange, RK_EXCEDENTE_INICIADO);
        channel.queueBind(QUEUE_WARNING_NOTIFICATOR, exchange, RK_EXCEDENTE_TERMINADO);

        // 6. Fila PanelExcedent (fila independente para excedente.iniciado e excedente.terminado)
        declareDurableQueue(channel, QUEUE_PANEL_EXCEDENT);
        channel.queueBind(QUEUE_PANEL_EXCEDENT, exchange, RK_EXCEDENTE_INICIADO);
        channel.queueBind(QUEUE_PANEL_EXCEDENT, exchange, RK_EXCEDENTE_TERMINADO);

        logger.info("Todas as filas e bindings do Serviço Operacional configuradas com sucesso.");
    }

    private void declareDurableQueue(Channel channel, String queueName) throws IOException {
        // durable = true, exclusive = false, autoDelete = false
        channel.queueDeclare(queueName, true, false, false, null);
    }
}
