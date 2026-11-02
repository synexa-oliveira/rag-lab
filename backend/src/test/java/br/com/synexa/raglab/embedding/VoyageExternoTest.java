package br.com.synexa.raglab.embedding;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

import br.com.synexa.raglab.TestcontainersConfiguration;

/**
 * Chama a Voyage de verdade, gastando da cota grátis (1 chamada). Fora do build normal.
 * Rodar: ./mvnw test -Dtestes.excluidos= -Dgroups=externo
 * Sobe o Spring inteiro de propósito: prova também que a chave chega do .env da raiz.
 */
@Tag("externo")
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class VoyageExternoTest {

    @Autowired
    Embedder embedder;

    @Test
    void textosParecidosFicamMaisPertoQueTextosDiferentes() {
        List<float[]> v = embedder.vetorizar(List.of(
                "tênis leve para corrida de rua",
                "calçado para correr no asfalto",
                "prazo para devolver um produto com defeito"), TipoDeTexto.DOCUMENTO).vetores();

        assertThat(v).hasSize(3).allSatisfy(x -> assertThat(x).hasSize(1024));
        // Quase sem palavra em comum (só o "para"), os dois primeiros têm de ficar mais perto: é isso que a
        // busca "por sentido" usa. A Voyage devolve vetores de tamanho 1, então cosseno = produto escalar.
        assertThat(cosseno(v.get(0), v.get(1))).isGreaterThan(cosseno(v.get(0), v.get(2)) + 0.1);
    }

    static double cosseno(float[] a, float[] b) {
        double soma = 0;
        for (int i = 0; i < a.length; i++) {
            soma += a[i] * b[i];
        }
        return soma;
    }
}
