import { useEffect, useRef, useState } from 'react'
import type { FormEvent, KeyboardEvent } from 'react'

// F2: o chat do degrau 1. Os estados seguem a linha "Chat" do docs/02b-contrato-ui.md.
// A aparência é de laboratório de propósito: a vitrine para lojista é a F4.

type Saude = { banco: string; pgvector: string; trechos: number; comVetor: number }
type Fonte = { n: number; chave: string; titulo: string; precoCentavos: number | null; estoque: number | null }
type Trecho = Fonte & { distancia: number; citado: boolean }
type Resposta = {
  encontrado: boolean
  resposta: string
  fontes: Fonte[]
  trechos: Trecho[]
  tempos: { vetorMs: number; buscaMs: number; respostaMs: number; totalMs: number }
}
type Troca =
  | { id: number; pergunta: string; tipo: 'resposta'; dados: Resposta }
  | { id: number; pergunta: string; tipo: 'erro'; mensagem: string }

const TAMANHO_MAXIMO = 500 // o mesmo limite do servidor (Atendente.TAMANHO_MAXIMO)
const EXEMPLOS = [
  'Preciso de alguma coisa para levar água presa na bicicleta. O que vocês têm?',
  'Vocês vendem patinete?',
  'Tem tênis de corrida abaixo de R$ 300 em estoque?',
]

const reais = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' })
const preco = (centavos: number) => reais.format(centavos / 100)
const segundos = (ms: number) => `${(ms / 1000).toLocaleString('pt-BR', { maximumFractionDigits: 1 })} s`

function estoque(t: Fonte) {
  if (t.estoque === null) return null
  return t.estoque === 0 ? 'esgotado' : `${t.estoque} em estoque`
}

/** Toda falha vira uma frase que diz o que fazer; o {"erro"} do servidor já vem assim. */
async function perguntarAoServidor(texto: string): Promise<Resposta> {
  let r: Response
  try {
    r = await fetch('/api/perguntas', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ texto }),
    })
  } catch {
    throw new Error('O servidor não respondeu. Ele está rodando? (cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local)')
  }
  const corpo = await r.json().catch(() => null)
  if (!r.ok) {
    throw new Error(corpo?.erro ?? `O servidor respondeu ${r.status}. Tente de novo; se repetir, olhe o terminal do servidor.`)
  }
  return corpo as Resposta
}

export default function App() {
  const [saude, setSaude] = useState<Saude | null>(null)
  const [saudeErro, setSaudeErro] = useState(false)
  const [texto, setTexto] = useState('')
  const [pensando, setPensando] = useState(false)
  const [decorrido, setDecorrido] = useState(0)
  const [trocas, setTrocas] = useState<Troca[]>([])
  const emVoo = useRef(false) // trava contra o clique duplo: o estado do React só muda no próximo desenho
  const proximoId = useRef(1)

  useEffect(() => {
    fetch('/api/saude')
      .then((r) => (r.ok ? r.json() : Promise.reject(new Error(String(r.status)))))
      .then(setSaude)
      .catch(() => setSaudeErro(true))
  }, [])

  useEffect(() => {
    if (!pensando) return
    const inicio = Date.now()
    const relogio = setInterval(() => setDecorrido(Date.now() - inicio), 250)
    return () => clearInterval(relogio)
  }, [pensando])

  async function enviar(e?: FormEvent) {
    e?.preventDefault()
    const pergunta = texto.trim()
    if (!pergunta || emVoo.current) return
    emVoo.current = true
    setPensando(true)
    setDecorrido(0)
    const id = proximoId.current++
    try {
      const dados = await perguntarAoServidor(pergunta)
      setTrocas((t) => [{ id, pergunta, tipo: 'resposta', dados }, ...t])
      setTexto('') // só limpa quando deu certo: no erro, a pergunta continua no campo
    } catch (erro) {
      setTrocas((t) => [{ id, pergunta, tipo: 'erro', mensagem: (erro as Error).message }, ...t])
    } finally {
      emVoo.current = false
      setPensando(false)
    }
  }

  function aoTeclar(e: KeyboardEvent<HTMLTextAreaElement>) {
    if (e.key === 'Enter' && !e.shiftKey) {
      e.preventDefault()
      void enviar()
    }
  }

  return (
    <main className="pagina">
      <header className="topo">
        <h1>Laboratório de RAG</h1>
        <p className="sub">Loja fictícia Ponto de Largada · degrau 1: só busca por sentido</p>
        <Situacao saude={saude} erro={saudeErro} />
      </header>

      <form className="pergunta" onSubmit={enviar} aria-busy={pensando}>
        <label htmlFor="texto">Sua pergunta</label>
        <textarea
          id="texto"
          rows={2}
          maxLength={TAMANHO_MAXIMO}
          value={texto}
          readOnly={pensando}
          onChange={(e) => setTexto(e.target.value)}
          onKeyDown={aoTeclar}
          placeholder="Ex.: qual a garantia do quadro da bicicleta?"
        />
        <div className="linha">
          <span className="contador">{texto.length}/{TAMANHO_MAXIMO}</span>
          <button type="submit" disabled={pensando || !texto.trim()}>
            {pensando ? `Pensando… ${segundos(decorrido)}` : 'Perguntar'}
          </button>
        </div>
        {pensando && (
          <p className="aviso" role="status">
            Buscando os trechos e esperando o Claude escrever. Leva uns 10 a 15 s.
          </p>
        )}
      </form>

      {trocas.length === 0 && !pensando && (
        <section className="vazio">
          <p>
            Pergunte qualquer coisa sobre os produtos, frete, troca, garantia ou pagamento da loja. A resposta
            vem só do catálogo, com a fonte numerada, e embaixo dá para abrir os 8 trechos que a busca trouxe.
          </p>
          <p>Para começar:</p>
          <ul>
            {EXEMPLOS.map((ex) => (
              <li key={ex}>
                <button type="button" className="exemplo" onClick={() => setTexto(ex)}>
                  {ex}
                </button>
              </li>
            ))}
          </ul>
        </section>
      )}

      <section className="trocas">
        {trocas.map((t) => (
          <article key={t.id} className={`troca ${t.tipo === 'erro' ? 'erro' : t.dados.encontrado ? 'ok' : 'nao-encontrei'}`}>
            <p className="quem">Você perguntou</p>
            <p className="texto-pergunta">{t.pergunta}</p>
            {t.tipo === 'erro' ? (
              <p className="mensagem-erro" role="alert">{t.mensagem}</p>
            ) : (
              <RespostaDoChat dados={t.dados} />
            )}
          </article>
        ))}
      </section>
    </main>
  )
}

function Situacao({ saude, erro }: { saude: Saude | null; erro: boolean }) {
  if (erro) {
    return <p className="situacao ruim">Servidor fora do ar. Rode o backend com o perfil local (ver README.md).</p>
  }
  if (!saude) return <p className="situacao">Conferindo o servidor…</p>
  if (saude.comVetor === 0) {
    return (
      <p className="situacao ruim">
        {saude.trechos} trechos no banco, nenhum com vetor: rode <code>POST /api/vetorizar</code> antes de perguntar.
      </p>
    )
  }
  return (
    <p className="situacao">
      {saude.comVetor} de {saude.trechos} trechos com vetor · pgvector {saude.pgvector}
    </p>
  )
}

function RespostaDoChat({ dados }: { dados: Resposta }) {
  return (
    <>
      <p className={dados.encontrado ? 'quem' : 'quem rotulo-nao-encontrei'}>
        {dados.encontrado ? 'Resposta' : 'Não encontrei no catálogo'}
      </p>
      <p className="texto-resposta">{dados.resposta}</p>

      {dados.fontes.length > 0 && (
        <ol className="fontes" aria-label="Fontes">
          {dados.fontes.map((f) => (
            <li key={f.n} value={f.n}>
              {f.titulo}
              {f.precoCentavos !== null && ` · ${preco(f.precoCentavos)} · ${estoque(f)}`}
              <code>{f.chave}</code>
            </li>
          ))}
        </ol>
      )}

      <p className="tempos">
        Voyage {segundos(dados.tempos.vetorMs)} · busca {segundos(dados.tempos.buscaMs)} · Claude{' '}
        {segundos(dados.tempos.respostaMs)} · total {segundos(dados.tempos.totalMs)}
      </p>

      <details className="trechos">
        <summary>Trechos que a busca trouxe ({dados.trechos.length}) — ★ = citado na resposta</summary>
        <table>
          <thead>
            <tr>
              <th>nº</th>
              <th>Trecho</th>
              <th title="0 = mesmo sentido da pergunta; quanto maior, mais longe">Distância</th>
              <th>Preço / estoque</th>
            </tr>
          </thead>
          <tbody>
            {dados.trechos.map((t) => (
              <tr key={t.n} className={t.citado ? 'citado' : undefined}>
                <td>{t.citado ? `★ ${t.n}` : t.n}</td>
                <td>
                  {t.titulo}
                  <code>{t.chave}</code>
                </td>
                <td>{t.distancia.toFixed(3)}</td>
                <td>{t.precoCentavos === null ? '—' : `${preco(t.precoCentavos)} · ${estoque(t)}`}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </>
  )
}
