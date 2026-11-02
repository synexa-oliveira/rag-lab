package br.com.synexa.raglab.catalogo;

/**
 * Uma política ou página de FAQ, em Markdown.
 *
 * @param slug     o nome do arquivo sem o ".md"; não muda entre importações
 * @param tipo     "politica" ou "faq", conforme a pasta
 * @param conteudo o texto inteiro, com as seções "## " que o Recortador separa
 */
public record Documento(String slug, String tipo, String titulo, String conteudo) {
}
