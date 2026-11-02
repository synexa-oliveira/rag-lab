package br.com.synexa.raglab.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

class DivisorEmLotesTest {

    @Test
    void estimaPorCimaUmTokenACadaDoisCaracteresEMeio() {
        // Medido em 31/10: 3,14 caracteres por token em português. 2,5 deixa 25% de folga.
        assertThat(DivisorEmLotes.estimarTokens("abcde")).isEqualTo(2);
        assertThat(DivisorEmLotes.estimarTokens("abcdef")).isEqualTo(3); // 2,4 arredonda para cima
        assertThat(DivisorEmLotes.estimarTokens("")).isZero();
    }

    @Test
    void juntaTextosAteOTetoDoLoteSemMudarAOrdem() {
        String dez = "x".repeat(10); // 4 tokens estimados

        List<List<String>> lotes = DivisorEmLotes.dividir(List.of(dez + "1", dez + "2", dez + "3"), 10);

        // 11 caracteres = 5 tokens; dois cabem em 10, o terceiro vai para outro lote.
        assertThat(lotes).containsExactly(List.of(dez + "1", dez + "2"), List.of(dez + "3"));
    }

    @Test
    void textoMaiorQueOLoteInteiroEhErroClaro() {
        assertThatThrownBy(() -> DivisorEmLotes.dividir(List.of("curto", "x".repeat(100)), 10))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("40")   // tokens estimados do texto
                .hasMessageContaining("10");  // teto do lote
    }

    @Test
    void listaVaziaNaoTemLote() {
        assertThat(DivisorEmLotes.dividir(List.of(), 10)).isEmpty();
    }
}
