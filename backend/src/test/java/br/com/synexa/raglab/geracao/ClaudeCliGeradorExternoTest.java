package br.com.synexa.raglab.geracao;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * O gerador com o claude.exe de verdade (2 chamadas da assinatura). Fora do build normal.
 * Rodar: ./mvnw test -Dtestes.excluidos= -Dgroups=externo -Dtest=ClaudeCliGeradorExternoTest
 */
@Tag("externo")
class ClaudeCliGeradorExternoTest {

    final ClaudeCliGerador gerador = new ClaudeCliGerador(new ClaudeCli(new ClaudeCliConfig(
            Path.of(System.getProperty("user.home"),
                    "AppData/Roaming/npm/node_modules/@anthropic-ai/claude-code/bin/claude.exe"),
            "sonnet", "low", Duration.ofSeconds(90),
            Path.of(System.getProperty("java.io.tmpdir"), "raglab-claude-vazia"))));

    @Test
    void respondeComOPrecoDaColunaECitaAFonte() {
        RespostaGerada r = gerador.responder("Quanto custa o Tênis Leve Asfalto?", ClaudeCliGeradorTest.TRECHOS);

        assertThat(r.encontrado()).isTrue();
        assertThat(r.resposta()).contains("279,90");
        assertThat(r.citacoes()).contains(1);
    }

    @Test
    void armadilhaDizQueNaoEncontrouEmVezDeInventar() {
        RespostaGerada r = gerador.responder("Vocês vendem patinete elétrico?", ClaudeCliGeradorTest.TRECHOS);

        assertThat(r.encontrado()).isFalse();
        assertThat(r.citacoes()).isEmpty();
    }
}
