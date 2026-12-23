# Testes e comparação de capítulos

[Índice](INDEX.md) · [Fluxo e protocolo de avaliação](ARQUITETURA.md)

## Retomar em outra tarefa na nuvem

Na raiz do checkout que contém estas ferramentas, rode em Linux com Bash, Python 3.12, JDK 21 e Android SDK:

```sh
./tools/avaliacao/verificar.sh
```

O script carrega o ambiente MihonWT se o arquivo local `/workspace/.mihonwt-tools/env.sh` existir.
Em outra máquina, configure `JAVA_HOME` e `ANDROID_HOME` antes de executar. A primeira execução precisa
de rede para obter dependências Gradle e Python. O script consulta a ponta de `origin/main` sem alterar arquivos
e avisa quando não consegue confirmar que ela faz parte da revisão testada. Para verificar a diferença,
rode `git fetch origin main` e `git rev-list --left-right --count HEAD...origin/main`. O segundo número indica
quantos commits da main faltam localmente. Confira as mudanças antes de integrar. O script mostra alterações nos
diretórios de tradução, roda os testes JVM de `eu.kanade.translation`, prepara um ambiente Python em
`build/avaliacao/venv` e testa a amostra pública de `.github/assets/`. Não execute dois builds no mesmo checkout ao mesmo tempo.

Para comparar arquivos privados, use `build/avaliacao/venv/bin/python` no lugar de `python` nos comandos
abaixo. Em uma nova tarefa, confirme a revisão do Git, os anexos disponíveis e as permissões de rede.
Os arquivos de uma conversa, o cache de modelos e as credenciais de API podem não estar disponíveis na seguinte.

Os testes Kotlin chamam regras de produção com dados de teste. O CSV usa um programa Python independente.
Ele não passa o CBZ pela fila Kotlin do Android. Para um teste completo, use aparelho ou emulador compatível,
o APK da revisão em avaliação e um capítulo de fonte HTTP. Não registre chaves nos resultados.

## Comparar um CBZ com o JSON no computador

Use Python 3.12 na raiz do projeto. Escolha o JSON do **mesmo capítulo e edição**. O glossário e a lista
de palavras aprendidas são arquivos auxiliares e não contêm páginas. Trabalhe em uma pasta privada fora do Git.

```sh
python -m venv ../venv-mihonwt
source ../venv-mihonwt/bin/activate
python -m pip install -r tools/avaliacao/requirements.txt
python tools/avaliacao/capitulo.py "../capitulo.cbz" "../capitulo.json" --reler --saida "../comparacao.csv"
```

No PowerShell, ative com `..\venv-mihonwt\Scripts\Activate.ps1`. Sem um capítulo, use a amostra em inglês de `.github/assets/`.

```sh
python tools/avaliacao/capitulo.py .github/assets/before-after.jpg --saida ../amostra.csv
python -m unittest discover -s tools/avaliacao
```

A ferramenta aceita imagens individuais ou um ZIP/CBZ de imagens. A extensão CDZ funciona se o conteúdo for ZIP.
Não sobrescreve um relatório existente. Ela executa o detector Ascon e os dois modelos PP-OCRv6 empacotados no app
em CPU. Não chama tradutores ou revisores remotos. O CSV contém falas e traduções. Não o publique automaticamente.

- **Páginas.** A ordem natural das imagens corresponde a 001, 002 etc. Se o arquivo começar na página 5,
  use `--inicio 5`. Para chaves não numéricas, a ferramenta também tenta o nome sem extensão. Capas extras,
  páginas duplas ou ausentes podem deslocar a comparação. Confira os primeiros pares.
- **Blocos.** O script redimensiona as coordenadas do JSON para o tamanho da imagem. Associa cada caixa
  no máximo uma vez, priorizando a maior interseção sobre união (IoU) a partir de 0,25. Um texto curto numa
  caixa muito alta pode aparecer como “só JSON” e “só detector”. Confira as coordenadas antes de contar perdas.
- **Comparação.** “Igual” compara letras e números sem distinguir maiúsculas, espaços ou pontuação. Isso
  não detecta palavras coladas. Confira o inglês e o português lado a lado. Uma divergência pode estar no
  JSON antigo. Use uma transcrição humana para medir acurácia.
- **Releitura.** `--reler` repete o OCR nos recortes divergentes ou caixas extras vazias com margem de
  cinco pixels. A coluna final mostra o resultado experimental sem substituir o primeiro.
- **Limites.** O agrupamento por centro da linha é aproximado. O script não reproduz correção ortográfica,
  releitura com Baberu, ML Kit, emendas, ordem de leitura e renderização do Android. Os horários do computador
  não são estimativas do celular.

## Repetir todos os capítulos salvos

Antes de lançar uma mudança na leitura ou na pintura, repita os capítulos já conferidos:

```sh
./tools/avaliacao/repetir.sh ../regressao
```

O comando passa cada página pelo código Kotlin do app, com os modelos de verdade, e compara os blocos com o último
resultado aceito. Ele lista os que surgiram, sumiram ou mudaram de texto, lugar ou pintura, e os que passaram a ser
perguntados de novo ao tradutor. Para as mudanças visíveis, grava em `build/avaliacao/repetir/` imagens com o original,
o antes e o agora: em verde, o que é pintado; em vermelho, onde entra a tradução. Sai com erro se algo mudou.

Olhe cada mudança. Se todas forem esperadas, aceite o resultado novo:

```sh
./tools/avaliacao/repetir.sh --aceitar ../regressao
```

Cada capítulo é uma pasta com `paginas/`, as imagens. Os em inglês têm também `palavras.json`, um objeto com o nome de
cada página, sem extensão, e as `words` dela no JSON que o app salva. `aceito.json` é criado pelo `--aceitar`. Para
repetir só alguns capítulos, ponha os nomes depois da pasta. As páginas têm direitos autorais: deixe a pasta fora do Git.

Ao corrigir um erro novo, acrescente à pasta o capítulo em que ele apareceu.

- **O que não cobre.** A leitura do ML Kit, que vem pronta do celular, a releitura com PP-OCRv6, a correção
  ortográfica, os balões com fundo de arte ou de tom, as emendas de manhwa, as respostas dos tradutores e o desenho da
  tradução na tela.
- **O que manter igual.** `RepeatChaptersTest.kt` repete a ordem das etapas de `ChapterTranslator.recognizeChapter`.
  Se ela mudar no app, mude ali também.
- **Preparo.** A primeira execução baixa os modelos para `build/avaliacao/modelos`. `MIHONWT_MODELOS` escolhe outra
  pasta, `PYTHON` outro Python e `GRADLE_OPCOES` acrescenta opções ao Gradle, como `--offline`.

## No Android

Com JDK 21 e Android SDK, execute `./gradlew check`. Para validar a configuração rápida, salve primeiro
um idioma diferente e ative revisão e automações. Aplique cada perfil, reabra a tela e confira pt-BR, ML Kit,
detector local, serviço escolhido, revisão e automações desligadas. As chaves e os modelos devem permanecer.
Confira o atalho com e sem chave e cancele o navegador antes de completar um cadastro. Em seguida, teste
uma tradução, cancele uma segunda e confira a retomada. Compare um capítulo em rolagem e em páginas.
