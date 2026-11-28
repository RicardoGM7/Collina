package br.ufs.dcomp.collina.service.estoque;

import br.ufs.dcomp.collina.dto.estoque.ClientePedidoResponseDTO;
import br.ufs.dcomp.collina.dto.estoque.PagamentoPedidoResponseDTO;
import br.ufs.dcomp.collina.dto.estoque.PedidoRequestDTO;
import br.ufs.dcomp.collina.dto.estoque.PedidoResponseDTO;
import br.ufs.dcomp.collina.exception.ResourceNotFoundException;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.StatusUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.estoque.*;
import br.ufs.dcomp.collina.repository.auth.UsuarioRepository;
import br.ufs.dcomp.collina.repository.estoque.*;
import br.ufs.dcomp.collina.service.financeiro.MovimentacaoFinanceiraService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

@Service
public class PedidoService {

    private static final ZoneId FUSO_BRASIL = ZoneId.of("America/Sao_Paulo");
    private static final Instant DATA_MINIMA = LocalDate.of(1900, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC);
    private static final Instant DATA_MAXIMA = LocalDate.of(9999, 12, 31).atStartOfDay().toInstant(ZoneOffset.UTC);

    @Autowired
    private PedidoRepository pedidoRepository;

    @Autowired
    private ItemPedidoRepository itemPedidoRepository;

    @Autowired
    private ProdutoRepository produtoRepository;

    @Autowired
    private EstoqueRepository estoqueRepository;

    @Autowired
    private MovimentacaoEstoqueRepository movimentacaoEstoqueRepository;

    @Autowired
    private PagamentoPedidoRepository pagamentoPedidoRepository;

    // Integração com o módulo financeiro
    @Autowired
    private MovimentacaoFinanceiraService movimentacaoService;
    
    @Autowired
    private UsuarioRepository usuarioRepository;

    // ==========================================
    // 1. Ciclo de Vida do Pedido
    // ==========================================

    // RF-E01: Criar novo pedido vinculado ao usuário autenticado (ou outro usuário se ADMIN/ESTOQUE informar usuarioId)
    @Transactional
    public PedidoResponseDTO criarPedido(PedidoRequestDTO dto, UsuarioAutenticado solicitante) {
        if (dto == null || dto.itens() == null || dto.itens().isEmpty()) {
            throw new IllegalArgumentException("O pedido deve conter pelo menos um item.");
        }

        Usuario dono = resolverDonoPedido(dto.usuarioId(), solicitante);

        Pedido pedido = new Pedido();
        pedido.setData(Instant.now());
        pedido.setStatus(StatusTransacaoEnum.AGUARDANDO_PAGAMENTO);
        pedido.setUsuario(dono);
        pedido.setItens(new ArrayList<>());

        // Agrupa as quantidades por produtoId para evitar duplicações e burlar validação de estoque
        Map<Integer, Integer> quantidadesPorProduto = new LinkedHashMap<>();
        for (PedidoRequestDTO.ItemPedidoRequestDTO itemDto : dto.itens()) {
            if (itemDto == null || itemDto.produtoId() == null) {
                throw new IllegalArgumentException("O ID do produto do item é obrigatório.");
            }
            if (itemDto.quantidade() == null || itemDto.quantidade() <= 0) {
                throw new IllegalArgumentException("A quantidade do item deve ser maior que zero.");
            }
            quantidadesPorProduto.merge(itemDto.produtoId(), itemDto.quantidade(), Integer::sum);
        }

        // Processa e valida cada produto agrupado
        for (Map.Entry<Integer, Integer> entry : quantidadesPorProduto.entrySet()) {
            Integer produtoId = entry.getKey();
            Integer quantidadeTotal = entry.getValue();

            Produto produto = produtoRepository.findById(produtoId)
                    .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado com ID: " + produtoId));

            // RF-E04: Verifica disponibilidade em estoque
            Estoque estoque = estoqueRepository.findByProdutoId(produto.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto: " + produto.getNome()));

            int saldoDisponivel = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;
            if (saldoDisponivel < quantidadeTotal) {
                throw new IllegalArgumentException("Estoque insuficiente para o produto '" + produto.getNome()
                        + "'. Saldo disponível: " + saldoDisponivel + ", solicitado: " + quantidadeTotal);
            }

            // RF-E02: Congela o preço unitário praticado no momento da compra
            ItemPedido item = new ItemPedido();
            item.setProduto(produto);
            item.setQuantidade(quantidadeTotal);
            item.setPreco(produto.getPreco());
            item.setPedido(pedido);

            pedido.getItens().add(item);
        }

        Pedido pedidoSalvo = pedidoRepository.save(pedido);
        return new PedidoResponseDTO(pedidoSalvo);
    }

    // RF-E16 e RF-E17: Listar todos os pedidos
    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> listarTodos() {
        return pedidoRepository.findAll()
                .stream()
                .map(PedidoResponseDTO::new)
                .toList();
    }

    // Listar pedidos vinculados ao próprio usuário autenticado
    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> listarMeusPedidos(UsuarioAutenticado solicitante) {
        if (solicitante == null || solicitante.uid() == null || solicitante.uid().isBlank()) {
            throw new AccessDeniedException("Usuário não autenticado.");
        }

        Usuario usuario = usuarioRepository.findByFirebaseUid(solicitante.uid())
                .orElseThrow(() -> new ResourceNotFoundException("Usuário autenticado não encontrado no banco."));

        return pedidoRepository.findByUsuarioIdOrderByDataDesc(usuario.getId())
                .stream()
                .map(PedidoResponseDTO::new)
                .toList();
    }

    // Listar usuários ativos disponíveis para vincular a um pedido no balcão (ADMIN / ESTOQUE)
    @Transactional(readOnly = true)
    public List<ClientePedidoResponseDTO> listarClientesParaPedido() {
        return usuarioRepository.findByStatusOrderByNomeAsc(StatusUsuarioEnum.ATIVO)
                .stream()
                .sorted(Comparator.comparing(
                        u -> (u.getNome() != null && !u.getNome().isBlank() ? u.getNome() : u.getEmail())
                                .toLowerCase(Locale.ROOT)))
                .map(ClientePedidoResponseDTO::new)
                .toList();
    }

    private Usuario resolverDonoPedido(Integer usuarioIdInformado, UsuarioAutenticado solicitante) {
        if (solicitante == null || solicitante.uid() == null || solicitante.uid().isBlank()) {
            throw new AccessDeniedException("Usuário não autenticado.");
        }

        Usuario usuarioLogado = usuarioRepository.findByFirebaseUid(solicitante.uid())
                .orElseThrow(() -> new ResourceNotFoundException("Usuário autenticado não encontrado no banco."));

        if (usuarioIdInformado == null) {
            return usuarioLogado;
        }

        boolean podeEscolherOutro = solicitante.perfil() == PerfilUsuarioEnum.ADMIN
                || solicitante.perfil() == PerfilUsuarioEnum.ESTOQUE;

        if (!podeEscolherOutro && !usuarioIdInformado.equals(usuarioLogado.getId())) {
            throw new AccessDeniedException("Você só pode criar pedidos vinculados à sua própria conta.");
        }

        Usuario dono = usuarioRepository.findById(usuarioIdInformado)
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado com ID: " + usuarioIdInformado));

        if (!dono.isAtivo()) {
            throw new IllegalStateException("Não é possível vincular um pedido a um usuário inativo.");
        }

        return dono;
    }

    // RF-E17: Consultar pedidos com filtro opcional por status e período
    @Transactional(readOnly = true)
    public List<PedidoResponseDTO> listarComFiltro(StatusTransacaoEnum status, LocalDate dataInicio, LocalDate dataFim) {
        if (status == null && dataInicio == null && dataFim == null) {
            return listarTodos();
        }
        if (dataInicio != null && dataFim != null && dataFim.isBefore(dataInicio)) {
            throw new IllegalArgumentException("A data final não pode ser anterior à data inicial.");
        }

        Instant inicio = dataInicio != null ? dataInicio.atStartOfDay(FUSO_BRASIL).toInstant() : DATA_MINIMA;
        Instant fim = dataFim != null ? dataFim.plusDays(1).atStartOfDay(FUSO_BRASIL).toInstant() : DATA_MAXIMA;

        return pedidoRepository.buscarPorFiltro(status, inicio, fim)
                .stream()
                .map(PedidoResponseDTO::new)
                .toList();
    }

    // Buscar pedido por ID
    @Transactional(readOnly = true)
    public PedidoResponseDTO buscarPorId(Integer id) {
        if (id == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado com o ID: " + id));

        return new PedidoResponseDTO(pedido);
    }

    // RF-E07: Cancelar pedido (somente permitido para status AGUARDANDO_PAGAMENTO)
    @Transactional
    public PedidoResponseDTO cancelarPedido(Integer id) {
        if (id == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado com o ID: " + id));

        if (pedido.getStatus() != StatusTransacaoEnum.AGUARDANDO_PAGAMENTO) {
            throw new IllegalStateException("Não é permitido cancelar pedido com status: " + pedido.getStatus());
        }

        pedido.setStatus(StatusTransacaoEnum.CANCELADO);
        Pedido atualizado = pedidoRepository.save(pedido);

        return new PedidoResponseDTO(atualizado);
    }

    // Marcar pedido como entregue (somente permitido para status PAGO)
    @Transactional
    public PedidoResponseDTO entregarPedido(Integer id) {
        if (id == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        Pedido pedido = pedidoRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado com o ID: " + id));

        if (pedido.getStatus() != StatusTransacaoEnum.PAGO) {
            throw new IllegalStateException("Só é permitido marcar como entregue um pedido com status PAGO. Status atual: " + pedido.getStatus());
        }

        pedido.setStatus(StatusTransacaoEnum.ENTREGUE);
        Pedido atualizado = pedidoRepository.save(pedido);

        return new PedidoResponseDTO(atualizado);
    }

    // ==========================================
    // 2. Gerenciamento de Itens do Pedido (ItemPedido)
    // ==========================================

    // RF-E02: Adicionar item a um pedido já aberto
    @Transactional
    public PedidoResponseDTO.ItemPedidoResponseDTO adicionarItemAoPedido(Integer pedidoId, Integer produtoId, Integer quantidade) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }
        if (produtoId == null) {
            throw new IllegalArgumentException("O ID do produto é obrigatório.");
        }
        if (quantidade == null || quantidade <= 0) {
            throw new IllegalArgumentException("A quantidade deve ser maior que zero.");
        }

        Pedido pedido = pedidoRepository.findById(pedidoId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado com o ID: " + pedidoId));

        if (pedido.getStatus() != StatusTransacaoEnum.AGUARDANDO_PAGAMENTO) {
            throw new IllegalStateException("Não é possível alterar itens de um pedido com status: " + pedido.getStatus());
        }

        Produto produto = produtoRepository.findById(produtoId)
                .orElseThrow(() -> new ResourceNotFoundException("Produto não encontrado com ID: " + produtoId));

        Estoque estoque = estoqueRepository.findByProdutoId(produto.getId())
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto: " + produto.getNome()));

        int saldoEstoque = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;

        if (pedido.getItens() == null) {
            pedido.setItens(new ArrayList<>());
        }

        // Se o produto já estiver no pedido, soma a quantidade sem duplicar registros
        Optional<ItemPedido> itemExistenteOpt = pedido.getItens().stream()
                .filter(i -> i.getProduto() != null && i.getProduto().getId().equals(produtoId))
                .findFirst();

        ItemPedido itemParaSalvar;
        if (itemExistenteOpt.isPresent()) {
            itemParaSalvar = itemExistenteOpt.get();
            int novaQuantidadeTotal = itemParaSalvar.getQuantidade() + quantidade;

            // RF-E04: Valida disponibilidade no estoque
            if (saldoEstoque < novaQuantidadeTotal) {
                throw new IllegalArgumentException("Estoque insuficiente para o produto '" + produto.getNome()
                        + "'. Saldo disponível: " + saldoEstoque + ", total solicitado: " + novaQuantidadeTotal);
            }

            itemParaSalvar.setQuantidade(novaQuantidadeTotal);
        } else {
            // RF-E04: Valida disponibilidade no estoque
            if (saldoEstoque < quantidade) {
                throw new IllegalArgumentException("Estoque insuficiente para o produto '" + produto.getNome()
                        + "'. Saldo disponível: " + saldoEstoque + ", solicitado: " + quantidade);
            }

            itemParaSalvar = new ItemPedido();
            itemParaSalvar.setPedido(pedido);
            itemParaSalvar.setProduto(produto);
            itemParaSalvar.setQuantidade(quantidade);
            itemParaSalvar.setPreco(produto.getPreco());

            pedido.getItens().add(itemParaSalvar);
        }

        ItemPedido itemSalvo = itemPedidoRepository.save(itemParaSalvar);
        return new PedidoResponseDTO.ItemPedidoResponseDTO(itemSalvo);
    }

    // RF-E14: Alterar quantidade de um item do pedido
    @Transactional
    public PedidoResponseDTO.ItemPedidoResponseDTO alterarQuantidadeItem(Integer pedidoId, Integer itemId, Integer novaQuantidade) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }
        if (itemId == null) {
            throw new IllegalArgumentException("O ID do item é obrigatório.");
        }
        if (novaQuantidade == null || novaQuantidade <= 0) {
            throw new IllegalArgumentException("A quantidade deve ser maior que zero.");
        }

        ItemPedido item = itemPedidoRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item do pedido não encontrado com ID: " + itemId));

        if (!item.getPedido().getId().equals(pedidoId)) {
            throw new IllegalArgumentException("O item informado não pertence ao pedido ID: " + pedidoId);
        }

        if (item.getPedido().getStatus() != StatusTransacaoEnum.AGUARDANDO_PAGAMENTO) {
            throw new IllegalStateException("Não é permitido alterar itens de pedidos que não estejam aguardando pagamento.");
        }

        Estoque estoque = estoqueRepository.findByProdutoId(item.getProduto().getId())
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto associado."));

        int saldoEstoque = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;
        if (saldoEstoque < novaQuantidade) {
            throw new IllegalArgumentException("Estoque insuficiente para a quantidade solicitada: " + novaQuantidade
                    + ". Saldo disponível: " + saldoEstoque);
        }

        item.setQuantidade(novaQuantidade);
        ItemPedido itemAtualizado = itemPedidoRepository.save(item);

        return new PedidoResponseDTO.ItemPedidoResponseDTO(itemAtualizado);
    }

    // RF-E15: Remover item de um pedido
    @Transactional
    public void removerItem(Integer pedidoId, Integer itemId) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }
        if (itemId == null) {
            throw new IllegalArgumentException("O ID do item é obrigatório.");
        }

        ItemPedido item = itemPedidoRepository.findById(itemId)
                .orElseThrow(() -> new ResourceNotFoundException("Item do pedido não encontrado com ID: " + itemId));

        if (!item.getPedido().getId().equals(pedidoId)) {
            throw new IllegalArgumentException("O item informado não pertence ao pedido ID: " + pedidoId);
        }

        if (item.getPedido().getStatus() != StatusTransacaoEnum.AGUARDANDO_PAGAMENTO) {
            throw new IllegalStateException("Não é permitido remover itens de pedidos que não estejam aguardando pagamento.");
        }

        Pedido pedido = item.getPedido();
        if (pedido.getItens() != null) {
            pedido.getItens().removeIf(i -> i.getId() != null && i.getId().equals(itemId));
        }

        itemPedidoRepository.delete(item);
    }

    // Listar itens por pedido
    @Transactional(readOnly = true)
    public List<PedidoResponseDTO.ItemPedidoResponseDTO> listarItensPorPedido(Integer pedidoId) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        return itemPedidoRepository.findByPedidoId(pedidoId)
                .stream()
                .map(PedidoResponseDTO.ItemPedidoResponseDTO::new)
                .toList();
    }

    // ==========================================
    // 3. Pagamento do Pedido (PagamentoPedido)
    // ==========================================

    // RF-E05 e RF-E06: Confirmar pagamento do pedido e baixar estoque automaticamente
    @Transactional
    public PagamentoPedidoResponseDTO confirmarPagamento(Integer pedidoId) {
        return confirmarPagamento(pedidoId, null);
    }

    // RF-E05, RF-E06 e RF-F22: Confirmar pagamento validando o valor pago contra o total do pedido
    @Transactional
    public PagamentoPedidoResponseDTO confirmarPagamento(Integer pedidoId, BigDecimal valorPago) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        Pedido pedido = pedidoRepository.findById(pedidoId)
                .orElseThrow(() -> new ResourceNotFoundException("Pedido não encontrado com o ID: " + pedidoId));

        if (pedido.getStatus() != StatusTransacaoEnum.AGUARDANDO_PAGAMENTO) {
            throw new IllegalStateException("Apenas pedidos com status 'AGUARDANDO_PAGAMENTO' podem ser pagos. Status atual: " + pedido.getStatus());
        }

        if (pagamentoPedidoRepository.findByPedidoId(pedidoId).isPresent()) {
            throw new IllegalStateException("Este pedido já possui um pagamento registrado.");
        }

        if (pedido.getItens() == null || pedido.getItens().isEmpty()) {
            throw new IllegalStateException("Não é possível confirmar pagamento de um pedido sem itens.");
        }

        // RF-E03, RF-E06 e RF-F22: Calcula o valor total do pedido e valida contra o valor pago (se informado)
        BigDecimal totalCalculado = pedido.getItens().stream()
                .map(i -> (i.getPreco() != null && i.getQuantidade() != null)
                        ? i.getPreco().multiply(BigDecimal.valueOf(i.getQuantidade()))
                        : BigDecimal.ZERO)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        if (valorPago != null && valorPago.compareTo(totalCalculado) != 0) {
            throw new IllegalArgumentException("O valor informado no pagamento (R$ " + valorPago
                    + ") é diferente do total calculado do pedido (R$ " + totalCalculado + ").");
        }

        // FASE 1: Validação prévia de disponibilidade de estoque
        Map<Integer, Integer> quantidadesTotaisPorProduto = new LinkedHashMap<>();
        for (ItemPedido item : pedido.getItens()) {
            if (item.getProduto() == null || item.getProduto().getId() == null) {
                throw new IllegalStateException("Item do pedido inválido sem produto associado.");
            }
            quantidadesTotaisPorProduto.merge(item.getProduto().getId(), item.getQuantidade(), Integer::sum);
        }

        Map<Integer, Estoque> estoquesPorProduto = new HashMap<>();
        for (Map.Entry<Integer, Integer> entry : quantidadesTotaisPorProduto.entrySet()) {
            Integer produtoId = entry.getKey();
            Integer qtdNecessaria = entry.getValue();

            Estoque estoque = estoqueRepository.findByProdutoId(produtoId)
                    .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto ID: " + produtoId));

            int saldoAtual = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;
            if (saldoAtual < qtdNecessaria) {
                String nomeProduto = estoque.getProduto() != null ? estoque.getProduto().getNome() : "ID #" + produtoId;
                throw new IllegalStateException("Estoque insuficiente para o produto '" + nomeProduto
                        + "'. Saldo disponível: " + saldoAtual + ", total necessário: " + qtdNecessaria);
            }
            estoquesPorProduto.put(produtoId, estoque);
        }

        // FASE 2: Baixa do estoque e registro de auditoria
        Usuario responsavel = resolverResponsavelAutenticado();
        for (Map.Entry<Integer, Integer> entry : quantidadesTotaisPorProduto.entrySet()) {
            Integer produtoId = entry.getKey();
            Integer qtdBaixada = entry.getValue();

            Estoque estoque = estoquesPorProduto.get(produtoId);
            int saldoAtual = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;
            estoque.setQuantidade(saldoAtual - qtdBaixada);
            estoqueRepository.save(estoque);

            MovimentacaoEstoque mov = new MovimentacaoEstoque();
            mov.setData(Instant.now());
            mov.setTipo(MovimentacaoEstoqueEnum.VENDA);
            mov.setQuantidade(qtdBaixada);
            mov.setResponsavel(responsavel);
            mov.setObservacao("Venda confirmada no Pedido #" + pedido.getId());
            mov.setEstoque(estoque);
            movimentacaoEstoqueRepository.save(mov);
        }

        // FASE 3: Criação do registro de pagamento e atualização do pedido
        PagamentoPedido pagamento = new PagamentoPedido();
        pagamento.setData(Instant.now());
        pagamento.setValor(totalCalculado);
        pagamento.setPedido(pedido);
        PagamentoPedido pagamentoSalvo = pagamentoPedidoRepository.save(pagamento);

        pedido.setStatus(StatusTransacaoEnum.PAGO);
        pedido.setPagamentoPedido(pagamentoSalvo);
        pedidoRepository.save(pedido);

        // Fase 4: Entrada financeira automática no caixa do clube (RF-F18)
        movimentacaoService.registrarEntradaDePedido(
            pedido.getId(),
            totalCalculado,
            LocalDateTime.ofInstant(pagamentoSalvo.getData(), ZoneId.systemDefault()));

        return new PagamentoPedidoResponseDTO(pagamentoSalvo);
    }

    // Buscar dados do pagamento pelo ID do Pedido
    @Transactional(readOnly = true)
    public PagamentoPedidoResponseDTO buscarPagamentoPorPedidoId(Integer pedidoId) {
        if (pedidoId == null) {
            throw new IllegalArgumentException("O ID do pedido é obrigatório.");
        }

        PagamentoPedido pagamento = pagamentoPedidoRepository.findByPedidoId(pedidoId)
                .orElseThrow(() -> new ResourceNotFoundException("Nenhum pagamento encontrado para o pedido ID: " + pedidoId));

        return new PagamentoPedidoResponseDTO(pagamento);
    }

    private Usuario resolverResponsavelAutenticado() {
        if (usuarioRepository == null) {
            return null;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UsuarioAutenticado autenticado)) {
            return null;
        }
        if (autenticado.uid() == null || autenticado.uid().isBlank()) {
            return null;
        }
        return usuarioRepository.findByFirebaseUid(autenticado.uid()).orElse(null);
    }
}
