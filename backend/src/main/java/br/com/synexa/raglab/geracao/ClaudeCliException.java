package br.com.synexa.raglab.geracao;

public class ClaudeCliException extends RuntimeException {

    public ClaudeCliException(String mensagem) {
        super(mensagem);
    }

    public ClaudeCliException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
