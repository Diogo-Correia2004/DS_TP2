package simulador_bairro.casas;

import eventos.ConsumoMedidoEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Simula o consumo energético das casas da comunidade por período.
 */
public class HouseSimulator {

    public record HouseItem(String casaId, String ruaId, double valorKw, boolean duplicar, boolean atrasar) {}

    public List<ConsumoMedidoEvent> generateConsumos(String periodoId, List<HouseItem> houses) {
        List<ConsumoMedidoEvent> events = new ArrayList<>();
        if (houses == null) return events;

        for (HouseItem h : houses) {
            events.add(new ConsumoMedidoEvent(h.casaId(), periodoId, h.valorKw()));
        }
        return events;
    }
}
