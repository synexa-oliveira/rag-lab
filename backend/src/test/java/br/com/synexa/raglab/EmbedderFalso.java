package br.com.synexa.raglab;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import br.com.synexa.raglab.embedding.Embedder;
import br.com.synexa.raglab.embedding.TipoDeTexto;
import br.com.synexa.raglab.embedding.Vetorizacao;
import br.com.synexa.raglab.embedding.VoyageException;

/**
 * Embedder de teste: não gasta a cota da Voyage, conta as chamadas e deixa o teste agir no meio
 * de uma delas (falhar, mudar o banco, disparar outra chamada). Entra no lugar do VoyageEmbedder
 * com {@code @Import(EmbedderFalso.Configuracao.class)}.
 */
public class EmbedderFalso implements Embedder {

    public static final String MODELO = "falso-1";

    public final List<List<String>> chamadas = new ArrayList<>();
    public final List<TipoDeTexto> tipos = new ArrayList<>();
    public int falharNaChamada = -1;
    public Runnable duranteAChamada = () -> { };
    /** Que vetor cada texto recebe; o padrão é um vetor de uns. */
    public Function<String, float[]> vetorDe = texto -> uns();

    @Override
    public Vetorizacao vetorizar(List<String> textos, TipoDeTexto tipo) {
        chamadas.add(textos);
        tipos.add(tipo);
        Runnable agir = duranteAChamada;
        duranteAChamada = () -> { };
        agir.run();
        if (chamadas.size() == falharNaChamada) {
            throw new VoyageException("Voyage fora do ar (falso)");
        }
        return new Vetorizacao(textos.stream().map(vetorDe).toList(), textos.size());
    }

    @Override
    public String modelo() {
        return MODELO;
    }

    public void zerar() {
        chamadas.clear();
        tipos.clear();
        falharNaChamada = -1;
        duranteAChamada = () -> { };
        vetorDe = texto -> uns();
    }

    /** Vetor de 1024 posições com 1 só na posição pedida: dois desses são o mais distantes possível. */
    public static float[] eixo(int posicao) {
        float[] v = new float[1024];
        v[posicao] = 1f;
        return v;
    }

    static float[] uns() {
        float[] v = new float[1024];
        Arrays.fill(v, 1f);
        return v;
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class Configuracao {
        @Bean
        @Primary
        EmbedderFalso embedderFalso() {
            return new EmbedderFalso();
        }
    }
}
