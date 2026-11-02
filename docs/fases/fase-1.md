# Fase 1 — dados: o catálogo fictício no banco e as perguntas de teste escritas antes da busca

**Pré-condições:** Fase 0 fechada (30/10/2026).
**Fora desta fase:** embeddings dos trechos, busca, chat. Os trechos ficam gravados **sem vetor**;
a Fase 2 preenche o vetor e busca.

## Decisões de detalhe (dentro do desenho aprovado)

- **Chave estável por trecho.** A avaliação precisa dizer "a fonte certa era esta", e o `id` do
  banco muda a cada importação. A migração V2 acrescenta `documento.slug` e `trecho.chave`:
  `produto:<SKU>` ou `documento:<slug>#<seção>`.
- **Importação idempotente.** Importar de novo apaga e regrava tudo numa transação só: o banco é
  sempre um espelho de `dados/`. Rodar duas vezes dá o mesmo resultado.
- **O recorte fica nesta fase** (não na F2): é o que define o que a busca vai encontrar, e as
  perguntas de teste apontam para trechos. Faltando só o vetor, a F2 começa direto pela busca.
- **Os dados são arquivos legíveis:** produtos em JSON, uma categoria por arquivo; políticas e
  FAQ em Markdown, uma seção (`## `) por trecho. Dá para o Henrique abrir e entender sem o banco.

## Tarefas

| # | Tarefa | Toca auth, dinheiro ou dado pessoal? | Toca tela? | Pronto quando | Estado |
|---|---|---|---|---|---|
| T1 | Gancho de pre-commit com gitleaks (modelo do web-hub) | segredo | não | `core.hooksPath=.githooks` e um commit passa pelo gancho | ✅ 30/10 |
| T2 | Migração V2: `documento.slug`, `trecho.chave` | não | não | teste de esquema verde | ✅ 30/10 |
| T3 | `LeitorDeCatalogo`: lê `dados/`, valida (SKU único, preço ≥ 0, seção com título) | preço (centavos) | não | testes de unidade verdes | ✅ 30/10 |
| T4 | `Recortador`: produto → 1 trecho; documento → 1 trecho por seção | não | não | testes de unidade verdes | ✅ 30/10 |
| T5 | `Reindexador` + `POST /api/reindexar` | não | não | teste de integração: importar duas vezes dá as mesmas contagens | ✅ 30/10 |
| T6 | Os dados: ~190 produtos, 8 categorias, marcas inventadas, ~12% esgotados; 4 políticas + FAQ com um texto de injeção | preço | não | `DadosTest` verde (contagens, nenhuma marca real, esgotados, faixas de preço) | ✅ 30/10 |
| T7 | As 15 perguntas (`avaliacao/perguntas.json`) + o lugar das 3–5 do Henrique | não | não | `DadosTest` confere que toda fonte esperada existe; **Henrique aprova as 15** | ✅ 30/10 (aprovadas; ele escreveu 6) |

## Definição de pronto da fase

- [x] `./mvnw test` verde (38 testes).
- [x] Banco local carregado pelo `/api/reindexar` (contagens anotadas abaixo).
- [x] Henrique leu e aprovou as 15 perguntas; as 6 dele estão em `avaliacao/perguntas-do-henrique.json`.

**Fase fechada em 30/10/2026.**

## Medições (30/10/2026)

- `POST /api/reindexar` contra o banco do Docker: **192 produtos, 6 documentos, 220 trechos** (192
  de produto + 28 seções), em ~2 s. Todos os trechos ainda sem vetor, como planejado.
- 8 categorias com 24 produtos cada; 22 esgotados (11%).
- O servidor só escuta em `127.0.0.1` (conferido na porta 8080).
- Defeito achado pelo `SaudeTest`: num servidor web, o Spring converte o caminho relativo
  `../dados` como endereço do site e o servidor não sobe. A pasta fica como texto na configuração.

## Riscos

- Dados gerados pelo mesmo agente que escreve as perguntas e ajusta a busca: o teste fica fácil
  demais sem ninguém perceber. Defesa: as perguntas do Henrique, guardadas fora do ajuste, e
  perguntas com **sinônimo** (sem palavra em comum com o produto).
- Marca inventada que existe de verdade: o `DadosTest` confere uma lista de marcas reais do setor.

## Achado das perguntas do Henrique (30/10)

Cinco das seis perguntas dele caem fora do que a busca resolve: vaga (H01), conta ou comparação
sobre o catálogo inteiro (H02, H05) e dado que não existe (H03, H04). As 15 escritas por mim
tinham só 3 assim. É a defesa do risco acima funcionando. Para H02 e H05 a resposta certa vem de
uma consulta ao banco, não de busca: candidato a uma "ferramenta de consulta" depois da Fase 2,
decidido com o resultado da avaliação na mão (não entra na Fase 2 sem aprovação).

31/10: o Henrique aprovou a direção ("preparar o RAG para contornar essas situações e entregar o
resultado esperado"). O como ainda é desenho a apresentar.
