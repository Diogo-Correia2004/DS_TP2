package app;

import servico_operacional.infrastructure.config.OperationalConfig;
import servico_operacional.infrastructure.database.DatabaseManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;

/**
 * Command Line Interface (CLI) interativa para os membros da comunidade energética Bairro Solar.
 * Permite autenticação, registo (com validação de 1 utilizador por casa), consulta de excedente,
 * histórico de notificações e acompanhamento de ordens de serviço do telhado.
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

    private final DatabaseManager databaseManager;
    private final Scanner scanner;
    private MembroSessao sessaoAtual = null;

    public BairroSolarCli(DatabaseManager databaseManager) {
        this.databaseManager = databaseManager;
        this.scanner = new Scanner(System.in);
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
            if (sessaoAtual == null) {
                running = menuInicial();
            } else {
                running = menuAutenticado();
            }
        }

        System.out.println("\nObrigado por utilizar a plataforma Bairro Solar. Até breve!");
    }

    // =========================================================================
    // 1. MENU INICIAL (LOGIN E REGISTO)
    // =========================================================================

    private boolean menuInicial() {
        System.out.println("\n--------------------------------------------------------------------");
        System.out.println("  MENU PRINCIPAL");
        System.out.println("--------------------------------------------------------------------");
        System.out.println("  1 — Iniciar Sessão (Login)");
        System.out.println("  2 — Registar Novo Membro");
        System.out.println("  0 — Sair da Aplicação");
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

        // Listar casas disponíveis da comunidade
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
                // REGRA ESTREITA: Apenas 1 utilizador por casa (casa_id única)
                Optional<String> ocupanteAtual = verificarOcupanteCasa(casaEscolhida);
                if (ocupanteAtual.isPresent()) {
                    System.out.println("\n❌ REGISTO BLOQUEADO: A casa '" + casaEscolhida + "' já se encontra ocupada pelo membro '" + ocupanteAtual.get() + "'!");
                    System.out.println("   Regra da comunidade: É estritamente permitido apenas 1 utilizador por casa.");
                    System.out.println("   Por favor escolha outra casa disponível.");
                    continue;
                }

                // Identificar rua e telhado associados à casa escolhida
                Optional<CasaInfo> infoCatalogo = CATALOGO_CASAS.stream()
                        .filter(c -> c.casaId().equalsIgnoreCase(casaEscolhida))
                        .findFirst();

                String ruaId;
                String telhadoId;

                if (infoCatalogo.isPresent()) {
                    ruaId = infoCatalogo.get().ruaId();
                    telhadoId = infoCatalogo.get().telhadoId();
                } else {
                    // Casa fora do catálogo base: pedir rua e telhado
                    System.out.print("A casa '" + casaEscolhida + "' não consta no catálogo padrão. Indique a Rua (ex: rua_do_sol): ");
                    ruaId = scanner.nextLine().trim();
                    System.out.print("Indique o Telhado Solar associado (ex: telhado_1): ");
                    telhadoId = scanner.nextLine().trim();
                }

                // Efetuar persistência na tabela membros
                inserirMembro(casaEscolhida, telhadoId, ruaId, nome, contacto);

                System.out.println("\n✅ REGISTO CONCLUÍDO COM SUCESSO!");
                System.out.printf("  Membro: %s | Casa: %s | Telhado: %s | Rua: %s%n", nome, casaEscolhida, telhadoId, ruaId);

                // Autenticar automaticamente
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
    // 2. MENU AUTENTICADO
    // =========================================================================

    private boolean menuAutenticado() {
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
        System.out.println("  5 — Terminar Sessão (Logout)");
        System.out.println("  0 — Sair da Aplicação");
        System.out.print("Escolha uma opção: ");

        String opcao = scanner.nextLine().trim();
        switch (opcao) {
            case "1" -> exibirPainelExcedente();
            case "2" -> exibirNotificacoesExcedente();
            case "3" -> exibirNotificacoesDoTelhado();
            case "4" -> exibirVizinhosDoTelhado();
            case "5" -> {
                System.out.println("Sessão terminada.");
                sessaoAtual = null;
            }
            case "0" -> { return false; }
            default -> System.out.println("⚠️  Opção inválida. Por favor escolha uma das opções apresentadas.");
        }
        return true;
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
    // 3. MÉTODOS DE SUPORTE À BASE DE DADOS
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
}
