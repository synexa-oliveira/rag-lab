# Fase 0 — chão: as peças sobem e conversam, e os riscos R1, R7 e R8 estão provados

**Pré-condições:** desenho aprovado pelo Henrique (30/10/2026).
**Fora desta fase:** dados, busca, chat. Nada de RAG ainda.

## Tarefas

| # | Tarefa | Toca auth, dinheiro ou dado pessoal? | Toca tela? | Pronto quando | Estado |
|---|---|---|---|---|---|
| T1 | `ClaudeCli`: chamar o `claude.exe` isolado (R1, R6, R7) | assinatura do Henrique | não | `ClaudeCliTest` (5) + `ClaudeCliExternoTest` verdes | ✅ 30/10 |
| T2 | Banco: Compose do pgvector + migração V1 (sem acento, sem HNSW, trecho com uma origem) | não | não | `EsquemaTest` (3) verde contra pgvector real | ✅ 30/10 |
| T3 | Esqueleto Spring Boot 4.1.2 / Java 25 + `/api/saude` | não | não | `SaudeTest` verde; servidor real responde `{"banco":"ok","pgvector":"0.8.7"}` | ✅ 30/10 |
| T4 | Esqueleto React (Vite) com proxy para `/api` | não | sim (placeholder) | `npm run build` ok | ✅ 30/10 |
| T5 | Voyage: conta, chave, `VoyageEmbedder` devolvendo 1024 números, limite por minuto anotado (R8) | chave de API | não | `VoyageEmbedderTest` (10) + `VoyageExternoTest` verdes; limite anotado abaixo | ✅ 30/10 |

## Medições da T1 (30/10/2026)

Mesma pergunta, pasta vazia, flags do `ClaudeCli`, com `--json-schema`:

| Modelo | Tempo total | Contexto lido | Raciocínio |
|---|---|---|---|
| haiku (`--effort low`) | 6,8 s | 1.578 tokens | 169 tokens |
| sonnet (`--effort low`) | 5,8 s | 1.557 tokens | 0 |

**Escolhido: sonnet, esforço low.** Mais rápido aqui e sem gastar raciocínio. O contexto de
~1,56 mil tokens prova o isolamento: o `CLAUDE.md` global e o índice de memória do Henrique
somariam vários milhares (o crítico mediu 1.059 sem o esquema; o esquema acrescenta ~500).

**Windows (R7):** o Java não protege aspas de argumento; o `claude.exe` recebia `{type:object}`.
`ClaudeCli.argumentoWindows` aplica as regras do `CommandLineToArgvW`; o teste externo passa
regras com várias linhas e `& | % " < >` e um esquema com espaço e quebra de linha.

## Medições da T5 (30/10/2026)

- A Voyage devolve **1024 números por texto, já normalizados** (tamanho 1): o cosseno vira um
  produto escalar simples. Uma chamada com 2 textos curtos levou ~1,3 s.
- **Limite sem cartão: 3 chamadas e 10 mil tokens por minuto.** Medido com 5 chamadas seguidas
  (a 3ª da janela já voltou 429); a própria mensagem do 429 confirma os números.
- Corpo com acento fora de UTF-8 dá **400** ("error parsing the body"). O Java manda em UTF-8; o
  teste confere que o "ê" chega inteiro.
- Consequência para a F1: indexar ~250 trechos curtos cabe em 1–2 chamadas, mas pode encostar nos
  10 mil tokens por minuto. O `VoyageEmbedder` espera 21 s e tenta de novo depois de um 429 (até 4
  vezes). Na avaliação, as 15 perguntas vão **numa chamada só**, com o resultado guardado.
- Cadastrar cartão continua opcional: só sobe o limite, não cobra dentro da cota grátis.

## Definição de pronto da fase

- [x] `./mvnw test` verde (20 testes) com Docker ligado.
- [x] Teste externo do Claude verde.
- [x] T5 (Voyage) verde e limite anotado.

## Roteiro de UAT

1. `docker compose up -d --wait` na raiz.
2. `cd backend && ./mvnw spring-boot:run`; em outro terminal, `cd frontend && npm run dev`.
3. Abrir `http://localhost:5173`: aparece "Banco ok, pgvector 0.8.7, 0 trechos indexados".

## Riscos

- Atualização do Claude Code muda uma flag → `ClaudeCliExternoTest` quebra; plano B `--safe-mode`.
- Limite da Voyage sem cartão baixo demais → cache dos embeddings da avaliação + nova tentativa espaçada.
