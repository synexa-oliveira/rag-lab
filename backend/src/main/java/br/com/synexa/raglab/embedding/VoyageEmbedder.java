package br.com.synexa.raglab.embedding;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.InstantSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Embeddings pela API da Voyage, com HTTP escrito à mão (java.net.http): não há biblioteca
 * pronta da Voyage para Java, e escrever à mão deixa ver o que vai e o que volta.
 *
 * Sem cartão cadastrado a conta tem 3 chamadas e 10 mil tokens por minuto, numa janela
 * deslizante de 60 s (medido em 30 e 31/10, docs/fases/fase-2.md). Por isso:
 * - os textos vão em lotes que cabem no limite (DivisorEmLotes);
 * - cada chamada, inclusive a nova tentativa depois de um 429, pede a vez ao LimiteDaVoyage,
 *   que espera ANTES de mandar;
 * - o 429 continua tratado (espera e tenta de novo), para o caso de a conta do lado de cá
 *   estar errada, por exemplo logo depois de o servidor reiniciar.
 */
@Component
public class VoyageEmbedder implements Embedder {

    private static final JsonMapper JSON = JsonMapper.builder().build();
    private static final Logger LOG = LoggerFactory.getLogger(VoyageEmbedder.class);

    private final VoyageConfig config;
    private final Consumer<Duration> dormir;
    private final LimiteDaVoyage limite;
    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    public VoyageEmbedder(VoyageConfig config) {
        this(config, InstantSource.system(), VoyageEmbedder::dormir);
    }

    /** O teste troca o relógio e o "dormir" para não esperar de verdade. */
    VoyageEmbedder(VoyageConfig config, InstantSource relogio, Consumer<Duration> dormir) {
        this.config = config;
        this.dormir = dormir;
        this.limite = new LimiteDaVoyage(config.chamadasPorJanela(), config.tokensPorJanela(),
                config.janela(), relogio, dormir);
    }

    @Override
    public Vetorizacao vetorizar(List<String> textos, TipoDeTexto tipo) {
        if (textos.isEmpty()) {
            return new Vetorizacao(List.of(), 0);
        }
        if (config.chave() == null || config.chave().isBlank()) {
            throw new VoyageException("VOYAGE_API_KEY não configurada: ponha a chave no .env da raiz do projeto");
        }

        List<float[]> vetores = new ArrayList<>();
        int tokens = 0;
        for (List<String> lote : DivisorEmLotes.dividir(textos, config.tokensPorLote())) {
            Vetorizacao parte = vetorizarLote(lote, tipo);
            vetores.addAll(parte.vetores());
            tokens += parte.tokens();
        }
        return new Vetorizacao(vetores, tokens);
    }

    @Override
    public String modelo() {
        return config.modelo();
    }

    private Vetorizacao vetorizarLote(List<String> textos, TipoDeTexto tipo) {
        String corpo = JSON.writeValueAsString(Map.of(
                "input", textos,
                "model", config.modelo(),
                "input_type", tipo.valorNaApi(),
                "output_dimension", config.dimensoes()));
        HttpRequest pedido = HttpRequest.newBuilder(config.url())
                .timeout(config.tempoLimite())
                .header("Authorization", "Bearer " + config.chave())
                .header("Content-Type", "application/json; charset=utf-8")
                .POST(HttpRequest.BodyPublishers.ofString(corpo, StandardCharsets.UTF_8))
                .build();
        int estimados = textos.stream().mapToInt(DivisorEmLotes::estimarTokens).sum();

        for (int tentativa = 1; ; tentativa++) {
            LimiteDaVoyage.Reserva vez = limite.reservar(estimados);
            HttpResponse<String> resposta;
            try {
                resposta = enviar(pedido);
            } catch (RuntimeException semResposta) {
                vez.cancelar();
                throw semResposta;
            }
            if (resposta.statusCode() == 200) {
                JsonNode raiz = JSON.readTree(resposta.body());
                int reais = raiz.path("usage").path("total_tokens").asInt(estimados);
                vez.confirmar(reais);
                return new Vetorizacao(lerVetores(raiz, textos.size()), reais);
            }
            // Barrada ou recusada: a Voyage não conta a chamada (medido em 31/10), o limitador também não.
            vez.cancelar();
            boolean limitado = resposta.statusCode() == 429;
            if (!limitado || tentativa == config.tentativas()) {
                throw new VoyageException("Voyage respondeu " + resposta.statusCode()
                        + (limitado ? " depois de " + tentativa + " tentativas" : "")
                        + ": " + detalhe(resposta.body()));
            }
            // Se aparecer, a conta do limitador está errada (por exemplo, logo depois de reiniciar).
            LOG.warn("Voyage devolveu 429 (tentativa {} de {}); esperando {} s",
                    tentativa, config.tentativas(), config.esperaAposLimite().toSeconds());
            dormir.accept(config.esperaAposLimite());
        }
    }

    private HttpResponse<String> enviar(HttpRequest pedido) {
        try {
            return http.send(pedido, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new VoyageException("não consegui falar com a Voyage em " + config.url(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoyageException("interrompido esperando a Voyage", e);
        }
    }

    /** A Voyage devolve cada vetor com o "index" do texto de origem; a ordem da lista não é garantida. */
    private List<float[]> lerVetores(JsonNode raiz, int esperados) {
        JsonNode dados = raiz.path("data");
        if (dados.size() != esperados) {
            throw new VoyageException("mandei " + esperados + " textos e voltaram " + dados.size() + " vetores");
        }
        float[][] vetores = new float[esperados][];
        for (JsonNode item : dados) {
            JsonNode numeros = item.path("embedding");
            if (numeros.size() != config.dimensoes()) {
                throw new VoyageException("vetor com " + numeros.size() + " números; o banco espera "
                        + config.dimensoes());
            }
            float[] vetor = new float[numeros.size()];
            for (int i = 0; i < vetor.length; i++) {
                vetor[i] = (float) numeros.get(i).asDouble();
            }
            vetores[item.path("index").asInt()] = vetor;
        }
        return List.of(vetores);
    }

    private static String detalhe(String corpo) {
        try {
            JsonNode detail = JSON.readTree(corpo).path("detail");
            if (!detail.isMissingNode()) {
                return detail.asString();
            }
        } catch (RuntimeException naoEraJson) {
            // segue com o texto cru
        }
        return corpo.length() > 300 ? corpo.substring(0, 300) + "…" : corpo;
    }

    private static void dormir(Duration espera) {
        try {
            Thread.sleep(espera);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new VoyageException("interrompido esperando o limite da Voyage", e);
        }
    }
}
