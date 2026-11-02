package br.com.synexa.raglab.indexacao;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;

import br.com.synexa.raglab.TestcontainersConfiguration;

/** A importação contra um Postgres de verdade (Testcontainers). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ReindexadorTest {

    static final Path EXEMPLO = Path.of("src/test/resources/catalogo-exemplo");

    @Autowired
    Reindexador reindexador;

    @Autowired
    JdbcClient banco;

    @Test
    void importarDuasVezesDaOMesmoBanco() {
        Resumo primeira = reindexador.reindexar(EXEMPLO);
        Resumo segunda = reindexador.reindexar(EXEMPLO);

        // 2 produtos; trechos = 2 de produto + 3 da política (introdução + 2 seções) + 1 do FAQ.
        assertThat(primeira).isEqualTo(new Resumo(2, 2, 6));
        assertThat(segunda).isEqualTo(primeira);
        assertThat(contar("produto")).isEqualTo(2);
        assertThat(contar("trecho")).isEqualTo(6);
    }

    @Test
    void trechoFicaLigadoAOrigemCertaEAchavelSemAcento() {
        reindexador.reindexar(EXEMPLO);

        String sku = banco.sql("""
                select p.sku from trecho t join produto p on p.id = t.produto_id
                where t.chave = 'produto:EX-COR-001'""").query(String.class).single();
        assertThat(sku).isEqualTo("EX-COR-001");

        String slug = banco.sql("""
                select d.slug from trecho t join documento d on d.id = t.documento_id
                where t.chave = 'documento:troca#prazo'""").query(String.class).single();
        assertThat(slug).isEqualTo("troca");

        // A coluna tsv foi calculada no insert: "tenis", sem acento, acha o "Tênis".
        String achou = banco.sql("""
                select chave from trecho where tsv @@ to_tsquery('portuguese', sem_acento('tenis'))""")
                .query(String.class).single();
        assertThat(achou).isEqualTo("produto:EX-COR-001");
    }

    private int contar(String tabela) {
        return banco.sql("select count(*) from " + tabela).query(Integer.class).single();
    }
}
