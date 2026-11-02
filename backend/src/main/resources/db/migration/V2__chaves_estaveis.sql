-- Chaves que não mudam a cada importação (docs/fases/fase-1.md). O id serial muda quando o
-- catálogo é reimportado; a avaliação precisa dizer "a fonte certa era esta" de forma estável.
-- As tabelas ainda estão vazias quando esta migração roda, por isso o "not null" direto.
alter table documento add column slug text not null unique;

-- produto:<SKU> ou documento:<slug>#<seção>
alter table trecho add column chave text not null unique;
