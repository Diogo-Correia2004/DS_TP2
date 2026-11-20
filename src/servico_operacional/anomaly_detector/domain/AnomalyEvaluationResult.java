package servico_operacional.anomaly_detector.domain;

/**
 * Representa o resultado da avaliação de anomalia de um telhado,
 * indicando se foi detetada uma anomalia e os valores usados na análise.
 *
 * Em conformidade com o documento ARCHITECTURE.md (seção anomaly_detector).
 */
public record AnomalyEvaluationResult(
        String telhadoId,
        String ruaId,
        String periodoId,
        double producaoTelhadoKw,
        double mediaVizinhosKw,
        int totalVizinhosComMedicao,
        boolean anomaliaDetetada,
        String motivo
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
                "Produção 40% ou mais abaixo da média dos vizinhos da mesma rua"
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
