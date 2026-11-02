package br.com.synexa.raglab.embedding;

public class VoyageException extends RuntimeException {

    public VoyageException(String mensagem) {
        super(mensagem);
    }

    public VoyageException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
