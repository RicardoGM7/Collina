package br.ufs.dcomp.collina.controller.financeiro;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import br.ufs.dcomp.collina.dto.financeiro.GastoAvulsoRequestDTO;
import br.ufs.dcomp.collina.dto.financeiro.MensalidadeResponseDTO;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.service.financeiro.MensalidadeService;
import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/mensalidades")
public class MensalidadeController {

    @Autowired
    private MensalidadeService mensalidadeService;

    // RF-F06: listar as mensalidades de um titular (todas ou de uma competência) (200 OK).
    @GetMapping
    public ResponseEntity<List<MensalidadeResponseDTO>> listar(
            @RequestParam("associadoId") Integer associadoId,
            @RequestParam(name = "competencia", required = false) YearMonth competencia) {
        return ResponseEntity.ok(mensalidadeService.listarMensalidadesDoAssociado(associadoId, competencia));
    }

    // RF-F08: lançar gasto avulso (200 OK). O funcionário responsável é resolvido e validado
    // a partir do usuário autenticado no token Firebase.
    @org.springframework.security.access.prepost.PreAuthorize("hasAnyRole('ADMIN', 'FINANCEIRO', 'RECEPCAO')")
    @PostMapping("/gastos-avulsos")
    public ResponseEntity<MensalidadeResponseDTO> incluirGastoAvulso(
            @Valid @RequestBody GastoAvulsoRequestDTO dto,
            @AuthenticationPrincipal UsuarioAutenticado usuarioLogado) {
        MensalidadeResponseDTO mensalidade = mensalidadeService.incluirGastoAvulso(dto, usuarioLogado, LocalDateTime.now());
        return ResponseEntity.ok(mensalidade);
    }
}
