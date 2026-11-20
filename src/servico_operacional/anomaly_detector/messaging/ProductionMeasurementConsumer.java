package servico_operacional.anomaly_detector.messaging;

import com.rabbitmq.client.*;
import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoAnomalaEvent;
import eventos.ProducaoMedidaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.anomaly_detector.business.AnomalyDetectionService;
import servico_operacional.anomaly_detector.domain.AnomalyThresholdPolicy;
import servico_operacional.anomaly_detector.persistence.AnomalyRepository;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.database.DatabaseManager;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;
import servico_operacional.infrastructure.messaging.RabbitMQConnection;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * Consumidor RabbitMQ do componente AnomalyDetector.
 *
 * Responsabilidades:
 * - Subscrever a fila durável 'fila.operacional.anomaly_detector';
 * - Escutar os eventos 'producao.medida' e 'periodo.encerrado';
 * - Invocar o AnomalyDetectionService para efetuar a validação e deteção de anomalias;
 * - Confirmar manualmente o processamento (ack manual) apenas após conclusão com sucesso;
 * - Publicar o evento 'producao.anomala' com confirmação (Publisher Confirms) e persistência.
 */
public class ProductionMeasurementConsumer implements AutoCloseable {

    private static final Logger logger = LoggerFactory.getLogger(ProductionMeasurementConsumer.class);

    private final RabbitMQConnection rabbitMQConnection;
    private final OperationalConfig config;
    private final AnomalyDetectionService detectionService;

    private Channel consumerChannel;
    private Channel publisherChannel;
    private volatile boolean running = false;

    public ProductionMeasurementConsumer(
            RabbitMQConnection rabbitMQConnection,
            OperationalConfig config,
            AnomalyDetectionService detectionService
    ) {
        this.rabbitMQConnection = rabbitMQConnection;
        this.config = config;
        this.detectionService = detectionService;
    }

    /**
     * Construtor auxiliar completo que instancia o serviço com o repositório e infraestrutura padrão.
     */
    public ProductionMeasurementConsumer(
            RabbitMQConnection rabbitMQConnection,
            OperationalConfig config,
            DatabaseManager databaseManager
    ) {
        this.rabbitMQConnection = rabbitMQConnection;
        this.config = config;

        AnomalyRepository repo = new AnomalyRepository(databaseManager);
        this.detectionService = new AnomalyDetectionService(
                repo,
                new AnomalyThresholdPolicy(),
                this::publicarProducaoAnomala
        );
    }

    /**
     * Inicia a escuta da fila no RabbitMQ com confirmação manual.
     */
    public synchronized void startConsuming() throws IOException {
        if (running) return;

        // 1. Canal do consumidor
        consumerChannel = rabbitMQConnection.createChannel();
        consumerChannel.basicQos(10); // Processa até 10 mensagens concorrentes

        // 2. Canal do publicador com Publisher Confirms
        publisherChannel = rabbitMQConnection.createChannel();
        publisherChannel.confirmSelect();

        // 3. Callback de entrega de mensagens
        DeliverCallback deliverCallback = (consumerTag, delivery) -> {
            String routingKey = delivery.getEnvelope().getRoutingKey();
            String message = new String(delivery.getBody(), StandardCharsets.UTF_8);
            String messageId = delivery.getProperties().getMessageId();

            try {
                handleDelivery(routingKey, message, messageId);
                // Ack explícito apenas após processamento e persistência concluídos
                consumerChannel.basicAck(delivery.getEnvelope().getDeliveryTag(), false);
            } catch (Exception e) {
                logger.error("Erro no processamento da mensagem [{}] (tag {}): {}",
                        routingKey, delivery.getEnvelope().getDeliveryTag(), e.getMessage(), e);
                // Reenvia para fila (requeue=true) perante erro transitório
                consumerChannel.basicNack(delivery.getEnvelope().getDeliveryTag(), false, true);
            }
        };

        consumerChannel.basicConsume(
                RabbitMQConfiguration.QUEUE_ANOMALY_DETECTOR,
                false, // ack manual obrigatório
                deliverCallback,
                consumerTag -> logger.warn("Consumo cancelado para tag {}", consumerTag)
        );

        this.running = true;
        logger.info("ProductionMeasurementConsumer iniciado com sucesso na fila '{}'.",
                RabbitMQConfiguration.QUEUE_ANOMALY_DETECTOR);
    }

    private void handleDelivery(String routingKey, String messageJson, String messageId) {
        if (RabbitMQConfiguration.RK_PRODUCAO_MEDIDA.equals(routingKey)) {
            ProducaoMedidaEvent event = ProducaoMedidaEvent.fromJson(messageJson);
            detectionService.processarMedicaoProducao(event, messageId);
        } else if (RabbitMQConfiguration.RK_PERIODO_ENCERRADO.equals(routingKey)) {
            PeriodoEncerradoEvent event = PeriodoEncerradoEvent.fromJson(messageJson);
            detectionService.processarPeriodoEncerrado(event, messageId);
        } else {
            logger.debug("Routing key não tratada pelo anomaly detector: {}", routingKey);
        }
    }

    /**
     * Publica o evento producao.anomala no RabbitMQ com Publisher Confirms e mensagem persistente.
     */
    public synchronized void publicarProducaoAnomala(ProducaoAnomalaEvent evento) {
        if (publisherChannel == null || !publisherChannel.isOpen()) {
            try {
                publisherChannel = rabbitMQConnection.createChannel();
                publisherChannel.confirmSelect();
            } catch (IOException e) {
                logger.error("Falha ao abrir canal de publicação: {}", e.getMessage());
                return;
            }
        }

        try {
            String json = evento.toJson();
            byte[] body = json.getBytes(StandardCharsets.UTF_8);

            AMQP.BasicProperties props = MessageProperties.PERSISTENT_TEXT_PLAIN.builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .build();

            publisherChannel.basicPublish(
                    config.exchangeName(),
                    ProducaoAnomalaEvent.ROUTING_KEY,
                    props,
                    body
            );

            // Aguarda confirmação do broker com timeout de 5 segundos
            publisherChannel.waitForConfirms(5000);
            logger.info("Evento 'producao.anomala' publicado com confirmação para o telhado {} (rua {}, período {})",
                    evento.telhadoId(), evento.ruaId(), evento.periodoId());
        } catch (IOException | TimeoutException | InterruptedException e) {
            logger.error("Erro ao publicar evento 'producao.anomala' no broker: {}", e.getMessage(), e);
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public AnomalyDetectionService getDetectionService() {
        return detectionService;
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
            if (publisherChannel != null && publisherChannel.isOpen()) {
                publisherChannel.close();
            }
            logger.info("ProductionMeasurementConsumer encerrado com sucesso.");
        } catch (Exception e) {
            logger.warn("Aviso ao encerrar canais do ProductionMeasurementConsumer: {}", e.getMessage());
        }
    }
}
