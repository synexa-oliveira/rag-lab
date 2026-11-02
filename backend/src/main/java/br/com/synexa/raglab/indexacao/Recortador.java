package br.com.synexa.raglab.indexacao;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import br.com.synexa.raglab.catalogo.Catalogo;
import br.com.synexa.raglab.catalogo.CatalogoInvalidoException;
import br.com.synexa.raglab.catalogo.Documento;
import br.com.synexa.raglab.catalogo.Produto;

/**
 * Corta o catálogo nos pedaços que a busca vai encontrar (docs/02-arquitetura.md, seção 5).
 *
 * Por que recortar: a IA recebe só os 8 melhores trechos. Uma política inteira num trecho só
 * gastaria espaço com o que não foi perguntado; uma frase solta perderia o assunto. Por isso:
 * - produto = 1 trecho (nome, marca, categoria, descrição);
 * - documento = 1 trecho por seção "## ", sempre com o título do documento na frente.
 */
public final class Recortador {

    private Recortador() {
    }

    public static List<Trecho> recortar(Catalogo catalogo) {
        List<Trecho> trechos = new ArrayList<>();
        for (Produto p : catalogo.produtos()) {
            // Sem preço e estoque: eles mudam e ficam na coluna; o gerador recebe o valor atual.
            String texto = p.nome() + ". Marca: " + p.marca() + ". Categoria: " + p.categoria() + ". " + p.descricao();
            trechos.add(new Trecho("produto:" + p.sku(), p.sku(), null, texto));
        }
        for (Documento d : catalogo.documentos()) {
            trechos.addAll(recortar(d));
        }

        Set<String> chaves = new HashSet<>();
        for (Trecho t : trechos) {
            if (!chaves.add(t.chave())) {
                throw new CatalogoInvalidoException("chave repetida " + t.chave()
                        + ": duas seções com o mesmo título no mesmo documento");
            }
        }
        return trechos;
    }

    private static List<Trecho> recortar(Documento d) {
        List<Trecho> trechos = new ArrayList<>();
        String secao = null;              // null = ainda na introdução, antes do primeiro "## "
        StringBuilder corpo = new StringBuilder();
        for (String linha : d.conteudo().lines().toList()) {
            if (linha.startsWith("# ")) {
                continue;                 // o título do documento já vai na frente de cada trecho
            }
            if (linha.startsWith("## ")) {
                fechar(d, secao, corpo, trechos);
                secao = linha.substring(3).strip();
                corpo.setLength(0);
            } else {
                corpo.append(linha).append('\n');
            }
        }
        fechar(d, secao, corpo, trechos);
        return trechos;
    }

    private static void fechar(Documento d, String secao, StringBuilder corpo, List<Trecho> trechos) {
        String texto = corpo.toString().strip();
        if (texto.isEmpty()) {
            return;                       // documento sem introdução não gera trecho vazio
        }
        String chave = "documento:" + d.slug() + "#" + (secao == null ? "introducao" : slug(secao));
        String cabecalho = secao == null ? d.titulo() : d.titulo() + " — " + secao;
        trechos.add(new Trecho(chave, null, d.slug(), cabecalho + "\n\n" + texto));
    }

    /** "Devolução por arrependimento" vira "devolucao-por-arrependimento". */
    static String slug(String titulo) {
        String semAcento = Normalizer.normalize(titulo, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.toLowerCase().replaceAll("[^a-z0-9]+", "-").replaceAll("(^-|-$)", "");
    }
}
