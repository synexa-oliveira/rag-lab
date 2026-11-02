package br.com.synexa.raglab.indexacao;

/** Quanto foi gravado numa reindexação. */
public record Resumo(int produtos, int documentos, int trechos) {
}
