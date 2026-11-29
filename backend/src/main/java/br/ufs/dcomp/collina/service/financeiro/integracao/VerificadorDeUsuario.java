package br.ufs.dcomp.collina.service.financeiro.integracao;

import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.Usuario;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;

/**
 * Contrato exigido pelo financeiro para validar o usuário autenticado.
 *
 * Garante que o usuário existe, está ativo e possui perfil com permissão para a operação.
 *
 * Exceções esperadas:
 * - {@code IllegalArgumentException} (400): usuário não autenticado ou parâmetro inválido.
 * - {@code AccessDeniedException} (403): perfil sem permissão para a operação.
 * - {@code ResourceNotFoundException} (404): usuário inexistente.
 * - {@code IllegalStateException} (409): usuário inativo.
 */
public interface VerificadorDeUsuario {

    Usuario resolverEExigirHabilitado(UsuarioAutenticado usuarioLogado, PerfilUsuarioEnum... perfisPermitidos);
}
