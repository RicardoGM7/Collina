import { useCallback, useEffect, useMemo, useState } from 'react'
import {
  Calendar,
  CheckCircle2,
  ChevronLeft,
  ChevronRight,
  Clock,
  FileText,
  Plus,
  RefreshCw,
  Send,
  Umbrella,
  User,
  Users,
} from 'lucide-react'
import { Link } from 'react-router-dom'
import toast from 'react-hot-toast'
import { useAuth } from '../../context/AuthContext'
import { getApiErrorMessage } from '../../services/api'
import { funcionarioService } from '../../services/funcionarioService'
import type {
  Alocacao,
  Escala,
  Funcionario,
  Turno,
} from '../../types/funcionario'
import { HOME_POR_PERFIL } from '../../types/user'
import {
  ICONE_CORES_INATIVOS,
  formatarDataBr,
  getHojeIso,
  getIniciais,
  getPeriodoMes,
} from './funcionarioUtils'
import { ModalAlocarFuncionario } from './components/ModalAlocarFuncionario'
import { ModalDetalhesAlocacao } from './components/ModalDetalhesAlocacao'
import { ModalFeriasAfastamento } from './components/ModalFeriasAfastamento'
import { ModalGerenciarEquipe } from './components/ModalGerenciarEquipe'
import { ModalNovoFuncionario } from './components/ModalNovoFuncionario'
import { ModalNovoTurno } from './components/ModalNovoTurno'
import { ModalRelatorioPresenca } from './components/ModalRelatorioPresenca'
import './EscalaPage.css'

export function EscalaPage() {
  const { usuario } = useAuth()
  const home = usuario ? HOME_POR_PERFIL[usuario.perfil] : '/admin'
  const mostrarVoltar = home !== '/escala'

  // Estado de data e período da escala
  const [dataSelecionada, setDataSelecionada] = useState<string>(getHojeIso())
  const periodoAtual = useMemo(
    () => getPeriodoMes(dataSelecionada),
    [dataSelecionada],
  )

  // Dados reais
  const [turnos, setTurnos] = useState<Turno[]>([])
  const [escalas, setEscalas] = useState<Escala[]>([])
  const [alocacoes, setAlocacoes] = useState<Alocacao[]>([])
  const [funcionarios, setFuncionarios] = useState<Funcionario[]>([])
  const [carregando, setCarregando] = useState<boolean>(true)
  const [publicando, setPublicando] = useState<boolean>(false)

  // Modais
  const [modalAlocarOpen, setModalAlocarOpen] = useState(false)
  const [turnoPreSelecionado, setTurnoPreSelecionado] = useState<Turno | null>(
    null,
  )
  const [funcionarioPreSelecionado, setFuncionarioPreSelecionado] =
    useState<Funcionario | null>(null)

  const [modalDetalhesOpen, setModalDetalhesOpen] = useState(false)
  const [alocacaoSelecionada, setAlocacaoSelecionada] =
    useState<Alocacao | null>(null)

  const [modalNovoFuncionarioOpen, setModalNovoFuncionarioOpen] = useState(false)
  const [modalNovoTurnoOpen, setModalNovoTurnoOpen] = useState(false)
  const [modalGerenciarEquipeOpen, setModalGerenciarEquipeOpen] = useState(false)
  const [modalFeriasOpen, setModalFeriasOpen] = useState(false)
  const [modalRelatorioOpen, setModalRelatorioOpen] = useState(false)

  // Escala do período atual
  const escalaAtual = useMemo(() => {
    return escalas.find((e) => e.periodo === periodoAtual) ?? null
  }, [escalas, periodoAtual])

  // Carrega dados da API (com fallback nos dados de demonstração do protótipo)
  const carregarDados = useCallback(
    async (silencioso = false) => {
      if (!silencioso) setCarregando(true)
      try {
        const [listaTurnos, listaEscalas, listaFuncionarios] =
          await Promise.allSettled([
            funcionarioService.listarTurnos(),
            funcionarioService.listarEscalas(),
            funcionarioService.listar(),
          ])

        // Turnos
        if (listaTurnos.status === 'fulfilled') {
          setTurnos(listaTurnos.value)
        } else {
          setTurnos([])
        }

        // Funcionários
        if (listaFuncionarios.status === 'fulfilled') {
          setFuncionarios(listaFuncionarios.value)
        } else {
          setFuncionarios([])
        }

        // Escalas
        let escalaEncontrada: Escala | null = null
        if (listaEscalas.status === 'fulfilled') {
          setEscalas(listaEscalas.value)
          escalaEncontrada =
            listaEscalas.value.find((e) => e.periodo === periodoAtual) ?? null
        }

        // Se escala ainda não existe no back-end para este mês, tenta criar
        if (!escalaEncontrada && listaEscalas.status === 'fulfilled') {
          try {
            const criada = await funcionarioService.criarEscala(periodoAtual)
            setEscalas((prev) => [...prev, criada])
            escalaEncontrada = criada
          } catch {
            // Pode falhar por permissão ou offline
          }
        }

        // Alocações da escala
        if (escalaEncontrada) {
          try {
            const listaAloc = await funcionarioService.listarAlocacoes(
              escalaEncontrada.id,
            )
            setAlocacoes(listaAloc)
          } catch {
            setAlocacoes([])
          }
        } else {
          // Fallback para exibir alocações representativas no protótipo se banco vazio
          setAlocacoes([])
        }
      } catch (err) {
        if (!silencioso) {
          toast.error(
            getApiErrorMessage(
              err,
              'Não foi possível conectar com o servidor.',
            ),
          )
        }
        setTurnos([])
        setFuncionarios([])
      } finally {
        if (!silencioso) setCarregando(false)
      }
    },
    [periodoAtual],
  )

  useEffect(() => {
    carregarDados()
  }, [carregarDados])

  // Publicar escala
  const handlePublicarEscala = async () => {
    if (!escalaAtual) {
      toast.error('Nenhuma escala aberta para publicar.')
      return
    }
    setPublicando(true)
    try {
      const pub = await funcionarioService.publicarEscala(escalaAtual.id)
      toast.success(`Escala ${pub.periodo} publicada com sucesso!`)
      setEscalas((prev) => prev.map((e) => (e.id === pub.id ? pub : e)))
      await carregarDados(true)
    } catch (err) {
      toast.error(getApiErrorMessage(err, 'Erro ao publicar escala.'))
    } finally {
      setPublicando(false)
    }
  }

  // Navegação de datas
  const handleMudarDia = (delta: number) => {
    const d = new Date(dataSelecionada + 'T00:00:00')
    d.setDate(d.getDate() + delta)
    const ano = d.getFullYear()
    const mes = String(d.getMonth() + 1).padStart(2, '0')
    const dia = String(d.getDate()).padStart(2, '0')
    setDataSelecionada(`${ano}-${mes}-${dia}`)
  }

  // Alocações ativas do dia (exclui canceladas/desalocadas)
  const alocacoesDoDia = useMemo(() => {
    return alocacoes.filter(
      (a) => a.data === dataSelecionada && a.status !== 'CANCELADA',
    )
  }, [alocacoes, dataSelecionada])

  // Mapa de alocações por turno para o dia
  const alocacaoPorTurno = useMemo(() => {
    const map = new Map<number, Alocacao>()
    for (const a of alocacoesDoDia) {
      if (!map.has(a.turnoId)) {
        map.set(a.turnoId, a)
      }
    }
    return map
  }, [alocacoesDoDia])

  // IDs dos funcionários alocados no dia
  const idsAlocadosNoDia = useMemo(() => {
    return new Set(alocacoesDoDia.map((a) => a.funcionarioId))
  }, [alocacoesDoDia])

  // 1. Alocados (Quadrante Superior Direito) — somente funcionários COM alocação na escala do dia
  const listaAlocados = useMemo(() => {
    return alocacoesDoDia.map((aloc) => {
      const func = funcionarios.find((f) => f.id === aloc.funcionarioId)
      return {
        id: aloc.funcionarioId,
        nome: aloc.nomeFuncionario,
        cargo: aloc.cargoFuncionario || func?.cargo || 'Colaborador',
        statusLabel: aloc.presencaRegistrada ? 'Presente' : 'Livre',
        alocacao: aloc,
      }
    })
  }, [alocacoesDoDia, funcionarios])

  // 2. Não Alocados (Quadrante Inferior Esquerdo)
  const listaNaoAlocados = useMemo(() => {
    return funcionarios.filter(
      (f) => f.status === 'ATIVO' && !idsAlocadosNoDia.has(f.id),
    )
  }, [funcionarios, idsAlocadosNoDia])

  // 3. Inativos / Indisponíveis (Quadrante Inferior Direito)
  const listaInativosEIndisponiveis = useMemo(() => {
    return funcionarios.filter((f) => f.status === 'INATIVO')
  }, [funcionarios])

  // Abrir modal de alocação rápida para funcionário
  const handleAlocarFuncionarioRapido = (f: Funcionario) => {
    setFuncionarioPreSelecionado(f)
    setTurnoPreSelecionado(turnos[0] ?? null)
    setModalAlocarOpen(true)
  }

  // Abrir modal de alocação para um turno específico
  const handleClicarSlotTurno = (turno: Turno) => {
    const aloc = alocacaoPorTurno.get(turno.id)
    if (aloc) {
      setAlocacaoSelecionada(aloc)
      setModalDetalhesOpen(true)
    } else {
      setTurnoPreSelecionado(turno)
      setFuncionarioPreSelecionado(null)
      setModalAlocarOpen(true)
    }
  }

  // Sucesso de nova alocação
  const handleAlocacaoSucesso = (novaAloc: Alocacao) => {
    setAlocacoes((prev) => [...prev, novaAloc])
    carregarDados(true)
  }

  // Remoção de alocação
  const handleAlocacaoRemovida = (id: number) => {
    setAlocacoes((prev) => prev.filter((a) => a.id !== id))
  }

  return (
    <div className="escala-page">
      {/* 1. Barra de Navegação Superior e Breadcrumb (Admin) ou Cabeçalho do Painel (Escala/RH) */}
      <div className="escala-breadcrumb-bar">
        {mostrarVoltar ? (
          <div className="escala-breadcrumb-left">
            <Link to={home} className="escala-btn-back">
              <ChevronLeft size={14} strokeWidth={2.5} />
              <span>Voltar ao Início</span>
            </Link>

            <div className="escala-breadcrumb-trail">
              <span>Visão geral</span>
              <ChevronRight size={14} />
              <span className="escala-breadcrumb-active">Escala</span>
            </div>
          </div>
        ) : (
          <header className="escala-panel-header">
            <h1>Painel de Escala e RH</h1>
            <p>Gerencie funcionários, turnos, alocações diárias, férias, afastamentos e relatórios.</p>
          </header>
        )}

        {/* Barra de Ações Rápidas */}
        <div className="escala-actions-bar">
          <button
            type="button"
            className="escala-btn-outline"
            onClick={() => setModalNovoFuncionarioOpen(true)}
          >
            <Plus size={14} />
            <span>Novo Funcionário</span>
          </button>

          <button
            type="button"
            className="escala-btn-outline"
            onClick={() => setModalNovoTurnoOpen(true)}
          >
            <Clock size={14} />
            <span>Novo Turno</span>
          </button>

          <button
            type="button"
            className="escala-btn-outline"
            onClick={() => setModalGerenciarEquipeOpen(true)}
          >
            <Users size={14} />
            <span>Equipe & Contratos</span>
          </button>

          <button
            type="button"
            className="escala-btn-outline"
            onClick={() => setModalFeriasOpen(true)}
          >
            <Umbrella size={14} />
            <span>Férias & Afastamentos</span>
          </button>

          <button
            type="button"
            className="escala-btn-outline"
            onClick={() => setModalRelatorioOpen(true)}
          >
            <FileText size={14} />
            <span>Relatório RH</span>
          </button>

          {escalaAtual && escalaAtual.status !== 'PUBLICADA' && (
            <button
              type="button"
              className="escala-btn-primary"
              onClick={handlePublicarEscala}
              disabled={publicando}
            >
              <Send size={14} />
              <span>{publicando ? 'Publicando...' : 'Publicar Escala'}</span>
            </button>
          )}

          <button
            type="button"
            className="escala-btn-secondary"
            onClick={() => carregarDados()}
            title="Atualizar dados"
          >
            <RefreshCw size={14} className={carregando ? 'spin' : ''} />
          </button>
        </div>
      </div>

      {/* 2. Cabeçalho de Data (Data: 00/00/00 com seletor interativo) */}
      <div className="escala-date-header">
        <div className="escala-date-title-group">
          <h2 className="escala-date-title">
            <span>Data: {formatarDataBr(dataSelecionada)}</span>
          </h2>

          <div style={{ display: 'flex', alignItems: 'center', gap: '6px' }}>
            <button
              type="button"
              className="escala-date-nav-btn"
              onClick={() => handleMudarDia(-1)}
              title="Dia anterior"
            >
              <ChevronLeft size={16} />
            </button>

            <button
              type="button"
              className="escala-date-nav-btn"
              onClick={() => setDataSelecionada(getHojeIso())}
              title="Voltar para hoje"
              style={{ width: 'auto', padding: '0 10px', fontSize: '11px', fontWeight: 700 }}
            >
              Hoje
            </button>

            <button
              type="button"
              className="escala-date-nav-btn"
              onClick={() => handleMudarDia(1)}
              title="Próximo dia"
            >
              <ChevronRight size={16} />
            </button>

            {/* Input nativo de data transparente para seleção direta */}
            <div className="escala-date-picker-wrapper">
              <input
                type="date"
                className="escala-date-hidden-input"
                value={dataSelecionada}
                onChange={(e) => {
                  if (e.target.value) setDataSelecionada(e.target.value)
                }}
              />
              <button
                type="button"
                className="escala-date-nav-btn"
                title="Escolher no calendário"
              >
                <Calendar size={15} />
              </button>
            </div>
          </div>
        </div>

        {escalaAtual && (
          <span
            className={`escala-status-badge ${
              escalaAtual.status === 'PUBLICADA' ? 'publicada' : 'pendente'
            }`}
          >
            {escalaAtual.status === 'PUBLICADA' ? (
              <CheckCircle2 size={14} />
            ) : (
              <Clock size={14} />
            )}
            Escala {escalaAtual.periodo} • {escalaAtual.status}
          </span>
        )}
      </div>

      {/* 3. Grid Principal em 2 Colunas / 4 Quadrantes */}
      <div className="escala-main-grid">
        {/* COLUNA ESQUERDA */}
        <div className="escala-column">
          {/* QUADRANTE 1 (Superior Esquerdo): Card com Linhas de Turno */}
          <div className="escala-turnos-card">
            {turnos.length === 0 && (
              <div className="escala-empty-state">
                <p>Nenhum turno cadastrado. Clique em "Novo Turno" para começar.</p>
              </div>
            )}
            {turnos.map((turno, index) => {
              const alocacao = alocacaoPorTurno.get(turno.id)

              return (
                <div key={turno.id || index} className="escala-turno-row">
                  {/* Badge de Horário (Pill Azul Escuro 00:00) */}
                  <div className="escala-time-pill">
                    {turno.horaInicio || '00:00'}
                  </div>

                  {/* Slot da Escala */}
                  <div
                    className="escala-slot-box"
                    onClick={() => handleClicarSlotTurno(turno)}
                    title={
                      alocacao
                        ? `Alocado: ${alocacao.nomeFuncionario} (clique para detalhes/ponto)`
                        : `Turno ${turno.nome} (${turno.horaInicio} - ${turno.horaFim}). Clique para alocar colaborador.`
                    }
                  >
                    {alocacao ? (
                      <div className="escala-slot-filled">
                        <div className="escala-slot-filled-left">
                          <div className="escala-slot-avatar-mini">
                            {getIniciais(alocacao.nomeFuncionario)}
                          </div>
                          <div className="escala-slot-info">
                            <span className="escala-slot-name">
                              {alocacao.nomeFuncionario}
                            </span>
                            <span className="escala-slot-cargo">
                              {alocacao.cargoFuncionario}
                            </span>
                          </div>
                        </div>

                        <span
                          className={`escala-badge-pill ${
                            alocacao.presencaRegistrada
                              ? 'escala-badge-success'
                              : 'escala-badge-warning'
                          }`}
                        >
                          {alocacao.presencaRegistrada ? 'Presente' : 'Alocado'}
                        </span>
                      </div>
                    ) : (
                      <>
                        <div className="escala-slot-line" />
                        <span className="escala-slot-hint">
                          + Alocar no turno {turno.nome}
                        </span>
                      </>
                    )}
                  </div>
                </div>
              )
            })}
          </div>

          {/* QUADRANTE 2 (Inferior Esquerdo): Não Alocados */}
          <div>
            <div className="escala-section-header">
              <h3 className="escala-section-title">Não Alocados</h3>
              <p className="escala-section-subtitle">
                Funcionários disponíveis para alocação nos turnos da escala.
              </p>
            </div>

            <div className="escala-cards-list">
              {listaNaoAlocados.length === 0 && (
                <div className="escala-empty-state">
                  <p>Nenhum funcionário disponível sem alocação nesta data.</p>
                </div>
              )}
              {listaNaoAlocados.map((func) => (
                <div key={func.id} className="escala-person-card">
                  <div className="escala-person-left">
                    <div className="escala-person-avatar">
                      {getIniciais(func.nome)}
                    </div>
                    <div className="escala-person-details">
                      <span className="escala-person-name">{func.nome}</span>
                      <span className="escala-person-sub">
                        {func.cargo} • Disponível
                      </span>
                    </div>
                  </div>

                  <button
                    type="button"
                    className="escala-pill-badge"
                    onClick={() => handleAlocarFuncionarioRapido(func)}
                    title={`Alocar ${func.nome} em um turno`}
                  >
                    Livre
                  </button>
                </div>
              ))}
            </div>
          </div>
        </div>

        {/* COLUNA DIREITA */}
        <div className="escala-column">
          {/* QUADRANTE 3 (Superior Direito): Alocados */}
          <div>
            <div className="escala-section-header">
              <h3 className="escala-section-title">Alocados</h3>
              <p className="escala-section-subtitle">
                Funcionários escalados para os turnos do dia.
              </p>
            </div>

            <div className="escala-cards-list">
              {listaAlocados.length === 0 && (
                <div className="escala-empty-state">
                  <p>Nenhum funcionário alocado nesta data.</p>
                </div>
              )}
              {listaAlocados.map((item) => (
                <div
                  key={item.id}
                  className="escala-person-card"
                  onClick={() => {
                    if (item.alocacao) {
                      setAlocacaoSelecionada(item.alocacao)
                      setModalDetalhesOpen(true)
                    }
                  }}
                  style={{ cursor: item.alocacao ? 'pointer' : 'default' }}
                >
                  <div className="escala-person-left">
                    <div className="escala-person-avatar">
                      {getIniciais(item.nome)}
                    </div>
                    <div className="escala-person-details">
                      <span className="escala-person-name">{item.nome}</span>
                      <span className="escala-person-sub">{item.cargo}</span>
                    </div>
                  </div>

                  <span
                    className={`escala-pill-badge ${
                      item.alocacao ? 'alocado' : ''
                    }`}
                  >
                    {item.statusLabel}
                  </span>
                </div>
              ))}
            </div>
          </div>

          {/* QUADRANTE 4 (Inferior Direito): Inativos / Indisponíveis */}
          <div>
            <div className="escala-section-header">
              <h3 className="escala-section-title">Inativos / Indisponíveis</h3>
            </div>

            <div className="escala-inativos-card">
              <div className="escala-inativos-header">
                <span className="escala-inativos-label">Funcionários</span>
                <span className="escala-inativos-count-pill">
                  • {listaInativosEIndisponiveis.length} registros
                </span>
              </div>

              {listaInativosEIndisponiveis.length === 0 && (
                <div className="escala-empty-state">
                  <p>Nenhum funcionário inativo no momento.</p>
                </div>
              )}
              {listaInativosEIndisponiveis.map((func) => {
                const cores =
                  ICONE_CORES_INATIVOS[func.cargo] || {
                    bg: '#F1F5F9',
                    text: '#475569',
                  }
                const ehInativo = func.status === 'INATIVO'

                return (
                  <div key={func.id} className="escala-inativo-item">
                    <div className="escala-inativo-left">
                      <div
                        className="escala-inativo-icon"
                        style={{
                          backgroundColor: cores.bg,
                          color: cores.text,
                        }}
                      >
                        <User size={18} strokeWidth={2.4} />
                      </div>

                      <div style={{ display: 'flex', flexDirection: 'column' }}>
                        <span className="escala-inativo-name">
                          {func.nome}
                        </span>
                        <span className="escala-inativo-cargo">
                          {func.cargo}
                        </span>
                      </div>
                    </div>

                    <span
                      className={`escala-status-bullet-badge ${
                        ehInativo ? 'inativo' : 'indisponivel'
                      }`}
                    >
                      <span className="escala-bullet-dot" />
                      {ehInativo ? 'Inativo' : 'Indisponível'}
                    </span>
                  </div>
                )
              })}
            </div>
          </div>
        </div>
      </div>

      {/* MODAIS DO MÓDULO */}
      <ModalAlocarFuncionario
        isOpen={modalAlocarOpen}
        onClose={() => setModalAlocarOpen(false)}
        dataSelecionada={dataSelecionada}
        escala={escalaAtual}
        turnos={turnos}
        funcionariosDisponiveis={listaNaoAlocados}
        turnoPreSelecionado={turnoPreSelecionado}
        funcionarioPreSelecionado={funcionarioPreSelecionado}
        onAlocacaoSucesso={handleAlocacaoSucesso}
      />

      <ModalDetalhesAlocacao
        isOpen={modalDetalhesOpen}
        onClose={() => setModalDetalhesOpen(false)}
        alocacao={alocacaoSelecionada}
        onAlocacaoAtualizada={() => carregarDados(true)}
        onAlocacaoRemovida={handleAlocacaoRemovida}
      />

      <ModalNovoFuncionario
        isOpen={modalNovoFuncionarioOpen}
        onClose={() => setModalNovoFuncionarioOpen(false)}
        onFuncionarioCadastrado={(novo) => {
          setFuncionarios((prev) => [...prev, novo])
          carregarDados(true)
        }}
      />

      <ModalNovoTurno
        isOpen={modalNovoTurnoOpen}
        onClose={() => setModalNovoTurnoOpen(false)}
        onTurnoCriado={(novo) => {
          setTurnos((prev) => [...prev, novo])
          carregarDados(true)
        }}
      />

      <ModalGerenciarEquipe
        isOpen={modalGerenciarEquipeOpen}
        onClose={() => setModalGerenciarEquipeOpen(false)}
        funcionarios={funcionarios}
        onAtualizarFuncionarios={() => carregarDados(true)}
      />

      <ModalFeriasAfastamento
        isOpen={modalFeriasOpen}
        onClose={() => setModalFeriasOpen(false)}
        funcionarios={funcionarios}
        onAtualizacao={() => carregarDados(true)}
      />

      <ModalRelatorioPresenca
        isOpen={modalRelatorioOpen}
        onClose={() => setModalRelatorioOpen(false)}
      />
    </div>
  )
}
