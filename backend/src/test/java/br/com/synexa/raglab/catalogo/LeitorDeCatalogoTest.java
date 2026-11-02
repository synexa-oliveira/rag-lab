package br.com.synexa.raglab.catalogo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LeitorDeCatalogoTest {

    static final Path EXEMPLO = Path.of("src/test/resources/catalogo-exemplo");

    @TempDir
    Path pasta;

    @Test
    void leProdutosEDocumentos() {
        Catalogo c = LeitorDeCatalogo.ler(EXEMPLO);

        assertThat(c.produtos()).extracting(Produto::sku).containsExactly("EX-COR-001", "EX-COR-002");
        Produto tenis = c.produtos().getFirst();
        assertThat(tenis.nome()).isEqualTo("Tênis Leve Asfalto");
        assertThat(tenis.precoCentavos()).isEqualTo(27990);

        // O tipo vem da pasta, o slug do nome do arquivo, o título da linha "# ".
        assertThat(c.documentos()).extracting(Documento::slug, Documento::tipo, Documento::titulo)
                .containsExactlyInAnyOrder(
                        tuple("troca", "politica", "Política de troca"),
                        tuple("duvidas", "faq", "Perguntas frequentes"));
    }

    @Test
    void skuRepetidoEntreArquivosNaoPassa() throws IOException {
        produtos("a.json", produto("X-1", 100));
        produtos("b.json", produto("X-1", 200));

        assertThatThrownBy(() -> LeitorDeCatalogo.ler(pasta))
                .isInstanceOf(CatalogoInvalidoException.class)
                .hasMessageContaining("X-1");
    }

    @Test
    void precoNegativoNaoPassa() throws IOException {
        produtos("a.json", produto("X-1", -1));

        assertThatThrownBy(() -> LeitorDeCatalogo.ler(pasta))
                .isInstanceOf(CatalogoInvalidoException.class)
                .hasMessageContaining("X-1")
                .hasMessageContaining("preço");
    }

    @Test
    void campoFaltandoDizQualArquivo() throws IOException {
        produtos("a.json", "{\"sku\":\"X-1\",\"nome\":\"n\"}");

        assertThatThrownBy(() -> LeitorDeCatalogo.ler(pasta))
                .isInstanceOf(CatalogoInvalidoException.class)
                .hasMessageContaining("a.json");
    }

    @Test
    void documentoSemTituloNaoPassa() throws IOException {
        Files.createDirectories(pasta.resolve("documentos/faq"));
        Files.writeString(pasta.resolve("documentos/faq/x.md"), "## Só seção\n\ntexto\n");

        assertThatThrownBy(() -> LeitorDeCatalogo.ler(pasta))
                .isInstanceOf(CatalogoInvalidoException.class)
                .hasMessageContaining("x.md");
    }

    private void produtos(String arquivo, String... itens) throws IOException {
        Files.createDirectories(pasta.resolve("produtos"));
        Files.writeString(pasta.resolve("produtos").resolve(arquivo), "[" + String.join(",", itens) + "]");
    }

    private static String produto(String sku, int preco) {
        return """
                {"sku":"%s","nome":"n","marca":"m","categoria":"c","precoCentavos":%d,"estoque":1,"descricao":"d"}"""
                .formatted(sku, preco);
    }
}
