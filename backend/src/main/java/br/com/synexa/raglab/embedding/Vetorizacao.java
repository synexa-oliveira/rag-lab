package br.com.synexa.raglab.embedding;

import java.util.List;

/**
 * O que volta de uma vetorização.
 *
 * @param vetores um por texto, na mesma ordem da entrada
 * @param tokens  quantos tokens a Voyage contou de fato (somando os lotes); é o número que
 *                gasta a cota, e o que a estimativa tenta adivinhar antes da chamada
 */
public record Vetorizacao(List<float[]> vetores, int tokens) {
}
