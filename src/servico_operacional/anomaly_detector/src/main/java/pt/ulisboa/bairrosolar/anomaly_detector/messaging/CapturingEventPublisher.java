package pt.ulisboa.bairrosolar.anomaly_detector.messaging;

import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Publicador em memória para testes, simulações e ambientes sem broker ativo.
 * Guarda todos os eventos publicados para validação em asserções.
 */
public class CapturingEventPublisher implements EventPublisher {

    private final List<ProducaoAnomalaEvent> eventosPublicados = Collections.synchronizedList(new ArrayList<>());

    @Override
    public boolean publicarProducaoAnomala(ProducaoAnomalaEvent event) {
        eventosPublicados.add(event);
        return true;
    }

    public List<ProducaoAnomalaEvent> getEventosPublicados() {
        return new ArrayList<>(eventosPublicados);
    }

    public void clear() {
        eventosPublicados.clear();
    }
}
