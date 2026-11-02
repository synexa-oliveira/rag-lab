package br.com.synexa.raglab.indexacao;

import java.nio.file.Path;
import java.sql.Types;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import br.com.synexa.raglab.catalogo.Catalogo;
import br.com.synexa.raglab.catalogo.CatalogoConfig;
import br.com.synexa.raglab.catalogo.Documento;
import br.com.synexa.raglab.catalogo.LeitorDeCatalogo;
import br.com.synexa.raglab.catalogo.Produto;

/**
 * Deixa o banco igual à pasta dados/: lê, valida, recorta, apaga o que havia e grava tudo de novo.
 *
 * Tudo numa transação só (@Transactional): se qualquer insert falhar, o Postgres desfaz também o
 * "apagar", e o banco fica como estava. É o BEGIN TRAN / COMMIT do SQL Server, feito pelo Spring.
 *
 * Na Fase 1 os trechos ficam sem vetor (embedding nulo); a Fase 2 preenche.
 */
@Service
public class Reindexador {

    private final JdbcClient banco;
    private final CatalogoConfig config;

    public Reindexador(JdbcClient banco, CatalogoConfig config) {
        this.banco = banco;
        this.config = config;
    }

    @Transactional
    public Resumo reindexar() {
        return reindexar(config.caminho());
    }

    @Transactional
    public Resumo reindexar(Path pasta) {
        // Ler e recortar ANTES de apagar: um arquivo com defeito para aqui, com o banco intacto.
        Catalogo catalogo = LeitorDeCatalogo.ler(pasta);
        List<Trecho> trechos = Recortador.recortar(catalogo);

        banco.sql("delete from trecho").update();
        banco.sql("delete from produto").update();
        banco.sql("delete from documento").update();

        Map<String, Integer> idPorSku = new HashMap<>();
        for (Produto p : catalogo.produtos()) {
            idPorSku.put(p.sku(), banco.sql("""
                    insert into produto (sku, nome, descricao, categoria, marca, preco_centavos, estoque)
                    values (:sku, :nome, :descricao, :categoria, :marca, :preco, :estoque) returning id""")
                    .param("sku", p.sku()).param("nome", p.nome()).param("descricao", p.descricao())
                    .param("categoria", p.categoria()).param("marca", p.marca())
                    .param("preco", p.precoCentavos()).param("estoque", p.estoque())
                    .query(Integer.class).single());
        }

        Map<String, Integer> idPorSlug = new HashMap<>();
        for (Documento d : catalogo.documentos()) {
            idPorSlug.put(d.slug(), banco.sql("""
                    insert into documento (slug, tipo, titulo, conteudo)
                    values (:slug, :tipo, :titulo, :conteudo) returning id""")
                    .param("slug", d.slug()).param("tipo", d.tipo()).param("titulo", d.titulo())
                    .param("conteudo", d.conteudo())
                    .query(Integer.class).single());
        }

        for (Trecho t : trechos) {
            banco.sql("""
                    insert into trecho (chave, produto_id, documento_id, texto)
                    values (:chave, :produto, :documento, :texto)""")
                    .param("chave", t.chave())
                    .param("produto", t.sku() == null ? null : idPorSku.get(t.sku()), Types.INTEGER)
                    .param("documento", t.slugDocumento() == null ? null : idPorSlug.get(t.slugDocumento()),
                            Types.INTEGER)
                    .param("texto", t.texto())
                    .update();
        }

        return new Resumo(catalogo.produtos().size(), catalogo.documentos().size(), trechos.size());
    }
}
