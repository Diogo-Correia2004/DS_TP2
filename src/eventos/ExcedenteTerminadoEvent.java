package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: excedente.terminado
 * Produtor: BalanceCalculator (Serviço Operacional)
 * Consumidores:
 *   - WarningNotificator (fila independente)
 *   - PanelExcedent (fila independente)
 */
public record ExcedenteTerminadoEvent(
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("timestamp") String timestamp
) {
    public static final String ROUTING_KEY = "excedente.terminado";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static ExcedenteTerminadoEvent fromJson(String json) {
        return EventMapper.fromJson(json, ExcedenteTerminadoEvent.class);
    }
}
