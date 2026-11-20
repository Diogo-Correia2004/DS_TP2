package servico_triagem.read_model.messaging;

import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DeliverCallback;
import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_triagem.infrastructure.config.TriageConfig;
import servico_triagem.infrastructure.database.DatabaseManager;
import servico_triagem.infrastructure.messaging.RabbitMQConfiguration;
import servico_triagem.infrastructure.messaging.RabbitMQConnection;
import servico_triagem.read_model.business.ReadModelService;
import servico_triagem.read_model.persistence.ReadModelRepository;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ da Vista de Leitura (CQRS) do Serviço de Triagem.
 *
 * Responsabilidades:
 * - Subscrever a fila durável 'fila.triagem.read_model';
 * - Escutar os eventos 'producao.medida' e 'relato.recebido';
 * - Encaminhar os eventos para o ReadModelService para alimentar a vista local;
 * - Confirmar manualmente o processamento (ack manual) de cada evento.
 */
public class ReadModelConsumer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(ReadModelConsumer.class);

    private final RabbitMQConnection rabbitMQConnection;
    @SuppressWarnings("unused")
    private final TriageConfig config;
    private final ReadModelService readModelService;

    private Channel consumerChannel;
    private volatile boolean running = false;

    public ReadModelConsumer(
            RabbitMQConnection rabbitMQConnection,
            TriageConfig config,
            ReadModelService readModelService
    ) {
        this.rabbitMQConnection = rabbitMQConnection;
        this.config = config;
        this.readModelService = readModelService;
    }

    public ReadModelConsumer(
            RabbitMQConnection rabbitMQConnection,
            TriageConfig config,
            DatabaseManager databaseManager
    ) {
        this.rabbitMQConnection = rabbitMQConnection;
        this.config = config;
        this.readModelService = new ReadModelService(new ReadModelRepository(databaseManager));
    }

    /**
     * Inicia a escuta da fila no RabbitMQ com confirmação manual.
     */
    public synchronized void startConsuming() throws IOException {
        if (running) return;

        consumerChannel = rabbitMQConnection.createChannel();
        consumerChannel.basicQos(20);

        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            String routingKey = delivery.getEnvelope().getRoutingKey();
            String messageJson = new String(delivery.getBody(), StandardCharsets.UTF_8);
            String messageId = delivery.getProperties().getMessageId();

            try {
                handleDelivery(routingKey, messageJson, messageId);
                // Ack manual após projeção bem-sucedida na vista CQRS
                consumerChannel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
            } catch (Exception e) {
                logger.error("Erro ao projetar evento [{}] na vista CQRS (tag {}): {}",
                        routingKey, delivery.getEnvelope().getDeliveryTag(), e.getMessage(), e);
                // Reenvia para fila perante falha temporária
                consumerChannel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, true);
            }
        };

        consumerChannel.basicConsume(
                RabbitMQConfiguration.QUEUE_READ_MODEL,
                false, // ack manual
                deliverCallback,
                consumerTag -> logger.warn("Consumo cancelado no ReadModel para tag {}", consumerTag)
        );

        this.running = true;
        logger.info("ReadModelConsumer iniciado com sucesso na fila '{}'.",
                RabbitMQConfiguration.QUEUE_READ_MODEL);
    }

    /**
     * Processa a mensagem de acordo com a routing key.
     */
    public void handleDelivery(String routingKey, String messageJson, String messageId) {
        if (RabbitMQConfiguration.RK_PRODUCAO_MEDIDA.equals(routingKey)) {
            ProducaoMedidaEvent event = ProducaoMedidaEvent.fromJson(messageJson);
            readModelService.processarProducaoMedida(event, messageId);
        } else if (RabbitMQConfiguration.RK_RELATO_RECEBIDO.equals(routingKey)) {
            RelatoRecebidoEvent event = RelatoRecebidoEvent.fromJson(messageJson);
            readModelService.processarRelatoRecebido(event, messageId);
        } else {
            logger.debug("Routing key não tratada pelo ReadModel: {}", routingKey);
        }
    }

    public ReadModelService getReadModelService() {
        return readModelService;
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
            logger.info("ReadModelConsumer encerrado com sucesso.");
        } catch (Exception e) {
            logger.warn("Aviso ao encerrar canal do ReadModelConsumer: {}", e.getMessage());
        }
    }
}
