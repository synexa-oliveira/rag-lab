package br.com.synexa.raglab.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.CannotGetJdbcConnectionException;
import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.synexa.raglab.CatalogoExemplo;
import br.com.synexa.raglab.EmbedderFalso;
import br.com.synexa.raglab.GeradorFalso;
import br.com.synexa.raglab.TestcontainersConfiguration;
import br.com.synexa.raglab.embedding.TipoDeTexto;
import br.com.synexa.raglab.geracao.ClaudeCliException;
import br.com.synexa.raglab.geracao.RespostaGerada;
import br.com.synexa.raglab.indexacao.Reindexador;
import br.com.synexa.raglab.indexacao.Vetorizador;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * A rota do chat de ponta a ponta, com banco de verdade e Voyage e Claude falsos. O tênis fica
 * no mesmo eixo da pergunta, então é o trecho nº 1.
 */
@Import({ TestcontainersConfiguration.class, EmbedderFalso.Configuracao.class })
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT)
class PerguntasTest {

    static final JsonMapper JSON = JsonMapper.builder().build();

    @LocalServerPort
    int porta;

    @Autowired
    EmbedderFalso embedder;

    @Autowired
    GeradorFalso gerador;

    @Autowired
    Reindexador reindexador;

    @Autowired
    Vetorizador vetorizador;

    @Autowired
    JdbcClient banco;

    @BeforeEach
    void catalogoVetorizado() {
        reindexador.reindexar(CatalogoExemplo.PASTA);
        embedder.zerar();
        embedder.vetorDe = texto -> texto.startsWith("Tênis") || texto.startsWith("quanto custa")
                ? EmbedderFalso.eixo(0) : EmbedderFalso.eixo(1);
        vetorizador.vetorizar();
        embedder.chamadas.clear();
        embedder.tipos.clear();
        gerador.zerar();
    }

    @Test
    void respondeComFontesOsTrechosEncontradosEOTempoDeCadaEtapa() {
        HttpResponse<String> r = perguntar("{\"texto\": \"quanto custa o tênis?\"}", "application/json");

        assertThat(r.statusCode()).isEqualTo(200);
        JsonNode corpo = JSON.readTree(r.body());
        assertThat(corpo.get("encontrado").asBoolean()).isTrue();
        assertThat(corpo.get("resposta").asString()).isEqualTo("Resposta falsa.");
        assertThat(corpo.get("fontes")).hasSize(1);
        assertThat(corpo.get("fontes").get(0).get("chave").asString()).isEqualTo("produto:EX-COR-001");
        assertThat(corpo.get("fontes").get(0).get("precoCentavos").asInt()).isEqualTo(27990);
        assertThat(corpo.get("trechos")).hasSize(6); // o catálogo de exemplo tem 6 (o limite é 8)
        assertThat(corpo.get("trechos").get(0).get("citado").asBoolean()).isTrue();
        assertThat(corpo.get("trechos").get(1).get("citado").asBoolean()).isFalse();
        assertThat(corpo.get("trechos").get(0).get("distancia").asDouble()).isLessThan(0.001);
        assertThat(corpo.get("tempos").get("vetorMs").isNumber()).isTrue();
        assertThat(corpo.get("tempos").get("buscaMs").isNumber()).isTrue();
        assertThat(corpo.get("tempos").get("respostaMs").isNumber()).isTrue();

        // A pergunta vira vetor como "query", não como "document" (desenho, seção 6).
        assertThat(embedder.tipos).containsExactly(TipoDeTexto.PERGUNTA);
        assertThat(gerador.chamadas.getFirst().pergunta()).isEqualTo("quanto custa o tênis?");
        assertThat(gerador.chamadas.getFirst().trechos()).hasSize(6);
    }

    @Test
    void naoEncontradoVoltaSemFontesMasComOsTrechos() {
        gerador.resposta = () -> new RespostaGerada(false, "Não encontrei.", List.of(), 1500, 10);

        JsonNode corpo = JSON.readTree(perguntar("{\"texto\": \"vende patinete?\"}", "application/json").body());

        assertThat(corpo.get("encontrado").asBoolean()).isFalse();
        assertThat(corpo.get("fontes")).isEmpty();
        assertThat(corpo.get("trechos")).hasSize(6); // para a tela mostrar o que a busca trouxe
    }

    @Test
    void perguntaVaziaOuLongaDemaisVolta400ComMensagem() {
        HttpResponse<String> vazia = perguntar("{\"texto\": \"   \"}", "application/json");
        HttpResponse<String> longa = perguntar("{\"texto\": \"" + "a".repeat(501) + "\"}", "application/json");

        assertThat(vazia.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(vazia.body()).get("erro").asString()).contains("vazia");
        assertThat(longa.statusCode()).isEqualTo(400);
        assertThat(JSON.readTree(longa.body()).get("erro").asString()).contains("500");
        assertThat(gerador.chamadas).isEmpty();
    }

    @Test
    void textoPuroVolta415ParaOutraPaginaNaoGastarAAssinatura() {
        // Um formulário de outro site consegue mandar text/plain sem pedir licença ao navegador;
        // JSON não. Aceitar só JSON fecha essa porta (fase-2.md, riscos).
        HttpResponse<String> r = perguntar("{\"texto\": \"quanto custa o tênis?\"}", "text/plain");

        assertThat(r.statusCode()).isEqualTo(415);
        assertThat(gerador.chamadas).isEmpty();
        assertThat(embedder.chamadas).isEmpty();
    }

    @Test
    void voyageForaVolta503ComMensagemLegivel() {
        embedder.falharNaChamada = 1;

        HttpResponse<String> r = perguntar("{\"texto\": \"quanto custa o tênis?\"}", "application/json");

        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(JSON.readTree(r.body()).get("erro").asString()).contains("Voyage");
        assertThat(gerador.chamadas).isEmpty();
    }

    @Test
    void claudeForaVolta503ComMensagemLegivel() {
        gerador.resposta = () -> {
            throw new ClaudeCliException("claude.exe passou de PT1M sem responder");
        };

        HttpResponse<String> r = perguntar("{\"texto\": \"quanto custa o tênis?\"}", "application/json");

        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(JSON.readTree(r.body()).get("erro").asString()).contains("Claude");
    }

    @Test
    void bancoForaVolta503DizendoParaConferirODocker() {
        // A mesma exceção da queda de 31/10 (o computador suspendeu e o Docker não voltou). Ela é
        // provocada aqui no meio da pergunta para não derrubar o Postgres que os outros testes usam.
        embedder.duranteAChamada = () -> {
            throw new CannotGetJdbcConnectionException("Failed to obtain JDBC Connection",
                    new SQLException("This connection has been closed."));
        };

        HttpResponse<String> r = perguntar("{\"texto\": \"quanto custa o tênis?\"}", "application/json");

        assertThat(r.statusCode()).isEqualTo(503);
        assertThat(JSON.readTree(r.body()).get("erro").asString()).contains("banco").contains("Docker");
    }

    @Test
    void semNenhumTrechoComVetorAvisaEmVezDeChamarOClaude() {
        banco.sql("update trecho set embedding = null, embedding_modelo = null").update();

        JsonNode corpo = JSON.readTree(perguntar("{\"texto\": \"quanto custa o tênis?\"}", "application/json").body());

        assertThat(corpo.get("encontrado").asBoolean()).isFalse();
        assertThat(corpo.get("resposta").asString()).contains("/api/vetorizar");
        assertThat(gerador.chamadas).isEmpty();
    }

    private HttpResponse<String> perguntar(String corpo, String tipo) {
        try {
            return HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + porta + "/api/perguntas"))
                            .header("Content-Type", tipo + "; charset=utf-8")
                            .POST(HttpRequest.BodyPublishers.ofString(corpo, StandardCharsets.UTF_8)).build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
