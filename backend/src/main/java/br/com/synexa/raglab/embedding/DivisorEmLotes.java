package br.com.synexa.raglab.embedding;

import java.util.ArrayList;
import java.util.List;

/**
 * Junta os textos em lotes que caibam no limite de tokens da Voyage.
 *
 * O número exato de tokens só a Voyage sabe, e só depois da chamada. Antes dela vale uma
 * estimativa, feita para cima de propósito: medido em 31/10, o português deu 3,14 caracteres por
 * token; contar 2,5 deixa 25% de folga (docs/fases/fase-2.md).
 */
public final class DivisorEmLotes {

    static final double CARACTERES_POR_TOKEN = 2.5;

    private DivisorEmLotes() {
    }

    public static int estimarTokens(String texto) {
        return (int) Math.ceil(texto.length() / CARACTERES_POR_TOKEN);
    }

    /** Lotes na ordem da entrada: concatenar os lotes devolve a lista original. */
    public static List<List<String>> dividir(List<String> textos, int tokensPorLote) {
        List<List<String>> lotes = new ArrayList<>();
        List<String> atual = new ArrayList<>();
        int tokensDoAtual = 0;
        for (String texto : textos) {
            int tokens = estimarTokens(texto);
            if (tokens > tokensPorLote) {
                throw new VoyageException("um texto de " + tokens + " tokens estimados não cabe num lote de "
                        + tokensPorLote + ": \"" + texto.substring(0, Math.min(40, texto.length())) + "…\"");
            }
            if (tokensDoAtual + tokens > tokensPorLote) {
                lotes.add(atual);
                atual = new ArrayList<>();
                tokensDoAtual = 0;
            }
            atual.add(texto);
            tokensDoAtual += tokens;
        }
        if (!atual.isEmpty()) {
            lotes.add(atual);
        }
        return lotes;
    }
}
