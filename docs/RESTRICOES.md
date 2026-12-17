# Restrições e cuidados

[Índice](INDEX.md) · [Mapa](MAPA.md) · [Testes](TESTES.md)

## Dados que não podem ser confundidos

- A fila de tradução exige uma fonte HTTP. Um capítulo baixado pelo app mantém a fonte original.
  Importar um CBZ como fonte local não o habilita para tradução no Android.
- A página online usa número iniciado em 1 com pelo menos três dígitos. A versão baixada pode ter extensão.
  Preserve a correspondência de `onlinePageName` e `forPage`. O JSON pode omitir páginas sem blocos.
- O idioma padrão de JSONs antigos é pt-BR. O arquivo do capítulo não inclui o idioma no nome.
  `retranslateChapter` apaga o anterior antes de tentar. Guarde cópias externas para comparar.
- A retomada em memória é por capítulo. Para comparar configurações, cancele a tentativa anterior e comece
  de novo. Não considere uma repetição com OCR reaproveitado uma nova medida de leitura.

## OCR e tradução

- O tratamento ortográfico usa inglês. Adicionar idioma de destino não adiciona suporte a outra língua de origem.
- Baberu relê caixas do detector local. O Gemini só assume a localização se também traduz. Páginas sem blocos
  locais não chegam à etapa de localização remota. Confira as emendas em webtoons ao trocar de método.
- OCR e detector podem rodar juntos. O tempo total não é a soma dos tempos de lotes. Meça o primeiro uso
  separadamente por causa dos downloads. O tempo em CPU no computador não estima o tempo no celular.
- A opção offline seleciona o tradutor local. A revisão remota e a consulta de glossário são independentes.
  Não prometa ausência de rede com base apenas no nome do tradutor.
- Chaves são privadas e criptografadas no aparelho. Não as inclua em links, perfis, relatórios ou exemplos.
  O login e a aceitação dos termos pertencem ao site do provedor. Uma chave de API pode gerar cobranças.

## Distribuição

- O APK é voltado a arm64. Testar um modelo ONNX no computador não valida integração Android, memória,
  aceleração, rotação de tela, toque ou posição do texto no leitor.
- Mantenha os textos em inglês e pt-BR com os mesmos marcadores. Para mudar preferências persistidas,
  confira [TranslationServicesMigration](../app/src/main/java/mihon/core/migration/migrations/TranslationServicesMigration.kt).
