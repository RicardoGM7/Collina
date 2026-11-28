package br.ufs.dcomp.collina.service.estoque;

import br.ufs.dcomp.collina.dto.estoque.EstoqueResponseDTO;
import br.ufs.dcomp.collina.dto.estoque.MovimentacaoEstoqueRequestDTO;
import br.ufs.dcomp.collina.dto.estoque.MovimentacaoEstoqueResponseDTO;
import br.ufs.dcomp.collina.exception.ResourceNotFoundException;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.estoque.Estoque;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoque;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoqueEnum;
import br.ufs.dcomp.collina.repository.auth.UsuarioRepository;
import br.ufs.dcomp.collina.repository.estoque.EstoqueRepository;
import br.ufs.dcomp.collina.repository.estoque.MovimentacaoEstoqueRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

@Service
public class EstoqueService {

    @Autowired
    private EstoqueRepository estoqueRepository;

    @Autowired
    private MovimentacaoEstoqueRepository movimentacaoEstoqueRepository;

    @Autowired
    private UsuarioRepository usuarioRepository;

    // ==========================================
    // 1. Operações de Saldo de Estoque
    // ==========================================

    @Transactional(readOnly = true)
    public List<EstoqueResponseDTO> listarTodos() {
        return estoqueRepository.findAll()
                .stream()
                .map(EstoqueResponseDTO::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public EstoqueResponseDTO buscarPorId(Integer id) {
        if (id == null) {
            throw new IllegalArgumentException("O ID do estoque é obrigatório.");
        }

        Estoque estoque = estoqueRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado com o ID: " + id));

        return new EstoqueResponseDTO(estoque);
    }

    @Transactional(readOnly = true)
    public EstoqueResponseDTO buscarPorProdutoId(Integer produtoId) {
        if (produtoId == null) {
            throw new IllegalArgumentException("O ID do produto é obrigatório.");
        }

        Estoque estoque = estoqueRepository.findByProdutoId(produtoId)
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto com ID: " + produtoId));

        return new EstoqueResponseDTO(estoque);
    }

    // RF-E13: Alerta de estoque baixo (produtos atingindo ou abaixo do estoque mínimo)
    @Transactional(readOnly = true)
    public List<EstoqueResponseDTO> listarItensComEstoqueBaixo() {
        return estoqueRepository.findItensComEstoqueBaixo()
                .stream()
                .map(EstoqueResponseDTO::new)
                .toList();
    }

    // Configurar / Atualizar estoque mínimo de um produto
    @Transactional
    public EstoqueResponseDTO atualizarEstoqueMinimo(Integer produtoId, Integer novoMinimo) {
        if (produtoId == null) {
            throw new IllegalArgumentException("O ID do produto é obrigatório.");
        }
        if (novoMinimo == null || novoMinimo < 0) {
            throw new IllegalArgumentException("O estoque mínimo não pode ser nulo ou negativo.");
        }

        Estoque estoque = estoqueRepository.findByProdutoId(produtoId)
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto com ID: " + produtoId));

        estoque.setEstoqueMinimo(novoMinimo);
        Estoque atualizado = estoqueRepository.save(estoque);

        return new EstoqueResponseDTO(atualizado);
    }

    // ==========================================
    // 2. Operações de Movimentação (Auditoria de Estoque)
    // ==========================================

    // RF-E11 e RF-E12: Registrar movimentação (Entrada por compra ou Saída por venda/uso/perda)
    @Transactional
    public MovimentacaoEstoqueResponseDTO registrarMovimentacao(MovimentacaoEstoqueRequestDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException("Os dados da movimentação são obrigatórios.");
        }
        if (dto.produtoId() == null) {
            throw new IllegalArgumentException("O ID do produto é obrigatório.");
        }
        if (dto.tipo() == null) {
            throw new IllegalArgumentException("O tipo de movimentação é obrigatório.");
        }
        if (dto.quantidade() == null || dto.quantidade() <= 0) {
            throw new IllegalArgumentException("A quantidade movimentada deve ser maior que zero.");
        }

        // RF-E05: Movimentações de VENDA só ocorrem automaticamente na confirmação do pagamento de pedido
        if (dto.tipo() == MovimentacaoEstoqueEnum.VENDA) {
            throw new IllegalArgumentException("Movimentações do tipo VENDA são geradas automaticamente na confirmação de pagamento do pedido.");
        }

        Estoque estoque = estoqueRepository.findByProdutoId(dto.produtoId())
                .orElseThrow(() -> new ResourceNotFoundException("Estoque não encontrado para o produto com ID: " + dto.produtoId()));

        int saldoAtual = estoque.getQuantidade() != null ? estoque.getQuantidade() : 0;

        // Processa o saldo conforme o tipo de movimentação
        if (dto.tipo() == MovimentacaoEstoqueEnum.COMPRA_FORNECEDOR) {
            // ENTRADA (RF-E11): soma no saldo
            estoque.setQuantidade(saldoAtual + dto.quantidade());
        } else {
            // SAÍDA MANUAL (USO_INTERNO, PERDA_DANO - RF-E12): exige motivo e valida disponibilidade
            if (dto.observacao() == null || dto.observacao().trim().isBlank()) {
                throw new IllegalArgumentException("O motivo (observação) da saída é obrigatório para movimentações do tipo " + dto.tipo() + ".");
            }
            if (saldoAtual < dto.quantidade()) {
                throw new IllegalStateException("Saldo insuficiente em estoque. Saldo atual: "
                        + saldoAtual + ", quantidade solicitada: " + dto.quantidade());
            }
            estoque.setQuantidade(saldoAtual - dto.quantidade());
        }

        // Salva o novo saldo do estoque
        estoqueRepository.save(estoque);

        // Registra o histórico da movimentação (auditoria)
        MovimentacaoEstoque mov = new MovimentacaoEstoque();
        mov.setData(Instant.now());
        mov.setTipo(dto.tipo());
        mov.setQuantidade(dto.quantidade());
        mov.setResponsavel(resolverResponsavelAutenticado());
        mov.setObservacao(dto.observacao());
        mov.setEstoque(estoque);

        MovimentacaoEstoque movSalva = movimentacaoEstoqueRepository.save(mov);

        return new MovimentacaoEstoqueResponseDTO(movSalva);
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

    @Transactional(readOnly = true)
    public List<MovimentacaoEstoqueResponseDTO> listarTodasMovimentacoes() {
        return movimentacaoEstoqueRepository.findAllByOrderByDataDesc()
                .stream()
                .map(MovimentacaoEstoqueResponseDTO::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public MovimentacaoEstoqueResponseDTO buscarMovimentacaoPorId(Integer id) {
        if (id == null) {
            throw new IllegalArgumentException("O ID da movimentação é obrigatório.");
        }

        MovimentacaoEstoque mov = movimentacaoEstoqueRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Movimentação de estoque não encontrada com o ID: " + id));

        return new MovimentacaoEstoqueResponseDTO(mov);
    }

    // Histórico de movimentações de um produto
    @Transactional(readOnly = true)
    public List<MovimentacaoEstoqueResponseDTO> listarMovimentacoesPorProduto(Integer produtoId) {
        if (produtoId == null) {
            throw new IllegalArgumentException("O ID do produto é obrigatório.");
        }

        return movimentacaoEstoqueRepository.findByEstoqueProdutoIdOrderByDataDesc(produtoId)
                .stream()
                .map(MovimentacaoEstoqueResponseDTO::new)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MovimentacaoEstoqueResponseDTO> listarMovimentacoesPorTipo(MovimentacaoEstoqueEnum tipo) {
        if (tipo == null) {
            throw new IllegalArgumentException("O tipo de movimentação é obrigatório.");
        }

        return movimentacaoEstoqueRepository.findByTipoOrderByDataDesc(tipo)
                .stream()
                .map(MovimentacaoEstoqueResponseDTO::new)
                .toList();
    }
}
