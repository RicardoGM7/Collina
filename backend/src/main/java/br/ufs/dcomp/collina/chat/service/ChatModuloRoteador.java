package br.ufs.dcomp.collina.chat.service;

import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import org.springframework.ai.chat.messages.Message;
import org.springframework.stereotype.Component;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import static br.ufs.dcomp.collina.chat.tools.ChatToolFormatters.normalizarTexto;

/**
 * Roteador determinístico de módulos da Carollina AI (0ms, 0 tokens extras).
 * Reduz a quantidade de schemas @Tool e o tamanho do system prompt enviados ao Flash-Lite
 * quando a intenção pertence claramente a um único domínio, mantendo fallback seguro (todos os módulos)
 * em mensagens híbridas ou ambíguas para nunca falhar por "switch errado".
 */
@Component
public class ChatModuloRoteador {

    public enum ModuloChat {
        ESTOQUE_PEDIDOS,
        FINANCEIRO,
        ESPACOS_RESERVAS,
        CADASTROS
    }

    // Competência normalizada ("2026-11" -> "2026 11")
    private static final Pattern PADRAO_COMPETENCIA = Pattern.compile("\\b20\\d{2}\\s+(0[1-9]|1[0-2])\\b");

    // Prefixos/palavras-chave exclusivas (em texto já normalizado sem acentos) para o domínio Financeiro
    private static final List<String> TERMOS_FINANCEIRO = List.of(
            "financeir", "caixa", "fechamento", "inadimplent", "atrasad",
            "mensalidad", "solicitac", "gasto", "receita", "despesa", "custo",
            "pagament", "comprovante", "competencia",
            "saldo do clube", "saldo atual do clube", "saldo em caixa",
            "relatorio financeiro", "relatorio de fechamento", "relatorio de inadimplen",
            "entrada financeira", "entradas financeiras", "saida financeira", "saidas financeiras"
    );

    // Prefixos/palavras-chave exclusivas (em texto já normalizado sem acentos) para o domínio Estoque/Pedidos
    private static final List<String> TERMOS_ESTOQUE_PEDIDOS = List.of(
            "estoqu", "produt", "cardapio", "categori", "pedid", "item", "iten",
            "bebida", "lanche", "sobremesa", "salgado", "esgotad", "acabando",
            "reposic", "repor", "reabastec", "minimo", "entreg", "fornecedor",
            "uso interno", "perda", "dano", "coca", "agua", "refrigerante",
            "cerveja", "suco", "preco", "catalogo", "compra", "unidade"
    );

    // Termos ambíguos compartilhados entre Estoque/Pedidos e Financeiro (ex: "entrada de 5 bolas" vs "entradas do caixa")
    private static final List<String> TERMOS_ESTOQUE_OU_FINANCEIRO = List.of(
            "entrada", "saida", "movimentac", "saldo"
    );

    // Prefixos/palavras-chave (em texto já normalizado sem acentos) para o domínio Espaços/Reservas
    private static final List<String> TERMOS_ESPACOS_RESERVAS = List.of(
            "espac", "quadra", "churrasqueir", "salao", "piscina", "bloco",
            "disponibilidad", "horari", "reserv", "manutenc", "treino",
            "agenda", "convidad", "ocupad", "ocupac", "capacidad", "avcb"
    );

    // Prefixos/palavras-chave (em texto já normalizado sem acentos) para o domínio Cadastros (associados/dependentes/planos/usuários)
    private static final List<String> TERMOS_CADASTROS = List.of(
            "cadastr", "dependent", "vincul", "parentesc", "plano", "contribuint",
            "proprietari", "suspens", "admissa", "nasciment", "idade", "ficha",
            "usuari", "perfil", "perfi", "listar associad", "todos os associad",
            "quantos associad", "associados ativ", "associados inativ"
    );

    // Termos compartilhados entre Cadastros, Financeiro e Espaços/Reservas (usados quando nenhum módulo específico foi citado)
    private static final List<String> TERMOS_ASSOCIADO = List.of(
            "associad", "titular", "cpf"
    );

    /**
     * Define os módulos do chat autorizados para cada perfil do Spring Security.
     * - ADMIN: todos os módulos
     * - RECEPCAO: cadastros e espaços/reservas
     * - FINANCEIRO: financeiro (somente leitura)
     * - ESTOQUE: estoque e pedidos
     * - ASSOCIADO / ESCALA_RH: sem acesso ao assistente
     */
    public Set<ModuloChat> modulosPermitidosPara(PerfilUsuarioEnum perfil) {
        if (perfil == null) {
            return EnumSet.noneOf(ModuloChat.class);
        }
        return switch (perfil) {
            case ADMIN -> EnumSet.allOf(ModuloChat.class);
            case RECEPCAO -> EnumSet.of(ModuloChat.CADASTROS, ModuloChat.ESPACOS_RESERVAS);
            case FINANCEIRO -> EnumSet.of(ModuloChat.FINANCEIRO);
            case ESTOQUE -> EnumSet.of(ModuloChat.ESTOQUE_PEDIDOS);
            case ASSOCIADO, ESCALA_RH -> EnumSet.noneOf(ModuloChat.class);
        };
    }

    public Set<ModuloChat> resolverModulos(
            String mensagemAtual,
            List<Message> historico,
            String paginaAtual,
            PerfilUsuarioEnum perfil) {
        Set<ModuloChat> permitidos = modulosPermitidosPara(perfil);
        if (permitidos.isEmpty()) {
            return EnumSet.noneOf(ModuloChat.class);
        }
        // Perfis com um único módulo (FINANCEIRO, ESTOQUE) recebem sempre apenas o seu módulo autorizado
        if (permitidos.size() == 1) {
            return EnumSet.copyOf(permitidos);
        }

        Set<ModuloChat> detectados = EnumSet.copyOf(resolverModulos(mensagemAtual, historico, paginaAtual));
        detectados.retainAll(permitidos);
        return detectados.isEmpty() ? EnumSet.copyOf(permitidos) : detectados;
    }

    public Set<ModuloChat> resolverModulos(String mensagemAtual, List<Message> historico, String paginaAtual) {
        // 1. Sinais explícitos (exclusivos) na mensagem atual têm prioridade absoluta
        Set<ModuloChat> pelaMensagem = detectarExclusivosEmTexto(mensagemAtual);
        if (!pelaMensagem.isEmpty()) {
            return pelaMensagem;
        }

        // 2. Termos compartilhados/ambíguos (ex: "entrada", "saída", "saldo", "associado"):
        // tenta desambiguar pelo histórico recente ou pela página atual; se ainda ambíguo, inclui todos os candidatos.
        Set<ModuloChat> candidatosAmbiguos = detectarAmbiguosEmTexto(mensagemAtual);
        if (!candidatosAmbiguos.isEmpty()) {
            Set<ModuloChat> peloHistorico = detectarNoHistoricoRecente(historico);
            if (peloHistorico.size() == 1 && candidatosAmbiguos.containsAll(peloHistorico)) {
                return peloHistorico;
            }
            Set<ModuloChat> pelaPagina = detectarPorPagina(paginaAtual);
            if (pelaPagina.size() == 1 && candidatosAmbiguos.containsAll(pelaPagina)) {
                return pelaPagina;
            }
            return candidatosAmbiguos;
        }

        // 3. Follow-ups curtos sem palavras-chave (ex: "e o de outubro?", "sim", "no 2") herdam o módulo recente
        Set<ModuloChat> peloHistorico = detectarNoHistoricoRecente(historico);
        if (peloHistorico.size() == 1) {
            return peloHistorico;
        }

        // 4. Contexto da tela atual no front-end (quando a conversa começou sem palavras-chave)
        Set<ModuloChat> pelaPagina = detectarPorPagina(paginaAtual);
        if (!pelaPagina.isEmpty()) {
            return pelaPagina;
        }

        // 5. Fallback seguro: envia todos os módulos quando o pedido é genérico ou ambíguo
        return EnumSet.allOf(ModuloChat.class);
    }

    private Set<ModuloChat> detectarNoHistoricoRecente(List<Message> historico) {
        if (historico == null || historico.isEmpty()) {
            return EnumSet.noneOf(ModuloChat.class);
        }
        int analisadas = 0;
        for (int i = historico.size() - 1; i >= 0 && analisadas < 2; i--) {
            Message msg = historico.get(i);
            if (msg == null || msg.getText() == null || msg.getText().isBlank()) {
                continue;
            }
            Set<ModuloChat> exclusivos = detectarExclusivosEmTexto(msg.getText());
            if (exclusivos.size() == 1) {
                return exclusivos;
            }
            analisadas++;
        }
        return EnumSet.noneOf(ModuloChat.class);
    }

    private Set<ModuloChat> detectarExclusivosEmTexto(String texto) {
        String norm = normalizarTexto(texto);
        if (norm.isBlank()) {
            return EnumSet.noneOf(ModuloChat.class);
        }

        EnumSet<ModuloChat> detectados = EnumSet.noneOf(ModuloChat.class);

        if (correspondePrefixoPalavra(norm, TERMOS_FINANCEIRO)
                || PADRAO_COMPETENCIA.matcher(norm).find()) {
            detectados.add(ModuloChat.FINANCEIRO);
        }
        if (correspondePrefixoPalavra(norm, TERMOS_ESTOQUE_PEDIDOS)) {
            detectados.add(ModuloChat.ESTOQUE_PEDIDOS);
        }
        if (correspondePrefixoPalavra(norm, TERMOS_ESPACOS_RESERVAS)) {
            detectados.add(ModuloChat.ESPACOS_RESERVAS);
        }
        if (correspondePrefixoPalavra(norm, TERMOS_CADASTROS)) {
            detectados.add(ModuloChat.CADASTROS);
        }

        // Se mencionou "associado"/"titular"/"cpf" junto com um termo genérico (ex: "categoria de associado")
        // mas nenhum dos módulos que consultam associados foi ativado, inclui Cadastros para não perder a consulta.
        if (!detectados.isEmpty()
                && !detectados.contains(ModuloChat.CADASTROS)
                && !detectados.contains(ModuloChat.FINANCEIRO)
                && !detectados.contains(ModuloChat.ESPACOS_RESERVAS)
                && correspondePrefixoPalavra(norm, TERMOS_ASSOCIADO)) {
            detectados.add(ModuloChat.CADASTROS);
        }

        return detectados;
    }

    private Set<ModuloChat> detectarAmbiguosEmTexto(String texto) {
        String norm = normalizarTexto(texto);
        if (norm.isBlank()) {
            return EnumSet.noneOf(ModuloChat.class);
        }

        EnumSet<ModuloChat> candidatos = EnumSet.noneOf(ModuloChat.class);
        if (correspondePrefixoPalavra(norm, TERMOS_ESTOQUE_OU_FINANCEIRO)) {
            candidatos.add(ModuloChat.ESTOQUE_PEDIDOS);
            candidatos.add(ModuloChat.FINANCEIRO);
        }
        if (correspondePrefixoPalavra(norm, TERMOS_ASSOCIADO)) {
            candidatos.add(ModuloChat.CADASTROS);
            candidatos.add(ModuloChat.FINANCEIRO);
            candidatos.add(ModuloChat.ESPACOS_RESERVAS);
        }
        return candidatos;
    }

    private Set<ModuloChat> detectarPorPagina(String paginaAtual) {
        if (paginaAtual == null || paginaAtual.isBlank()) {
            return EnumSet.noneOf(ModuloChat.class);
        }
        String rota = paginaAtual.trim().toLowerCase(Locale.ROOT);
        if (rota.contains("financeiro") || rota.contains("inadimplent") || rota.contains("mensalidade")) {
            return EnumSet.of(ModuloChat.FINANCEIRO);
        }
        if (rota.contains("estoque") || rota.contains("pedido")) {
            return EnumSet.of(ModuloChat.ESTOQUE_PEDIDOS);
        }
        if (rota.contains("espaco") || rota.contains("reserva")) {
            return EnumSet.of(ModuloChat.ESPACOS_RESERVAS);
        }
        if (rota.contains("cadastro") || rota.contains("plano") || rota.contains("usuario")) {
            return EnumSet.of(ModuloChat.CADASTROS);
        }
        return EnumSet.noneOf(ModuloChat.class);
    }

    private boolean correspondePrefixoPalavra(String textoNormalizado, List<String> prefixos) {
        String cercado = " " + textoNormalizado + " ";
        for (String prefixo : prefixos) {
            if (cercado.contains(" " + prefixo)) {
                return true;
            }
        }
        return false;
    }
}
