package br.ufs.dcomp.collina.service.financeiro.integracao;

import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.funcionarios.Funcionario;

/**
 * Contrato exigido pelo financeiro ao módulo de funcionários e autenticação.
 *
 * Garante que o usuário autenticado possui perfil com permissão para a operação
 * e, exceto para ADMIN sem registro em tb_funcionario, que o funcionário existe
 * e está ATIVO.
 *
 * Exceções esperadas:
 * - {@code IllegalArgumentException} (400): usuário não autenticado ou parâmetro inválido.
 * - {@code AccessDeniedException} (403): perfil sem permissão para a operação.
 * - {@code ResourceNotFoundException} (404): usuário ou funcionário inexistente.
 * - {@code IllegalStateException} (409): usuário/funcionário inativo.
 */
public interface VerificadorDeFuncionario {

    Funcionario resolverEExigirHabilitado(UsuarioAutenticado usuarioLogado, PerfilUsuarioEnum... perfisPermitidos);
}
