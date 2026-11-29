import { useEffect, useState } from 'react'
import {
  Calendar,
  CheckCircle,
  Clock,
  Trash2,
  User,
  UserCheck,
  UserX,
} from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type { Alocacao, Presenca } from '../../../types/funcionario'
import { formatarDataBr } from '../funcionarioUtils'

interface ModalDetalhesAlocacaoProps {
  isOpen: boolean
  onClose: () => void
  alocacao: Alocacao | null
  onAlocacaoAtualizada: () => void
  onAlocacaoRemovida: (id: number) => void
}

export function ModalDetalhesAlocacao({
  isOpen,
  onClose,
  alocacao,
  onAlocacaoAtualizada,
  onAlocacaoRemovida,
}: ModalDetalhesAlocacaoProps) {
  const [aba, setAba] = useState<'info' | 'presenca' | 'ausencia'>('info')
  const [salvando, setSalvando] = useState(false)
  const [presencaExistente, setPresencaExistente] = useState<Presenca | null>(null)

  // Campos para bater ponto
  const [horaEntrada, setHoraEntrada] = useState('08:00')
  const [horaSaida, setHoraSaida] = useState('14:00')

  // Campos para ausência
  const [justificada, setJustificada] = useState(true)
  const [motivoAusencia, setMotivoAusencia] = useState('')

  useEffect(() => {
    if (isOpen && alocacao) {
      setAba('info')
      setPresencaExistente(null)
      funcionarioService
        .buscarPresencaPorAlocacao(alocacao.id)
        .then((p) => {
          setPresencaExistente(p)
          if (p.entrada) {
            setHoraEntrada(p.entrada.split('T')[1]?.substring(0, 5) || '08:00')
          }
          if (p.saida) {
            setHoraSaida(p.saida.split('T')[1]?.substring(0, 5) || '14:00')
          }
        })
        .catch(() => {
          setPresencaExistente(null)
        })
    }
  }, [isOpen, alocacao])

  if (!alocacao) return null

  const handleRegistrarPresenca = async () => {
    setSalvando(true)
    try {
      const entradaIso = `${alocacao.data}T${horaEntrada}:00`
      const saidaIso = `${alocacao.data}T${horaSaida}:00`

      await funcionarioService.registrarPresenca({
        alocacaoId: alocacao.id,
        entrada: entradaIso,
        saida: saidaIso,
        status: 'PRESENTE',
      })
      toast.success('Ponto/presença registrado com sucesso!')
      onAlocacaoAtualizada()
      onClose()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao registrar presença.'))
    } finally {
      setSalvando(false)
    }
  }

  const handleRegistrarAusencia = async () => {
    if (!motivoAusencia.trim()) {
      toast.error('Informe o motivo da ausência.')
      return
    }

    setSalvando(true)
    try {
      await funcionarioService.registrarAusencia({
        alocacaoId: alocacao.id,
        justificada,
        motivo: motivoAusencia.trim(),
      })
      toast.success('Ausência registrada com sucesso!')
      onAlocacaoAtualizada()
      onClose()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao registrar ausência.'))
    } finally {
      setSalvando(false)
    }
  }

  const handleDesalocar = async () => {
    if (!window.confirm(`Deseja remover ${alocacao.nomeFuncionario} deste turno?`)) {
      return
    }

    setSalvando(true)
    try {
      await funcionarioService.cancelarAlocacao(alocacao.id)
      toast.success('Alocação removida com sucesso!')
      onAlocacaoRemovida(alocacao.id)
      onClose()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao remover alocação.'))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Gestão da Alocação"
      subtitle={`${alocacao.nomeFuncionario} • ${alocacao.cargoFuncionario}`}
      maxWidth={520}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {/* Abas */}
        <div className="escala-modal-tabs">
          <button
            type="button"
            className={`escala-modal-tab-btn ${aba === 'info' ? 'active' : ''}`}
            onClick={() => setAba('info')}
          >
            Informações
          </button>
          <button
            type="button"
            className={`escala-modal-tab-btn ${aba === 'presenca' ? 'active' : ''}`}
            onClick={() => setAba('presenca')}
          >
            Registrar Ponto
          </button>
          <button
            type="button"
            className={`escala-modal-tab-btn ${aba === 'ausencia' ? 'active' : ''}`}
            onClick={() => setAba('ausencia')}
          >
            Registrar Ausência
          </button>
        </div>

        {aba === 'info' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <div className="escala-info-card">
              <div className="escala-info-row">
                <span className="escala-info-label">
                  <User size={14} /> Funcionário:
                </span>
                <span className="escala-info-value">{alocacao.nomeFuncionario}</span>
              </div>
              <div className="escala-info-row">
                <span className="escala-info-label">Cargo:</span>
                <span className="escala-info-value">{alocacao.cargoFuncionario}</span>
              </div>
              <div className="escala-info-row">
                <span className="escala-info-label">
                  <Calendar size={14} /> Data do Turno:
                </span>
                <span className="escala-info-value">{formatarDataBr(alocacao.data)}</span>
              </div>
              <div className="escala-info-row">
                <span className="escala-info-label">
                  <Clock size={14} /> Turno:
                </span>
                <span className="escala-info-value">
                  {alocacao.nomeTurno} ({alocacao.duracaoTurno || 'Escalado'})
                </span>
              </div>
              <div className="escala-info-row">
                <span className="escala-info-label">Status da Alocação:</span>
                <span className="escala-badge-pill escala-badge-success">
                  {alocacao.status}
                </span>
              </div>
              {presencaExistente && (
                <div className="escala-info-row">
                  <span className="escala-info-label">Presença:</span>
                  <span
                    className={`escala-badge-pill ${
                      presencaExistente.status === 'PRESENTE'
                        ? 'escala-badge-success'
                        : 'escala-badge-warning'
                    }`}
                  >
                    {presencaExistente.status}
                    {presencaExistente.horasTrabalhadas
                      ? ` (${presencaExistente.horasTrabalhadas}h)`
                      : ''}
                  </span>
                </div>
              )}
            </div>

            <div style={{ display: 'flex', justifyContent: 'space-between', marginTop: '8px' }}>
              <button
                type="button"
                onClick={handleDesalocar}
                disabled={salvando}
                className="escala-btn-danger"
              >
                <Trash2 size={14} />
                Desalocar Funcionário
              </button>

              <button
                type="button"
                onClick={() => setAba('presenca')}
                className="escala-btn-primary"
              >
                <UserCheck size={14} />
                Bater Ponto / Presença
              </button>
            </div>
          </div>
        )}

        {aba === 'presenca' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <p style={{ fontSize: '13px', color: '#64748B', margin: 0 }}>
              Informe os horários de entrada e saída para calcular a carga horária e presença
              (RF-FU08).
            </p>

            <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
              <div>
                <label className="escala-form-label">
                  <Clock size={14} /> Horário de Entrada
                </label>
                <input
                  type="time"
                  className="escala-form-input"
                  value={horaEntrada}
                  onChange={(e) => setHoraEntrada(e.target.value)}
                />
              </div>

              <div>
                <label className="escala-form-label">
                  <Clock size={14} /> Horário de Saída
                </label>
                <input
                  type="time"
                  className="escala-form-input"
                  value={horaSaida}
                  onChange={(e) => setHoraSaida(e.target.value)}
                />
              </div>
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '10px' }}>
              <button
                type="button"
                className="escala-btn-secondary"
                onClick={() => setAba('info')}
              >
                Voltar
              </button>
              <button
                type="button"
                className="escala-btn-primary"
                disabled={salvando}
                onClick={handleRegistrarPresenca}
              >
                <CheckCircle size={14} />
                {salvando ? 'Registrando...' : 'Confirmar Presença'}
              </button>
            </div>
          </div>
        )}

        {aba === 'ausencia' && (
          <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
            <p style={{ fontSize: '13px', color: '#64748B', margin: 0 }}>
              Registre a ausência do funcionário neste turno, especificando se foi justificada
              ou falta não justificada.
            </p>

            <label style={{ display: 'flex', alignItems: 'center', gap: '8px', cursor: 'pointer' }}>
              <input
                type="checkbox"
                checked={justificada}
                onChange={(e) => setJustificada(e.target.checked)}
                style={{ width: '16px', height: '16px' }}
              />
              <span style={{ fontSize: '13px', fontWeight: 600, color: '#0B1F33' }}>
                Ausência Justificada (atestado, declaração, etc.)
              </span>
            </label>

            <div>
              <label className="escala-form-label">Motivo da Ausência</label>
              <textarea
                className="escala-form-textarea"
                rows={3}
                placeholder="Ex.: Consulta médica agendada, licença prévia..."
                value={motivoAusencia}
                onChange={(e) => setMotivoAusencia(e.target.value)}
              />
            </div>

            <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '10px' }}>
              <button
                type="button"
                className="escala-btn-secondary"
                onClick={() => setAba('info')}
              >
                Voltar
              </button>
              <button
                type="button"
                className="escala-btn-danger"
                disabled={salvando}
                onClick={handleRegistrarAusencia}
              >
                <UserX size={14} />
                {salvando ? 'Registrando...' : 'Registrar Ausência'}
              </button>
            </div>
          </div>
        )}
      </div>
    </Modal>
  )
}
