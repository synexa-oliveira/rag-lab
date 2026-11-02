package br.com.synexa.raglab.catalogo;

import java.util.List;

/** Tudo o que está em dados/, já lido e validado. */
public record Catalogo(List<Produto> produtos, List<Documento> documentos) {
}
