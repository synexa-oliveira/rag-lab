package br.com.synexa.raglab.embedding;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

/**
 * O limitador com um relógio falso: "dormir" só adianta o relógio, então o teste não espera um
 * minuto de verdade. Os números vêm da medição de 31/10 (docs/fases/fase-2.md): janela
 * deslizante, 3 chamadas, e chamada barrada pela Voyage não conta.
 */
class LimiteDaVoyageTest {

    static final Duration JANELA = Duration.ofSeconds(62);

    final AtomicLong agoraMs = new AtomicLong();
    final List<Duration> esperas = Collections.synchronizedList(new ArrayList<>());

    LimiteDaVoyage limite(int chamadas, int tokens) {
        return new LimiteDaVoyage(chamadas, tokens, JANELA,
                () -> Instant.ofEpochMilli(agoraMs.get()),
                espera -> {
                    esperas.add(espera);
                    agoraMs.addAndGet(espera.toMillis());
                });
    }

    void passar(Duration tempo) {
        agoraMs.addAndGet(tempo.toMillis());
    }

    @Test
    void aQuartaChamadaNaJanelaEsperaAPrimeiraSair() {
        var limite = limite(3, 9000);
        for (int i = 0; i < 3; i++) {
            limite.reservar(10).confirmar(10);
            passar(Duration.ofSeconds(1));
        }

        // Agora = 3 s; a primeira foi em 0 s e só sai da janela em 62 s.
        limite.reservar(10);

        assertThat(esperas).containsExactly(Duration.ofSeconds(59));
    }

    @Test
    void chamadaQueJaSaiuDaJanelaNaoConta() {
        var limite = limite(3, 9000);
        for (int i = 0; i < 3; i++) {
            limite.reservar(10).confirmar(10);
        }
        passar(JANELA);

        limite.reservar(10);

        assertThat(esperas).isEmpty();
    }

    @Test
    void loteQueEstourariaOsTokensDoMinutoEspera() {
        var limite = limite(3, 9000);
        limite.reservar(6000).confirmar(6000);
        passar(Duration.ofSeconds(10));

        limite.reservar(4000); // 6000 + 4000 > 9000

        assertThat(esperas).containsExactly(Duration.ofSeconds(52));
    }

    @Test
    void contaOTokenRealDepoisDeConfirmarNaoAEstimativa() {
        var limite = limite(3, 9000);
        limite.reservar(6000).confirmar(2000); // a estimativa foi para cima, de propósito

        limite.reservar(6000); // 2000 + 6000 cabe

        assertThat(esperas).isEmpty();
    }

    @Test
    void chamadaBarradaPelaVoyageNaoConta() {
        var limite = limite(3, 9000);
        limite.reservar(10).confirmar(10);
        limite.reservar(10).cancelar(); // voltou 429: medido em 31/10, a Voyage não conta
        limite.reservar(10).confirmar(10);

        limite.reservar(10);

        assertThat(esperas).isEmpty();
    }

    @Test
    void pedidoMaiorQueOMinutoInteiroEhErroEmVezDeEsperarParaSempre() {
        var limite = limite(3, 9000);

        assertThatThrownBy(() -> limite.reservar(9001))
                .isInstanceOf(VoyageException.class)
                .hasMessageContaining("9001")
                .hasMessageContaining("9000");
    }

    @Test
    void variasLinhasDeExecucaoAoMesmoTempoNaoFuramOLimite() throws Exception {
        var limite = limite(3, 9000);
        List<Instant> liberadas = Collections.synchronizedList(new ArrayList<>());

        // O chat (uma linha do servidor web) e a vetorização (outra) usam o mesmo limitador.
        try (ExecutorService linhas = Executors.newFixedThreadPool(8)) {
            List<Future<?>> tarefas = new ArrayList<>();
            for (int t = 0; t < 8; t++) {
                tarefas.add(linhas.submit(() -> {
                    for (int i = 0; i < 4; i++) {
                        var reserva = limite.reservar(100);
                        liberadas.add(reserva.instante());
                        reserva.confirmar(100);
                    }
                }));
            }
            for (Future<?> f : tarefas) {
                f.get();
            }
        }

        assertThat(liberadas).hasSize(32);
        for (Instant inicio : liberadas) {
            long naJanela = liberadas.stream()
                    .filter(x -> !x.isBefore(inicio) && x.isBefore(inicio.plus(JANELA)))
                    .count();
            assertThat(naJanela).as("chamadas na janela que começa em %s", inicio).isLessThanOrEqualTo(3);
        }
    }
}
