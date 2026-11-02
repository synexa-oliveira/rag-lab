package br.com.synexa.raglab.indexacao;

/**
 * O pedaço de texto que a busca encontra. Vem de um produto (sku preenchido) ou de uma seção de
 * documento (slugDocumento preenchido), nunca dos dois.
 *
 * @param chave estável entre importações: "produto:SKU" ou "documento:slug#secao"
 */
public record Trecho(String chave, String sku, String slugDocumento, String texto) {
}
