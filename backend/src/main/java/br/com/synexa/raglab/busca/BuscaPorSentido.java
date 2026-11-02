package br.com.synexa.raglab.busca;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import br.com.synexa.raglab.embedding.Embedder;
import br.com.synexa.raglab.embedding.Vetores;

/**
 * Degrau 1 do desenho: acha os trechos de sentido mais parecido com a pergunta, e nada mais.
 * Sem busca por palavra e sem filtro de preço ou estoque (isso é a Fase 3).
 *
 * O operador {@code <=>} do pgvector é a distância de cosseno: 0 quando os dois vetores apontam
 * para o mesmo lado, 1 quando não têm nada em comum. A busca é exata (compara com todos os
 * trechos, sem índice): com 220 trechos leva menos de um milissegundo (desenho, seção 5).
 */
@Service
public class BuscaPorSentido {

    private final JdbcClient banco;
    private final Embedder embedder;

    public BuscaPorSentido(JdbcClient banco, Embedder embedder) {
        this.banco = banco;
        this.embedder = embedder;
    }

    /** O vetor da pergunta vem de fora, para o tempo da Voyage e o da busca serem medidos separados. */
    public List<TrechoEncontrado> buscar(float[] vetorDaPergunta, int quantos) {
        // O join traz o preço e o estoque de AGORA: eles não estão no texto vetorizado.
        // Só vetor do modelo atual: vetores de modelos diferentes não se comparam.
        return banco.sql("""
                select t.chave, t.texto,
                       t.embedding <=> cast(:pergunta as vector) as distancia,
                       coalesce(p.nome, d.titulo) as titulo,
                       p.preco_centavos, p.estoque
                from trecho t
                left join produto p on p.id = t.produto_id
                left join documento d on d.id = t.documento_id
                where t.embedding_modelo = :modelo
                order by distancia
                limit :quantos""")
                .param("pergunta", Vetores.paraSql(vetorDaPergunta))
                .param("modelo", embedder.modelo())
                .param("quantos", quantos)
                .query(TrechoEncontrado.class).list();
    }
}
