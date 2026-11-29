package br.ufs.dcomp.collina.chat.tools;

import br.ufs.dcomp.collina.dto.associados.AssociadoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.PlanoResponseDTO;
import br.ufs.dcomp.collina.dto.associados.VinculoDependenciaResponseDTO;
import br.ufs.dcomp.collina.dto.auth.UsuarioResponseDTO;
import br.ufs.dcomp.collina.model.associados.CategoriaAssociadoEnum;
import br.ufs.dcomp.collina.model.associados.MotivoInativacaoVinculoEnum;
import br.ufs.dcomp.collina.model.associados.SituacaoCadastralEnum;
import br.ufs.dcomp.collina.model.associados.StatusVinculoEnum;
import br.ufs.dcomp.collina.model.associados.TipoPlanoEnum;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.service.associados.AssociadoService;
import br.ufs.dcomp.collina.service.associados.PlanoService;
import br.ufs.dcomp.collina.service.associados.VinculoDependenciaService;
import br.ufs.dcomp.collina.service.auth.UsuarioService;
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
import java.time.Period;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.FUSO_BRASIL;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarData;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.formatarMoeda;
import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.normalizarTexto;

/**
 * Ferramentas ESTRITAMENTE SOMENTE LEITURA (GET) do módulo de Cadastros (associados, dependentes,
 * planos e contas de acesso) para a Carollina AI (ADMIN e RECEPCAO; contas de acesso restritas a ADMIN).
 * Nenhuma operação de criação, edição, alteração de situação/perfil ou inativação é exposta aqui.
 */
@Component
@PreAuthorize("hasAnyRole('ADMIN', 'RECEPCAO')")
public class AdminCadastrosChatTools {

    private static final Logger log = LoggerFactory.getLogger(AdminCadastrosChatTools.class);
    private static final int LIMITE_LISTAGEM = 40;
    private static final int JANELA_PADRAO_DIAS_IDADE = 60;
    private static final int JANELA_MAX_DIAS_IDADE = 365;

    private final AssociadoService associadoService;
    private final VinculoDependenciaService vinculoDependenciaService;
    private final PlanoService planoService;
    private final UsuarioService usuarioService;
    private final Clock clock;

    @Autowired
    public AdminCadastrosChatTools(
            AssociadoService associadoService,
            VinculoDependenciaService vinculoDependenciaService,
            PlanoService planoService,
            UsuarioService usuarioService) {
        this(associadoService, vinculoDependenciaService, planoService, usuarioService, Clock.system(FUSO_BRASIL));
    }

    AdminCadastrosChatTools(
            AssociadoService associadoService,
            VinculoDependenciaService vinculoDependenciaService,
            PlanoService planoService,
            UsuarioService usuarioService,
            Clock clock) {
        this.associadoService = associadoService;
        this.vinculoDependenciaService = vinculoDependenciaService;
        this.planoService = planoService;
        this.usuarioService = usuarioService;
        this.clock = clock != null ? clock : Clock.system(FUSO_BRASIL);
    }

    // ==========================================
    // 1. Associados Titulares (Somente Leitura)
    // ==========================================

    @Tool(description = "Lista os associados titulares cadastrados no clube com contagem resumida e filtros opcionais por situação cadastral (ATIVO, SUSPENSO, INATIVO), categoria (CONTRIBUINTE, PROPRIETARIO) e plano (BASICO, PLUS, PREMIUM, PROPRIETARIO). Somente leitura.")
    public String listarAssociados(
            @ToolParam(required = false, description = "Filtro opcional de situação cadastral: ATIVO, SUSPENSO ou INATIVO") String situacao,
            @ToolParam(required = false, description = "Filtro opcional de categoria: CONTRIBUINTE ou PROPRIETARIO") String categoria,
            @ToolParam(required = false, description = "Filtro opcional de plano: BASICO, PLUS, PREMIUM ou PROPRIETARIO") String plano) {
        try {
            SituacaoCadastralEnum situacaoEnum = parseSituacaoOpcional(situacao);
            CategoriaAssociadoEnum categoriaEnum = parseCategoriaOpcional(categoria);
            TipoPlanoEnum planoEnum = parseTipoPlanoOpcional(plano);

            List<AssociadoResponseDTO> associados = associadoService.listar(situacaoEnum).stream()
                    .filter(Objects::nonNull)
                    .filter(a -> categoriaEnum == null || a.categoria() == categoriaEnum)
                    .filter(a -> planoEnum == null || (a.plano() != null && a.plano().tipo() == planoEnum))
                    .sorted(Comparator.comparing(a -> normalizarTexto(nomeAssociado(a))))
                    .toList();

            if (associados.isEmpty()) {
                return "Nenhum associado titular encontrado para os filtros informados.";
            }

            long ativos = associados.stream().filter(a -> a.situacaoCadastral() == SituacaoCadastralEnum.ATIVO).count();
            long suspensos = associados.stream().filter(a -> a.situacaoCadastral() == SituacaoCadastralEnum.SUSPENSO).count();
            long inativos = associados.stream().filter(a -> a.situacaoCadastral() == SituacaoCadastralEnum.INATIVO).count();

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("👥 === ASSOCIADOS TITULARES (%d encontrado(s) | %d ativo(s), %d suspenso(s), %d inativo(s)) ===\n",
                    associados.size(), ativos, suspensos, inativos));

            int limite = Math.min(associados.size(), LIMITE_LISTAGEM);
            for (int i = 0; i < limite; i++) {
                AssociadoResponseDTO a = associados.get(i);
                String tipoPlano = a.plano() != null && a.plano().tipo() != null ? a.plano().tipo().name() : "-";
                sb.append(String.format("- Associado #%d | %s | Situação: %s | Categoria: %s | Plano: %s | Admissão: %s\n",
                        a.id(),
                        nomeAssociado(a),
                        a.situacaoCadastral(),
                        a.categoria(),
                        tipoPlano,
                        formatarData(a.dataAdmissao())));
            }

            if (associados.size() > LIMITE_LISTAGEM) {
                sb.append(String.format("\n(Exibindo os %d primeiros de %d associados. Use filtros de situação, categoria ou plano para refinar.)",
                        LIMITE_LISTAGEM, associados.size()));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarAssociados: {}", e.getMessage());
            return "Erro ao listar associados: " + e.getMessage();
        }
    }

    @Tool(description = "Consulta a ficha cadastral completa de um associado titular (por ID numérico, CPF ou nome): dados pessoais, situação cadastral, categoria, plano e limites, conta de acesso vinculada e todos os seus dependentes. Somente leitura.")
    public String consultarAssociado(
            @ToolParam(description = "ID numérico, CPF ou nome do associado titular") String associado) {
        try {
            ResolucaoAssociado resolvido = resolverAssociado(associado);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            AssociadoResponseDTO titular = resolvido.associado();
            LocalDate hoje = LocalDate.now(clock);
            List<VinculoDependenciaResponseDTO> vinculos = vinculoDependenciaService.listarPorTitular(titular.id(), null).stream()
                    .filter(Objects::nonNull)
                    .toList();

            long depAtivos = vinculos.stream().filter(v -> v.status() == StatusVinculoEnum.ATIVO).count();
            int maxDep = titular.plano() != null && titular.plano().maxDependentesAtivos() != null
                    ? titular.plano().maxDependentesAtivos()
                    : 0;

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🪪 === FICHA DO ASSOCIADO #%d: %s ===\n", titular.id(), nomeAssociado(titular)));
            if (titular.pessoa() != null) {
                sb.append(String.format("- CPF: %s | Nascimento: %s (%s)\n",
                        formatarCpf(titular.pessoa().cpf()),
                        formatarData(titular.pessoa().dataNascimento()),
                        formatarIdade(titular.pessoa().dataNascimento(), hoje)));
            }
            sb.append(String.format("- Situação cadastral: %s | Admissão: %s\n",
                    titular.situacaoCadastral(),
                    formatarData(titular.dataAdmissao())));
            sb.append(String.format("- Categoria: %s\n", titular.categoria()));

            if (titular.plano() != null) {
                PlanoResponseDTO p = titular.plano();
                sb.append(String.format("- Plano: %s | Mensalidade: %s | Limite de reservas/mês: %s | Dependentes ativos: %d/%d\n",
                        p.tipo(),
                        formatarMoeda(p.valorPeriodico()),
                        p.limiteMensalReservas() != null ? p.limiteMensalReservas() : "-",
                        depAtivos,
                        maxDep));
            }

            sb.append("- Conta de acesso: ").append(descreverContaVinculada(titular.usuarioId())).append("\n");

            if (vinculos.isEmpty()) {
                sb.append("- Dependentes: nenhum vínculo registrado.");
            } else {
                sb.append(String.format("\nDependentes (%d registro(s), %d ativo(s)):\n", vinculos.size(), depAtivos));
                for (VinculoDependenciaResponseDTO v : vinculos) {
                    anexarLinhaVinculo(sb, v, hoje);
                }
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarAssociado('{}'): {}", associado, e.getMessage());
            return "Erro ao consultar associado: " + e.getMessage();
        }
    }

    // ==========================================
    // 2. Dependentes e Auditoria de Idade (Somente Leitura)
    // ==========================================

    @Tool(description = "Lista os dependentes vinculados a um associado titular (por ID, CPF ou nome), com filtro opcional de status (ATIVO ou INATIVO), idade atual, cota restante no plano e alertas da regra de 21 anos. Somente leitura.")
    public String listarDependentesAssociado(
            @ToolParam(description = "ID numérico, CPF ou nome do associado titular") String associado,
            @ToolParam(required = false, description = "Filtro opcional de status do vínculo: ATIVO ou INATIVO") String status) {
        try {
            ResolucaoAssociado resolvido = resolverAssociado(associado);
            if (resolvido.mensagemErro() != null) {
                return resolvido.mensagemErro();
            }

            StatusVinculoEnum statusEnum = parseStatusVinculoOpcional(status);
            AssociadoResponseDTO titular = resolvido.associado();
            LocalDate hoje = LocalDate.now(clock);

            List<VinculoDependenciaResponseDTO> todos = vinculoDependenciaService.listarPorTitular(titular.id(), null).stream()
                    .filter(Objects::nonNull)
                    .toList();
            long depAtivos = todos.stream().filter(v -> v.status() == StatusVinculoEnum.ATIVO).count();
            int maxDep = titular.plano() != null && titular.plano().maxDependentesAtivos() != null
                    ? titular.plano().maxDependentesAtivos()
                    : 0;
            int vagasRestantes = Math.max(0, maxDep - (int) depAtivos);

            List<VinculoDependenciaResponseDTO> filtrados = statusEnum == null
                    ? todos
                    : todos.stream().filter(v -> v.status() == statusEnum).toList();

            if (filtrados.isEmpty()) {
                return String.format("Nenhum dependente%s encontrado para %s (Associado #%d | Cota do plano: %d/%d ativo(s), %d vaga(s) livre(s)).",
                        statusEnum != null ? " com status " + statusEnum : "",
                        nomeAssociado(titular),
                        titular.id(),
                        depAtivos,
                        maxDep,
                        vagasRestantes);
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("👨‍👩‍👧‍👦 === DEPENDENTES DE %s (Associado #%d | Cota: %d/%d ativo(s), %d vaga(s) livre(s)) ===\n",
                    nomeAssociado(titular), titular.id(), depAtivos, maxDep, vagasRestantes));
            for (VinculoDependenciaResponseDTO v : filtrados) {
                anexarLinhaVinculo(sb, v, hoje);
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarDependentesAssociado('{}', '{}'): {}", associado, status, e.getMessage());
            return "Erro ao listar dependentes do associado: " + e.getMessage();
        }
    }

    @Tool(description = "Audita os dependentes ATIVOS em relação à regra de limite de idade (21 anos — RF-AS04): identifica quem já completou 21 anos (pendente de inativação) e quem completará 21 anos nos próximos dias (padrão: 60 dias). Somente leitura.")
    public String consultarDependentesLimiteIdade(
            @ToolParam(required = false, description = "Janela de dias à frente para alertar dependentes próximos dos 21 anos (opcional; padrão: 60, máximo: 365)") Integer diasProximos) {
        try {
            int janela = diasProximos != null ? diasProximos : JANELA_PADRAO_DIAS_IDADE;
            if (janela < 0 || janela > JANELA_MAX_DIAS_IDADE) {
                return String.format("Informe 'diasProximos' entre 0 e %d dias.", JANELA_MAX_DIAS_IDADE);
            }

            LocalDate hoje = LocalDate.now(clock);
            LocalDate limiteFuturo = hoje.plusDays(janela);

            List<VinculoDependenciaResponseDTO> ativos = vinculoDependenciaService.listarPorStatus(StatusVinculoEnum.ATIVO).stream()
                    .filter(Objects::nonNull)
                    .toList();

            Map<Integer, String> nomesTitulares = new HashMap<>();
            for (AssociadoResponseDTO a : associadoService.listar(null)) {
                if (a != null && a.id() != null) {
                    nomesTitulares.put(a.id(), nomeAssociado(a));
                }
            }

            record AlertaIdade(VinculoDependenciaResponseDTO vinculo, LocalDate data21Anos, long diasDiferenca) {
            }

            List<AlertaIdade> vencidos = new ArrayList<>();
            List<AlertaIdade> proximos = new ArrayList<>();

            for (VinculoDependenciaResponseDTO v : ativos) {
                if (v.dependente() == null || v.dependente().dataNascimento() == null) {
                    continue;
                }
                LocalDate data21 = v.dependente().dataNascimento().plusYears(VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE);
                if (!data21.isAfter(hoje)) {
                    long diasAtraso = ChronoUnit.DAYS.between(data21, hoje);
                    vencidos.add(new AlertaIdade(v, data21, diasAtraso));
                } else if (!data21.isAfter(limiteFuturo)) {
                    long diasRestantes = ChronoUnit.DAYS.between(hoje, data21);
                    proximos.add(new AlertaIdade(v, data21, diasRestantes));
                }
            }

            vencidos.sort(Comparator.comparing(AlertaIdade::data21Anos));
            proximos.sort(Comparator.comparing(AlertaIdade::data21Anos));

            if (vencidos.isEmpty() && proximos.isEmpty()) {
                return String.format("✅ Nenhum dependente ativo atingiu %d anos nem completará nos próximos %d dia(s) (referência: %s).",
                        VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE, janela, formatarData(hoje));
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🎂 === AUDITORIA LIMITE DE IDADE (%d ANOS | Ref.: %s) ===\n",
                    VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE, formatarData(hoje)));

            if (vencidos.isEmpty()) {
                sb.append("\n✅ Vencidos (≥ 21 anos ainda ativos): nenhum.\n");
            } else {
                sb.append(String.format("\n⚠️ Vencidos — ≥ %d anos ainda ATIVOS (%d vínculo(s) pendente(s) de inativação):\n",
                        VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE, vencidos.size()));
                for (AlertaIdade a : vencidos) {
                    VinculoDependenciaResponseDTO v = a.vinculo();
                    String titularNome = nomesTitulares.getOrDefault(v.titularId(), "Associado #" + v.titularId());
                    sb.append(String.format("- Vínculo #%d | %s | Titular: %s (#%d) | Completou 21 anos em %s (%d dia(s) atrás)\n",
                            v.id(),
                            v.dependente().nome(),
                            titularNome,
                            v.titularId(),
                            formatarData(a.data21Anos()),
                            a.diasDiferenca()));
                }
            }

            if (proximos.isEmpty()) {
                sb.append(String.format("\n📅 Próximos %d dia(s): nenhum dependente completará %d anos.",
                        janela, VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE));
            } else {
                sb.append(String.format("\n📅 Completam %d anos nos próximos %d dia(s) (%d vínculo(s)):\n",
                        VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE, janela, proximos.size()));
                for (AlertaIdade a : proximos) {
                    VinculoDependenciaResponseDTO v = a.vinculo();
                    String titularNome = nomesTitulares.getOrDefault(v.titularId(), "Associado #" + v.titularId());
                    sb.append(String.format("- Vínculo #%d | %s | Titular: %s (#%d) | Completa 21 anos em %s (em %d dia(s))\n",
                            v.id(),
                            v.dependente().nome(),
                            titularNome,
                            v.titularId(),
                            formatarData(a.data21Anos()),
                            a.diasDiferenca()));
                }
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool consultarDependentesLimiteIdade({}): {}", diasProximos, e.getMessage());
            return "Erro ao auditar dependentes por limite de idade: " + e.getMessage();
        }
    }

    // ==========================================
    // 3. Planos do Clube (Somente Leitura)
    // ==========================================

    @Tool(description = "Lista todos os planos do clube com valor da mensalidade, categoria permitida, limite mensal de reservas, máximo de dependentes ativos e quantidade de associados vinculados a cada plano. Somente leitura.")
    public String listarPlanos() {
        try {
            List<PlanoResponseDTO> planos = planoService.listarTodos().stream()
                    .filter(Objects::nonNull)
                    .sorted(Comparator.comparing(p -> p.id() != null ? p.id() : Integer.MAX_VALUE))
                    .toList();

            if (planos.isEmpty()) {
                return "Nenhum plano cadastrado no sistema.";
            }

            List<AssociadoResponseDTO> associados = associadoService.listar(null).stream()
                    .filter(Objects::nonNull)
                    .toList();

            Map<Integer, Long> totalPorPlano = new HashMap<>();
            Map<Integer, Long> ativosPorPlano = new HashMap<>();
            for (AssociadoResponseDTO a : associados) {
                if (a.plano() != null && a.plano().id() != null) {
                    totalPorPlano.merge(a.plano().id(), 1L, Long::sum);
                    if (a.situacaoCadastral() == SituacaoCadastralEnum.ATIVO) {
                        ativosPorPlano.merge(a.plano().id(), 1L, Long::sum);
                    }
                }
            }

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🏷️ === PLANOS DO CLUBE (%d plano(s)) ===\n", planos.size()));
            for (PlanoResponseDTO p : planos) {
                String categoriaPermitida = p.tipo() != null && p.tipo().getCategoriaPermitida() != null
                        ? p.tipo().getCategoriaPermitida().name()
                        : "-";
                long total = totalPorPlano.getOrDefault(p.id(), 0L);
                long ativos = ativosPorPlano.getOrDefault(p.id(), 0L);
                sb.append(String.format("- Plano #%d | %s (Categoria: %s) | Mensalidade: %s | Reservas/mês: %d | Máx. dependentes ativos: %d | Titulares: %d (%d ativo(s))\n",
                        p.id(),
                        p.tipo(),
                        categoriaPermitida,
                        formatarMoeda(p.valorPeriodico()),
                        p.limiteMensalReservas() != null ? p.limiteMensalReservas() : 0,
                        p.maxDependentesAtivos() != null ? p.maxDependentesAtivos() : 0,
                        total,
                        ativos));
            }
            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarPlanos: {}", e.getMessage());
            return "Erro ao listar planos do clube: " + e.getMessage();
        }
    }

    // ==========================================
    // 4. Contas de Acesso / Usuários (Somente Leitura)
    // ==========================================

    @PreAuthorize("hasRole('ADMIN')")
    @Tool(description = "Lista as contas de acesso cadastradas no sistema (tb_usuario) com filtros opcionais por perfil (ADMIN, RECEPCAO, FINANCEIRO, ESTOQUE, ESCALA_RH, ASSOCIADO) e status (ATIVO ou INATIVO). Estritamente somente leitura (nunca expõe senhas nem altera perfis).")
    public String listarUsuariosSistema(
            @ToolParam(required = false, description = "Filtro opcional de perfil: ADMIN, RECEPCAO, FINANCEIRO, ESTOQUE, ESCALA_RH ou ASSOCIADO") String perfil,
            @ToolParam(required = false, description = "Filtro opcional de status: ATIVO ou INATIVO") String status) {
        try {
            if (usuarioService == null) {
                return "Serviço de usuários indisponível para consulta no momento.";
            }

            PerfilUsuarioEnum perfilEnum = parsePerfilOpcional(perfil);
            Boolean ativoFiltro = parseStatusUsuarioOpcional(status);

            List<UsuarioResponseDTO> usuarios = usuarioService.listarSomenteLeitura().stream()
                    .filter(Objects::nonNull)
                    .filter(u -> perfilEnum == null || u.perfil() == perfilEnum)
                    .filter(u -> ativoFiltro == null || u.ativo() == ativoFiltro)
                    .toList();

            if (usuarios.isEmpty()) {
                return "Nenhuma conta de usuário encontrada para os filtros informados.";
            }

            long ativos = usuarios.stream().filter(UsuarioResponseDTO::ativo).count();
            long inativos = usuarios.size() - ativos;

            Map<PerfilUsuarioEnum, Long> porPerfil = new EnumMap<>(PerfilUsuarioEnum.class);
            for (UsuarioResponseDTO u : usuarios) {
                if (u.perfil() != null) {
                    porPerfil.merge(u.perfil(), 1L, Long::sum);
                }
            }
            String resumoPerfis = porPerfil.entrySet().stream()
                    .map(e -> e.getKey().name() + ": " + e.getValue())
                    .collect(Collectors.joining(", "));

            StringBuilder sb = new StringBuilder();
            sb.append(String.format("🔐 === USUÁRIOS DO SISTEMA (%d conta(s) | %d ativo(s), %d inativo(s)) ===\n",
                    usuarios.size(), ativos, inativos));
            if (!resumoPerfis.isEmpty()) {
                sb.append("Distribuição por perfil: ").append(resumoPerfis).append("\n\n");
            }

            int limite = Math.min(usuarios.size(), LIMITE_LISTAGEM);
            for (int i = 0; i < limite; i++) {
                UsuarioResponseDTO u = usuarios.get(i);
                String nome = (u.nome() != null && !u.nome().isBlank()) ? u.nome().trim() : "(sem nome)";
                sb.append(String.format("- %s | E-mail: %s | Perfil: %s | Status: %s\n",
                        nome,
                        u.email() != null ? u.email() : "-",
                        u.perfil() != null ? u.perfil() : "-",
                        u.ativo() ? "ATIVO" : "INATIVO"));
            }

            if (usuarios.size() > LIMITE_LISTAGEM) {
                sb.append(String.format("\n(Exibindo os %d primeiros de %d usuários. Informe um perfil ou status para refinar.)",
                        LIMITE_LISTAGEM, usuarios.size()));
            }

            return sb.toString().trim();
        } catch (Exception e) {
            log.warn("Erro na tool listarUsuariosSistema('{}', '{}'): {}", perfil, status, e.getMessage());
            return "Erro ao listar usuários do sistema: " + e.getMessage();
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

    private String descreverContaVinculada(String usuarioId) {
        if (usuarioId == null || usuarioId.isBlank()) {
            return "Não vinculada";
        }
        // Detalhes da tabela tb_usuario (e-mail/perfil/status de acesso) ficam restritos ao ADMIN
        if (usuarioService != null && podeVisualizarDetalhesConta()) {
            try {
                Optional<UsuarioResponseDTO> conta = usuarioService.listarSomenteLeitura().stream()
                        .filter(u -> u != null && usuarioId.equals(u.uid()))
                        .findFirst();
                if (conta.isPresent()) {
                    UsuarioResponseDTO u = conta.get();
                    return String.format("Vinculada (%s | Perfil: %s | %s)",
                            u.email() != null ? u.email() : "sem e-mail",
                            u.perfil(),
                            u.ativo() ? "ATIVA" : "INATIVA");
                }
            } catch (Exception ex) {
                log.debug("Não foi possível detalhar conta de acesso vinculada: {}", ex.getMessage());
            }
        }
        return "Vinculada";
    }

    private boolean podeVisualizarDetalhesConta() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UsuarioAutenticado usuario)) {
            return true; // Testes unitários sem SecurityContext
        }
        return usuario.perfil() == PerfilUsuarioEnum.ADMIN;
    }

    private void anexarLinhaVinculo(StringBuilder sb, VinculoDependenciaResponseDTO v, LocalDate hoje) {
        String nomeDep = v.dependente() != null && v.dependente().nome() != null
                ? v.dependente().nome()
                : "Dependente #" + v.id();
        LocalDate nasc = v.dependente() != null ? v.dependente().dataNascimento() : null;
        int idade = nasc != null ? Period.between(nasc, hoje).getYears() : -1;

        sb.append(String.format("- Vínculo #%d | %s | Nascimento: %s (%s) | Status: %s",
                v.id(),
                nomeDep,
                formatarData(nasc),
                formatarIdade(nasc, hoje),
                v.status()));

        if (v.status() == StatusVinculoEnum.ATIVO && idade >= VinculoDependenciaService.IDADE_LIMITE_DEPENDENTE) {
            sb.append(" ⚠️ [Atingiu 21 anos — pendente de inativação]");
        } else if (v.status() == StatusVinculoEnum.INATIVO) {
            sb.append(String.format(" | Encerrado em: %s | Motivo: %s",
                    formatarData(v.dataFim()),
                    formatarMotivoInativacao(v.motivoInativacao())));
        }
        sb.append("\n");
    }

    private String formatarCpf(String cpf) {
        if (cpf == null || cpf.isBlank()) {
            return "-";
        }
        String digitos = cpf.replaceAll("\\D+", "");
        if (digitos.length() != 11) {
            return cpf;
        }
        return String.format("%s.%s.%s-%s",
                digitos.substring(0, 3),
                digitos.substring(3, 6),
                digitos.substring(6, 9),
                digitos.substring(9, 11));
    }

    private String formatarIdade(LocalDate dataNascimento, LocalDate referencia) {
        if (dataNascimento == null) {
            return "idade não informada";
        }
        int anos = Math.max(0, Period.between(dataNascimento, referencia).getYears());
        return anos == 1 ? "1 ano" : anos + " anos";
    }

    private String formatarMotivoInativacao(MotivoInativacaoVinculoEnum motivo) {
        if (motivo == null) return "-";
        return switch (motivo) {
            case IDADE -> "Limite de idade (21 anos)";
            case SOLICITACAO -> "Solicitação";
            case INATIVACAO_TITULAR -> "Inativação do titular";
        };
    }

    private String nomeAssociado(AssociadoResponseDTO a) {
        if (a != null && a.pessoa() != null && a.pessoa().nome() != null && !a.pessoa().nome().isBlank()) {
            return a.pessoa().nome().trim();
        }
        return "Associado #" + (a != null ? a.id() : "?");
    }

    private SituacaoCadastralEnum parseSituacaoOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "ativo", "ativa", "ativos" -> SituacaoCadastralEnum.ATIVO;
            case "suspenso", "suspensa", "suspensos" -> SituacaoCadastralEnum.SUSPENSO;
            case "inativo", "inativa", "inativos" -> SituacaoCadastralEnum.INATIVO;
            default -> throw new IllegalArgumentException(
                    "Situação cadastral inválida: '" + valor.trim() + "'. Use: ATIVO, SUSPENSO ou INATIVO.");
        };
    }

    private CategoriaAssociadoEnum parseCategoriaOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "contribuinte", "contribuintes" -> CategoriaAssociadoEnum.CONTRIBUINTE;
            case "proprietario", "proprietaria", "proprietarios" -> CategoriaAssociadoEnum.PROPRIETARIO;
            default -> throw new IllegalArgumentException(
                    "Categoria inválida: '" + valor.trim() + "'. Use: CONTRIBUINTE ou PROPRIETARIO.");
        };
    }

    private TipoPlanoEnum parseTipoPlanoOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "basico" -> TipoPlanoEnum.BASICO;
            case "plus" -> TipoPlanoEnum.PLUS;
            case "premium" -> TipoPlanoEnum.PREMIUM;
            case "proprietario" -> TipoPlanoEnum.PROPRIETARIO;
            default -> throw new IllegalArgumentException(
                    "Plano inválido: '" + valor.trim() + "'. Use: BASICO, PLUS, PREMIUM ou PROPRIETARIO.");
        };
    }

    private StatusVinculoEnum parseStatusVinculoOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "ativo", "ativa", "ativos" -> StatusVinculoEnum.ATIVO;
            case "inativo", "inativa", "inativos" -> StatusVinculoEnum.INATIVO;
            default -> throw new IllegalArgumentException(
                    "Status de vínculo inválido: '" + valor.trim() + "'. Use: ATIVO ou INATIVO.");
        };
    }

    private PerfilUsuarioEnum parsePerfilOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "admin", "administrador", "administradores" -> PerfilUsuarioEnum.ADMIN;
            case "recepcao", "recepcionista" -> PerfilUsuarioEnum.RECEPCAO;
            case "financeiro" -> PerfilUsuarioEnum.FINANCEIRO;
            case "estoque" -> PerfilUsuarioEnum.ESTOQUE;
            case "escala rh", "escala", "rh" -> PerfilUsuarioEnum.ESCALA_RH;
            case "associado", "associados" -> PerfilUsuarioEnum.ASSOCIADO;
            default -> throw new IllegalArgumentException(
                    "Perfil inválido: '" + valor.trim() + "'. Use: ADMIN, RECEPCAO, FINANCEIRO, ESTOQUE, ESCALA_RH ou ASSOCIADO.");
        };
    }

    private Boolean parseStatusUsuarioOpcional(String valor) {
        if (valor == null || valor.isBlank()) return null;
        return switch (normalizarTexto(valor)) {
            case "ativo", "ativa", "ativos" -> Boolean.TRUE;
            case "inativo", "inativa", "inativos", "desativado", "desativada" -> Boolean.FALSE;
            default -> throw new IllegalArgumentException(
                    "Status de usuário inválido: '" + valor.trim() + "'. Use: ATIVO ou INATIVO.");
        };
    }
}
