package simulador_bairro.gateways;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Guarda em memória leituras retidas pelos gateways para serem enviadas
 * deliberadamente após o evento periodo.encerrado.
 *
 * Utilizado para testar a Robustez face a falhas de rede móvel (medidor atrasado).
 */
public class DelayedMessageBuffer {

    private final List<Object> delayedEvents = Collections.synchronizedList(new ArrayList<>());

    public void buffer(Object event) {
        if (event != null) {
            delayedEvents.add(event);
        }
    }

    public List<Object> flush() {
        synchronized (delayedEvents) {
            List<Object> copy = new ArrayList<>(delayedEvents);
            delayedEvents.clear();
            return copy;
        }
    }

    public int size() {
        return delayedEvents.size();
    }
}
