package br.com.synexa.raglab.geracao;

import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Como chamar o claude.exe (valores em application.properties, prefixo raglab.claude).
 *
 * @param executavel     o claude.exe de verdade, NÃO o claude.cmd do npm (R7: o .cmd passa pelo cmd.exe)
 * @param modelo         apelido aceito pelo CLI: haiku, sonnet, opus
 * @param esforco        low, medium, high, xhigh, max
 * @param tempoLimite    depois disso o processo é morto
 * @param pastaDeTrabalho pasta vazia de onde o claude roda, para não achar CLAUDE.md de projeto nenhum
 */
@ConfigurationProperties("raglab.claude")
public record ClaudeCliConfig(Path executavel, String modelo, String esforco, Duration tempoLimite,
        Path pastaDeTrabalho) {
}
