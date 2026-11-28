import { useEffect, useRef } from 'react'

export type ChatAcaoDominio =
  | 'estoque'
  | 'pedidos'
  | 'espacos'
  | 'reservas'
  | 'geral'

export interface ChatAcaoConfirmadaDetail {
  acaoId: string
  titulo: string
  dominios: ChatAcaoDominio[]
}

const CHAT_ACAO_CONFIRMADA_EVENT = 'collina:chat-acao-confirmada'

function normalizar(texto: string): string {
  return texto
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
}

export function inferirDominiosAcao(titulo: string): ChatAcaoDominio[] {
  const norm = normalizar(titulo || '')
  const dominios = new Set<ChatAcaoDominio>()

  if (
    norm.includes('produto') ||
    norm.includes('categoria') ||
    norm.includes('estoque') ||
    norm.includes('movimentac')
  ) {
    dominios.add('estoque')
    // Alterar produtos ou saldo também impacta o catálogo disponível na tela de Pedidos
    if (!norm.includes('categoria')) {
      dominios.add('pedidos')
    }
  }

  if (norm.includes('pedido') || norm.includes('item')) {
    dominios.add('pedidos')
    dominios.add('estoque')
  }

  if (norm.includes('espaco') || norm.includes('bloco')) {
    dominios.add('espacos')
    dominios.add('reservas')
  }

  if (norm.includes('reserva')) {
    dominios.add('reservas')
    dominios.add('espacos')
  }

  if (dominios.size === 0) {
    dominios.add('geral')
  }

  return Array.from(dominios)
}

/**
 * Notifica as telas abertas no front-end que uma ação de escrita da Carollina AI
 * foi confirmada no banco, permitindo recarregar os dados sem precisar de F5.
 */
export function emitirAcaoChatConfirmada(acaoId: string, titulo: string): void {
  if (typeof window === 'undefined') return
  const detail: ChatAcaoConfirmadaDetail = {
    acaoId,
    titulo,
    dominios: inferirDominiosAcao(titulo),
  }
  window.dispatchEvent(
    new CustomEvent<ChatAcaoConfirmadaDetail>(CHAT_ACAO_CONFIRMADA_EVENT, {
      detail,
    }),
  )
}

/**
 * Escuta confirmações de cards da Carollina AI que afetem os domínios informados
 * e dispara o callback de recarregamento da página atual.
 */
export function useChatAcaoConfirmada(
  dominiosAlvo: readonly ChatAcaoDominio[],
  onAtualizar: () => void,
): void {
  const callbackRef = useRef(onAtualizar)
  callbackRef.current = onAtualizar

  const chaveDominios = dominiosAlvo.join(',')

  useEffect(() => {
    const alvos = new Set<ChatAcaoDominio>(
      chaveDominios ? (chaveDominios.split(',') as ChatAcaoDominio[]) : [],
    )

    const handler = (event: Event) => {
      const customEvent = event as CustomEvent<ChatAcaoConfirmadaDetail>
      const dominiosEvento = customEvent.detail?.dominios ?? ['geral']
      const relevante = dominiosEvento.some(
        (d) => d === 'geral' || alvos.has(d),
      )
      if (relevante) {
        callbackRef.current()
      }
    }

    window.addEventListener(CHAT_ACAO_CONFIRMADA_EVENT, handler)
    return () => {
      window.removeEventListener(CHAT_ACAO_CONFIRMADA_EVENT, handler)
    }
  }, [chaveDominios])
}
