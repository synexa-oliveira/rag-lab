package br.com.synexa.raglab.indexacao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.synexa.raglab.EmbedderFalso;
import br.com.synexa.raglab.TestcontainersConfiguration;

/**
 * A vetorização contra um Postgres de verdade, com um Embedder falso: não gasta a cota da Voyage
 * e deixa simular o que dá errado no meio (falha num grupo, reindexação no meio, clique duplo).
 * Grupos de 2 trechos para o catálogo de exemplo (6 trechos) virar 3 gravações.
 */
@Import({ TestcontainersConfiguration.class, EmbedderFalso.Configuracao.class })
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "raglab.vetorizacao.trechos-por-gravacao=2")
class VetorizadorTest {

    @Autowired
    Vetorizador vetorizador;

    @Autowired
    Reindexador reindexador;

    @Autowired
    EmbedderFalso embedder;

    @Autowired
    JdbcClient banco;

    @LocalServerPort
    int porta;

    @BeforeEach
    void bancoSemVetor() {
        reindexador.reindexar(ReindexadorTest.EXEMPLO); // 6 trechos, todos sem vetor
        embedder.zerar();
    }

    @Test
    void preencheTodosOsTrechosEGuardaOModeloQueGerouOVetor() {
        ResumoVetorizacao resumo = vetorizador.vetorizar();

        assertThat(resumo.vetorizados()).isEqualTo(6);
        assertThat(resumo.tokens()).isEqualTo(6);
        assertThat(embedder.chamadas).hasSize(3);
        assertThat(contar("embedding is not null and embedding_modelo = 'falso-1'")).isEqualTo(6);
    }

    @Test
    void rodarDeNovoNaoGastaCotaComOQueJaTemVetor() {
        vetorizador.vetorizar();
        embedder.chamadas.clear();

        ResumoVetorizacao segunda = vetorizador.vetorizar();

        assertThat(segunda.vetorizados()).isZero();
        assertThat(embedder.chamadas).isEmpty();
    }

    @Test
    void falhaNoMeioDeixaGravadoOQueJaVoltouEARodadaSeguinteContinua() {
        embedder.falharNaChamada = 2;

        assertThatThrownBy(() -> vetorizador.vetorizar()).hasMessageContaining("fora do ar");
        assertThat(contar("embedding is not null")).isEqualTo(2);

        embedder.chamadas.clear();
        embedder.falharNaChamada = -1;
        assertThat(vetorizador.vetorizar().vetorizados()).isEqualTo(4);
        assertThat(embedder.chamadas).hasSize(2);
    }

    @Test
    void textoQueMudouDuranteAChamadaNaoRecebeOVetorDoTextoVelho() {
        String chave = banco.sql("select chave from trecho order by id limit 1").query(String.class).single();
        // Simula uma reindexação que entra enquanto a Voyage responde.
        embedder.duranteAChamada = () -> banco.sql("update trecho set texto = 'texto novo' where chave = :c")
                .param("c", chave).update();

        ResumoVetorizacao resumo = vetorizador.vetorizar();

        assertThat(resumo.ignorados()).isEqualTo(1);
        assertThat(banco.sql("select embedding is null from trecho where chave = :c").param("c", chave)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void vetorDeOutroModeloEhRefeito() {
        vetorizador.vetorizar();
        banco.sql("update trecho set embedding_modelo = 'modelo-velho'").update();
        embedder.chamadas.clear();

        // Vetores de modelos diferentes não se comparam: misturar estragaria a busca sem erro nenhum.
        assertThat(vetorizador.vetorizar().vetorizados()).isEqualTo(6);
    }

    @Test
    void segundaVetorizacaoAoMesmoTempoRecebe409() {
        int[] status = new int[1];
        embedder.duranteAChamada = () -> status[0] = postar("/api/vetorizar").statusCode();

        HttpResponse<String> primeira = postar("/api/vetorizar");

        assertThat(status[0]).isEqualTo(409);
        assertThat(primeira.statusCode()).isEqualTo(200);
        assertThat(primeira.body()).contains("\"vetorizados\":6");
    }

    private HttpResponse<String> postar(String caminho) {
        try {
            return HttpClient.newHttpClient().send(
                    HttpRequest.newBuilder(URI.create("http://localhost:" + porta + caminho))
                            .POST(HttpRequest.BodyPublishers.noBody()).build(),
                    HttpResponse.BodyHandlers.ofString());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private int contar(String condicao) {
        return banco.sql("select count(*) from trecho where " + condicao).query(Integer.class).single();
    }
}
