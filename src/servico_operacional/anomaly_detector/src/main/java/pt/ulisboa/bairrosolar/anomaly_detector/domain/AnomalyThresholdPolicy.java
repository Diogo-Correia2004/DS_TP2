package pt.ulisboa.bairrosolar.anomaly_detector.domain;

import java.util.List;

/**
 * Regras estatísticas e limiares de negócio para deteção de anomalias sem IA,
 * conforme definido nas seções 3.1 do PDF e US4 do ARCHITECTURE.md:
 *
 * 1. "Ao receber periodo.encerrado, compara cada telhado com a média simples dos vizinhos com valor recebido
 *    (só se forem pelo menos 3)."
 * 2. "Se estiver 40% ou mais abaixo, publica producao.anomala."
 *    (ou seja: producao_telhado <= 0.60 * media_vizinhos)
 * 3. "Se a rua inteira baixar, não há anomalia."
 *    (ex: produção média da rua próxima de zero / período noturno ou quebra generalizada sem dispersão).
 */
public class AnomalyThresholdPolicy {

    /** Pelo menos 3 vizinhos com medições válidas da mesma rua */
    public static final int DEFAULT_MIN_NEIGHBORS = 3;

    /** 40% ou mais abaixo da média (<= 60% da média dos vizinhos) */
    public static final double DEFAULT_ANOMALY_PERCENTAGE_DROP = 0.40;

    /** Limiar abaixo do qual se considera que a rua inteira está inativa / noite (em kW) */
    public static final double DEFAULT_STREET_MIN_SIGNIFICANT_KW = 0.05;

    private final int minNeighbors;
    private final double dropPercentage;
    private final double streetMinSignificantKw;

    public AnomalyThresholdPolicy() {
        this(DEFAULT_MIN_NEIGHBORS, DEFAULT_ANOMALY_PERCENTAGE_DROP, DEFAULT_STREET_MIN_SIGNIFICANT_KW);
    }

    public AnomalyThresholdPolicy(int minNeighbors, double dropPercentage, double streetMinSignificantKw) {
        this.minNeighbors = minNeighbors;
        this.dropPercentage = dropPercentage;
        this.streetMinSignificantKw = streetMinSignificantKw;
    }

    public int getMinNeighbors() {
        return minNeighbors;
    }

    public double getDropPercentage() {
        return dropPercentage;
    }

    /**
     * Avalia um telhado individual perante as medições dos seus vizinhos na mesma rua.
     *
     * @param telhadoId Identificador do telhado em avaliação
     * @param ruaId Identificador da rua
     * @param periodoId Período sob análise
     * @param producaoTelhadoKw Valor de produção do telhado
     * @param vizinhosMedicoes Lista de medições válidas dos restantes telhados da mesma rua
     * @return AnomalyEvaluationResult indicando se foi detetada anomalia e a justificação
     */
    public AnomalyEvaluationResult avaliar(
            String telhadoId,
            String ruaId,
            String periodoId,
            double producaoTelhadoKw,
            List<MedicaoProducao> vizinhosMedicoes
    ) {
        int totalVizinhos = vizinhosMedicoes != null ? vizinhosMedicoes.size() : 0;

        // Regra 1: Verificar se existem pelo menos 3 vizinhos com medições válidas
        if (totalVizinhos < minNeighbors) {
            return AnomalyEvaluationResult.semAnomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    0.0,
                    totalVizinhos,
                    "Insuficiência de vizinhos com medição recebida (mínimo: " + minNeighbors + ", recebidos: " + totalVizinhos + ")"
            );
        }

        // Regra 2: Calcular a média simples dos vizinhos com valor recebido
        double somaVizinhos = 0.0;
        for (MedicaoProducao vizinho : vizinhosMedicoes) {
            somaVizinhos += vizinho.valorKw();
        }
        double mediaVizinhos = somaVizinhos / totalVizinhos;

        // Regra 3: Se a rua inteira baixar (ex: média insignificante / noite), não há anomalia
        if (mediaVizinhos <= streetMinSignificantKw && producaoTelhadoKw <= streetMinSignificantKw) {
            return AnomalyEvaluationResult.semAnomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    mediaVizinhos,
                    totalVizinhos,
                    "Rua inteira com quebra generalizada ou sem produção significativa (média vizinhos: "
                            + String.format("%.2f", mediaVizinhos) + " kW)"
            );
        }

        // Regra 4: Se estiver 40% ou mais abaixo (<= (1 - 0.40) * mediaVizinhos = 0.60 * mediaVizinhos)
        double limiteAnomalia = mediaVizinhos * (1.0 - dropPercentage);

        // Tolerância para arredondamentos em ponto flutuante
        if (producaoTelhadoKw <= limiteAnomalia + 1e-6) {
            return AnomalyEvaluationResult.anomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    mediaVizinhos,
                    totalVizinhos
            );
        } else {
            return AnomalyEvaluationResult.semAnomalia(
                    telhadoId,
                    ruaId,
                    periodoId,
                    producaoTelhadoKw,
                    mediaVizinhos,
                    totalVizinhos,
                    "Produção dentro do intervalo normal face aos vizinhos"
            );
        }
    }
}
