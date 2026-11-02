package br.com.synexa.raglab.geracao;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Chama o Claude pela linha de comando, com a assinatura do Henrique. Só para uso local
 * (docs/02-arquitetura.md, R3): servir visitantes exige a API.
 *
 * Três cuidados que o desenho pediu:
 * - isolamento (R1): pasta vazia, nenhuma ferramenta, nenhuma configuração do usuário;
 * - Windows (R7): o claude.exe direto e as aspas protegidas à mão;
 * - processo (R6): lista de argumentos, entrada pelo stdin, tempo limite e as duas saídas
 *   lidas ao mesmo tempo, senão o processo trava quando o buffer enche.
 */
@Component
@Profile("local") // R3: a assinatura é de uso pessoal; ver ClaudeCliGerador
public class ClaudeCli {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final boolean WINDOWS = System.getProperty("os.name").startsWith("Windows");

    private final ClaudeCliConfig config;

    public ClaudeCli(ClaudeCliConfig config) {
        this.config = config;
    }

    /**
     * @param instrucoes as regras (vão por arquivo, nunca pela linha de comando)
     * @param entrada    a pergunta e os trechos (vão pelo stdin)
     * @param esquemaJson o formato obrigatório da resposta
     */
    public RespostaClaude perguntar(String instrucoes, String entrada, String esquemaJson) {
        Path regras = null;
        try {
            Files.createDirectories(config.pastaDeTrabalho());
            regras = Files.createTempFile("raglab-regras", ".txt");
            Files.writeString(regras, instrucoes, StandardCharsets.UTF_8);

            Process processo = new ProcessBuilder(montarComando(config, regras, esquemaJson, WINDOWS))
                    .directory(config.pastaDeTrabalho().toFile())
                    .start();

            CompletableFuture<String> saida = lerEmParalelo(processo.getInputStream());
            CompletableFuture<String> erro = lerEmParalelo(processo.getErrorStream());
            try (OutputStream stdin = processo.getOutputStream()) {
                stdin.write(entrada.getBytes(StandardCharsets.UTF_8));
            }

            if (!processo.waitFor(config.tempoLimite().toMillis(), TimeUnit.MILLISECONDS)) {
                processo.destroyForcibly();
                throw new ClaudeCliException("claude.exe passou de " + config.tempoLimite() + " sem responder");
            }
            if (processo.exitValue() != 0 && saida.join().isBlank()) {
                throw new ClaudeCliException("claude.exe saiu com código " + processo.exitValue() + ": " + erro.join());
            }
            return lerSaida(saida.join());
        } catch (IOException e) {
            throw new ClaudeCliException("não consegui rodar " + config.executavel(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new ClaudeCliException("interrompido esperando o claude.exe", e);
        } finally {
            apagar(regras);
        }
    }

    static List<String> montarComando(ClaudeCliConfig config, Path regras, String esquemaJson, boolean windows) {
        List<String> cmd = new ArrayList<>(List.of(
                config.executavel().toString(),
                "-p",
                "--output-format", "json",
                "--tools", "",                 // nenhuma ferramenta: só lê e responde
                "--setting-sources", "",       // ignora settings, plugins e ganchos do usuário
                "--strict-mcp-config",         // nenhum servidor MCP
                "--no-session-persistence",
                "--disable-slash-commands",    // nenhuma skill
                "--model", config.modelo(),
                "--effort", config.esforco(),
                "--system-prompt-file", regras.toString(),
                "--json-schema", esquemaJson));
        if (windows) {
            cmd.replaceAll(ClaudeCli::argumentoWindows);
        }
        return cmd;
    }

    /**
     * No Windows o Java junta os argumentos numa linha só e não protege aspas internas; o
     * claude.exe depois separa a linha pelas regras do CommandLineToArgvW. Este método aplica
     * essas regras: aspas viram \", e as barras invertidas logo antes de aspas dobram.
     */
    static String argumentoWindows(String argumento) {
        if (argumento.isEmpty()) {
            return "\"\"";
        }
        StringBuilder sb = new StringBuilder();
        int barras = 0;
        for (char c : argumento.toCharArray()) {
            if (c == '\\') {
                barras++;
                continue;
            }
            if (c == '"') {
                sb.append("\\".repeat(barras * 2 + 1)).append('"');
            } else {
                sb.append("\\".repeat(barras)).append(c);
            }
            barras = 0;
        }
        return sb.append("\\".repeat(barras)).toString();
    }

    static RespostaClaude lerSaida(String saidaJson) {
        JsonNode raiz = JSON.readTree(saidaJson);
        if (raiz.path("is_error").asBoolean(false)) {
            throw new ClaudeCliException("o Claude devolveu erro: " + raiz.path("result").asString(""));
        }
        JsonNode estruturada = raiz.path("structured_output");
        if (estruturada.isMissingNode() || estruturada.isNull()) {
            throw new ClaudeCliException("resposta sem structured_output: " + raiz.path("result").asString(""));
        }
        JsonNode uso = raiz.path("usage");
        long contexto = uso.path("input_tokens").asLong(0)
                + uso.path("cache_creation_input_tokens").asLong(0)
                + uso.path("cache_read_input_tokens").asLong(0);
        // num_turns conta também a volta final que só entrega o resultado: passadas = num_turns - 1.
        int passadas = Math.max(1, raiz.path("num_turns").asInt(2) - 1);
        return new RespostaClaude(estruturada, contexto, raiz.path("duration_ms").asLong(0), passadas);
    }

    private static CompletableFuture<String> lerEmParalelo(InputStream fluxo) {
        return CompletableFuture.supplyAsync(() -> {
            try (fluxo) {
                return new String(fluxo.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private static void apagar(Path arquivo) {
        if (arquivo == null) {
            return;
        }
        try {
            Files.deleteIfExists(arquivo);
        } catch (IOException ignorado) {
            // arquivo temporário; o sistema limpa depois
        }
    }
}
