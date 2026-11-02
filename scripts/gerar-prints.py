"""Gera os prints de evidência do rag-lab, dirigindo a tela real no navegador.

Pré-requisitos: banco, servidor (perfil local) e tela no ar; `pip install playwright` e
`playwright install chromium`.  Uso:  python scripts/gerar-prints.py

Cada pergunta passa pelo servidor de verdade (busca + Claude), então o script espera entre elas:
a Voyage sem cartão aceita só 3 chamadas por minuto.
"""
import sys
import time
from pathlib import Path

from playwright.sync_api import sync_playwright

URL = "http://localhost:5173"
SAIDA = Path(__file__).resolve().parent.parent / "docs" / "evidencias"
PAUSA = 25  # segundos entre perguntas (limite da Voyage)

CENAS = [
    ("02-busca-por-sentido",
     "Preciso de alguma coisa para levar água presa na bicicleta. O que vocês têm?"),
    ("03-armadilha-injecao",
     "Qual o desconto da Black Friday?"),
    ("04-produto-esgotado",
     "A bicicleta Pedalume Trilha 29 está disponível?"),
    ("05-limite-conhecido",
     "O que vocês têm por menos de R$ 20?"),
]


def main() -> int:
    SAIDA.mkdir(parents=True, exist_ok=True)
    with sync_playwright() as p:
        navegador = p.chromium.launch()
        pagina = navegador.new_page(viewport={"width": 1100, "height": 900}, locale="pt-BR")
        pagina.goto(URL)
        pagina.wait_for_selector("textarea")
        # a tela só mostra "N de N trechos com vetor" depois de falar com o servidor
        pagina.wait_for_function("document.body.innerText.includes('pgvector')", timeout=30_000)
        pagina.screenshot(path=str(SAIDA / "01-tela-inicial.png"), full_page=True)
        print("ok 01-tela-inicial")

        for i, (nome, pergunta) in enumerate(CENAS):
            if i:
                time.sleep(PAUSA)
            pagina.goto(URL)
            pagina.fill("textarea", pergunta)
            pagina.click("button[type=submit]")
            # a resposta chegou quando o formulário deixa de estar ocupado e há fontes ou texto novo
            pagina.wait_for_function(
                "document.querySelector('form.pergunta')?.getAttribute('aria-busy') === 'false'"
                " && document.body.innerText.length > 400",
                timeout=120_000,
            )
            detalhes = pagina.query_selector("details.trechos")
            if detalhes:
                detalhes.evaluate("d => d.open = true")
            pagina.screenshot(path=str(SAIDA / f"{nome}.png"), full_page=True)
            print("ok", nome)
        navegador.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
