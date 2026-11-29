package br.ufs.dcomp.collina.chat.service;

import br.ufs.dcomp.collina.chat.service.ChatModuloRoteador.ModuloChat;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatModuloRoteadorTest {

    private final ChatModuloRoteador roteador = new ChatModuloRoteador();

    @Test
    void consultaFinanceiraPuraEnviaSomenteModuloFinanceiro() {
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Qual o saldo atual do clube?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Listar inadimplentes", List.of(), "/admin/estoque")
        );
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Mostre o fechamento de 2026-11", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Quais as mensalidades do associado João?", List.of(), "/admin")
        );
    }

    @Test
    void consultaEstoqueOuPedidoPuraEnviaSomenteModuloEstoquePedidos() {
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Quais itens estão acabando?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Pedidos em aberto hoje", List.of(), "/admin/financeiro")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Ver cardápio disponível", List.of(), "/admin")
        );
    }

    @Test
    void consultaEspacosOuReservasPuraEnviaSomenteModuloEspacosReservas() {
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Quais espaços estão disponíveis hoje?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Coloque a quadra de tênis em manutenção", List.of(), "/admin/financeiro")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Quais as reservas do associado Ricardo?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Adicione um bloco de horário das 14:00 às 16:00 na churrasqueira", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Cancele a reserva 5", List.of(), "/admin")
        );
    }

    @Test
    void consultaCadastrosPuraEnviaSomenteModuloCadastros() {
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Quantos associados ativos temos?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Quais os dependentes do associado Ricardo?", List.of(), "/admin/financeiro")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Quais são os planos do clube?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Tem algum dependente que já completou 21 anos de idade?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Quem tem perfil ADMIN entre os usuários?", List.of(), "/admin")
        );
    }

    @Test
    void mensagemHibridaEnviaOsModulosCorrespondentesParaNuncaPerderFerramenta() {
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS, ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Qual o valor financeiro total do estoque?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Qual o saldo da coca em estoque?", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS, ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Faça uma entrada de 5 bola de tênis", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO, ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Mostre as mensalidades e reservas do associado Ricardo", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS, ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Mostre a ficha cadastral e as mensalidades do Ricardo", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS, ModuloChat.FINANCEIRO, ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Consulte a situação do associado Ricardo", List.of(), "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS, ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Mostre os pedidos e a agenda dos espaços hoje", List.of(), "/admin")
        );
    }

    @Test
    void termoAmbiguoComoEntradaOuSaldoDesambiguaPeloHistoricoOuPaginaAtual() {
        List<Message> historicoEstoque = List.of(
                new UserMessage("quais produtos estao abaixo do estoque?"),
                new AssistantMessage("Bola de Tênis Tubo c/ 3 (ID: 6): Saldo atual: 2 un (Mínimo: 6 un). Deseja realizar a reposição?")
        );

        // Regressão real: "faça uma entrada de 5 bola de tenis" após consulta de estoque NÃO pode cair em FINANCEIRO!
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("faça uma entrada de 5 bola de tenis", historicoEstoque, "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("qual o saldo do isotônico?", historicoEstoque, "/admin")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("faça uma entrada de 5 bola de tenis", List.of(), "/estoque")
        );
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("mostre as entradas de novembro", List.of(), "/financeiro")
        );
    }

    @Test
    void followUpCurtoHerdaModuloDoHistoricoRecente() {
        List<Message> historicoFinanceiro = List.of(
                new UserMessage("Mostre o fechamento de 2026-11"),
                new AssistantMessage("O fechamento de 2026-11 teve saldo positivo de R$ 1.200,00.")
        );

        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("E o do mês passado?", historicoFinanceiro, "/admin")
        );

        List<Message> historicoEspacos = List.of(
                new UserMessage("Qual a agenda da quadra de tênis hoje?"),
                new AssistantMessage("A Quadra de Tênis 01 tem 2 blocos livres hoje.")
        );

        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("E amanhã?", historicoEspacos, "/admin")
        );

        List<Message> historicoCadastros = List.of(
                new UserMessage("Quais são os planos do clube?"),
                new AssistantMessage("Os planos disponíveis são BASICO, PLUS, PREMIUM e PROPRIETARIO.")
        );

        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("E qual tem mais vagas?", historicoCadastros, "/admin")
        );
    }

    @Test
    void mensagemSemPalavraChaveUsaPaginaAtualOuFallbackSeguro() {
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Me dê um resumo rápido", List.of(), "/admin/financeiro")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Me dê um resumo rápido", List.of(), "/admin/estoque")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Me dê um resumo rápido", List.of(), "/espacos")
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Me dê um resumo rápido", List.of(), "/reservas")
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Me dê um resumo rápido", List.of(), "/cadastros")
        );
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS, ModuloChat.FINANCEIRO, ModuloChat.ESPACOS_RESERVAS, ModuloChat.CADASTROS),
                roteador.resolverModulos("Olá, tudo bem?", List.of(), "/admin")
        );
    }

    @Test
    void respeitaPermissoesDeModulosPorPerfil() {
        // ADMIN: todos os módulos
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS, ModuloChat.FINANCEIRO, ModuloChat.ESPACOS_RESERVAS, ModuloChat.CADASTROS),
                roteador.modulosPermitidosPara(PerfilUsuarioEnum.ADMIN)
        );

        // RECEPCAO: somente CADASTROS e ESPACOS_RESERVAS (nunca vaza FINANCEIRO nem ESTOQUE_PEDIDOS)
        assertEquals(
                Set.of(ModuloChat.CADASTROS, ModuloChat.ESPACOS_RESERVAS),
                roteador.modulosPermitidosPara(PerfilUsuarioEnum.RECEPCAO)
        );
        assertEquals(
                Set.of(ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Quais as reservas do associado Ricardo?", List.of(), "/reservas", PerfilUsuarioEnum.RECEPCAO)
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS),
                roteador.resolverModulos("Quais os planos do clube?", List.of(), "/cadastros", PerfilUsuarioEnum.RECEPCAO)
        );
        assertEquals(
                Set.of(ModuloChat.CADASTROS, ModuloChat.ESPACOS_RESERVAS),
                roteador.resolverModulos("Qual o saldo atual do clube e quais itens estão acabando?", List.of(), "/recepcao", PerfilUsuarioEnum.RECEPCAO)
        );

        // FINANCEIRO: sempre somente FINANCEIRO, independente do texto ou rota
        assertEquals(
                Set.of(ModuloChat.FINANCEIRO),
                roteador.resolverModulos("Quais itens estão acabando no estoque?", List.of(), "/estoque", PerfilUsuarioEnum.FINANCEIRO)
        );

        // ESTOQUE: sempre somente ESTOQUE_PEDIDOS, independente do texto ou rota
        assertEquals(
                Set.of(ModuloChat.ESTOQUE_PEDIDOS),
                roteador.resolverModulos("Qual o saldo atual do clube e quem está inadimplente?", List.of(), "/financeiro", PerfilUsuarioEnum.ESTOQUE)
        );

        // ASSOCIADO e ESCALA_RH: sem acesso à IA
        assertEquals(Set.of(), roteador.modulosPermitidosPara(PerfilUsuarioEnum.ASSOCIADO));
        assertEquals(Set.of(), roteador.resolverModulos("Ver cardápio", List.of(), "/associado", PerfilUsuarioEnum.ASSOCIADO));
        assertEquals(Set.of(), roteador.modulosPermitidosPara(PerfilUsuarioEnum.ESCALA_RH));
        assertEquals(Set.of(), roteador.modulosPermitidosPara(null));
    }
}
