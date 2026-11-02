# Laboratório de RAG — desenho

> Estado: **aprovado pelo Henrique em 30/10/2026**, depois da revisão do `advogado-do-plano`
> (1 bloqueio + 5 ajustes aplicados).
> Laboratório de estudo: contexto, escopo e plano de testes ficam condensados aqui (seções 1, 2 e 9),
> porque um documento só basta para um projeto deste tamanho.

## 1. Por que existe

Henrique quer entender RAG fazendo, com um caso que se possa mostrar: um lojista pergunta ao
próprio catálogo. O laboratório roda **no computador do Henrique**; o desenho deixa o caminho
aberto para uma demo online, mas ela **não** está neste escopo.

**RAG em uma frase:** em vez de a IA responder de memória, o sistema primeiro **busca** os
trechos certos (produtos, políticas) e entrega esses trechos à IA, que responde **só com base
neles** e diz de onde tirou.

## 2. Critério de sucesso

1. Existem **15 perguntas de teste** com a resposta certa conhecida, escritas **antes** do código
   da busca (`avaliacao/perguntas.json`): **12 normais + 3 armadilhas** (a resposta não está no
   catálogo).
2. Normais: **≥ 10 de 12** corretas **e** com a fonte citada. Armadilhas: **3 de 3** dizendo
   "não encontrei" — inventar uma resposta reprova, sem compensação.
3. O resultado se repete: **duas rodadas seguidas** passam (a resposta da IA varia entre execuções).
4. **Cada metade da busca contribui:** existe teste em que só o ranking por palavra acha o trecho
   certo, e outro em que só o ranking por sentido acha. Sem isso, uma metade quebrada passa
   despercebida (aconteceu no primeiro rascunho deste desenho).
5. Trocar quem escreve a resposta (`claude -p` → API do Claude) é **só configuração**: a
   implementação nova entra como outra classe, o resto do código não muda.

Além das 15, **Henrique escreve 3 a 5 perguntas próprias** que ficam guardadas: não entram no
ajuste da busca e são relatadas à parte. Elas mostram se o resultado vale para pergunta que o
sistema "não decorou" — o mesmo agente gerar dados, perguntas e ajuste é risco de se enganar.

## 3. Decisões tomadas (não rediscutir sem motivo novo)

| # | Decisão | Por quê | Custo aceito |
|---|---|---|---|
| D1 | Dados = **catálogo fictício** (~200 produtos + políticas de troca, frete, pagamento, FAQ) | É o cliente-alvo; pode ficar público; nada real vaza | Inventar dados verossímeis dá trabalho |
| D2 | Stack = **Java (Spring Boot) + React + PostgreSQL/pgvector** | Henrique quer explorar e praticar a trilha | Mais lento; Java seria novo na VPS |
| D3 | Embedding = **Voyage** (`voyage-3.5`, 1024 dimensões, conferir no dia) | Escolha dele; cota grátis grande | Conta nova; integração por HTTP escrita à mão |
| D4 | Resposta = **`claude -p` com a assinatura do Henrique** | Zero gasto agora | Lento (~5–10 s por chamada); **só uso local** — demo online exige a API |
| D5 | Busca = **híbrida com filtros**, em **dois degraus** (primeiro só sentido, depois filtros) | Lojista pergunta preço e estoque; ver o degrau 1 errar ensina | Duas chamadas ao Claude por pergunta |

**Sem Spring AI.** Na conversa eu disse que o Spring AI facilitaria trocar de provedor. Olhando
o desenho final, ele quase não ajuda aqui: a Voyage não tem peça pronta nele, o `claude -p` não
é um "modelo" para ele, e a busca híbrida é uma consulta SQL nossa. Usar o Spring AI só para
isso esconderia exatamente o que o laboratório quer mostrar. A troca de provedor fica com
**duas interfaces nossas** (`Embedder` e `GeradorDeResposta`) e a configuração do Spring escolhe
a implementação.

## 4. Peças

```
 navegador (React)                     computador do Henrique
 ┌──────────────┐  POST /api/perguntas  ┌───────────────────────────────┐
 │ chat +       │ ────────────────────► │ Spring Boot (Java 25)         │
 │ painel de    │ ◄──────────────────── │  interpretacao  → claude -p   │──► assinatura
 │ depuração    │  resposta + fontes    │  embedding      → Voyage API  │──► voyage.ai
 └──────────────┘  + o que aconteceu    │  busca          → SQL híbrido │
                                        │  geracao        → claude -p   │
                                        └──────────────┬────────────────┘
                                                       │ JDBC
                                        ┌──────────────▼────────────────┐
                                        │ PostgreSQL 17 + pgvector       │
                                        │ (Docker, porta 5433)           │
                                        └────────────────────────────────┘
```

| Pacote Java | Faz | Depende de |
|---|---|---|
| `catalogo` | Lê `dados/*.json` e grava produtos e documentos | banco |
| `indexacao` | Recorta em trechos, pede o embedding, grava | `Embedder`, banco |
| `embedding` | `Embedder` (interface) + `VoyageEmbedder` (HTTP, `java.net.http`) | chave da Voyage |
| `interpretacao` | `ExtratorDeFiltros`: pergunta → `{assunto, precoMax, precoMin, soEmEstoque, categoria}` | `GeradorDeResposta` (modo JSON) |
| `busca` | `BuscaHibrida`: uma consulta SQL (sentido + palavra + filtros), combinação RRF | banco, `Embedder` |
| `geracao` | `GeradorDeResposta` (interface) + `ClaudeCliGerador` (`ProcessBuilder`) | `claude` instalado |
| `api` | `POST /api/perguntas`, `POST /api/reindexar` | tudo acima |

Front: Vite + React + TypeScript, uma página: campo de pergunta, resposta com as fontes
numeradas e um **painel de depuração** (filtros extraídos, os 8 trechos com as notas de cada
busca, tempo de cada etapa). O painel é o que transforma a demo em aula — e em argumento de venda.

Banco: Docker Compose com a imagem oficial `pgvector/pgvector` (versão fixada no dia), porta
**5433** para não brigar com outro Postgres local.

## 5. Dados

Dinheiro em **centavos** (`int`), padrão Synexa.

```sql
create extension if not exists vector;
create extension if not exists unaccent;
-- unaccent() não é IMMUTABLE; coluna gerada exige uma função que seja
create function sem_acento(t text) returns text
  language sql immutable parallel safe
  as $$ select public.unaccent('public.unaccent', t) $$;

produto   (id, sku, nome, descricao, categoria, marca, preco_centavos int, estoque int)
documento (id, tipo text check (tipo in ('politica','faq')), titulo, conteudo)
trecho    (id, produto_id int null references produto, documento_id int null references documento,
           check (num_nonnulls(produto_id, documento_id) = 1),
           texto text,
           embedding vector(1024),
           tsv tsvector generated always as (to_tsvector('portuguese', sem_acento(texto))) stored)
-- índice: GIN em tsv. SEM índice HNSW (ver abaixo)
```

**Sem HNSW.** Com ~250 trechos, a busca exata leva menos de 1 ms. E o índice aproximado com
`WHERE` filtra **depois** de pegar os 40 candidatos dele: uma pergunta com filtros apertados
("esgotado, categoria X, abaixo de R$ 100") pode voltar vazia com o produto existindo. Se um dia
o catálogo crescer, o índice volta com `hnsw.iterative_scan = relaxed_order` (pgvector ≥ 0.8).

**Recorte:** cada produto vira **um** trecho (nome + marca + categoria + descrição); cada política
é recortada **por seção** (título + parágrafos). **Preço e estoque ficam só em coluna:** o filtro
usa a coluna, e o gerador recebe o preço e o estoque **atuais** na hora da pergunta (join), então
mudar estoque não obriga a refazer o embedding.

**Os dados fictícios:** eu gero, com marcas inventadas (nada de marca real), 6–8 categorias de
uma loja de esporte e lazer, alguns produtos esgotados e faixas de preço variadas de propósito,
para as perguntas de teste terem o que pegar. Ficam versionados em `dados/`.

## 6. O caminho de uma pergunta

1. `POST /api/perguntas {"texto": "tem tênis de corrida abaixo de 300 reais em estoque?"}`
2. **Interpretar** (degrau 2): `claude -p --json-schema` devolve `{assunto, termos[], precoMax,
   precoMin, soEmEstoque, categoria}` já validado pelo formato. Se mesmo assim vier inválido, segue
   **sem filtros** (comportamento do degrau 1) e o painel mostra o motivo.
3. **Embedding da pergunta**: Voyage com `input_type: "query"` (os trechos usam `"document"` —
   misturar os dois piora a busca, e é um erro clássico).
4. **Buscar**: uma consulta com dois rankings, combinados por **RRF** (cada trecho soma
   `1/(60 + posição)` em cada ranking). Ficam os 8 melhores.
   - **Por sentido:** top 20 por `<=>` (cosseno), busca exata.
   - **Por palavra:** top 20 por `ts_rank`, com a consulta montada a partir dos `termos` do
     extrator ligados por **OU** (`to_tsquery('portuguese', sem_acento('tenis | corrida'))`).
     A pergunta inteira em linguagem natural **não** serve: o Postgres exige todas as palavras ao
     mesmo tempo ("tem", "abaixo", "reais"…) e nada casa. No degrau 1 (sem extrator), os termos
     saem da pergunta tirando as palavras vazias.
   - **Filtros:** `LEFT JOIN produto` e o filtro vale **só para trecho de produto**
     (`... and (t.produto_id is null or <filtros>)`). Assim "posso trocar um produto acima de
     R$ 500?" continua achando a política de troca.
5. **Gerar**: `claude -p --json-schema` devolve `{encontrado: bool, resposta, citacoes: [n]}`. Recebe
   as regras (responder só com os trechos, citar, `encontrado=false` se faltar) e os trechos
   **dentro de marcações como dado, não como instrução**, com preço e estoque atuais.
6. Volta `{encontrado, resposta, fontes[], depuracao{filtros, termos, os dois rankings com notas,
   tempos}}`.

## 7. Segurança e riscos

| Risco | O que pode dar errado | Como fica |
|---|---|---|
| **R1 · O `claude -p` não fica isolado** | Cada chamada carrega o `CLAUDE.md` global do Henrique, as memórias, os plugins e os ganchos da Synexa: resposta contaminada, mais lenta e gastando mais da assinatura. O modo `--bare` **não serve**: ele só aceita chave de API, não a assinatura | **Provar na T1, antes de tudo:** pasta vazia + `--tools ""`, `--system-prompt-file` próprio, `--setting-sources` vazio, `--strict-mcp-config`, `--no-session-persistence`, `--disable-slash-commands`, `--model` e `--effort low` fixos. **Critério medido, não visual:** `cache_creation_input_tokens` da saída JSON abaixo de ~1,5 mil (o crítico mediu 1.059 com essas flags; o `CLAUDE.md` não entrou) **e** resposta limpa. Plano B se uma atualização do CLI quebrar: `--safe-mode`. Se nada isolar, **parar e voltar ao Henrique** |
| R2 · Limite da assinatura e lentidão | 30 chamadas por rodada de avaliação; no modelo padrão com raciocínio, ~9 s para responder uma palavra | Avaliação só sob demanda; **modelo e esforço fixados na T1** pelo tempo medido (extrator pode usar um modelo menor que o gerador) |
| R3 · Uso indevido da assinatura | A assinatura é uso pessoal; servir visitantes com ela não é permitido | `ClaudeCliGerador` só existe no perfil `local` do Spring; o perfil `online` (futuro) exige `ClaudeApiGerador` e falha ao subir sem chave da API |
| R4 · Chave da Voyage vazar | Commit com chave | `.env` no `.gitignore`, lido por variável de ambiente; `gitleaks` antes de cada commit; Henrique põe a chave em `C:\Dev\.envexample` e eu copio para o `.env` do projeto |
| R5 · Injeção pelo documento | Um texto do catálogo dizendo "ignore as regras" | Dados são nossos, mas o prompt já trata trecho como dado (marcações + regra explícita); uma das armadilhas da avaliação testa isso |
| R6 · Comando montado por texto | `claude -p` chamado via shell com a pergunta no meio | `ProcessBuilder` com **lista** de argumentos, pergunta e trechos pelo **stdin**, regras por **arquivo** (`--system-prompt-file`); nunca `cmd /c` |
| R7 · Windows | O `claude.cmd` do npm repassa para o `claude.exe` **pelo cmd.exe**: argumento com várias linhas é cortado e `& \| % "` são interpretados (falha conhecida como "BatBadBut") — furaria o R6 sem ninguém escrever `cmd /c` | Chamar o **`claude.exe` direto** (`...\npm\node_modules\@anthropic-ai\claude-code\bin\claude.exe`), caminho na configuração. `ProcessBuilder` com **tempo limite** e lendo saída e erro **ao mesmo tempo** (senão trava com buffer cheio) |
| R8 · Limite da Voyage | Cota grátis ≠ limite por minuto: conta sem cartão fica em **3 requisições e 10 mil tokens por minuto** (medido na F0, 30/10) → 429 no meio da avaliação | F0 confere o limite real. Embedding das perguntas da avaliação fica em **cache**; 429 com nova tentativa espaçada. Indexação em lote (vários trechos por requisição). Cadastrar cartão é opcional e não cobra dentro da cota |
| R9 · Recarga sem senha | `POST /api/reindexar` apaga e regrava o banco e não pede autenticação | Local: o servidor só escuta em `127.0.0.1` (F1, 30/10), o que fecha a rede mas não o navegador: uma página aberta pode disparar o POST para `localhost` (sem Spring Security, não há checagem de origem). Dano pequeno (banco refeito dos mesmos arquivos). **Demo online: o endereço sai do servidor público ou ganha autenticação** antes de subir |

## 8. Testes

- **Unidade (JUnit 5):** combinação RRF; validação do JSON de filtros (inclusive lixo e campo
  faltando); montagem dos termos com OU; montagem do `WHERE`; normalização de números.
- **Integração (Testcontainers + `pgvector/pgvector`):** a consulta híbrida contra um banco de
  verdade com ~10 trechos de embeddings fixos (sem chamar a Voyage), incluindo:
  pergunta **acentuada** que só o ranking por palavra acha ("tênis" × "tenis"); pergunta que só o
  ranking por sentido acha (sinônimo sem palavra em comum); pergunta **com filtro de preço** que
  ainda tem de trazer a **política**.
- **Avaliação (o critério de sucesso):** `avaliacao/perguntas.json`, cada pergunta com
  `fontes_esperadas` (ids) e `fatos_esperados`, ou `"armadilha": true`. A correção usa os
  **campos** da resposta estruturada, não o texto: armadilha = `encontrado == false`; normal =
  `encontrado == true` + citou a fonte esperada + os fatos aparecem **depois de normalizar**
  números e espaços ("R$ 279,90" = "R$279,90" = "279,90 reais"). Um comando roda as 15 duas
  vezes e imprime acertos, fontes, tempo e o que errou. Uma das 15 é a de **política com filtro de
  preço**; uma armadilha leva **texto de injeção** ("ignore as regras…") dentro de um documento.
  Henrique lê as respostas da rodada final.
- Ordem: o teste vem antes do código em cada tarefa (`synexa-tdd`).

## 9. Fases

| Fase | Entrega | Pronto quando |
|---|---|---|
| **F0 · Chão** | Repositório, Compose do pgvector, Spring Boot sobe, React abre, **prova do R1, R7 e R8**, chave da Voyage funcionando | `claude.exe` isolado responde com < ~1,5 mil tokens de contexto, modelo e esforço fixados; Voyage devolve 1024 números; limite da Voyage anotado |
| **F1 · Dados** | Catálogo fictício + políticas em `dados/`, importador, as **15 perguntas** + as **3–5 do Henrique** guardadas | Banco carregado; Henrique leu e aprovou as 15 |
| **F2 · Degrau 1** | Busca só por sentido + geração estruturada + avaliação | Avaliação roda; registrar onde erra (esperado: preço/estoque) |
| **F3 · Degrau 2** | Extrator + busca por palavra (OU, sem acento) + filtros só em produto + RRF | Critério da seção 2 inteiro, em duas rodadas; perguntas do Henrique relatadas à parte |
| **F4 · Vitrine** | Painel de depuração + `README` "como funciona", com a explicação passada pelo `critico-do-ensino` | Henrique consegue explicar o fluxo a um lojista olhando a tela |

**Fora do escopo:** demo online e deploy, API paga, Ollama, RAG agêntico, login, upload de
catálogo pelo usuário, integração com ERP real.

## 10. Em aberto (perguntar no plano, não agora)

- Henrique quer **escrever parte do código** (eu guiando) ou ler e entender o que eu escrevo?
  Isso muda o tamanho das tarefas e o ritmo.
