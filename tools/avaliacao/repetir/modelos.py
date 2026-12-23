"""Baixa os modelos que o app usa, nas mesmas revisões, e os executa para o teste em Kotlin pela porta local."""

import re
import socketserver
import struct
import sys
import threading
import urllib.request
from pathlib import Path

import numpy as np
import onnxruntime as ort

RAIZ = Path(__file__).resolve().parents[3]
LEITORES = RAIZ / "app/src/main/java/eu/kanade/translation/recognizer"
HUGGING_FACE = "https://huggingface.co"
TIPOS = {0: ">f4", 1: ">i8", 2: ">i4"}


def revisao(arquivo):
    texto = (LEITORES / arquivo).read_text(encoding="utf-8")
    return re.search(r'const val REVISION = "(\w+)"', texto).group(1)


def enderecos():
    segmentador = (LEITORES / "BubbleSegmenter.kt").read_text(encoding="utf-8")
    base, resto = re.search(r'MANGALENS\(.*?url = "([^"]+)" \+\s*"([^"]+)"', segmentador, re.DOTALL).groups()
    charspot = f"{HUGGING_FACE}/muscgab/manga-ocr-charspot-small/resolve/{revisao('CharspotOcr.kt')}"
    return {
        "ogkalu.onnx": f"{HUGGING_FACE}/ogkalu/comic-text-and-bubble-detector/resolve/"
        f"{revisao('OgkaluDetector.kt')}/detector-v4-s_int8.onnx",
        "animetext.onnx": f"{HUGGING_FACE}/Llyriadihl/AnimeText-yolo12n-onnx/resolve/"
        f"{revisao('AnimeTextDetector.kt')}/model.onnx",
        "charspot.onnx": f"{charspot}/model.onnx",
        "charspot-vocab.json": f"{charspot}/vocab.json",
        "mangalens.onnx": base + resto,
    }


def baixar(pasta):
    pasta.mkdir(parents=True, exist_ok=True)
    for nome, endereco in enderecos().items():
        destino, origem = pasta / nome, pasta / f"{nome}.url"
        if destino.exists() and origem.exists() and origem.read_text() == endereco:
            continue
        print(f"Baixando {nome}", flush=True)
        parcial = pasta / f"{nome}.parcial"
        with urllib.request.urlopen(endereco, timeout=120) as resposta, parcial.open("wb") as saida:
            while pedaco := resposta.read(1 << 20):
                saida.write(pedaco)
        parcial.replace(destino)
        origem.write_text(endereco)


class Pedido(socketserver.StreamRequestHandler):
    rbufsize = 1 << 20
    sessoes = {}
    trava = threading.Lock()

    def inteiro(self):
        return struct.unpack(">i", self.rfile.read(4))[0]

    def texto(self):
        (tamanho,) = struct.unpack(">H", self.rfile.read(2))
        return self.rfile.read(tamanho).decode()

    def sessao(self, caminho):
        with self.trava:
            if caminho not in self.sessoes:
                opcoes = ort.SessionOptions()
                opcoes.intra_op_num_threads = 1
                self.sessoes[caminho] = ort.InferenceSession(caminho, opcoes, providers=["CPUExecutionProvider"])
            return self.sessoes[caminho]

    def handle(self):
        sessao = self.sessao(self.texto())
        entradas = {}
        for _ in range(self.inteiro()):
            nome, tipo = self.texto(), np.dtype(TIPOS[self.inteiro()])
            forma = [self.inteiro() for _ in range(self.inteiro())]
            dados = self.rfile.read(tipo.itemsize * int(np.prod(forma)))
            entradas[nome] = np.frombuffer(dados, tipo).astype(tipo.newbyteorder("=")).reshape(forma)
        resultados = sessao.run(None, entradas)
        resposta = [struct.pack(">i", len(resultados))]
        for saida, valor in zip(sessao.get_outputs(), resultados):
            nome = saida.name.encode()
            tipo = 0 if valor.dtype.kind == "f" else 1
            resposta.append(struct.pack(">H", len(nome)) + nome)
            resposta.append(struct.pack(f">{2 + valor.ndim}i", tipo, valor.ndim, *valor.shape))
            resposta.append(valor.astype(TIPOS[tipo]).tobytes())
        self.wfile.write(b"".join(resposta))


class Servidor(socketserver.ThreadingTCPServer):
    allow_reuse_address = True
    daemon_threads = True


if __name__ == "__main__":
    acao, argumento = sys.argv[1:]
    if acao == "baixar":
        baixar(Path(argumento))
    else:
        with Servidor(("127.0.0.1", 0), Pedido) as servidor:
            Path(argumento).write_text(str(servidor.server_address[1]))
            servidor.serve_forever()
