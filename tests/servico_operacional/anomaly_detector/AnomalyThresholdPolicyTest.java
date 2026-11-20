package servico_operacional.anomaly_detector;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.anomaly_detector.domain.AnomalyEvaluationResult;
import servico_operacional.anomaly_detector.domain.AnomalyThresholdPolicy;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class AnomalyThresholdPolicyTest {

    private AnomalyThresholdPolicy policy;

    @BeforeEach
    void setUp() {
        policy = new AnomalyThresholdPolicy();
    }

    @Test
    void testAnomaliaComMaisDeTresVizinhosEQuedaSuperiorA40Porcento() {
        // 3 vizinhos com 10.0 kW cada -> média = 10.0 kW
        // Limiar de 40% abaixo: 6.0 kW (ou 60% da média)
        // Telhado com 2.0 kW -> 2.0 <= 6.0 -> Anomalia!
        List<Double> vizinhos = List.of(10.0, 10.0, 10.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 2.0, vizinhos);

        assertTrue(res.anomaliaDetetada(), "Deveria detetar anomalia com quebra de 80%");
        assertEquals("t1", res.telhadoId());
        assertEquals("rua1", res.ruaId());
        assertEquals(2.0, res.producaoTelhadoKw(), 1e-4);
        assertEquals(10.0, res.mediaVizinhosKw(), 1e-4);
        assertEquals(3, res.totalVizinhosComMedicao());
    }

    @Test
    void testExatamente40PorcentoAbaixoDetetaAnomalia() {
        // Média = 10.0 kW. 40% abaixo é exatamente 6.0 kW.
        List<Double> vizinhos = List.of(10.0, 10.0, 10.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 6.0, vizinhos);

        assertTrue(res.anomaliaDetetada(), "Exatamente 40% abaixo deve ser anomalia");
    }

    @Test
    void testQuedaInferiorA40PorcentoNaoDetetaAnomalia() {
        // Média = 10.0 kW. Telhado com 6.5 kW (queda de 35% < 40%)
        List<Double> vizinhos = List.of(10.0, 10.0, 10.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 6.5, vizinhos);

        assertFalse(res.anomaliaDetetada(), "Queda de 35% não deve ser anomalia");
    }

    @Test
    void testMenosDeTresVizinhosNaoDetetaAnomalia() {
        // Apenas 2 vizinhos com medições recebidas
        List<Double> vizinhos = List.of(10.0, 10.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 1.0, vizinhos);

        assertFalse(res.anomaliaDetetada(), "Com apenas 2 vizinhos não deve haver anomalia");
        assertTrue(res.motivo().contains("Insuficiência de vizinhos"));
    }

    @Test
    void testRuaInteiraBaixaNaoDetetaAnomalia() {
        // Noite ou quebra geral na rua: todos com valores nulos ou próximos de zero
        List<Double> vizinhos = List.of(0.0, 0.0, 0.0, 0.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 0.0, vizinhos);

        assertFalse(res.anomaliaDetetada(), "Quando a rua inteira está a zero, não há anomalia");
        assertTrue(res.motivo().contains("quebra generalizada"));
    }

    @Test
    void testCalculoCorretoComCincoVizinhos() {
        // Vizinhos: 10, 12, 8, 10, 10 -> Soma=50 -> Média=10.0
        List<Double> vizinhos = List.of(10.0, 12.0, 8.0, 10.0, 10.0);
        AnomalyEvaluationResult res = policy.avaliar("t1", "rua1", "p1", 5.0, vizinhos);

        assertTrue(res.anomaliaDetetada(), "5.0 kW vs média 10.0 kW (queda de 50%) é anomalia");
        assertEquals(10.0, res.mediaVizinhosKw(), 1e-4);
        assertEquals(5, res.totalVizinhosComMedicao());
    }
}
