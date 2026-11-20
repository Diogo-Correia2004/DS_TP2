package simulador_bairro.telhados;

import eventos.ProducaoMedidaEvent;
import eventos.RelatoRecebidoEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * Simula a produção solar dos telhados por rua e a submissão de relatos pelos moradores.
 */
public class RoofSimulator {

    public record RoofItem(String telhadoId, String ruaId, double valorKw, boolean duplicar, boolean atrasar) {}
    public record RelatoItem(String telhadoId, String casaId, String textoRelato, String timestamp) {}

    public List<ProducaoMedidaEvent> generateProducoes(String periodoId, List<RoofItem> roofs) {
        List<ProducaoMedidaEvent> events = new ArrayList<>();
        if (roofs == null) return events;

        for (RoofItem r : roofs) {
            events.add(new ProducaoMedidaEvent(r.telhadoId(), r.ruaId(), periodoId, r.valorKw()));
        }
        return events;
    }

    public List<RelatoRecebidoEvent> generateRelatos(List<RelatoItem> relatos) {
        List<RelatoRecebidoEvent> events = new ArrayList<>();
        if (relatos == null) return events;

        for (RelatoItem rel : relatos) {
            events.add(new RelatoRecebidoEvent(rel.telhadoId(), rel.casaId(), rel.textoRelato(), rel.timestamp()));
        }
        return events;
    }
}
