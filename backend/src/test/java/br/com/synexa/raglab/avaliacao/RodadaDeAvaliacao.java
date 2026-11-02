package br.com.synexa.raglab.avaliacao;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Uma rodada de avaliação: as 15 perguntas e as 6 do Henrique contra o servidor que JÁ ESTÁ
 * RODANDO (perfil local, catálogo vetorizado). Passa pela mesma rota e pelo mesmo limitador do
 * chat, sem subir um segundo servidor (fase-2.md, decisões).
 *
 * Gasta 21 chamadas da assinatura e 21 da Voyage; com 3 por minuto na Voyage, leva ~7 minutos.
 * Fora do build normal. Rodar: ./mvnw test -Dtestes.excluidos= -Dgroups=avaliacao
 *
 * Grava avaliacao/rodadas/AAAA-MM-DD-HHmm.json (tudo) e .md (para ler). Não reprova o build por
 * nota: na Fase 2 a rodada é MEDIDA, não um portão.
 *
 * Grupos: "15" (perguntas.json), "filtro" (perguntas-de-filtro.json, as de mais de 8 candidatos)
 * e "henrique". Para rodar só alguns: -Draglab.grupos=filtro
 */
@Tag("avaliacao")
class RodadaDeAvaliacao {

    static final JsonMapper JSON = JsonMapper.builder().build();
    static final Path AVALIACAO = Path.of("../avaliacao");
    static final URI ROTA = URI.create(System.getProperty("raglab.url", "http://127.0.0.1:8080") + "/api/perguntas");

    final HttpClient http = HttpClient.newHttpClient();

    record Resultado(JsonNode pergunta, int status, JsonNode corpo, Correcao correcao, long ms) {
    }

    @Test
    void rodada() throws IOException {
        List<String> grupos = List.of(System.getProperty("raglab.grupos", "15,filtro,henrique").split(","));
        List<Resultado> nossas = grupos.contains("15") ? rodar(lerPerguntas("perguntas.json"), true) : List.of();
        List<Resultado> filtro = grupos.contains("filtro")
                ? rodar(lerPerguntas("perguntas-de-filtro.json"), true) : List.of();
        List<Resultado> doHenrique = grupos.contains("henrique")
                ? rodar(lerPerguntas("perguntas-do-henrique.json"), false) : List.of();

        String carimbo = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmm"));
        Path pasta = Files.createDirectories(AVALIACAO.resolve("rodadas"));
        Map<String, Object> tudo = new LinkedHashMap<>();
        tudo.put("quando", carimbo);
        tudo.put("degrau", "1 (só sentido)");
        tudo.put("grupos", grupos);
        tudo.put("perguntas", paraJson(nossas));
        tudo.put("filtro", paraJson(filtro));
        tudo.put("doHenrique", paraJson(doHenrique));
        Files.writeString(pasta.resolve(carimbo + ".json"),
                JSON.writerWithDefaultPrettyPrinter().writeValueAsString(tudo), StandardCharsets.UTF_8);
        String resumo = Resumo.escrever(carimbo, nossas, filtro, doHenrique);
        Files.writeString(pasta.resolve(carimbo + ".md"), resumo, StandardCharsets.UTF_8);
        System.out.println(resumo.lines().limit(30).reduce("", (a, b) -> a + b + "\n"));

        assertThat(nossas).as("o servidor respondeu todas").allMatch(r -> r.status() == 200);
        assertThat(filtro).as("o servidor respondeu todas").allMatch(r -> r.status() == 200);
    }

    private List<JsonNode> lerPerguntas(String arquivo) throws IOException {
        List<JsonNode> lista = new ArrayList<>();
        JSON.readTree(Files.readString(AVALIACAO.resolve(arquivo), StandardCharsets.UTF_8)).forEach(lista::add);
        return lista;
    }

    private List<Resultado> rodar(List<JsonNode> perguntas, boolean corrigir) {
        List<Resultado> resultados = new ArrayList<>();
        for (JsonNode p : perguntas) {
            long inicio = System.currentTimeMillis();
            HttpResponse<String> r = perguntar(p.get("pergunta").asString());
            JsonNode corpo = JSON.readTree(r.body());
            Correcao correcao = corrigir && r.statusCode() == 200
                    ? Corretor.corrigir(paraPergunta(p), paraResposta(corpo))
                    : null;
            resultados.add(new Resultado(p, r.statusCode(), corpo, correcao, System.currentTimeMillis() - inicio));
            System.out.printf("%s %s %d ms%n", p.get("id").asString(),
                    correcao == null ? "(" + r.statusCode() + ")" : correcao.acertou() ? "acertou" : "errou",
                    System.currentTimeMillis() - inicio);
        }
        return resultados;
    }

    private HttpResponse<String> perguntar(String texto) {
        try {
            return http.send(HttpRequest.newBuilder(ROTA)
                    .timeout(Duration.ofMinutes(3)) // a espera do limite da Voyage + o Claude
                    .header("Content-Type", "application/json; charset=utf-8")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            JSON.writeValueAsString(Map.of("texto", texto)), StandardCharsets.UTF_8))
                    .build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new IllegalStateException("o servidor não respondeu em " + ROTA
                    + ": ele está rodando com o perfil local?", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    static Pergunta paraPergunta(JsonNode p) {
        List<String> fontes = new ArrayList<>();
        p.path("fontes_esperadas").forEach(f -> fontes.add(f.asString()));
        List<List<String>> fatos = new ArrayList<>();
        p.path("fatos_esperados").forEach(grupo -> {
            List<String> g = new ArrayList<>();
            grupo.forEach(f -> g.add(f.asString()));
            fatos.add(g);
        });
        return new Pergunta(p.get("id").asString(), p.get("pergunta").asString(), p.get("armadilha").asBoolean(),
                p.get("criterio_fontes").asString(), fontes, fatos);
    }

    static RespostaObtida paraResposta(JsonNode corpo) {
        List<String> citadas = new ArrayList<>();
        corpo.path("fontes").forEach(f -> citadas.add(f.get("chave").asString()));
        return new RespostaObtida(corpo.path("encontrado").asBoolean(false), corpo.path("resposta").asString(""), citadas);
    }

    private static List<Map<String, Object>> paraJson(List<Resultado> resultados) {
        List<Map<String, Object>> lista = new ArrayList<>();
        for (Resultado r : resultados) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.pergunta().get("id").asString());
            m.put("pergunta", r.pergunta().get("pergunta").asString());
            m.put("status", r.status());
            m.put("ms", r.ms());
            if (r.correcao() != null) {
                m.put("acertou", r.correcao().acertou());
                m.put("motivos", r.correcao().motivos());
            }
            m.put("resposta", r.corpo());
            lista.add(m);
        }
        return lista;
    }
}
