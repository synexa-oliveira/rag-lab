# Catálogo da Ponto de Largada (fictício)

Uma loja de esporte e lazer **inventada** para o laboratório de RAG. As marcas, os produtos, os
preços e as políticas são fictícios. Nada aqui vem de loja real.

| Pasta | O que tem |
|---|---|
| `produtos/` | Um arquivo por categoria (8), com 24 produtos cada. Preço em centavos (`27990` = R$ 279,90) |
| `documentos/politicas/` | Troca, frete, pagamento e garantia. Cada seção `## ` vira um trecho |
| `documentos/faq/` | Perguntas frequentes e avaliações de clientes (uma delas tem texto de injeção de propósito: é uma armadilha da avaliação) |

Para carregar no banco: com o servidor rodando, `curl -X POST http://localhost:8080/api/reindexar`.
