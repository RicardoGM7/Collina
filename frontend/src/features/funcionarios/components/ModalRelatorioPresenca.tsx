import { useEffect, useState } from 'react'
import { Calendar, RefreshCw } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type { RelatorioPresencaResponseDTO } from '../../../types/funcionario'
import { getHojeIso } from '../funcionarioUtils'

interface ModalRelatorioPresencaProps {
  isOpen: boolean
  onClose: () => void
}

export function ModalRelatorioPresenca({
  isOpen,
  onClose,
}: ModalRelatorioPresencaProps) {
  const [dataInicio, setDataInicio] = useState(() => {
    const d = new Date()
    return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-01`
  })
  const [dataFim, setDataFim] = useState(getHojeIso())
  const [relatorio, setRelatorio] = useState<RelatorioPresencaResponseDTO | null>(null)
  const [carregando, setCarregando] = useState(false)

  const carregarRelatorio = async () => {
    setCarregando(true)
    try {
      const res = await funcionarioService.gerarRelatorio(dataInicio, dataFim)
      setRelatorio(res)
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Não foi possível carregar o relatório.'))
    } finally {
      setCarregando(false)
    }
  }

  useEffect(() => {
    if (isOpen) {
      carregarRelatorio()
    }
  }, [isOpen])

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Relatório de Presenças e Ausências"
      subtitle="Relatório consolidado de horas trabalhadas e faltas (RF-FU09)"
      maxWidth={720}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {/* Filtros de data */}
        <div style={{ display: 'flex', gap: '10px', alignItems: 'flex-end', flexWrap: 'wrap' }}>
          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data Inicial
            </label>
            <input
              type="date"
              className="escala-form-input"
              value={dataInicio}
              onChange={(e) => setDataInicio(e.target.value)}
            />
          </div>

          <div>
            <label className="escala-form-label">
              <Calendar size={14} /> Data Final
            </label>
            <input
              type="date"
              className="escala-form-input"
              value={dataFim}
              onChange={(e) => setDataFim(e.target.value)}
            />
          </div>

          <button
            type="button"
            className="escala-btn-primary"
            onClick={carregarRelatorio}
            disabled={carregando}
            style={{ height: '38px', padding: '0 16px' }}
          >
            <RefreshCw size={14} className={carregando ? 'spin' : ''} />
            {carregando ? 'Filtrando...' : 'Atualizar'}
          </button>
        </div>

        {/* Tabela de Resultados */}
        <div style={{ border: '1px solid #E2E8F0', borderRadius: '14px', overflow: 'hidden' }}>
          <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px', textAlign: 'left' }}>
            <thead>
              <tr style={{ backgroundColor: '#F8FAFC', borderBottom: '1px solid #E2E8F0', color: '#475569', fontWeight: 700 }}>
                <th style={{ padding: '10px 14px' }}>Funcionário</th>
                <th style={{ padding: '10px 14px' }}>Cargo</th>
                <th style={{ padding: '10px 14px', textAlign: 'center' }}>Turnos</th>
                <th style={{ padding: '10px 14px', textAlign: 'center' }}>Presenças</th>
                <th style={{ padding: '10px 14px', textAlign: 'center' }}>Ausências</th>
                <th style={{ padding: '10px 14px', textAlign: 'right' }}>Horas Trabalhadas</th>
              </tr>
            </thead>
            <tbody>
              {carregando ? (
                <tr>
                  <td colSpan={6} style={{ padding: '24px', textAlign: 'center', color: '#64748B' }}>
                    Carregando relatório de presenças...
                  </td>
                </tr>
              ) : !relatorio || relatorio.itens.length === 0 ? (
                <tr>
                  <td colSpan={6} style={{ padding: '24px', textAlign: 'center', color: '#64748B' }}>
                    Nenhuma presença registrada no período selecionado.
                  </td>
                </tr>
              ) : (
                relatorio.itens.map((item) => (
                  <tr key={item.funcionarioId} style={{ borderBottom: '1px solid #F1F5F9' }}>
                    <td style={{ padding: '10px 14px', fontWeight: 600, color: '#0B1F33' }}>
                      {item.nomeFuncionario}
                    </td>
                    <td style={{ padding: '10px 14px', color: '#64748B' }}>
                      {item.cargo}
                    </td>
                    <td style={{ padding: '10px 14px', textAlign: 'center' }}>
                      {item.totalTurnos}
                    </td>
                    <td style={{ padding: '10px 14px', textAlign: 'center', color: '#16A34A', fontWeight: 700 }}>
                      {item.totalPresencas}
                    </td>
                    <td style={{ padding: '10px 14px', textAlign: 'center', color: item.totalAusencias > 0 ? '#DC2626' : '#64748B' }}>
                      {item.totalAusencias} {item.totalAusenciasJustificadas > 0 && `(${item.totalAusenciasJustificadas} just.)`}
                    </td>
                    <td style={{ padding: '10px 14px', textAlign: 'right', fontWeight: 700, color: '#0B1F33' }}>
                      {item.totalHorasTrabalhadas ? `${item.totalHorasTrabalhadas.toFixed(1)}h` : '0h'}
                    </td>
                  </tr>
                ))
              )}
            </tbody>
          </table>
        </div>
      </div>
    </Modal>
  )
}
