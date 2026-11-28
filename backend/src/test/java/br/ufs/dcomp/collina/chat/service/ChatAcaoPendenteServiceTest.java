package br.ufs.dcomp.collina.chat.service;

import br.ufs.dcomp.collina.chat.dto.AcaoPendenteDTO;
import br.ufs.dcomp.collina.chat.dto.ResultadoAcaoDTO;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.InMemoryChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.security.access.AccessDeniedException;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ChatAcaoPendenteServiceTest {

    private ChatMemory chatMemory;
    private ChatConversaLockService lockService;
    private ChatAcaoPendenteService service;

    private final UsuarioAutenticado admin1 = new UsuarioAutenticado(
            "uid-admin-1", "admin1@collina.com", "Admin Um", PerfilUsuarioEnum.ADMIN, true);
    private final UsuarioAutenticado admin2 = new UsuarioAutenticado(
            "uid-admin-2", "admin2@collina.com", "Admin Dois", PerfilUsuarioEnum.ADMIN, true);

    @BeforeEach
    void setUp() {
        chatMemory = MessageWindowChatMemory.builder()
                .chatMemoryRepository(new InMemoryChatMemoryRepository())
                .maxMessages(12)
                .build();
        lockService = new ChatConversaLockService();
        service = new ChatAcaoPendenteService(chatMemory, lockService);
    }

    @AfterEach
    void tearDown() {
        service.finalizarTurno();
    }

    @Test
    void proporAcaoNaoExecutaBancoEConfirmarExecutaApenasUmaVez() {
        AtomicInteger execucoes = new AtomicInteger(0);
        String chave = "uid-admin-1:conv-1";

        service.iniciarTurno(admin1.uid(), chave);
        String retornoTool = service.proporAcao(
                "Criar produto",
                "Agua Mineral",
                List.of("Preço: R$ 4,00"),
                false,
                () -> {
                    execucoes.incrementAndGet();
                    return "Produto #10 criado.";
                }
        );

        assertTrue(retornoTool.contains("AGUARDANDO CONFIRMAÇÃO"));
        assertEquals(0, execucoes.get(), "Não deve gravar no banco antes da confirmação");

        List<AcaoPendenteDTO> coletadas = service.coletarAcoesDoTurno();
        service.finalizarTurno();

        assertEquals(1, coletadas.size());
        String acaoId = coletadas.getFirst().acaoId();

        // 1ª confirmação executa o executor e grava na memória
        ResultadoAcaoDTO res1 = service.confirmar(acaoId, admin1);
        assertEquals("CONFIRMADA", res1.status());
        assertFalse(res1.erro());
        assertEquals("Produto #10 criado.", res1.mensagem());
        assertEquals(1, execucoes.get());
        assertEquals(1, chatMemory.get(chave).size());

        // 2ª confirmação (clique duplo) deve ser idempotente e não executar novamente
        ResultadoAcaoDTO res2 = service.confirmar(acaoId, admin1);
        assertEquals("EXPIRADA", res2.status());
        assertTrue(res2.erro());
        assertEquals(1, execucoes.get());
    }

    @Test
    void outroUsuarioNaoPodeConfirmarNemCancelarAcaoDeTerceiro() {
        AtomicInteger execucoes = new AtomicInteger(0);
        service.iniciarTurno(admin1.uid(), "uid-admin-1:conv-seguranca");
        service.proporAcao("Remover produto", "Excluir item", List.of(), true, () -> {
            execucoes.incrementAndGet();
            return "Removido";
        });
        String acaoId = service.coletarAcoesDoTurno().getFirst().acaoId();
        service.finalizarTurno();

        assertThrows(AccessDeniedException.class, () -> service.confirmar(acaoId, admin2));
        assertThrows(AccessDeniedException.class, () -> service.cancelar(acaoId, admin2));
        assertEquals(0, execucoes.get());
    }

    @Test
    void cancelarAcaoNaoExecutaBancoERegistraCancelamentoNaMemoria() {
        AtomicInteger execucoes = new AtomicInteger(0);
        String chave = "uid-admin-1:conv-cancel";

        service.iniciarTurno(admin1.uid(), chave);
        service.proporAcao("Cancelar pedido", "Pedido #5", List.of(), true, () -> {
            execucoes.incrementAndGet();
            return "Cancelado";
        });
        String acaoId = service.coletarAcoesDoTurno().getFirst().acaoId();
        service.finalizarTurno();

        ResultadoAcaoDTO res = service.cancelar(acaoId, admin1);
        assertEquals("CANCELADA", res.status());
        assertFalse(res.erro());
        assertEquals(0, execucoes.get());
        assertEquals(1, chatMemory.get(chave).size());
        assertTrue(chatMemory.get(chave).getFirst().getText().contains("cancelada"));
    }

    @Test
    void descartarAcoesDoTurnoRemovePendenciasDeTurnoQueFalhou() {
        service.iniciarTurno(admin1.uid(), "uid-admin-1:conv-falha");
        service.proporAcao("Criar pedido", "2x Coca", List.of(), false, () -> "Criado");
        String acaoId = service.coletarAcoesDoTurno().getFirst().acaoId();

        service.descartarAcoesDoTurno();
        assertTrue(service.coletarAcoesDoTurno().isEmpty());
        service.finalizarTurno();

        ResultadoAcaoDTO res = service.confirmar(acaoId, admin1);
        assertEquals("EXPIRADA", res.status());
    }

    @Test
    void acaoIdNuloOuVazioRetornaRespostaSeguraSemNpe() {
        ResultadoAcaoDTO resConfirm = service.confirmar(null, admin1);
        assertEquals("EXPIRADA", resConfirm.status());
        assertTrue(resConfirm.erro());

        ResultadoAcaoDTO resCancel = service.cancelar("   ", admin1);
        assertEquals("CANCELADA", resCancel.status());
        assertFalse(resCancel.erro());
    }

    @Test
    void limparPorConversaRemoveApenasAcoesDaConversaAlvo() {
        service.iniciarTurno(admin1.uid(), "uid-admin-1:conv-A");
        service.proporAcao("Ação A", "Desc A", List.of(), false, () -> "OK A");
        String acaoA = service.coletarAcoesDoTurno().getFirst().acaoId();
        service.finalizarTurno();

        service.iniciarTurno(admin1.uid(), "uid-admin-1:conv-B");
        service.proporAcao("Ação B", "Desc B", List.of(), false, () -> "OK B");
        String acaoB = service.coletarAcoesDoTurno().getFirst().acaoId();
        service.finalizarTurno();

        service.limparPorConversa("uid-admin-1:conv-A");

        assertEquals("EXPIRADA", service.confirmar(acaoA, admin1).status());
        assertEquals("CONFIRMADA", service.confirmar(acaoB, admin1).status());
    }
}
