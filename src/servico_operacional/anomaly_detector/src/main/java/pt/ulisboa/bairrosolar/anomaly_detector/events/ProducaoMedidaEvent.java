package pt.ulisboa.bairrosolar.anomaly_detector.events;

import pt.ulisboa.bairrosolar.anomaly_detector.util.SimpleJson;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento: producao.medida
 * Produtor: Simulador do Bairro
 * Consumidor: ProductionAnomalyDectector
 *
 * Payload:
 * {
 *   "telhado_id": "string",
 *   "rua_id": "string",
 *   "periodo_id": "string",
 *   "valor_kw": float
 * }
 */
public record ProducaoMedidaEvent(
        String eventoId,
        String telhadoId,
        String ruaId,
        String periodoId,
        double valorKw
) {
    public ProducaoMedidaEvent {
        Objects.requireNonNull(telhadoId, "telhadoId não pode ser nulo");
        Objects.requireNonNull(ruaId, "ruaId não pode ser nulo");
        Objects.requireNonNull(periodoId, "periodoId não pode ser nulo");
        if (eventoId == null || eventoId.isBlank()) {
            eventoId = "medicao_" + telhadoId + "_" + periodoId + "_" + UUID.randomUUID().toString().substring(0, 8);
        }
    }

    public static ProducaoMedidaEvent of(String telhadoId, String ruaId, String periodoId, double valorKw) {
        return new ProducaoMedidaEvent(null, telhadoId, ruaId, periodoId, valorKw);
    }

    public static ProducaoMedidaEvent fromJson(String json) {
        Map<String, Object> map = SimpleJson.parseJsonObject(json);
        String telhadoId = String.valueOf(map.getOrDefault("telhado_id", ""));
        String ruaId = String.valueOf(map.getOrDefault("rua_id", ""));
        String periodoId = String.valueOf(map.getOrDefault("periodo_id", ""));
        String eventoId = map.containsKey("evento_id") ? String.valueOf(map.get("evento_id")) : null;

        Object valorObj = map.get("valor_kw");
        double valorKw = 0.0;
        if (valorObj instanceof Number n) {
            valorKw = n.doubleValue();
        } else if (valorObj != null) {
            try {
                valorKw = Double.parseDouble(valorObj.toString());
            } catch (NumberFormatException ignored) {}
        }

        return new ProducaoMedidaEvent(eventoId, telhadoId, ruaId, periodoId, valorKw);
    }
}
