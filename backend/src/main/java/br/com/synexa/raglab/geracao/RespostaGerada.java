package br.com.synexa.raglab.geracao;

import java.util.List;

/**
 * A resposta no formato fixo que o gerador devolve.
 *
 * @param encontrado       false quando os trechos não respondem: a resposta certa das armadilhas
 * @param resposta         o texto para o cliente
 * @param citacoes         os números (1, 2, 3...) dos trechos usados, já conferidos
 * @param tokensDeContexto o que o modelo leu antes de responder
 * @param duracaoMs        tempo da chamada
 */
public record RespostaGerada(boolean encontrado, String resposta, List<Integer> citacoes,
        long tokensDeContexto, long duracaoMs) {
}
