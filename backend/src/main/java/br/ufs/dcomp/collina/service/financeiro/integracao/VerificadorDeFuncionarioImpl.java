package br.ufs.dcomp.collina.service.financeiro.integracao;

import br.ufs.dcomp.collina.exception.ResourceNotFoundException;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.funcionarios.Funcionario;
import br.ufs.dcomp.collina.repository.auth.UsuarioRepository;
import br.ufs.dcomp.collina.repository.funcionarios.FuncionarioRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Arrays;

/**
 * Implementação real do contrato de verificação de funcionário para o módulo financeiro.
 *
 * Resolve o {@link Funcionario} a partir do {@link UsuarioAutenticado} (via Pessoa vinculada),
 * valida status ativo e confere se o perfil do usuário tem permissão para a ação.
 * Para {@link PerfilUsuarioEnum#ADMIN}, permite prosseguir (retornando {@code null}) caso
 * não exista registro correspondente em {@code tb_funcionario}.
 */
@Component
public class VerificadorDeFuncionarioImpl implements VerificadorDeFuncionario {

    private final UsuarioRepository usuarioRepository;
    private final FuncionarioRepository funcionarioRepository;

    public VerificadorDeFuncionarioImpl(UsuarioRepository usuarioRepository,
                                        FuncionarioRepository funcionarioRepository) {
        this.usuarioRepository = usuarioRepository;
        this.funcionarioRepository = funcionarioRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Funcionario resolverEExigirHabilitado(UsuarioAutenticado usuarioLogado, PerfilUsuarioEnum... perfisPermitidos) {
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

        boolean isAdmin = usuario.getPerfil() == PerfilUsuarioEnum.ADMIN;

        if (usuario.getPessoa() == null) {
            if (isAdmin) {
                return null;
            }
            throw new ResourceNotFoundException("Funcionário não encontrado: usuário sem pessoa vinculada.");
        }

        var funcionarioOpt = funcionarioRepository.findByPessoaId(usuario.getPessoa().getId());

        if (funcionarioOpt.isEmpty()) {
            if (isAdmin) {
                return null;
            }
            throw new ResourceNotFoundException("Funcionário não encontrado para o usuário autenticado.");
        }

        Funcionario funcionario = funcionarioOpt.get();
        if (!funcionario.isAtivo()) {
            throw new IllegalStateException("Funcionário inativo não está habilitado para realizar operações financeiras.");
        }

        return funcionario;
    }
}
