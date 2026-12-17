<div align="center">

<img src="./.github/assets/logo.png" alt="MihonWT logo" title="MihonWT logo" width="80"/>

# MihonWT

### Leia quadrinhos em português direto nos balões

[![Última versão](https://img.shields.io/github/v/release/LirouVictor/mihonwt?labelColor=27303D&color=043b69)](https://github.com/LirouVictor/mihonwt/releases/latest)
[![Licença Apache-2.0](https://img.shields.io/github/license/LirouVictor/mihonwt?labelColor=27303D&color=0877d2)](/LICENSE)

</div>

**[Site oficial](https://lirouvictor.github.io/mihonwt/)** · [English](README.en.md) · [Guia de tradução](docs/TRADUCAO.md) · [Documentação](docs/INDEX.md)

O **MihonWT** traduz mangás, webtoons e quadrinhos **do inglês para o português do Brasil** no próprio
leitor Android. Você pode ler a tradução sobre os balões ou tocar em cada fala para preservar a arte original.
Também há tradução para espanhol da América Latina ou da Espanha, francês, italiano e alemão.

![À esquerda, os balões originais em inglês. À direita, a tradução em português.](.github/assets/before-after.jpg)

## Instalar

1. [Baixe o APK da versão mais recente](https://github.com/LirouVictor/mihonwt/releases/latest) em um celular
   **Android 8 ou superior, arm64**. Procure o arquivo `MihonWT-vX.Y.Z.apk`.
2. Abra o APK e confirme a instalação. O pacote `app.mihonwt` permite manter o Mihon instalado ao lado.
3. Nas próximas versões, use o atualizador do app para preservar biblioteca e configurações.

Este é um fork independente do [Mihon](https://github.com/mihonapp/mihon). Relate problemas do MihonWT
[neste repositório](https://github.com/LirouVictor/mihonwt/issues).

## Traduzir o primeiro capítulo

Em **Configurações › Tradução**, escolha uma das opções de **Configuração rápida** para português do Brasil.

| Quero… | Opção | O que falta fazer |
| --- | --- | --- |
| Testar sem criar conta | **Aplicar configuração offline** | Conecte-se ao Wi-Fi no primeiro uso para baixar o modelo de idioma. |
| Usar o contexto visual das páginas | **Aplicar configuração com Gemini** | Toque no atalho do Google AI Studio, crie a chave, volte ao app, cole em **Chave da API** e confira **Modelo**. |

As duas opções aplicam ML Kit e detector local, desligam a revisão separada e as duas traduções automáticas.
As chaves e os modelos salvos são preservados. Se a versão instalada ainda não mostrar os atalhos,
siga a [configuração manual](docs/TRADUCAO.md).

Abra um capítulo curto em inglês de uma fonte online e toque no ícone de tradução na lista de capítulos
ou na barra inferior do leitor. O menu do capítulo mostra o progresso, os erros e os tempos de cada etapa.
Ao aparecer **Pronto para ler**, confira o resultado. **Traduzir de novo** apaga a versão anterior antes da nova tentativa.

## Ajustar a leitura

- **Letras trocadas** — Experimente PP-OCRv6 em **Quem lê o texto**. Para letras estilizadas, ML Kit + Baberu
  relê os balões do detector local e baixa cerca de 158 MB na primeira vez.
- **Falas agrupadas errado** — Compare o detector local com **Só o OCR** ou, se o Gemini traduz, **Gemini, pela imagem**.
  Confira se entraram placas e onomatopeias.
- **Fonte dos balões** — Escolha Kalam Bold, Shantell Sans Bold, Bangers ou Comic Neue Bold em **Configurações › Tradução**.
- **Preservar o desenho** — Ative **Traduzir só o balão tocado**. Também é possível voltar ao original pelo leitor.
- **Acompanhar uma série** — Use o filtro de grupos para evitar capítulos repetidos. Se desejar, ative
  a tradução ao baixar ou a do próximo capítulo após a metade da leitura. Ambas podem consumir cota.

A tradução no app exige texto em inglês e uma fonte online, inclusive para capítulos já baixados.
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
[Ascon Bubble](https://huggingface.co/drmzero/ascon-bubble) de drmzero, treinado a partir do
[detector de ogkalu](https://huggingface.co/ogkalu/comic-text-and-bubble-detector),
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
