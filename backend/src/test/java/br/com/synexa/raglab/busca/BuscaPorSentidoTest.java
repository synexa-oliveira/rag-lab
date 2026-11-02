package br.com.synexa.raglab.busca;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.synexa.raglab.EmbedderFalso;
import br.com.synexa.raglab.TestcontainersConfiguration;
import br.com.synexa.raglab.CatalogoExemplo;
import br.com.synexa.raglab.indexacao.Reindexador;
import br.com.synexa.raglab.indexacao.Vetorizador;

/**
 * A busca por sentido contra um pgvector de verdade, com vetores escolhidos à mão para a distância
 * ser conhecida de antemão (sem Voyage):
 * - o tênis fica no eixo 0, igual à pergunta: distância 0;
 * - a meia fica a meio caminho entre os eixos 0 e 1: distância 1 - cos(45°) ≈ 0,293;
 * - o resto fica em eixos perpendiculares: distância 1.
 */
@Import({ TestcontainersConfiguration.class, EmbedderFalso.Configuracao.class })
@SpringBootTest
class BuscaPorSentidoTest {

    static final float[] PERGUNTA = EmbedderFalso.eixo(0);

    @Autowired
    BuscaPorSentido busca;

    @Autowired
    Reindexador reindexador;

    @Autowired
    Vetorizador vetorizador;

    @Autowired
    EmbedderFalso embedder;

    @Autowired
    JdbcClient banco;

    @BeforeEach
    void catalogoComVetoresConhecidos() {
        reindexador.reindexar(CatalogoExemplo.PASTA);
        embedder.zerar();
        embedder.vetorDe = texto -> {
            if (texto.startsWith("Tênis")) {
                return EmbedderFalso.eixo(0);
            }
            if (texto.startsWith("Meia")) {
                float[] meio = new float[1024];
                meio[0] = meio[1] = (float) Math.sqrt(0.5);
                return meio;
            }
            return EmbedderFalso.eixo(2);
        };
        vetorizador.vetorizar();
    }

    @Test
    void ordenaDoMaisPertoParaOMaisLonge() {
        List<TrechoEncontrado> achados = busca.buscar(PERGUNTA, 8);

        assertThat(achados).hasSize(6);
        assertThat(achados.get(0).chave()).isEqualTo("produto:EX-COR-001");
        assertThat(achados.get(0).distancia()).isCloseTo(0.0, within(1e-6));
        assertThat(achados.get(1).chave()).isEqualTo("produto:EX-COR-002");
        assertThat(achados.get(1).distancia()).isCloseTo(1 - Math.sqrt(0.5), within(1e-6));
        assertThat(achados.get(2).distancia()).isCloseTo(1.0, within(1e-6));
    }

    @Test
    void devolveSoAQuantidadePedida() {
        assertThat(busca.buscar(PERGUNTA, 2)).hasSize(2);
    }

    @Test
    void trechoSemVetorOuDeOutroModeloFicaDeFora() {
        banco.sql("update trecho set embedding = null, embedding_modelo = null where chave = 'produto:EX-COR-002'").update();
        banco.sql("update trecho set embedding_modelo = 'outro-modelo' where chave = 'produto:EX-COR-001'").update();

        List<TrechoEncontrado> achados = busca.buscar(PERGUNTA, 8);

        // O tênis tem o vetor mais perto, mas de outro modelo: comparar seria comparar réguas diferentes.
        assertThat(achados).extracting(TrechoEncontrado::chave)
                .hasSize(4)
                .doesNotContain("produto:EX-COR-001", "produto:EX-COR-002");
    }

    @Test
    void produtoVemComPrecoEEstoqueAtuaisDaColuna() {
        // Mudar o preço não muda o trecho nem o vetor; a busca tem de trazer o valor de agora.
        banco.sql("update produto set preco_centavos = 19990 where sku = 'EX-COR-001'").update();

        TrechoEncontrado tenis = busca.buscar(PERGUNTA, 1).getFirst();

        assertThat(tenis.titulo()).isEqualTo("Tênis Leve Asfalto");
        assertThat(tenis.precoCentavos()).isEqualTo(19990);
        assertThat(tenis.estoque()).isEqualTo(4);
        assertThat(tenis.texto()).startsWith("Tênis Leve Asfalto. Marca:");
    }

    @Test
    void trechoDePoliticaVemComOTituloDoDocumentoESemPreco() {
        TrechoEncontrado politica = busca.buscar(PERGUNTA, 8).stream()
                .filter(t -> t.chave().equals("documento:troca#prazo")).findFirst().orElseThrow();

        assertThat(politica.titulo()).isEqualTo("Política de troca");
        assertThat(politica.precoCentavos()).isNull();
        assertThat(politica.estoque()).isNull();
    }
}
