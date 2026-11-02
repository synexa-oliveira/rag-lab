package br.com.synexa.raglab.atendimento;

import java.util.List;

/**
 * O que a rota /api/perguntas devolve: a resposta, as fontes citadas e, para a tela mostrar o
 * porquê, todos os trechos que a busca trouxe e o tempo de cada etapa.
 */
public record RespostaDoChat(boolean encontrado, String resposta, List<Fonte> fontes,
        List<TrechoNaResposta> trechos, Tempos tempos, long tokensDeContexto) {

    /** Um trecho citado pela resposta. {@code n} é o número que o Claude usou para citar. */
    public record Fonte(int n, String chave, String titulo, Integer precoCentavos, Integer estoque) {
    }

    /** Um dos trechos que a busca trouxe, citado ou não. */
    public record TrechoNaResposta(int n, String chave, String titulo, double distancia,
            Integer precoCentavos, Integer estoque, boolean citado) {
    }

    /** Milissegundos de cada etapa: vetor da pergunta (Voyage), busca (banco), resposta (Claude). */
    public record Tempos(long vetorMs, long buscaMs, long respostaMs, long totalMs) {
    }
}
