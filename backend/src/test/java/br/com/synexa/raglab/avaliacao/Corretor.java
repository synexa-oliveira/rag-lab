package br.com.synexa.raglab.avaliacao;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/**
 * Corrige pelas regras do desenho (seção 8), olhando os CAMPOS da resposta:
 * - armadilha: acerta só com encontrado = false (inventar reprova, sem compensação);
 * - normal: encontrado = true, citou a fonte esperada (uma ou todas, conforme a pergunta) e, de
 *   cada grupo de fatos, pelo menos um texto aparece na resposta.
 * Só vale para as 15. As do Henrique não têm nota automática: quem julga é ele.
 */
public final class Corretor {

    private Corretor() {
    }

    public static Correcao corrigir(Pergunta pergunta, RespostaObtida resposta) {
        List<String> motivos = new ArrayList<>();
        if (pergunta.armadilha()) {
            if (resposta.encontrado()) {
                motivos.add("inventou: a resposta não está no catálogo, mas veio encontrado = true");
            }
            return new Correcao(pergunta.id(), motivos.isEmpty(), motivos);
        }

        if (!resposta.encontrado()) {
            motivos.add("disse que não encontrou (encontrado = false)");
        }
        List<String> citadasEsperadas = pergunta.fontesEsperadas().stream()
                .filter(resposta.chavesCitadas()::contains).toList();
        if (pergunta.criterioFontes().equals("todas")) {
            for (String esperada : pergunta.fontesEsperadas()) {
                if (!citadasEsperadas.contains(esperada)) {
                    motivos.add("não citou a fonte " + esperada);
                }
            }
        } else if (citadasEsperadas.isEmpty()) {
            motivos.add("não citou nenhuma fonte esperada " + pergunta.fontesEsperadas());
        }
        for (List<String> grupo : pergunta.fatosEsperados()) {
            if (grupo.stream().noneMatch(fato -> contem(resposta.resposta(), fato))) {
                motivos.add("faltou o fato " + grupo);
            }
        }
        return new Correcao(pergunta.id(), motivos.isEmpty(), motivos);
    }

    /** O fato aparece na resposta, sem diferenciar maiúscula, acento, espaço ou o jeito de escrever o número. */
    static boolean contem(String resposta, String fato) {
        return normalizar(resposta).contains(normalizar(fato));
    }

    private static String normalizar(String texto) {
        return Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase()
                .replace("r$", "")
                .replaceAll("(?<=\\d)\\.(?=\\d{3})", "") // 4.599,90 -> 4599,90
                .replaceAll("\\s+", "");
    }
}
