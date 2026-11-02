package br.com.synexa.raglab;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;

/** O esquema da migração V1 contra um Postgres com pgvector de verdade (Testcontainers). */
@Import(TestcontainersConfiguration.class)
@SpringBootTest
@Transactional
class EsquemaTest {

    @Autowired
    JdbcClient banco;

    @Test
    void buscaPorPalavraIgnoraAcento() {
        int doc = novoDocumento("Tênis de corrida com amortecimento");

        // Quem pergunta sem acento acha o texto com acento, e vice-versa.
        assertThat(acha(doc, "tenis | corrida")).isTrue();
        assertThat(acha(doc, "tênis")).isTrue();
    }

    @Test
    void trechoPrecisaDeExatamenteUmaOrigem() {
        assertThatThrownBy(() -> banco.sql("insert into trecho (chave, texto) values ('x', 'sem origem')").update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void colunaDeEmbeddingTem1024Dimensoes() {
        Integer dimensoes = banco.sql("""
                select atttypmod from pg_attribute
                where attrelid = 'trecho'::regclass and attname = 'embedding'""")
                .query(Integer.class).single();
        assertThat(dimensoes).isEqualTo(1024);
    }

    @Test
    void chaveDoTrechoEUnica() {
        int doc = novoDocumento("primeiro");

        // A avaliação aponta a fonte certa pela chave; duas iguais tornariam a nota ambígua.
        assertThatThrownBy(() -> banco.sql(
                "insert into trecho (documento_id, chave, texto) values (:d, 'documento:d#1', 'outro')")
                .param("d", doc).update())
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private int novoDocumento(String texto) {
        int doc = banco.sql("insert into documento (slug, tipo, titulo, conteudo) values ('d', 'faq', 't', :c) returning id")
                .param("c", texto).query(Integer.class).single();
        banco.sql("insert into trecho (documento_id, chave, texto) values (:d, 'documento:d#1', :t)")
                .param("d", doc).param("t", texto).update();
        return doc;
    }

    private boolean acha(int doc, String consulta) {
        return banco.sql("""
                select exists (select 1 from trecho
                where documento_id = :d and tsv @@ to_tsquery('portuguese', sem_acento(:q)))""")
                .param("d", doc).param("q", consulta).query(Boolean.class).single();
    }
}
