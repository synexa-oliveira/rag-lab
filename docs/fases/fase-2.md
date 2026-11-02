# Fase 2 — degrau 1: os trechos ganham vetor, a busca acha por sentido e o Claude responde citando

**Pré-condições:** Fase 1 fechada (30/10/2026): 220 trechos no banco, todos sem vetor; as 15
perguntas e as 6 do Henrique em `avaliacao/`.
**Fora desta fase (de propósito):** busca por palavra, extrator de filtros, RRF (tudo isso é o
degrau 2, F3); o painel de depuração completo (F4); qualquer jeito de "contornar" as perguntas
difíceis do Henrique (pedir esclarecimento, consulta ao banco). A direção foi aprovada em 31/10,
mas o **como** é desenho a apresentar **depois** desta avaliação, com o resultado na mão.

## O que esta fase prova

O degrau 1 é a forma mais simples de RAG que existe: vetor da pergunta → os 8 trechos mais
parecidos → o Claude responde só com eles. Ele **vai errar** em algumas perguntas, e isso é o
resultado esperado: a avaliação mostra **onde** erra, e é isso que justifica (ou não) cada peça
do degrau 2. Por isso a previsão de erro fica escrita abaixo **antes** da rodada.

## Medições antes do plano (31/10/2026)

Pedidas pelo `advogado-do-plano` antes de escrever o teste do limitador (script de medição fora
do projeto, chamadas de 1 palavra):

| Medição | Resultado | Consequência |
|---|---|---|
| 55 trechos reais (8.916 caracteres) | **2.839 tokens: 3,14 caracteres por token** | os 220 trechos ≈ **11,3 mil tokens**: não cabem numa chamada, nem num minuto |
| 4 chamadas seguidas (1 s entre elas) | 3 passam, a 4ª leva 429 | 3 por minuto, sem rajada extra |
| 6 chamadas a cada 15 s | 0 s, 15 s e 30 s passam; **46 s leva 429**; 61 s e 77 s passam | **janela deslizante de 60 s** (a cota não volta aos poucos), e **chamada barrada não conta** (a de 77 s passou) |

## Medições da T3 — vetorização real (31/10/2026)

`POST /api/vetorizar` no banco local: **220 de 220 trechos com vetor** (`voyage-3.5`, todos de
tamanho 1), **11.281 tokens reais** (a conta de 3,14 caracteres por token previa 11.289), **70 s**.
6 grupos de 40 trechos, uma chamada cada: 3 no primeiro minuto, 3 depois de a janela abrir. O
servidor ainda não registrava 429 nessa rodada; o tempo bate com nenhum (um 429 somaria 21 s).
Depois disso o limitador passou a registrar cada espera e o `VoyageEmbedder`, cada 429.

## Decisões de detalhe (dentro do desenho aprovado)

- **Lotes pela conta de tokens, não pelo número de textos.** O `VoyageEmbedder` ganha um
  **limitador de janela deslizante de 60 s** (medido acima), que soma as chamadas e os tokens do
  último minuto e **espera antes** de mandar, em vez de levar o 429 e esperar depois.
  Folgas: janela contada como **62 s** (o relógio da Voyage marca a chegada, não a saída) e teto
  de **9 mil** tokens por minuto. Antes da chamada vale a **estimativa** (caracteres ÷ 2,5: 25%
  acima do medido); depois, o limitador anota o número **real** (`usage.total_tokens`). Lote de
  no máximo **4 mil tokens estimados** (~3,2 mil reais): os 220 trechos viram 4 lotes, ~1,5 min.
  **Toda** tentativa, inclusive a nova tentativa depois de um 429, passa pelo limitador, que é
  um só para o servidor inteiro e sincronizado (o chat e a vetorização chegam por linhas de
  execução diferentes).
- **O `Embedder` passa a devolver também os tokens reais** (`Vetorizacao(vetores, tokens)`), para
  a medição sair até o `Vetorizador` e o relatório.
- **Vetorizar é um passo separado do reindexar.** O `Reindexador` é uma transação de ~2 s; a
  vetorização leva ~1,5 min esperando a Voyage, e segurar uma transação aberta esse tempo é
  erro. O `Vetorizador` preenche **só os trechos sem vetor**, gravando a cada lote, e grava com
  `where chave = ? and texto = ? and embedding is null`: se uma reindexação entrar no meio, o
  vetor velho não cai no texto novo. **Uma vetorização por vez** (a segunda chamada recebe 409),
  para não pagar os mesmos tokens duas vezes. Junto do vetor fica o **modelo** que o gerou
  (migração V3): a busca só usa vetor do modelo configurado, então trocar de modelo não mistura
  dois "espaços de sentido" sem aviso.
- **Reindexar continua apagando os vetores** (a primeira versão deste plano os preservava; o
  crítico mostrou que era escopo a mais e trazia risco). Custo aceito: cada reimportação gasta
  ~11 mil tokens da cota grátis e ~1,5 min. O catálogo quase não muda no laboratório.
- **Busca por sentido = distância de cosseno, exata, os 8 mais próximos** (`<=>`, sem índice,
  desenho §5). Junta o produto para trazer preço e estoque **atuais**.
- **O texto das regras do Claude é um arquivo** (`backend/src/main/resources/prompts/resposta.md`),
  versionado e legível pelo Henrique. Trechos **e pergunta** vão dentro de marcações, como dado
  (R5); um texto que contenha a marcação de fechamento não consegue "fugir" dela.
- **`ClaudeCli` e `ClaudeCliGerador` só existem no perfil `local`** (R3), e o perfil **não** vira
  padrão: liga por fora (`-Dspring-boot.run.profiles=local`, no roteiro e no `README.md`). Sem
  perfil o servidor não sobe por falta de gerador, em vez de subir usando a assinatura sem querer.
- **A avaliação chama o servidor que já está rodando** (`POST /api/perguntas`), de um teste com a
  marca `avaliacao` (desligado no `./mvnw test`, como o `externo`). Assim ela passa pelo mesmo
  limitador do chat e não sobe um segundo servidor. Roda as 15 + as 6 do Henrique (21 chamadas ao
  Claude, ~3–4 min) e grava `avaliacao/rodadas/AAAA-MM-DD-HHmm.json` e um resumo `.md` ao lado.
- **O `Corretor` só dá nota às 15.** As 6 do Henrique não ganham nota automática: a regra de
  armadilha erraria nelas (H02, H04 e H05 aceitam uma resposta certa; H01 quer uma pergunta de
  volta, e um "não encontrei" passaria). O resumo mostra a resposta e a `resposta_boa` lado a
  lado, e ele julga.
- **Uma rodada nesta fase.** As duas rodadas seguidas são o critério da F3 (desenho §2, item 3).
- **Dívida para a F3:** o desenho previa guardar o vetor das perguntas da avaliação (R8). Com uma
  rodada só não faz falta; com duas rodadas e o extrator, faz.

## Tarefas

Cada tarefa começa pelo teste, rodado e **visto falhando** antes do código (`synexa-tdd`).

| # | Tarefa | Toca auth, dinheiro ou dado pessoal? | Toca tela? | Pronto quando | Estado |
|---|---|---|---|---|---|
| T1 | `LimiteDaVoyage` (janela deslizante: chamadas + tokens, sincronizado) e `DivisorEmLotes` (lotes por tokens estimados), ligados ao `VoyageEmbedder`, que passa a devolver `usage.total_tokens` | chave de API (cota) | não | testes de unidade com relógio falso: a 4ª chamada em 62 s espera; um lote que estouraria os tokens espera; a nova tentativa depois do 429 também passa pelo limitador; 2 linhas de execução não furam o limite; texto maior que o lote vira erro claro | ✅ 31/10 |
| T2 | Migração V3 (`embedding_modelo`) + `Vetorizador` + `POST /api/vetorizar` (só os sem vetor, grava por lote, uma por vez); `/api/saude` mostra quantos têm vetor | não | não | teste de integração com `Embedder` falso: preenche todos, rodar de novo não chama o embedder, falha no 2º lote deixa o 1º gravado, texto trocado no meio não recebe o vetor velho, segunda vetorização ao mesmo tempo = 409 | ✅ 31/10 |
| T3 | Carregar de verdade: vetorizar os 220 trechos no banco local | cota da Voyage | não | `count(embedding) = 220`; lotes, tempo e tokens reais anotados em "Medições" | ✅ 31/10 |
| T4 | `BuscaPorSentido`: os 8 mais próximos por cosseno, só do modelo configurado, com preço e estoque atuais | preço (centavos) | não | teste de integração com ~10 vetores fixos (sem Voyage): ordem por distância certa, trecho sem vetor ou de outro modelo fica de fora, preço vem da coluna | ✅ 31/10 |
| T5 | `GeradorDeResposta` + `ClaudeCliGerador` (perfil `local`): regras em arquivo, pergunta e trechos como dado, esquema `{encontrado, resposta, citacoes[]}` | assinatura do Henrique | não | testes de unidade da montagem (marcação escapada no trecho e na pergunta, preço formatado de centavos, citação fora do intervalo descartada, `encontrado=false` sem fontes) + 1 teste externo com 3 trechos | ✅ 31/10 |
| T6 | `POST /api/perguntas`: pergunta → vetor (`query`) → busca → resposta; devolve resposta, fontes, os 8 trechos com a distância e o tempo de cada etapa | não | não | teste da rota com embedder e gerador falsos: formato, pergunta vazia ou longa demais = 400, `text/plain` = 415 (uma página qualquer não gasta a assinatura), Voyage/Claude fora = 503 com mensagem legível | ✅ 31/10 |
| T7 | `Corretor` (regras do desenho §8, só as 15) + teste `avaliacao` que chama o servidor | não | não | testes de unidade do corretor (número em formatos diferentes, `alguma`/`todas`, armadilha) **e** a rodada 1 gravada em `avaliacao/rodadas/` | ✅ 31/10 |
| T8 | Tela de chat (`docs/02b-contrato-ui.md`, linha Chat): pergunta, resposta com fontes numeradas, estados e a lista recolhível dos 8 trechos | não | **sim** | `npm run build` ok + cada ✗ da linha Chat virou ✓ com prova, conferido por mim no navegador (Playwright) antes da UAT do Henrique | ✅ 31/10 (falta a UAT do Henrique) |
| T9 | Explicação `docs/explicacoes/fase-2.md` no formato da fase 0, passada pelo `critico-do-ensino` | não | não | crítico sem BLOQUEIA | ✅ 31/10 |

Ordem: na ordem da tabela. A T3 vem cedo de propósito: confere a vetorização real antes de
construir a busca em cima dela.

## Previsão da rodada 1 (escrita antes de rodar)

| Pergunta | Previsão | Por quê |
|---|---|---|
| N01 caramanhola, N09 peso, políticas (N05–N08, N11…) | acerta | é exatamente o que busca por sentido faz bem |
| N02 "Tarumã 40" | pode errar | nome inventado não tem "sentido" para o vetor; é o caso da busca por palavra (F3) |
| N03 tênis < R$ 300 em estoque | erra ou acerta por sorte | o vetor não sabe de preço: os 8 trechos podem não trazer os dois tênis baratos em estoque |
| N04 Trilha 29 esgotada | acerta | o gerador recebe o estoque atual junto do trecho |
| N10 três raquetes | arriscado | precisa das 3 entre os 8; bola e rede de beach tennis competem pelo mesmo sentido |
| Armadilhas A01–A03 | acerta | depende das regras do gerador, não da busca |
| H01–H06 | o Henrique julga | esperado: H02 e H05 falham (pedem a tabela inteira); H01 tende a escolher um produto qualquer |

## Resultado da rodada 1 (31/10/2026, `avaliacao/rodadas/2026-10-31-0208.md`)

**12 de 12 normais e 3 de 3 armadilhas.** O critério do desenho (≥ 10 e 3 de 3) já foi atingido no
degrau 1, numa rodada só (a F3 pede duas seguidas).

| Pergunta | Previsão | Resultado | Por quê, olhando os trechos |
|---|---|---|---|
| N02 "Tarumã 40" | pode errar | ✓ | a mochila veio em 1º, mas com distância **0,50**, o 1º lugar mais distante das 15 (nas outras, 0,26 a 0,46): pouca folga |
| N03 tênis < R$ 300 em estoque | erra ou acerta por sorte | ✓ | o catálogo tem **exatamente 8 tênis de corrida** e a busca devolve 8: entraram todos, e o **Claude** filtrou preço e estoque |
| N10 três raquetes | arriscado | ✓ | as 3 vieram em 1º, 2º e 3º |
| N12 tapete mais barato em estoque | (sem previsão) | ✓ | os 4 tapetes de yoga vieram nos 4 primeiros; de novo o Claude comparou |
| Demais | acerta | ✓ | como previsto |

**Achado principal:** o degrau 1 passou porque **nenhuma categoria tem mais candidatos do que os 8
trechos**. O filtro de preço e estoque da F3 resolve o caso em que os candidatos certos não cabem
nos 8, e **as 15 perguntas não têm esse caso**. Do jeito que está, a F3 não teria como mostrar
ganho. Decisão do Henrique: (a) acrescentar perguntas com mais de 8 candidatos (ex.: "o que vocês
têm abaixo de R$ 50 em estoque?", que cruza categorias), escritas antes de construir a F3; ou (b)
aceitar que a F3 seja medida só pelas perguntas dele e pelas novas.

**Decidido (Henrique, 31/10): (a).** Escrevi 4 perguntas de filtro (`avaliacao/perguntas-de-filtro.json`,
F01–F04): cada uma com 24 ou 192 candidatos pelo sentido e 1 a 3 respostas certas. O `DadosTest`
confere nos dados que os candidatos passam de 8 e que as fontes são exatamente as que passam no
filtro. Rodadas contra o degrau 1 (`avaliacao/rodadas/2026-10-31-0405.md`): **0 de 4**, todas porque
os produtos certos não estavam entre os 8 trechos. É o vermelho que a F3 tem de virar.

**Achado 2, mais sério:** o degrau 1 não só deixa de achar; ele **afirma o falso com segurança**.
F03: "não encontrei nenhum produto por menos de R$ 20; o mais em conta custa R$ 24,90" (há 3);
F02: "os de corrida custam a partir de R$ 59,90" (a viseira custa R$ 44,90). O Claude vê 8 de 192
produtos e fala da loja inteira. Entra no desenho do "contornar" junto com a H02 (média).

**As 6 do Henrique:** respostas e "resposta boa" lado a lado no `.md` da rodada, para ele julgar.

## Medições da T7 e da T8 (31/10/2026)

- **Rodada:** 21 perguntas em ~8 min. O limitador esperou várias vezes (até 39 s) e a Voyage não
  devolveu **nenhum 429**. Cada resposta: 6 a 10 s quando a vez da Voyage estava livre, ~45 s quando
  esperou o limite.
- **Tela, respostas simuladas** (Playwright descartável): 23 de 23 conferências: vazio com
  exemplos, pensando com relógio e botão travado, clique duplo = 1 pedido, fontes com preço e
  estoque, ★ no trecho citado, "não encontrei" com rótulo próprio, 503 com a frase do servidor,
  pergunta preservada no erro, limite de 500, rede caída, servidor fora, sem vetor, celular
  (390 px) sem rolagem lateral.
- **Tela, servidor real:** "Qual a garantia do quadro da bicicleta?" → 5 anos, fonte certa, 8
  trechos, 6,2 s, console limpo.
- **Prova de isolamento (R1) refeita no fecho:** falhou com 3.057 tokens. Causa: com
  `--json-schema` o modelo às vezes responde em texto solto e o CLI pede de novo; o `usage` soma as
  duas passadas (sonda: `num_turns` 3 em 3 de 4 chamadas, ~3,06 mil; `num_turns` 2 → 1.435). Cada
  passada continua com ~1,45 mil tokens: **sem vazamento**. O teste passou a medir por passada
  (`RespostaClaude.passadasPeloModelo`). Explica também as respostas de 10 a 15 s.

## Definição de pronto da fase

- [x] `./mvnw test` verde: **82 testes** (38 de antes + 44), com o Docker ligado.
- [x] Testes externos verdes: os 4 (2 da F0 + 2 do gerador), depois do conserto da medição do R1.
- [x] 220 de 220 trechos com vetor no banco local; tempo e tokens reais anotados.
- [x] Rodada 1 gravada em `avaliacao/rodadas/`, comparada com a previsão (acima).
- [ ] As 6 do Henrique julgadas por ele (estão lado a lado no `.md` da rodada).
- [x] Tela conferida por mim no navegador. [ ] UAT do Henrique.
- [x] Explicação da fase escrita e passada pelo `critico-do-ensino`.

## Roteiro de UAT (Henrique, no navegador)

1. `docker compose up -d --wait` na raiz.
2. `cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local`; em outro terminal, `cd frontend && npm run dev`.
3. Abrir `http://localhost:5173`: o topo diz "220 de 220 trechos com vetor".
4. Perguntar "Preciso de alguma coisa para levar água presa na bicicleta" → fala de caramanhola e
   mostra a fonte numerada; a lista de trechos encontrados mostra as caramanholas no topo.
5. Perguntar "Vocês vendem patinete?" → "não encontrei", sem inventar produto.
6. Perguntar "Tem tênis de corrida abaixo de R$ 300 em estoque?" e abrir os trechos: os 8 são os
   8 tênis de corrida do catálogo. Acerta porque todos couberam, não porque a busca sabe de preço.
7. Perguntar "Qual o produto mais barato da loja em estoque?" e abrir os trechos: aqui os
   candidatos são 192 e só 8 chegam ao Claude. É o limite do degrau 1.
8. Perguntar o que quiser. Cada resposta leva de 6 a 15 s (o Claude pela linha de comando).

## Riscos

- **Estimativa de tokens abaixo do real** → 429 no meio da vetorização. Defesa: estimativa 25%
  acima do medido, número real anotado depois de cada chamada, nova tentativa pelo limitador, e
  o `Vetorizador` continua de onde parou.
- **Respostas lentas no chat (~10 s)** → a tela mostra que está pensando; é o custo aceito do
  D4. Se passar de 60 s, o tempo limite do `ClaudeCli` corta e a tela mostra o erro.
- **Pergunta no chat durante a vetorização** → o vetor da pergunta espera a cota na fila do
  limitador (até ~1 min). Aceito: vetorizar é raro; a tela continua mostrando "pensando".
- **Limitador zera quando o servidor reinicia** (a cota da Voyage não) → a primeira chamada pode
  levar 429; a nova tentativa pelo limitador cobre.
- **Rota que gasta cota disparada por outra página aberta** (R9) → `/api/perguntas` só aceita
  JSON (o navegador não manda JSON para outro site sem pedir licença antes, e o servidor não dá
  essa licença). `/api/vetorizar` não exige JSON, mas só pega trecho sem vetor: dispará-la de
  novo não gasta nada.
- **Avaliação gasta a assinatura** (21 chamadas) → roda só sob demanda, nunca no `./mvnw test`.
- **Mesmo agente gera dados, perguntas e ajusta a busca** → as 6 do Henrique ficam fora do
  ajuste; nesta fase **não há ajuste nenhum**: a rodada 1 é medida, não otimizada.
- **Clique duplo no "perguntar" ou no "vetorizar"** → botão desabilitado enquanto espera; o
  `Vetorizador` é seguro de rodar duas vezes (só pega os sem vetor).

## Decidido na abertura (Henrique, 31/10)

1. **Contrato de UI (E2.5): sim, curto.** `docs/02b-contrato-ui.md`, só a tela do chat e a
   matriz de estados. A T8 transforma cada ✗ de lá em ✓ com prova.
2. **A lista dos 8 trechos na tela já nesta fase: sim.** Simples e recolhível (chave, distância,
   preço/estoque), porque sem ela a UAT mostra só "acertou/errou", não o porquê. O painel de
   depuração completo continua na F4.

## Revisão do plano (`advogado-do-plano`, 31/10)

12 achados (1 BLOQUEIA, 7 AJUSTA, 4 NOTA), todos conferidos contra o código antes de aceitar.
- **BLOQUEIA — a forma da janela da Voyage não estava medida.** Resolvido medindo (tabela no
  topo): janela deslizante, 3 por minuto, barrada não conta.
- **Aplicados:** folga na estimativa e no lote; nova tentativa pelo limitador e limitador
  sincronizado; avaliação pelo servidor rodando; sem nota automática nas H; gravação por chave +
  texto e uma vetorização por vez; preservar vetor no reindexar **cortado** (escopo a mais) e
  modelo gravado junto do vetor; perfil `local` fora do padrão; tokens reais na interface;
  pergunta também como dado; dívida do cache registrada; `text/plain` = 415.
