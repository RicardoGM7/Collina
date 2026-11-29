import { useState } from 'react'
import { AlertCircle, Calendar, Plus, Umbrella, User } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type {
  Funcionario,
  TipoAfastamento,
  TipoFerias,
} from '../../../types/funcionario'
import { getHojeIso } from '../funcionarioUtils'

interface ModalFeriasAfastamentoProps {
  isOpen: boolean
  onClose: () => void
  funcionarios: Funcionario[]
  onAtualizacao: () => void
}

export function ModalFeriasAfastamento({
  isOpen,
  onClose,
  funcionarios,
  onAtualizacao,
}: ModalFeriasAfastamentoProps) {
  const [tipoRegistro, setTipoRegistro] = useState<'FERIAS' | 'AFASTAMENTO'>('FERIAS')
  const [funcionarioId, setFuncionarioId] = useState<number | ''>(
    funcionarios[0]?.id ?? '',
  )
  const [dataInicio, setDataInicio] = useState(getHojeIso())
  const [dataFim, setDataFim] = useState(getHojeIso())
  const [tipoFerias, setTipoFerias] = useState<TipoFerias>('REGULAR')
  const [tipoAfastamento, setTipoAfastamento] = useState<TipoAfastamento>('MEDICO')
  const [salvando, setSalvando] = useState(false)

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault()

    if (!funcionarioId || !dataInicio || !dataFim) {
      toast.error('Preencha todos os campos obrigatórios.')
      return
    }

    setSalvando(true)
    try {
      if (tipoRegistro === 'FERIAS') {
        await funcionarioService.registrarFerias({
          funcionarioId: Number(funcionarioId),
          dataInicio,
          dataFim,
          tipo: tipoFerias,
        })
        toast.success('Férias registradas com sucesso!')
      } else {
        await funcionarioService.registrarAfastamento({
          funcionarioId: Number(funcionarioId),
          dataInicio,
          dataFim,
          tipo: tipoAfastamento,
        })
        toast.success('Afastamento registrado com sucesso!')
      }

      onAtualizacao()
      onClose()
    } catch (err) {
      toast.error(
        getApiErrorMessage(
          err,
          `Erro ao registrar ${tipoRegistro === 'FERIAS' ? 'férias' : 'afastamento'}.`,
        ),
      )
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Registrar Férias & Afastamentos"
      subtitle="Colaboradores em férias ou afastamento tornam-se indisponíveis para escalas no período."
      maxWidth={480}
    >
      <form onSubmit={handleSubmit} style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
        {/* Alternador de tipo */}
        <div className="escala-modal-tabs">
          <button
            type="button"
            className={`escala-modal-tab-btn ${tipoRegistro === 'FERIAS' ? 'active' : ''}`}
            onClick={() => setTipoRegistro('FERIAS')}
          >
            <Umbrella size={14} /> Férias (RF-FU10)
          </button>
          <button
            type="button"
            className={`escala-modal-tab-btn ${tipoRegistro === 'AFASTAMENTO' ? 'active' : ''}`}
            onClick={() => setTipoRegistro('AFASTAMENTO')}
          >
            <AlertCircle size={14} /> Afastamento (RF-FU11)
          </button>
        </div>

        <div>
          <label className="escala-form-label">
            <User size={14} /> Funcionário *
          </label>
          <select
            className="escala-form-select"
            value={funcionarioId}
            onChange={(e) => setFuncionarioId(e.target.value ? Number(e.target.value) : '')}
            required
          >
            <option value="">Selecione o colaborador...</option>
            {funcionarios.map((f) => (
              <option key={f.id} value={f.id}>
                {f.nome} ({f.cargo})
              </option>
            ))}
          </select>
        </div>

        {tipoRegistro === 'FERIAS' ? (
          <div>
            <label className="escala-form-label">Tipo de Férias</label>
            <select
              className="escala-form-select"
              value={tipoFerias}
              onChange={(e) => setTipoFerias(e.target.value as TipoFerias)}
            >
              <option value="REGULAR">Regular (30 dias ou período normal)</option>
              <option value="COLETIVA">Coletiva</option>
              <option value="ABONO">Abono Pecuniário</option>
            </select>
          </div>
        ) : (
          <div>
            <label className="escala-form-label">Tipo de Afastamento</label>
            <select
              className="escala-form-select"
              value={tipoAfastamento}
              onChange={(e) => setTipoAfastamento(e.target.value as TipoAfastamento)}
            >
              <option value="MEDICO">Médico (Atestado / Doença)</option>
              <option value="MATERNIDADE">Licença Maternidade</option>
              <option value="PATERNIDADE">Licença Paternidade</option>
              <option value="JURIDICO">Jurídico / Judicial</option>
              <option value="OUTROS">Outros Motivos</option>
            </select>
          </div>
        )}

        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '12px' }}>
          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data de Início *
            </label>
            <input
              type="date"
              required
              className="escala-form-input"
              value={dataInicio}
              onChange={(e) => setDataInicio(e.target.value)}
            />
          </div>

          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data de Término *
            </label>
            <input
              type="date"
              required
              className="escala-form-input"
              value={dataFim}
              onChange={(e) => setDataFim(e.target.value)}
            />
          </div>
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
            disabled={salvando || !funcionarioId}
          >
            <Plus size={14} />
            {salvando ? 'Salvando...' : 'Confirmar Registro'}
          </button>
        </div>
      </form>
    </Modal>
  )
}
