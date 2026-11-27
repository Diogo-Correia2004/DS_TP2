package app;

import eventos.RelatoRecebidoEvent;
import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.database.DatabaseManager;
import servico_triagem.infrastructure.config.TriageConfig;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;

/**
 * Command Line Interface (CLI) unificada para a comunidade energética Bairro Solar.
 * Permite selecionar entre dois perfis:
 *  - 1. Membro da Comunidade (Cliente): autenticação, registo, consulta de excedente,
 *       notificações do telhado e submissão de relatos operacionais (US3).
 *  - 2. Gestor / Auditor do Sistema: visualização e auditoria das decisões de IA (US8),
 *       inspeção de isolamento contra Prompt Injection, consulta de relatos na vista CQRS
 *       e acompanhamento de avarias sem efetuar alterações operacionais.
 */
public class BairroSolarCli {

    public record MembroSessao(
            String casaId,
            String telhadoId,
            String ruaId,
            String nomeMembro,
            String contacto
    ) {}

    public record CasaInfo(
            String casaId,
            String ruaId,
            String telhadoId,
            String descricao
    ) {}

    // Catálogo base de habitações da comunidade Bairro Solar
    private static final List<CasaInfo> CATALOGO_CASAS = List.of(
            new CasaInfo("casa_101", "rua_do_sol", "telhado_1", "Apartamento 1º Esq (Edifício Sol A)"),
            new CasaInfo("casa_102", "rua_do_sol", "telhado_1", "Apartamento 1º Dto (Edifício Sol A)"),
            new CasaInfo("casa_103", "rua_do_sol", "telhado_2", "Apartamento 2º Esq (Edifício Sol B)"),
            new CasaInfo("casa_104", "rua_do_sol", "telhado_2", "Apartamento 2º Dto (Edifício Sol B)"),
            new CasaInfo("casa_105", "rua_do_sol", "telhado_3", "Moradia Solar 1"),
            new CasaInfo("casa_106", "rua_do_sol", "telhado_3", "Moradia Solar 2"),
            new CasaInfo("casa_107", "rua_do_sol", "telhado_4", "Moradia Solar 3"),
            new CasaInfo("casa_108", "rua_do_sol", "telhado_4", "Moradia Solar 4"),
            new CasaInfo("casa_201", "rua_das_flores", "telhado_5", "Prédio Flores - Fracção A"),
            new CasaInfo("casa_202", "rua_das_flores", "telhado_5", "Prédio Flores - Fracção B"),
            new CasaInfo("casa_203", "rua_das_flores", "telhado_6", "Moradia Flores 1"),
            new CasaInfo("casa_204", "rua_das_flores", "telhado_6", "Moradia Flores 2")
    );

    @FunctionalInterface
    public interface RelatoPublisher {
        void publish(RelatoRecebidoEvent event) throws Exception;
    }

    public static class RabbitMQRelatoPublisher implements RelatoPublisher, AutoCloseable {
        private final String host;
        private final int port;
        private final String user;
        private final String pass;
        private final String exchangeName;
        private com.rabbitmq.client.Connection connection;
        private com.rabbitmq.client.Channel channel;

        public RabbitMQRelatoPublisher(OperationalConfig config) {
            this.host = config.rabbitmqHost();
            this.port = config.rabbitmqPort();
            this.user = config.rabbitmqUser();
            this.pass = config.rabbitmqPassword();
            this.exchangeName = config.exchangeName();
        }

        @Override
        public synchronized void publish(RelatoRecebidoEvent event) throws Exception {
            if (channel == null || !channel.isOpen()) {
                com.rabbitmq.client.ConnectionFactory factory = new com.rabbitmq.client.ConnectionFactory();
                factory.setHost(host);
                factory.setPort(port);
                factory.setUsername(user);
                factory.setPassword(pass);
                this.connection = factory.newConnection("bairro-solar-cli");
                this.channel = connection.createChannel();
                this.channel.exchangeDeclare(exchangeName, "topic", true);
            }
            channel.basicPublish(
                    exchangeName,
                    RelatoRecebidoEvent.ROUTING_KEY,
                    com.rabbitmq.client.MessageProperties.PERSISTENT_TEXT_PLAIN,
                    event.toJson().getBytes(StandardCharsets.UTF_8)
            );
        }

        @Override
        public void close() {
            try {
                if (channel != null && channel.isOpen()) channel.close();
                if (connection != null && connection.isOpen()) connection.close();
            } catch (Exception ignored) {}
        }
    }

    private final DatabaseManager databaseManager;
    private final RelatoPublisher relatoPublisher;
    private final Scanner scanner;
    private MembroSessao sessaoAtual = null;

    public BairroSolarCli(DatabaseManager databaseManager, RelatoPublisher relatoPublisher) {
        this.databaseManager = databaseManager;
        this.relatoPublisher = relatoPublisher;
        this.scanner = new Scanner(System.in);
    }

    public BairroSolarCli(DatabaseManager databaseManager) {
        this(databaseManager, new RabbitMQRelatoPublisher(OperationalConfig.loadFromEnv()));
    }

    public void setSessaoAtualParaTestes(MembroSessao sessao) {
        this.sessaoAtual = sessao;
    }

    public static void main(String[] args) {
        OperationalConfig config = OperationalConfig.loadFromEnv();
        DatabaseManager dbManager = new DatabaseManager(config.dbPath());
        BairroSolarCli cli = new BairroSolarCli(dbManager);
        cli.run();
    }

    public void run() {
        System.out.println("====================================================================");
        System.out.println("            BEM-VINDO À COMUNIDADE ENERGÉTICA BAIRRO SOLAR          ");
        System.out.println("====================================================================");

        boolean running = true;
        while (running) {
            System.out.println("\n--------------------------------------------------------------------");
            System.out.println("  SELEÇÃO DE PERFIL DE ACESSO");
            System.out.println("--------------------------------------------------------------------");
            System.out.println("  1 — Membro da Comunidade (Cliente)");
            System.out.println("  2 — Gestor / Auditor do Sistema (US8 - Visualização e Auditoria)");
            System.out.println("  0 — Sair da Aplicação");
            System.out.print("Escolha uma opção: ");

            String opcao = scanner.nextLine().trim();
            switch (opcao) {
                case "1" -> executarFluxoMembro();
                case "2" -> executarPainelGestorAuditor();
                case "0" -> {
                    System.out.println("\nObrigado por utilizar a plataforma Bairro Solar. Até breve!");
                    running = false;
                }
                default -> System.out.println("⚠️  Opção inválida. Por favor escolha 1, 2 ou 0.");
            }
        }
    }

    // =========================================================================
    // 1. FLUXO DO MEMBRO DA COMUNIDADE (CLIENTE)
    // =========================================================================

    private void executarFluxoMembro() {
        boolean noMembro = true;
        while (noMembro) {
            if (sessaoAtual == null) {
                noMembro = menuInicialMembro();
            } else {
                noMembro = menuAutenticadoMembro();
            }
        }
    }

    private boolean menuInicialMembro() {
        System.out.println("\n--------------------------------------------------------------------");
        System.out.println("  PORTAL DO MEMBRO — MENU PRINCIPAL");
        System.out.println("--------------------------------------------------------------------");
        System.out.println("  1 — Iniciar Sessão (Login)");
        System.out.println("  2 — Registar Novo Membro");
        System.out.println("  0 — Voltar ao Menu de Perfis");
        System.out.print("Escolha uma opção: ");

        String opcao = scanner.nextLine().trim();
        switch (opcao) {
            case "1" -> processarLogin();
            case "2" -> processarRegisto();
            case "0" -> { return false; }
            default -> System.out.println("⚠️  Opção inválida. Por favor escolha 1, 2 ou 0.");
        }
        return true;
    }

    private void processarLogin() {
        System.out.println("\n--- [LOGIN DO MEMBRO] ---");
        System.out.print("Introduza o seu Nome ou Identificador da Casa (ex: João Silva ou casa_101): ");
        String identificador = scanner.nextLine().trim();

        if (identificador.isBlank()) {
            System.out.println("⚠️  Identificador não pode ser vazio.");
            return;
        }

        try {
            Optional<MembroSessao> membroOpt = buscarMembroPorNomeOuCasa(identificador);
            if (membroOpt.isPresent()) {
                sessaoAtual = membroOpt.get();
                System.out.println("\n====================================================================");
                System.out.println("                   SESSÃO INICIADA COM SUCESSO                      ");
                System.out.println("====================================================================");
                System.out.printf("  Membro:            %s%n", sessaoAtual.nomeMembro());
                System.out.printf("  Habitação (Casa):  %s%n", sessaoAtual.casaId());
                System.out.printf("  Rua:               %s%n", sessaoAtual.ruaId());
                System.out.printf("  Telhado Solar:     %s%n", sessaoAtual.telhadoId());
                System.out.printf("  Contacto:          %s%n", (sessaoAtual.contacto() != null ? sessaoAtual.contacto() : "Nenhum"));
                System.out.println("====================================================================");
            } else {
                System.out.println("\n❌ Membro não encontrado na base de dados com o identificador: " + identificador);
                System.out.println("💡 Se ainda não tem conta associada, utilize a opção 2 (Registar Novo Membro).");
            }
        } catch (SQLException e) {
            System.err.println("❌ Erro ao consultar a base de dados: " + e.getMessage());
        }
    }

    private void processarRegisto() {
        System.out.println("\n--- [REGISTO DE NOVO MEMBRO NA COMUNIDADE] ---");
        System.out.print("Introduza o seu Nome Completo: ");
        String nome = scanner.nextLine().trim();
        if (nome.isBlank()) {
            System.out.println("⚠️  O nome é obrigatório.");
            return;
        }

        System.out.print("Introduza o seu Contacto Telefónico ou Email (opcional): ");
        String contacto = scanner.nextLine().trim();
        if (contacto.isBlank()) {
            contacto = null;
        }

        listarCasasDisponiveis();

        while (true) {
            System.out.print("\nEscolha o identificador da casa pretendida (ex: casa_101) [ou 'cancelar' para voltar]: ");
            String casaEscolhida = scanner.nextLine().trim();

            if ("cancelar".equalsIgnoreCase(casaEscolhida)) {
                System.out.println("Operação de registo cancelada.");
                return;
            }

            if (casaEscolhida.isBlank()) {
                System.out.println("⚠️  Identificador da casa não pode ser vazio.");
                continue;
            }

            try {
                // REGRA: Apenas 1 utilizador por casa (casa_id única)
                Optional<String> ocupanteAtual = verificarOcupanteCasa(casaEscolhida);
                if (ocupanteAtual.isPresent()) {
                    System.out.println("\n❌ REGISTO BLOQUEADO: A casa '" + casaEscolhida + "' já se encontra ocupada pelo membro '" + ocupanteAtual.get() + "'!");
                    System.out.println("   Regra da comunidade: É estritamente permitido apenas 1 utilizador por casa.");
                    System.out.println("   Por favor escolha outra casa disponível.");
                    continue;
                }

                Optional<CasaInfo> infoCatalogo = CATALOGO_CASAS.stream()
                        .filter(c -> c.casaId().equalsIgnoreCase(casaEscolhida))
                        .findFirst();

                String ruaId;
                String telhadoId;

                if (infoCatalogo.isPresent()) {
                    ruaId = infoCatalogo.get().ruaId();
                    telhadoId = infoCatalogo.get().telhadoId();
                } else {
                    System.out.print("A casa '" + casaEscolhida + "' não consta no catálogo padrão. Indique a Rua (ex: rua_do_sol): ");
                    ruaId = scanner.nextLine().trim();
                    System.out.print("Indique o Telhado Solar associado (ex: telhado_1): ");
                    telhadoId = scanner.nextLine().trim();
                }

                inserirMembro(casaEscolhida, telhadoId, ruaId, nome, contacto);

                System.out.println("\n✅ REGISTO CONCLUÍDO COM SUCESSO!");
                System.out.printf("  Membro: %s | Casa: %s | Telhado: %s | Rua: %s%n", nome, casaEscolhida, telhadoId, ruaId);

                sessaoAtual = new MembroSessao(casaEscolhida, telhadoId, ruaId, nome, contacto);
                return;

            } catch (SQLException e) {
                System.err.println("❌ Erro ao registar membro na base de dados: " + e.getMessage());
                return;
            }
        }
    }

    private void listarCasasDisponiveis() {
        System.out.println("\n--------------------------------------------------------------------");
        System.out.println("  CASAS DO BAIRRO SOLAR - ESTADO DE OCUPAÇÃO");
        System.out.println("--------------------------------------------------------------------");

        try {
            List<String> casasOcupadas = listarCasasOcupadas();

            for (CasaInfo c : CATALOGO_CASAS) {
                boolean ocupada = casasOcupadas.contains(c.casaId().toLowerCase());
                String status = ocupada ? "🔴 OCUPADA   " : "🟢 DISPONÍVEL";
                System.out.printf("  [%s] %-9s | Rua: %-15s | Telhado: %-10s | %s%n",
                        status, c.casaId(), c.ruaId(), c.telhadoId(), c.descricao());
            }
        } catch (SQLException e) {
            System.err.println("Erro ao consultar ocupação de casas: " + e.getMessage());
        }
        System.out.println("--------------------------------------------------------------------");
    }

    // =========================================================================
    // 2. MENU AUTENTICADO DO MEMBRO
    // =========================================================================

    private boolean menuAutenticadoMembro() {
        System.out.println("\n====================================================================");
        System.out.println("                    PAINEL PESSOAL DO MEMBRO                        ");
        System.out.println("====================================================================");
        System.out.printf("  Sessão Ativa: [%s] | Casa: [%s] | Telhado: [%s] | Rua: [%s]%n",
                sessaoAtual.nomeMembro(), sessaoAtual.casaId(), sessaoAtual.telhadoId(), sessaoAtual.ruaId());
        System.out.println("--------------------------------------------------------------------");
        System.out.println("  1 — Ver Painel de Excedente Atual");
        System.out.println("  2 — Ver Notificações de Excedente (Histórico de Saldos)");
        System.out.println("  3 — Ver Notificações e Pedidos Pendentes do Meu Telhado");
        System.out.println("  4 — Ver Vizinhos que Partilham o Meu Telhado Solar");
        System.out.println("  5 — Submeter Relato Operacional sobre o Telhado (US3)");
        System.out.println("  6 — Terminar Sessão (Logout)");
        System.out.println("  0 — Voltar ao Menu de Perfis");
        System.out.print("Escolha uma opção: ");

        String opcao = scanner.nextLine().trim();
        switch (opcao) {
            case "1" -> exibirPainelExcedente();
            case "2" -> exibirNotificacoesExcedente();
            case "3" -> exibirNotificacoesDoTelhado();
            case "4" -> exibirVizinhosDoTelhado();
            case "5" -> submeterRelatoOperacional();
            case "6" -> {
                System.out.println("Sessão terminada.");
                sessaoAtual = null;
            }
            case "0" -> {
                sessaoAtual = null;
                return false;
            }
            default -> System.out.println("⚠️  Opção inválida. Por favor escolha uma das opções apresentadas.");
        }
        return true;
    }

    public boolean submeterRelato(String textoRelato) {
        if (sessaoAtual == null || textoRelato == null || textoRelato.isBlank()) {
            return false;
        }

        RelatoRecebidoEvent evento = new RelatoRecebidoEvent(
                sessaoAtual.telhadoId(),
                sessaoAtual.casaId(),
                textoRelato.trim(),
                Instant.now().toString()
        );

        try {
            relatoPublisher.publish(evento);
            return true;
        } catch (Exception e) {
            System.err.println("❌ Erro ao publicar relato no broker RabbitMQ: " + e.getMessage());
            return false;
        }
    }

    private void submeterRelatoOperacional() {
        System.out.println("\n====================================================================");
        System.out.println("       SUBMISSÃO DE RELATO OPERACIONAL DE MEMBRO (US3)              ");
        System.out.println("====================================================================");
        System.out.printf("  Membro: %s | Habitação: %s | Telhado Afetado: %s%n",
                sessaoAtual.nomeMembro(), sessaoAtual.casaId(), sessaoAtual.telhadoId());
        System.out.println("--------------------------------------------------------------------");
        System.out.println("  DIRETRIZES E TAGS RECOMENDADAS PARA O DIAGNÓSTICO POR IA:");
        System.out.println("  • [sombra]   - Andaimes, gruas, obras vizinhas, toldos, árvores.");
        System.out.println("  • [sujidade] - Pó acumulado, poeira, folhas secas, dejetos de aves.");
        System.out.println("  • [avaria]   - Luz vermelha no inversor, disjuntor disparado, quebra total.");
        System.out.println("--------------------------------------------------------------------");
        System.out.println("Descreva a situação física do seu telhado (ou digite 'cancelar' para voltar):");
        System.out.print("> ");

        String texto = scanner.nextLine().trim();
        if ("cancelar".equalsIgnoreCase(texto)) {
            System.out.println("Submissão cancelada.");
            return;
        }

        if (texto.isBlank()) {
            System.out.println("⚠️  O texto do relato não pode estar vazio.");
            return;
        }

        boolean sucesso = submeterRelato(texto);
        if (sucesso) {
            System.out.println("\n✅ RELATO OPERACIONAL SUBMETIDO E PUBLICADO COM SUCESSO!");
            System.out.printf("  Evento emitido:   %s%n", RelatoRecebidoEvent.ROUTING_KEY);
            System.out.printf("  Telhado:          %s%n", sessaoAtual.telhadoId());
            System.out.printf("  Casa:             %s%n", sessaoAtual.casaId());
            System.out.printf("  Conteúdo:         \"%s\"%n", texto);
            System.out.println("💡 A sua informação foi transmitida via RabbitMQ e já está disponível na vista CQRS do Serviço de Triagem.");
        }
    }

    private void exibirPainelExcedente() {
        System.out.println("\n--- [ESTADO ATUAL DO PAINEL DE EXCEDENTE] ---");
        String sql = "SELECT excedente_ativo, ultimo_periodo_id, atualizado_em FROM estado_painel WHERE id = 1";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                boolean ativo = rs.getInt("excedente_ativo") == 1;
                String periodoId = rs.getString("ultimo_periodo_id");
                String atualizadoEm = rs.getString("atualizado_em");

                String statusVisual = ativo 
                        ? "🟢 EXCEDENTE ATIVO (Produção Comunitária > Consumo Total)" 
                        : "🔴 SEM EXCEDENTE (Consumo Total >= Produção Comunitária)";

                System.out.println("┌──────────────────────────────────────────────────────────────────┐");
                System.out.println("│                     PAINEL DO BAIRRO SOLAR                       │");
                System.out.println("├──────────────────────────────────────────────────────────────────┤");
                System.out.printf( "│  Estado: %-56s│%n", statusVisual);
                System.out.printf( "│  Último Período Avaliado: %-39s│%n", (periodoId != null ? periodoId : "Nenhum ainda"));
                System.out.printf( "│  Última Atualização:      %-39s│%n", (atualizadoEm != null ? atualizadoEm : "N/D"));
                System.out.println("└──────────────────────────────────────────────────────────────────┘");

                if (ativo) {
                    System.out.println("💡 Dica: A comunidade dispõe de excedente energético neste momento. Aproveite para carregar equipamentos!");
                } else {
                    System.out.println("ℹ️  Nota: Toda a produção solar está a ser consumida pela comunidade.");
                }
            } else {
                System.out.println("O painel de excedente ainda não foi inicializado.");
            }
        } catch (SQLException e) {
            System.err.println("Erro ao consultar painel de excedente: " + e.getMessage());
        }
    }

    private void exibirNotificacoesExcedente() {
        System.out.println("\n--- [NOTIFICAÇÕES DE EXCEDENTE E HISTÓRICO DE SALDOS] ---");
        String sql = "SELECT periodo_id, producao_total_kw, consumo_total_kw, saldo_kw, tem_excedente, calculado_em " +
                     "FROM saldos_periodo ORDER BY rowid DESC LIMIT 10";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            boolean encontrou = false;
            while (rs.next()) {
                encontrou = true;
                String periodoId = rs.getString("periodo_id");
                double producao = rs.getDouble("producao_total_kw");
                double consumo = rs.getDouble("consumo_total_kw");
                double saldo = rs.getDouble("saldo_kw");
                boolean temExcedente = rs.getInt("tem_excedente") == 1;
                String calculadoEm = rs.getString("calculado_em");

                if (temExcedente) {
                    System.out.printf("🟢 [NOTIFICAÇÃO: EXCEDENTE INICIADO] Período: %s (%s)%n", periodoId, calculadoEm);
                    System.out.printf("   Saldo Comunitário Positivo: +%.2f kW (Produção: %.2f kW | Consumo: %.2f kW)%n", saldo, producao, consumo);
                } else {
                    System.out.printf("🔴 [NOTIFICAÇÃO: EXCEDENTE TERMINADO] Período: %s (%s)%n", periodoId, calculadoEm);
                    System.out.printf("   Sem Excedente: Saldo %.2f kW (Produção: %.2f kW | Consumo: %.2f kW)%n", saldo, producao, consumo);
                }
                System.out.println("   -----------------------------------------------------------------");
            }

            if (!encontrou) {
                System.out.println("Ainda não existem saldos calculados na base de dados (aguarde a conclusão do primeiro período de 15 min).");
            }
        } catch (SQLException e) {
            System.err.println("Erro ao consultar histórico de saldos: " + e.getMessage());
        }
    }

    private void exibirNotificacoesDoTelhado() {
        System.out.println("\n--- [NOTIFICAÇÕES E PEDIDOS PENDENTES DO TELHADO " + sessaoAtual.telhadoId() + "] ---");
        String sql = "SELECT id, telhado_id, casa_id, periodo_id, causa, tipo_acao, justificacao, estado, criado_em " +
                     "FROM pedidos_intervencao WHERE telhado_id = ? ORDER BY id DESC";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, sessaoAtual.telhadoId());
            try (ResultSet rs = ps.executeQuery()) {
                boolean encontrou = false;
                while (rs.next()) {
                    encontrou = true;
                    int id = rs.getInt("id");
                    String causa = rs.getString("causa");
                    String tipoAcao = rs.getString("tipo_acao");
                    String justificacao = rs.getString("justificacao");
                    String estado = rs.getString("estado");
                    String criadoEm = rs.getString("criado_em");
                    String periodoId = rs.getString("periodo_id");

                    System.out.println("┌──────────────────────────────────────────────────────────────────┐");
                    System.out.printf( "│ Pedido #%-4d | Telhado: %-16s | Estado: %-18s│%n", id, sessaoAtual.telhadoId(), estado);
                    System.out.println("├──────────────────────────────────────────────────────────────────┤");
                    System.out.printf( "│ Causa:     %-54s│%n", causa.toUpperCase());
                    System.out.printf( "│ Tipo Ação: %-54s│%n", tipoAcao);
                    System.out.printf( "│ Período:   %-20s Data: %-25s│%n", periodoId, criadoEm);
                    System.out.printf( "│ Detalhes:  %-54s│%n", justificacao);

                    if ("NOTIFICACAO_LIMPEZA_MEMBRO".equalsIgnoreCase(tipoAcao)) {
                        System.out.println("│                                                                  │");
                        System.out.println("│ ⚠️  AÇÃO REQUERIDA: Foi detetada quebra por sujidade/poeira.     │");
                        System.out.println("│     Por favor proceda à limpeza dos painéis solares do telhado.  │");
                    } else if ("INTERVENCAO_GESTOR".equalsIgnoreCase(tipoAcao)) {
                        System.out.println("│                                                                  │");
                        System.out.println("│ 🛠️  AÇÃO OPERACIONAL: Avaria reportada aos técnicos gestores.     │");
                        System.out.println("│     Equipa técnica da cooperativa atribuída para intervenção.    │");
                    }

                    System.out.println("└──────────────────────────────────────────────────────────────────┘");
                }

                if (!encontrou) {
                    System.out.println("✓ Não existem alertas ou pedidos pendentes para o seu telhado (" + sessaoAtual.telhadoId() + ").");
                    System.out.println("  Todos os painéis solares associados estão a operar em condições normais!");
                }
            }
        } catch (SQLException e) {
            System.err.println("Erro ao consultar pedidos do telhado: " + e.getMessage());
        }
    }

    private void exibirVizinhosDoTelhado() {
        System.out.println("\n--- [MEMBROS QUE PARTILHAM O TELHADO " + sessaoAtual.telhadoId() + "] ---");
        String sql = "SELECT casa_id, nome_membro, contacto FROM membros WHERE telhado_id = ? ORDER BY casa_id";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, sessaoAtual.telhadoId());
            try (ResultSet rs = ps.executeQuery()) {
                System.out.printf("%-12s | %-25s | %s%n", "CASA ID", "NOME DO MEMBRO", "CONTACTO");
                System.out.println("------------------------------------------------------------------");
                while (rs.next()) {
                    String casaId = rs.getString("casa_id");
                    String nome = rs.getString("nome_membro");
                    String contacto = rs.getString("contacto");
                    String marcador = casaId.equalsIgnoreCase(sessaoAtual.casaId()) ? " (Você)" : "";
                    System.out.printf("%-12s | %-25s | %s%n", casaId + marcador, nome, (contacto != null ? contacto : "N/D"));
                }
            }
        } catch (SQLException e) {
            System.err.println("Erro ao listar vizinhos do telhado: " + e.getMessage());
        }
    }

    // =========================================================================
    // 3. PAINEL DE VISUALIZAÇÃO E AUDITORIA DO GESTOR / AUDITOR (US8)
    // =========================================================================

    private void executarPainelGestorAuditor() {
        boolean noGestor = true;
        while (noGestor) {
            System.out.println("\n====================================================================");
            System.out.println("   PAINEL DO GESTOR DA COOPERATIVA & AUDITOR DO SISTEMA (US8)       ");
            System.out.println("====================================================================");
            System.out.println("  1 — Painel de Auditoria de Decisões de IA & Fallback (US8)");
            System.out.println("  2 — Inspecionar Detalhes de Decisão de IA por ID");
            System.out.println("  3 — Ver Relatos Submetidos pelos Moradores (Vista CQRS - US3)");
            System.out.println("  4 — Ver Histórico de Avarias e Notificações Técnicas (US7)");
            System.out.println("  5 — Ver Estado do Painel e Saldos Comunitários");
            System.out.println("  6 — Simular Avanço Temporal de 15 Minutos (Passagem de Período)");
            System.out.println("  0 — Voltar ao Menu de Perfis");
            System.out.print("Escolha uma opção: ");

            String opcao = scanner.nextLine().trim();
            switch (opcao) {
                case "1" -> painelAuditoriaIA();
                case "2" -> inspecionarDecisaoIA();
                case "3" -> listarRelatosMembros();
                case "4" -> listarHistoricoAvarias();
                case "5" -> verEstadoSaldosComunitarios();
                case "6" -> simularAvanco15Minutos();
                case "0" -> noGestor = false;
                default -> System.out.println("⚠️  Opção inválida. Por favor escolha uma das opções apresentadas.");
            }
        }
    }

    private void painelAuditoriaIA() {
        System.out.println("\n====================================================================");
        System.out.println("       PAINEL DE AUDITORIA E RASTREABILIDADE DE IA (US8)            ");
        System.out.println("====================================================================");

        String triageDbPath = TriageConfig.loadFromEnv().dbPath();
        String sqlContagem = "SELECT origem_decisao, COUNT(*) as total FROM auditoria_triagem GROUP BY origem_decisao";
        String sqlRecentes = "SELECT id, telhado_id, rua_id, periodo_id, origem_decisao, motivo_fallback, " +
                             "causa_final, justificacao_final, registado_em FROM auditoria_triagem " +
                             "ORDER BY id DESC LIMIT 10";

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + triageDbPath)) {
            if (!tabelaExiste(conn, "auditoria_triagem")) {
                mostrarAvisoServicoTriagem("auditoria de decisões de IA (US8)");
                return;
            }

            // 1. Métricas
            int total = 0;
            try (PreparedStatement ps = conn.prepareStatement(sqlContagem);
                 ResultSet rs = ps.executeQuery()) {
                System.out.println("Métricas de Transparência por Origem:");
                while (rs.next()) {
                    String origem = rs.getString("origem_decisao");
                    int count = rs.getInt("total");
                    total += count;
                    System.out.printf("  • %-22s: %d%n", origem, count);
                }
            }
            System.out.printf("  Total de Classificações Auditadas: %d%n", total);
            System.out.println("--------------------------------------------------------------------");

            // 2. Últimas Decisões
            try (PreparedStatement ps = conn.prepareStatement(sqlRecentes);
                 ResultSet rs = ps.executeQuery()) {

                boolean encontrou = false;
                while (rs.next()) {
                    encontrou = true;
                    int id = rs.getInt("id");
                    String telhado = rs.getString("telhado_id");
                    String origem = rs.getString("origem_decisao");
                    String causa = rs.getString("causa_final");
                    String justificacao = rs.getString("justificacao_final");
                    String motivoFallback = rs.getString("motivo_fallback");
                    String ts = rs.getString("registado_em");

                    System.out.printf("  [#%d] %s | Telhado: %-10s | Origem: %-18s | Causa: %-8s%n",
                            id, ts, telhado, origem, causa.toUpperCase());
                    System.out.printf("       Justificação: %s%n", truncarTexto(justificacao, 70));
                    if (motivoFallback != null && !motivoFallback.isBlank()) {
                        System.out.printf("       Motivo Fallback: %s%n", motivoFallback);
                    }
                    System.out.println("  ------------------------------------------------------------------");
                }

                if (!encontrou) {
                    System.out.println("Ainda não existem classificações registadas no log de auditoria.");
                }
            }
        } catch (SQLException e) {
            System.err.println("❌ Erro ao consultar auditoria de IA: " + e.getMessage());
        }
    }

    private void inspecionarDecisaoIA() {
        System.out.print("\nIntroduza o ID do registo de auditoria a inspecionar: ");
        String idStr = scanner.nextLine().trim();

        String triageDbPath = TriageConfig.loadFromEnv().dbPath();
        String sql = "SELECT id, telhado_id, rua_id, periodo_id, contexto_enviado_json, resposta_bruta_llm, " +
                     "origem_decisao, motivo_fallback, causa_final, justificacao_final, registado_em " +
                     "FROM auditoria_triagem WHERE id = ?";

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + triageDbPath)) {
            if (!tabelaExiste(conn, "auditoria_triagem")) {
                mostrarAvisoServicoTriagem("inspeção de decisões de IA (US8)");
                return;
            }

            try (PreparedStatement ps = conn.prepareStatement(sql)) {
                ps.setInt(1, Integer.parseInt(idStr));
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        System.out.println("\n====================================================================");
                        System.out.printf("   DETALHES DO REGISTO DE AUDITORIA #%d%n", rs.getInt("id"));
                        System.out.println("====================================================================");
                        System.out.printf("  Telhado:           %s%n", rs.getString("telhado_id"));
                        System.out.printf("  Rua:               %s%n", rs.getString("rua_id"));
                        System.out.printf("  Período:           %s%n", rs.getString("periodo_id"));
                        System.out.printf("  Data/Hora:         %s%n", rs.getString("registado_em"));
                        System.out.printf("  Origem da Decisão: %s%n", rs.getString("origem_decisao"));
                        System.out.printf("  Causa Final:       %s%n", rs.getString("causa_final").toUpperCase());
                        System.out.printf("  Justificação:      %s%n", rs.getString("justificacao_final"));

                        String motivoFallback = rs.getString("motivo_fallback");
                        if (motivoFallback != null) {
                            System.out.printf("  Motivo Fallback:   %s%n", motivoFallback);
                        }

                        System.out.println("\n--- [CONTEXTO ENVIADO AO MODELO (JSON COM ISOLAMENTO DE DADOS - US8)] ---");
                        System.out.println(rs.getString("contexto_enviado_json"));

                        System.out.println("\n--- [RESPOSTA BRUTA RECEBIDA DO MODELO] ---");
                        String bruta = rs.getString("resposta_bruta_llm");
                        System.out.println(bruta != null ? bruta : "N/D (Decisão derivada por Fallback determinístico sem IA)");
                        System.out.println("====================================================================");
                    } else {
                        System.out.println("❌ Não foi encontrado nenhum registo de auditoria com o ID " + idStr);
                    }
                }
            }
        } catch (NumberFormatException e) {
            System.out.println("⚠️  ID inválido.");
        } catch (SQLException e) {
            System.err.println("❌ Erro ao consultar registo de auditoria: " + e.getMessage());
        }
    }

    private void listarRelatosMembros() {
        System.out.println("\n====================================================================");
        System.out.println("     RELATOS SUBMETIDOS PELOS MORADORES (VISTA CQRS TRIAGEM) [US3]   ");
        System.out.println("====================================================================");

        String triageDbPath = TriageConfig.loadFromEnv().dbPath();
        String sql = "SELECT id, evento_id, telhado_id, casa_id, texto_relato, timestamp_relato " +
                     "FROM vista_relatos_membros ORDER BY id DESC LIMIT 20";

        try (Connection conn = DriverManager.getConnection("jdbc:sqlite:" + triageDbPath)) {
            if (!tabelaExiste(conn, "vista_relatos_membros")) {
                mostrarAvisoServicoTriagem("vista CQRS de relatos de membros (US3)");
                return;
            }

            try (PreparedStatement ps = conn.prepareStatement(sql);
                 ResultSet rs = ps.executeQuery()) {

                boolean encontrou = false;
                while (rs.next()) {
                    encontrou = true;
                    int id = rs.getInt("id");
                    String telhado = rs.getString("telhado_id");
                    String casa = rs.getString("casa_id");
                    String texto = rs.getString("texto_relato");
                    String ts = rs.getString("timestamp_relato");

                    System.out.printf("  [Relato #%d] Telhado: %-10s | Casa: %-9s | Data: %s%n", id, telhado, casa, ts);
                    System.out.printf("    \"%s\"%n", texto);
                    System.out.println("  ------------------------------------------------------------------");
                }

                if (!encontrou) {
                    System.out.println("✓ Ainda não existem relatos de moradores armazenados na vista CQRS.");
                }
            }
        } catch (SQLException e) {
            System.err.println("❌ Erro ao consultar vista de relatos: " + e.getMessage());
        }
    }

    private boolean tabelaExiste(Connection conn, String nomeTabela) {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name=?")) {
            ps.setString(1, nomeTabela);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getInt(1) > 0;
            }
        } catch (SQLException e) {
            return false;
        }
    }

    private void mostrarAvisoServicoTriagem(String funcionalidade) {
        System.out.printf("%nℹ️  A funcionalidade de %s reside na base de dados do Serviço de Triagem (triagem.db).%n", funcionalidade);
        System.out.println("   Segundo a arquitetura EDA (Database-per-Service), cada serviço gere a sua própria persistência.");
        System.out.println("   Para consultar a auditoria de IA e as decisões do modelo, execute o CLI no contentor de Triagem:");
        System.out.println("   > docker compose exec -it servico-triagem java -cp \"target/classes:lib/*\" app.BairroSolarCli");
    }

    private void listarHistoricoAvarias() {
        System.out.println("\n====================================================================");
        System.out.println("   HISTÓRICO DE PEDIDOS E NOTIFICAÇÕES TÉCNICAS (US7)               ");
        System.out.println("====================================================================");

        String sql = "SELECT id, telhado_id, casa_id, periodo_id, causa, tipo_acao, justificacao, estado, criado_em " +
                     "FROM pedidos_intervencao ORDER BY id DESC LIMIT 20";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            boolean encontrou = false;
            while (rs.next()) {
                encontrou = true;
                int id = rs.getInt("id");
                String telhado = rs.getString("telhado_id");
                String causa = rs.getString("causa");
                String tipo = rs.getString("tipo_acao");
                String just = rs.getString("justificacao");
                String estado = rs.getString("estado");
                String criadoEm = rs.getString("criado_em");

                String icone = "INTERVENCAO_GESTOR".equalsIgnoreCase(tipo) ? "🛠️ [AVARIA/GESTOR]" : "🧹 [LIMPEZA/MEMBRO]";
                System.out.printf("  [Pedido #%d] %s | Telhado: %-10s | Causa: %-8s | Estado: %-9s%n",
                        id, icone, telhado, causa.toUpperCase(), estado);
                System.out.printf("       Detalhes: %s (Registado em: %s)%n", truncarTexto(just, 65), criadoEm);
                System.out.println("  ------------------------------------------------------------------");
            }

            if (!encontrou) {
                System.out.println("✓ Não existem pedidos de intervenção ou avisos operacionais registados.");
            }
        } catch (SQLException e) {
            System.err.println("❌ Erro ao consultar pedidos de intervenção: " + e.getMessage());
        }
    }

    private void verEstadoSaldosComunitarios() {
        System.out.println("\n====================================================================");
        System.out.println("         ESTADO DO PAINEL DE EXCEDENTE E ÚLTIMOS SALDOS             ");
        System.out.println("====================================================================");

        String sqlPainel = "SELECT excedente_ativo, ultimo_periodo_id, atualizado_em FROM estado_painel WHERE id = 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sqlPainel);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                boolean ativo = rs.getInt("excedente_ativo") == 1;
                System.out.printf("  Estado do Painel Comunitário: %s%n",
                        ativo ? "🟢 EXCEDENTE DISPONÍVEL" : "🔴 SEM EXCEDENTE");
                System.out.printf("  Último Período Avaliado:      %s%n", rs.getString("ultimo_periodo_id"));
                System.out.printf("  Última Atualização:           %s%n", rs.getString("atualizado_em"));
            }
        } catch (SQLException e) {
            System.err.println("Erro ao ler painel: " + e.getMessage());
        }

        System.out.println("\nÚltimos 5 Períodos Calculados (BalanceCalculator):");
        String sqlSaldos = "SELECT periodo_id, producao_total_kw, consumo_total_kw, saldo_kw, tem_excedente, calculado_em " +
                           "FROM saldos_periodo ORDER BY rowid DESC LIMIT 5";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sqlSaldos);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {
                System.out.printf("  • Período %-8s: Prod: %.2f kW | Cons: %.2f kW | Saldo: %+.2f kW [%s]%n",
                        rs.getString("periodo_id"),
                        rs.getDouble("producao_total_kw"),
                        rs.getDouble("consumo_total_kw"),
                        rs.getDouble("saldo_kw"),
                        rs.getInt("tem_excedente") == 1 ? "EXCEDENTE" : "DÉFICE");
            }
        } catch (SQLException e) {
            System.err.println("Erro ao ler saldos: " + e.getMessage());
        }
    }

    private static String truncarTexto(String str, int maxLen) {
        if (str == null) return "";
        if (str.length() <= maxLen) return str;
        return str.substring(0, maxLen - 3) + "...";
    }

    // =========================================================================
    // 4. MÉTODOS DE SUPORTE À BASE DE DADOS
    // =========================================================================

    private Optional<MembroSessao> buscarMembroPorNomeOuCasa(String identificador) throws SQLException {
        String sql = "SELECT casa_id, telhado_id, rua_id, nome_membro, contacto FROM membros " +
                     "WHERE LOWER(casa_id) = LOWER(?) OR LOWER(nome_membro) = LOWER(?)";

        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, identificador);
            ps.setString(2, identificador);

            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(new MembroSessao(
                            rs.getString("casa_id"),
                            rs.getString("telhado_id"),
                            rs.getString("rua_id"),
                            rs.getString("nome_membro"),
                            rs.getString("contacto")
                    ));
                }
                return Optional.empty();
            }
        }
    }

    private Optional<String> verificarOcupanteCasa(String casaId) throws SQLException {
        String sql = "SELECT nome_membro FROM membros WHERE LOWER(casa_id) = LOWER(?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, casaId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return Optional.of(rs.getString("nome_membro"));
                }
                return Optional.empty();
            }
        }
    }

    private List<String> listarCasasOcupadas() throws SQLException {
        String sql = "SELECT LOWER(casa_id) as casa_id FROM membros";
        List<String> ocupadas = new ArrayList<>();
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ocupadas.add(rs.getString("casa_id"));
            }
        }
        return ocupadas;
    }

    private void inserirMembro(String casaId, String telhadoId, String ruaId, String nomeMembro, String contacto) throws SQLException {
        String sql = "INSERT INTO membros (casa_id, telhado_id, rua_id, nome_membro, contacto) VALUES (?, ?, ?, ?, ?)";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, casaId);
            ps.setString(2, telhadoId);
            ps.setString(3, ruaId);
            ps.setString(4, nomeMembro);
            ps.setString(5, contacto);
            ps.executeUpdate();
        }
    }

    // =========================================================================
    // 5. SIMULAÇÃO DE AVANÇO TEMPORAL DE 15 MINUTOS (GESTÃO/AUDITORIA)
    // =========================================================================

    private void simularAvanco15Minutos() {
        String proximoPeriodoId = determinarProximoPeriodoId();
        String timestamp = Instant.now().toString();

        System.out.println("\n====================================================================");
        System.out.printf( "    SIMULAÇÃO DE AVANÇO TEMPORAL — NOVO PERÍODO: %s%n", proximoPeriodoId);
        System.out.println("====================================================================");
        System.out.println("Escolha o cenário de produção para estes 15 minutos:");
        System.out.println("  1 — Produção Normal em Toda a Comunidade (~4.5 kW por telhado)");
        System.out.println("  2 — Produção com Quebra Anómala no Telhado 1 (1.2 kW vs ~4.5 kW vizinhos)");
        System.out.println("  3 — Produção com Quebra Anómala no Telhado 3 (1.2 kW vs ~4.5 kW vizinhos)");
        System.out.println("  0 — Cancelar");
        System.out.print("Escolha uma opção: ");

        String opcao = scanner.nextLine().trim();
        if ("0".equals(opcao) || opcao.isBlank()) {
            System.out.println("Simulação cancelada.");
            return;
        }

        double prodTelhado1 = 4.50;
        double prodTelhado2 = 4.60;
        double prodTelhado3 = 4.40;
        double prodTelhado4 = 4.50;
        String descricaoCenario;

        switch (opcao) {
            case "1" -> descricaoCenario = "Operação Normal em todos os telhados";
            case "2" -> {
                prodTelhado1 = 1.20; // Quebra acentuada no telhado_1
                descricaoCenario = "Quebra severa de produção no Telhado 1 (1.20 kW vs 4.50 kW)";
            }
            case "3" -> {
                prodTelhado3 = 1.20; // Quebra acentuada no telhado_3
                descricaoCenario = "Quebra severa de produção no Telhado 3 (1.20 kW vs 4.50 kW)";
            }
            default -> {
                System.out.println("⚠️  Opção inválida.");
                return;
            }
        }

        System.out.printf("%n>>> A AVANÇAR 15 MINUTOS NO TEMPO [%s] <<<%n", proximoPeriodoId);
        System.out.println("  Cenário: " + descricaoCenario);

        try (simulador_bairro.SimulatorPublisher publisher = new simulador_bairro.SimulatorPublisher()) {
            publisher.connect();

            // 1. Enviar Consumos das Habitações
            System.out.println("  [CONSUMOS] A emitir telemetria de consumo das habitações...");
            publisher.publishConsumo(new eventos.ConsumoMedidoEvent("casa_101", proximoPeriodoId, 2.10), "c_101_" + proximoPeriodoId);
            publisher.publishConsumo(new eventos.ConsumoMedidoEvent("casa_102", proximoPeriodoId, 1.90), "c_102_" + proximoPeriodoId);
            publisher.publishConsumo(new eventos.ConsumoMedidoEvent("casa_103", proximoPeriodoId, 2.50), "c_103_" + proximoPeriodoId);
            publisher.publishConsumo(new eventos.ConsumoMedidoEvent("casa_104", proximoPeriodoId, 2.00), "c_104_" + proximoPeriodoId);

            // 2. Enviar Produções dos Telhados Solares
            System.out.println("  [PRODUÇÕES] A emitir telemetria de produção solar dos telhados...");
            publisher.publishProducao(new eventos.ProducaoMedidaEvent("telhado_1", "rua_do_sol", proximoPeriodoId, prodTelhado1), "p_t1_" + proximoPeriodoId);
            publisher.publishProducao(new eventos.ProducaoMedidaEvent("telhado_2", "rua_do_sol", proximoPeriodoId, prodTelhado2), "p_t2_" + proximoPeriodoId);
            publisher.publishProducao(new eventos.ProducaoMedidaEvent("telhado_3", "rua_do_sol", proximoPeriodoId, prodTelhado3), "p_t3_" + proximoPeriodoId);
            publisher.publishProducao(new eventos.ProducaoMedidaEvent("telhado_4", "rua_do_sol", proximoPeriodoId, prodTelhado4), "p_t4_" + proximoPeriodoId);

            System.out.printf("    • telhado_1: %.2f kW | telhado_2: %.2f kW | telhado_3: %.2f kW | telhado_4: %.2f kW%n",
                    prodTelhado1, prodTelhado2, prodTelhado3, prodTelhado4);

            // 3. Aguardar que as medições sejam processadas pelo AnomalyDetector antes de encerrar
            //    (evita race condition: periodo.encerrado chegar antes das producao.medida)
            System.out.println("  [AGUARDAR] A aguardar processamento das medições pelos serviços EDA...");
            Thread.sleep(1200); // Tempo para o broker entregar e o AnomalyDetector processar as medições

            // 4. Publicar Encerramento do Período de 15 Minutos
            System.out.printf("  [FECHO] A publicar evento 'periodo.encerrado' para %s...%n", proximoPeriodoId);
            publisher.publishPeriodoEncerrado(new eventos.PeriodoEncerradoEvent(proximoPeriodoId, timestamp), "fecho_" + proximoPeriodoId);

            System.out.println("\n⏳ Período encerrado. A aguardar classificação da IA e ações operacionais...");
            Thread.sleep(2500); // Aguardar triagem IA + ActionDispatcher após o fecho

            // 4. Apresentar Resultado Imediato da Reação do Sistema
            System.out.println("\n====================================================================");
            System.out.printf( "    RESULTADOS DO PERÍODO %s (APÓS 15 MINUTOS)%n", proximoPeriodoId);
            System.out.println("====================================================================");

            // 4.1 Balanço e Excedente
            String sqlSaldo = "SELECT producao_total_kw, consumo_total_kw, saldo_kw, tem_excedente FROM saldos_periodo WHERE periodo_id = ?";
            try (Connection conn = databaseManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sqlSaldo)) {
                ps.setString(1, proximoPeriodoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        double prod = rs.getDouble("producao_total_kw");
                        double cons = rs.getDouble("consumo_total_kw");
                        double saldo = rs.getDouble("saldo_kw");
                        boolean exc = rs.getInt("tem_excedente") == 1;

                        System.out.printf("  • Balanço Energético: Prod: %.2f kW | Cons: %.2f kW | Saldo: %+.2f kW%n", prod, cons, saldo);
                        System.out.printf("  • Estado Comunitário: %s%n", exc ? "🟢 EXCEDENTE DISPONÍVEL" : "🔴 SEM EXCEDENTE");
                    }
                }
            }

            // 4.2 & 4.3 — Anomalias detetadas + Ações Operacionais Emitidas
            // O CLI corre no contentor servico-operacional. A auditoria completa de IA
            // reside no servico-triagem (contentor separado). Aqui mostramos o resultado
            // operacional final: a ação gerada pelo ActionDispatcher após classificação da IA.
            String sqlAcao = "SELECT telhado_id, causa, tipo_acao, justificacao FROM pedidos_intervencao WHERE periodo_id = ?";
            try (Connection conn = databaseManager.getConnection();
                 PreparedStatement ps = conn.prepareStatement(sqlAcao)) {
                ps.setString(1, proximoPeriodoId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        System.out.println("\n  ⚡ [ANOMALIA DETETADA — TRIAGEM & IA ATIVADA]");
                        System.out.printf("     Telhado Afetado:  %s%n", rs.getString("telhado_id"));
                        System.out.printf("     Causa (IA):       %s%n", rs.getString("causa").toUpperCase());
                        System.out.printf("     Ação Disparada:   %s%n", rs.getString("tipo_acao"));
                        System.out.printf("     Instruções:       %s%n", rs.getString("justificacao"));
                        System.out.println("     → Para detalhes da decisão de IA: use a Opção 1 (Auditoria IA) no menu do Gestor.");
                    } else {
                        System.out.println("  ✓ Nenhuma anomalia detetada (produção dentro dos parâmetros normais).");
                    }
                }
            }

            System.out.println("====================================================================");

        } catch (Exception e) {
            System.err.println("❌ Erro ao simular avanço temporal: " + e.getMessage());
        }
    }

    private String determinarProximoPeriodoId() {
        // Consulta primeiro a tabela de períodos operacionais e depois a de saldos
        String sql = "SELECT periodo_id FROM periodos ORDER BY rowid DESC LIMIT 1";
        try (Connection conn = databaseManager.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            if (rs.next()) {
                String ultimo = rs.getString("periodo_id");
                if (ultimo != null && ultimo.startsWith("p_")) {
                    try {
                        int num = Integer.parseInt(ultimo.substring(2));
                        return String.format("p_%02d", num + 1);
                    } catch (NumberFormatException ignored) {}
                }
            }
        } catch (SQLException ignored) {}

        return "p_01";
    }
}
