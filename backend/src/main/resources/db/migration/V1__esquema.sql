-- Esquema do laboratório (docs/02-arquitetura.md, seção 5).
create extension if not exists vector;
create extension if not exists unaccent;

-- unaccent() não é IMMUTABLE, e coluna gerada só aceita função IMMUTABLE.
-- Fixar o dicionário pelo nome completo é o que torna seguro declarar assim.
create function sem_acento(t text) returns text
    language sql immutable parallel safe strict
    as $$ select public.unaccent('public.unaccent'::regdictionary, t) $$;

create table produto (
    id             serial primary key,
    sku            text not null unique,
    nome           text not null,
    descricao      text not null,
    categoria      text not null,
    marca          text not null,
    preco_centavos integer not null check (preco_centavos >= 0),
    estoque        integer not null check (estoque >= 0)
);

create table documento (
    id       serial primary key,
    tipo     text not null check (tipo in ('politica', 'faq')),
    titulo   text not null,
    conteudo text not null
);

-- Um trecho vem de um produto OU de um documento, nunca dos dois.
-- Preço e estoque NÃO entram no texto: ficam nas colunas de produto.
create table trecho (
    id           serial primary key,
    produto_id   integer references produto on delete cascade,
    documento_id integer references documento on delete cascade,
    texto        text not null,
    embedding    vector(1024),
    tsv          tsvector generated always as (to_tsvector('portuguese', sem_acento(texto))) stored,
    check (num_nonnulls(produto_id, documento_id) = 1)
);

-- Busca por palavra. Sem índice HNSW de propósito: com ~250 trechos a busca exata
-- é instantânea, e o HNSW com WHERE pode devolver menos resultados que o pedido.
create index trecho_tsv_idx on trecho using gin (tsv);
