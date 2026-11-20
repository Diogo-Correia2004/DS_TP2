package pt.ulisboa.bairrosolar.anomaly_detector.domain;

/**
 * Resultado detalhado da avaliação de um telhado no fecho de um período de 15 minutos.
 */
public record AnomalyEvaluationResult(
        String telhadoId,
        String ruaId,
        String periodoId,
        double producaoTelhadoKw,
        double mediaVizinhosKw,
        int totalVizinhosComMedicao,
        boolean anomaliaDetetada,
        String motivoDescarte // Ex: "Menos de 3 vizinhos", "Rua inteira baixou", "Produção normal", null se anomalia
) {
    public static AnomalyEvaluationResult anomalia(
            String telhadoId,
            String ruaId,
            String periodoId,
            double producaoTelhadoKw,
            double mediaVizinhosKw,
            int totalVizinhos
    ) {
        return new AnomalyEvaluationResult(
                telhadoId,
                ruaId,
                periodoId,
                producaoTelhadoKw,
                mediaVizinhosKw,
                totalVizinhos,
                true,
                null
        );
    }

    public static AnomalyEvaluationResult semAnomalia(
            String telhadoId,
            String ruaId,
            String periodoId,
            double producaoTelhadoKw,
            double mediaVizinhosKw,
            int totalVizinhos,
            String motivo
    ) {
        return new AnomalyEvaluationResult(
                telhadoId,
                ruaId,
                periodoId,
                producaoTelhadoKw,
                mediaVizinhosKw,
                totalVizinhos,
                false,
                motivo
        );
    }
}
