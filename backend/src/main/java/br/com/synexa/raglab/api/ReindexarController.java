package br.com.synexa.raglab.api;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.synexa.raglab.indexacao.Reindexador;
import br.com.synexa.raglab.indexacao.Resumo;

/**
 * Recarrega o banco a partir de dados/. Apaga e regrava tudo: por isso o servidor só escuta
 * neste computador (server.address no application.properties).
 */
@RestController
public class ReindexarController {

    private final Reindexador reindexador;

    public ReindexarController(Reindexador reindexador) {
        this.reindexador = reindexador;
    }

    @PostMapping("/api/reindexar")
    public Resumo reindexar() {
        return reindexador.reindexar();
    }
}
