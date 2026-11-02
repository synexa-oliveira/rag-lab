package br.com.synexa.raglab.geracao;

import tools.jackson.databind.JsonNode;

/**
 * O que volta de uma chamada ao claude.exe.
 *
 * @param estruturada      o JSON no formato pedido pelo --json-schema
 * @param tokensDeContexto tudo que o modelo leu, SOMANDO as passadas (é o que gasta a assinatura)
 * @param duracaoMs        tempo da chamada medido pelo próprio CLI
 * @param passadasPeloModelo quantas vezes o modelo foi chamado. Com --json-schema, às vezes ele
 *                         responde em texto solto e o CLI pede de novo (medido em 31/10): duas
 *                         passadas leem o contexto duas vezes. A prova de isolamento (R1) é o
 *                         contexto POR passada: tokensDeContexto / passadasPeloModelo
 */
public record RespostaClaude(JsonNode estruturada, long tokensDeContexto, long duracaoMs, int passadasPeloModelo) {
}
