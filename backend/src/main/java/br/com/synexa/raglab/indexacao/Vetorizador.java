package br.com.synexa.raglab.indexacao;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import br.com.synexa.raglab.embedding.Embedder;
import br.com.synexa.raglab.embedding.TipoDeTexto;
import br.com.synexa.raglab.embedding.Vetores;
import br.com.synexa.raglab.embedding.Vetorizacao;

/**
 * Dá vetor aos trechos que ainda não têm (ou que têm vetor de outro modelo).
 *
 * Separado do Reindexador de propósito: reindexar é uma transação de 2 segundos, e vetorizar leva
 * mais de um minuto esperando o limite da Voyage. Segurar uma transação aberta esse tempo
 * travaria o banco. Aqui, cada grupo é gravado assim que a Voyage responde: se cair no meio, o
 * que voltou fica, e rodar de novo continua de onde parou sem gastar cota com o que já tem vetor.
 */
@Service
public class Vetorizador {

    private final JdbcClient banco;
    private final Embedder embedder;
    private final int trechosPorGravacao;
    private final AtomicBoolean emAndamento = new AtomicBoolean(false);

    public Vetorizador(JdbcClient banco, Embedder embedder,
            @Value("${raglab.vetorizacao.trechos-por-gravacao:40}") int trechosPorGravacao) {
        this.banco = banco;
        this.embedder = embedder;
        this.trechosPorGravacao = trechosPorGravacao;
    }

    record Pendente(String chave, String texto) {
    }

    public ResumoVetorizacao vetorizar() {
        // Uma por vez: duas vetorizações juntas leriam os mesmos pendentes e pagariam os mesmos tokens.
        if (!emAndamento.compareAndSet(false, true)) {
            throw new VetorizacaoEmAndamentoException();
        }
        try {
            return vetorizarPendentes();
        } finally {
            emAndamento.set(false);
        }
    }

    private ResumoVetorizacao vetorizarPendentes() {
        long inicio = System.currentTimeMillis();
        String modelo = embedder.modelo();
        List<Pendente> pendentes = banco.sql("""
                select chave, texto from trecho
                where embedding is null or embedding_modelo is distinct from :modelo
                order by id""")
                .param("modelo", modelo)
                .query(Pendente.class).list();

        int vetorizados = 0;
        int tokens = 0;
        for (int i = 0; i < pendentes.size(); i += trechosPorGravacao) {
            List<Pendente> grupo = pendentes.subList(i, Math.min(i + trechosPorGravacao, pendentes.size()));
            Vetorizacao v = embedder.vetorizar(grupo.stream().map(Pendente::texto).toList(), TipoDeTexto.DOCUMENTO);
            tokens += v.tokens();
            for (int j = 0; j < grupo.size(); j++) {
                vetorizados += gravar(grupo.get(j), v.vetores().get(j), modelo);
            }
        }
        return new ResumoVetorizacao(vetorizados, pendentes.size() - vetorizados, tokens,
                System.currentTimeMillis() - inicio);
    }

    /**
     * Grava só se o trecho ainda tem o MESMO texto que foi vetorizado. Se uma reindexação entrou
     * enquanto a Voyage respondia, o texto mudou: gravar pela chave poria o vetor do texto velho
     * no texto novo, e a busca erraria sem aviso. Nesse caso nada é gravado (devolve 0).
     */
    private int gravar(Pendente trecho, float[] vetor, String modelo) {
        return banco.sql("""
                update trecho set embedding = cast(:vetor as vector), embedding_modelo = :modelo
                where chave = :chave and texto = :texto
                  and (embedding is null or embedding_modelo is distinct from :modelo)""")
                .param("vetor", Vetores.paraSql(vetor))
                .param("modelo", modelo)
                .param("chave", trecho.chave())
                .param("texto", trecho.texto())
                .update();
    }
}
