package pt.ulisboa.bairrosolar.anomaly_detector.persistence;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Repositório em memória para execução rápida de testes e cenários sem arquivo SQLite externo.
 * Garante as mesmas regras de integridade, idempotência e desduplicação.
 */
public class InMemoryAnomalyDetectorRepository implements AnomalyDetectorRepository {

    private final Set<String> eventosProcessados = ConcurrentHashMap.newKeySet();
    private final Map<String, String> periodosEstado = new ConcurrentHashMap<>();
    private final Map<String, String> periodosFechadoEm = new ConcurrentHashMap<>();

    // Chave única: telhado_id + "_" + periodo_id + "_" + atrasada
    private final Map<String, MedicaoProducao> medicoes = new ConcurrentHashMap<>();

    // Chave única: telhado_id + "_" + periodo_id
    private final Map<String, ProducaoAnomalaEvent> anomalias = new ConcurrentHashMap<>();

    @Override
    public void initSchema() {
        // Sem necessidade de DDL em memória
    }

    @Override
    public boolean isEventoProcessado(String eventoId) {
        if (eventoId == null || eventoId.isBlank()) return false;
        return eventosProcessados.contains(eventoId);
    }

    @Override
    public void marcarEventoProcessado(String eventoId, String tipoEvento) {
        if (eventoId != null && !eventoId.isBlank()) {
            eventosProcessados.add(eventoId);
        }
    }

    @Override
    public boolean isPeriodoFechado(String periodoId) {
        return "FECHADO".equalsIgnoreCase(periodosEstado.get(periodoId));
    }

    @Override
    public void fecharPeriodo(String periodoId, String timestamp) {
        periodosEstado.put(periodoId, "FECHADO");
        periodosFechadoEm.put(periodoId, timestamp);
    }

    @Override
    public synchronized boolean salvarMedicao(MedicaoProducao medicao) {
        String uniqueKey = medicao.telhadoId() + "_" + medicao.periodoId() + "_" + (medicao.atrasada() ? "1" : "0");
        if (medicoes.containsKey(uniqueKey)) {
            // Duplicado ignorado (idempotente)
            return false;
        }
        medicoes.put(uniqueKey, medicao);
        return true;
    }

    @Override
    public Map<String, List<MedicaoProducao>> getMedicoesValidasPorRua(String periodoId) {
        Map<String, List<MedicaoProducao>> result = new LinkedHashMap<>();
        for (MedicaoProducao m : medicoes.values()) {
            if (m.periodoId().equals(periodoId) && !m.atrasada()) {
                result.computeIfAbsent(m.ruaId(), k -> new ArrayList<>()).add(m);
            }
        }
        return result;
    }

    @Override
    public void salvarAnomalia(ProducaoAnomalaEvent anomalia) {
        String key = anomalia.telhadoId() + "_" + anomalia.periodoId();
        anomalias.putIfAbsent(key, anomalia);
    }

    @Override
    public List<ProducaoAnomalaEvent> getAnomaliasPorPeriodo(String periodoId) {
        List<ProducaoAnomalaEvent> list = new ArrayList<>();
        for (ProducaoAnomalaEvent a : anomalias.values()) {
            if (a.periodoId().equals(periodoId)) {
                list.add(a);
            }
        }
        return list;
    }

    public void clear() {
        eventosProcessados.clear();
        periodosEstado.clear();
        periodosFechadoEm.clear();
        medicoes.clear();
        anomalias.clear();
    }
}
