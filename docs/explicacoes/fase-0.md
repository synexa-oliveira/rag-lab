# Como a Fase 0 foi construída

> Para o Henrique. Leitura de uns 15 minutos. Cada parte começa pelo **conceito** e só depois
> mostra o código. Onde der, comparo com o SQL Server, que é o seu ponto mais forte.

## 0. O que é a Fase 0, em uma frase

É o **chão**: as peças existem, sobem e conversam entre si, mas ainda não fazem RAG. Lembrando o
que é RAG: em vez de a IA responder de memória, o sistema primeiro **busca** os trechos certos do
catálogo e entrega esses trechos à IA, que responde **só com base neles**.

Para isso precisamos de cinco peças. A Fase 0 construiu e testou cada uma:

| Peça | O que vai fazer quando o RAG estiver pronto | Com o que foi feita |
|---|---|---|
| Banco | Guardar produtos, políticas e os "trechos" que a busca encontra | PostgreSQL + pgvector, no Docker |
| Servidor | Receber a pergunta, buscar, chamar a IA e devolver a resposta | Java 25 + Spring Boot |
| Tela | Campo de pergunta e resposta com as fontes | React |
| Quem responde | Escrever a resposta a partir dos trechos | Claude, pela sua assinatura |
| Quem vetoriza | Transformar texto em números para a busca por sentido | Voyage |

A ordem abaixo segue o caminho do dado: banco → servidor → serviços de fora → tela.

---

## 1. O banco

### 1.1 Docker: um banco descartável

**Conceito.** Docker roda um programa dentro de uma "caixa" (um **container**) com tudo de que
ele precisa, sem instalar nada no Windows. Compare com instalar uma instância do SQL Server: aqui
a "instalação" é uma linha de configuração, e se der errado você apaga a caixa e sobe outra.

O arquivo `compose.yaml` descreve essa caixa:

```yaml
services:
  banco:
    image: pgvector/pgvector:0.8.7-pg17     # Postgres 17 com a extensão pgvector já dentro
    ports:
      - "127.0.0.1:5433:5432"              # só este computador alcança o banco
    volumes:
      - dados-banco:/var/lib/postgresql/data   # os dados sobrevivem se a caixa for recriada
```

**O que cada linha faz.** `image` é a "foto" do programa pronto, com a versão **fixada**
(`0.8.7`): ninguém troca a versão por baixo de você. `ports` liga a porta 5433 do seu computador à
5432 de dentro da caixa. Escolhi a 5433 para não brigar com outro Postgres. O `127.0.0.1` é
segurança: só a sua máquina enxerga o banco, ninguém na rede. O `volume` guarda os dados fora da
caixa.

### 1.2 pgvector: o banco aprende a guardar "sentido"

**Conceito.** Um **embedding** (ou vetor) é uma lista de números que representa o *sentido* de
um texto. Textos de sentido parecido ganham listas parecidas. O **pgvector** é uma extensão do
Postgres que cria um tipo de coluna para guardar essas listas, o `vector(1024)` (1024 números), e
um operador que mede a distância entre duas delas.

No SQL Server, a comparação mais próxima é o tipo `geography`: um tipo de coluna a mais, com um
método que mede distância (`STDistance`). Aqui o tipo é `vector`, e o operador mede a distância
entre dois vetores: quanto menor, mais parecido o sentido. Ligar a extensão é uma linha:
`create extension vector;`. (A busca por **palavra**, que é o que o Full-Text Search faz, é outra
coisa e aparece logo abaixo, na coluna `tsv`.)

### 1.3 A migração: o esquema versionado

**Conceito.** Uma **migração** é um script SQL numerado (`V1__esquema.sql`, depois `V2__...`)
que uma ferramenta (o **Flyway**) aplica sozinha quando o servidor sobe, **uma vez só**. Ela
anota numa tabela própria (`flyway_schema_history`) o que já foi aplicado. É o script de mudança
que você roda à mão no SQL Server, mas com um controle de "já rodei este".

As três tabelas:

```sql
create table produto (
    id             serial primary key,          -- serial = IDENTITY do SQL Server
    sku            text not null unique,
    preco_centavos integer not null check (preco_centavos >= 0),
    estoque        integer not null check (estoque >= 0),
    ...
);

create table documento (                        -- políticas de troca, frete, FAQ
    tipo text not null check (tipo in ('politica', 'faq')), ...
);

create table trecho (
    produto_id   integer references produto on delete cascade,
    documento_id integer references documento on delete cascade,
    texto        text not null,
    embedding    vector(1024),
    tsv          tsvector generated always as (to_tsvector('portuguese', sem_acento(texto))) stored,
    check (num_nonnulls(produto_id, documento_id) = 1)
);
```

**O que importa aqui.**

- **Dinheiro em centavos** (`integer`), nunca número quebrado: R$ 279,90 vira `27990`. Assim não
  há erro de arredondamento. É padrão Synexa.
- **`trecho` é a unidade que a busca encontra.** Um produto vira um trecho; uma política longa
  vira vários, um por seção. O `check (num_nonnulls(...) = 1)` obriga cada trecho a ter
  **exatamente uma** origem: um produto ou um documento, nunca os dois e nunca nenhum.
- **Preço e estoque não entram no texto do trecho.** Ficam nas colunas de `produto`. Se o
  estoque mudar, não é preciso recalcular nada.
- **`tsv` é uma coluna calculada e gravada**, igual a uma *computed column PERSISTED* do SQL
  Server. Ela guarda o texto já preparado para a busca por palavra: em português, sem acento e
  com as palavras reduzidas à raiz ("corridas" e "corrida" viram a mesma coisa).

### 1.4 A função `sem_acento`: um problema que você já conhece

Quem pergunta "tenis" tem de achar "Tênis". No SQL Server isso se resolve com uma *collation*
que ignora acento (`..._CI_AI`). No Postgres, com a extensão `unaccent`.

O problema: uma coluna calculada e gravada só aceita função **determinística** (o Postgres chama
de `IMMUTABLE`: mesma entrada, sempre a mesma saída). O SQL Server tem exatamente a mesma regra
para computed column PERSISTED. A `unaccent` não se declara assim, porque depende de qual
dicionário está configurado. A solução foi uma função nossa que fixa o dicionário pelo nome
completo e, por isso, pode se declarar determinística:

```sql
create function sem_acento(t text) returns text
    language sql immutable parallel safe strict
    as $$ select public.unaccent('public.unaccent'::regdictionary, t) $$;
```

**Atenção: quem garante essa regra somos nós, não o Postgres.** Ele aceita a palavra `immutable`
sem conferir nada. Se um dia o dicionário de acentos mudar, os `tsv` já gravados ficam velhos, sem
nenhum erro, e a coluna precisa ser recalculada. Para o laboratório o risco é pequeno (o dicionário
vem fixo na imagem do Docker), mas é o tipo de promessa que vale saber que fez.

---

## 2. O servidor

### 2.1 Spring Boot e a injeção de dependência

**Conceito.** O servidor é um programa Java que fica ligado esperando pedidos pela rede. O
**Spring Boot** é o framework que dá a estrutura pronta: servidor web, conexão com o banco,
leitura de configuração.

A ideia central do Spring é a **injeção de dependência**. Em vez de cada classe criar as coisas
de que precisa, ela **declara** o que precisa no construtor, e o Spring cria e entrega. Veja o
endpoint de saúde:

```java
@RestController                                   // "esta classe responde pedidos HTTP"
public class SaudeController {

    private final JdbcClient banco;

    public SaudeController(JdbcClient banco) {    // pede uma conexão pronta; não cria uma
        this.banco = banco;
    }

    @GetMapping("/api/saude")                      // responde a GET /api/saude
    public Map<String, Object> saude() {
        String pgvector = banco.sql("select extversion from pg_extension where extname = 'vector'")
                .query(String.class).single();
        int trechos = banco.sql("select count(*) from trecho").query(Integer.class).single();
        return Map.of("banco", "ok", "pgvector", pgvector, "trechos", trechos);
    }
}
```

**O que acontece quando a tela chama `/api/saude`.** O Spring encontra o método marcado com esse
endereço, roda dois SELECTs **escritos à mão** (o `JdbcClient` é um jeito fino de mandar SQL, sem
ORM escondendo nada) e devolve um mapa, que o Spring converte em JSON sozinho:
`{"banco":"ok","pgvector":"0.8.7","trechos":0}`.

Escolhi SQL à mão em vez de um ORM (como o Entity Framework no mundo .NET) porque a busca do RAG
é uma consulta SQL nossa, e você lê SQL melhor do que qualquer camada em cima dele.

### 2.2 Configuração fora do código

Tudo que pode mudar sem mexer no código fica em `application.properties`: o endereço do banco, o
modelo do Claude, a URL da Voyage. O Spring lê esse arquivo e preenche um objeto Java:

```java
@ConfigurationProperties("raglab.voyage")
public record VoyageConfig(URI url, String chave, String modelo, int dimensoes, ...) { }
```

Um **record** é uma classe só de dados: você declara os campos, e o Java cria o resto. A linha
`raglab.voyage.modelo=voyage-3.5` do arquivo vira o campo `modelo` do objeto.

**A chave da Voyage nunca entra no código nem no git.** Ela mora no arquivo `.env` da raiz, que o
`.gitignore` exclui, e o Spring o lê sozinho. Um cuidado a mais: um record, quando impresso num
log de erro, mostra **todos** os campos. Por isso o `VoyageConfig` sobrescreve esse comportamento
e imprime `chave=***`, e um teste garante isso.

---

## 3. Os serviços de fora

### 3.1 O Claude pela sua assinatura

**Conceito.** Não estamos usando a API paga do Claude. O servidor roda o mesmo programa `claude`
que você usa no terminal, em modo "pergunta e resposta" (`claude -p`), como **outro processo** do
Windows. O Java abre o programa, escreve a pergunta, lê a resposta e fecha.

**Isso vale só para uso local.** A assinatura é para o seu uso pessoal: atender visitantes com ela
não é permitido (risco R3 do desenho). Quando o laboratório virar demo online para um lojista, a
peça que escreve a resposta troca para a API paga. O código foi feito para essa troca ser só de
configuração, mas a partir daí cada resposta tem custo.

**O risco principal era a contaminação.** O seu `claude` carrega o seu `CLAUDE.md`, as memórias,
os plugins da Synexa. Se isso entrasse em cada resposta do laboratório, a IA saberia coisas da
Synexa que não estão no catálogo, ficaria mais lenta e gastaria mais da assinatura. Por isso o
comando desliga tudo isso, uma opção para cada coisa:

```java
"--tools", "",                 // nenhuma ferramenta: só lê e responde
"--setting-sources", "",       // ignora settings, plugins e ganchos seus
"--strict-mcp-config",         // nenhum servidor MCP
"--disable-slash-commands",    // nenhuma skill
"--json-schema", esquemaJson   // a resposta TEM de vir neste formato
```

**Como provei que isolou, com número e não "parece que funcionou".** O Claude informa quantos
tokens leu antes de responder. Isolado, foram ~1.560. Com o seu `CLAUDE.md` e a memória, seriam
vários milhares. O teste externo também pergunta "qual o próximo código SYN livre?". Se a resposta
viesse certa (SYN260005), a prova seria de que o seu `CLAUDE.md` vazou para dentro.

**O problema real que apareceu: as aspas do Windows.** O formato da resposta vai como texto JSON,
cheio de aspas: `{"type":"object"}`. No Windows, o Java junta todos os argumentos numa linha só e
**não protege as aspas internas**. O `claude` recebia `{type:object}` e não entendia nada. A
correção é o método `argumentoWindows`, que aplica as regras que o Windows usa para separar a
linha de volta (aspa vira `\"`). É o tipo de defeito que só aparece rodando de verdade, e por isso
o teste externo manda de propósito texto com aspas, `&`, `|`, `%` e quebras de linha.

### 3.2 A Voyage: texto vira vetor

**Conceito.** A Voyage é um serviço na internet: você manda textos e recebe um vetor de 1024
números para cada um. É uma chamada **HTTP**, o mesmo tipo de pedido que o navegador faz a um site,
só que com JSON no corpo:

```
POST https://api.voyageai.com/v1/embeddings
Authorization: Bearer <sua chave>
{"input": ["tênis leve para corrida"], "model": "voyage-3.5", "input_type": "document"}
```

O `input_type` importa: a pergunta vai como `query` e o trecho guardado vai como `document`. A
Voyage calcula de um jeito ligeiramente diferente para cada lado, e a busca fica melhor assim.
Trocar os dois **não dá erro nenhum**, só piora a busca em silêncio. Por isso virou um tipo
fechado no código (`TipoDeTexto.PERGUNTA` / `DOCUMENTO`) e tem teste.

**O limite que medimos.** Sem cartão cadastrado, a conta aceita **3 chamadas e 10 mil tokens por
minuto**. Passou disso, a Voyage responde **429** ("calma, muitos pedidos"). O código trata assim:

```java
for (int tentativa = 1; ; tentativa++) {
    HttpResponse<String> resposta = enviar(pedido);
    if (resposta.statusCode() == 200) {
        return lerVetores(resposta.body(), textos.size());      // deu certo
    }
    boolean limite = resposta.statusCode() == 429;
    if (!limite || tentativa == config.tentativas()) {
        throw new VoyageException("Voyage respondeu " + ...);   // erro de verdade, ou cansou
    }
    dormir.accept(config.esperaAposLimite());                    // espera 21 s e tenta de novo
}
```

Por que 21 segundos: 3 chamadas por minuto dão uma a cada 20 segundos; o 1 a mais é folga.

**A prova de que funciona.** O teste externo manda três textos:

1. "tênis leve para corrida de rua"
2. "calçado para correr no asfalto"
3. "prazo para devolver um produto com defeito"

O 1 e o 2 quase não têm palavra em comum (só o "para"), e mesmo assim os vetores deles ficaram mais
perto entre si do que do 3. É exatamente isso que a busca por palavra não consegue fazer e a busca
por sentido consegue. É o coração do RAG.

---

## 4. A tela

**Conceito.** O **React** monta a tela no navegador a partir de **componentes**: funções que
devolvem o que deve aparecer. O **Vite** é a ferramenta que roda a tela enquanto você desenvolve
(porta 5173) e repassa para o servidor Java (porta 8080) tudo que começa com `/api`.

Por enquanto a tela só faz uma coisa: chama `/api/saude` e mostra
"Banco ok, pgvector 0.8.7, 0 trechos indexados". Ela existe para provar que as três camadas
(tela → servidor → banco) se falam. O chat chega na Fase 2.

---

## 5. Os testes: como sei que funciona

**Conceito.** Um **teste automatizado** é um código que usa o código de verdade e confere o
resultado. Há três tipos aqui:

| Tipo | O que faz | Exemplo | Quando roda |
|---|---|---|---|
| Unidade | Testa uma peça sozinha, sem rede nem banco | O `argumentoWindows` protege as aspas? | Sempre (`./mvnw test`) |
| Integração | Testa contra um Postgres **de verdade** | "tenis" acha "Tênis"? | Sempre. O **Testcontainers** sobe um banco descartável só para o teste e o apaga no fim |
| Externo | Chama o Claude e a Voyage de verdade | O Claude ficou isolado? A Voyage devolve 1024 números? | Só quando pedido, porque gasta cota |

Um truque usado no teste da Voyage: em vez de chamar a Voyage real, o teste sobe um **servidor
falso** dentro dele mesmo, que responde o que o teste quiser: 429, chave inválida, vetor do
tamanho errado. Assim dá para provar que o código reage bem ao que a Voyage faz de ruim, sem
gastar cota e sem esperar 21 segundos de verdade.

**Ordem de trabalho (TDD).** Em cada peça, o teste foi escrito **antes** do código e rodado para
**falhar**. Só depois veio o código, até o teste passar. Ver o teste falhar primeiro prova que ele
testa alguma coisa.

Resultado da Fase 0: **20 testes** no build normal + **2 externos**, todos verdes.

---

## 6. Para você praticar (opcional)

1. **Subir e ver:** o roteiro de 3 comandos em `docs/fases/fase-0.md` ("Roteiro de UAT").
2. **Ler na ordem certa:** comece pelo `backend/src/main/resources/db/migration/V1__esquema.sql`
   (é SQL, seu terreno), depois o `SaudeController.java` (o caminho mais curto de pedido →
   banco → resposta), depois o `VoyageEmbedderTest.java` (os testes contam o que o código promete
   fazer, em português).
3. **Uma pergunta para pensar até a Fase 2:** se a busca por sentido acha "calçado para correr"
   quando você pergunta "tênis de corrida", por que ainda queremos a busca por palavra? (Dica:
   pense num código de produto, como `SKU-1042`, ou numa marca inventada.)
