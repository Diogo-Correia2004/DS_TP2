package pt.ulisboa.bairrosolar.anomaly_detector.messaging;

import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

/**
 * Interface para publicação de eventos no sistema EDA do Bairro Solar.
 */
public interface EventPublisher {

    /**
     * Publica o evento producao.anomala no broker.
     *
     * @param event Evento com o payload da anomalia detetada
     * @return true se o envio foi confirmado com sucesso
     */
    boolean publicarProducaoAnomala(ProducaoAnomalaEvent event);
}
