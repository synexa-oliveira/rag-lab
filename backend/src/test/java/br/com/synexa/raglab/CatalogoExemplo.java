package br.com.synexa.raglab;

import java.nio.file.Path;

/**
 * O catálogo pequeno dos testes: 2 produtos (tênis em estoque, meia esgotada), a política de
 * troca (introdução + 2 seções) e 1 pergunta do FAQ = 6 trechos.
 */
public final class CatalogoExemplo {

    public static final Path PASTA = Path.of("src/test/resources/catalogo-exemplo");

    private CatalogoExemplo() {
    }
}
