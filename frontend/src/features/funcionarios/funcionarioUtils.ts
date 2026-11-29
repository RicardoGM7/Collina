import type { Funcionario, Turno } from '../../types/funcionario'

export function getIniciais(nome: string): string {
  if (!nome) return 'FN'
  const partes = nome.trim().split(/\s+/)
  if (partes.length === 1) {
    return partes[0].substring(0, 2).toUpperCase()
  }
  return (partes[0][0] + partes[partes.length - 1][0]).toUpperCase()
}

export function formatarDataBr(isoDate: string): string {
  if (!isoDate) return ''
  const partes = isoDate.split('-')
  if (partes.length === 3) {
    return `${partes[2]}/${partes[1]}/${partes[0]}`
  }
  return isoDate
}

export function getHojeIso(): string {
  const d = new Date()
  const ano = d.getFullYear()
  const mes = String(d.getMonth() + 1).padStart(2, '0')
  const dia = String(d.getDate()).padStart(2, '0')
  return `${ano}-${mes}-${dia}`
}

export function getPeriodoMes(isoDate: string): string {
  if (!isoDate) return ''
  const partes = isoDate.split('-')
  if (partes.length >= 2) {
    return `${partes[0]}-${partes[1]}`
  }
  return ''
}

export function formatarCpf(cpf: string): string {
  const limpo = cpf.replace(/\D/g, '')
  if (limpo.length !== 11) return cpf
  return limpo.replace(/(\d{3})(\d{3})(\d{3})(\d{2})/, '$1.$2.$3-$4')
}

export function formatarMoeda(valor?: number | null): string {
  if (valor === undefined || valor === null || isNaN(valor)) return 'R$ 0,00'
  return new Intl.NumberFormat('pt-BR', {
    style: 'currency',
    currency: 'BRL',
  }).format(valor)
}

// Cores e ícones de avatar para a lista de Inativos / Indisponíveis (estilo do protótipo)
export const ICONE_CORES_INATIVOS: Record<string, { bg: string; text: string }> = {
  Recepcionista: { bg: '#FFE4E6', text: '#E11D48' },
  Operador: { bg: '#E0F2FE', text: '#0284C7' },
  Instrutora: { bg: '#DCFCE7', text: '#16A34A' },
  Instrutor: { bg: '#DCFCE7', text: '#16A34A' },
  Monitor: { bg: '#FEF3C7', text: '#D97706' },
  'Apoio operacional': { bg: '#FCE7F3', text: '#DB2777' },
  Portaria: { bg: '#E2E8F0', text: '#334155' },
}

export const DEMO_TURNOS: Turno[] = [
  { id: 1, nome: 'Manhã', horaInicio: '06:00', horaFim: '12:00', duracao: '6 horas' },
  { id: 2, nome: 'Intermediário', horaInicio: '08:00', horaFim: '14:00', duracao: '6 horas' },
  { id: 3, nome: 'Tarde', horaInicio: '12:00', horaFim: '18:00', duracao: '6 horas' },
  { id: 4, nome: 'Tarde Estendida', horaInicio: '14:00', horaFim: '20:00', duracao: '6 horas' },
  { id: 5, nome: 'Noite', horaInicio: '18:00', horaFim: '00:00', duracao: '6 horas' },
  { id: 6, nome: 'Madrugada', horaInicio: '22:00', horaFim: '06:00', duracao: '8 horas' },
]

export const DEMO_FUNCIONARIOS: Funcionario[] = [
  {
    id: 1,
    nome: 'Ana Martins',
    cpf: '11122233344',
    dataNascimento: '1995-03-12',
    dataAdmissao: '2023-01-10',
    cargo: 'Operação',
    status: 'ATIVO',
    salarioVigente: 2800,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 2,
    nome: 'Bruno Reis',
    cpf: '22233344455',
    dataNascimento: '1992-07-20',
    dataAdmissao: '2022-05-15',
    cargo: 'Recepção',
    status: 'ATIVO',
    salarioVigente: 2400,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 3,
    nome: 'Carla Souza',
    cpf: '33344455566',
    dataNascimento: '1990-11-05',
    dataAdmissao: '2021-08-01',
    cargo: 'Educação Física',
    status: 'ATIVO',
    salarioVigente: 3500,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 4,
    nome: 'Diego Lima',
    cpf: '44455566677',
    dataNascimento: '1988-02-18',
    dataAdmissao: '2020-03-10',
    cargo: 'Segurança',
    status: 'ATIVO',
    salarioVigente: 2600,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 5,
    nome: 'Elisa Faria',
    cpf: '55566677788',
    dataNascimento: '1994-09-25',
    dataAdmissao: '2023-06-01',
    cargo: 'Manutenção',
    status: 'ATIVO',
    salarioVigente: 2300,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 6,
    nome: 'Felipe Nunes',
    cpf: '66677788899',
    dataNascimento: '1996-12-30',
    dataAdmissao: '2024-02-15',
    cargo: 'Apoio',
    status: 'ATIVO',
    salarioVigente: 2100,
    tipoContratoVigente: 'CLT',
  },
  // Inativos / Indisponíveis
  {
    id: 7,
    nome: 'Mariana Costa',
    cpf: '77788899900',
    dataNascimento: '1993-04-14',
    dataAdmissao: '2022-02-01',
    cargo: 'Recepcionista',
    status: 'ATIVO', // Indisponível (afastamento/férias)
    salarioVigente: 2400,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 8,
    nome: 'Rafael Lima',
    cpf: '88899900011',
    dataNascimento: '1989-10-09',
    dataAdmissao: '2021-04-10',
    cargo: 'Operador',
    status: 'INATIVO',
    salarioVigente: 2500,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 9,
    nome: 'Bianca Souza',
    cpf: '99900011122',
    dataNascimento: '1997-06-18',
    dataAdmissao: '2023-08-20',
    cargo: 'Instrutora',
    status: 'ATIVO', // Indisponível
    salarioVigente: 3200,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 10,
    nome: 'Diego Alves',
    cpf: '10101010101',
    dataNascimento: '1991-01-22',
    dataAdmissao: '2020-11-12',
    cargo: 'Monitor',
    status: 'INATIVO',
    salarioVigente: 2200,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 11,
    nome: 'Camila Rocha',
    cpf: '20202020202',
    dataNascimento: '1995-08-03',
    dataAdmissao: '2022-09-01',
    cargo: 'Apoio operacional',
    status: 'ATIVO', // Indisponível
    salarioVigente: 2100,
    tipoContratoVigente: 'CLT',
  },
  {
    id: 12,
    nome: 'Henrique Melo',
    cpf: '30303030303',
    dataNascimento: '1987-05-19',
    dataAdmissao: '2019-07-01',
    cargo: 'Portaria',
    status: 'INATIVO',
    salarioVigente: 2400,
    tipoContratoVigente: 'CLT',
  },
]
