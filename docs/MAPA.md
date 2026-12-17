# Mapa do sistema

[Índice](INDEX.md) · [Contratos e fluxo](ARQUITETURA.md) · [Restrições](RESTRICOES.md)

Os caminhos nas tabelas partem de [eu/kanade](../app/src/main/java/eu/kanade/).
Use **T** para [tachiyomi](../app/src/main/java/eu/kanade/tachiyomi/), **P** para
[presentation](../app/src/main/java/eu/kanade/presentation/) e **WT** para
[translation](../app/src/main/java/eu/kanade/translation/). Os nomes de classes correspondem a arquivos Kotlin,
salvo indicação em contrário.

## Navegação e biblioteca

| Funcionalidade | Tela | Onde seguir o comportamento |
| --- | --- | --- |
| Entrada e abas | T `ui/main/MainActivity`, `ui/home/HomeScreen` | T `App.kt` na inicialização e [AppGraph](../app/src/main/java/mihon/app/di/AppGraph.kt) nas dependências |
| Biblioteca e filtros | T `ui/library/LibraryTab` | Mesmo diretório, `LibraryViewModel` e `LibrarySettingsViewModel`. Consulta em [libraryView.sq](../data/src/main/sqldelight/tachiyomi/view/libraryView.sq) |
| Detalhes da obra, capítulos, grupos | T `ui/manga/MangaScreen` conecta a P `manga/MangaScreen` | T `ui/manga/MangaViewModel`, repositórios de [mangá](../data/src/main/java/tachiyomi/data/manga/) e [capítulo](../data/src/main/java/tachiyomi/data/chapter/) |
| Atualizações de capítulos | T `ui/updates/UpdatesTab` e P `updates/UpdatesScreen` | T `ui/updates/UpdatesViewModel`, `data/library/LibraryUpdateWorker` |
| Histórico | T `ui/history/HistoryTab` e P `history/HistoryScreen` | T `ui/history/HistoryViewModel` e [historyView.sq](../data/src/main/sqldelight/tachiyomi/view/historyView.sq) |
| Mais e configurações | T `ui/more/MoreTab` | P [more/settings/screen](../app/src/main/java/eu/kanade/presentation/more/settings/screen/) contém `SettingsMainScreen`, busca e telas de cada categoria |

## Fontes, arquivos e leitura

| Funcionalidade | Entrada | Regra ou implementação |
| --- | --- | --- |
| Explorar fontes e extensões | T `ui/browse/BrowseTab`, `ui/browse/source/`, `ui/browse/extension/` | T `extension/ExtensionManager`, [SourceManager](../domain/src/main/java/tachiyomi/domain/source/service/SourceManager.kt), [HttpSource](../source-api/src/main/kotlin/eu/kanade/tachiyomi/source/online/HttpSource.kt) e [LocalSource](../source-local/src/main/kotlin/tachiyomi/source/local/LocalSource.kt) |
| Baixar capítulos | T `ui/download/DownloadQueueScreen` | T `data/download/DownloadManager` e `Downloader`. O gancho de tradução ao baixar fica em T `App.kt` |
| Abrir capítulo | T `ui/reader/ReaderActivity` | T `ui/reader/ReaderViewModel` e `ui/reader/loader/ChapterLoader` |
| Virar página ou rolar | T `ui/reader/viewer/` | `pager/PagerPageHolder`, `webtoon/WebtoonPageHolder`, `webtoon/WebtoonStripImageView` e `ReaderPageImageView` |
| Preferências de leitura | P `more/settings/screen/SettingsReaderScreen` | T `ui/reader/setting/ReaderPreferences` |
| Backup e restauração | P `more/settings/screen/SettingsDataScreen` | T `data/backup/create/BackupCreator` e `data/backup/restore/BackupRestorer` |
| Atualizar o aplicativo | T `ui/more/NewUpdateScreen` | T `data/updater/AppUpdateChecker` e [release.yml](../.github/workflows/release.yml) |

## Tradução por sintoma

| Quero mudar ou investigar | Comece aqui | Depois siga para |
| --- | --- | --- |
| Opções rápidas, cadastro, modelo | P `more/settings/screen/SettingsTranslationScreen` em `applyPreset` e `serviceItems` | WT `presentation/ModelPickerDialog`, `data/ApiKeyCipher` e [TranslationPreferences](../domain/src/main/java/tachiyomi/domain/translation/TranslationPreferences.kt) |
| Ícone do capítulo, progresso e novas tentativas | P `manga/MangaScreen`, WT `presentation/ChapterTranslationIndicator` | T `ui/manga/MangaViewModel`, WT `TranslationManager` |
| Capítulo seguinte começou sozinho | T `ui/reader/ReaderViewModel` em `translateAhead` | WT `TranslationManager.translateChapter`, `ChapterTranslator.queueChapter` |
| Fila parou ou notificação sumiu | WT `TranslationWorker` e `TranslationNotifier` | WT `ChapterTranslator` executa a fila e publica `partialTranslations` |
| Letra errada | WT `recognizer/TextRecognizer`, `PaddleOcr`, `BaberuOcr` | WT `recognizer/LetteringFixes`, `OcrSpelling`, `TextCorrection` |
| Fala ausente, duplicada ou cortada | WT `recognizer/BubbleDetector`, `BubbleText`, `PageSeams` | WT `ChapterTranslator.recognizeChapter`, `joinSeam` e `useText` |
| Texto correto, desenho errado | WT `recognizer/BubbleBounds`, `BubbleMask` | WT `model/PageTranslationTransforms`, `presentation/TranslationRenderer` e o visualizador ativo |
| Resposta da IA, tempo ou cota | WT `translator/PageTranslator`, `LanguageModelTranslator`, `BlockTranslator` | No mesmo diretório, `GeminiTranslator`, `OpenAiCompatibleTranslator`, `DeepLTranslator` e `OfflineTranslator` |
| Nome inconsistente, arquivo ausente | WT `data/CharacterLookup`, `StartingGlossary`, `TranslationProvider` | WT `model/PageTranslation` e `TranslationManager.getChapterTranslation` |

## Recursos compartilhados

- [domain](../domain/src/main/java/tachiyomi/domain/) organiza casos de uso e contratos por assunto.
  [data](../data/src/main/java/tachiyomi/data/) implementa repositórios e [SQLDelight](../data/src/main/sqldelight/) guarda consultas e migrações.
- [i18n](../i18n/) reúne recursos gerais. [i18n-wt](../i18n-wt/src/commonMain/moko-resources/) contém as strings
  do fork em `base` e `pt-rBR`. [assets](../app/src/main/assets/) contém modelos e dicionários locais.
- [Módulos Gradle](../settings.gradle.kts), [manifesto](../app/src/main/AndroidManifest.xml),
  [build do app](../app/build.gradle.kts), [testes do app](../app/src/test/) e [avaliação de capítulos](../tools/avaliacao/).
