package br.com.synexa.raglab.atendimento;

/** Pergunta que nem chega a ser processada (vazia, longa demais). Vira 400 na rota. */
public class PerguntaInvalidaException extends RuntimeException {

    public PerguntaInvalidaException(String mensagem) {
        super(mensagem);
    }
}
