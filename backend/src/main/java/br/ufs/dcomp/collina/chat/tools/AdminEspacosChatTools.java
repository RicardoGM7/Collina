package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.chat.service.ChatAcaoPendenteService;
import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.BlocoRequestDTO;
import br.ufs.dcomp.collina.dto.espacos.BlocoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.DisponibilidadeResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.DisponibilidadeResponseDTO.BlocoDisponibilidadeDTO;
import br.ufs.dcomp.collina.dto.espacos.EspacoResponseDTO;
import br.ufs.dcomp.collina.dto.espacos.ReservaResponseDTO;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.espacos.EstadoEspacoEnum;
import br.ufs.dcomp.collina.model.espacos.SituacaoBlocoEnum;
import br.ufs.dcomp.collina.model.espacos.StatusReservaEnum;
import br.ufs.dcomp.collina.model.espacos.TipoBlocoEnum;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.espacos.EspacoService;
import br.ufs.dcomp.collina.service.espacos.ReservaRegras;
import br.ufs.dcomp.collina.service.espacos.ReservaService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.FUSO_BRASIL;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarData;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.normalizarTexto;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.parseDataOpcional;

/**
 * Ferramentas do módulo de Espaços e Reservas para a Carollina AI (ADMIN e RECEPCAO).
 * - Consultas (leitura): executadas imediatamente (espaços, blocos de 2h, disponibilidade, agenda do dia, reservas de associado).
 * - Ações rápidas do dia a dia (escrita): alterar estado do espaço e cancelar reserva (ADMIN e RECEPCAO),
 *   e gerenciar blocos de horário (exclusivo ADMIN — UC-GE05). TODAS pré-validadas e registradas como
 *   ação pendente via ChatAcaoPendenteService (card de confirmação obrigatório).
 */
@Component
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPCAO')")
public class AdminEspacosChatTools {

    private static final Logger log = LoggerFactory.getLogger(AdminEspacosChatTools.class);
    private static final Pattern PADRAO_HORA = Pattern.compile("^([01]?\\d|2[0-3]):([0-5]\\d)$");

    private final EspacoService espacoService;
    private final ReservaService reservaService;
    private final AssociadoService associadoService;
    private final ChatAcaoPendenteService acaoPendenteService;
    private final Clock clock;

    @Autowired
    public AdminEspacosChatTools(
            EspacoService espacoService,
            ReservaService reservaService,
            AssociadoService associadoService,
            ChatAcaoPendenteService acaoPendenteService) {
        this(espacoService, reservaService, associadoService, acaoPendenteService, Clock.system(FUSO_BRASIL));
    }

    AdminEspacosChatTools(
            EspacoService espacoService,
            ReservaService reservaService,
            AssociadoService associadoService,
            ChatAcaoPendenteService acaoPendenteService,
            Clock clock) {
        this.espacoService = espacoService;
        this.reservaService = reservaService;
        this.associadoService = associadoService;
        this.acaoPendenteService = acaoPendenteService;
        this.clock = clock != null ? clock : Clock.system(FUSO_BRASIL);
    }

    // ==========================================
    // 1. Consultas de Espaços, Blocos e Reservas (Somente Leitura)
    // ==========================================

    @Tool(description = "Lista todos os espaços físicos cadastrados no clube (ativos, em manutenção e inativos), com ID, estado, acesso (público ou controlado), capacidade máxima, limite de convidados e se é de uso exclusivo para treino.")
    public String listarEspacos() {
        try {
            List<EspacoResponseDTO> espacos = espacoService.listar(PerfilUsuarioEnum.ADMIN).stream()
                    .filter(Objects::nonNull)
                    .toList();
            if (espacos.isEmpty()) {
                return "Nenhum espaço físico cadastrado no clube.";
            }

            long ativos = espacos.stream().filter(e -> e.estado() == EstadoEspacoEnum.ATIVO).count();
            long manutencao = espacos.stream().filter(e -> e.estado() == EstadoEspacoEnum.EM_MANUTENCAO).count();
            long inativos = espacos.stream().filter(e -> e.estado() == EstadoEspacoEnum.INATIVO).count();

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🏟️ === ESPAÇOS FÍSICOS DO CLUBE (%d total | %d ativo(s), %d em manutenção, %d inativo(s)) ===\n",
                    espacos.size(), ativos, manutencao, inativos));

            for (EspacoResponseDTO e : espacos) {
                String acesso = e.publico()
                        ? "Público (livre acesso)"
                        : String.format("Controlado (capacidade máx.: %s)",
                                e.capacidadeMaxima() != null ? e.capacidadeMaxima() : "-");
                sb.append(String.format("- Espaço #%d | %s | Estado: %s | %s | Limite de convidados: %d",
                        e.id(),
                        e.nome(),
                        formatarEstadoEspaco(e.estado()),
                        acesso,
                        e.limiteConvidados() != null ? e.limiteConvidados() : 0));
                if (e.usoExclusivoTreino()) {
                    sb.append(" | Uso exclusivo para treino (não reservável)");
                }
                sb.append("\n");
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarEspacos: {}", e.getMessage());
            return "Erro ao listar espaços do clube: " + e.getMessage();
        }
    }

    @Tool(description = "Lista os blocos de horário (de 2 horas) configurados para um espaço físico específico, com BlocoID, horário de início/fim e tipo (LIVRE, TREINO ou MANUTENCAO). Aceita ID numérico ou nome do espaço.")
    public String listarBlocosEspaco(
            @ToolParam(description = "ID numérico ou nome do espaço físico (ex: '1' ou 'Quadra de Tênis 01')") String espaco) {
        try {
            ResolucaoEspaco resolvido = resolverEspaco(espaco);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            EspacoResponseDTO e = resolvido.espaco();
            List<BlocoResponseDTO> blocos = espacoService.listarBlocos(PerfilUsuarioEnum.ADMIN, e.id()).stream()
                    .filter(Objects::nonNull)
                    .toList();

            if (blocos.isEmpty()) {
                return String.format("O espaço '%s' (Espaço #%d | Estado: %s) não possui blocos de horário configurados.",
                        e.nome(), e.id(), formatarEstadoEspaco(e.estado()));
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🕒 === BLOCOS DE HORÁRIO: %s (Espaço #%d | Estado: %s | %d bloco(s)) ===\n",
                    e.nome(), e.id(), formatarEstadoEspaco(e.estado()), blocos.size()));
            for (BlocoResponseDTO b : blocos) {
                sb.append(String.format("- Bloco #%d | %s às %s | Tipo: %s\n",
                        b.id(), b.horaInicio(), b.horaFim(), formatarTipoBloco(b.tipo())));
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarBlocosEspaco('{}'): {}", espaco, e.getMessage());
            return "Erro ao listar blocos de horário do espaço: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta a disponibilidade detalhada de um espaço físico em uma data específica (YYYY-MM-DD; se omitida, usa a data de hoje). Mostra todos os blocos com situação (LIVRE, OCUPADO, TREINO, MANUTENCAO) e, nos blocos ocupados, o ID da reserva e o associado titular.")
    public String consultarDisponibilidadeEspaco(
            @ToolParam(description = "ID numérico ou nome do espaço físico") String espaco,
            @ToolParam(required = false, description = "Data da consulta no formato YYYY-MM-DD (opcional; padrão: hoje)") String data) {
        try {
            ResolucaoEspaco resolvido = resolverEspaco(espaco);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            LocalDate dataAlvo = resolverDataOuHoje(data);
            EspacoResponseDTO e = resolvido.espaco();
            DisponibilidadeResponseDTO disp = espacoService.consultarDisponibilidade(PerfilUsuarioEnum.ADMIN, e.id(), dataAlvo);

            Map<Integer, ReservaResponseDTO> reservasPorBloco = mapearReservasDoEspacoNaData(e.id(), dataAlvo);

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📅 === DISPONIBILIDADE: %s (Espaço #%d) em %s ===\n",
                    e.nome(), e.id(), formatarData(dataAlvo)));
            sb.append(String.format("Estado do espaço: %s%s\n",
                    formatarEstadoEspaco(e.estado()),
                    e.usoExclusivoTreino() ? " | Uso exclusivo para treino" : ""));

            List<BlocoDisponibilidadeDTO> blocos = disp.blocos() != null ? disp.blocos() : List.of();
            if (blocos.isEmpty()) {
                sb.append("Nenhum bloco de horário configurado para este espaço.");
                return sb.toString().trim();
            }

            for (BlocoDisponibilidadeDTO b : blocos) {
                anexarLinhaDisponibilidade(sb, b, reservasPorBloco.get(b.blocoId()));
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarDisponibilidadeEspaco('{}', '{}'): {}", espaco, data, e.getMessage());
            return "Erro ao consultar disponibilidade do espaço: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta a agenda consolidada de TODOS os espaços do clube em uma data específica (YYYY-MM-DD; se omitida, usa a data de hoje), mostrando reservas confirmadas (com ID e titular) e horários livres/bloqueados por espaço.")
    public String consultarAgendaDoDia(
            @ToolParam(required = false, description = "Data da agenda no formato YYYY-MM-DD (opcional; padrão: hoje)") String data) {
        try {
            LocalDate dataAlvo = resolverDataOuHoje(data);
            List<EspacoResponseDTO> espacos = espacoService.listar(PerfilUsuarioEnum.ADMIN).stream()
                    .filter(Objects::nonNull)
                    .toList();

            if (espacos.isEmpty()) {
                return "Nenhum espaço físico cadastrado no clube.";
            }

            List<ReservaResponseDTO> confirmadas = reservaService.listarConfirmadasPorData(dataAlvo).stream()
                    .filter(Objects::nonNull)
                    .toList();

            Map<Integer, Map<Integer, ReservaResponseDTO>> reservasPorEspacoEBloco = new HashMap<>();
            for (ReservaResponseDTO r : confirmadas) {
                if (r.espacoId() != null && r.blocoId() != null) {
                    reservasPorEspacoEBloco
                            .computeIfAbsent(r.espacoId(), k -> new HashMap<>())
                            .put(r.blocoId(), r);
                }
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🗓️ === AGENDA DO CLUBE EM %s (%d reserva(s) confirmada(s) | %d espaço(s)) ===\n",
                    formatarData(dataAlvo), confirmadas.size(), espacos.size()));

            for (EspacoResponseDTO e : espacos) {
                DisponibilidadeResponseDTO disp = espacoService.consultarDisponibilidade(PerfilUsuarioEnum.ADMIN, e.id(), dataAlvo);
                List<BlocoDisponibilidadeDTO> blocos = disp.blocos() != null ? disp.blocos() : List.of();
                Map<Integer, ReservaResponseDTO> reservasEspaco = reservasPorEspacoEBloco.getOrDefault(e.id(), Map.of());

                sb.append(String.format("\n🏟️ %s (Espaço #%d | %s%s):\n",
                        e.nome(),
                        e.id(),
                        formatarEstadoEspaco(e.estado()),
                        e.usoExclusivoTreino() ? " | Exclusivo treino" : ""));

                if (blocos.isEmpty()) {
                    sb.append("  - Sem blocos de horário configurados.\n");
                    continue;
                }

                for (BlocoDisponibilidadeDTO b : blocos) {
                    sb.append("  ");
                    anexarLinhaDisponibilidade(sb, b, reservasEspaco.get(b.blocoId()));
                }
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarAgendaDoDia('{}'): {}", data, e.getMessage());
            return "Erro ao consultar agenda do dia: " + e.getMessage();
        }
    }

    @Tool(description = "Lista as reservas de espaços de um associado titular (confirmadas e canceladas), com ID da reserva, data, horário, espaço, status, convidados e dependente. Aceita ID numérico, CPF ou nome do associado.")
    public String listarReservasAssociado(
            @ToolParam(description = "ID numérico, CPF ou nome do associado titular") String associado) {
        try {
            ResolucaoAssociado resolvido = resolverAssociado(associado);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            AssociadoResponseDTO titular = resolvido.associado();
            List<ReservaResponseDTO> reservas = reservaService.listarPorAssociado(titular.id()).stream()
                    .filter(Objects::nonNull)
                    .toList();

            if (reservas.isEmpty()) {
                return String.format("Nenhuma reserva encontrada para %s (Associado #%d).",
                        nomeAssociado(titular), titular.id());
            }

            long confirmadas = reservas.stream().filter(r -> r.status() == StatusReservaEnum.CONFIRMADA).count();
            long canceladas = reservas.size() - confirmadas;

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("📋 === RESERVAS DE %s (Associado #%d | %d total: %d confirmada(s), %d cancelada(s)) ===\n",
                    nomeAssociado(titular), titular.id(), reservas.size(), confirmadas, canceladas));

            for (ReservaResponseDTO r : reservas) {
                sb.append(String.format("- Reserva #%d | %s (%s às %s) | %s | Status: %s | Convidados: %d",
                        r.id(),
                        formatarData(r.dataUso()),
                        r.horaInicio(),
                        r.horaFim(),
                        r.espacoNome(),
                        r.status(),
                        r.qtdConvidados() != null ? r.qtdConvidados() : 0));
                if (r.dependenteNome() != null && !r.dependenteNome().isBlank()) {
                    sb.append(" | Dependente: ").append(r.dependenteNome());
                }
                sb.append("\n");
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarReservasAssociado('{}'): {}", associado, e.getMessage());
            return "Erro ao consultar reservas do associado: " + e.getMessage();
        }
    }

    // ==========================================
    // 2. Ações Rápidas do Dia a Dia (Com Confirmação Obrigatória em Card)
    // ==========================================

    @Tool(description = "Prepara a alteração do estado operacional de um espaço físico (ATIVO, EM_MANUTENCAO ou INATIVO) para confirmação do administrador em card interativo. Não altera o banco até o administrador clicar em Confirmar.")
    public String alterarEstadoEspaco(
            @ToolParam(description = "ID numérico ou nome do espaço físico") String espaco,
            @ToolParam(description = "Novo estado do espaço: ATIVO, EM_MANUTENCAO ou INATIVO") String novoEstado) {
        try {
            ResolucaoEspaco resolvido = resolverEspaco(espaco);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            EstadoEspacoEnum estadoDestino = parseEstadoEspaco(novoEstado);
            EspacoResponseDTO e = resolvido.espaco();

            if (e.estado() == estadoDestino) {
                return String.format("O espaço '%s' (Espaço #%d) já está no estado %s. Nenhuma alteração necessária.",
                        e.nome(), e.id(), formatarEstadoEspaco(estadoDestino));
            }

            boolean critica = estadoDestino != EstadoEspacoEnum.ATIVO;
            String impacto;
            if (estadoDestino == EstadoEspacoEnum.ATIVO) {
                impacto = e.usoExclusivoTreino()
                        ? "Espaço reativado (observação: marcado como uso exclusivo para treino, portanto não aceita reservas)."
                        : "Espaço volta a ficar disponível para novas reservas de associados.";
            } else {
                impacto = "Bloqueia NOVAS reservas neste espaço; reservas já confirmadas permanecem mantidas.";
            }

            List<String> detalhes = List.of(
                    String.format("Espaço: #%d — %s", e.id(), e.nome()),
                    String.format("Estado: %s → %s", formatarEstadoEspaco(e.estado()), formatarEstadoEspaco(estadoDestino)),
                    "Impacto: " + impacto
            );

            Integer espacoId = e.id();
            String nomeEspaco = e.nome();
            return acaoPendenteService.proporAcao(
                    "Alterar estado do espaço",
                    String.format("%s: %s → %s", nomeEspaco, formatarEstadoEspaco(e.estado()), formatarEstadoEspaco(estadoDestino)),
                    detalhes,
                    critica,
                    () -> {
                        EspacoResponseDTO atualizado = espacoService.alterarEstado(espacoId, estadoDestino);
                        return String.format("Estado do espaço '%s' (#%d) alterado com sucesso para %s.",
                                atualizado.nome(), atualizado.id(), formatarEstadoEspaco(atualizado.estado()));
                    }
            );
        } catch (Exception e) {
            log.warn("Erro na tool alterarEstadoEspaco('{}', '{}'): {}", espaco, novoEstado, e.getMessage());
            return "Erro ao preparar alteração de estado do espaço: " + e.getMessage();
        }
    }

    @Tool(description = "Prepara o cancelamento de uma reserva confirmada (pelo reservaId) para confirmação do administrador em card interativo. Respeita o prazo de cancelamento (até o dia anterior à data de uso) e não altera o banco até o administrador clicar em Confirmar.")
    public String cancelarReserva(
            @ToolParam(description = "ID numérico da reserva a ser cancelada") Integer reservaId) {
        try {
            if (reservaId == null || reservaId <= 0) {
                return "Informe um ID numérico válido para a reserva que deseja cancelar.";
            }

            ReservaResponseDTO reserva = reservaService.buscarPorId(reservaId);
            if (reserva.status() != StatusReservaEnum.CONFIRMADA) {
                return String.format("A reserva #%d já está com status %s e não pode ser cancelada.",
                        reserva.id(), reserva.status());
            }

            ReservaRegras.validarPrazoCancelamento(reserva.dataUso(), LocalDate.now(clock));

            List<String> detalhes = new ArrayList<>();
            detalhes.add("Reserva: #" + reserva.id());
            detalhes.add("Espaço: " + reserva.espacoNome());
            detalhes.add(String.format("Data e horário: %s (%s às %s)",
                    formatarData(reserva.dataUso()), reserva.horaInicio(), reserva.horaFim()));
            detalhes.add(String.format("Titular: %s (Associado #%d)", reserva.titularNome(), reserva.titularId()));
            if (reserva.dependenteNome() != null && !reserva.dependenteNome().isBlank()) {
                detalhes.add("Dependente: " + reserva.dependenteNome());
            }
            detalhes.add("Convidados: " + (reserva.qtdConvidados() != null ? reserva.qtdConvidados() : 0));
            detalhes.add("Ação: CONFIRMADA → CANCELADA (o bloco de horário voltará a ficar livre)");

            String uidProposta = obterUidUsuarioLogado();
            PerfilUsuarioEnum perfilProposta = obterPerfilUsuarioLogado();
            return acaoPendenteService.proporAcao(
                    "Cancelar reserva #" + reserva.id(),
                    String.format("%s em %s (%s–%s) — %s",
                            reserva.espacoNome(),
                            formatarData(reserva.dataUso()),
                            reserva.horaInicio(),
                            reserva.horaFim(),
                            reserva.titularNome()),
                    detalhes,
                    true,
                    () -> {
                        String uidExecucao = obterUidUsuarioLogado();
                        if (uidExecucao == null) {
                            uidExecucao = uidProposta;
                        }
                        PerfilUsuarioEnum perfilExecucao = obterPerfilUsuarioLogado();
                        if (perfilExecucao == null) {
                            perfilExecucao = perfilProposta;
                        }
                        ReservaResponseDTO cancelada = reservaService.cancelar(perfilExecucao, uidExecucao, reservaId);
                        return String.format("Reserva #%d (%s em %s, %s às %s) cancelada com sucesso! O horário voltou a ficar disponível.",
                                cancelada.id(),
                                cancelada.espacoNome(),
                                formatarData(cancelada.dataUso()),
                                cancelada.horaInicio(),
                                cancelada.horaFim());
                    }
            );
        } catch (Exception e) {
            log.warn("Erro na tool cancelarReserva({}): {}", reservaId, e.getMessage());
            return "Erro ao preparar cancelamento da reserva: " + e.getMessage();
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Tool(description = "Prepara a criação de um novo bloco de horário (exatamente 2 horas, sem sobreposição) em um espaço físico para confirmação do administrador em card interativo. Tipos aceitos: LIVRE (padrão), TREINO ou MANUTENCAO. Não grava no banco até o administrador clicar em Confirmar.")
    public String adicionarBlocoHorario(
            @ToolParam(description = "ID numérico ou nome do espaço físico") String espaco,
            @ToolParam(description = "Horário de início no formato HH:mm (ex: '14:00')") String horaInicio,
            @ToolParam(description = "Horário de término no formato HH:mm, exatamente 2 horas após o início (ex: '16:00')") String horaFim,
            @ToolParam(required = false, description = "Tipo do bloco (opcional; padrão LIVRE): LIVRE, TREINO ou MANUTENCAO") String tipo) {
        try {
            ResolucaoEspaco resolvido = resolverEspaco(espaco);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            LocalTime inicio = parseHora(horaInicio, "horaInicio");
            LocalTime fim = parseHora(horaFim, "horaFim");
            ReservaRegras.validarDuracaoBloco(inicio, fim);
            TipoBlocoEnum tipoEnum = parseTipoBlocoOpcional(tipo);

            EspacoResponseDTO e = resolvido.espaco();
            List<BlocoResponseDTO> existentes = espacoService.listarBlocos(PerfilUsuarioEnum.ADMIN, e.id()).stream()
                    .filter(Objects::nonNull)
                    .toList();

            for (BlocoResponseDTO existente : existentes) {
                LocalTime iniExistente = LocalTime.parse(existente.horaInicio());
                LocalTime fimExistente = LocalTime.parse(existente.horaFim());
                if (ReservaRegras.blocosSeSobrepoem(inicio, fim, iniExistente, fimExistente)) {
                    return String.format(
                            "Não é possível adicionar o bloco %s–%s em '%s': ele se sobrepõe ao Bloco #%d (%s–%s | %s).",
                            inicio.format(BlocoResponseDTO.HORA),
                            fim.format(BlocoResponseDTO.HORA),
                            e.nome(),
                            existente.id(),
                            existente.horaInicio(),
                            existente.horaFim(),
                            formatarTipoBloco(existente.tipo()));
                }
            }

            String inicioFmt = inicio.format(BlocoResponseDTO.HORA);
            String fimFmt = fim.format(BlocoResponseDTO.HORA);
            Integer espacoId = e.id();
            String nomeEspaco = e.nome();

            List<String> detalhes = List.of(
                    String.format("Espaço: #%d — %s", espacoId, nomeEspaco),
                    String.format("Horário: %s às %s (2 horas)", inicioFmt, fimFmt),
                    "Tipo do bloco: " + formatarTipoBloco(tipoEnum)
            );

            return acaoPendenteService.proporAcao(
                    "Adicionar bloco de horário",
                    String.format("%s — %s às %s (%s)", nomeEspaco, inicioFmt, fimFmt, formatarTipoBloco(tipoEnum)),
                    detalhes,
                    false,
                    () -> {
                        BlocoResponseDTO criado = espacoService.adicionarBloco(
                                espacoId, new BlocoRequestDTO(inicioFmt, fimFmt, tipoEnum));
                        return String.format("Bloco #%d (%s às %s | %s) adicionado com sucesso ao espaço '%s'!",
                                criado.id(), criado.horaInicio(), criado.horaFim(),
                                formatarTipoBloco(criado.tipo()), nomeEspaco);
                    }
            );
        } catch (Exception e) {
            log.warn("Erro na tool adicionarBlocoHorario('{}', '{}', '{}', '{}'): {}",
                    espaco, horaInicio, horaFim, tipo, e.getMessage());
            return "Erro ao preparar criação do bloco de horário: " + e.getMessage();
        }
    }

    @PreAuthorize("hasRole('ADMIN')")
    @Tool(description = "Prepara a remoção de um bloco de horário de um espaço físico para confirmação do administrador em card interativo. Blocos que já possuem reservas registradas não podem ser removidos. Não altera o banco até o administrador clicar em Confirmar.")
    public String removerBlocoHorario(
            @ToolParam(description = "ID numérico ou nome do espaço físico") String espaco,
            @ToolParam(description = "ID numérico do bloco de horário a remover") Integer blocoId) {
        try {
            if (blocoId == null || blocoId <= 0) {
                return "Informe um ID numérico válido para o bloco de horário que deseja remover.";
            }

            ResolucaoEspaco resolvido = resolverEspaco(espaco);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            EspacoResponseDTO e = resolvido.espaco();
            List<BlocoResponseDTO> blocos = espacoService.listarBlocos(PerfilUsuarioEnum.ADMIN, e.id()).stream()
                    .filter(Objects::nonNull)
                    .toList();

            Optional<BlocoResponseDTO> alvoOpt = blocos.stream()
                    .filter(b -> blocoId.equals(b.id()))
                    .findFirst();

            if (alvoOpt.isEmpty()) {
                return String.format("Bloco #%d não encontrado no espaço '%s' (Espaço #%d). Use listarBlocosEspaco para conferir os blocos existentes.",
                        blocoId, e.nome(), e.id());
            }

            BlocoResponseDTO bloco = alvoOpt.get();
            if (espacoService.blocoPossuiReservas(blocoId)) {
                return String.format(
                        "Não é possível remover o Bloco #%d (%s às %s) de '%s' porque já existem reservas registradas para este bloco.",
                        bloco.id(), bloco.horaInicio(), bloco.horaFim(), e.nome());
            }

            Integer espacoId = e.id();
            String nomeEspaco = e.nome();
            List<String> detalhes = List.of(
                    String.format("Espaço: #%d — %s", espacoId, nomeEspaco),
                    String.format("Bloco: #%d (%s às %s)", bloco.id(), bloco.horaInicio(), bloco.horaFim()),
                    "Tipo: " + formatarTipoBloco(bloco.tipo()),
                    "Atenção: ação permanente (bloqueada se alguma reserva for registrada antes da confirmação)."
            );

            return acaoPendenteService.proporAcao(
                    "Remover bloco de horário #" + bloco.id(),
                    String.format("%s — %s às %s (%s)", nomeEspaco, bloco.horaInicio(), bloco.horaFim(), formatarTipoBloco(bloco.tipo())),
                    detalhes,
                    true,
                    () -> {
                        espacoService.removerBloco(espacoId, blocoId);
                        return String.format("Bloco #%d (%s às %s) removido com sucesso do espaço '%s'.",
                                blocoId, bloco.horaInicio(), bloco.horaFim(), nomeEspaco);
                    }
            );
        } catch (Exception e) {
            log.warn("Erro na tool removerBlocoHorario('{}', {}): {}", espaco, blocoId, e.getMessage());
            return "Erro ao preparar remoção do bloco de horário: " + e.getMessage();
        }
    }

    // ==========================================
    // Helpers internos
    // ==========================================

    private record ResolucaoEspaco(EspacoResponseDTO espaco, String mensagemErro) {
    }

    private record ResolucaoAssociado(AssociadoResponseDTO associado, String mensagemErro) {
    }

    private ResolucaoEspaco resolverEspaco(String termo) {
        if (termo == null || termo.isBlank()) {
            return new ResolucaoEspaco(null, "Informe o ID ou o nome do espaço físico.");
        }

        String limpo = termo.trim();
        if (limpo.matches("\\d{1,9}")) {
            try {
                Integer id = Integer.valueOf(limpo);
                return new ResolucaoEspaco(espacoService.buscarPorId(PerfilUsuarioEnum.ADMIN, id), null);
            } catch (Exception ignored) {
                // Segue para busca por nome caso o número não corresponda a um ID existente
            }
        }

        String termoNormalizado = normalizarTexto(limpo);
        if (termoNormalizado.isBlank()) {
            return new ResolucaoEspaco(null, "Informe um ID ou nome válido para o espaço físico.");
        }

        List<EspacoResponseDTO> todos = espacoService.listar(PerfilUsuarioEnum.ADMIN).stream()
                .filter(Objects::nonNull)
                .toList();

        List<EspacoResponseDTO> exatos = todos.stream()
                .filter(e -> normalizarTexto(e.nome()).equals(termoNormalizado))
                .toList();

        List<EspacoResponseDTO> encontrados = !exatos.isEmpty()
                ? exatos
                : todos.stream()
                        .filter(e -> normalizarTexto(e.nome()).contains(termoNormalizado))
                        .toList();

        if (encontrados.isEmpty()) {
            return new ResolucaoEspaco(null,
                    String.format("Nenhum espaço físico encontrado para '%s'. Use listarEspacos para ver os espaços cadastrados.", limpo));
        }

        if (encontrados.size() > 1) {
            StringBuilder sb = new StringBuilder();
            sb.append(String.format("Mais de um espaço corresponde a '%s'. Informe o ID ou o nome exato:\n", limpo));
            for (EspacoResponseDTO e : encontrados) {
                sb.append(String.format("- Espaço #%d: %s (%s)\n",
                        e.id(), e.nome(), formatarEstadoEspaco(e.estado())));
            }
            return new ResolucaoEspaco(null, sb.toString().trim());
        }

        return new ResolucaoEspaco(encontrados.get(0), null);
    }

    private ResolucaoAssociado resolverAssociado(String termo) {
        if (termo == null || termo.isBlank()) {
            return new ResolucaoAssociado(null, "Informe o ID, CPF ou nome do associado titular.");
        }

        String limpo = termo.trim();
        String apenasDigitos = limpo.replaceAll("\\D+", "");

        if (limpo.matches("\\d{1,9}")) {
            try {
                Integer id = Integer.valueOf(limpo);
                return new ResolucaoAssociado(associadoService.buscarPorId(id), null);
            } catch (Exception ignored) {
                // Segue para busca geral caso não seja ID existente
            }
        }

        if (apenasDigitos.length() == 11) {
            try {
                return new ResolucaoAssociado(associadoService.buscarPorCpf(apenasDigitos), null);
            } catch (Exception e) {
                return new ResolucaoAssociado(null, "Nenhum associado encontrado com o CPF informado.");
            }
        }

        String termoNormalizado = normalizarTexto(limpo);
        if (termoNormalizado.isBlank()) {
            return new ResolucaoAssociado(null, "Informe um ID, CPF ou nome válido do associado titular.");
        }

        List<AssociadoResponseDTO> todos = associadoService.listar(null).stream()
                .filter(Objects::nonNull)
                .toList();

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

    private Map<Integer, ReservaResponseDTO> mapearReservasDoEspacoNaData(Integer espacoId, LocalDate data) {
        Map<Integer, ReservaResponseDTO> mapa = new HashMap<>();
        for (ReservaResponseDTO r : reservaService.listarConfirmadasPorData(data)) {
            if (r != null && espacoId.equals(r.espacoId()) && r.blocoId() != null) {
                mapa.put(r.blocoId(), r);
            }
        }
        return mapa;
    }

    private void anexarLinhaDisponibilidade(StringBuilder sb, BlocoDisponibilidadeDTO b, ReservaResponseDTO reserva) {
        sb.append(String.format("- Bloco #%d | %s às %s | Situação: %s (Tipo: %s)",
                b.blocoId(),
                b.horaInicio(),
                b.horaFim(),
                formatarSituacaoBloco(b.situacao()),
                formatarTipoBloco(b.tipo())));
        if (reserva != null) {
            sb.append(String.format(" — Reserva #%d | Titular: %s | Convidados: %d",
                    reserva.id(),
                    reserva.titularNome(),
                    reserva.qtdConvidados() != null ? reserva.qtdConvidados() : 0));
            if (reserva.dependenteNome() != null && !reserva.dependenteNome().isBlank()) {
                sb.append(" | Dependente: ").append(reserva.dependenteNome());
            }
        }
        sb.append("\n");
    }

    private LocalDate resolverDataOuHoje(String data) {
        LocalDate parsed = parseDataOpcional(data, "data");
        return parsed != null ? parsed : LocalDate.now(clock);
    }

    private LocalTime parseHora(String valor, String campo) {
        if (valor == null || valor.isBlank()) {
            throw new IllegalArgumentException(
                    "O campo '" + campo + "' é obrigatório no formato HH:mm (ex: 08:00).");
        }
        Matcher matcher = PADRAO_HORA.matcher(valor.trim());
        if (!matcher.matches()) {
            throw new IllegalArgumentException(
                    String.format("Horário inválido para '%s': '%s'. Use o formato HH:mm (ex: 08:00).", campo, valor.trim()));
        }
        return LocalTime.of(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)));
    }

    private EstadoEspacoEnum parseEstadoEspaco(String valor) {
        String norm = normalizarTexto(valor);
        return switch (norm) {
            case "ativo", "ativa" -> EstadoEspacoEnum.ATIVO;
            case "em manutencao", "manutencao" -> EstadoEspacoEnum.EM_MANUTENCAO;
            case "inativo", "inativa" -> EstadoEspacoEnum.INATIVO;
            default -> throw new IllegalArgumentException(
                    String.format("Estado inválido: '%s'. Use: ATIVO, EM_MANUTENCAO ou INATIVO.",
                            valor != null ? valor.trim() : ""));
        };
    }

    private TipoBlocoEnum parseTipoBlocoOpcional(String valor) {
        if (valor == null || valor.isBlank()) {
            return TipoBlocoEnum.LIVRE;
        }
        String norm = normalizarTexto(valor);
        return switch (norm) {
            case "livre" -> TipoBlocoEnum.LIVRE;
            case "treino" -> TipoBlocoEnum.TREINO;
            case "manutencao", "em manutencao" -> TipoBlocoEnum.MANUTENCAO;
            default -> throw new IllegalArgumentException(
                    String.format("Tipo de bloco inválido: '%s'. Use: LIVRE, TREINO ou MANUTENCAO.", valor.trim()));
        };
    }

    private String formatarEstadoEspaco(EstadoEspacoEnum estado) {
        if (estado == null) return "-";
        return switch (estado) {
            case ATIVO -> "ATIVO";
            case EM_MANUTENCAO -> "EM MANUTENÇÃO";
            case INATIVO -> "INATIVO";
        };
    }

    private String formatarTipoBloco(TipoBlocoEnum tipo) {
        if (tipo == null) return "-";
        return switch (tipo) {
            case LIVRE -> "LIVRE";
            case TREINO -> "TREINO";
            case MANUTENCAO -> "MANUTENÇÃO";
        };
    }

    private String formatarSituacaoBloco(SituacaoBlocoEnum situacao) {
        if (situacao == null) return "-";
        return switch (situacao) {
            case LIVRE -> "LIVRE";
            case OCUPADO -> "OCUPADO";
            case TREINO -> "TREINO";
            case MANUTENCAO -> "MANUTENÇÃO";
        };
    }

    private String nomeAssociado(AssociadoResponseDTO a) {
        if (a != null && a.pessoa() != null && a.pessoa().nome() != null && !a.pessoa().nome().isBlank()) {
            return a.pessoa().nome().trim();
        }
        return "Associado #" + (a != null ? a.id() : "?");
    }

    private String obterUidUsuarioLogado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioAutenticado usuario) {
            return usuario.uid();
        }
        return null;
    }

    private PerfilUsuarioEnum obterPerfilUsuarioLogado() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UsuarioAutenticado usuario && usuario.perfil() != null) {
            return usuario.perfil();
        }
        return PerfilUsuarioEnum.ADMIN;
    }
}
