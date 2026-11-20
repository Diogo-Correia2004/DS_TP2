package pt.ulisboa.bairrosolar.anomaly_detector.events;

import pt.ulisboa.bairrosolar.anomaly_detector.util.SimpleJson;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Evento: periodo.encerrado
 * Produtor: Simulador do Bairro
 * Consumidor: ProductionAnomalyDectector
 *
 * Payload:
 * {
 *   "periodo_id": "string",
 *   "timestamp": "string"
 * }
 */
public record PeriodoEncerradoEvent(
        String eventoId,
        String periodoId,
        String timestamp
) {
    public PeriodoEncerradoEvent {
        Objects.requireNonNull(periodoId, "periodoId não pode ser nulo");
        if (timestamp == null || timestamp.isBlank()) {
            timestamp = Instant.now().toString();
        }
        if (eventoId == null || eventoId.isBlank()) {
            eventoId = "periodo_encerrado_" + periodoId + "_" + UUID.randomUUID().toString().substring(0, 8);
        }
    }

    public static PeriodoEncerradoEvent of(String periodoId) {
        return new PeriodoEncerradoEvent(null, periodoId, Instant.now().toString());
    }

    public static PeriodoEncerradoEvent of(String periodoId, String timestamp) {
        return new PeriodoEncerradoEvent(null, periodoId, timestamp);
    }

    public static PeriodoEncerradoEvent fromJson(String json) {
        Map<String, Object> map = SimpleJson.parseJsonObject(json);
        String periodoId = String.valueOf(map.getOrDefault("periodo_id", ""));
        String timestamp = String.valueOf(map.getOrDefault("timestamp", Instant.now().toString()));
        String eventoId = map.containsKey("evento_id") ? String.valueOf(map.get("evento_id")) : null;

        return new PeriodoEncerradoEvent(eventoId, periodoId, timestamp);
    }
}
