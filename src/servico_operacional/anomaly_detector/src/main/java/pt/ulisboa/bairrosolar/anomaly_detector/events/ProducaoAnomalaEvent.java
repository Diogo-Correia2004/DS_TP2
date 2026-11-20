package pt.ulisboa.bairrosolar.anomaly_detector.events;

import pt.ulisboa.bairrosolar.anomaly_detector.util.SimpleJson;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Evento: producao.anomala
 * Produtor: ProductionAnomalyDectector (Serviço Operacional)
 * Consumidor: Classificador de Anomalias (Serviço de Triagem)
 *
 * Payload:
 * {
 *   "telhado_id": "string",
 *   "rua_id": "string",
 *   "periodo_id": "string",
 *   "producao_telhado_kw": float,
 *   "media_vizinhos_kw": float
 * }
 */
public record ProducaoAnomalaEvent(
        String telhadoId,
        String ruaId,
        String periodoId,
        double producaoTelhadoKw,
        double mediaVizinhosKw
) {
    public ProducaoAnomalaEvent {
        Objects.requireNonNull(telhadoId, "telhadoId não pode ser nulo");
        Objects.requireNonNull(ruaId, "ruaId não pode ser nulo");
        Objects.requireNonNull(periodoId, "periodoId não pode ser nulo");
        // Arredondar para 2 casas decimais para clareza
        producaoTelhadoKw = Math.round(producaoTelhadoKw * 100.0) / 100.0;
        mediaVizinhosKw = Math.round(mediaVizinhosKw * 100.0) / 100.0;
    }

    public String toJson() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("telhado_id", telhadoId);
        map.put("rua_id", ruaId);
        map.put("periodo_id", periodoId);
        map.put("producao_telhado_kw", producaoTelhadoKw);
        map.put("media_vizinhos_kw", mediaVizinhosKw);
        return SimpleJson.toJson(map);
    }

    public static ProducaoAnomalaEvent fromJson(String json) {
        Map<String, Object> map = SimpleJson.parseJsonObject(json);
        String telhadoId = String.valueOf(map.getOrDefault("telhado_id", ""));
        String ruaId = String.valueOf(map.getOrDefault("rua_id", ""));
        String periodoId = String.valueOf(map.getOrDefault("periodo_id", ""));

        double prodKw = 0.0;
        Object prodObj = map.get("producao_telhado_kw");
        if (prodObj instanceof Number n) prodKw = n.doubleValue();
        else if (prodObj != null) prodKw = Double.parseDouble(prodObj.toString());

        double medKw = 0.0;
        Object medObj = map.get("media_vizinhos_kw");
        if (medObj instanceof Number n) medKw = n.doubleValue();
        else if (medObj != null) medKw = Double.parseDouble(medObj.toString());

        return new ProducaoAnomalaEvent(telhadoId, ruaId, periodoId, prodKw, medKw);
    }
}
