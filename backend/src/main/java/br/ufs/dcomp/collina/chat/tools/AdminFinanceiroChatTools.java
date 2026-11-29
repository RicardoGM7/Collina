package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.FiltroMovimentacaoRequestDTO;
import br.ufs.dcomp.collina.dto.financeiro.MensalidadeResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.MovimentacaoFinanceiraResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.PagamentoResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.RelatorioFechamentoResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.RelatorioInadimplenteResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.SaldoClubeResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.SolicitacaoGastoResponseDTO;
import br.ufs.dcomp.collina.model.financeiro.OrigemMovimentacaoEnum;
import br.ufs.dcomp.collina.model.financeiro.SituacaoMovimentacaoEnum;
import br.ufs.dcomp.collina.model.financeiro.TipoMovimentacaoEnum;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.financeiro.MensalidadeService;
import br.ufs.dcomp.collina.service.financeiro.MovimentacaoFinanceiraService;
import br.ufs.dcomp.collina.service.financeiro.PagamentoService;
import br.ufs.dcomp.collina.service.financeiro.RelatorioFinanceiroService;
import br.ufs.dcomp.collina.service.financeiro.SolicitacaoGastoService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarData;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarDataHora;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarMoeda;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.normalizarTexto;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.parseDataOpcional;

/**
 * Ferramentas SOMENTE LEITURA (GET) do módulo Financeiro e Mensalidades para a Carollina AI (ADMIN e FINANCEIRO).
 * Por segurança, nenhuma operação de escrita, lançamento, edição, cancelamento ou confirmação
 * de pagamento é exposta para a inteligência artificial.
 */
@Component
@PreAuthorize("hasAnyRole('ADMIN', 'FINANCEIRO')")
public class AdminFinanceiroChatTools {

    private static final Logger log = LoggerFactory.getLogger(AdminFinanceiroChatTools.class);
    private static final int LIMITE_LISTAGEM_MOVIMENTACOES = 30;

    private final MovimentacaoFinanceiraService movimentacaoFinanceiraService;
    private final RelatorioFinanceiroService relatorioFinanceiroService;
    private final SolicitacaoGastoService solicitacaoGastoService;
    private final MensalidadeService mensalidadeService;
    private final PagamentoService pagamentoService;
    private final AssociadoService associadoService;

    public AdminFinanceiroChatTools(
            MovimentacaoFinanceiraService movimentacaoFinanceiraService,
            RelatorioFinanceiroService relatorioFinanceiroService,
            SolicitacaoGastoService solicitacaoGastoService,
            MensalidadeService mensalidadeService,
            PagamentoService pagamentoService,
            AssociadoService associadoService) {
        this.movimentacaoFinanceiraService = movimentacaoFinanceiraService;
        this.relatorioFinanceiroService = relatorioFinanceiroService;
        this.solicitacaoGastoService = solicitacaoGastoService;
        this.mensalidadeService = mensalidadeService;
        this.pagamentoService = pagamentoService;
        this.associadoService = associadoService;
    }

    // ==========================================
    // 1. Saldo e Histórico de Movimentações
    // ==========================================

    @Tool(description = "Consulta o saldo atual em caixa do clube e a data/hora da última atualização financeira (somente leitura).")
    public String consultarSaldoClube() {
        try {
            SaldoClubeResponseDTO saldo = movimentacaoFinanceiraService.consultarSaldo();
            return String.format("💰 Saldo atual do clube: %s (última atualização em %s).",
                    formatarMoeda(saldo.valor()),
                    formatarDataHora(saldo.dataAtualizacao()));
        } catch (Exception e) {
            log.warn("Erro na tool consultarSaldoClube: {}", e.getMessage());
            return "Erro ao consultar o saldo do clube: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta o histórico de movimentações financeiras do clube com filtros opcionais por tipo (ENTRADA, SAIDA), origem (PAGAMENTO, RECEITA_AVULSA, CUSTO_OPERACIONAL, SOLICITACAO_GASTO), situação (ATIVO, CANCELADO) e período (dataInicio e dataFim no formato YYYY-MM-DD). Somente leitura.")
    public String consultarHistoricoFinanceiro(
            @ToolParam(required = false, description = "Tipo da movimentação (opcional): ENTRADA ou SAIDA") String tipo,
            @ToolParam(required = false, description = "Origem (opcional): PAGAMENTO, RECEITA_AVULSA, CUSTO_OPERACIONAL ou SOLICITACAO_GASTO") String origem,
            @ToolParam(required = false, description = "Situação (opcional): ATIVO ou CANCELADO") String situacao,
            @ToolParam(required = false, description = "Data inicial no formato YYYY-MM-DD (opcional)") String dataInicio,
            @ToolParam(required = false, description = "Data final no formato YYYY-MM-DD (opcional)") String dataFim) {
        try {
            TipoMovimentacaoEnum tipoEnum = parseEnumOpcional(tipo, TipoMovimentacaoEnum.class, "tipo", "ENTRADA ou SAIDA");
            OrigemMovimentacaoEnum origemEnum = parseEnumOpcional(origem, OrigemMovimentacaoEnum.class, "origem",
                    "PAGAMENTO, RECEITA_AVULSA, CUSTO_OPERACIONAL ou SOLICITACAO_GASTO");
            SituacaoMovimentacaoEnum situacaoEnum = parseEnumOpcional(situacao, SituacaoMovimentacaoEnum.class, "situacao",
                    "ATIVO ou CANCELADO");
            LocalDate inicio = parseDataOpcional(dataInicio, "dataInicio");
            LocalDate fim = parseDataOpcional(dataFim, "dataFim");

            FiltroMovimentacaoRequestDTO filtro = new FiltroMovimentacaoRequestDTO(
                    tipoEnum, origemEnum, situacaoEnum, inicio, fim);

            List<MovimentacaoFinanceiraResponseDTO> movimentacoes = movimentacaoFinanceiraService.listarHistorico(filtro);
            if (movimentacoes.isEmpty()) {
                return "Nenhuma movimentação financeira encontrada para os filtros informados.";
            }

            BigDecimal totalEntradasAtivas = BigDecimal.ZERO;
            BigDecimal totalSaidasAtivas = BigDecimal.ZERO;
            int qtdCanceladas = 0;

            for (MovimentacaoFinanceiraResponseDTO m : movimentacoes) {
                BigDecimal valor = m.valor() != null ? m.valor() : BigDecimal.ZERO;
                if (m.situacao() == SituacaoMovimentacaoEnum.CANCELADO) {
                    qtdCanceladas++;
                } else if (m.tipo() == TipoMovimentacaoEnum.ENTRADA) {
                    totalEntradasAtivas = totalEntradasAtivas.add(valor);
                } else if (m.tipo() == TipoMovimentacaoEnum.SAIDA) {
                    totalSaidasAtivas = totalSaidasAtivas.add(valor);
                }
            }

            BigDecimal saldoFiltrado = totalEntradasAtivas.subtract(totalSaidasAtivas);

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📒 === HISTÓRICO FINANCEIRO (%d movimentação(ões)) ===\n", movimentacoes.size()));
            sb.append(String.format("Entradas ativas: %s | Saídas ativas: %s | Resultado líquido (ativas): %s",
                    formatarMoeda(totalEntradasAtivas),
                    formatarMoeda(totalSaidasAtivas),
                    formatarMoeda(saldoFiltrado)));
            if (qtdCanceladas > 0) {
                sb.append(String.format(" | Canceladas: %d", qtdCanceladas));
            }
            sb.append("\n\n");

            int limite = Math.min(movimentacoes.size(), LIMITE_LISTAGEM_MOVIMENTACOES);
            for (int i = 0; i < limite; i++) {
                MovimentacaoFinanceiraResponseDTO m = movimentacoes.get(i);
                sb.append(String.format("- #%d | %s | %s (%s) | %s | Situação: %s | %s",
                        m.id(),
                        formatarDataHora(m.dataHora()),
                        m.tipo(),
                        m.origem(),
                        formatarMoeda(m.valor()),
                        m.situacao(),
                        m.descricao() != null ? m.descricao() : "-"));
                if (m.motivoCancelamento() != null && !m.motivoCancelamento().isBlank()) {
                    sb.append(" | Motivo cancelamento: ").append(m.motivoCancelamento());
                }
                sb.append("\n");
            }

            if (movimentacoes.size() > LIMITE_LISTAGEM_MOVIMENTACOES) {
                sb.append(String.format("\n(Exibindo os %d primeiros registros de %d encontrados. Informe um período ou filtro para refinar.)",
                        LIMITE_LISTAGEM_MOVIMENTACOES, movimentacoes.size()));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarHistoricoFinanceiro: {}", e.getMessage());
            return "Erro ao consultar histórico financeiro: " + e.getMessage();
        }
    }

    // ==========================================
    // 2. Relatórios Financeiros e Inadimplência
    // ==========================================

    @Tool(description = "Consulta o relatório de fechamento financeiro de uma competência (mês/ano no formato YYYY-MM, ex: '2026-11'). Retorna total de entradas, total de saídas, saldo do período e detalhamento por categoria/origem. Somente leitura.")
    public String consultarRelatorioFechamento(
            @ToolParam(description = "Competência no formato YYYY-MM (ex: '2026-11')") String competencia) {
        try {
            if (competencia == null || competencia.isBlank()) {
                return "Informe a competência no formato YYYY-MM (ex: 2026-11).";
            }

            RelatorioFechamentoResponseDTO relatorio = relatorioFinanceiroService.gerarFechamento(competencia.trim());

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📊 === FECHAMENTO FINANCEIRO (%s) ===\n", relatorio.competencia()));
            sb.append(String.format("- Total de entradas: %s\n", formatarMoeda(relatorio.totalEntradas())));
            sb.append(String.format("- Total de saídas: %s\n", formatarMoeda(relatorio.totalSaidas())));
            sb.append(String.format("- Saldo do período: %s\n", formatarMoeda(relatorio.saldoPeriodo())));

            if (relatorio.porCategoria() == null || relatorio.porCategoria().isEmpty()) {
                sb.append("\nNenhuma movimentação ativa registrada nesta competência.");
            } else {
                sb.append("\nDetalhamento por tipo e origem:\n");
                for (RelatorioFechamentoResponseDTO.ItemCategoriaDTO item : relatorio.porCategoria()) {
                    sb.append(String.format("- %s / %s: %s\n",
                            item.tipo(), item.origem(), formatarMoeda(item.total())));
                }
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarRelatorioFechamento('{}'): {}", competencia, e.getMessage());
            return "Erro ao consultar relatório de fechamento: " + e.getMessage();
        }
    }

    @Tool(description = "Lista todos os associados inadimplentes (mensalidades com status ATRASADA), incluindo valor em atraso, competência, data de vencimento e soma total inadimplente. Somente leitura.")
    public String listarInadimplentes() {
        try {
            List<RelatorioInadimplenteResponseDTO> inadimplentes = relatorioFinanceiroService.listarInadimplentes();
            if (inadimplentes.isEmpty()) {
                return "✅ Não há mensalidades atrasadas / associados inadimplentes no momento.";
            }

            BigDecimal totalEmAtraso = inadimplentes.stream()
                    .map(i -> i.valor() != null ? i.valor() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            long titularesDistintos = inadimplentes.stream()
                    .map(RelatorioInadimplenteResponseDTO::associadoId)
                    .filter(id -> id != null)
                    .distinct()
                    .count();

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("⚠️ === INADIMPLENTES (%d mensalidade(s) atrasada(s) | %d titular(es) | Total: %s) ===\n",
                    inadimplentes.size(), titularesDistintos, formatarMoeda(totalEmAtraso)));

            for (RelatorioInadimplenteResponseDTO item : inadimplentes) {
                sb.append(String.format("- %s (Associado #%s) | Competência: %s | Vencimento: %s | Valor: %s\n",
                        item.nomeAssociado() != null ? item.nomeAssociado() : "Nome não informado",
                        item.associadoId() != null ? item.associadoId() : "-",
                        item.competencia() != null ? item.competencia() : "-",
                        formatarData(item.dataVencimento()),
                        formatarMoeda(item.valor())));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarInadimplentes: {}", e.getMessage());
            return "Erro ao consultar relatório de inadimplentes: " + e.getMessage();
        }
    }

    // ==========================================
    // 3. Solicitações de Gasto Pendentes
    // ==========================================

    @Tool(description = "Lista todas as solicitações de gasto pendentes do clube ordenadas por prioridade (da mais urgente para a menos urgente) e data, com soma total prevista. Somente leitura.")
    public String listarSolicitacoesGasto() {
        try {
            List<SolicitacaoGastoResponseDTO> solicitacoes = solicitacaoGastoService.listarPorPrioridade();
            if (solicitacoes.isEmpty()) {
                return "Não há solicitações de gasto pendentes no momento.";
            }

            BigDecimal somaTotal = solicitacoes.stream()
                    .map(s -> s.valor() != null ? s.valor() : BigDecimal.ZERO)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📝 === SOLICITAÇÕES DE GASTO PENDENTES (%d item(ns) | Total: %s) ===\n",
                    solicitacoes.size(), formatarMoeda(somaTotal)));

            for (SolicitacaoGastoResponseDTO s : solicitacoes) {
                sb.append(String.format("- #%d | Prioridade: %s | Valor: %s | Data: %s | Status: %s | %s\n",
                        s.id(),
                        s.prioridade(),
                        formatarMoeda(s.valor()),
                        formatarDataHora(s.dataSolicitacao()),
                        s.status(),
                        s.descricao() != null ? s.descricao() : "-"));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarSolicitacoesGasto: {}", e.getMessage());
            return "Erro ao listar solicitações de gasto: " + e.getMessage();
        }
    }

    // ==========================================
    // 4. Mensalidades e Pagamentos de Associados
    // ==========================================

    @Tool(description = "Consulta as mensalidades de um associado titular (todas ou de uma competência específica YYYY-MM). Aceita o ID do associado, CPF ou nome. Somente leitura.")
    public String consultarMensalidadesAssociado(
            @ToolParam(description = "ID numérico, CPF ou nome do associado titular") String associado,
            @ToolParam(required = false, description = "Competência no formato YYYY-MM (opcional, ex: '2026-11')") String competencia) {
        try {
            ResolucaoAssociado resolvido = resolverAssociado(associado);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            YearMonth ym = parseCompetenciaOpcional(competencia);
            AssociadoResponseDTO titular = resolvido.associado();
            List<MensalidadeResponseDTO> mensalidades = mensalidadeService.listarMensalidadesDoAssociado(titular.id(), ym);

            if (mensalidades.isEmpty()) {
                return String.format("Nenhuma mensalidade encontrada para %s (Associado #%d)%s.",
                        nomeAssociado(titular),
                        titular.id(),
                        ym != null ? " na competência " + ym : "");
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("💳 === MENSALIDADES DE %s (Associado #%d | %d registro(s)) ===\n",
                    nomeAssociado(titular), titular.id(), mensalidades.size()));

            for (MensalidadeResponseDTO m : mensalidades) {
                sb.append(String.format("- Mensalidade #%d | Competência: %s | Status: %s | Valor: %s | Vencimento: %s\n",
                        m.id(),
                        m.competencia() != null ? m.competencia() : "-",
                        m.status(),
                        formatarMoeda(m.valor()),
                        formatarData(m.vencimento())));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarMensalidadesAssociado('{}', '{}'): {}", associado, competencia, e.getMessage());
            return "Erro ao consultar mensalidades do associado: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta o histórico de pagamentos de mensalidades de um associado titular. Aceita o ID do associado, CPF ou nome. Somente leitura.")
    public String consultarPagamentosAssociado(
            @ToolParam(description = "ID numérico, CPF ou nome do associado titular") String associado) {
        try {
            ResolucaoAssociado resolvido = resolverAssociado(associado);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            AssociadoResponseDTO titular = resolvido.associado();
            List<PagamentoResponseDTO> pagamentos = pagamentoService.listarPorTitular(titular.id());

            if (pagamentos.isEmpty()) {
                return String.format("Nenhum pagamento registrado para %s (Associado #%d).",
                        nomeAssociado(titular), titular.id());
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🧾 === PAGAMENTOS DE %s (Associado #%d | %d registro(s)) ===\n",
                    nomeAssociado(titular), titular.id(), pagamentos.size()));

            for (PagamentoResponseDTO p : pagamentos) {
                anexarLinhaPagamento(sb, p);
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarPagamentosAssociado('{}'): {}", associado, e.getMessage());
            return "Erro ao consultar pagamentos do associado: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta detalhes de um pagamento específico pelo pagamentoId ou lista todas as tentativas de pagamento de uma mensalidade pelo mensalidadeId. Informe pagamentoId ou mensalidadeId. Somente leitura.")
    public String consultarDetalhesPagamento(
            @ToolParam(required = false, description = "ID específico do pagamento (opcional)") Long pagamentoId,
            @ToolParam(required = false, description = "ID da mensalidade para listar suas tentativas de pagamento (opcional)") Long mensalidadeId) {
        try {
            if (pagamentoId == null && mensalidadeId == null) {
                return "Informe o 'pagamentoId' ou o 'mensalidadeId' para consultar os detalhes do pagamento.";
            }

            if (pagamentoId != null) {
                PagamentoResponseDTO p = pagamentoService.buscarPorId(pagamentoId);
                StringBuilder sb = new StringBuilder();
                sb.append(String.format("🧾 === PAGAMENTO #%d ===\n", p.id()));
                anexarLinhaPagamento(sb, p);
                return sb.toString().trim();
            }

            List<PagamentoResponseDTO> tentativas = pagamentoService.listarPorMensalidade(mensalidadeId);
            if (tentativas.isEmpty()) {
                return String.format("Nenhum pagamento/tentativa registrado para a mensalidade #%d.", mensalidadeId);
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🧾 === PAGAMENTOS DA MENSALIDADE #%d (%d registro(s)) ===\n",
                    mensalidadeId, tentativas.size()));
            for (PagamentoResponseDTO p : tentativas) {
                anexarLinhaPagamento(sb, p);
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarDetalhesPagamento(pagamentoId={}, mensalidadeId={}): {}",
                    pagamentoId, mensalidadeId, e.getMessage());
            return "Erro ao consultar pagamento: " + e.getMessage();
        }
    }

    // ==========================================
    // Helpers internos (somente leitura)
    // ==========================================

    private record ResolucaoAssociado(AssociadoResponseDTO associado, String mensagemErro) {
    }

    private ResolucaoAssociado resolverAssociado(String termo) {
        if (termo == null || termo.isBlank()) {
            return new ResolucaoAssociado(null, "Informe o ID, CPF ou nome do associado titular.");
        }

        String limpo = termo.trim();
        String apenasDigitos = limpo.replaceAll("\\D+", "");

        // 1. Tenta por ID numérico quando o usuário informa apenas dígitos curtos (não CPF de 11 dígitos)
        if (limpo.matches("\\d{1,9}")) {
            try {
                Integer id = Integer.valueOf(limpo);
                return new ResolucaoAssociado(associadoService.buscarPorId(id), null);
            } catch (Exception ignored) {
                // Segue para busca geral caso não seja ID existente
            }
        }

        // 2. Tenta por CPF exato quando há 11 dígitos
        if (apenasDigitos.length() == 11) {
            try {
                return new ResolucaoAssociado(associadoService.buscarPorCpf(apenasDigitos), null);
            } catch (Exception e) {
                return new ResolucaoAssociado(null, "Nenhum associado encontrado com o CPF informado.");
            }
        }

        // 3. Busca por nome (exato primeiro, depois parcial, ignorando acentos)
        String termoNormalizado = normalizarTexto(limpo);
        if (termoNormalizado.isBlank()) {
            return new ResolucaoAssociado(null, "Informe um ID, CPF ou nome válido do associado titular.");
        }
        List<AssociadoResponseDTO> todos = associadoService.listar(null);

        List<AssociadoResponseDTO> exatos = todos.stream()
                .filter(a -> normalizarTexto(nomeAssociado(a)).equals(termoNormalizado))
                .toList();

        List<AssociadoResponseDTO> encontrados = !exatos.isEmpty()
                ? exatos
                : todos.stream()
                        .filter(a -> normalizarTexto(nomeAssociado(a)).contains(termoNormalizado))
                        .toList();

        if (encontrados.isEmpty()) {
            return new ResolucaoAssociado(null,
                    String.format("Nenhum associado titular encontrado para '%s'. Informe o nome completo, CPF ou ID.", limpo));
        }

        if (encontrados.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Mais de um associado corresponde a '%s'. Informe o ID ou nome completo:\n", limpo));
            for (AssociadoResponseDTO a : encontrados) {
                sb.append(String.format("- Associado #%d: %s (%s)\n",
                        a.id(), nomeAssociado(a), a.situacaoCadastral()));
            }
            return new ResolucaoAssociado(null, sb.toString().trim());
        }

        return new ResolucaoAssociado(encontrados.get(0), null);
    }

    private void anexarLinhaPagamento(StringBuilder sb, PagamentoResponseDTO p) {
        sb.append(String.format("- Pagamento #%d | Mensalidade #%s | Valor: %s | Status: %s | Forma: %s | Data: %s",
                p.id(),
                p.mensalidadeId() != null ? p.mensalidadeId() : "-",
                formatarMoeda(p.valor()),
                p.status(),
                p.formaPagamento() != null ? p.formaPagamento() : "-",
                formatarDataHora(p.dataPagamento())));
        if (p.comprovante() != null && !p.comprovante().isBlank()) {
            sb.append(" | Comprovante: ").append(p.comprovante());
        }
        sb.append("\n");
    }

    private String nomeAssociado(AssociadoResponseDTO a) {
        if (a != null && a.pessoa() != null && a.pessoa().nome() != null && !a.pessoa().nome().isBlank()) {
            return a.pessoa().nome().trim();
        }
        return "Associado #" + (a != null ? a.id() : "?");
    }

    private <E extends Enum<E>> E parseEnumOpcional(String valor, Class<E> enumClass, String campo, String opcoes) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(enumClass, valor.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    String.format("Valor inválido para '%s': '%s'. Use: %s.", campo, valor.trim(), opcoes));
        }
    }

    private YearMonth parseCompetenciaOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return null;
        }
        try {
            return YearMonth.parse(valor.trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException(
                    String.format("Competência inválida: '%s'. Use o formato YYYY-MM (ex: 2026-11).", valor.trim()));
        }
    }
}
