package br.ufs.dcomp.collina.chat.service;

import br.ufs.dcomp.collina.chat.dto.AcaoPendenteDTO;
import br.ufs.dcomp.collina.chat.dto.ResultadoAcaoDTO;
import br.ufs.dcomp.collina.chat.tools.AdminCadastrosChatTools;
import br.ufs.dcomp.collina.chat.tools.AdminEspacosChatTools;
import br.ufs.dcomp.collina.chat.tools.AdminEstoqueChatTools;
import br.ufs.dcomp.collina.chat.tools.AdminFinanceiroChatTools;
import br.ufs.dcomp.collina.chat.tools.PedidoChatTools;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.Disposable;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class ChatService {

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);
    private static final ZoneId FUSO_BRASIL = ZoneId.of("America/Sao_Paulo");
    private static final DateTimeFormatter FORMATO_DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int MAX_TAMANHO_NOME_PROMPT = 80;
    private static final long STREAM_TIMEOUT_MS = 130_000L;
    private static final Duration TTL_CONVERSA_INATIVA = Duration.ofHours(2);
    private static final String REACTOR_HOOK_KEY = "collina-chat-context";
    // Ferramentas que existem em beans compartilhados com RECEPCAO, mas cujas operações são exclusivas de ADMIN
    // no SecurityConfig (UC-GE05 blocos de horário e /api/auth/usuarios/**).
    private static final Set<String> FERRAMENTAS_EXCLUSIVAS_ADMIN = Set.of(
            "adicionarBlocoHorario",
            "removerBlocoHorario",
            "listarUsuariosSistema"
    );

    private final ChatClient chatClient;
    private final ChatMemory chatMemory;
    private final ChatAcaoPendenteService acaoPendenteService;
    private final ChatConversaLockService lockService;
    private final ChatModuloRoteador moduloRoteador;
    private final PedidoChatTools pedidoChatTools;
    private final AdminEstoqueChatTools adminEstoqueChatTools;
    private final AdminFinanceiroChatTools adminFinanceiroChatTools;
    private final AdminEspacosChatTools adminEspacosChatTools;
    private final AdminCadastrosChatTools adminCadastrosChatTools;

    private final ExecutorService streamExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public ChatService(
            ChatClient.Builder chatClientBuilder,
            PedidoChatTools pedidoChatTools,
            AdminEstoqueChatTools adminEstoqueChatTools,
            AdminFinanceiroChatTools adminFinanceiroChatTools,
            AdminEspacosChatTools adminEspacosChatTools,
            AdminCadastrosChatTools adminCadastrosChatTools,
            ChatMemory chatMemory,
            ChatAcaoPendenteService acaoPendenteService,
            ChatConversaLockService lockService,
            ChatModuloRoteador moduloRoteador) {
        this.chatMemory = chatMemory;
        this.acaoPendenteService = acaoPendenteService;
        this.lockService = lockService;
        this.moduloRoteador = moduloRoteador;
        this.pedidoChatTools = pedidoChatTools;
        this.adminEstoqueChatTools = adminEstoqueChatTools;
        this.adminFinanceiroChatTools = adminFinanceiroChatTools;
        this.adminEspacosChatTools = adminEspacosChatTools;
        this.adminCadastrosChatTools = adminCadastrosChatTools;

        // ToolCallingAdvisor e ChatModelStreamAdvisor do Spring AI usam Schedulers.boundedElastic()
        // internamente no .stream(). Este hook propaga a Authentication (@PreAuthorize) e o contexto
        // de ações pendentes (Human-in-the-Loop) automaticamente entre as threads do Reactor.
        Schedulers.onScheduleHook(REACTOR_HOOK_KEY, runnable -> {
            Authentication auth = SecurityContextHolder.getContext().getAuthentication();
            Object turno = acaoPendenteService.capturarContextoAtual();
            if (auth == null && turno == null) {
                return runnable;
            }
            return () -> {
                SecurityContext contextoAnterior = SecurityContextHolder.getContext();
                Object turnoAnterior = acaoPendenteService.capturarContextoAtual();
                try {
                    if (auth != null) {
                        SecurityContext novo = SecurityContextHolder.createEmptyContext();
                        novo.setAuthentication(auth);
                        SecurityContextHolder.setContext(novo);
                    }
                    if (turno != null) {
                        acaoPendenteService.restaurarContextoAtual(turno);
                    }
                    runnable.run();
                } finally {
                    if (contextoAnterior != null && contextoAnterior.getAuthentication() != null) {
                        SecurityContextHolder.setContext(contextoAnterior);
                    } else {
                        SecurityContextHolder.clearContext();
                    }
                    acaoPendenteService.restaurarContextoAtual(turnoAnterior);
                }
            };
        });

        // O System Prompt e as Tools são definidos dinamicamente por perfil a cada requisição.
        this.chatClient = chatClientBuilder
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory)
                        .scheduler(Schedulers.immediate())
                        .build())
                .build();
    }

    @PreDestroy
    public void encerrarExecutorStream() {
        Schedulers.resetOnScheduleHook(REACTOR_HOOK_KEY);
        streamExecutor.shutdownNow();
    }

    public record RespostaChat(String resposta, String conversaId, boolean erro, List<AcaoPendenteDTO> acoesPendentes) {
    }

    private record ContextoPerfil(String systemPrompt, List<ToolCallback> ferramentas) {
    }

    public RespostaChat responder(String mensagemUsuario, String conversaId, UsuarioAutenticado usuario) {
        return responder(mensagemUsuario, conversaId, usuario, null);
    }

    public RespostaChat responder(String mensagemUsuario, String conversaId, UsuarioAutenticado usuario, String paginaAtual) {
        validarAcessoPerfil(usuario);

        String id = (conversaId != null && !conversaId.isBlank())
                ? conversaId.trim()
                : UUID.randomUUID().toString();

        // Isola o histórico de memória por UID do usuário logado para evitar vazamento entre contas
        String chaveMemoria = chaveMemoria(usuario.uid(), id);

        return lockService.executarComLock(chaveMemoria, () -> {
            // Faz backup do histórico antes da chamada para restaurar em caso de falha da API do Gemini,
            // evitando que mensagens órfãs corrompam os turnos seguintes da conversa.
            List<Message> historicoAnterior = List.copyOf(this.chatMemory.get(chaveMemoria));
            Set<ChatModuloRoteador.ModuloChat> modulos = moduloRoteador.resolverModulos(
                    mensagemUsuario, historicoAnterior, paginaAtual, usuario.perfil());
            ContextoPerfil contexto = montarContextoPerfil(usuario, modulos);
            long inicioNs = System.nanoTime();
            this.acaoPendenteService.iniciarTurno(usuario.uid(), chaveMemoria);

            try {
                ChatResponse response = this.chatClient.prompt()
                        .system(contexto.systemPrompt())
                        .user(mensagemUsuario)
                        .toolCallbacks(contexto.ferramentas())
                        .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, chaveMemoria))
                        .call()
                        .chatResponse();

                long duracaoMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNs);
                String textoResposta = extrairTexto(response);
                List<AcaoPendenteDTO> acoesPendentes = this.acaoPendenteService.coletarAcoesDoTurno();

                if (textoResposta == null || textoResposta.isBlank()) {
                    if (!acoesPendentes.isEmpty()) {
                        registrarMetricas(usuario.perfil(), id, modulos, duracaoMs, response);
                        return new RespostaChat(
                                "Preparei a alteração abaixo. Revise os detalhes e clique em Confirmar ou Cancelar:",
                                id,
                                false,
                                acoesPendentes
                        );
                    }
                    this.acaoPendenteService.descartarAcoesDoTurno();
                    restaurarHistorico(chaveMemoria, historicoAnterior);
                    log.warn("Chat retornou texto vazio | perfil={} | modulos={} | conversa={} | tempo={}ms",
                            usuario.perfil(), modulos, id, duracaoMs);
                    return new RespostaChat(
                            "Não recebi uma resposta válida do modelo de IA agora. Pode tentar enviar novamente?",
                            id,
                            true,
                            List.of()
                    );
                }

                registrarMetricas(usuario.perfil(), id, modulos, duracaoMs, response);
                return new RespostaChat(textoResposta, id, false, acoesPendentes);
            } catch (AccessDeniedException ex) {
                this.acaoPendenteService.descartarAcoesDoTurno();
                restaurarHistorico(chaveMemoria, historicoAnterior);
                throw ex;
            } catch (Exception ex) {
                long duracaoMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNs);
                this.acaoPendenteService.descartarAcoesDoTurno();
                restaurarHistorico(chaveMemoria, historicoAnterior);
                log.error("Erro ao consultar Gemini | perfil={} | modulos={} | conversa={} | tempo={}ms | erro={}",
                        usuario.perfil(), modulos, id, duracaoMs, ex.getMessage(), ex);
                return new RespostaChat(traduzirErroGemini(ex), id, true, List.of());
            } finally {
                this.acaoPendenteService.finalizarTurno();
            }
        });
    }

    /**
     * Envia a resposta da Carollina AI em tempo real via Server-Sent Events (SSE),
     * transmitindo cada trecho de texto conforme o Gemini gera os tokens.
     */
    public SseEmitter responderStream(String mensagemUsuario, String conversaId, UsuarioAutenticado usuario) {
        return responderStream(mensagemUsuario, conversaId, usuario, null);
    }

    public SseEmitter responderStream(String mensagemUsuario, String conversaId, UsuarioAutenticado usuario, String paginaAtual) {
        // Valida permissão sincronamente antes de abrir o stream (garante 403 imediato se não autorizado)
        validarAcessoPerfil(usuario);

        String id = (conversaId != null && !conversaId.isBlank())
                ? conversaId.trim()
                : UUID.randomUUID().toString();

        String chaveMemoria = chaveMemoria(usuario.uid(), id);
        // Captura a Authentication imutável para criar um SecurityContext isolado na virtual thread,
        // pois o SecurityContext da thread HTTP é limpo assim que o controller retorna o SseEmitter.
        Authentication autenticacao = SecurityContextHolder.getContext().getAuthentication();

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        AtomicBoolean emitterEncerrado = new AtomicBoolean(false);
        AtomicReference<Disposable> subscriptionRef = new AtomicReference<>();

        emitter.onCompletion(() -> {
            emitterEncerrado.set(true);
            cancelarSubscription(subscriptionRef);
        });
        emitter.onError(ex -> {
            emitterEncerrado.set(true);
            cancelarSubscription(subscriptionRef);
        });
        emitter.onTimeout(() -> {
            finalizarEmitterSeguro(emitter, emitterEncerrado);
            cancelarSubscription(subscriptionRef);
        });

        streamExecutor.submit(() -> {
            if (emitterEncerrado.get()) {
                return;
            }
            SecurityContext contextoIsolado = SecurityContextHolder.createEmptyContext();
            contextoIsolado.setAuthentication(autenticacao);
            SecurityContextHolder.setContext(contextoIsolado);
            try {
                lockService.executarComLock(chaveMemoria, () -> {
                    if (emitterEncerrado.get()) {
                        return;
                    }
                    List<Message> historicoAnterior = List.copyOf(this.chatMemory.get(chaveMemoria));
                    Set<ChatModuloRoteador.ModuloChat> modulos = moduloRoteador.resolverModulos(
                            mensagemUsuario, historicoAnterior, paginaAtual, usuario.perfil());
                    ContextoPerfil contexto = montarContextoPerfil(usuario, modulos);
                    long inicioNs = System.nanoTime();
                    this.acaoPendenteService.iniciarTurno(usuario.uid(), chaveMemoria);

                    try {
                        if (!enviarEventoSse(emitter, emitterEncerrado, "start", Map.of("conversaId", id))) {
                            return;
                        }

                        Flux<ChatResponse> fluxo = this.chatClient.prompt()
                                .system(contexto.systemPrompt())
                                .user(mensagemUsuario)
                                .toolCallbacks(contexto.ferramentas())
                                .advisors(a -> a.param(ChatMemory.CONVERSATION_ID, chaveMemoria))
                                .stream()
                                .chatResponse();

                        StringBuilder textoAcumulado = new StringBuilder();
                        AtomicInteger chunksTexto = new AtomicInteger(0);
                        AtomicReference<Usage> ultimoUsage = new AtomicReference<>();
                        AtomicReference<String> ultimoFinishReason = new AtomicReference<>("UNKNOWN");
                        AtomicReference<Throwable> erroStream = new AtomicReference<>();
                        CountDownLatch streamConcluido = new CountDownLatch(1);

                        // Usa subscribe() + CountDownLatch + Disposable para que qualquer desconexão/timeout
                        // cancele imediatamente o fluxo upstream do Gemini/Reactor antes do rollback da ChatMemory.
                        Disposable subscription = fluxo
                                .doFinally(signal -> streamConcluido.countDown())
                                .subscribe(
                                        chunk -> {
                                            if (emitterEncerrado.get() || chunk == null) {
                                                return;
                                            }
                                            if (chunk.getMetadata() != null && chunk.getMetadata().getUsage() != null) {
                                                ultimoUsage.set(chunk.getMetadata().getUsage());
                                            }
                                            if (chunk.getResult() != null
                                                    && chunk.getResult().getMetadata() != null
                                                    && chunk.getResult().getMetadata().getFinishReason() != null) {
                                                ultimoFinishReason.set(chunk.getResult().getMetadata().getFinishReason());
                                            }

                                            String trecho = extrairTextoBruto(chunk);
                                            if (!trecho.isEmpty()) {
                                                textoAcumulado.append(trecho);
                                                chunksTexto.incrementAndGet();
                                                if (!enviarEventoSse(emitter, emitterEncerrado, "chunk", Map.of("texto", trecho))) {
                                                    cancelarSubscription(subscriptionRef);
                                                }
                                            }
                                        },
                                        erroStream::set
                                );
                        subscriptionRef.set(subscription);

                        if (emitterEncerrado.get()) {
                            cancelarSubscription(subscriptionRef);
                        }

                        streamConcluido.await();

                        Throwable erro = erroStream.get();
                        if (erro != null) {
                            throw (erro instanceof Exception ex) ? ex : new RuntimeException(erro);
                        }

                        if (emitterEncerrado.get()) {
                            this.acaoPendenteService.descartarAcoesDoTurno();
                            restaurarHistorico(chaveMemoria, historicoAnterior);
                            log.info("Stream encerrado pelo cliente antes da conclusão | perfil={} | modulos={} | conversa={}",
                                    usuario.perfil(), modulos, id);
                            return;
                        }

                        long duracaoMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNs);
                        List<AcaoPendenteDTO> acoesPendentes = this.acaoPendenteService.coletarAcoesDoTurno();

                        if (textoAcumulado.toString().isBlank()) {
                            if (!acoesPendentes.isEmpty()) {
                                String fallback = "Preparei a alteração abaixo. Revise os detalhes e clique em Confirmar ou Cancelar:";
                                enviarEventoSse(emitter, emitterEncerrado, "chunk", Map.of("texto", fallback));
                                registrarMetricasStream(usuario.perfil(), id, modulos, duracaoMs, chunksTexto.get(),
                                        ultimoFinishReason.get(), ultimoUsage.get());
                                enviarEventoSse(emitter, emitterEncerrado, "done", Map.of(
                                        "conversaId", id,
                                        "erro", false,
                                        "acoesPendentes", acoesPendentes
                                ));
                                return;
                            }

                            this.acaoPendenteService.descartarAcoesDoTurno();
                            restaurarHistorico(chaveMemoria, historicoAnterior);
                            log.warn("Chat STREAM retornou texto vazio | perfil={} | modulos={} | conversa={} | tempo={}ms",
                                    usuario.perfil(), modulos, id, duracaoMs);
                            enviarEventoSse(emitter, emitterEncerrado, "error", Map.of(
                                    "conversaId", id,
                                    "mensagem", "Não recebi uma resposta válida do modelo de IA agora. Pode tentar enviar novamente?"
                            ));
                            return;
                        }

                        registrarMetricasStream(usuario.perfil(), id, modulos, duracaoMs, chunksTexto.get(),
                                ultimoFinishReason.get(), ultimoUsage.get());
                        enviarEventoSse(emitter, emitterEncerrado, "done", Map.of(
                                "conversaId", id,
                                "erro", false,
                                "acoesPendentes", acoesPendentes
                        ));
                    } catch (InterruptedException ex) {
                        Thread.currentThread().interrupt();
                        cancelarSubscription(subscriptionRef);
                        this.acaoPendenteService.descartarAcoesDoTurno();
                        restaurarHistorico(chaveMemoria, historicoAnterior);
                        log.info("Stream interrompido | perfil={} | modulos={} | conversa={}", usuario.perfil(), modulos, id);
                    } catch (Exception ex) {
                        cancelarSubscription(subscriptionRef);
                        long duracaoMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - inicioNs);
                        this.acaoPendenteService.descartarAcoesDoTurno();
                        restaurarHistorico(chaveMemoria, historicoAnterior);
                        log.error("Erro no stream do Gemini | perfil={} | modulos={} | conversa={} | tempo={}ms | erro={}",
                                usuario.perfil(), modulos, id, duracaoMs, ex.getMessage(), ex);
                        enviarEventoSse(emitter, emitterEncerrado, "error", Map.of(
                                "conversaId", id,
                                "mensagem", traduzirErroGemini(ex)
                        ));
                    } finally {
                        this.acaoPendenteService.finalizarTurno();
                        finalizarEmitterSeguro(emitter, emitterEncerrado);
                    }
                });
            } finally {
                SecurityContextHolder.clearContext();
            }
        });

        return emitter;
    }

    /**
     * Confirma e executa uma ação de escrita proposta anteriormente pela IA.
     */
    public ResultadoAcaoDTO confirmarAcao(String acaoId, UsuarioAutenticado usuario) {
        validarAcessoPerfil(usuario);
        return this.acaoPendenteService.confirmar(acaoId, usuario);
    }

    /**
     * Cancela uma ação de escrita proposta anteriormente pela IA sem alterar o banco.
     */
    public ResultadoAcaoDTO cancelarAcao(String acaoId, UsuarioAutenticado usuario) {
        validarAcessoPerfil(usuario);
        return this.acaoPendenteService.cancelar(acaoId, usuario);
    }

    /**
     * Remove o histórico e ações pendentes de uma conversa encerrada pelo usuário.
     */
    public void limparConversa(String conversaId, UsuarioAutenticado usuario) {
        validarAcessoPerfil(usuario);

        if (conversaId == null || conversaId.isBlank()) {
            return;
        }

        String chaveMemoria = chaveMemoria(usuario.uid(), conversaId.trim());
        lockService.executarComLockELimpar(chaveMemoria, () -> {
            this.chatMemory.clear(chaveMemoria);
            this.acaoPendenteService.limparPorConversa(chaveMemoria);
        });
    }

    /**
     * Limpeza periódica (a cada 15 min por padrão) para evitar acúmulo indefinido em RAM
     * de locks, históricos de conversas abandonadas (F5 / aba fechada) e ações pendentes expiradas.
     */
    @Scheduled(fixedDelayString = "${collina.chat.cleanup-interval-ms:900000}")
    public void limparRecursosExpirados() {
        int conversasRemovidas = lockService.limparInativas(TTL_CONVERSA_INATIVA, chave -> {
            this.chatMemory.clear(chave);
            this.acaoPendenteService.limparPorConversa(chave);
        });
        int acoesExpiradas = this.acaoPendenteService.limparExpiradas();
        if (conversasRemovidas > 0 || acoesExpiradas > 0) {
            log.info("Limpeza periódica do chat | conversasInativasRemovidas={} | acoesExpiradasRemovidas={}",
                    conversasRemovidas, acoesExpiradas);
        }
    }

    private void validarAcessoPerfil(UsuarioAutenticado usuario) {
        if (usuario == null || usuario.perfil() == null) {
            throw new AccessDeniedException("Usuário autenticado sem perfil definido para utilizar o assistente.");
        }
        if (moduloRoteador.modulosPermitidosPara(usuario.perfil()).isEmpty()) {
            throw new AccessDeniedException(
                    "A assistente Carollina AI não está habilitada para o perfil " + usuario.perfil().name() + ".");
        }
    }

    private ContextoPerfil montarContextoPerfil(UsuarioAutenticado usuario, Set<ChatModuloRoteador.ModuloChat> modulos) {
        Set<ChatModuloRoteador.ModuloChat> permitidos = moduloRoteador.modulosPermitidosPara(usuario.perfil());
        Set<ChatModuloRoteador.ModuloChat> ativos = java.util.EnumSet.noneOf(ChatModuloRoteador.ModuloChat.class);
        for (ChatModuloRoteador.ModuloChat m : modulos) {
            if (permitidos.contains(m)) {
                ativos.add(m);
            }
        }
        if (ativos.isEmpty()) {
            ativos.addAll(permitidos);
        }

        List<Object> beansFerramentas = new ArrayList<>();
        if (ativos.contains(ChatModuloRoteador.ModuloChat.ESTOQUE_PEDIDOS)) {
            beansFerramentas.add(pedidoChatTools);
            beansFerramentas.add(adminEstoqueChatTools);
        }
        if (ativos.contains(ChatModuloRoteador.ModuloChat.FINANCEIRO)) {
            beansFerramentas.add(adminFinanceiroChatTools);
        }
        if (ativos.contains(ChatModuloRoteador.ModuloChat.ESPACOS_RESERVAS)) {
            beansFerramentas.add(adminEspacosChatTools);
        }
        if (ativos.contains(ChatModuloRoteador.ModuloChat.CADASTROS)) {
            beansFerramentas.add(adminCadastrosChatTools);
        }

        List<ToolCallback> callbacks = Arrays.asList(ToolCallbacks.from(beansFerramentas.toArray()));
        if (usuario.perfil() != PerfilUsuarioEnum.ADMIN) {
            callbacks = callbacks.stream()
                    .filter(cb -> cb.getToolDefinition() == null
                            || !FERRAMENTAS_EXCLUSIVAS_ADMIN.contains(cb.getToolDefinition().name()))
                    .toList();
        }

        return new ContextoPerfil(
                montarPrompt(usuario, ativos, permitidos),
                callbacks
        );
    }

    private String chaveMemoria(String uid, String conversaId) {
        return uid + ":" + conversaId;
    }

    private String extrairTexto(ChatResponse response) {
        String bruto = extrairTextoBruto(response);
        return bruto.isEmpty() ? null : bruto.trim();
    }

    private String extrairTextoBruto(ChatResponse response) {
        if (response == null || response.getResults() == null || response.getResults().isEmpty()) {
            return "";
        }
        // O Gemini pode dividir uma única resposta em múltiplas Parts (cada Part vira uma Generation em getResults()).
        // Concatenar todas as Generations não-thought evita respostas cortadas no meio e preserva espaços no streaming.
        StringBuilder sb = new StringBuilder();
        for (Generation generation : response.getResults()) {
            if (generation == null || generation.getOutput() == null) {
                continue;
            }
            var output = generation.getOutput();
            if (output.getMetadata() != null
                    && Boolean.TRUE.equals(output.getMetadata().get("isThought"))) {
                continue;
            }
            String texto = output.getText();
            if (texto != null) {
                sb.append(texto);
            }
        }
        return sb.toString();
    }

    private boolean enviarEventoSse(
            SseEmitter emitter,
            AtomicBoolean emitterEncerrado,
            String nomeEvento,
            Object payload) {
        if (emitterEncerrado.get()) {
            return false;
        }
        synchronized (emitter) {
            if (emitterEncerrado.get()) {
                return false;
            }
            try {
                emitter.send(SseEmitter.event()
                        .name(nomeEvento)
                        .data(payload, MediaType.APPLICATION_JSON));
                return true;
            } catch (IOException | IllegalStateException ex) {
                emitterEncerrado.set(true);
                try {
                    emitter.complete();
                } catch (IllegalStateException ignored) {
                    // Emitter já encerrado pelo container servlet
                }
                log.debug("Falha ao enviar evento SSE '{}' (cliente desconectado): {}", nomeEvento, ex.getMessage());
                return false;
            }
        }
    }

    private void finalizarEmitterSeguro(SseEmitter emitter, AtomicBoolean emitterEncerrado) {
        synchronized (emitter) {
            if (emitterEncerrado.compareAndSet(false, true)) {
                try {
                    emitter.complete();
                } catch (IllegalStateException ex) {
                    log.debug("Emitter SSE já finalizado: {}", ex.getMessage());
                }
            }
        }
    }

    private void cancelarSubscription(AtomicReference<Disposable> subscriptionRef) {
        Disposable subscription = subscriptionRef.get();
        if (subscription != null && !subscription.isDisposed()) {
            subscription.dispose();
        }
    }

    private void registrarMetricasStream(
            PerfilUsuarioEnum perfil,
            String conversaId,
            Set<ChatModuloRoteador.ModuloChat> modulos,
            long duracaoMs,
            int chunksTexto,
            String finishReason,
            Usage usage) {
        if (usage != null) {
            log.info("Chat STREAM OK | perfil={} | modulos={} | conversa={} | tempo={}ms | chunks={} | finish={} | tokens(in={}, out={}, total={})",
                    perfil, modulos, conversaId, duracaoMs, chunksTexto, finishReason,
                    usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
        } else {
            log.info("Chat STREAM OK | perfil={} | modulos={} | conversa={} | tempo={}ms | chunks={} | finish={}",
                    perfil, modulos, conversaId, duracaoMs, chunksTexto, finishReason);
        }
    }

    private void registrarMetricas(
            PerfilUsuarioEnum perfil,
            String conversaId,
            Set<ChatModuloRoteador.ModuloChat> modulos,
            long duracaoMs,
            ChatResponse response) {
        Usage usage = (response != null && response.getMetadata() != null)
                ? response.getMetadata().getUsage()
                : null;
        int qtdPartes = (response != null && response.getResults() != null) ? response.getResults().size() : 0;
        String finishReason = (response != null && response.getResult() != null && response.getResult().getMetadata() != null)
                ? response.getResult().getMetadata().getFinishReason()
                : "UNKNOWN";

        if (usage != null) {
            log.info("Chat OK | perfil={} | modulos={} | conversa={} | tempo={}ms | partes={} | finish={} | tokens(in={}, out={}, total={})",
                    perfil, modulos, conversaId, duracaoMs, qtdPartes, finishReason,
                    usage.getPromptTokens(), usage.getCompletionTokens(), usage.getTotalTokens());
        } else {
            log.info("Chat OK | perfil={} | modulos={} | conversa={} | tempo={}ms | partes={} | finish={}",
                    perfil, modulos, conversaId, duracaoMs, qtdPartes, finishReason);
        }
    }

    private void restaurarHistorico(String chaveMemoria, List<Message> historicoAnterior) {
        this.chatMemory.clear(chaveMemoria);
        if (!historicoAnterior.isEmpty()) {
            this.chatMemory.add(chaveMemoria, historicoAnterior);
        }
    }

    private String traduzirErroGemini(Throwable ex) {
        String detalhe = concatenarMensagens(ex).toLowerCase();
        if (detalhe.contains("429") || detalhe.contains("resource_exhausted") || detalhe.contains("quota")) {
            return "Atingimos o limite temporário de requisições da API do Gemini (plano gratuito). Aguarde cerca de 30 a 60 segundos e tente novamente.";
        }
        if (detalhe.contains("503") || detalhe.contains("unavailable") || detalhe.contains("overloaded")) {
            return "O serviço do Gemini está temporariamente sobrecarregado. Aguarde alguns instantes e envie sua mensagem novamente.";
        }
        if (detalhe.contains("401") || detalhe.contains("403") || detalhe.contains("api key") || detalhe.contains("permission_denied")) {
            return "Falha de autenticação com a API do Gemini. Verifique se a variável de ambiente GEMINI_API_KEY está configurada e válida.";
        }
        if (detalhe.contains("timeout") || detalhe.contains("timed out")) {
            return "A resposta do Gemini demorou mais do que o esperado. Tente enviar uma pergunta mais direta novamente.";
        }
        return "Ocorreu uma instabilidade ao consultar a IA no momento. Tente enviar sua mensagem novamente.";
    }

    private String concatenarMensagens(Throwable ex) {
        StringBuilder sb = new StringBuilder();
        Throwable atual = ex;
        int limite = 6;
        while (atual != null && limite-- > 0) {
            if (atual.getMessage() != null) {
                sb.append(atual.getMessage()).append(' ');
            }
            atual = atual.getCause();
        }
        return sb.toString();
    }

    private String sanitizarParaPrompt(String valor, String fallback) {
        String origem = (valor != null && !valor.isBlank()) ? valor : fallback;
        if (origem == null) {
            return "Usuário";
        }
        String limpo = origem.replaceAll("[\\r\\n\\t]+", " ")
                .replaceAll("\\s{2,}", " ")
                .trim();
        if (limpo.length() > MAX_TAMANHO_NOME_PROMPT) {
            limpo = limpo.substring(0, MAX_TAMANHO_NOME_PROMPT);
        }
        return limpo.isEmpty() ? "Usuário" : limpo;
    }

    private String montarPrompt(
            UsuarioAutenticado usuario,
            Set<ChatModuloRoteador.ModuloChat> modulos,
            Set<ChatModuloRoteador.ModuloChat> permitidos) {
        String nome = sanitizarParaPrompt(usuario.nome(), usuario.email());
        String email = sanitizarParaPrompt(usuario.email(), "não informado");
        PerfilUsuarioEnum perfil = usuario.perfil();
        boolean ehAdmin = perfil == PerfilUsuarioEnum.ADMIN;
        LocalDate hojeDate = LocalDate.now(FUSO_BRASIL);
        String hoje = hojeDate.format(FORMATO_DATA);
        String hojeIso = hojeDate.toString();
        String competenciaAtual = YearMonth.from(hojeDate).toString();

        boolean temEstoque = modulos.contains(ChatModuloRoteador.ModuloChat.ESTOQUE_PEDIDOS);
        boolean temFinanceiro = modulos.contains(ChatModuloRoteador.ModuloChat.FINANCEIRO);
        boolean temEspacos = modulos.contains(ChatModuloRoteador.ModuloChat.ESPACOS_RESERVAS);
        boolean temCadastros = modulos.contains(ChatModuloRoteador.ModuloChat.CADASTROS);
        boolean temAlgumaEscrita = temEstoque || temEspacos;

        StringBuilder sb = new StringBuilder();
        sb.append("""
                Você é a Carollina AI, assistente virtual inteligente do Clube Collina.
                Data de hoje: %s (ISO: %s | Competência atual: %s).
                Usuário logado: %s (%s) — Perfil: %s.
                Atue com agilidade, precisão e cordialidade. NUNCA invente IDs ou valores que não vieram das ferramentas.
                """.formatted(hoje, hojeIso, competenciaAtual, nome, email, perfil.name()));

        if (temEstoque) {
            sb.append("""

                    Diretrizes de Estoque, Cardápio e Pedidos:
                    - Para localizar um produto pelo nome (ex: "coca", "agua"), use 'buscarProdutos'; para descobrir IDs de categorias, use 'listarCategorias'.
                    - Para o cardápio geral disponível (estoque > 0), use 'buscarProdutosDisponiveis'; por categoria, use 'buscarCardapioPorCategoria'. Ao exibir cardápio, não informe quantidades em estoque.
                    - Para catálogo completo (incluindo esgotados e saldo exato), use 'buscarTodosProdutos'.
                    - Para valor financeiro total do estoque (quantidade × preço), use 'consultarResumoValorEstoque' (nunca some de cabeça).
                    - Para itens acabando/baixo estoque, use 'consultarItensComEstoqueBaixo'; saldo detalhado -> 'consultarEstoqueProduto'; histórico de entradas/saídas -> 'consultarHistoricoMovimentacoes'.
                    - Para CRUD de produtos/categorias -> 'criarProduto', 'atualizarProduto', 'removerProduto', 'criarCategoria', 'editarCategoria', 'removerCategoria'.
                    - Para movimentações manuais de estoque (entrada/reposição/compra -> COMPRA_FORNECEDOR; saída para uso interno -> USO_INTERNO; perda/quebra -> PERDA_DANO) -> use 'registrarMovimentacaoEstoque' (gera card de confirmação; só pergunte antes se o tipo de saída ou a quantidade não estiverem claros). Para estoque mínimo -> 'atualizarEstoqueMinimo'.
                    - Para listar pedidos (status, datas YYYY-MM-DD ou cliente) -> 'listarPedidos' (em aberto -> status='AGUARDANDO_PAGAMENTO'; hoje -> dataInicio='%s', dataFim='%s').
                    - Para detalhes de pedido -> 'consultarPedido'; entregar pedido PAGO -> 'marcarPedidoComoEntregue'.
                    - Para criar pedido -> 'criarPedido' enviando todos os itens de uma vez e o parâmetro opcional 'cliente' (nome/e-mail) se for para outro usuário. Para editar/cancelar -> 'adicionarItemAoPedido', 'alterarQuantidadeItem', 'removerItemDoPedido', 'cancelarPedido'.
                    """.formatted(hojeIso, hojeIso));
        }

        if (temFinanceiro) {
            sb.append("""

                    Diretrizes do Módulo Financeiro (SOMENTE LEITURA):
                    - Saldo do clube -> 'consultarSaldoClube'
                    - Histórico de movimentações financeiras -> 'consultarHistoricoFinanceiro' (filtros opcionais: tipo, origem, situacao, dataInicio, dataFim)
                    - Fechamento financeiro mensal -> 'consultarRelatorioFechamento' (competência YYYY-MM, ex: '%s')
                    - Associados inadimplentes (mensalidades atrasadas) -> 'listarInadimplentes'
                    - Solicitações de gasto pendentes por prioridade -> 'listarSolicitacoesGasto'
                    - Mensalidades de um associado (por ID, CPF ou nome) -> 'consultarMensalidadesAssociado'
                    - Histórico de pagamentos de um associado -> 'consultarPagamentosAssociado'
                    - Detalhes de pagamento ou tentativas de mensalidade -> 'consultarDetalhesPagamento'
                    """.formatted(competenciaAtual));
        }

        if (temEspacos) {
            String linhaAcoesEspacos = ehAdmin
                    ? "- Ações rápidas (TODAS passam por confirmação obrigatória em card): alterar estado do espaço (ATIVO, EM_MANUTENCAO ou INATIVO) -> 'alterarEstadoEspaco'; cancelar reserva confirmada pelo ID (até o dia anterior à data de uso) -> 'cancelarReserva'; adicionar bloco de exatamente 2 horas (LIVRE, TREINO ou MANUTENCAO) -> 'adicionarBlocoHorario'; remover bloco sem reservas -> 'removerBlocoHorario'."
                    : "- Ações rápidas (TODAS passam por confirmação obrigatória em card): alterar estado do espaço (ATIVO, EM_MANUTENCAO ou INATIVO) -> 'alterarEstadoEspaco'; cancelar reserva confirmada pelo ID (até o dia anterior à data de uso) -> 'cancelarReserva'. Adicionar ou remover blocos de horário é restrito ao perfil ADMIN.";
            sb.append("""

                    Diretrizes de Espaços e Reservas:
                    - Listar espaços físicos e seus estados -> 'listarEspacos'; listar blocos de 2h de um espaço -> 'listarBlocosEspaco'.
                    - Disponibilidade de um espaço em uma data (YYYY-MM-DD; padrão hoje '%s') -> 'consultarDisponibilidadeEspaco'.
                    - Agenda consolidada de todos os espaços do dia (com reservas confirmadas e horários livres) -> 'consultarAgendaDoDia'.
                    - Reservas de um associado titular (por ID, CPF ou nome) -> 'listarReservasAssociado'.
                    %s
                    - Novas reservas só podem ser feitas pelo próprio associado titular (perfil ASSOCIADO), e cadastro/edição/remoção de espaços deve ser feito diretamente na tela de Espaços.
                    """.formatted(hojeIso, linhaAcoesEspacos));
        }

        if (temCadastros) {
            String linhaUsuarios = ehAdmin
                    ? "- Contas de acesso / usuários do sistema (filtros opcionais: perfil, status) -> 'listarUsuariosSistema'"
                    : "- Consulta de contas de acesso / usuários do sistema é restrita ao perfil ADMIN.";
            sb.append("""

                    Diretrizes do Módulo de Cadastros (SOMENTE LEITURA):
                    - Listar associados titulares (filtros opcionais: situacao, categoria, plano) -> 'listarAssociados'
                    - Ficha cadastral completa de um associado (por ID, CPF ou nome, incluindo plano e dependentes) -> 'consultarAssociado'
                    - Dependentes de um associado (filtro opcional de status ATIVO/INATIVO e cota restante do plano) -> 'listarDependentesAssociado'
                    - Auditoria da regra dos 21 anos (dependentes ativos vencidos ou próximos de completar 21 anos) -> 'consultarDependentesLimiteIdade'
                    - Planos do clube (mensalidades, limites e quantidade de titulares em cada plano) -> 'listarPlanos'
                    %s
                    """.formatted(linhaUsuarios));
        }

        sb.append("\nRegras invioláveis de segurança e estilo:\n");
        if (!ehAdmin) {
            sb.append("- ESCOPO DO PERFIL: o usuário logado tem perfil ")
                    .append(perfil.name())
                    .append(" com acesso apenas aos módulos: ")
                    .append(descreverModulosPermitidos(permitidos))
                    .append(". Se solicitar consultas ou ações de outros módulos ou operações restritas ao ADMIN, informe educadamente que o perfil atual não possui permissão.\n");
        }
        if (temAlgumaEscrita) {
            sb.append("- CONFIRMAÇÃO OBRIGATÓRIA: toda alteração no banco (estoque, pedidos, espaços, blocos ou cancelamento de reserva) passa por confirmação em card interativo. Quando uma ferramenta retornar AGUARDANDO CONFIRMAÇÃO, NUNCA diga que já foi salvo — explique brevemente a ação e peça ao usuário para clicar em Confirmar ou Cancelar no card abaixo.\n");
        }
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.FINANCEIRO) || permitidos.contains(ChatModuloRoteador.ModuloChat.ESTOQUE_PEDIDOS)) {
            sb.append("- SEGURANÇA FINANCEIRA: no módulo financeiro e em pagamentos, você realiza APENAS consultas (somente leitura). Você NÃO registra, edita, cancela nem confirma pagamentos, movimentações financeiras, gastos avulsos, solicitações de gasto, fechamentos ou mensalidades. Se solicitado, explique que por segurança alterações financeiras devem ser feitas diretamente nas telas do sistema (Financeiro / Pedidos).\n");
        }
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.CADASTROS)) {
            sb.append("- CADASTROS SOMENTE LEITURA: no módulo de cadastros (associados, dependentes, planos e contas de acesso/perfis), você realiza APENAS consultas. Você NÃO cadastra, edita, suspende, inativa nem altera perfis ou senhas de usuários. Se solicitado, oriente o usuário a realizar a alteração diretamente na tela de Cadastros.\n");
        }
        sb.append("""
                - Se alguma ferramenta retornar erro, explique com clareza ao usuário.
                - Responda de forma curta, direta e bem organizada em tópicos simples (evite tabelas Markdown largas ou textos extensos, pois a leitura é em um painel lateral).
                """);

        return sb.toString();
    }

    private String descreverModulosPermitidos(Set<ChatModuloRoteador.ModuloChat> permitidos) {
        List<String> nomes = new ArrayList<>();
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.ESTOQUE_PEDIDOS)) {
            nomes.add("Estoque e Pedidos");
        }
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.FINANCEIRO)) {
            nomes.add("Financeiro (somente leitura)");
        }
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.ESPACOS_RESERVAS)) {
            nomes.add("Espaços e Reservas");
        }
        if (permitidos.contains(ChatModuloRoteador.ModuloChat.CADASTROS)) {
            nomes.add("Cadastros (somente leitura)");
        }
        return String.join(", ", nomes);
    }
}
