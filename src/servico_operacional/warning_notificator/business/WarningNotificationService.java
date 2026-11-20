package servico_operacional.warning_notificator.business;

import eventos.ExcedenteIniciadoEvent;
import eventos.ExcedenteTerminadoEvent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

/**
 * Serviço responsável por determinar e executar os avisos a enviar aos membros
 * quando o estado de excedente energético muda na comunidade, conforme especificado
 * no ARCHITECTURE.md (seção 1.4) e no enunciado do trabalho (Requisito 2 e Critério F2).
 *
 * Apresenta avisos através de mensagens na consola e regista-os em log de auditoria.
 */
public class WarningNotificationService {

    private static final Logger logger = LoggerFactory.getLogger(WarningNotificationService.class);

    private final Consumer<String> consoleOutput;
    private final List<String> historicoAvisos = Collections.synchronizedList(new ArrayList<>());

    public WarningNotificationService() {
        this(System.out::println);
    }

    public WarningNotificationService(Consumer<String> consoleOutput) {
        this.consoleOutput = (consoleOutput != null) ? consoleOutput : System.out::println;
    }

    /**
     * Processa o evento de início de excedente energético (excedente.iniciado).
     * Informa os membros através de mensagem clara na consola.
     *
     * @param event Dados do excedente iniciado
     * @return Mensagem de aviso gerada
     */
    public synchronized String processarExcedenteIniciado(ExcedenteIniciadoEvent event) {
        if (event == null) return null;

        String mensagem = String.format(
                "========================================================================\n" +
                "[AVISO À COMUNIDADE] EXCEDENTE ENERGÉTICO INICIADO!\n" +
                "  Período: %s\n" +
                "  Saldo Excedente Disponível: %.2f kW\n" +
                "  Horário: %s\n" +
                "  Mensagem: A comunidade dispõe agora de energia solar excedente para consumo.\n" +
                "========================================================================",
                event.periodoId(),
                event.saldoKw(),
                event.timestamp()
        );

        consoleOutput.accept(mensagem);
        logger.info("Aviso de início de excedente emitido à comunidade para período {} (saldo: {} kW)",
                event.periodoId(), event.saldoKw());

        historicoAvisos.add(mensagem);
        return mensagem;
    }

    /**
     * Processa o evento de encerramento de excedente energético (excedente.terminado).
     * Informa os membros que a comunidade deixou de apresentar saldo positivo.
     *
     * @param event Dados do excedente terminado
     * @return Mensagem de aviso gerada
     */
    public synchronized String processarExcedenteTerminado(ExcedenteTerminadoEvent event) {
        if (event == null) return null;

        String mensagem = String.format(
                "========================================================================\n" +
                "[AVISO À COMUNIDADE] EXCEDENTE ENERGÉTICO TERMINADO\n" +
                "  Período: %s\n" +
                "  Horário: %s\n" +
                "  Mensagem: A comunidade deixou de apresentar saldo positivo de energia solar.\n" +
                "========================================================================",
                event.periodoId(),
                event.timestamp()
        );

        consoleOutput.accept(mensagem);
        logger.info("Aviso de término de excedente emitido à comunidade para período {}", event.periodoId());

        historicoAvisos.add(mensagem);
        return mensagem;
    }

    /**
     * Apresenta uma notificação operacional a um membro (ex.: solicitação de limpeza de painel).
     */
    public synchronized String enviarNotificacaoMembro(String membroId, String telhadoId, String motivo) {
        String mensagem = String.format(
                "[NOTIFICAÇÃO OPERACIONAL] Membro: %s | Telhado: %s | Mensagem: %s",
                membroId, telhadoId, motivo
        );
        consoleOutput.accept(mensagem);
        logger.info("Notificação ao membro {} emitida: {}", membroId, motivo);
        historicoAvisos.add(mensagem);
        return mensagem;
    }

    public List<String> getHistoricoAvisos() {
        return new ArrayList<>(historicoAvisos);
    }

    public void limparHistorico() {
        historicoAvisos.clear();
    }
}
