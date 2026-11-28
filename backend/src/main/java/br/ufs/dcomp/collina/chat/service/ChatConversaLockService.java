package br.ufs.dcomp.collina.chat.service;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Serializa operações concorrentes sobre a mesma conversa (chaveMemoria = uid:conversaId),
 * evitando corridas na ChatMemory entre turnos do Gemini, confirmações/cancelamentos de ações
 * e limpeza de conversa sem bloquear conversas de outros usuários.
 *
 * Também rastreia o último acesso de cada conversa para limpeza periódica segura de entradas
 * inativas (prevenção de vazamento de memória em produção).
 */
@Component
public class ChatConversaLockService {

    private static final class EntradaLock {
        final ReentrantLock lock = new ReentrantLock();
        volatile Instant ultimoAcesso = Instant.now();
        volatile boolean removida = false;

        void tocar() {
            this.ultimoAcesso = Instant.now();
        }
    }

    private final ConcurrentHashMap<String, EntradaLock> locksPorConversa = new ConcurrentHashMap<>();

    public <T> T executarComLock(String chaveMemoria, Supplier<T> acao) {
        EntradaLock entrada = adquirirEntrada(chaveMemoria);
        try {
            return acao.get();
        } finally {
            entrada.tocar();
            entrada.lock.unlock();
        }
    }

    public void executarComLock(String chaveMemoria, Runnable acao) {
        executarComLock(chaveMemoria, () -> {
            acao.run();
            return null;
        });
    }

    public void executarComLockELimpar(String chaveMemoria, Runnable acao) {
        EntradaLock entrada = adquirirEntrada(chaveMemoria);
        try {
            acao.run();
            if (!entrada.lock.hasQueuedThreads()) {
                entrada.removida = true;
                locksPorConversa.remove(chaveMemoria, entrada);
            }
        } finally {
            entrada.lock.unlock();
        }
    }

    /**
     * Remove locks e executa callback de limpeza (ex: limpar ChatMemory e ações pendentes)
     * para conversas sem atividade há mais tempo que {@code ttlInatividade}.
     * Nunca bloqueia conversas ativas (usa {@code tryLock()}).
     */
    public int limparInativas(Duration ttlInatividade, Consumer<String> aoRemover) {
        if (ttlInatividade == null || ttlInatividade.isNegative() || ttlInatividade.isZero()) {
            return 0;
        }
        Instant limite = Instant.now().minus(ttlInatividade);
        int removidas = 0;

        for (Map.Entry<String, EntradaLock> entry : locksPorConversa.entrySet()) {
            String chave = entry.getKey();
            EntradaLock entrada = entry.getValue();

            if (!entrada.ultimoAcesso.isBefore(limite)) {
                continue;
            }
            if (!entrada.lock.tryLock()) {
                // Conversa em execução ativa no momento — será reavaliada no próximo ciclo
                continue;
            }
            try {
                if (entrada.removida
                        || !entrada.ultimoAcesso.isBefore(limite)
                        || entrada.lock.hasQueuedThreads()
                        || locksPorConversa.get(chave) != entrada) {
                    continue;
                }
                if (aoRemover != null) {
                    aoRemover.accept(chave);
                }
                entrada.removida = true;
                locksPorConversa.remove(chave, entrada);
                removidas++;
            } finally {
                entrada.lock.unlock();
            }
        }

        return removidas;
    }

    private EntradaLock adquirirEntrada(String chaveMemoria) {
        while (true) {
            EntradaLock entrada = locksPorConversa.computeIfAbsent(chaveMemoria, k -> new EntradaLock());
            entrada.lock.lock();
            if (!entrada.removida && locksPorConversa.get(chaveMemoria) == entrada) {
                entrada.tocar();
                return entrada;
            }
            entrada.lock.unlock();
        }
    }
}
