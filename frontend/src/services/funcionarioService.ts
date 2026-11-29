import { api } from './api'
import type {
  Afastamento,
  AfastamentoRequestDTO,
  Alocacao,
  AlocacaoRequestDTO,
  AusenciaRequestDTO,
  DisponibilidadeResponseDTO,
  EncerramentoContratoDTO,
  Escala,
  Ferias,
  FeriasRequestDTO,
  Funcionario,
  FuncionarioFormData,
  Presenca,
  PresencaRequestDTO,
  RelacaoContratual,
  RelatorioPresencaResponseDTO,
  RescisaoResponseDTO,
  StatusAlocacao,
  Turno,
  TurnoFormData,
  ValidacaoAlocacaoResponseDTO,
} from '../types/funcionario'

export const funcionarioService = {
  // ==========================================
  // 1. Funcionários e Contratos
  // ==========================================

  async listar(): Promise<Funcionario[]> {
    const { data } = await api.get<Funcionario[]>('/api/funcionarios')
    return data
  },

  async buscarPorId(id: number): Promise<Funcionario> {
    const { data } = await api.get<Funcionario>(`/api/funcionarios/${id}`)
    return data
  },

  async cadastrar(dto: FuncionarioFormData): Promise<Funcionario> {
    const { data } = await api.post<Funcionario>('/api/funcionarios', {
      ...dto,
      cpf: dto.cpf.replace(/\D/g, ''),
    })
    return data
  },

  async alterar(id: number, dto: FuncionarioFormData): Promise<Funcionario> {
    const { data } = await api.put<Funcionario>(`/api/funcionarios/${id}`, {
      ...dto,
      cpf: dto.cpf.replace(/\D/g, ''),
    })
    return data
  },

  async cadastrarContrato(dto: {
    funcionarioId: number
    tipo: string
    salario: number
    dataInicio: string
    dataFim?: string
  }): Promise<RelacaoContratual> {
    const { data } = await api.post<RelacaoContratual>(
      '/api/funcionarios/contratos',
      dto,
    )
    return data
  },

  async consultarContratos(funcionarioId: number): Promise<RelacaoContratual[]> {
    const { data } = await api.get<RelacaoContratual[]>(
      `/api/funcionarios/${funcionarioId}/contratos`,
    )
    return data
  },

  async encerrarContrato(
    contratoId: number,
    dto: EncerramentoContratoDTO,
  ): Promise<RescisaoResponseDTO> {
    const { data } = await api.patch<RescisaoResponseDTO>(
      `/api/funcionarios/contratos/${contratoId}/encerrar`,
      dto,
    )
    return data
  },

  // ==========================================
  // 2. Turnos
  // ==========================================

  async listarTurnos(): Promise<Turno[]> {
    const { data } = await api.get<Turno[]>('/api/turnos')
    return data
  },

  async buscarTurno(id: number): Promise<Turno> {
    const { data } = await api.get<Turno>(`/api/turnos/${id}`)
    return data
  },

  async criarTurno(dto: TurnoFormData): Promise<Turno> {
    const { data } = await api.post<Turno>('/api/turnos', dto)
    return data
  },

  async editarTurno(id: number, dto: TurnoFormData): Promise<Turno> {
    const { data } = await api.put<Turno>(`/api/turnos/${id}`, dto)
    return data
  },

  // ==========================================
  // 3. Escalas e Alocações
  // ==========================================

  async listarEscalas(): Promise<Escala[]> {
    const { data } = await api.get<Escala[]>('/api/escalas')
    return data
  },

  async buscarEscala(id: number): Promise<Escala> {
    const { data } = await api.get<Escala>(`/api/escalas/${id}`)
    return data
  },

  async criarEscala(periodo: string): Promise<Escala> {
    const { data } = await api.post<Escala>('/api/escalas', { periodo })
    return data
  },

  async publicarEscala(id: number): Promise<Escala> {
    const { data } = await api.patch<Escala>(`/api/escalas/${id}/publicar`)
    return data
  },

  async listarAlocacoes(escalaId: number): Promise<Alocacao[]> {
    const { data } = await api.get<Alocacao[]>(`/api/escalas/${escalaId}/alocacoes`)
    return data
  },

  async listarAlocacoesFuncionario(funcionarioId: number): Promise<Alocacao[]> {
    const { data } = await api.get<Alocacao[]>(
      `/api/escalas/alocacoes/funcionario/${funcionarioId}`,
    )
    return data
  },

  async validarAlocacao(
    dto: AlocacaoRequestDTO,
  ): Promise<ValidacaoAlocacaoResponseDTO> {
    const { data } = await api.post<ValidacaoAlocacaoResponseDTO>(
      '/api/escalas/alocacoes/validar',
      dto,
    )
    return data
  },

  async alocarFuncionario(dto: AlocacaoRequestDTO): Promise<Alocacao> {
    const { data } = await api.post<Alocacao>('/api/escalas/alocacoes', dto)
    return data
  },

  async atualizarStatusAlocacao(
    id: number,
    status: StatusAlocacao,
  ): Promise<Alocacao> {
    const { data } = await api.patch<Alocacao>(
      `/api/escalas/alocacoes/${id}/status`,
      null,
      { params: { status } },
    )
    return data
  },

  async cancelarAlocacao(id: number): Promise<void> {
    await api.delete(`/api/escalas/alocacoes/${id}`)
  },

  // ==========================================
  // 4. RH, Presença, Férias e Afastamentos
  // ==========================================

  async registrarPresenca(dto: PresencaRequestDTO): Promise<Presenca> {
    const { data } = await api.post<Presenca>('/api/rh/presencas', dto)
    return data
  },

  async registrarAusencia(dto: AusenciaRequestDTO): Promise<Presenca> {
    const { data } = await api.post<Presenca>('/api/rh/ausencias', dto)
    return data
  },

  async buscarPresencaPorAlocacao(alocacaoId: number): Promise<Presenca> {
    const { data } = await api.get<Presenca>(
      `/api/rh/presencas/alocacao/${alocacaoId}`,
    )
    return data
  },

  async consultarDisponibilidade(
    funcionarioId: number,
    dataStr: string,
  ): Promise<DisponibilidadeResponseDTO> {
    const { data } = await api.get<DisponibilidadeResponseDTO>(
      '/api/rh/disponibilidade',
      { params: { funcionarioId, data: dataStr } },
    )
    return data
  },

  async registrarFerias(dto: FeriasRequestDTO): Promise<Ferias> {
    const { data } = await api.post<Ferias>('/api/rh/ferias', dto)
    return data
  },

  async listarFerias(funcionarioId: number): Promise<Ferias[]> {
    const { data } = await api.get<Ferias[]>(
      `/api/rh/ferias/funcionario/${funcionarioId}`,
    )
    return data
  },

  async registrarAfastamento(dto: AfastamentoRequestDTO): Promise<Afastamento> {
    const { data } = await api.post<Afastamento>('/api/rh/afastamentos', dto)
    return data
  },

  async listarAfastamentos(funcionarioId: number): Promise<Afastamento[]> {
    const { data } = await api.get<Afastamento[]>(
      `/api/rh/afastamentos/funcionario/${funcionarioId}`,
    )
    return data
  },

  async gerarRelatorio(
    dataInicio?: string,
    dataFim?: string,
  ): Promise<RelatorioPresencaResponseDTO> {
    const { data } = await api.get<RelatorioPresencaResponseDTO>(
      '/api/rh/relatorio',
      { params: { dataInicio, dataFim } },
    )
    return data
  },
}
