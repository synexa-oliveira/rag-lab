package br.com.synexa.raglab.catalogo;

import java.nio.file.Path;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param pasta onde está o catálogo (dados/ na raiz do projeto). Fica como texto de propósito:
 *              num servidor web, o Spring converte um Path relativo ("../dados") como caminho
 *              do site, não do disco, e o servidor nem sobe.
 */
@ConfigurationProperties("raglab.catalogo")
public record CatalogoConfig(String pasta) {

    public Path caminho() {
        return Path.of(pasta);
    }
}
