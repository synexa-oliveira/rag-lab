package br.com.synexa.raglab.api;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

import br.com.synexa.raglab.indexacao.ResumoVetorizacao;
import br.com.synexa.raglab.indexacao.Vetorizador;

/**
 * Dá vetor aos trechos que ainda não têm. Leva mais de um minuto com a cota grátis da Voyage.
 * Não pede autenticação (desenho, R9): rodar de novo só pega trecho sem vetor, então dispará-la
 * sem querer não gasta nada.
 */
@RestController
public class VetorizarController {

    private final Vetorizador vetorizador;

    public VetorizarController(Vetorizador vetorizador) {
        this.vetorizador = vetorizador;
    }

    @PostMapping("/api/vetorizar")
    public ResumoVetorizacao vetorizar() {
        return vetorizador.vetorizar();
    }
}
