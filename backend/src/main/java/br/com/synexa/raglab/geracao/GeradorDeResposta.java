package br.com.synexa.raglab.geracao;

import java.util.List;

import br.com.synexa.raglab.busca.TrechoEncontrado;

/**
 * Quem escreve a resposta a partir dos trechos. É uma interface nossa para trocar o claude.exe
 * pela API do Claude só por configuração, quando a demo for para a internet (desenho, D4 e R3).
 */
public interface GeradorDeResposta {

    RespostaGerada responder(String pergunta, List<TrechoEncontrado> trechos);
}
