package br.com.synexa.raglab.atendimento;

import java.util.ArrayList;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

import br.com.synexa.raglab.atendimento.RespostaDoChat.Fonte;
import br.com.synexa.raglab.atendimento.RespostaDoChat.Tempos;
import br.com.synexa.raglab.atendimento.RespostaDoChat.TrechoNaResposta;
import br.com.synexa.raglab.busca.BuscaPorSentido;
import br.com.synexa.raglab.busca.TrechoEncontrado;
import br.com.synexa.raglab.embedding.Embedder;
import br.com.synexa.raglab.embedding.TipoDeTexto;
import br.com.synexa.raglab.geracao.GeradorDeResposta;
import br.com.synexa.raglab.geracao.RespostaGerada;

/**
 * O caminho de uma pergunta no degrau 1 (desenho, seção 6, sem o passo de interpretar):
 * 1. a pergunta vira vetor na Voyage, como "query";
 * 2. o banco devolve os trechos de sentido mais parecido;
 * 3. o Claude escreve a resposta só com esses trechos e diz quais usou.
 * Cada etapa é cronometrada à parte, para a tela mostrar onde o tempo foi.
 */
@Service
public class Atendente {

    static final int TAMANHO_MAXIMO = 500;

    private final Embedder embedder;
    private final BuscaPorSentido busca;
    private final GeradorDeResposta gerador;
    private final JdbcClient banco;
    private final int quantosTrechos;

    public Atendente(Embedder embedder, BuscaPorSentido busca, GeradorDeResposta gerador, JdbcClient banco,
            @Value("${raglab.busca.trechos:8}") int quantosTrechos) {
        this.embedder = embedder;
        this.busca = busca;
        this.gerador = gerador;
        this.banco = banco;
        this.quantosTrechos = quantosTrechos;
    }

    public RespostaDoChat responder(String pergunta) {
        String texto = pergunta == null ? "" : pergunta.strip();
        if (texto.isEmpty()) {
            throw new PerguntaInvalidaException("a pergunta está vazia");
        }
        if (texto.length() > TAMANHO_MAXIMO) {
            // Pergunta de cliente cabe nisso; mais que isso é colar texto, e cada caractere gasta cota.
            throw new PerguntaInvalidaException("a pergunta passou de " + TAMANHO_MAXIMO + " caracteres");
        }
        if (semVetor()) {
            return new RespostaDoChat(false, "O catálogo ainda não tem vetores: rode POST /api/vetorizar.",
                    List.of(), List.of(), new Tempos(0, 0, 0, 0), 0);
        }

        long inicio = System.nanoTime();
        float[] vetor = embedder.vetorizar(List.of(texto), TipoDeTexto.PERGUNTA).vetores().getFirst();
        long depoisDoVetor = System.nanoTime();
        List<TrechoEncontrado> trechos = busca.buscar(vetor, quantosTrechos);
        long depoisDaBusca = System.nanoTime();
        RespostaGerada gerada = gerador.responder(texto, trechos);
        long fim = System.nanoTime();

        return new RespostaDoChat(gerada.encontrado(), gerada.resposta(), fontes(gerada, trechos),
                trechosNaResposta(gerada, trechos),
                new Tempos(ms(depoisDoVetor - inicio), ms(depoisDaBusca - depoisDoVetor),
                        ms(fim - depoisDaBusca), ms(fim - inicio)),
                gerada.tokensDeContexto());
    }

    private boolean semVetor() {
        return banco.sql("select not exists (select 1 from trecho where embedding_modelo = :modelo)")
                .param("modelo", embedder.modelo()).query(Boolean.class).single();
    }

    /** As citações são números de 1 a N na ordem em que os trechos foram entregues ao Claude. */
    private static List<Fonte> fontes(RespostaGerada gerada, List<TrechoEncontrado> trechos) {
        List<Fonte> fontes = new ArrayList<>();
        for (int n : gerada.citacoes()) {
            TrechoEncontrado t = trechos.get(n - 1);
            fontes.add(new Fonte(n, t.chave(), t.titulo(), t.precoCentavos(), t.estoque()));
        }
        return fontes;
    }

    private static List<TrechoNaResposta> trechosNaResposta(RespostaGerada gerada, List<TrechoEncontrado> trechos) {
        List<TrechoNaResposta> lista = new ArrayList<>();
        for (int i = 0; i < trechos.size(); i++) {
            TrechoEncontrado t = trechos.get(i);
            lista.add(new TrechoNaResposta(i + 1, t.chave(), t.titulo(), t.distancia(), t.precoCentavos(),
                    t.estoque(), gerada.citacoes().contains(i + 1)));
        }
        return lista;
    }

    private static long ms(long nanos) {
        return nanos / 1_000_000;
    }
}
