package br.com.synexa.raglab.geracao;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import br.com.synexa.raglab.busca.TrechoEncontrado;
import tools.jackson.databind.JsonNode;

/**
 * Escreve a resposta com o claude.exe e a assinatura do Henrique. Só existe no perfil "local"
 * (desenho, R3): a assinatura é de uso pessoal e não pode atender visitante. Sem esse perfil o
 * servidor não tem gerador e não sobe, em vez de subir usando a assinatura sem ninguém perceber.
 *
 * Três partes:
 * - as regras, num arquivo versionado (prompts/resposta.md), que vão por --system-prompt-file;
 * - a entrada: a pergunta e os trechos numerados, marcados como DADO (R5), pelo stdin;
 * - o formato fixo da resposta (--json-schema), conferido de novo aqui.
 */
@Component
@Profile("local")
public class ClaudeCliGerador implements GeradorDeResposta {

    static final String ESQUEMA = """
            {"type":"object",
             "properties":{
               "encontrado":{"type":"boolean"},
               "resposta":{"type":"string"},
               "citacoes":{"type":"array","items":{"type":"integer"}}},
             "required":["encontrado","resposta","citacoes"],
             "additionalProperties":false}""";

    private static final Locale BRASIL = Locale.of("pt", "BR");

    private final ClaudeCli claude;
    private final String regras = regras();

    public ClaudeCliGerador(ClaudeCli claude) {
        this.claude = claude;
    }

    @Override
    public RespostaGerada responder(String pergunta, List<TrechoEncontrado> trechos) {
        RespostaClaude r = claude.perguntar(regras, entrada(pergunta, trechos), ESQUEMA);
        RespostaGerada lida = lerResposta(r.estruturada(), trechos.size());
        return new RespostaGerada(lida.encontrado(), lida.resposta(), lida.citacoes(),
                r.tokensDeContexto(), r.duracaoMs());
    }

    /**
     * A pergunta e os trechos dentro de marcações. Preço e estoque vão como atributo, com o valor
     * de agora (vieram da coluna, não do texto vetorizado).
     */
    static String entrada(String pergunta, List<TrechoEncontrado> trechos) {
        StringBuilder sb = new StringBuilder()
                .append("<pergunta>\n").append(escapar(pergunta)).append("\n</pergunta>\n\n<trechos>\n");
        for (int i = 0; i < trechos.size(); i++) {
            TrechoEncontrado t = trechos.get(i);
            sb.append("<trecho n=\"").append(i + 1).append("\" chave=\"").append(escapar(t.chave())).append('"');
            if (t.precoCentavos() != null) {
                sb.append(" preco=\"").append(formatarPreco(t.precoCentavos())).append('"')
                        .append(" estoque=\"").append(t.estoque() == 0 ? "esgotado" : t.estoque() + " em estoque").append('"');
            }
            sb.append(">\n").append(escapar(t.texto())).append("\n</trecho>\n");
        }
        return sb.append("</trechos>\n").toString();
    }

    /**
     * Um texto que contivesse "&lt;/trecho&gt;" fecharia a marcação antes da hora e o que viesse
     * depois pareceria instrução. Trocando &lt; e &gt; pelos códigos do HTML, a marcação de dentro
     * vira texto comum; o modelo continua lendo normalmente.
     */
    private static String escapar(String texto) {
        return texto.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    /** 459990 centavos viram "R$ 4.599,90". BigDecimal porque dinheiro não passa por double. */
    static String formatarPreco(int centavos) {
        return String.format(BRASIL, "R$ %,.2f", BigDecimal.valueOf(centavos, 2));
    }

    /**
     * O --json-schema garante o formato, mas não o conteúdo: o modelo pode citar o trecho 9 tendo
     * recebido 8, ou dizer "não encontrei" e ainda citar uma fonte. Aqui isso é corrigido.
     */
    static RespostaGerada lerResposta(JsonNode estruturada, int quantosTrechos) {
        boolean encontrado = estruturada.path("encontrado").asBoolean(false);
        Set<Integer> citacoes = new LinkedHashSet<>();
        if (encontrado) {
            for (JsonNode n : estruturada.path("citacoes")) {
                int numero = n.asInt(0);
                if (numero >= 1 && numero <= quantosTrechos) {
                    citacoes.add(numero);
                }
            }
        }
        return new RespostaGerada(encontrado, estruturada.path("resposta").asString(""),
                new ArrayList<>(citacoes), 0, 0);
    }

    static String regras() {
        try (InputStream arquivo = ClaudeCliGerador.class.getResourceAsStream("/prompts/resposta.md")) {
            if (arquivo == null) {
                throw new IllegalStateException("prompts/resposta.md não está no classpath");
            }
            return new String(arquivo.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
