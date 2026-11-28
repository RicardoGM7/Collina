package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.chat.service.ChatAcaoPendenteService;
import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PessoaResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PlanoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.VinculoDependenciaResponseDTO;
import br.ufs.dcomp.collina.dto.auth.UsuarioResponseDTO;
import br.ufs.dcomp.collina.model.associados.CategoriaAssociadoEnum;
import br.ufs.dcomp.collina.model.associados.MotivoInativacaoVinculoEnum;
import br.ufs.dcomp.collina.model.associados.SituacaoCadastralEnum;
import br.ufs.dcomp.collina.model.associados.StatusVinculoEnum;
import br.ufs.dcomp.collina.model.associados.TipoPlanoEnum;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.associados.PlanoService;
import br.ufs.dcomp.collina.service.associados.VinculoDependenciaService;
import br.ufs.dcomp.collina.service.auth.UsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.tool.annotation.Tool;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.FUSO_BRASIL;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AdminCadastrosChatToolsTest {

    // "Hoje" fixo: 28/11/2026 12:00 em Brasília
    private static final Clock RELOGIO_FIXO = Clock.fixed(Instant.parse("2026-11-28T15:00:00Z"), FUSO_BRASIL);

    @Mock
    private AssociadoService associadoService;
    @Mock
    private VinculoDependenciaService vinculoDependenciaService;
    @Mock
    private PlanoService planoService;
    @Mock
    private UsuarioService usuarioService;

    private AdminCadastrosChatTools tools;

    @BeforeEach
    void setUp() {
        tools = new AdminCadastrosChatTools(
                associadoService,
                vinculoDependenciaService,
                planoService,
                usuarioService,
                RELOGIO_FIXO
        );
    }

    @Test
    void todasAsToolsDeCadastrosDevemSerEstritamenteSomenteLeitura() {
        List<String> verbosEscritaProibidos = List.of(
                "criar", "cadastrar", "registrar", "editar", "atualizar", "alterar",
                "inativar", "suspender", "reativar", "remover", "excluir", "deletar", "promover"
        );

        List<Method> metodosTool = Arrays.stream(AdminCadastrosChatTools.class.getDeclaredMethods())
                .filter(m -> m.isAnnotationPresent(Tool.class))
                .toList();

        assertEquals(6, metodosTool.size());
        for (Method metodo : metodosTool) {
            String nomeLower = metodo.getName().toLowerCase();
            for (String proibido : verbosEscritaProibidos) {
                assertFalse(nomeLower.startsWith(proibido),
                        "Tool de cadastros não pode expor escrita: " + metodo.getName());
            }
        }

        // Garante ausência de dependência de ações de escrita (HITL)
        for (Field field : AdminCadastrosChatTools.class.getDeclaredFields()) {
            assertNotEquals(ChatAcaoPendenteService.class, field.getType(),
                    "AdminCadastrosChatTools deve ser estritamente somente leitura");
        }
    }

    @Test
    void listarAssociadosFiltraPorSituacaoCategoriaEPlano() {
        PlanoResponseDTO basico = new PlanoResponseDTO(1, TipoPlanoEnum.BASICO, new BigDecimal("150.00"), 4, 2);
        PlanoResponseDTO premium = new PlanoResponseDTO(3, TipoPlanoEnum.PREMIUM, new BigDecimal("320.00"), 12, 5);

        when(associadoService.listar(SituacaoCadastralEnum.ATIVO)).thenReturn(List.of(
                new AssociadoResponseDTO(1, new PessoaResponseDTO(1, "Ricardo Mendes", "11122233344", LocalDate.of(1988, 4, 10)),
                        CategoriaAssociadoEnum.CONTRIBUINTE, premium, SituacaoCadastralEnum.ATIVO, LocalDate.of(2024, 1, 15), "uid-1"),
                new AssociadoResponseDTO(2, new PessoaResponseDTO(2, "Mariana Costa", "22233344455", LocalDate.of(1992, 7, 20)),
                        CategoriaAssociadoEnum.CONTRIBUINTE, basico, SituacaoCadastralEnum.ATIVO, LocalDate.of(2024, 5, 1), null)
        ));

        String resposta = tools.listarAssociados("ativo", "contribuinte", "premium");

        assertTrue(resposta.contains("1 encontrado(s)"));
        assertTrue(resposta.contains("Ricardo Mendes"));
        assertFalse(resposta.contains("Mariana Costa"));
    }

    @Test
    void consultarAssociadoExibeFichaCompletaContaVinculadaEDependentes() {
        String invalido = tools.consultarAssociado("---");
        assertTrue(invalido.contains("Informe um ID, CPF ou nome válido"));
        verifyNoInteractions(associadoService, vinculoDependenciaService, usuarioService);

        PlanoResponseDTO plus = new PlanoResponseDTO(2, TipoPlanoEnum.PLUS, new BigDecimal("220.00"), 8, 3);
        AssociadoResponseDTO joao = new AssociadoResponseDTO(
                7,
                new PessoaResponseDTO(7, "João Pereira", "12345678901", LocalDate.of(1990, 5, 10)),
                CategoriaAssociadoEnum.CONTRIBUINTE,
                plus,
                SituacaoCadastralEnum.ATIVO,
                LocalDate.of(2025, 1, 10),
                "uid-joao"
        );
        when(associadoService.listar(null)).thenReturn(List.of(joao));
        when(vinculoDependenciaService.listarPorTitular(7, null)).thenReturn(List.of(
                new VinculoDependenciaResponseDTO(
                        11, 7, new PessoaResponseDTO(20, "Lucas Pereira", "99988877766", LocalDate.of(2014, 3, 1)),
                        "Filho", LocalDate.of(2025, 1, 10), null, StatusVinculoEnum.ATIVO, null
                ),
                new VinculoDependenciaResponseDTO(
                        12, 7, new PessoaResponseDTO(21, "Ana Pereira", "88877766655", LocalDate.of(2004, 2, 1)),
                        "Filha", LocalDate.of(2024, 1, 10), LocalDate.of(2025, 2, 1),
                        StatusVinculoEnum.INATIVO, MotivoInativacaoVinculoEnum.IDADE
                )
        ));
        when(usuarioService.listarSomenteLeitura()).thenReturn(List.of(
                new UsuarioResponseDTO("uid-joao", "joao@collina.com", "João Pereira", PerfilUsuarioEnum.ASSOCIADO, true, false)
        ));

        String resposta = tools.consultarAssociado("joao");

        assertTrue(resposta.contains("FICHA DO ASSOCIADO #7: João Pereira"));
        assertTrue(resposta.contains("123.456.789-01"));
        assertTrue(resposta.contains("36 anos"));
        assertTrue(resposta.contains("Dependentes ativos: 1/3"));
        assertTrue(resposta.contains("joao@collina.com"));
        assertTrue(resposta.contains("Lucas Pereira"));
        assertTrue(resposta.contains("Limite de idade (21 anos)"));
    }

    @Test
    void consultarDependentesLimiteIdadeIdentificaVencidosEProximos() {
        AssociadoResponseDTO titular = new AssociadoResponseDTO(
                1, new PessoaResponseDTO(1, "Ricardo Mendes", "11122233344", LocalDate.of(1980, 1, 1)),
                CategoriaAssociadoEnum.CONTRIBUINTE,
                new PlanoResponseDTO(1, TipoPlanoEnum.PLUS, new BigDecimal("220.00"), 8, 4),
                SituacaoCadastralEnum.ATIVO, LocalDate.of(2023, 1, 1), null
        );
        when(associadoService.listar(null)).thenReturn(List.of(titular));
        when(vinculoDependenciaService.listarPorStatus(StatusVinculoEnum.ATIVO)).thenReturn(List.of(
                // Já completou 21 anos em 18/11/2026 (10 dias atrás)
                new VinculoDependenciaResponseDTO(
                        31, 1, new PessoaResponseDTO(31, "Pedro Mendes", "10020030040", LocalDate.of(2005, 11, 18)),
                        "Filho", LocalDate.of(2023, 1, 1), null, StatusVinculoEnum.ATIVO, null
                ),
                // Completa 21 anos em 13/12/2026 (em 15 dias)
                new VinculoDependenciaResponseDTO(
                        32, 1, new PessoaResponseDTO(32, "Sofia Mendes", "20030040050", LocalDate.of(2005, 12, 13)),
                        "Filha", LocalDate.of(2023, 1, 1), null, StatusVinculoEnum.ATIVO, null
                ),
                // Criança de 10 anos -> não deve aparecer
                new VinculoDependenciaResponseDTO(
                        33, 1, new PessoaResponseDTO(33, "Enzo Mendes", "30040050060", LocalDate.of(2016, 6, 1)),
                        "Filho", LocalDate.of(2023, 1, 1), null, StatusVinculoEnum.ATIVO, null
                )
        ));

        String resposta = tools.consultarDependentesLimiteIdade(60);

        assertTrue(resposta.contains("Pedro Mendes"));
        assertTrue(resposta.contains("10 dia(s) atrás"));
        assertTrue(resposta.contains("Sofia Mendes"));
        assertTrue(resposta.contains("em 15 dia(s)"));
        assertFalse(resposta.contains("Enzo Mendes"));
    }

    @Test
    void listarPlanosAgrupaTotalEAtivosPorPlano() {
        PlanoResponseDTO basico = new PlanoResponseDTO(1, TipoPlanoEnum.BASICO, new BigDecimal("150.00"), 4, 2);
        PlanoResponseDTO prop = new PlanoResponseDTO(4, TipoPlanoEnum.PROPRIETARIO, new BigDecimal("450.00"), 20, 6);

        when(planoService.listarTodos()).thenReturn(List.of(basico, prop));
        when(associadoService.listar(null)).thenReturn(List.of(
                new AssociadoResponseDTO(1, new PessoaResponseDTO(1, "A", "11111111111", LocalDate.of(1990, 1, 1)),
                        CategoriaAssociadoEnum.CONTRIBUINTE, basico, SituacaoCadastralEnum.ATIVO, LocalDate.of(2024, 1, 1), null),
                new AssociadoResponseDTO(2, new PessoaResponseDTO(2, "B", "22222222222", LocalDate.of(1991, 1, 1)),
                        CategoriaAssociadoEnum.CONTRIBUINTE, basico, SituacaoCadastralEnum.INATIVO, LocalDate.of(2024, 1, 1), null)
        ));

        String resposta = tools.listarPlanos();

        assertTrue(resposta.contains("BASICO (Categoria: CONTRIBUINTE)"));
        assertTrue(resposta.contains("R$ 150,00"));
        assertTrue(resposta.contains("Titulares: 2 (1 ativo(s))"));
        assertTrue(resposta.contains("PROPRIETARIO (Categoria: PROPRIETARIO)"));
        assertTrue(resposta.contains("Titulares: 0 (0 ativo(s))"));
    }

    @Test
    void listarUsuariosSistemaUsaConsultaSomenteLeituraEFiltraPorPerfilEStatus() {
        when(usuarioService.listarSomenteLeitura()).thenReturn(List.of(
                new UsuarioResponseDTO("u1", "admin@collina.com", "Admin Master", PerfilUsuarioEnum.ADMIN, true, false),
                new UsuarioResponseDTO("u2", "fin@collina.com", "Ana Financeiro", PerfilUsuarioEnum.FINANCEIRO, true, false),
                new UsuarioResponseDTO("u3", "antigo@collina.com", "Ex Admin", PerfilUsuarioEnum.ADMIN, false, false)
        ));

        String resposta = tools.listarUsuariosSistema("admin", "ativo");

        assertTrue(resposta.contains("Admin Master"));
        assertTrue(resposta.contains("admin@collina.com"));
        assertFalse(resposta.contains("Ana Financeiro"));
        assertFalse(resposta.contains("Ex Admin"));
        verify(usuarioService, times(1)).listarSomenteLeitura();
        verify(usuarioService, never()).listar();
    }
}
