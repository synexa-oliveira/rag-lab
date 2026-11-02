# Contrato de UI — rag-lab

> E2.5 da esteira de desenvolvimento, versão **curta** (laboratório, uma tela). Aprovado pelo
> Henrique em 31/10/2026, na abertura da Fase 2. Projeto novo: a matriz nasce com ✗ e cada ✗
> vira tarefa da fase (T8 em `docs/fases/fase-2.md`); o ✓ só entra com a prova.

## Telas

| Tela | Rota | Para que serve | Quem vê |
|---|---|---|---|
| Chat | `/` | Perguntar ao catálogo da loja fictícia e ver a resposta, as fontes e os trechos que a busca trouxe | Henrique, no computador dele |

## Matriz de estados

**Regra:** todo ✓ cita um arquivo:linha ou um teste. ✓ sem prova não vale.

| Tela | Carregando | Vazio | Erro | Sem permissão | Sucesso | Recusa pela regra |
|---|---|---|---|---|---|---|
| Chat | ✓ "Pensando… N s", botão travado e campo só leitura (`frontend/src/App.tsx:120-136`); clique duplo vira 1 pedido pela trava `emVoo` (`App.tsx:84`) | ✓ exemplos de pergunta e "N de 220 trechos com vetor" (`App.tsx:140`, `App.tsx:181`); sem vetor, o topo manda vetorizar | ✓ servidor fora, rede caída e 503 mostram uma frase que diz o que fazer (`App.tsx:47`, `App.tsx:165`, `App.tsx:178`); a pergunta continua no campo (`App.tsx:91`); 400 vem com `{"erro"}` do servidor (`PerguntasTest`); banco fora = 503 "o Docker está ligado?" em 5 s (`PerguntasTest`, provado com o banco desligado em 31/10); o campo não passa de 500 (`App.tsx:120`) | n/a: sem login, servidor só em `127.0.0.1` (desenho R9) | ✓ resposta, fontes numeradas com preço e estoque, tempos e a lista recolhível dos trechos com ★ no citado (`App.tsx:198-245`) | ✓ "Não encontrei no catálogo" com rótulo e borda próprios, sem fontes, ainda com os trechos (`App.tsx:198`) |

Prova no navegador (31/10/2026): script Playwright descartável com respostas simuladas para cada
estado, **23 de 23 conferências**, inclusive no celular (390 px, sem rolagem lateral). Lista e
capturas em `docs/fases/fase-2.md`, "Medições da T8".

## Fluxos críticos

Sem dinheiro, login ou dado pessoal: o laboratório não tem nenhum. O fluxo que importa para a UAT:

| Fluxo | Passos | Teste |
|---|---|---|
| Perguntar | abrir → perguntar → pensando → resposta com fonte → abrir os trechos → perguntar armadilha → "não encontrei" → derrubar o servidor → erro legível | conferido no navegador com Playwright na T8 (captura em `docs/fases/fase-2.md`) |

## Direção visual, tokens e componentes

- **Direção:** nenhuma ainda, de propósito. A F2 usa a tela crua de laboratório; a aparência
  para mostrar a lojista é a F4 ("Vitrine"), com o ciclo do `synexa-frontend`.
- **Tokens:** `frontend/src/index.css` (os do modelo do Vite, ainda sem identidade).
- **Componentes compartilhados:** nenhum (uma tela só).
