import { useEffect, useState } from 'react'
import { Calendar, CheckCircle2, RefreshCw, TrendingUp, Users, XCircle } from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type { RelatorioPresencaResponseDTO } from '../../../types/funcionario'
import { formatarDataBr, getHojeIso } from '../funcionarioUtils'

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

  const maisPresentes = relatorio?.maisPresentes ?? []
  const maisAusentes = relatorio?.maisAusentes ?? []
  const datasMaiorAusencia = Object.entries(relatorio?.datasMaiorAusencia ?? {})
  const totalAlocacoes = relatorio?.totalAlocacoes ?? 0
  const totalPresencas = relatorio?.totalPresencas ?? 0
  const totalAusencias = relatorio?.totalAusencias ?? 0
  const porcentagemPresenca = relatorio?.porcentagemPresenca ?? 0

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Relatório de Presenças e Ausências"
      subtitle="Resumo consolidado de frequência da equipe no período (RF-FU09)"
      maxWidth={740}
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

        {/* Conteúdo */}
        {carregando ? (
          <div
            style={{
              padding: '32px',
              textAlign: 'center',
              color: '#64748B',
              border: '1px solid #E2E8F0',
              borderRadius: '14px',
              fontSize: '13px',
            }}
          >
            Carregando relatório de presenças...
          </div>
        ) : !relatorio || totalAlocacoes === 0 ? (
          <div
            style={{
              padding: '32px',
              textAlign: 'center',
              color: '#64748B',
              border: '1px solid #E2E8F0',
              borderRadius: '14px',
              fontSize: '13px',
            }}
          >
            Nenhuma presença ou ausência registrada no período selecionado.
          </div>
        ) : (
          <>
            {/* KPIs */}
            <div
              style={{
                display: 'grid',
                gridTemplateColumns: 'repeat(auto-fit, minmax(140px, 1fr))',
                gap: '10px',
              }}
            >
              <div style={{ padding: '14px', borderRadius: '12px', background: '#F8FAFC', border: '1px solid #E2E8F0' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', color: '#64748B', fontWeight: 600 }}>
                  <Users size={14} /> Registros
                </div>
                <div style={{ marginTop: '6px', fontSize: '22px', fontWeight: 800, color: '#0B1F33' }}>
                  {totalAlocacoes}
                </div>
              </div>

              <div style={{ padding: '14px', borderRadius: '12px', background: '#F0FDF4', border: '1px solid #BBF7D0' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', color: '#15803D', fontWeight: 600 }}>
                  <CheckCircle2 size={14} /> Presenças
                </div>
                <div style={{ marginTop: '6px', fontSize: '22px', fontWeight: 800, color: '#16A34A' }}>
                  {totalPresencas}
                </div>
              </div>

              <div style={{ padding: '14px', borderRadius: '12px', background: '#FEF2F2', border: '1px solid #FECACA' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', color: '#B91C1C', fontWeight: 600 }}>
                  <XCircle size={14} /> Ausências
                </div>
                <div style={{ marginTop: '6px', fontSize: '22px', fontWeight: 800, color: '#DC2626' }}>
                  {totalAusencias}
                </div>
              </div>

              <div style={{ padding: '14px', borderRadius: '12px', background: '#EFF6FF', border: '1px solid #BFDBFE' }}>
                <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '12px', color: '#1D4ED8', fontWeight: 600 }}>
                  <TrendingUp size={14} /> Taxa de Presença
                </div>
                <div style={{ marginTop: '6px', fontSize: '22px', fontWeight: 800, color: '#0B1F33' }}>
                  {porcentagemPresenca.toFixed(1)}%
                </div>
              </div>
            </div>

            {/* Rankings */}
            <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fit, minmax(260px, 1fr))', gap: '12px' }}>
              <div style={{ border: '1px solid #E2E8F0', borderRadius: '14px', overflow: 'hidden' }}>
                <div style={{ padding: '10px 14px', background: '#F8FAFC', borderBottom: '1px solid #E2E8F0', fontSize: '13px', fontWeight: 700, color: '#0B1F33' }}>
                  Mais Presentes
                </div>
                {maisPresentes.length === 0 ? (
                  <div style={{ padding: '16px', fontSize: '13px', color: '#64748B', textAlign: 'center' }}>
                    Sem presenças no período.
                  </div>
                ) : (
                  <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
                    <tbody>
                      {maisPresentes.map((item) => (
                        <tr key={item.funcionarioId} style={{ borderBottom: '1px solid #F1F5F9' }}>
                          <td style={{ padding: '9px 14px', fontWeight: 600, color: '#0B1F33' }}>{item.nome}</td>
                          <td style={{ padding: '9px 14px', textAlign: 'right', fontWeight: 700, color: '#16A34A' }}>
                            {item.quantidade} {item.quantidade === 1 ? 'presença' : 'presenças'}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>

              <div style={{ border: '1px solid #E2E8F0', borderRadius: '14px', overflow: 'hidden' }}>
                <div style={{ padding: '10px 14px', background: '#F8FAFC', borderBottom: '1px solid #E2E8F0', fontSize: '13px', fontWeight: 700, color: '#0B1F33' }}>
                  Mais Ausentes
                </div>
                {maisAusentes.length === 0 ? (
                  <div style={{ padding: '16px', fontSize: '13px', color: '#64748B', textAlign: 'center' }}>
                    Nenhuma ausência no período.
                  </div>
                ) : (
                  <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
                    <tbody>
                      {maisAusentes.map((item) => (
                        <tr key={item.funcionarioId} style={{ borderBottom: '1px solid #F1F5F9' }}>
                          <td style={{ padding: '9px 14px', fontWeight: 600, color: '#0B1F33' }}>{item.nome}</td>
                          <td style={{ padding: '9px 14px', textAlign: 'right', fontWeight: 700, color: '#DC2626' }}>
                            {item.quantidade} {item.quantidade === 1 ? 'ausência' : 'ausências'}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                )}
              </div>
            </div>

            {/* Datas com maior ausência */}
            {datasMaiorAusencia.length > 0 && (
              <div style={{ border: '1px solid #E2E8F0', borderRadius: '14px', overflow: 'hidden' }}>
                <div style={{ padding: '10px 14px', background: '#F8FAFC', borderBottom: '1px solid #E2E8F0', fontSize: '13px', fontWeight: 700, color: '#0B1F33' }}>
                  Datas com Maior Ausência
                </div>
                <table style={{ width: '100%', borderCollapse: 'collapse', fontSize: '13px' }}>
                  <tbody>
                    {datasMaiorAusencia.map(([dataIso, qtd]) => (
                      <tr key={dataIso} style={{ borderBottom: '1px solid #F1F5F9' }}>
                        <td style={{ padding: '9px 14px', fontWeight: 600, color: '#0B1F33' }}>
                          {formatarDataBr(dataIso)}
                        </td>
                        <td style={{ padding: '9px 14px', textAlign: 'right', fontWeight: 700, color: '#DC2626' }}>
                          {qtd} {qtd === 1 ? 'ausência' : 'ausências'}
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </>
        )}
      </div>
    </Modal>
  )
}
