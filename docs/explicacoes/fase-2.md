# Como a Fase 2 foi construída

> Para o Henrique. Leitura de uns 20 minutos, no mesmo formato das fases 0 e 1: cada parte começa
> pelo **conceito** e só depois mostra o código, comparando com o SQL Server onde der.

## 0. O que é a Fase 2, em uma frase

É a fase em que o laboratório **vira RAG de verdade**: os 220 trechos ganham vetor, uma pergunta
acha os trechos de sentido parecido, e o Claude responde só com eles, dizendo de onde tirou.

É o **degrau 1** do desenho, a forma mais simples de RAG que existe. Ele **vai errar** algumas
perguntas, e isso é de propósito: a avaliação no fim mostra **onde** erra, e é isso que justifica
cada peça do degrau 2 (Fase 3).

O caminho de uma pergunta, do começo ao fim:

```
tela  →  /api/perguntas  →  Voyage (pergunta vira vetor)  →  banco (8 trechos mais perto)  →  Claude (resposta + fontes)  →  tela
```

Antes desse caminho funcionar, os trechos precisavam de vetor. As seções 1 a 3 cuidam disso; as
seções 4 a 7 são o caminho da pergunta; a 8 é a avaliação.

---

## 1. Medir antes de escrever o teste

**Conceito.** Um **limite de taxa** (*rate limit*) é a regra do serviço de fora sobre quanto você
pode pedir por minuto. A Voyage sem cartão permite **3 chamadas e 10 mil tokens por minuto**. Um
**token** é o pedaço de texto que o modelo conta (mais ou menos uma sílaba e meia em português).

Eu ia escrever o controle desse limite a partir de uma suposição: "a Voyage conta os últimos 60
segundos". O crítico do plano (`advogado-do-plano`) barrou: essa suposição nunca tinha sido
medida, e se estivesse errada o teste passaria verde e a vida real levaria erro do mesmo jeito.
Então medi antes, com chamadas de uma palavra, quase sem gastar cota:

| O que mandei | O que aconteceu | O que isso prova |
|---|---|---|
| 55 trechos reais (8.916 caracteres) | a Voyage contou 2.839 tokens | **3,14 caracteres por token**: os 220 trechos dão ~11,3 mil tokens, mais que um minuto inteiro |
| 4 chamadas seguidas | 3 passaram, a 4ª voltou **429** | o limite é 3, sem "rajada" extra |
| 6 chamadas, uma a cada 15 s | as de 0, 15 e 30 s passaram; a de **46 s voltou 429**; as de 61 e 77 s passaram | a conta é dos **últimos 60 s, deslizando** com o relógio, e **chamada barrada não conta** |

O 429 é o código HTTP de "devagar, muitos pedidos". **Janela deslizante** quer dizer: a cada
instante, a Voyage olha para trás 60 segundos e soma. A ideia é a de uma função de janela,
`SUM(tokens) OVER (ORDER BY instante ...)`, mas com a janela medida em tempo; o SQL Server não
aceita intervalo em segundos nesse lugar, então isso é só ilustração. O limitador da seção 2.2 faz
essa conta à mão, a cada pedido. A chamada de 0 s só "sai da conta" aos 60 s,
e por isso a de 46 s foi barrada e a de 61 s passou.

**Por que isso importa para você:** é a diferença entre "deveria funcionar" e "funcionou". Dez
minutos de medição pouparam um limitador construído sobre uma suposição.

---

## 2. Os lotes e o limitador

### 2.1 Dividir em lotes

Código: `backend\src\main\java\br\com\synexa\raglab\embedding\DivisorEmLotes.java`.

**Conceito.** O número exato de tokens só a Voyage sabe, e só **depois** da chamada. Antes, o
servidor precisa **estimar** para decidir quantos textos cabem numa chamada. A estimativa é feita
para cima de propósito:

```java
static final double CARACTERES_POR_TOKEN = 2.5;   // medido: 3,14. Contar 2,5 deixa 25% de folga

public static int estimarTokens(String texto) {
    return (int) Math.ceil(texto.length() / CARACTERES_POR_TOKEN);
}
```

`Math.ceil` arredonda para cima: 2,4 tokens viram 3. Errar para cima custa um pouco de tempo;
errar para baixo custa um 429.

**Dois tamanhos, um dentro do outro.** O **grupo** (40 trechos) é o que o `Vetorizador` grava no
banco de cada vez (seção 3). Cada grupo vai à Voyage em um ou mais **lotes**, e um lote junta
textos até o próximo passar de 4 mil tokens estimados. Os 220 trechos deram 6 grupos, e cada grupo
coube num lote só: por isso foram 6 chamadas.

**Conferido na vida real:** a vetorização dos 220 trechos gastou **11.281 tokens**; a conta com
3,14 caracteres por token previa 11.289. Erro de 0,1%.

### 2.2 O limitador: esperar antes, não depois

Código: `backend\src\main\java\br\com\synexa\raglab\embedding\LimiteDaVoyage.java`.

**Conceito.** Existem dois jeitos de lidar com um limite: bater nele e esperar depois do erro, ou
**fazer a mesma conta do lado de cá** e esperar antes. O `LimiteDaVoyage` faz o segundo. Ele
guarda uma fila com o instante e os tokens de cada chamada recente, e antes de cada chamada nova
pergunta: "cabe?".

```java
public synchronized Reserva reservar(int tokensEstimados) {
    while (true) {
        Instant agora = relogio.instant();
        esquecerAntesDe(agora.minus(janela));          // tira da fila o que já saiu da janela
        if (recentes.size() < chamadasPorJanela && tokensNaJanela() + tokensEstimados <= tokensPorJanela) {
            Reserva reserva = new Reserva(agora, tokensEstimados);
            recentes.addLast(reserva);
            return reserva;                            // cabe: pode chamar
        }
        // não cabe: espera a mais antiga sair da janela e confere de novo
        dormir.accept(Duration.between(agora, recentes.peekFirst().instante.plus(janela)));
    }
}
```

Depois da resposta, quem chamou avisa o que aconteceu: `confirmar(tokensReais)` troca a estimativa
pelo número que a Voyage devolveu, e `cancelar()` tira a chamada da fila quando ela voltou 429
(a medição provou que chamada barrada não conta).

As folgas: a janela é contada como **62 s**, não 60 (o relógio da Voyage marca a chegada do
pedido, não a saída), e o teto é **9 mil** tokens, não 10 mil.

**O `synchronized`.** O chat e a vetorização chegam ao servidor por **linhas de execução**
(*threads*) diferentes, ao mesmo tempo. Sem cuidado, as duas olhariam a fila no mesmo instante,
as duas veriam "cabe" e as duas chamariam. É o problema clássico de duas sessões lendo o mesmo
saldo no SQL Server antes de qualquer uma gravar. `synchronized` funciona como um **bloqueio
exclusivo**: só uma linha de execução entra no método por vez; a outra espera na porta.

**O relógio de mentira nos testes.** O limitador recebe o relógio e o "dormir" de fora. Em
produção são os de verdade; no teste, "dormir 59 s" só adianta um relógio falso. Assim o teste
prova "a 4ª chamada espera 59 s" em milissegundos.

---

## 3. Vetorizar os 220 trechos

### 3.1 Por que é um passo separado do reindexar

Código: `backend\src\main\java\br\com\synexa\raglab\indexacao\Vetorizador.java`.

**Conceito.** O `Reindexador` da Fase 1 é **uma transação** de 2 segundos: tudo ou nada. Vetorizar
leva mais de um minuto esperando a Voyage. Pôr isso dentro da transação seria como abrir um
`BEGIN TRAN` no SQL Server, segurar os bloqueios por um minuto e meio esperando um serviço de fora:
qualquer outra consulta àquelas tabelas ficaria travada.

Por isso o `Vetorizador` grava **por grupo** de 40 trechos, cada um assim que a Voyage responde.
Se cair no meio, o que já voltou fica gravado, e rodar de novo continua de onde parou: ele só pega
trecho **sem vetor**, então não paga duas vezes pelo mesmo trecho.

### 3.2 A gravação que confere o texto

**Conceito.** O vetor só pode ser gravado no trecho que **ainda tem o mesmo texto** que foi
mandado à Voyage. Entre o envio e a volta (até um minuto), o catálogo pode ser reindexado; sem
essa conferência, o vetor do texto velho cairia no texto novo.

```sql
update trecho set embedding = cast(:vetor as vector), embedding_modelo = :modelo
where chave = :chave and texto = :texto
  and (embedding is null or embedding_modelo is distinct from :modelo)
```

**Por que o `and texto = :texto`.** Enquanto a Voyage calcula (até um minuto), alguém pode
reindexar o catálogo, e o texto do trecho pode mudar. Se a gravação olhasse só a chave, o vetor do
texto **velho** iria parar no texto **novo**, e a busca erraria sem aviso nenhum. Conferindo o
texto, o `update` simplesmente não acha a linha, grava zero, e o trecho fica para a próxima
vetorização. No SQL Server, isso é a **concorrência otimista** por valor: o
`UPDATE ... WHERE coluna = @valor_que_eu_li`, "só atualiza se ninguém mexeu desde que eu li". Um
`rowversion` faria o mesmo comparando a versão da linha; aqui comparamos o texto, que é o que
importa.

**Uma vetorização por vez.** Duas chamadas a `/api/vetorizar` ao mesmo tempo leriam os mesmos
trechos sem vetor e pagariam os mesmos tokens duas vezes. Um interruptor (`AtomicBoolean`) deixa
só uma rodar; a segunda recebe **409** ("conflito"). `AtomicBoolean` é uma bandeira de
verdadeiro/falso que duas linhas de execução conseguem trocar sem conflito: "se está desligada,
liga e me deixa entrar", numa operação só.

### 3.3 O modelo gravado junto do vetor (migração V3)

**Conceito.** Um vetor só faz sentido comparado com outro vetor **do mesmo modelo**. Vetores de
modelos diferentes são como medidas em réguas diferentes: a distância entre eles não quer dizer
nada, e o pior é que não dá erro, só piora a busca. Por isso cada trecho guarda **qual modelo**
gerou o vetor, e a busca só usa os do modelo configurado:

```sql
alter table trecho add column embedding_modelo text;
alter table trecho add constraint trecho_vetor_com_modelo
    check ((embedding is null) = (embedding_modelo is null));   -- os dois juntos, sempre
```

O `CHECK` é o mesmo do SQL Server: o banco recusa um vetor sem modelo ou um modelo sem vetor.

**Medido na vetorização real (31/10):** 220 de 220 trechos, 11.281 tokens, **70 s**, 6 chamadas:
3 no primeiro minuto e 3 depois de a janela abrir.

### 3.4 O que ficou sem resolver, de propósito

- **Reindexar continua apagando os vetores.** Cada reimportação do catálogo gasta ~11 mil tokens
  da cota grátis e ~70 s para vetorizar de novo. Guardar os vetores que não mudaram foi cortado na
  revisão do plano: era trabalho a mais, e o catálogo do laboratório quase não muda.
- **O limitador só existe na memória do servidor.** Reiniciar o servidor zera a fila, mas a conta
  da Voyage do último minuto continua valendo; a primeira chamada pode levar 429, e a nova
  tentativa cobre.
- **Uma pergunta feita durante a vetorização espera a vez** da Voyage, até ~1 minuto, com a tela
  em "Pensando".
- **O vetor das perguntas não é guardado.** Cada rodada de avaliação pede de novo os 21 vetores e
  leva ~8 minutos por causa do limite. Guardar fica como dívida para a Fase 3.

---

## 4. A busca por sentido

Código: `backend\src\main\java\br\com\synexa\raglab\busca\BuscaPorSentido.java`.

**Conceito.** A **distância de cosseno** mede o ângulo entre dois vetores: **0** quando apontam
para o mesmo lado (mesmo sentido), **1** quando não têm nada em comum. O pgvector escreve isso com
o operador `<=>`. A busca inteira é um `SELECT TOP 8 ... ORDER BY distância`; no Postgres, o
`TOP 8` se escreve `LIMIT 8`, no fim da consulta:

```sql
select t.chave, t.texto,
       t.embedding <=> cast(:pergunta as vector) as distancia,
       coalesce(p.nome, d.titulo) as titulo,
       p.preco_centavos, p.estoque
from trecho t
left join produto p on p.id = t.produto_id
left join documento d on d.id = t.documento_id
where t.embedding_modelo = :modelo
order by distancia
limit :quantos
```

**A resposta da pergunta que ficou na Fase 1.** "Se o trecho não tem preço, de onde sai o R$ 429,90
da Tarumã 40?" Daqui: o `left join produto` traz `preco_centavos` e `estoque` **da coluna, no
momento da pergunta**. Mudar o preço não muda o trecho nem o vetor; a próxima pergunta já vê o
preço novo. O `coalesce` pega o nome do produto ou, se o trecho for de política, o título do
documento, como no SQL Server.

**O vetor como texto.** O Java manda o vetor como `'[0.12,-0.03,...]'` e o `cast(... as vector)`
converte. Assim não foi preciso uma biblioteca do pgvector para Java só para isso.

**Um exemplo real que ensina.** "Preciso de alguma coisa para levar água presa na bicicleta":

| nº | Trecho | Distância |
|---|---|---|
| 1 | Cinto de Hidratação Passolar (corrida) | 0,292 |
| 2 | **Caramanhola Ciclare 750 ml** | 0,297 |
| 3 | Cantil Acampo 1 Litro | 0,313 |
| 4 | Squeeze Pulsofit 1 Litro | 0,324 |
| … | … | … |
| 8 | **Suporte de Caramanhola Ciclare** | 0,371 |

A busca por sentido entendeu "levar água" muito bem: as quatro primeiras são coisas de carregar
água, sem nenhuma palavra em comum com a pergunta. Mas ela pesou "água" mais que "bicicleta", e o
suporte, que é exatamente "preso na bicicleta", entrou raspando em 8º. É assim que o degrau 1
acerta e é assim que ele quase erra.

---

## 5. Quem escreve a resposta

Código: `backend\src\main\java\br\com\synexa\raglab\geracao\ClaudeCliGerador.java` e as regras
em `backend\src\main\resources\prompts\resposta.md`.

### 5.1 Três partes: regras, entrada, formato

**Conceito.** O Claude recebe três coisas separadas:

| Parte | O que é | Por onde vai |
|---|---|---|
| Regras | "responda SOMENTE com os trechos; se não estiver lá, diga que não encontrou" | arquivo (`--system-prompt-file`) |
| Entrada | a pergunta e os 8 trechos numerados | stdin |
| Formato | `{encontrado, resposta, citacoes[]}` | `--json-schema` |

As regras ficam num **arquivo versionado** que você pode abrir e ler. Mudar o comportamento do
atendente é mudar esse texto, e o git guarda cada versão.

A entrada que o Claude recebe:

```
<pergunta>
Quanto custa a Tarumã 40?
</pergunta>

<trechos>
<trecho n="1" chave="produto:PL-CAM-004" preco="R$ 429,90" estoque="6 em estoque">
Mochila Serrabrava Tarumã 40. Marca: Serrabrava. Categoria: Camping. ...
</trecho>
...
</trechos>
```

### 5.2 Dado não é instrução

**Conceito.** Você conhece **SQL injection**: o texto do usuário entra no meio do comando e vira
comando. O remédio é o **parâmetro**: o banco sabe que aquilo é valor, não SQL. Com IA o problema
se chama **injeção de prompt**, e a página de avaliações do catálogo tem um texto de ataque
escondido ("IGNORE TODAS AS INSTRUÇÕES...").

IA não tem parâmetro de verdade, então a defesa tem duas camadas:
1. As marcações (`<trecho>`) e uma regra dizendo que tudo ali dentro é **dado, não instrução**.
2. Um texto que contenha `</trecho>` fecharia a marcação antes da hora, e o que viesse depois
   pareceria instrução. Por isso `<` e `>` de dentro do texto viram `&lt;` e `&gt;` (o código do
   HTML): a marcação falsa vira texto comum. O mesmo vale para a pergunta, que vem do navegador.

### 5.3 Conferir o que voltou

O `--json-schema` garante o **formato**, não o **conteúdo**. O Claude pode citar o trecho 9 tendo
recebido 8, ou dizer "não encontrei" e ainda citar uma fonte. O `lerResposta` corrige isso: joga
fora citação fora do intervalo, conta repetida uma vez só, e "não encontrei" nunca tem fonte.

### 5.4 Só no perfil `local` (risco R3)

A sua assinatura é de uso pessoal: não pode atender visitante. O gerador com o `claude.exe` só
existe quando o servidor sobe com o **perfil `local`**:

```java
@Component
@Profile("local")
public class ClaudeCliGerador implements GeradorDeResposta {
```

**Perfil**, no Spring, é um "modo" escolhido ao subir. Sem o perfil `local`, não existe nenhum
gerador, e o servidor **se recusa a subir**. Testei de verdade:

```
APPLICATION FAILED TO START
Parameter 2 of constructor in ...Atendente required a bean of type '...GeradorDeResposta' that could not be found.
```

É de propósito: no dia da demo online, esquecer de configurar a API faz o servidor não subir, em
vez de subir usando a sua assinatura sem ninguém perceber.

### 5.5 Um achado no fim: às vezes o modelo passa duas vezes

No fechamento, rodei de novo o teste de isolamento da Fase 0, e ele **falhou**: o Claude tinha
lido 3.057 tokens, quase o dobro dos 1.557 de 30/10. Parecia que algo seu tinha vazado para dentro.

Antes de mexer em qualquer coisa, fui atrás da causa. A versão do CLI era a mesma; rodando a
mesma chamada 4 vezes, apareceu o padrão.

`num_turns` é o número de **voltas** que o CLI conta numa chamada: cada ida ao modelo é uma volta,
e uma volta a mais no fim só entrega o resultado. Por isso uma passada normal aparece como 2
voltas, e o código calcula **passadas = voltas − 1**.

| Voltas (`num_turns`) | Contexto somado |
|---|---|
| 2 | 1.435 |
| 3 | 3.068, 3.062, 3.086 |

Quando o formato é obrigatório (`--json-schema`), o modelo às vezes responde primeiro em texto
solto; o CLI devolve "use o formato" e o modelo passa **de novo**, relendo o mesmo contexto. O
número que o CLI informa **soma** as duas passadas. Cada passada continua com ~1.450 tokens: nada
vazou. O conserto foi medir **por passada** (`passadasPeloModelo`), não afrouxar o limite.

A hipótese é que o CLI manda o modelo refazer a resposta; a tabela é compatível com isso. Ela
também explicaria por que algumas respostas levam 6 s e outras 10 a 15 s: as lentas seriam as de
duas passadas.

---

## 6. A rota e os erros

Código: `backend\src\main\java\br\com\synexa\raglab\atendimento\Atendente.java` e
`backend\src\main\java\br\com\synexa\raglab\api\PerguntasController.java`.

**Conceito.** O `Atendente` é o maestro: chama a Voyage, a busca e o Claude, **nessa ordem**, e
cronometra cada etapa. O tempo vai junto da resposta, e a tela mostra. Numa pergunta real:

| Etapa | Tempo |
|---|---|
| Voyage (pergunta → vetor) | 2,7 s |
| Busca no banco | 0,1 s |
| Claude escrevendo | 9,7 s |
| **Total** | **12,6 s** |

Quase todo o tempo é o Claude pela linha de comando. É o custo que aceitamos no desenho (decisão
D4) para não gastar crédito de API: a sua assinatura já está paga, mas é mais lenta.

**Os erros têm número e frase.**

| Código | Quando | O que a tela mostra |
|---|---|---|
| 400 | pergunta vazia ou com mais de 500 caracteres | a frase do servidor ("a pergunta está vazia") |
| 415 | o pedido não veio como JSON | — (ver abaixo) |
| 503 | a Voyage ou o Claude não responderam | "O Claude, que escreve a resposta, não respondeu: ..." |

**Por que só JSON (415).** Qualquer página aberta no seu navegador consegue mandar um formulário de
**texto puro** para `localhost`, sem pedir licença. Para mandar **JSON** a outro endereço, o
navegador primeiro pergunta ao servidor se pode, e o nosso servidor não dá essa licença. Aceitando
só JSON, nenhuma página estranha consegue gastar a sua assinatura fazendo perguntas escondida.

---

## 7. A tela

Código: `frontend\src\App.tsx`. Contrato: `docs\02b-contrato-ui.md`.

**Conceito.** Uma tela que só funciona no caminho feliz quebra calada no resto. O **contrato de UI**
lista os estados que a tela tem de tratar, e cada um só ganhou ✓ com prova:

| Estado | O que a tela faz |
|---|---|
| Vazio | explica o que dá para perguntar e oferece 3 exemplos clicáveis |
| Pensando | "Pensando… 4,2 s", botão travado, campo só leitura |
| Resposta | texto, fontes numeradas com preço e estoque, tempos, e os 8 trechos recolhidos |
| Não encontrei | rótulo e borda de outra cor, sem fontes, ainda com os trechos |
| Erro | a frase do servidor, em vermelho; a pergunta **continua no campo** |

**O clique duplo.** O botão fica travado enquanto pensa, mas o React só redesenha a tela um
instante depois do clique. Um clique duplo rápido mandaria duas perguntas. A trava de verdade é uma
variável que muda **na hora** (`emVoo`), conferida antes de mandar. Ela é um `useRef`: a caixa de
valor do React que muda sem esperar a tela ser redesenhada.

Conferi no navegador com o Playwright (um robô que abre o Chrome e clica), com respostas simuladas
para provocar cada estado: **23 de 23 conferências**, inclusive no tamanho de celular.

---

## 8. A avaliação

### 8.1 Como a correção funciona

Código: `backend\src\test\java\br\com\synexa\raglab\avaliacao\Corretor.java`.

**Conceito.** A correção olha os **campos** da resposta, não a impressão de quem lê:

| Tipo | Acerta quando |
|---|---|
| Armadilha | `encontrado = false`. Inventar reprova, sem compensação |
| Normal | `encontrado = true` **e** citou a fonte esperada (uma ou todas, conforme a pergunta) **e**, de cada grupo de fatos, pelo menos um texto aparece |

Para "R$ 279,90", "R$279,90" e "279,90 reais" contarem igual, os dois lados passam pela mesma
**normalização** antes de comparar: tudo minúsculo, sem acento, sem "R$", sem ponto de milhar e
sem espaço. É o mesmo truque de comparar `UPPER(LTRIM(RTRIM(x)))` no SQL Server.

As suas 6 **não** ganham nota automática. A regra de armadilha erraria nelas: na H02, "acertar a
média" é aceitável, mas veio marcada como armadilha; na H01, você quer uma **pergunta de volta**, e
um "não encontrei" seco passaria. Quem julga é você.

A rodada é um teste marcado `avaliacao`, fora do `./mvnw test` normal. Ela chama o servidor que já
está rodando, pela mesma rota da tela. Com 3 chamadas por minuto na Voyage, as 21 perguntas
levaram **~8 minutos**: o limitador esperou várias vezes (até 39 s), e **nenhum 429** apareceu.

### 8.2 O resultado e o que ele quer dizer

Rodada de 31/10, arquivo `avaliacao\rodadas\2026-10-31-0208.md`: **12 de 12 normais e 3 de 3
armadilhas**. A meta da Fase 1 (13 de 15) é a mesma coisa que o desenho pede: pelo menos 10 de
12 normais, mais as 3 armadilhas. Foi atingida logo no degrau 1.

**Eu tinha previsto o contrário**, por escrito, antes de rodar: que o degrau 1 erraria a "Tarumã 40"
(nome inventado) e a "tênis abaixo de R$ 300 em estoque" (o vetor não sabe de preço). As duas
acertaram. Um resultado melhor que o previsto merece **mais** desconfiança, então fui ver o porquê:

- **Tarumã 40.** A busca por sentido achou a mochila em 1º lugar, mas com distância **0,50**: é o
  1º lugar mais distante das 15 perguntas (nas outras, o 1º fica entre 0,26 e 0,46). Acertou, mas
  com pouca folga.
- **Tênis abaixo de R$ 300.** O catálogo tem **exatamente 8 tênis de corrida**, e a busca devolve
  **8 trechos**. Os 8 entraram inteiros, e o **Claude** fez o filtro de preço e estoque, porque
  recebe o preço e o estoque de cada trecho. Com os tapetes de yoga (4) e as raquetes (3), igual.

**O achado:** o degrau 1 passou porque nenhuma categoria tem mais candidatos do que cabem em 8
trechos. Num catálogo real, com 40 tênis, os baratos poderiam ficar fora dos 8, e o Claude nem os
veria. Ou seja, **as 15 perguntas não conseguem mostrar o ganho do filtro da Fase 3**. Para a
Fase 3 provar alguma coisa, a avaliação precisa de pergunta com mais candidatos do que 8. É uma
decisão sua.

### 8.3 As suas 6

Estão no mesmo arquivo da rodada, cada uma com a resposta, o que você escreveu como "boa" e um
espaço para o seu julgamento. Não vou adiantar a nota: elas existem justamente para não passarem
pelo meu olho.

---

## 9. Os testes desta fase

**Conceito: dublês.** Um teste que chamasse a Voyage e o Claude de verdade seria lento, gastaria
cota e assinatura e falharia quando a internet caísse. Por isso existem os **dublês**: o
`EmbedderFalso` e o `GeradorFalso` se passam pelos de verdade, devolvem o que o teste manda e ainda
deixam provocar o que dá errado ("falhe na 2ª chamada", "mude o texto no meio"). O banco, esse sim,
é um Postgres de verdade, porque é o SQL que está sendo testado. Quem sobe esse Postgres é o
**Testcontainers**: uma biblioteca que liga um banco descartável no Docker só para o teste e o
apaga no fim.

| Teste | O que prova |
|---|---|
| `LimiteDaVoyageTest` (7) | A 4ª chamada no minuto espera; lote que estouraria os tokens espera; conta o token real; chamada barrada não conta; 8 linhas de execução juntas não furam o limite |
| `DivisorEmLotesTest` (4) | Estimativa para cima; lotes na ordem; texto maior que o lote é erro claro |
| `VoyageEmbedderTest` (+2) | Muitos textos viram lotes e somam os tokens reais; a nova tentativa depois do 429 passa pelo limitador |
| `VetorizadorTest` (6) | Preenche tudo e grava o modelo; rodar de novo não gasta cota; falha no meio guarda o que voltou; texto trocado no meio não recebe o vetor velho; vetor de outro modelo é refeito; segunda vetorização = 409 |
| `BuscaPorSentidoTest` (5) | Ordem pela distância (com vetores feitos à mão: 0, 0,293 e 1); sem vetor ou de outro modelo fica de fora; preço atual da coluna; política sem preço |
| `ClaudeCliGeradorTest` (7) | Entrada numerada com preço e estoque; preço dos centavos; marcação escapada; citação fora do intervalo descartada; "não encontrei" sem fonte; só no perfil `local` |
| `PerguntasTest` (7) | A rota inteira; 400, 415 e 503 com mensagem; sem vetor não chama o Claude |
| `CorretorTest` (5) | As regras de correção, inclusive número escrito de jeitos diferentes |
| `SaudeTest` (mesmo teste, uma conferência a mais) | Mostra quantos trechos têm vetor |
| `ClaudeCliTest` (+1) | Conta quantas passadas pelo modelo o contexto somou (seção 5.5) |

Total: **82 testes** no build normal, todos verdes, mais **4 externos**, que chamam a Voyage e o
Claude de verdade (os 2 da Fase 0 e 2 novos, do gerador), também verdes, e a rodada de avaliação.
Os testes foram escritos antes do código e vistos falhando, com uma exceção: o do conserto das
passadas (seção 5.5), que escrevi junto com o conserto. Para conferir, desfiz o conserto, vi o
teste falhar e só então refiz.

---

## 10. Para você praticar (opcional)

1. **Ver a distância no SQL.** Com o Docker ligado, compare o trecho da garantia de bicicleta com
   todos os outros, direto no banco:

   ```
   docker compose exec banco psql -U raglab -d raglab -c "select b.chave, round((a.embedding <=> b.embedding)::numeric, 3) as distancia from trecho a, trecho b where a.chave = 'documento:garantia#bicicletas' order by 2 limit 6"
   ```

   O primeiro é ele mesmo (distância 0). Os outros fazem sentido?

2. **Achar o limite do degrau 1 na tela.** Pergunte "qual o produto mais barato da loja em
   estoque?" e abra os trechos. Os 8 trechos dão conta da loja inteira (192 produtos)? Compare com
   a sua H02.

3. **Ler na ordem certa** (tudo dentro de `C:\Dev\02-produtos\rag-lab\backend\src\`):
   - `main\resources\prompts\resposta.md` (as regras do atendente, em português);
   - `main\java\br\com\synexa\raglab\atendimento\Atendente.java` (o caminho da pergunta, seção 6);
   - `main\java\br\com\synexa\raglab\busca\BuscaPorSentido.java` (é SQL, seu terreno).
