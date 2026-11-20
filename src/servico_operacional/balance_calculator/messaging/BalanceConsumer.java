package servico_operacional.balance_calculator.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.DefaultConsumer;
import com.rabbitmq.client.Envelope;
import eventos.ConsumoMedidoEvent;
import eventos.PeriodoEncerradoEvent;
import eventos.ProducaoMedidaEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import servico_operacional.balance_calculator.business.BalanceCalculatorService;
import servico_operacional.infrastructure.messaging.RabbitMQConfiguration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Consumidor RabbitMQ para o BalanceCalculator.
 * Subscreve consumo.medido, producao.medida e periodo.encerrado com confirmação manual (ack).
 */
public class BalanceConsumer extends DefaultConsumer {

    private static final Logger logger = LoggerFactory.getLogger(BalanceConsumer.class);

    private final BalanceCalculatorService service;

    public BalanceConsumer(Channel channel, BalanceCalculatorService service) {
        super(channel);
        this.service = service;
    }

    public void startConsuming() throws IOException {
        // Confirmação manual obrigatória: autoAck = false
        getChannel().basicConsume(RabbitMQConfiguration.QUEUE_BALANCE_CALCULATOR, false, this);
        logger.info("BalanceConsumer iniciado na fila {}", RabbitMQConfiguration.QUEUE_BALANCE_CALCULATOR);
    }

    @Override
    public void handleDelivery(String consumerTag, Envelope envelope, AMQP.BasicProperties properties, byte[] body) throws IOException {
        String routingKey = envelope.getRoutingKey();
        String json = new String(body, StandardCharsets.UTF_8);
        String messageId = properties != null ? properties.getMessageId() : null;
        long deliveryTag = envelope.getDeliveryTag();

        try {
            switch (routingKey) {
                case ConsumoMedidoEvent.ROUTING_KEY -> {
                    ConsumoMedidoEvent event = ConsumoMedidoEvent.fromJson(json);
                    service.processConsumo(event, messageId);
                }
                case ProducaoMedidaEvent.ROUTING_KEY -> {
                    ProducaoMedidaEvent event = ProducaoMedidaEvent.fromJson(json);
                    service.processProducao(event, messageId);
                }
                case PeriodoEncerradoEvent.ROUTING_KEY -> {
                    PeriodoEncerradoEvent event = PeriodoEncerradoEvent.fromJson(json);
                    service.processPeriodoEncerrado(event, messageId);
                }
                default -> logger.warn("Mensagem com routing key não reconhecida descartada: {}", routingKey);
            }

            // Confirmação manual após persistência bem sucedida
            getChannel().basicAck(deliveryTag, false);
        } catch (Exception e) {
            logger.error("Erro ao processar mensagem ({}) [deliveryTag={}]: {}", routingKey, deliveryTag, e.getMessage(), e);
            // Requeue = true para permitir nova tentativa
            getChannel().basicNack(deliveryTag, false, true);
        }
    }
}
