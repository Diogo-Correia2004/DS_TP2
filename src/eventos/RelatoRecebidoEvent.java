package eventos;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Evento: relato.recebido
 * Produtor: Simulador do Bairro (Aplicação dos Membros)
 * Consumidor: Vista de Leitura CQRS (Serviço de Triagem)
 */
public record RelatoRecebidoEvent(
        @JsonProperty("telhado_id") String telhadoId,
        @JsonProperty("casa_id") String casaId,
        @JsonProperty("texto_relato") String textoRelato,
        @JsonProperty("timestamp") String timestamp
) {
    public static final String ROUTING_KEY = "relato.recebido";

    public String toJson() {
        return EventMapper.toJson(this);
    }

    public static RelatoRecebidoEvent fromJson(String json) {
        return EventMapper.fromJson(json, RelatoRecebidoEvent.class);
    }
}
