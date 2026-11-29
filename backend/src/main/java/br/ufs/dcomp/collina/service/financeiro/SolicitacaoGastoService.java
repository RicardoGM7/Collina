package br.ufs.dcomp.collina.service.financeiro;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.ufs.dcomp.collina.repository.financeiro.SolicitacaoGastoRepository;
import br.ufs.dcomp.collina.dto.financeiro.SolicitacaoGastoRequestDTO;
import br.ufs.dcomp.collina.dto.financeiro.SolicitacaoGastoResponseDTO;
import br.ufs.dcomp.collina.exception.ResourceNotFoundException;
import br.ufs.dcomp.collina.model.auth.PerfilUsuarioEnum;
import br.ufs.dcomp.collina.model.auth.UsuarioAutenticado;
import br.ufs.dcomp.collina.model.financeiro.SolicitacaoGasto;
import br.ufs.dcomp.collina.model.financeiro.StatusSolicitacaoGastoEnum;
import br.ufs.dcomp.collina.model.funcionarios.Funcionario;
import br.ufs.dcomp.collina.service.financeiro.integracao.VerificadorDeFuncionario;

import java.math.BigDecimal;
import java.util.List;
import java.util.Comparator;

@Service
public class SolicitacaoGastoService {
    
    @Autowired 
    private SolicitacaoGastoRepository solicitacaoRepository;

    @Autowired
    private VerificadorDeFuncionario verificadorDeFuncionario;

    // RF-F02/RF-F19 - Cadastrar a Operação de Custo com sua Prioridade
    @Transactional
    public SolicitacaoGastoResponseDTO cadastrarDados(
                    SolicitacaoGastoRequestDTO dados, UsuarioAutenticado usuarioLogado) {

        // Verificação dos dados
        validarDados(dados);
        Funcionario funcionario = verificadorDeFuncionario.resolverEExigirHabilitado(
                usuarioLogado,
                PerfilUsuarioEnum.ADMIN, PerfilUsuarioEnum.FINANCEIRO);

        // Criacao da nova solicitacao de gasto
        SolicitacaoGasto solicitacao = new SolicitacaoGasto();
        solicitacao.setDescricao(dados.descricao());
        solicitacao.setValor(dados.valor());
        solicitacao.setPrioridade(dados.prioridade());
        solicitacao.setStatus(StatusSolicitacaoGastoEnum.PENDENTE);
        solicitacao.setDataSolicitacao(dados.dataSolicitacao());
        solicitacao.setFuncionario(funcionario);
        
        return new SolicitacaoGastoResponseDTO(solicitacaoRepository.save(solicitacao));
    }

    // Listar as operações por prioridade
    @Transactional(readOnly = true)
    public List<SolicitacaoGastoResponseDTO> listarPorPrioridade() {
        return solicitacaoRepository
                .findByStatus(StatusSolicitacaoGastoEnum.PENDENTE)
                .stream()
                .sorted(Comparator
                        .comparing(SolicitacaoGasto::getPrioridade)
                        .thenComparing(SolicitacaoGasto::getDataSolicitacao))
                .map(SolicitacaoGastoResponseDTO::new)
                .toList();
    }

    // RF-F19 - Marcar Operações Registradas como Efetivada
    public void marcarComoEfetivada(Long id, BigDecimal valorEfetivado) {
        SolicitacaoGasto solicitacao = solicitacaoRepository.findById(id)
            .orElseThrow(() -> new ResourceNotFoundException(
                    "Solicitação de gasto não encontrada com ID: " + id));
        
        if(!solicitacao.estaPendente()) {
            throw new IllegalStateException("Só solicitações pendentes podem ser efetivadas.");
        }

        // Valida se o valor da movimentação bate com o da solicitação
        if (solicitacao.getValor().compareTo(valorEfetivado) != 0) {
            throw new IllegalArgumentException("O valor da movimentação (" + valorEfetivado + 
                    ") não corresponde ao valor original da solicitação (" + solicitacao.getValor() + ").");
        }

        solicitacao.efetivar();
        solicitacaoRepository.save(solicitacao);
    }

    public void validarDados(SolicitacaoGastoRequestDTO dados) {
        // Validacao dos dados
         if (dados == null) {
            throw new IllegalArgumentException("Os dados da movimentação são obrigatórios.");
        }
        if (dados.descricao() == null || dados.descricao().trim().isBlank()) {
            throw new IllegalArgumentException("A descrição é obrigatoria.");
        }
        if (dados.valor() == null || dados.valor().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("O valor deve ser maior que zero.");
        }
        if (dados.valor().stripTrailingZeros().scale() > 2) {
            throw new IllegalArgumentException("O valor deve ter no máximo 2 casas decimais.");
        }
        if (dados.prioridade() == null) {
            throw new IllegalArgumentException("A prioridade da solicitação não pode ser nula.");
        }
        if (dados.dataSolicitacao() == null) {
            throw new IllegalArgumentException("A data da solicitação não pode ser nula.");
        }
    }
}
