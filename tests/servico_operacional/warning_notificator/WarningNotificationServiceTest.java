package servico_operacional.warning_notificator;

import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import servico_operacional.warning_notificator.business.WarningNotificationService;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class WarningNotificationServiceTest {

    private List<String> logsCapturados;
    private WarningNotificationService service;

    @BeforeEach
    void setUp() {
        logsCapturados = new ArrayList<>();
        service = new WarningNotificationService(logsCapturados::add);
    }

    @Test
    void testProcessarExcedenteIniciadoEmiteAvisoCompleto() {
        ExcedenteIniciadoEvent evento = new ExcedenteIniciadoEvent("p_20261120_1400", 45.50, "2026-11-20T14:00:00Z");

        String msg = service.processarExcedenteIniciado(evento);

        assertNotNull(msg);
        assertTrue(msg.contains("[AVISO À COMUNIDADE] EXCEDENTE ENERGÉTICO INICIADO!"));
        assertTrue(msg.contains("p_20261120_1400"));
        assertTrue(msg.contains("45.50 kW") || msg.contains("45,50 kW"));
        assertTrue(msg.contains("2026-11-20T14:00:00Z"));

        assertEquals(1, logsCapturados.size());
        assertEquals(1, service.getHistoricoAvisos().size());
    }

    @Test
    void testProcessarExcedenteTerminadoEmiteAvisoDeFim() {
        ExcedenteTerminadoEvent evento = new ExcedenteTerminadoEvent("p_20261120_1415", "2026-11-20T14:15:00Z");

        String msg = service.processarExcedenteTerminado(evento);

        assertNotNull(msg);
        assertTrue(msg.contains("[AVISO À COMUNIDADE] EXCEDENTE ENERGÉTICO TERMINADO"));
        assertTrue(msg.contains("p_20261120_1415"));
        assertTrue(msg.contains("2026-11-20T14:15:00Z"));

        assertEquals(1, logsCapturados.size());
        assertEquals(1, service.getHistoricoAvisos().size());
    }

    @Test
    void testEnviarNotificacaoMembro() {
        String msg = service.enviarNotificacaoMembro("membro_10", "telhado_3", "Favor proceder à limpeza das folhas");

        assertNotNull(msg);
        assertTrue(msg.contains("membro_10"));
        assertTrue(msg.contains("telhado_3"));
        assertTrue(msg.contains("limpeza das folhas"));
        assertEquals(1, logsCapturados.size());
    }

    @Test
    void testEventosNulosSaoTratadosComSeguranca() {
        assertNull(service.processarExcedenteIniciado(null));
        assertNull(service.processarExcedenteTerminado(null));
        assertTrue(logsCapturados.isEmpty());
    }
}
