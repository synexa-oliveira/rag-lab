package br.com.synexa.raglab.geracao;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;

/** Partes do ClaudeCli que não precisam do claude.exe rodando. */
class ClaudeCliTest {

    static final ClaudeCliConfig CONFIG = new ClaudeCliConfig(
            Path.of("C:/x/claude.exe"), "sonnet", "low", Duration.ofSeconds(60), Path.of("C:/tmp/vazia"));

    @Test
    void comandoIsolaOClaudeDoAmbienteDoHenrique() {
        List<String> cmd = ClaudeCli.montarComando(CONFIG, Path.of("C:/tmp/regras.txt"), "{}", false);

        assertThat(cmd.getFirst()).isEqualTo(Path.of("C:/x/claude.exe").toString());
        assertThat(String.join(" ", cmd))
                .contains("-p", "--output-format json", "--setting-sources ", "--strict-mcp-config",
                        "--no-session-persistence", "--disable-slash-commands", "--model sonnet", "--effort low")
                .doesNotContain("--bare"); // --bare não lê a assinatura (docs/02-arquitetura.md, R1)
        assertThat(cmd).containsSequence("--tools", "");
        assertThat(cmd).containsSequence("--system-prompt-file", Path.of("C:/tmp/regras.txt").toString());
    }

    @Test
    void noWindowsAsAspasDoEsquemaSaoProtegidas() {
        List<String> cmd = ClaudeCli.montarComando(CONFIG, Path.of("r.txt"), "{\"type\":\"object\"}", true);

        // Sem isto o Java entrega {type:object} ao claude.exe.
        assertThat(cmd).containsSequence("--json-schema", "{\\\"type\\\":\\\"object\\\"}");
    }

    @Test
    void argumentoWindowsSegueAsRegrasDoCommandLineToArgvW() {
        assertThat(ClaudeCli.argumentoWindows("simples")).isEqualTo("simples");
        assertThat(ClaudeCli.argumentoWindows("a\"b")).isEqualTo("a\\\"b");
        // Barra invertida antes de aspas também precisa dobrar.
        assertThat(ClaudeCli.argumentoWindows("a\\\"b")).isEqualTo("a\\\\\\\"b");
        // Barra invertida que não antecede aspas fica como está.
        assertThat(ClaudeCli.argumentoWindows("C:\\pasta")).isEqualTo("C:\\pasta");
        // Vazio precisa de aspas, senão o argumento some.
        assertThat(ClaudeCli.argumentoWindows("")).isEqualTo("\"\"");
    }

    @Test
    void leASaidaEstruturadaEOTamanhoDoContexto() {
        String saida = """
                {"type":"result","is_error":false,"duration_ms":2962,
                 "result":"{\\"encontrado\\":false}",
                 "structured_output":{"encontrado":false,"resposta":"NAO_SEI"},
                 "usage":{"input_tokens":2,"cache_creation_input_tokens":1555,"cache_read_input_tokens":0,"output_tokens":83}}""";

        RespostaClaude r = ClaudeCli.lerSaida(saida);

        assertThat(r.estruturada().get("encontrado").asBoolean()).isFalse();
        assertThat(r.estruturada().get("resposta").asString()).isEqualTo("NAO_SEI");
        assertThat(r.tokensDeContexto()).isEqualTo(2 + 1555);
        assertThat(r.duracaoMs()).isEqualTo(2962);
    }

    @Test
    void contaQuantasPassadasPeloModeloOContextoSomou() {
        // Medido em 31/10: com --json-schema, às vezes o modelo responde em texto solto, o CLI pede
        // de novo, e o usage SOMA as duas passadas (num_turns 3). Uma passada só = num_turns 2.
        String duasPassadas = """
                {"type":"result","is_error":false,"duration_ms":9000,"num_turns":3,
                 "structured_output":{"encontrado":false,"resposta":"NAO_SEI"},
                 "usage":{"input_tokens":4,"cache_creation_input_tokens":1630,"cache_read_input_tokens":1434}}""";
        String umaPassada = """
                {"type":"result","is_error":false,"duration_ms":5000,"num_turns":2,
                 "structured_output":{"encontrado":false,"resposta":"NAO_SEI"},
                 "usage":{"input_tokens":2,"cache_creation_input_tokens":633,"cache_read_input_tokens":800}}""";

        assertThat(ClaudeCli.lerSaida(duasPassadas).passadasPeloModelo()).isEqualTo(2);
        assertThat(ClaudeCli.lerSaida(umaPassada).passadasPeloModelo()).isEqualTo(1);
    }

    @Test
    void erroDoClaudeViraExcecaoComAMensagem() {
        String saida = """
                {"type":"result","is_error":true,"result":"limite de uso atingido","usage":{}}""";

        assertThatThrownBy(() -> ClaudeCli.lerSaida(saida))
                .isInstanceOf(ClaudeCliException.class)
                .hasMessageContaining("limite de uso atingido");
    }
}
