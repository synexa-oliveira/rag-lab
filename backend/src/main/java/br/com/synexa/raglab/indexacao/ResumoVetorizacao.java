package br.com.synexa.raglab.indexacao;

/**
 * O que uma vetorização fez.
 *
 * @param vetorizados trechos que ganharam vetor
 * @param ignorados   trechos cujo texto mudou enquanto a Voyage respondia (ficam para a próxima)
 * @param tokens      tokens reais gastos da cota da Voyage
 * @param duracaoMs   tempo total, quase todo esperando o limite por minuto
 */
public record ResumoVetorizacao(int vetorizados, int ignorados, int tokens, long duracaoMs) {
}
