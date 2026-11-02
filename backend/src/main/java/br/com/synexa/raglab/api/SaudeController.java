package br.com.synexa.raglab.api;

import java.util.Map;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.synexa.raglab.embedding.Embedder;

/** A tela usa isto para mostrar se o banco subiu e quantos trechos a busca por sentido já alcança. */
@RestController
public class SaudeController {

    private final JdbcClient banco;
    private final Embedder embedder;

    public SaudeController(JdbcClient banco, Embedder embedder) {
        this.banco = banco;
        this.embedder = embedder;
    }

    @GetMapping("/api/saude")
    public Map<String, Object> saude() {
        String pgvector = banco.sql("select extversion from pg_extension where extname = 'vector'")
                .query(String.class).single();
        int trechos = banco.sql("select count(*) from trecho").query(Integer.class).single();
        // Só conta vetor do modelo atual: é o que a busca consegue usar.
        int comVetor = banco.sql("select count(*) from trecho where embedding_modelo = :modelo")
                .param("modelo", embedder.modelo()).query(Integer.class).single();
        return Map.of("banco", "ok", "pgvector", pgvector, "trechos", trechos, "comVetor", comVetor);
    }
}
