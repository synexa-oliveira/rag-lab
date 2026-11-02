package br.com.synexa.raglab;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;

import br.com.synexa.raglab.busca.TrechoEncontrado;
import br.com.synexa.raglab.geracao.GeradorDeResposta;
import br.com.synexa.raglab.geracao.RespostaGerada;

/**
 * Gerador de teste: os testes nunca gastam a assinatura do Henrique. Entra em todo contexto de
 * teste pelo TestcontainersConfiguration (o ClaudeCliGerador só existe no perfil "local").
 */
public class GeradorFalso implements GeradorDeResposta {

    public record Chamada(String pergunta, List<TrechoEncontrado> trechos) {
    }

    public final List<Chamada> chamadas = new ArrayList<>();
    public Supplier<RespostaGerada> resposta = GeradorFalso::citaOPrimeiro;

    @Override
    public RespostaGerada responder(String pergunta, List<TrechoEncontrado> trechos) {
        chamadas.add(new Chamada(pergunta, trechos));
        return resposta.get();
    }

    public void zerar() {
        chamadas.clear();
        resposta = GeradorFalso::citaOPrimeiro;
    }

    static RespostaGerada citaOPrimeiro() {
        return new RespostaGerada(true, "Resposta falsa.", List.of(1), 1500, 10);
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Configuracao {
        @Bean
        GeradorFalso geradorFalso() {
            return new GeradorFalso();
        }
    }
}
