package br.com.synexa.raglab.catalogo;

/** Dinheiro em centavos (padrão Synexa): R$ 279,90 é 27990. */
public record Produto(String sku, String nome, String marca, String categoria, int precoCentavos, int estoque,
        String descricao) {
}
