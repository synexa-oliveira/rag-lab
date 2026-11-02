package br.com.synexa.raglab.api;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import br.com.synexa.raglab.atendimento.Atendente;
import br.com.synexa.raglab.atendimento.RespostaDoChat;

/**
 * A rota do chat. Só aceita JSON de propósito: um formulário de outra página aberta no navegador
 * consegue mandar texto puro para localhost sem pedir licença, mas não JSON. Assim nenhuma página
 * gasta a assinatura do Henrique sem ele saber (fase-2.md, riscos).
 */
@RestController
public class PerguntasController {

    public record Pedido(String texto) {
    }

    private final Atendente atendente;

    public PerguntasController(Atendente atendente) {
        this.atendente = atendente;
    }

    @PostMapping(value = "/api/perguntas", consumes = MediaType.APPLICATION_JSON_VALUE)
    public RespostaDoChat perguntar(@RequestBody Pedido pedido) {
        return atendente.responder(pedido.texto());
    }
}
