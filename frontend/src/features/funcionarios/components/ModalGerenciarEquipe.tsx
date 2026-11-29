import { useState } from 'react'
import {
  Edit2,
  Plus,
  Search,
  User,
} from 'lucide-react'
import toast from 'react-hot-toast'
import { Modal } from '../../../components/Modal/Modal'
import { getApiErrorMessage } from '../../../services/api'
import { funcionarioService } from '../../../services/funcionarioService'
import type {
  Funcionario,
  RelacaoContratual,
  RescisaoResponseDTO,
  StatusFuncionario,
  TipoContrato,
} from '../../../types/funcionario'
import {
  formatarCpf,
  formatarDataBr,
  formatarMoeda,
  getHojeIso,
  getIniciais,
} from '../funcionarioUtils'

interface ModalGerenciarEquipeProps {
  isOpen: boolean
  onClose: () => void
  funcionarios: Funcionario[]
  onAtualizarFuncionarios: () => void
}

export function ModalGerenciarEquipe({
  isOpen,
  onClose,
  funcionarios,
  onAtualizarFuncionarios,
}: ModalGerenciarEquipeProps) {
  const [busca, setBusca] = useState('')
  const [filtroStatus, setFiltroStatus] = useState<'TODOS' | 'ATIVO' | 'INATIVO'>('TODOS')
  const [funcionarioSelecionado, setFuncionarioSelecionado] = useState<Funcionario | null>(null)

  // Sub-abas do funcionário selecionado
  const [modoEdicao, setModoEdicao] = useState(false)
  const [editCargo, setEditCargo] = useState('')
  const [editStatus, setEditStatus] = useState<StatusFuncionario>('ATIVO')

  // Histórico de contratos
  const [contratos, setContratos] = useState<RelacaoContratual[]>([])
  const [carregandoContratos, setCarregandoContratos] = useState(false)

  // Rescisão de contrato
  const [mostrandoRescisao, setMostrandoRescisao] = useState(false)
  const [contratoParaEncerrar, setContratoParaEncerrar] = useState<RelacaoContratual | null>(null)
  const [dataFimRescisao, setDataFimRescisao] = useState(getHojeIso())
  const [diasTrabalhados, setDiasTrabalhados] = useState(20)
  const [resultadoRescisao, setResultadoRescisao] = useState<RescisaoResponseDTO | null>(null)

  // Novo contrato
  const [mostrandoNovoContrato, setMostrandoNovoContrato] = useState(false)
  const [novoContratoTipo, setNovoContratoTipo] = useState<TipoContrato>('CLT')
  const [novoContratoSalario, setNovoContratoSalario] = useState('3000.00')
  const [novoContratoDataInicio, setNovoContratoDataInicio] = useState(getHojeIso())

  const [salvando, setSalvando] = useState(false)

  const funcionariosFiltrados = funcionarios.filter((f) => {
    const atendeStatus =
      filtroStatus === 'TODOS' || f.status === filtroStatus
    const termo = busca.toLowerCase()
    const atendeBusca =
      f.nome.toLowerCase().includes(termo) ||
      f.cargo.toLowerCase().includes(termo) ||
      f.cpf.includes(termo)
    return atendeStatus && atendeBusca
  })

  const handleSelecionarFuncionario = async (f: Funcionario) => {
    setFuncionarioSelecionado(f)
    setModoEdicao(false)
    setEditCargo(f.cargo)
    setEditStatus(f.status)
    setMostrandoRescisao(false)
    setMostrandoNovoContrato(false)
    setResultadoRescisao(null)

    setCarregandoContratos(true)
    try {
      const lista = await funcionarioService.consultarContratos(f.id)
      setContratos(lista)
    } catch {
      setContratos([])
    } finally {
      setCarregandoContratos(false)
    }
  }

  const handleSalvarEdicao = async () => {
    if (!funcionarioSelecionado) return

    setSalvando(true)
    try {
      const atualizado = await funcionarioService.alterar(funcionarioSelecionado.id, {
        nome: funcionarioSelecionado.nome,
        cpf: funcionarioSelecionado.cpf,
        dataNascimento: funcionarioSelecionado.dataNascimento,
        dataAdmissao: funcionarioSelecionado.dataAdmissao,
        cargo: editCargo.trim(),
        status: editStatus,
      })

      toast.success('Dados do funcionário atualizados!')
      setFuncionarioSelecionado(atualizado)
      setModoEdicao(false)
      onAtualizarFuncionarios()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao salvar alterações.'))
    } finally {
      setSalvando(false)
    }
  }

  const handleEncerrarContrato = async () => {
    if (!contratoParaEncerrar) return

    setSalvando(true)
    try {
      const rescisao = await funcionarioService.encerrarContrato(contratoParaEncerrar.id, {
        dataFim: dataFimRescisao,
        diasTrabalhados: Number(diasTrabalhados),
      })

      setResultadoRescisao(rescisao)
      toast.success('Contrato encerrado e rescisão calculada com sucesso!')

      if (funcionarioSelecionado) {
        const lista = await funcionarioService.consultarContratos(funcionarioSelecionado.id)
        setContratos(lista)
      }
      onAtualizarFuncionarios()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao encerrar contrato.'))
    } finally {
      setSalvando(false)
    }
  }

  const handleCadastrarNovoContrato = async () => {
    if (!funcionarioSelecionado) return

    setSalvando(true)
    try {
      await funcionarioService.cadastrarContrato({
        funcionarioId: funcionarioSelecionado.id,
        tipo: novoContratoTipo,
        salario: parseFloat(novoContratoSalario),
        dataInicio: novoContratoDataInicio,
      })

      toast.success('Novo contrato cadastrado com sucesso!')
      setMostrandoNovoContrato(false)

      const lista = await funcionarioService.consultarContratos(funcionarioSelecionado.id)
      setContratos(lista)
      onAtualizarFuncionarios()
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao cadastrar novo contrato.'))
    } finally {
      setSalvando(false)
    }
  }

  return (
    <Modal
      isOpen={isOpen}
      onClose={onClose}
      title="Gestão da Equipe & Contratos"
      subtitle={`Total: ${funcionarios.length} funcionários cadastrados`}
      maxWidth={720}
    >
      <div style={{ display: 'flex', flexDirection: 'column', gap: '16px' }}>
        {/* Barra de Filtros e Busca */}
        <div style={{ display: 'flex', gap: '10px', alignItems: 'center' }}>
          <div style={{ position: 'relative', flex: 1 }}>
            <Search
              size={14}
              style={{ position: 'absolute', left: '12px', top: '12px', color: '#64748B' }}
            />
            <input
              type="text"
              placeholder="Buscar por nome, cargo ou CPF..."
              className="escala-form-input"
              style={{ paddingLeft: '34px' }}
              value={busca}
              onChange={(e) => setBusca(e.target.value)}
            />
          </div>

          <div className="escala-modal-tabs" style={{ marginBottom: 0 }}>
            <button
              type="button"
              className={`escala-modal-tab-btn ${filtroStatus === 'TODOS' ? 'active' : ''}`}
              onClick={() => setFiltroStatus('TODOS')}
            >
              Todos
            </button>
            <button
              type="button"
              className={`escala-modal-tab-btn ${filtroStatus === 'ATIVO' ? 'active' : ''}`}
              onClick={() => setFiltroStatus('ATIVO')}
            >
              Ativos
            </button>
            <button
              type="button"
              className={`escala-modal-tab-btn ${filtroStatus === 'INATIVO' ? 'active' : ''}`}
              onClick={() => setFiltroStatus('INATIVO')}
            >
              Inativos
            </button>
          </div>
        </div>

        {/* Layout 2 colunas: Lista à esquerda, Detalhes à direita */}
        <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '16px', minHeight: '340px' }}>
          {/* Coluna 1: Lista */}
          <div
            style={{
              maxHeight: '400px',
              overflowY: 'auto',
              display: 'flex',
              flexDirection: 'column',
              gap: '8px',
              paddingRight: '6px',
            }}
          >
            {funcionariosFiltrados.length === 0 ? (
              <p style={{ fontSize: '13px', color: '#64748B', textAlign: 'center', marginTop: '40px' }}>
                Nenhum funcionário encontrado.
              </p>
            ) : (
              funcionariosFiltrados.map((f) => (
                <div
                  key={f.id}
                  onClick={() => handleSelecionarFuncionario(f)}
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '12px',
                    padding: '10px 14px',
                    borderRadius: '12px',
                    border: `1.5px solid ${
                      funcionarioSelecionado?.id === f.id ? '#0B1F33' : '#E2E8F0'
                    }`,
                    backgroundColor:
                      funcionarioSelecionado?.id === f.id ? '#F8FAFC' : '#FFFFFF',
                    cursor: 'pointer',
                    transition: 'all 120ms ease',
                  }}
                >
                  <div
                    style={{
                      width: '36px',
                      height: '36px',
                      borderRadius: '8px',
                      backgroundColor: '#0B1F33',
                      color: '#FFFFFF',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      fontSize: '12px',
                      fontWeight: 700,
                    }}
                  >
                    {getIniciais(f.nome)}
                  </div>

                  <div style={{ flex: 1, minWidth: 0 }}>
                    <div style={{ fontWeight: 700, fontSize: '13px', color: '#0B1F33', whiteSpace: 'nowrap', overflow: 'hidden', textOverflow: 'ellipsis' }}>
                      {f.nome}
                    </div>
                    <div style={{ fontSize: '11px', color: '#64748B' }}>
                      {f.cargo} • {formatarCpf(f.cpf)}
                    </div>
                  </div>

                  <span
                    className={`escala-badge-pill ${
                      f.status === 'ATIVO' ? 'escala-badge-success' : 'escala-badge-danger'
                    }`}
                    style={{ fontSize: '10px' }}
                  >
                    {f.status}
                  </span>
                </div>
              ))
            )}
          </div>

          {/* Coluna 2: Detalhes do Funcionário */}
          <div
            style={{
              borderRadius: '16px',
              border: '1px solid #E2E8F0',
              padding: '16px',
              backgroundColor: '#FFFFFF',
              maxHeight: '400px',
              overflowY: 'auto',
            }}
          >
            {funcionarioSelecionado ? (
              <div style={{ display: 'flex', flexDirection: 'column', gap: '14px' }}>
                <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'flex-start' }}>
                  <div>
                    <h4 style={{ margin: 0, fontSize: '15px', color: '#0B1F33', fontWeight: 800 }}>
                      {funcionarioSelecionado.nome}
                    </h4>
                    <span style={{ fontSize: '12px', color: '#64748B' }}>
                      Admissão: {formatarDataBr(funcionarioSelecionado.dataAdmissao)}
                    </span>
                  </div>

                  {!modoEdicao && (
                    <button
                      type="button"
                      className="escala-btn-outline"
                      style={{ padding: '4px 8px', fontSize: '11px' }}
                      onClick={() => setModoEdicao(true)}
                    >
                      <Edit2 size={12} /> Editar
                    </button>
                  )}
                </div>

                {modoEdicao ? (
                  <div style={{ display: 'flex', flexDirection: 'column', gap: '10px' }}>
                    <div>
                      <label className="escala-form-label">Cargo</label>
                      <input
                        type="text"
                        className="escala-form-input"
                        value={editCargo}
                        onChange={(e) => setEditCargo(e.target.value)}
                      />
                    </div>

                    <div>
                      <label className="escala-form-label">Status</label>
                      <select
                        className="escala-form-select"
                        value={editStatus}
                        onChange={(e) => setEditStatus(e.target.value as StatusFuncionario)}
                      >
                        <option value="ATIVO">Ativo</option>
                        <option value="INATIVO">Inativo</option>
                      </select>
                    </div>

                    <div style={{ display: 'flex', gap: '8px', justifyContent: 'flex-end' }}>
                      <button
                        type="button"
                        className="escala-btn-secondary"
                        onClick={() => setModoEdicao(false)}
                      >
                        Cancelar
                      </button>
                      <button
                        type="button"
                        className="escala-btn-primary"
                        disabled={salvando}
                        onClick={handleSalvarEdicao}
                      >
                        Salvar
                      </button>
                    </div>
                  </div>
                ) : (
                  <div className="escala-info-card" style={{ padding: '10px' }}>
                    <div className="escala-info-row">
                      <span className="escala-info-label">Cargo:</span>
                      <span className="escala-info-value">{funcionarioSelecionado.cargo}</span>
                    </div>
                    <div className="escala-info-row">
                      <span className="escala-info-label">CPF:</span>
                      <span className="escala-info-value">{formatarCpf(funcionarioSelecionado.cpf)}</span>
                    </div>
                    <div className="escala-info-row">
                      <span className="escala-info-label">Status:</span>
                      <span
                        className={`escala-badge-pill ${
                          funcionarioSelecionado.status === 'ATIVO'
                            ? 'escala-badge-success'
                            : 'escala-badge-danger'
                        }`}
                      >
                        {funcionarioSelecionado.status}
                      </span>
                    </div>
                    {funcionarioSelecionado.salarioVigente && (
                      <div className="escala-info-row">
                        <span className="escala-info-label">Salário Vigente:</span>
                        <span className="escala-info-value">
                          {formatarMoeda(funcionarioSelecionado.salarioVigente)} ({funcionarioSelecionado.tipoContratoVigente})
                        </span>
                      </div>
                    )}
                  </div>
                )}

                {/* Seção de Contratos */}
                <div style={{ borderTop: '1px solid #E2E8F0', paddingTop: '10px' }}>
                  <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center', marginBottom: '8px' }}>
                    <span style={{ fontSize: '13px', fontWeight: 700, color: '#0B1F33' }}>
                      Histórico Contratual
                    </span>
                    <button
                      type="button"
                      className="escala-btn-outline"
                      style={{ padding: '3px 8px', fontSize: '11px' }}
                      onClick={() => setMostrandoNovoContrato(!mostrandoNovoContrato)}
                    >
                      <Plus size={12} /> Novo Contrato
                    </button>
                  </div>

                  {mostrandoNovoContrato && (
                    <div style={{ padding: '10px', borderRadius: '10px', backgroundColor: '#F8FAFC', border: '1px solid #E2E8F0', marginBottom: '10px' }}>
                      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr 1fr', gap: '8px', marginBottom: '8px' }}>
                        <div>
                          <label className="escala-form-label" style={{ fontSize: '11px' }}>Tipo</label>
                          <select
                            className="escala-form-select"
                            value={novoContratoTipo}
                            onChange={(e) => setNovoContratoTipo(e.target.value as TipoContrato)}
                          >
                            <option value="CLT">CLT</option>
                            <option value="PJ">PJ</option>
                            <option value="ESTAGIO">Estágio</option>
                            <option value="TEMPORARIO">Temporário</option>
                          </select>
                        </div>
                        <div>
                          <label className="escala-form-label" style={{ fontSize: '11px' }}>Salário (R$)</label>
                          <input
                            type="number"
                            step="0.01"
                            className="escala-form-input"
                            value={novoContratoSalario}
                            onChange={(e) => setNovoContratoSalario(e.target.value)}
                          />
                        </div>
                        <div>
                          <label className="escala-form-label" style={{ fontSize: '11px' }}>Data Início</label>
                          <input
                            type="date"
                            className="escala-form-input"
                            value={novoContratoDataInicio}
                            onChange={(e) => setNovoContratoDataInicio(e.target.value)}
                          />
                        </div>
                      </div>
                      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '6px' }}>
                        <button
                          type="button"
                          className="escala-btn-secondary"
                          style={{ padding: '4px 8px', fontSize: '11px' }}
                          onClick={() => setMostrandoNovoContrato(false)}
                        >
                          Cancelar
                        </button>
                        <button
                          type="button"
                          className="escala-btn-primary"
                          style={{ padding: '4px 8px', fontSize: '11px' }}
                          disabled={salvando}
                          onClick={handleCadastrarNovoContrato}
                        >
                          Cadastrar
                        </button>
                      </div>
                    </div>
                  )}

                  {carregandoContratos ? (
                    <p style={{ fontSize: '12px', color: '#64748B' }}>Carregando contratos...</p>
                  ) : contratos.length === 0 ? (
                    <p style={{ fontSize: '12px', color: '#64748B' }}>Nenhum contrato ativo registrado.</p>
                  ) : (
                    <div style={{ display: 'flex', flexDirection: 'column', gap: '8px' }}>
                      {contratos.map((c) => (
                        <div
                          key={c.id}
                          style={{
                            padding: '8px 12px',
                            borderRadius: '10px',
                            border: '1px solid #E2E8F0',
                            backgroundColor: c.vigente ? '#F0FDF4' : '#F8FAFC',
                            fontSize: '12px',
                            display: 'flex',
                            justifyContent: 'space-between',
                            alignItems: 'center',
                          }}
                        >
                          <div>
                            <div style={{ fontWeight: 700, color: '#0B1F33' }}>
                              {c.tipo} • {formatarMoeda(c.salario)}
                            </div>
                            <div style={{ color: '#64748B', fontSize: '11px' }}>
                              Início: {formatarDataBr(c.dataInicio)} {c.dataFim ? `• Fim: ${formatarDataBr(c.dataFim)}` : '• Vigente'}
                            </div>
                          </div>

                          {c.vigente && !mostrandoRescisao && (
                            <button
                              type="button"
                              className="escala-btn-danger"
                              style={{ padding: '3px 8px', fontSize: '11px' }}
                              onClick={() => {
                                setContratoParaEncerrar(c)
                                setMostrandoRescisao(true)
                                setResultadoRescisao(null)
                              }}
                            >
                              Encerrar Contrato
                            </button>
                          )}
                        </div>
                      ))}
                    </div>
                  )}

                  {/* Formulário de Rescisão de Contrato */}
                  {mostrandoRescisao && contratoParaEncerrar && (
                    <div
                      style={{
                        marginTop: '12px',
                        padding: '12px',
                        borderRadius: '12px',
                        backgroundColor: '#FEF2F2',
                        border: '1px solid #FECACA',
                      }}
                    >
                      <h5 style={{ margin: '0 0 8px 0', color: '#991B1B', fontSize: '13px' }}>
                        Encerramento de Contrato & Rescisão Proporcional (RF-FU14)
                      </h5>
                      <div style={{ display: 'grid', gridTemplateColumns: '1fr 1fr', gap: '8px', marginBottom: '8px' }}>
                        <div>
                          <label className="escala-form-label" style={{ fontSize: '11px' }}>Data de Fim</label>
                          <input
                            type="date"
                            className="escala-form-input"
                            value={dataFimRescisao}
                            onChange={(e) => setDataFimRescisao(e.target.value)}
                          />
                        </div>
                        <div>
                          <label className="escala-form-label" style={{ fontSize: '11px' }}>Dias Trabalhados no Mês</label>
                          <input
                            type="number"
                            min="1"
                            max="31"
                            className="escala-form-input"
                            value={diasTrabalhados}
                            onChange={(e) => setDiasTrabalhados(Number(e.target.value))}
                          />
                        </div>
                      </div>

                      <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '6px' }}>
                        <button
                          type="button"
                          className="escala-btn-secondary"
                          style={{ padding: '4px 8px', fontSize: '11px' }}
                          onClick={() => setMostrandoRescisao(false)}
                        >
                          Cancelar
                        </button>
                        <button
                          type="button"
                          className="escala-btn-danger"
                          style={{ padding: '4px 8px', fontSize: '11px' }}
                          disabled={salvando}
                          onClick={handleEncerrarContrato}
                        >
                          {salvando ? 'Processando...' : 'Confirmar Encerramento'}
                        </button>
                      </div>

                      {resultadoRescisao && (
                        <div style={{ marginTop: '10px', padding: '8px', backgroundColor: '#FFFFFF', borderRadius: '8px', border: '1px solid #E2E8F0', fontSize: '12px' }}>
                          <strong style={{ color: '#0B1F33' }}>Resultado do Cálculo Rescisório:</strong>
                          <div style={{ color: '#166534', fontWeight: 700, fontSize: '14px', marginTop: '2px' }}>
                            {formatarMoeda(resultadoRescisao.valorRescisaoProporcional)}
                          </div>
                          <div style={{ color: '#64748B', fontSize: '11px' }}>
                            {resultadoRescisao.mensagem}
                          </div>
                        </div>
                      )}
                    </div>
                  )}
                </div>
              </div>
            ) : (
              <div style={{ textAlign: 'center', color: '#64748B', marginTop: '60px', fontSize: '13px' }}>
                <User size={32} style={{ marginBottom: '8px', opacity: 0.5 }} />
                <p>Selecione um funcionário na lista ao lado para ver e gerenciar dados e contratos.</p>
              </div>
            )}
          </div>
        </div>
      </div>
    </Modal>
  )
}
