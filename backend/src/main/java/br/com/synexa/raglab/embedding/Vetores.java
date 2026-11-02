package br.com.synexa.raglab.embedding;

/** Conversa entre o vetor do Java e a coluna vector do pgvector. */
public final class Vetores {

    private Vetores() {
    }

    /**
     * O pgvector aceita o vetor como texto, "[0.1,0.2,...]", e converte com cast(... as vector).
     * Assim não precisamos de biblioteca do pgvector para Java só para isto.
     */
    public static String paraSql(float[] vetor) {
        StringBuilder sb = new StringBuilder(vetor.length * 10).append('[');
        for (int i = 0; i < vetor.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vetor[i]);
        }
        return sb.append(']').toString();
    }
}
