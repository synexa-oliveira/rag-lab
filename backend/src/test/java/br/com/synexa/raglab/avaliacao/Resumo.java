package br.com.synexa.raglab.avaliacao;

import java.util.List;

import br.com.synexa.raglab.avaliacao.RodadaDeAvaliacao.Resultado;
import tools.jackson.databind.JsonNode;

/** O resumo legível de uma rodada (avaliacao/rodadas/*.md). Cada grupo só aparece se rodou. */
final class Resumo {

    private Resumo() {
    }

    static String escrever(String carimbo, List<Resultado> nossas, List<Resultado> filtro,
            List<Resultado> doHenrique) {
        StringBuilder md = new StringBuilder()
                .append("# Rodada ").append(carimbo).append(" — degrau 1 (só busca por sentido)\n");
        if (!nossas.isEmpty()) {
            as15(md, nossas);
        }
        if (!filtro.isEmpty()) {
            md.append("\n## As de filtro (mais de 8 candidatos)\n\n")
                    .append("**").append(filtro.stream().filter(Resumo::acertou).count()).append(" de ")
                    .append(filtro.size()).append("** — escritas depois da rodada 1 para provar o filtro da F3: ")
                    .append("muitos produtos parecem certos pelo sentido, só 1 a 3 passam no preço e no estoque.\n\n");
            tabela(md, filtro);
            for (Resultado r : filtro) {
                detalhe(md, r, null);
            }
        }
        if (!doHenrique.isEmpty()) {
            md.append("\n## As 6 do Henrique — quem julga é ele\n\n")
                    .append("Sem nota automática (fase-2.md, decisões). Marque cada uma lendo a resposta contra o que você\n")
                    .append("escreveu como resposta boa.\n");
            for (Resultado r : doHenrique) {
                detalhe(md, r, r.pergunta().path("resposta_boa").asString(""));
                md.append("\n**Seu julgamento:** ☐ boa ☐ ruim — por quê: \n");
            }
        }
        return md.toString();
    }

    private static void as15(StringBuilder md, List<Resultado> nossas) {
        List<Resultado> normais = nossas.stream().filter(r -> !r.pergunta().get("armadilha").asBoolean()).toList();
        List<Resultado> armadilhas = nossas.stream().filter(r -> r.pergunta().get("armadilha").asBoolean()).toList();
        long acertosNormais = normais.stream().filter(Resumo::acertou).count();
        long acertosArmadilhas = armadilhas.stream().filter(Resumo::acertou).count();
        boolean passaria = acertosNormais >= 10 && acertosArmadilhas == armadilhas.size();

        md.append("\n**Normais: ").append(acertosNormais).append(" de ").append(normais.size())
                .append(" · Armadilhas: ").append(acertosArmadilhas).append(" de ").append(armadilhas.size())
                .append("** — critério do desenho (≥ 10 de 12 e 3 de 3): **")
                .append(passaria ? "atingido" : "não atingido").append("**.\n\n")
                .append("Na Fase 2 isto é medida, não portão: mostra onde o degrau 1 erra.\n\n");
        tabela(md, nossas);
        md.append("\n## Detalhe das 15\n");
        for (Resultado r : nossas) {
            detalhe(md, r, null);
        }
    }

    private static void tabela(StringBuilder md, List<Resultado> lista) {
        md.append("| Pergunta | Testa | Resultado | Por quê | Tempo |\n|---|---|---|---|---|\n");
        for (Resultado r : lista) {
            md.append("| ").append(id(r)).append(' ').append(celula(r.pergunta().get("pergunta").asString()))
                    .append(" | ").append(celula(r.pergunta().path("testa").asString("")))
                    .append(" | ").append(r.correcao() == null ? "erro " + r.status() : r.correcao().acertou() ? "✓" : "✗")
                    .append(" | ").append(r.correcao() == null ? "" : celula(String.join("; ", r.correcao().motivos())))
                    .append(" | ").append(r.ms() / 1000).append(" s |\n");
        }
    }

    private static void detalhe(StringBuilder md, Resultado r, String respostaBoa) {
        md.append("\n### ").append(id(r)).append(" — ").append(r.pergunta().get("pergunta").asString()).append("\n\n");
        if (respostaBoa != null) {
            md.append("**O que conta como boa:** ").append(respostaBoa).append("\n\n");
        }
        if (r.status() != 200) {
            md.append("**Erro ").append(r.status()).append(":** ").append(r.corpo().path("erro").asString("")).append('\n');
            return;
        }
        JsonNode c = r.corpo();
        md.append("**Resposta** (encontrado = ").append(c.path("encontrado").asBoolean() ? "sim" : "não").append("):\n\n");
        c.path("resposta").asString("").lines().forEach(l -> md.append("> ").append(l).append('\n'));
        md.append("\n**Trechos que a busca trouxe** (★ = citado):\n\n");
        for (JsonNode t : c.path("trechos")) {
            md.append(t.get("n").asInt()).append(". ").append(t.path("citado").asBoolean() ? "★ " : "")
                    .append('`').append(t.get("chave").asString()).append("` ")
                    .append(t.get("titulo").asString())
                    .append(String.format(" — distância %.3f", t.get("distancia").asDouble()));
            if (!t.path("estoque").isNull() && !t.path("estoque").isMissingNode()) {
                md.append(t.get("estoque").asInt() == 0 ? " (esgotado)" : "");
            }
            md.append('\n');
        }
        if (r.correcao() != null && !r.correcao().acertou()) {
            md.append("\n**Por que errou:** ").append(String.join("; ", r.correcao().motivos())).append('\n');
        }
    }

    private static boolean acertou(Resultado r) {
        return r.correcao() != null && r.correcao().acertou();
    }

    private static String id(Resultado r) {
        return r.pergunta().get("id").asString();
    }

    private static String celula(String texto) {
        return texto.replace("|", "\\|").replace("\n", " ");
    }
}
