-- Qual modelo gerou cada vetor (docs/fases/fase-2.md). Vetores de modelos diferentes não se
-- comparam: a distância entre eles não quer dizer nada, e o erro não aparece, só piora a busca.
-- A busca usa só os vetores do modelo configurado; o Vetorizador refaz os de outro modelo.
alter table trecho add column embedding_modelo text;

-- Vetor e modelo andam juntos: os dois nulos ou os dois preenchidos.
alter table trecho add constraint trecho_vetor_com_modelo
    check ((embedding is null) = (embedding_modelo is null));
