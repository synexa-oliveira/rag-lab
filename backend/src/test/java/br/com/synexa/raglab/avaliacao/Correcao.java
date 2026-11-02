package br.com.synexa.raglab.avaliacao;

import java.util.List;

/** O resultado de corrigir uma pergunta: acertou ou não, e por quê. */
public record Correcao(String id, boolean acertou, List<String> motivos) {
}
