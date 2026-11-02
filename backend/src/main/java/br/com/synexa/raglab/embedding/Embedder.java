package br.com.synexa.raglab.embedding;

import java.util.List;

/**
 * Transforma texto em vetor (embedding): uma lista de números em que textos de sentido
 * parecido ficam perto um do outro. É uma interface nossa para trocar de provedor só por
 * configuração (docs/02-arquitetura.md, seção 3).
 */
public interface Embedder {

    /** Um vetor por texto, na mesma ordem da entrada, e os tokens que a chamada gastou. */
    Vetorizacao vetorizar(List<String> textos, TipoDeTexto tipo);

    /**
     * Qual modelo gera os vetores. Vetores de modelos diferentes não se comparam: a distância
     * entre eles não quer dizer nada. Por isso o banco guarda o modelo junto de cada vetor.
     */
    String modelo();
}
