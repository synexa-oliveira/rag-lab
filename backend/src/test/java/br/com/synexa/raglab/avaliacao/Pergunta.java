package br.com.synexa.raglab.avaliacao;

import java.util.List;

/** Uma pergunta de avaliacao/perguntas.json (formato em avaliacao/README.md). */
public record Pergunta(String id, String texto, boolean armadilha, String criterioFontes,
        List<String> fontesEsperadas, List<List<String>> fatosEsperados) {
}
