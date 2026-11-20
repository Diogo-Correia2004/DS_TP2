package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: producao.medida
 * Produtor: Simulador do Bairro
 * Consumidores:
 *   - BalanceCalculator (Serviço Operacional)
 *   - ProductionAnomalyDectector (Serviço Operacional)
 *   - Vista de Leitura CQRS (Serviço de Triagem)
 */
public record ProducaoMedidaEvent(
        @JsonProperty("telhado_id") String telhadoId,
        @JsonProperty("rua_id") String ruaId,
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("valor_kw") double valorKw
) {
    public static final String ROUTING_KEY = "producao.medida";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static ProducaoMedidaEvent fromJson(String json) {
        return EventMapper.fromJson(json, ProducaoMedidaEvent.class);
    }
}
