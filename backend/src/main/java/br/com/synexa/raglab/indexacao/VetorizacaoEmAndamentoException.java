package br.com.synexa.raglab.indexacao;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.ResponseStatus;

/** Vira 409 (conflito) na rota: já tem uma vetorização gastando a cota. */
@ResponseStatus(value = HttpStatus.CONFLICT, reason = "já existe uma vetorização em andamento")
public class VetorizacaoEmAndamentoException extends RuntimeException {

    public VetorizacaoEmAndamentoException() {
        super("já existe uma vetorização em andamento");
    }
}
