package br.com.synexa.raglab.embedding;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Espera ANTES de chamar a Voyage, em vez de levar o 429 e esperar depois.
 *
 * Medido em 31/10 (docs/fases/fase-2.md): sem cartão, a Voyage conta as chamadas e os tokens dos
 * últimos 60 segundos (janela deslizante), e uma chamada barrada com 429 não entra na conta.
 * Este limitador faz a mesma conta do lado de cá: guarda o instante e os tokens de cada chamada
 * recente e só libera a próxima quando ela cabe.
 *
 * É um só para o servidor inteiro, e "synchronized": o chat e a vetorização chegam por linhas de
 * execução diferentes e, sem isso, as duas poderiam olhar a conta ao mesmo tempo e passar juntas.
 * Quem espera, espera segurando a vez: as chamadas saem na ordem em que chegaram.
 */
public class LimiteDaVoyage {

    private static final Logger LOG = LoggerFactory.getLogger(LimiteDaVoyage.class);

    private final int chamadasPorJanela;
    private final int tokensPorJanela;
    private final Duration janela;
    private final InstantSource relogio;
    private final Consumer<Duration> dormir;
    private final Deque<Reserva> recentes = new ArrayDeque<>();

    public LimiteDaVoyage(int chamadasPorJanela, int tokensPorJanela, Duration janela,
            InstantSource relogio, Consumer<Duration> dormir) {
        this.chamadasPorJanela = chamadasPorJanela;
        this.tokensPorJanela = tokensPorJanela;
        this.janela = janela;
        this.relogio = relogio;
        this.dormir = dormir;
    }

    /**
     * Espera até a chamada caber na janela e anota a chamada com os tokens estimados. Depois da
     * resposta, quem chamou tem de dizer o que aconteceu: {@code confirmar} ou {@code cancelar}.
     */
    public synchronized Reserva reservar(int tokensEstimados) {
        if (tokensEstimados > tokensPorJanela) {
            // Nunca caberia: esperar seria esperar para sempre.
            throw new VoyageException("um pedido de " + tokensEstimados + " tokens estimados não cabe no limite de "
                    + tokensPorJanela + " por minuto; divida em lotes menores");
        }
        while (true) {
            Instant agora = relogio.instant();
            esquecerAntesDe(agora.minus(janela));
            if (recentes.size() < chamadasPorJanela && tokensNaJanela() + tokensEstimados <= tokensPorJanela) {
                Reserva reserva = new Reserva(agora, tokensEstimados);
                recentes.addLast(reserva);
                return reserva;
            }
            // A mais antiga é a próxima a sair da janela: espera até ela sair e confere de novo.
            Duration espera = Duration.between(agora, recentes.peekFirst().instante.plus(janela));
            LOG.info("limite da Voyage: {} chamadas e {} tokens no último minuto; esperando {} s",
                    recentes.size(), tokensNaJanela(), espera.toSeconds());
            dormir.accept(espera);
        }
    }

    private void esquecerAntesDe(Instant limite) {
        while (!recentes.isEmpty() && !recentes.peekFirst().instante.isAfter(limite)) {
            recentes.removeFirst();
        }
    }

    private int tokensNaJanela() {
        return recentes.stream().mapToInt(r -> r.tokens).sum();
    }

    /** Uma chamada anotada na janela. */
    public final class Reserva {

        private final Instant instante;
        private int tokens;

        private Reserva(Instant instante, int tokens) {
            this.instante = instante;
            this.tokens = tokens;
        }

        public Instant instante() {
            return instante;
        }

        /** A Voyage respondeu: troca a estimativa pelo número real que ela devolveu. */
        public void confirmar(int tokensReais) {
            synchronized (LimiteDaVoyage.this) {
                tokens = tokensReais;
            }
        }

        /** A Voyage barrou (429) ou a chamada nem chegou: não conta. */
        public void cancelar() {
            synchronized (LimiteDaVoyage.this) {
                recentes.remove(this);
            }
        }
    }
}
