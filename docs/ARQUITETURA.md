# Arquitetura do MihonWT

[Índice](INDEX.md) · [Mapa por funcionalidade](MAPA.md) · [Restrições](RESTRICOES.md)

## Módulos e responsabilidades

| Módulo | Responsabilidade |
| --- | --- |
| [app](../app/src/main/java/) | Ponto de entrada Android, injeção via Metro, telas Compose, serviços, leitor e motor de tradução. |
| [domain](../domain/src/main/java/tachiyomi/domain/) | Modelos, preferências, contratos de repositório e casos de uso. Os tipos de OCR, agrupamento, serviço e idioma ficam aqui. |
| [data](../data/src/main/) | Repositórios, adaptadores e consultas SQLDelight. Os JSONs do tradutor ficam sob responsabilidade de `TranslationProvider` no app. |
| [source-api](../source-api/) e [source-local](../source-local/) | Contratos de fonte, acesso HTTP e implementação para arquivos locais. |
| [core](../core/), [presentation-core](../presentation-core/) e [presentation-widget](../presentation-widget/) | Serviços comuns, navegação, preferências, componentes de interface e widgets. |
| [i18n](../i18n/) e [i18n-wt](../i18n-wt/) | Recursos gerais do Mihon e textos específicos do fork, respectivamente. |

## Contratos da tradução

Os caminhos a seguir partem de [translation](../app/src/main/java/eu/kanade/translation/).

- **Configuração.** [TranslationPreferences](../domain/src/main/java/tachiyomi/domain/translation/TranslationPreferences.kt)
  guarda escolhas persistidas. Os perfis em [SettingsTranslationScreen](../app/src/main/java/eu/kanade/presentation/more/settings/screen/SettingsTranslationScreen.kt)
  aplicam valores nas opções existentes. Não há um segundo perfil persistido para sincronizar.
  [ApiKeyCipher](../app/src/main/java/eu/kanade/translation/data/ApiKeyCipher.kt) faz a criptografia local.
- **Fila.** [TranslationManager](../app/src/main/java/eu/kanade/translation/TranslationManager.kt) recebe ações do
  leitor e da tela da obra. [ChapterTranslator](../app/src/main/java/eu/kanade/translation/ChapterTranslator.kt)
  executa a fila. `TranslationWorker` acompanha o progresso em primeiro plano.
- **Reconhecimento.** `Word` representa uma palavra localizada. `TextBox` é uma região detectada.
  `TranslationBlock` guarda texto, tradução e geometria. O mapa de [PageTranslation](../app/src/main/java/eu/kanade/translation/model/PageTranslation.kt)
  usa o nome da página como chave. Ao mudar modelos, preserve as coordenadas da imagem de origem.
- **Serviços.** [PageTranslator](../app/src/main/java/eu/kanade/translation/translator/PageTranslator.kt)
  seleciona o provedor em `create`. O contrato `translate` preenche os blocos e devolve termos. `readsImages`
  controla a preparação de JPEGs. `LanguageModelTranslator` atende modelos de linguagem e `BlockTranslator`
  atende DeepL e ML Kit.
- **Leitura.** [TranslationProvider](../app/src/main/java/eu/kanade/translation/data/TranslationProvider.kt)
  resolve o armazenamento. [TranslationRenderer](../app/src/main/java/eu/kanade/translation/presentation/TranslationRenderer.kt)
  desenha em `draw` e identifica o bloco tocado em `translationAt`. Valide as duas operações ao alterar escala ou recorte.

## Caminho de um capítulo

```mermaid
flowchart TD
    A[Leitor ou lista] --> B[TranslationManager]
    B --> C[Fila de ChapterTranslator]
    C --> D[Páginas da fonte HTTP ou do download]
    D --> E[ML Kit ou PP-OCRv6]
    D --> F[Detector local se ativo]
    E --> G[Agrupamento e correção local]
    F --> G
    G --> H[Releitura Baberu se ativa]
    H --> I[Lotes de páginas]
    I --> J[Gemini com imagens]
    I --> K[Revisão opcional]
    K --> L[Tradutor de texto ou ML Kit local]
    J --> M[Resultados parciais e JSON final]
    L --> M
    M --> N[TranslationRenderer]
```

1. **Entrada.** A fila exige `HttpSource`. `chapterPages` resolve os arquivos. Quando o glossário está vazio,
   `lookUpGlossary` pode consultar personagens pelo título no AniList e no Jikan e buscar termos com o modelo
   de linguagem ou com Gemini configurado. Essa etapa é independente da revisão.
2. **Leitura.** OCR e detector Ascon podem trabalhar em paralelo. O detector usa
   uma entrada BGR de 448 × 448 com preenchimento preto. `textBoxes` elimina regiões abaixo de 0,4 de
   confiança e suprime caixas da mesma classe com IoU de pelo menos 0,5. `BubbleText.kt` associa palavras às caixas.
   `boxesWithoutWords` permite reler recortes vazios. `StackedText.kt` trata letras empilhadas.
   `BubbleBounds.kt` e `BubbleMask.kt` ajudam a delimitar a área. `PageSeams.kt` trata falas partidas entre
   páginas de tiras. `LetteringFixes.kt` e `OcrSpelling.kt` tratam erros de leitura em inglês.
3. **Escolha efetiva.** Se PP-OCRv6 falhar ao carregar, fica o ML Kit. Baberu depende das caixas locais.
   Se o detector falhar, o agrupamento segue sem ele. Gemini como localizador usa `findText` e `useText`
   apenas quando também traduz. O OCR continua ativo para páginas omitidas pelo modelo. Nesse modo,
   `joinsSeams` fica desligado. Só páginas com blocos locais entram nos lotes.
4. **Tradução.** O canal entrega páginas enquanto o OCR continua. Cada lote tem até cinco páginas e há até
   três lotes em tradução simultânea. A revisão opcional precede tradutores sem imagens.
   Em revisões sem imagem, `keepsWordsOf` limita trocas por palavras pouco parecidas. Sem chave ou modelo
   do revisor, `reviewers()` devolve uma lista vazia. O Gemini tradutor já lê imagens. A lógica comum de
   requisições e novas tentativas fica em `PageTranslator`.
5. **Retomada.** `partialTranslations` permite ler páginas prontas. Uma falha pode manter resultados,
   tempos de leitura, OCR e JPEGs em memória para nova tentativa. Sucesso ou remoção explícita da fila
   chama `clearChapterCache`. O relatório final fica em `stepTimes`.
6. **Disco.** O JSON do capítulo usa nome e grupo, sem idioma no nome. Traduzir de novo exclui o anterior
   antes da nova tentativa. O glossário usa `.glossary.json` para pt-BR e `.glossary.<tag>.json` para
   os demais idiomas. `.ocr_words.json` guarda palavras da série usadas na correção.

## Prioridades para a próxima rodada

São hipóteses de melhoria a validar em aparelho. A leitura do código não determina qual motor acerta mais.

| Prioridade | Evidência e proposta | Como verificar |
| --- | --- | --- |
| Alta | A retomada usa o ID do capítulo. Trocar idioma após uma falha pode misturar páginas. Vincular o progresso ao idioma e à configuração de leitura, invalidando só o que mudou. | Interromper após um lote, trocar pt-BR por francês e repetir. Verificar todas as páginas e o idioma do glossário. Repetir sem trocar nada para garantir reaproveitamento. |
| Alta | A retradução apaga o arquivo antes do sucesso. Gravar o novo resultado em arquivo temporário e preservar o anterior até confirmar a escrita, considerando provedores Android sem troca atômica. | Simular falta de espaço, cancelamento e cota esgotada. A versão anterior deve continuar legível. |
| Alta | O resumo mostra preferências que podem ficar inativas. Mostrar o OCR e o detector efetivos e avisar se faltar chave ou modelo de revisão. | Alternar Baberu com “Só o OCR”, Gemini com outro tradutor e revisão sem chave. Conferir o relatório. |
| Média | O canal é ilimitado e os JPEGs podem permanecer até o fim da tentativa. Medir memória e limitar páginas pendentes antes de criar novos lotes. Um canal menor sozinho não limita as tarefas já lançadas. | Comparar pico de memória, tempo até a primeira página e retomada em webtoons longos com rede lenta. |
| Média | Uma página sem blocos locais fica fora até da localização por Gemini. Avaliar uma segunda leitura seletiva para caixas vazias ou páginas suspeitas, evitando enviar páginas em branco. | Contar falas recuperadas, falsos positivos e imagens extras enviadas. Separar o efeito da releitura local já existente. |

## Como comparar OCR, detector e IA

Use páginas autorizadas, com transcrição de referência e caixas marcadas. Inclua mangá em preto e branco,
webtoon colorido, legendas fora dos balões, onomatopeias, letras pequenas, falas cortadas e páginas sem texto.

1. Comece com ML Kit, detector local e revisão desligada. Fixe aparelho, capítulo, idioma, tradutor, modelo
   e glossário inicial. Separe o primeiro download e o carregamento dos modelos das execuções seguintes.
2. Troque apenas o OCR por PP-OCRv6 e depois por ML Kit + Baberu. Calcule a taxa de erro de palavras
   (substituições + exclusões + inserções divididas pelo total de palavras de referência) antes da revisão.
3. Com ML Kit e Gemini traduzindo, compare detector local, “Só o OCR” e Gemini. Conte falas ausentes,
   duplicadas, fundidas e textos indevidos. Verifique a posição e a ordem das falas.
4. Com um tradutor de texto fixo, compare sem revisão, Groq, Gemini só com texto e Gemini com imagens.
   Registre nomes inconsistentes, sentido alterado, chamadas, custo e cotas. Um bloco alterado pode piorar.
5. Faça pelo menos três execuções por cenário, sem reutilizar tentativas incompletas. Registre a mediana do
   tempo total e o pico de memória. Use o relatório do capítulo para investigar gargalos. O tempo de releitura de caixas está incluído no OCR. Os tempos de lotes
   paralelos se sobrepõem e sua soma pode superar o tempo total.

Os [testes de tradução](../app/src/test/java/eu/kanade/translation/) cobrem partes da lógica de reconhecimento,
correção e interpretação de respostas. Rode `./gradlew check` com JDK 21 e Android SDK. Em aparelho, confira
também cadastro, cancelamento no navegador, retorno com chave, troca de serviço, falha de rede, retomada,
leitura por toque e alinhamento após zoom. Use uma conta de teste e evite registrar credenciais.
