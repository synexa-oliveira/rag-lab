package br.com.synexa.raglab.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * O VoyageEmbedder contra um servidor HTTP falso, de dentro do teste: não gasta cota e deixa
 * simular o que a Voyage real faz de ruim (429, chave errada, resposta torta).
 */
class VoyageEmbedderTest {

    static final String CHAVE = "pa-chave-de-teste-nao-pode-vazar";
    static final JsonMapper JSON = JsonMapper.builder().build();

    record Pedido(String autorizacao, JsonNode corpo) {}
    record Resposta(int status, String corpo) {}

    HttpServer servidor;
    final Deque<Resposta> respostas = new ArrayDeque<>();
    final List<Pedido> pedidos = Collections.synchronizedList(new ArrayList<>());
    final List<Duration> esperas = new ArrayList<>();
    final AtomicLong agoraMs = new AtomicLong();

    @BeforeEach
    void subirServidorFalso() throws IOException {
        servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        servidor.createContext("/v1/embeddings", troca -> {
            pedidos.add(new Pedido(troca.getRequestHeaders().getFirst("Authorization"),
                    JSON.readTree(troca.getRequestBody().readAllBytes())));
            Resposta r = respostas.removeFirst();
            byte[] corpo = r.corpo().getBytes(StandardCharsets.UTF_8);
            troca.sendResponseHeaders(r.status(), corpo.length);
            try (var saida = troca.getResponseBody()) {
                saida.write(corpo);
            }
        });
        servidor.start();
    }

    @AfterEach
    void derrubarServidorFalso() {
        servidor.stop(0);
    }

    VoyageEmbedder embedder(String chave, int dimensoes) {
        return embedder(chave, dimensoes, 3, 4000);
    }

    /** Relógio falso: "dormir" anota a espera e adianta o relógio, sem esperar de verdade. */
    VoyageEmbedder embedder(String chave, int dimensoes, int chamadasPorJanela, int tokensPorLote) {
        var config = new VoyageConfig(
                URI.create("http://127.0.0.1:" + servidor.getAddress().getPort() + "/v1/embeddings"),
                chave, "voyage-3.5", dimensoes, Duration.ofSeconds(5), 3, Duration.ofSeconds(21),
                chamadasPorJanela, 9000, Duration.ofSeconds(62), tokensPorLote);
        return new VoyageEmbedder(config, () -> Instant.ofEpochMilli(agoraMs.get()), espera -> {
            esperas.add(espera);
            agoraMs.addAndGet(espera.toMillis());
        });
    }

    /** Resposta no formato da Voyage, com os itens fora de ordem de propósito. */
    static String respostaOk(int dimensoes, int... indices) {
        StringBuilder data = new StringBuilder();
        for (int i : indices) {
            List<String> numeros = Collections.nCopies(dimensoes, String.valueOf(i + 0.5));
            data.append(data.isEmpty() ? "" : ",")
                    .append("{\"object\":\"embedding\",\"index\":").append(i)
                    .append(",\"embedding\":[").append(String.join(",", numeros)).append("]}");
        }
        return "{\"object\":\"list\",\"data\":[" + data + "],\"model\":\"voyage-3.5\",\"usage\":{\"total_tokens\":9}}";
    }

    @Test
    void mandaOsTextosComOTipoCertoEDevolveNaOrdemDaEntrada() {
        respostas.add(new Resposta(200, respostaOk(3, 1, 0)));

        List<float[]> vetores = embedder(CHAVE, 3).vetorizar(List.of("tênis", "troca"), TipoDeTexto.DOCUMENTO).vetores();

        assertThat(vetores).hasSize(2);
        assertThat(vetores.get(0)).containsExactly(0.5f, 0.5f, 0.5f);
        assertThat(vetores.get(1)).containsExactly(1.5f, 1.5f, 1.5f);

        Pedido p = pedidos.getFirst();
        assertThat(p.autorizacao()).isEqualTo("Bearer " + CHAVE);
        assertThat(p.corpo().get("model").asString()).isEqualTo("voyage-3.5");
        assertThat(p.corpo().get("input_type").asString()).isEqualTo("document");
        assertThat(p.corpo().get("output_dimension").asInt()).isEqualTo(3);
        // O acento tem de chegar inteiro: no teste manual, um corpo fora de UTF-8 deu 400.
        assertThat(p.corpo().get("input").get(0).asString()).isEqualTo("tênis");
    }

    @Test
    void perguntaVaiComoQuery() {
        respostas.add(new Resposta(200, respostaOk(3, 0)));

        embedder(CHAVE, 3).vetorizar(List.of("tem tênis?"), TipoDeTexto.PERGUNTA);

        // Misturar "query" e "document" piora a busca (docs/02-arquitetura.md, seção 6).
        assertThat(pedidos.getFirst().corpo().get("input_type").asString()).isEqualTo("query");
    }

    @Test
    void depoisDo429EsperaETentaDeNovo() {
        respostas.add(new Resposta(429, "{\"detail\":\"reduced rate limits of 3 RPM\"}"));
        respostas.add(new Resposta(200, respostaOk(3, 0)));

        List<float[]> vetores = embedder(CHAVE, 3).vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO).vetores();

        assertThat(vetores).hasSize(1);
        assertThat(pedidos).hasSize(2);
        assertThat(esperas).containsExactly(Duration.ofSeconds(21));
    }

    @Test
    void desisteDepoisDasTentativasEDizPorque() {
        for (int i = 0; i < 3; i++) {
            respostas.add(new Resposta(429, "{\"detail\":\"reduced rate limits of 3 RPM\"}"));
        }

        assertThatThrownBy(() -> embedder(CHAVE, 3).vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("429")
                .hasMessageContaining("3 RPM");
        assertThat(pedidos).hasSize(3);
        assertThat(esperas).hasSize(2); // não espera depois da última
    }

    @Test
    void erroDaApiNaoRepeteENaoMostraAChave() {
        respostas.add(new Resposta(401, "{\"detail\":\"Provided API key is invalid.\"}"));

        assertThatThrownBy(() -> embedder(CHAVE, 3).vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("401")
                .hasMessageContaining("invalid")
                .hasMessageNotContaining(CHAVE);
        assertThat(pedidos).hasSize(1);
    }

    @Test
    void recusaVetorDeTamanhoErrado() {
        respostas.add(new Resposta(200, respostaOk(2, 0)));

        // A coluna do banco é vector(1024); um vetor de outro tamanho só quebraria lá na frente.
        assertThatThrownBy(() -> embedder(CHAVE, 3).vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("2")
                .hasMessageContaining("3");
    }

    @Test
    void recusaRespostaComQuantidadeDiferenteDaEntrada() {
        respostas.add(new Resposta(200, respostaOk(3, 0)));

        assertThatThrownBy(() -> embedder(CHAVE, 3).vetorizar(List.of("a", "b"), TipoDeTexto.DOCUMENTO))
                .isInstanceOf(VoyageException.class);
    }

    @Test
    void listaVaziaNaoChamaAApi() {
        assertThat(embedder(CHAVE, 3).vetorizar(List.of(), TipoDeTexto.DOCUMENTO).vetores()).isEmpty();
        assertThat(pedidos).isEmpty();
    }

    @Test
    void semChaveFalhaComInstrucaoAntesDeChamar() {
        assertThatThrownBy(() -> embedder("", 3).vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("VOYAGE_API_KEY");
        assertThat(pedidos).isEmpty();
    }

    @Test
    void aChaveNaoApareceAoImprimirAConfiguracao() {
        var config = new VoyageConfig(URI.create("http://x"), CHAVE, "voyage-3.5", 1024,
                Duration.ofSeconds(5), 3, Duration.ofSeconds(21), 3, 9000, Duration.ofSeconds(62), 4000);

        // Um record imprime todos os campos; o Spring imprime a configuração quando ela falha.
        assertThat(config.toString()).doesNotContain(CHAVE).contains("voyage-3.5");
    }

    @Test
    void muitosTextosViramLotesNaOrdemESomamOsTokensReais() {
        String onze = "x".repeat(11); // 5 tokens estimados; num lote de 10 cabem dois
        respostas.add(new Resposta(200, respostaOk(3, 1, 0)));
        respostas.add(new Resposta(200, respostaOk(3, 0)));

        Vetorizacao v = embedder(CHAVE, 3, 3, 10)
                .vetorizar(List.of(onze + "1", onze + "2", onze + "3"), TipoDeTexto.DOCUMENTO);

        assertThat(v.vetores()).hasSize(3);
        assertThat(pedidos).hasSize(2);
        assertThat(pedidos.get(0).corpo().get("input").get(1).asString()).isEqualTo(onze + "2");
        assertThat(pedidos.get(1).corpo().get("input").get(0).asString()).isEqualTo(onze + "3");
        assertThat(v.tokens()).isEqualTo(18); // 9 + 9, o número que a Voyage devolveu em cada lote
    }

    @Test
    void aNovaTentativaDepoisDo429TambemPassaPeloLimitador() {
        respostas.add(new Resposta(429, "{\"detail\":\"reduced rate limits of 3 RPM\"}"));
        respostas.add(new Resposta(200, respostaOk(3, 0)));
        respostas.add(new Resposta(200, respostaOk(3, 0)));
        respostas.add(new Resposta(200, respostaOk(3, 0)));
        var embedder = embedder(CHAVE, 3, 2, 4000); // 2 chamadas por janela

        embedder.vetorizar(List.of("a"), TipoDeTexto.DOCUMENTO); // 429 em 0 s, passa em 21 s
        embedder.vetorizar(List.of("b"), TipoDeTexto.DOCUMENTO); // passa em 21 s: 2 na janela
        embedder.vetorizar(List.of("c"), TipoDeTexto.DOCUMENTO); // tem de esperar a de 21 s sair

        // Se a nova tentativa passasse por fora, o limitador veria 1 chamada e não esperaria.
        assertThat(esperas).containsExactly(Duration.ofSeconds(21), Duration.ofSeconds(62));
        assertThat(pedidos).hasSize(4);
    }
}
