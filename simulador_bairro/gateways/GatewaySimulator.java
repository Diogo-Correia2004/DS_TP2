package simulador_bairro.gateways;

import eventos.ConsumoMedidoEvent;
import eventos.ProducaoMedidaEvent;
import simulador_bairro.casas.HouseSimulator.HouseItem;
import simulador_bairro.telhados.RoofSimulator.RoofItem;

import java.util.ArrayList;
import java.util.List;

/**
 * Simula a instabilidade da rede dos edifícios:
 * - Reenvia duplicados (mesmo sensor e período) para testar idempotência;
 * - Retém medições no DelayedMessageBuffer para serem enviadas com atraso.
 */
public class GatewaySimulator {

    private final DelayedMessageBuffer delayedBuffer;

    public record ProcessedBatch<T>(List<T> immediateToSend, List<T> duplicatesToSend) {}

    public GatewaySimulator(DelayedMessageBuffer delayedBuffer) {
        this.delayedBuffer = delayedBuffer;
    }

    public ProcessedBatch<ConsumoMedidoEvent> processConsumos(List<HouseItem> configs, String periodoId) {
        List<ConsumoMedidoEvent> immediate = new ArrayList<>();
        List<ConsumoMedidoEvent> duplicates = new ArrayList<>();

        for (HouseItem item : configs) {
            ConsumoMedidoEvent event = new ConsumoMedidoEvent(item.casaId(), periodoId, item.valorKw());

            if (item.atrasar()) {
                delayedBuffer.buffer(event);
            } else {
                immediate.add(event);
                if (item.duplicar()) {
                    duplicates.add(event);
                }
            }
        }
        return new ProcessedBatch<>(immediate, duplicates);
    }

    public ProcessedBatch<ProducaoMedidaEvent> processProducoes(List<RoofItem> configs, String periodoId) {
        List<ProducaoMedidaEvent> immediate = new ArrayList<>();
        List<ProducaoMedidaEvent> duplicates = new ArrayList<>();

        for (RoofItem item : configs) {
            ProducaoMedidaEvent event = new ProducaoMedidaEvent(item.telhadoId(), item.ruaId(), periodoId, item.valorKw());

            if (item.atrasar()) {
                delayedBuffer.buffer(event);
            } else {
                immediate.add(event);
                if (item.duplicar()) {
                    duplicates.add(event);
                }
            }
        }
        return new ProcessedBatch<>(immediate, duplicates);
    }

    public DelayedMessageBuffer getDelayedBuffer() {
        return delayedBuffer;
    }
}
