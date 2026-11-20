package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: excedente.iniciado
 * Produtor: BalanceCalculator (Serviço Operacional)
 * Consumidores:
 *   - WarningNotificator (fila independente)
 *   - PanelExcedent (fila independente)
 */
public record ExcedenteIniciadoEvent(
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("saldo_kw") double saldoKw,
        @JsonProperty("timestamp") String timestamp
) {
    public static final String ROUTING_KEY = "excedente.iniciado";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static ExcedenteIniciadoEvent fromJson(String json) {
        return EventMapper.fromJson(json, ExcedenteIniciadoEvent.class);
    }
}
