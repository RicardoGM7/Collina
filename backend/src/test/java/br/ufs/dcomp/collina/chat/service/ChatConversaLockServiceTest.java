package br.ufs.dcomp.collina.chat.service;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class ChatConversaLockServiceTest {

    @Test
    void limparInativasRemoveConversasExpiradasENaoBloqueiaConversaAtiva() throws Exception {
        ChatConversaLockService lockService = new ChatConversaLockService();

        lockService.executarComLock("uid:antiga", () -> {});
        // Aguarda alguns milissegundos para garantir que "antiga" fique anterior ao TTL curto
        Thread.sleep(30);

        CountDownLatch dentroDoLock = new CountDownLatch(1);
        CountDownLatch liberarLock = new CountDownLatch(1);
        ExecutorService exec = Executors.newSingleThreadExecutor();
        try {
            exec.submit(() -> lockService.executarComLock("uid:ativa", () -> {
                dentroDoLock.countDown();
                try {
                    liberarLock.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }));

            assertTrue(dentroDoLock.await(5, TimeUnit.SECONDS));

            List<String> removidas = new ArrayList<>();
            int qtd = lockService.limparInativas(Duration.ofMillis(10), removidas::add);

            assertEquals(1, qtd);
            assertEquals(List.of("uid:antiga"), removidas);
            assertFalse(removidas.contains("uid:ativa"), "Conversa ativa não deve ser removida nem bloquear a limpeza");
        } finally {
            liberarLock.countDown();
            exec.shutdownNow();
        }
    }

    @Test
    void executarComLockELimparPermiteReusoSeguroPosterior() {
        ChatConversaLockService lockService = new ChatConversaLockService();
        List<String> eventos = new ArrayList<>();

        lockService.executarComLockELimpar("uid:conv-1", () -> eventos.add("limpo"));
        String resultado = lockService.executarComLock("uid:conv-1", () -> "recriado");

        assertEquals(List.of("limpo"), eventos);
        assertEquals("recriado", resultado);
    }
}
