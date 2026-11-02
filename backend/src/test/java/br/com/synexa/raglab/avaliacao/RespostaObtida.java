package br.com.synexa.raglab.avaliacao;

import java.util.List;

/** Os campos da resposta do servidor que a correção usa. */
public record RespostaObtida(boolean encontrado, String resposta, List<String> chavesCitadas) {
}
