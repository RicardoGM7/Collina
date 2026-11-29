import { useEffect, useState } from 'react'
import { AlertCircle, CheckCircle2, Clock, ShieldCheck, User } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type {
  Alocacao,
  Escala,
  Funcionario,
  Turno,
  ValidacaoAlocacaoResponseDTO,
} from '../../../types/funcionario'
import { formatarDataBr } from '../funcionarioUtils'

interface ModalAlocarFuncionarioProps {
  isOpen: boolean
  onClose: () => void
  dataSelecionada: string
  escala: Escala | null
  turnos: Turno[]
  funcionariosDisponiveis: Funcionario[]
  turnoPreSelecionado?: Turno | null
  funcionarioPreSelecionado?: Funcionario | null
  onAlocacaoSucesso: (alocacao: Alocacao) => void
}

export function ModalAlocarFuncionario({
  isOpen,
  onClose,
  dataSelecionada,
  escala,
  turnos,
  funcionariosDisponiveis,
  turnoPreSelecionado,
  funcionarioPreSelecionado,
  onAlocacaoSucesso,
}: ModalAlocarFuncionarioProps) {
  const [funcionarioId, setFuncionarioId] = useState<number | ''>(
    funcionarioPreSelecionado?.id ?? '',
  )
  const [turnoId, setTurnoId] = useState<number | ''>(
    turnoPreSelecionado?.id ?? '',
  )
  const [validando, setValidando] = useState(false)
  const [salvando, setSalvando] = useState(false)
  const [resultadoValidacao, setResultadoValidacao] =
    useState<ValidacaoAlocacaoResponseDTO | null>(null)

  // Atualiza se props mudarem na abertura
  useEffect(() => {
    if (isOpen) {
      setFuncionarioId(funcionarioPreSelecionado?.id ?? '')
      setTurnoId(turnoPreSelecionado?.id ?? (turnos[0]?.id ?? ''))
      setResultadoValidacao(null)
    }
  }, [isOpen, funcionarioPreSelecionado, turnoPreSelecionado, turnos])

  const validarRegras = async () => {
    if (!escala || !funcionarioId || !turnoId) {
      toast.error('Selecione o funcionário e o turno.')
      return
    }

    setValidando(true)
    try {
      const res = await funcionarioService.validarAlocacao({
        funcionarioId: Number(funcionarioId),
        escalaId: escala.id,
        turnoId: Number(turnoId),
        data: dataSelecionada,
      })
      setResultadoValidacao(res)
      if (res.valido) {
        toast.success('Validação concluída: regras da CLT e descansos respeitados!')
      } else {
        toast.error('Alocação viola regras trabalhistas.')
      }
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao validar alocação.'))
    } finally {
      setValidando(false)
    }
  }

  const handleSalvar = async () => {
    if (!escala) {
      toast.error('Nenhuma escala ativa para o período.')
      return
    }
    if (!funcionarioId || !turnoId) {
      toast.error('Preencha todos os campos.')
      return
    }

    setSalvando(true)
    try {
      const alocada = await funcionarioService.alocarFuncionario({
        funcionarioId: Number(funcionarioId),
        escalaId: escala.id,
        turnoId: Number(turnoId),
        data: dataSelecionada,
      })
      toast.success('Funcionário alocado com sucesso!')
      onAlocacaoSucesso(alocada)
      onClose()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Não foi possível alocar o funcionário.'))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Alocar Funcionário"
      subtitle={`Data: ${formatarDataBr(dataSelecionada)} • Escala ${escala?.periodo ?? ''}`}
      maxWidth={500}
      footer={
        <div style={{ display: 'flex', gap: '10px', justifyContent: 'flex-end', width: '100%' }}>
          <button
            type="button"
            onClick={onClose}
            className="escala-btn-secondary"
            disabled={salvando}
          >
            Cancelar
          </button>
          <button
            type="button"
            onClick={handleSalvar}
            className="escala-btn-primary"
            disabled={salvando || !funcionarioId || !turnoId}
          >
            {salvando ? 'Alocando...' : 'Confirmar Alocação'}
          </button>
        </div>
      }
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        <div>
          <label className="escala-form-label">
            <User size={14} /> Funcionário Disponível
          </label>
          <select
            className="escala-form-select"
            value={funcionarioId}
            onChange={(e) => {
              setFuncionarioId(e.target.value ? Number(e.target.value) : '')
              setResultadoValidacao(null)
            }}
          >
            <option value="">Selecione um funcionário...</option>
            {funcionariosDisponiveis.map((f) => (
              <option key={f.id} value={f.id}>
                {f.nome} ({f.cargo})
              </option>
            ))}
          </select>
        </div>

        <div>
          <label className="escala-form-label">
            <Clock size={14} /> Turno
          </label>
          <select
            className="escala-form-select"
            value={turnoId}
            onChange={(e) => {
              setTurnoId(e.target.value ? Number(e.target.value) : '')
              setResultadoValidacao(null)
            }}
          >
            <option value="">Selecione o turno...</option>
            {turnos.map((t) => (
              <option key={t.id} value={t.id}>
                {t.nome} ({t.horaInicio} - {t.horaFim} • {t.duracao || 'Turno'})
              </option>
            ))}
          </select>
        </div>

        <div style={{ display: 'flex', justifyContent: 'flex-start' }}>
          <button
            type="button"
            onClick={validarRegras}
            disabled={validando || !funcionarioId || !turnoId}
            className="escala-btn-outline"
            style={{ fontSize: '12px', padding: '6px 12px' }}
          >
            <ShieldCheck size={14} />
            {validando ? 'Validando CLT...' : 'Validar Regras CLT / Descanso'}
          </button>
        </div>

        {resultadoValidacao && (
          <div
            style={{
              padding: '12px 14px',
              borderRadius: '12px',
              backgroundColor: resultadoValidacao.valido ? '#F0FDF4' : '#FEF2F2',
              border: `1px solid ${
                resultadoValidacao.valido ? '#BBF7D0' : '#FECACA'
              }`,
              fontSize: '13px',
            }}
          >
            <div
              style={{
                display: 'flex',
                alignItems: 'center',
                gap: '8px',
                fontWeight: 700,
                color: resultadoValidacao.valido ? '#166534' : '#991B1B',
                marginBottom: '4px',
              }}
            >
              {resultadoValidacao.valido ? (
                <>
                  <CheckCircle2 size={16} /> Alocação Válida
                </>
              ) : (
                <>
                  <AlertCircle size={16} /> Violações Identificadas
                </>
              )}
            </div>

            {resultadoValidacao.valido ? (
              <p style={{ color: '#166534', margin: 0 }}>
                Todos os critérios trabalhistas atendidos (intervalo de 11h, limite diário e semanal).
              </p>
            ) : (
              <ul style={{ margin: '6px 0 0 16px', color: '#991B1B' }}>
                {resultadoValidacao.motivos.map((m, idx) => (
                  <li key={idx}>{m}</li>
                ))}
              </ul>
            )}
          </div>
        )}
      </div>
    </Modal>
  )
}
