package servico_operacional.balance_calculator.messaging;

import com.rabbitmq.client.AMQP;
import com.rabbitmq.client.Channel;
import com.rabbitmq.client.MessageProperties;
import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import eventos.SaldoCalculadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Publicador de eventos do BalanceCalculator no broker RabbitMQ.
 * Publica saldo.calculado, excedente.iniciado e excedente.terminado.
 */
public class BalancePublisher {

    private static final Logger logger = LoggerFactory.getLogger(BalancePublisher.class);

    private final Channel channel;
    private final String exchangeName;

    public BalancePublisher(Channel channel, String exchangeName) {
        this.channel = channel;
        this.exchangeName = exchangeName;
    }

    public void publishSaldoCalculado(SaldoCalculadoEvent event) throws IOException {
        publish(SaldoCalculadoEvent.ROUTING_KEY, event.toJson());
        logger.info("Publicado evento {}: período={}, saldo={} kW (produção={}, consumo={})",
                SaldoCalculadoEvent.ROUTING_KEY, event.periodoId(), event.saldoKw(), event.producaoTotalKw(), event.consumoTotalKw());
    }

    public void publishExcedenteIniciado(ExcedenteIniciadoEvent event) throws IOException {
        publish(ExcedenteIniciadoEvent.ROUTING_KEY, event.toJson());
        logger.info("Publicado evento {}: período={}, saldo={} kW",
                ExcedenteIniciadoEvent.ROUTING_KEY, event.periodoId(), event.saldoKw());
    }

    public void publishExcedenteTerminado(ExcedenteTerminadoEvent event) throws IOException {
        publish(ExcedenteTerminadoEvent.ROUTING_KEY, event.toJson());
        logger.info("Publicado evento {}: período={}",
                ExcedenteTerminadoEvent.ROUTING_KEY, event.periodoId());
    }

    private void publish(String routingKey, String jsonPayload) throws IOException {
        if (channel != null && channel.isOpen()) {
            AMQP.BasicProperties props = MessageProperties.PERSISTENT_TEXT_PLAIN.builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .build();
            channel.basicPublish(exchangeName, routingKey, props, jsonPayload.getBytes(StandardCharsets.UTF_8));
        } else {
            logger.warn("Canal RabbitMQ não disponível para publicação de {}", routingKey);
        }
    }
}
