package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: saldo.calculado
 * Produtor: BalanceCalculator (Serviço Operacional)
 * Consumidores: Registos / Logs do sistema
 */
public record SaldoCalculadoEvent(
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("producao_total_kw") double producaoTotalKw,
        @JsonProperty("consumo_total_kw") double consumoTotalKw,
        @JsonProperty("saldo_kw") double saldoKw
) {
    public static final String ROUTING_KEY = "saldo.calculado";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static SaldoCalculadoEvent fromJson(String json) {
        return EventMapper.fromJson(json, SaldoCalculadoEvent.class);
    }
}
