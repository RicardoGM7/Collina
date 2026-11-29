import {
  useEffect,
  useRef,
  useState,
  type CSSProperties,
  type FormEvent,
  type ReactNode,
  type TransitionEvent,
} from 'react'
import {
  ArrowRight,
  Check,
  ChevronLeft,
  ChevronRight,
  RotateCcw,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  Square,
  X,
} from 'lucide-react'
import { useLocation } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { getApiErrorMessage } from '../../services/api'
import { chatService, type AcaoPendenteDTO } from '../../services/chatService'
import type { PerfilUsuario } from '../../types/user'
import { emitirAcaoChatConfirmada } from '../../utils/chatEvents'
import './ChatSidebar.css'

type StatusAcaoUi =
  | 'PENDENTE'
  | 'PROCESSANDO'
  | 'CONFIRMADA'
  | 'CANCELADA'
  | 'EXPIRADA'
  | 'ERRO'

interface AcaoPendenteUi extends AcaoPendenteDTO {
  status: StatusAcaoUi
  resultado?: string
}

interface ChatMessage {
  id: string
  role: 'ai' | 'user'
  text: string
  isError?: boolean
  isStreaming?: boolean
  acoes?: AcaoPendenteUi[]
}

const SUGESTOES_PADRAO_ADMIN = [
  'Qual o saldo do clube?',
  'Agenda dos espaços hoje',
  'Quais itens estão acabando?',
  'Pedidos em aberto',
]

const SUGESTOES_FINANCEIRO = [
  'Qual o saldo do clube?',
  'Listar inadimplentes',
  'Fechamento financeiro do mês',
  'Solicitações de gasto pendentes',
]

const SUGESTOES_ESTOQUE = [
  'Quais itens estão acabando?',
  'Valor total em estoque hoje',
  'Ver catálogo completo de produtos',
  'Últimas movimentações de estoque',
]

const SUGESTOES_PEDIDOS = [
  'Pedidos em aberto',
  'Pedidos de hoje',
  'Ver cardápio disponível',
  'Quais itens estão acabando?',
]

const SUGESTOES_ESPACOS = [
  'Agenda dos espaços hoje',
  'Listar todos os espaços',
  'Quais espaços estão em manutenção?',
  'Blocos de horário da quadra',
]

function obterSugestoesContextuais(
  pathname: string,
  perfil?: PerfilUsuario | null,
): string[] {
  const rota = pathname.toLowerCase()

  if (perfil === 'FINANCEIRO') {
    return SUGESTOES_FINANCEIRO
  }

  if (perfil === 'ESTOQUE') {
    return rota.includes('/pedidos') ? SUGESTOES_PEDIDOS : SUGESTOES_ESTOQUE
  }

  if (perfil === 'RECEPCAO') {
    if (rota.includes('/espacos') || rota.includes('/reservas')) {
      return SUGESTOES_ESPACOS
    }
    if (rota.includes('/cadastros')) {
      return [
        'Quantos associados ativos temos?',
        'Dependentes no limite de 21 anos',
        'Listar planos do clube',
        'Consultar ficha de um associado',
      ]
    }
    return [
      'Agenda dos espaços hoje',
      'Quantos associados ativos temos?',
      'Dependentes no limite de 21 anos',
      'Listar todos os espaços',
    ]
  }

  if (rota.includes('/financeiro') || rota.includes('/mensalidades')) {
    return SUGESTOES_FINANCEIRO
  }

  if (rota.includes('/estoque')) {
    return SUGESTOES_ESTOQUE
  }

  if (rota.includes('/pedidos')) {
    return SUGESTOES_PEDIDOS
  }

  if (rota.includes('/espacos') || rota.includes('/reservas')) {
    return SUGESTOES_ESPACOS
  }

  if (rota.includes('/cadastros')) {
    return [
      'Quantos associados ativos temos?',
      'Dependentes no limite de 21 anos',
      'Listar planos do clube',
      'Quem tem perfil ADMIN?',
    ]
  }

  return SUGESTOES_PADRAO_ADMIN
}

function staggerStyle(index: number): CSSProperties {
  return { '--stagger-index': index } as CSSProperties
}

function criarMensagemInicial(
  nomeUsuario?: string | null,
  perfil?: PerfilUsuario | null,
): ChatMessage {
  const primeiroNome = nomeUsuario?.trim().split(/\s+/)[0]
  const saudacao = primeiroNome ? `Olá, ${primeiroNome}!` : 'Olá!'

  let descricao =
    'Posso consultar financeiro, cadastros (associados, dependentes, planos e usuários), agenda de espaços e reservas (com ações rápidas), além de estoque, cardápio, produtos e pedidos.'

  if (perfil === 'RECEPCAO') {
    descricao =
      'Posso consultar cadastros (associados, dependentes e planos), verificar a agenda de espaços e reservas e auxiliar em ações rápidas (alterar estado de espaços e cancelar reservas).'
  } else if (perfil === 'FINANCEIRO') {
    descricao =
      'Posso consultar o financeiro do clube (saldo, histórico de movimentações, fechamento mensal, inadimplentes, solicitações de gasto, mensalidades e pagamentos).'
  } else if (perfil === 'ESTOQUE') {
    descricao =
      'Posso consultar o estoque, exibir o cardápio e auxiliar na gestão de produtos, categorias, movimentações e pedidos.'
  }

  return {
    id: 'welcome',
    role: 'ai',
    text: `${saudacao} Sou a Carollina AI. ${descricao} Como posso ajudar?`,
  }
}

/**
 * Renderiza formatação inline segura (sem innerHTML): **negrito**, *itálico* e `código`.
 * Mantém estabilidade visual mesmo com marcações incompletas durante o streaming ao vivo.
 */
function renderInlineMarkdown(texto: string): ReactNode {
  const partes = texto.split(/(\*\*[^*\n]+\*\*|`[^`\n]+`|\*[^*\n]+\*)/g)
  return partes.map((parte, idx) => {
    if (parte.startsWith('**') && parte.endsWith('**') && parte.length > 4) {
      return <strong key={idx}>{parte.slice(2, -2)}</strong>
    }
    if (parte.startsWith('`') && parte.endsWith('`') && parte.length > 2) {
      return (
        <code key={idx} className="chat-md-code">
          {parte.slice(1, -1)}
        </code>
      )
    }
    if (parte.startsWith('*') && parte.endsWith('*') && parte.length > 2) {
      return <em key={idx}>{parte.slice(1, -1)}</em>
    }
    return parte
  })
}

/**
 * Renderiza Markdown enxuto (títulos, listas com marcadores, negrito, itálico e código)
 * mantendo o cursor de streaming colado inline na última linha renderizada.
 */
function renderFormattedText(text: string, showCursor = false): ReactNode {
  const linhas = text.replace(/\r\n/g, '\n').split('\n')
  const ultimoIndiceComConteudo = linhas.reduce(
    (ultimo, linha, i) => (linha.trim().length > 0 ? i : ultimo),
    -1,
  )

  return (
    <div className="chat-md-content">
      {linhas.map((linha, idx) => {
        const anexarCursor =
          showCursor &&
          (idx === ultimoIndiceComConteudo ||
            (ultimoIndiceComConteudo === -1 && idx === linhas.length - 1))
        const cursor = anexarCursor ? (
          <span className="chat-stream-cursor" aria-hidden="true" />
        ) : null

        if (!linha.trim()) {
          return <div key={idx} className="chat-md-spacer" />
        }

        const headingMatch = linha.match(/^#{1,3}\s+(.+)$/)
        if (headingMatch) {
          return (
            <div key={idx} className="chat-md-heading">
              {renderInlineMarkdown(headingMatch[1])}
              {cursor}
            </div>
          )
        }

        const bulletMatch = linha.match(/^\s*[-*•]\s+(.+)$/)
        if (bulletMatch) {
          return (
            <div key={idx} className="chat-md-bullet">
              <span className="chat-md-dot" aria-hidden="true">
                •
              </span>
              <span>
                {renderInlineMarkdown(bulletMatch[1])}
                {cursor}
              </span>
            </div>
          )
        }

        return (
          <div key={idx} className="chat-md-line">
            {renderInlineMarkdown(linha)}
            {cursor}
          </div>
        )
      })}
    </div>
  )
}

export function ChatSidebar() {
  const { usuario } = useAuth()
  const { pathname } = useLocation()
  const [isOpen, setIsOpen] = useState(true)
  const [isAnimating, setIsAnimating] = useState(false)
  const [input, setInput] = useState('')
  const [conversaId, setConversaId] = useState<string | null>(null)
  const [isLoading, setIsLoading] = useState(false)
  const [messages, setMessages] = useState<ChatMessage[]>(() => [
    criarMensagemInicial(usuario?.nome, usuario?.perfil),
  ])

  const sidebarRef = useRef<HTMLElement>(null)
  const minimizedRef = useRef<HTMLDivElement>(null)
  const messagesEndRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLInputElement>(null)
  const animTimerRef = useRef<number | null>(null)
  const streamAbortRef = useRef<AbortController | null>(null)

  const temMensagemStreaming = messages.some((m) => m.isStreaming)

  // Reinicia a conversa ao trocar de usuário logado ou perfil
  useEffect(() => {
    streamAbortRef.current?.abort()
    streamAbortRef.current = null
    setConversaId(null)
    setMessages([criarMensagemInicial(usuario?.nome, usuario?.perfil)])
    setInput('')
    setIsLoading(false)
  }, [usuario?.uid, usuario?.nome, usuario?.perfil])

  // Rolagem automática para a última mensagem (instantânea durante streaming para evitar engasgos)
  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({
      behavior: temMensagemStreaming ? 'auto' : 'smooth',
    })
  }, [messages, isLoading, temMensagemStreaming])

  function handleToggle(nextOpen: boolean) {
    if (animTimerRef.current !== null) {
      window.clearTimeout(animTimerRef.current)
    }
    setIsAnimating(true)
    setIsOpen(nextOpen)

    const fallbackDuration = nextOpen ? 320 : 220
    animTimerRef.current = window.setTimeout(() => {
      setIsAnimating(false)
      animTimerRef.current = null
    }, fallbackDuration)
  }

  function handleSidebarTransitionEnd(event: TransitionEvent<HTMLElement>) {
    if (event.target !== sidebarRef.current) return
    if (event.propertyName === 'transform' || event.propertyName === 'opacity') {
      if (animTimerRef.current !== null) {
        window.clearTimeout(animTimerRef.current)
        animTimerRef.current = null
      }
      setIsAnimating(false)
    }
  }

  // Aplica inert via DOM ref para impedir foco no painel fechado e no card oculto
  useEffect(() => {
    if (sidebarRef.current) {
      sidebarRef.current.inert = !isOpen && !isAnimating
    }
    if (minimizedRef.current) {
      minimizedRef.current.inert = isOpen
    }
  }, [isOpen, isAnimating])

  useEffect(() => {
    return () => {
      streamAbortRef.current?.abort()
      streamAbortRef.current = null
      if (animTimerRef.current !== null) {
        window.clearTimeout(animTimerRef.current)
      }
    }
  }, [])

  function handleStopGeneration() {
    if (!streamAbortRef.current) return
    streamAbortRef.current.abort()
    streamAbortRef.current = null
    setMessages((prev) =>
      prev.map((msg) =>
        msg.isStreaming
          ? {
              ...msg,
              text: msg.text.trim()
                ? `${msg.text}\n\n*(Resposta interrompida)*`
                : '*(Resposta interrompida)*',
              isStreaming: false,
            }
          : msg,
      ),
    )
    setIsLoading(false)
    window.setTimeout(() => {
      inputRef.current?.focus()
    }, 0)
  }

  function handleResetConversation() {
    if (isLoading) return
    if (conversaId) {
      void chatService.limparConversa(conversaId).catch(() => undefined)
    }
    setConversaId(null)
    setMessages([criarMensagemInicial(usuario?.nome, usuario?.perfil)])
    setInput('')
    inputRef.current?.focus()
  }

  function atualizarEstadoAcao(
    messageId: string,
    acaoId: string,
    patch: Partial<AcaoPendenteUi>,
  ) {
    setMessages((prev) =>
      prev.map((msg) => {
        if (msg.id !== messageId || !msg.acoes) return msg
        return {
          ...msg,
          acoes: msg.acoes.map((a) =>
            a.acaoId === acaoId ? { ...a, ...patch } : a,
          ),
        }
      }),
    )
  }

  async function handleDecisaoAcao(
    messageId: string,
    acaoId: string,
    tituloAcao: string,
    decisao: 'confirmar' | 'cancelar',
  ) {
    atualizarEstadoAcao(messageId, acaoId, { status: 'PROCESSANDO' })

    try {
      const res =
        decisao === 'confirmar'
          ? await chatService.confirmarAcao(acaoId)
          : await chatService.cancelarAcao(acaoId)

      const novoStatus: StatusAcaoUi =
        res.status === 'CONFIRMADA'
          ? 'CONFIRMADA'
          : res.status === 'CANCELADA'
            ? 'CANCELADA'
            : res.status === 'EXPIRADA'
              ? 'EXPIRADA'
              : 'ERRO'

      atualizarEstadoAcao(messageId, acaoId, {
        status: novoStatus,
        resultado: res.mensagem,
      })

      if (decisao === 'confirmar' && novoStatus === 'CONFIRMADA') {
        emitirAcaoChatConfirmada(acaoId, tituloAcao)
      }
    } catch (error) {
      const msgErro = getApiErrorMessage(
        error,
        'Não foi possível processar sua confirmação.',
      )
      atualizarEstadoAcao(messageId, acaoId, {
        status: 'ERRO',
        resultado: msgErro,
      })
    }
  }

  async function enviarMensagem(textoBruto: string) {
    const texto = textoBruto.trim()
    if (!texto || isLoading) return

    const userMsg: ChatMessage = {
      id: `user-${Date.now()}`,
      role: 'user',
      text: texto,
    }

    const aiMsgId = `ai-${Date.now() + 1}`
    let bolhaCriada = false

    const controller = new AbortController()
    streamAbortRef.current = controller

    setMessages((prev) => [...prev, userMsg])
    setInput('')
    setIsLoading(true)

    try {
      await chatService.enviarMensagemStream(
        texto,
        conversaId,
        {
          onStart: (novoConversaId) => {
            if (novoConversaId) {
              setConversaId(novoConversaId)
            }
          },
          onChunk: (trecho) => {
            if (!trecho) return
            if (!bolhaCriada) {
              bolhaCriada = true
              setMessages((prev) => [
                ...prev,
                {
                  id: aiMsgId,
                  role: 'ai',
                  text: trecho,
                  isStreaming: true,
                },
              ])
            } else {
              setMessages((prev) =>
                prev.map((msg) =>
                  msg.id === aiMsgId
                    ? { ...msg, text: msg.text + trecho }
                    : msg,
                ),
              )
            }
          },
          onDone: (resultado) => {
            if (resultado.conversaId) {
              setConversaId(resultado.conversaId)
            }

            const acoesUi: AcaoPendenteUi[] | undefined =
              resultado.acoesPendentes && resultado.acoesPendentes.length > 0
                ? resultado.acoesPendentes.map((a) => ({
                    ...a,
                    status: 'PENDENTE',
                  }))
                : undefined

            if (bolhaCriada) {
              setMessages((prev) =>
                prev.map((msg) =>
                  msg.id === aiMsgId
                    ? {
                        ...msg,
                        isStreaming: false,
                        isError: Boolean(resultado.erro),
                        acoes: acoesUi,
                      }
                    : msg,
                ),
              )
            } else if (acoesUi) {
              bolhaCriada = true
              setMessages((prev) => [
                ...prev,
                {
                  id: aiMsgId,
                  role: 'ai',
                  text: 'Preparei a alteração abaixo. Revise os detalhes e clique em Confirmar ou Cancelar:',
                  isStreaming: false,
                  isError: Boolean(resultado.erro),
                  acoes: acoesUi,
                },
              ])
            }
          },
          onError: (mensagemErro, novoConversaId) => {
            if (novoConversaId) {
              setConversaId(novoConversaId)
            }
            if (bolhaCriada) {
              setMessages((prev) =>
                prev.map((msg) =>
                  msg.id === aiMsgId
                    ? {
                        ...msg,
                        text: mensagemErro,
                        isError: true,
                        isStreaming: false,
                      }
                    : msg,
                ),
              )
            } else {
              bolhaCriada = true
              setMessages((prev) => [
                ...prev,
                {
                  id: aiMsgId,
                  role: 'ai',
                  text: mensagemErro,
                  isError: true,
                  isStreaming: false,
                },
              ])
            }
          },
        },
        controller.signal,
        pathname,
      )
    } catch (error) {
      if (controller.signal.aborted) {
        return
      }
      const mensagemErro =
        error instanceof Error && error.message
          ? error.message
          : getApiErrorMessage(
              error,
              'Não foi possível obter resposta da Carollina AI no momento.',
            )
      if (bolhaCriada) {
        setMessages((prev) =>
          prev.map((msg) =>
            msg.id === aiMsgId
              ? {
                  ...msg,
                  text: mensagemErro,
                  isError: true,
                  isStreaming: false,
                }
              : msg,
          ),
        )
      } else {
        setMessages((prev) => [
          ...prev,
          {
            id: `err-${Date.now()}`,
            role: 'ai',
            text: mensagemErro,
            isError: true,
          },
        ])
      }
    } finally {
      if (streamAbortRef.current === controller) {
        streamAbortRef.current = null
      }
      setIsLoading(false)
      window.setTimeout(() => {
        inputRef.current?.focus()
      }, 0)
    }
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    void enviarMensagem(input)
  }

  const mostrarSugestoes = messages.length === 1 && !isLoading

  return (
    <>
      {/* Card flutuante visível quando o chat está fechado */}
      <div
        ref={minimizedRef}
        className={`chat-minimized-card ${
          isOpen ? 'chat-minimized-card--hidden' : 'chat-minimized-card--visible'
        }`}
        aria-hidden={isOpen}
        onClick={() => handleToggle(true)}
        title="Maximizar Carollina AI"
      >
        <button
          type="button"
          className="chat-collapse-btn"
          aria-label="Abrir chat Carollina AI"
          onClick={(e) => {
            e.stopPropagation()
            handleToggle(true)
          }}
          title="Maximizar"
        >
          <ChevronLeft size={16} className="chat-minimized-arrow" />
        </button>

        <div className="chat-brand">
          <div className="chat-logo">
            <Sparkles size={17} />
          </div>
          <div>
            <span className="chat-name">Carollina AI</span>
            <span className="chat-status">
              <span className="chat-status-dot" />
              {isLoading
                ? temMensagemStreaming
                  ? 'Digitando...'
                  : 'Pensando...'
                : 'Online'}
            </span>
          </div>
        </div>
      </div>

      {/* Painel lateral animado com slide horizontal + fade */}
      <aside
        ref={sidebarRef}
        className={`chat-sidebar ${
          isOpen ? 'chat-sidebar--open' : 'chat-sidebar--closed'
        } ${isAnimating ? 'chat-sidebar--animating' : ''}`}
        aria-hidden={!isOpen}
        onTransitionEnd={handleSidebarTransitionEnd}
      >
        <div className="chat-header">
          <div className="chat-brand">
            <div className="chat-logo">
              <Sparkles size={17} />
            </div>
            <div>
              <span className="chat-name">Carollina AI</span>
              <span className="chat-status">
                <span className="chat-status-dot" />
                {isLoading
                  ? temMensagemStreaming
                    ? 'Digitando...'
                    : 'Pensando...'
                  : 'Online'}
              </span>
            </div>
          </div>

          <div className="chat-header-actions">
            {messages.length > 1 && (
              <button
                type="button"
                className="chat-collapse-btn"
                aria-label="Iniciar nova conversa"
                onClick={handleResetConversation}
                disabled={isLoading}
                title="Nova conversa"
              >
                <RotateCcw size={14} />
              </button>
            )}

            <button
              type="button"
              className="chat-collapse-btn"
              aria-label="Fechar chat Carollina AI"
              onClick={() => handleToggle(false)}
              title="Minimizar"
            >
              <ChevronRight size={16} className="chat-arrow-icon" />
            </button>
          </div>
        </div>

        <div className="chat-messages">
          {messages.map((msg, idx) => (
            <div key={msg.id} className="chat-message-group">
              <div
                className={`chat-bubble ${
                  msg.role === 'user' ? 'chat-bubble-user' : 'chat-bubble-ai'
                } ${msg.isError ? 'chat-bubble-error' : ''} chat-stagger-item`}
                style={staggerStyle(Math.min(idx, 5))}
              >
                {msg.role === 'ai'
                  ? renderFormattedText(msg.text, Boolean(msg.isStreaming))
                  : msg.text}
              </div>

              {msg.acoes && msg.acoes.length > 0 && (
                <div className="chat-actions-stack">
                  {msg.acoes.map((acao) => (
                    <div
                      key={acao.acaoId}
                      className={`chat-action-card ${
                        acao.critica ? 'chat-action-card--critica' : ''
                      } chat-action-card--${acao.status.toLowerCase()}`}
                    >
                      <div className="chat-action-header">
                        <span className="chat-action-title">
                          {acao.critica ? (
                            <ShieldAlert size={14} />
                          ) : (
                            <ShieldCheck size={14} />
                          )}
                          {acao.titulo}
                        </span>

                        {acao.status !== 'PENDENTE' &&
                          acao.status !== 'PROCESSANDO' && (
                            <span
                              className={`chat-action-badge chat-action-badge--${acao.status.toLowerCase()}`}
                            >
                              {acao.status === 'CONFIRMADA'
                                ? 'Confirmada'
                                : acao.status === 'CANCELADA'
                                  ? 'Cancelada'
                                  : acao.status === 'EXPIRADA'
                                    ? 'Expirada'
                                    : 'Erro'}
                            </span>
                          )}
                      </div>

                      {acao.detalhes.length > 0 && (
                        <ul className="chat-action-details">
                          {acao.detalhes.map((linha, i) => (
                            <li key={i}>{linha}</li>
                          ))}
                        </ul>
                      )}

                      {(acao.status === 'PENDENTE' ||
                        acao.status === 'PROCESSANDO') && (
                        <div className="chat-action-buttons">
                          <button
                            type="button"
                            className={`chat-action-btn ${
                              acao.critica
                                ? 'chat-action-btn--danger'
                                : 'chat-action-btn--confirm'
                            }`}
                            disabled={acao.status === 'PROCESSANDO'}
                            onClick={() =>
                              void handleDecisaoAcao(
                                msg.id,
                                acao.acaoId,
                                acao.titulo,
                                'confirmar',
                              )
                            }
                          >
                            <Check size={14} />
                            {acao.status === 'PROCESSANDO'
                              ? 'Aplicando...'
                              : 'Confirmar'}
                          </button>

                          <button
                            type="button"
                            className="chat-action-btn chat-action-btn--cancel"
                            disabled={acao.status === 'PROCESSANDO'}
                            onClick={() =>
                              void handleDecisaoAcao(
                                msg.id,
                                acao.acaoId,
                                acao.titulo,
                                'cancelar',
                              )
                            }
                          >
                            <X size={14} />
                            Cancelar
                          </button>
                        </div>
                      )}

                      {acao.resultado && (
                        <p
                          className={`chat-action-result ${
                            acao.status === 'ERRO' || acao.status === 'EXPIRADA'
                              ? 'chat-action-result--error'
                              : ''
                          }`}
                        >
                          {acao.resultado}
                        </p>
                      )}
                    </div>
                  ))}
                </div>
              )}
            </div>
          ))}

          {isLoading && !temMensagemStreaming && (
            <div
              className="chat-bubble chat-bubble-ai chat-bubble-loading"
              aria-live="polite"
            >
              <span
                className="chat-typing-dots"
                aria-label="Carollina AI está digitando"
              >
                <span />
                <span />
                <span />
              </span>
            </div>
          )}

          {mostrarSugestoes && (
            <div className="chat-suggestions">
              {obterSugestoesContextuais(pathname, usuario?.perfil).map(
                (item, idx) => (
                  <button
                    key={`${usuario?.perfil ?? 'anon'}-${pathname}-${item}`}
                    type="button"
                    className="chat-chip chat-stagger-item"
                    style={staggerStyle(1 + idx)}
                    onClick={() => void enviarMensagem(item)}
                  >
                    {item}
                  </button>
                ),
              )}
            </div>
          )}

          <div ref={messagesEndRef} />
        </div>

        <div className="chat-footer">
          <form className="chat-form" onSubmit={handleSubmit}>
            <input
              ref={inputRef}
              type="text"
              className="chat-input"
              maxLength={2000}
              placeholder={
                isLoading ? 'Aguardando resposta...' : 'Escreva sua pergunta...'
              }
              value={input}
              onChange={(e) => setInput(e.target.value)}
              disabled={isLoading}
            />
            {isLoading ? (
              <button
                type="button"
                className="chat-stop-btn"
                title="Parar geração"
                aria-label="Parar resposta da IA"
                onClick={handleStopGeneration}
              >
                <Square size={14} fill="currentColor" />
              </button>
            ) : (
              <button
                type="submit"
                className="chat-send-btn"
                title="Enviar"
                disabled={!input.trim()}
              >
                <ArrowRight size={17} />
              </button>
            )}
          </form>
        </div>
      </aside>
    </>
  )
}
