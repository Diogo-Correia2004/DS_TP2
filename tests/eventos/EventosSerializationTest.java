package eventos;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

public class EventosSerializationTest {

    @Test
    void testConsumoMedidoEvent() {
        ConsumoMedidoEvent event = new ConsumoMedidoEvent("casa_12", "p_01", 1.85);
        String json = event.toJson();
        assertTrue(json.contains("\"casa_id\":\"casa_12\""));
        assertTrue(json.contains("\"valor_kw\":1.85"));

        ConsumoMedidoEvent deserialized = ConsumoMedidoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testProducaoMedidaEvent() {
        ProducaoMedidaEvent event = new ProducaoMedidaEvent("telhado_3", "rua_alegria", "p_01", 3.4);
        String json = event.toJson();
        assertTrue(json.contains("\"telhado_id\":\"telhado_3\""));
        assertTrue(json.contains("\"rua_id\":\"rua_alegria\""));

        ProducaoMedidaEvent deserialized = ProducaoMedidaEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testRelatoRecebidoEvent() {
        RelatoRecebidoEvent event = new RelatoRecebidoEvent("telhado_3", "casa_12", "Muita poeira e folhas secas", "2026-11-20T10:15:00Z");
        String json = event.toJson();
        assertTrue(json.contains("\"texto_relato\":\"Muita poeira e folhas secas\""));

        RelatoRecebidoEvent deserialized = RelatoRecebidoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testPeriodoEncerradoEvent() {
        PeriodoEncerradoEvent event = new PeriodoEncerradoEvent("p_01", "2026-11-20T10:15:00Z");
        String json = event.toJson();
        assertTrue(json.contains("\"periodo_id\":\"p_01\""));

        PeriodoEncerradoEvent deserialized = PeriodoEncerradoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testSaldoCalculadoEvent() {
        SaldoCalculadoEvent event = new SaldoCalculadoEvent("p_01", 150.0, 120.0, 30.0);
        String json = event.toJson();
        assertTrue(json.contains("\"saldo_kw\":30.0"));

        SaldoCalculadoEvent deserialized = SaldoCalculadoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testExcedenteIniciadoEvent() {
        ExcedenteIniciadoEvent event = new ExcedenteIniciadoEvent("p_01", 30.0, "2026-11-20T10:15:00Z");
        String json = event.toJson();
        assertTrue(json.contains("\"saldo_kw\":30.0"));

        ExcedenteIniciadoEvent deserialized = ExcedenteIniciadoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testExcedenteTerminadoEvent() {
        ExcedenteTerminadoEvent event = new ExcedenteTerminadoEvent("p_02", "2026-11-20T10:30:00Z");
        String json = event.toJson();
        assertTrue(json.contains("\"periodo_id\":\"p_02\""));

        ExcedenteTerminadoEvent deserialized = ExcedenteTerminadoEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testProducaoAnomalaEvent() {
        ProducaoAnomalaEvent event = new ProducaoAnomalaEvent("telhado_5", "rua_sol", "p_01", 1.2, 3.5);
        String json = event.toJson();
        assertTrue(json.contains("\"producao_telhado_kw\":1.2"));
        assertTrue(json.contains("\"media_vizinhos_kw\":3.5"));

        ProducaoAnomalaEvent deserialized = ProducaoAnomalaEvent.fromJson(json);
        assertEquals(event, deserialized);
    }

    @Test
    void testAnomaliaClassificadaEvent() {
        AnomaliaClassificadaEvent event = new AnomaliaClassificadaEvent("telhado_5", "p_01", AnomaliaClassificadaEvent.CAUSA_SUJIDADE, "Relato aponta folhas caídas");
        String json = event.toJson();
        assertTrue(json.contains("\"causa\":\"sujidade\""));

        AnomaliaClassificadaEvent deserialized = AnomaliaClassificadaEvent.fromJson(json);
        assertEquals(event, deserialized);
    }
}
