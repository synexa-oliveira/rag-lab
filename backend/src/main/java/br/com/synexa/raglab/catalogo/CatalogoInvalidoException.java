package br.com.synexa.raglab.catalogo;

/** O catálogo em dados/ tem um defeito; a mensagem diz qual arquivo e o que corrigir. */
public class CatalogoInvalidoException extends RuntimeException {

    public CatalogoInvalidoException(String mensagem) {
        super(mensagem);
    }

    public CatalogoInvalidoException(String mensagem, Throwable causa) {
        super(mensagem, causa);
    }
}
