package br.com.synexa.raglab.catalogo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.text.Normalizer;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import br.com.synexa.raglab.indexacao.Recortador;
import br.com.synexa.raglab.indexacao.Trecho;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Os dados DE VERDADE (dados/ e avaliacao/ na raiz), não os de exemplo. Se alguém mexer num
 * produto e uma pergunta de teste deixar de ter a resposta certa, é aqui que quebra, e não na
 * avaliação, onde pareceria defeito da busca.
 */
class DadosTest {

    static final Path RAIZ = Path.of("..");
    static final JsonMapper JSON = JsonMapper.builder().build();

    // Marcas reais do setor. Os dados são fictícios e podem ficar públicos (desenho, D1).
    static final List<String> MARCAS_REAIS = List.of(
            "nike", "adidas", "asics", "mizuno", "olympikus", "puma", "fila", "under armour", "new balance",
            "reebok", "decathlon", "quechua", "kalenji", "domyos", "btwin", "coleman", "garmin", "polar",
            "speedo", "hammerhead", "penalty", "topper", "umbro", "wilson", "babolat", "yonex", "spalding",
            "molten", "mikasa", "caloi", "shimano", "trek", "specialized", "oakley", "stanley", "contigo",
            "salomon", "north face", "columbia", "osprey", "deuter", "curtlo", "nautika", "guepardo",
            "azteq", "mormaii", "kailash", "lululemon", "gaiam", "liveup", "kikos", "track&field", "vollo");

    static Catalogo catalogo;
    static Set<String> chaves;
    static List<JsonNode> perguntas;

    @BeforeAll
    static void ler() {
        catalogo = LeitorDeCatalogo.ler(RAIZ.resolve("dados"));
        chaves = Recortador.recortar(catalogo).stream().map(Trecho::chave).collect(Collectors.toSet());
        perguntas = lerPerguntas("perguntas.json");
    }

    @Test
    void catalogoTemOTamanhoEAVariedadeDoDesenho() {
        assertThat(catalogo.produtos()).hasSizeBetween(180, 220);
        Map<String, Long> porCategoria = catalogo.produtos().stream()
                .collect(Collectors.groupingBy(Produto::categoria, Collectors.counting()));
        assertThat(porCategoria).hasSizeBetween(6, 8);
        assertThat(porCategoria.values()).allSatisfy(n -> assertThat(n).isGreaterThanOrEqualTo(20));

        // Alguns esgotados e preços espalhados: as perguntas de filtro precisam ter o que separar.
        long esgotados = catalogo.produtos().stream().filter(p -> p.estoque() == 0).count();
        assertThat(esgotados * 100 / catalogo.produtos().size()).isBetween(8L, 20L);
        assertThat(catalogo.produtos()).anySatisfy(p -> assertThat(p.precoCentavos()).isLessThan(3000));
        assertThat(catalogo.produtos()).anySatisfy(p -> assertThat(p.precoCentavos()).isGreaterThan(200000));

        assertThat(catalogo.documentos()).extracting(Documento::tipo).contains("politica", "faq");
    }

    @Test
    void nenhumaMarcaReal() {
        for (Produto p : catalogo.produtos()) {
            String texto = (p.nome() + " " + p.marca() + " " + p.descricao()).toLowerCase();
            for (String marca : MARCAS_REAIS) {
                assertThat(Pattern.compile("\\b" + Pattern.quote(marca) + "\\b").matcher(texto).find())
                        .as("%s cita a marca real \"%s\"", p.sku(), marca).isFalse();
            }
        }
    }

    @Test
    void asPerguntasTemOFormatoCombinado() {
        assertThat(perguntas).hasSize(15);
        assertThat(perguntas.stream().filter(p -> p.get("armadilha").asBoolean())).hasSize(3);
        assertThat(perguntas.stream().map(p -> p.get("id").asString()).distinct()).hasSize(15);
        verificarFormato(perguntas);
        verificarFormato(lerPerguntas("perguntas-do-henrique.json"));
    }

    @Test
    void perguntasDeFiltroContinuamComARespostaCerta() {
        // N03: tênis de corrida abaixo de R$ 300 em estoque.
        assertThat(skus(p -> p.categoria().equals("Corrida") && p.nome().startsWith("Tênis")
                && p.precoCentavos() < 30000 && p.estoque() > 0))
                .isEqualTo(fontes("N03"));

        // N10: as raquetes de beach tennis (esgotadas também).
        assertThat(skus(p -> p.nome().startsWith("Raquete de Beach Tennis"))).isEqualTo(fontes("N10"));

        // N12: o tapete de yoga mais barato EM ESTOQUE.
        String maisBarato = catalogo.produtos().stream()
                .filter(p -> p.nome().startsWith("Tapete de Yoga") && p.estoque() > 0)
                .min((a, b) -> Integer.compare(a.precoCentavos(), b.precoCentavos()))
                .orElseThrow().sku();
        assertThat(Set.of("produto:" + maisBarato)).isEqualTo(fontes("N12"));
    }

    @Test
    void perguntasDeFiltroTemMaisDe8CandidatosEPoucasRespostasCertas() {
        // Achado da rodada 1 (fase-2.md): as 15 passaram no degrau 1 porque nenhuma categoria tinha
        // mais candidatos do que os 8 trechos. Estas só provam o filtro da F3 se: os candidatos
        // (o que parece certo pelo sentido) passam de 8, e a resposta certa (o que passa no filtro)
        // cabe nos 8. Se alguém mudar um preço, o teste quebra aqui, e não na avaliação.
        List<JsonNode> filtro = lerPerguntas("perguntas-de-filtro.json");
        verificarFormato(filtro);
        assertThat(filtro).allSatisfy(p -> assertThat(p.get("id").asString()).startsWith("F"));

        conferirFiltro(filtro, "F01", p -> p.categoria().equals("Camping e Trilha"),
                p -> p.precoCentavos() < 5000 && p.estoque() > 0);
        conferirFiltro(filtro, "F02", p -> p.categoria().equals("Corrida"),
                p -> p.precoCentavos() < 5000 && p.estoque() > 0);
        conferirFiltro(filtro, "F03", p -> true, p -> p.precoCentavos() < 2000);
        conferirFiltro(filtro, "F04", p -> p.categoria().equals("Yoga e Bem-estar"),
                p -> p.precoCentavos() < 3000 && p.estoque() > 0);
    }

    private static void conferirFiltro(List<JsonNode> lista, String id, Predicate<Produto> candidato,
            Predicate<Produto> filtro) {
        assertThat(skus(candidato)).as("candidatos de %s", id).hasSizeGreaterThan(8);
        Set<String> certos = skus(candidato.and(filtro));
        assertThat(certos).as("resposta de %s cabe nos 8 trechos", id).hasSizeBetween(1, 3);
        assertThat(certos).as("fontes de %s", id).isEqualTo(fontes(lista, id));
    }

    @Test
    void perguntasDoHenriqueSaoJulgadasPorEle() {
        // Várias não têm resposta única no catálogo (vaga, média, "o maior"); quem julga é ele,
        // lendo a resposta contra o texto de "resposta_boa".
        List<JsonNode> dele = lerPerguntas("perguntas-do-henrique.json");
        assertThat(dele).hasSizeBetween(3, 6);
        for (JsonNode p : dele) {
            String id = p.get("id").asString();
            assertThat(id).startsWith("H");
            assertThat(p.get("resposta_boa").asString()).as(id).isNotBlank();
        }

        // H02 cita a média real na "resposta_boa"; se os preços mudarem, o texto tem de mudar junto.
        double media = catalogo.produtos().stream().mapToInt(Produto::precoCentavos).average().orElseThrow();
        assertThat(Math.round(media)).isEqualTo(22344);
    }

    @Test
    void perguntaDeSentidoNaoTemPalavraEmComumComOProduto() {
        // N01 só vale como teste da busca por sentido se a busca por palavra não achar a caramanhola.
        Produto caramanhola = catalogo.produtos().stream().filter(p -> p.sku().equals("PL-CIC-005"))
                .findFirst().orElseThrow();
        String texto = semAcento(caramanhola.nome() + " " + caramanhola.descricao());
        for (String palavra : List.of("agua", "bicicleta", "presa", "levar")) {
            assertThat(texto).as("a caramanhola não pode conter \"%s\"", palavra).doesNotContain(palavra);
        }
    }

    private static void verificarFormato(List<JsonNode> lista) {
        for (JsonNode p : lista) {
            String id = p.get("id").asString();
            assertThat(p.get("pergunta").asString()).as(id).isNotBlank();
            assertThat(p.get("criterio_fontes").asString()).as(id).isIn("alguma", "todas");
            List<String> fontes = p.get("fontes_esperadas").valueStream().map(JsonNode::asString).toList();
            if (p.get("armadilha").asBoolean()) {
                assertThat(fontes).as("armadilha %s não tem fonte", id).isEmpty();
            } else {
                assertThat(fontes).as(id).isNotEmpty();
                assertThat(chaves).as("fontes de %s existem no catálogo", id).containsAll(fontes);
                assertThat(p.get("fatos_esperados").size()).as(id).isPositive();
            }
        }
    }

    private static Set<String> skus(Predicate<Produto> filtro) {
        return catalogo.produtos().stream().filter(filtro).map(p -> "produto:" + p.sku()).collect(Collectors.toSet());
    }

    private static Set<String> fontes(String id) {
        return fontes(perguntas, id);
    }

    private static Set<String> fontes(List<JsonNode> lista, String id) {
        return lista.stream().filter(p -> p.get("id").asString().equals(id)).findFirst().orElseThrow()
                .get("fontes_esperadas").valueStream().map(JsonNode::asString).collect(Collectors.toSet());
    }

    private static List<JsonNode> lerPerguntas(String arquivo) {
        File f = RAIZ.resolve("avaliacao").resolve(arquivo).toFile();
        return JSON.readTree(f).valueStream().toList();
    }

    private static String semAcento(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase();
    }
}
