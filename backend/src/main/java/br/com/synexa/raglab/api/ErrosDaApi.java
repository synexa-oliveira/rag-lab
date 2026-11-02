package br.com.synexa.raglab.api;

import java.util.Map;

import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import br.com.synexa.raglab.atendimento.PerguntaInvalidaException;
import br.com.synexa.raglab.embedding.VoyageException;
import br.com.synexa.raglab.geracao.ClaudeCliException;

/**
 * Transforma os erros conhecidos em resposta legível, {"erro": "..."}, que a tela mostra como
 * veio. 400 = o problema está na pergunta; 503 = um serviço de fora não respondeu, tentar de novo
 * pode resolver.
 */
@RestControllerAdvice
public class ErrosDaApi {

    @ExceptionHandler(PerguntaInvalidaException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public Map<String, String> perguntaInvalida(PerguntaInvalidaException e) {
        return Map.of("erro", e.getMessage());
    }

    @ExceptionHandler(VoyageException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> voyage(VoyageException e) {
        return Map.of("erro", "A Voyage, que transforma texto em vetor, não respondeu: " + e.getMessage());
    }

    /**
     * O banco não atendeu (conexão fechada, banco desligado). Visto em 31/10: o computador suspendeu,
     * o Docker não voltou, e cada pergunta virava um 500 sem explicação.
     */
    @ExceptionHandler(DataAccessResourceFailureException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> banco(DataAccessResourceFailureException e) {
        return Map.of("erro", "O banco não respondeu: o Docker está ligado? (na raiz do projeto: "
                + "docker compose up -d --wait)");
    }

    @ExceptionHandler(ClaudeCliException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public Map<String, String> claude(ClaudeCliException e) {
        return Map.of("erro", "O Claude, que escreve a resposta, não respondeu: " + e.getMessage());
    }
}
