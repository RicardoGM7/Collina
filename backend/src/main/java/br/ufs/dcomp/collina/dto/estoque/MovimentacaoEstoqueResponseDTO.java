package br.ufs.dcomp.collina.dto.estoque;

import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoque;
import br.ufs.dcomp.collina.model.estoque.MovimentacaoEstoqueEnum;

import java.time.Instant;

public record MovimentacaoEstoqueResponseDTO(
        Integer id,
        Integer produtoId,
        String nomeProduto,
        Instant data,
        MovimentacaoEstoqueEnum tipo,
        Integer quantidade,
        String observacao,
        Integer responsavelId,
        String responsavelNome,
        String responsavelEmail
) {

    public MovimentacaoEstoqueResponseDTO(MovimentacaoEstoque mov) {
        this(
                mov.getId(),
                (mov.getEstoque() != null && mov.getEstoque().getProduto() != null) ? mov.getEstoque().getProduto().getId() : null,
                (mov.getEstoque() != null && mov.getEstoque().getProduto() != null) ? mov.getEstoque().getProduto().getNome() : null,
                mov.getData(),
                mov.getTipo(),
                mov.getQuantidade(),
                mov.getObservacao(),
                mov.getResponsavel() != null ? mov.getResponsavel().getId() : null,
                resolverNomeResponsavel(mov.getResponsavel()),
                mov.getResponsavel() != null ? mov.getResponsavel().getEmail() : null
        );
    }

    private static String resolverNomeResponsavel(Usuario responsavel) {
        if (responsavel == null) {
            return null;
        }
        if (responsavel.getNome() != null && !responsavel.getNome().isBlank()) {
            return responsavel.getNome().trim();
        }
        return responsavel.getEmail();
    }
}
