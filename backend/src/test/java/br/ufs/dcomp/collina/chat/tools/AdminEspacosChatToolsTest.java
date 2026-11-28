package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.chat.dto.AcaoPendenteDTO;
import br.ufs.dcomp.collina.chat.dto.ResultadoAcaoDTO;
import br.ufs.dcomp.collina.chat.service.ChatAcaoPendenteService;
import br.ufs.dcomp.collina.chat.service.ChatConversaLockService;
import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PessoaResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PlanoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.BlocoRequestDTO;
import br.ufs.dcomp.collina.dto.espacos.BlocoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.DisponibilidadeResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.DisponibilidadeResponseDTO.BlocoDisponibilidadeDTO;
import br.ufs.dcomp.collina.dto.espacos.EspacoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.ReservaResponseDTO;
import br.ufs.dcomp.collina.model.associados.CategoriaAssociadoEnum;
import br.ufs.dcomp.collina.model.associados.SituacaoCadastralEnum;
import br.ufs.dcomp.collina.model.associados.TipoPlanoEnum;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.espacos.EstadoEspacoEnum;
import br.ufs.dcomp.collina.model.espacos.SituacaoBlocoEnum;
import br.ufs.dcomp.collina.model.espacos.StatusReservaEnum;
import br.ufs.dcomp.collina.model.espacos.TipoBlocoEnum;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.espacos.EspacoService;
import br.ufs.dcomp.collina.service.espacos.ReservaService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.FUSO_BRASIL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminEspacosChatToolsTest {

    // "Hoje" fixo: 28/11/2026 12:00 em Brasília
    private static final Clock RELOGIO_FIXO = Clock.fixed(Instant.parse("2026-11-28T15:00:00Z"), FUSO_BRASIL);
    private static final UsuarioAutenticado ADMIN = new UsuarioAutenticado(
            "uid-admin", "admin@collina.com", "Admin Collina", PerfilUsuarioEnum.ADMIN, true);

    @Mock
    private EspacoService espacoService;
    @Mock
    private ReservaService reservaService;
    @Mock
    private AssociadoService associadoService;

    private ChatAcaoPendenteService acaoPendenteService;
    private AdminEspacosChatTools tools;

    @BeforeEach
    void setUp() {
        var memory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(20)
                .build();
        acaoPendenteService = new ChatAcaoPendenteService(memory, new ChatConversaLockService());
        acaoPendenteService.iniciarTurno(ADMIN.uid(), ADMIN.uid() + ":conv-1");

        var auth = new UsernamePasswordAuthenticationToken(ADMIN, null, List.of());
        SecurityContextHolder.getContext().setAuthentication(auth);

        tools = new AdminEspacosChatTools(
                espacoService,
                reservaService,
                associadoService,
                acaoPendenteService,
                RELOGIO_FIXO
        );
    }

    @AfterEach
    void tearDown() {
        acaoPendenteService.finalizarTurno();
        SecurityContextHolder.clearContext();
    }

    @Test
    void expoeApenasFerramentasDeLeituraEAcoesRapidasPermitidas() {
        Set<String> nomesEsperados = Set.of(
                "listarEspacos",
                "listarBlocosEspaco",
                "consultarDisponibilidadeEspaco",
                "consultarAgendaDoDia",
                "listarReservasAssociado",
                "alterarEstadoEspaco",
                "cancelarReserva",
                "adicionarBlocoHorario",
                "removerBlocoHorario"
        );

        Set<String> nomesDeclarados = Arrays.stream(AdminEspacosChatTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .map(Method::getName)
                .collect(Collectors.toSet());

        assertEquals(nomesEsperados, nomesDeclarados);
    }

    @Test
    void listarEspacosFormataEstadosCapacidadeEExclusivoTreino() {
        when(espacoService.listar(PerfilUsuarioEnum.ADMIN)).thenReturn(List.of(
                new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.ATIVO),
                new EspacoResponseDTO(2, "Salão de Festas", false, false, 20, 80, EstadoEspacoEnum.EM_MANUTENCAO),
                new EspacoResponseDTO(3, "Piscina Olímpica", true, true, 0, null, EstadoEspacoEnum.ATIVO)
        ));

        String resposta = tools.listarEspacos();

        assertTrue(resposta.contains("3 total | 2 ativo(s), 1 em manutenção, 0 inativo(s)"));
        assertTrue(resposta.contains("Quadra de Tênis 01"));
        assertTrue(resposta.contains("Controlado (capacidade máx.: 8)"));
        assertTrue(resposta.contains("EM MANUTENÇÃO"));
        assertTrue(resposta.contains("Público (livre acesso)"));
        assertTrue(resposta.contains("Uso exclusivo para treino"));
    }

    @Test
    void consultarAgendaDoDiaMostraReservasConfirmadasEBlocosLivres() {
        LocalDate amanha = LocalDate.of(2026, 11, 29);
        EspacoResponseDTO quadra = new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.ATIVO);

        when(espacoService.listar(PerfilUsuarioEnum.ADMIN)).thenReturn(List.of(quadra));
        when(reservaService.listarConfirmadasPorData(amanha)).thenReturn(List.of(
                new ReservaResponseDTO(
                        10, amanha, "08:00", "10:00", 1, "Quadra de Tênis 01",
                        101, 2, StatusReservaEnum.CONFIRMADA, 1, "Ricardo Mendes", 4, "Lucas Mendes"
                )
        ));
        when(espacoService.consultarDisponibilidade(PerfilUsuarioEnum.ADMIN, 1, amanha))
                .thenReturn(new DisponibilidadeResponseDTO(1, amanha, List.of(
                        new BlocoDisponibilidadeDTO(101, "08:00", "10:00", TipoBlocoEnum.LIVRE, SituacaoBlocoEnum.OCUPADO),
                        new BlocoDisponibilidadeDTO(102, "10:00", "12:00", TipoBlocoEnum.LIVRE, SituacaoBlocoEnum.LIVRE)
                ), null));

        String resposta = tools.consultarAgendaDoDia("2026-11-29");

        assertTrue(resposta.contains("29/11/2026 (1 reserva(s) confirmada(s) | 1 espaço(s))"));
        assertTrue(resposta.contains("Reserva #10"));
        assertTrue(resposta.contains("Ricardo Mendes"));
        assertTrue(resposta.contains("Dependente: Lucas Mendes"));
        assertTrue(resposta.contains("Bloco #102 | 10:00 às 12:00 | Situação: LIVRE"));
    }

    @Test
    void listarReservasAssociadoRejeitaPontuacaoEResolveSemAcento() {
        String invalido = tools.listarReservasAssociado("...");
        assertTrue(invalido.contains("Informe um ID, CPF ou nome válido"));
        verifyNoInteractions(associadoService, reservaService);

        AssociadoResponseDTO mariana = new AssociadoResponseDTO(
                2,
                new PessoaResponseDTO(2, "Mariana Costa", "22233344455", LocalDate.of(1992, 3, 15)),
                CategoriaAssociadoEnum.CONTRIBUINTE,
                new PlanoResponseDTO(1, TipoPlanoEnum.BASICO, new BigDecimal("220.00"), 8, 4),
                SituacaoCadastralEnum.ATIVO,
                LocalDate.of(2025, 2, 1),
                "uid-mariana"
        );
        when(associadoService.listar(null)).thenReturn(List.of(mariana));
        when(reservaService.listarPorAssociado(2)).thenReturn(List.of(
                new ReservaResponseDTO(
                        15, LocalDate.of(2026, 11, 30), "14:00", "16:00", 3, "Churrasqueira Gourmet 01",
                        201, 5, StatusReservaEnum.CONFIRMADA, 2, "Mariana Costa", null, null
                )
        ));

        String resposta = tools.listarReservasAssociado("mariana");

        assertTrue(resposta.contains("Mariana Costa"));
        assertTrue(resposta.contains("Reserva #15"));
        assertTrue(resposta.contains("Churrasqueira Gourmet 01"));
    }

    @Test
    void alterarEstadoEspacoPreparaCardSemAlterarBancoEExecutaAoConfirmar() {
        EspacoResponseDTO quadra = new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.ATIVO);
        when(espacoService.listar(PerfilUsuarioEnum.ADMIN)).thenReturn(List.of(quadra));
        when(espacoService.alterarEstado(1, EstadoEspacoEnum.EM_MANUTENCAO)).thenReturn(
                new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.EM_MANUTENCAO));

        // Mesmo estado não gera card
        String mesmoEstado = tools.alterarEstadoEspaco("quadra de tenis", "ativo");
        assertTrue(mesmoEstado.contains("já está no estado ATIVO"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // Novo estado gera card crítico sem chamar o service de escrita ainda
        String proposta = tools.alterarEstadoEspaco("quadra de tenis", "em manutenção");
        assertTrue(proposta.contains("AGUARDANDO CONFIRMAÇÃO"));
        verify(espacoService, never()).alterarEstado(any(), any());

        List<AcaoPendenteDTO> acoes = acaoPendenteService.coletarAcoesDoTurno();
        assertEquals(1, acoes.size());
        assertTrue(acoes.get(0).critica());
        assertTrue(acoes.get(0).detalhes().stream().anyMatch(d -> d.contains("reservas já confirmadas permanecem mantidas")));

        // Ao confirmar, o EspacoService é invocado
        ResultadoAcaoDTO resultado = acaoPendenteService.confirmar(acoes.get(0).acaoId(), ADMIN);
        assertEquals("CONFIRMADA", resultado.status());
        assertFalse(resultado.erro());
        verify(espacoService, times(1)).alterarEstado(1, EstadoEspacoEnum.EM_MANUTENCAO);
    }

    @Test
    void cancelarReservaValidaPrazoStatusEExecutaSomenteAposConfirmacao() {
        // 1. Reserva já cancelada -> bloqueada antes do card
        when(reservaService.buscarPorId(1)).thenReturn(new ReservaResponseDTO(
                1, LocalDate.of(2026, 12, 2), "08:00", "10:00", 1, "Quadra 1",
                10, 0, StatusReservaEnum.CANCELADA, 1, "Ricardo Mendes", null, null
        ));
        String jaCancelada = tools.cancelarReserva(1);
        assertTrue(jaCancelada.contains("já está com status CANCELADA"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // 2. Reserva para o próprio dia (28/11) -> prazo expirado antes do card
        when(reservaService.buscarPorId(2)).thenReturn(new ReservaResponseDTO(
                2, LocalDate.of(2026, 11, 28), "14:00", "16:00", 1, "Quadra 1",
                11, 1, StatusReservaEnum.CONFIRMADA, 1, "Ricardo Mendes", null, null
        ));
        String foraPrazo = tools.cancelarReserva(2);
        assertTrue(foraPrazo.contains("Prazo de cancelamento expirado"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // 3. Reserva futura válida (30/11) -> cria card crítico e só cancela ao confirmar
        ReservaResponseDTO futura = new ReservaResponseDTO(
                3, LocalDate.of(2026, 11, 30), "10:00", "12:00", 1, "Quadra de Tênis 01",
                12, 2, StatusReservaEnum.CONFIRMADA, 1, "Ricardo Mendes", 4, "Lucas Mendes"
        );
        ReservaResponseDTO cancelada = new ReservaResponseDTO(
                3, LocalDate.of(2026, 11, 30), "10:00", "12:00", 1, "Quadra de Tênis 01",
                12, 2, StatusReservaEnum.CANCELADA, 1, "Ricardo Mendes", 4, "Lucas Mendes"
        );
        when(reservaService.buscarPorId(3)).thenReturn(futura);
        when(reservaService.cancelar(PerfilUsuarioEnum.ADMIN, ADMIN.uid(), 3)).thenReturn(cancelada);

        String proposta = tools.cancelarReserva(3);
        assertTrue(proposta.contains("AGUARDANDO CONFIRMAÇÃO"));
        verify(reservaService, never()).cancelar(any(), any(), any());

        List<AcaoPendenteDTO> acoes = acaoPendenteService.coletarAcoesDoTurno();
        assertEquals(1, acoes.size());
        assertTrue(acoes.get(0).critica());
        assertTrue(acoes.get(0).titulo().contains("#3"));

        ResultadoAcaoDTO resultado = acaoPendenteService.confirmar(acoes.get(0).acaoId(), ADMIN);
        assertEquals("CONFIRMADA", resultado.status());
        assertFalse(resultado.erro());
        verify(reservaService, times(1)).cancelar(PerfilUsuarioEnum.ADMIN, ADMIN.uid(), 3);
    }

    @Test
    void adicionarBlocoHorarioValidaDuracaoSobreposicaoEExecutaAposConfirmacao() {
        EspacoResponseDTO quadra = new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.ATIVO);
        when(espacoService.buscarPorId(PerfilUsuarioEnum.ADMIN, 1)).thenReturn(quadra);
        when(espacoService.listarBlocos(PerfilUsuarioEnum.ADMIN, 1)).thenReturn(List.of(
                new BlocoResponseDTO(101, 1, "10:00", "12:00", TipoBlocoEnum.LIVRE)
        ));
        when(espacoService.adicionarBloco(eq(1), any(BlocoRequestDTO.class))).thenReturn(
                new BlocoResponseDTO(102, 1, "08:00", "10:00", TipoBlocoEnum.TREINO)
        );

        // Duração != 2h rejeitada antes do card
        String duracaoInvalida = tools.adicionarBlocoHorario("1", "08:00", "09:00", "LIVRE");
        assertTrue(duracaoInvalida.contains("exatamente 2 horas"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // Sobreposição rejeitada antes do card
        String sobreposto = tools.adicionarBlocoHorario("1", "11:00", "13:00", "LIVRE");
        assertTrue(sobreposto.contains("sobrepõe ao Bloco #101"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // Horário válido (aceita "8:00" e normaliza para "08:00")
        String proposta = tools.adicionarBlocoHorario("1", "8:00", "10:00", "treino");
        assertTrue(proposta.contains("AGUARDANDO CONFIRMAÇÃO"));
        verify(espacoService, never()).adicionarBloco(any(), any());

        List<AcaoPendenteDTO> acoes = acaoPendenteService.coletarAcoesDoTurno();
        assertEquals(1, acoes.size());
        assertFalse(acoes.get(0).critica());

        ResultadoAcaoDTO resultado = acaoPendenteService.confirmar(acoes.get(0).acaoId(), ADMIN);
        assertEquals("CONFIRMADA", resultado.status());
        verify(espacoService, times(1)).adicionarBloco(1, new BlocoRequestDTO("08:00", "10:00", TipoBlocoEnum.TREINO));
    }

    @Test
    void removerBlocoHorarioBloqueiaQuandoHaReservasEExecutaCriticoAposConfirmacao() {
        EspacoResponseDTO quadra = new EspacoResponseDTO(1, "Quadra de Tênis 01", false, false, 4, 8, EstadoEspacoEnum.ATIVO);
        when(espacoService.buscarPorId(PerfilUsuarioEnum.ADMIN, 1)).thenReturn(quadra);
        when(espacoService.listarBlocos(PerfilUsuarioEnum.ADMIN, 1)).thenReturn(List.of(
                new BlocoResponseDTO(101, 1, "08:00", "10:00", TipoBlocoEnum.LIVRE),
                new BlocoResponseDTO(102, 1, "16:00", "18:00", TipoBlocoEnum.MANUTENCAO)
        ));
        when(espacoService.blocoPossuiReservas(101)).thenReturn(true);
        when(espacoService.blocoPossuiReservas(102)).thenReturn(false);

        // Bloco com reserva registrada -> bloqueado antes do card
        String bloqueado = tools.removerBlocoHorario("1", 101);
        assertTrue(bloqueado.contains("já existem reservas registradas"));
        assertTrue(acaoPendenteService.coletarAcoesDoTurno().isEmpty());

        // Bloco livre de reservas -> propõe card crítico e só remove após confirmar
        String proposta = tools.removerBlocoHorario("1", 102);
        assertTrue(proposta.contains("AGUARDANDO CONFIRMAÇÃO"));
        verify(espacoService, never()).removerBloco(any(), any());

        List<AcaoPendenteDTO> acoes = acaoPendenteService.coletarAcoesDoTurno();
        assertEquals(1, acoes.size());
        assertTrue(acoes.get(0).critica());

        ResultadoAcaoDTO resultado = acaoPendenteService.confirmar(acoes.get(0).acaoId(), ADMIN);
        assertEquals("CONFIRMADA", resultado.status());
        verify(espacoService, times(1)).removerBloco(1, 102);
    }
}
