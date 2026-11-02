package br.com.synexa.raglab.catalogo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lê a pasta dados/ e devolve o catálogo validado. Valida tudo ANTES de o banco ser apagado: um
 * arquivo com defeito tem de parar a importação com uma mensagem clara, não deixar o banco vazio.
 *
 * <pre>
 * dados/
 *   produtos/*.json            uma lista de produtos por arquivo (uma categoria cada)
 *   documentos/politicas/*.md  tipo "politica"
 *   documentos/faq/*.md        tipo "faq"
 * </pre>
 */
public final class LeitorDeCatalogo {

    // Campo com nome errado no JSON (ex.: "preco" em vez de "precoCentavos") vira erro, não zero.
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private static final Map<String, String> TIPO_POR_PASTA = Map.of("politicas", "politica", "faq", "faq");

    /** Como está no arquivo: números como Integer para saber se o campo faltou (null), e não virar 0. */
    private record ProdutoNoArquivo(String sku, String nome, String marca, String categoria,
            Integer precoCentavos, Integer estoque, String descricao) {
    }

    private LeitorDeCatalogo() {
    }

    public static Catalogo ler(Path pasta) {
        return new Catalogo(lerProdutos(pasta.resolve("produtos")), lerDocumentos(pasta.resolve("documentos")));
    }

    private static List<Produto> lerProdutos(Path pasta) {
        List<Produto> produtos = new ArrayList<>();
        Set<String> skus = new HashSet<>();
        for (Path arquivo : listar(pasta, ".json")) {
            ProdutoNoArquivo[] lidos;
            try {
                lidos = JSON.readValue(arquivo.toFile(), ProdutoNoArquivo[].class);
            } catch (JacksonException e) {
                throw new CatalogoInvalidoException(arquivo.getFileName() + ": JSON inválido: " + e.getOriginalMessage(), e);
            }
            for (ProdutoNoArquivo p : lidos) {
                Produto produto = validar(p, arquivo.getFileName().toString());
                if (!skus.add(produto.sku())) {
                    throw new CatalogoInvalidoException(arquivo.getFileName() + ": SKU repetido " + produto.sku());
                }
                produtos.add(produto);
            }
        }
        return produtos;
    }

    private static Produto validar(ProdutoNoArquivo p, String arquivo) {
        String onde = arquivo + ", produto " + (p.sku() == null ? "sem SKU" : p.sku());
        exigir(p.sku(), "sku", onde);
        exigir(p.nome(), "nome", onde);
        exigir(p.marca(), "marca", onde);
        exigir(p.categoria(), "categoria", onde);
        exigir(p.descricao(), "descricao", onde);
        if (p.precoCentavos() == null || p.precoCentavos() < 0) {
            throw new CatalogoInvalidoException(onde + ": preço (precoCentavos) ausente ou negativo");
        }
        if (p.estoque() == null || p.estoque() < 0) {
            throw new CatalogoInvalidoException(onde + ": estoque ausente ou negativo");
        }
        return new Produto(p.sku(), p.nome(), p.marca(), p.categoria(), p.precoCentavos(), p.estoque(),
                p.descricao());
    }

    private static void exigir(String valor, String campo, String onde) {
        if (valor == null || valor.isBlank()) {
            throw new CatalogoInvalidoException(onde + ": campo \"" + campo + "\" vazio ou ausente");
        }
    }

    private static List<Documento> lerDocumentos(Path pasta) {
        List<Documento> documentos = new ArrayList<>();
        Set<String> slugs = new HashSet<>();
        for (var tipo : TIPO_POR_PASTA.entrySet()) {
            for (Path arquivo : listar(pasta.resolve(tipo.getKey()), ".md")) {
                String nome = arquivo.getFileName().toString();
                String slug = nome.substring(0, nome.length() - ".md".length());
                // O Windows salva com \r\n; o Recortador só precisa lidar com \n.
                String conteudo = lerTexto(arquivo).replace("\r\n", "\n");
                String primeiraLinha = conteudo.strip().lines().findFirst().orElse("");
                if (!primeiraLinha.startsWith("# ")) {
                    throw new CatalogoInvalidoException(nome + ": a primeira linha tem de ser o título (\"# Título\")");
                }
                if (!slugs.add(slug)) {
                    throw new CatalogoInvalidoException(nome + ": já existe outro documento chamado " + slug);
                }
                documentos.add(new Documento(slug, tipo.getValue(), primeiraLinha.substring(2).strip(), conteudo));
            }
        }
        return documentos;
    }

    /** Arquivos em ordem de nome, para a importação sair igual em qualquer máquina. */
    private static List<Path> listar(Path pasta, String extensao) {
        if (!Files.isDirectory(pasta)) {
            return List.of();
        }
        try (Stream<Path> arquivos = Files.list(pasta)) {
            return arquivos.filter(a -> a.getFileName().toString().endsWith(extensao)).sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static String lerTexto(Path arquivo) {
        try {
            return Files.readString(arquivo, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
