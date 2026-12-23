<div align="center">

<img src="./.github/assets/logo.png" alt="MihonWT logo" title="MihonWT logo" width="80"/>

# MihonWT

### Leia mangás e quadrinhos no seu idioma, direto nos balões

[![Última versão](https://img.shields.io/github/v/release/LirouVictor/mihonwt?labelColor=27303D&color=043b69)](https://github.com/LirouVictor/mihonwt/releases/latest)
[![Licença Apache-2.0](https://img.shields.io/github/license/LirouVictor/mihonwt?labelColor=27303D&color=0877d2)](/LICENSE)

</div>

**[Site oficial](https://lirouvictor.github.io/mihonwt/?lang=pt)** · [English](README.md) · [Guia de tradução](docs/TRADUCAO.md) · [Documentação](docs/INDEX.md)

O **MihonWT** é um leitor de mangás para Android que traduz o texto **dentro dos próprios balões**. Ele lê
quadrinhos, mangás e webtoons **em inglês** e **raws em japonês** e escreve a tradução em português do Brasil,
espanhol (América Latina ou Espanha), inglês, francês, italiano ou alemão. Prefere a arte intacta? Toque em uma fala
para ver só a tradução dela.

Funciona sem conta, com o tradutor offline no próprio celular, ou com DeepL, Gemini e outros serviços.

### Exemplos

Prints reais do app, com a página original à esquerda.

| Original em inglês | Português | Espanhol |
| :---: | :---: | :---: |
| <img src=".github/assets/samples/dandadan-en.jpg" alt="Página de Dandadan com balões em inglês" width="260"/> | <img src=".github/assets/samples/dandadan-pt.jpg" alt="A mesma página traduzida para português" width="260"/> | <img src=".github/assets/samples/dandadan-es.jpg" alt="A mesma página traduzida para espanhol" width="260"/> |

| Raw em japonês | Inglês | Português |
| :---: | :---: | :---: |
| <img src=".github/assets/samples/jjk-ja.jpg" alt="Página de Jujutsu Kaisen com balões em japonês" width="260"/> | <img src=".github/assets/samples/jjk-en.jpg" alt="A mesma página traduzida para inglês" width="260"/> | <img src=".github/assets/samples/jjk-pt.jpg" alt="A mesma página traduzida para português" width="260"/> |

<sub>Dandadan © Yukinobu Tatsu, Jujutsu Kaisen © Gege Akutami, Shueisha. Trechos usados só para demonstrar a tradução.
No [site](https://lirouvictor.github.io/mihonwt/) dá para arrastar e comparar.</sub>

## Instalar

1. [Baixe o APK da versão mais recente](https://github.com/LirouVictor/mihonwt/releases/latest) em um celular
   **Android 8 ou superior, arm64**. Procure o arquivo `MihonWT-vX.Y.Z.apk`.
2. Abra o APK e confirme a instalação. O pacote `app.mihonwt` permite manter o Mihon instalado ao lado.
3. Nas próximas versões, use o atualizador do app para preservar biblioteca e configurações.

Este é um fork independente do [Mihon](https://github.com/mihonapp/mihon). Relate problemas do MihonWT
[neste repositório](https://github.com/LirouVictor/mihonwt/issues).

## Traduzir o primeiro capítulo

Em **Configurações › Tradução**, escolha uma das opções de **Configuração rápida**. Elas traduzem para o
idioma do app. Para outro idioma, troque **Idioma da tradução** logo abaixo.

| Quero… | Opção | O que falta fazer |
| --- | --- | --- |
| Ler mangá em inglês sem criar conta | **Mangá em inglês, offline** | Conecte-se ao Wi-Fi no primeiro uso para baixar o modelo de idioma. |
| Ler mangá em inglês com o contexto das páginas | **Mangá em inglês, Gemini** | Toque no atalho do Google AI Studio, crie a chave, volte ao app, cole em **Chave da API** e confira **Modelo**. |
| Ler raw em japonês sem criar conta | **Raw em japonês, offline** | Conecte-se ao Wi-Fi no primeiro uso: o app baixa o leitor de japonês (cerca de 78 MB) e o modelo de idioma. |
| Ler raw em japonês com o contexto das páginas | **Raw em japonês, Gemini** | Configure a chave como no Gemini acima. O primeiro uso baixa o leitor de japonês (cerca de 78 MB). |

As opções desligam a tradução ao baixar e a do próximo capítulo. As chaves e os modelos salvos são preservados.
Para configurar à mão, siga o [guia de tradução](docs/TRADUCAO.md).

Abra um capítulo curto de uma fonte online e toque no ícone de tradução na lista de capítulos
ou na barra inferior do leitor. O menu do capítulo mostra o progresso, os erros e os tempos de cada etapa.
Ao aparecer **Pronto para ler**, confira o resultado. **Traduzir de novo** apaga a versão anterior antes da nova tentativa.

## Ajustar a leitura

- **Letras trocadas** — Em **Quem lê o texto**, experimente ML Kit + PP-OCRv6 (baixa cerca de 31 MB na primeira vez),
  que relê só os balões que parecem errados, ou só o PP-OCRv6, que erra menos, porém é mais lento.
  Para letras estilizadas, ML Kit + Baberu relê os balões do detector local e baixa cerca de 158 MB.
- **Raw em japonês** — Escolha **Japonês** em **Idioma do mangá**. O leitor charspot lê cada balão inteiro, na ordem
  de leitura e sem furigana. Num capítulo de teste, um modelo maior do Gemini (flash em vez de flash-lite)
  traduziu o japonês bem melhor.
- **Espaço no celular** — Em **Configurações › Tradução**, a lista de modelos baixados mostra o tamanho de cada um
  e permite apagá-los.
- **Falas agrupadas errado** — Compare o detector local com **Só o OCR** ou, se o Gemini traduz, **Gemini, pela imagem**.
  Confira se entraram placas e onomatopeias.
- **Fonte dos balões** — Escolha Kalam Bold, Shantell Sans Bold, Bangers ou Comic Neue Bold em **Configurações › Tradução**.
- **Preservar o desenho** — Ative **Traduzir só o balão tocado**. Também é possível voltar ao original pelo leitor.
- **Acompanhar uma série** — Use o filtro de grupos para evitar capítulos repetidos. Se desejar, ative
  a tradução ao baixar ou a do próximo capítulo após a metade da leitura. Ambas podem consumir cota.

A tradução no app exige texto em inglês ou japonês e uma fonte online, inclusive para capítulos já baixados.
Arquivos locais importados ainda não entram na fila. Para avaliar um CBZ no computador, veja [Testes](docs/TESTES.md).

## Serviços e privacidade

O Gemini recebe texto e imagens. DeepL, Groq, OpenRouter, Cerebras e servidores compatíveis com OpenAI
recebem texto para tradução. A revisão opcional pode enviar texto ao Groq ou ao Gemini, com imagens se
habilitadas para o Gemini. Verifique preços e cotas antes de usar. As chaves são criptografadas com o
Android Keystore e ficam fora do backup. Após reinstalar o app, insira as chaves novamente.

O tradutor offline roda no celular. Para iniciar o glossário da série, o app ainda pode consultar o título
no AniList, no Jikan e em um modelo configurado. Para evitar tráfego, baixe páginas e modelos antes de desconectar.

## Desenvolvimento

Com JDK 21 e Android SDK, rode `./gradlew check` para verificar o projeto e `./gradlew assembleRelease`
para compilar. Consulte o [mapa do código](docs/MAPA.md), a [arquitetura](docs/ARQUITETURA.md) e o
[histórico de mudanças](CHANGELOG.md). As versões são geradas pelo [fluxo de release](.github/workflows/release.yml).

## Créditos

[Ver contribuidores no GitHub](https://github.com/LirouVictor/mihonwt/graphs/contributors)

O aplicativo deriva do [Mihon](https://github.com/mihonapp/mihon), de Javier Tomás e colaboradores.
O módulo de tradução começou no [TachiyomiAT](https://github.com/mannu691/TachiyomiAT). O projeto usa
[ML Kit](https://developers.google.com/ml-kit), [PaddleOCR](https://github.com/PaddlePaddle/PaddleOCR),
[RapidOCR](https://github.com/RapidAI/RapidOCR), [Baberu](https://huggingface.co/genshiai-daichi/baberu-ocr),
[manga-ocr-charspot](https://huggingface.co/muscgab/manga-ocr-charspot-small) de muscgab (modelo livre só para
uso não comercial, CC BY-NC-SA 4.0), [Ascon Bubble](https://huggingface.co/drmzero/ascon-bubble) de drmzero,
treinado a partir do [detector de ogkalu](https://huggingface.co/ogkalu/comic-text-and-bubble-detector), que o app
também baixa para raws em japonês, [AnimeText](https://huggingface.co/deepghs/AnimeText_yolo) de deepghs (GPL-3.0),
que acha textos fora dos balões, [PP-OCRv6_manga](https://huggingface.co/Kellenok/PP-OCRv6_manga) de Kellenok,
que relê os números em japonês, [Hayai OCR](https://huggingface.co/JustANormalTinkerer/hayai-ocr-v2.7-supernova) de
JustANormalTinkerer, leitor opcional de japonês, os modelos opcionais que contornam os balões,
[MangaLens](https://huggingface.co/huyvux3005/manga109-segmentation-bubble) de huyvux3005 (só para uso não
comercial), [yolov8m_seg-speech-bubble](https://huggingface.co/kitsumed/yolov8m_seg-speech-bubble) de kitsumed
(GPL-3.0) e [MobileSAM](https://github.com/ChaoningZhang/MobileSAM),
[ONNX Runtime](https://onnxruntime.ai/), [SCOWL](http://wordlist.aspell.net/) e
[Comic Neue](https://github.com/crozynski/comicneue). As licenças estão em **Mais › Sobre**.

O aplicativo não hospeda conteúdo e seus desenvolvedores não têm vínculo com os provedores de conteúdo.

## Licença

<pre>
Copyright © 2015 Javier Tomás
Copyright © 2024 Mihon Open Source Project

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
</pre>
