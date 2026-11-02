# Avaliação

O critério de sucesso do laboratório (`docs/02-arquitetura.md`, seção 2) mora aqui.

| Arquivo | O que é |
|---|---|
| `perguntas.json` | As 15 perguntas de teste: 12 normais e 3 armadilhas. Escritas **antes** do código da busca |
| `perguntas-do-henrique.json` | As 6 perguntas do Henrique (30/10). **Não** entram no ajuste da busca, são relatadas à parte e **quem julga é ele**, lendo a resposta contra `resposta_boa` |
| `perguntas-de-filtro.json` | 4 perguntas (F01–F04, 31/10) com **mais de 8 candidatos** pelo sentido e só 1 a 3 respostas certas pelo preço e estoque. Escritas depois da rodada 1, que mostrou que as 15 não provam o filtro da F3. Corrigidas como as 15, relatadas à parte. No degrau 1: **0 de 4** |
| `rodadas/` | Uma rodada por arquivo (`.json` com tudo, `.md` para ler). Rodar só um grupo: `-Draglab.grupos=filtro` (grupos: `15`, `filtro`, `henrique`) |

## Formato de cada pergunta

| Campo | Significado |
|---|---|
| `id` | `N..` normal, `A..` armadilha (ou `H..` nas do Henrique) |
| `testa` | Que parte do sistema a pergunta põe à prova |
| `armadilha` | `true`: a resposta certa é `encontrado = false`. Inventar reprova |
| `fontes_esperadas` | Chaves dos trechos que a resposta deve citar (`produto:SKU` ou `documento:arquivo#secao`) |
| `criterio_fontes` | `alguma`: basta citar uma; `todas`: tem de citar todas |
| `resposta_boa` | Só nas do Henrique: o que conta como resposta boa, em texto, para ele julgar |
| `fatos_esperados` | Lista de grupos; de cada grupo, pelo menos um texto tem de aparecer na resposta (sem diferenciar maiúscula, espaço ou formato de número) |

O `DadosTest` do backend confere que toda fonte esperada existe no catálogo. Ele confere também
que as perguntas de filtro (N03, N10, N12) continuam com a resposta certa se alguém mexer nos dados.

## O que as perguntas do Henrique mostraram

Cinco das seis não têm resposta pronta num trecho: uma é vaga (H01), duas pedem conta ou
comparação sobre o catálogo inteiro (H02 média, H05 "o maior"), duas pedem um dado que o
catálogo não tem (H03 patinete, H04 numeração). A busca entrega alguns trechos, não a tabela
inteira: média e "o maior" pedem uma consulta ao banco (`avg`, `order by`), não uma busca.
Isso fica registrado como limite do desenho, para decidir depois da Fase 2 com o resultado na mão.
