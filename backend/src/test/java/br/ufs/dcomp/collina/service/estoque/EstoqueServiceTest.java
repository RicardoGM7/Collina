package br.ufs.dcomp.collina.service.estoque;

import br.ufs.dcomp.collina.dto.estoque.MovimentacaoEstoqueRequestDTO;
import br.ufs.dcomp.collina.dto.estoque.MovimentacaoEstoqueResponseDTO;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.StatusUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.estoque.Estoque;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoque;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoqueEnum;
import br.ufs.dcomp.collina.model.estoque.Produto;
import br.ufs.dcomp.collina.repository.auth.UsuarioRepository;
import br.ufs.dcomp.collina.repository.estoque.EstoqueRepository;
import br.ufs.dcomp.collina.repository.estoque.MovimentacaoEstoqueRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EstoqueServiceTest {

    @Mock
    private EstoqueRepository estoqueRepository;
    @Mock
    private MovimentacaoEstoqueRepository movimentacaoEstoqueRepository;
    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private EstoqueService estoqueService;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void registrarMovimentacaoVinculaUsuarioAutenticadoComoResponsavel() {
        Produto produto = new Produto();
        produto.setId(6);
        produto.setNome("Bola de Tênis Tubo c/ 3");

        Estoque estoque = new Estoque();
        estoque.setId(10);
        estoque.setProduto(produto);
        estoque.setQuantidade(2);
        estoque.setEstoqueMinimo(6);

        Usuario admin = new Usuario(1, "uid-admin", "admin@collina.com", "Ricardo Mendes",
                PerfilUsuarioEnum.ADMIN, StatusUsuarioEnum.ATIVO, null);

        var principal = new UsuarioAutenticado("uid-admin", "admin@collina.com", "Ricardo Mendes",
                PerfilUsuarioEnum.ADMIN, true);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(principal, null, List.of()));

        when(estoqueRepository.findByProdutoId(6)).thenReturn(Optional.of(estoque));
        when(usuarioRepository.findByFirebaseUid("uid-admin")).thenReturn(Optional.of(admin));
        when(movimentacaoEstoqueRepository.save(any(MovimentacaoEstoque.class))).thenAnswer(inv -> {
            MovimentacaoEstoque mov = inv.getArgument(0);
            mov.setId(99);
            return mov;
        });

        MovimentacaoEstoqueResponseDTO res = estoqueService.registrarMovimentacao(
                new MovimentacaoEstoqueRequestDTO(6, MovimentacaoEstoqueEnum.COMPRA_FORNECEDOR, 5, "Reposição"));

        assertEquals(99, res.id());
        assertEquals(7, estoque.getQuantidade());
        assertEquals(1, res.responsavelId());
        assertEquals("Ricardo Mendes", res.responsavelNome());
        assertEquals("admin@collina.com", res.responsavelEmail());
    }

    @Test
    void movimentacaoSemNomeDeUsuarioUsaEmailComoFallbackESemUsuarioFicaNulo() {
        Usuario semNome = new Usuario(2, "uid-2", "estoquista@collina.com", "   ",
                PerfilUsuarioEnum.ESTOQUE, StatusUsuarioEnum.ATIVO, null);

        MovimentacaoEstoque comEmail = new MovimentacaoEstoque();
        comEmail.setId(1);
        comEmail.setTipo(MovimentacaoEstoqueEnum.USO_INTERNO);
        comEmail.setQuantidade(1);
        comEmail.setResponsavel(semNome);

        MovimentacaoEstoqueResponseDTO dtoComEmail = new MovimentacaoEstoqueResponseDTO(comEmail);
        assertEquals("estoquista@collina.com", dtoComEmail.responsavelNome());

        MovimentacaoEstoque legado = new MovimentacaoEstoque();
        legado.setId(2);
        legado.setTipo(MovimentacaoEstoqueEnum.VENDA);
        legado.setQuantidade(2);

        MovimentacaoEstoqueResponseDTO dtoLegado = new MovimentacaoEstoqueResponseDTO(legado);
        assertNull(dtoLegado.responsavelId());
        assertNull(dtoLegado.responsavelNome());
        assertNull(dtoLegado.responsavelEmail());
    }
}
