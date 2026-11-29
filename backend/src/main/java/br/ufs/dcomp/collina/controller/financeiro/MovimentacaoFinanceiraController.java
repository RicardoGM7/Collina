package br.ufs.dcomp.collina.controller.financeiro;

import org.springframework.http.ResponseEntity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.service.financeiro.MovimentacaoFinanceiraService;
import br.ufs.dcomp.collina.dto.financeiro.MovimentacaoFinanceiraResponseDTO;
import br.ufs.dcomp.collina.dto.financeiro.MovimentacaoFinanceiraRequestDTO;

@RestController
@RequestMapping("/api/financeiro/movimentacoes")
public class MovimentacaoFinanceiraController {

    @Autowired 
    private MovimentacaoFinanceiraService movimentacaoService;

    // Registrar Movimentacao
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCEIRO')")
    @PostMapping
    public ResponseEntity<MovimentacaoFinanceiraResponseDTO> registrar(
            @Valid @RequestBody MovimentacaoFinanceiraRequestDTO dados, 
            @AuthenticationPrincipal UsuarioAutenticado usuarioLogado) {

        MovimentacaoFinanceiraResponseDTO response = movimentacaoService.registrar(dados, usuarioLogado);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
    
    // Editar movimentacao
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCEIRO')")
    @PutMapping("/{id}")
    public ResponseEntity<MovimentacaoFinanceiraResponseDTO> editar(
            @PathVariable Long id,
            @Valid @RequestBody MovimentacaoFinanceiraRequestDTO dados,
            @AuthenticationPrincipal UsuarioAutenticado usuarioLogado) {

        MovimentacaoFinanceiraResponseDTO response = movimentacaoService.editar(id, dados, usuarioLogado);
        return ResponseEntity.ok(response);
    }

    // Remover movimentacao
    @PreAuthorize("hasAnyRole('ADMIN', 'FINANCEIRO')")
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> cancelar(
            @PathVariable Long id,
            @RequestParam String motivo,
            @AuthenticationPrincipal UsuarioAutenticado usuarioLogado) {

        movimentacaoService.cancelar(id, motivo, usuarioLogado);
        return ResponseEntity.noContent().build();
    }
}
