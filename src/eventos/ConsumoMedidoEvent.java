package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: consumo.medido
 * Produtor: Simulador do Bairro
 * Consumidor: BalanceCalculator (Serviço Operacional)
 */
public record ConsumoMedidoEvent(
        @JsonProperty("casa_id") String casaId,
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("valor_kw") double valorKw
) {
    public static final String ROUTING_KEY = "consumo.medido";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static ConsumoMedidoEvent fromJson(String json) {
        return EventMapper.fromJson(json, ConsumoMedidoEvent.class);
    }
}
