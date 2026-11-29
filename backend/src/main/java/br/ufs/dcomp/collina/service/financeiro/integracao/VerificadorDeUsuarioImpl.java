package br.ufs.dcomp.collina.service.financeiro.integracao;

import br.ufs.dcomp.collina.exception.ResourceNotFoundException;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.repository.auth.UsuarioRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

/**
 * Implementação real do contrato de verificação de usuário para o módulo financeiro.
 *
 * Resolve o {@link Usuario} a partir do {@link UsuarioAutenticado}, valida status ativo e
 * confere se o perfil do usuário tem permissão para a ação.
 */
@Component
public class VerificadorDeUsuarioImpl implements VerificadorDeUsuario {

    private final UsuarioRepository usuarioRepository;

    public VerificadorDeUsuarioImpl(UsuarioRepository usuarioRepository) {
        this.usuarioRepository = usuarioRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Usuario resolverEExigirHabilitado(UsuarioAutenticado usuarioLogado, PerfilUsuarioEnum... perfisPermitidos) {
        if (usuarioLogado == null || usuarioLogado.uid() == null || usuarioLogado.uid().isBlank()) {
            throw new IllegalArgumentException("Usuário não autenticado.");
        }

        Usuario usuario = usuarioRepository.findByFirebaseUid(usuarioLogado.uid())
                .orElseThrow(() -> new ResourceNotFoundException("Usuário não encontrado no cadastro do sistema."));

        if (!usuario.isAtivo()) {
            throw new IllegalStateException("Usuário inativo não está habilitado para realizar operações financeiras.");
        }

        if (perfisPermitidos != null && perfisPermitidos.length > 0) {
            boolean autorizado = Arrays.asList(perfisPermitidos).contains(usuario.getPerfil());
            if (!autorizado) {
                throw new AccessDeniedException("Seu perfil não tem permissão para realizar esta operação.");
            }
        }

        return usuario;
    }
}
