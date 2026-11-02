package br.com.synexa.raglab.busca;

/**
 * Um trecho que a busca trouxe.
 *
 * @param chave         a chave estável (produto:SKU ou documento:slug#secao)
 * @param texto         o que foi vetorizado; é o que o Claude vai ler
 * @param distancia     distância de cosseno até a pergunta: 0 = mesmo sentido, 1 = nada a ver
 * @param titulo        nome do produto ou título do documento
 * @param precoCentavos preço ATUAL, da coluna (null em trecho de documento)
 * @param estoque       estoque ATUAL, da coluna (null em trecho de documento)
 */
public record TrechoEncontrado(String chave, String texto, double distancia, String titulo,
        Integer precoCentavos, Integer estoque) {
}
