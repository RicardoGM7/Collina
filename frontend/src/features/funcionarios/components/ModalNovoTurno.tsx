import { useState } from 'react'
import { Clock, Plus } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type { Turno } from '../../../types/funcionario'

interface ModalNovoTurnoProps {
  isOpen: boolean
  onClose: () => void
  onTurnoCriado: (t: Turno) => void
}

export function ModalNovoTurno({
  isOpen,
  onClose,
  onTurnoCriado,
}: ModalNovoTurnoProps) {
  const [nome, setNome] = useState('')
  const [horaInicio, setHoraInicio] = useState('08:00')
  const [horaFim, setHoraFim] = useState('14:00')
  const [salvando, setSalvando] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()

    if (!nome.trim() || !horaInicio || !horaFim) {
      toast.error('Preencha todos os campos do turno.')
      return
    }

    setSalvando(true)
    try {
      const criado = await funcionarioService.criarTurno({
        nome: nome.trim(),
        horaInicio,
        horaFim,
      })

      toast.success(`Turno "${criado.nome}" criado com sucesso!`)
      onTurnoCriado(criado)
      onClose()

      setNome('')
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao criar turno.'))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Cadastrar Novo Turno"
      subtitle="Defina o nome e o intervalo de horário para alocação da equipe."
      maxWidth={460}
    >
      <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        <div>
          <label className="escala-form-label">Nome do Turno *</label>
          <input
            type="text"
            required
            placeholder="Ex.: Manhã, Tarde, Noturno, Apoio Especial..."
            className="escala-form-input"
            value={nome}
            onChange={(e) => setNome(e.target.value)}
          />
        </div>

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">
              <Clock size={14} /> Horário de Início *
            </label>
            <input
              type="time"
              required
              className="escala-form-input"
              value={horaInicio}
              onChange={(e) => setHoraInicio(e.target.value)}
            />
          </div>

          <div>
            <label className="escala-form-label">
              <Clock size={14} /> Horário de Fim *
            </label>
            <input
              type="time"
              required
              className="escala-form-input"
              value={horaFim}
              onChange={(e) => setHoraFim(e.target.value)}
            />
          </div>
        </div>

        <p style={{ fontSize: '12px', color: '#64748B', margin: '4px 0 0 0' }}>
          Nota: Turnos que cruzam a meia-noite (ex.: 22:00 às 06:00) são calculados
          automaticamente pelo sistema.
        </p>

        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '12px' }}>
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
            <Plus size={14} />
            {salvando ? 'Criando...' : 'Criar Turno'}
          </button>
        </div>
      </form>
    </Modal>
  )
}
