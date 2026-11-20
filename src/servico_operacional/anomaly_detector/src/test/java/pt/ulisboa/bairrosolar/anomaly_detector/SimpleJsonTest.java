package pt.ulisboa.bairrosolar.anomaly_detector;

import pt.ulisboa.bairrosolar.anomaly_detector.events.PeriodoEncerradoEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoAnomalaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.events.ProducaoMedidaEvent;
import pt.ulisboa.bairrosolar.anomaly_detector.util.SimpleJson;

import java.util.Map;

/**
 * Testes unitários para serialização e desserialização JSON dos eventos do Bairro Solar.
 */
public class SimpleJsonTest {

    public static void main(String[] args) {
        System.out.println("--- Testes SimpleJson ---");
        SimpleJsonTest t = new SimpleJsonTest();
        t.testProducaoMedidaJson();
        t.testPeriodoEncerradoJson();
        t.testProducaoAnomalaJson();
        System.out.println("--- SimpleJsonTest OK ---");
    }

    private void assertTrue(boolean c, String m) {
        if (!c) throw new AssertionError(m);
    }

    public void testProducaoMedidaJson() {
        String json = """
            {
              "telhado_id": "telhado_42",
              "rua_id": "rua_sol",
              "periodo_id": "p_20261120_1400",
              "valor_kw": 4.5
            }
            """;
        ProducaoMedidaEvent ev = ProducaoMedidaEvent.fromJson(json);
        assertTrue("telhado_42".equals(ev.telhadoId()), "telhadoId incorreto");
        assertTrue("rua_sol".equals(ev.ruaId()), "ruaId incorreto");
        assertTrue("p_20261120_1400".equals(ev.periodoId()), "periodoId incorreto");
        assertTrue(Math.abs(ev.valorKw() - 4.5) < 1e-4, "valorKw incorreto");
        System.out.println("[OK] testProducaoMedidaJson");
    }

    public void testPeriodoEncerradoJson() {
        String json = """
            {
              "periodo_id": "p_20261120_1400",
              "timestamp": "2026-11-20T14:15:00Z"
            }
            """;
        PeriodoEncerradoEvent ev = PeriodoEncerradoEvent.fromJson(json);
        assertTrue("p_20261120_1400".equals(ev.periodoId()), "periodoId incorreto");
        assertTrue("2026-11-20T14:15:00Z".equals(ev.timestamp()), "timestamp incorreto");
        System.out.println("[OK] testPeriodoEncerradoJson");
    }

    public void testProducaoAnomalaJson() {
        ProducaoAnomalaEvent anomalia = new ProducaoAnomalaEvent(
                "telhado_9",
                "rua_das_flores",
                "p_20261120_1400",
                1.5,
                9.8
        );
        String json = anomalia.toJson();
        ProducaoAnomalaEvent parsed = ProducaoAnomalaEvent.fromJson(json);

        assertTrue("telhado_9".equals(parsed.telhadoId()), "telhadoId incorreto");
        assertTrue("rua_das_flores".equals(parsed.ruaId()), "ruaId incorreto");
        assertTrue("p_20261120_1400".equals(parsed.periodoId()), "periodoId incorreto");
        assertTrue(Math.abs(parsed.producaoTelhadoKw() - 1.5) < 1e-4, "producaoTelhadoKw incorreto");
        assertTrue(Math.abs(parsed.mediaVizinhosKw() - 9.8) < 1e-4, "mediaVizinhosKw incorreto");
        System.out.println("[OK] testProducaoAnomalaJson");
    }
}
