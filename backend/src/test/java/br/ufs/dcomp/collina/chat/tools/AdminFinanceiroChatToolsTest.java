package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PessoaResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PlanoResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.MensalidadeResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.PagamentoResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.RelatorioInadimplenteResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.SaldoClubeResponseDTO;
import br.ufs.dcomp.collina.model.associados.CategoriaAssociadoEnum;
import br.ufs.dcomp.collina.model.associados.SituacaoCadastralEnum;
import br.ufs.dcomp.collina.model.associados.TipoPlanoEnum;
import br.ufs.dcomp.collina.model.financeiro.FormaPagamentoEnum;
import br.ufs.dcomp.collina.model.financeiro.StatusMensalidadeEnum;
import br.ufs.dcomp.collina.model.financeiro.StatusTransacaoEnum;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.financeiro.MensalidadeService;
import br.ufs.dcomp.collina.service.financeiro.MovimentacaoFinanceiraService;
import br.ufs.dcomp.collina.service.financeiro.PagamentoService;
import br.ufs.dcomp.collina.service.financeiro.RelatorioFinanceiroService;
import br.ufs.dcomp.collina.service.financeiro.SolicitacaoGastoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminFinanceiroChatToolsTest {

    @Mock
    private MovimentacaoFinanceiraService movimentacaoFinanceiraService;
    @Mock
    private RelatorioFinanceiroService relatorioFinanceiroService;
    @Mock
    private SolicitacaoGastoService solicitacaoGastoService;
    @Mock
    private MensalidadeService mensalidadeService;
    @Mock
    private PagamentoService pagamentoService;
    @Mock
    private AssociadoService associadoService;

    private AdminFinanceiroChatTools tools;

    @BeforeEach
    void setUp() {
        tools = new AdminFinanceiroChatTools(
                movimentacaoFinanceiraService,
                relatorioFinanceiroService,
                solicitacaoGastoService,
                mensalidadeService,
                pagamentoService,
                associadoService
        );
    }

    @Test
    void todasAsToolsFinanceirasDevemSerEstritamenteSomenteLeitura() {
        List<String> verbosEscritaProibidos = List.of(
                "criar", "cadastrar", "registrar", "editar", "atualizar",
                "remover", "excluir", "cancelar", "confirmar", "pagar", "lancar", "fechar"
        );

        List<Method> metodosTool = Arrays.stream(AdminFinanceiroChatTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .toList();

        assertFalse(metodosTool.isEmpty());
        for (Method metodo : metodosTool) {
            String nomeLower = metodo.getName().toLowerCase();
            for (String proibido : verbosEscritaProibidos) {
                assertFalse(nomeLower.startsWith(proibido),
                        "Tool financeira não pode expor escrita: " + metodo.getName());
            }
        }
    }

    @Test
    void consultarSaldoClubeFormataValorEDataEmPtBr() {
        when(movimentacaoFinanceiraService.consultarSaldo())
                .thenReturn(new SaldoClubeResponseDTO(new BigDecimal("1520.50"), LocalDateTime.of(2026, 11, 28, 14, 30)));

        String resposta = tools.consultarSaldoClube();

        assertTrue(resposta.contains("R$ 1520,50"));
        assertTrue(resposta.contains("28/11/2026 14:30"));
    }

    @Test
    void listarInadimplentesSomaTotalExatoEContaTitularesDistintos() {
        when(relatorioFinanceiroService.listarInadimplentes()).thenReturn(List.of(
                new RelatorioInadimplenteResponseDTO(1, "Maria Silva", new BigDecimal("150.00"), "2026-10", LocalDate.of(2026, 10, 10)),
                new RelatorioInadimplenteResponseDTO(1, "Maria Silva", new BigDecimal("150.00"), "2026-11", LocalDate.of(2026, 11, 10)),
                new RelatorioInadimplenteResponseDTO(2, "João Santos", new BigDecimal("200.50"), "2026-11", LocalDate.of(2026, 11, 10))
        ));

        String resposta = tools.listarInadimplentes();

        assertTrue(resposta.contains("3 mensalidade(s) atrasada(s)"));
        assertTrue(resposta.contains("2 titular(es)"));
        assertTrue(resposta.contains("R$ 500,50"));
    }

    @Test
    void consultarMensalidadesAssociadoRejeitaTermoApenasComPontuacaoEResolveSemAcento() {
        String invalido = tools.consultarMensalidadesAssociado("---", null);
        assertTrue(invalido.contains("Informe um ID, CPF ou nome válido"));
        verifyNoInteractions(associadoService, mensalidadeService);

        AssociadoResponseDTO joao = new AssociadoResponseDTO(
                7,
                new PessoaResponseDTO(7, "João Pereira", "12345678901", LocalDate.of(1990, 5, 10)),
                CategoriaAssociadoEnum.CONTRIBUINTE,
                new PlanoResponseDTO(1, TipoPlanoEnum.BASICO, new BigDecimal("120.00"), 4, 2),
                SituacaoCadastralEnum.ATIVO,
                LocalDate.of(2025, 1, 1),
                "uid-joao"
        );
        when(associadoService.listar(null)).thenReturn(List.of(joao));
        when(mensalidadeService.listarMensalidadesDoAssociado(7, YearMonth.of(2026, 11))).thenReturn(List.of(
                new MensalidadeResponseDTO(42L, "2026-11", StatusMensalidadeEnum.PENDENTE,
                        new BigDecimal("120.00"), LocalDate.of(2026, 11, 10), 7)
        ));

        String resposta = tools.consultarMensalidadesAssociado("joao", "2026-11");

        assertTrue(resposta.contains("João Pereira"));
        assertTrue(resposta.contains("Mensalidade #42"));
        assertTrue(resposta.contains("R$ 120,00"));
    }

    @Test
    void consultarDetalhesPagamentoValidaParametrosEConsultaPorId() {
        String semParam = tools.consultarDetalhesPagamento(null, null);
        assertTrue(semParam.contains("pagamentoId"));

        when(pagamentoService.buscarPorId(99L)).thenReturn(new PagamentoResponseDTO(
                42L, 99L, "MENSALIDADE", new BigDecimal("120.00"),
                LocalDateTime.of(2026, 11, 5, 10, 0),
                FormaPagamentoEnum.PIX, StatusTransacaoEnum.CONFIRMADO, "MANUAL-123", null
        ));

        String resposta = tools.consultarDetalhesPagamento(99L, null);
        assertTrue(resposta.contains("PAGAMENTO #99"));
        assertTrue(resposta.contains("R$ 120,00"));
        assertTrue(resposta.contains("MANUAL-123"));
    }
}
