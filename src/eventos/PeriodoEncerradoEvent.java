package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: periodo.encerrado
 * Produtor: Simulador do Bairro
 * Consumidores:
 *   - BalanceCalculator (Serviço Operacional)
 *   - ProductionAnomalyDectector (Serviço Operacional)
 */
public record PeriodoEncerradoEvent(
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("timestamp") String timestamp
) {
    public static final String ROUTING_KEY = "periodo.encerrado";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static PeriodoEncerradoEvent fromJson(String json) {
        return EventMapper.fromJson(json, PeriodoEncerradoEvent.class);
    }
}
