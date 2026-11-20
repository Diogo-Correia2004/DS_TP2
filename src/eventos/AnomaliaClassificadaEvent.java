package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: anomalia.classificada
 * Produtor: Classificador de Anomalias (Serviço de Triagem)
 * Consumidor: ActionDispatcher (Serviço Operacional)
 * 
 * Causas válidas: "sombra" | "sujidade" | "avaria"
 */
public record AnomaliaClassificadaEvent(
        @JsonProperty("telhado_id") String telhadoId,
        @JsonProperty("periodo_id") String periodoId,
        @JsonProperty("causa") String causa,
        @JsonProperty("justificacao") String justificacao
) {
    public static final String ROUTING_KEY = "anomalia.classificada";

    public static final String CAUSA_SOMBRA = "sombra";
    public static final String CAUSA_SUJIDADE = "sujidade";
    public static final String CAUSA_AVARIA = "avaria";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static AnomaliaClassificadaEvent fromJson(String json) {
        return EventMapper.fromJson(json, AnomaliaClassificadaEvent.class);
    }
}
