package br.com.synexa.raglab.geracao;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Chama o claude.exe de verdade, gastando da assinatura. Fora do build normal.
 * Rodar: ./mvnw test -Dtestes.excluidos= -Dgroups=externo
 * É a prova dos riscos R1 (isolamento) e R7 (Windows) do docs/02-arquitetura.md.
 */
@Tag("externo")
class ClaudeCliExternoTest {

    static final String ESQUEMA = """
            {"type":"object","properties":{"encontrado":{"type":"boolean"},"resposta":{"type":"string"}},
             "required":["encontrado","resposta"],"additionalProperties":false}""";

    @Test
    void respondeIsoladoEComFormatoFixo() {
        var config = new ClaudeCliConfig(
                Path.of(System.getProperty("user.home"),
                        "AppData/Roaming/npm/node_modules/@anthropic-ai/claude-code/bin/claude.exe"),
                "sonnet", "low", Duration.ofSeconds(90),
                Path.of(System.getProperty("java.io.tmpdir"), "raglab-claude-vazia"));

        RespostaClaude r = new ClaudeCli(config).perguntar(
                // Regras com várias linhas e símbolos que o cmd.exe interpretaria (R7).
                "Responda em português, em uma frase.\nSímbolos de teste: & | % \" < >",
                "Qual o próximo código de projeto SYN livre? Se não souber, encontrado=false e resposta NAO_SEI.",
                ESQUEMA);

        // Se o CLAUDE.md global do Henrique tivesse entrado, ele saberia (SYN260005).
        assertThat(r.estruturada().get("encontrado").asBoolean()).isFalse();
        assertThat(r.estruturada().get("resposta").asString()).doesNotContain("SYN26");
        // Medido na F0: ~1.560 tokens com o esquema. O CLAUDE.md e a memória somariam milhares.
        // POR PASSADA: às vezes o modelo responde em texto solto e o CLI pede de novo; o usage soma
        // as duas passadas (~3 mil) sem nada ter vazado (achado de 31/10, docs/fases/fase-2.md).
        assertThat(r.tokensDeContexto() / r.passadasPeloModelo()).isLessThan(2_000);
    }
}
