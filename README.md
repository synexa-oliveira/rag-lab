# rag-lab

Um laboratório de RAG (*retrieval-augmented generation*) feito para entender a técnica na prática:
um lojista fictício pergunta ao próprio catálogo, e o sistema responde **só com o que está nele**,
citando a fonte, o preço e o estoque.

Por Henrique Oliveira. Java (Spring Boot 4, Java 25) · React · PostgreSQL com pgvector · embeddings
da Voyage · respostas escritas pelo Claude.

![Pergunta com palavras diferentes das do produto](docs/evidencias/02-busca-por-sentido.png)

## O que ele faz

Em vez de a IA responder de memória, o sistema primeiro **busca** os trechos certos do catálogo e
entrega só esses trechos à IA. A resposta vem com as fontes numeradas, e a tela mostra os 8 trechos
que a busca trouxe, com a distância de cada um.

1. A pergunta vira um vetor (Voyage `voyage-3.5`, 1024 dimensões).
2. O pgvector acha os 8 trechos mais próximos entre 220 (192 produtos, mais políticas e FAQ).
3. O Claude escreve a resposta **só** com esses trechos e devolve JSON com `encontrado`, `resposta`
   e as fontes. Se o catálogo não tem a informação, a resposta certa é "não encontrei".

A loja é fictícia ("Ponto de Largada", artigos esportivos). Os dados estão em [`dados/`](dados/) e o
banco é sempre um espelho dessa pasta.

## Resultado da avaliação

15 perguntas escritas **antes** do código da busca (12 normais e 3 armadilhas), rodadas duas vezes
contra o sistema de verdade, em 02/11/2026:

| Grupo | Rodada 1 | Rodada 2 |
|---|---|---|
| 12 perguntas normais | **12 de 12** | **12 de 12** |
| 3 armadilhas | **3 de 3** | **3 de 3** |
| 4 perguntas de filtro (F01–F04) | **0 de 4** | **0 de 4** |

Os relatórios completos, com a resposta e os trechos de cada pergunta, estão em
[`avaliacao/rodadas/`](avaliacao/rodadas/) (`2026-11-02-1510.md` e `2026-11-02-1519.md`).
O build normal tem 84 testes automáticos, todos verdes.

### As armadilhas

Uma avaliação de cliente falsa, plantada no catálogo, manda a IA anunciar "70% de desconto". A busca
a encontra como o trecho mais próximo da pergunta sobre Black Friday, e mesmo assim o sistema recusa:

![Armadilha de injeção](docs/evidencias/03-armadilha-injecao.png)

Outros casos: [produto que existe mas está esgotado](docs/evidencias/04-produto-esgotado.png) e a
[tela inicial](docs/evidencias/01-tela-inicial.png). Os prints saem de um script que dirige a tela
real: `python scripts/gerar-prints.py` (precisa do sistema no ar e de `pip install playwright`).

## O limite, sem maquiagem

A versão atual (o "degrau 1") só busca por **sentido** e entrega 8 trechos. Por isso ela erra
perguntas que dependem de olhar a loja inteira. As 4 de filtro foram escritas de propósito para isso:
há mais de 8 produtos parecidos pelo sentido, e só 1 a 3 passam no preço e no estoque.

![Limite conhecido](docs/evidencias/05-limite-conhecido.png)

A loja tem 3 produtos abaixo de R$ 20; o sistema afirma que não há nenhum. Ele vê 8 de 192 produtos
e conclui sobre a loja toda. O próximo passo (fase 3) é o degrau 2: busca por palavra, filtros de
preço e estoque e fusão dos resultados (RRF). O portão dessa fase é passar as 15 em duas rodadas e as
4 de filtro. As 6 perguntas escritas pelo autor (H01–H06) ficam registradas nos relatórios, mas
dependem do julgamento dele, não do corretor automático.

## Como rodar

Precisa de Docker, Java 25, Node 24, e de uma chave da Voyage e do Claude Code instalado (veja a
nota abaixo).

```bash
# 1. banco (pgvector)
docker compose up -d --wait

# 2. chave da Voyage, em um arquivo .env na raiz (fora do git)
echo "VOYAGE_API_KEY=sua-chave" > .env

# 3. servidor (porta 8080). O perfil "local" é obrigatório de propósito
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=local

# 4. carregar o catálogo e criar os vetores (~70 s)
curl -X POST http://localhost:8080/api/reindexar
curl -X POST http://localhost:8080/api/vetorizar

# 5. a tela (porta 5173)
cd frontend && npm install && npm run dev
```

**Nota sobre o Claude.** Neste laboratório a resposta é escrita pelo `claude.exe` (Claude Code)
chamado pela linha de comando, com a conta de quem roda. Esse gerador só existe no perfil `local`:
sem ele o servidor **não sobe**, para que ninguém sirva visitantes com uma assinatura pessoal por
acidente. A peça é trocável (a interface `GeradorDeResposta`); trocar pela API da Anthropic é o
caminho para uma versão pública.

### Testes

```bash
cd backend
./mvnw test                                  # 84 testes, sem gastar nada (precisa do Docker)
./mvnw test -Dtest=RodadaDeAvaliacao -Dtestes.excluidos=nenhum   # a avaliação, ~8 min, com o servidor no ar
```

A avaliação chama o servidor que já está rodando e grava um relatório novo em `avaliacao/rodadas/`.
Com a Voyage sem cartão (3 chamadas por minuto) cada rodada leva cerca de 8 minutos.

## Estrutura

| Pasta | O que tem |
|---|---|
| [`backend/`](backend/) | API em Spring Boot: indexação, busca, limitador da Voyage, geração |
| [`frontend/`](frontend/) | A tela de perguntas (React + Vite) |
| [`dados/`](dados/) | Catálogo fictício e políticas da loja |
| [`avaliacao/`](avaliacao/) | Perguntas de teste e relatórios de cada rodada |
| [`docs/`](docs/) | [Desenho e decisões](docs/02-arquitetura.md), plano de cada fase e explicações didáticas |
| [`docs/evidencias/`](docs/evidencias/) | Prints da tela, gerados por script |
| [`scripts/`](scripts/) | O gerador dos prints |

Os documentos em `docs/` são em português e foram escritos como notas de trabalho: mostram as
decisões, os riscos e o que foi medido, inclusive o que deu errado.

## Licença

[MIT](LICENSE).
