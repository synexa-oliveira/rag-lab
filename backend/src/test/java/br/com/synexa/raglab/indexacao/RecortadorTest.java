package br.com.synexa.raglab.indexacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import br.com.synexa.raglab.catalogo.Catalogo;
import br.com.synexa.raglab.catalogo.CatalogoInvalidoException;
import br.com.synexa.raglab.catalogo.Documento;
import br.com.synexa.raglab.catalogo.Produto;

class RecortadorTest {

    static final Produto TENIS = new Produto("EX-1", "Tênis Leve", "Marca Teste", "Corrida", 27990, 4,
            "Amortecimento macio para o asfalto.");

    @Test
    void produtoViraUmTrechoSemPrecoNemEstoque() {
        List<Trecho> trechos = Recortador.recortar(new Catalogo(List.of(TENIS), List.of()));

        assertThat(trechos).singleElement().satisfies(t -> {
            assertThat(t.chave()).isEqualTo("produto:EX-1");
            assertThat(t.sku()).isEqualTo("EX-1");
            assertThat(t.slugDocumento()).isNull();
            assertThat(t.texto()).contains("Tênis Leve", "Marca Teste", "Corrida", "Amortecimento macio");
            // Preço e estoque mudam; ficam na coluna, e o gerador recebe o valor atual (desenho, seção 5).
            assertThat(t.texto()).doesNotContain("279", "27990");
        });
    }

    @Test
    void documentoViraUmTrechoPorSecao() {
        Documento troca = new Documento("troca", "politica", "Política de troca", """
                # Política de troca

                Vale para compras no site.

                ## Prazo

                30 dias corridos.

                ## Devolução por arrependimento

                Até 7 dias.
                """);

        List<Trecho> trechos = Recortador.recortar(new Catalogo(List.of(), List.of(troca)));

        assertThat(trechos).extracting(Trecho::chave).containsExactly(
                "documento:troca#introducao",
                "documento:troca#prazo",
                "documento:troca#devolucao-por-arrependimento");
        // O título do documento vai junto: "30 dias corridos" sozinho não diz de quê.
        assertThat(trechos.get(1).texto()).startsWith("Política de troca — Prazo").contains("30 dias corridos");
        assertThat(trechos.get(1).texto()).doesNotContain("Até 7 dias");
        assertThat(trechos).allSatisfy(t -> assertThat(t.slugDocumento()).isEqualTo("troca"));
    }

    @Test
    void documentoSemIntroducaoNaoGeraTrechoVazio() {
        Documento faq = new Documento("faq", "faq", "FAQ", "# FAQ\n\n## Loja física?\n\nNão.\n");

        assertThat(Recortador.recortar(new Catalogo(List.of(), List.of(faq))))
                .extracting(Trecho::chave).containsExactly("documento:faq#loja-fisica");
    }

    @Test
    void secaoRepetidaNoMesmoDocumentoNaoPassa() {
        Documento d = new Documento("d", "faq", "D", "# D\n\n## Prazo\n\na\n\n## Prazo\n\nb\n");

        // Duas seções com a mesma chave: a avaliação não saberia qual era a fonte certa.
        assertThatThrownBy(() -> Recortador.recortar(new Catalogo(List.of(), List.of(d))))
                .isInstanceOf(CatalogoInvalidoException.class)
                .hasMessageContaining("documento:d#prazo");
    }
}
