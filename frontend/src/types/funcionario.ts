export type StatusFuncionario = 'ATIVO' | 'INATIVO'

export type TipoContrato = 'CLT' | 'PJ' | 'ESTAGIO' | 'TEMPORARIO'

export interface RelacaoContratual {
  id: number
  funcionarioId: number
  nomeFuncionario?: string
  tipo: TipoContrato
  salario: number
  dataInicio: string
  dataFim?: string | null
  vigente: boolean
}

export interface EncerramentoContratoDTO {
  dataFim: string
  diasTrabalhados: number
}

export interface RescisaoResponseDTO {
  contratoId: number
  funcionarioId: number
  nomeFuncionario: string
  tipoContrato: TipoContrato
  salarioBase: number
  dataInicio: string
  dataFim: string
  diasTrabalhadosNoMes: number
  valorRescisaoProporcional: number
  mensagem: string
}

export interface Funcionario {
  id: number
  pessoaId?: number
  nome: string
  cpf: string
  dataNascimento: string
  dataAdmissao: string
  cargo: string
  status: StatusFuncionario
  salarioVigente?: number | null
  tipoContratoVigente?: TipoContrato | null
}

export interface FuncionarioFormData {
  nome: string
  cpf: string
  dataNascimento: string
  dataAdmissao: string
  cargo: string
  status?: StatusFuncionario
  tipoContrato?: TipoContrato
  salario?: number
}

export interface Turno {
  id: number
  nome: string
  horaInicio: string // "HH:mm"
  horaFim: string    // "HH:mm"
  duracao?: string
  duracaoMinutos?: number
  duracaoHoras?: number
}

export interface TurnoFormData {
  nome: string
  horaInicio: string
  horaFim: string
}

export type StatusEscala = 'PENDENTE' | 'PUBLICADA' | 'CANCELADA'

export interface Escala {
  id: number
  periodo: string // "YYYY-MM"
  status: StatusEscala
  totalAlocacoes: number
}

export type StatusAlocacao = 'PENDENTE' | 'CONFIRMADA' | 'CANCELADA'

export interface Alocacao {
  id: number
  funcionarioId: number
  nomeFuncionario: string
  cargoFuncionario: string
  escalaId: number
  periodoEscala: string
  turnoId: number
  nomeTurno: string
  duracaoTurno?: string
  data: string // "YYYY-MM-DD"
  status: StatusAlocacao
  presencaRegistrada: boolean
}

export interface AlocacaoRequestDTO {
  funcionarioId: number
  escalaId: number
  turnoId: number
  data: string // "YYYY-MM-DD"
}

export interface ValidacaoAlocacaoResponseDTO {
  valido: boolean
  motivos: string[]
  horasDiariasAcumuladas?: number
  horasSemanaisAcumuladas?: number
}

export type StatusPresenca = 'PRESENTE' | 'AUSENTE' | 'JUSTIFICADA'

export interface Presenca {
  id: number
  alocacaoId: number
  funcionarioId?: number
  nomeFuncionario?: string
  data?: string
  entrada?: string
  saida?: string
  horasTrabalhadas?: number
  status: StatusPresenca
  justificada?: boolean
  motivoAusencia?: string
}

export interface PresencaRequestDTO {
  alocacaoId: number
  entrada: string // ISO string "YYYY-MM-DDTHH:mm:ss"
  saida: string   // ISO string "YYYY-MM-DDTHH:mm:ss"
  status: StatusPresenca
}

export interface AusenciaRequestDTO {
  alocacaoId: number
  justificada: boolean
  motivo: string
}

export type TipoFerias = 'REGULAR' | 'COLETIVAS' | 'ABONO'

export interface Ferias {
  id: number
  funcionarioId: number
  dataInicio: string
  dataFim: string
  tipo: TipoFerias
}

export interface FeriasRequestDTO {
  funcionarioId: number
  dataInicio: string
  dataFim: string
  tipo: TipoFerias
}

export type TipoAfastamento =
  | 'MEDICO'
  | 'LICENCA_MATERNIDADE'
  | 'LICENCA_PATERNIDADE'
  | 'OUTROS'

export interface Afastamento {
  id: number
  funcionarioId: number
  dataInicio: string
  dataFim: string
  tipo: TipoAfastamento
}

export interface AfastamentoRequestDTO {
  funcionarioId: number
  dataInicio: string
  dataFim: string
  tipo: TipoAfastamento
}

export interface DisponibilidadeResponseDTO {
  funcionarioId: number
  nomeFuncionario: string
  data: string
  disponivel: boolean
  motivoIndisponibilidade?: string | null
}

export interface FuncionarioRankingDTO {
  funcionarioId: number
  nome: string
  quantidade: number
}

export interface RelatorioPresencaResponseDTO {
  totalAlocacoes: number
  totalPresencas: number
  totalAusencias: number
  porcentagemPresenca: number
  maisPresentes: FuncionarioRankingDTO[]
  maisAusentes: FuncionarioRankingDTO[]
  datasMaiorAusencia: Record<string, number>
}
