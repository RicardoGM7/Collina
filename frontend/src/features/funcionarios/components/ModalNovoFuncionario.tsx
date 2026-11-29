import { useState } from 'react'
import { Briefcase, Calendar, DollarSign, FileText, User } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type {
  Funcionario,
  StatusFuncionario,
  TipoContrato,
} from '../../../types/funcionario'
import { getHojeIso } from '../funcionarioUtils'

interface ModalNovoFuncionarioProps {
  isOpen: boolean
  onClose: () => void
  onFuncionarioCadastrado: (f: Funcionario) => void
}

export function ModalNovoFuncionario({
  isOpen,
  onClose,
  onFuncionarioCadastrado,
}: ModalNovoFuncionarioProps) {
  const [nome, setNome] = useState('')
  const [cpf, setCpf] = useState('')
  const [dataNascimento, setDataNascimento] = useState('1995-01-01')
  const [dataAdmissao, setDataAdmissao] = useState(getHojeIso())
  const [cargo, setCargo] = useState('')
  const [status, setStatus] = useState<StatusFuncionario>('ATIVO')
  const [tipoContrato, setTipoContrato] = useState<TipoContrato>('CLT')
  const [salario, setSalario] = useState('2500.00')

  const [salvando, setSalvando] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()

    if (!nome.trim() || !cpf.trim() || !cargo.trim()) {
      toast.error('Preencha os campos obrigatórios (Nome, CPF e Cargo).')
      return
    }

    setSalvando(true)
    try {
      const criado = await funcionarioService.cadastrar({
        nome: nome.trim(),
        cpf: cpf.trim(),
        dataNascimento,
        dataAdmissao,
        cargo: cargo.trim(),
        status,
        tipoContrato,
        salario: salario ? parseFloat(salario) : undefined,
      })

      toast.success(`Funcionário ${criado.nome} cadastrado com sucesso!`)
      onFuncionarioCadastrado(criado)
      onClose()

      // Reset
      setNome('')
      setCpf('')
      setCargo('')
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao cadastrar funcionário.'))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Cadastrar Funcionário"
      subtitle="Cadastre um novo colaborador e defina sua relação contratual inicial."
      maxWidth={540}
    >
      <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        <div style={{ display: 'grid', gridTemplateColumns: '1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">
              <User size={14} /> Nome Completo *
            </label>
            <input
              type="text"
              required
              placeholder="Ex.: Carlos Eduardo Silva"
              className="escala-form-input"
              value={nome}
              onChange={(e) => setNome(e.target.value)}
            />
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">
              <FileText size={14} /> CPF *
            </label>
            <input
              type="text"
              required
              placeholder="000.000.000-00"
              className="escala-form-input"
              value={cpf}
              onChange={(e) => setCpf(e.target.value)}
            />
          </div>

          <div>
            <label className="escala-form-label">
              <Briefcase size={14} /> Cargo *
            </label>
            <input
              type="text"
              required
              placeholder="Ex.: Recepcionista, Operador..."
              className="escala-form-input"
              value={cargo}
              onChange={(e) => setCargo(e.target.value)}
            />
          </div>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data de Nascimento
            </label>
            <input
              type="date"
              required
              className="escala-form-input"
              value={dataNascimento}
              onChange={(e) => setDataNascimento(e.target.value)}
            />
          </div>

          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data de Admissão
            </label>
            <input
              type="date"
              required
              className="escala-form-input"
              value={dataAdmissao}
              onChange={(e) => setDataAdmissao(e.target.value)}
            />
          </div>
        </div>

        <div style={{ borderTop: '1px solid #E2E8F0', paddingTop: '12px' }}>
          <span style={{ fontSize: '13px', fontWeight: 700, color: '#0B1F33' }}>
            Dados do Contrato Inicial
          </span>
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">Tipo de Contrato</label>
            <select
              className="escala-form-select"
              value={tipoContrato}
              onChange={(e) => setTipoContrato(e.target.value as TipoContrato)}
            >
              <option value="CLT">CLT</option>
              <option value="PJ">PJ</option>
              <option value="ESTAGIO">Estágio</option>
              <option value="TEMPORARIO">Temporário</option>
            </select>
          </div>

          <div>
            <label className="escala-form-label">
              <DollarSign size={14} /> Salário Base (R$)
            </label>
            <input
              type="number"
              step="0.01"
              min="0"
              placeholder="2500.00"
              className="escala-form-input"
              value={salario}
              onChange={(e) => setSalario(e.target.value)}
            />
          </div>
        </div>

        <div>
          <label className="escala-form-label">Status do Colaborador</label>
          <select
            className="escala-form-select"
            value={status}
            onChange={(e) => setStatus(e.target.value as StatusFuncionario)}
          >
            <option value="ATIVO">Ativo</option>
            <option value="INATIVO">Inativo</option>
          </select>
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '10px' }}>
          <button
            type="button"
            className="escala-btn-secondary"
            onClick={onClose}
            disabled={salvando}
          >
            Cancelar
          </button>
          <button
            type="submit"
            className="escala-btn-primary"
            disabled={salvando}
          >
            {salvando ? 'Salvando...' : 'Salvar Funcionário'}
          </button>
        </div>
      </form>
    </Modal>
  )
}
