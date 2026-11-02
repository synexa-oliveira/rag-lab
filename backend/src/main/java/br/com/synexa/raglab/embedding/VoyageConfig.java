package br.com.synexa.raglab.embedding;

import java.net.URI;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * @param chave           vem do .env do projeto (VOYAGE_API_KEY), nunca do código
 * @param tentativas      quantas vezes chamar no total quando a Voyage responde 429
 * @param esperaAposLimite quanto esperar depois de um 429; sem cartão o limite é 3 por minuto
 * @param chamadasPorJanela, tokensPorJanela, janela o limite que o LimiteDaVoyage respeita
 *                  ANTES de chamar (medido em 31/10, com folga: docs/fases/fase-2.md)
 * @param tokensPorLote teto de tokens estimados numa chamada só
 */
@ConfigurationProperties("raglab.voyage")
public record VoyageConfig(URI url, String chave, String modelo, int dimensoes,
        Duration tempoLimite, int tentativas, Duration esperaAposLimite,
        int chamadasPorJanela, int tokensPorJanela, Duration janela, int tokensPorLote) {

    /** O toString padrão de um record mostraria a chave em qualquer log de erro. */
    @Override
    public String toString() {
        return "VoyageConfig[url=" + url + ", modelo=" + modelo + ", dimensoes=" + dimensoes
                + ", chave=" + (chave == null || chave.isBlank() ? "ausente" : "***") + "]";
    }
}
