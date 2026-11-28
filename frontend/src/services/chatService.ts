import { signOut } from 'firebase/auth'
import { auth } from '../config/firebase'
import { api, API_ACTIVITY_EVENT } from './api'

export interface AcaoPendenteDTO {
  acaoId: string
  titulo: string
  descricao: string
  detalhes: string[]
  critica: boolean
}

export interface ResultadoAcaoDTO {
  acaoId: string
  status: 'CONFIRMADA' | 'CANCELADA' | 'EXPIRADA' | 'ERRO' | string
  mensagem: string
  erro: boolean
}

export interface ChatRequestPayload {
  mensagem: string
  conversaId?: string | null
  paginaAtual?: string | null
}

export interface ChatResponseDTO {
  mensagem: string
  conversaId: string
  erro?: boolean
  acoesPendentes?: AcaoPendenteDTO[]
}

export interface ChatStreamDoneEvent {
  conversaId: string
  erro?: boolean
  acoesPendentes?: AcaoPendenteDTO[]
}

export interface ChatStreamCallbacks {
  onStart?: (conversaId: string) => void
  onChunk: (texto: string) => void
  onDone: (evento: ChatStreamDoneEvent) => void
  onError: (mensagem: string, conversaId?: string) => void
}

function getStreamBaseUrl(): string {
  const base =
    api.defaults.baseURL ??
    (import.meta.env.VITE_API_URL as string | undefined) ??
    'http://localhost:8080'
  return base.replace(/\/+$/, '').replace(/\/api$/, '')
}

function processarBlocoSse(bloco: string, callbacks: ChatStreamCallbacks): boolean {
  const linhas = bloco.split('\n')
  let nomeEvento = 'message'
  const linhasDados: string[] = []

  for (const linha of linhas) {
    if (!linha || linha.startsWith(':')) continue
    if (linha.startsWith('event:')) {
      nomeEvento = linha.slice('event:'.length).trim()
    } else if (linha.startsWith('data:')) {
      linhasDados.push(linha.slice('data:'.length).trimStart())
    }
  }

  if (linhasDados.length === 0) return false
  const dadosBrutos = linhasDados.join('\n')

  try {
    const payload = JSON.parse(dadosBrutos) as Record<string, unknown>

    if (nomeEvento === 'start' && typeof payload.conversaId === 'string') {
      callbacks.onStart?.(payload.conversaId)
      return false
    }

    if (nomeEvento === 'chunk' && typeof payload.texto === 'string') {
      callbacks.onChunk(payload.texto)
      return false
    }

    if (nomeEvento === 'done') {
      callbacks.onDone({
        conversaId: typeof payload.conversaId === 'string' ? payload.conversaId : '',
        erro: Boolean(payload.erro),
        acoesPendentes: Array.isArray(payload.acoesPendentes)
          ? (payload.acoesPendentes as AcaoPendenteDTO[])
          : [],
      })
      return true
    }

    if (nomeEvento === 'error') {
      const mensagem =
        typeof payload.mensagem === 'string' && payload.mensagem.trim()
          ? payload.mensagem
          : 'Ocorreu uma instabilidade ao consultar a IA no momento.'
      const conversaId =
        typeof payload.conversaId === 'string' ? payload.conversaId : undefined
      callbacks.onError(mensagem, conversaId)
      return true
    }
  } catch {
    // Ignora frames malformados isolados sem quebrar o stream inteiro
  }

  return false
}

export const chatService = {
  async enviarMensagem(
    mensagem: string,
    conversaId?: string | null,
    paginaAtual?: string | null,
  ): Promise<ChatResponseDTO> {
    const payload: ChatRequestPayload = {
      mensagem,
      ...(conversaId ? { conversaId } : {}),
      ...(paginaAtual ? { paginaAtual } : {}),
    }

    // Timeout estendido (120s) para comportar chamadas encadeadas de tools do Gemini
    const { data } = await api.post<ChatResponseDTO>('/api/chat', payload, {
      timeout: 120000,
    })
    return data
  },

  async enviarMensagemStream(
    mensagem: string,
    conversaId: string | null | undefined,
    callbacks: ChatStreamCallbacks,
    signal?: AbortSignal,
    paginaAtual?: string | null,
  ): Promise<void> {
    const STREAM_TIMEOUT_MS = 135000
    const payload: ChatRequestPayload = {
      mensagem,
      ...(conversaId ? { conversaId } : {}),
      ...(paginaAtual ? { paginaAtual } : {}),
    }

    const headers: Record<string, string> = {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    }

    const usuario = auth.currentUser
    if (usuario) {
      window.dispatchEvent(new Event(API_ACTIVITY_EVENT))
      const token = await usuario.getIdToken()
      headers.Authorization = `Bearer ${token}`
    }

    const internalController = new AbortController()
    let expirouPorTimeout = false

    const onCallerAbort = () => internalController.abort()
    if (signal) {
      if (signal.aborted) {
        internalController.abort()
      } else {
        signal.addEventListener('abort', onCallerAbort, { once: true })
      }
    }

    const timeoutId = window.setTimeout(() => {
      expirouPorTimeout = true
      internalController.abort()
    }, STREAM_TIMEOUT_MS)

    let conversaIdAtual = conversaId ?? undefined
    const callbacksComRastreio: ChatStreamCallbacks = {
      ...callbacks,
      onStart: (novoId) => {
        if (novoId) conversaIdAtual = novoId
        callbacks.onStart?.(novoId)
      },
    }

    try {
      let response: Response
      try {
        response = await fetch(`${getStreamBaseUrl()}/api/chat/stream`, {
          method: 'POST',
          headers,
          body: JSON.stringify(payload),
          signal: internalController.signal,
        })
      } catch (err) {
        if (expirouPorTimeout) {
          throw new Error(
            'A resposta da Carollina AI demorou mais do que o esperado (tempo esgotado). Tente novamente.',
          )
        }
        if (signal?.aborted) {
          throw err
        }
        if (err instanceof TypeError) {
          throw new Error(
            'Não foi possível conectar ao servidor. Verifique se o backend está rodando na porta 8080.',
          )
        }
        throw err
      }

      if (!response.ok) {
        if (response.status === 401 && auth.currentUser) {
          await signOut(auth).catch(() => undefined)
        }
        let mensagemErro = 'Não foi possível obter resposta da Carollina AI no momento.'
        try {
          const erroJson = (await response.json()) as { message?: string }
          if (erroJson?.message) {
            mensagemErro = erroJson.message
          }
        } catch {
          // Resposta de erro sem corpo JSON
        }
        throw new Error(mensagemErro)
      }

      if (!response.body) {
        throw new Error('O navegador não suportou leitura em streaming da resposta.')
      }

      const reader = response.body.getReader()
      const decoder = new TextDecoder('utf-8')
      let buffer = ''
      let finalizado = false

      try {
        while (true) {
          const { done, value } = await reader.read()
          if (done) break

          buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n')

          let separador = buffer.indexOf('\n\n')
          while (separador !== -1) {
            const bloco = buffer.slice(0, separador)
            buffer = buffer.slice(separador + 2)
            if (processarBlocoSse(bloco, callbacksComRastreio)) {
              finalizado = true
            }
            separador = buffer.indexOf('\n\n')
          }
        }

        buffer += decoder.decode().replace(/\r\n/g, '\n')
        if (buffer.trim()) {
          if (processarBlocoSse(buffer.trim(), callbacksComRastreio)) {
            finalizado = true
          }
        }

        if (!finalizado && !signal?.aborted && !expirouPorTimeout) {
          callbacks.onError(
            'A conexão com o servidor foi interrompida antes de concluir a resposta. Tente novamente.',
            conversaIdAtual,
          )
        }
      } catch (err) {
        if (expirouPorTimeout) {
          throw new Error(
            'A resposta da Carollina AI demorou mais do que o esperado (tempo esgotado). Tente novamente.',
          )
        }
        if (signal?.aborted) {
          throw err
        }
        throw new Error(
          'A conexão com o servidor foi interrompida durante a resposta. Tente novamente.',
        )
      } finally {
        reader.releaseLock()
      }
    } finally {
      window.clearTimeout(timeoutId)
      signal?.removeEventListener('abort', onCallerAbort)
    }
  },

  async confirmarAcao(acaoId: string): Promise<ResultadoAcaoDTO> {
    const { data } = await api.post<ResultadoAcaoDTO>(
      `/api/chat/acoes/${encodeURIComponent(acaoId)}/confirmar`,
    )
    return data
  },

  async cancelarAcao(acaoId: string): Promise<ResultadoAcaoDTO> {
    const { data } = await api.post<ResultadoAcaoDTO>(
      `/api/chat/acoes/${encodeURIComponent(acaoId)}/cancelar`,
    )
    return data
  },

  async limparConversa(conversaId: string): Promise<void> {
    await api.delete(`/api/chat/${encodeURIComponent(conversaId)}`)
  },
}
