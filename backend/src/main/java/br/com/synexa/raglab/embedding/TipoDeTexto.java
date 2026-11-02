package br.com.synexa.raglab.embedding;

/**
 * A Voyage calcula o vetor de um jeito para a pergunta e de outro para o trecho guardado, e a
 * busca fica melhor assim. Trocar os dois é um erro clássico que não dá erro: só piora a busca.
 */
public enum TipoDeTexto {
    PERGUNTA("query"),
    DOCUMENTO("document");

    private final String valorNaApi;

    TipoDeTexto(String valorNaApi) {
        this.valorNaApi = valorNaApi;
    }

    public String valorNaApi() {
        return valorNaApi;
    }
}
