"""Compara os balões encontrados agora com os aceitos antes e desenha cada um que mudou."""

import json
import sys
from pathlib import Path

import cv2
import numpy as np

MOVIDO = 3
PINTURA_MUDADA = 0.02
COLUNAS, LARGURA, ALTURA, TITULO = 2, 900, 330, 26


def area(bloco):
    return [bloco["x"], bloco["y"], bloco["x"] + bloco["width"], bloco["y"] + bloco["height"]]


def sobreposicao(a, b):
    largura = min(a[2], b[2]) - max(a[0], b[0])
    altura = min(a[3], b[3]) - max(a[1], b[1])
    if largura <= 0 or altura <= 0:
        return 0
    menor = min((a[2] - a[0]) * (a[3] - a[1]), (b[2] - b[0]) * (b[3] - b[1]))
    return largura * altura / max(menor, 1)


def pares(antes, agora):
    """Junta cada bloco de antes ao de agora com o mesmo texto ou no mesmo lugar."""
    livres = list(range(len(agora)))
    for achado in antes:
        notas = [
            (sobreposicao(area(achado["block"]), area(agora[i]["block"]))
             + (agora[i]["block"]["text"] == achado["block"]["text"]), i)
            for i in livres
        ]
        nota, melhor = max(notas, default=(0, None))
        if nota < 0.5:
            yield achado, None
            continue
        livres.remove(melhor)
        yield achado, agora[melhor]
    for i in livres:
        yield None, agora[i]


def pintura(achado, forma):
    mascara = np.zeros(forma[:2], bool)
    for parte in (achado["block"].get("bubble") or []) if achado else []:
        x, y = round(parte["x"]), round(parte["y"])
        mascara[max(y, 0):y + round(parte["height"]), max(x, 0):x + round(parte["width"])] = True
    return mascara


def mudancas(antes, agora, forma):
    if antes is None:
        return ["bloco novo"]
    if agora is None:
        return ["bloco sumiu"]
    lista = []
    a, b = antes["block"], agora["block"]
    if a["text"] != b["text"]:
        lista.append("texto")
    if max(abs(x - y) for x, y in zip(area(a), area(b))) > MOVIDO:
        lista.append("lugar")
    pintado_antes, pintado_agora = pintura(antes, forma), pintura(agora, forma)
    if (pintado_antes ^ pintado_agora).sum() > PINTURA_MUDADA * max((pintado_antes | pintado_agora).sum(), 1):
        lista.append("pintura")
    if antes["isAskedAgain"] != agora["isAskedAgain"]:
        lista.append("agora pergunta de novo" if agora["isAskedAgain"] else "não pergunta mais de novo")
    return lista


def quadro(pagina, antes, agora, titulo):
    """Mostra o original, o de antes e o de agora lado a lado, com a pintura em verde e a caixa do texto em vermelho."""
    limites = []
    for achado in (antes, agora):
        if achado:
            limites.append(area(achado["block"]))
            limites += [area(parte) for parte in achado["block"].get("bubble") or []]
    limites = np.array(limites)
    altura, largura = pagina.shape[:2]
    esquerda, topo = (max(int(v) - 20, 0) for v in limites[:, :2].min(0))
    direita, base = (int(v) + 20 for v in limites[:, 2:].max(0))
    vistas = [pagina[topo:min(base, altura), esquerda:min(direita, largura)]]
    for achado in (antes, agora):
        vista = pagina.copy()
        if achado:
            onde = pintura(achado, pagina.shape)
            vista[onde] = (vista[onde] * 0.4 + np.array([110, 220, 80]) * 0.6).astype("uint8")
            x, y, X, Y = (round(v) for v in area(achado["block"]))
            cv2.rectangle(vista, (x, y), (X, Y), (0, 0, 230), 2)
        vistas.append(vista[topo:min(base, altura), esquerda:min(direita, largura)])
    linha = np.hstack([cv2.copyMakeBorder(v, 0, 0, 0, 8, cv2.BORDER_CONSTANT, value=(255, 255, 255)) for v in vistas])
    escala = min((LARGURA - 10) / linha.shape[1], (ALTURA - TITULO - 10) / linha.shape[0], 2)
    linha = cv2.resize(linha, None, fx=escala, fy=escala, interpolation=cv2.INTER_AREA)
    tela = np.full((ALTURA, LARGURA, 3), 255, "uint8")
    tela[TITULO:TITULO + linha.shape[0], :linha.shape[1]] = linha
    cv2.putText(tela, titulo, (4, 18), cv2.FONT_HERSHEY_SIMPLEX, 0.5, (0, 0, 0), 1, cv2.LINE_AA)
    return tela


def sem_acentos(texto):
    return texto.translate(str.maketrans("ãáçéíóú", "aaceiou"))


def comparar(capitulo, resultado, saida):
    aceito = json.loads((capitulo / "aceito.json").read_text(encoding="utf-8"))
    agora = json.loads(resultado.read_text(encoding="utf-8"))
    paginas = {arquivo.stem: arquivo for arquivo in (capitulo / "paginas").iterdir()}
    quadros, linhas = [], []
    for nome in sorted(aceito.keys() | agora.keys()):
        if aceito.get(nome) == agora.get(nome):
            continue
        pagina = cv2.imdecode(np.fromfile(paginas[nome], "uint8"), cv2.IMREAD_COLOR)
        for antes, depois in pares(aceito.get(nome, []), agora.get(nome, [])):
            lista = mudancas(antes, depois, pagina.shape)
            if not lista:
                continue
            texto = (depois or antes)["block"]["text"].replace("\n", " ")
            linhas.append(f"  página {nome}: {', '.join(lista)}: {texto[:50]}")
            # Perguntar de novo não muda nada na página
            if any("pergunta" not in mudanca for mudanca in lista):
                quadros.append(quadro(pagina, antes, depois, sem_acentos(f"{nome}: {', '.join(lista)}")))
    total = sum(len(achados) for achados in agora.values())
    print(f"{capitulo.name}: {len(linhas)} de {total} blocos mudaram")
    print("\n".join(linhas), end="\n" if linhas else "")
    por_folha = 2 * 6
    for inicio in range(0, len(quadros), por_folha):
        folha = quadros[inicio:inicio + por_folha]
        folha += [np.full_like(folha[0], 255)] * (-len(folha) % COLUNAS)
        imagem = np.vstack([np.hstack(folha[i:i + COLUNAS]) for i in range(0, len(folha), COLUNAS)])
        destino = saida / f"{capitulo.name}-{inicio // por_folha + 1}.png"
        cv2.imencode(".png", imagem)[1].tofile(destino)
        print(f"  {destino}")
    return len(linhas)


if __name__ == "__main__":
    saida = Path(sys.argv[1])
    capitulos = [Path(caminho) for caminho in sys.argv[2:]]
    mudou = 0
    for capitulo in capitulos:
        if (capitulo / "aceito.json").exists():
            mudou += comparar(capitulo, saida / f"{capitulo.name}.json", saida)
        else:
            print(f"{capitulo.name}: ainda sem resultado aceito. Confira e rode com --aceitar.")
            mudou += 1
    print("Nada mudou." if mudou == 0 else f"{mudou} mudanças. Confira as imagens: original, antes e agora.")
    sys.exit(1 if mudou else 0)
