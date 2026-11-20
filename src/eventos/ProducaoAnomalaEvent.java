package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: producao.anomala
 * Produtor: ProductionAnomalyDectector (Serviço Operacional)
 * Consumidor: Classificador de Anomalias (Serviço de Triagem)
 */
public record ProducaoAnomalaEvent(
        @JsonProperty("telhado_id") String telhadoId,
        @JsonProperty("rua_id") String ruaId,
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("producao_telhado_kw") double producaoTelhadoKw,
        @JsonProperty("media_vizinhos_kw") double mediaVizinhosKw
) {
    public static final String ROUTING_KEY = "producao.anomala";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static ProducaoAnomalaEvent fromJson(String json) {
        return EventMapper.fromJson(json, ProducaoAnomalaEvent.class);
    }
}
