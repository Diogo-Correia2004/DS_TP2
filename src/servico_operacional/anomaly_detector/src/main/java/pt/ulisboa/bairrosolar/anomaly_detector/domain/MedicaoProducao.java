package pt.ulisboa.bairrosolar.anomaly_detector.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * Entidade que representa uma medição de produção registada na base de dados do Serviço Operacional.
 * Correspondente à tabela medicoes_producao.
 */
public record MedicaoProducao(
        String eventoId,
        String telhadoId,
        String ruaId,
        String periodoId,
        double valorKw,
        boolean atrasada,
        String recebidaEm
) {
    public MedicaoProducao {
        Objects.requireNonNull(telhadoId, "telhadoId não pode ser nulo");
        Objects.requireNonNull(ruaId, "ruaId não pode ser nulo");
        Objects.requireNonNull(periodoId, "periodoId não pode ser nulo");
        if (recebidaEm == null || recebidaEm.isBlank()) {
            recebidaEm = Instant.now().toString();
        }
        if (eventoId == null || eventoId.isBlank()) {
            eventoId = "med_" + telhadoId + "_" + periodoId + "_" + (atrasada ? "late" : "ontime");
        }
    }

    public static MedicaoProducao valida(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw) {
        return new MedicaoProducao(eventoId, telhadoId, ruaId, periodoId, valorKw, false, Instant.now().toString());
    }

    public static MedicaoProducao atrasada(String eventoId, String telhadoId, String ruaId, String periodoId, double valorKw) {
        return new MedicaoProducao(eventoId, telhadoId, ruaId, periodoId, valorKw, true, Instant.now().toString());
    }
}
