package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyEvaluationResult;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.AnomalyThresholdPolicy;
import pt.ulisboa.bairrosolar.anomaly_detector.domain.MedicaoProducao;

import java.util.ArrayList;
import java.util.List;

/**
 * Testes unitários focados estritamente na política de limiares (AnomalyThresholdPolicy).
 */
public class AnomalyThresholdPolicyTest {

    public static void main(String[] args) {
        System.out.println("--- Testes AnomalyThresholdPolicy ---");
        AnomalyThresholdPolicyTest t = new AnomalyThresholdPolicyTest();
        t.testExatamente40PorcentoAbaixo();
        t.test39PorcentoAbaixoNaoDeteta();
        t.testMaisDeQuatroVizinhosCalculaMediaCorreta();
        System.out.println("--- AnomalyThresholdPolicyTest OK ---");
    }

    private void assertTrue(boolean c, String m) {
        if (!c) throw new AssertionError(m);
    }

    public void testExatamente40PorcentoAbaixo() {
        AnomalyThresholdPolicy policy = new AnomalyThresholdPolicy();
        // Média vizinhos: 10.0. 40% abaixo é exatamente 6.0 kW.
        List<MedicaoProducao> vizinhos = List.of(
                MedicaoProducao.valida("e1", "t2", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e2", "t3", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e3", "t4", "rua1", "p1", 10.0)
        );

        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 6.0, vizinhos);
        assertTrue(res.anomaliaDetetada(), "Exatamente 40% abaixo (6.0 kW vs 10.0 kW) DEVE ser detetada como anomalia");
        System.out.println("[OK] testExatamente40PorcentoAbaixo");
    }

    public void test39PorcentoAbaixoNaoDeteta() {
        AnomalyThresholdPolicy policy = new AnomalyThresholdPolicy();
        // Média vizinhos: 10.0. 39% abaixo é 6.1 kW (ainda acima dos 40%).
        List<MedicaoProducao> vizinhos = List.of(
                MedicaoProducao.valida("e1", "t2", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e2", "t3", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e3", "t4", "rua1", "p1", 10.0)
        );

        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 6.1, vizinhos);
        assertTrue(!res.anomaliaDetetada(), "39% abaixo (6.1 kW vs 10.0 kW) NÃO deve ser detetada como anomalia");
        System.out.println("[OK] test39PorcentoAbaixoNaoDeteta");
    }

    public void testMaisDeQuatroVizinhosCalculaMediaCorreta() {
        AnomalyThresholdPolicy policy = new AnomalyThresholdPolicy();
        // 5 vizinhos: 10, 12, 8, 10, 10 -> Soma = 50 -> Média = 10.0
        List<MedicaoProducao> vizinhos = List.of(
                MedicaoProducao.valida("e1", "t2", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e2", "t3", "rua1", "p1", 12.0),
                MedicaoProducao.valida("e3", "t4", "rua1", "p1", 8.0),
                MedicaoProducao.valida("e4", "t5", "rua1", "p1", 10.0),
                MedicaoProducao.valida("e5", "t6", "rua1", "p1", 10.0)
        );

        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 3.0, vizinhos);
        assertTrue(res.anomaliaDetetada(), "3.0 kW com média de vizinhos 10.0 kW é anomalia");
        assertTrue(Math.abs(res.mediaVizinhosKw() - 10.0) < 1e-4, "Média calculada deve ser 10.0");
        System.out.println("[OK] testMaisDeQuatroVizinhosCalculaMediaCorreta");
    }
}
