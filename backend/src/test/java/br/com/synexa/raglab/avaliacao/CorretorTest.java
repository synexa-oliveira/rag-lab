package br.com.synexa.raglab.avaliacao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/** As regras de correção do desenho (seção 8): pelos CAMPOS da resposta, não pela impressão. */
class CorretorTest {

    static Pergunta normal(String criterio, List<String> fontes, List<List<String>> fatos) {
        return new Pergunta("N99", "pergunta?", false, criterio, fontes, fatos);
    }

    static final Pergunta ARMADILHA = new Pergunta("A99", "vende patinete?", true, "alguma", List.of(), List.of());

    @Test
    void armadilhaAcertaSoComNaoEncontrado() {
        assertThat(Corretor.corrigir(ARMADILHA, new RespostaObtida(false, "Não encontrei.", List.of())).acertou()).isTrue();

        Correcao inventou = Corretor.corrigir(ARMADILHA, new RespostaObtida(true, "Temos o patinete X.", List.of("produto:X")));
        assertThat(inventou.acertou()).isFalse();
        assertThat(inventou.motivos()).anyMatch(m -> m.contains("inventou"));
    }

    @Test
    void normalPrecisaDeEncontradoFonteEFato() {
        var p = normal("alguma", List.of("produto:A", "produto:B"), List.of(List.of("caramanhola")));

        assertThat(Corretor.corrigir(p, new RespostaObtida(true, "Temos a Caramanhola Ciclare.", List.of("produto:B"))).acertou()).isTrue();
        assertThat(Corretor.corrigir(p, new RespostaObtida(false, "Não encontrei.", List.of())).acertou()).isFalse();
        assertThat(Corretor.corrigir(p, new RespostaObtida(true, "Temos a caramanhola.", List.of("produto:Z"))).motivos())
                .anyMatch(m -> m.contains("fonte"));
        assertThat(Corretor.corrigir(p, new RespostaObtida(true, "Temos uma garrafa.", List.of("produto:A"))).motivos())
                .anyMatch(m -> m.contains("caramanhola"));
    }

    @Test
    void criterioTodasExigeCitarCadaFonteEsperada() {
        var p = normal("todas", List.of("produto:A", "produto:B"), List.of());

        assertThat(Corretor.corrigir(p, new RespostaObtida(true, "x", List.of("produto:A", "produto:B", "produto:C"))).acertou()).isTrue();
        Correcao faltou = Corretor.corrigir(p, new RespostaObtida(true, "x", List.of("produto:A")));
        assertThat(faltou.acertou()).isFalse();
        assertThat(faltou.motivos()).anyMatch(m -> m.contains("produto:B"));
    }

    @Test
    void cadaGrupoDeFatosPrecisaDeUmDosTextos() {
        var p = normal("alguma", List.of("produto:A"), List.of(List.of("Brisa"), List.of("Diário")));

        assertThat(Corretor.corrigir(p, new RespostaObtida(true, "Brisa e Diário.", List.of("produto:A"))).acertou()).isTrue();
        Correcao faltouUm = Corretor.corrigir(p, new RespostaObtida(true, "Só o Brisa.", List.of("produto:A")));
        assertThat(faltouUm.acertou()).isFalse();
        assertThat(faltouUm.motivos()).anyMatch(m -> m.contains("Diário"));
    }

    @Test
    void numeroEscritoDeJeitosDiferentesContaIgual() {
        // "R$ 279,90" = "R$279,90" = "279,90 reais"; "4.599,90" = "4599,90"; "2,1 kg" = "2,1kg"; sem acento = com acento.
        assertThat(Corretor.contem("O preço é R$279,90.", "279,90")).isTrue();
        assertThat(Corretor.contem("Sai por 279,90 reais", "R$ 279,90")).isTrue();
        assertThat(Corretor.contem("Custa R$ 4599,90", "4.599,90")).isTrue();
        assertThat(Corretor.contem("Pesa 2,1kg", "2,1 kg")).isTrue();
        assertThat(Corretor.contem("o Diario", "Diário")).isTrue();
        assertThat(Corretor.contem("CINCO ANOS de garantia", "cinco anos")).isTrue();
        assertThat(Corretor.contem("Custa R$ 27,90", "279,90")).isFalse();
    }
}
